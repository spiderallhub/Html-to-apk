import React, { useEffect, useState } from 'react';
import { Star, X } from 'lucide-react';
import type { ApplicationItem, AppVersionItem } from '../types/store';
import { AppIcon } from '../components/AppIcon';
import { formatDownloads } from '../components/AppCard';

interface CompareItem extends ApplicationItem {
  latestApk: AppVersionItem | null;
}

interface ComparePageProps {
  compareSlugs: string[];
  onToggleCompare: (slug: string) => void;
  onNavigate: (path: string) => void;
}

export const ComparePage: React.FC<ComparePageProps> = ({
  compareSlugs,
  onToggleCompare,
  onNavigate,
}) => {
  const [items, setItems] = useState<CompareItem[]>([]);
  const [catalog, setCatalog] = useState<ApplicationItem[]>([]);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    fetch('/api/apps?limit=30')
      .then((r) => r.json())
      .then((d) => {
        const list = (d.apps || []) as ApplicationItem[];
        setCatalog(list);
        if (compareSlugs.length === 0 && list.length > 0) {
          list.slice(0, 2).forEach((app) => onToggleCompare(app.slug));
        }
      })
      .catch(() => {});
  }, []);

  useEffect(() => {
    if (compareSlugs.length === 0) {
      setItems([]);
      return;
    }
    setLoading(true);
    fetch(`/api/apps/compare?slugs=${encodeURIComponent(compareSlugs.join(','))}`)
      .then((r) => r.json())
      .then((d) => setItems(d.items || []))
      .catch(() => {})
      .finally(() => setLoading(false));
  }, [compareSlugs]);

  const availableToAdd = catalog.filter((a) => !compareSlugs.includes(a.slug));

  return (
    <div className="mx-auto max-w-7xl px-4 sm:px-6 pt-6 space-y-8">
      <div className="rounded-[28px] liquid-glass p-6 sm:p-8 flex flex-col md:flex-row md:items-center justify-between gap-4">
        <div>
          <h1 className="font-display text-2xl sm:text-3xl font-bold text-slate-900 dark:text-white">
            Compare Apps
          </h1>
          <p className="mt-1 text-sm text-slate-600 dark:text-slate-300">
            Side-by-side versions, APK file sizes, permissions, and ratings.
          </p>
        </div>

        {compareSlugs.length < 4 && availableToAdd.length > 0 && (
          <div className="flex items-center gap-2">
            <select
              value=""
              onChange={(e) => {
                if (e.target.value) onToggleCompare(e.target.value);
              }}
              aria-label="Add app to comparison"
              className="rounded-xl liquid-glass-subtle px-3.5 py-2 text-xs font-medium text-slate-900 dark:text-white bg-transparent"
            >
              <option value="" className="bg-slate-900 text-white">
                Add application to compare...
              </option>
              {availableToAdd.map((a) => (
                <option key={a.id} value={a.slug} className="bg-slate-900 text-white">
                  {a.name} ({a.primaryCategory})
                </option>
              ))}
            </select>
          </div>
        )}
      </div>

      {loading && <div className="h-64 rounded-[28px] liquid-glass animate-pulse" />}

      {!loading && items.length === 0 && (
        <div className="rounded-[28px] liquid-glass p-12 text-center space-y-3">
          <p className="font-display text-lg font-semibold text-slate-900 dark:text-white">
            Select up to 4 applications to compare
          </p>
          <p className="text-sm text-slate-600 dark:text-slate-400">
            Use the dropdown above or click &ldquo;Compare&rdquo; on any application page.
          </p>
        </div>
      )}

      {!loading && items.length > 0 && (
        <div className="rounded-[28px] liquid-glass p-6 overflow-x-auto">
          <table className="w-full text-left text-xs">
            <thead>
              <tr className="border-b border-slate-900/10 dark:border-white/10">
                <th className="py-4 pr-4 font-medium text-slate-500 w-40">Specification</th>
                {items.map((app) => (
                  <th key={app.id} className="py-4 px-4 min-w-[200px]">
                    <div className="flex items-start justify-between gap-2">
                      <button
                        type="button"
                        onClick={() => onNavigate(`/app/${app.slug}`)}
                        className="flex items-center gap-3 text-left group"
                      >
                        <AppIcon src={app.iconUrl} alt={app.name} className="h-11 w-11 rounded-xl" />
                        <div>
                          <p className="font-display text-sm font-bold text-slate-900 dark:text-white group-hover:text-blue-500">
                            {app.name}
                          </p>
                          <p className="text-[11px] font-normal text-slate-500">{app.developerName}</p>
                        </div>
                      </button>
                      <button
                        type="button"
                        onClick={() => onToggleCompare(app.slug)}
                        aria-label={`Remove ${app.name}`}
                        className="p-1 text-slate-400 hover:text-red-500"
                      >
                        <X className="h-4 w-4" />
                      </button>
                    </div>
                  </th>
                ))}
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-900/10 dark:divide-white/10 tabular-nums">
              <tr>
                <td className="py-3.5 pr-4 font-medium text-slate-500">Category</td>
                {items.map((app) => (
                  <td key={app.id} className="py-3.5 px-4 text-slate-900 dark:text-slate-100">
                    {app.primaryCategory}
                  </td>
                ))}
              </tr>
              <tr>
                <td className="py-3.5 pr-4 font-medium text-slate-500">Latest Version</td>
                {items.map((app) => (
                  <td key={app.id} className="py-3.5 px-4 font-mono text-slate-900 dark:text-slate-100">
                    v{app.latestVersion}
                  </td>
                ))}
              </tr>
              <tr>
                <td className="py-3.5 pr-4 font-medium text-slate-500">APK File Size</td>
                {items.map((app) => (
                  <td key={app.id} className="py-3.5 px-4 font-mono text-slate-900 dark:text-slate-100">
                    {app.latestApk?.fileSizeLabel || 'N/A'}
                  </td>
                ))}
              </tr>
              <tr>
                <td className="py-3.5 pr-4 font-medium text-slate-500">Compatibility</td>
                {items.map((app) => (
                  <td key={app.id} className="py-3.5 px-4 text-slate-900 dark:text-slate-100">
                    {app.minAndroid}
                  </td>
                ))}
              </tr>
              <tr>
                <td className="py-3.5 pr-4 font-medium text-slate-500">Rating</td>
                {items.map((app) => (
                  <td key={app.id} className="py-3.5 px-4 text-slate-900 dark:text-slate-100">
                    <span className="inline-flex items-center gap-1 font-semibold">
                      <Star className="h-3.5 w-3.5 fill-amber-400 text-amber-400" />
                      {Number(app.ratingAvg || 0).toFixed(2)} ({app.ratingCount})
                    </span>
                  </td>
                ))}
              </tr>
              <tr>
                <td className="py-3.5 pr-4 font-medium text-slate-500">Downloads</td>
                {items.map((app) => (
                  <td key={app.id} className="py-3.5 px-4 text-slate-900 dark:text-slate-100">
                    {formatDownloads(app.downloadCount)}
                  </td>
                ))}
              </tr>
              <tr>
                <td className="py-3.5 pr-4 font-medium text-slate-500">Package ID</td>
                {items.map((app) => (
                  <td key={app.id} className="py-3.5 px-4 font-mono text-[11px] text-slate-700 dark:text-slate-300">
                    {app.packageName}
                  </td>
                ))}
              </tr>
              <tr>
                <td className="py-3.5 pr-4 font-medium text-slate-500">Permissions</td>
                {items.map((app) => (
                  <td key={app.id} className="py-3.5 px-4 font-mono text-[11px] text-slate-600 dark:text-slate-300">
                    {app.permissions.join(', ')}
                  </td>
                ))}
              </tr>
              <tr>
                <td className="py-3.5 pr-4 font-medium text-slate-500">Page</td>
                {items.map((app) => (
                  <td key={app.id} className="py-3.5 px-4">
                    <button
                      type="button"
                      onClick={() => onNavigate(`/app/${app.slug}`)}
                      className="rounded-xl px-3.5 py-1.5 text-xs font-semibold text-white liquid-glass-cta"
                    >
                      Open APK
                    </button>
                  </td>
                ))}
              </tr>
            </tbody>
          </table>
        </div>
      )}
    </div>
  );
};
