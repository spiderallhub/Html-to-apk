import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import { Router } from 'express';
import multer from 'multer';
import { count, desc, eq, gte, ilike, sql } from 'drizzle-orm';
import { db } from '../db/index.ts';
import {
  adminLogs,
  appCategories,
  applications,
  appVersions,
  categories,
  developers,
  downloads,
  featuredApps,
  notifications,
  profiles,
  reviews,
  screenshots,
  searchHistory,
  storeSettings,
  users,
  wishlists,
} from '../db/schema.ts';
import {
  APK_STORAGE_DIR,
  ensureStorageDirectories,
  resolveSafeStoragePath,
  scanAndValidateApk,
} from '../lib/apk-utils.ts';
import {
  deletePersistentMediaByUrl,
  saveApkBinary,
  savePersistentMedia,
} from '../lib/persistent-storage.ts';
import { requireAdmin, type AuthRequest } from '../middleware/auth.ts';
import { isSafeUrl, isValidPackageName, slugify } from '../middleware/security.ts';
import { consumeUploadedApk } from './uploads.ts';

export const adminRouter = Router();
adminRouter.use(requireAdmin);

const upload = multer({
  storage: multer.memoryStorage(),
  limits: { fileSize: 250 * 1024 * 1024 },
});

const DEFAULT_MIRRORS = [
  { name: 'SpiderStore Edge Global', region: 'Anycast CDN', code: 'edge', status: 'online' as const },
  { name: 'US-West Mirror (Oregon)', region: 'North America', code: 'us-west', status: 'online' as const },
  { name: 'EU-Central Mirror (Frankfurt)', region: 'Europe', code: 'eu-central', status: 'online' as const },
  { name: 'AP-Southeast Mirror (Singapore)', region: 'Asia-Pacific', code: 'ap-se', status: 'online' as const },
];

async function logAdminAction(adminUserId: number, action: string, targetType: string, targetId: string, details: string) {
  await db.insert(adminLogs).values({
    adminUserId,
    action,
    targetType,
    targetId,
    details,
  });
}

adminRouter.get('/overview', async (_req, res) => {
  try {
    const [appCnt] = await db.select({ total: count() }).from(applications);
    const [verCnt] = await db.select({ total: count() }).from(appVersions);
    const [userCnt] = await db.select({ total: count() }).from(users);
    const [catCnt] = await db.select({ total: count() }).from(categories);
    const [totalCatalogDownloads] = await db
      .select({ total: sql<number>`coalesce(sum(${applications.downloadCount}), 0)::bigint` })
      .from(applications);

    const now = Date.now();
    const dayAgo = new Date(now - 86400 * 1000);
    const weekAgo = new Date(now - 7 * 86400 * 1000);
    const monthAgo = new Date(now - 30 * 86400 * 1000);

    const [dailyCnt] = await db
      .select({ total: count() })
      .from(downloads)
      .where(gte(downloads.createdAt, dayAgo));
    const [weeklyCnt] = await db
      .select({ total: count() })
      .from(downloads)
      .where(gte(downloads.createdAt, weekAgo));
    const [monthlyCnt] = await db
      .select({ total: count() })
      .from(downloads)
      .where(gte(downloads.createdAt, monthAgo));

    const topApps = await db
      .select({
        id: applications.id,
        name: applications.name,
        slug: applications.slug,
        primaryCategory: applications.primaryCategory,
        downloadCount: applications.downloadCount,
        ratingAvg: applications.ratingAvg,
        status: applications.status,
      })
      .from(applications)
      .orderBy(desc(applications.downloadCount))
      .limit(8);

    const topSearches = await db
      .select({
        query: searchHistory.query,
        searches: sql<number>`count(*)::int`,
      })
      .from(searchHistory)
      .groupBy(searchHistory.query)
      .orderBy(desc(sql`count(*)`))
      .limit(8);

    const recentLogs = await db
      .select()
      .from(adminLogs)
      .orderBy(desc(adminLogs.createdAt))
      .limit(20);

    const recentDownloads = await db
      .select({
        id: downloads.id,
        mirrorName: downloads.mirrorName,
        createdAt: downloads.createdAt,
        appName: applications.name,
        versionName: appVersions.versionName,
      })
      .from(downloads)
      .innerJoin(applications, eq(downloads.appId, applications.id))
      .innerJoin(appVersions, eq(downloads.versionId, appVersions.id))
      .orderBy(desc(downloads.createdAt))
      .limit(12);

    res.json({
      metrics: {
        totalApps: appCnt?.total ?? 0,
        totalVersions: verCnt?.total ?? 0,
        totalDownloads: Number(totalCatalogDownloads?.total ?? 0),
        totalUsers: userCnt?.total ?? 0,
        totalCategories: catCnt?.total ?? 0,
        dailyDownloads: dailyCnt?.total ?? 0,
        weeklyDownloads: weeklyCnt?.total ?? 0,
        monthlyDownloads: monthlyCnt?.total ?? 0,
      },
      topApps,
      topSearches,
      recentLogs,
      recentDownloads,
    });
  } catch (error) {
    console.error('Admin overview error:', error);
    res.status(500).json({ error: 'Unable to load admin metrics.' });
  }
});

