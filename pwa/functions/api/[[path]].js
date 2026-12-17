const ALLOWED_IMAGE_HOSTS = [
  'saavncdn.com',
  'mzstatic.com',
  'googleusercontent.com',
  'ytimg.com',
  'audius.co',
  'ggpht.com',
];

const ALLOWED_STREAM_HOSTS = [
  'saavncdn.com',
  'audius.co',
  'googlevideo.com',
  'pipedproxy',
  'piped',
  'invidious',
  'nadeko.net',
  'nerdvpn.de',
  'artemislena.eu',
  'cobalt.tools',
];

const PIPED_INSTANCES = [
  'https://pipedapi.kavin.rocks',
  'https://api.piped.yt',
  'https://pipedapi.adminforge.de',
];

const INVIDIOUS_INSTANCES = [
  'https://inv.nadeko.net',
  'https://invidious.nerdvpn.de',
  'https://yt.artemislena.eu',
];

const COBALT_INSTANCES = [
  'https://api.cobalt.tools',
  'https://cobalt-api.kwiatekmiki.com',
];

const UA_PRESETS = {
  web: 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36',
  vr: 'com.google.android.apps.youtube.vr.oculus/1.61.48 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip',
  testsuite: 'com.google.android.youtube/1.9 (Linux; U; Android 14) gzip',
  ios: 'com.google.ios.youtube/20.03.02 (iPhone16,2; U; CPU iOS 18_2_1 like Mac OS X;)',
};

let cachedVisitorData = '';

function corsHeaders(extra = {}) {
  return {
    'Access-Control-Allow-Origin': '*',
    'Access-Control-Allow-Methods': 'GET, POST, OPTIONS',
    'Access-Control-Allow-Headers': 'Content-Type, Range',
    'Access-Control-Expose-Headers': 'Content-Length, Content-Range, Accept-Ranges, Content-Type',
    ...extra,
  };
}

function jsonResponse(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: corsHeaders({ 'Content-Type': 'application/json; charset=utf-8' }),
  });
}

function isAllowedHost(urlString, allowList) {
  try {
    const parsed = new URL(urlString);
    if (parsed.protocol !== 'https:' && parsed.protocol !== 'http:') return false;
    const host = parsed.hostname.toLowerCase();
    return allowList.some((allowed) => host === allowed || host.endsWith(`.${allowed}`) || host.includes(allowed));
  } catch {
    return false;
  }
}

async function getVisitorData() {
  if (cachedVisitorData) return cachedVisitorData;
  try {
    const res = await fetch('https://www.youtube.com/youtubei/v1/visitor_id?prettyPrint=false', {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'User-Agent': UA_PRESETS.web,
        Origin: 'https://www.youtube.com',
      },
      body: JSON.stringify({
        context: {
          client: { clientName: 'WEB_REMIX', clientVersion: '1.20241120.01.00', hl: 'en', gl: 'IN' },
        },
      }),
      signal: AbortSignal.timeout(4000),
    });
    if (!res.ok) return '';
    const json = await res.json();
    const vd = json?.responseContext?.visitorData || '';
    if (vd) cachedVisitorData = vd;
    return vd;
  } catch {
    return '';
  }
}

function parseDurationToMs(text) {
  const parts = String(text || '').trim().split(':').map((p) => Number.parseInt(p, 10));
  if (parts.length < 2 || parts.length > 3 || parts.some((n) => !Number.isFinite(n))) return 0;
  const sec = parts.length === 2 ? parts[0] * 60 + parts[1] : parts[0] * 3600 + parts[1] * 60 + parts[2];
  return sec * 1000;
}

function upgradeYtThumb(rawUrl, videoId) {
  if (rawUrl && (rawUrl.includes('lh3.googleusercontent.com') || rawUrl.includes('yt3.ggpht.com'))) {
    return `${rawUrl.split('=')[0]}=w544-h544-l90-rj`;
  }
  return `https://i.ytimg.com/vi/${videoId}/hqdefault.jpg`;
}

