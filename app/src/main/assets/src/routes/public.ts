import fs from 'node:fs';
import { Router } from 'express';
import { and, desc, eq, gte, ilike, inArray, or, sql } from 'drizzle-orm';
import { db } from '../db/index.ts';
import {
  appCategories,
  applications,
  appVersions,
  categories,
  contactMessages,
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
} from '../db/schema.ts';
import { seedDatabaseIfEmpty } from '../db/seed.ts';
import { ensureApkBinaryOnDisk, ensureMediaFileOnDisk } from '../lib/persistent-storage.ts';
import { optionalAuth, type AuthRequest } from '../middleware/auth.ts';
import { createRateLimiter } from '../middleware/security.ts';

let seedPromise: Promise<void> | null = null;
export async function ensureSeeded() {
  if (!seedPromise) {
    seedPromise = seedDatabaseIfEmpty().catch((err) => {
      seedPromise = null;
      throw err;
    });
  }
  await seedPromise;
}

export const publicRouter = Router();

const searchLimiter = createRateLimiter({ windowMs: 60_000, max: 120 });
const downloadLimiter = createRateLimiter({ windowMs: 60_000, max: 45, message: 'Download rate limit reached. Please wait a moment.' });

publicRouter.get('/health', (_req, res) => {
  res.json({ status: 'ok', service: 'SpiderStore API' });
});

