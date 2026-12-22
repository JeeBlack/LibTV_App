import { CmsCategory, VideoSource, VodSummary } from '../types';
import {
  DEMO_MOCK_SOURCE_ID,
  getMockVodDetail,
  getMockVodList,
  MOCK_CATEGORIES,
  searchMockVods,
} from '../data/mockSource';
import { normalizeApiUrl, parsePlayRoutes, stripHtml } from './cmsParser';

const DEFAULT_TIMEOUT_MS = 10000;
const CMS_PROXY_ENDPOINT = '/api/cms-proxy';

// 自动屏蔽成人/敏感分类，保障日常浏览安全纯净
const BLOCKED_CATEGORY_KEYWORDS = [
  '伦理',
  '福利',
  '三级',
  '情色',
  '色情',
  '成人',
  '里番',
  '午夜',
  '写真',
  '热舞',
  '无码',
  '有码',
  '激情',
  'AV',
];

function isBlockedCategoryName(name?: string): boolean {
  if (!name) return false;
  const upper = name.toUpperCase();
  return BLOCKED_CATEGORY_KEYWORDS.some((kw) => upper.includes(kw));
}

// 缓存各源的真实分类列表，避免每次翻页重复请求 ?ac=list
const categoryCache = new Map<string, CmsCategory[]>();

async function fetchJsonRaw(url: string, timeoutMs: number): Promise<unknown> {
  const controller = new AbortController();
  const timer = window.setTimeout(() => controller.abort(), timeoutMs);
  try {
    const res = await fetch(url, { signal: controller.signal });
    if (!res.ok) {
      const err = new Error(`HTTP ${res.status}`) as Error & { status?: number };
      err.status = res.status;
      throw err;
    }
    return await res.json();
  } finally {
    window.clearTimeout(timer);
  }
}

/**
 * 通过本地同源转发代理请求外部苹果 CMS V10 接口以解决浏览器 CORS 限制；
 * 若处于无代理的纯静态部署环境（代理端点返回 404），自动降级尝试浏览器直连。
 */
async function fetchJsonWithTimeout(targetUrl: string, timeoutMs = DEFAULT_TIMEOUT_MS): Promise<unknown> {
  const proxiedUrl = `${CMS_PROXY_ENDPOINT}?url=${encodeURIComponent(targetUrl)}`;
  try {
    return await fetchJsonRaw(proxiedUrl, timeoutMs);
  } catch (proxyErr) {
    const status = (proxyErr as { status?: number } | null)?.status;
    // 仅在同源代理端点不存在（纯静态托管）时回退直连
    if (status === 404) {
      return await fetchJsonRaw(targetUrl, timeoutMs);
    }
    throw proxyErr;
  }
}

interface RawCmsVod {
  vod_id?: string | number;
  vod_name?: string;
  vod_pic?: string;
  vod_remarks?: string;
  type_name?: string;
  type_id?: string | number;
  vod_year?: string;
  vod_area?: string;
  vod_score?: string;
  vod_actor?: string;
  vod_director?: string;
  vod_content?: string;
  vod_play_from?: string;
  vod_play_url?: string;
}

interface RawCmsResponse {
  list?: RawCmsVod[];
  class?: Array<{ type_id?: string | number; type_name?: string }>;
}

function normalizeCategories(rawClasses?: Array<{ type_id?: string | number; type_name?: string }>): CmsCategory[] {
  if (!Array.isArray(rawClasses) || rawClasses.length === 0) return [];
  const filtered = rawClasses
    .map((c) => ({
      type_id: String(c.type_id ?? '').trim(),
      type_name: String(c.type_name ?? '').trim(),
    }))
    .filter((c) => c.type_id && c.type_name && !isBlockedCategoryName(c.type_name))
    .slice(0, 14);

  if (filtered.length === 0) return [];
  return [{ type_id: '', type_name: '最新' }, ...filtered];
}

async function fetchSourceCategories(base: string): Promise<CmsCategory[]> {
  const cached = categoryCache.get(base);
  if (cached && cached.length > 1) return cached;

  try {
    const data = (await fetchJsonWithTimeout(`${base}?ac=list&pg=1`, 7000)) as RawCmsResponse;
    const cats = normalizeCategories(data.class);
    if (cats.length > 1) {
      categoryCache.set(base, cats);
      return cats;
    }
  } catch {
    // 分类拉取失败时静默降级为默认分类
  }
  return [];
}

function mapRawVod(source: VideoSource, raw: RawCmsVod, latencyMs?: number): VodSummary {
  const playFrom = String(raw.vod_play_from || '');
  const playUrl = String(raw.vod_play_url || '');
  return {
    sourceId: source.id,
    sourceName: source.name,
    vodId: String(raw.vod_id ?? ''),
    vodName: String(raw.vod_name || '未命名影片'),
    vodPic: String(raw.vod_pic || ''),
    vodRemarks: String(raw.vod_remarks || ''),
    typeName: String(raw.type_name || ''),
    typeId: raw.type_id !== undefined ? String(raw.type_id) : undefined,
    vodYear: String(raw.vod_year || ''),
    vodArea: String(raw.vod_area || ''),
    vodScore: raw.vod_score ? String(raw.vod_score) : undefined,
    vodActor: raw.vod_actor ? String(raw.vod_actor) : undefined,
    vodDirector: raw.vod_director ? String(raw.vod_director) : undefined,
    vodContent: stripHtml(raw.vod_content),
    vodPlayFrom: playFrom,
    vodPlayUrl: playUrl,
    routes: parsePlayRoutes(playFrom, playUrl),
    latencyMs,
  };
}

