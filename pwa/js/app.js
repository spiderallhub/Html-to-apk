import {
  checkProxySupport,
  loadCuratedHomeSections,
  resolveStreamCandidates,
  searchGlobalSongs,
} from './api.js';
import { updateAmbientFromArtwork } from './ambient.js';
import { fetchSyncedLyrics, findActiveLyricIndex } from './lyrics.js';
import { AetherAudioPlayer } from './player.js';
import { initPwa } from './pwa.js';
import {
  ROTATION_INTERVAL_MS,
  addRecentSong,
  loadHomeCache,
  loadLikedSongs,
  loadRecentSongs,
  saveHomeCache,
  saveLikedSongs,
} from './storage.js';

const PATH_HEART_FILLED =
  'M12 21.35l-1.45-1.32C5.4 15.36 2 12.28 2 8.5 2 5.42 4.42 3 7.5 3c1.74 0 3.41.81 4.5 2.09C13.09 3.81 14.76 3 16.5 3 19.58 3 22 5.42 22 8.5c0 3.78-3.4 6.86-8.55 11.54L12 21.35z';
const PATH_HEART_OUTLINE =
  'M16.5 3c-1.74 0-3.41.81-4.5 2.09C10.91 3.81 9.24 3 7.5 3 4.42 3 2 5.42 2 8.5c0 3.78 3.4 6.86 8.55 11.54L12 21.35l1.45-1.32C18.6 15.36 22 12.28 22 8.5 22 5.42 19.58 3 16.5 3zm-4.4 15.55-.1.1-.1-.1C7.14 14.24 4 11.39 4 8.5 4 6.5 5.5 5 7.5 5c1.54 0 3.04.99 3.57 2.36h1.87C13.46 5.99 14.96 5 16.5 5c2 0 3.5 1.5 3.5 3.5 0 2.89-3.14 5.74-7.9 10.05z';
const PATH_PLAY = 'M8 5v14l11-7z';
const PATH_PAUSE = 'M6 19h4V5H6v14zm8-14v14h4V5h-4z';

const el = {
  homeScreen: document.getElementById('home-screen'),
  nowPlayingScreen: document.getElementById('now-playing-screen'),
  navHomeBtn: document.getElementById('nav-home-btn'),
  navLikedBtn: document.getElementById('nav-liked-btn'),
  navLikedIcon: document.getElementById('nav-liked-icon'),
  searchInput: document.getElementById('search-input'),
  clearSearchBtn: document.getElementById('clear-search-btn'),
  voiceSearchBtn: document.getElementById('voice-search-btn'),
  installPwaBtn: document.getElementById('install-pwa-btn'),
  offlineBadge: document.getElementById('offline-badge'),
  miniPlayerPill: document.getElementById('mini-player-pill'),
  miniArt: document.getElementById('mini-art'),
  miniTitle: document.getElementById('mini-title'),
  miniSub: document.getElementById('mini-sub'),
  homeScrollArea: document.getElementById('home-scroll-area'),
  pullIndicator: document.getElementById('pull-indicator'),
  homeBody: document.getElementById('home-body'),
  npBackBtn: document.getElementById('np-back-btn'),
  npHomeBtn: document.getElementById('np-home-btn'),
  npArt: document.getElementById('np-art'),
  npTitle: document.getElementById('np-title'),
  npArtist: document.getElementById('np-artist'),
  npError: document.getElementById('np-error'),
  npSeek: document.getElementById('np-seek'),
  npPosTime: document.getElementById('np-pos-time'),
  npDurTime: document.getElementById('np-dur-time'),
  npPrevBtn: document.getElementById('np-prev-btn'),
  npPlayBtn: document.getElementById('np-play-btn'),
  npPlayIcon: document.getElementById('np-play-icon'),
  npBuffering: document.getElementById('np-buffering'),
  npNextBtn: document.getElementById('np-next-btn'),
  npLikeBtn: document.getElementById('np-like-btn'),
  npLikeIcon: document.getElementById('np-like-icon'),
  lyricsContent: document.getElementById('lyrics-content'),
};

