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

    // 缓存各真实源从 ac=list 拉取到的分类，避免翻页/切换分类时重复请求
    private val categoryCache = ConcurrentHashMap<String, List<CmsClass>>()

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

        return listOf(CmsClass("", "最新")) + clean
    }

    private fun fetchCategoriesSync(source: VideoSource): List<CmsClass> {
        categoryCache[source.id]?.let { return it }
        val base = source.apiUrl.trimEnd('/')
        val fetched = runCatching {
            val (body, _) = executeGet("$base?ac=list&pg=1")
            val dto = json.decodeFromString<CmsResponseDto>(body)
            formatCategories(dto.categories)
        }.getOrNull()
        if (fetched != null && fetched.size > 1) {
            categoryCache[source.id] = fetched
            return fetched
        }
        return listOf(CmsClass("", "最新"))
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
            val base = source.apiUrl.trimEnd('/')
            val url = buildString {
                append("$base?ac=videolist&pg=$page")
                if (typeId.isNotBlank()) append("&t=$typeId")
            }

            supervisorScope {
                val vodDeferred = async { executeGet(url) }
                val catDeferred = if (page == 1 && !categoryCache.containsKey(source.id)) {
                    async { fetchCategoriesSync(source) }
                } else {
                    null
                }

                val (body, latency) = vodDeferred.await()
                val dto = json.decodeFromString<CmsResponseDto>(body)

                val cats = when {
                    dto.categories.isNotEmpty() -> {
                        val formatted = formatCategories(dto.categories)
                        categoryCache[source.id] = formatted
                        formatted
                    }
                    catDeferred != null -> catDeferred.await()
                    else -> categoryCache[source.id] ?: listOf(CmsClass("", "最新"))
                }

                dto.list
                    .filterNot { isBlockedCategory(it.typeName) }
                    .map { it.toVodItem(source, latency) } to cats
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
}
