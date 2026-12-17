import React from 'react';
import { AlertCircle, CheckCircle2, Loader2, X } from 'lucide-react';
import { useDownloadManager } from '../hooks/useDownloadManager';

function formatBytesShort(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`;
  const kb = bytes / 1024;
  if (kb < 1024) return `${kb.toFixed(1)} KB`;
  return `${(kb / 1024).toFixed(2)} MB`;
}

export const DownloadTray: React.FC = () => {
  const { tasks, cancelDownload, dismissTask, startDownload } = useDownloadManager();

  if (tasks.length === 0) return null;

  return (
    <div className="fixed bottom-20 md:bottom-5 right-4 z-50 w-[min(360px,calc(100vw-2rem))] space-y-2">
      {tasks.map((task) => (
        <div key={task.id} className="rounded-2xl liquid-glass p-3.5 shadow-2xl">
          <div className="flex items-start justify-between gap-2">
            <div className="min-w-0">
              <p className="text-xs font-semibold text-slate-900 dark:text-white truncate">
                {task.appName} v{task.versionName}
              </p>
              <p className="text-[11px] text-slate-500 dark:text-slate-400 truncate">
                {task.mirrorName}
              </p>
            </div>
            <button
              type="button"
              onClick={() =>
                task.status === 'downloading'
                  ? cancelDownload(task.id)
                  : dismissTask(task.id)
              }
              aria-label="Dismiss download"
              className="h-7 w-7 rounded-lg flex items-center justify-center text-slate-500 hover:text-slate-900 dark:hover:text-white shrink-0"
            >
              <X className="h-3.5 w-3.5" />
            </button>
          </div>

          <div className="mt-2.5 h-1.5 w-full overflow-hidden rounded-full bg-slate-900/10 dark:bg-white/10">
            <div
              className={`h-full transition-all duration-150 ${
                task.status === 'failed'
                  ? 'bg-red-500'
                  : task.status === 'completed'
                    ? 'bg-emerald-500'
                    : 'bg-blue-500'
              }`}
              style={{ width: `${task.progress}%` }}
            />
          </div>

          <div className="mt-2 flex items-center justify-between gap-2 text-[11px] tabular-nums">
            {task.status === 'downloading' && (
              <span className="inline-flex items-center gap-1.5 text-slate-600 dark:text-slate-300">
                <Loader2 className="h-3 w-3 animate-spin text-blue-500" />
                {formatBytesShort(task.receivedBytes)} / {formatBytesShort(task.totalBytes)} ({task.progress}%)
              </span>
            )}
            {task.status === 'verifying' && (
              <span className="inline-flex items-center gap-1.5 text-blue-500">
                <Loader2 className="h-3 w-3 animate-spin" />
                Checking package...
              </span>
            )}
            {task.status === 'completed' && (
              <span className="inline-flex items-center gap-1.5 text-emerald-600 dark:text-emerald-400 font-medium">
                <CheckCircle2 className="h-3.5 w-3.5" />
                Ready to install
              </span>
            )}
            {(task.status === 'failed' || task.status === 'paused') && (
              <div className="flex items-center justify-between w-full gap-2">
                <span className="inline-flex items-center gap-1 text-red-500 truncate">
                  <AlertCircle className="h-3.5 w-3.5 shrink-0" />
                  {task.error || 'Interrupted'}
                </span>
                <button
                  type="button"
                  onClick={() =>
                    startDownload({
                      appId: task.appId,
                      appName: task.appName,
                      appSlug: task.appSlug,
                      iconUrl: task.iconUrl,
                      versionId: task.versionId,
                      versionName: task.versionName,
                      mirrorCode: task.mirrorCode,
                      mirrorName: task.mirrorName,
                      expectedSha256: task.expectedSha256,
                      fileSizeBytes: task.totalBytes,
                    })
                  }
                  className="text-blue-500 font-semibold whitespace-nowrap shrink-0"
                >
                  Retry
                </button>
              </div>
            )}
          </div>
        </div>
      ))}
    </div>
  );
};