const appState = {
  screen: 'HOME', // 'HOME' | 'NOW_PLAYING'
  homeTab: 'HOME', // 'HOME' | 'LIKED'
  isLoadingHome: true,
  isRefreshing: false,
  homeError: null,
  curatedSections: [],
  recentSongs: loadRecentSongs(),
  likedSongs: loadLikedSongs(),
  rotationTick: 0,
  searchQuery: '',
  isSearching: false,
  hasSearched: false,
  searchResults: [],
  lyricsLoading: false,
  lyrics: { syncedLines: [], plainLyrics: null, isInstrumental: false },
  activeLyricIdx: -1,
  isSeeking: false,
  playRequestSeq: 0,
  searchRequestSeq: 0,
};

let searchDebounceTimer = null;

const player = new AetherAudioPlayer({
  onStateChange: (pState) => renderPlayerUi(pState),
  onEnded: (reason) => {
    if (reason === 'manual_prev') playPrevious();
    else playNext();
  },
});

function formatTime(ms) {
  const totalSec = Math.max(0, Math.floor((ms || 0) / 1000));
  const m = Math.floor(totalSec / 60);
  const s = totalSec % 60;
  return `${m}:${String(s).padStart(2, '0')}`;
}

function setSvgPath(svgEl, pathD) {
  const path = svgEl?.querySelector('path');
  if (path) path.setAttribute('d', pathD);
}

function isSongLiked(songId) {
  return appState.likedSongs.some((s) => s.id === songId);
}

function composeSections(curated, recents) {
  if (!recents || recents.length === 0) return curated;
  const recentSection = {
    id: 'recent_playing',
    title: 'Recently Played',
    songs: recents,
  };
  const copy = [...curated];
  copy.splice(Math.min(2, copy.length), 0, recentSection);
  return copy;
}

function createSongCard(song, queue) {
  const btn = document.createElement('button');
  btn.type = 'button';
  btn.className = 'song-card';
  btn.setAttribute('aria-label', `${song.title} by ${song.artist}`);

  const artWrap = document.createElement('div');
  artWrap.className = 'song-card-art-wrap';
  const img = document.createElement('img');
  img.className = 'song-card-art';
  img.alt = song.title;
  img.loading = 'lazy';
  img.decoding = 'async';
  img.referrerPolicy = 'no-referrer';
  img.src = song.highResArtworkUrl || song.artworkUrl || '/icons/icon-192x192.png';
  img.onerror = () => {
    if (song.artworkUrl && img.src !== song.artworkUrl) {
      img.src = song.artworkUrl;
    } else if (!img.src.endsWith('/icons/icon-192x192.png')) {
      img.src = '/icons/icon-192x192.png';
    }
  };
  artWrap.appendChild(img);

  const titleEl = document.createElement('div');
  titleEl.className = 'song-card-title';
  titleEl.textContent = song.title;

  const artistEl = document.createElement('div');
  artistEl.className = 'song-card-artist';
  artistEl.textContent = song.artist;

  btn.append(artWrap, titleEl, artistEl);
  btn.addEventListener('click', () => {
    playSongFromList(song, queue);
    openNowPlaying();
  });
  return btn;
}

function renderHeaderNav() {
  const showSearch = appState.searchQuery.trim().length > 0;
  el.navHomeBtn.classList.toggle('is-active-home', appState.homeTab === 'HOME' && !showSearch);
  el.navLikedBtn.classList.toggle('is-active-like', appState.homeTab === 'LIKED' && !showSearch);
  setSvgPath(
    el.navLikedIcon,
    appState.homeTab === 'LIKED' && !showSearch ? PATH_HEART_FILLED : PATH_HEART_OUTLINE,
  );
  el.clearSearchBtn.hidden = appState.searchQuery.length === 0;
  if (voiceSupported) {
    el.voiceSearchBtn.hidden = appState.searchQuery.length > 0;
  }
}

