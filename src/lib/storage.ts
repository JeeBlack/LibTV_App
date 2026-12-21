import { FavoriteRecord, PlayerSettings, VideoSource, WatchHistoryRecord } from '../types';
import {
  INITIAL_FAVORITES,
  INITIAL_HISTORY,
  INITIAL_SEARCH_HISTORY,
  INITIAL_SETTINGS,
  INITIAL_SOURCES,
} from '../data/mockSource';

const KEYS = {
  sources: 'libreplay_sources_v2',
  history: 'libreplay_history_v2',
  favorites: 'libreplay_favorites_v2',
  searchHistory: 'libreplay_search_history_v2',
  settings: 'libreplay_settings_v2',
  activeSource: 'libreplay_active_source_v2',
};

function readJson<T>(key: string, fallback: T): T {
  try {
    const raw = window.localStorage.getItem(key);
    if (!raw) return fallback;
    return JSON.parse(raw) as T;
  } catch {
    return fallback;
  }
}

function writeJson<T>(key: string, value: T): void {
  try {
    window.localStorage.setItem(key, JSON.stringify(value));
  } catch {
    // 忽略隐私模式或配额溢出
  }
}

export const storage = {
  loadSources: (): VideoSource[] => {
    const data = readJson<VideoSource[]>(KEYS.sources, INITIAL_SOURCES);
    return Array.isArray(data) && data.length > 0 ? data : INITIAL_SOURCES;
  },
  saveSources: (sources: VideoSource[]) => writeJson(KEYS.sources, sources),

  loadActiveSourceId: (): string => readJson<string>(KEYS.activeSource, INITIAL_SOURCES[0].id),
  saveActiveSourceId: (id: string) => writeJson(KEYS.activeSource, id),

  loadHistory: (): WatchHistoryRecord[] => readJson<WatchHistoryRecord[]>(KEYS.history, INITIAL_HISTORY),
  saveHistory: (items: WatchHistoryRecord[]) => writeJson(KEYS.history, items),

  loadFavorites: (): FavoriteRecord[] => readJson<FavoriteRecord[]>(KEYS.favorites, INITIAL_FAVORITES),
  saveFavorites: (items: FavoriteRecord[]) => writeJson(KEYS.favorites, items),

  loadSearchHistory: (): string[] => readJson<string[]>(KEYS.searchHistory, INITIAL_SEARCH_HISTORY),
  saveSearchHistory: (items: string[]) => writeJson(KEYS.searchHistory, items),

  loadSettings: (): PlayerSettings => ({
    ...INITIAL_SETTINGS,
    ...readJson<Partial<PlayerSettings>>(KEYS.settings, {}),
  }),
  saveSettings: (settings: PlayerSettings) => writeJson(KEYS.settings, settings),
};