adminRouter.get('/apps', async (_req, res) => {
  try {
    const allApps = await db.select().from(applications).orderBy(desc(applications.updatedAt));
    const enriched = await Promise.all(
      allApps.map(async (app) => {
        const [versions, appShots] = await Promise.all([
          db
            .select()
            .from(appVersions)
            .where(eq(appVersions.appId, app.id))
            .orderBy(desc(appVersions.versionCode)),
          db
            .select()
            .from(screenshots)
            .where(eq(screenshots.appId, app.id))
            .orderBy(screenshots.sortOrder),
        ]);
        return { ...app, versions, screenshots: appShots };
      }),
    );
    res.json({ apps: enriched });
  } catch (error) {
    console.error('Admin apps list error:', error);
    res.status(500).json({ error: 'Unable to load applications.' });
  }
});

adminRouter.post(
  '/apps',
  upload.fields([
    { name: 'apk', maxCount: 1 },
    { name: 'icon', maxCount: 1 },
    { name: 'screenshots', maxCount: 5 },
  ]),
  async (req: AuthRequest, res) => {
    try {
      const files = req.files as Record<string, Express.Multer.File[]> | undefined;
      const apkFile = files?.apk?.[0];
      const iconFile = files?.icon?.[0];
      const shotFiles = files?.screenshots || [];

      const {
        name,
        packageName,
        developerName,
        shortDescription,
        description,
        whatsNew,
        primaryCategory,
        versionName,
        versionCode,
        minAndroid,
        permissions,
        status,
        isFeatured,
        isTrending,
        isEditorsChoice,
        isRecommended,
        iconUrlInput,
        uploadedApkId,
      } = req.body as Record<string, string>;

      if (!name?.trim() || !shortDescription?.trim() || !description?.trim()) {
        res.status(400).json({ error: 'Name, summary, and description are required.' });
        return;
      }
      const trimmedPkg = packageName?.trim() || '';
      if (trimmedPkg && !isValidPackageName(trimmedPkg)) {
        res.status(400).json({ error: 'Invalid Android package identifier format.' });
        return;
      }
      if (iconUrlInput && !isSafeUrl(iconUrlInput)) {
        res.status(400).json({ error: 'Invalid icon URL.' });
        return;
      }

      let resolvedApk: { buffer: Buffer; originalname: string } | null = null;
      if (uploadedApkId?.trim()) {
        resolvedApk = consumeUploadedApk(uploadedApkId.trim(), req.dbUser!.id);
      } else if (apkFile) {
        resolvedApk = { buffer: apkFile.buffer, originalname: apkFile.originalname };
      }

      let scanResult: Awaited<ReturnType<typeof scanAndValidateApk>> | null = null;
      let apkStorageName = '';
      if (resolvedApk) {
        if (!resolvedApk.originalname.toLowerCase().endsWith('.apk')) {
          res.status(400).json({ error: 'Binary file must have .apk extension.' });
          return;
        }
        scanResult = await scanAndValidateApk(resolvedApk.buffer, resolvedApk.originalname);
        if (!scanResult.valid) {
          res.status(400).json({ error: scanResult.scanReport, scan: scanResult });
          return;
        }
      }

      ensureStorageDirectories();
      const baseSlug = slugify(name);
      const uniqueSlug = `${baseSlug}-${crypto.randomBytes(2).toString('hex')}`;
      const resolvedPackageName =
        trimmedPkg ||
        `com.spiderstore.${(baseSlug.replace(/[^a-z0-9]/g, '') || 'app').slice(0, 24)}.${crypto.randomBytes(2).toString('hex')}`;
      const vName = (versionName || '1.0.0').trim();
      const vCode = Math.max(1, Number(versionCode || 1));

      if (resolvedApk && scanResult) {
        apkStorageName = `${uniqueSlug}-v${vName.replace(/[^a-zA-Z0-9._-]/g, '_')}-${Date.now()}.apk`;
      }

      const resolvedIcon = iconFile
        ? await savePersistentMedia(iconFile.buffer, iconFile.originalname)
        : iconUrlInput?.trim() || '/icons/monolith-notes.svg';

      const catName = (primaryCategory || 'Utilities').trim();
      const parsedPerms = permissions
        ? permissions
            .split(',')
            .map((p) => p.trim())
            .filter(Boolean)
        : ['INTERNET'];

      const targetStatus =
        status === 'unpublished' || status === 'pending' ? status : 'published';
      const resolvedDevName = (developerName || 'SpiderStore Certified').trim();
      const [matchedDev] = await db
        .select()
        .from(developers)
        .where(ilike(developers.studioName, resolvedDevName))
        .limit(1);

      const [created] = await db
        .insert(applications)
        .values({
          slug: uniqueSlug,
          name: name.trim(),
          packageName: resolvedPackageName,
          developerId: matchedDev?.id ?? null,
          developerName: resolvedDevName,
          shortDescription: shortDescription.trim(),
          description: description.trim(),
          whatsNew: (whatsNew || 'Initial release').trim(),
          iconUrl: resolvedIcon,
          primaryCategory: catName,
          status: targetStatus,
          isFeatured: isFeatured === 'true',
          isTrending: isTrending === 'true',
          isEditorsChoice: isEditorsChoice === 'true',
          isRecommended: isRecommended === 'true',
          isGame: ['Games', 'Action', 'Adventure', 'Racing'].includes(catName),
          permissions: parsedPerms,
          latestVersion: vName,
          minAndroid: (minAndroid || 'Android 9.0+').trim(),
        })
        .returning();

      const [catRow] = await db
        .select()
        .from(categories)
        .where(eq(categories.name, catName))
        .limit(1);
      if (catRow) {
        await db.insert(appCategories).values({ appId: created.id, categoryId: catRow.id });
      }

      let createdVer = null;
      if (resolvedApk && scanResult) {
        const [v] = await db
          .insert(appVersions)
          .values({
            appId: created.id,
            versionName: vName,
            versionCode: vCode,
            fileSizeBytes: scanResult.fileSizeBytes,
            fileSizeLabel: scanResult.fileSizeLabel,
            minAndroid: (minAndroid || 'Android 9.0+').trim(),
            sha256Checksum: scanResult.sha256,
            storagePath: apkStorageName,
            fileAvailable: true,
            mirrors: DEFAULT_MIRRORS,
            scanStatus: scanResult.scanStatus,
            scanReport: scanResult.scanReport,
            releaseNotes: (whatsNew || 'Initial release').trim(),
            isLatest: true,
          })
          .returning();
        try {
          await saveApkBinary(v.id, apkStorageName, resolvedApk.buffer);
        } catch (persistErr) {
          await db.delete(applications).where(eq(applications.id, created.id));
          throw persistErr;
        }
        createdVer = v;
      }

      for (let i = 0; i < shotFiles.length; i++) {
        const shotUrl = await savePersistentMedia(shotFiles[i].buffer, shotFiles[i].originalname);
        await db.insert(screenshots).values({
          appId: created.id,
          imageUrl: shotUrl,
          caption: `${created.name} Preview ${i + 1}`,
          sortOrder: i,
        });
      }

      if (targetStatus === 'published') {
        await db.insert(notifications).values({
          userId: null,
          type: 'new_app',
          title: `New App Published: ${created.name}`,
          message: `${created.name} v${vName} is now available on SpiderStore.`,
          appId: created.id,
        });
      }

      await logAdminAction(req.dbUser!.id, 'CREATE_APP', 'application', String(created.id), `Created ${created.name} (${targetStatus})`);
      res.status(201).json({ application: created, version: createdVer });
    } catch (error: unknown) {
      console.error('Admin create app error:', error);
      res.status(400).json({ error: error instanceof Error ? error.message : 'Unable to create application.' });
    }
  },
);

