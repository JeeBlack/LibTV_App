import { CmsCategory, VideoSource, VodSummary } from '../types';
import {
  DEMO_MOCK_SOURCE_ID,
  getMockVodDetail,
  getMockVodList,
  MOCK_CATEGORIES,
  searchMockVods,
} from '../data/mockSource';
import { normalizeApiUrl, parsePlayRoutes, stripHtml } from './cmsParser';

const DEFAULT_TIMEOUT_MS = 8000;

async function fetchJsonWithTimeout(url: string, timeoutMs = DEFAULT_TIMEOUT_MS): Promise<unknown> {
  const controller = new AbortController();
  const timer = window.setTimeout(() => controller.abort(), timeoutMs);
  try {
    const res = await fetch(url, { signal: controller.signal });
    if (!res.ok) {
      throw new Error(`HTTP ${res.status}`);
    }
    return await res.json();
  } finally {
    window.clearTimeout(timer);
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
    const data = (await fetchJsonWithTimeout(`${base}?${params.toString()}`)) as RawCmsResponse;
    const latency = Math.round(performance.now() - start);
    const list = Array.isArray(data.list) ? data.list : [];
    const categories: CmsCategory[] = [
      { type_id: '', type_name: '最新' },
      ...(Array.isArray(data.class)
        ? data.class
            .slice(0, 12)
            .map((c) => ({
              type_id: String(c.type_id ?? ''),
              type_name: String(c.type_name ?? '').trim(),
            }))
            .filter((c) => c.type_id && c.type_name)
        : []),
    ];

    return {
      items: list.map((raw) => mapRawVod(source, raw, latency)),
      categories: categories.length > 1 ? categories : MOCK_CATEGORIES,
    };
  } catch (err) {
    const message = err instanceof Error ? err.message : '网络请求失败';
    return {
      items: [],
      categories: MOCK_CATEGORIES,
      notice: `外部源「${source.name}」在浏览器预览中无法直连（可能是 CORS 跨域限制或超时：${message}）。在原生 Android 客户端中无 CORS 限制，或可切回内置 Demo Mock Source 体验。`,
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
        const hits = (Array.isArray(data.list) ? data.list : []).map((raw) =>
          mapRawVod(source, raw, latency)
        );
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
    return getMockVodDetail(vodId);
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
    await fetchJsonWithTimeout(`${base}?ac=list&pg=1`, 5000);
    const ms = Math.round(performance.now() - start);
    return {
      latencyMs: ms,
      status: ms > 220 ? 'slow' : 'online',
    };
  } catch {
    return { latencyMs: null, status: 'timeout' };
  }
}
