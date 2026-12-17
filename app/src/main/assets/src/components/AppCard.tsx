import React from 'react';
import { Star } from 'lucide-react';
import type { ApplicationItem } from '../types/store';
import { AppIcon } from './AppIcon';
import { useDownloadManager } from '../hooks/useDownloadManager';

export function formatDownloads(count: number): string {
  if (count >= 1_000_000) return `${(count / 1_000_000).toFixed(1)}M`;
  if (count >= 1_000) return `${(count / 1_000).toFixed(1)}K`;
  return String(count);
}

interface AppCardProps {
  app: ApplicationItem;
  onSelect: (slug: string) => void;
  compact?: boolean;
}

export const AppCard: React.FC<AppCardProps> = ({ app, onSelect, compact = false }) => {
  const { tasks, startDownload } = useDownloadManager();
  const canDirectDownload = Boolean(app.fileAvailable && app.latestVersionId);
  const activeTask = tasks.find(
    (t) => t.appId === app.id && (t.status === 'downloading' || t.status === 'verifying'),
  );

  const handleDirectDownload = (e: React.MouseEvent) => {
    e.stopPropagation();
    if (!canDirectDownload || !app.latestVersionId) {
      onSelect(app.slug);
      return;
    }
    startDownload({
      appId: app.id,
      appName: app.name,
      appSlug: app.slug,
      iconUrl: app.iconUrl,
      versionId: app.latestVersionId,
      versionName: app.latestVersion,
      mirrorCode: 'edge',
      mirrorName: 'SpiderStore Edge Global',
      expectedSha256: app.sha256Checksum || '',
      fileSizeBytes: app.fileSizeBytes || 0,
    });
  };

  return (
    <div
      role="button"
      tabIndex={0}
      onClick={() => onSelect(app.slug)}
      onKeyDown={(e) => {
        if (e.key === 'Enter' || e.key === ' ') {
          e.preventDefault();
          onSelect(app.slug);
        }
      }}
      className={`group cursor-pointer text-left rounded-3xl p-3.5 transition-all duration-200 hover:bg-slate-900/5 dark:hover:bg-white/5 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600 ${
        compact ? 'w-[168px] sm:w-[184px] shrink-0 snap-start' : 'w-full liquid-glass p-4'
      }`}
    >
      <div className="flex items-start justify-between gap-2.5">
        <AppIcon
          src={app.iconUrl}
          alt={app.name}
          className={`${compact ? 'h-20 w-20 rounded-[22px]' : 'h-16 w-16 rounded-[18px]'} shadow-md ring-1 ring-black/5 dark:ring-white/15`}
        />
        {!compact && canDirectDownload && (
          <button
            type="button"
            onClick={handleDirectDownload}
            aria-label={`Install ${app.name}`}
            className="rounded-full px-4 py-1.5 text-xs font-semibold text-white liquid-glass-cta transition-transform active:scale-95 whitespace-nowrap shrink-0 tabular-nums"
          >
            {activeTask ? `${activeTask.progress}%` : 'Install'}
          </button>
        )}
      </div>

      <div className="mt-3 min-w-0">
        <h3 className="font-display text-sm font-medium text-slate-900 dark:text-white truncate group-hover:text-emerald-700 dark:group-hover:text-emerald-400 transition-colors">
          {app.name}
        </h3>
        <p className="mt-0.5 text-xs text-slate-500 dark:text-slate-400 truncate">
          {app.developerName}
        </p>
      </div>

      <div className="mt-1.5 flex items-center justify-between gap-2 text-xs text-slate-600 dark:text-slate-300 tabular-nums">
        <span className="inline-flex items-center gap-0.5">
          {Number(app.ratingAvg || 0).toFixed(1)}
          <Star className="h-3 w-3 fill-amber-400 text-amber-400" />
        </span>
        <span className="text-[11px] text-slate-500 dark:text-slate-400 shrink-0">
          {app.fileSizeLabel || `v${app.latestVersion}`}
        </span>
      </div>
    </div>
  );
};

interface RankedAppRowProps {
  rank: number;
  app: ApplicationItem;
  onSelect: (slug: string) => void;
}

export const RankedAppRow: React.FC<RankedAppRowProps> = ({ rank, app, onSelect }) => {
  const { tasks, startDownload } = useDownloadManager();
  const canDirectDownload = Boolean(app.fileAvailable && app.latestVersionId);
  const activeTask = tasks.find(
    (t) => t.appId === app.id && (t.status === 'downloading' || t.status === 'verifying'),
  );

  const handleDownload = (e: React.MouseEvent) => {
    e.stopPropagation();
    if (!canDirectDownload || !app.latestVersionId) {
      onSelect(app.slug);
      return;
    }
    startDownload({
      appId: app.id,
      appName: app.name,
      appSlug: app.slug,
      iconUrl: app.iconUrl,
      versionId: app.latestVersionId,
      versionName: app.latestVersion,
      mirrorCode: 'edge',
      mirrorName: 'SpiderStore Edge Global',
      expectedSha256: app.sha256Checksum || '',
      fileSizeBytes: app.fileSizeBytes || 0,
    });
  };

  return (
    <div
      role="button"
      tabIndex={0}
      onClick={() => onSelect(app.slug)}
      onKeyDown={(e) => {
        if (e.key === 'Enter' || e.key === ' ') {
          e.preventDefault();
          onSelect(app.slug);
        }
      }}
      className="group cursor-pointer flex items-center justify-between gap-3 rounded-2xl p-3 transition-colors hover:bg-slate-900/5 dark:hover:bg-white/5"
    >
      <div className="flex items-center gap-3.5 min-w-0">
        <span className="w-5 text-center font-display text-sm font-medium text-slate-500 dark:text-slate-400 tabular-nums shrink-0">
          {rank}
        </span>
        <AppIcon
          src={app.iconUrl}
          alt={app.name}
          className="h-14 w-14 rounded-[16px] shadow-sm ring-1 ring-black/5 dark:ring-white/10"
        />
        <div className="min-w-0">
          <h3 className="font-display text-sm font-medium text-slate-900 dark:text-white truncate group-hover:text-emerald-700 dark:group-hover:text-emerald-400 transition-colors">
            {app.name}
          </h3>
          <p className="text-xs text-slate-500 dark:text-slate-400 truncate">
            {app.primaryCategory}
          </p>
          <div className="mt-0.5 flex items-center gap-1.5 text-xs text-slate-500 dark:text-slate-400 tabular-nums truncate">
            <span className="inline-flex items-center gap-0.5 text-slate-700 dark:text-slate-200">
              {Number(app.ratingAvg || 0).toFixed(1)}
              <Star className="h-3 w-3 fill-amber-400 text-amber-400" />
            </span>
            <span aria-hidden="true">·</span>
            <span>{app.fileSizeLabel || formatDownloads(app.downloadCount)}</span>
          </div>
        </div>
      </div>

      <button
        type="button"
        onClick={handleDownload}
        aria-label={`Install ${app.name}`}
        className="rounded-full px-4 py-1.5 text-xs font-semibold text-white liquid-glass-cta transition-transform active:scale-95 whitespace-nowrap shrink-0 tabular-nums"
      >
        {activeTask ? `${activeTask.progress}%` : 'Install'}
      </button>
    </div>
  );
};