publicRouter.get('/home', async (_req, res) => {
  try {
    await ensureSeeded();

    const rawPublishedApps = await db
      .select()
      .from(applications)
      .where(eq(applications.status, 'published'))
      .orderBy(desc(applications.downloadCount));

    const latestVersions = await db
      .select()
      .from(appVersions)
      .where(eq(appVersions.isLatest, true));
    const latestMap = new Map(latestVersions.map((v) => [v.appId, v]));

    const allVersions = await db
      .select({
        appId: appVersions.appId,
      })
      .from(appVersions);
    const versionCountMap = new Map<number, number>();
    for (const v of allVersions) {
      versionCountMap.set(v.appId, (versionCountMap.get(v.appId) ?? 0) + 1);
    }

    const publishedApps = rawPublishedApps.map((app) => {
      const v = latestMap.get(app.id);
      return {
        ...app,
        latestVersionId: v?.id ?? null,
        fileSizeLabel: v?.fileSizeLabel ?? null,
        fileSizeBytes: v?.fileSizeBytes ?? 0,
        sha256Checksum: v?.sha256Checksum ?? '',
        fileAvailable: Boolean(v?.fileAvailable),
      };
    });

    const allCats = await db.select().from(categories).orderBy(categories.sortOrder);
    const catJoins = await db.select().from(appCategories);

    const catAppSets = new Map<number, Set<number>>();
    for (const c of allCats) {
      catAppSets.set(c.id, new Set<number>());
    }
    const publishedIdSet = new Set(publishedApps.map((a) => a.id));
    for (const j of catJoins) {
      if (publishedIdSet.has(j.appId)) {
        const set = catAppSets.get(j.categoryId);
        if (set) set.add(j.appId);
      }
    }
    const appById = new Map(publishedApps.map((a) => [a.id, a]));
    for (const app of publishedApps) {
      const matchedCat = allCats.find(
        (c) => c.name.toLowerCase() === app.primaryCategory.toLowerCase(),
      );
      if (matchedCat) {
        catAppSets.get(matchedCat.id)?.add(app.id);
      }
    }

    const categoryShelves = allCats
      .map((c) => {
        const ids = Array.from(catAppSets.get(c.id) || []);
        const apps = ids
          .map((id) => appById.get(id))
          .filter((a): a is NonNullable<typeof a> => Boolean(a))
          .slice(0, 12);
        return {
          id: c.id,
          slug: c.slug,
          name: c.name,
          apps,
        };
      })
      .filter((shelf) => shelf.apps.length > 0);

    const [bannerSetting] = await db
      .select()
      .from(storeSettings)
      .where(eq(storeSettings.key, 'hero_banner_enabled'))
      .limit(1);
    const heroBannerEnabled = bannerSetting ? bannerSetting.value !== 'false' : true;

    let banners: Array<Record<string, unknown>> = [];
    if (heroBannerEnabled) {
      const rawBanners = await db
        .select({
          id: featuredApps.id,
          appId: featuredApps.appId,
          placement: featuredApps.placement,
          title: featuredApps.title,
          subtitle: featuredApps.subtitle,
          bannerUrl: featuredApps.bannerUrl,
          sortOrder: featuredApps.sortOrder,
          active: featuredApps.active,
          appSlug: applications.slug,
          appName: applications.name,
          appIcon: applications.iconUrl,
          developerName: applications.developerName,
          latestVersion: applications.latestVersion,
          ratingAvg: applications.ratingAvg,
          downloadCount: applications.downloadCount,
          primaryCategory: applications.primaryCategory,
        })
        .from(featuredApps)
        .innerJoin(applications, eq(featuredApps.appId, applications.id))
        .where(and(eq(featuredApps.active, true), eq(applications.status, 'published')))
        .orderBy(featuredApps.sortOrder);

      banners = rawBanners.map((b) => {
        const v = latestMap.get(b.appId);
        return {
          ...b,
          latestVersionId: v?.id ?? null,
          fileSizeLabel: v?.fileSizeLabel ?? null,
          fileSizeBytes: v?.fileSizeBytes ?? 0,
          sha256Checksum: v?.sha256Checksum ?? '',
          fileAvailable: Boolean(v?.fileAvailable),
        };
      });

      if (banners.length === 0 && publishedApps.length > 0) {
        const topFeatured = publishedApps.slice(0, 3);
        const topShots = await db
          .select()
          .from(screenshots)
          .where(inArray(screenshots.appId, topFeatured.map((a) => a.id)))
          .orderBy(screenshots.sortOrder);
        const shotMap = new Map<number, string>();
        for (const s of topShots) {
          if (!shotMap.has(s.appId)) shotMap.set(s.appId, s.imageUrl);
        }

        banners = topFeatured.map((app, idx) => ({
          id: app.id,
          appId: app.id,
          placement: 'hero',
          title: app.name,
          subtitle: app.shortDescription,
          bannerUrl:
            app.bannerUrl ||
            shotMap.get(app.id) ||
            '/src/assets/images/hero_liquid_showcase_1797494212207.jpg',
          sortOrder: idx,
          active: true,
          appSlug: app.slug,
          appName: app.name,
          appIcon: app.iconUrl,
          developerName: app.developerName,
          latestVersion: app.latestVersion,
          ratingAvg: app.ratingAvg,
          downloadCount: app.downloadCount,
          primaryCategory: app.primaryCategory,
          latestVersionId: app.latestVersionId,
          fileSizeLabel: app.fileSizeLabel,
          fileSizeBytes: app.fileSizeBytes,
          sha256Checksum: app.sha256Checksum,
          fileAvailable: app.fileAvailable,
        }));
      }
    }

    const announcements = await db
      .select()
      .from(notifications)
      .where(eq(notifications.type, 'announcement'))
      .orderBy(desc(notifications.createdAt))
      .limit(3);

    // Only treat apps with >1 uploaded versions as "Recently Updated"
    const byUpdated = publishedApps
      .filter((a) => (versionCountMap.get(a.id) ?? 0) > 1)
      .sort((a, b) => new Date(b.updatedAt).getTime() - new Date(a.updatedAt).getTime());

    const byReleased = [...publishedApps].sort(
      (a, b) => new Date(b.releaseDate).getTime() - new Date(a.releaseDate).getTime(),
    );
    const byAdded = [...publishedApps].sort(
      (a, b) => new Date(b.createdAt).getTime() - new Date(a.createdAt).getTime(),
    );

    res.json({
      heroBannerEnabled,
      banners,
      announcements,
      trending: publishedApps.filter((a) => a.isTrending).slice(0, 10),
      popularGames: publishedApps.filter((a) => a.isGame).slice(0, 10),
      featured: publishedApps.filter((a) => a.isFeatured).slice(0, 10),
      recentlyUpdated: byUpdated.slice(0, 10),
      newReleases: byReleased.slice(0, 10),
      topDownloaded: publishedApps.slice(0, 10),
      recommended: publishedApps.filter((a) => a.isRecommended).slice(0, 10),
      editorsChoice: publishedApps.filter((a) => a.isEditorsChoice).slice(0, 10),
      recentlyAdded: byAdded.slice(0, 10),
      categories: allCats.map((c) => ({
        ...c,
        appCount: catAppSets.get(c.id)?.size ?? 0,
      })),
      categoryShelves,
    });
  } catch (error) {
    console.error('Error loading homepage data:', error);
    res.status(500).json({ error: 'Unable to load store catalog right now.' });
  }
});

