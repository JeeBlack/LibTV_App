import Foundation

public final class LocalStore {
    private let defaults: UserDefaults
    private let encoder = JSONEncoder()
    private let decoder = JSONDecoder()

    private enum Keys {
        static let sources = "custom_sources_json"
        static let activeSource = "active_source_id"
        static let history = "watch_history_json"
        static let favorites = "favorites_json"
        static let searchHistory = "search_history_json"
        static let settings = "player_settings_json"
    }

    public init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
    }

    public func loadSources() -> [VideoSource] {
        guard let data = defaults.data(forKey: Keys.sources),
              let decoded = try? decoder.decode([VideoSource].self, from: data),
              !decoded.isEmpty else {
            return [DemoMockSource.defaultSource]
        }
        return decoded
    }

    public func saveSources(_ sources: [VideoSource]) {
        if let data = try? encoder.encode(sources) {
            defaults.set(data, forKey: Keys.sources)
        }
    }

    public func loadActiveSourceId() -> String? {
        defaults.string(forKey: Keys.activeSource)
    }

    public func saveActiveSourceId(_ sourceId: String) {
        defaults.set(sourceId, forKey: Keys.activeSource)
    }

    public func loadHistory() -> [WatchHistoryEntry] {
        guard let data = defaults.data(forKey: Keys.history),
              let decoded = try? decoder.decode([WatchHistoryEntry].self, from: data) else {
            return []
        }
        return decoded
    }

    public func saveHistory(_ items: [WatchHistoryEntry]) {
        let trimmed = Array(items.prefix(30))
        if let data = try? encoder.encode(trimmed) {
            defaults.set(data, forKey: Keys.history)
        }
    }

    public func loadFavorites() -> [FavoriteEntry] {
        guard let data = defaults.data(forKey: Keys.favorites),
              let decoded = try? decoder.decode([FavoriteEntry].self, from: data) else {
            return []
        }
        return decoded
    }

    public func saveFavorites(_ items: [FavoriteEntry]) {
        if let data = try? encoder.encode(items) {
            defaults.set(data, forKey: Keys.favorites)
        }
    }

    public func loadSearchHistory() -> [String] {
        guard let data = defaults.data(forKey: Keys.searchHistory),
              let decoded = try? decoder.decode([String].self, from: data) else {
            return []
        }
        return decoded
    }

    public func saveSearchHistory(_ items: [String]) {
        let trimmed = Array(items.prefix(12))
        if let data = try? encoder.encode(trimmed) {
            defaults.set(data, forKey: Keys.searchHistory)
        }
    }

    public func loadSettings() -> PlayerSettings {
        guard let data = defaults.data(forKey: Keys.settings),
              let decoded = try? decoder.decode(PlayerSettings.self, from: data) else {
            return PlayerSettings()
        }
        return decoded
    }

    public func saveSettings(_ settings: PlayerSettings) {
        if let data = try? encoder.encode(settings) {
            defaults.set(data, forKey: Keys.settings)
        }
    }
}
