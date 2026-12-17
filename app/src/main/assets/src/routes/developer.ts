import crypto from 'node:crypto';
import { Router } from 'express';
import multer from 'multer';
import { and, desc, eq } from 'drizzle-orm';
import { db } from '../db/index.ts';
import {
  appCategories,
  applications,
  appVersions,
  categories,
  developers,
  notifications,
  screenshots,
  users,
} from '../db/schema.ts';
import { ensureStorageDirectories, scanAndValidateApk } from '../lib/apk-utils.ts';
import { saveApkBinary, savePersistentMedia } from '../lib/persistent-storage.ts';
import { requireAuth, type AuthRequest } from '../middleware/auth.ts';
import { createRateLimiter, isSafeUrl, isValidPackageName, slugify } from '../middleware/security.ts';
import { consumeUploadedApk } from './uploads.ts';

export const developerRouter = Router();
developerRouter.use(requireAuth);

const upload = multer({
  storage: multer.memoryStorage(),
  limits: { fileSize: 250 * 1024 * 1024 },
});

const uploadLimiter = createRateLimiter({ windowMs: 60_000, max: 15 });

const DEFAULT_MIRRORS = [
  { name: 'SpiderStore Edge Global', region: 'Anycast CDN', code: 'edge', status: 'online' as const },
  { name: 'US-West Mirror (Oregon)', region: 'North America', code: 'us-west', status: 'online' as const },
  { name: 'EU-Central Mirror (Frankfurt)', region: 'Europe', code: 'eu-central', status: 'online' as const },
];

developerRouter.post('/register', upload.single('avatar'), async (req: AuthRequest, res) => {
  try {
    const user = req.dbUser!;
    const { studioName, website, supportEmail, bio, avatarUrl } = req.body as Record<string, string>;

    if (!studioName?.trim() || !supportEmail?.trim()) {
      res.status(400).json({ error: 'Studio name and support email are required.' });
      return;
    }
    if (website && !isSafeUrl(website)) {
      res.status(400).json({ error: 'Website URL must use HTTP or HTTPS.' });
      return;
    }
    if (avatarUrl && !isSafeUrl(avatarUrl)) {
      res.status(400).json({ error: 'Avatar URL must be a valid image path or URL.' });
      return;
    }

    const [existingDev] = await db
      .select()
      .from(developers)
      .where(eq(developers.userId, user.id))
      .limit(1);

    let resolvedAvatar = existingDev?.avatarUrl || '';
    if (req.file) {
      resolvedAvatar = await savePersistentMedia(req.file.buffer, req.file.originalname);
    } else if (typeof avatarUrl === 'string' && avatarUrl.trim()) {
      resolvedAvatar = avatarUrl.trim().slice(0, 300);
    }

    const [dev] = await db
      .insert(developers)
      .values({
        userId: user.id,
        studioName: studioName.trim().slice(0, 100),
        website: website?.trim().slice(0, 200) || '',
        supportEmail: supportEmail.trim().slice(0, 160),
        bio: bio?.trim().slice(0, 600) || '',
        avatarUrl: resolvedAvatar,
        verified: user.role === 'admin',
        status: user.role === 'admin' ? 'approved' : 'pending',
      })
      .onConflictDoUpdate({
        target: developers.userId,
        set: {
          studioName: studioName.trim().slice(0, 100),
          website: website?.trim().slice(0, 200) || '',
          supportEmail: supportEmail.trim().slice(0, 160),
          bio: bio?.trim().slice(0, 600) || '',
          avatarUrl: resolvedAvatar,
        },
      })
      .returning();

    if (user.role === 'user') {
      await db.update(users).set({ role: 'developer' }).where(eq(users.id, user.id));
    }

    res.status(201).json({ developer: dev });
  } catch (error) {
    console.error('Developer registration error:', error);
    res.status(500).json({ error: error instanceof Error ? error.message : 'Unable to save developer profile.' });
  }
});

developerRouter.get('/dashboard', async (req: AuthRequest, res) => {
  try {
    const user = req.dbUser!;
    const [dev] = await db
      .select()
      .from(developers)
      .where(eq(developers.userId, user.id))
      .limit(1);

    if (!dev) {
      res.json({ developer: null, apps: [], totalDownloads: 0 });
      return;
    }

    const apps = await db
      .select()
      .from(applications)
      .where(eq(applications.developerId, dev.id))
      .orderBy(desc(applications.updatedAt));

    const enriched = await Promise.all(
      apps.map(async (app) => {
        const versions = await db
          .select()
          .from(appVersions)
          .where(eq(appVersions.appId, app.id))
          .orderBy(desc(appVersions.versionCode));
        return { ...app, versions };
      }),
    );

    const totalDownloads = apps.reduce((sum, a) => sum + a.downloadCount, 0);
    res.json({ developer: dev, apps: enriched, totalDownloads });
  } catch (error) {
    console.error('Developer dashboard error:', error);
    res.status(500).json({ error: 'Unable to load developer dashboard.' });
  }
});