adminRouter.patch(
  '/apps/:id',
  upload.fields([
    { name: 'icon', maxCount: 1 },
    { name: 'screenshots', maxCount: 8 },
  ]),
  async (req: AuthRequest, res) => {
    try {
      const appId = Number(req.params.id);
      const body = (req.body || {}) as Record<string, unknown>;
      const files = req.files as Record<string, Express.Multer.File[]> | undefined;
      const iconFile = files?.icon?.[0];
      const shotFiles = files?.screenshots || [];

      const [existing] = await db
        .select()
        .from(applications)
        .where(eq(applications.id, appId))
        .limit(1);
      if (!existing) {
        res.status(404).json({ error: 'Application not found.' });
        return;
      }

      const toBool = (val: unknown): boolean | undefined => {
        if (typeof val === 'boolean') return val;
        if (val === 'true') return true;
        if (val === 'false') return false;
        return undefined;
      };

      const patch: Partial<typeof applications.$inferInsert> = { updatedAt: new Date() };
      if (typeof body.name === 'string' && body.name.trim()) patch.name = body.name.trim();
      if (typeof body.developerName === 'string' && body.developerName.trim()) {
        const nextDevName = body.developerName.trim();
        patch.developerName = nextDevName;
        const [matchedDev] = await db
          .select()
          .from(developers)
          .where(ilike(developers.studioName, nextDevName))
          .limit(1);
        if (matchedDev) {
          patch.developerId = matchedDev.id;
        }
      }
      if (typeof body.shortDescription === 'string') patch.shortDescription = body.shortDescription.trim();
      if (typeof body.description === 'string') patch.description = body.description.trim();
      if (typeof body.whatsNew === 'string') patch.whatsNew = body.whatsNew.trim();
      if (typeof body.minAndroid === 'string' && body.minAndroid.trim()) patch.minAndroid = body.minAndroid.trim();
      if (typeof body.latestVersion === 'string' && body.latestVersion.trim()) {
        patch.latestVersion = body.latestVersion.trim();
      }
      if (typeof body.permissions === 'string') {
        patch.permissions = body.permissions
          .split(',')
          .map((p) => p.trim())
          .filter(Boolean);
      } else if (Array.isArray(body.permissions)) {
        patch.permissions = body.permissions.map((p) => String(p).trim()).filter(Boolean);
      }
      if (iconFile) {
        patch.iconUrl = await savePersistentMedia(iconFile.buffer, iconFile.originalname);
      } else if (typeof body.iconUrl === 'string' && body.iconUrl.trim() && isSafeUrl(body.iconUrl)) {
        patch.iconUrl = body.iconUrl.trim();
      }
      if (typeof body.primaryCategory === 'string' && body.primaryCategory.trim()) {
        patch.primaryCategory = body.primaryCategory.trim();
        patch.isGame = ['Games', 'Action', 'Adventure', 'Racing'].includes(patch.primaryCategory);
      }
      if (typeof body.status === 'string' && ['published', 'pending', 'unpublished', 'rejected'].includes(body.status)) {
        patch.status = body.status;
      }

      const bFeat = toBool(body.isFeatured);
      if (bFeat !== undefined) patch.isFeatured = bFeat;
      const bTrend = toBool(body.isTrending);
      if (bTrend !== undefined) patch.isTrending = bTrend;
      const bEd = toBool(body.isEditorsChoice);
      if (bEd !== undefined) patch.isEditorsChoice = bEd;
      const bRec = toBool(body.isRecommended);
      if (bRec !== undefined) patch.isRecommended = bRec;

      const [updated] = await db
        .update(applications)
        .set(patch)
        .where(eq(applications.id, appId))
        .returning();

      if (patch.primaryCategory && patch.primaryCategory !== existing.primaryCategory) {
        const [catRow] = await db
          .select()
          .from(categories)
          .where(ilike(categories.name, patch.primaryCategory))
          .limit(1);
        await db.delete(appCategories).where(eq(appCategories.appId, appId));
        if (catRow) {
          await db.insert(appCategories).values({ appId, categoryId: catRow.id });
        }
      }

      if (shotFiles.length > 0) {
        const existingShots = await db
          .select()
          .from(screenshots)
          .where(eq(screenshots.appId, appId));
        let sortBase = existingShots.length;
        for (const f of shotFiles) {
          const url = await savePersistentMedia(f.buffer, f.originalname);
          await db.insert(screenshots).values({
            appId,
            imageUrl: url,
            caption: `${updated.name} Preview ${sortBase + 1}`,
            sortOrder: sortBase++,
          });
        }
      }

      if (existing.status !== 'published' && updated.status === 'published') {
        await db.insert(notifications).values({
          userId: null,
          type: 'new_app',
          title: `Approved & Published: ${updated.name}`,
          message: `${updated.name} is now verified and live on SpiderStore.`,
          appId: updated.id,
        });
      }

      await logAdminAction(
        req.dbUser!.id,
        'UPDATE_APP',
        'application',
        String(appId),
        `Updated ${updated.name} (status: ${updated.status})`,
      );

      res.json({ application: updated });
    } catch (error) {
      console.error('Admin update app error:', error);
      res.status(500).json({ error: error instanceof Error ? error.message : 'Unable to update application.' });
    }
  },
);

