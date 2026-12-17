import React, { useEffect, useState } from 'react';
import { Globe, Mail } from 'lucide-react';
import type { ApplicationItem, DeveloperItem } from '../types/store';
import { AppCard, formatDownloads } from '../components/AppCard';

interface DeveloperProfilePageProps {
  developerRef: string;
  onNavigate: (path: string) => void;
}

export const DeveloperProfilePage: React.FC<DeveloperProfilePageProps> = ({
  developerRef,
  onNavigate,
}) => {
  const [developer, setDeveloper] = useState<DeveloperItem | null>(null);
  const [apps, setApps] = useState<ApplicationItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    setLoading(true);
    setError(null);
    fetch(`/api/developers/${encodeURIComponent(developerRef)}`)
      .then(async (res) => {
        if (!res.ok) {
          const data = await res.json().catch(() => ({}));
          throw new Error(data.error || 'Developer profile not found.');
        }
        return res.json();
      })
      .then((data) => {
        if (!active) return;
        setDeveloper(data.developer);
        setApps(data.apps || []);
        if (data.developer?.studioName) {
          document.title = `${data.developer.studioName} – Apps on SpiderStore`;
        }
      })
      .catch((err) => {
        if (!active) return;
        setError(err instanceof Error ? err.message : 'Unable to load developer.');
      })
      .finally(() => {
        if (active) setLoading(false);
      });

    return () => {
      active = false;
      document.title = 'SpiderStore – Verified Android APK Marketplace';
    };
  }, [developerRef]);

  if (loading) {
    return (
      <div className="mx-auto max-w-6xl px-4 sm:px-6 pt-8 space-y-6">
        <div className="h-44 rounded-[28px] liquid-glass animate-pulse" />
        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
          {[1, 2, 3, 4].map((n) => (
            <div key={n} className="h-32 rounded-2xl liquid-glass animate-pulse" />
          ))}
        </div>
      </div>
    );
  }

  if (error || !developer) {
    return (
      <div className="mx-auto max-w-3xl px-4 pt-12">
        <div className="rounded-[28px] liquid-glass p-10 text-center space-y-4">
          <p className="font-display text-xl font-bold text-slate-900 dark:text-white">
            {error || 'Developer not found'}
          </p>
          <button
            type="button"
            onClick={() => onNavigate('/')}
            className="rounded-full px-5 py-2 text-xs font-semibold text-white liquid-glass-cta"
          >
            Back to Store
          </button>
        </div>
      </div>
    );
  }

  const totalDownloads = apps.reduce((sum, a) => sum + (a.downloadCount || 0), 0);
  const initials = developer.studioName
    .split(/\s+/)
    .slice(0, 2)
    .map((w) => w[0]?.toUpperCase() || '')
    .join('');

  return (
    <div className="mx-auto max-w-6xl px-4 sm:px-6 pt-6 space-y-8">
      <nav aria-label="Breadcrumb" className="flex items-center gap-2 text-xs text-slate-500 dark:text-slate-400">
        <button type="button" onClick={() => onNavigate('/')} className="hover:text-slate-900 dark:hover:text-white">
          Home
        </button>
        <span>/</span>
        <span className="text-slate-900 dark:text-slate-200 truncate">{developer.studioName}</span>
      </nav>

      <section className="rounded-[28px] liquid-glass p-6 sm:p-8 flex flex-col sm:flex-row sm:items-center justify-between gap-6">
        <div className="flex items-center gap-5 min-w-0">
          {developer.avatarUrl ? (
            <img
              src={developer.avatarUrl}
              alt={developer.studioName}
              referrerPolicy="no-referrer"
              className="h-20 w-20 sm:h-24 sm:w-24 rounded-full object-cover shadow-lg ring-2 ring-emerald-500/30 shrink-0"
            />
          ) : (
            <div className="h-20 w-20 sm:h-24 sm:w-24 rounded-full liquid-glass-cta flex items-center justify-center text-white font-display text-2xl font-bold shrink-0">
              {initials || 'D'}
            </div>
          )}

          <div className="min-w-0 space-y-1.5">
            <h1 className="font-display text-2xl sm:text-3xl font-bold text-slate-900 dark:text-white truncate">
              {developer.studioName}
            </h1>
            {developer.bio && (
              <p className="text-sm text-slate-600 dark:text-slate-300 max-w-2xl">
                {developer.bio}
              </p>
            )}
            <div className="flex flex-wrap items-center gap-4 pt-1 text-xs text-slate-500 dark:text-slate-400">
              <span>{apps.length} {apps.length === 1 ? 'app' : 'apps'}</span>
              <span>·</span>
              <span>{formatDownloads(totalDownloads)} total downloads</span>
              {developer.website && (
                <>
                  <span>·</span>
                  <a
                    href={developer.website}
                    target="_blank"
                    rel="noreferrer"
                    className="inline-flex items-center gap-1 text-emerald-700 dark:text-emerald-400 hover:underline"
                  >
                    <Globe className="h-3.5 w-3.5" />
                    Website
                  </a>
                </>
              )}
              {developer.supportEmail && (
                <>
                  <span>·</span>
                  <a
                    href={`mailto:${developer.supportEmail}`}
                    className="inline-flex items-center gap-1 text-emerald-700 dark:text-emerald-400 hover:underline"
                  >
                    <Mail className="h-3.5 w-3.5" />
                    {developer.supportEmail}
                  </a>
                </>
              )}
            </div>
          </div>
        </div>
      </section>

      <section className="space-y-4">
        <h2 className="font-display text-lg sm:text-xl font-semibold text-slate-900 dark:text-white">
          Apps by {developer.studioName}
        </h2>
        {apps.length === 0 ? (
          <div className="rounded-3xl liquid-glass p-8 text-center text-sm text-slate-500">
            No published apps from this developer yet.
          </div>
        ) : (
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
            {apps.map((app) => (
              <AppCard key={app.id} app={app} onSelect={(slug) => onNavigate(`/app/${slug}`)} />
            ))}
          </div>
        )}
      </section>
    </div>
  );
};