publicRouter.get('/apps', searchLimiter, optionalAuth, async (req: AuthRequest, res) => {
  try {
    await ensureSeeded();

    const q = typeof req.query.q === 'string' ? req.query.q.trim() : '';
    const categorySlug = typeof req.query.category === 'string' ? req.query.category.trim() : '';
    const sort = typeof req.query.sort === 'string' ? req.query.sort : 'popular';
    const minRating = Number(req.query.minRating || 0);
    const minAndroid = typeof req.query.minAndroid === 'string' ? req.query.minAndroid.trim() : '';
    const verifiedOnly = req.query.verifiedOnly === 'true';
    const limit = Math.min(Math.max(Number(req.query.limit || 24), 1), 60);
    const offset = Math.max(Number(req.query.offset || 0), 0);

    const conditions = [eq(applications.status, 'published')];

    if (q) {
      const pattern = `%${q}%`;
      conditions.push(
        or(
          ilike(applications.name, pattern),
          ilike(applications.developerName, pattern),
          ilike(applications.packageName, pattern),
          ilike(applications.primaryCategory, pattern),
          ilike(applications.shortDescription, pattern),
        )!,
      );
    }

    if (minRating > 0) {
      conditions.push(gte(applications.ratingAvg, minRating.toFixed(2)));
    }

    if (minAndroid) {
      conditions.push(ilike(applications.minAndroid, `%${minAndroid}%`));
    }

    if (categorySlug && categorySlug !== 'all') {
      const [cat] = await db
        .select()
        .from(categories)
        .where(eq(categories.slug, categorySlug))
        .limit(1);
      if (!cat) {
        res.json({ apps: [], total: 0, hasMore: false });
        return;
      }
      const links = await db
        .select({ appId: appCategories.appId })
        .from(appCategories)
        .where(eq(appCategories.categoryId, cat.id));
      const joinedIds = links.map((l) => l.appId);
      if (joinedIds.length > 0) {
        conditions.push(
          or(
            inArray(applications.id, joinedIds),
            ilike(applications.primaryCategory, cat.name),
          )!,
        );
      } else {
        conditions.push(ilike(applications.primaryCategory, cat.name));
      }
    }

    if (verifiedOnly) {
      const passedVersions = await db
        .select({ appId: appVersions.appId })
        .from(appVersions)
        .where(and(eq(appVersions.scanStatus, 'passed'), eq(appVersions.fileAvailable, true)));
      const verifiedIds = Array.from(new Set(passedVersions.map((v) => v.appId)));
      if (verifiedIds.length === 0) {
        res.json({ apps: [], total: 0, hasMore: false });
        return;
      }
      conditions.push(inArray(applications.id, verifiedIds));
    }

    const orderByClause =
      sort === 'updated'
        ? desc(applications.updatedAt)
        : sort === 'rating'
          ? desc(applications.ratingAvg)
          : sort === 'newest'
            ? desc(applications.releaseDate)
            : desc(applications.downloadCount);

    const rows = await db
      .select()
      .from(applications)
      .where(and(...conditions))
      .orderBy(orderByClause)
      .limit(limit + 1)
      .offset(offset);

    const hasMore = rows.length > limit;
    const sliced = hasMore ? rows.slice(0, limit) : rows;

    const slicedIds = sliced.map((a) => a.id);
    const verRows =
      slicedIds.length > 0
        ? await db
            .select()
            .from(appVersions)
            .where(and(inArray(appVersions.appId, slicedIds), eq(appVersions.isLatest, true)))
        : [];
    const verMap = new Map(verRows.map((v) => [v.appId, v]));

    const enrichedSliced = sliced.map((app) => {
      const v = verMap.get(app.id);
      return {
        ...app,
        latestVersionId: v?.id ?? null,
        fileSizeLabel: v?.fileSizeLabel ?? null,
        fileSizeBytes: v?.fileSizeBytes ?? 0,
        sha256Checksum: v?.sha256Checksum ?? '',
        fileAvailable: Boolean(v?.fileAvailable),
      };
    });

    if (q && offset === 0) {
      await db.insert(searchHistory).values({
        userId: req.dbUser?.id ?? null,
        query: q.slice(0, 120),
        resultCount: enrichedSliced.length,
      });
    }

    res.json({
      apps: enrichedSliced,
      hasMore,
      nextOffset: offset + enrichedSliced.length,
    });
  } catch (error) {
    console.error('Search error:', error);
    res.status(500).json({ error: 'Search query failed. Please try again.' });
  }
});