function renderHomeContent() {
  renderHeaderNav();
  el.homeBody.innerHTML = '';
  const query = appState.searchQuery.trim();

  if (query.length > 0) {
    if (appState.isSearching && appState.searchResults.length === 0) {
      el.homeBody.innerHTML = '<div class="center-state"><div class="spinner"></div></div>';
      return;
    }
    if (!appState.isSearching && appState.searchResults.length === 0 && appState.hasSearched) {
      el.homeBody.innerHTML = `
        <div class="center-state">
          <svg viewBox="0 0 24 24" width="44" height="44" fill="#64748B"><path d="M12 3v10.55c-.59-.34-1.27-.55-2-.55-2.21 0-4 1.79-4 4s1.79 4 4 4 4-1.79 4-4V7h4V3h-6z"/></svg>
        </div>
      `;
      return;
    }
    const grid = document.createElement('div');
    grid.className = 'song-grid';
    for (const song of appState.searchResults) {
      grid.appendChild(createSongCard(song, appState.searchResults));
    }
    el.homeBody.appendChild(grid);
    return;
  }

  if (appState.homeTab === 'LIKED') {
    if (appState.likedSongs.length === 0) {
      el.homeBody.innerHTML = `
        <div class="center-state">
          <svg viewBox="0 0 24 24" width="48" height="48" fill="#64748B"><path d="${PATH_HEART_OUTLINE}"/></svg>
        </div>
      `;
      return;
    }
    const grid = document.createElement('div');
    grid.className = 'song-grid';
    for (const song of appState.likedSongs) {
      grid.appendChild(createSongCard(song, appState.likedSongs));
    }
    el.homeBody.appendChild(grid);
    return;
  }

  if (appState.isLoadingHome && appState.curatedSections.length === 0) {
    el.homeBody.innerHTML = '<div class="center-state"><div class="spinner"></div></div>';
    return;
  }

  if (appState.homeError && appState.curatedSections.length === 0) {
    const wrap = document.createElement('div');
    wrap.className = 'center-state';
    const msg = document.createElement('p');
    msg.textContent = appState.homeError;
    const retryBtn = document.createElement('button');
    retryBtn.type = 'button';
    retryBtn.className = 'icon-btn is-primary';
    retryBtn.setAttribute('aria-label', 'Retry');
    retryBtn.innerHTML = '<svg viewBox="0 0 24 24"><path d="M17.65 6.35A7.958 7.958 0 0 0 12 4c-4.42 0-7.99 3.58-7.99 8s3.57 8 7.99 8c3.73 0 6.84-2.55 7.73-6h-2.08A5.99 5.99 0 0 1 12 18c-3.31 0-6-2.69-6-6s2.69-6 6-6c1.66 0 3.14.69 4.22 1.78L13 11h7V4l-2.35 2.35z"/></svg>';
    retryBtn.addEventListener('click', () => loadHome(false));
    wrap.append(msg, retryBtn);
    el.homeBody.appendChild(wrap);
    return;
  }

  const sections = composeSections(appState.curatedSections, appState.recentSongs);
  const listWrap = document.createElement('div');
  listWrap.className = 'sections-list';

  for (const section of sections) {
    const secEl = document.createElement('section');
    secEl.setAttribute('aria-label', section.title);

    const h2 = document.createElement('h2');
    h2.className = 'section-heading';
    h2.textContent = section.title;

    const shelf = document.createElement('div');
    shelf.className = 'song-shelf';
    for (const song of section.songs) {
      shelf.appendChild(createSongCard(song, section.songs));
    }

    secEl.append(h2, shelf);
    listWrap.appendChild(secEl);
  }
  el.homeBody.appendChild(listWrap);
}

