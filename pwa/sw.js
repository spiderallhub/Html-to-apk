const SHELL_CACHE = 'aether-shell-v1';
const ART_CACHE = 'aether-artwork-v1';
const API_CACHE = 'aether-api-v1';
const MAX_ART_ENTRIES = 120;
const MAX_API_ENTRIES = 40;

const SHELL_ASSETS = [
  '/',
  '/index.html',
  '/manifest.json',
  '/css/styles.css',
  '/js/des.js',
  '/js/storage.js',
  '/js/lyrics.js',
  '/js/ambient.js',
  '/js/api.js',
  '/js/player.js',
  '/js/pwa.js',
  '/js/app.js',
  '/fonts/inter.ttf',
  '/fonts/plus_jakarta_sans.ttf',
  '/icons/icon-192x192.png',
  '/icons/icon-512x512.png',
  '/icons/apple-touch-icon.png',
];

self.addEventListener('install', (event) => {
  event.waitUntil(
    caches.open(SHELL_CACHE)
      .then((cache) => cache.addAll(SHELL_ASSETS))
      .then(() => self.skipWaiting()),
  );
});

self.addEventListener('activate', (event) => {
  const validCaches = new Set([SHELL_CACHE, ART_CACHE, API_CACHE]);
  event.waitUntil(
    caches.keys()
      .then((keys) => Promise.all(
        keys.filter((key) => !validCaches.has(key)).map((key) => caches.delete(key)),
      ))
      .then(() => self.clients.claim()),
  );
});

self.addEventListener('message', (event) => {
  if (event.data && event.data.type === 'SKIP_WAITING') {
    self.skipWaiting();
  }
});

function isAudioOrStreamRequest(request, url) {
  if (request.headers.has('range')) return true;
  if (request.destination === 'audio' || request.destination === 'video') return true;
  if (url.pathname.startsWith('/api/stream')) return true;
  const lower = url.href.toLowerCase();
  return (
    lower.includes('.mp3') ||
    lower.includes('.mp4') ||
    lower.includes('.m4a') ||
    lower.includes('.webm') ||
    lower.includes('.m3u8') ||
    lower.includes('.ts') ||
    lower.includes('googlevideo.com') ||
    lower.includes('saavncdn.com') ||
    lower.includes('/stream')
  );
}

function isImageRequest(request, url) {
  return (
    request.destination === 'image' ||
    url.pathname.startsWith('/icons/') ||
    url.pathname.startsWith('/api/image') ||
    /\.(png|jpg|jpeg|webp|gif|svg)(\?|$)/i.test(url.pathname)
  );
}

function isMetadataApiRequest(url) {
  return (
    url.pathname.startsWith('/api/saavn') ||
    url.pathname.startsWith('/api/yt-search') ||
    url.hostname.includes('lrclib.net') ||
    url.hostname.includes('audius.co') ||
    url.hostname.includes('itunes.apple.com')
  );
}

async function trimCache(cacheName, maxEntries) {
  const cache = await caches.open(cacheName);
  const keys = await cache.keys();
  if (keys.length > maxEntries) {
    const excess = keys.length - maxEntries;
    await Promise.all(keys.slice(0, excess).map((req) => cache.delete(req)));
  }
}

self.addEventListener('fetch', (event) => {
  const { request } = event;
  if (request.method !== 'GET') return;

  const url = new URL(request.url);
  if (url.protocol !== 'http:' && url.protocol !== 'https:') return;

  // Never intercept byte-range or audio/HLS streams so scrubbing & media playback stay native
  if (isAudioOrStreamRequest(request, url)) return;

  // Navigation requests: serve cached app shell immediately if offline
  if (request.mode === 'navigate') {
    event.respondWith(
      fetch(request)
        .then((response) => {
          if (response && response.ok) {
            const copy = response.clone();
            caches.open(SHELL_CACHE).then((cache) => cache.put('/index.html', copy));
          }
          return response;
        })
        .catch(() => caches.match('/index.html').then((res) => res || caches.match('/'))),
    );
    return;
  }

  // Same-origin static shell assets: Cache-First with background refresh
  if (url.origin === self.location.origin && !url.pathname.startsWith('/api/')) {
    event.respondWith(
      caches.match(request).then((cached) => {
        const networkPromise = fetch(request)
          .then((response) => {
            if (response && response.ok) {
              const copy = response.clone();
              caches.open(SHELL_CACHE).then((cache) => cache.put(request, copy));
            }
            return response;
          })
          .catch(() => null);
        return cached || networkPromise;
      }),
    );
    return;
  }

  // Album artwork: Stale-While-Revalidate with bounded cache for low-RAM devices
  if (isImageRequest(request, url)) {
    event.respondWith(
      caches.open(ART_CACHE).then(async (cache) => {
        const cached = await cache.match(request);
        const networkPromise = fetch(request)
          .then((response) => {
            if (response && (response.ok || response.type === 'opaque')) {
              cache.put(request, response.clone()).then(() => trimCache(ART_CACHE, MAX_ART_ENTRIES));
            }
            return response;
          })
          .catch(() => null);
        return cached || networkPromise || Response.error();
      }),
    );
    return;
  }

  // Metadata / Lyrics / Catalog API: Network-First with offline cache fallback
  if (isMetadataApiRequest(url)) {
    event.respondWith(
      caches.open(API_CACHE).then(async (cache) => {
        try {
          const response = await fetch(request);
          if (response && response.ok) {
            cache.put(request, response.clone()).then(() => trimCache(API_CACHE, MAX_API_ENTRIES));
          }
          return response;
        } catch {
          const cached = await cache.match(request);
          if (cached) return cached;
          return new Response(JSON.stringify({ offline: true, error: 'Offline' }), {
            status: 503,
            headers: { 'Content-Type': 'application/json' },
          });
        }
      }),
    );
  }
});
