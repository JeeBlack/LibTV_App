package com.libreplay.app.data.local

import android.content.Context
import com.libreplay.app.data.mock.DemoMockSource
import com.libreplay.app.data.model.FavoriteEntry
import com.libreplay.app.data.model.PlayerSettings
import com.libreplay.app.data.model.VideoSource
import com.libreplay.app.data.model.WatchHistoryEntry
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class LocalStore(context: Context) {

    private val prefs = context.getSharedPreferences("libreplay_prefs", Context.MODE_PRIVATE)
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }

    fun loadSources(): List<VideoSource> {
        val savedVersion = prefs.getInt(KEY_SOURCES_VERSION, 0)
        val raw = prefs.getString(KEY_SOURCES, null)

        if (raw == null) {
            saveSources(DemoMockSource.defaultSources)
            return DemoMockSource.defaultSources
        }

        val parsed = runCatching {
            json.decodeFromString<List<VideoSource>>(raw)
        }.getOrNull().orEmpty()

        // 旧版本升级平滑迁移：补齐全部 15 个内置默认资源，保留用户此前手动导入的自定义源
        if (savedVersion < CURRENT_SOURCES_VERSION) {
            val defaultUrls = DemoMockSource.defaultSources
                .map { it.apiUrl.trim().trimEnd('/').lowercase() }
                .toSet()
            val userCustom = parsed.filter { src ->
                val cleanUrl = src.apiUrl.trim().trimEnd('/').lowercase()
                !src.isMock &&
                    src.id != DemoMockSource.SOURCE_ID &&
                    cleanUrl !in LEGACY_REPLACED_URLS &&
                    cleanUrl !in defaultUrls
            }
            val migrated = DemoMockSource.defaultSources + userCustom
            saveSources(migrated)
            return migrated
        }

        return parsed.ifEmpty { DemoMockSource.defaultSources }
    }

    fun saveSources(sources: List<VideoSource>) {
        prefs.edit()
            .putString(KEY_SOURCES, json.encodeToString(sources))
            .putInt(KEY_SOURCES_VERSION, CURRENT_SOURCES_VERSION)
            .apply()
    }

    fun loadActiveSourceId(): String? {
        return prefs.getString(KEY_ACTIVE_SOURCE, null)
    }

    fun saveActiveSourceId(sourceId: String) {
        prefs.edit().putString(KEY_ACTIVE_SOURCE, sourceId).apply()
    }

    fun loadHistory(): List<WatchHistoryEntry> {
        val raw = prefs.getString(KEY_HISTORY, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<WatchHistoryEntry>>(raw) }.getOrDefault(emptyList())
    }

    fun saveHistory(items: List<WatchHistoryEntry>) {
        prefs.edit().putString(KEY_HISTORY, json.encodeToString(items.take(30))).apply()
    }

    fun loadFavorites(): List<FavoriteEntry> {
        val raw = prefs.getString(KEY_FAVORITES, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<FavoriteEntry>>(raw) }.getOrDefault(emptyList())
    }

    fun saveFavorites(items: List<FavoriteEntry>) {
        prefs.edit().putString(KEY_FAVORITES, json.encodeToString(items)).apply()
    }

    fun loadSearchHistory(): List<String> {
        val raw = prefs.getString(KEY_SEARCH_HISTORY, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
    }

    fun saveSearchHistory(items: List<String>) {
        prefs.edit().putString(KEY_SEARCH_HISTORY, json.encodeToString(items.take(12))).apply()
    }

    fun loadSettings(): PlayerSettings {
        val raw = prefs.getString(KEY_SETTINGS, null) ?: return PlayerSettings()
        return runCatching { json.decodeFromString<PlayerSettings>(raw) }.getOrDefault(PlayerSettings())
    }

    fun saveSettings(settings: PlayerSettings) {
        prefs.edit().putString(KEY_SETTINGS, json.encodeToString(settings)).apply()
    }

    companion object {
        private const val KEY_SOURCES = "custom_sources_json"
        private const val KEY_SOURCES_VERSION = "sources_preset_version"
        private const val CURRENT_SOURCES_VERSION = 2
        private val LEGACY_REPLACED_URLS = setOf(
            "https://caiji.moduapi.cc/api.php/provide/vod"
        )
        private const val KEY_ACTIVE_SOURCE = "active_source_id"
        private const val KEY_HISTORY = "watch_history_json"
        private const val KEY_FAVORITES = "favorites_json"
        private const val KEY_SEARCH_HISTORY = "search_history_json"
        private const val KEY_SETTINGS = "player_settings_json"
    }
}
