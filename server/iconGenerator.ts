import { PNG } from 'pngjs';

export interface MipmapIconSet {
  path: string;
  content: Buffer;
}

const MIPMAP_DENSITIES: Array<{ dir: string; size: number }> = [
  { dir: 'mipmap-mdpi', size: 48 },
  { dir: 'mipmap-hdpi', size: 72 },
  { dir: 'mipmap-xhdpi', size: 96 },
  { dir: 'mipmap-xxhdpi', size: 144 },
  { dir: 'mipmap-xxxhdpi', size: 192 },
];

/**
 * Bilinear resize for RGBA PNG buffers without native binary dependencies.
 */
function resizePngBuffer(src: PNG, targetSize: number, roundMask: boolean): Buffer {
  const dst = new PNG({ width: targetSize, height: targetSize });
  const scaleX = src.width / targetSize;
  const scaleY = src.height / targetSize;
  const center = (targetSize - 1) / 2;
  const radius = targetSize / 2;

  for (let y = 0; y < targetSize; y++) {
    for (let x = 0; x < targetSize; x++) {
      const dstIdx = (y * targetSize + x) * 4;

      // Apply clean anti-aliased circular mask for ic_launcher_round
      let maskAlpha = 1;
      if (roundMask) {
        const dx = x - center;
        const dy = y - center;
        const dist = Math.sqrt(dx * dx + dy * dy);
        if (dist > radius) {
          maskAlpha = 0;
        } else if (dist > radius - 1.25) {
          maskAlpha = Math.max(0, (radius - dist) / 1.25);
        }
      }

      if (maskAlpha === 0) {
        dst.data[dstIdx] = 0;
        dst.data[dstIdx + 1] = 0;
        dst.data[dstIdx + 2] = 0;
        dst.data[dstIdx + 3] = 0;
        continue;
      }

      const gx = Math.min(src.width - 1, Math.max(0, (x + 0.5) * scaleX - 0.5));
      const gy = Math.min(src.height - 1, Math.max(0, (y + 0.5) * scaleY - 0.5));

      const x0 = Math.floor(gx);
      const y0 = Math.floor(gy);
      const x1 = Math.min(src.width - 1, x0 + 1);
      const y1 = Math.min(src.height - 1, y0 + 1);
      const tx = gx - x0;
      const ty = gy - y0;

      const idx00 = (y0 * src.width + x0) * 4;
      const idx10 = (y0 * src.width + x1) * 4;
      const idx01 = (y1 * src.width + x0) * 4;
      const idx11 = (y1 * src.width + x1) * 4;

      for (let c = 0; c < 4; c++) {
        const top = src.data[idx00 + c] * (1 - tx) + src.data[idx10 + c] * tx;
        const bottom = src.data[idx01 + c] * (1 - tx) + src.data[idx11 + c] * tx;
        let val = top * (1 - ty) + bottom * ty;
        if (c === 3) {
          val *= maskAlpha;
        }
        dst.data[dstIdx + c] = Math.round(Math.min(255, Math.max(0, val)));
      }
    }
  }

  return PNG.sync.write(dst);
}

/**
 * Generates a crisp high-contrast default launcher icon (dark slate tile with emerald-cyan geometric mark)
 * at 512x512 when the user does not upload a custom icon.
 */
function createDefaultSourceIcon(): PNG {
  const size = 512;
  const png = new PNG({ width: size, height: size });
  const center = size / 2;
  const cornerRadius = 112;

  for (let y = 0; y < size; y++) {
    for (let x = 0; x < size; x++) {
      const idx = (y * size + x) * 4;

      // Rounded squircle bounds
      const dx = Math.max(0, Math.abs(x - center) - (center - cornerRadius));
      const dy = Math.max(0, Math.abs(y - center) - (center - cornerRadius));
      const cornerDist = Math.sqrt(dx * dx + dy * dy);
      if (cornerDist > cornerRadius) {
        png.data[idx] = 0;
        png.data[idx + 1] = 0;
        png.data[idx + 2] = 0;
        png.data[idx + 3] = 0;
        continue;
      }

      // Base dark gradient background (#0F172A -> #162238)
      const gradT = (x * 0.35 + y * 0.65) / size;
      let r = Math.round(15 + gradT * 10);
      let g = Math.round(23 + gradT * 14);
      let b = Math.round(42 + gradT * 22);
      const a = 255;

      // Geometric Android-inspired package prism / cube emblem in center
      const nx = (x - center) / 140;
      const ny = (y - center) / 140;

      // Outer hexagon/diamond ring
      const hexDist = Math.max(Math.abs(nx) * 0.866 + Math.abs(ny) * 0.5, Math.abs(ny));
      if (hexDist >= 0.72 && hexDist <= 0.92) {
        // Emerald accent (#10B981 -> #34D399)
        r = 16;
        g = 185;
        b = 129;
      } else if (hexDist < 0.48) {
        // Inner core accent (#38BDF8 sky highlight)
        if (ny < 0.05 && Math.abs(nx) < 0.42) {
          r = 56;
          g = 189;
          b = 248;
        } else {
          r = 226;
          g = 232;
          b = 240;
        }
      }

      png.data[idx] = r;
      png.data[idx + 1] = g;
      png.data[idx + 2] = b;
      png.data[idx + 3] = a;
    }
  }

  return png;
}

export function generateAndroidMipmapIcons(customIconPngBuffer?: Buffer | null): MipmapIconSet[] {
  let sourcePng: PNG;

  if (customIconPngBuffer && customIconPngBuffer.length > 0) {
    try {
      sourcePng = PNG.sync.read(customIconPngBuffer);
    } catch {
      throw new Error('Uploaded app icon must be a valid PNG file.');
    }
  } else {
    sourcePng = createDefaultSourceIcon();
  }

  const icons: MipmapIconSet[] = [];
  for (const density of MIPMAP_DENSITIES) {
    icons.push({
      path: `app/src/main/res/${density.dir}/ic_launcher.png`,
      content: resizePngBuffer(sourcePng, density.size, false),
    });
    icons.push({
      path: `app/src/main/res/${density.dir}/ic_launcher_round.png`,
      content: resizePngBuffer(sourcePng, density.size, true),
    });
  }

  return icons;
}
