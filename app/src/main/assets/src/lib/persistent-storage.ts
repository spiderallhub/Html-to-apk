import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import { and, asc, eq } from 'drizzle-orm';
import { db } from '../db/index.ts';
import { apkFileChunks, mediaFiles } from '../db/schema.ts';
import {
  APK_STORAGE_DIR,
  MEDIA_STORAGE_DIR,
  ensureStorageDirectories,
  resolveSafeStoragePath,
} from './apk-utils.ts';

const DB_CHUNK_BYTES = 2 * 1024 * 1024; // 2 MB per chunk row for low-memory Postgres persistence
const apkRestoreInFlight = new Map<number, Promise<string | null>>();

const MEDIA_MIME_MAP: Record<string, string> = {
  '.png': 'image/png',
  '.jpg': 'image/jpeg',
  '.jpeg': 'image/jpeg',
  '.webp': 'image/webp',
};

function writeFileAtomic(targetPath: string, data: Buffer) {
  const tmpPath = `${targetPath}.tmp-${process.pid}-${Date.now()}`;
  try {
    fs.writeFileSync(tmpPath, data);
    fs.renameSync(tmpPath, targetPath);
  } catch (err) {
    try {
      if (fs.existsSync(tmpPath)) fs.unlinkSync(tmpPath);
    } catch {
      // ignore cleanup error
    }
    throw err;
  }
}

export async function saveApkBinary(
  versionId: number,
  storageFileName: string,
  buffer: Buffer,
): Promise<void> {
  ensureStorageDirectories();
  const fullPath = resolveSafeStoragePath(APK_STORAGE_DIR, storageFileName);
  writeFileAtomic(fullPath, buffer);

  await db.delete(apkFileChunks).where(eq(apkFileChunks.versionId, versionId));

  const totalChunks = Math.max(1, Math.ceil(buffer.length / DB_CHUNK_BYTES));
  for (let chunkIndex = 0; chunkIndex < totalChunks; chunkIndex++) {
    const start = chunkIndex * DB_CHUNK_BYTES;
    const end = Math.min(buffer.length, start + DB_CHUNK_BYTES);
    const slice = Buffer.from(buffer.subarray(start, end));
    await db.insert(apkFileChunks).values({
      versionId,
      chunkIndex,
      data: slice,
    });
  }
}

export async function ensureApkBinaryOnDisk(version: {
  id: number;
  storagePath: string;
  fileSizeBytes: number;
}): Promise<string | null> {
  if (!version.storagePath) return null;

  ensureStorageDirectories();
  const resolvedPath = resolveSafeStoragePath(APK_STORAGE_DIR, version.storagePath);

  if (fs.existsSync(resolvedPath)) {
    const stat = fs.statSync(resolvedPath);
    const expected = Number(version.fileSizeBytes || 0);
    if (expected <= 0 || stat.size === expected) {
      return resolvedPath;
    }
    // Stale or truncated local file; delete before restoring from Cloud SQL
    try {
      fs.unlinkSync(resolvedPath);
    } catch {
      // ignore
    }
  }

  const existingPromise = apkRestoreInFlight.get(version.id);
  if (existingPromise) {
    return existingPromise;
  }

  const restorePromise = (async (): Promise<string | null> => {
    const chunkRows = await db
      .select({ chunkIndex: apkFileChunks.chunkIndex })
      .from(apkFileChunks)
      .where(eq(apkFileChunks.versionId, version.id))
      .orderBy(asc(apkFileChunks.chunkIndex));

    if (chunkRows.length === 0) {
      return null;
    }

    const tmpPath = `${resolvedPath}.restore-${process.pid}-${Date.now()}.tmp`;
    const fd = fs.openSync(tmpPath, 'w');
    let totalWritten = 0;

    try {
      for (const { chunkIndex } of chunkRows) {
        const [chunk] = await db
          .select({ data: apkFileChunks.data })
          .from(apkFileChunks)
          .where(
            and(
              eq(apkFileChunks.versionId, version.id),
              eq(apkFileChunks.chunkIndex, chunkIndex),
            ),
          )
          .limit(1);

        if (!chunk || !Buffer.isBuffer(chunk.data)) {
          throw new Error(`Missing persistent chunk #${chunkIndex} for APK version ${version.id}`);
        }
        fs.writeSync(fd, chunk.data, 0, chunk.data.length, totalWritten);
        totalWritten += chunk.data.length;
      }
    } catch (err) {
      fs.closeSync(fd);
      try {
        if (fs.existsSync(tmpPath)) fs.unlinkSync(tmpPath);
      } catch {
        // ignore
      }
      throw err;
    }

    fs.closeSync(fd);

    const expected = Number(version.fileSizeBytes || 0);
    if (expected > 0 && totalWritten !== expected) {
      try {
        if (fs.existsSync(tmpPath)) fs.unlinkSync(tmpPath);
      } catch {
        // ignore
      }
      throw new Error(
        `Restored APK size mismatch (${totalWritten} bytes vs expected ${expected} bytes).`,
      );
    }

    fs.renameSync(tmpPath, resolvedPath);
    return resolvedPath;
  })();

  apkRestoreInFlight.set(version.id, restorePromise);
  try {
    return await restorePromise;
  } finally {
    apkRestoreInFlight.delete(version.id);
  }
}

