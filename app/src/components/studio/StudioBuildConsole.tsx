import {
  Bookmark,
  BookmarkCheck,
  CheckCircle2,
  Download,
  ExternalLink,
  Loader2,
  Terminal,
  XCircle,
} from 'lucide-react';
import type { BuildPollResult, BuildRecord } from '../../types';

interface StudioBuildConsoleProps {
  build: BuildRecord | null;
  pollData: BuildPollResult | null;
  pollError: string | null;
  consoleMessages: string[];
  downloading: boolean;
  savingBuild: boolean;
  onDownloadApk: (build: BuildRecord) => void;
  onToggleSave: (build: BuildRecord) => void;
}

export function StudioBuildConsole({
  build,
  pollData,
  pollError,
  consoleMessages,
  downloading,
  savingBuild,
  onDownloadApk,
  onToggleSave,
}: StudioBuildConsoleProps) {
  const isSuccess = build?.stage === 'completed';
  const isFailed = build?.stage === 'failed';
  const isActive = Boolean(build && !isSuccess && !isFailed);

  return (
    <div className="liquid-glass rounded-2xl p-5">
      <div className="flex flex-wrap items-center justify-between gap-3 border-b border-white/10 pb-3.5">
        <div className="flex items-center gap-2.5">
          <Terminal className="h-4 w-4 text-emerald-400" />
          <h3 className="text-sm font-semibold text-white">Studio Build Console</h3>
          {build && (
            <span className="font-mono text-xs text-slate-400">
              {build.id} · {build.commitSha.slice(0, 7)}
            </span>
          )}
        </div>

        {build && (
          <div className="flex flex-wrap items-center gap-2">
            {build.runUrl && (
              <a
                href={build.runUrl}
                target="_blank"
                rel="noopener noreferrer"
                className="liquid-btn-secondary inline-flex items-center gap-1.5 rounded-xl px-3 py-1.5 text-xs font-medium text-slate-200 whitespace-nowrap shrink-0"
              >
                <span>GitHub Actions</span>
                <ExternalLink className="h-3.5 w-3.5" />
              </a>
            )}

            {isSuccess && (
              <>
                <button
                  type="button"
                  disabled={savingBuild}
                  onClick={() => onToggleSave(build)}
                  className={`inline-flex items-center gap-1.5 rounded-xl px-3 py-1.5 text-xs font-medium transition-all whitespace-nowrap shrink-0 ${
                    build.saved
                      ? 'border border-emerald-400/40 bg-emerald-500/20 text-emerald-200'
                      : 'liquid-btn-secondary text-slate-200'
                  }`}
                >
                  {savingBuild ? (
                    <Loader2 className="h-3.5 w-3.5 animate-spin" />
                  ) : build.saved ? (
                    <BookmarkCheck className="h-3.5 w-3.5 text-emerald-300" />
                  ) : (
                    <Bookmark className="h-3.5 w-3.5" />
                  )}
                  <span>{build.saved ? 'Saved App' : 'Save App'}</span>
                </button>

                <button
                  type="button"
                  disabled={downloading}
                  onClick={() => onDownloadApk(build)}
                  className="liquid-btn-primary inline-flex items-center gap-1.5 rounded-xl px-4 py-1.5 text-xs font-semibold text-slate-950 whitespace-nowrap shrink-0"
                >
                  {downloading ? (
                    <Loader2 className="h-3.5 w-3.5 animate-spin" />
                  ) : (
                    <Download className="h-3.5 w-3.5" />
                  )}
                  <span>{downloading ? 'Extracting APK...' : 'Download / Install APK'}</span>
                </button>
              </>
            )}
          </div>
        )}
      </div>

      {/* Live Terminal / Gradle Output */}
      <div className="liquid-well mt-3.5 max-h-64 overflow-y-auto rounded-xl p-3.5 font-mono text-[11.5px] leading-relaxed">
        {consoleMessages.length === 0 && !build ? (
          <p className="text-slate-400">
            Ready. Click &ldquo;Build APK&rdquo; to push your Android Studio project to GitHub Actions and compile a real installable .apk.
          </p>
        ) : (
          <div className="space-y-1">
            {consoleMessages.map((msg, i) => (
              <div key={i} className="text-slate-300">
                <span className="mr-2 text-emerald-400/80">$</span>
                {msg}
              </div>
            ))}

            {pollData && pollData.steps.length > 0 && (
              <div className="mt-2 space-y-1 border-t border-white/10 pt-2">
                {pollData.steps.map((step) => {
                  const ok = step.conclusion === 'success';
                  const bad = step.conclusion === 'failure';
                  const running = step.status === 'in_progress';
                  return (
                    <div key={step.number} className="flex items-center gap-2">
                      {ok ? (
                        <CheckCircle2 className="h-3.5 w-3.5 shrink-0 text-emerald-400" />
                      ) : bad ? (
                        <XCircle className="h-3.5 w-3.5 shrink-0 text-red-400" />
                      ) : running ? (
                        <Loader2 className="h-3.5 w-3.5 shrink-0 animate-spin text-emerald-400" />
                      ) : (
                        <span className="inline-block h-3.5 w-3.5 shrink-0 text-center text-slate-500">
                          ·
                        </span>
                      )}
                      <span
                        className={
                          bad
                            ? 'text-red-300'
                            : ok
                              ? 'text-slate-200'
                              : running
                                ? 'text-emerald-200'
                                : 'text-slate-500'
                        }
                      >
                        [{step.number}] {step.name} ({step.conclusion || step.status})
                      </span>
                    </div>
                  );
                })}
              </div>
            )}

            {isActive && (
              <div className="flex items-center gap-2 pt-1 text-emerald-300">
                <Loader2 className="h-3.5 w-3.5 animate-spin" />
                <span>Waiting for GitHub Actions Gradle runner...</span>
              </div>
            )}

            {pollError && <div className="pt-1 text-amber-300">! {pollError}</div>}

            {isFailed && (
              <div className="mt-2 rounded-lg border border-red-400/30 bg-red-500/15 p-2.5 text-red-200">
                <div className="font-semibold">
                  Build failed at step &ldquo;{build?.failedStep || 'Gradle Build'}&rdquo;
                </div>
                {(pollData?.failureDetails || build?.failureDetails) && (
                  <pre className="mt-1.5 whitespace-pre-wrap text-[11px] text-red-100/90">
                    {pollData?.failureDetails || build?.failureDetails}
                  </pre>
                )}
              </div>
            )}

            {isSuccess && (
              <div className="pt-1.5 font-semibold text-emerald-300">
                ✓ APK compiled cleanly! Click &ldquo;Download / Install APK&rdquo; above.
              </div>
            )}
          </div>
        )}
      </div>
    </div>
  );
}
