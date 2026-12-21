import React, { useState } from 'react';
import { FavoriteRecord, PlayerSettings, VideoSource, WatchHistoryRecord } from '../types';
import { formatTimeMs, isValidHttpUrl, normalizeApiUrl, parseImportedSourcesJson } from '../lib/cmsParser';
import { SAMPLE_IMPORT_JSON } from '../data/mockSource';
import { SafeImage, SwitchToggle } from './CommonUI';

interface SourceHubScreenProps {
  sources: VideoSource[];
  history: WatchHistoryRecord[];
  favorites: FavoriteRecord[];
  settings: PlayerSettings;
  onResumeHistory: (record: WatchHistoryRecord) => void;
  onClearHistory: () => void;
  onOpenFavorite: (fav: FavoriteRecord) => void;
  onRemoveFavorite: (sourceId: string, vodId: string) => void;
  onToggleSource: (id: string, enabled: boolean) => void;
  onAddSources: (newSources: VideoSource[]) => void;
  onDeleteSource: (id: string) => void;
  onPingAll: () => void;
  onPingOne: (id: string) => void;
  isPingingAll: boolean;
  onUpdateSettings: (patch: Partial<PlayerSettings>) => void;
  onToast: (msg: string) => void;
}

export const SourceHubScreen: React.FC<SourceHubScreenProps> = ({
  sources,
  history,
  favorites,
  settings,
  onResumeHistory,
  onClearHistory,
  onOpenFavorite,
  onRemoveFavorite,
  onToggleSource,
  onAddSources,
  onDeleteSource,
  onPingAll,
  onPingOne,
  isPingingAll,
  onUpdateSettings,
  onToast,
}) => {
  const [importModalOpen, setImportModalOpen] = useState(false);
  const [addModalOpen, setAddModalOpen] = useState(false);
  const [settingsOpen, setSettingsOpen] = useState(false);

  const [jsonText, setJsonText] = useState('');
  const [importError, setImportError] = useState<string | null>(null);

  const [newName, setNewName] = useState('');
  const [newUrl, setNewUrl] = useState('');
  const [addError, setAddError] = useState<string | null>(null);

  const enabledCount = sources.filter((s) => s.enabled).length;

  const handleImportSubmit = () => {
    const res = parseImportedSourcesJson(jsonText);
    if (res.error) {
      setImportError(res.error);
      return;
    }
    onAddSources(res.sources);
    setImportModalOpen(false);
    setJsonText('');
    setImportError(null);
    onToast(`成功导入 ${res.sources.length} 个数据源`);
  };

  const handleAddSingleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    const name = newName.trim();
    const api = newUrl.trim();
    if (!name) {
      setAddError('请输入站点名称');
      return;
    }
    if (!isValidHttpUrl(api)) {
      setAddError('请输入有效的 http:// 或 https:// 接口地址');
      return;
    }
    onAddSources([
      {
        id: `custom-${Date.now()}`,
        name,
        apiUrl: normalizeApiUrl(api),
        enabled: true,
        isMock: false,
        latencyMs: null,
        lastChecked: '待测速',
      },
    ]);
    setAddModalOpen(false);
    setNewName('');
    setNewUrl('');
    setAddError(null);
    onToast(`已新增数据源：${name}`);
  };

  return (
    <div className="min-h-screen bg-dark-surface pb-28">
      {/* 顶部栏 */}
      <header className="sticky top-0 z-30 bg-dark-surface/85 backdrop-blur-md border-b border-dark-outline-variant/40">
        <div className="max-w-6xl mx-auto px-4 lg:px-8 py-3 flex items-center justify-between gap-3">
          <div className="flex items-center gap-2.5 min-w-0">
            <div className="w-9 h-9 rounded-full bg-dark-primary-container text-dark-on-primary-container flex items-center justify-center font-headline text-base shrink-0">
              L
            </div>
            <div className="flex flex-col min-w-0">
              <h1 className="font-headline text-base text-dark-on-surface truncate">
                我的 · Source Hub
              </h1>
              <p className="text-xs text-dark-on-surface-variant truncate">本地配置 · 无需登录</p>
            </div>
          </div>

          <button
            type="button"
            aria-label="播放器设置"
            onClick={() => setSettingsOpen(true)}
            className="inline-flex items-center justify-center w-10 h-10 rounded-full bg-dark-surface-container text-dark-on-surface border border-dark-outline-variant hover:bg-dark-surface-container-high shrink-0"
          >
            <span className="material-symbols-outlined text-[19px]" aria-hidden="true">
              settings
            </span>
          </button>
        </div>
      </header>

      <main className="max-w-6xl mx-auto px-4 lg:px-8 pt-5 flex flex-col gap-7">
        {/* 继续观看 */}
        <section aria-label="继续观看" className="flex flex-col gap-3">
          <div className="flex items-center justify-between">
            <h2 className="font-headline text-base text-dark-on-surface">继续观看</h2>
            {history.length > 0 && (
              <button
                type="button"
                onClick={onClearHistory}
                className="text-xs text-dark-on-surface-variant hover:text-dark-on-surface"
              >
                清空记录
              </button>
            )}
          </div>

          {history.length === 0 ? (
            <div className="p-6 rounded-xl bg-dark-surface-container border border-dark-outline-variant text-center text-xs text-dark-on-surface-variant">
              暂无观看记录，播放任意影片后将自动记录断点进度。
            </div>
          ) : (
            <div className="flex items-start gap-3 overflow-x-auto no-scrollbar pb-1">
              {history.map((item) => {
                const ratio =
                  item.durationMs > 0
                    ? Math.min(100, Math.max(4, (item.positionMs / item.durationMs) * 100))
                    : 15;
                return (
                  <button
                    key={`${item.sourceId}-${item.vodId}`}
                    type="button"
                    onClick={() => onResumeHistory(item)}
                    className="w-56 sm:w-64 shrink-0 flex flex-col gap-2 text-left group"
                  >
                    <div className="relative aspect-video w-full rounded-xl overflow-hidden bg-dark-surface-container border border-dark-outline-variant">
                      <SafeImage
                        src={item.vodStill || item.vodPic}
                        alt={item.vodName}
                        fallbackTitle={item.vodName}
                        className="w-full h-full object-cover transition-transform duration-200 group-hover:scale-[1.03]"
                      />
                      <div className="absolute inset-0 bg-gradient-to-t from-dark-surface/80 via-transparent to-transparent" />
                      <span className="absolute top-2 right-2 inline-flex items-center justify-center w-7 h-7 rounded-full bg-dark-surface/75 backdrop-blur-md text-dark-on-surface">
                        <span className="material-symbols-outlined text-[16px] ms-filled" aria-hidden="true">
                          play_arrow
                        </span>
                      </span>
                      <div className="absolute inset-x-0 bottom-0 h-1 bg-dark-surface-container-highest">
                        <div className="h-full bg-dark-primary" style={{ width: `${ratio}%` }} />
                      </div>
                    </div>
                    <p className="text-xs font-medium text-dark-on-surface tabular-nums truncate">
                      《{item.vodName}》· {item.episodeTitle} {formatTimeMs(item.positionMs)}
                    </p>
                  </button>
                );
              })}
            </div>
          )}
        </section>

        {/* 双栏主区：桌面端左收藏 + 右源管理 */}
        <div className="grid grid-cols-1 lg:grid-cols-[minmax(0,1fr)_minmax(0,1.25fr)] gap-7">
          {/* 我的收藏 */}
          <section aria-label="我的收藏" className="flex flex-col gap-3">
            <div className="flex items-center justify-between">
              <h2 className="font-headline text-base text-dark-on-surface">我的收藏</h2>
              <span className="font-mono text-xs text-dark-on-surface-variant tabular-nums">
                {favorites.length} 部
              </span>
            </div>

            {favorites.length === 0 ? (
              <div className="p-6 rounded-xl bg-dark-surface-container border border-dark-outline-variant text-center text-xs text-dark-on-surface-variant">
                暂无收藏影片，在详情页点击星标即可加入收藏。
              </div>
            ) : (
              <div className="grid grid-cols-3 sm:grid-cols-4 lg:grid-cols-3 gap-3">
                {favorites.map((fav) => (
                  <div key={`${fav.sourceId}-${fav.vodId}`} className="flex flex-col gap-1.5 group relative">
                    <button
                      type="button"
                      onClick={() => onOpenFavorite(fav)}
                      className="relative aspect-[2/3] w-full rounded-xl overflow-hidden bg-dark-surface-container border border-dark-outline-variant text-left"
                    >
                      <SafeImage
                        src={fav.vodPic}
                        alt={fav.vodName}
                        fallbackTitle={fav.vodName}
                        className="w-full h-full object-cover transition-transform duration-200 group-hover:scale-[1.03]"
                      />
                      {fav.vodRemarks && (
                        <span className="absolute top-1.5 right-1.5 px-1.5 py-0.5 rounded bg-dark-surface/80 text-[10px] font-semibold text-dark-on-surface">
                          {fav.vodRemarks}
                        </span>
                      )}
                    </button>
                    <div className="flex items-center justify-between gap-1">
                      <span className="text-xs text-dark-on-surface truncate">{fav.vodName}</span>
                      <button
                        type="button"
                        aria-label={`取消收藏 ${fav.vodName}`}
                        onClick={() => onRemoveFavorite(fav.sourceId, fav.vodId)}
                        className="text-dark-on-surface-variant hover:text-dark-error shrink-0"
                      >
                        <span className="material-symbols-outlined text-[15px]" aria-hidden="true">
                          close
                        </span>
                      </button>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </section>

          {/* 数据源管理中心 */}
          <section aria-label="视频源管理" className="flex flex-col gap-3.5">
            <div className="flex items-center justify-between">
              <h2 className="font-headline text-base text-dark-on-surface">视频源管理</h2>
              <span className="font-mono text-xs text-dark-on-surface-variant tabular-nums">
                {enabledCount}/{sources.length} 已启用
              </span>
            </div>

            {/* 顶部操作按钮 */}
            <div className="grid grid-cols-3 gap-2">
              <button
                type="button"
                onClick={() => setAddModalOpen(true)}
                className="inline-flex items-center justify-center gap-1 px-2.5 py-2.5 rounded-full bg-dark-surface-container-high border border-dark-outline-variant text-dark-on-surface text-xs font-semibold hover:bg-dark-surface-container-highest whitespace-nowrap"
              >
                <span className="material-symbols-outlined text-[15px]" aria-hidden="true">
                  add
                </span>
                <span>新增源</span>
              </button>

              <button
                type="button"
                onClick={() => setImportModalOpen(true)}
                className="inline-flex items-center justify-center gap-1 px-2.5 py-2.5 rounded-full bg-dark-primary text-dark-on-primary text-xs font-semibold hover:opacity-90 active:scale-95 transition-transform whitespace-nowrap"
              >
                <span>导入 JSON</span>
              </button>

              <button
                type="button"
                disabled={isPingingAll}
                onClick={onPingAll}
                className="inline-flex items-center justify-center gap-1 px-2.5 py-2.5 rounded-full bg-dark-surface-container-high text-dark-on-surface border border-dark-outline-variant text-xs font-semibold hover:bg-dark-surface-container-highest disabled:opacity-60 whitespace-nowrap"
              >
                <span
                  className={`material-symbols-outlined text-[15px] text-dark-secondary ${
                    isPingingAll ? 'animate-spin' : ''
                  }`}
                  aria-hidden="true"
                >
                  {isPingingAll ? 'progress_activity' : 'speed'}
                </span>
                <span>{isPingingAll ? '测速中' : '全部测速'}</span>
              </button>
            </div>

            {/* 智能过滤开关 */}
            <div className="flex items-center justify-between gap-3 p-3.5 rounded-xl bg-dark-surface-container border border-dark-outline-variant">
              <div className="flex items-center gap-2.5 min-w-0">
                <span className="material-symbols-outlined text-[18px] text-dark-secondary shrink-0" aria-hidden="true">
                  shield
                </span>
                <span className="text-xs sm:text-sm text-dark-on-surface truncate">
                  智能过滤 M3U8 插播广告（{settings.adFilterEnabled ? '已开启' : '已关闭'}）
                </span>
              </div>
              <SwitchToggle
                checked={settings.adFilterEnabled}
                onChange={(val) => onUpdateSettings({ adFilterEnabled: val })}
                label="智能过滤 M3U8 插播广告"
              />
            </div>

            {/* 已配置源列表 */}
            <div className="flex flex-col gap-2.5">
              {sources.map((src) => {
                const statusBadge =
                  src.status === 'testing'
                    ? { text: '测速中...', cls: 'bg-dark-surface-container-highest text-dark-on-surface-variant' }
                    : src.status === 'timeout'
                    ? { text: '超时失效', cls: 'bg-dark-error-container text-dark-on-error-container' }
                    : src.status === 'slow'
                    ? {
                        text: `${src.latencyMs ?? 240}ms 较慢`,
                        cls: 'bg-status-warning/15 text-status-warning',
                      }
                    : src.latencyMs != null
                    ? {
                        text: `${src.latencyMs}ms 正常`,
                        cls: 'bg-status-online/15 text-status-online',
                      }
                    : { text: '待测速', cls: 'bg-dark-surface-container-highest text-dark-on-surface-variant' };

                return (
                  <div
                    key={src.id}
                    className="p-3.5 rounded-xl bg-dark-surface-container border border-dark-outline-variant flex items-center justify-between gap-3"
                  >
                    <div className="flex flex-col gap-0.5 min-w-0">
                      <span className="font-title text-sm text-dark-on-surface truncate">
                        {src.name}
                      </span>
                      <span className="font-mono text-[11px] text-dark-on-surface-variant truncate">
                        {src.apiUrl}
                      </span>
                    </div>

                    <div className="flex items-center gap-2 shrink-0">
                      <button
                        type="button"
                        onClick={() => onPingOne(src.id)}
                        title="点击重新测速"
                        className={`px-2 py-0.5 rounded font-mono text-[11px] tabular-nums whitespace-nowrap ${statusBadge.cls}`}
                      >
                        {statusBadge.text}
                      </button>

                      <SwitchToggle
                        checked={src.enabled}
                        onChange={(checked) => onToggleSource(src.id, checked)}
                        label={`启用 ${src.name}`}
                      />

                      <button
                        type="button"
                        aria-label={`删除 ${src.name}`}
                        onClick={() => onDeleteSource(src.id)}
                        className="inline-flex items-center justify-center w-7 h-7 rounded-full text-dark-on-surface-variant hover:text-dark-error hover:bg-dark-surface-container-high transition-colors"
                      >
                        <span className="material-symbols-outlined text-[16px]" aria-hidden="true">
                          delete
                        </span>
                      </button>
                    </div>
                  </div>
                );
              })}
            </div>
          </section>
        </div>
      </main>

      {/* 弹窗 1：手动新增单个源 */}
      {addModalOpen && (
        <div
          role="dialog"
          aria-modal="true"
          aria-label="新增数据源"
          className="fixed inset-0 z-50 bg-black/70 backdrop-blur-sm flex items-end sm:items-center justify-center p-4"
          onClick={() => setAddModalOpen(false)}
        >
          <form
            onSubmit={handleAddSingleSubmit}
            onClick={(e) => e.stopPropagation()}
            className="w-full max-w-md rounded-2xl bg-dark-surface-container border border-dark-outline-variant p-5 flex flex-col gap-4 animate-sheet-up"
          >
            <div className="flex items-center justify-between">
              <h3 className="font-headline text-base text-dark-on-surface">新增 CMS 数据源</h3>
              <button
                type="button"
                aria-label="关闭"
                onClick={() => setAddModalOpen(false)}
                className="w-8 h-8 rounded-full bg-dark-surface-container-high flex items-center justify-center text-dark-on-surface-variant hover:text-dark-on-surface"
              >
                <span className="material-symbols-outlined text-[18px]" aria-hidden="true">close</span>
              </button>
            </div>

            <div className="flex flex-col gap-3">
              <label className="flex flex-col gap-1.5 text-xs text-dark-on-surface-variant">
                <span>站点名称</span>
                <input
                  type="text"
                  value={newName}
                  onChange={(e) => {
                    setNewName(e.target.value);
                    setAddError(null);
                  }}
                  placeholder="例如：非凡资源站"
                  className="px-3 py-2.5 rounded-xl bg-dark-surface-container-lowest border border-dark-outline-variant text-sm text-dark-on-surface focus:border-dark-primary focus:outline-none"
                />
              </label>

              <label className="flex flex-col gap-1.5 text-xs text-dark-on-surface-variant">
                <span>接口地址（兼容苹果 CMS V10 JSON）</span>
                <input
                  type="url"
                  value={newUrl}
                  onChange={(e) => {
                    setNewUrl(e.target.value);
                    setAddError(null);
                  }}
                  placeholder="https://example.com/api.php/provide/vod/"
                  className="px-3 py-2.5 rounded-xl bg-dark-surface-container-lowest border border-dark-outline-variant font-mono text-xs text-dark-on-surface focus:border-dark-primary focus:outline-none"
                />
              </label>
            </div>

            {addError && <p className="text-xs text-dark-error">{addError}</p>}

            <div className="flex items-center justify-end gap-2">
              <button
                type="button"
                onClick={() => setAddModalOpen(false)}
                className="px-4 py-2 rounded-full bg-dark-surface-container-high text-xs font-semibold text-dark-on-surface"
              >
                取消
              </button>
              <button
                type="submit"
                className="px-5 py-2 rounded-full bg-dark-primary text-dark-on-primary text-xs font-semibold"
              >
                保存并启用
              </button>
            </div>
          </form>
        </div>
      )}

      {/* 弹窗 2：批量 JSON 导入 */}
      {importModalOpen && (
        <div
          role="dialog"
          aria-modal="true"
          aria-label="批量导入 JSON 订阅源"
          className="fixed inset-0 z-50 bg-black/70 backdrop-blur-sm flex items-end sm:items-center justify-center p-4"
          onClick={() => setImportModalOpen(false)}
        >
          <div
            onClick={(e) => e.stopPropagation()}
            className="w-full max-w-lg rounded-2xl bg-dark-surface-container border border-dark-outline-variant p-5 flex flex-col gap-4 animate-sheet-up"
          >
            <div className="flex items-center justify-between">
              <h3 className="font-headline text-base text-dark-on-surface">批量导入 JSON 订阅源</h3>
              <button
                type="button"
                aria-label="关闭"
                onClick={() => setImportModalOpen(false)}
                className="w-8 h-8 rounded-full bg-dark-surface-container-high flex items-center justify-center text-dark-on-surface-variant hover:text-dark-on-surface"
              >
                <span className="material-symbols-outlined text-[18px]" aria-hidden="true">close</span>
              </button>
            </div>

            <div className="flex items-center justify-between text-xs text-dark-on-surface-variant">
              <span>支持数组 `[{"{"}name, api{"}"}]` 或 LibreTV `sites` 结构</span>
              <button
                type="button"
                onClick={() => {
                  setJsonText(SAMPLE_IMPORT_JSON);
                  setImportError(null);
                }}
                className="text-dark-secondary font-semibold hover:underline shrink-0 ml-2"
              >
                填入示例 JSON
              </button>
            </div>

            <textarea
              rows={7}
              value={jsonText}
              onChange={(e) => {
                setJsonText(e.target.value);
                setImportError(null);
              }}
              placeholder={SAMPLE_IMPORT_JSON}
              className="w-full rounded-xl bg-dark-surface-container-lowest border border-dark-outline-variant p-3 font-mono text-xs text-dark-on-surface focus:border-dark-primary focus:outline-none resize-none"
            />

            {importError && <p className="text-xs text-dark-error">{importError}</p>}

            <div className="flex items-center justify-end gap-2">
              <button
                type="button"
                onClick={() => setImportModalOpen(false)}
                className="px-4 py-2 rounded-full bg-dark-surface-container-high text-xs font-semibold text-dark-on-surface"
              >
                取消
              </button>
              <button
                type="button"
                onClick={handleImportSubmit}
                className="px-5 py-2 rounded-full bg-dark-primary text-dark-on-primary text-xs font-semibold"
              >
                解析并入库
              </button>
            </div>
          </div>
        </div>
      )}

      {/* 弹窗 3：播放器偏好设置 */}
      {settingsOpen && (
        <div
          role="dialog"
          aria-modal="true"
          aria-label="播放器设置"
          className="fixed inset-0 z-50 bg-black/70 backdrop-blur-sm flex items-end sm:items-center justify-center p-4"
          onClick={() => setSettingsOpen(false)}
        >
          <div
            onClick={(e) => e.stopPropagation()}
            className="w-full max-w-md rounded-2xl bg-dark-surface-container border border-dark-outline-variant p-5 flex flex-col gap-4 animate-sheet-up"
          >
            <div className="flex items-center justify-between">
              <h3 className="font-headline text-base text-dark-on-surface">播放器设置</h3>
              <button
                type="button"
                aria-label="关闭"
                onClick={() => setSettingsOpen(false)}
                className="w-8 h-8 rounded-full bg-dark-surface-container-high flex items-center justify-center text-dark-on-surface-variant hover:text-dark-on-surface"
              >
                <span className="material-symbols-outlined text-[18px]" aria-hidden="true">close</span>
              </button>
            </div>

            <div className="flex flex-col gap-3">
              <div className="flex items-center justify-between py-2 border-b border-dark-outline-variant/60">
                <div>
                  <div className="text-sm text-dark-on-surface">播放完毕自动连播下一集</div>
                  <div className="text-xs text-dark-on-surface-variant">剧集结束时无缝切换下一集</div>
                </div>
                <SwitchToggle
                  checked={settings.autoPlayNext}
                  onChange={(val) => onUpdateSettings({ autoPlayNext: val })}
                  label="自动连播下一集"
                />
              </div>

              <div className="flex items-center justify-between py-2 border-b border-dark-outline-variant/60">
                <div>
                  <div className="text-sm text-dark-on-surface">默认跳过片头时长</div>
                  <div className="text-xs text-dark-on-surface-variant">点击“跳过片头”按钮快进秒数</div>
                </div>
                <select
                  value={settings.skipIntroSec}
                  onChange={(e) => onUpdateSettings({ skipIntroSec: Number(e.target.value) })}
                  className="px-3 py-1.5 rounded-lg bg-dark-surface-container-high border border-dark-outline-variant text-xs font-mono text-dark-on-surface"
                >
                  <option value={60}>60 秒</option>
                  <option value={90}>90 秒</option>
                  <option value={120}>120 秒</option>
                </select>
              </div>

              <div className="flex items-center justify-between py-2">
                <div>
                  <div className="text-sm text-dark-on-surface">默认播放倍速</div>
                  <div className="text-xs text-dark-on-surface-variant">长按画面临时加速至 2.5x</div>
                </div>
                <select
                  value={settings.defaultSpeed}
                  onChange={(e) => onUpdateSettings({ defaultSpeed: Number(e.target.value) })}
                  className="px-3 py-1.5 rounded-lg bg-dark-surface-container-high border border-dark-outline-variant text-xs font-mono text-dark-on-surface"
                >
                  <option value={1}>1.0x</option>
                  <option value={1.25}>1.25x</option>
                  <option value={1.5}>1.5x</option>
                  <option value={2}>2.0x</option>
                </select>
              </div>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
