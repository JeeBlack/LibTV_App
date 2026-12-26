package com.libreplay.app.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class VideoSource(
    val id: String,
    val name: String,
    val apiUrl: String,
    val enabled: Boolean = true,
    val isMock: Boolean = false,
    val latencyMs: Long? = null,
    val status: String = "idle" // idle, testing, online, slow, timeout
)

@Serializable
data class PlayerSettings(
    val adFilterEnabled: Boolean = true,
    val autoPlayNext: Boolean = true,
    val defaultSpeed: Float = 1.0f,
    val skipIntroSec: Int = 90
)

@Serializable
data class CmsClass(
    @SerialName("type_id") val typeId: String = "",
    @SerialName("type_name") val typeName: String = "",
    @SerialName("type_pid") val typePid: String = ""
)

@Serializable
data class CmsVodDto(
    @SerialName("vod_id") val vodId: String = "",
    @SerialName("vod_name") val vodName: String = "",
    @SerialName("vod_pic") val vodPic: String = "",
    @SerialName("vod_remarks") val vodRemarks: String = "",
    @SerialName("type_id") val typeId: String = "",
    @SerialName("type_name") val typeName: String = "",
    @SerialName("vod_year") val vodYear: String = "",
    @SerialName("vod_area") val vodArea: String = "",
    @SerialName("vod_score") val vodScore: String = "",
    @SerialName("vod_actor") val vodActor: String = "",
    @SerialName("vod_director") val vodDirector: String = "",
    @SerialName("vod_content") val vodContent: String = "",
    @SerialName("vod_play_from") val vodPlayFrom: String = "",
    @SerialName("vod_play_url") val vodPlayUrl: String = ""
)

@Serializable
data class CmsResponseDto(
    val code: Int = 1,
    val msg: String = "",
    val page: String = "1",
    val pagecount: Int = 1,
    val total: Int = 0,
    @SerialName("class") val categories: List<CmsClass> = emptyList(),
    val list: List<CmsVodDto> = emptyList()
)

data class PlayEpisode(
    val title: String,
    val url: String,
    val isDirectStream: Boolean
)

data class PlayRoute(
    val name: String,
    val episodes: List<PlayEpisode>,
    val isDirectStream: Boolean
)

data class VodItem(
    val sourceId: String,
    val sourceName: String,
    val vodId: String,
    val vodName: String,
    val vodPic: String,
    val vodRemarks: String,
    val typeName: String,
    val vodYear: String,
    val vodArea: String,
    val vodScore: String = "",
    val vodActor: String = "",
    val vodDirector: String = "",
    val vodContent: String = "",
    val vodPlayFrom: String = "",
    val vodPlayUrl: String = "",
    val routes: List<PlayRoute> = emptyList(),
    val latencyMs: Long? = null
)

@Serializable
data class WatchHistoryEntry(
    val sourceId: String,
    val sourceName: String,
    val vodId: String,
    val vodName: String,
    val vodPic: String,
    val episodeIndex: Int = 0,
    val episodeTitle: String = "",
    val routeIndex: Int = 0,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val updatedAt: Long = System.currentTimeMillis()
)

@Serializable
data class FavoriteEntry(
    val sourceId: String,
    val sourceName: String,
    val vodId: String,
    val vodName: String,
    val vodPic: String,
    val vodRemarks: String = "",
    val vodYear: String = "",
    val vodScore: String = "",
    val savedAt: Long = System.currentTimeMillis()
)

data class SearchProgress(
    val completed: Int = 0,
    val failed: Int = 0,
    val total: Int = 0
)

fun normalizeScore(raw: String?): String {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) return ""
    val num = trimmed.toDoubleOrNull()
    return if (num != null && num <= 0.0) "" else trimmed
}

fun formatTimeMs(ms: Long, forceHours: Boolean = false): String {
    val safeSec = (ms.coerceAtLeast(0L) / 1000L)
    val h = safeSec / 3600L
    val m = (safeSec % 3600L) / 60L
    val s = safeSec % 60L
    return if (h > 0L || forceHours) {
        "%02d:%02d:%02d".format(h, m, s)
    } else {
        "%02d:%02d".format(m, s)
    }
}
