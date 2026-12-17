import { decryptSaavnMediaUrl } from './des.js';

const INDIAN_LANGUAGES = new Set([
  'hindi', 'punjabi', 'tamil', 'telugu', 'malayalam', 'kannada',
  'marathi', 'bengali', 'gujarati', 'bhojpuri', 'haryanvi', 'urdu',
  'rajasthani', 'assamese', 'odia', '',
]);

const FIXED_TOP_CATEGORIES = [
  {
    id: 'viral_india',
    title: 'Viral 50 India',
    playlistQueries: ['Hindi Viral Hits', 'Trending India', 'Viral Reels Hindi'],
    fallbackSearchQueries: ['Trending Hindi 2025', 'Viral Hindi', 'Arijit Singh Hits'],
  },
  {
    id: 'bollywood_hits',
    title: 'Bollywood Hits',
    playlistQueries: ['Bollywood Latest Hits', 'Top Bollywood', 'Hindi Film Hits'],
    fallbackSearchQueries: ['Bollywood Hits 2025', 'Latest Hindi Songs', 'Bollywood Romantic'],
  },
];

const ENGLISH_QUERY_BATCHES = [
  [
    'Blinding Lights The Weeknd',
    'Birds of a Feather Billie Eilish',
    'Espresso Sabrina Carpenter',
    'Levitating Dua Lipa',
    'Die With A Smile Bruno Mars',
    'Shape of You Ed Sheeran',
    'Viva La Vida Coldplay',
    'Cruel Summer Taylor Swift',
  ],
  [
    'Starboy The Weeknd',
    'Bad Guy Billie Eilish',
    'As It Was Harry Styles',
    'Flowers Miley Cyrus',
    'Stay Justin Bieber',
    'Believer Imagine Dragons',
    'Perfect Ed Sheeran',
    'Uptown Funk Bruno Mars',
  ],
  [
    'Save Your Tears The Weeknd',
    'Lovely Billie Eilish',
    'Anti Hero Taylor Swift',
    'Heat Waves Glass Animals',
    'Counting Stars OneRepublic',
    'Sunflower Post Malone',
    'Yellow Coldplay',
    'Dance The Night Dua Lipa',
  ],
];

const ROTATING_INDIA_POOL = [
  {
    id: 'punjabi_beats',
    title: 'Punjabi & Desi Beats',
    playlistQueries: ['Punjabi Viral Hits', 'Punjabi Pop', 'Desi Hip Hop'],
    fallbackSearchQueries: ['Diljit Dosanjh', 'Karan Aujla', 'AP Dhillon'],
  },
  {
    id: 'romantic_india',
    title: 'Romantic Melodies',
    playlistQueries: ['Hindi Romantic Hits', 'Love Songs Hindi', 'Bollywood Love'],
    fallbackSearchQueries: ['Arijit Singh Love', 'Atif Aslam', 'Shreya Ghoshal'],
  },
  {
    id: 'south_hits',
    title: 'South Hits',
    playlistQueries: ['Tamil Trending', 'Telugu Hits', 'South Indian Hits'],
    fallbackSearchQueries: ['Anirudh Ravichander', 'Thaman S', 'AR Rahman'],
  },
  {
    id: 'evergreen_india',
    title: '90s & 2000s Evergreen',
    playlistQueries: ['90s Bollywood Hits', '2000s Hindi Hits', 'Evergreen Hindi'],
    fallbackSearchQueries: ['KK Hits', 'Sonu Nigam', 'Kumar Sanu'],
  },
  {
    id: 'indie_sufi',
    title: 'Indie & Sufi',
    playlistQueries: ['Hindi Indie', 'Sufi Hits', 'Coke Studio'],
    fallbackSearchQueries: ['Anuv Jain', 'Prateek Kuhad', 'Mohit Chauhan'],
  },
  {
    id: 'party_india',
    title: 'Desi Party & Hip-Hop',
    playlistQueries: ['Bollywood Party', 'Hindi Dance Hits', 'Desi Club'],
    fallbackSearchQueries: ['Badshah', 'Yo Yo Honey Singh', 'Neha Kakkar'],
  },
];

const SAAVN_CORS_BASE = 'https://saavn.sumit.co';
const AUDIUS_HOSTS = [
  'https://discoveryprovider.audius.co',
  'https://discoveryprovider2.audius.co',
];

