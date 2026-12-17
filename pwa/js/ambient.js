const DEFAULT_PRIMARY = '#1D4ED8';
const DEFAULT_SECONDARY = '#0E7490';

let hiddenCanvas = null;

function rgbToHsl(r, g, b) {
  r /= 255;
  g /= 255;
  b /= 255;
  const max = Math.max(r, g, b);
  const min = Math.min(r, g, b);
  const l = (max + min) / 2;
  let h = 0;
  let s = 0;
  if (max !== min) {
    const d = max - min;
    s = l > 0.5 ? d / (2 - max - min) : d / (max + min);
    switch (max) {
      case r:
        h = (g - b) / d + (g < b ? 6 : 0);
        break;
      case g:
        h = (b - r) / d + 2;
        break;
      default:
        h = (r - g) / d + 4;
        break;
    }
    h *= 60;
  }
  return [h, s, l];
}

function clampColorForAmbient(r, g, b) {
  const [h, s, l] = rgbToHsl(r, g, b);
  const clampedS = Math.min(Math.max(s * 100, 35), 85);
  const clampedL = Math.min(Math.max(l * 100, 24), 48);
  return `hsl(${Math.round(h)} ${Math.round(clampedS)}% ${Math.round(clampedL)}%)`;
}

function loadCorsImage(url) {
  return new Promise((resolve, reject) => {
    const img = new Image();
    img.crossOrigin = 'anonymous';
    img.referrerPolicy = 'no-referrer';
    img.onload = () => resolve(img);
    img.onerror = () => reject(new Error('Image load failed'));
    img.src = url;
  });
}

function extractPaletteFromImage(img) {
  if (!hiddenCanvas) {
    hiddenCanvas = document.createElement('canvas');
    hiddenCanvas.width = 36;
    hiddenCanvas.height = 36;
  }
  const ctx = hiddenCanvas.getContext('2d', { willReadFrequently: true });
  if (!ctx) return null;

  ctx.clearRect(0, 0, 36, 36);
  ctx.drawImage(img, 0, 0, 36, 36);
  const { data } = ctx.getImageData(0, 0, 36, 36);

  let bestPrimaryScore = -1;
  let primaryRgb = [29, 78, 216];
  let bestSecondaryScore = -1;
  let secondaryRgb = [14, 116, 144];

  for (let i = 0; i < data.length; i += 8) {
    const a = data[i + 3];
    if (a < 180) continue;
    const r = data[i];
    const g = data[i + 1];
    const b = data[i + 2];
    const [, s, l] = rgbToHsl(r, g, b);
    if (l < 0.08 || l > 0.92) continue;

    const vibrancy = s * 1.4 + (1 - Math.abs(l - 0.45)) * 0.6;
    if (vibrancy > bestPrimaryScore) {
      bestPrimaryScore = vibrancy;
      primaryRgb = [r, g, b];
    }
  }

  const [ph] = rgbToHsl(...primaryRgb);
  for (let i = 0; i < data.length; i += 8) {
    const a = data[i + 3];
    if (a < 180) continue;
    const r = data[i];
    const g = data[i + 1];
    const b = data[i + 2];
    const [h, s, l] = rgbToHsl(r, g, b);
    if (l < 0.08 || l > 0.92) continue;
    const hueDiff = Math.min(Math.abs(h - ph), 360 - Math.abs(h - ph));
    const score = s * 1.2 + (hueDiff / 180) * 1.1;
    if (score > bestSecondaryScore) {
      bestSecondaryScore = score;
      secondaryRgb = [r, g, b];
    }
  }

  return {
    primary: clampColorForAmbient(...primaryRgb),
    secondary: clampColorForAmbient(...secondaryRgb),
  };
}

export function applyAmbientPalette(primary = DEFAULT_PRIMARY, secondary = DEFAULT_SECONDARY) {
  document.documentElement.style.setProperty('--ambient-primary', primary);
  document.documentElement.style.setProperty('--ambient-secondary', secondary);
}

export async function updateAmbientFromArtwork(artworkUrl, supportsProxy = false) {
  if (!artworkUrl) {
    applyAmbientPalette();
    return;
  }
  const candidates = supportsProxy
    ? [artworkUrl, `/api/image?url=${encodeURIComponent(artworkUrl)}`]
    : [artworkUrl];

  for (const src of candidates) {
    try {
      const img = await loadCorsImage(src);
      const palette = extractPaletteFromImage(img);
      if (palette) {
        applyAmbientPalette(palette.primary, palette.secondary);
        return;
      }
    } catch {
      // Try next CORS source or fall back cleanly
    }
  }
}
