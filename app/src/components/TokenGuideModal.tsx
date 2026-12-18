import { ExternalLink, KeyRound, X } from 'lucide-react';

interface TokenGuideModalProps {
  open: boolean;
  onClose: () => void;
}

export function TokenGuideModal({ open, onClose }: TokenGuideModalProps) {
  if (!open) return null;

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4 backdrop-blur-md"
      role="dialog"
      aria-modal="true"
      aria-labelledby="token-guide-title"
    >
      <div className="liquid-glass w-full max-w-lg rounded-2xl overflow-hidden">
        <div className="flex items-center justify-between border-b border-white/10 px-6 py-4">
          <div className="flex items-center gap-2.5">
            <KeyRound className="h-4 w-4 text-emerald-400" />
            <h2 id="token-guide-title" className="text-base font-semibold text-white">
              How to Create a GitHub Token
            </h2>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="rounded-lg p-1.5 text-slate-400 transition-colors hover:bg-white/10 hover:text-white"
            aria-label="Close guide"
          >
            <X className="h-4 w-4" />
          </button>
        </div>

        <div className="space-y-5 px-6 py-5 text-sm leading-relaxed text-slate-300">
          <div className="space-y-1.5">
            <p className="font-medium text-white">01. Open GitHub Developer Settings</p>
            <p className="text-slate-400">
              Go to GitHub Settings, open Developer settings, select Personal access tokens (classic), and click Generate new token (classic).
            </p>
          </div>

          <div className="space-y-1.5">
            <p className="font-medium text-white">02. Select Required Scopes</p>
            <p className="text-slate-400">
              Check both <code className="rounded bg-white/10 px-1.5 py-0.5 text-xs text-emerald-300">repo</code> (to create and push to your single workspace repository) and <code className="rounded bg-white/10 px-1.5 py-0.5 text-xs text-emerald-300">workflow</code> (to trigger GitHub Actions Android builds).
            </p>
          </div>

          <div className="space-y-1.5">
            <p className="font-medium text-white">03. Paste and Connect Once</p>
            <p className="text-slate-400">
              Copy the generated <code className="rounded bg-white/10 px-1.5 py-0.5 text-xs text-slate-200">ghp_...</code> token into the setup field. Your token stays in server memory or Secrets only and is never written to browser storage.
            </p>
          </div>
        </div>

        <div className="flex items-center justify-between border-t border-white/10 px-6 py-4">
          <a
            href="https://github.com/settings/tokens/new?scopes=repo,workflow&description=Cloud+APK+Builder"
            target="_blank"
            rel="noopener noreferrer"
            className="inline-flex items-center gap-2 text-sm font-medium text-emerald-400 transition-colors hover:text-emerald-300 whitespace-nowrap shrink-0"
          >
            <span>Open GitHub Token Generator</span>
            <ExternalLink className="h-3.5 w-3.5" />
          </a>
          <button
            type="button"
            onClick={onClose}
            className="liquid-btn-secondary rounded-xl px-4 py-2 text-sm font-medium text-slate-100 whitespace-nowrap shrink-0"
          >
            Close
          </button>
        </div>
      </div>
    </div>
  );
}
