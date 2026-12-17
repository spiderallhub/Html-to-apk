import React, { useCallback, useEffect, useRef, useState } from 'react';
import { Loader2 } from 'lucide-react';
import type { ApplicationItem, CategoryItem } from '../types/store';
import { AppCard } from '../components/AppCard';
import { SearchSpotlight } from '../components/SearchSpotlight';

interface SearchPageProps {
  initialQuery?: string;
  initialCategory?: string;
  initialSort?: string;
  onNavigate: (path: string) => void;
}

export const SearchPage: React.FC<SearchPageProps> = ({
  initialQuery = '',
  initialCategory = 'all',
  initialSort = 'popular',
  onNavigate,
}) => {
  const [query, setQuery] = useState(initialQuery);
  const [category, setCategory] = useState(initialCategory);
  const [sort, setSort] = useState(initialSort);
  const [minRating, setMinRating] = useState('0');
  const [minAndroid, setMinAndroid] = useState('');
  const [verifiedOnly, setVerifiedOnly] = useState(false);

  const [categories, setCategories] = useState<CategoryItem[]>([]);
  const [apps, setApps] = useState<ApplicationItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [loadingMore, setLoadingMore] = useState(false);
  const [hasMore, setHasMore] = useState(false);
  const [offset, setOffset] = useState(0);
  const [error, setError] = useState<string | null>(null);

  const sentinelRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    setQuery(initialQuery);
  }, [initialQuery]);

  useEffect(() => {
    setCategory(initialCategory || 'all');
  }, [initialCategory]);

  useEffect(() => {
    setSort(initialSort || 'popular');
  }, [initialSort]);

  useEffect(() => {
    fetch('/api/home')
      .then((r) => r.json())
      .then((d) => setCategories(d.categories || []))
      .catch(() => {});
  }, []);

  const fetchResults = useCallback(
    async (nextOffset: number, append: boolean) => {
      if (append) setLoadingMore(true);
      else setLoading(true);
      setError(null);

      try {
        const params = new URLSearchParams({
          q: query,
          category,
          sort,
          minRating,
          minAndroid,
          verifiedOnly: String(verifiedOnly),
          limit: '12',
          offset: String(nextOffset),
        });
        const res = await fetch(`/api/apps?${params.toString()}`);
        if (!res.ok) throw new Error('Search request failed.');
        const data = await res.json();
        setApps((prev) => (append ? [...prev, ...(data.apps || [])] : data.apps || []));
        setHasMore(Boolean(data.hasMore));
        setOffset(Number(data.nextOffset || 0));
      } catch (err) {
        setError(err instanceof Error ? err.message : 'Unable to search catalog.');
      } finally {
        setLoading(false);
        setLoadingMore(false);
      }
    },
    [query, category, sort, minRating, minAndroid, verifiedOnly],
  );

  useEffect(() => {
    fetchResults(0, false);
  }, [fetchResults]);

  // Infinite scrolling observer
  useEffect(() => {
    if (!hasMore || loading || loadingMore) return;
    const el = sentinelRef.current;
    if (!el) return;

    const observer = new IntersectionObserver(
      (entries) => {
        if (entries[0]?.isIntersecting) {
          fetchResults(offset, true);
        }
      },
      { rootMargin: '180px' },
    );
    observer.observe(el);
    return () => observer.disconnect();
  }, [hasMore, loading, loadingMore, offset, fetchResults]);

  const activeCategoryObj = categories.find((c) => c.slug === category);

  return (
    <div className="mx-auto max-w-7xl px-4 sm:px-6 pt-6 space-y-8">
      <div className="rounded-[28px] liquid-glass p-6 sm:p-8 space-y-5">
        <div className="flex flex-col md:flex-row md:items-end justify-between gap-4">
          <div>
            <h1 className="font-display text-2xl sm:text-3xl font-bold text-slate-900 dark:text-white">
              {activeCategoryObj ? activeCategoryObj.name : 'Search'}
            </h1>
            {activeCategoryObj?.description && (
              <p className="mt-1 text-sm text-slate-600 dark:text-slate-300">
                {activeCategoryObj.description}
              </p>
            )}
          </div>
          <button
            type="button"
            onClick={() => {
              setQuery('');
              setCategory('all');
              setSort('popular');
              setMinRating('0');
              setMinAndroid('');
              setVerifiedOnly(false);
            }}
            className="text-xs font-medium text-emerald-700 dark:text-emerald-400 hover:underline self-start md:self-auto"
          >
            Reset
          </button>
        </div>

        <SearchSpotlight
          initialQuery={query}
          compact
          onSearchSubmit={(newQ) => setQuery(newQ)}
          onSelectApp={(slug) => onNavigate(`/app/${slug}`)}
        />

        {/* Filters & Sorting */}
        <div className="flex flex-wrap items-center gap-2.5 pt-2 border-t border-slate-900/10 dark:border-white/10">
          <select
            value={category}
            onChange={(e) => setCategory(e.target.value)}
            aria-label="Category filter"
            className="rounded-xl liquid-glass-subtle px-3 py-2 text-xs font-medium text-slate-900 dark:text-white bg-transparent"
          >
            <option value="all" className="bg-slate-900 text-white">Category: All</option>
            {categories.map((c) => (
              <option key={c.id} value={c.slug} className="bg-slate-900 text-white">
                {c.name}
              </option>
            ))}
          </select>

          <select
            value={sort}
            onChange={(e) => setSort(e.target.value)}
            aria-label="Sort results"
            className="rounded-xl liquid-glass-subtle px-3 py-2 text-xs font-medium text-slate-900 dark:text-white bg-transparent"
          >
            <option value="popular" className="bg-slate-900 text-white">Sort: Top Charts</option>
            <option value="updated" className="bg-slate-900 text-white">Sort: Updated</option>
            <option value="rating" className="bg-slate-900 text-white">Sort: Top Rated</option>
            <option value="newest" className="bg-slate-900 text-white">Sort: New</option>
          </select>

          <select
            value={minRating}
            onChange={(e) => setMinRating(e.target.value)}
            aria-label="Minimum rating"
            className="rounded-xl liquid-glass-subtle px-3 py-2 text-xs font-medium text-slate-900 dark:text-white bg-transparent"
          >
            <option value="0" className="bg-slate-900 text-white">Rating: All</option>
            <option value="4" className="bg-slate-900 text-white">Rating: 4.0+</option>
            <option value="4.5" className="bg-slate-900 text-white">Rating: 4.5+</option>
          </select>

          <select
            value={minAndroid}
            onChange={(e) => setMinAndroid(e.target.value)}
            aria-label="Android compatibility"
            className="rounded-xl liquid-glass-subtle px-3 py-2 text-xs font-medium text-slate-900 dark:text-white bg-transparent"
          >
            <option value="" className="bg-slate-900 text-white">Android: Any</option>
            <option value="8.0" className="bg-slate-900 text-white">Android 8.0+</option>
            <option value="9.0" className="bg-slate-900 text-white">Android 9.0+</option>
            <option value="10.0" className="bg-slate-900 text-white">Android 10.0+</option>
            <option value="11.0" className="bg-slate-900 text-white">Android 11.0+</option>
          </select>

          <button
            type="button"
            onClick={() => setVerifiedOnly((v) => !v)}
            className={`rounded-xl px-3.5 py-2 text-xs font-medium transition-colors whitespace-nowrap shrink-0 ${
              verifiedOnly
                ? 'text-white liquid-glass-cta'
                : 'liquid-glass-subtle text-slate-700 dark:text-slate-300'
            }`}
          >
            APK Ready
          </button>
        </div>
      </div>

      {loading && (
        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4 gap-4">
          {[1, 2, 3, 4, 5, 6, 7, 8].map((n) => (
            <div key={n} className="h-44 rounded-3xl liquid-glass animate-pulse" />
          ))}
        </div>
      )}

      {error && !loading && (
        <div className="rounded-3xl liquid-glass p-8 text-center text-sm text-red-500">
          {error}
        </div>
      )}

      {!loading && !error && apps.length === 0 && (
        <div className="rounded-3xl liquid-glass p-12 text-center space-y-3">
          <p className="font-display text-lg font-semibold text-slate-900 dark:text-white">
            No matching applications found
          </p>
          <p className="text-sm text-slate-600 dark:text-slate-400">
            Try clearing filters or searching by a different keyword or Android package identifier.
          </p>
        </div>
      )}

      {!loading && apps.length > 0 && (
        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4 gap-4">
          {apps.map((app) => (
            <AppCard key={app.id} app={app} onSelect={(slug) => onNavigate(`/app/${slug}`)} />
          ))}
        </div>
      )}

      <div ref={sentinelRef} className="py-4 flex justify-center">
        {loadingMore && (
          <div className="inline-flex items-center gap-2 text-xs text-slate-500">
            <Loader2 className="h-4 w-4 animate-spin" />
            Loading more applications...
          </div>
        )}
        {!loadingMore && hasMore && (
          <button
            type="button"
            onClick={() => fetchResults(offset, true)}
            className="rounded-xl px-5 py-2.5 text-xs font-semibold liquid-glass text-slate-900 dark:text-white"
          >
            Load more applications
          </button>
        )}
      </div>
    </div>
  );
};
