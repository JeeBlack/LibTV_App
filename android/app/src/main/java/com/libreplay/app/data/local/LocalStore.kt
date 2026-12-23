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
        val raw = prefs.getString(KEY_SOURCES, null) ?: return DemoMockSource.defaultSources
        return runCatching {
            val list = json.decodeFromString<List<VideoSource>>(raw)
                .map { src ->
                    if ((src.isMock || src.id == DemoMockSource.SOURCE_ID) &&
                        src.name.startsWith("Demo Mock Source")
                    ) {
                        src.copy(name = DemoMockSource.defaultSource.name)
                    } else {
                        src
                    }
                }
            list.ifEmpty { DemoMockSource.defaultSources }
        }.getOrDefault(DemoMockSource.defaultSources)
    }

    fun saveSources(sources: List<VideoSource>) {
        prefs.edit().putString(KEY_SOURCES, json.encodeToString(sources)).apply()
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
        private const val KEY_ACTIVE_SOURCE = "active_source_id"
        private const val KEY_HISTORY = "watch_history_json"
        private const val KEY_FAVORITES = "favorites_json"
        private const val KEY_SEARCH_HISTORY = "search_history_json"
        private const val KEY_SETTINGS = "player_settings_json"
    }
}
