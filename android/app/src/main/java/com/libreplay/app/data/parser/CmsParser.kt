package com.libreplay.app.data.parser

import com.libreplay.app.data.model.PlayEpisode
import com.libreplay.app.data.model.PlayRoute
import com.libreplay.app.data.model.VideoSource
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.util.UUID

object CmsParser {

    private val htmlTagRegex = Regex("<[^>]*>")
    private val lineBreakRegex = Regex("(?i)<br\\s*/?>|</p>")

    fun isDirectStream(url: String): Boolean {
        val lower = url.trim().lowercase()
        return lower.contains(".m3u8") || lower.contains(".mp4")
    }

    private fun isHtmlLink(url: String): Boolean {
        val lower = url.trim().lowercase()
        return lower.contains(".html") || lower.contains(".htm")
    }

    /**
     * 精准解析苹果 CMS V10 播放串：
     * 1) vod_play_from 用 $$$ 分隔线路名称
     * 2) vod_play_url 用 $$$ 分隔线路，内部用 # 分隔集数，每集用 $ 分隔标题和地址
     * 3) 若无 $ 且以 http 开头则标题记为 "正片"
     * 4) 优先筛选排序包含 .m3u8 / .mp4 的直链线路，纯 .html 链接排在末尾
     */
    fun parsePlayRoutes(vodPlayFrom: String?, vodPlayUrl: String?): List<PlayRoute> {
        if (vodPlayUrl.isNullOrBlank()) return emptyList()

        val routeNames = (vodPlayFrom ?: "").split("$$$").map { it.trim() }
        val routeGroups = vodPlayUrl.split("$$$").map { it.trim() }

        val parsedRoutes = mutableListOf<PlayRoute>()

        routeGroups.forEachIndexed { index, group ->
            if (group.isBlank()) return@forEachIndexed
            val episodes = mutableListOf<PlayEpisode>()

            group.split("#")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .forEach { rawEp ->
                    val dollarIdx = rawEp.indexOf('$')
                    if (dollarIdx != -1) {
                        val title = rawEp.substring(0, dollarIdx).trim()
                            .ifBlank { "第${episodes.size + 1}集" }
                        val url = rawEp.substring(dollarIdx + 1).trim()
                        if (url.startsWith("http://", ignoreCase = true) ||
                            url.startsWith("https://", ignoreCase = true)
                        ) {
                            episodes.add(
                                PlayEpisode(
                                    title = title,
                                    url = url,
                                    isDirectStream = isDirectStream(url)
                                )
                            )
                        }
                    } else if (rawEp.startsWith("http://", ignoreCase = true) ||
                        rawEp.startsWith("https://", ignoreCase = true)
                    ) {
                        episodes.add(
                            PlayEpisode(
                                title = "正片",
                                url = rawEp,
                                isDirectStream = isDirectStream(rawEp)
                            )
                        )
                    }
                }

            if (episodes.isEmpty()) return@forEachIndexed

            val hasDirect = episodes.any { it.isDirectStream }
            val allHtml = episodes.all { isHtmlLink(it.url) && !it.isDirectStream }
            val routeName = routeNames.getOrNull(index)?.takeIf { it.isNotBlank() }
                ?: "线路 ${index + 1}"

            val orderedEpisodes = if (hasDirect) {
                episodes.filter { it.isDirectStream } + episodes.filterNot { it.isDirectStream }
            } else {
                episodes
            }

            parsedRoutes.add(
                PlayRoute(
                    name = routeName,
                    episodes = orderedEpisodes,
                    isDirectStream = hasDirect && !allHtml
                )
            )
        }

        // 直链线路优先排列
        return parsedRoutes.sortedByDescending { it.isDirectStream }
    }

    fun stripHtml(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return raw
            .replace(lineBreakRegex, "\n")
            .replace(htmlTagRegex, "")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }

    /**
     * 批量解析 JSON 订阅源，兼容：
     * - [{"name":"站点A","api":"https://..."}]
     * - [{"name":"站点A","apiUrl":"https://..."}]
     * - {"sites":[{"name":"...","api":"..."}]}
     * - {"api_site":{"key":{"name":"...","api":"..."}}}
     */
    fun parseBatchSourcesJson(rawJson: String): Result<List<VideoSource>> {
        return runCatching {
            val element = Json.parseToJsonElement(rawJson.trim())
            val objects = mutableListOf<JsonObject>()

            when (element) {
                is JsonArray -> {
                    element.forEach { if (it is JsonObject) objects.add(it) }
                }
                is JsonObject -> {
                    val sites = element["sites"]
                    val apiSite = element["api_site"]
                    when {
                        sites is JsonArray -> sites.forEach { if (it is JsonObject) objects.add(it) }
                        apiSite is JsonObject -> apiSite.values.forEach { if (it is JsonObject) objects.add(it) }
                        else -> objects.add(element)
                    }
                }
                else -> error("无法识别的 JSON 根结构")
            }

            val parsed = objects.mapIndexedNotNull { idx, obj ->
                val name = obj["name"]?.jsonPrimitive?.contentOrNull
                    ?: obj["title"]?.jsonPrimitive?.contentOrNull
                    ?: "导入源 ${idx + 1}"
                val api = obj["api"]?.jsonPrimitive?.contentOrNull
                    ?: obj["apiUrl"]?.jsonPrimitive?.contentOrNull
                    ?: obj["url"]?.jsonPrimitive?.contentOrNull
                    ?: return@mapIndexedNotNull null
                val cleanUrl = api.trim().trimEnd('/')
                if (!cleanUrl.startsWith("http://", ignoreCase = true) &&
                    !cleanUrl.startsWith("https://", ignoreCase = true)
                ) {
                    return@mapIndexedNotNull null
                }
                val enabled = obj["enabled"]?.jsonPrimitive?.booleanOrNull ?: true
                VideoSource(
                    id = "custom_${UUID.randomUUID().toString().take(8)}",
                    name = name.trim(),
                    apiUrl = cleanUrl,
                    enabled = enabled,
                    isMock = false
                )
            }

            if (parsed.isEmpty()) error("未解析到包含有效 http/https api 地址的数据源")
            parsed
        }
    }
}
