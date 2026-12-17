import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import express, { Router } from 'express';
import { ensureStorageDirectories, STORAGE_ROOT } from '../lib/apk-utils.ts';
import { requireAuth, type AuthRequest } from '../middleware/auth.ts';

export const TMP_UPLOAD_DIR = path.resolve(STORAGE_ROOT, 'tmp_uploads');
const CHUNK_SIZE_BYTES = 4 * 1024 * 1024; // 4 MB safe under Cloud Run 32 MB limit
const MAX_UPLOAD_BYTES = 500 * 1024 * 1024; // 500 MB max APK

interface UploadMeta {
  uploadId: string;
  userId: number;
  fileName: string;
  fileSize: number;
  createdAt: number;
  completed: boolean;
}

function ensureTmpDir() {
  ensureStorageDirectories();
  fs.mkdirSync(TMP_UPLOAD_DIR, { recursive: true });
}

function cleanupOldUploads() {
  try {
    ensureTmpDir();
    const cutoff = Date.now() - 2 * 60 * 60 * 1000;
    for (const entry of fs.readdirSync(TMP_UPLOAD_DIR)) {
      const dir = path.join(TMP_UPLOAD_DIR, entry);
      const stat = fs.statSync(dir);
      if (stat.isDirectory() && stat.mtimeMs < cutoff) {
        fs.rmSync(dir, { recursive: true, force: true });
      }
    }
  } catch {
    // ignore cleanup failures
  }
}

function getSafeUploadDir(uploadId: string): string {
  const cleanId = uploadId.replace(/[^a-zA-Z0-9_-]/g, '');
  if (!cleanId || cleanId !== uploadId) {
    throw new Error('Invalid upload ID.');
  }
  const resolved = path.resolve(TMP_UPLOAD_DIR, cleanId);
  if (!resolved.startsWith(TMP_UPLOAD_DIR + path.sep)) {
    throw new Error('Invalid upload path.');
  }
  return resolved;
}

export function consumeUploadedApk(uploadId: string, expectedUserId: number): { buffer: Buffer; originalname: string } {
  const dir = getSafeUploadDir(uploadId);
  const metaPath = path.join(dir, 'meta.json');
  const assembledPath = path.join(dir, 'assembled.apk');

  if (!fs.existsSync(metaPath) || !fs.existsSync(assembledPath)) {
    throw new Error('Uploaded APK session expired or not found. Please re-upload the APK file.');
  }

  const meta = JSON.parse(fs.readFileSync(metaPath, 'utf8')) as UploadMeta;
  if (meta.userId !== expectedUserId) {
    throw new Error('Unauthorized access to uploaded APK.');
  }
  if (!meta.completed) {
    throw new Error('APK upload did not finish completing.');
  }

  const buffer = fs.readFileSync(assembledPath);
  fs.rmSync(dir, { recursive: true, force: true });
  return { buffer, originalname: meta.fileName };
}

export const uploadsRouter = Router();
uploadsRouter.use(requireAuth);

uploadsRouter.post('/init', (req: AuthRequest, res) => {
  try {
    cleanupOldUploads();
    const { fileName, fileSize } = req.body as { fileName?: string; fileSize?: number };
    const cleanName = path.basename(String(fileName || 'app.apk')).trim();
    const size = Number(fileSize || 0);

    if (!cleanName.toLowerCase().endsWith('.apk')) {
      res.status(400).json({ error: 'Uploaded file must have a .apk extension.' });
      return;
    }
    if (!Number.isFinite(size) || size <= 0) {
      res.status(400).json({ error: 'Invalid APK file size.' });
      return;
    }
    if (size > MAX_UPLOAD_BYTES) {
      res.status(413).json({ error: 'APK file exceeds the 500 MB limit.' });
      return;
    }

    const uploadId = crypto.randomUUID();
    const dir = getSafeUploadDir(uploadId);
    fs.mkdirSync(dir, { recursive: true });

    const meta: UploadMeta = {
      uploadId,
      userId: req.dbUser!.id,
      fileName: cleanName,
      fileSize: size,
      createdAt: Date.now(),
      completed: false,
    };
    fs.writeFileSync(path.join(dir, 'meta.json'), JSON.stringify(meta));

    res.status(201).json({
      uploadId,
      chunkSize: CHUNK_SIZE_BYTES,
    });
  } catch (error) {
    console.error('Upload init error:', error);
    res.status(500).json({ error: 'Could not initialize APK upload.' });
  }
});