developerRouter.post(
  '/apps',
  uploadLimiter,
  upload.fields([
    { name: 'apk', maxCount: 1 },
    { name: 'icon', maxCount: 1 },
    { name: 'screenshots', maxCount: 5 },
  ]),
  async (req: AuthRequest, res) => {
    try {
      const user = req.dbUser!;
      const [dev] = await db
        .select()
        .from(developers)
        .where(eq(developers.userId, user.id))
        .limit(1);

      if (!dev) {
        res.status(403).json({ error: 'Register a developer profile first before submitting an app.' });
        return;
      }

      const files = req.files as Record<string, Express.Multer.File[]> | undefined;
      const apkFile = files?.apk?.[0];
      const iconFile = files?.icon?.[0];
      const shotFiles = files?.screenshots || [];

      const {
        name,
        packageName,
        shortDescription,
        description,
        primaryCategory,
        versionName,
        versionCode,
        minAndroid,
        whatsNew,
        permissions,
        uploadedApkId,
      } = req.body as Record<string, string>;

      if (!name?.trim() || !shortDescription?.trim() || !description?.trim()) {
        res.status(400).json({ error: 'App name, summary, and description are required.' });
        return;
      }
      const trimmedPkg = packageName?.trim() || '';
      if (trimmedPkg && !isValidPackageName(trimmedPkg)) {
        res.status(400).json({ error: 'Package name must follow reverse-DNS format (e.g. com.studio.app).' });
        return;
      }

      let resolvedApk: { buffer: Buffer; originalname: string } | null = null;
      if (uploadedApkId?.trim()) {
        resolvedApk = consumeUploadedApk(uploadedApkId.trim(), user.id);
      } else if (apkFile) {
        resolvedApk = { buffer: apkFile.buffer, originalname: apkFile.originalname };
      }

      if (!resolvedApk) {
        res.status(400).json({ error: 'A valid .apk binary file is required for submission.' });
        return;
      }
      if (!resolvedApk.originalname.toLowerCase().endsWith('.apk')) {
        res.status(400).json({ error: 'Uploaded binary must have a .apk extension.' });
        return;
      }

      const scan = await scanAndValidateApk(resolvedApk.buffer, resolvedApk.originalname);
      if (!scan.valid) {
        res.status(400).json({ error: scan.scanReport, scan });
        return;
      }

      ensureStorageDirectories();
      const baseSlug = slugify(name);
      const uniqueSlug = `${baseSlug}-${crypto.randomBytes(2).toString('hex')}`;
      const resolvedPackageName =
        trimmedPkg ||
        `com.spiderstore.${(baseSlug.replace(/[^a-z0-9]/g, '') || 'app').slice(0, 24)}.${crypto.randomBytes(2).toString('hex')}`;
      const vName = (versionName || '1.0.0').trim();
      const vCode = Math.max(1, Number(versionCode || 1));

      const apkStorageName = `${uniqueSlug}-v${vName.replace(/[^a-zA-Z0-9._-]/g, '_')}-${Date.now()}.apk`;

      const iconUrl = iconFile
        ? await savePersistentMedia(iconFile.buffer, iconFile.originalname)
        : '/icons/monolith-notes.svg';

      const parsedPerms = permissions
        ? permissions
            .split(',')
            .map((p) => p.trim())
            .filter(Boolean)
        : ['INTERNET'];

      const catName = (primaryCategory || 'Utilities').trim();
      const [insertedApp] = await db
        .insert(applications)
        .values({
          slug: uniqueSlug,
          name: name.trim().slice(0, 80),
          packageName: resolvedPackageName,
          developerId: dev.id,
          developerName: dev.studioName,
          shortDescription: shortDescription.trim().slice(0, 180),
          description: description.trim().slice(0, 5000),
          whatsNew: (whatsNew || 'Initial release').trim().slice(0, 1000),
          iconUrl,
          primaryCategory: catName,
          status: 'pending', // Always requires Admin approval
          isGame: ['Games', 'Action', 'Adventure', 'Racing'].includes(catName),
          permissions: parsedPerms,
          latestVersion: vName,
          minAndroid: (minAndroid || 'Android 9.0+').trim(),
        })
        .returning();

      const [matchedCat] = await db
        .select()
        .from(categories)
        .where(eq(categories.name, catName))
        .limit(1);
      if (matchedCat) {
        await db.insert(appCategories).values({ appId: insertedApp.id, categoryId: matchedCat.id });
      }

      const [insertedVer] = await db
        .insert(appVersions)
        .values({
          appId: insertedApp.id,
          versionName: vName,
          versionCode: vCode,
          fileSizeBytes: scan.fileSizeBytes,
          fileSizeLabel: scan.fileSizeLabel,
          minAndroid: (minAndroid || 'Android 9.0+').trim(),
          sha256Checksum: scan.sha256,
          storagePath: apkStorageName,
          fileAvailable: true,
          mirrors: DEFAULT_MIRRORS,
          scanStatus: scan.scanStatus,
          scanReport: scan.scanReport,
          releaseNotes: (whatsNew || 'Initial release').trim(),
          isLatest: true,
        })
        .returning();

      try {
        await saveApkBinary(insertedVer.id, apkStorageName, resolvedApk.buffer);
      } catch (persistErr) {
        await db.delete(applications).where(eq(applications.id, insertedApp.id));
        throw persistErr;
      }

      for (let i = 0; i < shotFiles.length; i++) {
        const shotUrl = await savePersistentMedia(shotFiles[i].buffer, shotFiles[i].originalname);
        await db.insert(screenshots).values({
          appId: insertedApp.id,
          imageUrl: shotUrl,
          caption: `${insertedApp.name} Screenshot ${i + 1}`,
          sortOrder: i,
        });
      }

      await db.insert(notifications).values({
        userId: user.id,
        type: 'new_app',
        title: `Submission Received: ${insertedApp.name}`,
        message: 'Your APK passed initial security checks and is awaiting administrator review before public release.',
        appId: insertedApp.id,
      });

      res.status(201).json({ application: insertedApp, version: insertedVer, scan });
    } catch (error: unknown) {
      console.error('Developer app submit error:', error);
      const msg = error instanceof Error ? error.message : 'Failed to submit application.';
      res.status(400).json({ error: msg });
    }
  },
);

