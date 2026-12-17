import React, { useCallback, useEffect, useRef, useState } from 'react';
import {
  AlertCircle,
  CheckCircle2,
  Clock,
  Code2,
  Edit3,
  ExternalLink,
  PackagePlus,
  Upload,
} from 'lucide-react';
import type { ApplicationItem, AppVersionItem, DeveloperItem, UserSessionData } from '../types/store';
import {
  authFetch,
  authPostFormWithProgress,
  safeReadJson,
  uploadApkWithProgress,
  type UploadProgressInfo,
} from '../lib/firebase';
import { AppIcon } from '../components/AppIcon';

const formatMb = (bytes: number) => `${(bytes / (1024 * 1024)).toFixed(1)} MB`;

interface DevApp extends ApplicationItem {
  versions: AppVersionItem[];
}

interface DeveloperPageProps {
  session: UserSessionData | null;
  onRefreshSession: () => Promise<void>;
  onNavigate: (path: string) => void;
}

const CATEGORIES = [
  'Games', 'Action', 'Adventure', 'Racing', 'Entertainment', 'Music & Audio',
  'Social', 'Education', 'Photography', 'Productivity', 'Tools',
  'Communication', 'Personalization', 'Video Players', 'Utilities',
];

export const DeveloperPage: React.FC<DeveloperPageProps> = ({
  session,
  onRefreshSession,
  onNavigate,
}) => {
  const [developer, setDeveloper] = useState<DeveloperItem | null>(null);
  const [apps, setApps] = useState<DevApp[]>([]);
  const [totalDownloads, setTotalDownloads] = useState(0);
  const [loading, setLoading] = useState(false);

  // Registration / profile edit state
  const [editingProfile, setEditingProfile] = useState(false);
  const [studioName, setStudioName] = useState('');
  const [website, setWebsite] = useState('');
  const [supportEmail, setSupportEmail] = useState('');
  const [bio, setBio] = useState('');
  const [avatarFile, setAvatarFile] = useState<File | null>(null);
  const [regBusy, setRegBusy] = useState(false);
  const [notice, setNotice] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  // App submission form
  const [appName, setAppName] = useState('');
  const [shortDescription, setShortDescription] = useState('');
  const [description, setDescription] = useState('');
  const [primaryCategory, setPrimaryCategory] = useState('Utilities');
  const [versionName, setVersionName] = useState('1.0.0');
  const [versionCode, setVersionCode] = useState('100');
  const [minAndroid, setMinAndroid] = useState('Android 9.0+');
  const [permissions, setPermissions] = useState('INTERNET, ACCESS_NETWORK_STATE');
  const [whatsNew, setWhatsNew] = useState('Initial release');
  const [apkFile, setApkFile] = useState<File | null>(null);
  const [iconFile, setIconFile] = useState<File | null>(null);
  const [shotFiles, setShotFiles] = useState<FileList | null>(null);
  const [submittingApp, setSubmittingApp] = useState(false);
  const [submitProgress, setSubmitProgress] = useState<UploadProgressInfo | null>(null);
  const [submitFeedback, setSubmitFeedback] = useState<{ type: 'error' | 'success'; text: string } | null>(null);
  const submitFormRef = useRef<HTMLFormElement | null>(null);

  // Version update form
  const [updatingAppId, setUpdatingAppId] = useState<number | null>(null);
  const [newVerName, setNewVerName] = useState('');
  const [newVerCode, setNewVerCode] = useState('');
  const [newVerNotes, setNewVerNotes] = useState('');
  const [newVerApk, setNewVerApk] = useState<File | null>(null);
  const [uploadingVer, setUploadingVer] = useState(false);
  const [verProgress, setVerProgress] = useState<UploadProgressInfo | null>(null);
  const [verFeedback, setVerFeedback] = useState<{ type: 'error' | 'success'; text: string } | null>(null);

  const loadDashboard = useCallback(async () => {
    if (!session) return;
    setLoading(true);
    try {
      const res = await authFetch('/api/developer/dashboard');
      if (res.ok) {
        const data = await res.json();
        setDeveloper(data.developer);
        setApps(data.apps || []);
        setTotalDownloads(data.totalDownloads || 0);
        if (data.developer) {
          setStudioName(data.developer.studioName);
          setWebsite(data.developer.website || '');
          setSupportEmail(data.developer.supportEmail);
          setBio(data.developer.bio || '');
        } else {
          setSupportEmail(session.user.email);
        }
      }
    } finally {
      setLoading(false);
    }
  }, [session]);

  useEffect(() => {
    loadDashboard();
  }, [loadDashboard]);

  const handleSaveStudioProfile = async (e: React.FormEvent) => {
    e.preventDefault();
    setRegBusy(true);
    setError(null);
    setNotice(null);
    try {
      const fd = new FormData();
      fd.append('studioName', studioName);
      fd.append('website', website);
      fd.append('supportEmail', supportEmail);
      fd.append('bio', bio);
      if (avatarFile) {
        fd.append('avatar', avatarFile);
      }

      const res = await authFetch('/api/developer/register', {
        method: 'POST',
        body: fd,
      });
      const data = await safeReadJson<{ error?: string }>(res);
      if (!res.ok) throw new Error(data.error || 'Unable to save developer profile.');
      setNotice('Developer studio profile saved.');
      setAvatarFile(null);
      setEditingProfile(false);
      await onRefreshSession();
      await loadDashboard();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Unable to save developer profile.');
    } finally {
      setRegBusy(false);
    }
  };

  const handleSubmitApp = async (e: React.FormEvent) => {
    e.preventDefault();
    setSubmitFeedback(null);
    setError(null);
    setNotice(null);

    if (!apkFile) {
      const msg = 'Please select a valid .apk binary file.';
      setSubmitFeedback({ type: 'error', text: msg });
      setError(msg);
      return;
    }
    if (!apkFile.name.toLowerCase().endsWith('.apk')) {
      const msg = 'Selected file must end with .apk';
      setSubmitFeedback({ type: 'error', text: msg });
      setError(msg);
      return;
    }

    setSubmittingApp(true);
    setSubmitProgress({
      percent: 1,
      loadedBytes: 0,
      totalBytes: apkFile.size,
      stage: 'Preparing APK upload...',
    });

    try {
      const uploadedApkId = await uploadApkWithProgress(apkFile, setSubmitProgress);
      setSubmitProgress({
        percent: 99,
        loadedBytes: apkFile.size,
        totalBytes: apkFile.size,
        stage: 'Scanning APK & submitting app (99%)...',
      });

      const fd = new FormData();
      fd.append('name', appName);
      fd.append('shortDescription', shortDescription);
      fd.append('description', description);
      fd.append('primaryCategory', primaryCategory);
      fd.append('versionName', versionName);
      fd.append('versionCode', versionCode);
      fd.append('minAndroid', minAndroid);
      fd.append('permissions', permissions);
      fd.append('whatsNew', whatsNew);
      fd.append('uploadedApkId', uploadedApkId);
      if (iconFile) fd.append('icon', iconFile);
      if (shotFiles) {
        Array.from(shotFiles).slice(0, 5).forEach((f) => fd.append('screenshots', f));
      }

      await authPostFormWithProgress('/api/developer/apps', fd);

      const okMsg = 'APK submitted! An administrator will review and publish it shortly.';
      setSubmitFeedback({ type: 'success', text: okMsg });
      setNotice(okMsg);
      setAppName('');
      setShortDescription('');
      setDescription('');
      setApkFile(null);
      setIconFile(null);
      setShotFiles(null);
      submitFormRef.current?.reset();
      await loadDashboard();
    } catch (err) {
      const errMsg = err instanceof Error ? err.message : 'Failed to submit application.';
      setSubmitFeedback({ type: 'error', text: errMsg });
      setError(errMsg);
    } finally {
      setSubmittingApp(false);
      setSubmitProgress(null);
    }
  };

  const handleUploadNewVersion = async (e: React.FormEvent) => {
    e.preventDefault();
    setVerFeedback(null);
    setError(null);
    setNotice(null);

    if (!updatingAppId || !newVerApk) {
      const msg = 'Please select an updated .apk file.';
      setVerFeedback({ type: 'error', text: msg });
      setError(msg);
      return;
    }
    if (!newVerApk.name.toLowerCase().endsWith('.apk')) {
      const msg = 'Selected file must end with .apk';
      setVerFeedback({ type: 'error', text: msg });
      setError(msg);
      return;
    }

    setUploadingVer(true);
    setVerProgress({
      percent: 1,
      loadedBytes: 0,
      totalBytes: newVerApk.size,
      stage: 'Preparing APK upload...',
    });

    try {
      const uploadedApkId = await uploadApkWithProgress(newVerApk, setVerProgress);
      setVerProgress({
        percent: 99,
        loadedBytes: newVerApk.size,
        totalBytes: newVerApk.size,
        stage: 'Scanning APK & saving update (99%)...',
      });

      const fd = new FormData();
      fd.append('versionName', newVerName);
      fd.append('versionCode', newVerCode);
      fd.append('releaseNotes', newVerNotes);
      fd.append('uploadedApkId', uploadedApkId);

      await authPostFormWithProgress(`/api/developer/apps/${updatingAppId}/versions`, fd);

      const okMsg = `Uploaded version v${newVerName}.`;
      setVerFeedback({ type: 'success', text: okMsg });
      setNotice(okMsg);
      setUpdatingAppId(null);
      setNewVerApk(null);
      await loadDashboard();
    } catch (err) {
      const errMsg = err instanceof Error ? err.message : 'Version upload failed.';
      setVerFeedback({ type: 'error', text: errMsg });
      setError(errMsg);
    } finally {
      setUploadingVer(false);
      setVerProgress(null);
    }
  };

  if (!session) {
    return (
      <div className="mx-auto max-w-3xl px-4 pt-12">
        <div className="rounded-[28px] liquid-glass p-10 text-center space-y-4">
          <Code2 className="h-10 w-10 text-emerald-500 mx-auto" />
          <h1 className="font-display text-2xl font-bold text-slate-900 dark:text-white">
            SpiderStore Developer Portal
          </h1>
          <p className="text-sm text-slate-600 dark:text-slate-300">
            Sign in with your account to create a developer profile, upload APKs, and manage your apps.
          </p>
          <button
            type="button"
            onClick={() => onNavigate('/account')}
            className="rounded-xl px-6 py-2.5 text-xs font-semibold text-white liquid-glass-cta"
          >
            Sign In to Continue
          </button>
        </div>
      </div>
    );
  }

  const studioInitials = (developer?.studioName || 'D').slice(0, 2).toUpperCase();

  return (
    <div className="mx-auto max-w-6xl px-4 sm:px-6 pt-6 space-y-8">
      <div className="rounded-[28px] liquid-glass p-6 sm:p-8 flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div className="flex items-center gap-4">
          {developer && (
            developer.avatarUrl ? (
              <img
                src={developer.avatarUrl}
                alt={developer.studioName}
                className="h-16 w-16 rounded-full object-cover ring-2 ring-emerald-500/30 shrink-0"
              />
            ) : (
              <div className="h-16 w-16 rounded-full liquid-glass-cta flex items-center justify-center text-white font-display text-xl font-bold shrink-0">
                {studioInitials}
              </div>
            )
          )}
          <div>
            <h1 className="font-display text-2xl sm:text-3xl font-bold text-slate-900 dark:text-white">
              {developer ? developer.studioName : 'Developer Console'}
            </h1>
            <p className="mt-1 text-sm text-slate-600 dark:text-slate-300">
              {developer
                ? 'Manage your studio profile, submit APK builds, and publish updates.'
                : 'Register your studio profile to publish Android applications on SpiderStore.'}
            </p>
            {developer && (
              <div className="mt-2.5 flex flex-wrap items-center gap-2">
                <button
                  type="button"
                  onClick={() => setEditingProfile((v) => !v)}
                  className="inline-flex items-center gap-1.5 rounded-full px-3.5 py-1.5 text-xs font-medium liquid-glass-subtle text-slate-800 dark:text-slate-100"
                >
                  <Edit3 className="h-3.5 w-3.5" />
                  {editingProfile ? 'Close Profile Editor' : 'Edit Studio Profile & Photo'}
                </button>
                <button
                  type="button"
                  onClick={() => onNavigate(`/developer/${developer.id}`)}
                  className="inline-flex items-center gap-1.5 rounded-full px-3.5 py-1.5 text-xs font-medium liquid-glass-subtle text-emerald-700 dark:text-emerald-400"
                >
                  <ExternalLink className="h-3.5 w-3.5" />
                  Public Profile
                </button>
              </div>
            )}
          </div>
        </div>
        {developer && (
          <div className="flex items-center gap-6 text-xs tabular-nums shrink-0">
            <div>
              <p className="text-slate-500">Submitted Apps</p>
              <p className="text-lg font-bold text-slate-900 dark:text-white">{apps.length}</p>
            </div>
            <div>
              <p className="text-slate-500">Total Downloads</p>
              <p className="text-lg font-bold text-slate-900 dark:text-white">{totalDownloads.toLocaleString()}</p>
            </div>
            <div>
              <p className="text-slate-500">Status</p>
              <p className="text-sm font-semibold text-emerald-600 dark:text-emerald-400 capitalize">
                {developer.verified ? 'Verified' : developer.status}
              </p>
            </div>
          </div>
        )}
      </div>

      {notice && (
        <div className="rounded-2xl liquid-glass px-4 py-3 text-xs font-medium text-emerald-500">
          {notice}
        </div>
      )}
      {error && (
        <div className="rounded-2xl liquid-glass px-4 py-3 text-xs font-medium text-red-500">
          {error}
        </div>
      )}

      {loading && <div className="h-44 rounded-[28px] liquid-glass animate-pulse" />}

      {!loading && (!developer || editingProfile) && (
        <form onSubmit={handleSaveStudioProfile} className="rounded-[28px] liquid-glass p-6 sm:p-8 max-w-2xl space-y-4">
          <h2 className="font-display text-xl font-bold text-slate-900 dark:text-white">
            {developer ? 'Edit Developer Studio Profile' : 'Register as a SpiderStore Developer'}
          </h2>
          <div>
            <label className="block text-xs font-medium text-slate-600 dark:text-slate-300 mb-1.5">
              Studio / Developer Name *
            </label>
            <input
              type="text"
              required
              value={studioName}
              onChange={(e) => setStudioName(e.target.value)}
              placeholder="e.g. Dev Parihar Studio"
              className="w-full rounded-xl liquid-glass-subtle px-4 py-2.5 text-sm text-slate-900 dark:text-white"
            />
          </div>
          <div>
            <label className="block text-xs font-medium text-slate-600 dark:text-slate-300 mb-1.5">
              Studio Profile Picture (PNG / JPG / WEBP)
            </label>
            <input
              type="file"
              accept="image/png,image/jpeg,image/webp"
              onChange={(e) => setAvatarFile(e.target.files?.[0] || null)}
              className="w-full text-xs text-slate-500 file:mr-3 file:rounded-lg file:border-0 file:bg-emerald-600 file:px-3 file:py-1.5 file:text-xs file:font-semibold file:text-white"
            />
          </div>
          <div>
            <label className="block text-xs font-medium text-slate-600 dark:text-slate-300 mb-1.5">
              Support Email *
            </label>
            <input
              type="email"
              required
              value={supportEmail}
              onChange={(e) => setSupportEmail(e.target.value)}
              placeholder="contact@yourstudio.com"
              className="w-full rounded-xl liquid-glass-subtle px-4 py-2.5 text-sm text-slate-900 dark:text-white"
            />
          </div>
          <div>
            <label className="block text-xs font-medium text-slate-600 dark:text-slate-300 mb-1.5">
              Website URL (optional)
            </label>
            <input
              type="url"
              value={website}
              onChange={(e) => setWebsite(e.target.value)}
              placeholder="https://yourstudio.com"
              className="w-full rounded-xl liquid-glass-subtle px-4 py-2.5 text-sm text-slate-900 dark:text-white"
            />
          </div>
          <div>
            <label className="block text-xs font-medium text-slate-600 dark:text-slate-300 mb-1.5">
              About Your Studio (optional)
            </label>
            <textarea
              rows={3}
              value={bio}
              onChange={(e) => setBio(e.target.value)}
              placeholder="Tell users what kind of apps you build..."
              className="w-full rounded-xl liquid-glass-subtle px-4 py-2.5 text-sm text-slate-900 dark:text-white"
            />
          </div>
          <button
            type="submit"
            disabled={regBusy}
            className="rounded-xl px-5 py-2.5 text-xs font-semibold text-white liquid-glass-cta"
          >
            {regBusy ? 'Saving...' : developer ? 'Save Profile Changes' : 'Register Developer Studio'}
          </button>
        </form>
      )}

      {!loading && developer && (
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-8 items-start">
          {/* Submit Application Form */}
          <form ref={submitFormRef} onSubmit={handleSubmitApp} className="lg:col-span-5 rounded-[28px] liquid-glass p-6 space-y-4">
            <h2 className="font-display text-lg font-bold text-slate-900 dark:text-white flex items-center gap-2">
              <PackagePlus className="h-5 w-5 text-emerald-500" />
              Submit New APK Application
            </h2>

            <div>
              <label className="block text-xs font-medium text-slate-600 dark:text-slate-300 mb-1">
                Application Name *
              </label>
              <input
                type="text"
                required
                value={appName}
                onChange={(e) => setAppName(e.target.value)}
                placeholder="e.g. Kishanfy Music"
                className="w-full rounded-xl liquid-glass-subtle px-3.5 py-2 text-sm text-slate-900 dark:text-white"
              />
            </div>

            <div className="grid grid-cols-2 gap-3">
              <div>
                <label className="block text-xs font-medium text-slate-600 dark:text-slate-300 mb-1">
                  Category *
                </label>
                <select
                  value={primaryCategory}
                  onChange={(e) => setPrimaryCategory(e.target.value)}
                  className="w-full rounded-xl liquid-glass-subtle px-3 py-2 text-xs text-slate-900 dark:text-white bg-transparent"
                >
                  {CATEGORIES.map((c) => (
                    <option key={c} value={c} className="bg-slate-900 text-white">{c}</option>
                  ))}
                </select>
              </div>
              <div>
                <label className="block text-xs font-medium text-slate-600 dark:text-slate-300 mb-1">
                  Minimum Android Version
                </label>
                <input
                  type="text"
                  value={minAndroid}
                  onChange={(e) => setMinAndroid(e.target.value)}
                  placeholder="Android 9.0+"
                  className="w-full rounded-xl liquid-glass-subtle px-3 py-2 text-xs text-slate-900 dark:text-white"
                />
              </div>
            </div>

            <div className="grid grid-cols-2 gap-3">
              <div>
                <label className="block text-xs font-medium text-slate-600 dark:text-slate-300 mb-1">
                  Version Name *
                </label>
                <input
                  type="text"
                  required
                  value={versionName}
                  onChange={(e) => setVersionName(e.target.value)}
                  placeholder="1.0.0"
                  className="w-full rounded-xl liquid-glass-subtle px-3 py-2 text-xs font-mono text-slate-900 dark:text-white"
                />
              </div>
              <div>
                <label className="block text-xs font-medium text-slate-600 dark:text-slate-300 mb-1">
                  Build Code (Number) *
                </label>
                <input
                  type="number"
                  required
                  value={versionCode}
                  onChange={(e) => setVersionCode(e.target.value)}
                  placeholder="100"
                  className="w-full rounded-xl liquid-glass-subtle px-3 py-2 text-xs font-mono text-slate-900 dark:text-white"
                />
              </div>
            </div>

            <div>
              <label className="block text-xs font-medium text-slate-600 dark:text-slate-300 mb-1">
                Short Summary (1-line tagline) *
              </label>
              <input
                type="text"
                required
                value={shortDescription}
                onChange={(e) => setShortDescription(e.target.value)}
                placeholder="Brief headline describing what your app does"
                className="w-full rounded-xl liquid-glass-subtle px-3.5 py-2 text-sm text-slate-900 dark:text-white"
              />
            </div>

            <div>
              <label className="block text-xs font-medium text-slate-600 dark:text-slate-300 mb-1">
                Full App Description *
              </label>
              <textarea
                rows={3}
                required
                value={description}
                onChange={(e) => setDescription(e.target.value)}
                placeholder="Detailed description of features and benefits..."
                className="w-full rounded-xl liquid-glass-subtle px-3.5 py-2 text-sm text-slate-900 dark:text-white"
              />
            </div>

            <div>
              <label className="block text-xs font-medium text-slate-600 dark:text-slate-300 mb-1">
                App Permissions (comma separated)
              </label>
              <input
                type="text"
                value={permissions}
                onChange={(e) => setPermissions(e.target.value)}
                placeholder="INTERNET, ACCESS_NETWORK_STATE"
                className="w-full rounded-xl liquid-glass-subtle px-3.5 py-2 text-xs font-mono text-slate-900 dark:text-white"
              />
            </div>

            <div>
              <label className="block text-xs font-medium text-slate-600 dark:text-slate-300 mb-1">
                What&apos;s New / Release Notes
              </label>
              <input
                type="text"
                value={whatsNew}
                onChange={(e) => setWhatsNew(e.target.value)}
                placeholder="Initial release"
                className="w-full rounded-xl liquid-glass-subtle px-3.5 py-2 text-xs text-slate-900 dark:text-white"
              />
            </div>

            <div className="space-y-1.5 text-xs">
              <label className="block font-medium text-slate-600 dark:text-slate-300">
                APK File (.apk required) *
              </label>
              <input
                type="file"
                accept=".apk"
                required
                onChange={(e) => {
                  setApkFile(e.target.files?.[0] || null);
                  setSubmitFeedback(null);
                }}
                className="w-full text-xs text-slate-500 file:mr-3 file:rounded-lg file:border-0 file:bg-emerald-600 file:px-3 file:py-1.5 file:text-xs file:font-semibold file:text-white"
              />
              {apkFile && (
                <p className="text-[11px] text-emerald-600 dark:text-emerald-400 font-medium truncate">
                  Selected: {apkFile.name} ({formatMb(apkFile.size)})
                </p>
              )}
            </div>

            <div className="grid grid-cols-2 gap-3 text-xs">
              <div>
                <label className="block font-medium text-slate-600 dark:text-slate-300 mb-1">
                  App Icon (PNG / JPG)
                </label>
                <input
                  type="file"
                  accept="image/png,image/jpeg,image/webp"
                  onChange={(e) => setIconFile(e.target.files?.[0] || null)}
                  className="w-full text-[11px] text-slate-500"
                />
              </div>
              <div>
                <label className="block font-medium text-slate-600 dark:text-slate-300 mb-1">
                  Screenshots (up to 5)
                </label>
                <input
                  type="file"
                  multiple
                  accept="image/png,image/jpeg,image/webp"
                  onChange={(e) => setShotFiles(e.target.files)}
                  className="w-full text-[11px] text-slate-500"
                />
              </div>
            </div>

            {submitProgress && (
              <div className="rounded-2xl liquid-glass-subtle p-3 space-y-2 text-xs">
                <div className="flex items-center justify-between gap-2 font-medium text-slate-800 dark:text-slate-100">
                  <span className="truncate">{submitProgress.stage}</span>
                  <span className="font-mono font-bold text-emerald-600 dark:text-emerald-400 shrink-0">
                    {submitProgress.percent}%
                  </span>
                </div>
                <div className="h-2 w-full rounded-full bg-slate-900/15 dark:bg-white/10 overflow-hidden">
                  <div
                    className="h-full rounded-full bg-emerald-500 transition-all duration-200"
                    style={{ width: `${submitProgress.percent}%` }}
                  />
                </div>
                <p className="text-[11px] text-slate-500 tabular-nums">
                  {formatMb(submitProgress.loadedBytes)} / {formatMb(submitProgress.totalBytes)}
                </p>
              </div>
            )}

            {submitFeedback && (
              <div
                className={`rounded-2xl px-3.5 py-2.5 text-xs font-medium flex items-start gap-2 ${
                  submitFeedback.type === 'error'
                    ? 'bg-red-500/15 text-red-600 dark:text-red-400 border border-red-500/30'
                    : 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-300 border border-emerald-500/30'
                }`}
              >
                {submitFeedback.type === 'error' ? (
                  <AlertCircle className="h-4 w-4 shrink-0 mt-0.5" />
                ) : (
                  <CheckCircle2 className="h-4 w-4 shrink-0 mt-0.5" />
                )}
                <span>{submitFeedback.text}</span>
              </div>
            )}

            <button
              type="submit"
              disabled={submittingApp}
              className="w-full rounded-xl py-2.5 text-xs font-semibold text-white liquid-glass-cta disabled:opacity-60"
            >
              {submittingApp
                ? `Uploading APK... ${submitProgress?.percent ?? 0}%`
                : 'Submit for Admin Review'}
            </button>
          </form>

          {/* Submitted Apps List */}
          <div className="lg:col-span-7 space-y-4">
            <h2 className="font-display text-lg font-bold text-slate-900 dark:text-white">
              Your Studio Releases ({apps.length})
            </h2>
            {apps.length === 0 ? (
              <div className="rounded-[28px] liquid-glass p-8 text-center text-sm text-slate-500">
                No submitted applications yet. Use the submission form to upload your first APK.
              </div>
            ) : (
              apps.map((app) => (
                <div key={app.id} className="rounded-[28px] liquid-glass p-5 space-y-4">
                  <div className="flex items-start justify-between gap-4">
                    <div className="flex items-center gap-3.5 min-w-0">
                      <AppIcon src={app.iconUrl} alt={app.name} className="h-12 w-12 rounded-2xl" />
                      <div className="min-w-0">
                        <button
                          type="button"
                          onClick={() => onNavigate(`/app/${app.slug}`)}
                          className="font-display text-base font-bold text-slate-900 dark:text-white hover:text-emerald-500 truncate block"
                        >
                          {app.name}
                        </button>
                        <p className="text-xs text-slate-500 truncate">
                          {app.primaryCategory} · v{app.latestVersion}
                        </p>
                      </div>
                    </div>

                    <div className="text-right shrink-0">
                      <span
                        className={`inline-flex items-center gap-1 text-xs font-semibold capitalize ${
                          app.status === 'published'
                            ? 'text-emerald-500'
                            : app.status === 'pending'
                              ? 'text-amber-500'
                              : 'text-red-500'
                        }`}
                      >
                        {app.status === 'published' ? (
                          <CheckCircle2 className="h-3.5 w-3.5" />
                        ) : (
                          <Clock className="h-3.5 w-3.5" />
                        )}
                        {app.status}
                      </span>
                      <p className="text-[11px] text-slate-500 tabular-nums mt-0.5">
                        {app.downloadCount.toLocaleString()} downloads
                      </p>
                    </div>
                  </div>

                  <div className="flex flex-wrap items-center justify-between gap-2 pt-3 border-t border-slate-900/10 dark:border-white/10">
                    <span className="text-xs text-slate-500">
                      {app.versions.length} APK {app.versions.length === 1 ? 'version' : 'versions'} uploaded
                    </span>
                    <button
                      type="button"
                      onClick={() => {
                        setUpdatingAppId(updatingAppId === app.id ? null : app.id);
                        setNewVerName('');
                        setNewVerCode(String((app.versions[0]?.versionCode || 100) + 1));
                        setNewVerNotes('');
                        setNewVerApk(null);
                        setVerFeedback(null);
                        setVerProgress(null);
                      }}
                      className="inline-flex items-center gap-1.5 rounded-xl px-3 py-1.5 text-xs font-medium liquid-glass-subtle text-emerald-600 dark:text-emerald-400"
                    >
                      <Upload className="h-3.5 w-3.5" />
                      Upload New Version
                    </button>
                  </div>

                  {updatingAppId === app.id && (
                    <form onSubmit={handleUploadNewVersion} className="pt-3 space-y-3 border-t border-slate-900/10 dark:border-white/10">
                      <div className="grid grid-cols-2 gap-3">
                        <div>
                          <label className="block text-[11px] font-medium text-slate-500 mb-1">
                            New Version Name *
                          </label>
                          <input
                            type="text"
                            required
                            value={newVerName}
                            onChange={(e) => setNewVerName(e.target.value)}
                            placeholder="e.g. 1.1.0"
                            className="w-full rounded-xl liquid-glass-subtle px-3 py-2 text-xs font-mono text-slate-900 dark:text-white"
                          />
                        </div>
                        <div>
                          <label className="block text-[11px] font-medium text-slate-500 mb-1">
                            New Build Code *
                          </label>
                          <input
                            type="number"
                            required
                            value={newVerCode}
                            onChange={(e) => setNewVerCode(e.target.value)}
                            placeholder="e.g. 101"
                            className="w-full rounded-xl liquid-glass-subtle px-3 py-2 text-xs font-mono text-slate-900 dark:text-white"
                          />
                        </div>
                      </div>
                      <div>
                        <label className="block text-[11px] font-medium text-slate-500 mb-1">
                          What&apos;s New in this update
                        </label>
                        <input
                          type="text"
                          value={newVerNotes}
                          onChange={(e) => setNewVerNotes(e.target.value)}
                          placeholder="Bug fixes and performance improvements..."
                          className="w-full rounded-xl liquid-glass-subtle px-3 py-2 text-xs text-slate-900 dark:text-white"
                        />
                      </div>
                      <div>
                        <label className="block text-[11px] font-medium text-slate-500 mb-1">
                          Updated APK File (.apk) *
                        </label>
                        <input
                          type="file"
                          accept=".apk"
                          required
                          onChange={(e) => {
                            setNewVerApk(e.target.files?.[0] || null);
                            setVerFeedback(null);
                          }}
                          className="w-full text-xs text-slate-500"
                        />
                        {newVerApk && (
                          <p className="mt-1 text-[11px] text-emerald-600 dark:text-emerald-400 font-medium truncate">
                            Selected: {newVerApk.name} ({formatMb(newVerApk.size)})
                          </p>
                        )}
                      </div>

                      {verProgress && (
                        <div className="rounded-2xl liquid-glass-subtle p-3 space-y-2 text-xs">
                          <div className="flex items-center justify-between gap-2 font-medium text-slate-800 dark:text-slate-100">
                            <span className="truncate">{verProgress.stage}</span>
                            <span className="font-mono font-bold text-emerald-600 dark:text-emerald-400 shrink-0">
                              {verProgress.percent}%
                            </span>
                          </div>
                          <div className="h-2 w-full rounded-full bg-slate-900/15 dark:bg-white/10 overflow-hidden">
                            <div
                              className="h-full rounded-full bg-emerald-500 transition-all duration-200"
                              style={{ width: `${verProgress.percent}%` }}
                            />
                          </div>
                          <p className="text-[11px] text-slate-500 tabular-nums">
                            {formatMb(verProgress.loadedBytes)} / {formatMb(verProgress.totalBytes)}
                          </p>
                        </div>
                      )}

                      {verFeedback && (
                        <div
                          className={`rounded-2xl px-3.5 py-2.5 text-xs font-medium flex items-start gap-2 ${
                            verFeedback.type === 'error'
                              ? 'bg-red-500/15 text-red-600 dark:text-red-400 border border-red-500/30'
                              : 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-300 border border-emerald-500/30'
                          }`}
                        >
                          {verFeedback.type === 'error' ? (
                            <AlertCircle className="h-4 w-4 shrink-0 mt-0.5" />
                          ) : (
                            <CheckCircle2 className="h-4 w-4 shrink-0 mt-0.5" />
                          )}
                          <span>{verFeedback.text}</span>
                        </div>
                      )}

                      <button
                        type="submit"
                        disabled={uploadingVer}
                        className="rounded-xl px-4 py-2 text-xs font-semibold text-white liquid-glass-cta disabled:opacity-60"
                      >
                        {uploadingVer
                          ? `Uploading... ${verProgress?.percent ?? 0}%`
                          : 'Upload APK Update'}
                      </button>
                    </form>
                  )}
                </div>
              ))
            )}
          </div>
        </div>
      )}
    </div>
  );
};