function renderPlayerUi(pState) {
  const song = pState.currentSong;

  // Mini pill
  if (!song) {
    el.miniPlayerPill.hidden = true;
  } else {
    el.miniPlayerPill.hidden = false;
    el.miniArt.src = song.artworkUrl || song.highResArtworkUrl || '/icons/icon-96x96.png';
    el.miniTitle.textContent = song.title;
    el.miniSub.textContent = pState.isPlaying ? song.artist : 'Paused';
  }

  if (!song) return;

  if (el.npArt.dataset.songId !== song.id) {
    el.npArt.dataset.songId = song.id;
    const hiRes = song.highResArtworkUrl || song.artworkUrl || '/icons/icon-512x512.png';
    el.npArt.referrerPolicy = 'no-referrer';
    el.npArt.src = hiRes;
    el.npArt.onerror = () => {
      if (song.artworkUrl && el.npArt.src !== song.artworkUrl) {
        el.npArt.src = song.artworkUrl;
      } else if (!el.npArt.src.endsWith('/icons/icon-512x512.png')) {
        el.npArt.src = '/icons/icon-512x512.png';
      }
    };
  }

  el.npTitle.textContent = song.title;
  el.npArtist.textContent = song.artist;

  if (pState.errorMessage) {
    el.npError.textContent = pState.errorMessage;
    el.npError.hidden = false;
  } else {
    el.npError.hidden = true;
  }

  setSvgPath(el.npPlayIcon, pState.isPlaying ? PATH_PAUSE : PATH_PLAY);
  el.npBuffering.hidden = !pState.isBuffering;

  const liked = isSongLiked(song.id);
  setSvgPath(el.npLikeIcon, liked ? PATH_HEART_FILLED : PATH_HEART_OUTLINE);
  el.npLikeBtn.style.color = liked ? 'var(--heart-rose)' : 'var(--text-primary)';

  const dur = pState.durationMs || 0;
  const pos = pState.positionMs || 0;
  if (!appState.isSeeking) {
    const pct = dur > 0 ? Math.min(100, Math.max(0, (pos / dur) * 100)) : 0;
    el.npSeek.value = String(Math.round(pct * 10));
    el.npSeek.style.setProperty('--seek-pct', `${pct}%`);
  }
  el.npPosTime.textContent = formatTime(pos);
  el.npDurTime.textContent = formatTime(dur);

  // Sync active lyric row smoothly without rebuilding DOM
  const lines = appState.lyrics.syncedLines;
  if (lines && lines.length > 0) {
    const idx = findActiveLyricIndex(lines, pos);
    if (idx !== appState.activeLyricIdx) {
      const prevEl = el.lyricsContent.querySelector('.lyric-line.is-active');
      prevEl?.classList.remove('is-active');
      appState.activeLyricIdx = idx;
      if (idx >= 0) {
        const activeEl = el.lyricsContent.children[idx];
        if (activeEl) {
          activeEl.classList.add('is-active');
          activeEl.scrollIntoView({ behavior: 'smooth', block: 'center' });
        }
      }
    }
  }
}

function renderLyricsPane() {
  appState.activeLyricIdx = -1;
  el.lyricsContent.innerHTML = '';

  if (appState.lyricsLoading) {
    el.lyricsContent.innerHTML = '<div class="center-state"><div class="spinner sm"></div></div>';
    return;
  }

  const { syncedLines, plainLyrics, isInstrumental } = appState.lyrics;
  if (syncedLines && syncedLines.length > 0) {
    for (const line of syncedLines) {
      const btn = document.createElement('button');
      btn.type = 'button';
      btn.className = 'lyric-line';
      btn.textContent = line.text;
      btn.addEventListener('click', () => player.seekTo(line.timeMs));
      el.lyricsContent.appendChild(btn);
    }
    return;
  }

  if (plainLyrics) {
    const div = document.createElement('div');
    div.className = 'plain-lyrics';
    div.textContent = plainLyrics;
    el.lyricsContent.appendChild(div);
    return;
  }

  const empty = document.createElement('div');
  empty.className = 'center-state';
  empty.textContent = isInstrumental
    ? 'Instrumental track'
    : 'Lyrics unavailable for this track';
  el.lyricsContent.appendChild(empty);
}