function collectYtmItems(node, out) {
  if (!node || typeof node !== 'object') return;
  if (Array.isArray(node)) {
    for (const item of node) collectYtmItems(item, out);
    return;
  }
  if (node.musicCardShelfRenderer) {
    out.push({ type: 'card', renderer: node.musicCardShelfRenderer });
    collectYtmItems(node.musicCardShelfRenderer.contents, out);
    return;
  }
  if (node.musicResponsiveListItemRenderer) {
    out.push({ type: 'row', renderer: node.musicResponsiveListItemRenderer });
    return;
  }
  for (const val of Object.values(node)) {
    collectYtmItems(val, out);
  }
}

function parseYtmCard(r) {
  const videoId =
    r?.title?.runs?.[0]?.navigationEndpoint?.watchEndpoint?.videoId ||
    r?.onTap?.watchEndpoint?.videoId ||
    r?.buttons?.[0]?.buttonRenderer?.command?.watchEndpoint?.videoId;
  if (!videoId) return null;

  const title = (r?.title?.runs || []).map((x) => x?.text || '').join('').trim();
  if (!title) return null;

  const skipWords = new Set(['•', '&', ',', 'song', 'video', 'single', 'ep', 'album']);
  const parts = (r?.subtitle?.runs || [])
    .map((x) => String(x?.text || '').trim())
    .filter((t) => t && !skipWords.has(t.toLowerCase()));

  const artist = parts[0] || 'Unknown Artist';
  let durationMs = 0;
  let album = '';
  for (const p of parts.slice(1)) {
    const d = parseDurationToMs(p);
    if (d > 0) durationMs = d;
    else if (!album && !/views|plays/i.test(p)) album = p;
  }

  const thumbs = r?.thumbnail?.musicThumbnailRenderer?.thumbnail?.thumbnails || [];
  const rawThumb = thumbs[thumbs.length - 1]?.url || '';
  const highRes = upgradeYtThumb(rawThumb, videoId);
  return {
    id: videoId,
    title,
    artist,
    album,
    durationMs,
    artworkUrl: rawThumb || highRes,
    highResArtworkUrl: highRes,
    source: 'YOUTUBE_MUSIC',
  };
}

function parseYtmRow(r) {
  const videoId =
    r?.playlistItemData?.videoId ||
    r?.overlay?.musicItemThumbnailOverlayRenderer?.content?.musicPlayButtonRenderer?.playNavigationEndpoint?.watchEndpoint?.videoId;
  if (!videoId) return null;

  const cols = r?.flexColumns || [];
  const title = (cols[0]?.musicResponsiveListItemFlexColumnRenderer?.text?.runs || [])
    .map((x) => x?.text || '')
    .join('')
    .trim();
  if (!title) return null;

  const skipWords = new Set(['•', '&', ',', 'song', 'video', 'single', 'ep', 'album']);
  const parts = (cols[1]?.musicResponsiveListItemFlexColumnRenderer?.text?.runs || [])
    .map((x) => String(x?.text || '').trim())
    .filter((t) => t && !skipWords.has(t.toLowerCase()));

  const artist = parts[0] || 'Unknown Artist';
  let durationMs = 0;
  let album = '';
  for (const p of parts.slice(1)) {
    const d = parseDurationToMs(p);
    if (d > 0) durationMs = d;
    else if (!album && !/views|plays/i.test(p)) album = p;
  }

  const thumbs = r?.thumbnail?.musicThumbnailRenderer?.thumbnail?.thumbnails || [];
  const rawThumb = thumbs[thumbs.length - 1]?.url || '';
  const highRes = upgradeYtThumb(rawThumb, videoId);
  return {
    id: videoId,
    title,
    artist,
    album,
    durationMs,
    artworkUrl: rawThumb || highRes,
    highResArtworkUrl: highRes,
    source: 'YOUTUBE_MUSIC',
  };
}

