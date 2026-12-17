import React, { useEffect, useState } from 'react';
import { ChevronLeft, ChevronRight, Star } from 'lucide-react';
import type { ApplicationItem, HomeDataPayload } from '../types/store';
import { HorizontalShelf } from '../components/HorizontalShelf';
import { AppCard, RankedAppRow, formatDownloads } from '../components/AppCard';
import { AppIcon } from '../components/AppIcon';
import { useDownloadManager } from '../hooks/useDownloadManager';

interface HomePageProps {
  onNavigate: (path: string) => void;
}

export const HomePage: React.FC<HomePageProps> = ({ onNavigate }) => {
  const [data, setData] = useState<HomeDataPayload | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [slideIdx, setSlideIdx] = useState(0);
  const [feedTab, setFeedTab] = useState<'new' | 'updated' | 'editors' | 'recommended'>('new');
  const { tasks, startDownload } = useDownloadManager();

  const loadHome = async () => {
    setLoading(true);
    setError(null);
    try {
      const res = await fetch('/api/home');
      if (!res.ok) throw new Error('Unable to load marketplace catalog.');
      const payload = (await res.json()) as HomeDataPayload;
      setData(payload);
      if (payload.recentlyUpdated.length > 0 && payload.newReleases.length === 0) {
        setFeedTab('updated');
      } else {
        setFeedTab('new');
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Unable to load store.');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadHome();
  }, []);

  const slides = data?.heroBannerEnabled === false ? [] : data?.banners || [];
  useEffect(() => {
    if (slides.length <= 1) return;
    const id = setInterval(() => {
      setSlideIdx((i) => (i + 1) % slides.length);
    }, 6500);
    return () => clearInterval(id);
  }, [slides.length]);

  const activeBanner = slides[slideIdx % Math.max(1, slides.length)] || null;
  const activeBannerTask = activeBanner
    ? tasks.find(
        (t) => t.appId === activeBanner.appId && (t.status === 'downloading' || t.status === 'verifying'),
      )
    : undefined;

  const feedApps: ApplicationItem[] = !data
    ? []
    : feedTab === 'updated'
      ? data.recentlyUpdated
      : feedTab === 'new'
        ? data.newReleases
        : feedTab === 'editors'
          ? data.editorsChoice
          : data.recommended;

  const categoryShelves = data?.categoryShelves || [];

  return (
    <div className="mx-auto max-w-7xl px-4 sm:px-6 pt-4 space-y-10">
      {/* Google Play Store Underline Navigation Strip */}
      <section>
        <div className="flex items-center gap-6 overflow-x-auto border-b border-slate-900/10 dark:border-white/10 no-scrollbar text-sm">
          {[
            { label: 'For you', path: '/' },
            { label: 'Top charts', path: '/search?sort=popular' },
            { label: 'Games', path: '/category/games' },
            { label: 'Categories', path: '/categories' },
          ].map((item, idx) => (
            <button
              key={item.path}
              type="button"
              onClick={() => onNavigate(item.path)}
              className={`pb-2.5 font-medium whitespace-nowrap shrink-0 border-b-2 transition-colors ${
                idx === 0
                  ? 'border-emerald-600 dark:border-emerald-400 text-emerald-700 dark:text-emerald-400'
                  : 'border-transparent text-slate-600 dark:text-slate-300 hover:text-slate-900 dark:hover:text-white'
              }`}
            >
              {item.label}
            </button>
          ))}
        </div>
      </section>

      {loading && (
        <div className="space-y-8">
          <div className="h-[320px] rounded-[28px] liquid-glass animate-pulse" />
          <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
            {[1, 2, 3, 4, 5, 6].map((n) => (
              <div key={n} className="h-20 rounded-2xl liquid-glass animate-pulse" />
            ))}
          </div>
        </div>
      )}

      {error && !loading && (
        <div className="rounded-3xl liquid-glass p-8 text-center space-y-3">
          <p className="text-sm text-red-500 font-medium">{error}</p>
          <button
            type="button"
            onClick={loadHome}
            className="rounded-full px-5 py-2 text-xs font-semibold text-white liquid-glass-cta"
          >
            Retry
          </button>
        </div>
      )}

      {data && !loading && (
        <>
          {/* Hero Editorial Feature Banner (Admin ON/OFF controlled) */}
          {activeBanner && (
            <section className="relative rounded-[28px] overflow-hidden liquid-glass min-h-[290px] sm:min-h-[340px]">
              <img
                src={activeBanner.bannerUrl}
                alt={activeBanner.title}
                referrerPolicy="no-referrer"
                className="absolute inset-0 h-full w-full object-cover"
              />
              <div className="absolute inset-0 bg-gradient-to-t from-black/90 via-black/45 to-black/15" />

              <div className="relative z-10 h-full min-h-[290px] sm:min-h-[340px] p-6 sm:p-9 flex flex-col justify-between">
                <div className="flex items-center justify-between">
                  <span className="text-xs font-medium text-emerald-300">
                    {activeBanner.primaryCategory}
                  </span>
                  {slides.length > 1 && (
                    <div className="flex items-center gap-2">
                      <div className="hidden sm:flex items-center gap-1.5 mr-2">
                        {slides.map((s, idx) => (
                          <button
                            key={s.id}
                            type="button"
                            aria-label={`Slide ${idx + 1}`}
                            onClick={() => setSlideIdx(idx)}
                            className={`h-1.5 rounded-full transition-all ${
                              idx === slideIdx % slides.length
                                ? 'w-5 bg-white'
                                : 'w-1.5 bg-white/40 hover:bg-white/70'
                            }`}
                          />
                        ))}
                      </div>
                      <button
                        type="button"
                        aria-label="Previous featured slide"
                        onClick={() => setSlideIdx((i) => (i - 1 + slides.length) % slides.length)}
                        className="h-9 w-9 rounded-full bg-black/45 backdrop-blur-md border border-white/15 flex items-center justify-center text-white hover:bg-black/65"
                      >
                        <ChevronLeft className="h-4 w-4" />
                      </button>
                      <button
                        type="button"
                        aria-label="Next featured slide"
                        onClick={() => setSlideIdx((i) => (i + 1) % slides.length)}
                        className="h-9 w-9 rounded-full bg-black/45 backdrop-blur-md border border-white/15 flex items-center justify-center text-white hover:bg-black/65"
                      >
                        <ChevronRight className="h-4 w-4" />
                      </button>
                    </div>
                  )}
                </div>

                <div className="flex flex-col md:flex-row md:items-end justify-between gap-6 pt-16">
                  <div className="flex items-start gap-4 max-w-2xl">
                    {activeBanner.appIcon && (
                      <AppIcon
                        src={activeBanner.appIcon}
                        alt={activeBanner.appName}
                        className="h-16 w-16 sm:h-20 sm:w-20 rounded-[22px] shadow-2xl ring-1 ring-white/25"
                      />
                    )}
                    <div className="min-w-0 space-y-1.5">
                      <h1 className="font-display text-2xl sm:text-4xl font-bold text-white tracking-tight [text-wrap:balance]">
                        {activeBanner.title}
                      </h1>
                      <p className="text-xs sm:text-sm text-slate-200 line-clamp-2">
                        {activeBanner.subtitle}
                      </p>
                      <div className="flex items-center gap-2 text-xs text-slate-300 tabular-nums pt-0.5">
                        <span className="inline-flex items-center gap-1 text-white font-semibold">
                          {Number(activeBanner.ratingAvg).toFixed(1)}
                          <Star className="h-3.5 w-3.5 fill-amber-400 text-amber-400" />
                        </span>
                        <span>·</span>
                        <span>{formatDownloads(activeBanner.downloadCount)}</span>
                        <span>·</span>
                        <span>v{activeBanner.latestVersion}</span>
                        {activeBanner.fileSizeLabel && (
                          <>
                            <span>·</span>
                            <span>{activeBanner.fileSizeLabel}</span>
                          </>
                        )}
                      </div>
                    </div>
                  </div>

                  <div className="flex items-center gap-2.5 shrink-0">
                    {activeBanner.fileAvailable && activeBanner.latestVersionId && (
                      <button
                        type="button"
                        onClick={() =>
                          startDownload({
                            appId: activeBanner.appId,
                            appName: activeBanner.appName,
                            appSlug: activeBanner.appSlug,
                            iconUrl: activeBanner.appIcon || '',
                            versionId: activeBanner.latestVersionId!,
                            versionName: activeBanner.latestVersion,
                            mirrorCode: 'edge',
                            mirrorName: 'SpiderStore Edge Global',
                            expectedSha256: activeBanner.sha256Checksum || '',
                            fileSizeBytes: activeBanner.fileSizeBytes || 0,
                          })
                        }
                        className="rounded-full px-6 py-2.5 text-xs sm:text-sm font-semibold text-white liquid-glass-cta whitespace-nowrap tabular-nums"
                      >
                        {activeBannerTask ? `${activeBannerTask.progress}%` : 'Install'}
                      </button>
                    )}
                    <button
                      type="button"
                      onClick={() => onNavigate(`/app/${activeBanner.appSlug}`)}
                      className="rounded-full px-5 py-2.5 text-xs sm:text-sm font-medium bg-white/15 backdrop-blur-md border border-white/20 text-white hover:bg-white/25 whitespace-nowrap"
                    >
                      Details
                    </button>
                  </div>
                </div>
              </div>
            </section>
          )}

          {/* Top Charts (Google Play Store 3-Column Leaderboard) */}
          {data.topDownloaded.length > 0 && (
            <section className="space-y-3">
              <div className="flex items-center justify-between">
                <h2 className="font-display text-lg sm:text-xl font-semibold text-slate-900 dark:text-white">
                  Top charts
                </h2>
                <button
                  type="button"
                  onClick={() => onNavigate('/search?sort=popular')}
                  className="text-xs font-medium text-emerald-700 dark:text-emerald-400 hover:underline"
                >
                  See more
                </button>
              </div>
              <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-2">
                {data.topDownloaded.slice(0, 6).map((app, index) => (
                  <RankedAppRow
                    key={app.id}
                    rank={index + 1}
                    app={app}
                    onSelect={(slug) => onNavigate(`/app/${slug}`)}
                  />
                ))}
              </div>
            </section>
          )}

          {/* Category-by-Category App Shelves (Line by Line) */}
          {categoryShelves.map((shelf) => (
            <HorizontalShelf
              key={shelf.id}
              title={shelf.name}
              apps={shelf.apps}
              onSelectApp={(slug) => onNavigate(`/app/${slug}`)}
              onViewAll={() => onNavigate(`/category/${shelf.slug}`)}
            />
          ))}

          {/* Popular Games Shelf */}
          <HorizontalShelf
            title="Popular games"
            apps={data.popularGames}
            onSelectApp={(slug) => onNavigate(`/app/${slug}`)}
            onViewAll={() => onNavigate('/category/games')}
          />

          {/* Trending Apps Shelf */}
          <HorizontalShelf
            title="Trending"
            apps={data.trending}
            onSelectApp={(slug) => onNavigate(`/app/${slug}`)}
            onViewAll={() => onNavigate('/search?sort=popular')}
          />

          {/* Tabbed Feed */}
          <section className="space-y-4">
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
              <h2 className="font-display text-lg sm:text-xl font-semibold text-slate-900 dark:text-white">
                Discover
              </h2>
              <div className="flex items-center gap-1.5 overflow-x-auto no-scrollbar">
                {[
                  { id: 'new', label: 'New' },
                  { id: 'updated', label: 'Updated' },
                  { id: 'editors', label: "Editor's Choice" },
                  { id: 'recommended', label: 'Recommended' },
                ].map((t) => (
                  <button
                    key={t.id}
                    type="button"
                    onClick={() => setFeedTab(t.id as typeof feedTab)}
                    className={`px-4 py-1.5 rounded-full text-xs font-medium whitespace-nowrap shrink-0 transition-colors ${
                      feedTab === t.id
                        ? 'text-white liquid-glass-cta'
                        : 'liquid-glass-subtle text-slate-700 dark:text-slate-300'
                    }`}
                  >
                    {t.label}
                  </button>
                ))}
              </div>
            </div>

            {feedApps.length > 0 ? (
              <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
                {feedApps.slice(0, 8).map((app) => (
                  <AppCard
                    key={app.id}
                    app={app}
                    onSelect={(slug) => onNavigate(`/app/${slug}`)}
                  />
                ))}
              </div>
            ) : (
              <div className="rounded-3xl liquid-glass p-8 text-center text-xs text-slate-500 dark:text-slate-400">
                No applications in this tab yet.
              </div>
            )}
          </section>
        </>
      )}
    </div>
  );
};