adminRouter.delete('/screenshots/:id', async (req: AuthRequest, res) => {
  try {
    const shotId = Number(req.params.id);
    const [shot] = await db
      .delete(screenshots)
      .where(eq(screenshots.id, shotId))
      .returning();

    if (!shot) {
      res.status(404).json({ error: 'Screenshot not found.' });
      return;
    }

    await deletePersistentMediaByUrl(shot.imageUrl);

    await logAdminAction(req.dbUser!.id, 'DELETE_SCREENSHOT', 'screenshot', String(shotId), `Removed screenshot from app ${shot.appId}`);
    res.json({ ok: true });
  } catch (error) {
    console.error('Admin delete screenshot error:', error);
    res.status(500).json({ error: 'Unable to delete screenshot.' });
  }
});

adminRouter.delete('/apps/:id', async (req: AuthRequest, res) => {
  try {
    const appId = Number(req.params.id);
    const [appRow] = await db
      .select()
      .from(applications)
      .where(eq(applications.id, appId))
      .limit(1);
    const appShots = await db
      .select()
      .from(screenshots)
      .where(eq(screenshots.appId, appId));
    const versions = await db
      .select()
      .from(appVersions)
      .where(eq(appVersions.appId, appId));

    for (const v of versions) {
      if (v.storagePath) {
        try {
          const p = resolveSafeStoragePath(APK_STORAGE_DIR, v.storagePath);
          if (fs.existsSync(p)) fs.unlinkSync(p);
        } catch {
          // ignore cleanup error
        }
      }
    }

    if (appRow) {
      await deletePersistentMediaByUrl(appRow.iconUrl);
      await deletePersistentMediaByUrl(appRow.bannerUrl);
    }
    for (const s of appShots) {
      await deletePersistentMediaByUrl(s.imageUrl);
    }

    const [deleted] = await db
      .delete(applications)
      .where(eq(applications.id, appId))
      .returning();

    if (!deleted) {
      res.status(404).json({ error: 'Application not found.' });
      return;
    }

    await logAdminAction(req.dbUser!.id, 'DELETE_APP', 'application', String(appId), `Deleted ${deleted.name}`);
    res.json({ ok: true });
  } catch (error) {
    console.error('Admin delete app error:', error);
    res.status(500).json({ error: 'Unable to delete application.' });
  }
});