function collectWebVideos(node, out) {
  if (!node || typeof node !== 'object') return;
  if (Array.isArray(node)) {
    for (const item of node) collectWebVideos(item, out);
    return;
  }
  if (node.videoRenderer) {
    out.push(node.videoRenderer);
    return;
  }
  for (const val of Object.values(node)) {
    collectWebVideos(val, out);
  }
}

async function searchInnertubeMusic(query, limit, visitorData, songsOnly) {
  const payload = {
    context: {
      client: {
        clientName: 'WEB_REMIX',
        clientVersion: '1.20241120.01.00',
        hl: 'en',
        gl: 'IN',
        ...(visitorData ? { visitorData } : {}),
      },
    },
    query,
    ...(songsOnly ? { params: 'EgWKAQIIAWoKEAoQBRAKEAMQBA%3D%3D' } : {}),
  };
  const headers = {
    'Content-Type': 'application/json',
    'User-Agent': UA_PRESETS.web,
    Origin: 'https://music.youtube.com',
    Referer: 'https://music.youtube.com/',
    'X-YouTube-Client-Name': '67',
    'X-YouTube-Client-Version': '1.20241120.01.00',
  };
  if (visitorData) headers['X-Goog-Visitor-Id'] = visitorData;

  const res = await fetch('https://music.youtube.com/youtubei/v1/search?prettyPrint=false', {
    method: 'POST',
    headers,
    body: JSON.stringify(payload),
    signal: AbortSignal.timeout(6000),
  });
  if (!res.ok) return [];
  const root = await res.json();
  const collected = [];
  collectYtmItems(root, collected);
  const songs = [];
  const seen = new Set();
  for (const item of collected) {
    const parsed = item.type === 'card' ? parseYtmCard(item.renderer) : parseYtmRow(item.renderer);
    if (parsed && !seen.has(parsed.id)) {
      seen.add(parsed.id);
      songs.push(parsed);
      if (songs.length >= limit) break;
    }
  }
  return songs;
}

async function searchInnertubeWebVideos(query, limit, visitorData) {
  const headers = {
    'Content-Type': 'application/json',
    'User-Agent': UA_PRESETS.web,
    Origin: 'https://www.youtube.com',
    Referer: 'https://www.youtube.com/',
    'X-YouTube-Client-Name': '1',
    'X-YouTube-Client-Version': '2.20241120.01.00',
  };
  if (visitorData) headers['X-Goog-Visitor-Id'] = visitorData;

  const res = await fetch('https://www.youtube.com/youtubei/v1/search?prettyPrint=false', {
    method: 'POST',
    headers,
    body: JSON.stringify({
      context: {
        client: {
          clientName: 'WEB',
          clientVersion: '2.20241120.01.00',
          hl: 'en',
          gl: 'IN',
          ...(visitorData ? { visitorData } : {}),
        },
      },
      query,
    }),
    signal: AbortSignal.timeout(6000),
  });
  if (!res.ok) return [];
  const root = await res.json();
  const renderers = [];
  collectWebVideos(root, renderers);
  const songs = [];
  const seen = new Set();
  for (const r of renderers) {
    const id = r?.videoId;
    const title = (r?.title?.runs || []).map((x) => x?.text || '').join('').trim();
    if (!id || !title || seen.has(id)) continue;
    const durationMs = parseDurationToMs(r?.lengthText?.simpleText || '');
    if (durationMs > 0 && durationMs <= 35_000) continue;
    seen.add(id);
    const artist = r?.ownerText?.runs?.[0]?.text?.trim() || 'YouTube';
    const thumbs = r?.thumbnail?.thumbnails || [];
    const rawThumb = thumbs[thumbs.length - 1]?.url || '';
    const highRes = upgradeYtThumb(rawThumb, id);
    songs.push({
      id,
      title,
      artist,
      album: '',
      durationMs,
      artworkUrl: rawThumb || highRes,
      highResArtworkUrl: highRes,
      source: 'YOUTUBE_MUSIC',
    });
    if (songs.length >= limit) break;
  }
  return songs;
}