export async function fetchVodList(
  source: VideoSource,
  typeId = '',
  page = 1
): Promise<{ items: VodSummary[]; categories: CmsCategory[]; notice?: string }> {
  if (source.isMock || source.id === DEMO_MOCK_SOURCE_ID) {
    await new Promise((r) => setTimeout(r, 120));
    return {
      items: getMockVodList(typeId, page),
      categories: MOCK_CATEGORIES,
    };
  }

  const base = normalizeApiUrl(source.apiUrl);
  const params = new URLSearchParams({ ac: 'videolist', pg: String(page) });
  if (typeId) params.set('t', typeId);

  try {
    const start = performance.now();
    // 大多数苹果 CMS V10 接口仅在 ac=list 返回分类，首次加载时并发拉取分类并缓存
    const needCategories = !categoryCache.has(base);
    const [data, fetchedCats] = await Promise.all([
      fetchJsonWithTimeout(`${base}?${params.toString()}`) as Promise<RawCmsResponse>,
      needCategories ? fetchSourceCategories(base) : Promise.resolve(categoryCache.get(base) || []),
    ]);
    const latency = Math.round(performance.now() - start);
    const list = (Array.isArray(data.list) ? data.list : []).filter(
      (raw) => !isBlockedCategoryName(raw.type_name)
    );

    const inlineCats = normalizeCategories(data.class);
    if (inlineCats.length > 1) {
      categoryCache.set(base, inlineCats);
    }
    const finalCats =
      inlineCats.length > 1
        ? inlineCats
        : fetchedCats.length > 1
        ? fetchedCats
        : [{ type_id: '', type_name: '最新' }];

    return {
      items: list.map((raw) => mapRawVod(source, raw, latency)),
      categories: finalCats,
    };
  } catch (err) {
    const message = err instanceof Error ? err.message : '网络请求失败';
    return {
      items: [],
      categories: categoryCache.get(base) || [{ type_id: '', type_name: '最新' }],
      notice: `外部源「${source.name}」请求失败（${message}）。可尝试切换其他已启用源，或切回内置 Demo Mock Source 体验。`,
    };
  }
}

export async function searchAllEnabledSources(
  sources: VideoSource[],
  keyword: string,
  onBatch?: (partial: VodSummary[], completedCount: number, failedCount: number) => void
): Promise<{ results: VodSummary[]; failedSources: string[] }> {
  const enabled = sources.filter((s) => s.enabled);
  const q = keyword.trim();
  if (!q || enabled.length === 0) {
    return { results: [], failedSources: [] };
  }

  let completed = 0;
  let failed = 0;
  const accumulated: VodSummary[] = [];
  const failedSources: string[] = [];

  await Promise.allSettled(
    enabled.map(async (source) => {
      try {
        if (source.isMock || source.id === DEMO_MOCK_SOURCE_ID) {
          await new Promise((r) => setTimeout(r, 90));
          const hits = searchMockVods(q);
          accumulated.push(...hits);
          completed += 1;
          onBatch?.([...accumulated], completed, failed);
          return;
        }

        const base = normalizeApiUrl(source.apiUrl);
        const start = performance.now();
        const data = (await fetchJsonWithTimeout(
          `${base}?ac=videolist&wd=${encodeURIComponent(q)}`,
          DEFAULT_TIMEOUT_MS
        )) as RawCmsResponse;
        const latency = Math.round(performance.now() - start);
        const hits = (Array.isArray(data.list) ? data.list : [])
          .filter((raw) => !isBlockedCategoryName(raw.type_name))
          .map((raw) => mapRawVod(source, raw, latency));
        accumulated.push(...hits);
        completed += 1;
        onBatch?.([...accumulated], completed, failed);
      } catch {
        failed += 1;
        failedSources.push(source.name);
        onBatch?.([...accumulated], completed, failed);
      }
    })
  );

  accumulated.sort((a, b) => (a.latencyMs ?? 9999) - (b.latencyMs ?? 9999));
  return { results: accumulated, failedSources };
}

export async function fetchVodDetail(
  source: VideoSource | undefined,
  vodId: string
): Promise<VodSummary | null> {
  if (!source || source.isMock || source.id === DEMO_MOCK_SOURCE_ID) {
    await new Promise((r) => setTimeout(r, 80));
    return getMockVodDetail(vodId);
  }

  try {
    const base = normalizeApiUrl(source.apiUrl);
    const start = performance.now();
    const data = (await fetchJsonWithTimeout(
      `${base}?ac=detail&ids=${encodeURIComponent(vodId)}`
    )) as RawCmsResponse;
    const latency = Math.round(performance.now() - start);
    const first = Array.isArray(data.list) ? data.list[0] : null;
    if (!first) return null;
    return mapRawVod(source, first, latency);
  } catch {
    return null;
  }
}

export async function pingSource(source: VideoSource): Promise<{ latencyMs: number | null; status: 'online' | 'slow' | 'timeout' }> {
  if (source.isMock || source.id === DEMO_MOCK_SOURCE_ID) {
    await new Promise((r) => setTimeout(r, 220 + Math.random() * 160));
    const ms = Math.round(18 + Math.random() * 24);
    return { latencyMs: ms, status: 'online' };
  }

  const start = performance.now();
  try {
    const base = normalizeApiUrl(source.apiUrl);
    await fetchJsonWithTimeout(`${base}?ac=list&pg=1`, 7000);
    const ms = Math.round(performance.now() - start);
    return {
      latencyMs: ms,
      status: ms > 1800 ? 'slow' : 'online',
    };
  } catch {
    return { latencyMs: null, status: 'timeout' };
  }
}