publicRouter.get('/search/suggestions', searchLimiter, optionalAuth, async (req: AuthRequest, res) => {
  try {
    await ensureSeeded();
    const q = typeof req.query.q === 'string' ? req.query.q.trim() : '';

    const suggestions = q
      ? await db
          .select({
            id: applications.id,
            slug: applications.slug,
            name: applications.name,
            developerName: applications.developerName,
            packageName: applications.packageName,
            primaryCategory: applications.primaryCategory,
            iconUrl: applications.iconUrl,
            latestVersion: applications.latestVersion,
            ratingAvg: applications.ratingAvg,
          })
          .from(applications)
          .where(
            and(
              eq(applications.status, 'published'),
              or(
                ilike(applications.name, `%${q}%`),
                ilike(applications.developerName, `%${q}%`),
                ilike(applications.packageName, `%${q}%`),
                ilike(applications.primaryCategory, `%${q}%`),
              ),
            ),
          )
          .orderBy(desc(applications.downloadCount))
          .limit(6)
      : [];

    const popularRows = await db
      .select({
        query: searchHistory.query,
        hits: sql<number>`count(*)::int`,
      })
      .from(searchHistory)
      .groupBy(searchHistory.query)
      .orderBy(desc(sql`count(*)`))
      .limit(6);

    const recentRows = req.dbUser
      ? await db
          .select({ query: searchHistory.query })
          .from(searchHistory)
          .where(eq(searchHistory.userId, req.dbUser.id))
          .orderBy(desc(searchHistory.createdAt))
          .limit(6)
      : [];

    const defaultPopular = ['Aurora Glass Browser', 'Velocity Rival', 'VaultShield', 'Pulse Audio', 'Lumina RAW'];
    const popularSearches =
      popularRows.length > 0 ? popularRows.map((r) => r.query) : defaultPopular;

    res.json({
      suggestions,
      popularSearches,
      recentSearches: Array.from(new Set(recentRows.map((r) => r.query))),
    });
  } catch (error) {
    console.error('Suggestions error:', error);
    res.status(500).json({ error: 'Unable to fetch search suggestions.' });
  }
});

publicRouter.get('/apps/compare', async (req, res) => {
  try {
    await ensureSeeded();
    const raw = typeof req.query.slugs === 'string' ? req.query.slugs : '';
    const slugs = raw
      .split(',')
      .map((s) => s.trim())
      .filter(Boolean)
      .slice(0, 4);

    if (slugs.length === 0) {
      res.json({ items: [] });
      return;
    }

    const apps = await db
      .select()
      .from(applications)
      .where(and(inArray(applications.slug, slugs), eq(applications.status, 'published')));

    const items = await Promise.all(
      apps.map(async (app) => {
        const [latest] = await db
          .select()
          .from(appVersions)
          .where(eq(appVersions.appId, app.id))
          .orderBy(desc(appVersions.versionCode))
          .limit(1);
        return { ...app, latestApk: latest ?? null };
      }),
    );

    res.json({ items });
  } catch (error) {
    console.error('Compare error:', error);
    res.status(500).json({ error: 'Unable to compare applications.' });
  }
});

