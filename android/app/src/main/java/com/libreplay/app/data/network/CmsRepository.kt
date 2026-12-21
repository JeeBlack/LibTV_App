package com.libreplay.app.data.network

import com.libreplay.app.data.mock.DemoMockSource
import com.libreplay.app.data.model.CmsClass
import com.libreplay.app.data.model.CmsResponseDto
import com.libreplay.app.data.model.CmsVodDto
import com.libreplay.app.data.model.VideoSource
import com.libreplay.app.data.model.VodItem
import com.libreplay.app.data.parser.CmsParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class CmsRepository {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private fun CmsVodDto.toVodItem(source: VideoSource, latencyMs: Long?): VodItem = VodItem(
        sourceId = source.id,
        sourceName = source.name,
        vodId = vodId.toString(),
        vodName = vodName.ifBlank { "未命名影片" },
        vodPic = vodPic,
        vodRemarks = vodRemarks,
        typeName = typeName,
        vodYear = vodYear,
        vodArea = vodArea,
        vodScore = vodScore,
        vodActor = vodActor,
        vodDirector = vodDirector,
        vodContent = CmsParser.stripHtml(vodContent),
        vodPlayFrom = vodPlayFrom,
        vodPlayUrl = vodPlayUrl,
        routes = CmsParser.parsePlayRoutes(vodPlayFrom, vodPlayUrl),
        latencyMs = latencyMs
    )

    private fun executeGet(url: String): Pair<String, Long> {
        val request = Request.Builder()
            .url(url)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36"
            )
            .build()
        val start = System.currentTimeMillis()
        client.newCall(request).execute().use { response ->
            val elapsed = System.currentTimeMillis() - start
            if (!response.isSuccessful) error("HTTP ${response.code}")
            return (response.body?.string() ?: "") to elapsed
        }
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
            val (body, latency) = executeGet(url)
            val dto = json.decodeFromString<CmsResponseDto>(body)
            val cats = listOf(CmsClass("", "最新")) + dto.categories.filter {
                it.typeId.isNotBlank() && it.typeName.isNotBlank()
            }
            dto.list.map { it.toVodItem(source, latency) } to cats
        }
    }

    suspend fun searchAllSources(
        sources: List<VideoSource>,
        keyword: String
    ): List<VodItem> = withContext(Dispatchers.IO) {
        val q = keyword.trim()
        if (q.isEmpty()) return@withContext emptyList()
        val encoded = URLEncoder.encode(q, "UTF-8")

        supervisorScope {
            sources.filter { it.enabled }.map { source ->
                async {
                    runCatching {
                        if (source.isMock || source.id == DemoMockSource.SOURCE_ID) {
                            DemoMockSource.search(q)
                        } else {
                            val base = source.apiUrl.trimEnd('/')
                            val (body, latency) = executeGet("$base?ac=videolist&wd=$encoded")
                            val dto = json.decodeFromString<CmsResponseDto>(body)
                            dto.list.map { it.toVodItem(source, latency) }
                        }
                    }.getOrDefault(emptyList())
                }
            }.awaitAll().flatten().sortedBy { it.latencyMs ?: Long.MAX_VALUE }
        }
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
