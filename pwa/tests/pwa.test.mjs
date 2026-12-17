import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const PWA_DIR = path.resolve(__dirname, '..');

if (typeof globalThis.localStorage === 'undefined') {
  const mem = new Map();
  globalThis.localStorage = {
    getItem: (k) => (mem.has(k) ? mem.get(k) : null),
    setItem: (k, v) => mem.set(k, String(v)),
    removeItem: (k) => mem.delete(k),
    clear: () => mem.clear(),
  };
}

const { decryptSaavnMediaUrl } = await import('../js/des.js');
const { parseLrc, findActiveLyricIndex, fetchSyncedLyrics } = await import('../js/lyrics.js');
const {
  relevanceScore,
  loadCuratedHomeSections,
  searchGlobalSongs,
  resolveStreamCandidates,
} = await import('../js/api.js');
const { addRecentSong, loadRecentSongs, saveLikedSongs, loadLikedSongs } = await import('../js/storage.js');
const { onRequest } = await import('../functions/api/[[path]].js');
const netlifyMod = await import('../netlify/functions/api.js');

// Wire relative /api/* fetches directly to the Cloudflare Pages Function handler during live integration tests
const realFetch = globalThis.fetch;
globalThis.fetch = async (input, init) => {
  const urlStr = typeof input === 'string' ? input : input.url;
  if (urlStr.startsWith('/api/')) {
    const req = new Request(`https://aether.pages.dev${urlStr}`, init);
    return onRequest({ request: req });
  }
  return realFetch(input, init);
};

test('DES-ECB decrypts real OpenSSL ciphertext and upgrades http->https and bitrate', () => {
  const realCiphertext = 'iPPGVzyogeiPwpro65A0eUaQggN+8+J498zH65iBDmXJSKlMBg0ms5T4p7AxSE/F';
  assert.equal(
    decryptSaavnMediaUrl(realCiphertext, true),
    'https://aac.saavncdn.com/123/sample_track_320.mp4',
  );
  assert.equal(
    decryptSaavnMediaUrl(realCiphertext, false),
    'https://aac.saavncdn.com/123/sample_track_160.mp4',
  );
  assert.equal(decryptSaavnMediaUrl('not-valid-b64!'), null);
});

test('localStorage persistence preserves Liked Songs and caps Recently Played at 16', () => {
  globalThis.localStorage.clear();
  saveLikedSongs([{ id: 's1', title: 'Track 1', artist: 'Artist 1' }]);
  assert.equal(loadLikedSongs().length, 1);
  assert.equal(loadLikedSongs()[0].id, 's1');

  for (let i = 1; i <= 20; i++) {
    addRecentSong({ id: `r${i}`, title: `Recent ${i}`, artist: 'Artist' });
  }
  const recents = loadRecentSongs();
  assert.equal(recents.length, 16);
  assert.equal(recents[0].id, 'r20');
});

test('CSS includes responsive breakpoints for mobile, tablet/desktop, and Smart TVs', () => {
  const css = fs.readFileSync(path.join(PWA_DIR, 'css/styles.css'), 'utf8');
  assert.ok(css.includes('@media (min-width: 680px)'));
  assert.ok(css.includes('@media (min-width: 1200px)'));
  assert.ok(css.includes('env(safe-area-inset-top'));
});

test('LRC parser sorts timestamps chronologically and findActiveLyricIndex matches 140ms lookahead', () => {
  const raw = [
    '[00:12.50]First line',
    '[01:05.250]Third line',
    '[00:30.00]Second line',
  ].join('\n');

  const lines = parseLrc(raw);
  assert.equal(lines.length, 3);
  assert.equal(lines[0].timeMs, 12500);
  assert.equal(lines[1].timeMs, 30000);
  assert.equal(lines[2].timeMs, 65250);

  assert.equal(findActiveLyricIndex(lines, 5000), -1);
  assert.equal(findActiveLyricIndex(lines, 12400), 0);
  assert.equal(findActiveLyricIndex(lines, 31000), 1);
  assert.equal(findActiveLyricIndex(lines, 70000), 2);
});

