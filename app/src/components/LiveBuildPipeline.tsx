import { AlertTriangle, Bookmark, BookmarkCheck, CheckCircle2, Clock, Download, ExternalLink, Loader2, XCircle } from 'lucide-react';
import { useEffect, useState } from 'react';
import type { BuildPollResult, BuildRecord } from '../types';

interface LiveBuildPipelineProps {
  activeBuild: BuildRecord | null;
  pollData: BuildPollResult | null;
  pollError: string | null;
  downloadingId: string | null;
  savingId: string | null;
  onDownloadApk: (build: BuildRecord) => void;
  onToggleSave: (build: BuildRecord) => void;
}

const PIPELINE_STAGES: Array<{ key: BuildPollResult['stage']; label: string }> = [
  { key: 'queued', label: 'Queued' },
  { key: 'setup', label: 'Setting up JDK & Android SDK' },
  { key: 'compiling', label: 'Compiling Gradle APK' },
  { key: 'uploading', label: 'Uploading Artifact' },
  { key: 'completed', label: 'Completed' },
];

function formatDuration(seconds: number): string {
  const m = Math.floor(seconds / 60);
  const s = seconds % 60;
  return `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`;
}

export function LiveBuildPipeline({
  activeBuild,
  pollData,
  pollError,
  downloadingId,
  savingId,
  onDownloadApk,
  onToggleSave,
}: LiveBuildPipelineProps) {
  const [elapsedSeconds, setElapsedSeconds] = useState(0);

  const isTerminal =
    activeBuild?.stage === 'completed' || activeBuild?.stage === 'failed';

  useEffect(() => {
    if (!activeBuild) {
      setElapsedSeconds(0);
      return;
    }

    const startMs = new Date(activeBuild.createdAt).getTime();
    const computeElapsed = () => {
      const endMs = isTerminal
        ? new Date(activeBuild.updatedAt).getTime()
        : Date.now();
      return Math.max(0, Math.floor((endMs - startMs) / 1000));
    };

    setElapsedSeconds(computeElapsed());
    if (isTerminal) return;

    const timer = setInterval(() => {
      setElapsedSeconds(computeElapsed());
    }, 1000);
    return () => clearInterval(timer);
  }, [activeBuild, isTerminal]);

  if (!activeBuild) {
    return (
      <section
        id="pipeline"
        className="liquid-glass rounded-2xl px-6 py-5"
      >
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div>
            <h2 className="text-base font-semibold text-white">
              03. Live Cloud Build Pipeline
            </h2>
            <p className="mt-1 text-sm text-slate-400">
              Start a build above to stream real-time GitHub Actions compilation stages, step logs, and APK extraction.
            </p>
          </div>
        </div>
      </section>
    );
  }

  const currentStage = activeBuild.stage;
  const stageOrder = ['queued', 'setup', 'compiling', 'uploading', 'completed'];
  const currentIdx =
    currentStage === 'failed'
      ? -1
      : stageOrder.indexOf(currentStage);

  const isSuccess = currentStage === 'completed';
  const isFailed = currentStage === 'failed';
  const isDownloading = downloadingId === activeBuild.id;
  const isSaving = savingId === activeBuild.id;

  return (
    <section
      id="pipeline"
      className="liquid-glass rounded-2xl px-6 py-5"
    >
      <div className="flex flex-wrap items-start justify-between gap-4 border-b border-white/10 pb-4">
        <div>
          <div className="flex flex-wrap items-center gap-2.5">
            {isSuccess ? (
              <CheckCircle2 className="h-5 w-5 text-emerald-400" />
            ) : isFailed ? (
              <XCircle className="h-5 w-5 text-red-400" />
            ) : (
              <Loader2 className="h-5 w-5 animate-spin text-emerald-400" />
            )}
            <h2 className="text-base font-semibold text-white">
              {activeBuild.appName}
            </h2>
          </div>
          <div className="mt-1 flex flex-wrap items-center gap-2 text-xs text-slate-400">
            <span className="font-mono text-slate-200">{activeBuild.packageId}</span>
            <span aria-hidden="true">·</span>
            <span>{activeBuild.inputType}</span>
            <span aria-hidden="true">·</span>
            <span className="font-mono">v{activeBuild.versionName}</span>
            <span aria-hidden="true">·</span>
            <span className="font-mono">commit {activeBuild.commitSha.slice(0, 7)}</span>
            <span aria-hidden="true">·</span>
            <span className="inline-flex items-center gap-1 font-mono tabular-nums text-slate-200">
              <Clock className="h-3 w-3 text-slate-400" />
              {formatDuration(elapsedSeconds)}
            </span>
            {activeBuild.saved && (
              <>
                <span aria-hidden="true">·</span>
                <span className="text-sky-300">
                  {activeBuild.localApkCached ? 'Saved & cached locally' : 'Saved'}
                </span>
              </>
            )}
          </div>
        </div>

        <div className="flex flex-wrap items-center gap-2.5">
          {activeBuild.runUrl && (
            <a
              href={activeBuild.runUrl}
              target="_blank"
              rel="noopener noreferrer"
              className="liquid-btn-secondary inline-flex items-center gap-1.5 rounded-xl px-3.5 py-2 text-xs font-medium text-slate-100 whitespace-nowrap shrink-0"
            >
              <span>View GitHub Actions Logs</span>
              <ExternalLink className="h-3.5 w-3.5" />
            </a>
          )}

          {isSuccess && (
            <>
              <button
                type="button"
                disabled={isSaving}
                onClick={() => onToggleSave(activeBuild)}
                className={`inline-flex items-center gap-1.5 rounded-xl px-3.5 py-2 text-xs font-medium transition-all whitespace-nowrap shrink-0 ${
                  activeBuild.saved
                    ? 'liquid-segment-active text-sky-300'
                    : 'liquid-btn-secondary text-slate-100'
                }`}
              >
                {isSaving ? (
                  <Loader2 className="h-3.5 w-3.5 animate-spin" />
                ) : activeBuild.saved ? (
                  <BookmarkCheck className="h-3.5 w-3.5 text-sky-300" />
                ) : (
                  <Bookmark className="h-3.5 w-3.5 text-slate-300" />
                )}
                <span>{isSaving ? 'Saving...' : activeBuild.saved ? 'Saved App' : 'Save App'}</span>
              </button>

              <button
                type="button"
                disabled={isDownloading}
                onClick={() => onDownloadApk(activeBuild)}
                className="liquid-btn-primary inline-flex items-center gap-2 rounded-xl px-4 py-2 text-xs font-semibold text-slate-950 disabled:opacity-60 whitespace-nowrap shrink-0"
              >
                {isDownloading ? (
                  <Loader2 className="h-3.5 w-3.5 animate-spin" />
                ) : (
                  <Download className="h-3.5 w-3.5" />
                )}
                <span>{isDownloading ? 'Extracting .apk...' : 'Download .apk'}</span>
              </button>
            </>
          )}
        </div>
      </div>

      {/* Stage Stepper */}
      <div className="mt-5 grid grid-cols-2 gap-3 sm:grid-cols-3 lg:grid-cols-6">
        <div className="border-b border-emerald-400/60 pb-2.5">
          <p className="text-[11px] font-medium text-emerald-400">01. Pushing to GitHub</p>
          <p className="mt-0.5 text-xs text-slate-200">Committed</p>
        </div>

        {PIPELINE_STAGES.map((stage, index) => {
          const stageNum = `0${index + 2}`;
          let stateText = 'Pending';
          let borderClass = 'border-white/10';
          let labelClass = 'text-slate-500';

          if (isFailed) {
            if (stage.key === 'completed') {
              stateText = 'Failed';
              borderClass = 'border-red-400/60';
              labelClass = 'text-red-400';
            } else {
              stateText = 'Stopped';
              borderClass = 'border-white/10';
              labelClass = 'text-slate-400';
            }
          } else if (isSuccess || index < currentIdx) {
            stateText = 'Done';
            borderClass = 'border-emerald-400/60';
            labelClass = 'text-emerald-400';
          } else if (index === currentIdx) {
            stateText = 'In progress';
            borderClass = 'border-emerald-300';
            labelClass = 'text-white';
          }

          return (
            <div key={stage.key} className={`border-b pb-2.5 ${borderClass}`}>
              <p className={`text-[11px] font-medium ${labelClass}`}>
                {stageNum}. {stage.label}
              </p>
              <p className="mt-0.5 text-xs text-slate-200">{stateText}</p>
            </div>
          );
        })}
      </div>

      {/* Live GitHub Runner Steps */}
      {pollData && pollData.steps.length > 0 && (
        <div className="mt-5 border-t border-white/10 pt-4">
          <p className="mb-2.5 text-xs font-medium text-slate-400">
            GitHub Actions Job Steps {activeBuild.runNumber ? `· Run #${activeBuild.runNumber}` : ''}
          </p>
          <div className="grid grid-cols-1 gap-x-6 gap-y-1.5 sm:grid-cols-2 lg:grid-cols-3">
            {pollData.steps.map((step) => (
              <div
                key={step.number}
                className="flex items-center justify-between gap-2 py-1 text-xs"
              >
                <span className="truncate text-slate-200">
                  <span className="mr-1.5 font-mono tabular-nums text-slate-500">
                    {step.number}.
                  </span>
                  {step.name}
                </span>
                <span
                  className={`font-mono text-[11px] whitespace-nowrap shrink-0 ${
                    step.conclusion === 'success'
                      ? 'text-emerald-400'
                      : step.conclusion === 'failure'
                        ? 'text-red-400'
                        : step.status === 'in_progress'
                          ? 'text-amber-300'
                          : 'text-slate-500'
                  }`}
                >
                  {step.conclusion || step.status}
                </span>
              </div>
            ))}
          </div>
        </div>
      )}

      {isFailed && (
        <div className="mt-4 space-y-2.5 rounded-2xl border border-red-400/30 bg-red-500/15 px-4 py-3 text-xs text-red-100 backdrop-blur-md">
          <div className="flex items-start gap-2.5">
            <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0 text-red-400" />
            <div>
              <p className="font-medium text-red-200">
                Gradle build failed
                {activeBuild.failedStep ? ` at step "${activeBuild.failedStep}"` : ''}.
              </p>
              <p className="mt-0.5 text-red-200/80">
                {(pollData?.failureDetails || activeBuild.failureDetails)
                  ? 'Relevant compiler / Gradle output from GitHub Actions:'
                  : 'Open the GitHub Actions logs link above to inspect the full compiler or Gradle error output.'}
              </p>
            </div>
          </div>

          {(pollData?.failureDetails || activeBuild.failureDetails) && (
            <pre className="liquid-well max-h-56 overflow-auto rounded-xl p-3 font-mono text-[11px] leading-relaxed text-red-200 whitespace-pre-wrap">
              {pollData?.failureDetails || activeBuild.failureDetails}
            </pre>
          )}
        </div>
      )}

      {pollError && (
        <p className="mt-3 text-xs text-amber-300">{pollError}</p>
      )}
    </section>
  );
}
