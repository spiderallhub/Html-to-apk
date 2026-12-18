import { Bookmark, BookmarkCheck, Download, ExternalLink, Loader2, Search, Trash2 } from 'lucide-react';
import { useMemo, useState } from 'react';
import type { BuildRecord } from '../types';

interface BuildHistoryTableProps {
  builds: BuildRecord[];
  activeBuildId: string | null;
  downloadingId: string | null;
  savingId: string | null;
  clearingScope: 'unsaved' | 'failed' | null;
  onSelectBuild: (build: BuildRecord) => void;
  onDownloadApk: (build: BuildRecord) => void;
  onToggleSave: (build: BuildRecord) => void;
  onDeleteBuild: (buildId: string) => void;
  onClearScope: (scope: 'unsaved' | 'failed') => void;
}

type StatusFilter = 'all' | 'saved' | 'completed' | 'active' | 'failed';

function formatBytes(bytes?: number | null): string | null {
  if (!bytes || bytes <= 0) return null;
  const mb = bytes / (1024 * 1024);
  return `${mb.toFixed(1)} MB`;
}

export function BuildHistoryTable({
  builds,
  activeBuildId,
  downloadingId,
  savingId,
  clearingScope,
  onSelectBuild,
  onDownloadApk,
  onToggleSave,
  onDeleteBuild,
  onClearScope,
}: BuildHistoryTableProps) {
  const [search, setSearch] = useState('');
  const [statusFilter, setStatusFilter] = useState<StatusFilter>('all');

  const counts = useMemo(() => {
    let saved = 0;
    let unsaved = 0;
    let failedUnsaved = 0;
    for (const b of builds) {
      if (b.saved) saved++;
      else unsaved++;
      if (b.stage === 'failed' && !b.saved) failedUnsaved++;
    }
    return { saved, unsaved, failedUnsaved };
  }, [builds]);

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    return builds.filter((b) => {
      if (statusFilter === 'saved' && !b.saved) return false;
      if (statusFilter === 'completed' && b.stage !== 'completed') return false;
      if (statusFilter === 'failed' && b.stage !== 'failed') return false;
      if (
        statusFilter === 'active' &&
        (b.stage === 'completed' || b.stage === 'failed')
      ) {
        return false;
      }
      if (!q) return true;
      return (
        b.appName.toLowerCase().includes(q) ||
        b.packageId.toLowerCase().includes(q) ||
        b.commitSha.toLowerCase().includes(q) ||
        b.inputType.toLowerCase().includes(q)
      );
    });
  }, [builds, search, statusFilter]);

  function formatTimestamp(iso: string): string {
    try {
      return new Date(iso).toLocaleString(undefined, {
        month: 'short',
        day: 'numeric',
        hour: '2-digit',
        minute: '2-digit',
      });
    } catch {
      return iso;
    }
  }

  return (
    <section
      id="history"
      className="liquid-glass overflow-hidden rounded-2xl"
    >
      <div className="flex flex-wrap items-center justify-between gap-4 border-b border-white/10 px-6 py-4">
        <div>
          <h2 className="text-base font-semibold text-white">
            04. Saved Apps & Build History
          </h2>
          <p className="mt-0.5 text-xs text-slate-400">
            Save completed apps to cache their APK locally, and clear out unsaved or failed builds anytime.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2.5">
          <div className="relative">
            <Search className="pointer-events-none absolute left-3 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-slate-400" />
            <input
              type="text"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Search app, package, SHA..."
              className="liquid-well w-52 rounded-xl py-1.5 pl-8 pr-3 text-xs text-white placeholder-slate-500 focus:border-emerald-400/70 focus:outline-none"
            />
          </div>

          <div className="liquid-segment flex flex-wrap items-center gap-1 rounded-xl p-1">
            {(
              [
                { id: 'all', label: `All (${builds.length})` },
                { id: 'saved', label: `Saved (${counts.saved})` },
                { id: 'completed', label: 'Completed' },
                { id: 'active', label: 'Running' },
                { id: 'failed', label: 'Failed' },
              ] as const
            ).map((f) => (
              <button
                key={f.id}
                type="button"
                onClick={() => setStatusFilter(f.id)}
                className={`rounded-lg px-2.5 py-1 text-xs font-medium tabular-nums transition-all whitespace-nowrap shrink-0 ${
                  statusFilter === f.id
                    ? 'liquid-segment-active text-white'
                    : 'text-slate-400 hover:text-slate-100'
                }`}
              >
                {f.label}
              </button>
            ))}
          </div>

          {counts.failedUnsaved > 0 && (
            <button
              type="button"
              disabled={clearingScope !== null}
              onClick={() => onClearScope('failed')}
              className="liquid-btn-secondary inline-flex items-center gap-1.5 rounded-xl px-3 py-1.5 text-xs font-medium text-red-300 disabled:opacity-50 whitespace-nowrap shrink-0"
            >
              <Trash2 className="h-3.5 w-3.5" />
              <span>{clearingScope === 'failed' ? 'Clearing...' : 'Clear Failed'}</span>
            </button>
          )}

          {counts.unsaved > 0 && (
            <button
              type="button"
              disabled={clearingScope !== null}
              onClick={() => onClearScope('unsaved')}
              className="liquid-btn-secondary inline-flex items-center gap-1.5 rounded-xl px-3 py-1.5 text-xs font-medium text-slate-200 disabled:opacity-50 whitespace-nowrap shrink-0"
            >
              <Trash2 className="h-3.5 w-3.5 text-slate-400" />
              <span>
                {clearingScope === 'unsaved'
                  ? 'Clearing...'
                  : counts.saved > 0
                    ? 'Remove Unsaved'
                    : 'Clear All'}
              </span>
            </button>
          )}
        </div>
      </div>

      {builds.length === 0 ? (
        <div className="px-6 py-12 text-center">
          <p className="text-sm font-medium text-slate-200">No APK builds recorded yet</p>
          <p className="mt-1 text-xs text-slate-400">
            Configure your HTML, Web Bundle, Kotlin, or Android Gradle project above and click Build APK.
          </p>
        </div>
      ) : filtered.length === 0 ? (
        <div className="px-6 py-10 text-center text-xs text-slate-400">
          {statusFilter === 'saved'
            ? 'No apps saved yet. Click Save on any completed build to keep its APK in your vault.'
            : 'No builds match your current search or filter.'}
        </div>
      ) : (
        <div className="overflow-x-auto">
          <table className="w-full border-collapse text-left text-xs">
            <thead>
              <tr className="border-b border-white/10 text-slate-400">
                <th className="px-6 py-3 font-medium">Application</th>
                <th className="px-4 py-3 font-medium">Source Type</th>
                <th className="px-4 py-3 font-medium">Commit</th>
                <th className="px-4 py-3 font-medium">Timestamp</th>
                <th className="px-4 py-3 font-medium">Status</th>
                <th className="px-6 py-3 text-right font-medium">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-white/[0.07]">
              {filtered.map((build) => {
                const isSelected = build.id === activeBuildId;
                const isDownloading = downloadingId === build.id;
                const isSaving = savingId === build.id;
                const sizeText = formatBytes(build.apkSizeBytes);

                let statusLabel = 'Queued';
                let statusColor = 'text-amber-300';
                if (build.stage === 'setup' || build.stage === 'compiling' || build.stage === 'uploading') {
                  statusLabel = 'Compiling';
                  statusColor = 'text-amber-300';
                } else if (build.stage === 'completed') {
                  statusLabel = build.saved ? 'Saved' : 'Completed';
                  statusColor = build.saved ? 'text-sky-300' : 'text-emerald-400';
                } else if (build.stage === 'failed') {
                  statusLabel = 'Failed';
                  statusColor = 'text-red-400';
                }

                return (
                  <tr
                    key={build.id}
                    onClick={() => onSelectBuild(build)}
                    className={`cursor-pointer transition-colors hover:bg-white/[0.05] ${
                      isSelected ? 'bg-white/[0.07]' : ''
                    }`}
                  >
                    <td className="px-6 py-3.5">
                      <div className="flex items-center gap-2 font-medium text-white">
                        <span>{build.appName}</span>
                      </div>
                      <div className="mt-0.5 font-mono text-[11px] text-slate-400">
                        {build.packageId} · v{build.versionName}
                        {sizeText ? ` · ${sizeText}` : ''}
                        {build.localApkCached ? ' · Cached' : ''}
                      </div>
                    </td>
                    <td className="px-4 py-3.5 text-slate-300">{build.inputType}</td>
                    <td className="px-4 py-3.5 font-mono tabular-nums text-slate-400">
                      {build.commitSha.slice(0, 7)}
                    </td>
                    <td className="px-4 py-3.5 tabular-nums text-slate-400 whitespace-nowrap">
                      {formatTimestamp(build.createdAt)}
                    </td>
                    <td className="px-4 py-3.5">
                      <span className={`font-medium ${statusColor}`}>{statusLabel}</span>
                    </td>
                    <td
                      className="px-6 py-3.5 text-right"
                      onClick={(e) => e.stopPropagation()}
                    >
                      <div className="inline-flex items-center justify-end gap-2">
                        {build.stage === 'completed' && (
                          <button
                            type="button"
                            disabled={isSaving}
                            onClick={() => onToggleSave(build)}
                            className={`inline-flex items-center gap-1 rounded-lg px-2.5 py-1 text-[11px] font-medium transition-all whitespace-nowrap shrink-0 ${
                              build.saved
                                ? 'liquid-segment-active text-sky-300'
                                : 'liquid-btn-secondary text-slate-200'
                            }`}
                          >
                            {isSaving ? (
                              <Loader2 className="h-3 w-3 animate-spin" />
                            ) : build.saved ? (
                              <BookmarkCheck className="h-3 w-3 text-sky-300" />
                            ) : (
                              <Bookmark className="h-3 w-3" />
                            )}
                            <span>{build.saved ? 'Saved' : 'Save'}</span>
                          </button>
                        )}

                        {build.runUrl && (
                          <a
                            href={build.runUrl}
                            target="_blank"
                            rel="noopener noreferrer"
                            className="liquid-btn-secondary inline-flex items-center gap-1 rounded-lg px-2.5 py-1 text-[11px] font-medium text-slate-200 whitespace-nowrap shrink-0"
                          >
                            <span>Run</span>
                            <ExternalLink className="h-3 w-3" />
                          </a>
                        )}

                        {build.stage === 'completed' && (build.runId || build.localApkCached) && (
                          <button
                            type="button"
                            disabled={isDownloading}
                            onClick={() => onDownloadApk(build)}
                            className="liquid-btn-primary inline-flex items-center gap-1 rounded-lg px-2.5 py-1 text-[11px] font-semibold text-slate-950 disabled:opacity-60 whitespace-nowrap shrink-0"
                          >
                            {isDownloading ? (
                              <Loader2 className="h-3 w-3 animate-spin" />
                            ) : (
                              <Download className="h-3 w-3" />
                            )}
                            <span>Download .apk</span>
                          </button>
                        )}

                        <button
                          type="button"
                          onClick={() => onDeleteBuild(build.id)}
                          className="rounded-lg p-1.5 text-slate-400 transition-colors hover:bg-white/10 hover:text-red-400"
                          aria-label={`Delete ${build.appName} from history`}
                        >
                          <Trash2 className="h-3.5 w-3.5" />
                        </button>
                      </div>
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      )}
    </section>
  );
}