export async function savePersistentMedia(
  buffer: Buffer,
  originalName: string,
): Promise<string> {
  ensureStorageDirectories();
  const ext = path.extname(originalName).toLowerCase();
  const mimeType = MEDIA_MIME_MAP[ext];
  if (!mimeType) {
    throw new Error('Only PNG, JPG, or WEBP images are supported.');
  }

  const filename = `${crypto.randomUUID()}${ext}`;
  const fullPath = resolveSafeStoragePath(MEDIA_STORAGE_DIR, filename);
  writeFileAtomic(fullPath, buffer);

  await db
    .insert(mediaFiles)
    .values({
      filename,
      mimeType,
      sizeBytes: buffer.length,
      data: Buffer.from(buffer),
    })
    .onConflictDoUpdate({
      target: mediaFiles.filename,
      set: {
        mimeType,
        sizeBytes: buffer.length,
        data: Buffer.from(buffer),
      },
    });

  return `/api/media/${filename}`;
}

export async function ensureMediaFileOnDisk(
  rawFilename: string,
): Promise<{ filePath: string; contentType: string } | null> {
  ensureStorageDirectories();
  const safePath = resolveSafeStoragePath(MEDIA_STORAGE_DIR, rawFilename);
  const ext = path.extname(safePath).toLowerCase();
  const defaultMime = MEDIA_MIME_MAP[ext];
  if (!defaultMime) {
    throw new Error('Unsupported media type.');
  }

  if (fs.existsSync(safePath)) {
    return { filePath: safePath, contentType: defaultMime };
  }

  const baseName = path.basename(safePath);
  const [row] = await db
    .select()
    .from(mediaFiles)
    .where(eq(mediaFiles.filename, baseName))
    .limit(1);

  if (!row || !Buffer.isBuffer(row.data)) {
    return null;
  }

  writeFileAtomic(safePath, row.data);
  return { filePath: safePath, contentType: row.mimeType || defaultMime };
}

export async function deletePersistentMediaByUrl(imageUrl: string | null | undefined): Promise<void> {
  if (!imageUrl || !imageUrl.startsWith('/api/media/')) return;
  try {
    const filename = path.basename(imageUrl.replace('/api/media/', ''));
    const full = resolveSafeStoragePath(MEDIA_STORAGE_DIR, filename);
    if (fs.existsSync(full)) {
      fs.unlinkSync(full);
    }
    await db.delete(mediaFiles).where(eq(mediaFiles.filename, filename));
  } catch {
    // ignore cleanup failures
  }
}
