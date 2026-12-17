import { getCachedLyrics, setCachedLyrics } from './storage.js';

const LRC_TAG_REGEX = /\[(\d{1,3}):(\d{2})(?:\.(\d{1,3}))?]/g;

export function parseLrc(rawLrc) {
  if (!rawLrc || typeof rawLrc !== 'string') return [];
  const lines = [];
  for (const rawLine of rawLrc.split(/\r?\n/)) {
    const matches = [...rawLine.matchAll(LRC_TAG_REGEX)];
    if (matches.length === 0) continue;
    const lyricText = rawLine.replace(LRC_TAG_REGEX, '').trim();
    if (!lyricText) continue;

    for (const m of matches) {
      const min = Number.parseInt(m[1], 10);
      const sec = Number.parseInt(m[2], 10);
      const fracRaw = m[3] || '';
      if (!Number.isFinite(min) || !Number.isFinite(sec)) continue;
      let ms = 0;
      if (fracRaw.length === 1) ms = Number.parseInt(fracRaw, 10) * 100;
      else if (fracRaw.length === 2) ms = Number.parseInt(fracRaw, 10) * 10;
      else if (fracRaw.length >= 3) ms = Number.parseInt(fracRaw.slice(0, 3), 10);
      lines.push({
        timeMs: min * 60_000 + sec * 1000 + ms,
        text: lyricText,
      });
    }
  }
  return lines.sort((a, b) => a.timeMs - b.timeMs);
}

export function findActiveLyricIndex(lines, positionMs) {
  if (!Array.isArray(lines) || lines.length === 0) return -1;
  let low = 0;
  let high = lines.length - 1;
  let best = -1;
  while (low <= high) {
    const mid = (low + high) >>> 1;
    if (lines[mid].timeMs <= positionMs + 140) {
      best = mid;
      low = mid + 1;
    } else {
      high = mid - 1;
    }
  }
  return best;
}

function cleanMetadata(input) {
  return String(input || '')
    .replace(/\s*\(.*?\)/g, '')
    .replace(/\s*\[.*?]/g, '')
    .replace(/\s+-\s+(?:from|slowed|lofi|remix|reverb|version).*$/i, '')
    .replace(/\s*\|.*$/g, '')
    .trim();
}

function cleanArtistName(input) {
  return String(input || '').split(/,|&|feat\.|ft\./i)[0]?.trim() || '';
}

function parseLyricsObject(obj) {
  const rawSynced = obj.syncedLyrics && obj.syncedLyrics !== 'null' ? obj.syncedLyrics : null;
  const rawPlain = obj.plainLyrics && obj.plainLyrics !== 'null' ? obj.plainLyrics : null;
  return {
    syncedLines: rawSynced ? parseLrc(rawSynced) : [],
    plainLyrics: rawPlain,
    isInstrumental: Boolean(obj.instrumental),
  };
}

async function fetchExactLyrics(title, artist, album, durationMs) {
  try {
    const params = new URLSearchParams({
      track_name: title,
      artist_name: artist,
    });
    if (album) params.set('album_name', album);
    if (durationMs > 0) params.set('duration', String(Math.round(durationMs / 1000)));

    const res = await fetch(`https://lrclib.net/api/get?${params.toString()}`, {
      signal: AbortSignal.timeout(6000),
    });
    if (!res.ok) return null;
    const obj = await res.json();
    return parseLyricsObject(obj);
  } catch {
    return null;
  }
}

async function searchBestLyrics(title, artist, durationMs) {
  try {
    const q = `${title} ${artist}`.trim();
    const res = await fetch(`https://lrclib.net/api/search?q=${encodeURIComponent(q)}`, {
      signal: AbortSignal.timeout(6000),
    });
    if (!res.ok) return null;
    const arr = await res.json();
    if (!Array.isArray(arr) || arr.length === 0) return null;

    const targetDurSec = durationMs > 0 ? durationMs / 1000 : 0;
    let bestObj = null;
    let bestScore = Number.NEGATIVE_INFINITY;

    for (let i = 0; i < Math.min(arr.length, 10); i++) {
      const obj = arr[i];
      if (!obj) continue;
      const hasSynced = Boolean(obj.syncedLyrics && obj.syncedLyrics !== 'null');
      const hasPlain = Boolean(obj.plainLyrics && obj.plainLyrics !== 'null');
      if (!hasSynced && !hasPlain) continue;

      let score = hasSynced ? 100 : 20;
      if (targetDurSec > 0 && obj.duration) {
        score -= Math.abs(Number(obj.duration) - targetDurSec);
      }
      if (score > bestScore) {
        bestScore = score;
        bestObj = obj;
      }
    }
    return bestObj ? parseLyricsObject(bestObj) : null;
  } catch {
    return null;
  }
}

export async function fetchSyncedLyrics(song) {
  if (!song || !song.id) {
    return { syncedLines: [], plainLyrics: null, isInstrumental: false };
  }
  const cached = getCachedLyrics(song.id);
  if (cached && (cached.syncedLines?.length || cached.plainLyrics || cached.isInstrumental)) {
    return cached;
  }

  const cleanTitle = cleanMetadata(song.title);
  const cleanArtist = cleanArtistName(song.artist);
  if (!cleanTitle) {
    return { syncedLines: [], plainLyrics: null, isInstrumental: false };
  }

  const exact = await fetchExactLyrics(cleanTitle, cleanArtist, song.album || '', song.durationMs || 0);
  if (exact && exact.syncedLines.length > 0) {
    setCachedLyrics(song.id, exact);
    return exact;
  }

  const searched = await searchBestLyrics(cleanTitle, cleanArtist, song.durationMs || 0);
  if (searched && (searched.syncedLines.length > 0 || searched.plainLyrics || searched.isInstrumental)) {
    setCachedLyrics(song.id, searched);
    return searched;
  }

  if (exact && (exact.plainLyrics || exact.isInstrumental)) {
    setCachedLyrics(song.id, exact);
    return exact;
  }

  return { syncedLines: [], plainLyrics: null, isInstrumental: false };
}
