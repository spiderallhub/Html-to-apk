const KEY_LIKED = 'aether_liked_songs_v1';
const KEY_RECENT = 'aether_recent_songs_v1';
const KEY_HOME_CACHE = 'aether_home_cache_v2';
const KEY_LYRICS_CACHE = 'aether_lyrics_cache_v1';
const MAX_RECENT = 16;
const MAX_LYRICS_CACHE = 40;
const HOURLY_ROTATION_MS = 3_600_000;

function readJson(key, fallback) {
  try {
    const raw = localStorage.getItem(key);
    return raw ? JSON.parse(raw) : fallback;
  } catch {
    return fallback;
  }
}

function writeJson(key, value) {
  try {
    localStorage.setItem(key, JSON.stringify(value));
  } catch {
    // Storage quota full on low-end devices; evict lyrics cache first
    try {
      localStorage.removeItem(KEY_LYRICS_CACHE);
      localStorage.setItem(key, JSON.stringify(value));
    } catch {
      // Ignore unrecoverable storage quota errors
    }
  }
}

export function loadLikedSongs() {
  const list = readJson(KEY_LIKED, []);
  return Array.isArray(list) ? list : [];
}

export function saveLikedSongs(songs) {
  writeJson(KEY_LIKED, Array.isArray(songs) ? songs : []);
}

export function loadRecentSongs() {
  const list = readJson(KEY_RECENT, []);
  return Array.isArray(list) ? list : [];
}

export function saveRecentSongs(songs) {
  writeJson(KEY_RECENT, Array.isArray(songs) ? songs.slice(0, MAX_RECENT) : []);
}

export function addRecentSong(song) {
  if (!song || !song.id) return loadRecentSongs();
  const current = loadRecentSongs();
  const updated = [song, ...current.filter((s) => s.id !== song.id)].slice(0, MAX_RECENT);
  saveRecentSongs(updated);
  return updated;
}

export function loadHomeCache() {
  const data = readJson(KEY_HOME_CACHE, null);
  if (!data || !Array.isArray(data.sections) || data.sections.length === 0) return null;
  const ageMs = Date.now() - Number(data.savedAt || 0);
  return {
    sections: data.sections,
    rotationTick: Number(data.rotationTick || 0),
    isFresh: ageMs >= 0 && ageMs < HOURLY_ROTATION_MS && data.sections.length >= 4,
  };
}

export function saveHomeCache(sections, rotationTick) {
  writeJson(KEY_HOME_CACHE, {
    sections,
    rotationTick,
    savedAt: Date.now(),
  });
}

export function getCachedLyrics(songId) {
  const map = readJson(KEY_LYRICS_CACHE, {});
  return map[songId] || null;
}

export function setCachedLyrics(songId, lyricsResult) {
  if (!songId || !lyricsResult) return;
  const map = readJson(KEY_LYRICS_CACHE, {});
  const keys = Object.keys(map);
  if (keys.length >= MAX_LYRICS_CACHE) {
    delete map[keys[0]];
  }
  map[songId] = lyricsResult;
  writeJson(KEY_LYRICS_CACHE, map);
}

export const ROTATION_INTERVAL_MS = HOURLY_ROTATION_MS;
