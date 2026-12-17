export function initPwa({ installBtn, offlineBadge }) {
  let deferredPrompt = null;

  if ('serviceWorker' in navigator) {
    window.addEventListener('load', () => {
      navigator.serviceWorker
        .register('/sw.js', { scope: '/' })
        .catch(() => {
          // Non-fatal in non-HTTPS local preview
        });
    });
  }

  window.addEventListener('beforeinstallprompt', (event) => {
    event.preventDefault();
    deferredPrompt = event;
    if (installBtn) {
      installBtn.hidden = false;
    }
  });

  window.addEventListener('appinstalled', () => {
    deferredPrompt = null;
    if (installBtn) {
      installBtn.hidden = true;
    }
  });

  if (installBtn) {
    installBtn.addEventListener('click', async () => {
      if (!deferredPrompt) return;
      deferredPrompt.prompt();
      try {
        await deferredPrompt.userChoice;
      } catch {
        // Ignore cancelled prompt
      }
      deferredPrompt = null;
      installBtn.hidden = true;
    });
  }

  const syncNetworkUi = () => {
    if (!offlineBadge) return;
    offlineBadge.hidden = navigator.onLine;
  };
  window.addEventListener('online', syncNetworkUi);
  window.addEventListener('offline', syncNetworkUi);
  syncNetworkUi();
}