function setScreen(screen, pushHistory = true) {
  appState.screen = screen;
  const isNowPlaying = screen === 'NOW_PLAYING';
  el.homeScreen.hidden = isNowPlaying;
  el.nowPlayingScreen.hidden = !isNowPlaying;

  if (isNowPlaying) {
    if (pushHistory && window.location.hash !== '#now-playing') {
      window.history.pushState({ screen: 'NOW_PLAYING' }, '', '#now-playing');
    }
    el.npPlayBtn.focus({ preventScroll: true });
  } else {
    renderHomeContent();
    if (pushHistory && window.location.hash === '#now-playing') {
      window.history.back();
    }
  }
}

function openNowPlaying() {
  setScreen('NOW_PLAYING', true);
}

async function playSongFromList(song, queue) {
  const list = queue && queue.length ? queue : [song];
  const idx = Math.max(0, list.findIndex((s) => s.id === song.id));
  await startPlaybackAt(list, idx);
}

async function startPlaybackAt(queue, index) {
  const song = queue[index];
  if (!song) return;
  const seq = ++appState.playRequestSeq;

  player.setQueueContext(queue, index);
  appState.recentSongs = addRecentSong(song);
  if (appState.screen === 'HOME' && !appState.searchQuery.trim() && appState.homeTab === 'HOME') {
    renderHomeContent();
  }

  checkProxySupport().then((hasProxy) => {
    updateAmbientFromArtwork(song.highResArtworkUrl || song.artworkUrl, hasProxy);
  });

  appState.lyricsLoading = true;
  appState.lyrics = { syncedLines: [], plainLyrics: null, isInstrumental: false };
  renderLyricsPane();

  fetchSyncedLyrics(song).then((lyricsRes) => {
    if (seq !== appState.playRequestSeq) return;
    appState.lyricsLoading = false;
    appState.lyrics = lyricsRes;
    renderLyricsPane();
  });

  try {
    const urls = await resolveStreamCandidates(song);
    if (seq !== appState.playRequestSeq) return;
    await player.playCandidates(song, urls);
  } catch {
    if (seq !== appState.playRequestSeq) return;
    player.setStreamError(`Unable to play ${song.title}`);
  }
}

function playNext() {
  const { queue, currentIndex } = player.state;
  if (!queue || queue.length === 0) return;
  const nextIndex = (currentIndex + 1) % queue.length;
  startPlaybackAt(queue, nextIndex);
}

function playPrevious() {
  const { queue, currentIndex, positionMs } = player.state;
  if (!queue || queue.length === 0) return;
  if (positionMs > 4000) {
    player.seekTo(0);
    return;
  }
  const prevIndex = currentIndex > 0 ? currentIndex - 1 : queue.length - 1;
  startPlaybackAt(queue, prevIndex);
}

function toggleLike(song) {
  if (!song) return;
  const exists = isSongLiked(song.id);
  appState.likedSongs = exists
    ? appState.likedSongs.filter((s) => s.id !== song.id)
    : [song, ...appState.likedSongs];
  saveLikedSongs(appState.likedSongs);
  renderPlayerUi(player.state);
  if (appState.homeTab === 'LIKED') {
    renderHomeContent();
  }
}

async function loadHome(silent = false) {
  if (!silent && appState.curatedSections.length === 0) {
    appState.isLoadingHome = true;
    appState.homeError = null;
    renderHomeContent();
  }

  const sections = await loadCuratedHomeSections(appState.rotationTick);
  appState.isLoadingHome = false;
  if (sections.length > 0) {
    appState.curatedSections = sections;
    appState.homeError = null;
    saveHomeCache(sections, appState.rotationTick);
  } else if (appState.curatedSections.length === 0) {
    appState.homeError = 'Unable to reach music catalog. Check network connection.';
  }
  renderHomeContent();
}