async function handleSaavn(url) {
  const target = `https://www.jiosaavn.com/api.php${url.search}`;
  const upstream = await fetch(target, {
    headers: {
      'User-Agent': UA_PRESETS.web,
      Accept: 'application/json, text/plain, */*',
      Referer: 'https://www.jiosaavn.com/',
    },
    signal: AbortSignal.timeout(9000),
  });
  const text = await upstream.text();
  return new Response(text, {
    status: upstream.status,
    headers: corsHeaders({
      'Content-Type': 'application/json; charset=utf-8',
      'Cache-Control': 'public, max-age=120',
    }),
  });
}

async function handleAudius(url) {
  const q = url.searchParams.get('q') || '';
  const encoded = encodeURIComponent(q);
  for (const host of ['https://discoveryprovider.audius.co', 'https://discoveryprovider2.audius.co']) {
    try {
      const upstream = await fetch(`${host}/v1/tracks/search?query=${encoded}&app_name=AetherPWA`, {
        headers: { Accept: 'application/json', 'User-Agent': UA_PRESETS.web },
        signal: AbortSignal.timeout(6000),
      });
      if (!upstream.ok) continue;
      const body = await upstream.text();
      return new Response(body, {
        status: 200,
        headers: corsHeaders({ 'Content-Type': 'application/json; charset=utf-8' }),
      });
    } catch {
      // Try next node
    }
  }
  return jsonResponse({ data: [] });
}

async function handleYtSearch(url) {
  const query = (url.searchParams.get('q') || '').trim();
  const limit = Math.min(Number(url.searchParams.get('limit') || 16), 24);
  if (!query) return jsonResponse({ items: [] });

  const visitorData = await getVisitorData();
  const songsOnly = await searchInnertubeMusic(query, limit, visitorData, true).catch(() => []);
  if (songsOnly.length >= 6) {
    return jsonResponse({ items: songsOnly.slice(0, limit) });
  }

  const [unfiltered, webVideos] = await Promise.all([
    searchInnertubeMusic(query, limit, visitorData, false).catch(() => []),
    searchInnertubeWebVideos(query, 10, visitorData).catch(() => []),
  ]);

  const seen = new Set();
  const merged = [];
  for (const s of [...songsOnly, ...unfiltered, ...webVideos]) {
    if (s && s.id && !seen.has(s.id)) {
      seen.add(s.id);
      merged.push(s);
      if (merged.length >= limit) break;
    }
  }
  return jsonResponse({ items: merged });
}

async function fetchInnertubePlayer(videoId, clientConfig, uaKey, clientId, clientVersion, visitorData) {
  try {
    const headers = {
      'Content-Type': 'application/json',
      'User-Agent': UA_PRESETS[uaKey],
      Origin: 'https://www.youtube.com',
      Referer: 'https://www.youtube.com/',
      'X-Goog-Api-Format-Version': '2',
      'X-YouTube-Client-Name': clientId,
      'X-YouTube-Client-Version': clientVersion,
    };
    if (visitorData) headers['X-Goog-Visitor-Id'] = visitorData;

    const res = await fetch('https://www.youtube.com/youtubei/v1/player?prettyPrint=false', {
      method: 'POST',
      headers,
      body: JSON.stringify({
        context: clientConfig,
        videoId,
        contentCheckOk: true,
        racyCheckOk: true,
        playbackContext: { contentPlaybackContext: { html5Preference: 'HTML5_PREF_WANTS' } },
      }),
      signal: AbortSignal.timeout(6000),
    });
    if (!res.ok) return null;
    const root = await res.json();
    const sd = root?.streamingData;
    if (!sd) return null;

    let bestUrl = null;
    let bestScore = -1;
    for (const fmt of sd.adaptiveFormats || []) {
      const mime = String(fmt?.mimeType || '');
      if (!mime.startsWith('audio/') || !fmt.url) continue;
      const score = Number(fmt.bitrate || 0) + (mime.includes('audio/mp4') ? 500000 : 0);
      if (score > bestScore) {
        bestScore = score;
        bestUrl = fmt.url;
      }
    }
    if (bestUrl) return { url: bestUrl, uaKey, isHls: false, proxied: true };

    if (sd.hlsManifestUrl) {
      return { url: sd.hlsManifestUrl, uaKey, isHls: true, proxied: true };
    }
    return null;
  } catch {
    return null;
  }
}

