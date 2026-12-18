import { CheckCircle2, ExternalLink, Eye, EyeOff, FolderGit2, HelpCircle, LogOut, ShieldCheck } from 'lucide-react';
import { useState, type FormEvent } from 'react';
import type { GitHubConnectionState, GitHubRepoInfo, GitHubUser } from '../types';
import { readApiJson } from '../utils/http';

interface GitHubSetupPanelProps {
  connection: GitHubConnectionState;
  loadingInitial: boolean;
  onConnected: (state: GitHubConnectionState) => void;
  onDisconnected: () => void;
  onOpenTokenGuide: () => void;
}

export function GitHubSetupPanel({
  connection,
  loadingInitial,
  onConnected,
  onDisconnected,
  onOpenTokenGuide,
}: GitHubSetupPanelProps) {
  const [token, setToken] = useState('');
  const [repoName, setRepoName] = useState(() => {
    try {
      return localStorage.getItem('cab_repo_name') || 'cloud-apk-builder-workspace';
    } catch {
      return 'cloud-apk-builder-workspace';
    }
  });
  const [ownerOverride, setOwnerOverride] = useState(() => {
    try {
      return localStorage.getItem('cab_repo_owner') || '';
    } catch {
      return '';
    }
  });
  const [showToken, setShowToken] = useState(false);
  const [connecting, setConnecting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function handleConnect(e: FormEvent) {
    e.preventDefault();
    setError(null);
    setConnecting(true);

    const targetRepo = repoName.trim() || 'cloud-apk-builder-workspace';
    const targetOwner = ownerOverride.trim();

    try {
      const res = await fetch('/api/github/connect', {
        method: 'POST',
        credentials: 'include',
        headers: {
          'Content-Type': 'application/json',
          'X-Requested-With': 'CloudApkBuilder',
        },
        body: JSON.stringify({
          token: token.trim(),
          repoName: targetRepo,
          owner: targetOwner || undefined,
        }),
      });
      const data = await readApiJson<{
        sessionToken?: string;
        user?: GitHubUser;
        repo?: GitHubRepoInfo;
        owner?: string;
        scopesWarning?: string | null;
        error?: string;
      }>(res);
      if (!res.ok) {
        throw new Error(data.error || 'Unable to verify GitHub token.');
      }

      try {
        localStorage.setItem('cab_repo_name', targetRepo);
        localStorage.setItem('cab_repo_owner', targetOwner);
      } catch {
        // ignore storage failure
      }

      setToken('');
      onConnected({
        connected: true,
        source: 'session',
        sessionToken: data.sessionToken,
        user: data.user,
        repo: data.repo,
        owner: data.owner,
        scopesWarning: data.scopesWarning,
      });
    } catch (err) {
      setError(err instanceof Error ? err.message : 'GitHub connection failed.');
    } finally {
      setConnecting(false);
    }
  }

  async function handleDisconnect() {
    try {
      await fetch('/api/github/disconnect', {
        method: 'POST',
        credentials: 'include',
        headers: {
          'X-Requested-With': 'CloudApkBuilder',
          ...(connection.sessionToken
            ? { Authorization: `Bearer ${connection.sessionToken}` }
            : {}),
        },
      });
    } catch {
      // Ignore network errors on disconnect
    }
    onDisconnected();
  }

  if (loadingInitial) {
    return (
      <section className="liquid-glass rounded-2xl px-6 py-5">
        <div className="flex items-center justify-between">
          <div className="h-5 w-64 animate-pulse rounded-lg bg-white/10" />
          <div className="h-8 w-28 animate-pulse rounded-lg bg-white/10" />
        </div>
      </section>
    );
  }

  if (connection.connected && connection.user && connection.repo) {
    return (
      <section
        id="workspace"
        className="liquid-glass rounded-2xl px-6 py-4"
      >
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div className="flex flex-wrap items-center gap-4">
            <img
              src={connection.user.avatar_url}
              alt={connection.user.login}
              referrerPolicy="no-referrer"
              className="h-10 w-10 rounded-xl border border-white/20 object-cover shadow-md"
            />
            <div>
              <div className="flex items-center gap-2">
                <CheckCircle2 className="h-4 w-4 text-emerald-400" />
                <span className="text-sm font-semibold text-white">
                  GitHub Workspace Connected
                </span>
              </div>
              <div className="mt-0.5 flex flex-wrap items-center gap-2 text-xs text-slate-300/80">
                <span>@{connection.user.login}</span>
                <span aria-hidden="true">·</span>
                <a
                  href={connection.repo.html_url}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="inline-flex items-center gap-1 font-mono text-slate-100 hover:text-emerald-400"
                >
                  <span>{connection.repo.full_name}</span>
                  <ExternalLink className="h-3 w-3" />
                </a>
                <span aria-hidden="true">·</span>
                <span>{connection.repo.private ? 'Private repository' : 'Public repository'}</span>
                {connection.repo.createdNow && (
                  <>
                    <span aria-hidden="true">·</span>
                    <span className="text-emerald-400">Created automatically</span>
                  </>
                )}
                {connection.source === 'env' && (
                  <>
                    <span aria-hidden="true">·</span>
                    <span>Configured in server environment</span>
                  </>
                )}
              </div>
            </div>
          </div>

          <div className="flex items-center gap-3">
            {connection.source === 'session' && (
              <button
                type="button"
                onClick={handleDisconnect}
                className="liquid-btn-secondary inline-flex items-center gap-2 rounded-xl px-3.5 py-2 text-xs font-medium text-slate-100 whitespace-nowrap shrink-0"
              >
                <LogOut className="h-3.5 w-3.5" />
                <span>Disconnect Token</span>
              </button>
            )}
          </div>
        </div>

        {connection.scopesWarning && (
          <p className="mt-3 border-t border-white/10 pt-3 text-xs text-amber-300">
            {connection.scopesWarning}
          </p>
        )}
      </section>
    );
  }

  return (
    <section
      id="workspace"
      className="liquid-glass rounded-2xl px-6 py-5"
    >
      <div className="flex flex-wrap items-start justify-between gap-4 border-b border-white/10 pb-4">
        <div>
          <div className="flex items-center gap-2">
            <FolderGit2 className="h-4 w-4 text-emerald-400" />
            <h2 className="text-base font-semibold text-white">
              01. Connect Reusable GitHub Builder Repository
            </h2>
          </div>
          <p className="mt-1 text-sm text-slate-300/80">
            One-time setup. All future builds push cleanly to this single repository and compile real APKs in GitHub Actions.
          </p>
        </div>

        <button
          type="button"
          onClick={onOpenTokenGuide}
          className="liquid-btn-secondary inline-flex items-center gap-1.5 rounded-xl px-3.5 py-2 text-xs font-medium text-slate-100 whitespace-nowrap shrink-0"
        >
          <HelpCircle className="h-3.5 w-3.5 text-emerald-400" />
          <span>How to create a GitHub Token</span>
        </button>
      </div>

      <form onSubmit={handleConnect} className="mt-4 grid grid-cols-1 gap-4 lg:grid-cols-12">
        <div className="lg:col-span-5">
          <label htmlFor="gh-pat" className="block text-xs font-medium text-slate-200">
            GitHub Personal Access Token (repo + workflow)
          </label>
          <div className="relative mt-1.5">
            <input
              id="gh-pat"
              type={showToken ? 'text' : 'password'}
              value={token}
              onChange={(e) => setToken(e.target.value)}
              placeholder="ghp_xxxxxxxxxxxxxxxxxxxx"
              autoComplete="off"
              required
              className="liquid-well w-full rounded-xl py-2.5 pl-3.5 pr-10 font-mono text-sm text-white placeholder-slate-500 focus:border-emerald-400/70 focus:outline-none"
            />
            <button
              type="button"
              onClick={() => setShowToken((v) => !v)}
              className="absolute inset-y-0 right-0 flex items-center px-3 text-slate-400 hover:text-white"
              aria-label={showToken ? 'Hide token' : 'Show token'}
            >
              {showToken ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
            </button>
          </div>
        </div>

        <div className="lg:col-span-3">
          <label htmlFor="gh-repo" className="block text-xs font-medium text-slate-200">
            Builder Repository Name
          </label>
          <input
            id="gh-repo"
            type="text"
            value={repoName}
            onChange={(e) => setRepoName(e.target.value)}
            placeholder="cloud-apk-builder-workspace"
            required
            className="liquid-well mt-1.5 w-full rounded-xl px-3.5 py-2.5 font-mono text-sm text-white placeholder-slate-500 focus:border-emerald-400/70 focus:outline-none"
          />
        </div>

        <div className="lg:col-span-2">
          <label htmlFor="gh-owner" className="block text-xs font-medium text-slate-200">
            Owner (optional)
          </label>
          <input
            id="gh-owner"
            type="text"
            value={ownerOverride}
            onChange={(e) => setOwnerOverride(e.target.value)}
            placeholder="Auto-detect"
            className="liquid-well mt-1.5 w-full rounded-xl px-3.5 py-2.5 font-mono text-sm text-white placeholder-slate-500 focus:border-emerald-400/70 focus:outline-none"
          />
        </div>

        <div className="flex items-end lg:col-span-2">
          <button
            type="submit"
            disabled={connecting || !token.trim()}
            className="liquid-btn-primary inline-flex w-full items-center justify-center gap-2 rounded-xl px-4 py-2.5 text-sm font-semibold text-slate-950 disabled:cursor-not-allowed disabled:opacity-50 whitespace-nowrap shrink-0"
          >
            <ShieldCheck className="h-4 w-4" />
            <span>{connecting ? 'Verifying...' : 'Connect / Verify'}</span>
          </button>
        </div>
      </form>

      {error && (
        <div className="mt-3 rounded-xl border border-red-400/30 bg-red-500/15 px-3.5 py-2.5 text-xs text-red-200">
          {error}
        </div>
      )}

      <p className="mt-3 text-xs text-slate-400">
        Your session stays connected across refreshes via an encrypted browser cookie. For permanent auto-connect across restarts, set <code className="rounded bg-white/10 px-1.5 py-0.5 text-[11px] text-slate-200">GITHUB_TOKEN</code> and <code className="rounded bg-white/10 px-1.5 py-0.5 text-[11px] text-slate-200">GITHUB_REPO</code> in Settings → Secrets.
      </p>
    </section>
  );
}
