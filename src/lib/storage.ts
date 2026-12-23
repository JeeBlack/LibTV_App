import { FavoriteRecord, PlayerSettings, VideoSource, WatchHistoryRecord } from '../types';
import {
  INITIAL_FAVORITES,
  INITIAL_HISTORY,
  INITIAL_SEARCH_HISTORY,
  INITIAL_SETTINGS,
  INITIAL_SOURCES,
} from '../data/mockSource';

const KEYS = {
  sources: 'libreplay_sources_v3',
  legacySources: 'libreplay_sources_v2',
  history: 'libreplay_history_v2',
  favorites: 'libreplay_favorites_v2',
  searchHistory: 'libreplay_search_history_v2',
  settings: 'libreplay_settings_v2',
  activeSource: 'libreplay_active_source_v2',
};

const LEGACY_REMOVED_IDS = new Set(['ffzy', 'lzzy']);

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
    const normalizeMockName = (list: VideoSource[]) =>
      list.map((s) =>
        (s.isMock || s.id === INITIAL_SOURCES[0].id) && s.name.startsWith('Demo Mock Source')
          ? { ...s, name: INITIAL_SOURCES[0].name }
          : s
      );

    const v3 = readJson<VideoSource[] | null>(KEYS.sources, null);
    if (Array.isArray(v3) && v3.length > 0) return normalizeMockName(v3);

    // 从 v2 平滑迁移：保留用户手动新增的自定义源，替换为新版实测默认源
    const legacy = readJson<VideoSource[] | null>(KEYS.legacySources, null);
    if (Array.isArray(legacy) && legacy.length > 0) {
      const defaultUrls = new Set(INITIAL_SOURCES.map((s) => s.apiUrl.toLowerCase()));
      const userCustom = legacy.filter(
        (s) =>
          !s.isMock &&
          !LEGACY_REMOVED_IDS.has(s.id) &&
          !defaultUrls.has(s.apiUrl.toLowerCase())
      );
      const merged = [...INITIAL_SOURCES, ...userCustom];
      writeJson(KEYS.sources, merged);
      return merged;
    }
    return INITIAL_SOURCES;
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
