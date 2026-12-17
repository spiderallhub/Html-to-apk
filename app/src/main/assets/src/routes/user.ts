import { Router } from 'express';
import { and, desc, eq, isNull, or, sql } from 'drizzle-orm';
import { db } from '../db/index.ts';
import {
  applications,
  appVersions,
  developers,
  downloads,
  notifications,
  profiles,
  ratings,
  reviews,
  wishlists,
} from '../db/schema.ts';
import { requireAuth, type AuthRequest } from '../middleware/auth.ts';
import { isSafeUrl } from '../middleware/security.ts';

export const userRouter = Router();

userRouter.use(requireAuth);

async function recomputeAppRating(appId: number) {
  const visible = await db
    .select({ rating: reviews.rating })
    .from(reviews)
    .where(and(eq(reviews.appId, appId), eq(reviews.status, 'visible')));

  const count = visible.length;
  const avg = count > 0 ? visible.reduce((acc, r) => acc + r.rating, 0) / count : 0;

  await db
    .update(applications)
    .set({
      ratingAvg: avg.toFixed(2),
      ratingCount: count,
    })
    .where(eq(applications.id, appId));
}

userRouter.get('/me', async (req: AuthRequest, res) => {
  try {
    const user = req.dbUser!;
    const [profile] = await db
      .select()
      .from(profiles)
      .where(eq(profiles.userId, user.id))
      .limit(1);

    const [developer] = await db
      .select()
      .from(developers)
      .where(eq(developers.userId, user.id))
      .limit(1);

    const unreadRows = await db
      .select({ id: notifications.id })
      .from(notifications)
      .where(
        and(
          eq(notifications.isRead, false),
          or(eq(notifications.userId, user.id), isNull(notifications.userId)),
        ),
      );

    res.json({
      user,
      profile: profile ?? null,
      developer: developer ?? null,
      unreadNotifications: unreadRows.length,
    });
  } catch (error) {
    console.error('Error loading user session:', error);
    res.status(500).json({ error: 'Unable to load account details.' });
  }
});

userRouter.patch('/me/profile', async (req: AuthRequest, res) => {
  try {
    const user = req.dbUser!;
    const { displayName, bio, avatarUrl, themePreference } = req.body as Record<string, string>;

    if (avatarUrl && !isSafeUrl(avatarUrl)) {
      res.status(400).json({ error: 'Avatar URL must use HTTP or HTTPS.' });
      return;
    }

    const safeTheme = themePreference === 'light' ? 'light' : 'dark';
    const [updated] = await db
      .update(profiles)
      .set({
        ...(displayName?.trim() ? { displayName: displayName.trim().slice(0, 80) } : {}),
        ...(typeof bio === 'string' ? { bio: bio.trim().slice(0, 400) } : {}),
        ...(typeof avatarUrl === 'string' ? { avatarUrl: avatarUrl.trim() || null } : {}),
        ...(themePreference ? { themePreference: safeTheme } : {}),
        updatedAt: new Date(),
      })
      .where(eq(profiles.userId, user.id))
      .returning();

    res.json({ profile: updated });
  } catch (error) {
    console.error('Profile update error:', error);
    res.status(500).json({ error: 'Unable to update profile.' });
  }
});

userRouter.get('/me/library', async (req: AuthRequest, res) => {
  try {
    const user = req.dbUser!;

    const savedRows = await db
      .select({
        wishlistId: wishlists.id,
        listType: wishlists.listType,
        savedAt: wishlists.createdAt,
        app: applications,
      })
      .from(wishlists)
      .innerJoin(applications, eq(wishlists.appId, applications.id))
      .where(eq(wishlists.userId, user.id))
      .orderBy(desc(wishlists.createdAt));

    const downloadRows = await db
      .select({
        id: downloads.id,
        mirrorName: downloads.mirrorName,
        sha256Verified: downloads.sha256Verified,
        createdAt: downloads.createdAt,
        appName: applications.name,
        appSlug: applications.slug,
        appIcon: applications.iconUrl,
        versionName: appVersions.versionName,
        fileSizeLabel: appVersions.fileSizeLabel,
        sha256Checksum: appVersions.sha256Checksum,
      })
      .from(downloads)
      .innerJoin(applications, eq(downloads.appId, applications.id))
      .innerJoin(appVersions, eq(downloads.versionId, appVersions.id))
      .where(eq(downloads.userId, user.id))
      .orderBy(desc(downloads.createdAt))
      .limit(50);

    const userReviews = await db
      .select({
        id: reviews.id,
        rating: reviews.rating,
        title: reviews.title,
        body: reviews.body,
        createdAt: reviews.createdAt,
        updatedAt: reviews.updatedAt,
        appId: applications.id,
        appName: applications.name,
        appSlug: applications.slug,
        appIcon: applications.iconUrl,
      })
      .from(reviews)
      .innerJoin(applications, eq(reviews.appId, applications.id))
      .where(eq(reviews.userId, user.id))
      .orderBy(desc(reviews.updatedAt));

    res.json({
      saved: savedRows.filter((r) => r.listType === 'saved'),
      wishlist: savedRows.filter((r) => r.listType === 'wishlist'),
      downloads: downloadRows,
      reviews: userReviews,
    });
  } catch (error) {
    console.error('Library load error:', error);
    res.status(500).json({ error: 'Unable to load your library.' });
  }
});