publicRouter.get('/apps/:slug', optionalAuth, async (req: AuthRequest, res) => {
  try {
    await ensureSeeded();
    const slug = String(req.params.slug || '');
    const [app] = await db
      .select()
      .from(applications)
      .where(eq(applications.slug, slug))
      .limit(1);

    if (!app) {
      res.status(404).json({ error: 'Application not found.' });
      return;
    }

    const isAdmin = req.dbUser?.role === 'admin';
    let isOwner = false;
    if (req.dbUser && app.developerId) {
      const [dev] = await db
        .select()
        .from(developers)
        .where(eq(developers.id, app.developerId))
        .limit(1);
      isOwner = dev?.userId === req.dbUser.id;
    }

    if (app.status !== 'published' && !isAdmin && !isOwner) {
      res.status(404).json({ error: 'Application is not currently published.' });
      return;
    }

    let devInfo = null;
    if (app.developerId) {
      const [d] = await db.select().from(developers).where(eq(developers.id, app.developerId)).limit(1);
      devInfo = d ?? null;
    } else if (app.developerName) {
      const [d] = await db
        .select()
        .from(developers)
        .where(ilike(developers.studioName, app.developerName))
        .limit(1);
      devInfo = d ?? null;
    }

    const versions = await db
      .select()
      .from(appVersions)
      .where(eq(appVersions.appId, app.id))
      .orderBy(desc(appVersions.versionCode));

    const shots = await db
      .select()
      .from(screenshots)
      .where(eq(screenshots.appId, app.id))
      .orderBy(screenshots.sortOrder);

    const catLinks = await db
      .select({
        id: categories.id,
        slug: categories.slug,
        name: categories.name,
      })
      .from(appCategories)
      .innerJoin(categories, eq(appCategories.categoryId, categories.id))
      .where(eq(appCategories.appId, app.id));

    const reviewRows = await db
      .select({
        id: reviews.id,
        appId: reviews.appId,
        userId: reviews.userId,
        rating: reviews.rating,
        title: reviews.title,
        body: reviews.body,
        reportedCount: reviews.reportedCount,
        createdAt: reviews.createdAt,
        updatedAt: reviews.updatedAt,
        authorName: profiles.displayName,
        authorAvatar: profiles.avatarUrl,
      })
      .from(reviews)
      .leftJoin(profiles, eq(reviews.userId, profiles.userId))
      .where(and(eq(reviews.appId, app.id), eq(reviews.status, 'visible')))
      .orderBy(desc(reviews.updatedAt));

    const ratingCounts = { 1: 0, 2: 0, 3: 0, 4: 0, 5: 0 };
    for (const r of reviewRows) {
      const bucket = Math.min(5, Math.max(1, r.rating)) as 1 | 2 | 3 | 4 | 5;
      ratingCounts[bucket] += 1;
    }

    const similar = await db
      .select()
      .from(applications)
      .where(
        and(
          eq(applications.status, 'published'),
          eq(applications.primaryCategory, app.primaryCategory),
          sql`${applications.id} != ${app.id}`,
        ),
      )
      .orderBy(desc(applications.downloadCount))
      .limit(6);

    res.json({
      app,
      developer: devInfo,
      versions,
      screenshots: shots,
      categories: catLinks,
      reviews: reviewRows,
      ratingBreakdown: ratingCounts,
      similar,
    });
  } catch (error) {
    console.error('Error loading app details:', error);
    res.status(500).json({ error: 'Unable to load application details.' });
  }
});

