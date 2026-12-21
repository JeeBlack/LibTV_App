import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  AppScreen,
  CmsCategory,
  FavoriteRecord,
  PlayerSettings,
  VideoSource,
  VodSummary,
  WatchHistoryRecord,
} from './types';
import { DEMO_MOCK_SOURCE_ID, MOCK_CATEGORIES } from './data/mockSource';
import { fetchVodDetail, fetchVodList, pingSource } from './lib/cmsClient';
import { storage } from './lib/storage';
import { HomeScreen } from './components/HomeScreen';
import { SearchScreen } from './components/SearchScreen';
import { DetailPlayerScreen } from './components/DetailPlayerScreen';
import { SourceHubScreen } from './components/SourceHubScreen';
import { BottomNav, Toast } from './components/CommonUI';

export default function App() {
  const [sources, setSources] = useState<VideoSource[]>(() => storage.loadSources());
  const [activeSourceId, setActiveSourceId] = useState<string>(() => storage.loadActiveSourceId());
  const [history, setHistory] = useState<WatchHistoryRecord[]>(() => storage.loadHistory());
  const [favorites, setFavorites] = useState<FavoriteRecord[]>(() => storage.loadFavorites());
  const [searchHistory, setSearchHistory] = useState<string[]>(() => storage.loadSearchHistory());
  const [settings, setSettings] = useState<PlayerSettings>(() => storage.loadSettings());

  const [screen, setScreen] = useState<AppScreen>({ name: 'home' });
  const [previousTab, setPreviousTab] = useState<'home' | 'source-hub'>('home');

  // 首页状态
  const [categories, setCategories] = useState<CmsCategory[]>(MOCK_CATEGORIES);
  const [activeTypeId, setActiveTypeId] = useState<string>('');
  const [homeItems, setHomeItems] = useState<VodSummary[]>([]);
  const [homePage, setHomePage] = useState(1);
  const [hasMore, setHasMore] = useState(true);
  const [loadingHome, setLoadingHome] = useState(true);
  const [loadingMore, setLoadingMore] = useState(false);
  const [homeNotice, setHomeNotice] = useState<string | null>(null);

  // 详情页数据
  const [detailVod, setDetailVod] = useState<VodSummary | null>(null);
  const [loadingDetail, setLoadingDetail] = useState(false);

  // 测速与提示
  const [isPingingAll, setIsPingingAll] = useState(false);
  const [toastMsg, setToastMsg] = useState<string | null>(null);
  const toastTimerRef = useRef<number | null>(null);

  const showToast = useCallback((msg: string) => {
    setToastMsg(msg);
    if (toastTimerRef.current) window.clearTimeout(toastTimerRef.current);
    toastTimerRef.current = window.setTimeout(() => setToastMsg(null), 2400);
  }, []);

  // 持久化同步到 localStorage
  useEffect(() => storage.saveSources(sources), [sources]);
  useEffect(() => storage.saveActiveSourceId(activeSourceId), [activeSourceId]);
  useEffect(() => storage.saveHistory(history), [history]);
  useEffect(() => storage.saveFavorites(favorites), [favorites]);
  useEffect(() => storage.saveSearchHistory(searchHistory), [searchHistory]);
  useEffect(() => storage.saveSettings(settings), [settings]);

  const activeSource = useMemo(
    () => sources.find((s) => s.id === activeSourceId) || sources[0],
    [activeSourceId, sources]
  );

  // 加载首页列表
  const loadHome = useCallback(
    async (src: VideoSource, typeId: string, page = 1, append = false) => {
      if (!src) return;
      if (append) {
        setLoadingMore(true);
      } else {
        setLoadingHome(true);
        setHomeNotice(null);
      }

      const { items, categories: nextCats, notice } = await fetchVodList(src, typeId, page);
      setCategories(nextCats);
      if (notice) setHomeNotice(notice);

      if (append) {
        setHomeItems((prev) => {
          const existing = new Set(prev.map((x) => `${x.sourceId}-${x.vodId}`));
          return [...prev, ...items.filter((x) => !existing.has(`${x.sourceId}-${x.vodId}`))];
        });
        setHasMore(items.length > 0);
        setLoadingMore(false);
      } else {
        setHomeItems(items);
        setHasMore(items.length >= 4);
        setLoadingHome(false);
      }
      setHomePage(page);
    },
    []
  );

  useEffect(() => {
    if (activeSource) {
      loadHome(activeSource, activeTypeId, 1, false);
    }
  }, [activeSource?.id, activeTypeId, loadHome]);

  const handleLoadMore = useCallback(() => {
    if (!activeSource || loadingMore || !hasMore) return;
    loadHome(activeSource, activeTypeId, homePage + 1, true);
  }, [activeSource, activeTypeId, hasMore, homePage, loadHome, loadingMore]);

  const handleOpenDetail = useCallback(
    async (
      vodOrRef: { sourceId: string; vodId: string; vod?: VodSummary },
      opts?: { episode?: number; route?: number; positionMs?: number; fullscreen?: boolean }
    ) => {
      if (screen.name === 'home' || screen.name === 'source-hub') {
        setPreviousTab(screen.name);
      }

      // 若未显式指定集数，尝试从本地观看历史读取断点续播进度
      const savedRecord = history.find(
        (h) => h.sourceId === vodOrRef.sourceId && h.vodId === vodOrRef.vodId
      );

      setScreen({
        name: 'detail',
        sourceId: vodOrRef.sourceId,
        vodId: vodOrRef.vodId,
        initialEpisode: opts?.episode ?? savedRecord?.episodeIndex ?? 0,
        initialRoute: opts?.route ?? savedRecord?.routeIndex ?? 0,
        initialPositionMs: opts?.positionMs ?? savedRecord?.positionMs ?? 0,
        openFullscreen: opts?.fullscreen ?? false,
      });

      if (vodOrRef.vod && vodOrRef.vod.routes && vodOrRef.vod.routes.length > 0) {
        setDetailVod(vodOrRef.vod);
        setLoadingDetail(false);
        return;
      }

      setLoadingDetail(true);
      const src = sources.find((s) => s.id === vodOrRef.sourceId);
      const detail = await fetchVodDetail(src, vodOrRef.vodId);
      setDetailVod(detail || vodOrRef.vod || null);
      setLoadingDetail(false);
    },
    [history, screen.name, sources]
  );

  const handleToggleFavorite = useCallback(
    (fav: FavoriteRecord) => {
      setFavorites((prev) => {
        const exists = prev.some((f) => f.sourceId === fav.sourceId && f.vodId === fav.vodId);
        if (exists) {
          showToast('已取消收藏');
          return prev.filter((f) => !(f.sourceId === fav.sourceId && f.vodId === fav.vodId));
        }
        showToast('已加入收藏');
        return [fav, ...prev];
      });
    },
    [showToast]
  );

  const handleSaveProgress = useCallback((record: WatchHistoryRecord) => {
    setHistory((prev) => {
      const rest = prev.filter(
        (h) => !(h.sourceId === record.sourceId && h.vodId === record.vodId)
      );
      return [record, ...rest].slice(0, 30);
    });
  }, []);

  const handleSaveSearchHistory = useCallback((keyword: string) => {
    const q = keyword.trim();
    if (!q) return;
    setSearchHistory((prev) => [q, ...prev.filter((k) => k !== q)].slice(0, 12));
  }, []);

  const handleAddSources = useCallback(
    (newSources: VideoSource[]) => {
      setSources((prev) => {
        const existingUrls = new Set(prev.map((s) => s.apiUrl.toLowerCase()));
        const unique = newSources.filter((s) => !existingUrls.has(s.apiUrl.toLowerCase()));
        return [...prev, ...unique];
      });
    },
    []
  );

  const handleToggleSource = useCallback(
    (id: string, enabled: boolean) => {
      setSources((prev) => prev.map((s) => (s.id === id ? { ...s, enabled } : s)));
      showToast(enabled ? '已启用该数据源' : '已停用该数据源');
    },
    [showToast]
  );

  const handleDeleteSource = useCallback(
    (id: string) => {
      setSources((prev) => {
        if (prev.length <= 1) {
          showToast('至少需要保留一个数据源');
          return prev;
        }
        const next = prev.filter((s) => s.id !== id);
        if (activeSourceId === id && next[0]) {
          setActiveSourceId(next[0].id);
        }
        showToast('已删除数据源');
        return next;
      });
    },
    [activeSourceId, showToast]
  );

  const handlePingOne = useCallback(
    async (id: string) => {
      const target = sources.find((s) => s.id === id);
      if (!target) return;
      setSources((prev) =>
        prev.map((s) => (s.id === id ? { ...s, status: 'testing' } : s))
      );
      const res = await pingSource(target);
      setSources((prev) =>
        prev.map((s) =>
          s.id === id
            ? { ...s, latencyMs: res.latencyMs, status: res.status, lastChecked: '刚刚' }
            : s
        )
      );
      showToast(
        res.status === 'timeout'
          ? `${target.name} 连接超时`
          : `${target.name} 响应 ${res.latencyMs}ms`
      );
    },
    [showToast, sources]
  );

  const handlePingAll = useCallback(async () => {
    setIsPingingAll(true);
    setSources((prev) => prev.map((s) => ({ ...s, status: 'testing' })));
    await Promise.all(
      sources.map(async (src) => {
        const res = await pingSource(src);
        setSources((prev) =>
          prev.map((s) =>
            s.id === src.id
              ? { ...s, latencyMs: res.latencyMs, status: res.status, lastChecked: '刚刚' }
              : s
          )
        );
      })
    );
    setIsPingingAll(false);
    showToast('全部数据源测速完成');
  }, [showToast, sources]);

  const handleSwitchToMock = useCallback(() => {
    const mock = sources.find((s) => s.isMock || s.id === DEMO_MOCK_SOURCE_ID);
    if (mock) {
      setActiveSourceId(mock.id);
      setActiveTypeId('');
      showToast('已切回内置 Demo Mock Source');
    }
  }, [showToast, sources]);

  const isCurrentFavorite = useMemo(() => {
    if (screen.name !== 'detail' || !detailVod) return false;
    return favorites.some(
      (f) => f.sourceId === detailVod.sourceId && f.vodId === detailVod.vodId
    );
  }, [detailVod, favorites, screen.name]);

  return (
    <div className="min-h-screen bg-dark-surface text-dark-on-surface">
      {screen.name === 'home' && activeSource && (
        <HomeScreen
          sources={sources}
          activeSource={activeSource}
          onSelectSource={(id) => {
            setActiveSourceId(id);
            setActiveTypeId('');
            const target = sources.find((s) => s.id === id);
            if (target) showToast(`已切换主源：${target.name}`);
          }}
          categories={categories}
          activeTypeId={activeTypeId}
          onSelectCategory={setActiveTypeId}
          items={homeItems}
          loading={loadingHome}
          loadingMore={loadingMore}
          hasMore={hasMore}
          notice={homeNotice}
          onLoadMore={handleLoadMore}
          onOpenSearch={() => {
            setPreviousTab('home');
            setScreen({ name: 'search' });
          }}
          onOpenDetail={(vod, autoFullscreen) =>
            handleOpenDetail(
              { sourceId: vod.sourceId, vodId: vod.vodId, vod },
              { fullscreen: autoFullscreen }
            )
          }
          onSwitchToMock={handleSwitchToMock}
        />
      )}

      {screen.name === 'search' && (
        <SearchScreen
          sources={sources}
          searchHistory={searchHistory}
          onSaveSearchHistory={handleSaveSearchHistory}
          onClearSearchHistory={() => {
            setSearchHistory([]);
            showToast('已清空搜索历史');
          }}
          onBack={() =>
            setScreen(previousTab === 'home' ? { name: 'home' } : { name: 'source-hub' })
          }
          onOpenDetail={(vod) =>
            handleOpenDetail({ sourceId: vod.sourceId, vodId: vod.vodId, vod })
          }
        />
      )}

      {screen.name === 'source-hub' && (
        <SourceHubScreen
          sources={sources}
          history={history}
          favorites={favorites}
          settings={settings}
          onResumeHistory={(record) =>
            handleOpenDetail(
              { sourceId: record.sourceId, vodId: record.vodId },
              {
                episode: record.episodeIndex,
                route: record.routeIndex,
                positionMs: record.positionMs,
              }
            )
          }
          onClearHistory={() => {
            setHistory([]);
            showToast('已清空观看记录');
          }}
          onOpenFavorite={(fav) =>
            handleOpenDetail({ sourceId: fav.sourceId, vodId: fav.vodId })
          }
          onRemoveFavorite={(sourceId, vodId) => {
            setFavorites((prev) =>
              prev.filter((f) => !(f.sourceId === sourceId && f.vodId === vodId))
            );
            showToast('已移除收藏');
          }}
          onToggleSource={handleToggleSource}
          onAddSources={handleAddSources}
          onDeleteSource={handleDeleteSource}
          onPingAll={handlePingAll}
          onPingOne={handlePingOne}
          isPingingAll={isPingingAll}
          onUpdateSettings={(patch) => setSettings((prev) => ({ ...prev, ...patch }))}
          onToast={showToast}
        />
      )}

      {screen.name === 'detail' && (
        loadingDetail || !detailVod ? (
          <div className="min-h-screen bg-dark-surface flex flex-col items-center justify-center gap-3 p-6">
            <div className="w-10 h-10 rounded-full border-2 border-dark-primary/30 border-t-dark-primary animate-spin" />
            <p className="text-xs text-dark-on-surface-variant">正在解析影片详情与直链线路...</p>
            <button
              type="button"
              onClick={() =>
                setScreen(previousTab === 'home' ? { name: 'home' } : { name: 'source-hub' })
              }
              className="mt-2 px-4 py-1.5 rounded-full bg-dark-surface-container border border-dark-outline-variant text-xs text-dark-on-surface"
            >
              返回
            </button>
          </div>
        ) : (
          <DetailPlayerScreen
            key={`${detailVod.sourceId}-${detailVod.vodId}`}
            vod={detailVod}
            initialEpisode={screen.initialEpisode}
            initialRoute={screen.initialRoute}
            initialPositionMs={screen.initialPositionMs}
            initialFullscreen={screen.openFullscreen}
            isFavorite={isCurrentFavorite}
            settings={settings}
            onToggleFavorite={handleToggleFavorite}
            onSaveProgress={handleSaveProgress}
            onBack={() =>
              setScreen(previousTab === 'home' ? { name: 'home' } : { name: 'source-hub' })
            }
            onToast={showToast}
          />
        )
      )}

      {(screen.name === 'home' || screen.name === 'source-hub') && (
        <BottomNav
          activeTab={screen.name}
          onNavigate={(target) => {
            if (target === 'search') {
              setPreviousTab(screen.name as 'home' | 'source-hub');
              setScreen({ name: 'search' });
            } else {
              setScreen(target === 'home' ? { name: 'home' } : { name: 'source-hub' });
            }
          }}
        />
      )}

      <Toast message={toastMsg} />
    </div>
  );
}