userRouter.post('/apps/:id/wishlist', async (req: AuthRequest, res) => {
  try {
    const user = req.dbUser!;
    const appId = Number(req.params.id);
    const listType = req.body?.listType === 'wishlist' ? 'wishlist' : 'saved';

    const existing = await db
      .select()
      .from(wishlists)
      .where(
        and(
          eq(wishlists.userId, user.id),
          eq(wishlists.appId, appId),
          eq(wishlists.listType, listType),
        ),
      )
      .limit(1);

    if (existing.length > 0) {
      await db.delete(wishlists).where(eq(wishlists.id, existing[0].id));
      res.json({ active: false, listType });
      return;
    }

    await db.insert(wishlists).values({ userId: user.id, appId, listType });
    res.json({ active: true, listType });
  } catch (error) {
    console.error('Wishlist toggle error:', error);
    res.status(500).json({ error: 'Unable to update saved list.' });
  }
});

userRouter.get('/me/notifications', async (req: AuthRequest, res) => {
  try {
    const user = req.dbUser!;
    const items = await db
      .select()
      .from(notifications)
      .where(or(eq(notifications.userId, user.id), isNull(notifications.userId)))
      .orderBy(desc(notifications.createdAt))
      .limit(40);
    res.json({ notifications: items });
  } catch (error) {
    console.error('Notifications fetch error:', error);
    res.status(500).json({ error: 'Unable to fetch notifications.' });
  }
});

userRouter.post('/me/notifications/read', async (req: AuthRequest, res) => {
  try {
    const user = req.dbUser!;
    await db
      .update(notifications)
      .set({ isRead: true })
      .where(eq(notifications.userId, user.id));
    res.json({ ok: true });
  } catch (error) {
    console.error('Notifications mark read error:', error);
    res.status(500).json({ error: 'Unable to mark notifications read.' });
  }
});

userRouter.post('/apps/:id/reviews', async (req: AuthRequest, res) => {
  try {
    const user = req.dbUser!;
    const appId = Number(req.params.id);
    const ratingVal = Number(req.body?.rating);
    const title = String(req.body?.title || '').trim().slice(0, 120);
    const body = String(req.body?.body || '').trim().slice(0, 2000);

    if (!Number.isInteger(ratingVal) || ratingVal < 1 || ratingVal > 5) {
      res.status(400).json({ error: 'Rating must be between 1 and 5 stars.' });
      return;
    }
    if (body.length < 4) {
      res.status(400).json({ error: 'Review text must be at least 4 characters.' });
      return;
    }

    const [upserted] = await db
      .insert(reviews)
      .values({
        appId,
        userId: user.id,
        rating: ratingVal,
        title,
        body,
        status: 'visible',
      })
      .onConflictDoUpdate({
        target: [reviews.appId, reviews.userId],
        set: {
          rating: ratingVal,
          title,
          body,
          updatedAt: new Date(),
        },
      })
      .returning();

    await db
      .insert(ratings)
      .values({ appId, userId: user.id, score: ratingVal })
      .onConflictDoUpdate({
        target: [ratings.appId, ratings.userId],
        set: { score: ratingVal, updatedAt: new Date() },
      });

    await recomputeAppRating(appId);
    res.status(201).json({ review: upserted });
  } catch (error) {
    console.error('Review submit error:', error);
    res.status(500).json({ error: 'Unable to submit review.' });
  }
});

userRouter.delete('/reviews/:id', async (req: AuthRequest, res) => {
  try {
    const user = req.dbUser!;
    const reviewId = Number(req.params.id);
    const [existing] = await db
      .select()
      .from(reviews)
      .where(eq(reviews.id, reviewId))
      .limit(1);

    if (!existing) {
      res.status(404).json({ error: 'Review not found.' });
      return;
    }
    if (existing.userId !== user.id && user.role !== 'admin') {
      res.status(403).json({ error: 'You can only delete your own reviews.' });
      return;
    }

    await db.delete(reviews).where(eq(reviews.id, reviewId));
    await db
      .delete(ratings)
      .where(and(eq(ratings.appId, existing.appId), eq(ratings.userId, existing.userId)));

    await recomputeAppRating(existing.appId);
    res.json({ ok: true });
  } catch (error) {
    console.error('Review delete error:', error);
    res.status(500).json({ error: 'Unable to delete review.' });
  }
});

userRouter.post('/reviews/:id/report', async (req: AuthRequest, res) => {
  try {
    const reviewId = Number(req.params.id);
    const [updated] = await db
      .update(reviews)
      .set({ reportedCount: sql`${reviews.reportedCount} + 1` })
      .where(eq(reviews.id, reviewId))
      .returning();

    if (!updated) {
      res.status(404).json({ error: 'Review not found.' });
      return;
    }
    res.json({ ok: true, reportedCount: updated.reportedCount });
  } catch (error) {
    console.error('Report review error:', error);
    res.status(500).json({ error: 'Unable to report review.' });
  }
});