async function handleYtStream(url) {
  const videoId = (url.searchParams.get('id') || '').trim();
  if (!videoId || !/^[a-zA-Z0-9_-]{6,20}$/.test(videoId)) {
    return jsonResponse({ candidates: [] }, 400);
  }

  const visitorData = await getVisitorData();
  const innertubeTasks = [
    fetchInnertubePlayer(
      videoId,
      {
        client: {
          clientName: 'ANDROID_VR',
          clientVersion: '1.61.48',
          deviceMake: 'Oculus',
          deviceModel: 'Quest 3',
          osName: 'Android',
          osVersion: '12L',
          hl: 'en',
          gl: 'US',
          ...(visitorData ? { visitorData } : {}),
        },
      },
      'vr',
      '28',
      '1.61.48',
      visitorData,
    ),
    fetchInnertubePlayer(
      videoId,
      {
        client: {
          clientName: 'ANDROID_TESTSUITE',
          clientVersion: '1.9',
          osName: 'Android',
          osVersion: '14',
          hl: 'en',
          gl: 'US',
          ...(visitorData ? { visitorData } : {}),
        },
      },
      'testsuite',
      '30',
      '1.9',
      visitorData,
    ),
    fetchInnertubePlayer(
      videoId,
      {
        client: {
          clientName: 'IOS',
          clientVersion: '20.03.02',
          deviceMake: 'Apple',
          deviceModel: 'iPhone16,2',
          osName: 'iOS',
          osVersion: '18.2.1.22C161',
          hl: 'en',
          gl: 'US',
          ...(visitorData ? { visitorData } : {}),
        },
      },
      'ios',
      '5',
      '20.03.02',
      visitorData,
    ),
  ];

  const proxyTasks = [
    ...PIPED_INSTANCES.map(async (base) => {
      const res = await fetch(`${base}/streams/${videoId}`, {
        headers: { 'User-Agent': UA_PRESETS.web, Accept: 'application/json' },
        signal: AbortSignal.timeout(5000),
      });
      if (!res.ok) return [];
      const data = await res.json();
      const streams = Array.isArray(data.audioStreams) ? [...data.audioStreams] : [];
      streams.sort((a, b) => (b.bitrate || 0) - (a.bitrate || 0));
      return streams.slice(0, 2).map((s) => ({ url: s.url, uaKey: 'web', isHls: false, proxied: true }));
    }),
    ...INVIDIOUS_INSTANCES.map(async (base) => {
      const res = await fetch(`${base}/api/v1/videos/${videoId}?fields=adaptiveFormats`, {
        headers: { 'User-Agent': UA_PRESETS.web, Accept: 'application/json' },
        signal: AbortSignal.timeout(5000),
      });
      if (!res.ok) return [];
      const data = await res.json();
      const formats = (Array.isArray(data.adaptiveFormats) ? data.adaptiveFormats : [])
        .filter((f) => String(f.type || '').startsWith('audio/') && f.itag);
      formats.sort((a, b) => Number(b.bitrate || 0) - Number(a.bitrate || 0));
      const best = formats[0];
      if (!best) return [];
      return [{ url: `${base}/latest_version?id=${videoId}&itag=${best.itag}&local=true`, uaKey: 'web', isHls: false, proxied: false }];
    }),
    ...COBALT_INSTANCES.map(async (base) => {
      const res = await fetch(base, {
        method: 'POST',
        headers: { Accept: 'application/json', 'Content-Type': 'application/json', 'User-Agent': UA_PRESETS.web },
        body: JSON.stringify({
          url: `https://www.youtube.com/watch?v=${videoId}`,
          downloadMode: 'audio',
          audioFormat: 'mp3',
          audioBitrate: '128',
        }),
        signal: AbortSignal.timeout(5500),
      });
      if (!res.ok) return [];
      const json = await res.json();
      if ((json.status === 'tunnel' || json.status === 'redirect') && json.url) {
        return [{ url: json.url, uaKey: 'web', isHls: false, proxied: true }];
      }
      return [];
    }),
  ];

  const settled = await Promise.allSettled([...innertubeTasks, ...proxyTasks]);
  const candidates = [];
  const seen = new Set();
  for (const r of settled) {
    if (r.status !== 'fulfilled' || !r.value) continue;
    const list = Array.isArray(r.value) ? r.value : [r.value];
    for (const c of list) {
      if (c?.url && !seen.has(c.url)) {
        seen.add(c.url);
        candidates.push(c);
      }
    }
  }
  return jsonResponse({ candidates });
}