const artworkCache = new Map();
const streamCache = new Map();
let proxySupportPromise = null;

export async function checkProxySupport() {
  if (!proxySupportPromise) {
    proxySupportPromise = fetch('/api/health', { signal: AbortSignal.timeout(2500) })
      .then(async (res) => {
        const ct = res.headers.get('content-type') || '';
        if (!res.ok || !ct.includes('application/json')) return false;
        const json = await res.json();
        return json?.ok === true;
      })
      .catch(() => false);
  }
  return proxySupportPromise;
}

function decodeHtml(input) {
  if (!input) return '';
  return String(input)
    .replace(/&amp;/g, '&')
    .replace(/&quot;/g, '"')
    .replace(/&#039;/g, "'")
    .replace(/&apos;/g, "'")
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .trim();
}

function normalizeText(input) {
  return String(input || '')
    .split('|')[0]
    .replace(/\s*\(.*?\)/g, '')
    .replace(/\s*\[.*?]/g, '')
    .replace(
      /\b(official\s*(video|audio|music\s*video)?|lyrical|lyrics|full\s*(song|video|audio)|4k|hd|video\s*song|audio\s*song)\b/gi,
      '',
    )
    .toLowerCase()
    .replace(/[^\p{L}0-9\s]/gu, ' ')
    .replace(/\s+/g, ' ')
    .trim();
}

function normalizeSearchText(input) {
  return String(input || '')
    .toLowerCase()
    .replace(/[^\p{L}0-9\s]/gu, ' ')
    .replace(/\s+/g, ' ')
    .trim();
}

function normalizeBaseTitle(input) {
  return String(input || '')
    .replace(/\s*\(.*?\)/g, '')
    .replace(/\s*\[.*?]/g, '')
    .replace(/\s*-\s*(?:from|lofi|slowed|reverb|remix|unplugged|acoustic|version).*$/i, '')
    .toLowerCase()
    .replace(/[^\p{L}0-9\s]/gu, ' ')
    .replace(/\s+/g, ' ')
    .trim();
}

function parseOfficialSaavnSongs(arr) {
  if (!Array.isArray(arr)) return [];
  const songs = [];
  for (const obj of arr) {
    if (!obj || !obj.id) continue;
    const title = decodeHtml(obj.title);
    if (!title) continue;
    const moreInfo = obj.more_info || {};
    const durationSec = Number.parseInt(moreInfo.duration || '0', 10) || 0;
    if (durationSec > 0 && durationSec <= 35) continue;

    const encryptedUrl = moreInfo.encrypted_media_url;
    if (!encryptedUrl) continue;
    const is320 = String(moreInfo['320kbps'] || '').toLowerCase() === 'true';
    const streamUrl = decryptSaavnMediaUrl(encryptedUrl, is320);
    if (!streamUrl) continue;

    const language = String(obj.language || moreInfo.language || '').toLowerCase().trim();
    const primaryArtists = moreInfo.artistMap?.primary_artists;
    const artistNames = Array.isArray(primaryArtists)
      ? [...new Set(primaryArtists.map((a) => decodeHtml(a?.name)).filter(Boolean))]
      : [];
    const artist = artistNames.join(', ') || decodeHtml(obj.subtitle) || 'Unknown Artist';
    const album = decodeHtml(moreInfo.album || '');

    const rawImage = String(obj.image || '').replace(/^http:\/\//i, 'https://');
    const highResArt = rawImage
      .replace(/-150x150/g, '-500x500')
      .replace(/_150x150/g, '_500x500')
      .replace(/150x150/g, '500x500')
      .replace(/-50x50/g, '-500x500')
      .replace(/_50x50/g, '_500x500')
      .replace(/50x50/g, '500x500');

    songs.push({
      id: `saavn_${obj.id}`,
      title,
      artist,
      album,
      durationMs: durationSec * 1000,
      artworkUrl: rawImage || highResArt,
      highResArtworkUrl: highResArt || rawImage,
      source: 'JIOSAAVN',
      directStreamUrl: streamUrl,
      language,
    });
  }
  return songs;
}

export function parseMirrorSaavnArray(results) {
  if (!Array.isArray(results)) return [];
  const songs = [];
  for (const obj of results) {
    if (!obj || !obj.id) continue;
    const title = decodeHtml(obj.name || obj.title);
    if (!title) continue;
    const durationSec = Number(obj.duration || 0);
    if (durationSec > 0 && durationSec <= 35) continue;

    const downloads = Array.isArray(obj.downloadUrl) ? obj.downloadUrl : [];
    const bestDownload =
      downloads.find((d) => d?.quality === '320kbps')?.url ||
      downloads[downloads.length - 1]?.url ||
      '';
    if (!bestDownload) continue;

    const primaryArtists = obj.artists?.primary;
    const artist = Array.isArray(primaryArtists) && primaryArtists.length
      ? [...new Set(primaryArtists.map((a) => decodeHtml(a?.name)).filter(Boolean))].join(', ')
      : 'Unknown Artist';
    const images = Array.isArray(obj.image) ? obj.image : [];
    const fallbackArt = (images[0]?.url || '').replace(/^http:\/\//i, 'https://');
    const highResArt = (images[images.length - 1]?.url || fallbackArt)
      .replace('150x150', '500x500')
      .replace(/^http:\/\//i, 'https://');

    songs.push({
      id: `saavn_${obj.id}`,
      title,
      artist,
      album: decodeHtml(obj.album?.name || ''),
      durationMs: durationSec * 1000,
      artworkUrl: fallbackArt || highResArt,
      highResArtworkUrl: highResArt || fallbackArt,
      source: 'JIOSAAVN',
      directStreamUrl: bestDownload.replace(/^http:\/\//i, 'https://'),
      language: String(obj.language || '').toLowerCase().trim(),
    });
  }
  return songs;
}

async function fetchSaavnApi(params) {
  const hasProxy = await checkProxySupport();
  if (!hasProxy) return null;
  try {
    const qs = new URLSearchParams(params).toString();
    const res = await fetch(`/api/saavn?${qs}`, { signal: AbortSignal.timeout(7000) });
    if (!res.ok) return null;
    return await res.json();
  } catch {
    return null;
  }
}

async function fetchCorsMirrorJson(path) {
  try {
    const res = await fetch(`${SAAVN_CORS_BASE}${path}`, { signal: AbortSignal.timeout(6500) });
    if (!res.ok) return null;
    return await res.json();
  } catch {
    return null;
  }
}

async function saavnSearchSongs(query, limit = 15) {
  const trimmed = String(query || '').trim();
  if (!trimmed) return [];
  const data = await fetchSaavnApi({
    __call: 'search.getResults',
    _format: 'json',
    _marker: '0',
    api_version: '4',
    ctx: 'web6dot0',
    n: String(limit),
    p: '1',
    q: trimmed,
  });
  const official = parseOfficialSaavnSongs(data?.results);
  if (official.length > 0) return official;

  const mirror = await fetchCorsMirrorJson(
    `/api/search/songs?query=${encodeURIComponent(trimmed)}&limit=${limit}`,
  );
  return parseMirrorSaavnArray(mirror?.data?.results);
}

async function saavnPlaylistSongs(query, maxSongs = 18) {
  const trimmed = String(query || '').trim();
  if (!trimmed) return [];

  // 1. Official via Cloudflare/Netlify proxy
  const data = await fetchSaavnApi({
    __call: 'search.getPlaylistResults',
    _format: 'json',
    _marker: '0',
    api_version: '4',
    ctx: 'web6dot0',
    n: '4',
    p: '1',
    q: trimmed,
  });
  const results = data?.results;
  if (Array.isArray(results) && results.length > 0) {
    const collected = [];
    for (const item of results.slice(0, 2)) {
      if (!item?.id) continue;
      const details = await fetchSaavnApi({
        __call: 'playlist.getDetails',
        _format: 'json',
        _marker: '0',
        api_version: '4',
        ctx: 'web6dot0',
        listid: item.id,
      });
      collected.push(...parseOfficialSaavnSongs(details?.list));
      if (collected.length >= maxSongs) break;
    }
    if (collected.length > 0) return deduplicateById(collected).slice(0, maxSongs);
  }

  // 2. Direct CORS mirror fallback (works even without /api proxy)
  const mirrorPlaylists = await fetchCorsMirrorJson(
    `/api/search/playlists?query=${encodeURIComponent(trimmed)}&limit=3`,
  );
  const mResults = mirrorPlaylists?.data?.results || [];
  const mirrorCollected = [];
  for (const pl of mResults.slice(0, 2)) {
    if (!pl?.id) continue;
    const plDetails = await fetchCorsMirrorJson(
      `/api/playlists?id=${encodeURIComponent(pl.id)}&limit=${maxSongs}`,
    );
    mirrorCollected.push(...parseMirrorSaavnArray(plDetails?.data?.songs));
    if (mirrorCollected.length >= maxSongs) break;
  }
  return deduplicateById(mirrorCollected).slice(0, maxSongs);
}

async function saavnAutocompleteSongs(query) {
  // 1. Official via proxy
  const data = await fetchSaavnApi({
    __call: 'autocomplete.get',
    _format: 'json',
    _marker: '0',
    cc: 'in',
    includeMetaTags: '1',
    query,
  });
  if (data) {
    const songIds = [];
    for (const s of data.songs?.data || []) if (s?.id) songIds.push(s.id);
    for (const s of data.topquery?.data || []) {
      if (s?.id && String(s.type).toLowerCase() === 'song') songIds.push(s.id);
    }

    let songs = [];
    if (songIds.length > 0) {
      const uniqueIds = [...new Set(songIds)].slice(0, 12).join(',');
      const details = await fetchSaavnApi({
        __call: 'song.getDetails',
        _format: 'json',
        _marker: '0',
        api_version: '4',
        ctx: 'web6dot0',
        pids: uniqueIds,
      });
      if (Array.isArray(details?.songs)) {
        songs = parseOfficialSaavnSongs(details.songs);
      } else if (details && typeof details === 'object') {
        songs = parseOfficialSaavnSongs(Object.values(details).filter((v) => v && typeof v === 'object'));
      }
    }

    if (songs.length < 4) {
      const playlistId = data.playlists?.data?.[0]?.id;
      if (playlistId) {
        const details = await fetchSaavnApi({
          __call: 'playlist.getDetails',
          _format: 'json',
          _marker: '0',
          api_version: '4',
          ctx: 'web6dot0',
          listid: playlistId,
        });
        songs = deduplicateById([...songs, ...parseOfficialSaavnSongs(details?.list)]);
      }
    }
    if (songs.length > 0) return songs;
  }

  // 2. Direct CORS mirror fallback
  const mirrorAuto = await fetchCorsMirrorJson(`/api/search?query=${encodeURIComponent(query)}`);
  if (!mirrorAuto?.data) return [];
  const autoIds = [];
  for (const s of mirrorAuto.data.songs?.results || []) if (s?.id) autoIds.push(s.id);
  for (const s of mirrorAuto.data.topQuery?.results || []) {
    if (s?.id && String(s.type).toLowerCase() === 'song') autoIds.push(s.id);
  }
  let resolved = [];
  if (autoIds.length > 0) {
    const songDetails = await fetchCorsMirrorJson(
      `/api/songs?ids=${encodeURIComponent([...new Set(autoIds)].slice(0, 10).join(','))}`,
    );
    resolved = parseMirrorSaavnArray(songDetails?.data);
  }
  if (resolved.length < 4) {
    const plId = mirrorAuto.data.playlists?.results?.[0]?.id;
    if (plId) {
      const plDetails = await fetchCorsMirrorJson(`/api/playlists?id=${encodeURIComponent(plId)}&limit=14`);
      resolved = deduplicateById([...resolved, ...parseMirrorSaavnArray(plDetails?.data?.songs)]);
    }
  }
  return resolved;
}

function isMoodOrPartialQuery(query) {
  const lower = query.toLowerCase();
  const moodKeywords = [
    'song', 'songs', 'music', 'hits', 'gaana', 'gana',
    'sad', 'dance', 'party', 'romantic', 'love', 'lofi', 'lo-fi',
    'chill', 'workout', 'gym', 'bhajan', 'sufi', 'punjabi',
    'bollywood', 'dj', 'remix', 'wedding', 'drive', 'travel', '90s', 'old',
  ];
  return moodKeywords.some((kw) => lower.includes(kw)) || query.length <= 6;
}

async function saavnSmartSearch(query, limit = 20) {
  const trimmed = String(query || '').trim();
  if (!trimmed) return [];
  const moodQuery = isMoodOrPartialQuery(trimmed);

  const [direct, auto, playlist] = await Promise.all([
    saavnSearchSongs(trimmed, limit),
    saavnAutocompleteSongs(trimmed),
    moodQuery ? saavnPlaylistSongs(trimmed, 16) : Promise.resolve([]),
  ]);

  const combined = moodQuery && playlist.length > 0
    ? [...auto, ...playlist, ...direct]
    : [...direct, ...auto, ...playlist];

  const unique = deduplicateById(combined);
  if (unique.length >= 4) return unique.slice(0, limit);

  const stripped = trimmed
    .replace(/\b(songs?|music|tracks?|gaane|gaana|gana|video|audio)\b/gi, '')
    .replace(/\s+/g, ' ')
    .trim();

  if (stripped && stripped !== trimmed) {
    const extra = await saavnPlaylistSongs(stripped, 14);
    return deduplicateById([...unique, ...extra]).slice(0, limit);
  }
  return unique.slice(0, limit);
}

function mapAudiusItems(data, host = AUDIUS_HOSTS[0], limit = 12) {
  if (!Array.isArray(data)) return [];
  return data
    .filter((item) => item && item.id && item.title && (!item.duration || item.duration > 35))
    .slice(0, limit)
    .map((item) => {
      const art = item.artwork?.['480x480'] || item.artwork?.['1000x1000'] || item.artwork?.['150x150'] || '';
      return {
        id: `audius_${item.id}`,
        title: item.title,
        artist: item.user?.name || 'Unknown Artist',
        album: '',
        durationMs: Number(item.duration || 0) * 1000,
        artworkUrl: item.artwork?.['150x150'] || art,
        highResArtworkUrl: art,
        source: 'AUDIUS',
        directStreamUrl: `${host}/v1/tracks/${item.id}/stream?app_name=AetherPWA`,
        language: 'english',
      };
    });
}

async function searchAudiusSongs(query, limit = 10) {
  const hasProxy = await checkProxySupport();
  if (hasProxy) {
    try {
      const res = await fetch(`/api/audius?q=${encodeURIComponent(query)}`, {
        signal: AbortSignal.timeout(5500),
      });
      if (res.ok) {
        const json = await res.json();
        const mapped = mapAudiusItems(json?.data, AUDIUS_HOSTS[0], limit);
        if (mapped.length > 0) return mapped;
      }
    } catch {
      // Fallback to direct Audius node
    }
  }

  const encoded = encodeURIComponent(query);
  for (const host of AUDIUS_HOSTS) {
    try {
      const res = await fetch(`${host}/v1/tracks/search?query=${encoded}&app_name=AetherPWA`, {
        signal: AbortSignal.timeout(5000),
      });
      if (!res.ok) continue;
      const json = await res.json();
      const mapped = mapAudiusItems(json?.data, host, limit);
      if (mapped.length > 0) return mapped;
    } catch {
      // Try next node
    }
  }
  return [];
}

async function searchOpenYtSongs(query, limit = 14) {
  const hasProxy = await checkProxySupport();
  if (!hasProxy) return [];
  try {
    const res = await fetch(`/api/yt-search?q=${encodeURIComponent(query)}&limit=${limit}`, {
      signal: AbortSignal.timeout(7000),
    });
    if (!res.ok) return [];
    const data = await res.json();
    return Array.isArray(data.items) ? data.items : [];
  } catch {
    return [];
  }
}

async function resolveExactArtwork(title, artist) {
  const cleanTitle = normalizeText(title);
  const cleanArtist = normalizeText(String(artist || '').split(/,|&|feat\.|ft\./i)[0]);
  if (!cleanTitle) return null;

  const key = `${cleanTitle}|${cleanArtist}`;
  if (artworkCache.has(key)) return artworkCache.get(key);

  try {
    const query = encodeURIComponent(`${cleanTitle} ${cleanArtist}`.trim());
    const res = await fetch(`https://itunes.apple.com/search?term=${query}&media=music&entity=song&limit=5`, {
      signal: AbortSignal.timeout(4500),
    });
    if (!res.ok) return null;
    const json = await res.json();
    const results = Array.isArray(json?.results) ? json.results : [];
    for (const item of results) {
      const trackName = normalizeText(item.trackName);
      const artistName = normalizeText(item.artistName);
      const titleMatches =
        trackName === cleanTitle || trackName.includes(cleanTitle) || cleanTitle.includes(trackName);
      const artistMatches =
        !cleanArtist || artistName.includes(cleanArtist) || cleanArtist.includes(artistName);
      if (titleMatches && artistMatches && item.artworkUrl100) {
        const hiRes = String(item.artworkUrl100)
          .replace('100x100bb', '600x600bb')
          .replace(/^http:\/\//i, 'https://');
        artworkCache.set(key, hiRes);
        return hiRes;
      }
    }
  } catch {
    // Keep existing artwork
  }
  return null;
}

async function enrichCoverArtwork(songs) {
  return Promise.all(
    songs.map(async (song) => {
      const needsArt =
        song.source === 'YOUTUBE_MUSIC' &&
        (!song.highResArtworkUrl ||
          song.highResArtworkUrl.includes('ytimg.com') ||
          song.highResArtworkUrl.includes('default.jpg'));
      if (!needsArt) return song;
      const exact = await resolveExactArtwork(song.title, song.artist);
      if (!exact) return song;
      return {
        ...song,
        artworkUrl: song.artworkUrl || exact,
        highResArtworkUrl: exact,
      };
    }),
  );
}

function deduplicateById(songs) {
  const seen = new Set();
  const out = [];
  for (const song of songs) {
    if (!song || !song.id || seen.has(song.id)) continue;
    seen.add(song.id);
    out.push(song);
  }
  return out;
}

function deduplicateByBaseTitle(songs, limit = 14) {
  const seen = new Set();
  const out = [];
  for (const song of songs) {
    const base = normalizeBaseTitle(song.title);
    if (!base) continue;
    if (seen.add(base)) {
      out.push(song);
      if (out.length >= limit) break;
    }
  }
  return out;
}

function deduplicateByIdAndTitle(songs) {
  const seenIds = new Set();
  const seenKeys = new Set();
  const out = [];
  for (const song of songs) {
    if (!song || !song.id || seenIds.has(song.id)) continue;
    seenIds.add(song.id);
    const firstArtist = normalizeSearchText(song.artist).split(' ')[0] || '';
    const key = `${normalizeBaseTitle(song.title)}|${firstArtist}`;
    if (!seenKeys.has(key)) {
      seenKeys.add(key);
      out.push(song);
    }
  }
  return out;
}

function rotateList(songs, tick) {
  if (songs.length <= 3) return songs;
  const shift = (tick * 3) % songs.length;
  return [...songs.slice(shift), ...songs.slice(0, shift)];
}

export function relevanceScore(query, song) {
  const q = normalizeSearchText(query);
  if (!q) return 0;
  const compactQ = q.replace(/ /g, '');
  const tokens = q.split(' ').filter((t) => t.length >= 2);
  const title = normalizeSearchText(song.title);
  const compactTitle = title.replace(/ /g, '');
  const artist = normalizeSearchText(song.artist);
  const combined = `${title} ${artist}`;

  if (title === q || (compactQ.length >= 4 && compactTitle === compactQ)) return 120;
  if (title.startsWith(q) || (compactQ.length >= 4 && compactTitle.startsWith(compactQ))) return 95;
  if (title.includes(q) || (compactQ.length >= 4 && compactTitle.includes(compactQ))) return 80;
  if (tokens.length > 0 && tokens.every((t) => title.includes(t))) return 65;
  if (tokens.length > 0 && tokens.every((t) => combined.includes(t))) return 45;
  if (tokens.some((t) => title.includes(t) || artist.includes(t))) return 20;
  if (tokens.some((t) => t.length >= 4 && (title.includes(t.slice(0, 3)) || artist.includes(t.slice(0, 3))))) {
    return 8;
  }
  return 0;
}

async function loadIndianCategory(spec, rotationTick) {
  const playlistQuery = spec.playlistQueries[rotationTick % spec.playlistQueries.length];
  const searchQuery = spec.fallbackSearchQueries[rotationTick % spec.fallbackSearchQueries.length];

  const playlistSongs = (await saavnPlaylistSongs(playlistQuery, 18))
    .filter((s) => !s.language || INDIAN_LANGUAGES.has(s.language));

  let candidatePool = playlistSongs;
  if (candidatePool.length < 8) {
    const searchSongs = (await saavnSearchSongs(searchQuery, 18))
      .filter((s) => !s.language || INDIAN_LANGUAGES.has(s.language));
    candidatePool = [...playlistSongs, ...searchSongs];
  }

  let unique = deduplicateByBaseTitle(candidatePool, 14);
  if (unique.length < 6) {
    const ytIndia = await enrichCoverArtwork(await searchOpenYtSongs(searchQuery, 12));
    unique = deduplicateByBaseTitle([...unique, ...ytIndia], 14);
  }
  if (unique.length < 4) {
    const audiusSongs = await searchAudiusSongs(searchQuery, 8);
    unique = deduplicateByBaseTitle([...unique, ...audiusSongs], 14);
  }

  return {
    id: spec.id,
    title: spec.title,
    songs: rotateList(unique, rotationTick),
  };
}

async function loadEnglishCategory(rotationTick) {
  const batch = ENGLISH_QUERY_BATCHES[rotationTick % ENGLISH_QUERY_BATCHES.length];
  const perTrack = await Promise.all(
    batch.map(async (q) => {
      const hits = (await saavnSearchSongs(q, 4)).filter((s) => s.language === 'english');
      if (hits.length > 0) return hits.slice(0, 2);
      const ytHits = await enrichCoverArtwork(await searchOpenYtSongs(q, 2));
      if (ytHits.length > 0) return ytHits;
      return searchAudiusSongs(q, 2);
    }),
  );

  const unique = deduplicateByBaseTitle(perTrack.flat(), 14);
  return {
    id: 'english_hits',
    title: 'English Hits',
    songs: rotateList(unique, rotationTick),
  };
}

export async function loadCuratedHomeSections(rotationTick = 0) {
  const offset = rotationTick % ROTATING_INDIA_POOL.length;
  const rotatedIndia = [
    ...ROTATING_INDIA_POOL.slice(offset),
    ...ROTATING_INDIA_POOL.slice(0, offset),
  ].slice(0, 5);

  const [topSections, englishSection, remainingSections] = await Promise.all([
    Promise.all(FIXED_TOP_CATEGORIES.map((spec) => loadIndianCategory(spec, rotationTick))),
    loadEnglishCategory(rotationTick),
    Promise.all(rotatedIndia.map((spec) => loadIndianCategory(spec, rotationTick))),
  ]);

  const sections = [];
  sections.push(...topSections.filter((s) => s.songs.length > 0));
  if (englishSection.songs.length > 0) sections.push(englishSection);
  sections.push(...remainingSections.filter((s) => s.songs.length > 0));
  return sections;
}

export async function searchGlobalSongs(query) {
  const trimmed = String(query || '').trim();
  if (!trimmed) return [];

  const [saavnList, ytList, audiusList] = await Promise.all([
    saavnSmartSearch(trimmed, 18),
    searchOpenYtSongs(trimmed, 16),
    searchAudiusSongs(trimmed, 8),
  ]);

  const allCandidates = deduplicateByIdAndTitle([...saavnList, ...ytList, ...audiusList]);
  const ranked = allCandidates
    .map((song) => ({ song, score: relevanceScore(trimmed, song) }))
    .sort((a, b) => {
      if (b.score !== a.score) return b.score - a.score;
      return (b.song.directStreamUrl ? 1 : 0) - (a.song.directStreamUrl ? 1 : 0);
    })
    .map((x) => x.song);

  return enrichCoverArtwork(ranked.slice(0, 24));
}

function isStrictMatch(targetTitle, targetArtist, candidate) {
  const candTitle = normalizeText(candidate.title);
  const candArtist = normalizeText(candidate.artist);
  const titleMatches =
    candTitle === targetTitle ||
    (targetTitle.length >= 4 && candTitle.includes(targetTitle)) ||
    (candTitle.length >= 4 && targetTitle.includes(candTitle));
  if (!titleMatches) return false;
  if (!targetArtist) return true;

  const labels = ['t series', 'zee music', 'sony music', 'tips', 'yrf', 'saregama', 'vevo', 'topic', 'official'];
  if (labels.some((l) => targetArtist.includes(l))) return true;
  const tokens = targetArtist.split(' ').filter((t) => t.length >= 3);
  if (tokens.length === 0) return true;
  return tokens.some((t) => candArtist.includes(t));
}

async function findSaavnMatchingStream(title, artist) {
  const cleanTitle = normalizeText(title);
  const cleanArtist = normalizeText(String(artist || '').split(/,|&|feat\.|ft\./i)[0]);
  if (!cleanTitle) return null;
  const candidates = await saavnSearchSongs(`${cleanTitle} ${cleanArtist}`.trim(), 8);
  return candidates.find((s) => s.directStreamUrl && isStrictMatch(cleanTitle, cleanArtist, s))?.directStreamUrl || null;
}

async function findAudiusMatchingStream(title, artist) {
  const cleanTitle = normalizeText(title);
  const cleanArtist = normalizeText(String(artist || '').split(/,|&|feat\.|ft\./i)[0]);
  if (!cleanTitle) return null;
  const candidates = await searchAudiusSongs(`${cleanTitle} ${cleanArtist}`.trim(), 6);
  return candidates.find((s) => s.directStreamUrl && isStrictMatch(cleanTitle, cleanArtist, s))?.directStreamUrl || null;
}

async function resolveYtStreams(videoId) {
  const hasProxy = await checkProxySupport();
  if (!hasProxy) return [];

  const urls = [];
  try {
    const res = await fetch(`/api/yt-stream?id=${encodeURIComponent(videoId)}`, {
      signal: AbortSignal.timeout(7000),
    });
    if (res.ok) {
      const data = await res.json();
      for (const item of data.candidates || []) {
        if (!item?.url) continue;
        const ua = encodeURIComponent(item.uaKey || 'web');
        const proxiedUrl = `/api/stream?url=${encodeURIComponent(item.url)}&ua=${ua}`;
        if (item.isHls || item.proxied) {
          urls.push(proxiedUrl);
        }
        if (!item.isHls) {
          urls.push(item.url);
        }
      }
    }
  } catch {
    // Fallback handled by caller
  }
  return [...new Set(urls)];
}

export async function resolveStreamCandidates(song) {
  if (!song || !song.id) return [];
  const now = Date.now();
  const cached = streamCache.get(song.id);
  if (cached && cached.expiresAt > now && cached.urls.length > 0) {
    return cached.urls;
  }

  const hasProxy = await checkProxySupport();
  const urls = [];

  if (song.directStreamUrl) {
    urls.push(song.directStreamUrl);
    if (song.directStreamUrl.includes('_320.mp4')) {
      urls.push(song.directStreamUrl.replace('_320.mp4', '_160.mp4'));
      urls.push(song.directStreamUrl.replace('_320.mp4', '_96.mp4'));
    } else if (song.directStreamUrl.includes('_160.mp4')) {
      urls.push(song.directStreamUrl.replace('_160.mp4', '_96.mp4'));
    }
    if (hasProxy) {
      urls.push(`/api/stream?url=${encodeURIComponent(song.directStreamUrl)}`);
    }
  }

  if (song.source === 'YOUTUBE_MUSIC') {
    const [ytUrls, saavnMatch] = await Promise.all([
      resolveYtStreams(song.id),
      findSaavnMatchingStream(song.title, song.artist),
    ]);
    urls.push(...ytUrls);
    if (saavnMatch) {
      urls.push(saavnMatch);
      if (hasProxy) urls.push(`/api/stream?url=${encodeURIComponent(saavnMatch)}`);
    }
  } else if (urls.length === 0) {
    const saavnMatch = await findSaavnMatchingStream(song.title, song.artist);
    if (saavnMatch) urls.push(saavnMatch);
  }

  if (urls.length === 0) {
    const audiusMatch = await findAudiusMatchingStream(song.title, song.artist);
    if (audiusMatch) urls.push(audiusMatch);
  }

  const unique = [...new Set(urls.filter(Boolean))];
  if (unique.length > 0) {
    streamCache.set(song.id, { urls: unique, expiresAt: now + 90 * 60 * 1000 });
  }
  return unique;
}