adminRouter.post('/apps/:id/versions', upload.single('apk'), async (req: AuthRequest, res) => {
  try {
    const appId = Number(req.params.id);
    const [app] = await db
      .select()
      .from(applications)
      .where(eq(applications.id, appId))
      .limit(1);

    if (!app) {
      res.status(404).json({ error: 'Application not found.' });
      return;
    }

    const uploadedApkId = typeof req.body?.uploadedApkId === 'string' ? req.body.uploadedApkId.trim() : '';
    let resolvedApk: { buffer: Buffer; originalname: string } | null = null;
    if (uploadedApkId) {
      resolvedApk = consumeUploadedApk(uploadedApkId, req.dbUser!.id);
    } else if (req.file) {
      resolvedApk = { buffer: req.file.buffer, originalname: req.file.originalname };
    }

    if (!resolvedApk || !resolvedApk.originalname.toLowerCase().endsWith('.apk')) {
      res.status(400).json({ error: 'Please select a valid .apk file.' });
      return;
    }

    const scan = await scanAndValidateApk(resolvedApk.buffer, resolvedApk.originalname);
    if (!scan.valid) {
      res.status(400).json({ error: scan.scanReport, scan });
      return;
    }

    const versionName = String(req.body?.versionName || '').trim();
    const versionCode = Number(req.body?.versionCode || 0);
    const minAndroid = String(req.body?.minAndroid || app.minAndroid).trim();
    const releaseNotes = String(req.body?.releaseNotes || '').trim();

    if (!versionName || !Number.isInteger(versionCode) || versionCode <= 0) {
      res.status(400).json({ error: 'Valid versionName and integer versionCode are required.' });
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

    // Notify users who saved this app
    const watchers = await db
      .select({ userId: wishlists.userId })
      .from(wishlists)
      .where(eq(wishlists.appId, app.id));

    const uniqueWatchers = Array.from(new Set(watchers.map((w) => w.userId)));
    for (const watcherId of uniqueWatchers) {
      await db.insert(notifications).values({
        userId: watcherId,
        type: 'saved_alert',
        title: `Update Ready: ${app.name} v${versionName}`,
        message: releaseNotes || `A verified new APK build (${scan.fileSizeLabel}) is ready to download.`,
        appId: app.id,
      });
    }

    await logAdminAction(
      req.dbUser!.id,
      'UPLOAD_APK_VERSION',
      'app_version',
      String(createdVer.id),
      `Uploaded ${app.name} v${versionName} (SHA-256: ${scan.sha256.slice(0, 12)}...)`,
    );

    res.status(201).json({ version: createdVer, scan });
  } catch (error) {
    console.error('Admin version upload error:', error);
    res.status(500).json({ error: 'Unable to upload APK version.' });
  }
});

adminRouter.delete('/versions/:id', async (req: AuthRequest, res) => {
  try {
    const versionId = Number(req.params.id);
    const [ver] = await db
      .select()
      .from(appVersions)
      .where(eq(appVersions.id, versionId))
      .limit(1);

    if (!ver) {
      res.status(404).json({ error: 'APK version not found.' });
      return;
    }

    if (ver.storagePath) {
      try {
        const full = resolveSafeStoragePath(APK_STORAGE_DIR, ver.storagePath);
        if (fs.existsSync(full)) fs.unlinkSync(full);
      } catch {
        // ignore missing file
      }
    }

    await db.delete(appVersions).where(eq(appVersions.id, versionId));

    if (ver.isLatest) {
      const [nextLatest] = await db
        .select()
        .from(appVersions)
        .where(eq(appVersions.appId, ver.appId))
        .orderBy(desc(appVersions.versionCode))
        .limit(1);
      if (nextLatest) {
        await db.update(appVersions).set({ isLatest: true }).where(eq(appVersions.id, nextLatest.id));
        await db
          .update(applications)
          .set({ latestVersion: nextLatest.versionName, updatedAt: new Date() })
          .where(eq(applications.id, ver.appId));
      }
    }

    await logAdminAction(req.dbUser!.id, 'DELETE_APK_VERSION', 'app_version', String(versionId), `Removed v${ver.versionName}`);
    res.json({ ok: true });
  } catch (error) {
    console.error('Admin delete version error:', error);
    res.status(500).json({ error: 'Unable to delete APK version.' });
  }
});

adminRouter.get('/users', async (_req, res) => {
  try {
    const rows = await db
      .select({
        id: users.id,
        uid: users.uid,
        email: users.email,
        role: users.role,
        isBlocked: users.isBlocked,
        emailVerified: users.emailVerified,
        createdAt: users.createdAt,
        displayName: profiles.displayName,
        developerId: developers.id,
        studioName: developers.studioName,
        developerBio: developers.bio,
        developerWebsite: developers.website,
        developerSupportEmail: developers.supportEmail,
        developerAvatarUrl: developers.avatarUrl,
        developerVerified: developers.verified,
        developerStatus: developers.status,
      })
      .from(users)
      .leftJoin(profiles, eq(users.id, profiles.userId))
      .leftJoin(developers, eq(users.id, developers.userId))
      .orderBy(desc(users.createdAt));

    res.json({ users: rows });
  } catch (error) {
    console.error('Admin users list error:', error);
    res.status(500).json({ error: 'Unable to load users.' });
  }
});

adminRouter.patch('/users/:id', async (req: AuthRequest, res) => {
  try {
    const targetId = Number(req.params.id);
    const {
      isBlocked,
      role,
      developerVerified,
      displayName,
      studioName,
      developerBio,
      developerWebsite,
      developerSupportEmail,
      developerAvatarUrl,
    } = req.body as {
      isBlocked?: boolean;
      role?: string;
      developerVerified?: boolean;
      displayName?: string;
      studioName?: string;
      developerBio?: string;
      developerWebsite?: string;
      developerSupportEmail?: string;
      developerAvatarUrl?: string;
    };

    const [targetUser] = await db
      .select()
      .from(users)
      .where(eq(users.id, targetId))
      .limit(1);

    if (!targetUser) {
      res.status(404).json({ error: 'User not found.' });
      return;
    }

    const primaryAdminEmail = (process.env['ADMIN_EMAIL'] || 'kishanparihar6266@gmail.com').toLowerCase();
    const isProtectedAdmin =
      targetId === req.dbUser!.id ||
      targetUser.email.toLowerCase() === primaryAdminEmail;

    if (isProtectedAdmin) {
      if (isBlocked === true) {
        res.status(400).json({ error: 'You cannot block your own or primary administrator account.' });
        return;
      }
      if (typeof role === 'string' && role !== 'admin') {
        res.status(400).json({ error: 'Primary administrator role cannot be removed.' });
        return;
      }
    }

    const patch: Partial<typeof users.$inferInsert> = { updatedAt: new Date() };
    if (typeof isBlocked === 'boolean') patch.isBlocked = isBlocked;
    if (typeof role === 'string' && ['user', 'developer', 'admin'].includes(role)) {
      patch.role = role;
    }

    const [updated] = await db
      .update(users)
      .set(patch)
      .where(eq(users.id, targetId))
      .returning();

    if (!updated) {
      res.status(404).json({ error: 'User not found.' });
      return;
    }

    if (typeof displayName === 'string' && displayName.trim()) {
      await db
        .update(profiles)
        .set({ displayName: displayName.trim(), updatedAt: new Date() })
        .where(eq(profiles.userId, targetId));
    }

    const devPatch: Partial<typeof developers.$inferInsert> = {};
    if (typeof developerVerified === 'boolean') {
      devPatch.verified = developerVerified;
      devPatch.status = developerVerified ? 'approved' : 'pending';
    }
    if (typeof studioName === 'string' && studioName.trim()) devPatch.studioName = studioName.trim();
    if (typeof developerBio === 'string') devPatch.bio = developerBio.trim();
    if (typeof developerWebsite === 'string') devPatch.website = developerWebsite.trim();
    if (typeof developerSupportEmail === 'string' && developerSupportEmail.trim()) {
      devPatch.supportEmail = developerSupportEmail.trim();
    }
    if (typeof developerAvatarUrl === 'string') devPatch.avatarUrl = developerAvatarUrl.trim();

    if (Object.keys(devPatch).length > 0) {
      await db.update(developers).set(devPatch).where(eq(developers.userId, targetId));
    }

    await logAdminAction(
      req.dbUser!.id,
      'UPDATE_USER',
      'user',
      String(targetId),
      `Updated user ${updated.email} (role=${updated.role}, blocked=${updated.isBlocked})`,
    );

    res.json({ user: updated });
  } catch (error) {
    console.error('Admin user update error:', error);
    res.status(500).json({ error: 'Unable to update user.' });
  }
});

adminRouter.post('/developers/:id/avatar', upload.single('avatar'), async (req: AuthRequest, res) => {
  try {
    const devId = Number(req.params.id);
    if (!req.file) {
      res.status(400).json({ error: 'Please select an image file.' });
      return;
    }
    const avatarUrl = await savePersistentMedia(req.file.buffer, req.file.originalname);
    const [updated] = await db
      .update(developers)
      .set({ avatarUrl })
      .where(eq(developers.id, devId))
      .returning();
    if (!updated) {
      res.status(404).json({ error: 'Developer studio not found.' });
      return;
    }
    await logAdminAction(req.dbUser!.id, 'UPDATE_DEV_AVATAR', 'developer', String(devId), `Updated avatar for ${updated.studioName}`);
    res.json({ developer: updated });
  } catch (error) {
    console.error('Admin dev avatar error:', error);
    res.status(500).json({ error: error instanceof Error ? error.message : 'Unable to upload avatar.' });
  }
});

adminRouter.get('/reviews', async (_req, res) => {
  try {
    const rows = await db
      .select({
        id: reviews.id,
        rating: reviews.rating,
        title: reviews.title,
        body: reviews.body,
        reportedCount: reviews.reportedCount,
        status: reviews.status,
        createdAt: reviews.createdAt,
        appName: applications.name,
        authorEmail: users.email,
      })
      .from(reviews)
      .innerJoin(applications, eq(reviews.appId, applications.id))
      .innerJoin(users, eq(reviews.userId, users.id))
      .orderBy(desc(reviews.reportedCount), desc(reviews.createdAt))
      .limit(100);

    res.json({ reviews: rows });
  } catch (error) {
    console.error('Admin reviews list error:', error);
    res.status(500).json({ error: 'Unable to load reviews.' });
  }
});

adminRouter.patch('/reviews/:id', async (req: AuthRequest, res) => {
  try {
    const reviewId = Number(req.params.id);
    const status = req.body?.status === 'hidden' ? 'hidden' : 'visible';
    const [updated] = await db
      .update(reviews)
      .set({ status, updatedAt: new Date() })
      .where(eq(reviews.id, reviewId))
      .returning();

    if (!updated) {
      res.status(404).json({ error: 'Review not found.' });
      return;
    }

    await logAdminAction(req.dbUser!.id, 'MODERATE_REVIEW', 'review', String(reviewId), `Set status=${status}`);
    res.json({ review: updated });
  } catch (error) {
    console.error('Admin review moderation error:', error);
    res.status(500).json({ error: 'Unable to update review.' });
  }
});

adminRouter.get('/content', async (_req, res) => {
  try {
    const banners = await db
      .select({
        id: featuredApps.id,
        appId: featuredApps.appId,
        title: featuredApps.title,
        subtitle: featuredApps.subtitle,
        bannerUrl: featuredApps.bannerUrl,
        placement: featuredApps.placement,
        active: featuredApps.active,
        appName: applications.name,
      })
      .from(featuredApps)
      .innerJoin(applications, eq(featuredApps.appId, applications.id))
      .orderBy(featuredApps.sortOrder);

    const cats = await db.select().from(categories).orderBy(categories.sortOrder);
    const announcements = await db
      .select()
      .from(notifications)
      .where(eq(notifications.type, 'announcement'))
      .orderBy(desc(notifications.createdAt))
      .limit(15);

    const [bannerSetting] = await db
      .select()
      .from(storeSettings)
      .where(eq(storeSettings.key, 'hero_banner_enabled'))
      .limit(1);
    const heroBannerEnabled = bannerSetting ? bannerSetting.value !== 'false' : true;

    res.json({ heroBannerEnabled, banners, categories: cats, announcements });
  } catch (error) {
    console.error('Admin content load error:', error);
    res.status(500).json({ error: 'Unable to load content items.' });
  }
});

adminRouter.patch('/settings', async (req: AuthRequest, res) => {
  try {
    const { heroBannerEnabled } = req.body as { heroBannerEnabled?: boolean };
    if (typeof heroBannerEnabled !== 'boolean') {
      res.status(400).json({ error: 'heroBannerEnabled boolean is required.' });
      return;
    }
    const val = heroBannerEnabled ? 'true' : 'false';
    await db
      .insert(storeSettings)
      .values({ key: 'hero_banner_enabled', value: val, updatedAt: new Date() })
      .onConflictDoUpdate({
        target: storeSettings.key,
        set: { value: val, updatedAt: new Date() },
      });

    await logAdminAction(
      req.dbUser!.id,
      'TOGGLE_HERO_BANNER',
      'store_settings',
      'hero_banner_enabled',
      `Hero banner turned ${heroBannerEnabled ? 'ON' : 'OFF'}`,
    );
    res.json({ heroBannerEnabled });
  } catch (error) {
    console.error('Admin settings error:', error);
    res.status(500).json({ error: 'Unable to update store settings.' });
  }
});

adminRouter.post('/banners', upload.single('bannerImage'), async (req: AuthRequest, res) => {
  try {
    const { appId, title, subtitle, bannerUrl, placement, active } = req.body as Record<string, string>;
    let resolvedBannerUrl = bannerUrl?.trim() || '';
    if (req.file) {
      resolvedBannerUrl = await savePersistentMedia(req.file.buffer, req.file.originalname);
    }

    if (!appId || !title?.trim() || !resolvedBannerUrl || !isSafeUrl(resolvedBannerUrl)) {
      res.status(400).json({ error: 'Valid app, title, and banner image/URL are required.' });
      return;
    }
    const [created] = await db
      .insert(featuredApps)
      .values({
        appId: Number(appId),
        title: title.trim(),
        subtitle: subtitle?.trim() || '',
        bannerUrl: resolvedBannerUrl,
        placement: placement || 'hero',
        active: active !== 'false',
      })
      .returning();
    await logAdminAction(req.dbUser!.id, 'CREATE_BANNER', 'featured_app', String(created.id), title.trim());
    res.status(201).json({ banner: created });
  } catch (error) {
    console.error('Create banner error:', error);
    res.status(500).json({ error: error instanceof Error ? error.message : 'Unable to create banner.' });
  }
});

adminRouter.patch('/banners/:id', upload.single('bannerImage'), async (req: AuthRequest, res) => {
  try {
    const id = Number(req.params.id);
    const body = (req.body || {}) as Record<string, unknown>;
    const patch: Partial<typeof featuredApps.$inferInsert> = {};

    if (body.appId !== undefined && Number(body.appId) > 0) patch.appId = Number(body.appId);
    if (typeof body.title === 'string' && body.title.trim()) patch.title = body.title.trim();
    if (typeof body.subtitle === 'string') patch.subtitle = body.subtitle.trim();
    if (typeof body.placement === 'string' && body.placement.trim()) patch.placement = body.placement.trim();

    if (req.file) {
      patch.bannerUrl = await savePersistentMedia(req.file.buffer, req.file.originalname);
    } else if (typeof body.bannerUrl === 'string' && body.bannerUrl.trim() && isSafeUrl(body.bannerUrl)) {
      patch.bannerUrl = body.bannerUrl.trim();
    }

    if (typeof body.active === 'boolean') {
      patch.active = body.active;
    } else if (body.active === 'true' || body.active === 'false') {
      patch.active = body.active === 'true';
    }

    const [updated] = await db
      .update(featuredApps)
      .set(patch)
      .where(eq(featuredApps.id, id))
      .returning();

    if (!updated) {
      res.status(404).json({ error: 'Banner not found.' });
      return;
    }

    await logAdminAction(req.dbUser!.id, 'UPDATE_BANNER', 'featured_app', String(id), `Updated banner ${updated.title}`);
    res.json({ banner: updated });
  } catch (error) {
    console.error('Update banner error:', error);
    res.status(500).json({ error: error instanceof Error ? error.message : 'Unable to update banner.' });
  }
});

adminRouter.delete('/banners/:id', async (req: AuthRequest, res) => {
  try {
    const id = Number(req.params.id);
    await db.delete(featuredApps).where(eq(featuredApps.id, id));
    await logAdminAction(req.dbUser!.id, 'DELETE_BANNER', 'featured_app', String(id), 'Removed banner');
    res.json({ ok: true });
  } catch (error) {
    console.error('Delete banner error:', error);
    res.status(500).json({ error: 'Unable to remove banner.' });
  }
});

adminRouter.post('/categories', async (req: AuthRequest, res) => {
  try {
    const { name, description, iconName } = req.body as Record<string, string>;
    if (!name?.trim()) {
      res.status(400).json({ error: 'Category name is required.' });
      return;
    }
    const [created] = await db
      .insert(categories)
      .values({
        name: name.trim(),
        slug: slugify(name),
        description: description?.trim() || '',
        iconName: iconName?.trim() || 'Grid',
        sortOrder: 99,
      })
      .returning();
    await logAdminAction(req.dbUser!.id, 'CREATE_CATEGORY', 'category', String(created.id), created.name);
    res.status(201).json({ category: created });
  } catch (error) {
    console.error('Create category error:', error);
    res.status(500).json({ error: 'Unable to create category (may already exist).' });
  }
});

adminRouter.patch('/categories/:id', async (req: AuthRequest, res) => {
  try {
    const id = Number(req.params.id);
    const { name, description, sortOrder } = req.body as {
      name?: string;
      description?: string;
      sortOrder?: number;
    };
    const patch: Partial<typeof categories.$inferInsert> = {};
    if (typeof name === 'string' && name.trim()) {
      patch.name = name.trim();
      patch.slug = slugify(name);
    }
    if (typeof description === 'string') patch.description = description.trim();
    if (typeof sortOrder === 'number') patch.sortOrder = sortOrder;

    const [updated] = await db
      .update(categories)
      .set(patch)
      .where(eq(categories.id, id))
      .returning();
    if (!updated) {
      res.status(404).json({ error: 'Category not found.' });
      return;
    }
    await logAdminAction(req.dbUser!.id, 'UPDATE_CATEGORY', 'category', String(id), updated.name);
    res.json({ category: updated });
  } catch (error) {
    console.error('Update category error:', error);
    res.status(500).json({ error: 'Unable to update category.' });
  }
});

adminRouter.delete('/categories/:id', async (req: AuthRequest, res) => {
  try {
    const id = Number(req.params.id);
    await db.delete(categories).where(eq(categories.id, id));
    await logAdminAction(req.dbUser!.id, 'DELETE_CATEGORY', 'category', String(id), 'Deleted category');
    res.json({ ok: true });
  } catch (error) {
    console.error('Delete category error:', error);
    res.status(500).json({ error: 'Unable to delete category.' });
  }
});

adminRouter.post('/announcements', async (req: AuthRequest, res) => {
  try {
    const { title, message } = req.body as Record<string, string>;
    if (!title?.trim() || !message?.trim()) {
      res.status(400).json({ error: 'Announcement title and message are required.' });
      return;
    }
    const [created] = await db
      .insert(notifications)
      .values({
        userId: null,
        type: 'announcement',
        title: title.trim().slice(0, 120),
        message: message.trim().slice(0, 500),
      })
      .returning();
    await logAdminAction(req.dbUser!.id, 'POST_ANNOUNCEMENT', 'notification', String(created.id), title.trim());
    res.status(201).json({ announcement: created });
  } catch (error) {
    console.error('Post announcement error:', error);
    res.status(500).json({ error: 'Unable to post announcement.' });
  }
});

adminRouter.delete('/announcements/:id', async (req: AuthRequest, res) => {
  try {
    const id = Number(req.params.id);
    await db.delete(notifications).where(eq(notifications.id, id));
    await logAdminAction(req.dbUser!.id, 'DELETE_ANNOUNCEMENT', 'notification', String(id), 'Deleted announcement');
    res.json({ ok: true });
  } catch (error) {
    console.error('Delete announcement error:', error);
    res.status(500).json({ error: 'Unable to delete announcement.' });
  }
});
