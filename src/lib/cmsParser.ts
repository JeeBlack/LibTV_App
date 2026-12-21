import { PlayEpisode, PlayRoute, VideoSource } from '../types';

export function isDirectStreamUrl(url: string): boolean {
  const lower = url.trim().toLowerCase();
  return lower.includes('.m3u8') || lower.includes('.mp4');
}

export function isHtmlUrl(url: string): boolean {
  const lower = url.trim().toLowerCase();
  return lower.includes('.html') || lower.includes('.htm');
}

/**
 * 精准解析苹果 CMS V10 播放串：
 * - vod_play_from: "$$$" 分隔不同线路名称
 * - vod_play_url: "$$$" 分隔线路 -> "#" 分隔集数 -> "$" 分隔标题与播放地址
 * - 若无 "$" 且以 http 开头，则标题记为 "正片"
 * - 优先筛选/排序保留包含 .m3u8 或 .mp4 的直链线路，纯 .html 网页链接排在末尾
 */
export function parsePlayRoutes(vodPlayFrom?: string, vodPlayUrl?: string): PlayRoute[] {
  if (!vodPlayUrl || !vodPlayUrl.trim()) return [];

  const fromNames = (vodPlayFrom || '')
    .split('$$$')
    .map((s) => s.trim());

  const urlGroups = vodPlayUrl
    .split('$$$')
    .map((s) => s.trim());

  const routes: PlayRoute[] = [];

  urlGroups.forEach((group, idx) => {
    if (!group) return;
    const rawEpisodes = group.split('#').map((s) => s.trim()).filter(Boolean);
    const episodes: PlayEpisode[] = [];

    for (const item of rawEpisodes) {
      const dollarIdx = item.indexOf('$');
      if (dollarIdx !== -1) {
        const title = item.slice(0, dollarIdx).trim() || `第${episodes.length + 1}集`;
        const url = item.slice(dollarIdx + 1).trim();
        if (url && /^https?:\/\//i.test(url)) {
          episodes.push({
            title,
            url,
            isDirectStream: isDirectStreamUrl(url),
          });
        }
      } else if (/^https?:\/\//i.test(item)) {
        episodes.push({
          title: '正片',
          url: item,
          isDirectStream: isDirectStreamUrl(item),
        });
      }
    }

    if (episodes.length === 0) return;

    const hasDirect = episodes.some((ep) => ep.isDirectStream);
    const allHtml = episodes.every((ep) => isHtmlUrl(ep.url) && !ep.isDirectStream);
    const routeName = fromNames[idx] || `线路 ${idx + 1}`;

    routes.push({
      name: routeName,
      episodes: hasDirect
        ? [...episodes.filter((e) => e.isDirectStream), ...episodes.filter((e) => !e.isDirectStream)]
        : episodes,
      isDirectStream: hasDirect && !allHtml,
    });
  });

  // 直链线路优先，纯网页链接排末尾
  return routes.sort((a, b) => Number(b.isDirectStream) - Number(a.isDirectStream));
}

export function stripHtml(input?: string): string {
  if (!input) return '';
  return input
    .replace(/<br\s*\/?>/gi, '\n')
    .replace(/<\/p>/gi, '\n')
    .replace(/<[^>]+>/g, '')
    .replace(/&nbsp;/gi, ' ')
    .replace(/&amp;/gi, '&')
    .replace(/&lt;/gi, '<')
    .replace(/&gt;/gi, '>')
    .replace(/&quot;/gi, '"')
    .replace(/\n{3,}/g, '\n\n')
    .trim();
}

export function normalizeApiUrl(url: string): string {
  return url.trim().replace(/\/+$/, '');
}

export function isValidHttpUrl(url: string): boolean {
  try {
    const parsed = new URL(url.trim());
    return parsed.protocol === 'http:' || parsed.protocol === 'https:';
  } catch {
    return false;
  }
}

export interface ImportParseResult {
  sources: VideoSource[];
  error?: string;
}

/**
 * 批量 JSON 导入解析，兼容：
 * 1) [{"name":"站点A","api":"https://..."}]
 * 2) [{"name":"站点A","apiUrl":"https://..."}]
 * 3) {"sites":[{"name":"...","api":"..."}]}
 * 4) {"api_site":{"key":{"name":"...","api":"..."}}}
 */
export function parseImportedSourcesJson(rawText: string): ImportParseResult {
  let parsed: unknown;
  try {
    parsed = JSON.parse(rawText);
  } catch {
    return { sources: [], error: 'JSON 格式有误，请检查引号、逗号和括号是否完整。' };
  }

  let candidateList: Record<string, unknown>[] = [];

  if (Array.isArray(parsed)) {
    candidateList = parsed.filter((x): x is Record<string, unknown> => Boolean(x && typeof x === 'object'));
  } else if (parsed && typeof parsed === 'object') {
    const obj = parsed as Record<string, unknown>;
    if (Array.isArray(obj.sites)) {
      candidateList = obj.sites.filter((x): x is Record<string, unknown> => Boolean(x && typeof x === 'object'));
    } else if (obj.api_site && typeof obj.api_site === 'object') {
      candidateList = Object.entries(obj.api_site as Record<string, unknown>)
        .filter(([, val]) => Boolean(val && typeof val === 'object'))
        .map(([key, val]) => ({
          id: key,
          ...(val as Record<string, unknown>),
        }));
    } else if (obj.api || obj.apiUrl || obj.url) {
      candidateList = [obj];
    }
  }

  if (candidateList.length === 0) {
    return {
      sources: [],
      error: '未识别到有效数据源字段（需包含 name 与 api / apiUrl / url）。',
    };
  }

  const now = Date.now();
  const sources: VideoSource[] = [];
  for (let i = 0; i < candidateList.length; i++) {
    const entry = candidateList[i];
    const name = String(entry.name || entry.title || entry.label || `导入源 ${i + 1}`).trim();
    const rawUrl = String(entry.apiUrl || entry.api || entry.url || '').trim();
    if (!rawUrl || !isValidHttpUrl(rawUrl)) continue;
    const idRaw = String(entry.id || entry.key || `custom-${now}-${i}`).trim();
    sources.push({
      id: idRaw.replace(/[^a-zA-Z0-9_-]/g, '_'),
      name,
      apiUrl: normalizeApiUrl(rawUrl),
      enabled: entry.enabled !== false,
      isMock: false,
      latencyMs: null,
      status: undefined,
      lastChecked: '待测速',
    });
  }

  if (sources.length === 0) {
    return {
      sources: [],
      error: '所有条目的接口地址均不是有效的 http/https URL。',
    };
  }

  return { sources };
}

export function formatTimeMs(ms: number, forceHours = false): string {
  const safe = Math.max(0, Math.floor(ms / 1000));
  const h = Math.floor(safe / 3600);
  const m = Math.floor((safe % 3600) / 60);
  const s = safe % 60;
  const pad = (n: number) => String(n).padStart(2, '0');
  if (h > 0 || forceHours) {
    return `${pad(h)}:${pad(m)}:${pad(s)}`;
  }
  return `${pad(m)}:${pad(s)}`;
}
