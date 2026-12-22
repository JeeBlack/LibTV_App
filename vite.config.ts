import tailwindcss from '@tailwindcss/vite';
import react from '@vitejs/plugin-react';
import fs from 'fs';
import type { IncomingMessage, ServerResponse } from 'http';
import path from 'path';
import {defineConfig, type Plugin} from 'vite';

const CMS_PROXY_PATH = '/api/cms-proxy';
const PROXY_TIMEOUT_MS = 10000;
const MAX_PROXY_BYTES = 6 * 1024 * 1024;

function isPrivateOrBlockedHost(hostname: string): boolean {
  const host = hostname.trim().toLowerCase().replace(/^\[|\]$/g, '');
  if (!host) return true;
  if (
    host === 'localhost' ||
    host.endsWith('.localhost') ||
    host.endsWith('.local') ||
    host === '0.0.0.0' ||
    host === '::1' ||
    host === '::'
  ) {
    return true;
  }
  // 屏蔽私有网段 IPv4（防止 SSRF 探测内网）
  const ipv4Match = host.match(/^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$/);
  if (ipv4Match) {
    const [a, b] = [Number(ipv4Match[1]), Number(ipv4Match[2])];
    if (
      a === 10 ||
      a === 127 ||
      a === 0 ||
      (a === 169 && b === 254) ||
      (a === 192 && b === 168) ||
      (a === 172 && b >= 16 && b <= 31) ||
      (a === 100 && b >= 64 && b <= 127)
    ) {
      return true;
    }
  }
  // 屏蔽 IPv6 链路本地与唯一本地地址
  if (host.startsWith('fc') || host.startsWith('fd') || host.startsWith('fe80:')) {
    return true;
  }
  return false;
}

function sendJsonError(res: ServerResponse, statusCode: number, message: string): void {
  res.statusCode = statusCode;
  res.setHeader('Content-Type', 'application/json; charset=utf-8');
  res.setHeader('Access-Control-Allow-Origin', '*');
  res.setHeader('Cache-Control', 'no-store');
  res.end(JSON.stringify({ error: message }));
}

function createCmsProxyMiddleware() {
  return async (req: IncomingMessage, res: ServerResponse, next: () => void) => {
    const reqUrl = req.url || '';
    const pathname = reqUrl.split('?')[0];
    if (pathname !== CMS_PROXY_PATH) {
      next();
      return;
    }

    if (req.method === 'OPTIONS') {
      res.statusCode = 204;
      res.setHeader('Access-Control-Allow-Origin', '*');
      res.setHeader('Access-Control-Allow-Methods', 'GET, OPTIONS');
      res.setHeader('Access-Control-Allow-Headers', 'Content-Type');
      res.end();
      return;
    }

    if (req.method !== 'GET') {
      sendJsonError(res, 405, '仅支持 GET 请求');
      return;
    }

    const parsedReq = new URL(reqUrl, 'http://localhost');
    const targetRaw = parsedReq.searchParams.get('url')?.trim() || '';
    if (!targetRaw) {
      sendJsonError(res, 400, '缺少 url 参数');
      return;
    }

    let targetUrl: URL;
    try {
      targetUrl = new URL(targetRaw);
    } catch {
      sendJsonError(res, 400, '无效的目标 URL');
      return;
    }

    if (targetUrl.protocol !== 'http:' && targetUrl.protocol !== 'https:') {
      sendJsonError(res, 400, '仅支持 http/https 协议');
      return;
    }

    if (isPrivateOrBlockedHost(targetUrl.hostname)) {
      sendJsonError(res, 403, '禁止代理内网或本地地址');
      return;
    }

    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), PROXY_TIMEOUT_MS);

    try {
      const upstream = await fetch(targetUrl.toString(), {
        method: 'GET',
        signal: controller.signal,
        redirect: 'follow',
        headers: {
          'User-Agent':
            'Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36',
          Accept: 'application/json, text/plain, */*',
        },
      });

      const finalUrl = new URL(upstream.url || targetUrl.toString());
      if (isPrivateOrBlockedHost(finalUrl.hostname)) {
        sendJsonError(res, 403, '上游重定向至受限地址');
        return;
      }

      const arrayBuf = await upstream.arrayBuffer();
      if (arrayBuf.byteLength > MAX_PROXY_BYTES) {
        sendJsonError(res, 502, '上游响应体积超过限制');
        return;
      }

      const contentType = upstream.headers.get('content-type') || 'application/json; charset=utf-8';
      res.statusCode = upstream.status;
      res.setHeader('Content-Type', contentType);
      res.setHeader('Access-Control-Allow-Origin', '*');
      res.setHeader('Cache-Control', 'no-store');
      res.end(Buffer.from(arrayBuf));
    } catch (err) {
      const isAbort = err instanceof Error && err.name === 'AbortError';
      sendJsonError(
        res,
        isAbort ? 504 : 502,
        isAbort ? '上游 CMS 接口请求超时' : `上游请求失败: ${err instanceof Error ? err.message : '未知错误'}`
      );
    } finally {
      clearTimeout(timer);
    }
  };
}

function cmsProxyPlugin(): Plugin {
  const middleware = createCmsProxyMiddleware();
  return {
    name: 'libreplay-cms-proxy',
    configureServer(server) {
      server.middlewares.use(middleware);
    },
    configurePreviewServer(server) {
      server.middlewares.use(middleware);
    },
  };
}

export default defineConfig(() => {
  return {
    plugins: [
      react(),
      tailwindcss(),
      cmsProxyPlugin(),
      // Copies src/assets into dist/ so root-relative URLs like
      // "/src/assets/images/..." (e.g. generate_image output) still resolve
      // in production builds. Do not remove.
      {
        name: 'copy-unbundled-src-assets',
        apply: 'build',
        closeBundle(error?: Error): void {
          if (error) {
            return;
          }
          const distDir = path.resolve(__dirname, 'dist');
          const srcAssets = path.resolve(__dirname, 'src/assets');
          const distAssets = path.resolve(distDir, 'src/assets');
          if (fs.existsSync(distDir) && fs.existsSync(srcAssets)) {
            fs.cpSync(srcAssets, distAssets, {recursive: true, force: true});
          }
        },
      },
    ],
    // Pre-bundle pre-installed React hook libraries at boot so lazy discovery
    // with HMR disabled cannot split React across mismatched .vite/deps hashes.
    optimizeDeps: {
      include: ['react', 'react-dom', 'react-dom/client', 'lucide-react'],
    },
    resolve: {
      dedupe: ['react', 'react-dom'],
      alias: {
        '@': path.resolve(__dirname, '.'),
      },
    },
    server: {
      // HMR is disabled in AI Studio via DISABLE_HMR env var.
      // Do not modify—file watching is disabled to prevent flickering during agent edits.
      hmr: process.env.DISABLE_HMR !== 'true',
      // Disable file watching when DISABLE_HMR is true to save CPU during agent edits.
      watch: process.env.DISABLE_HMR === 'true' ? null : {},
    },
  };
});