async function refreshHome() {
  if (appState.isRefreshing) return;
  appState.isRefreshing = true;
  el.pullIndicator.classList.add('is-visible');
  appState.rotationTick++;
  const sections = await loadCuratedHomeSections(appState.rotationTick);
  appState.isRefreshing = false;
  el.pullIndicator.classList.remove('is-visible');
  if (sections.length > 0) {
    appState.curatedSections = sections;
    appState.homeError = null;
    saveHomeCache(sections, appState.rotationTick);
    renderHomeContent();
  }
}

async function executeSearch(query) {
  const trimmed = query.trim();
  if (!trimmed) return;
  const seq = ++appState.searchRequestSeq;
  appState.isSearching = true;
  appState.hasSearched = true;
  renderHomeContent();

  const results = await searchGlobalSongs(trimmed);
  if (seq !== appState.searchRequestSeq) return;
  appState.isSearching = false;
  appState.searchResults = results;
  renderHomeContent();
}

function clearSearch() {
  window.clearTimeout(searchDebounceTimer);
  appState.searchRequestSeq++;
  appState.searchQuery = '';
  appState.isSearching = false;
  appState.hasSearched = false;
  appState.searchResults = [];
  el.searchInput.value = '';
  renderHomeContent();
}

// Voice Search (only shown when Web Speech API is supported by the browser)
const SpeechRecognitionCtor = window.SpeechRecognition || window.webkitSpeechRecognition;
const voiceSupported = Boolean(SpeechRecognitionCtor);
if (voiceSupported) {
  el.voiceSearchBtn.hidden = false;
  el.voiceSearchBtn.addEventListener('click', () => {
    try {
      const rec = new SpeechRecognitionCtor();
      rec.lang = 'en-IN';
      rec.interimResults = false;
      rec.maxAlternatives = 1;
      rec.onresult = (event) => {
        const spoken = event.results?.[0]?.[0]?.transcript || '';
        if (spoken) {
          el.searchInput.value = spoken;
          appState.searchQuery = spoken;
          executeSearch(spoken);
        }
      };
      rec.start();
    } catch {
      el.searchInput.focus();
    }
  });
}

// Navigation & Controls Events
el.navHomeBtn.addEventListener('click', () => {
  const alreadyOnHome = appState.homeTab === 'HOME' && !appState.searchQuery.trim();
  appState.homeTab = 'HOME';
  if (appState.searchQuery.trim()) {
    clearSearch();
  } else if (alreadyOnHome) {
    refreshHome();
  } else {
    renderHomeContent();
  }
});

el.navLikedBtn.addEventListener('click', () => {
  appState.homeTab = 'LIKED';
  if (appState.searchQuery.trim()) {
    clearSearch();
  } else {
    renderHomeContent();
  }
});

el.searchInput.addEventListener('input', (e) => {
  const val = e.target.value;
  appState.searchQuery = val;
  window.clearTimeout(searchDebounceTimer);
  if (!val.trim()) {
    clearSearch();
    return;
  }
  renderHeaderNav();
  searchDebounceTimer = window.setTimeout(() => executeSearch(val), 280);
});

el.searchInput.addEventListener('keydown', (e) => {
  if (e.key === 'Enter') {
    window.clearTimeout(searchDebounceTimer);
    executeSearch(el.searchInput.value);
  }
});

el.clearSearchBtn.addEventListener('click', () => {
  clearSearch();
  el.searchInput.focus();
});

el.miniPlayerPill.addEventListener('click', openNowPlaying);
el.npBackBtn.addEventListener('click', () => setScreen('HOME'));
el.npHomeBtn.addEventListener('click', () => {
  appState.homeTab = 'HOME';
  setScreen('HOME');
  renderHomeContent();
});

el.npPlayBtn.addEventListener('click', () => {
  player.togglePlayPause((song) => {
    const queue = player.state.queue.length ? player.state.queue : [song];
    const idx = Math.max(0, player.state.currentIndex);
    startPlaybackAt(queue, idx);
  });
});