test('relevanceScore ranks exact, prefix, and compact space-insensitive matches properly', () => {
  const exactSong = { title: 'Apna Bana Le', artist: 'Arijit Singh' };
  const otherSong = { title: 'Kesariya', artist: 'Arijit Singh' };

  assert.equal(relevanceScore('Apna Bana Le', exactSong), 120);
  assert.equal(relevanceScore('apnabanale', exactSong), 120);
  assert.equal(relevanceScore('Apna', exactSong), 95);
  assert.ok(relevanceScore('Apna Bana Le', exactSong) > relevanceScore('Apna Bana Le', otherSong));
});

test('manifest.json and sw.js SHELL_ASSETS are valid and all files exist on disk', () => {
  const manifest = JSON.parse(fs.readFileSync(path.join(PWA_DIR, 'manifest.json'), 'utf8'));
  assert.equal(manifest.name, 'Aether');
  assert.equal(manifest.display, 'standalone');
  for (const icon of manifest.icons) {
    const full = path.join(PWA_DIR, icon.src.replace(/^\//, ''));
    assert.ok(fs.existsSync(full), `Missing icon: ${icon.src}`);
  }

  const swText = fs.readFileSync(path.join(PWA_DIR, 'sw.js'), 'utf8');
  const match = swText.match(/const SHELL_ASSETS = \[([\s\S]*?)\];/);
  assert.ok(match);
  const assets = [...match[1].matchAll(/'([^']+)'/g)].map((m) => m[1]);
  for (const asset of assets) {
    if (asset === '/') continue;
    assert.ok(fs.existsSync(path.join(PWA_DIR, asset.replace(/^\//, ''))), `Missing asset: ${asset}`);
  }
});

test('Cloudflare Pages Function and Netlify Adapter enforce CORS, health, yt-search, and SSRF allowlists', async () => {
  const healthRes = await onRequest({ request: new Request('https://example.com/api/health') });
  assert.equal(healthRes.status, 200);
  assert.equal((await healthRes.json()).ok, true);

  const ytRes = await onRequest({ request: new Request('https://example.com/api/yt-search?q=odnogo&limit=5') });
  assert.equal(ytRes.status, 200);
  const ytJson = await ytRes.json();
  assert.ok(Array.isArray(ytJson.items) && ytJson.items.length > 0, 'yt-search should return Innertube items');

  const blockedImg = await onRequest({
    request: new Request('https://example.com/api/image?url=https://evil.example.com/x.png'),
  });
  assert.equal(blockedImg.status, 403);

  const blockedStream = await onRequest({
    request: new Request('https://example.com/api/stream?url=http://169.254.169.254/latest'),
  });
  assert.equal(blockedStream.status, 403);

  const netlifyHealth = await netlifyMod.default(
    new Request('https://example.com/.netlify/functions/api/health'),
  );
  assert.equal(netlifyHealth.status, 200);
});

test('Live integration: Home catalog, search (partial/mood/international), stream URLs, and lyrics work end-to-end', async () => {
  const sections = await loadCuratedHomeSections(0);
  assert.ok(sections.length >= 6, `Expected >= 6 sections, got ${sections.length}`);
  const titles = sections.map((s) => s.title);
  assert.ok(titles.includes('Viral 50 India'));
  assert.ok(titles.includes('Bollywood Hits'));
  assert.ok(titles.includes('English Hits'));

  // Partial & mood searches
  const partial = await searchGlobalSongs('apna');
  assert.ok(partial.length >= 5, 'Partial search should return >= 5 songs');

  const mood = await searchGlobalSongs('sad song');
  assert.ok(mood.length >= 5, 'Mood search should return >= 5 songs');

  const intl = await searchGlobalSongs('odnogo');
  assert.ok(intl.length >= 1, 'International search should return results');

  // Stream resolution & HTTP 206 playable audio check
  const sampleSong = partial[0];
  const streamUrls = await resolveStreamCandidates(sampleSong);
  assert.ok(streamUrls.length >= 1, 'Should resolve at least 1 stream URL');
  const rangeRes = await realFetch(streamUrls[0], { headers: { Range: 'bytes=0-1023' } });
  assert.ok(rangeRes.status === 200 || rangeRes.status === 206, `Audio URL returned ${rangeRes.status}`);

  // LRCLIB synced lyrics
  const lyrics = await fetchSyncedLyrics({
    id: 'test_kesariya',
    title: 'Kesariya',
    artist: 'Arijit Singh',
    durationMs: 268000,
  });
  assert.ok(lyrics.syncedLines.length > 5 || Boolean(lyrics.plainLyrics), 'Should fetch lyrics from LRCLIB');
});