developerRouter.post(
  '/apps/:id/versions',
  uploadLimiter,
  upload.single('apk'),
  async (req: AuthRequest, res) => {
    try {
      const user = req.dbUser!;
      const appId = Number(req.params.id);
      const [dev] = await db
        .select()
        .from(developers)
        .where(eq(developers.userId, user.id))
        .limit(1);

      if (!dev) {
        res.status(403).json({ error: 'Developer profile required.' });
        return;
      }

      const [app] = await db
        .select()
        .from(applications)
        .where(and(eq(applications.id, appId), eq(applications.developerId, dev.id)))
        .limit(1);

      if (!app) {
        res.status(404).json({ error: 'Application not found in your developer account.' });
        return;
      }

      const uploadedApkId = typeof req.body?.uploadedApkId === 'string' ? req.body.uploadedApkId.trim() : '';
      let resolvedApk: { buffer: Buffer; originalname: string } | null = null;
      if (uploadedApkId) {
        resolvedApk = consumeUploadedApk(uploadedApkId, user.id);
      } else if (req.file) {
        resolvedApk = { buffer: req.file.buffer, originalname: req.file.originalname };
      }

      if (!resolvedApk || !resolvedApk.originalname.toLowerCase().endsWith('.apk')) {
        res.status(400).json({ error: 'A valid .apk file is required.' });
        return;
      }

      const scan = await scanAndValidateApk(resolvedApk.buffer, resolvedApk.originalname);
      if (!scan.valid) {
        res.status(400).json({ error: scan.scanReport, scan });
        return;
      }

      const versionName = String(req.body?.versionName || '').trim();
      const versionCode = Number(req.body?.versionCode || 0);
      const releaseNotes = String(req.body?.releaseNotes || '').trim();
      const minAndroid = String(req.body?.minAndroid || app.minAndroid).trim();

      if (!versionName || !Number.isInteger(versionCode) || versionCode <= 0) {
        res.status(400).json({ error: 'Valid version name and integer version code are required.' });
        return;
      }

      ensureStorageDirectories();
      const apkStorageName = `${app.slug}-v${versionName.replace(/[^a-zA-Z0-9._-]/g, '_')}-${Date.now()}.apk`;

      const [prevLatest] = await db
        .select({ id: appVersions.id })
        .from(appVersions)
        .where(eq(appVersions.appId, app.id))
        .orderBy(desc(appVersions.versionCode))
        .limit(1);

      await db.update(appVersions).set({ isLatest: false }).where(eq(appVersions.appId, app.id));

      const [createdVer] = await db
        .insert(appVersions)
        .values({
          appId: app.id,
          versionName,
          versionCode,
          fileSizeBytes: scan.fileSizeBytes,
          fileSizeLabel: scan.fileSizeLabel,
          minAndroid,
          sha256Checksum: scan.sha256,
          storagePath: apkStorageName,
          fileAvailable: true,
          mirrors: DEFAULT_MIRRORS,
          scanStatus: scan.scanStatus,
          scanReport: scan.scanReport,
          releaseNotes,
          isLatest: true,
        })
        .returning();

      try {
        await saveApkBinary(createdVer.id, apkStorageName, resolvedApk.buffer);
      } catch (persistErr) {
        await db.delete(appVersions).where(eq(appVersions.id, createdVer.id));
        if (prevLatest) {
          await db.update(appVersions).set({ isLatest: true }).where(eq(appVersions.id, prevLatest.id));
        }
        throw persistErr;
      }

      await db
        .update(applications)
        .set({
          latestVersion: versionName,
          minAndroid,
          whatsNew: releaseNotes || app.whatsNew,
          updatedAt: new Date(),
        })
        .where(eq(applications.id, app.id));

      res.status(201).json({ version: createdVer, scan });
    } catch (error) {
      console.error('Developer version upload error:', error);
      res.status(500).json({ error: 'Failed to upload APK version.' });
    }
  },
);