el.npNextBtn.addEventListener('click', playNext);
el.npPrevBtn.addEventListener('click', () => {
  if (player.state.positionMs > 4000) player.seekTo(0);
  else playPrevious();
});
el.npLikeBtn.addEventListener('click', () => toggleLike(player.state.currentSong));

// Seekbar scrubbing
el.npSeek.addEventListener('input', () => {
  appState.isSeeking = true;
  const dur = player.state.durationMs || 0;
  const pct = Number(el.npSeek.value) / 10;
  el.npSeek.style.setProperty('--seek-pct', `${pct}%`);
  if (dur > 0) {
    el.npPosTime.textContent = formatTime((pct / 100) * dur);
  }
});

el.npSeek.addEventListener('change', () => {
  appState.isSeeking = false;
  const dur = player.state.durationMs || 0;
  const pct = Number(el.npSeek.value) / 1000;
  if (dur > 0) {
    player.seekTo(pct * dur);
  }
});

el.npSeek.addEventListener('keydown', (e) => {
  if (e.key === 'ArrowRight') {
    e.preventDefault();
    player.seekBy(5000);
  } else if (e.key === 'ArrowLeft') {
    e.preventDefault();
    player.seekBy(-5000);
  }
});

// Touch Pull-to-Refresh for Android Chrome
let touchStartY = 0;
let pulling = false;
el.homeScrollArea.addEventListener('touchstart', (e) => {
  if (el.homeScrollArea.scrollTop <= 0 && appState.homeTab === 'HOME' && !appState.searchQuery.trim()) {
    touchStartY = e.touches[0].clientY;
    pulling = true;
  } else {
    pulling = false;
  }
}, { passive: true });

el.homeScrollArea.addEventListener('touchmove', (e) => {
  if (!pulling) return;
  const delta = e.touches[0].clientY - touchStartY;
  if (delta > 64) {
    el.pullIndicator.classList.add('is-visible');
  }
}, { passive: true });

el.homeScrollArea.addEventListener('touchend', (e) => {
  if (!pulling) return;
  pulling = false;
  const delta = (e.changedTouches[0]?.clientY || 0) - touchStartY;
  if (delta > 72 && el.homeScrollArea.scrollTop <= 0) {
    refreshHome();
  } else if (!appState.isRefreshing) {
    el.pullIndicator.classList.remove('is-visible');
  }
});

// Browser Back Gesture & TV Remote Hardware Keys
window.addEventListener('popstate', () => {
  if (appState.screen === 'NOW_PLAYING' && window.location.hash !== '#now-playing') {
    setScreen('HOME', false);
  } else if (window.location.hash === '#liked') {
    appState.homeTab = 'LIKED';
    setScreen('HOME', false);
    renderHomeContent();
  }
});

window.addEventListener('keydown', (e) => {
  if (e.key === 'Escape' && appState.screen === 'NOW_PLAYING') {
    setScreen('HOME');
  } else if (e.key === 'MediaPlayPause') {
    e.preventDefault();
    el.npPlayBtn.click();
  } else if (e.key === 'MediaTrackNext') {
    e.preventDefault();
    playNext();
  } else if (e.key === 'MediaTrackPrevious') {
    e.preventDefault();
    playPrevious();
  }
});

// Initialization
initPwa({
  installBtn: el.installPwaBtn,
  offlineBadge: el.offlineBadge,
});

if (window.location.hash === '#liked') {
  appState.homeTab = 'LIKED';
} else if (window.location.hash === '#search') {
  setTimeout(() => el.searchInput.focus(), 100);
}

const cachedHome = loadHomeCache();
if (cachedHome && cachedHome.sections.length > 0) {
  appState.curatedSections = cachedHome.sections;
  appState.rotationTick = cachedHome.rotationTick;
  appState.isLoadingHome = false;
  renderHomeContent();
  if (!cachedHome.isFresh) {
    loadHome(true);
  }
} else {
  loadHome(false);
}

// Hourly category & song rotation matching Android implementation
window.setInterval(() => {
  appState.rotationTick++;
  loadHome(true);
}, ROTATION_INTERVAL_MS);