uploadsRouter.post(
  '/:uploadId/chunk',
  express.raw({ type: 'application/octet-stream', limit: '6mb' }),
  (req: AuthRequest, res) => {
    try {
      const uploadId = String(req.params.uploadId || '');
      const index = Number(req.query.index);
      if (!Number.isInteger(index) || index < 0) {
        res.status(400).json({ error: 'Invalid chunk index.' });
        return;
      }

      const dir = getSafeUploadDir(uploadId);
      const metaPath = path.join(dir, 'meta.json');
      if (!fs.existsSync(metaPath)) {
        res.status(404).json({ error: 'Upload session not found.' });
        return;
      }
      const meta = JSON.parse(fs.readFileSync(metaPath, 'utf8')) as UploadMeta;
      if (meta.userId !== req.dbUser!.id) {
        res.status(403).json({ error: 'Forbidden.' });
        return;
      }

      const chunkBuf = req.body;
      if (!Buffer.isBuffer(chunkBuf) || chunkBuf.length === 0) {
        res.status(400).json({ error: 'Empty upload chunk received.' });
        return;
      }

      fs.writeFileSync(path.join(dir, `chunk_${index}`), chunkBuf);
      res.json({ ok: true, index, receivedBytes: chunkBuf.length });
    } catch (error) {
      console.error('Chunk upload error:', error);
      res.status(500).json({ error: 'Chunk upload failed on server.' });
    }
  },
);

uploadsRouter.post('/:uploadId/complete', (req: AuthRequest, res) => {
  try {
    const uploadId = String(req.params.uploadId || '');
    const totalChunks = Number((req.body as { totalChunks?: number })?.totalChunks || 0);
    if (!Number.isInteger(totalChunks) || totalChunks <= 0) {
      res.status(400).json({ error: 'Invalid totalChunks count.' });
      return;
    }

    const dir = getSafeUploadDir(uploadId);
    const metaPath = path.join(dir, 'meta.json');
    if (!fs.existsSync(metaPath)) {
      res.status(404).json({ error: 'Upload session not found.' });
      return;
    }
    const meta = JSON.parse(fs.readFileSync(metaPath, 'utf8')) as UploadMeta;
    if (meta.userId !== req.dbUser!.id) {
      res.status(403).json({ error: 'Forbidden.' });
      return;
    }

    const assembledPath = path.join(dir, 'assembled.apk');
    const writeFd = fs.openSync(assembledPath, 'w');
    let totalWritten = 0;
    try {
      for (let i = 0; i < totalChunks; i++) {
        const chunkPath = path.join(dir, `chunk_${i}`);
        if (!fs.existsSync(chunkPath)) {
          throw new Error(`Missing upload chunk #${i + 1}. Please retry upload.`);
        }
        const buf = fs.readFileSync(chunkPath);
        fs.writeSync(writeFd, buf, 0, buf.length, totalWritten);
        totalWritten += buf.length;
        fs.unlinkSync(chunkPath);
      }
    } finally {
      fs.closeSync(writeFd);
    }

    meta.completed = true;
    fs.writeFileSync(metaPath, JSON.stringify(meta));

    res.json({
      ok: true,
      uploadId,
      fileName: meta.fileName,
      fileSize: totalWritten,
    });
  } catch (error) {
    console.error('Upload complete error:', error);
    res.status(500).json({ error: error instanceof Error ? error.message : 'Failed to assemble uploaded APK.' });
  }
});
