import React, { useCallback, useEffect, useState } from 'react';
import {
  AlertTriangle,
  Flag,
  Star,
  Trash2,
  X,
} from 'lucide-react';
import type {
  ApplicationItem,
  AppVersionItem,
  CategoryItem,
  DeveloperItem,
  ReviewItem,
  ScreenshotItem,
  UserSessionData,
} from '../types/store';
import { AppIcon } from '../components/AppIcon';
import { formatDownloads } from '../components/AppCard';
import { HorizontalShelf } from '../components/HorizontalShelf';
import { useDownloadManager } from '../hooks/useDownloadManager';
import { authFetch } from '../lib/firebase';

interface AppDetailPayload {
  app: ApplicationItem;
  developer: DeveloperItem | null;
  versions: AppVersionItem[];
  screenshots: ScreenshotItem[];
  categories: CategoryItem[];
  reviews: ReviewItem[];
  ratingBreakdown: Record<'1' | '2' | '3' | '4' | '5', number>;
  similar: ApplicationItem[];
}

interface AppDetailPageProps {
  slug: string;
  session: UserSessionData | null;
  compareSlugs: string[];
  onToggleCompare: (slug: string) => void;
  onNavigate: (path: string) => void;
}

export const AppDetailPage: React.FC<AppDetailPageProps> = ({
  slug,
  session,
  compareSlugs,
  onToggleCompare,
  onNavigate,
}) => {
  const [detail, setDetail] = useState<AppDetailPayload | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [selectedMirror, setSelectedMirror] = useState('edge');
  const [lightboxUrl, setLightboxUrl] = useState<string | null>(null);
  const [savedState, setSavedState] = useState({ saved: false, wishlist: false });
  const [actionToast, setActionToast] = useState<string | null>(null);

  const [reviewRating, setReviewRating] = useState(5);
  const [reviewTitle, setReviewTitle] = useState('');
  const [reviewBody, setReviewBody] = useState('');
  const [submittingReview, setSubmittingReview] = useState(false);

  const { tasks, startDownload } = useDownloadManager();

  const loadDetail = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const res = await fetch(`/api/apps/${encodeURIComponent(slug)}`);
      if (!res.ok) {
        const err = await res.json().catch(() => ({}));
        throw new Error(err.error || 'Application not found.');
      }
      const payload = (await res.json()) as AppDetailPayload;
      setDetail(payload);

      document.title = `${payload.app.name} v${payload.app.latestVersion} APK – SpiderStore`;
      const existingReview = session
        ? payload.reviews.find((r) => r.userId === session.user.id)
        : undefined;
      if (existingReview) {
        setReviewRating(existingReview.rating);
        setReviewTitle(existingReview.title);
        setReviewBody(existingReview.body);
      } else {
        setReviewRating(5);
        setReviewTitle('');
        setReviewBody('');
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Unable to load application.');
    } finally {
      setLoading(false);
    }
  }, [slug, session]);

  useEffect(() => {
    loadDetail();
    return () => {
      document.title = 'SpiderStore – Verified Android APK Marketplace';
    };
  }, [loadDetail]);

  useEffect(() => {
    if (!session || !detail) return;
    authFetch('/api/me/library')
      .then((r) => r.json())
      .then((lib) => {
        const isSaved = (lib.saved || []).some((x: { app: ApplicationItem }) => x.app.id === detail.app.id);
        const isWish = (lib.wishlist || []).some((x: { app: ApplicationItem }) => x.app.id === detail.app.id);
        setSavedState({ saved: isSaved, wishlist: isWish });
      })
      .catch(() => {});
  }, [session, detail]);

  const showNotice = (msg: string) => {
    setActionToast(msg);
    setTimeout(() => setActionToast(null), 3200);
  };

  const handleWishlist = async (listType: 'saved' | 'wishlist') => {
    if (!session) {
      onNavigate('/account');
      return;
    }
    if (!detail) return;
    try {
      const res = await authFetch(`/api/apps/${detail.app.id}/wishlist`, {
        method: 'POST',
        body: JSON.stringify({ listType }),
      });
      const json = await res.json();
      if (!res.ok) throw new Error(json.error);
      setSavedState((prev) => ({ ...prev, [listType]: json.active }));
      showNotice(json.active ? `Added to ${listType}` : `Removed from ${listType}`);
    } catch (err) {
      showNotice(err instanceof Error ? err.message : 'Action failed');
    }
  };

  const handleSubmitReview = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!session) {
      onNavigate('/account');
      return;
    }
    if (!detail) return;
    setSubmittingReview(true);
    try {
      const res = await authFetch(`/api/apps/${detail.app.id}/reviews`, {
        method: 'POST',
        body: JSON.stringify({
          rating: reviewRating,
          title: reviewTitle,
          body: reviewBody,
        }),
      });
      const json = await res.json();
      if (!res.ok) throw new Error(json.error || 'Unable to submit review.');
      showNotice('Review saved.');
      await loadDetail();
    } catch (err) {
      showNotice(err instanceof Error ? err.message : 'Failed to save review.');
    } finally {
      setSubmittingReview(false);
    }
  };

  const handleDeleteReview = async (reviewId: number) => {
    try {
      const res = await authFetch(`/api/reviews/${reviewId}`, { method: 'DELETE' });
      if (!res.ok) throw new Error('Unable to delete review.');
      showNotice('Review removed.');
      await loadDetail();
    } catch (err) {
      showNotice(err instanceof Error ? err.message : 'Delete failed.');
    }
  };

  const handleReportReview = async (reviewId: number) => {
    if (!session) {
      onNavigate('/account');
      return;
    }
    try {
      const res = await authFetch(`/api/reviews/${reviewId}/report`, { method: 'POST' });
      if (res.ok) {
        showNotice('Review reported.');
        await loadDetail();
      }
    } catch {
      showNotice('Unable to report review.');
    }
  };

  if (loading) {
    return (
      <div className="mx-auto max-w-6xl px-4 sm:px-6 pt-8 space-y-6">
        <div className="h-52 rounded-[28px] liquid-glass animate-pulse" />
        <div className="h-64 rounded-[28px] liquid-glass animate-pulse" />
      </div>
    );
  }

  if (error || !detail) {
    return (
      <div className="mx-auto max-w-4xl px-4 sm:px-6 pt-12">
        <div className="rounded-3xl liquid-glass p-10 text-center space-y-4">
          <p className="font-display text-xl font-bold text-slate-900 dark:text-white">
            {error || 'Application unavailable'}
          </p>
          <button
            type="button"
            onClick={() => onNavigate('/')}
            className="rounded-xl px-5 py-2.5 text-xs font-semibold text-white liquid-glass-cta"
          >
            Back to Store
          </button>
        </div>
      </div>
    );
  }

  const { app, developer, versions, screenshots, categories, reviews, ratingBreakdown, similar } = detail;
  const latestVersion = versions.find((v) => v.isLatest) || versions[0] || null;
  const olderVersions = versions.filter((v) => (latestVersion ? v.id !== latestVersion.id : !v.isLatest));
  const hasDownloadableApk = Boolean(latestVersion && latestVersion.fileAvailable);
  const activeMirror =
    (latestVersion?.mirrors || []).find((m) => m.code === selectedMirror) ||
    latestVersion?.mirrors?.[0] || {
      name: 'SpiderStore Edge Global',
      region: 'Anycast CDN',
      code: 'edge',
      status: 'online',
    };

  const totalReviewCount = Math.max(1, reviews.length);
  const isCompared = compareSlugs.includes(app.slug);
  const activeDownload = tasks.find(
    (t) =>
      t.appId === app.id &&
      (t.status === 'downloading' || t.status === 'verifying'),
  );

  const schemaJson = JSON.stringify({
    '@context': 'https://schema.org',
    '@type': 'SoftwareApplication',
    name: app.name,
    operatingSystem: 'Android',
    applicationCategory: app.primaryCategory,
    softwareVersion: app.latestVersion,
    aggregateRating:
      app.ratingCount > 0
        ? {
            '@type': 'AggregateRating',
            ratingValue: app.ratingAvg,
            ratingCount: app.ratingCount,
          }
        : undefined,
  });

  const triggerDownload = (ver: AppVersionItem) => {
    if (!ver.fileAvailable) return;
    startDownload({
      appId: app.id,
      appName: app.name,
      appSlug: app.slug,
      iconUrl: app.iconUrl,
      versionId: ver.id,
      versionName: ver.versionName,
      mirrorCode: activeMirror.code,
      mirrorName: activeMirror.name,
      expectedSha256: ver.sha256Checksum,
      fileSizeBytes: ver.fileSizeBytes,
    });
  };

  return (
    <div className="mx-auto max-w-6xl px-4 sm:px-6 pt-5 space-y-8">
      <script type="application/ld+json" dangerouslySetInnerHTML={{ __html: schemaJson }} />

      {actionToast && (
        <div className="fixed top-20 right-4 z-50 rounded-2xl liquid-glass px-4 py-2.5 text-xs font-medium text-slate-900 dark:text-white shadow-xl">
          {actionToast}
        </div>
      )}

      {/* Breadcrumbs */}
      <nav aria-label="Breadcrumb" className="flex items-center gap-2 text-xs text-slate-500 dark:text-slate-400">
        <button type="button" onClick={() => onNavigate('/')} className="hover:text-slate-900 dark:hover:text-white">
          Home
        </button>
        <span>/</span>
        <button
          type="button"
          onClick={() => onNavigate(`/category/${categories[0]?.slug || 'utilities'}`)}
          className="hover:text-slate-900 dark:hover:text-white"
        >
          {app.primaryCategory}
        </button>
        <span>/</span>
        <span className="text-slate-900 dark:text-slate-200 truncate">{app.name}</span>
      </nav>

      {/* Google Play Store Style App Header */}
      <section className="rounded-[28px] liquid-glass p-6 sm:p-8 space-y-6">
        <div className="flex flex-col sm:flex-row sm:items-center gap-5">
          <AppIcon
            src={app.iconUrl}
            alt={app.name}
            className="h-20 w-20 sm:h-24 sm:w-24 rounded-[22px] shadow-xl ring-1 ring-black/5 dark:ring-white/15 shrink-0"
          />
          <div className="min-w-0 space-y-1.5">
            <h1 className="font-display text-2xl sm:text-3xl font-bold text-slate-900 dark:text-white tracking-tight">
              {app.name}
            </h1>
            <button
              type="button"
              onClick={() =>
                onNavigate(
                  `/developer/${
                    developer?.id
                      ? developer.id
                      : app.developerId
                        ? app.developerId
                        : encodeURIComponent(app.developerName)
                  }`,
                )
              }
              className="inline-flex items-center gap-2 text-sm font-medium text-emerald-700 dark:text-emerald-400 hover:underline text-left"
            >
              {developer?.avatarUrl && (
                <img
                  src={developer.avatarUrl}
                  alt={app.developerName}
                  referrerPolicy="no-referrer"
                  className="h-5 w-5 rounded-full object-cover"
                />
              )}
              <span>{app.developerName}</span>
            </button>
          </div>
        </div>

        {/* Google Play Store 4-Column Stats Divider Bar */}
        <div className="grid grid-cols-2 sm:grid-cols-4 gap-4 py-3 border-y border-slate-900/10 dark:border-white/10 text-xs tabular-nums text-center sm:text-left">
          <div>
            <p className="inline-flex items-center gap-1 font-semibold text-sm text-slate-900 dark:text-white">
              {Number(app.ratingAvg || 0).toFixed(1)}
              <Star className="h-3.5 w-3.5 fill-amber-400 text-amber-400" />
            </p>
            <p className="text-slate-500 dark:text-slate-400">{app.ratingCount} reviews</p>
          </div>
          <div>
            <p className="font-semibold text-sm text-slate-900 dark:text-white">
              {latestVersion?.fileSizeLabel || '—'}
            </p>
            <p className="text-slate-500 dark:text-slate-400">Size</p>
          </div>
          <div>
            <p className="font-semibold text-sm text-slate-900 dark:text-white">
              {formatDownloads(app.downloadCount)}
            </p>
            <p className="text-slate-500 dark:text-slate-400">Downloads</p>
          </div>
          <div>
            <p className="font-semibold text-sm text-slate-900 dark:text-white">
              v{app.latestVersion}
            </p>
            <p className="text-slate-500 dark:text-slate-400">{app.minAndroid}</p>
          </div>
        </div>

        {/* Play Store Install Row */}
        <div className="flex flex-col sm:flex-row sm:items-center gap-3">
          {hasDownloadableApk && latestVersion ? (
            <button
              type="button"
              onClick={() => triggerDownload(latestVersion)}
              className="sm:min-w-[220px] rounded-full px-8 py-3 text-sm font-semibold text-white liquid-glass-cta transition-transform active:scale-[0.98] whitespace-nowrap tabular-nums"
            >
              {activeDownload
                ? activeDownload.status === 'verifying'
                  ? 'Checking...'
                  : `Downloading ${activeDownload.progress}%`
                : `Install (${latestVersion.fileSizeLabel})`}
            </button>
          ) : (
            <div className="rounded-full px-5 py-2.5 text-xs font-medium liquid-glass-subtle text-amber-600 dark:text-amber-400">
              APK file unavailable — upload APK in Admin Console
            </div>
          )}

          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={() => handleWishlist('saved')}
              className={`rounded-full px-4 py-2 text-xs font-medium transition-colors ${
                savedState.saved
                  ? 'text-white liquid-glass-cta'
                  : 'liquid-glass-subtle text-slate-700 dark:text-slate-200'
              }`}
            >
              {savedState.saved ? 'Saved' : 'Save'}
            </button>

            <button
              type="button"
              onClick={() => handleWishlist('wishlist')}
              className={`rounded-full px-4 py-2 text-xs font-medium transition-colors ${
                savedState.wishlist
                  ? 'text-white liquid-glass-cta'
                  : 'liquid-glass-subtle text-slate-700 dark:text-slate-200'
              }`}
            >
              Wishlist
            </button>

            <button
              type="button"
              onClick={() => onToggleCompare(app.slug)}
              className={`rounded-full px-4 py-2 text-xs font-medium transition-colors ${
                isCompared
                  ? 'text-white liquid-glass-cta'
                  : 'liquid-glass-subtle text-slate-700 dark:text-slate-200'
              }`}
            >
              {isCompared ? 'Comparing' : 'Compare'}
            </button>
          </div>
        </div>

        {latestVersion?.scanStatus === 'flagged' && (
          <div className="rounded-2xl bg-amber-500/10 border border-amber-500/30 px-4 py-3 text-xs text-amber-500 flex items-center gap-2">
            <AlertTriangle className="h-4 w-4 shrink-0" />
            <span>{latestVersion.scanReport}</span>
          </div>
        )}
      </section>

      {/* Screenshots Strip (Right below App Hero like APKPure & Uptodown) */}
      {screenshots.length > 0 && (
        <section className="space-y-3">
          <div className="flex gap-3.5 overflow-x-auto pb-2 no-scrollbar">
            {screenshots.map((shot) => (
              <button
                key={shot.id}
                type="button"
                onClick={() => setLightboxUrl(shot.imageUrl)}
                className="shrink-0 h-56 sm:h-68 rounded-2xl overflow-hidden liquid-glass hover:opacity-95 transition-opacity"
              >
                <img
                  src={shot.imageUrl}
                  alt={shot.caption || app.name}
                  referrerPolicy="no-referrer"
                  className="h-full w-auto max-w-[380px] object-cover"
                />
              </button>
            ))}
          </div>
        </section>
      )}

      {lightboxUrl && (
        <div
          className="fixed inset-0 z-50 bg-black/80 backdrop-blur-md flex items-center justify-center p-4"
          onClick={() => setLightboxUrl(null)}
        >
          <button
            type="button"
            onClick={() => setLightboxUrl(null)}
            aria-label="Close preview"
            className="absolute top-5 right-5 h-10 w-10 rounded-full liquid-glass flex items-center justify-center text-white"
          >
            <X className="h-5 w-5" />
          </button>
          <img
            src={lightboxUrl}
            alt="Screenshot preview"
            className="max-h-[85vh] max-w-full rounded-2xl object-contain"
          />
        </div>
      )}

      {/* About, What's New & Compact APK Technical Info */}
      <section className="grid grid-cols-1 lg:grid-cols-12 gap-6">
        <div className="lg:col-span-7 rounded-[28px] liquid-glass p-6 sm:p-8 space-y-5">
          <div>
            <h2 className="font-display text-lg font-bold text-slate-900 dark:text-white">
              About {app.name}
            </h2>
            <p className="mt-2.5 text-sm leading-relaxed text-slate-700 dark:text-slate-300 whitespace-pre-line">
              {app.description}
            </p>
          </div>

          {app.whatsNew && (
            <div className="pt-4 border-t border-slate-900/10 dark:border-white/10">
              <h3 className="font-display text-sm font-bold text-slate-900 dark:text-white">
                What&apos;s New · v{app.latestVersion}
              </h3>
              <p className="mt-1.5 text-sm leading-relaxed text-slate-600 dark:text-slate-300">
                {app.whatsNew}
              </p>
            </div>
          )}
        </div>

        <div className="lg:col-span-5 rounded-[28px] liquid-glass p-6 space-y-4">
          <h2 className="font-display text-lg font-bold text-slate-900 dark:text-white">
            App Information
          </h2>

          <dl className="grid grid-cols-2 gap-x-4 gap-y-3 text-xs">
            <div>
              <dt className="text-slate-500 dark:text-slate-400">Version</dt>
              <dd className="mt-0.5 font-mono font-semibold text-slate-900 dark:text-white">
                v{app.latestVersion}
              </dd>
            </div>
            <div>
              <dt className="text-slate-500 dark:text-slate-400">APK Size</dt>
              <dd className="mt-0.5 font-mono font-semibold text-slate-900 dark:text-white">
                {latestVersion?.fileSizeLabel || '—'}
              </dd>
            </div>
            <div>
              <dt className="text-slate-500 dark:text-slate-400">Requires Android</dt>
              <dd className="mt-0.5 font-semibold text-slate-900 dark:text-white">
                {app.minAndroid}
              </dd>
            </div>
            <div>
              <dt className="text-slate-500 dark:text-slate-400">Updated</dt>
              <dd className="mt-0.5 font-semibold text-slate-900 dark:text-white tabular-nums">
                {new Date(app.updatedAt).toLocaleDateString()}
              </dd>
            </div>
            <div>
              <dt className="text-slate-500 dark:text-slate-400">Mirror</dt>
              <dd className="mt-0.5">
                <select
                  value={selectedMirror}
                  onChange={(e) => setSelectedMirror(e.target.value)}
                  aria-label="Select download mirror"
                  className="w-full rounded-lg liquid-glass-subtle px-2 py-1 text-xs font-medium text-slate-900 dark:text-white bg-transparent"
                >
                  {(latestVersion?.mirrors || []).map((m) => (
                    <option key={m.code} value={m.code} className="bg-slate-900 text-white">
                      {m.name}
                    </option>
                  ))}
                </select>
              </dd>
            </div>
            <div>
              <dt className="text-slate-500 dark:text-slate-400">Permissions</dt>
              <dd className="mt-0.5 font-semibold text-slate-900 dark:text-white tabular-nums">
                {app.permissions.length} requested
              </dd>
            </div>
          </dl>

          {app.permissions.length > 0 && (
            <div className="pt-2 border-t border-slate-900/10 dark:border-white/10">
              <p className="text-xs text-slate-500 dark:text-slate-400 mb-1.5">Permissions</p>
              <p className="font-mono text-[11px] text-slate-600 dark:text-slate-300 leading-relaxed">
                {app.permissions.join(' · ')}
              </p>
            </div>
          )}
        </div>
      </section>

      {/* Older Versions Archive (shown only when previous versions exist) */}
      {olderVersions.length > 0 && (
        <section className="rounded-[28px] liquid-glass p-6 sm:p-8 space-y-4">
          <h2 className="font-display text-lg font-bold text-slate-900 dark:text-white">
            Older Versions
          </h2>
          <div className="divide-y divide-slate-900/10 dark:divide-white/10">
            {olderVersions.map((ver) => (
              <div
                key={ver.id}
                className="py-3.5 flex flex-col sm:flex-row sm:items-center justify-between gap-3"
              >
                <div className="space-y-0.5 min-w-0">
                  <div className="flex items-center gap-2 text-sm">
                    <span className="font-mono font-bold text-slate-900 dark:text-white">
                      v{ver.versionName}
                    </span>
                  </div>
                  <p className="text-xs text-slate-500 dark:text-slate-400 tabular-nums">
                    {new Date(ver.releaseDate).toLocaleDateString()} · {ver.fileSizeLabel} · {ver.minAndroid}
                  </p>
                </div>

                {ver.fileAvailable && (
                  <button
                    type="button"
                    onClick={() => triggerDownload(ver)}
                    className="rounded-full px-5 py-1.5 text-xs font-semibold text-white liquid-glass-cta whitespace-nowrap shrink-0"
                  >
                    Install
                  </button>
                )}
              </div>
            ))}
          </div>
        </section>
      )}

      {/* Ratings & Reviews */}
      <section className="rounded-[28px] liquid-glass p-6 sm:p-8 space-y-6">
        <div className="grid grid-cols-1 md:grid-cols-12 gap-8 items-start">
          <div className="md:col-span-4 space-y-4">
            <h2 className="font-display text-lg font-bold text-slate-900 dark:text-white">
              Ratings &amp; Reviews
            </h2>
            <div className="flex items-baseline gap-3">
              <span className="font-display text-5xl font-extrabold text-slate-900 dark:text-white tabular-nums">
                {Number(app.ratingAvg || 0).toFixed(1)}
              </span>
              <span className="text-xs text-slate-500 dark:text-slate-400 tabular-nums">
                {app.ratingCount} ratings
              </span>
            </div>

            <div className="space-y-1.5">
              {(['5', '4', '3', '2', '1'] as const).map((star) => {
                const count = ratingBreakdown[star] || 0;
                const pct = Math.round((count / totalReviewCount) * 100);
                return (
                  <div key={star} className="flex items-center gap-2 text-xs tabular-nums">
                    <span className="w-4 text-slate-600 dark:text-slate-400">{star}</span>
                    <Star className="h-3 w-3 fill-amber-400 text-amber-400 shrink-0" />
                    <div className="flex-1 h-2 rounded-full bg-slate-900/10 dark:bg-white/10 overflow-hidden">
                      <div className="h-full bg-blue-500 rounded-full" style={{ width: `${pct}%` }} />
                    </div>
                    <span className="w-8 text-right text-slate-500">{count}</span>
                  </div>
                );
              })}
            </div>
          </div>

          <form onSubmit={handleSubmitReview} className="md:col-span-8 space-y-3.5">
            <div className="flex items-center justify-between">
              <h3 className="font-display text-sm font-bold text-slate-900 dark:text-white">
                {session ? 'Your Review' : 'Sign in to rate'}
              </h3>
              <div className="flex items-center gap-1">
                {[1, 2, 3, 4, 5].map((star) => (
                  <button
                    key={star}
                    type="button"
                    onClick={() => setReviewRating(star)}
                    aria-label={`Rate ${star} stars`}
                    className="p-0.5"
                  >
                    <Star
                      className={`h-5 w-5 transition-colors ${
                        star <= reviewRating
                          ? 'fill-amber-400 text-amber-400'
                          : 'text-slate-400 dark:text-slate-600'
                      }`}
                    />
                  </button>
                ))}
              </div>
            </div>

            <input
              type="text"
              value={reviewTitle}
              onChange={(e) => setReviewTitle(e.target.value)}
              placeholder="Headline (optional)"
              className="w-full rounded-xl liquid-glass-subtle px-4 py-2.5 text-sm text-slate-900 dark:text-white placeholder:text-slate-500 focus:outline-none focus:ring-2 focus:ring-blue-500/50"
            />
            <textarea
              rows={3}
              required
              value={reviewBody}
              onChange={(e) => setReviewBody(e.target.value)}
              placeholder="Share your experience with this APK..."
              className="w-full rounded-xl liquid-glass-subtle px-4 py-3 text-sm text-slate-900 dark:text-white placeholder:text-slate-500 focus:outline-none focus:ring-2 focus:ring-blue-500/50"
            />
            <button
              type="submit"
              disabled={submittingReview}
              className="rounded-xl px-5 py-2.5 text-xs font-semibold text-white liquid-glass-cta disabled:opacity-50"
            >
              {submittingReview ? 'Saving...' : session ? 'Publish Review' : 'Sign In to Review'}
            </button>
          </form>
        </div>

        {reviews.length > 0 && (
          <div className="space-y-4 pt-5 border-t border-slate-900/10 dark:border-white/10">
            {reviews.map((rev) => {
              const isOwn = session?.user.id === rev.userId;
              return (
                <div
                  key={rev.id}
                  className="py-3 border-b last:border-b-0 border-slate-900/10 dark:border-white/10 space-y-1.5"
                >
                  <div className="flex items-start justify-between gap-4">
                    <div className="flex items-center gap-2 text-xs">
                      <span className="font-semibold text-slate-900 dark:text-white">
                        {rev.authorName || 'SpiderStore User'}
                      </span>
                      <span className="text-slate-400">·</span>
                      <span className="inline-flex items-center gap-0.5 text-amber-400 tabular-nums">
                        <Star className="h-3 w-3 fill-amber-400" />
                        {rev.rating}.0
                      </span>
                      <span className="text-slate-400">·</span>
                      <span className="text-slate-500 tabular-nums">
                        {new Date(rev.updatedAt).toLocaleDateString()}
                      </span>
                    </div>

                    <div className="flex items-center gap-2">
                      {isOwn ? (
                        <button
                          type="button"
                          onClick={() => handleDeleteReview(rev.id)}
                          aria-label="Delete review"
                          className="p-1 text-slate-500 hover:text-red-500"
                        >
                          <Trash2 className="h-3.5 w-3.5" />
                        </button>
                      ) : (
                        <button
                          type="button"
                          onClick={() => handleReportReview(rev.id)}
                          className="inline-flex items-center gap-1 text-[11px] text-slate-500 hover:text-amber-500"
                        >
                          <Flag className="h-3 w-3" />
                          Report
                        </button>
                      )}
                    </div>
                  </div>
                  {rev.title && (
                    <p className="text-sm font-semibold text-slate-900 dark:text-white">
                      {rev.title}
                    </p>
                  )}
                  <p className="text-sm text-slate-600 dark:text-slate-300 leading-relaxed">
                    {rev.body}
                  </p>
                </div>
              );
            })}
          </div>
        )}
      </section>

      {similar.length > 0 && (
        <HorizontalShelf
          title="Similar Apps"
          apps={similar}
          onSelectApp={(s) => onNavigate(`/app/${s}`)}
        />
      )}
    </div>
  );
};
