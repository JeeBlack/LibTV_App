import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import Hls from 'hls.js';
import { FavoriteRecord, PlayerSettings, PlayRoute, VodSummary, WatchHistoryRecord } from '../types';
import { formatTimeMs, isDirectStreamUrl, stripHtml } from '../lib/cmsParser';
import { SafeImage } from './CommonUI';

interface DetailPlayerScreenProps {
  vod: VodSummary;
  initialEpisode?: number;
  initialRoute?: number;
  initialPositionMs?: number;
  initialFullscreen?: boolean;
  isFavorite: boolean;
  settings: PlayerSettings;
  onToggleFavorite: (fav: FavoriteRecord) => void;
  onSaveProgress: (record: WatchHistoryRecord) => void;
  onBack: () => void;
  onToast: (msg: string) => void;
}

const SPEED_OPTIONS = [0.75, 1.0, 1.25, 1.5, 2.0];

export const DetailPlayerScreen: React.FC<DetailPlayerScreenProps> = ({
  vod,
  initialEpisode = 0,
  initialRoute = 0,
  initialPositionMs = 0,
  initialFullscreen = false,
  isFavorite,
  settings,
  onToggleFavorite,
  onSaveProgress,
  onBack,
  onToast,
}) => {
  const routes: PlayRoute[] = useMemo(() => {
    if (vod.routes && vod.routes.length > 0) return vod.routes;
    return [];
  }, [vod.routes]);

  const safeInitialRoute = Math.min(initialRoute, Math.max(0, routes.length - 1));
  const [routeIndex, setRouteIndex] = useState(safeInitialRoute);
  const currentRoute = routes[routeIndex];
  const episodes = currentRoute?.episodes ?? [];

  const safeInitialEp = Math.min(initialEpisode, Math.max(0, episodes.length - 1));
  const [episodeIndex, setEpisodeIndex] = useState(safeInitialEp);
  const currentEpisode = episodes[episodeIndex];

  const [reverseOrder, setReverseOrder] = useState(false);
  const [synopsisExpanded, setSynopsisExpanded] = useState(false);
  const [isFullscreen, setIsFullscreen] = useState(initialFullscreen);
  const [isLocked, setIsLocked] = useState(false);
  const [hudVisible, setHudVisible] = useState(true);
  const [episodeDrawerOpen, setEpisodeDrawerOpen] = useState(false);
  const [routeDrawerOpen, setRouteDrawerOpen] = useState(false);
  const [speedMenuOpen, setSpeedMenuOpen] = useState(false);
  const [moreMenuOpen, setMoreMenuOpen] = useState(false);

  // 播放状态
  const videoRef = useRef<HTMLVideoElement>(null);
  const hlsRef = useRef<Hls | null>(null);
  const playerContainerRef = useRef<HTMLDivElement>(null);
  const pendingSeekRef = useRef<number>(initialPositionMs);
  const lastSavedRef = useRef<number>(0);

  const [isPlaying, setIsPlaying] = useState(false);
  const [isBuffering, setIsBuffering] = useState(true);
  const [playbackError, setPlaybackError] = useState<string | null>(null);
  const [currentTimeMs, setCurrentTimeMs] = useState(initialPositionMs);
  const [durationMs, setDurationMs] = useState(0);
  const [playbackSpeed, setPlaybackSpeed] = useState(settings.defaultSpeed || 1.0);
  const [isBoosting, setIsBoosting] = useState(false);
  const boostTimerRef = useRef<number | null>(null);
  const didLongPressRef = useRef(false);

  // 当前系统时钟（HUD 右上角）
  const [clockText, setClockText] = useState(() => {
    const now = new Date();
    return `${String(now.getHours()).padStart(2, '0')}:${String(now.getMinutes()).padStart(2, '0')}`;
  });

  useEffect(() => {
    const timer = window.setInterval(() => {
      const now = new Date();
      setClockText(`${String(now.getHours()).padStart(2, '0')}:${String(now.getMinutes()).padStart(2, '0')}`);
    }, 30000);
    return () => window.clearInterval(timer);
  }, []);

  const persistProgress = useCallback(
    (forceMs?: number, forceDurMs?: number) => {
      if (!currentEpisode) return;
      const pos = forceMs ?? Math.floor((videoRef.current?.currentTime ?? 0) * 1000);
      const dur = forceDurMs ?? Math.floor((videoRef.current?.duration || 0) * 1000);
      onSaveProgress({
        sourceId: vod.sourceId,
        sourceName: vod.sourceName,
        vodId: vod.vodId,
        vodName: vod.vodName,
        vodPic: vod.vodPic,
        vodStill: vod.vodStill,
        episodeIndex,
        episodeTitle: currentEpisode.title,
        routeIndex,
        positionMs: pos,
        durationMs: dur > 0 ? dur : Math.max(pos + 60000, 600000),
        updatedAt: Date.now(),
      });
    },
    [currentEpisode, episodeIndex, onSaveProgress, routeIndex, vod]
  );

  // 加载 HLS / MP4 视频源并处理生命周期清理
  useEffect(() => {
    const video = videoRef.current;
    if (!video || !currentEpisode) return;

    const url = currentEpisode.url;
    setPlaybackError(null);
    setIsBuffering(true);

    if (hlsRef.current) {
      hlsRef.current.destroy();
      hlsRef.current = null;
    }

    if (!isDirectStreamUrl(url)) {
      setIsBuffering(false);
      setPlaybackError('当前线路为网页解析链接（非 .m3u8 / .mp4 直链），请切换其他直链线路播放。');
      return;
    }

    const applySeekAndPlay = () => {
      const targetSec = pendingSeekRef.current / 1000;
      if (targetSec > 2 && (!video.duration || targetSec < video.duration - 3)) {
        try {
          video.currentTime = targetSec;
        } catch {
          // 忽略浏览器早期 seek 异常
        }
      }
      pendingSeekRef.current = 0;
      video.playbackRate = isBoosting ? 2.5 : playbackSpeed;
      video.play().catch(() => {
        // 某些浏览器会拦截非静音自动播放，保留播放按钮供用户点击
        setIsPlaying(false);
      });
    };

    if (url.toLowerCase().includes('.m3u8')) {
      if (Hls.isSupported()) {
        const hls = new Hls({
          enableWorker: true,
          lowLatencyMode: false,
        });
        hlsRef.current = hls;
        hls.loadSource(url);
        hls.attachMedia(video);
        hls.on(Hls.Events.MANIFEST_PARSED, () => {
          setIsBuffering(false);
          applySeekAndPlay();
        });
        hls.on(Hls.Events.ERROR, (_, data) => {
          if (data.fatal) {
            setIsBuffering(false);
            setPlaybackError('HLS 流加载失败，可尝试切换其他线路或稍后重试。');
          }
        });
      } else if (video.canPlayType('application/vnd.apple.mpegurl')) {
        video.src = url;
        video.onloadedmetadata = () => {
          setIsBuffering(false);
          applySeekAndPlay();
        };
      } else {
        setIsBuffering(false);
        setPlaybackError('当前浏览器不支持原生 HLS 播放，请切换至 MP4 直链线路。');
      }
    } else {
      video.src = url;
      video.load();
      video.onloadedmetadata = () => {
        setIsBuffering(false);
        applySeekAndPlay();
      };
    }

    return () => {
      if (hlsRef.current) {
        hlsRef.current.destroy();
        hlsRef.current = null;
      }
      video.pause();
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [currentEpisode?.url]);

  // 同步倍速变化
  useEffect(() => {
    if (videoRef.current) {
      videoRef.current.playbackRate = isBoosting ? 2.5 : playbackSpeed;
    }
  }, [isBoosting, playbackSpeed]);

  // 退出页面时保存断点进度
  useEffect(() => {
    return () => {
      if (boostTimerRef.current) window.clearTimeout(boostTimerRef.current);
      persistProgress();
    };
  }, [persistProgress]);

  // 全屏模式快捷键
  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape' && isFullscreen) {
        setIsFullscreen(false);
      } else if (e.key === ' ' && isFullscreen) {
        e.preventDefault();
        togglePlayPause();
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  });

  const togglePlayPause = () => {
    const video = videoRef.current;
    if (!video) return;
    if (video.paused) {
      video.play().catch(() => {
        onToast('请点击画面开始播放');
      });
    } else {
      video.pause();
    }
  };

  const handleSelectEpisode = (idx: number, seekMs = 0) => {
    pendingSeekRef.current = seekMs;
    setEpisodeIndex(idx);
    setCurrentTimeMs(seekMs);
    setEpisodeDrawerOpen(false);
  };

  const handleSelectRoute = (idx: number) => {
    const curMs = Math.floor((videoRef.current?.currentTime ?? 0) * 1000);
    pendingSeekRef.current = curMs;
    setRouteIndex(idx);
    const nextEpCount = routes[idx]?.episodes.length ?? 0;
    if (episodeIndex >= nextEpCount) {
      setEpisodeIndex(Math.max(0, nextEpCount - 1));
    }
    setRouteDrawerOpen(false);
    onToast(`已切换线路：${routes[idx]?.name || idx + 1}`);
  };

  const handleSkipIntro = () => {
    const video = videoRef.current;
    if (!video) return;
    const jumpSec = Math.min(settings.skipIntroSec || 90, Math.max(0, (video.duration || 300) - 5));
    video.currentTime = Math.min(video.currentTime + jumpSec, video.duration || video.currentTime + jumpSec);
    setCurrentTimeMs(Math.floor(video.currentTime * 1000));
    onToast(`已跳过 ${jumpSec} 秒片头`);
  };

  const handleNextEpisode = () => {
    if (episodeIndex + 1 < episodes.length) {
      handleSelectEpisode(episodeIndex + 1, 0);
      onToast(`即将播放：${episodes[episodeIndex + 1].title}`);
    } else {
      onToast('已经是最后一集了');
    }
  };

  const handleTogglePiP = async () => {
    const video = videoRef.current;
    if (!video) return;
    try {
      if (document.pictureInPictureElement) {
        await document.exitPictureInPicture();
      } else if (document.pictureInPictureEnabled && video.requestPictureInPicture) {
        await video.requestPictureInPicture();
      } else {
        onToast('当前环境不支持画中画');
      }
    } catch {
      onToast('请先开始播放后再开启画中画');
    }
  };

  const handleScrub = (e: React.MouseEvent<HTMLDivElement>) => {
    const video = videoRef.current;
    if (!video || !video.duration) return;
    const rect = e.currentTarget.getBoundingClientRect();
    const ratio = Math.max(0, Math.min(1, (e.clientX - rect.left) / rect.width));
    const targetSec = ratio * video.duration;
    video.currentTime = targetSec;
    setCurrentTimeMs(Math.floor(targetSec * 1000));
  };

  // 长按 2.5x 倍速快进
  const handlePressStart = (e: React.PointerEvent) => {
    if (isLocked) return;
    if ((e.target as HTMLElement).closest('button,[role="slider"],aside')) return;
    didLongPressRef.current = false;
    boostTimerRef.current = window.setTimeout(() => {
      didLongPressRef.current = true;
      setIsBoosting(true);
    }, 320);
  };

  const handlePressEnd = () => {
    if (boostTimerRef.current) {
      window.clearTimeout(boostTimerRef.current);
      boostTimerRef.current = null;
    }
    if (isBoosting) {
      setIsBoosting(false);
    }
  };

  const handleSurfaceClick = (e: React.MouseEvent) => {
    if ((e.target as HTMLElement).closest('button,[role="slider"],aside')) return;
    if (didLongPressRef.current) {
      didLongPressRef.current = false;
      return;
    }
    setHudVisible((v) => !v);
    setSpeedMenuOpen(false);
    setMoreMenuOpen(false);
  };

  const progressRatio = durationMs > 0 ? Math.min(100, (currentTimeMs / durationMs) * 100) : 0;
  const cleanSynopsis = stripHtml(vod.vodContent);

  const orderedEpisodes = useMemo(() => {
    const mapped = episodes.map((ep, idx) => ({ ep, idx }));
    return reverseOrder ? mapped.reverse() : mapped;
  }, [episodes, reverseOrder]);

  const playerTitle = `${vod.vodName} · ${currentEpisode?.title || '正片'}${
    currentRoute ? `（${currentRoute.name}）` : ''
  }`;

  const showControls = hudVisible && !isLocked;

  const renderPlayerViewport = (fullscreenMode: boolean) => (
    <div
      ref={playerContainerRef}
      onPointerDown={handlePressStart}
      onPointerUp={handlePressEnd}
      onPointerLeave={handlePressEnd}
      onPointerCancel={handlePressEnd}
      onClick={handleSurfaceClick}
      className={`relative bg-dark-surface-container-lowest overflow-hidden select-none touch-none ${
        fullscreenMode ? 'fixed inset-0 z-50 w-screen h-screen flex flex-col justify-between' : 'w-full aspect-video'
      }`}
    >
      {/* 真实视频播放器 */}
      <video
        ref={videoRef}
        poster={vod.vodStill || vod.vodPic}
        playsInline
        preload="metadata"
        onPlay={() => {
          setIsPlaying(true);
          setIsBuffering(false);
        }}
        onPause={() => {
          setIsPlaying(false);
          persistProgress();
        }}
        onWaiting={() => setIsBuffering(true)}
        onCanPlay={() => setIsBuffering(false)}
        onTimeUpdate={(e) => {
          const v = e.currentTarget;
          const posMs = Math.floor(v.currentTime * 1000);
          const durMs = Math.floor((v.duration || 0) * 1000);
          setCurrentTimeMs(posMs);
          if (durMs > 0) setDurationMs(durMs);
          // 每隔 5 秒自动保存断点续播进度
          const now = Date.now();
          if (now - lastSavedRef.current >= 5000) {
            lastSavedRef.current = now;
            persistProgress(posMs, durMs);
          }
        }}
        onEnded={() => {
          persistProgress();
          if (settings.autoPlayNext && episodeIndex + 1 < episodes.length) {
            onToast(`播放完毕，即将连播 ${episodes[episodeIndex + 1].title}`);
            handleSelectEpisode(episodeIndex + 1, 0);
          }
        }}
        onError={() => {
          setIsBuffering(false);
          setPlaybackError('视频流暂不可用，请切换其他线路或检查网络连接。');
        }}
        className="absolute inset-0 w-full h-full object-contain bg-black"
      />

      {/* 渐变暗角遮罩 */}
      <div
        className={`pointer-events-none absolute inset-x-0 top-0 ${
          fullscreenMode ? 'h-32' : 'h-20'
        } bg-gradient-to-b from-dark-surface/90 via-dark-surface/40 to-transparent transition-opacity duration-200 ${
          showControls || isBoosting ? 'opacity-100' : 'opacity-0'
        }`}
      />
      <div
        className={`pointer-events-none absolute inset-x-0 bottom-0 ${
          fullscreenMode ? 'h-44' : 'h-24'
        } bg-gradient-to-t from-dark-surface/95 via-dark-surface/55 to-transparent transition-opacity duration-200 ${
          showControls ? 'opacity-100' : 'opacity-0'
        }`}
      />

      {/* 长按 2.5x 倍速快进胶囊提示 */}
      {isBoosting && (
        <div
          role="status"
          aria-live="polite"
          className="absolute top-14 left-1/2 -translate-x-1/2 z-30 inline-flex items-center gap-2 px-4 py-2 rounded-full bg-dark-surface-container/85 backdrop-blur-md border border-dark-primary/60 shadow-xl"
        >
          <span className="material-symbols-outlined text-[18px] text-dark-secondary ms-filled" aria-hidden="true">
            bolt
          </span>
          <span className="material-symbols-outlined text-[18px] text-dark-primary ms-filled" aria-hidden="true">
            fast_forward
          </span>
          <span className="text-xs font-semibold text-dark-on-surface tabular-nums">
            2.5x 倍速快进中
          </span>
        </div>
      )}

      {/* 顶部控制栏 */}
      <div
        className={`relative z-20 flex items-center justify-between gap-3 ${
          fullscreenMode ? 'px-6 pt-5 pb-3' : 'px-3 pt-2.5'
        } transition-opacity duration-200 ${showControls ? 'opacity-100' : 'opacity-0 pointer-events-none'}`}
      >
        <div className="flex items-center gap-2.5 min-w-0">
          <button
            type="button"
            aria-label={fullscreenMode ? '退出全屏' : '返回'}
            onClick={() => {
              if (fullscreenMode) {
                setIsFullscreen(false);
                setEpisodeDrawerOpen(false);
                setRouteDrawerOpen(false);
                setIsLocked(false);
              } else {
                persistProgress();
                onBack();
              }
            }}
            className="inline-flex items-center justify-center w-9 h-9 rounded-full bg-dark-surface-container/75 backdrop-blur-md border border-dark-outline-variant/80 text-dark-on-surface hover:bg-dark-surface-container-high shrink-0"
          >
            <span className="material-symbols-outlined text-[18px]" aria-hidden="true">
              arrow_back
            </span>
          </button>
          {fullscreenMode && (
            <h1 className="font-headline text-base lg:text-lg text-dark-on-surface truncate">
              {playerTitle}
            </h1>
          )}
        </div>

        <div className="flex items-center gap-2 shrink-0 relative">
          {fullscreenMode && (
            <div className="hidden sm:flex items-center gap-1.5 px-3 py-1.5 rounded-full bg-dark-surface-container/65 backdrop-blur-md border border-dark-outline-variant/80">
              <span className="font-mono text-xs text-dark-on-surface tabular-nums">{clockText}</span>
              <span className="material-symbols-outlined text-[15px] text-status-online" aria-hidden="true">
                battery_5_bar
              </span>
            </div>
          )}

          {currentRoute?.isDirectStream && (
            <span className="px-2 py-0.5 rounded bg-dark-surface-container/75 backdrop-blur-md font-mono text-[11px] font-medium text-dark-secondary border border-dark-outline-variant/60">
              {currentEpisode?.url.toLowerCase().includes('.m3u8') ? 'HLS' : 'MP4'}
            </span>
          )}

          {fullscreenMode && (
            <>
              <button
                type="button"
                aria-label="画中画模式"
                onClick={handleTogglePiP}
                className="inline-flex items-center justify-center w-9 h-9 rounded-full bg-dark-surface-container/75 backdrop-blur-md border border-dark-outline-variant/80 text-dark-on-surface hover:bg-dark-surface-container-high"
              >
                <span className="material-symbols-outlined text-[18px]" aria-hidden="true">
                  picture_in_picture_alt
                </span>
              </button>
              <button
                type="button"
                aria-label="更多设置"
                onClick={() => setMoreMenuOpen((v) => !v)}
                className="inline-flex items-center justify-center w-9 h-9 rounded-full bg-dark-surface-container/75 backdrop-blur-md border border-dark-outline-variant/80 text-dark-on-surface hover:bg-dark-surface-container-high"
              >
                <span className="material-symbols-outlined text-[18px]" aria-hidden="true">
                  more_vert
                </span>
              </button>
              {moreMenuOpen && (
                <div className="absolute right-0 top-11 w-56 rounded-xl bg-dark-surface-container/95 backdrop-blur-md border border-dark-outline-variant p-3 flex flex-col gap-2 text-xs z-40">
                  <div className="flex items-center justify-between text-dark-on-surface">
                    <span>M3U8 广告过滤</span>
                    <span className="text-status-online font-semibold">
                      {settings.adFilterEnabled ? '已开启' : '已关闭'}
                    </span>
                  </div>
                  <div className="flex items-center justify-between text-dark-on-surface">
                    <span>自动连播下一集</span>
                    <span className="text-dark-secondary font-semibold">
                      {settings.autoPlayNext ? '已开启' : '已关闭'}
                    </span>
                  </div>
                  <p className="text-[11px] text-dark-on-surface-variant pt-1 border-t border-dark-outline-variant/60">
                    长按视频画面可触发 2.5x 倍速快进，松手自动恢复。
                  </p>
                </div>
              )}
            </>
          )}

          {!fullscreenMode && (
            <button
              type="button"
              aria-label="全屏播放"
              onClick={() => setIsFullscreen(true)}
              className="inline-flex items-center justify-center w-9 h-9 rounded-full bg-dark-surface-container/75 backdrop-blur-md border border-dark-outline-variant/80 text-dark-on-surface hover:bg-dark-surface-container-high"
            >
              <span className="material-symbols-outlined text-[18px]" aria-hidden="true">
                fullscreen
              </span>
            </button>
          )}
        </div>
      </div>

      {/* 屏幕左侧锁屏防误触按钮（全屏 HUD 可见） */}
      {fullscreenMode && (hudVisible || isLocked) && (
        <button
          type="button"
          aria-label={isLocked ? '解锁屏幕触控' : '锁定屏幕触控'}
          aria-pressed={isLocked}
          onClick={() => setIsLocked((v) => !v)}
          className={`absolute left-6 top-1/2 -translate-y-1/2 z-30 inline-flex items-center justify-center w-12 h-12 rounded-full backdrop-blur-md border transition-all active:scale-95 ${
            isLocked
              ? 'bg-dark-primary/90 border-dark-primary text-dark-on-primary'
              : 'bg-dark-surface-container/75 border-dark-outline-variant text-dark-on-surface hover:bg-dark-surface-container-high'
          }`}
        >
          <span className="material-symbols-outlined text-[22px]" aria-hidden="true">
            {isLocked ? 'lock' : 'lock_open'}
          </span>
        </button>
      )}

      {/* 中央加载/播放/错误层 */}
      <div className="pointer-events-none absolute inset-0 z-10 flex items-center justify-center">
        {playbackError ? (
          <div className="pointer-events-auto max-w-sm mx-4 p-4 rounded-xl bg-dark-surface-container/90 backdrop-blur-md border border-dark-error/40 text-center flex flex-col items-center gap-2.5">
            <span className="material-symbols-outlined text-2xl text-dark-error" aria-hidden="true">
              error
            </span>
            <p className="text-xs text-dark-on-surface leading-relaxed">{playbackError}</p>
            {routes.length > 1 && (
              <button
                type="button"
                onClick={() => handleSelectRoute((routeIndex + 1) % routes.length)}
                className="px-4 py-1.5 rounded-full bg-dark-primary text-dark-on-primary text-xs font-semibold"
              >
                切换下一线路
              </button>
            )}
          </div>
        ) : isBuffering ? (
          <div className="w-11 h-11 rounded-full border-2 border-dark-primary/30 border-t-dark-primary animate-spin" />
        ) : !isPlaying && showControls ? (
          <button
            type="button"
            aria-label="播放视频"
            onClick={togglePlayPause}
            className="pointer-events-auto inline-flex items-center justify-center w-14 h-14 rounded-full bg-dark-surface-container/80 backdrop-blur-md border border-dark-outline-variant text-dark-on-surface hover:scale-105 active:scale-95 transition-transform"
          >
            <span className="material-symbols-outlined text-3xl ms-filled" aria-hidden="true">
              play_arrow
            </span>
          </button>
        ) : null}
      </div>

      {/* 底部控制栏 */}
      <div
        className={`relative z-20 flex flex-col ${
          fullscreenMode ? 'gap-3.5 px-6 pb-5 pt-3' : 'gap-2 px-3 pb-2.5 pt-2'
        } transition-opacity duration-200 ${showControls ? 'opacity-100' : 'opacity-0 pointer-events-none'}`}
      >
        {/* 进度条 */}
        <div className="flex items-center gap-3">
          <span className="font-mono text-[11px] text-dark-on-surface tabular-nums shrink-0">
            {formatTimeMs(currentTimeMs, fullscreenMode)}
          </span>
          <div
            role="slider"
            aria-label="播放进度"
            aria-valuemin={0}
            aria-valuemax={Math.max(1, Math.floor(durationMs / 1000))}
            aria-valuenow={Math.floor(currentTimeMs / 1000)}
            tabIndex={0}
            onClick={handleScrub}
            className="flex-1 h-4 flex items-center cursor-pointer group"
          >
            <div className="w-full h-1.5 rounded-full bg-dark-surface-container-highest/90 relative">
              <div
                className="h-full rounded-full bg-dark-primary"
                style={{ width: `${progressRatio}%` }}
              />
              <div
                className="absolute top-1/2 -translate-y-1/2 -translate-x-1/2 w-3.5 h-3.5 rounded-full bg-dark-primary ring-4 ring-dark-primary/30 transition-transform group-hover:scale-110"
                style={{ left: `${progressRatio}%` }}
              />
            </div>
          </div>
          <span className="font-mono text-[11px] text-dark-on-surface-variant tabular-nums shrink-0">
            {durationMs > 0 ? formatTimeMs(durationMs, fullscreenMode) : '--:--'}
          </span>
        </div>

        {/* 下排控制按钮 */}
        <div className="flex items-center justify-between gap-2">
          <div className="flex items-center gap-2">
            <button
              type="button"
              aria-label={isPlaying ? '暂停' : '播放'}
              onClick={togglePlayPause}
              className={`inline-flex items-center justify-center rounded-full bg-dark-surface-container/75 backdrop-blur-md border border-dark-outline-variant/80 text-dark-on-surface hover:bg-dark-surface-container-high ${
                fullscreenMode ? 'w-11 h-11' : 'w-8 h-8'
              }`}
            >
              <span className="material-symbols-outlined text-[20px] ms-filled" aria-hidden="true">
                {isPlaying ? 'pause' : 'play_arrow'}
              </span>
            </button>

            {episodes.length > 1 && (
              <button
                type="button"
                aria-label="下一集"
                onClick={handleNextEpisode}
                className={`inline-flex items-center justify-center rounded-full bg-dark-surface-container/75 backdrop-blur-md border border-dark-outline-variant/80 text-dark-on-surface hover:bg-dark-surface-container-high ${
                  fullscreenMode ? 'w-11 h-11' : 'w-8 h-8'
                }`}
              >
                <span className="material-symbols-outlined text-[20px] ms-filled" aria-hidden="true">
                  skip_next
                </span>
              </button>
            )}

            {!fullscreenMode && (
              <span className="text-[11px] text-dark-on-surface-variant truncate max-w-[140px] sm:max-w-[260px] hidden sm:inline">
                {currentEpisode?.title}
              </span>
            )}
          </div>

          <div className="flex items-center gap-2 relative">
            {fullscreenMode && (
              <button
                type="button"
                onClick={handleSkipIntro}
                className="hidden sm:inline-flex px-3.5 py-2 rounded-full bg-dark-surface-container/75 backdrop-blur-md border border-dark-outline-variant/80 text-dark-on-surface hover:bg-dark-surface-container-high text-xs font-semibold whitespace-nowrap"
              >
                跳过片头
              </button>
            )}

            {fullscreenMode && routes.length > 0 && (
              <button
                type="button"
                onClick={() => {
                  setRouteDrawerOpen((v) => !v);
                  setEpisodeDrawerOpen(false);
                }}
                className="px-3.5 py-2 rounded-full bg-dark-surface-container/75 backdrop-blur-md border border-dark-outline-variant/80 text-dark-on-surface hover:bg-dark-surface-container-high text-xs font-semibold tabular-nums whitespace-nowrap"
              >
                线路({routes.length})
              </button>
            )}

            {/* 倍速菜单 */}
            <div className="relative">
              <button
                type="button"
                onClick={() => setSpeedMenuOpen((v) => !v)}
                className={`rounded-full bg-dark-surface-container/75 backdrop-blur-md border border-dark-outline-variant/80 text-dark-on-surface hover:bg-dark-surface-container-high text-xs font-semibold tabular-nums whitespace-nowrap ${
                  fullscreenMode ? 'px-3.5 py-2' : 'px-2.5 py-1'
                }`}
              >
                倍速 {playbackSpeed.toFixed(playbackSpeed % 1 === 0 ? 1 : 2)}x
              </button>

              {speedMenuOpen && (
                <div className="absolute right-0 bottom-full mb-2 w-24 rounded-xl bg-dark-surface-container/95 backdrop-blur-md border border-dark-outline-variant p-1 flex flex-col gap-0.5 shadow-xl z-40">
                  {SPEED_OPTIONS.map((sp) => (
                    <button
                      key={sp}
                      type="button"
                      onClick={() => {
                        setPlaybackSpeed(sp);
                        setSpeedMenuOpen(false);
                        onToast(`已切换倍速：${sp}x`);
                      }}
                      className={`px-3 py-1.5 rounded-lg text-xs font-mono tabular-nums text-left ${
                        playbackSpeed === sp
                          ? 'bg-dark-primary text-dark-on-primary font-semibold'
                          : 'text-dark-on-surface hover:bg-dark-surface-container-high'
                      }`}
                    >
                      {sp.toFixed(sp % 1 === 0 ? 1 : 2)}x
                    </button>
                  ))}
                </div>
              )}
            </div>

            {fullscreenMode && episodes.length > 0 && (
              <button
                type="button"
                onClick={() => {
                  setEpisodeDrawerOpen((v) => !v);
                  setRouteDrawerOpen(false);
                }}
                className="px-3.5 py-2 rounded-full bg-dark-surface-container/75 backdrop-blur-md border border-dark-outline-variant/80 text-dark-on-surface hover:bg-dark-surface-container-high text-xs font-semibold whitespace-nowrap"
              >
                选集
              </button>
            )}
          </div>
        </div>
      </div>

      {/* 全屏右侧半透明选集抽屉 */}
      {fullscreenMode && episodeDrawerOpen && (
        <aside
          aria-label="选集抽屉"
          className="absolute inset-y-4 right-4 w-72 sm:w-80 z-40 rounded-2xl bg-dark-surface-container/90 backdrop-blur-md border border-dark-outline-variant p-5 flex flex-col gap-4 animate-drawer-in"
        >
          <div className="flex items-center justify-between gap-2">
            <h2 className="font-headline text-sm text-dark-on-surface truncate">
              选集 · {vod.vodName}
            </h2>
            <button
              type="button"
              aria-label="关闭选集抽屉"
              onClick={() => setEpisodeDrawerOpen(false)}
              className="inline-flex items-center justify-center w-8 h-8 rounded-full bg-dark-surface-container-high text-dark-on-surface-variant hover:text-dark-on-surface shrink-0"
            >
              <span className="material-symbols-outlined text-[18px]" aria-hidden="true">
                close
              </span>
            </button>
          </div>
          <div className="grid grid-cols-3 gap-2 overflow-y-auto no-scrollbar pr-0.5">
            {orderedEpisodes.map(({ ep, idx }) => {
              const active = idx === episodeIndex;
              return (
                <button
                  key={`${ep.title}-${idx}`}
                  type="button"
                  onClick={() => handleSelectEpisode(idx, 0)}
                  className={`h-10 rounded-lg text-xs font-mono tabular-nums px-2 truncate transition-colors ${
                    active
                      ? 'bg-dark-primary text-dark-on-primary font-semibold'
                      : 'bg-dark-surface-container-high border border-dark-outline-variant text-dark-on-surface hover:border-dark-primary/60'
                  }`}
                >
                  {ep.title}
                </button>
              );
            })}
          </div>
        </aside>
      )}

      {/* 全屏右侧半透明线路抽屉 */}
      {fullscreenMode && routeDrawerOpen && (
        <aside
          aria-label="线路切换抽屉"
          className="absolute inset-y-4 right-4 w-72 z-40 rounded-2xl bg-dark-surface-container/90 backdrop-blur-md border border-dark-outline-variant p-5 flex flex-col gap-3 animate-drawer-in"
        >
          <div className="flex items-center justify-between gap-2">
            <h2 className="font-headline text-sm text-dark-on-surface">切换播放线路</h2>
            <button
              type="button"
              aria-label="关闭线路抽屉"
              onClick={() => setRouteDrawerOpen(false)}
              className="inline-flex items-center justify-center w-8 h-8 rounded-full bg-dark-surface-container-high text-dark-on-surface-variant hover:text-dark-on-surface shrink-0"
            >
              <span className="material-symbols-outlined text-[18px]" aria-hidden="true">
                close
              </span>
            </button>
          </div>
          <div className="flex flex-col gap-2 overflow-y-auto no-scrollbar">
            {routes.map((rt, idx) => {
              const active = idx === routeIndex;
              return (
                <button
                  key={`${rt.name}-${idx}`}
                  type="button"
                  onClick={() => handleSelectRoute(idx)}
                  className={`w-full p-3 rounded-xl border text-left flex items-center justify-between gap-2 transition-colors ${
                    active
                      ? 'bg-dark-primary/20 border-dark-primary text-dark-on-surface'
                      : 'bg-dark-surface-container-high border-dark-outline-variant text-dark-on-surface-variant hover:text-dark-on-surface'
                  }`}
                >
                  <div className="min-w-0">
                    <div className="text-xs font-semibold text-dark-on-surface truncate">{rt.name}</div>
                    <div className="text-[11px] text-dark-on-surface-variant mt-0.5 tabular-nums">
                      {rt.episodes.length} 集 · {rt.isDirectStream ? '直链优先' : '网页解析'}
                    </div>
                  </div>
                  <span
                    className={`w-2 h-2 rounded-full shrink-0 ${
                      rt.isDirectStream ? 'bg-status-online' : 'bg-status-warning'
                    }`}
                  />
                </button>
              );
            })}
          </div>
        </aside>
      )}
    </div>
  );

  return (
    <div className="min-h-screen bg-dark-surface pb-12">
      {/* 全屏 HUD 浮层 */}
      {isFullscreen && renderPlayerViewport(true)}

      <div className="max-w-6xl mx-auto lg:px-8 lg:pt-6">
        <div className="flex flex-col lg:grid lg:grid-cols-[minmax(0,1.65fr)_minmax(320px,1fr)] lg:gap-6">
          {/* 左列 / 顶部：内嵌 16:9 播放器 */}
          <div className="flex flex-col gap-4">
            <div className="sticky top-0 z-30 lg:static lg:rounded-2xl lg:overflow-hidden lg:border lg:border-dark-outline-variant">
              {!isFullscreen ? (
                renderPlayerViewport(false)
              ) : (
                <div className="w-full aspect-video bg-dark-surface-container-lowest flex items-center justify-center">
                  <SafeImage
                    src={vod.vodStill || vod.vodPic}
                    alt={vod.vodName}
                    fallbackTitle={vod.vodName}
                    className="w-full h-full object-cover opacity-30"
                  />
                </div>
              )}
            </div>

            {/* 影片信息区 */}
            <section aria-label="影片信息" className="px-4 lg:px-0 flex flex-col gap-3">
              <div className="flex items-start justify-between gap-3">
                <div className="flex flex-col gap-1 min-w-0">
                  <h1 className="font-headline text-xl lg:text-2xl text-dark-on-surface">
                    {vod.vodName}
                  </h1>
                  <p className="text-xs text-dark-on-surface-variant tabular-nums">
                    {vod.vodScore ? `${vod.vodScore} 分 · ` : ''}
                    {vod.vodYear} · {vod.vodArea} · {vod.typeName} · 来源：{vod.sourceName}
                  </p>
                </div>

                <div className="flex items-center gap-2 shrink-0">
                  <button
                    type="button"
                    aria-label={isFavorite ? '取消收藏' : '收藏影片'}
                    aria-pressed={isFavorite}
                    onClick={() =>
                      onToggleFavorite({
                        sourceId: vod.sourceId,
                        sourceName: vod.sourceName,
                        vodId: vod.vodId,
                        vodName: vod.vodName,
                        vodPic: vod.vodPic,
                        vodRemarks: vod.vodRemarks,
                        vodYear: vod.vodYear,
                        vodScore: vod.vodScore,
                        savedAt: Date.now(),
                      })
                    }
                    className={`inline-flex items-center justify-center w-9 h-9 rounded-full border transition-colors ${
                      isFavorite
                        ? 'bg-status-warning/15 border-status-warning/40 text-status-warning'
                        : 'bg-dark-surface-container border-dark-outline-variant text-dark-on-surface-variant hover:text-dark-on-surface'
                    }`}
                  >
                    <span
                      className={`material-symbols-outlined text-[18px] ${isFavorite ? 'ms-filled' : ''}`}
                      aria-hidden="true"
                    >
                      star
                    </span>
                  </button>

                  <button
                    type="button"
                    onClick={handleSkipIntro}
                    className="inline-flex items-center gap-1 px-3 py-2 rounded-full bg-dark-surface-container border border-dark-outline-variant text-dark-on-surface hover:bg-dark-surface-container-high text-xs font-semibold whitespace-nowrap"
                  >
                    <span className="material-symbols-outlined text-[15px] text-dark-secondary" aria-hidden="true">
                      fast_forward
                    </span>
                    <span>跳过片头</span>
                  </button>
                </div>
              </div>

              {/* 可展开剧情简介（已清洗 HTML 标签） */}
              <div className="rounded-xl bg-dark-surface-container border border-dark-outline-variant p-3.5">
                <div className="flex items-center justify-between gap-2 mb-1">
                  <span className="text-xs font-semibold text-dark-on-surface">剧情简介</span>
                  <button
                    type="button"
                    onClick={() => setSynopsisExpanded((v) => !v)}
                    className="inline-flex items-center gap-0.5 text-xs text-dark-on-surface-variant hover:text-dark-on-surface"
                  >
                    <span>{synopsisExpanded ? '收起' : '展开'}</span>
                    <span className="material-symbols-outlined text-[16px]" aria-hidden="true">
                      {synopsisExpanded ? 'expand_less' : 'expand_more'}
                    </span>
                  </button>
                </div>
                <p
                  className={`text-xs text-dark-on-surface-variant leading-relaxed ${
                    synopsisExpanded ? '' : 'line-clamp-2'
                  }`}
                >
                  {cleanSynopsis || '暂无简介信息。'}
                </p>
                {synopsisExpanded && (vod.vodDirector || vod.vodActor) && (
                  <div className="mt-2.5 pt-2.5 border-t border-dark-outline-variant/60 flex flex-col gap-1 text-xs text-dark-on-surface-variant">
                    {vod.vodDirector && (
                      <div>
                        <span className="text-dark-on-surface font-medium">导演：</span>
                        {vod.vodDirector}
                      </div>
                    )}
                    {vod.vodActor && (
                      <div>
                        <span className="text-dark-on-surface font-medium">主演：</span>
                        {vod.vodActor}
                      </div>
                    )}
                  </div>
                )}
              </div>

              {/* 交互提示 */}
              <p className="text-[11px] text-dark-on-surface-variant/80">
                播放提示：长按视频画面可触发 2.5x 倍速快进（松手恢复）；播放进度每 5 秒自动保存，支持断点续播。
              </p>
            </section>
          </div>

          {/* 右列 / 下方：线路切换 + 选集网格 */}
          <div className="px-4 lg:px-0 pt-5 lg:pt-0 flex flex-col gap-6">
            {/* 播放源线路切换栏 */}
            <section aria-label="切换线路" className="flex flex-col gap-2.5">
              <div className="flex items-center justify-between gap-2">
                <h2 className="font-headline text-base text-dark-on-surface">切换线路</h2>
                <span className="text-xs text-dark-on-surface-variant">已优先排列直链节点</span>
              </div>

              {routes.length === 0 ? (
                <p className="text-xs text-dark-on-surface-variant">未解析到可用播放线路</p>
              ) : (
                <div className="flex items-center gap-2.5 overflow-x-auto no-scrollbar pb-0.5 lg:flex-wrap">
                  {routes.map((rt, idx) => {
                    const active = idx === routeIndex;
                    return (
                      <button
                        key={`${rt.name}-${idx}`}
                        type="button"
                        aria-pressed={active}
                        onClick={() => handleSelectRoute(idx)}
                        className={`shrink-0 px-3.5 py-2 rounded-xl border flex items-center gap-2 text-xs font-semibold transition-colors whitespace-nowrap ${
                          active
                            ? 'bg-dark-primary/20 border-dark-primary text-dark-on-surface'
                            : 'bg-dark-surface-container border-dark-outline-variant text-dark-on-surface-variant hover:text-dark-on-surface'
                        }`}
                      >
                        <span
                          className={`w-2 h-2 rounded-full shrink-0 ${
                            rt.isDirectStream ? 'bg-status-online' : 'bg-status-warning'
                          }`}
                          aria-hidden="true"
                        />
                        <span>{rt.name}</span>
                        {!rt.isDirectStream && (
                          <span className="text-[10px] text-status-warning">网页</span>
                        )}
                      </button>
                    );
                  })}
                </div>
              )}
            </section>

            {/* 选集面板 */}
            <section aria-label="选集列表" className="flex flex-col gap-3">
              <div className="flex items-center justify-between">
                <h2 className="font-headline text-base text-dark-on-surface tabular-nums">
                  选集（共 {episodes.length} 集）
                </h2>
                <button
                  type="button"
                  onClick={() => setReverseOrder((v) => !v)}
                  className="inline-flex items-center gap-1 px-2.5 py-1 rounded-full bg-dark-surface-container border border-dark-outline-variant text-dark-on-surface-variant hover:text-dark-on-surface text-xs font-semibold"
                >
                  <span className="material-symbols-outlined text-[14px]" aria-hidden="true">
                    swap_vert
                  </span>
                  <span>{reverseOrder ? '倒序' : '正序'}</span>
                </button>
              </div>

              <div className="grid grid-cols-5 sm:grid-cols-6 lg:grid-cols-4 gap-2.5">
                {orderedEpisodes.map(({ ep, idx }) => {
                  const active = idx === episodeIndex;
                  return (
                    <button
                      key={`${ep.title}-${idx}`}
                      type="button"
                      aria-current={active ? 'true' : undefined}
                      onClick={() => handleSelectEpisode(idx, 0)}
                      className={`h-11 rounded-xl font-mono text-xs tabular-nums px-2 inline-flex items-center justify-center gap-1 truncate transition-colors ${
                        active
                          ? 'bg-dark-primary text-dark-on-primary font-semibold'
                          : 'bg-dark-surface-container border border-dark-outline-variant text-dark-on-surface hover:bg-dark-surface-container-high'
                      }`}
                    >
                      {active && (
                        <span className="inline-flex items-end gap-[2px] h-3 shrink-0" aria-hidden="true">
                          <span className="w-[2px] h-full bg-dark-on-primary rounded-full animate-eq-bar" />
                          <span
                            className="w-[2px] h-full bg-dark-on-primary rounded-full animate-eq-bar"
                            style={{ animationDelay: '180ms' }}
                          />
                          <span
                            className="w-[2px] h-full bg-dark-on-primary rounded-full animate-eq-bar"
                            style={{ animationDelay: '340ms' }}
                          />
                        </span>
                      )}
                      <span className="truncate">{ep.title.replace(/^第(\d+)集$/, '$1')}</span>
                    </button>
                  );
                })}
              </div>
            </section>
          </div>
        </div>
      </div>
    </div>
  );
};
