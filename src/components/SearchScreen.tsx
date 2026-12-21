import React, { useEffect, useRef, useState } from 'react';
import { VideoSource, VodSummary } from '../types';
import { searchAllEnabledSources } from '../lib/cmsClient';
import { stripHtml } from '../lib/cmsParser';
import { SafeImage } from './CommonUI';

interface SearchScreenProps {
  sources: VideoSource[];
  searchHistory: string[];
  onSaveSearchHistory: (keyword: string) => void;
  onClearSearchHistory: () => void;
  onBack: () => void;
  onOpenDetail: (vod: VodSummary) => void;
}

export const SearchScreen: React.FC<SearchScreenProps> = ({
  sources,
  searchHistory,
  onSaveSearchHistory,
  onClearSearchHistory,
  onBack,
  onOpenDetail,
}) => {
  const [query, setQuery] = useState('');
  const [submittedQuery, setSubmittedQuery] = useState('');
  const [results, setResults] = useState<VodSummary[]>([]);
  const [searching, setSearching] = useState(false);
  const [progress, setProgress] = useState({ completed: 0, failed: 0, total: 0 });
  const inputRef = useRef<HTMLInputElement>(null);

  const enabledSources = sources.filter((s) => s.enabled);

  useEffect(() => {
    inputRef.current?.focus();
  }, []);

  const executeSearch = async (rawKeyword: string) => {
    const q = rawKeyword.trim();
    if (!q) return;
    setQuery(q);
    setSubmittedQuery(q);
    onSaveSearchHistory(q);
    setResults([]);
    setSearching(true);
    setProgress({ completed: 0, failed: 0, total: enabledSources.length });

    const { results: finalResults } = await searchAllEnabledSources(
      sources,
      q,
      (partial, completed, failed) => {
        setResults(partial);
        setProgress({ completed, failed, total: enabledSources.length });
      }
    );

    setResults(finalResults);
    setSearching(false);
  };

  return (
    <div className="min-h-screen bg-dark-surface pb-28">
      {/* 顶部激活态搜索输入框 */}
      <header className="sticky top-0 z-30 bg-dark-surface/90 backdrop-blur-md border-b border-dark-outline-variant/40">
        <div className="max-w-5xl mx-auto px-4 lg:px-8 py-3 flex items-center gap-3">
          <form
            role="search"
            onSubmit={(e) => {
              e.preventDefault();
              executeSearch(query);
            }}
            className="flex-1 flex items-center gap-2 px-3.5 py-2 rounded-full bg-dark-surface-container border border-dark-primary/80 focus-within:border-dark-primary"
          >
            <span className="material-symbols-outlined text-[18px] text-dark-primary shrink-0" aria-hidden="true">
              search
            </span>
            <input
              ref={inputRef}
              type="search"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              aria-label="搜索片名、演员或关键词"
              placeholder="输入片名聚合所有启用源..."
              className="w-full bg-transparent border-0 p-0 text-sm text-dark-on-surface placeholder:text-dark-on-surface-variant focus:outline-none focus:ring-0"
            />
            {query && (
              <button
                type="button"
                aria-label="清除搜索关键词"
                onClick={() => {
                  setQuery('');
                  setSubmittedQuery('');
                  setResults([]);
                  inputRef.current?.focus();
                }}
                className="inline-flex items-center justify-center w-6 h-6 rounded-full bg-dark-surface-container-high text-dark-on-surface-variant hover:text-dark-on-surface shrink-0"
              >
                <span className="material-symbols-outlined text-[14px]" aria-hidden="true">
                  close
                </span>
              </button>
            )}
          </form>

          <button
            type="button"
            onClick={onBack}
            className="shrink-0 text-sm font-semibold text-dark-on-surface-variant hover:text-dark-on-surface px-1 py-1.5 whitespace-nowrap"
          >
            取消
          </button>
        </div>
      </header>

      <main className="max-w-5xl mx-auto px-4 lg:px-8 pt-4 flex flex-col gap-5">
        {/* 搜索历史标签 */}
        {!submittedQuery && (
          <section aria-label="搜索历史" className="flex flex-col gap-3">
            <div className="flex items-center justify-between">
              <h2 className="font-headline text-sm text-dark-on-surface">本地搜索历史</h2>
              {searchHistory.length > 0 && (
                <button
                  type="button"
                  onClick={onClearSearchHistory}
                  className="text-xs text-dark-on-surface-variant hover:text-dark-on-surface"
                >
                  清空历史
                </button>
              )}
            </div>
            {searchHistory.length === 0 ? (
              <p className="text-xs text-dark-on-surface-variant">暂无搜索记录，输入关键词开始多源聚合搜索。</p>
            ) : (
              <div className="flex flex-wrap gap-2">
                {searchHistory.map((term) => (
                  <button
                    key={term}
                    type="button"
                    onClick={() => executeSearch(term)}
                    className="px-3.5 py-1.5 rounded-full bg-dark-surface-container border border-dark-outline-variant text-xs font-medium text-dark-on-surface hover:bg-dark-surface-container-high hover:border-dark-primary/60 transition-colors"
                  >
                    {term}
                  </button>
                ))}
              </div>
            )}

            <div className="mt-2 p-4 rounded-xl bg-dark-surface-container border border-dark-outline-variant flex items-start gap-3">
              <span className="material-symbols-outlined text-[20px] text-dark-secondary shrink-0 mt-0.5" aria-hidden="true">
                bolt
              </span>
              <div className="text-xs text-dark-on-surface-variant leading-relaxed">
                当前已启用 <span className="text-dark-on-surface font-semibold tabular-nums">{enabledSources.length}</span> 个数据源。点击搜索后将并发请求所有启用源（单源超时 8 秒互不阻塞），结果按延迟优先排列。
              </div>
            </div>
          </section>
        )}

        {/* 统计条 */}
        {submittedQuery && (
          <div className="flex items-center justify-between px-0.5">
            <p className="text-xs text-dark-on-surface-variant tabular-nums">
              {searching ? (
                <>
                  正在并发搜索 <span className="text-dark-on-surface font-semibold">{progress.completed + progress.failed}/{progress.total}</span> 个启用源，已聚合出 <span className="text-dark-secondary font-semibold">{results.length}</span> 条结果
                </>
              ) : (
                <>
                  已从 <span className="text-dark-on-surface font-semibold">{enabledSources.length}</span> 个启用源中聚合出 <span className="text-dark-secondary font-semibold">{results.length}</span> 条结果
                  {progress.failed > 0 && <span className="text-status-warning">（{progress.failed} 个源超时跳过）</span>}
                </>
              )}
            </p>
            <span className="inline-flex items-center gap-1 text-xs font-medium text-dark-on-surface-variant shrink-0">
              <span className="material-symbols-outlined text-[14px] text-status-online" aria-hidden="true">
                bolt
              </span>
              <span>按延迟排序</span>
            </span>
          </div>
        )}

        {/* 聚合搜索结果列表：左图右文横向大卡片 */}
        {submittedQuery && (
          <section aria-label="聚合搜索结果">
            {results.length === 0 && searching ? (
              <div className="grid grid-cols-1 lg:grid-cols-2 gap-3">
                {Array.from({ length: 4 }).map((_, idx) => (
                  <div key={idx} className="p-3 rounded-xl bg-dark-surface-container border border-dark-outline-variant flex gap-3.5 animate-pulse">
                    <div className="w-24 aspect-[2/3] rounded-lg bg-dark-surface-container-high shrink-0" />
                    <div className="flex-1 flex flex-col justify-between py-1">
                      <div className="flex flex-col gap-2">
                        <div className="h-4 w-2/3 rounded bg-dark-surface-container-high" />
                        <div className="h-3 w-1/2 rounded bg-dark-surface-container-high" />
                        <div className="h-3 w-full rounded bg-dark-surface-container-high" />
                      </div>
                      <div className="h-7 w-28 rounded-full bg-dark-surface-container-high self-end" />
                    </div>
                  </div>
                ))}
              </div>
            ) : results.length === 0 ? (
              <div className="py-16 rounded-2xl bg-dark-surface-container border border-dark-outline-variant text-center flex flex-col items-center gap-3">
                <span className="material-symbols-outlined text-4xl text-dark-on-surface-variant" aria-hidden="true">
                  search_off
                </span>
                <p className="text-sm text-dark-on-surface-variant">
                  未在当前启用源中找到「{submittedQuery}」相关影片
                </p>
                <div className="flex flex-wrap justify-center gap-2 mt-1">
                  {['庆余年', '沙丘', '星际穿越'].map((hint) => (
                    <button
                      key={hint}
                      type="button"
                      onClick={() => executeSearch(hint)}
                      className="px-3 py-1 rounded-full bg-dark-surface-container-high border border-dark-outline-variant text-xs text-dark-on-surface hover:border-dark-primary"
                    >
                      试试 {hint}
                    </button>
                  ))}
                </div>
              </div>
            ) : (
              <div className="grid grid-cols-1 lg:grid-cols-2 gap-3.5">
                {results.map((item) => {
                  const routeCount = item.routes?.length ?? 1;
                  const cleanSynopsis = stripHtml(item.vodContent);
                  return (
                    <article
                      key={`${item.sourceId}-${item.vodId}`}
                      onClick={() => onOpenDetail(item)}
                      className="p-3 rounded-xl bg-dark-surface-container border border-dark-outline-variant hover:border-dark-primary/60 transition-colors flex gap-3.5 items-stretch cursor-pointer"
                    >
                      <div className="w-24 shrink-0 aspect-[2/3] rounded-lg overflow-hidden bg-dark-surface-container-high border border-dark-outline-variant relative">
                        <SafeImage
                          src={item.vodPic}
                          alt={item.vodName}
                          fallbackTitle={item.vodName}
                          className="w-full h-full object-cover"
                        />
                        {item.vodRemarks && (
                          <span className="absolute top-1 right-1 px-1 py-0.5 rounded bg-dark-surface/80 text-[10px] font-semibold text-dark-on-surface">
                            {item.vodRemarks}
                          </span>
                        )}
                      </div>

                      <div className="flex-1 min-w-0 flex flex-col justify-between gap-2">
                        <div className="flex flex-col gap-1">
                          <div className="flex items-start justify-between gap-2">
                            <h2 className="font-title text-base text-dark-on-surface truncate">
                              {item.vodName}
                            </h2>
                            {item.vodScore && (
                              <span className="text-xs font-mono text-status-warning shrink-0 tabular-nums">
                                {item.vodScore}
                              </span>
                            )}
                          </div>
                          <p className="text-xs text-dark-on-surface-variant tabular-nums">
                            {item.vodYear} · {item.vodArea} · {item.typeName}
                          </p>
                          <p className="text-xs text-dark-on-surface-variant line-clamp-2 leading-relaxed">
                            {cleanSynopsis || '暂无简介'}
                          </p>
                        </div>

                        <div className="flex flex-wrap items-center justify-between gap-2 pt-1">
                          <span className="px-2 py-1 rounded bg-dark-primary-container text-dark-on-primary-container text-[11px] font-semibold tabular-nums truncate max-w-[200px]">
                            {item.sourceName} · {routeCount} 条线路
                            {item.latencyMs ? ` · ${item.latencyMs}ms` : ''}
                          </span>
                          <button
                            type="button"
                            onClick={(e) => {
                              e.stopPropagation();
                              onOpenDetail(item);
                            }}
                            className="shrink-0 px-3.5 py-1.5 rounded-full bg-dark-primary text-dark-on-primary text-xs font-semibold hover:opacity-90 active:scale-95 transition-transform whitespace-nowrap"
                          >
                            立即播放
                          </button>
                        </div>
                      </div>
                    </article>
                  );
                })}
              </div>
            )}
          </section>
        )}
      </main>
    </div>
  );
};
