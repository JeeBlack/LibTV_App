import React, { useEffect, useRef, useState } from 'react';
import { CmsCategory, VideoSource, VodSummary } from '../types';
import { BrandLogo, SafeImage } from './CommonUI';

interface HomeScreenProps {
  sources: VideoSource[];
  activeSource: VideoSource;
  onSelectSource: (id: string) => void;
  categories: CmsCategory[];
  activeTypeId: string;
  onSelectCategory: (typeId: string) => void;
  items: VodSummary[];
  loading: boolean;
  loadingMore: boolean;
  hasMore: boolean;
  notice?: string | null;
  onLoadMore: () => void;
  onOpenSearch: () => void;
  onOpenDetail: (vod: VodSummary, autoFullscreen?: boolean) => void;
  onSwitchToMock: () => void;
}

export const HomeScreen: React.FC<HomeScreenProps> = ({
  sources,
  activeSource,
  onSelectSource,
  categories,
  activeTypeId,
  onSelectCategory,
  items,
  loading,
  loadingMore,
  hasMore,
  notice,
  onLoadMore,
  onOpenSearch,
  onOpenDetail,
  onSwitchToMock,
}) => {
  const [dropdownOpen, setDropdownOpen] = useState(false);
  const dropdownRef = useRef<HTMLDivElement>(null);
  const sentinelRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const handler = (e: MouseEvent) => {
      if (dropdownRef.current && !dropdownRef.current.contains(e.target as Node)) {
        setDropdownOpen(false);
      }
    };
    document.addEventListener('mousedown', handler);
    return () => document.removeEventListener('mousedown', handler);
  }, []);

  useEffect(() => {
    const node = sentinelRef.current;
    if (!node || !hasMore || loading || loadingMore) return;
    const observer = new IntersectionObserver(
      (entries) => {
        if (entries[0]?.isIntersecting) {
          onLoadMore();
        }
      },
      { rootMargin: '200px' }
    );
    observer.observe(node);
    return () => observer.disconnect();
  }, [hasMore, loading, loadingMore, onLoadMore]);

  const heroItem = items.find((i) => i.vodName.includes('沙丘')) || items[0];
  const gridItems = activeTypeId === '' && items.length > 1
    ? items.filter((i) => i.vodId !== heroItem?.vodId)
    : items;

  const shortSourceName = activeSource.name.replace(/（.*?）|\(.*?\)/g, '').trim();

  return (
    <div className="min-h-screen bg-dark-surface pb-28">
      {/* 顶部栏 */}
      <header className="sticky top-0 z-30 bg-dark-surface/85 backdrop-blur-md border-b border-dark-outline-variant/40">
        <div className="max-w-6xl mx-auto px-4 lg:px-8 h-14 flex items-center justify-between gap-3">
          <div className="flex items-center gap-2.5 min-w-0">
            <button
              type="button"
              onClick={() => onSelectCategory('')}
              className="flex items-center gap-2 shrink-0 whitespace-nowrap rounded-md focus-visible:ring-2 focus-visible:ring-dark-primary"
            >
              <BrandLogo className="w-7 h-7" />
              <span className="font-headline text-base text-dark-on-surface tracking-tight">
                LibrePlay
              </span>
            </button>

            {/* 数据源切换胶囊按钮 */}
            <div ref={dropdownRef} className="relative min-w-0">
              <button
                type="button"
                onClick={() => setDropdownOpen((v) => !v)}
                aria-expanded={dropdownOpen}
                aria-haspopup="listbox"
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-full bg-dark-surface-container text-dark-on-surface border border-dark-outline-variant hover:bg-dark-surface-container-high transition-colors duration-150 max-w-[190px] sm:max-w-[260px]"
              >
                <span
                  className={`w-2 h-2 rounded-full shrink-0 ${
                    activeSource.status === 'timeout'
                      ? 'bg-dark-error'
                      : activeSource.status === 'slow'
                      ? 'bg-status-warning'
                      : 'bg-status-online'
                  }`}
                  aria-hidden="true"
                />
                <span className="text-xs font-semibold truncate whitespace-nowrap">
                  {shortSourceName}
                </span>
                <span className="material-symbols-outlined text-[15px] text-dark-on-surface-variant shrink-0" aria-hidden="true">
                  expand_more
                </span>
              </button>

              {dropdownOpen && (
                <div
                  role="listbox"
                  aria-label="选择主数据源"
                  className="absolute left-0 mt-2 w-72 rounded-xl bg-dark-surface-container-high border border-dark-outline-variant shadow-2xl shadow-black/50 p-1.5 z-50 animate-sheet-up"
                >
                  <div className="px-3 py-1.5 text-[11px] font-medium text-dark-on-surface-variant">
                    切换主数据源
                  </div>
                  {sources.map((src) => {
                    const isSelected = src.id === activeSource.id;
                    return (
                      <button
                        key={src.id}
                        type="button"
                        role="option"
                        aria-selected={isSelected}
                        onClick={() => {
                          onSelectSource(src.id);
                          setDropdownOpen(false);
                        }}
                        className={`w-full flex items-center justify-between gap-2 px-3 py-2.5 rounded-lg text-left transition-colors ${
                          isSelected
                            ? 'bg-dark-primary/20 text-dark-on-surface'
                            : 'text-dark-on-surface-variant hover:bg-dark-surface-container-highest hover:text-dark-on-surface'
                        }`}
                      >
                        <div className="min-w-0">
                          <div className="text-xs font-semibold text-dark-on-surface truncate">
                            {src.name}
                          </div>
                          <div className="text-[11px] font-mono text-dark-on-surface-variant truncate mt-0.5">
                            {src.apiUrl}
                          </div>
                        </div>
                        <div className="flex items-center gap-1.5 shrink-0">
                          {src.latencyMs != null && (
                            <span className="text-[11px] font-mono tabular-nums text-status-online">
                              {src.latencyMs}ms
                            </span>
                          )}
                          {isSelected && (
                            <span className="material-symbols-outlined text-[16px] text-dark-primary" aria-hidden="true">
                              check
                            </span>
                          )}
                        </div>
                      </button>
                    );
                  })}
                </div>
              )}
            </div>
          </div>

          <button
            type="button"
            onClick={onOpenSearch}
            aria-label="搜索影视"
            className="inline-flex items-center justify-center w-10 h-10 rounded-full bg-dark-surface-container text-dark-on-surface border border-dark-outline-variant hover:bg-dark-surface-container-high active:scale-95 transition-all shrink-0"
          >
            <span className="material-symbols-outlined text-[18px]" aria-hidden="true">
              search
            </span>
          </button>
        </div>
      </header>

      <main className="max-w-6xl mx-auto px-4 lg:px-8 pt-3 flex flex-col gap-5">
        {/* 分类横向胶囊栏 */}
        <nav aria-label="影视分类" className="flex items-center gap-2 overflow-x-auto no-scrollbar py-0.5">
          {categories.map((cat) => {
            const active = activeTypeId === cat.type_id;
            return (
              <button
                key={cat.type_id || 'latest'}
                type="button"
                aria-pressed={active}
                onClick={() => onSelectCategory(cat.type_id)}
                className={`shrink-0 px-4 py-1.5 rounded-full text-sm font-semibold whitespace-nowrap transition-colors duration-150 ${
                  active
                    ? 'bg-dark-primary text-dark-on-primary'
                    : 'bg-dark-surface-container text-dark-on-surface-variant border border-dark-outline-variant hover:text-dark-on-surface hover:bg-dark-surface-container-high'
                }`}
              >
                {cat.type_name}
              </button>
            );
          })}
        </nav>

        {/* CORS 提示（仅外部真实源直连失败时显示） */}
        {notice && (
          <div className="p-4 rounded-xl bg-dark-surface-container border border-status-warning/40 flex flex-col sm:flex-row sm:items-center justify-between gap-3">
            <p className="text-xs text-dark-on-surface leading-relaxed">{notice}</p>
            <button
              type="button"
              onClick={onSwitchToMock}
              className="shrink-0 px-3.5 py-2 rounded-full bg-dark-primary text-dark-on-primary text-xs font-semibold whitespace-nowrap"
            >
              切回演示源
            </button>
          </div>
        )}

        {/* 焦点横幅：16:9 宽幅推荐 */}
        {!loading && heroItem && activeTypeId === '' && (
          <section aria-label="焦点推荐">
            <div
              onClick={() => onOpenDetail(heroItem, false)}
              role="button"
              tabIndex={0}
              onKeyDown={(e) => {
                if (e.key === 'Enter' || e.key === ' ') {
                  e.preventDefault();
                  onOpenDetail(heroItem, false);
                }
              }}
              className="relative w-full aspect-video lg:aspect-[21/9] rounded-2xl overflow-hidden bg-dark-surface-container border border-dark-outline-variant group cursor-pointer"
            >
              <SafeImage
                src={heroItem.vodStill || heroItem.vodPic}
                alt={heroItem.vodName}
                fallbackTitle={heroItem.vodName}
                className="w-full h-full object-cover transition-transform duration-300 group-hover:scale-[1.02]"
              />
              <div className="absolute inset-0 bg-gradient-to-t from-dark-surface via-dark-surface/40 to-transparent" />
              <div className="absolute inset-x-0 bottom-0 p-4 lg:p-7 flex items-end justify-between gap-4">
                <div className="flex flex-col gap-1 min-w-0">
                  <h1 className="font-headline text-xl lg:text-3xl text-dark-on-surface">
                    {heroItem.vodName}
                  </h1>
                  <p className="text-xs lg:text-sm text-dark-on-surface-variant tabular-nums">
                    {heroItem.vodYear} · {heroItem.typeName}
                    {heroItem.vodArea ? ` · ${heroItem.vodArea}` : ''}
                    {heroItem.vodScore ? ` · ${heroItem.vodScore} 分` : ''}
                  </p>
                </div>
                <button
                  type="button"
                  onClick={(e) => {
                    e.stopPropagation();
                    onOpenDetail(heroItem, false);
                  }}
                  className="shrink-0 inline-flex items-center gap-1.5 px-4 py-2 rounded-full bg-dark-surface-container/85 backdrop-blur-md text-dark-on-surface border border-dark-outline-variant hover:bg-dark-surface-container-high active:scale-95 transition-all whitespace-nowrap"
                >
                  <span
                    className="material-symbols-outlined text-[18px] text-dark-primary ms-filled"
                    aria-hidden="true"
                  >
                    play_arrow
                  </span>
                  <span className="text-sm font-semibold">立即播放</span>
                </button>
              </div>
            </div>
          </section>
        )}

        {/* 主体网格：3 列对齐竖版海报（桌面端扩展为 5/6 列） */}
        <section aria-label="热门发现" className="flex flex-col gap-3">
          <div className="flex items-center justify-between gap-2">
            <h2 className="font-headline text-base text-dark-on-surface">
              {activeTypeId === ''
                ? '正在热播'
                : categories.find((c) => c.type_id === activeTypeId)?.type_name || '影片列表'}
            </h2>
            <span className="text-xs text-dark-on-surface-variant truncate">
              {shortSourceName} · 共 {gridItems.length} 部
            </span>
          </div>

          {loading ? (
            <div className="grid grid-cols-3 sm:grid-cols-4 md:grid-cols-5 lg:grid-cols-6 gap-3 lg:gap-4">
              {Array.from({ length: 9 }).map((_, idx) => (
                <div key={idx} className="flex flex-col gap-1.5 animate-pulse">
                  <div className="aspect-[2/3] w-full rounded-xl bg-dark-surface-container-high" />
                  <div className="h-3.5 w-3/4 rounded bg-dark-surface-container-high" />
                </div>
              ))}
            </div>
          ) : gridItems.length === 0 ? (
            <div className="py-16 text-center rounded-2xl bg-dark-surface-container border border-dark-outline-variant flex flex-col items-center gap-3">
              <span className="material-symbols-outlined text-4xl text-dark-on-surface-variant" aria-hidden="true">
                video_library
              </span>
              <p className="text-sm text-dark-on-surface-variant">当前分类暂无影片数据</p>
            </div>
          ) : (
            <div className="grid grid-cols-3 sm:grid-cols-4 md:grid-cols-5 lg:grid-cols-6 gap-3 lg:gap-4 items-stretch">
              {gridItems.map((vod) => (
                <button
                  key={`${vod.sourceId}-${vod.vodId}`}
                  type="button"
                  onClick={() => onOpenDetail(vod, false)}
                  className="flex flex-col gap-1.5 text-left group min-w-0 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-dark-primary rounded-xl"
                >
                  <div className="relative aspect-[2/3] w-full rounded-xl overflow-hidden bg-dark-surface-container border border-dark-outline-variant">
                    <SafeImage
                      src={vod.vodPic}
                      alt={vod.vodName}
                      fallbackTitle={vod.vodName}
                      className="w-full h-full object-cover transition-transform duration-200 group-hover:scale-[1.04]"
                    />
                    {vod.vodRemarks && (
                      <span className="absolute top-1.5 right-1.5 px-1.5 py-0.5 rounded bg-dark-surface/80 backdrop-blur-md text-dark-on-surface text-[11px] font-semibold tabular-nums max-w-[90%] truncate">
                        {vod.vodRemarks}
                      </span>
                    )}
                    {vod.vodScore && (
                      <span className="absolute bottom-1.5 left-1.5 px-1.5 py-0.5 rounded bg-dark-surface/75 backdrop-blur-sm text-status-warning text-[11px] font-mono font-medium tabular-nums">
                        {vod.vodScore}
                      </span>
                    )}
                  </div>
                  <h3 className="text-xs font-medium text-dark-on-surface line-clamp-2 leading-snug group-hover:text-dark-primary transition-colors">
                    {vod.vodName}
                  </h3>
                </button>
              ))}
            </div>
          )}

          {/* 分页加载更多哨兵 */}
          <div ref={sentinelRef} className="pt-2 flex justify-center">
            {loadingMore ? (
              <span className="text-xs text-dark-on-surface-variant py-2">正在加载更多影片...</span>
            ) : hasMore && gridItems.length > 0 ? (
              <button
                type="button"
                onClick={onLoadMore}
                className="px-5 py-2 rounded-full bg-dark-surface-container border border-dark-outline-variant text-xs font-semibold text-dark-on-surface-variant hover:text-dark-on-surface hover:bg-dark-surface-container-high transition-colors"
              >
                加载更多
              </button>
            ) : gridItems.length > 0 ? (
              <span className="text-xs text-dark-on-surface-variant/70 py-2">已加载全部内容</span>
            ) : null}
          </div>
        </section>
      </main>
    </div>
  );
};
