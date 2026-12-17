export class AetherAudioPlayer {
  constructor({ onStateChange, onEnded, onError }) {
    this.audio = new Audio();
    this.audio.preload = 'auto';
    this.onStateChange = onStateChange;
    this.onEnded = onEnded;
    this.onError = onError;

    this.state = {
      currentSong: null,
      queue: [],
      currentIndex: -1,
      isPlaying: false,
      isBuffering: false,
      positionMs: 0,
      durationMs: 0,
      errorMessage: null,
    };

    this.activeSongId = null;
    this.candidates = [];
    this.candidateIndex = 0;
    this.attemptSeq = 0;
    this.progressTimer = null;
    this.loadTimeoutTimer = null;
    this.hlsInstance = null;

    this.bindAudioEvents();
    this.bindMediaSession();
  }

  bindAudioEvents() {
    this.audio.addEventListener('playing', () => {
      this.clearLoadTimeout();
      this.updateState({ isPlaying: true, isBuffering: false, errorMessage: null });
      this.startProgressLoop();
      this.updateMediaSessionState();
    });

    this.audio.addEventListener('pause', () => {
      this.updateState({ isPlaying: false });
      this.stopProgressLoop();
      this.updateMediaSessionState();
    });

    this.audio.addEventListener('waiting', () => {
      if (this.hasLoadedMedia()) {
        this.updateState({ isBuffering: true });
      }
    });

    this.audio.addEventListener('canplay', () => {
      this.clearLoadTimeout();
      const dur = Number.isFinite(this.audio.duration) && this.audio.duration > 0
        ? this.audio.duration * 1000
        : (this.state.currentSong?.durationMs || 0);
      this.updateState({ isBuffering: false, durationMs: dur });
    });

    this.audio.addEventListener('loadedmetadata', () => {
      this.clearLoadTimeout();
      const dur = Number.isFinite(this.audio.duration) && this.audio.duration > 0
        ? this.audio.duration * 1000
        : (this.state.currentSong?.durationMs || 0);
      this.updateState({ durationMs: dur });
      this.updateMediaSessionState();
    });

    this.audio.addEventListener('ended', () => {
      this.clearLoadTimeout();
      this.stopProgressLoop();
      this.updateState({ isPlaying: false });
      this.onEnded?.();
    });

    this.audio.addEventListener('error', () => {
      const activeId = this.activeSongId;
      const attempt = this.attemptSeq;
      if (!activeId || !this.audio.getAttribute('src')) return;
      this.tryNextCandidateOrFail(activeId, attempt);
    });
  }

  bindMediaSession() {
    if (!('mediaSession' in navigator)) return;
    const ms = navigator.mediaSession;
    try {
      ms.setActionHandler('play', () => this.togglePlayPause());
      ms.setActionHandler('pause', () => this.togglePlayPause());
      ms.setActionHandler('previoustrack', () => this.skipPrevious());
      ms.setActionHandler('nexttrack', () => this.skipNext());
      ms.setActionHandler('seekbackward', (details) => {
        this.seekBy(-((details?.seekOffset || 5) * 1000));
      });
      ms.setActionHandler('seekforward', (details) => {
        this.seekBy((details?.seekOffset || 5) * 1000);
      });
      ms.setActionHandler('seekto', (details) => {
        if (typeof details?.seekTime === 'number') {
          this.seekTo(details.seekTime * 1000);
        }
      });
    } catch {
      // Unsupported action handler on older browsers
    }
  }

  updateMediaSessionMetadata(song) {
    if (!('mediaSession' in navigator) || !song) return;
    const art = song.highResArtworkUrl || song.artworkUrl || '/icons/icon-512x512.png';
    try {
      navigator.mediaSession.metadata = new MediaMetadata({
        title: song.title,
        artist: song.artist,
        album: song.album || 'Aether',
        artwork: [
          { src: art, sizes: '512x512', type: 'image/jpeg' },
          { src: art, sizes: '192x192', type: 'image/jpeg' },
        ],
      });
    } catch {
      // Ignore MediaMetadata failures
    }
  }

  updateMediaSessionState() {
    if (!('mediaSession' in navigator)) return;
    try {
      navigator.mediaSession.playbackState = this.state.isPlaying ? 'playing' : 'paused';
      if (typeof navigator.mediaSession.setPositionState === 'function' && this.state.durationMs > 0) {
        const durSec = this.state.durationMs / 1000;
        const posSec = Math.min(Math.max(0, this.state.positionMs / 1000), durSec);
        navigator.mediaSession.setPositionState({
          duration: durSec,
          playbackRate: 1,
          position: posSec,
        });
      }
    } catch {
      // Ignore position state errors
    }
  }

  updateState(partial) {
    this.state = { ...this.state, ...partial };
    this.onStateChange?.(this.state);
  }

  destroyHls() {
    if (this.hlsInstance) {
      try {
        this.hlsInstance.destroy();
      } catch {
        // Ignore cleanup errors
      }
      this.hlsInstance = null;
    }
  }

  clearLoadTimeout() {
    if (this.loadTimeoutTimer) {
      window.clearTimeout(this.loadTimeoutTimer);
      this.loadTimeoutTimer = null;
    }
  }

  clearCurrentAudio() {
    this.clearLoadTimeout();
    this.stopProgressLoop();
    this.destroyHls();
    this.audio.pause();
    this.audio.removeAttribute('src');
    this.audio.load();
  }

  hasLoadedMedia() {
    return Boolean(this.audio.getAttribute('src')) || Boolean(this.hlsInstance);
  }

  setQueueContext(queue, index) {
    this.attemptSeq++;
    this.clearCurrentAudio();
    const song = queue[index] || null;
    this.activeSongId = song?.id || null;
    this.candidates = [];
    this.candidateIndex = 0;

    this.updateState({
      queue,
      currentIndex: index,
      currentSong: song,
      isPlaying: false,
      isBuffering: true,
      positionMs: 0,
      durationMs: song?.durationMs || 0,
      errorMessage: null,
    });
    if (song) {
      this.updateMediaSessionMetadata(song);
    }
  }

  async playCandidates(song, urls) {
    if (!song || this.activeSongId !== song.id) return;
    if (!Array.isArray(urls) || urls.length === 0) {
      this.setStreamError(`Unable to load ${song.title}`);
      return;
    }
    this.candidates = urls;
    this.candidateIndex = 0;
    await this.loadCandidateUrl(song, urls[0]);
  }

  async loadCandidateUrl(song, url) {
    if (this.activeSongId !== song.id) return;
    const myAttempt = ++this.attemptSeq;
    this.clearLoadTimeout();
    this.destroyHls();

    const isHls = /\.(m3u8)(\?|$)/i.test(url) || url.includes('hls_variant') || url.includes('hls_playlist');
    this.updateState({ isBuffering: true, errorMessage: null });

    this.loadTimeoutTimer = window.setTimeout(() => {
      if (this.activeSongId === song.id && this.attemptSeq === myAttempt && this.audio.readyState < 2) {
        this.tryNextCandidateOrFail(song.id, myAttempt);
      }
    }, 9000);

    try {
      if (isHls && !this.audio.canPlayType('application/vnd.apple.mpegurl') && window.Hls?.isSupported?.()) {
        this.hlsInstance = new window.Hls({ maxBufferLength: 20, maxMaxBufferLength: 35 });
        this.hlsInstance.loadSource(url);
        this.hlsInstance.attachMedia(this.audio);
        this.hlsInstance.on(window.Hls.Events.ERROR, (_ev, data) => {
          if (data?.fatal && this.activeSongId === song.id && this.attemptSeq === myAttempt) {
            this.tryNextCandidateOrFail(song.id, myAttempt);
          }
        });
      } else {
        this.audio.src = url;
      }
      await this.audio.play();
    } catch (err) {
      if (err?.name === 'AbortError') return;
      if (err?.name === 'NotAllowedError') {
        this.clearLoadTimeout();
        this.updateState({ isPlaying: false, isBuffering: false });
        return;
      }
      this.tryNextCandidateOrFail(song.id, myAttempt);
    }
  }

  tryNextCandidateOrFail(songId, attemptId) {
    if (this.activeSongId !== songId || this.attemptSeq !== attemptId) return;
    this.clearLoadTimeout();
    if (this.candidateIndex + 1 < this.candidates.length) {
      this.candidateIndex++;
      const song = this.state.currentSong;
      if (song && song.id === songId) {
        this.loadCandidateUrl(song, this.candidates[this.candidateIndex]);
        return;
      }
    }
    const title = this.state.currentSong?.title || 'track';
    this.setStreamError(`Unable to play ${title}`);
  }

  setStreamError(message) {
    this.attemptSeq++;
    this.clearCurrentAudio();
    this.updateState({
      isBuffering: false,
      isPlaying: false,
      errorMessage: message,
    });
    this.onError?.(message);
  }

  togglePlayPause(onRetryCurrentSong) {
    if (!this.hasLoadedMedia()) {
      if (this.state.currentSong && typeof onRetryCurrentSong === 'function') {
        onRetryCurrentSong(this.state.currentSong);
      }
      return;
    }
    if (this.audio.paused) {
      this.audio.play().catch(() => {});
    } else {
      this.audio.pause();
    }
  }

  seekTo(positionMs) {
    if (!this.hasLoadedMedia()) return;
    const dur = this.state.durationMs || 0;
    const clamped = dur > 0
      ? Math.min(Math.max(0, positionMs), dur)
      : Math.max(0, positionMs);
    this.audio.currentTime = clamped / 1000;
    this.updateState({ positionMs: clamped });
    this.updateMediaSessionState();
  }

  seekBy(deltaMs) {
    const current = (this.audio.currentTime || 0) * 1000;
    this.seekTo(current + deltaMs);
  }

  skipNext() {
    this.onEnded?.('manual_next');
  }

  skipPrevious() {
    const pos = (this.audio.currentTime || 0) * 1000;
    if (pos > 4000) {
      this.seekTo(0);
    } else {
      this.onEnded?.('manual_prev');
    }
  }

  startProgressLoop() {
    if (this.progressTimer) return;
    this.progressTimer = window.setInterval(() => {
      if (this.audio.paused) return;
      const pos = Math.max(0, Math.round((this.audio.currentTime || 0) * 1000));
      const dur = Number.isFinite(this.audio.duration) && this.audio.duration > 0
        ? Math.round(this.audio.duration * 1000)
        : this.state.durationMs;
      this.updateState({ positionMs: pos, durationMs: dur });
    }, 50);
  }

  stopProgressLoop() {
    if (this.progressTimer) {
      window.clearInterval(this.progressTimer);
      this.progressTimer = null;
    }
  }
}