publicRouter.get('/developers/:id', async (req, res) => {
  try {
    await ensureSeeded();
    const rawParam = String(req.params.id || '').trim();
    const numericId = Number(rawParam);

    const [dev] =
      Number.isInteger(numericId) && numericId > 0
        ? await db.select().from(developers).where(eq(developers.id, numericId)).limit(1)
        : await db
            .select()
            .from(developers)
            .where(ilike(developers.studioName, decodeURIComponent(rawParam)))
            .limit(1);

    if (!dev) {
      // Fallback: match by developerName if this developer has no developers row yet (e.g. admin-created studio)
      const studioLookup = decodeURIComponent(rawParam);
      const studioApps = await db
        .select()
        .from(applications)
        .where(and(eq(applications.status, 'published'), ilike(applications.developerName, studioLookup)))
        .orderBy(desc(applications.downloadCount));

      if (studioApps.length === 0) {
        res.status(404).json({ error: 'Developer profile not found.' });
        return;
      }

      const appIds = studioApps.map((a) => a.id);
      const verRows = await db
        .select()
        .from(appVersions)
        .where(and(inArray(appVersions.appId, appIds), eq(appVersions.isLatest, true)));
      const verMap = new Map(verRows.map((v) => [v.appId, v]));

      res.json({
        developer: {
          id: 0,
          userId: 0,
          studioName: studioApps[0].developerName,
          website: '',
          supportEmail: '',
          bio: '',
          avatarUrl: '',
          verified: true,
          status: 'approved',
          createdAt: studioApps[0].createdAt,
        },
        apps: studioApps.map((app) => {
          const v = verMap.get(app.id);
          return {
            ...app,
            latestVersionId: v?.id ?? null,
            fileSizeLabel: v?.fileSizeLabel ?? null,
            fileSizeBytes: v?.fileSizeBytes ?? 0,
            sha256Checksum: v?.sha256Checksum ?? '',
            fileAvailable: Boolean(v?.fileAvailable),
          };
        }),
      });
      return;
    }

    const devApps = await db
      .select()
      .from(applications)
      .where(
        and(
          eq(applications.status, 'published'),
          or(eq(applications.developerId, dev.id), ilike(applications.developerName, dev.studioName)),
        ),
      )
      .orderBy(desc(applications.downloadCount));

    const devAppIds = devApps.map((a) => a.id);
    const verRows =
      devAppIds.length > 0
        ? await db
            .select()
            .from(appVersions)
            .where(and(inArray(appVersions.appId, devAppIds), eq(appVersions.isLatest, true)))
        : [];
    const verMap = new Map(verRows.map((v) => [v.appId, v]));

    res.json({
      developer: dev,
      apps: devApps.map((app) => {
        const v = verMap.get(app.id);
        return {
          ...app,
          latestVersionId: v?.id ?? null,
          fileSizeLabel: v?.fileSizeLabel ?? null,
          fileSizeBytes: v?.fileSizeBytes ?? 0,
          sha256Checksum: v?.sha256Checksum ?? '',
          fileAvailable: Boolean(v?.fileAvailable),
        };
      }),
    });
  } catch (error) {
    console.error('Developer profile error:', error);
    res.status(500).json({ error: 'Unable to load developer profile.' });
  }
});