async function handleImageProxy(url) {
  const target = url.searchParams.get('url') || '';
  if (!isAllowedHost(target, ALLOWED_IMAGE_HOSTS)) {
    return new Response('Forbidden', { status: 403, headers: corsHeaders() });
  }
  const upstream = await fetch(target, {
    headers: { 'User-Agent': UA_PRESETS.web },
    signal: AbortSignal.timeout(7000),
  });
  return new Response(upstream.body, {
    status: upstream.status,
    headers: corsHeaders({
      'Content-Type': upstream.headers.get('Content-Type') || 'image/jpeg',
      'Cache-Control': 'public, max-age=86400',
    }),
  });
}

async function handleStreamProxy(request, url) {
  const target = url.searchParams.get('url') || '';
  if (!isAllowedHost(target, ALLOWED_STREAM_HOSTS)) {
    return new Response('Forbidden', { status: 403, headers: corsHeaders() });
  }
  const uaKey = url.searchParams.get('ua') || 'web';
  const ua = UA_PRESETS[uaKey] || UA_PRESETS.web;
  const forwardHeaders = { 'User-Agent': ua };
  const range = request.headers.get('Range');
  if (range) forwardHeaders.Range = range;

  const upstream = await fetch(target, {
    headers: forwardHeaders,
    redirect: 'follow',
    signal: AbortSignal.timeout(15000),
  });

  const respHeaders = corsHeaders({
    'Content-Type': upstream.headers.get('Content-Type') || 'audio/mp4',
  });
  ['Content-Length', 'Content-Range', 'Accept-Ranges'].forEach((h) => {
    const val = upstream.headers.get(h);
    if (val) respHeaders[h] = val;
  });

  return new Response(upstream.body, {
    status: upstream.status,
    headers: respHeaders,
  });
}

export async function onRequest(context) {
  const { request, params } = context;
  if (request.method === 'OPTIONS') {
    return new Response(null, { status: 204, headers: corsHeaders() });
  }

  const url = new URL(request.url);
  const route = Array.isArray(params?.path)
    ? params.path.join('/')
    : url.pathname.replace(/^\/api\/?/, '');

  try {
    if (route === 'health') {
      return jsonResponse({ ok: true, platform: 'cloudflare-pages' });
    }
    if (route === 'saavn') {
      return await handleSaavn(url);
    }
    if (route === 'audius') {
      return await handleAudius(url);
    }
    if (route === 'yt-search') {
      return await handleYtSearch(url);
    }
    if (route === 'yt-stream') {
      return await handleYtStream(url);
    }
    if (route === 'image') {
      return await handleImageProxy(url);
    }
    if (route === 'stream') {
      return await handleStreamProxy(request, url);
    }
    return jsonResponse({ error: 'Not found' }, 404);
  } catch (err) {
    return jsonResponse({ error: err?.message || 'Proxy error' }, 502);
  }
}
