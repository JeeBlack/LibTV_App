package com.libreplay.app.data.network

import com.libreplay.app.data.mock.DemoMockSource
import com.libreplay.app.data.model.CmsClass
import com.libreplay.app.data.model.CmsResponseDto
import com.libreplay.app.data.model.CmsVodDto
import com.libreplay.app.data.model.VideoSource
import com.libreplay.app.data.model.VodItem
import com.libreplay.app.data.model.normalizeScore
import com.libreplay.app.data.parser.CmsParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class CmsRepository {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }

    private val client: OkHttpClient = OkHttpClient.Builder()
        .dns(CachingDns)
        .connectionPool(ConnectionPool(12, 3, TimeUnit.MINUTES))
        .connectTimeout(7, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .build()

    // 按规范化 apiUrl 缓存各真实源分类列表与分类筛选有效性探测结果
    private val categoryCache = ConcurrentHashMap<String, List<CmsClass>>()
    private val categorySupportCache = ConcurrentHashMap<String, Boolean>()

    private fun normalizeSourceUrl(url: String): String {
        return url.trim().trimEnd('/').lowercase()
    }

    /**
     * 当资源站 URL 含 PathInfo 过滤段（如 `/from/wjm3u8`）时，推导基础接口地址作为拉取分类的兜底地址。
     */
    private fun extractFallbackListBaseUrl(base: String): String? {
        val idx = base.indexOf("/from/", ignoreCase = true)
        return if (idx > 0) base.substring(0, idx).trimEnd('/') else null
    }

    private fun CmsVodDto.toVodItem(source: VideoSource, latencyMs: Long?): VodItem = VodItem(
        sourceId = source.id,
        sourceName = source.name,
        vodId = vodId,
        vodName = vodName.ifBlank { "未命名影片" },
        vodPic = vodPic.trim(),
        vodRemarks = vodRemarks.trim(),
        typeName = typeName.trim(),
        vodYear = vodYear.trim(),
        vodArea = vodArea.trim(),
        vodScore = normalizeScore(vodScore),
        vodActor = vodActor.trim(),
        vodDirector = vodDirector.trim(),
        vodContent = CmsParser.stripHtml(vodContent),
        vodPlayFrom = vodPlayFrom,
        vodPlayUrl = vodPlayUrl,
        routes = CmsParser.parsePlayRoutes(vodPlayFrom, vodPlayUrl),
        latencyMs = latencyMs
    )

    private fun executeGet(url: String): Pair<String, Long> {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", PlayerHttpClient.MOBILE_USER_AGENT)
            .header("Accept", "application/json, text/plain, */*")
            .build()
        val start = System.currentTimeMillis()
        client.newCall(request).execute().use { response ->
            val elapsed = System.currentTimeMillis() - start
            if (!response.isSuccessful) error("HTTP ${response.code}")
            return (response.body?.string() ?: "") to elapsed
        }
    }

    private val parentOnlyNames = setOf(
        "电影", "电影片", "连续剧", "电视剧", "综艺", "综艺片", "动漫", "动漫片", "资讯"
    )
    private val hiddenCategoryKeywords = listOf(
        "伦理", "福利", "三级", "情色", "色情", "成人",
        "里番", "午夜", "写真", "热舞", "无码", "有码", "激情", "AV",
        "公告", "头条"
    )

    private fun isBlockedCategory(name: String?): Boolean {
        if (name.isNullOrBlank()) return false
        val upper = name.uppercase()
        return hiddenCategoryKeywords.any { upper.contains(it) }
    }

    private fun formatCategories(raw: List<CmsClass>): List<CmsClass> {
        val valid = raw
            .filter { it.typeId.isNotBlank() && it.typeName.isNotBlank() }
            .distinctBy { it.typeId }
        if (valid.isEmpty()) return listOf(CmsClass("", "最新"))

        // MacCMS V10 中父分类容器（如 1:电影、2:连续剧）通常无直属影片，优先提取可查询出数据的叶子分类
        val parentIds = valid
            .map { it.typePid.trim() }
            .filter { it.isNotBlank() && it != "0" }
            .toSet()

        val leaves = when {
            parentIds.isNotEmpty() -> valid.filterNot { it.typeId in parentIds }
            valid.size > 12 -> valid.filterNot { it.typeName.trim() in parentOnlyNames }
            else -> valid
        }

        val clean = leaves
            .filterNot { cat -> isBlockedCategory(cat.typeName) }
            .ifEmpty { valid.filterNot { cat -> isBlockedCategory(cat.typeName) } }
            .take(24)

        if (clean.isEmpty()) return emptyList()
        return listOf(CmsClass("", "最新")) + clean
    }

    private fun fetchCategoriesFromUrl(base: String): List<CmsClass>? {
        return runCatching {
            val (body, _) = executeGet("$base?ac=list&pg=1")
            val dto = json.decodeFromString<CmsResponseDto>(body)
            formatCategories(dto.categories)
        }.getOrNull()?.takeIf { it.size > 1 }
    }

    private fun fetchCategoriesSync(source: VideoSource): List<CmsClass> {
        val cacheKey = normalizeSourceUrl(source.apiUrl)
        categoryCache[cacheKey]?.let { return it }
        val base = source.apiUrl.trimEnd('/')
        val fetched = fetchCategoriesFromUrl(base)
            ?: extractFallbackListBaseUrl(base)?.let { fetchCategoriesFromUrl(it) }
        if (fetched != null && fetched.size > 1) {
            categoryCache[cacheKey] = fetched
            return fetched
        }
        return emptyList()
    }

    /**
     * 探测指定数据源的 `&t=typeId` 分类筛选是否真正生效（结果按 apiUrl 缓存）：
     * - 仅对首个有效子分类做轻量探测；
     * - 若服务端返回空、异常或忽略 `t=` 返回与「最新」完全一致且不匹配目标分类的影片，则判定分类不生效。
     */
    suspend fun verifyCategoryFilterSupport(
        source: VideoSource,
        categories: List<CmsClass>,
        latestItems: List<VodItem>
    ): Boolean = withContext(Dispatchers.IO) {
        if (source.isMock || source.id == DemoMockSource.SOURCE_ID) return@withContext true
        val sampleCats = categories.filter { it.typeId.isNotBlank() }.take(2)
        if (sampleCats.isEmpty()) return@withContext false

        val cacheKey = normalizeSourceUrl(source.apiUrl)
        categorySupportCache[cacheKey]?.let { return@withContext it }

        val base = source.apiUrl.trimEnd('/')
        val latestIds = latestItems.map { it.vodId }

        var supported = false
        for (cat in sampleCats) {
            val probed = runCatching {
                val (body, latency) = executeGet("$base?ac=videolist&pg=1&t=${cat.typeId}")
                val dto = json.decodeFromString<CmsResponseDto>(body)
                dto.list
                    .filterNot { isBlockedCategory(it.typeName) }
                    .map { it.toVodItem(source, latency) }
            }.getOrNull()

            if (probed != null && isCategoryFilterEffective(
                    latestVodIds = latestIds,
                    categoryItems = probed,
                    targetTypeName = cat.typeName
                )
            ) {
                supported = true
                break
            }
        }

        categorySupportCache[cacheKey] = supported
        supported
    }

    fun markCategorySupport(source: VideoSource, supported: Boolean) {
        categorySupportCache[normalizeSourceUrl(source.apiUrl)] = supported
    }

    fun clearCategoryCaches() {
        categoryCache.clear()
        categorySupportCache.clear()
    }

    suspend fun fetchVodList(
        source: VideoSource,
        typeId: String = "",
        page: Int = 1
    ): Result<Pair<List<VodItem>, List<CmsClass>>> = withContext(Dispatchers.IO) {
        runCatching {
            if (source.isMock || source.id == DemoMockSource.SOURCE_ID) {
                return@runCatching DemoMockSource.getList(typeId, page) to DemoMockSource.categories
            }
            val cacheKey = normalizeSourceUrl(source.apiUrl)
            val base = source.apiUrl.trimEnd('/')
            val url = buildString {
                append("$base?ac=videolist&pg=$page")
                if (typeId.isNotBlank()) append("&t=$typeId")
            }

            supervisorScope {
                val vodDeferred = async { executeGet(url) }
                val catDeferred = if (page == 1 && !categoryCache.containsKey(cacheKey)) {
                    async { fetchCategoriesSync(source) }
                } else {
                    null
                }

                val (body, latency) = vodDeferred.await()
                val dto = json.decodeFromString<CmsResponseDto>(body)

                val cats = when {
                    dto.categories.isNotEmpty() -> {
                        val formatted = formatCategories(dto.categories)
                        if (formatted.size > 1) {
                            categoryCache[cacheKey] = formatted
                        }
                        formatted
                    }
                    catDeferred != null -> catDeferred.await()
                    else -> categoryCache[cacheKey].orEmpty()
                }

                val items = dto.list
                    .filterNot { isBlockedCategory(it.typeName) }
                    .map { it.toVodItem(source, latency) }
                val effectiveCats = if (categorySupportCache[cacheKey] == false) emptyList() else cats
                items to effectiveCats
            }
        }
    }

    private fun computeRelevanceRank(item: VodItem, queryLower: String, tokens: List<String>): Int? {
        val nameLower = item.vodName.lowercase()
        val actorLower = item.vodActor.lowercase()
        val directorLower = item.vodDirector.lowercase()
        val typeLower = item.typeName.lowercase()
        val remarksLower = item.vodRemarks.lowercase()
        val contentLower = item.vodContent.lowercase()

        return when {
            nameLower == queryLower -> 0
            nameLower.startsWith(queryLower) -> 1
            nameLower.contains(queryLower) -> 2
            tokens.all { nameLower.contains(it) } -> 3
            tokens.any { nameLower.contains(it) } -> 4
            tokens.all {
                actorLower.contains(it) || directorLower.contains(it) ||
                    typeLower.contains(it) || remarksLower.contains(it)
            } -> 5
            tokens.all { contentLower.contains(it) } -> 6
            else -> null // 过滤掉服务端忽略 wd= 返回的完全无关影片
        }
    }

    suspend fun searchAllSources(
        sources: List<VideoSource>,
        keyword: String,
        onBatch: ((partial: List<VodItem>, completed: Int, failed: Int, total: Int) -> Unit)? = null
    ): List<VodItem> = withContext(Dispatchers.IO) {
        val q = keyword.trim()
        val enabled = sources.filter { it.enabled }
        if (q.isEmpty() || enabled.isEmpty()) return@withContext emptyList()

        val encoded = URLEncoder.encode(q, "UTF-8")
        val qLower = q.lowercase()
        val tokens = qLower.split(Regex("\\s+")).filter { it.isNotBlank() }

        val total = enabled.size
        val completedCount = AtomicInteger(0)
        val failedCount = AtomicInteger(0)
        val lock = Any()
        val accumulated = mutableListOf<Pair<Int, VodItem>>()

        fun sortedSnapshot(): List<VodItem> = synchronized(lock) {
            accumulated
                .sortedWith(compareBy<Pair<Int, VodItem>>({ it.first }, { it.second.latencyMs ?: Long.MAX_VALUE }))
                .map { it.second }
        }

        supervisorScope {
            enabled.map { source ->
                async {
                    val result = runCatching {
                        if (source.isMock || source.id == DemoMockSource.SOURCE_ID) {
                            DemoMockSource.search(q)
                        } else {
                            val base = source.apiUrl.trimEnd('/')
                            val (body, latency) = executeGet("$base?ac=videolist&wd=$encoded")
                            val dto = json.decodeFromString<CmsResponseDto>(body)
                            dto.list
                                .filterNot { isBlockedCategory(it.typeName) }
                                .map { it.toVodItem(source, latency) }
                        }
                    }

                    result.onSuccess { rawItems ->
                        val matched = rawItems.mapNotNull { item ->
                            val rank = computeRelevanceRank(item, qLower, tokens)
                            rank?.let { it to item }
                        }
                        synchronized(lock) {
                            accumulated.addAll(matched)
                        }
                        val c = completedCount.incrementAndGet()
                        onBatch?.invoke(sortedSnapshot(), c, failedCount.get(), total)
                    }.onFailure {
                        val f = failedCount.incrementAndGet()
                        onBatch?.invoke(sortedSnapshot(), completedCount.get(), f, total)
                    }
                }
            }.awaitAll()
        }

        sortedSnapshot()
    }

    suspend fun fetchDetail(source: VideoSource, vodId: String): Result<VodItem> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (source.isMock || source.id == DemoMockSource.SOURCE_ID) {
                    return@runCatching DemoMockSource.getDetail(vodId)
                        ?: error("未找到演示影片详情")
                }
                val base = source.apiUrl.trimEnd('/')
                val (body, latency) = executeGet("$base?ac=detail&ids=$vodId")
                val dto = json.decodeFromString<CmsResponseDto>(body)
                val first = dto.list.firstOrNull() ?: error("详情返回为空")
                first.toVodItem(source, latency)
            }
        }

    suspend fun pingSource(source: VideoSource): Long? = withContext(Dispatchers.IO) {
        if (source.isMock || source.id == DemoMockSource.SOURCE_ID) return@withContext 24L
        runCatching {
            val base = source.apiUrl.trimEnd('/')
            val (_, latency) = executeGet("$base?ac=list&pg=1")
            latency
        }.getOrNull()
    }

    companion object {
        /**
         * 校验某次按分类拉取的结果是否真实生效：
         * 1. 若返回列表为空 -> 不生效；
         * 2. 若返回影片的 `typeName` 多数匹配目标分类名 -> 生效；
         * 3. 若未匹配分类名且前若干条 `vodId` 与「最新」首页完全相同（服务端忽略 `&t=` 参数）-> 不生效。
         */
        fun isCategoryFilterEffective(
            latestVodIds: List<String>,
            categoryItems: List<VodItem>,
            targetTypeName: String
        ): Boolean {
            if (categoryItems.isEmpty()) return false
            val targetClean = targetTypeName.trim()
            if (targetClean.isNotEmpty()) {
                val matchedTypeCount = categoryItems.count { item ->
                    val itemType = item.typeName.trim()
                    itemType.isNotEmpty() && (
                        itemType.equals(targetClean, ignoreCase = true) ||
                            itemType.contains(targetClean, ignoreCase = true) ||
                            targetClean.contains(itemType, ignoreCase = true)
                        )
                }
                if (matchedTypeCount > 0 && matchedTypeCount * 2 >= categoryItems.size) {
                    return true
                }
            }
            if (latestVodIds.isEmpty()) return true
            val compareCount = minOf(5, latestVodIds.size, categoryItems.size)
            val identicalPrefix = (0 until compareCount).all { idx ->
                latestVodIds[idx] == categoryItems[idx].vodId
            }
            return !identicalPrefix
        }
    }
}
