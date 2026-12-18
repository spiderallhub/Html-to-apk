import { FolderPlus, X } from 'lucide-react';
import { useState, type FormEvent } from 'react';
import type { StudioLanguage } from '../../types/studio';

interface CreateProjectModalProps {
  open: boolean;
  creating: boolean;
  error: string | null;
  onClose: () => void;
  onCreate: (input: {
    name: string;
    packageId: string;
    minSdk: number;
    language: StudioLanguage;
  }) => void;
}

function derivePkg(name: string): string {
  const clean = name
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '')
    .slice(0, 22);
  const slug = !clean || /^[0-9]/.test(clean) ? `app${clean}` : clean;
  return `com.studio.${slug}`;
}

export function CreateProjectModal({
  open,
  creating,
  error,
  onClose,
  onCreate,
}: CreateProjectModalProps) {
  const [name, setName] = useState('Studio Sample App');
  const [packageId, setPackageId] = useState('com.studio.studiosampleapp');
  const [pkgEdited, setPkgEdited] = useState(false);
  const [minSdk, setMinSdk] = useState(24);
  const [language, setLanguage] = useState<StudioLanguage>('kotlin');

  if (!open) return null;

  function handleNameChange(val: string) {
    setName(val);
    if (!pkgEdited) {
      setPackageId(derivePkg(val));
    }
  }

  function handleSubmit(e: FormEvent) {
    e.preventDefault();
    onCreate({ name, packageId, minSdk, language });
  }

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4 backdrop-blur-md">
      <div className="liquid-glass w-full max-w-md rounded-2xl p-6">
        <div className="flex items-center justify-between border-b border-white/10 pb-3.5">
          <div className="flex items-center gap-2.5">
            <FolderPlus className="h-5 w-5 text-emerald-400" />
            <h3 className="font-display text-base font-semibold text-white">
              Create Android Project
            </h3>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="rounded-xl p-1.5 text-slate-400 transition-colors hover:bg-white/10 hover:text-white"
            aria-label="Close modal"
          >
            <X className="h-4 w-4" />
          </button>
        </div>

        <form onSubmit={handleSubmit} className="mt-4 space-y-4">
          <div>
            <label htmlFor="studio-app-name" className="block text-xs font-medium text-slate-200">
              App Name
            </label>
            <input
              id="studio-app-name"
              type="text"
              required
              value={name}
              onChange={(e) => handleNameChange(e.target.value)}
              placeholder="My Native App"
              className="liquid-well mt-1.5 w-full rounded-xl px-3.5 py-2 text-sm text-white placeholder-slate-500 focus:border-emerald-400/70 focus:outline-none"
            />
          </div>

          <div>
            <label htmlFor="studio-pkg-id" className="block text-xs font-medium text-slate-200">
              Package Name
            </label>
            <input
              id="studio-pkg-id"
              type="text"
              required
              value={packageId}
              onChange={(e) => {
                setPkgEdited(true);
                setPackageId(e.target.value.toLowerCase());
              }}
              placeholder="com.studio.myapp"
              className="liquid-well mt-1.5 w-full rounded-xl px-3.5 py-2 font-mono text-sm text-white placeholder-slate-500 focus:border-emerald-400/70 focus:outline-none"
            />
          </div>

          <div className="grid grid-cols-2 gap-3">
            <div>
              <label htmlFor="studio-lang" className="block text-xs font-medium text-slate-200">
                Language
              </label>
              <select
                id="studio-lang"
                value={language}
                onChange={(e) => setLanguage(e.target.value as StudioLanguage)}
                className="liquid-well mt-1.5 w-full rounded-xl px-3 py-2 text-xs text-white focus:border-emerald-400/70 focus:outline-none"
              >
                <option value="kotlin" className="bg-slate-900">Kotlin (.kt)</option>
                <option value="java" className="bg-slate-900">Java (.java)</option>
              </select>
            </div>
            <div>
              <label htmlFor="studio-minsdk" className="block text-xs font-medium text-slate-200">
                Min SDK
              </label>
              <select
                id="studio-minsdk"
                value={minSdk}
                onChange={(e) => setMinSdk(Number(e.target.value))}
                className="liquid-well mt-1.5 w-full rounded-xl px-3 py-2 text-xs text-white focus:border-emerald-400/70 focus:outline-none"
              >
                <option value={21} className="bg-slate-900">API 21 (Android 5.0)</option>
                <option value={24} className="bg-slate-900">API 24 (Android 7.0)</option>
                <option value={26} className="bg-slate-900">API 26 (Android 8.0)</option>
                <option value={28} className="bg-slate-900">API 28 (Android 9.0)</option>
                <option value={30} className="bg-slate-900">API 30 (Android 11)</option>
              </select>
            </div>
          </div>

          {error && (
            <div className="rounded-xl border border-red-400/30 bg-red-500/15 px-3 py-2 text-xs text-red-200">
              {error}
            </div>
          )}

          <div className="flex items-center justify-end gap-2.5 border-t border-white/10 pt-4">
            <button
              type="button"
              onClick={onClose}
              className="liquid-btn-secondary rounded-xl px-4 py-2 text-xs font-medium text-slate-200"
            >
              Cancel
            </button>
            <button
              type="submit"
              disabled={creating}
              className="liquid-btn-primary rounded-xl px-4 py-2 text-xs font-semibold text-slate-950 disabled:opacity-50"
            >
              {creating ? 'Generating...' : 'Create Project'}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}