publicRouter.get('/versions/:id/download', downloadLimiter, optionalAuth, async (req: AuthRequest, res) => {
  try {
    await ensureSeeded();
    const versionId = Number(req.params.id);
    if (!Number.isInteger(versionId) || versionId <= 0) {
      res.status(400).json({ error: 'Invalid APK version ID.' });
      return;
    }

    const [version] = await db
      .select()
      .from(appVersions)
      .where(eq(appVersions.id, versionId))
      .limit(1);

    if (!version || !version.fileAvailable || !version.storagePath) {
      res.status(404).json({ error: 'APK file is unavailable in storage.' });
      return;
    }

    const [app] = await db
      .select()
      .from(applications)
      .where(eq(applications.id, version.appId))
      .limit(1);

    if (!app) {
      res.status(404).json({ error: 'Application not found.' });
      return;
    }

    const isAdmin = req.dbUser?.role === 'admin';
    let isOwner = false;
    if (req.dbUser && app.developerId) {
      const [dev] = await db
        .select()
        .from(developers)
        .where(eq(developers.id, app.developerId))
        .limit(1);
      isOwner = dev?.userId === req.dbUser.id;
    }

    if (app.status !== 'published' && !isAdmin && !isOwner) {
      res.status(403).json({ error: 'This APK is unpublished and cannot be downloaded publicly.' });
      return;
    }

    const resolvedPath = await ensureApkBinaryOnDisk({
      id: version.id,
      storagePath: version.storagePath,
      fileSizeBytes: Number(version.fileSizeBytes || 0),
    });
    if (!resolvedPath) {
      res.status(404).json({ error: 'APK package file missing on storage node. Please re-upload this APK.' });
      return;
    }

    const stat = fs.statSync(resolvedPath);
    const totalSize = stat.size;
    const mirrorCode = typeof req.query.mirror === 'string' ? req.query.mirror : 'edge';
    const mirrorObj =
      (version.mirrors || []).find((m) => m.code === mirrorCode) ||
      { name: 'SpiderStore Edge Global', region: 'Anycast CDN', code: 'edge', status: 'online' };

    const downloadFilename = `${app.slug}-v${version.versionName}.apk`;
    const rangeHeader = req.headers.range;

    // Only log & increment download counter on initial request (bytes=0- or no Range)
    const isInitialChunk = !rangeHeader || rangeHeader.startsWith('bytes=0-');
    if (isInitialChunk && req.query.probe !== '1') {
      await db.insert(downloads).values({
        appId: app.id,
        versionId: version.id,
        userId: req.dbUser?.id ?? null,
        mirrorName: mirrorObj.name,
        sha256Verified: version.scanStatus === 'passed',
        userAgent: String(req.headers['user-agent'] || '').slice(0, 240),
      });

      await db
        .update(applications)
        .set({ downloadCount: sql`${applications.downloadCount} + 1` })
        .where(eq(applications.id, app.id));

      if (req.dbUser) {
        await db.insert(notifications).values({
          userId: req.dbUser.id,
          type: 'download',
          title: `Downloaded ${app.name} v${version.versionName}`,
          message: `Verified SHA-256 package via ${mirrorObj.name}.`,
          appId: app.id,
          isRead: false,
        });
      }
    }

    res.setHeader('Content-Type', 'application/vnd.android.package-archive');
    res.setHeader('Content-Disposition', `attachment; filename="${downloadFilename}"`);
    res.setHeader('Accept-Ranges', 'bytes');
    res.setHeader('X-SpiderStore-SHA256', version.sha256Checksum);
    res.setHeader('X-SpiderStore-Mirror', mirrorObj.name);
    res.setHeader('Access-Control-Expose-Headers', 'Content-Length, Content-Range, Accept-Ranges, X-SpiderStore-SHA256, X-SpiderStore-Mirror');

    if (rangeHeader) {
      const match = /bytes=(\d+)-(\d*)/.exec(rangeHeader);
      if (match) {
        const start = Number(match[1]);
        const end = match[2] ? Math.min(Number(match[2]), totalSize - 1) : totalSize - 1;
        if (start >= totalSize || start > end) {
          res.status(416).setHeader('Content-Range', `bytes */${totalSize}`).end();
          return;
        }
        res.status(206);
        res.setHeader('Content-Range', `bytes ${start}-${end}/${totalSize}`);
        res.setHeader('Content-Length', String(end - start + 1));
        fs.createReadStream(resolvedPath, { start, end }).pipe(res);
        return;
      }
    }

    res.setHeader('Content-Length', String(totalSize));
    fs.createReadStream(resolvedPath).pipe(res);
  } catch (error) {
    console.error('Download error:', error);
    res.status(500).json({ error: 'Download interrupted by server error.' });
  }
});

publicRouter.get('/media/:filename', async (req, res) => {
  try {
    const fileName = String(req.params.filename || '');
    const media = await ensureMediaFileOnDisk(fileName);
    if (!media) {
      res.status(404).json({ error: 'Media asset not found.' });
      return;
    }
    res.setHeader('Content-Type', media.contentType);
    res.setHeader('Cache-Control', 'public, max-age=86400');
    fs.createReadStream(media.filePath).pipe(res);
  } catch (err) {
    const msg = err instanceof Error ? err.message : 'Invalid media asset path.';
    res.status(msg.includes('Unsupported') ? 403 : 400).json({ error: msg });
  }
});

publicRouter.post('/contact', createRateLimiter({ windowMs: 60_000, max: 10 }), async (req, res) => {
  try {
    const { name, email, subject, message } = req.body as Record<string, string>;
    if (!name?.trim() || !email?.trim() || !subject?.trim() || !message?.trim()) {
      res.status(400).json({ error: 'All contact fields are required.' });
      return;
    }
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email.trim())) {
      res.status(400).json({ error: 'Please provide a valid email address.' });
      return;
    }
    await db.insert(contactMessages).values({
      name: name.trim().slice(0, 120),
      email: email.trim().slice(0, 160),
      subject: subject.trim().slice(0, 180),
      message: message.trim().slice(0, 3000),
    });
    res.status(201).json({ ok: true, message: 'Message received. Our curation team will respond shortly.' });
  } catch (error) {
    console.error('Contact form error:', error);
    res.status(500).json({ error: 'Unable to send message right now.' });
  }
});
