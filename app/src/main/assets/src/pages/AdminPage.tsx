import React, { useCallback, useEffect, useRef, useState } from 'react';
import {
  Activity,
  AlertCircle,
  BarChart3,
  CheckCircle2,
  FolderPlus,
  Layers,
  Megaphone,
  PackagePlus,
  Pencil,
  Shield,
  ShieldAlert,
  Trash2,
  Upload,
  Users,
  X,
} from 'lucide-react';
import type {
  ApplicationItem,
  AppVersionItem,
  BannerItem,
  CategoryItem,
  NotificationItem,
  ScreenshotItem,
  UserSessionData,
} from '../types/store';
import {
  authFetch,
  authPostFormWithProgress,
  safeReadJson,
  uploadApkWithProgress,
  type UploadProgressInfo,
} from '../lib/firebase';
import { AppIcon } from '../components/AppIcon';

const formatMb = (bytes: number) => `${(bytes / (1024 * 1024)).toFixed(1)} MB`;

interface AdminApp extends ApplicationItem {
  versions: AppVersionItem[];
  screenshots?: ScreenshotItem[];
}

interface AdminOverview {
  metrics: {
    totalApps: number;
    totalVersions: number;
    totalDownloads: number;
    totalUsers: number;
    totalCategories: number;
    dailyDownloads: number;
    weeklyDownloads: number;
    monthlyDownloads: number;
  };
  topApps: Array<{
    id: number;
    name: string;
    slug: string;
    primaryCategory: string;
    downloadCount: number;
    ratingAvg: string;
    status: string;
  }>;
  topSearches: Array<{ query: string; searches: number }>;
  recentLogs: Array<{
    id: number;
    action: string;
    targetType: string;
    targetId: string;
    details: string;
    createdAt: string;
  }>;
}

interface AdminUserRow {
  id: number;
  email: string;
  role: string;
  isBlocked: boolean;
  emailVerified: boolean;
  createdAt: string;
  displayName: string | null;
  developerId: number | null;
  studioName: string | null;
  developerBio: string | null;
  developerWebsite: string | null;
  developerSupportEmail: string | null;
  developerAvatarUrl: string | null;
  developerVerified: boolean | null;
  developerStatus: string | null;
}

interface AdminReviewRow {
  id: number;
  rating: number;
  title: string;
  body: string;
  reportedCount: number;
  status: string;
  createdAt: string;
  appName: string;
  authorEmail: string;
}

interface AdminPageProps {
  session: UserSessionData | null;
  onNavigate: (path: string) => void;
}

const DEFAULT_CATEGORIES = [
  'Games', 'Action', 'Adventure', 'Racing', 'Entertainment', 'Music & Audio',
  'Social', 'Education', 'Photography', 'Productivity', 'Tools',
  'Communication', 'Personalization', 'Video Players', 'Utilities',
];

export const AdminPage: React.FC<AdminPageProps> = ({ session, onNavigate }) => {
  const [tab, setTab] = useState<'overview' | 'apps' | 'apks' | 'users' | 'content'>('overview');
  const [overview, setOverview] = useState<AdminOverview | null>(null);
  const [apps, setApps] = useState<AdminApp[]>([]);
  const [users, setUsers] = useState<AdminUserRow[]>([]);
  const [reviews, setReviews] = useState<AdminReviewRow[]>([]);
  const [heroBannerEnabled, setHeroBannerEnabled] = useState(true);
  const [banners, setBanners] = useState<BannerItem[]>([]);
  const [categories, setCategories] = useState<CategoryItem[]>([]);
  const [announcements, setAnnouncements] = useState<NotificationItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [notice, setNotice] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  // Add new app form (NO Package ID requested)
  const [newAppName, setNewAppName] = useState('');
  const [newAppDev, setNewAppDev] = useState('SpiderStore Certified');
  const [newAppCat, setNewAppCat] = useState('Utilities');
  const [newAppSummary, setNewAppSummary] = useState('');
  const [newAppDesc, setNewAppDesc] = useState('');
  const [newAppWhatsNew, setNewAppWhatsNew] = useState('Initial release');
  const [newAppVer, setNewAppVer] = useState('1.0.0');
  const [newAppCode, setNewAppCode] = useState('100');
  const [newAppMinAndroid, setNewAppMinAndroid] = useState('Android 9.0+');
  const [newAppPerms, setNewAppPerms] = useState('INTERNET, ACCESS_NETWORK_STATE');
  const [newAppApk, setNewAppApk] = useState<File | null>(null);
  const [newAppIcon, setNewAppIcon] = useState<File | null>(null);
  const [newAppShots, setNewAppShots] = useState<FileList | null>(null);
  const [creatingApp, setCreatingApp] = useState(false);
  const [createProgress, setCreateProgress] = useState<UploadProgressInfo | null>(null);
  const [createFeedback, setCreateFeedback] = useState<{ type: 'error' | 'success'; text: string } | null>(null);
  const createFormRef = useRef<HTMLFormElement | null>(null);

  // Edit existing app state
  const [editingApp, setEditingApp] = useState<AdminApp | null>(null);
  const [editName, setEditName] = useState('');
  const [editDev, setEditDev] = useState('');
  const [editCat, setEditCat] = useState('');
  const [editMinAndroid, setEditMinAndroid] = useState('');
  const [editLatestVer, setEditLatestVer] = useState('');
  const [editSummary, setEditSummary] = useState('');
  const [editDesc, setEditDesc] = useState('');
  const [editWhatsNew, setEditWhatsNew] = useState('');
  const [editPerms, setEditPerms] = useState('');
  const [editStatus, setEditStatus] = useState('published');
  const [editFeatured, setEditFeatured] = useState(false);
  const [editTrending, setEditTrending] = useState(false);
  const [editEditors, setEditEditors] = useState(false);
  const [editRecommended, setEditRecommended] = useState(false);
  const [editIconFile, setEditIconFile] = useState<File | null>(null);
  const [editShotFiles, setEditShotFiles] = useState<FileList | null>(null);
  const [savingEdit, setSavingEdit] = useState(false);

  // Upload APK version form
  const [selectedAppId, setSelectedAppId] = useState<number>(0);
  const [verName, setVerName] = useState('');
  const [verCode, setVerCode] = useState('');
  const [verNotes, setVerNotes] = useState('');
  const [verApk, setVerApk] = useState<File | null>(null);
  const [uploadingVer, setUploadingVer] = useState(false);
  const [verProgress, setVerProgress] = useState<UploadProgressInfo | null>(null);
  const [verFeedback, setVerFeedback] = useState<{ type: 'error' | 'success'; text: string } | null>(null);
  const verFormRef = useRef<HTMLFormElement | null>(null);

  // Banner create / edit management
  const [editingBannerId, setEditingBannerId] = useState<number | null>(null);
  const [bannerAppId, setBannerAppId] = useState('');
  const [bannerTitle, setBannerTitle] = useState('');
  const [bannerSubtitle, setBannerSubtitle] = useState('');
  const [bannerUrl, setBannerUrl] = useState('/src/assets/images/hero_liquid_showcase_1797494212207.jpg');
  const [bannerFile, setBannerFile] = useState<File | null>(null);
  const [bannerBusy, setBannerBusy] = useState(false);

  // Category & Announcement management
  const [editingCatId, setEditingCatId] = useState<number | null>(null);
  const [catName, setCatName] = useState('');
  const [catDesc, setCatDesc] = useState('');
  const [annTitle, setAnnTitle] = useState('');
  const [annMsg, setAnnMsg] = useState('');

  // Developer studio edit state
  const [editingUserDev, setEditingUserDev] = useState<AdminUserRow | null>(null);
  const [devStudioName, setDevStudioName] = useState('');
  const [devBio, setDevBio] = useState('');
  const [devWebsite, setDevWebsite] = useState('');
  const [devAvatarFile, setDevAvatarFile] = useState<File | null>(null);

  const flash = (msg: string, isErr = false) => {
    if (isErr) {
      setError(msg);
      setNotice(null);
    } else {
      setNotice(msg);
      setError(null);
    }
  };

  const loadAll = useCallback(async () => {
    if (!session || session.user.role !== 'admin') return;
    setLoading(true);
    try {
      const [ovRes, appsRes, usersRes, revRes, contRes] = await Promise.all([
        authFetch('/api/admin/overview'),
        authFetch('/api/admin/apps'),
        authFetch('/api/admin/users'),
        authFetch('/api/admin/reviews'),
        authFetch('/api/admin/content'),
      ]);
      if (ovRes.ok) setOverview(await ovRes.json());
      if (appsRes.ok) {
        const d = await appsRes.json();
        const loadedApps = (d.apps || []) as AdminApp[];
        setApps(loadedApps);
        setSelectedAppId((prev) => prev || loadedApps[0]?.id || 0);
        setEditingApp((prev) => (prev ? loadedApps.find((a) => a.id === prev.id) || null : null));
      }
      if (usersRes.ok) setUsers((await usersRes.json()).users || []);
      if (revRes.ok) setReviews((await revRes.json()).reviews || []);
      if (contRes.ok) {
        const cd = await contRes.json();
        setHeroBannerEnabled(cd.heroBannerEnabled !== false);
        setBanners(cd.banners || []);
        setCategories(cd.categories || []);
        setAnnouncements(cd.announcements || []);
      }
    } catch (err) {
      flash(err instanceof Error ? err.message : 'Unable to load admin console.', true);
    } finally {
      setLoading(false);
    }
  }, [session]);

  useEffect(() => {
    loadAll();
  }, [loadAll]);

  const startEditingApp = (app: AdminApp) => {
    setEditingApp(app);
    setEditName(app.name);
    setEditDev(app.developerName);
    setEditCat(app.primaryCategory);
    setEditMinAndroid(app.minAndroid);
    setEditLatestVer(app.latestVersion);
    setEditSummary(app.shortDescription);
    setEditDesc(app.description);
    setEditWhatsNew(app.whatsNew || '');
    setEditPerms((app.permissions || []).join(', '));
    setEditStatus(app.status);
    setEditFeatured(app.isFeatured);
    setEditTrending(app.isTrending);
    setEditEditors(app.isEditorsChoice);
    setEditRecommended(app.isRecommended);
    setEditIconFile(null);
    setEditShotFiles(null);
  };

  if (!session || session.user.role !== 'admin') {
    return (
      <div className="mx-auto max-w-2xl px-4 pt-12">
        <div className="rounded-[28px] liquid-glass p-10 text-center space-y-4">
          <ShieldAlert className="h-10 w-10 text-red-500 mx-auto" />
          <h1 className="font-display text-2xl font-bold text-slate-900 dark:text-white">
            Administrator Access Required
          </h1>
          <p className="text-sm text-slate-600 dark:text-slate-300">
            This console is restricted to authorized SpiderStore administrators.
          </p>
          <button
            type="button"
            onClick={() => onNavigate(session ? '/' : '/account')}
            className="rounded-xl px-5 py-2.5 text-xs font-semibold text-white liquid-glass-cta"
          >
            {session ? 'Return to Store' : 'Sign In'}
          </button>
        </div>
      </div>
    );
  }

  const categoryChoices =
    categories.length > 0 ? categories.map((c) => c.name) : DEFAULT_CATEGORIES;

  const handleCreateApp = async (e: React.FormEvent) => {
    e.preventDefault();
    setCreateFeedback(null);
    setError(null);
    setNotice(null);

    if (newAppApk && !newAppApk.name.toLowerCase().endsWith('.apk')) {
      const msg = 'Please select a valid .apk file.';
      setCreateFeedback({ type: 'error', text: msg });
      flash(msg, true);
      return;
    }

    setCreatingApp(true);
    setCreateProgress(
      newAppApk
        ? { percent: 1, loadedBytes: 0, totalBytes: newAppApk.size, stage: 'Preparing APK upload...' }
        : { percent: 15, loadedBytes: 0, totalBytes: 1, stage: 'Publishing application...' },
    );

    try {
      const fd = new FormData();
      fd.append('name', newAppName);
      fd.append('developerName', newAppDev);
      fd.append('primaryCategory', newAppCat);
      fd.append('shortDescription', newAppSummary);
      fd.append('description', newAppDesc);
      fd.append('whatsNew', newAppWhatsNew);
      fd.append('versionName', newAppVer);
      fd.append('versionCode', newAppCode);
      fd.append('minAndroid', newAppMinAndroid);
      fd.append('permissions', newAppPerms);
      fd.append('status', 'published');
      fd.append('isFeatured', 'true');

      if (newAppApk) {
        const uploadedApkId = await uploadApkWithProgress(newAppApk, setCreateProgress);
        fd.append('uploadedApkId', uploadedApkId);
        setCreateProgress({
          percent: 99,
          loadedBytes: newAppApk.size,
          totalBytes: newAppApk.size,
          stage: 'Scanning APK & publishing app (99%)...',
        });
      }

      if (newAppIcon) fd.append('icon', newAppIcon);
      if (newAppShots) {
        Array.from(newAppShots).slice(0, 5).forEach((f) => fd.append('screenshots', f));
      }

      const data = await authPostFormWithProgress<{ application: ApplicationItem }>(
        '/api/admin/apps',
        fd,
        (pct) => {
          if (!newAppApk) {
            setCreateProgress({
              percent: Math.max(15, Math.min(99, pct)),
              loadedBytes: pct,
              totalBytes: 100,
              stage: `Publishing app (${pct}%)...`,
            });
          }
        },
      );

      const okMsg = `Published ${data.application.name} live to SpiderStore.`;
      setCreateFeedback({ type: 'success', text: okMsg });
      flash(okMsg);
      setNewAppName('');
      setNewAppSummary('');
      setNewAppDesc('');
      setNewAppApk(null);
      setNewAppIcon(null);
      setNewAppShots(null);
      createFormRef.current?.reset();
      await loadAll();
    } catch (err) {
      const errMsg = err instanceof Error ? err.message : 'Failed to create app.';
      setCreateFeedback({ type: 'error', text: errMsg });
      flash(errMsg, true);
    } finally {
      setCreatingApp(false);
      setCreateProgress(null);
    }
  };

  const handleSaveEditApp = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!editingApp) return;
    setSavingEdit(true);
    try {
      const fd = new FormData();
      fd.append('name', editName);
      fd.append('developerName', editDev);
      fd.append('primaryCategory', editCat);
      fd.append('minAndroid', editMinAndroid);
      fd.append('latestVersion', editLatestVer);
      fd.append('shortDescription', editSummary);
      fd.append('description', editDesc);
      fd.append('whatsNew', editWhatsNew);
      fd.append('permissions', editPerms);
      fd.append('status', editStatus);
      fd.append('isFeatured', String(editFeatured));
      fd.append('isTrending', String(editTrending));
      fd.append('isEditorsChoice', String(editEditors));
      fd.append('isRecommended', String(editRecommended));
      if (editIconFile) fd.append('icon', editIconFile);
      if (editShotFiles) {
        Array.from(editShotFiles).slice(0, 8).forEach((f) => fd.append('screenshots', f));
      }

      const res = await authFetch(`/api/admin/apps/${editingApp.id}`, {
        method: 'PATCH',
        body: fd,
      });
      const data = await safeReadJson<{ application?: ApplicationItem; error?: string }>(res);
      if (!res.ok || !data.application) throw new Error(data.error || 'Failed to update app.');
      flash(`Saved all changes for ${data.application.name}.`);
      setEditingApp(null);
      await loadAll();
    } catch (err) {
      flash(err instanceof Error ? err.message : 'Update failed.', true);
    } finally {
      setSavingEdit(false);
    }
  };

  const handleDeleteScreenshot = async (shotId: number) => {
    try {
      const res = await authFetch(`/api/admin/screenshots/${shotId}`, { method: 'DELETE' });
      if (!res.ok) throw new Error('Failed to remove screenshot.');
      flash('Screenshot removed.');
      await loadAll();
    } catch (err) {
      flash(err instanceof Error ? err.message : 'Remove failed.', true);
    }
  };

  const handlePatchApp = async (appId: number, patch: Record<string, unknown>) => {
    try {
      const res = await authFetch(`/api/admin/apps/${appId}`, {
        method: 'PATCH',
        body: JSON.stringify(patch),
      });
      if (!res.ok) throw new Error('Update failed.');
      flash('Application updated.');
      await loadAll();
    } catch (err) {
      flash(err instanceof Error ? err.message : 'Update failed.', true);
    }
  };

  const handleDeleteApp = async (appId: number) => {
    try {
      const res = await authFetch(`/api/admin/apps/${appId}`, { method: 'DELETE' });
      if (!res.ok) throw new Error('Delete failed.');
      if (editingApp?.id === appId) setEditingApp(null);
      flash('Application deleted.');
      await loadAll();
    } catch (err) {
      flash(err instanceof Error ? err.message : 'Delete failed.', true);
    }
  };

  const handleUploadVersion = async (e: React.FormEvent) => {
    e.preventDefault();
    setVerFeedback(null);
    setError(null);
    setNotice(null);

    if (!selectedAppId || !verApk) {
      const msg = 'Please select an application and a valid .apk file.';
      setVerFeedback({ type: 'error', text: msg });
      flash(msg, true);
      return;
    }
    if (!verApk.name.toLowerCase().endsWith('.apk')) {
      const msg = 'Selected file must end with .apk';
      setVerFeedback({ type: 'error', text: msg });
      flash(msg, true);
      return;
    }

    setUploadingVer(true);
    setVerProgress({
      percent: 1,
      loadedBytes: 0,
      totalBytes: verApk.size,
      stage: 'Preparing APK upload...',
    });

    try {
      const uploadedApkId = await uploadApkWithProgress(verApk, setVerProgress);
      setVerProgress({
        percent: 99,
        loadedBytes: verApk.size,
        totalBytes: verApk.size,
        stage: 'Scanning APK & saving version (99%)...',
      });

      const fd = new FormData();
      fd.append('versionName', verName);
      fd.append('versionCode', verCode);
      fd.append('releaseNotes', verNotes);
      fd.append('uploadedApkId', uploadedApkId);

      await authPostFormWithProgress(`/api/admin/apps/${selectedAppId}/versions`, fd);

      const okMsg = `Uploaded v${verName}. Saved users notified.`;
      setVerFeedback({ type: 'success', text: okMsg });
      flash(okMsg);
      setVerName('');
      setVerCode('');
      setVerNotes('');
      setVerApk(null);
      verFormRef.current?.reset();
      await loadAll();
    } catch (err) {
      const errMsg = err instanceof Error ? err.message : 'Upload failed.';
      setVerFeedback({ type: 'error', text: errMsg });
      flash(errMsg, true);
    } finally {
      setUploadingVer(false);
      setVerProgress(null);
    }
  };

  const handleDeleteVersion = async (versionId: number) => {
    try {
      const res = await authFetch(`/api/admin/versions/${versionId}`, { method: 'DELETE' });
      if (!res.ok) throw new Error('Failed to remove APK version.');
      flash('APK version removed.');
      await loadAll();
    } catch (err) {
      flash(err instanceof Error ? err.message : 'Delete failed.', true);
    }
  };

  const handleUpdateUser = async (userId: number, patch: Record<string, unknown>) => {
    try {
      const res = await authFetch(`/api/admin/users/${userId}`, {
        method: 'PATCH',
        body: JSON.stringify(patch),
      });
      const data = await safeReadJson<{ error?: string }>(res);
      if (!res.ok) throw new Error(data.error || 'Failed to update user.');
      flash('Account updated.');
      await loadAll();
    } catch (err) {
      flash(err instanceof Error ? err.message : 'Failed.', true);
    }
  };

  const handleSaveDevDetails = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!editingUserDev) return;
    try {
      const res = await authFetch(`/api/admin/users/${editingUserDev.id}`, {
        method: 'PATCH',
        body: JSON.stringify({
          studioName: devStudioName,
          developerBio: devBio,
          developerWebsite: devWebsite,
        }),
      });
      if (!res.ok) throw new Error('Unable to update developer info.');
      if (devAvatarFile && editingUserDev.developerId) {
        const fd = new FormData();
        fd.append('avatar', devAvatarFile);
        const avRes = await authFetch(`/api/admin/developers/${editingUserDev.developerId}/avatar`, {
          method: 'POST',
          body: fd,
        });
        if (!avRes.ok) throw new Error('Unable to upload developer avatar.');
      }
      flash('Developer studio updated.');
      setEditingUserDev(null);
      setDevAvatarFile(null);
      await loadAll();
    } catch (err) {
      flash(err instanceof Error ? err.message : 'Update failed.', true);
    }
  };

  const handleModerateReview = async (reviewId: number, status: 'visible' | 'hidden') => {
    const res = await authFetch(`/api/admin/reviews/${reviewId}`, {
      method: 'PATCH',
      body: JSON.stringify({ status }),
    });
    if (res.ok) {
      flash(`Review marked ${status}.`);
      await loadAll();
    }
  };

  const handleToggleGlobalBanner = async () => {
    try {
      const next = !heroBannerEnabled;
      const res = await authFetch('/api/admin/settings', {
        method: 'PATCH',
        body: JSON.stringify({ heroBannerEnabled: next }),
      });
      if (!res.ok) throw new Error('Failed to toggle hero banner.');
      setHeroBannerEnabled(next);
      flash(`Homepage Hero Banner turned ${next ? 'ON' : 'OFF'}.`);
    } catch (err) {
      flash(err instanceof Error ? err.message : 'Toggle failed.', true);
    }
  };

  const handleSaveBanner = async (e: React.FormEvent) => {
    e.preventDefault();
    setBannerBusy(true);
    try {
      const fd = new FormData();
      fd.append('appId', String(bannerAppId || apps[0]?.id || ''));
      fd.append('title', bannerTitle);
      fd.append('subtitle', bannerSubtitle);
      if (bannerFile) {
        fd.append('bannerImage', bannerFile);
      } else {
        fd.append('bannerUrl', bannerUrl);
      }

      const url = editingBannerId
        ? `/api/admin/banners/${editingBannerId}`
        : '/api/admin/banners';
      const res = await authFetch(url, {
        method: editingBannerId ? 'PATCH' : 'POST',
        body: fd,
      });
      const data = await safeReadJson<{ error?: string }>(res);
      if (!res.ok) throw new Error(data.error || 'Failed to save banner.');
      flash(editingBannerId ? 'Banner updated.' : 'Hero banner added.');
      setEditingBannerId(null);
      setBannerTitle('');
      setBannerSubtitle('');
      setBannerFile(null);
      await loadAll();
    } catch (err) {
      flash(err instanceof Error ? err.message : 'Banner save failed.', true);
    } finally {
      setBannerBusy(false);
    }
  };

  const selectedApp = apps.find((a) => a.id === selectedAppId) || apps[0];

  return (
    <div className="mx-auto max-w-7xl px-4 sm:px-6 pt-6 space-y-8">
      <div className="rounded-[28px] liquid-glass p-6 sm:p-8 flex flex-col md:flex-row md:items-center justify-between gap-4">
        <div className="flex items-center gap-3">
          <div className="h-11 w-11 rounded-2xl liquid-glass-cta flex items-center justify-center text-white">
            <Shield className="h-5 w-5" />
          </div>
          <div>
            <h1 className="font-display text-2xl font-bold text-slate-900 dark:text-white">
              SpiderStore Admin Console
            </h1>
            <p className="text-xs text-slate-500 dark:text-slate-400">
              Manage apps, versions, banners, categories, developers, and community reviews.
            </p>
          </div>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          {[
            { id: 'overview', label: 'Overview', icon: BarChart3 },
            { id: 'apps', label: 'Applications', icon: Layers },
            { id: 'apks', label: 'APK Storage', icon: Upload },
            { id: 'users', label: 'Users & Reviews', icon: Users },
            { id: 'content', label: 'Banners & Content', icon: Megaphone },
          ].map((item) => {
            const Icon = item.icon;
            return (
              <button
                key={item.id}
                type="button"
                onClick={() => setTab(item.id as typeof tab)}
                className={`inline-flex items-center gap-1.5 rounded-xl px-3.5 py-2 text-xs font-medium whitespace-nowrap ${
                  tab === item.id
                    ? 'text-white liquid-glass-cta'
                    : 'liquid-glass-subtle text-slate-700 dark:text-slate-200'
                }`}
              >
                <Icon className="h-3.5 w-3.5" />
                {item.label}
              </button>
            );
          })}
        </div>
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

      {loading && <div className="h-56 rounded-[28px] liquid-glass animate-pulse" />}

      {!loading && tab === 'overview' && overview && (
        <div className="space-y-8">
          <div className="grid grid-cols-2 sm:grid-cols-4 gap-4 tabular-nums">
            {[
              { label: 'Total Applications', value: overview.metrics.totalApps },
              { label: 'APK Versions', value: overview.metrics.totalVersions },
              { label: 'Catalog Downloads', value: overview.metrics.totalDownloads.toLocaleString() },
              { label: 'Registered Users', value: overview.metrics.totalUsers },
              { label: 'Categories', value: overview.metrics.totalCategories },
              { label: '24h Downloads', value: overview.metrics.dailyDownloads },
              { label: '7d Downloads', value: overview.metrics.weeklyDownloads },
              { label: '30d Downloads', value: overview.metrics.monthlyDownloads },
            ].map((kpi) => (
              <div key={kpi.label} className="rounded-3xl liquid-glass p-5">
                <p className="text-xs text-slate-500 dark:text-slate-400">{kpi.label}</p>
                <p className="mt-2 font-display text-2xl font-bold text-slate-900 dark:text-white">
                  {kpi.value}
                </p>
              </div>
            ))}
          </div>

          <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
            <div className="rounded-[28px] liquid-glass p-6 space-y-4">
              <h2 className="font-display text-base font-bold text-slate-900 dark:text-white">
                Top Popular Applications
              </h2>
              <div className="space-y-2.5 text-xs tabular-nums">
                {overview.topApps.map((a) => (
                  <div key={a.id} className="flex items-center justify-between gap-2 py-1.5 border-b border-slate-900/10 dark:border-white/10 last:border-0">
                    <button
                      type="button"
                      onClick={() => onNavigate(`/app/${a.slug}`)}
                      className="font-medium text-slate-900 dark:text-white hover:text-emerald-500 truncate text-left"
                    >
                      {a.name}
                    </button>
                    <span className="text-slate-500 shrink-0">{a.downloadCount.toLocaleString()}</span>
                  </div>
                ))}
              </div>
            </div>

            <div className="rounded-[28px] liquid-glass p-6 space-y-4">
              <h2 className="font-display text-base font-bold text-slate-900 dark:text-white">
                Most Searched Queries
              </h2>
              {overview.topSearches.length === 0 ? (
                <p className="text-xs text-slate-500">No search logs recorded yet.</p>
              ) : (
                <div className="space-y-2.5 text-xs tabular-nums">
                  {overview.topSearches.map((s) => (
                    <div key={s.query} className="flex items-center justify-between py-1.5 border-b border-slate-900/10 dark:border-white/10 last:border-0">
                      <span className="text-slate-900 dark:text-white truncate">{s.query}</span>
                      <span className="text-slate-500">{s.searches} hits</span>
                    </div>
                  ))}
                </div>
              )}
            </div>

            <div className="rounded-[28px] liquid-glass p-6 space-y-4">
              <h2 className="font-display text-base font-bold text-slate-900 dark:text-white flex items-center gap-2">
                <Activity className="h-4 w-4 text-emerald-500" />
                Recent Audit Logs
              </h2>
              {overview.recentLogs.length === 0 ? (
                <p className="text-xs text-slate-500">No administrative actions recorded yet.</p>
              ) : (
                <div className="space-y-2.5 text-xs">
                  {overview.recentLogs.slice(0, 8).map((log) => (
                    <div key={log.id} className="py-1.5 border-b border-slate-900/10 dark:border-white/10 last:border-0">
                      <p className="font-mono font-semibold text-emerald-500">{log.action}</p>
                      <p className="text-slate-600 dark:text-slate-300 truncate">{log.details}</p>
                    </div>
                  ))}
                </div>
              )}
            </div>
          </div>
        </div>
      )}

      {!loading && tab === 'apps' && (
        <div className="space-y-8">
          {/* Edit Application Drawer/Panel */}
          {editingApp && (
            <form onSubmit={handleSaveEditApp} className="rounded-[28px] liquid-glass p-6 sm:p-8 space-y-5 border border-emerald-500/30">
              <div className="flex items-center justify-between gap-4">
                <div className="flex items-center gap-3">
                  <AppIcon src={editingApp.iconUrl} alt={editingApp.name} className="h-11 w-11 rounded-2xl" />
                  <div>
                    <h2 className="font-display text-lg font-bold text-slate-900 dark:text-white">
                      Edit App: {editingApp.name}
                    </h2>
                    <p className="text-xs text-slate-500">Update any metadata, status, icon, or screenshots.</p>
                  </div>
                </div>
                <button
                  type="button"
                  onClick={() => setEditingApp(null)}
                  className="h-9 w-9 rounded-full liquid-glass-subtle flex items-center justify-center text-slate-500 hover:text-white"
                  aria-label="Close editor"
                >
                  <X className="h-4 w-4" />
                </button>
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4 text-xs">
                <div>
                  <label className="block font-medium text-slate-600 dark:text-slate-300 mb-1">App Name *</label>
                  <input
                    type="text"
                    required
                    value={editName}
                    onChange={(e) => setEditName(e.target.value)}
                    className="w-full rounded-xl liquid-glass-subtle px-3 py-2 text-slate-900 dark:text-white"
                  />
                </div>
                <div>
                  <label className="block font-medium text-slate-600 dark:text-slate-300 mb-1">Developer Studio *</label>
                  <input
                    type="text"
                    required
                    value={editDev}
                    onChange={(e) => setEditDev(e.target.value)}
                    className="w-full rounded-xl liquid-glass-subtle px-3 py-2 text-slate-900 dark:text-white"
                  />
                </div>
                <div>
                  <label className="block font-medium text-slate-600 dark:text-slate-300 mb-1">Category *</label>
                  <select
                    value={editCat}
                    onChange={(e) => setEditCat(e.target.value)}
                    className="w-full rounded-xl liquid-glass-subtle px-3 py-2 text-slate-900 dark:text-white bg-transparent"
                  >
                    {categoryChoices.map((c) => (
                      <option key={c} value={c} className="bg-slate-900 text-white">{c}</option>
                    ))}
                  </select>
                </div>
                <div>
                  <label className="block font-medium text-slate-600 dark:text-slate-300 mb-1">Status</label>
                  <select
                    value={editStatus}
                    onChange={(e) => setEditStatus(e.target.value)}
                    className="w-full rounded-xl liquid-glass-subtle px-3 py-2 text-slate-900 dark:text-white bg-transparent"
                  >
                    <option value="published" className="bg-slate-900 text-white">Published</option>
                    <option value="pending" className="bg-slate-900 text-white">Pending</option>
                    <option value="unpublished" className="bg-slate-900 text-white">Unpublished</option>
                    <option value="rejected" className="bg-slate-900 text-white">Rejected</option>
                  </select>
                </div>
                <div>
                  <label className="block font-medium text-slate-600 dark:text-slate-300 mb-1">Latest Version Label</label>
                  <input
                    type="text"
                    value={editLatestVer}
                    onChange={(e) => setEditLatestVer(e.target.value)}
                    className="w-full rounded-xl liquid-glass-subtle px-3 py-2 font-mono text-slate-900 dark:text-white"
                  />
                </div>
                <div>
                  <label className="block font-medium text-slate-600 dark:text-slate-300 mb-1">Minimum Android Version</label>
                  <input
                    type="text"
                    value={editMinAndroid}
                    onChange={(e) => setEditMinAndroid(e.target.value)}
                    className="w-full rounded-xl liquid-glass-subtle px-3 py-2 text-slate-900 dark:text-white"
                  />
                </div>
                <div className="sm:col-span-2">
                  <label className="block font-medium text-slate-600 dark:text-slate-300 mb-1">Short Summary (1-line tagline) *</label>
                  <input
                    type="text"
                    required
                    value={editSummary}
                    onChange={(e) => setEditSummary(e.target.value)}
                    className="w-full rounded-xl liquid-glass-subtle px-3 py-2 text-slate-900 dark:text-white"
                  />
                </div>
              </div>

              <div className="grid grid-cols-1 lg:grid-cols-2 gap-4 text-xs">
                <div>
                  <label className="block font-medium text-slate-600 dark:text-slate-300 mb-1">Full Description *</label>
                  <textarea
                    rows={4}
                    required
                    value={editDesc}
                    onChange={(e) => setEditDesc(e.target.value)}
                    className="w-full rounded-xl liquid-glass-subtle px-3 py-2 text-slate-900 dark:text-white"
                  />
                </div>
                <div className="space-y-3">
                  <div>
                    <label className="block font-medium text-slate-600 dark:text-slate-300 mb-1">What&apos;s New / Release Notes</label>
                    <textarea
                      rows={2}
                      value={editWhatsNew}
                      onChange={(e) => setEditWhatsNew(e.target.value)}
                      className="w-full rounded-xl liquid-glass-subtle px-3 py-2 text-slate-900 dark:text-white"
                    />
                  </div>
                  <div>
                    <label className="block font-medium text-slate-600 dark:text-slate-300 mb-1">Permissions (comma-separated)</label>
                    <input
                      type="text"
                      value={editPerms}
                      onChange={(e) => setEditPerms(e.target.value)}
                      className="w-full rounded-xl liquid-glass-subtle px-3 py-2 font-mono text-slate-900 dark:text-white"
                    />
                  </div>
                </div>
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-2 gap-4 text-xs">
                <div>
                  <label className="block font-medium text-slate-600 dark:text-slate-300 mb-1">Replace App Icon (PNG/JPG/WEBP)</label>
                  <input
                    type="file"
                    accept="image/png,image/jpeg,image/webp"
                    onChange={(e) => setEditIconFile(e.target.files?.[0] || null)}
                    className="w-full text-[11px] text-slate-500"
                  />
                </div>
                <div>
                  <label className="block font-medium text-slate-600 dark:text-slate-300 mb-1">Add Extra Screenshots (PNG/JPG)</label>
                  <input
                    type="file"
                    multiple
                    accept="image/png,image/jpeg,image/webp"
                    onChange={(e) => setEditShotFiles(e.target.files)}
                    className="w-full text-[11px] text-slate-500"
                  />
                </div>
              </div>

              {editingApp.screenshots && editingApp.screenshots.length > 0 && (
                <div className="space-y-2 text-xs">
                  <p className="font-medium text-slate-600 dark:text-slate-300">Current Screenshots (click X to delete)</p>
                  <div className="flex gap-3 overflow-x-auto pb-1">
                    {editingApp.screenshots.map((shot) => (
                      <div key={shot.id} className="relative shrink-0 h-28 rounded-xl overflow-hidden liquid-glass-subtle">
                        <img src={shot.imageUrl} alt={shot.caption} className="h-full w-auto object-cover" />
                        <button
                          type="button"
                          onClick={() => handleDeleteScreenshot(shot.id)}
                          aria-label="Delete screenshot"
                          className="absolute top-1.5 right-1.5 h-6 w-6 rounded-full bg-black/75 text-white flex items-center justify-center hover:bg-red-600"
                        >
                          <X className="h-3.5 w-3.5" />
                        </button>
                      </div>
                    ))}
                  </div>
                </div>
              )}

              <div className="flex flex-wrap items-center gap-3 pt-1 text-xs">
                {[
                  { label: 'Featured', value: editFeatured, setter: setEditFeatured },
                  { label: 'Trending', value: editTrending, setter: setEditTrending },
                  { label: "Editor's Choice", value: editEditors, setter: setEditEditors },
                  { label: 'Recommended', value: editRecommended, setter: setEditRecommended },
                ].map((flag) => (
                  <label key={flag.label} className="inline-flex items-center gap-2 cursor-pointer text-slate-700 dark:text-slate-200">
                    <input
                      type="checkbox"
                      checked={flag.value}
                      onChange={(e) => flag.setter(e.target.checked)}
                      className="rounded"
                    />
                    {flag.label}
                  </label>
                ))}
              </div>

              <div className="flex items-center gap-3">
                <button
                  type="submit"
                  disabled={savingEdit}
                  className="rounded-xl px-6 py-2.5 text-xs font-semibold text-white liquid-glass-cta"
                >
                  {savingEdit ? 'Saving Changes...' : 'Save All Changes'}
                </button>
                <button
                  type="button"
                  onClick={() => setEditingApp(null)}
                  className="rounded-xl px-5 py-2.5 text-xs font-medium liquid-glass-subtle text-slate-600 dark:text-slate-300"
                >
                  Cancel
                </button>
              </div>
            </form>
          )}

          <div className="grid grid-cols-1 lg:grid-cols-12 gap-8 items-start">
            <form ref={createFormRef} onSubmit={handleCreateApp} className="lg:col-span-4 rounded-[28px] liquid-glass p-6 space-y-3.5">
              <h2 className="font-display text-base font-bold text-slate-900 dark:text-white flex items-center gap-2">
                <PackagePlus className="h-4 w-4 text-emerald-500" />
                Add &amp; Publish Application
              </h2>

              <div>
                <label className="block text-[11px] font-medium text-slate-500 mb-1">App Name *</label>
                <input
                  type="text"
                  required
                  value={newAppName}
                  onChange={(e) => setNewAppName(e.target.value)}
                  placeholder="e.g. Kishanfy"
                  className="w-full rounded-xl liquid-glass-subtle px-3.5 py-2 text-xs text-slate-900 dark:text-white"
                />
              </div>

              <div>
                <label className="block text-[11px] font-medium text-slate-500 mb-1">Developer / Studio Name *</label>
                <input
                  type="text"
                  required
                  value={newAppDev}
                  onChange={(e) => setNewAppDev(e.target.value)}
                  placeholder="e.g. Dev Parihar"
                  className="w-full rounded-xl liquid-glass-subtle px-3.5 py-2 text-xs text-slate-900 dark:text-white"
                />
              </div>

              <div className="grid grid-cols-2 gap-2">
                <div>
                  <label className="block text-[11px] font-medium text-slate-500 mb-1">Category *</label>
                  <select
                    value={newAppCat}
                    onChange={(e) => setNewAppCat(e.target.value)}
                    className="w-full rounded-xl liquid-glass-subtle px-3 py-2 text-xs text-slate-900 dark:text-white bg-transparent"
                  >
                    {categoryChoices.map((c) => (
                      <option key={c} value={c} className="bg-slate-900 text-white">{c}</option>
                    ))}
                  </select>
                </div>
                <div>
                  <label className="block text-[11px] font-medium text-slate-500 mb-1">Min Android Version</label>
                  <input
                    type="text"
                    value={newAppMinAndroid}
                    onChange={(e) => setNewAppMinAndroid(e.target.value)}
                    placeholder="Android 9.0+"
                    className="w-full rounded-xl liquid-glass-subtle px-3 py-2 text-xs text-slate-900 dark:text-white"
                  />
                </div>
              </div>

              <div className="grid grid-cols-2 gap-2">
                <div>
                  <label className="block text-[11px] font-medium text-slate-500 mb-1">Version Number *</label>
                  <input
                    type="text"
                    required
                    value={newAppVer}
                    onChange={(e) => setNewAppVer(e.target.value)}
                    placeholder="1.0.0"
                    className="w-full rounded-xl liquid-glass-subtle px-3 py-2 text-xs font-mono text-slate-900 dark:text-white"
                  />
                </div>
                <div>
                  <label className="block text-[11px] font-medium text-slate-500 mb-1">Build Code *</label>
                  <input
                    type="number"
                    required
                    value={newAppCode}
                    onChange={(e) => setNewAppCode(e.target.value)}
                    placeholder="100"
                    className="w-full rounded-xl liquid-glass-subtle px-3 py-2 text-xs font-mono text-slate-900 dark:text-white"
                  />
                </div>
              </div>

              <div>
                <label className="block text-[11px] font-medium text-slate-500 mb-1">Short Summary (1-line tagline) *</label>
                <input
                  type="text"
                  required
                  value={newAppSummary}
                  onChange={(e) => setNewAppSummary(e.target.value)}
                  placeholder="Short tagline shown on app cards"
                  className="w-full rounded-xl liquid-glass-subtle px-3.5 py-2 text-xs text-slate-900 dark:text-white"
                />
              </div>

              <div>
                <label className="block text-[11px] font-medium text-slate-500 mb-1">Full App Description *</label>
                <textarea
                  rows={3}
                  required
                  value={newAppDesc}
                  onChange={(e) => setNewAppDesc(e.target.value)}
                  placeholder="Complete description for the About section..."
                  className="w-full rounded-xl liquid-glass-subtle px-3.5 py-2 text-xs text-slate-900 dark:text-white"
                />
              </div>

              <div>
                <label className="block text-[11px] font-medium text-slate-500 mb-1">What&apos;s New / Release Notes</label>
                <input
                  type="text"
                  value={newAppWhatsNew}
                  onChange={(e) => setNewAppWhatsNew(e.target.value)}
                  placeholder="Initial release"
                  className="w-full rounded-xl liquid-glass-subtle px-3.5 py-2 text-xs text-slate-900 dark:text-white"
                />
              </div>

              <div>
                <label className="block text-[11px] font-medium text-slate-500 mb-1">App Permissions (comma separated)</label>
                <input
                  type="text"
                  value={newAppPerms}
                  onChange={(e) => setNewAppPerms(e.target.value)}
                  placeholder="INTERNET, ACCESS_NETWORK_STATE"
                  className="w-full rounded-xl liquid-glass-subtle px-3.5 py-2 text-xs font-mono text-slate-900 dark:text-white"
                />
              </div>

              <div className="space-y-1 text-xs">
                <label className="block font-medium text-slate-500">Upload APK Binary (.apk)</label>
                <input
                  type="file"
                  accept=".apk"
                  onChange={(e) => {
                    setNewAppApk(e.target.files?.[0] || null);
                    setCreateFeedback(null);
                  }}
                  className="w-full text-[11px] text-slate-500"
                />
                {newAppApk && (
                  <p className="text-[11px] text-emerald-600 dark:text-emerald-400 font-medium truncate">
                    Selected: {newAppApk.name} ({formatMb(newAppApk.size)})
                  </p>
                )}
              </div>
              <div className="space-y-1 text-xs">
                <label className="block font-medium text-slate-500">Upload App Icon (PNG/JPG)</label>
                <input
                  type="file"
                  accept="image/png,image/jpeg,image/webp"
                  onChange={(e) => setNewAppIcon(e.target.files?.[0] || null)}
                  className="w-full text-[11px] text-slate-500"
                />
              </div>
              <div className="space-y-1 text-xs">
                <label className="block font-medium text-slate-500">Upload Screenshots (up to 5)</label>
                <input
                  type="file"
                  multiple
                  accept="image/png,image/jpeg,image/webp"
                  onChange={(e) => setNewAppShots(e.target.files)}
                  className="w-full text-[11px] text-slate-500"
                />
              </div>

              {createProgress && (
                <div className="rounded-2xl liquid-glass-subtle p-3 space-y-2 text-xs">
                  <div className="flex items-center justify-between gap-2 font-medium text-slate-800 dark:text-slate-100">
                    <span className="truncate">{createProgress.stage}</span>
                    <span className="font-mono font-bold text-emerald-600 dark:text-emerald-400 shrink-0">
                      {createProgress.percent}%
                    </span>
                  </div>
                  <div className="h-2 w-full rounded-full bg-slate-900/15 dark:bg-white/10 overflow-hidden">
                    <div
                      className="h-full rounded-full bg-emerald-500 transition-all duration-200"
                      style={{ width: `${createProgress.percent}%` }}
                    />
                  </div>
                  {createProgress.totalBytes > 100 && (
                    <p className="text-[11px] text-slate-500 tabular-nums">
                      {formatMb(createProgress.loadedBytes)} / {formatMb(createProgress.totalBytes)}
                    </p>
                  )}
                </div>
              )}

              {createFeedback && (
                <div
                  className={`rounded-2xl px-3.5 py-2.5 text-xs font-medium flex items-start gap-2 ${
                    createFeedback.type === 'error'
                      ? 'bg-red-500/15 text-red-600 dark:text-red-400 border border-red-500/30'
                      : 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-300 border border-emerald-500/30'
                  }`}
                >
                  {createFeedback.type === 'error' ? (
                    <AlertCircle className="h-4 w-4 shrink-0 mt-0.5" />
                  ) : (
                    <CheckCircle2 className="h-4 w-4 shrink-0 mt-0.5" />
                  )}
                  <span>{createFeedback.text}</span>
                </div>
              )}

              <button
                type="submit"
                disabled={creatingApp}
                className="w-full rounded-xl py-2.5 text-xs font-semibold text-white liquid-glass-cta disabled:opacity-60"
              >
                {creatingApp
                  ? `Uploading... ${createProgress?.percent ?? 0}%`
                  : 'Publish Application'}
              </button>
            </form>

            <div className="lg:col-span-8 rounded-[28px] liquid-glass p-6 space-y-4 overflow-x-auto">
              <h2 className="font-display text-base font-bold text-slate-900 dark:text-white">
                Catalog &amp; Approval Queue ({apps.length})
              </h2>
              <table className="w-full text-left text-xs">
                <thead>
                  <tr className="border-b border-slate-900/10 dark:border-white/10 text-slate-500">
                    <th className="py-2.5 pr-3">Application</th>
                    <th className="py-2.5 pr-3">Status</th>
                    <th className="py-2.5 pr-3">Curation</th>
                    <th className="py-2.5 text-right">Actions</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-900/10 dark:divide-white/10">
                  {apps.map((app) => (
                    <tr key={app.id}>
                      <td className="py-3 pr-3">
                        <div className="flex items-center gap-3">
                          <AppIcon src={app.iconUrl} alt={app.name} className="h-9 w-9 rounded-xl" />
                          <div className="min-w-0">
                            <button
                              type="button"
                              onClick={() => onNavigate(`/app/${app.slug}`)}
                              className="font-semibold text-slate-900 dark:text-white hover:text-emerald-500 block truncate"
                            >
                              {app.name}
                            </button>
                            <p className="text-[11px] text-slate-500 truncate">
                              v{app.latestVersion} · {app.primaryCategory} · {app.developerName}
                            </p>
                          </div>
                        </div>
                      </td>
                      <td className="py-3 pr-3">
                        <select
                          value={app.status}
                          onChange={(e) => handlePatchApp(app.id, { status: e.target.value })}
                          className="rounded-lg liquid-glass-subtle px-2 py-1 text-xs text-slate-900 dark:text-white bg-transparent"
                        >
                          <option value="published" className="bg-slate-900 text-white">Published</option>
                          <option value="pending" className="bg-slate-900 text-white">Pending</option>
                          <option value="unpublished" className="bg-slate-900 text-white">Unpublished</option>
                          <option value="rejected" className="bg-slate-900 text-white">Rejected</option>
                        </select>
                      </td>
                      <td className="py-3 pr-3">
                        <div className="flex flex-wrap gap-1.5">
                          <button
                            type="button"
                            onClick={() => handlePatchApp(app.id, { isFeatured: !app.isFeatured })}
                            className={`px-2 py-1 rounded-lg text-[11px] ${
                              app.isFeatured ? 'bg-emerald-600 text-white' : 'liquid-glass-subtle text-slate-500'
                            }`}
                          >
                            Featured
                          </button>
                          <button
                            type="button"
                            onClick={() => handlePatchApp(app.id, { isTrending: !app.isTrending })}
                            className={`px-2 py-1 rounded-lg text-[11px] ${
                              app.isTrending ? 'bg-emerald-600 text-white' : 'liquid-glass-subtle text-slate-500'
                            }`}
                          >
                            Trending
                          </button>
                          <button
                            type="button"
                            onClick={() => handlePatchApp(app.id, { isEditorsChoice: !app.isEditorsChoice })}
                            className={`px-2 py-1 rounded-lg text-[11px] ${
                              app.isEditorsChoice ? 'bg-emerald-600 text-white' : 'liquid-glass-subtle text-slate-500'
                            }`}
                          >
                            Editor
                          </button>
                        </div>
                      </td>
                      <td className="py-3 text-right whitespace-nowrap">
                        <button
                          type="button"
                          onClick={() => startEditingApp(app)}
                          aria-label={`Edit ${app.name}`}
                          className="p-1.5 rounded-lg text-slate-400 hover:text-emerald-500 mr-1"
                        >
                          <Pencil className="h-4 w-4" />
                        </button>
                        <button
                          type="button"
                          onClick={() => handleDeleteApp(app.id)}
                          aria-label={`Delete ${app.name}`}
                          className="p-1.5 rounded-lg text-slate-400 hover:text-red-500"
                        >
                          <Trash2 className="h-4 w-4" />
                        </button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        </div>
      )}

      {!loading && tab === 'apks' && (
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-8 items-start">
          <form ref={verFormRef} onSubmit={handleUploadVersion} className="lg:col-span-4 rounded-[28px] liquid-glass p-6 space-y-4">
            <h2 className="font-display text-base font-bold text-slate-900 dark:text-white flex items-center gap-2">
              <Upload className="h-4 w-4 text-emerald-500" />
              Upload New APK Version
            </h2>
            <div>
              <label className="block text-[11px] font-medium text-slate-500 mb-1">Target Application *</label>
              <select
                value={selectedAppId}
                onChange={(e) => setSelectedAppId(Number(e.target.value))}
                className="w-full rounded-xl liquid-glass-subtle px-3 py-2 text-xs text-slate-900 dark:text-white bg-transparent"
              >
                {apps.map((a) => (
                  <option key={a.id} value={a.id} className="bg-slate-900 text-white">
                    {a.name} (current v{a.latestVersion})
                  </option>
                ))}
              </select>
            </div>
            <div className="grid grid-cols-2 gap-2">
              <div>
                <label className="block text-[11px] font-medium text-slate-500 mb-1">Version Number *</label>
                <input
                  type="text"
                  required
                  value={verName}
                  onChange={(e) => setVerName(e.target.value)}
                  placeholder="e.g. 2.0.0"
                  className="w-full rounded-xl liquid-glass-subtle px-3 py-2 text-xs font-mono text-slate-900 dark:text-white"
                />
              </div>
              <div>
                <label className="block text-[11px] font-medium text-slate-500 mb-1">Build Code *</label>
                <input
                  type="number"
                  required
                  value={verCode}
                  onChange={(e) => setVerCode(e.target.value)}
                  placeholder="e.g. 200"
                  className="w-full rounded-xl liquid-glass-subtle px-3 py-2 text-xs font-mono text-slate-900 dark:text-white"
                />
              </div>
            </div>
            <div>
              <label className="block text-[11px] font-medium text-slate-500 mb-1">Changelog / What&apos;s New</label>
              <textarea
                rows={3}
                value={verNotes}
                onChange={(e) => setVerNotes(e.target.value)}
                placeholder="Describe improvements or new features in this release..."
                className="w-full rounded-xl liquid-glass-subtle px-3 py-2 text-xs text-slate-900 dark:text-white"
              />
            </div>
            <div>
              <label className="block text-[11px] font-medium text-slate-500 mb-1">Select APK File (.apk) *</label>
              <input
                type="file"
                accept=".apk"
                required
                onChange={(e) => {
                  setVerApk(e.target.files?.[0] || null);
                  setVerFeedback(null);
                }}
                className="w-full text-xs text-slate-500"
              />
              {verApk && (
                <p className="mt-1 text-[11px] text-emerald-600 dark:text-emerald-400 font-medium truncate">
                  Selected: {verApk.name} ({formatMb(verApk.size)})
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
              className="w-full rounded-xl py-2.5 text-xs font-semibold text-white liquid-glass-cta disabled:opacity-60"
            >
              {uploadingVer
                ? `Uploading... ${verProgress?.percent ?? 0}%`
                : 'Upload & Publish Version'}
            </button>
          </form>

          <div className="lg:col-span-8 rounded-[28px] liquid-glass p-6 space-y-4">
            <h2 className="font-display text-base font-bold text-slate-900 dark:text-white">
              APK Versions for {selectedApp?.name || 'Application'}
            </h2>
            {!selectedApp || selectedApp.versions.length === 0 ? (
              <p className="text-xs text-slate-500">No APK binaries uploaded yet.</p>
            ) : (
              <div className="space-y-3">
                {selectedApp.versions.map((ver) => (
                  <div key={ver.id} className="rounded-2xl liquid-glass-subtle p-4 flex items-start justify-between gap-4">
                    <div className="min-w-0 space-y-1">
                      <div className="flex items-center gap-2 text-xs">
                        <span className="font-mono font-bold text-slate-900 dark:text-white">
                          v{ver.versionName} (code {ver.versionCode})
                        </span>
                        <span className="text-slate-500 font-mono">{ver.fileSizeLabel}</span>
                        {ver.isLatest && (
                          <span className="inline-flex items-center gap-1 text-emerald-500 font-medium">
                            <CheckCircle2 className="h-3.5 w-3.5" />
                            Latest
                          </span>
                        )}
                      </div>
                      {ver.releaseNotes && (
                        <p className="text-xs text-slate-600 dark:text-slate-300">{ver.releaseNotes}</p>
                      )}
                    </div>
                    <button
                      type="button"
                      onClick={() => handleDeleteVersion(ver.id)}
                      aria-label="Remove APK file"
                      className="p-2 rounded-lg text-slate-400 hover:text-red-500 shrink-0"
                    >
                      <Trash2 className="h-4 w-4" />
                    </button>
                  </div>
                ))}
              </div>
            )}
          </div>
        </div>
      )}

      {!loading && tab === 'users' && (
        <div className="space-y-8">
          {editingUserDev && (
            <form onSubmit={handleSaveDevDetails} className="rounded-[28px] liquid-glass p-6 space-y-4 border border-emerald-500/30">
              <div className="flex items-center justify-between">
                <h2 className="font-display text-base font-bold text-slate-900 dark:text-white">
                  Edit Developer Profile: {editingUserDev.studioName || editingUserDev.email}
                </h2>
                <button
                  type="button"
                  onClick={() => setEditingUserDev(null)}
                  className="text-slate-400 hover:text-white"
                >
                  <X className="h-4 w-4" />
                </button>
              </div>
              <div className="grid grid-cols-1 sm:grid-cols-3 gap-4 text-xs">
                <div>
                  <label className="block font-medium text-slate-500 mb-1">Studio Name</label>
                  <input
                    type="text"
                    required
                    value={devStudioName}
                    onChange={(e) => setDevStudioName(e.target.value)}
                    className="w-full rounded-xl liquid-glass-subtle px-3 py-2 text-slate-900 dark:text-white"
                  />
                </div>
                <div>
                  <label className="block font-medium text-slate-500 mb-1">Website URL</label>
                  <input
                    type="url"
                    value={devWebsite}
                    onChange={(e) => setDevWebsite(e.target.value)}
                    className="w-full rounded-xl liquid-glass-subtle px-3 py-2 text-slate-900 dark:text-white"
                  />
                </div>
                <div>
                  <label className="block font-medium text-slate-500 mb-1">Upload Studio Profile Picture</label>
                  <input
                    type="file"
                    accept="image/png,image/jpeg,image/webp"
                    onChange={(e) => setDevAvatarFile(e.target.files?.[0] || null)}
                    className="w-full text-[11px] text-slate-500"
                  />
                </div>
              </div>
              <div className="text-xs">
                <label className="block font-medium text-slate-500 mb-1">Studio Bio</label>
                <textarea
                  rows={2}
                  value={devBio}
                  onChange={(e) => setDevBio(e.target.value)}
                  className="w-full rounded-xl liquid-glass-subtle px-3 py-2 text-slate-900 dark:text-white"
                />
              </div>
              <button type="submit" className="rounded-xl px-5 py-2 text-xs font-semibold text-white liquid-glass-cta">
                Save Developer Profile
              </button>
            </form>
          )}

          <div className="rounded-[28px] liquid-glass p-6 space-y-4 overflow-x-auto">
            <h2 className="font-display text-base font-bold text-slate-900 dark:text-white">
              Users &amp; Developer Studios ({users.length})
            </h2>
            <table className="w-full text-left text-xs">
              <thead>
                <tr className="border-b border-slate-900/10 dark:border-white/10 text-slate-500">
                  <th className="py-2.5 pr-3">Account</th>
                  <th className="py-2.5 pr-3">Role</th>
                  <th className="py-2.5 pr-3">Studio</th>
                  <th className="py-2.5 text-right">Controls</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-900/10 dark:divide-white/10">
                {users.map((u) => {
                  const isProtectedAdmin =
                    u.id === session.user.id ||
                    u.email.toLowerCase() === 'kishanparihar6266@gmail.com';
                  return (
                  <tr key={u.id}>
                    <td className="py-3 pr-3">
                      <p className="font-semibold text-slate-900 dark:text-white">{u.displayName || u.email}</p>
                      <p className="text-[11px] text-slate-500">{u.email}</p>
                    </td>
                    <td className="py-3 pr-3">
                      <select
                        value={u.role}
                        disabled={isProtectedAdmin}
                        onChange={(e) => handleUpdateUser(u.id, { role: e.target.value })}
                        className="rounded-lg liquid-glass-subtle px-2 py-1 text-xs text-slate-900 dark:text-white bg-transparent disabled:opacity-60"
                      >
                        <option value="user" className="bg-slate-900 text-white">User</option>
                        <option value="developer" className="bg-slate-900 text-white">Developer</option>
                        <option value="admin" className="bg-slate-900 text-white">Admin</option>
                      </select>
                    </td>
                    <td className="py-3 pr-3">
                      {u.studioName ? (
                        <div className="flex items-center gap-2">
                          {u.developerAvatarUrl && (
                            <img src={u.developerAvatarUrl} alt={u.studioName} className="h-6 w-6 rounded-full object-cover" />
                          )}
                          <button
                            type="button"
                            onClick={() => handleUpdateUser(u.id, { developerVerified: !u.developerVerified })}
                            className={`px-2.5 py-1 rounded-lg text-[11px] font-medium ${
                              u.developerVerified ? 'bg-emerald-600 text-white' : 'liquid-glass-subtle text-amber-500'
                            }`}
                          >
                            {u.studioName} ({u.developerVerified ? 'Verified' : 'Verify Studio'})
                          </button>
                          <button
                            type="button"
                            onClick={() => {
                              setEditingUserDev(u);
                              setDevStudioName(u.studioName || '');
                              setDevBio(u.developerBio || '');
                              setDevWebsite(u.developerWebsite || '');
                            }}
                            className="p-1 text-slate-400 hover:text-emerald-500"
                            aria-label="Edit studio profile"
                          >
                            <Pencil className="h-3.5 w-3.5" />
                          </button>
                        </div>
                      ) : (
                        <span className="text-slate-500">—</span>
                      )}
                    </td>
                    <td className="py-3 text-right">
                      {isProtectedAdmin && !u.isBlocked ? (
                        <span className="inline-block px-3 py-1 rounded-lg text-[11px] font-medium liquid-glass-subtle text-emerald-600 dark:text-emerald-400">
                          Protected Admin
                        </span>
                      ) : (
                        <button
                          type="button"
                          onClick={() => handleUpdateUser(u.id, { isBlocked: !u.isBlocked })}
                          className={`px-3 py-1 rounded-lg text-xs font-medium ${
                            u.isBlocked ? 'bg-red-600 text-white' : 'liquid-glass-subtle text-slate-700 dark:text-slate-200'
                          }`}
                        >
                          {u.isBlocked ? 'Unblock' : 'Block'}
                        </button>
                      )}
                    </td>
                  </tr>
                  );
                })}
              </tbody>
            </table>
          </div>

          <div className="rounded-[28px] liquid-glass p-6 space-y-4">
            <h2 className="font-display text-base font-bold text-slate-900 dark:text-white">
              Community Reviews Moderation ({reviews.length})
            </h2>
            <div className="space-y-3">
              {reviews.map((rev) => (
                <div key={rev.id} className="rounded-2xl liquid-glass-subtle p-4 flex items-start justify-between gap-4 text-xs">
                  <div className="space-y-1">
                    <p className="font-semibold text-slate-900 dark:text-white">
                      {rev.appName} · {rev.rating}.0★ · {rev.authorEmail}
                      {rev.reportedCount > 0 && (
                        <span className="ml-2 text-amber-500">({rev.reportedCount} reports)</span>
                      )}
                    </p>
                    <p className="text-slate-600 dark:text-slate-300">{rev.body}</p>
                  </div>
                  <button
                    type="button"
                    onClick={() => handleModerateReview(rev.id, rev.status === 'visible' ? 'hidden' : 'visible')}
                    className="px-3 py-1.5 rounded-xl liquid-glass text-xs font-medium shrink-0"
                  >
                    {rev.status === 'visible' ? 'Hide' : 'Restore'}
                  </button>
                </div>
              ))}
            </div>
          </div>
        </div>
      )}

      {!loading && tab === 'content' && (
        <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
          {/* Homepage Banners with Global ON/OFF + Add/Edit + Per-Banner Toggle */}
          <div className="rounded-[28px] liquid-glass p-6 space-y-4">
            <div className="flex items-center justify-between gap-2">
              <h2 className="font-display text-base font-bold text-slate-900 dark:text-white">
                Homepage Banners
              </h2>
              <button
                type="button"
                onClick={handleToggleGlobalBanner}
                className={`rounded-full px-3.5 py-1 text-xs font-semibold transition-colors ${
                  heroBannerEnabled
                    ? 'bg-emerald-600 text-white'
                    : 'bg-slate-600/40 text-slate-300'
                }`}
              >
                Banner: {heroBannerEnabled ? 'ON' : 'OFF'}
              </button>
            </div>

            <form onSubmit={handleSaveBanner} className="space-y-2.5 text-xs">
              <div>
                <label className="block text-[11px] font-medium text-slate-500 mb-1">Linked Application *</label>
                <select
                  value={bannerAppId || apps[0]?.id || ''}
                  onChange={(e) => setBannerAppId(e.target.value)}
                  className="w-full rounded-xl liquid-glass-subtle px-3 py-2 text-slate-900 dark:text-white bg-transparent"
                >
                  {apps.map((a) => (
                    <option key={a.id} value={a.id} className="bg-slate-900 text-white">{a.name}</option>
                  ))}
                </select>
              </div>
              <div>
                <label className="block text-[11px] font-medium text-slate-500 mb-1">Banner Headline *</label>
                <input
                  type="text"
                  required
                  value={bannerTitle}
                  onChange={(e) => setBannerTitle(e.target.value)}
                  placeholder="Headline shown on the banner"
                  className="w-full rounded-xl liquid-glass-subtle px-3 py-2 text-slate-900 dark:text-white"
                />
              </div>
              <div>
                <label className="block text-[11px] font-medium text-slate-500 mb-1">Banner Subtitle</label>
                <input
                  type="text"
                  value={bannerSubtitle}
                  onChange={(e) => setBannerSubtitle(e.target.value)}
                  placeholder="Supporting subtitle text"
                  className="w-full rounded-xl liquid-glass-subtle px-3 py-2 text-slate-900 dark:text-white"
                />
              </div>
              <div>
                <label className="block text-[11px] font-medium text-slate-500 mb-1">Upload Banner Image (or use URL below)</label>
                <input
                  type="file"
                  accept="image/png,image/jpeg,image/webp"
                  onChange={(e) => setBannerFile(e.target.files?.[0] || null)}
                  className="w-full text-[11px] text-slate-500 mb-1.5"
                />
                <input
                  type="text"
                  value={bannerUrl}
                  onChange={(e) => setBannerUrl(e.target.value)}
                  placeholder="Banner Image URL (/src/assets/... or https://...)"
                  className="w-full rounded-xl liquid-glass-subtle px-3 py-2 text-slate-900 dark:text-white"
                />
              </div>

              <div className="flex items-center gap-2">
                <button
                  type="submit"
                  disabled={bannerBusy}
                  className="flex-1 rounded-xl py-2 font-semibold text-white liquid-glass-cta"
                >
                  {bannerBusy ? 'Saving...' : editingBannerId ? 'Update Banner' : 'Add Banner'}
                </button>
                {editingBannerId && (
                  <button
                    type="button"
                    onClick={() => {
                      setEditingBannerId(null);
                      setBannerTitle('');
                      setBannerSubtitle('');
                      setBannerFile(null);
                    }}
                    className="rounded-xl px-3 py-2 liquid-glass-subtle text-slate-400"
                  >
                    Cancel
                  </button>
                )}
              </div>
            </form>

            <div className="space-y-2">
              {banners.map((b) => (
                <div key={b.id} className="rounded-xl liquid-glass-subtle p-2.5 text-xs space-y-2">
                  <div className="flex items-center justify-between gap-2">
                    <span className="font-medium truncate text-slate-900 dark:text-white">{b.title}</span>
                    <div className="flex items-center gap-1.5 shrink-0">
                      <button
                        type="button"
                        onClick={async () => {
                          await authFetch(`/api/admin/banners/${b.id}`, {
                            method: 'PATCH',
                            body: JSON.stringify({ active: b.active === false }),
                          });
                          await loadAll();
                        }}
                        className={`px-2 py-0.5 rounded-full text-[11px] font-semibold ${
                          b.active !== false
                            ? 'bg-emerald-600 text-white'
                            : 'bg-slate-600/40 text-slate-300'
                        }`}
                      >
                        {b.active !== false ? 'ON' : 'OFF'}
                      </button>
                      <button
                        type="button"
                        onClick={() => {
                          setEditingBannerId(b.id);
                          setBannerAppId(String(b.appId));
                          setBannerTitle(b.title);
                          setBannerSubtitle(b.subtitle || '');
                          setBannerUrl(b.bannerUrl);
                          setBannerFile(null);
                        }}
                        className="p-1 text-slate-400 hover:text-emerald-500"
                        aria-label="Edit banner"
                      >
                        <Pencil className="h-3.5 w-3.5" />
                      </button>
                      <button
                        type="button"
                        onClick={async () => {
                          await authFetch(`/api/admin/banners/${b.id}`, { method: 'DELETE' });
                          await loadAll();
                        }}
                        className="p-1 text-slate-400 hover:text-red-500"
                        aria-label="Delete banner"
                      >
                        <Trash2 className="h-3.5 w-3.5" />
                      </button>
                    </div>
                  </div>
                </div>
              ))}
            </div>
          </div>

          {/* Categories Add / Edit / Delete */}
          <div className="rounded-[28px] liquid-glass p-6 space-y-4">
            <h2 className="font-display text-base font-bold text-slate-900 dark:text-white flex items-center gap-2">
              <FolderPlus className="h-4 w-4 text-emerald-500" />
              Categories ({categories.length})
            </h2>
            <form
              onSubmit={async (e) => {
                e.preventDefault();
                const url = editingCatId
                  ? `/api/admin/categories/${editingCatId}`
                  : '/api/admin/categories';
                const res = await authFetch(url, {
                  method: editingCatId ? 'PATCH' : 'POST',
                  body: JSON.stringify({ name: catName, description: catDesc }),
                });
                if (res.ok) {
                  flash(editingCatId ? 'Category updated.' : 'Category created.');
                  setEditingCatId(null);
                  setCatName('');
                  setCatDesc('');
                  await loadAll();
                }
              }}
              className="space-y-2.5 text-xs"
            >
              <div>
                <label className="block text-[11px] font-medium text-slate-500 mb-1">Category Name *</label>
                <input
                  type="text"
                  required
                  value={catName}
                  onChange={(e) => setCatName(e.target.value)}
                  placeholder="e.g. Entertainment"
                  className="w-full rounded-xl liquid-glass-subtle px-3 py-2 text-slate-900 dark:text-white"
                />
              </div>
              <div>
                <label className="block text-[11px] font-medium text-slate-500 mb-1">Category Description</label>
                <input
                  type="text"
                  value={catDesc}
                  onChange={(e) => setCatDesc(e.target.value)}
                  placeholder="Short description of this category"
                  className="w-full rounded-xl liquid-glass-subtle px-3 py-2 text-slate-900 dark:text-white"
                />
              </div>
              <div className="flex items-center gap-2">
                <button type="submit" className="flex-1 rounded-xl py-2 font-semibold text-white liquid-glass-cta">
                  {editingCatId ? 'Save Category' : 'Add Category'}
                </button>
                {editingCatId && (
                  <button
                    type="button"
                    onClick={() => {
                      setEditingCatId(null);
                      setCatName('');
                      setCatDesc('');
                    }}
                    className="rounded-xl px-3 py-2 liquid-glass-subtle text-slate-400"
                  >
                    Cancel
                  </button>
                )}
              </div>
            </form>
            <div className="max-h-56 overflow-y-auto space-y-1.5 text-xs">
              {categories.map((c) => (
                <div key={c.id} className="rounded-xl liquid-glass-subtle px-3 py-2 flex items-center justify-between gap-2 text-slate-900 dark:text-white">
                  <span className="truncate">{c.name}</span>
                  <div className="flex items-center gap-1 shrink-0">
                    <button
                      type="button"
                      onClick={() => {
                        setEditingCatId(c.id);
                        setCatName(c.name);
                        setCatDesc(c.description || '');
                      }}
                      className="p-1 text-slate-400 hover:text-emerald-500"
                      aria-label={`Edit ${c.name}`}
                    >
                      <Pencil className="h-3.5 w-3.5" />
                    </button>
                    <button
                      type="button"
                      onClick={async () => {
                        await authFetch(`/api/admin/categories/${c.id}`, { method: 'DELETE' });
                        await loadAll();
                      }}
                      className="p-1 text-slate-400 hover:text-red-500"
                      aria-label={`Delete ${c.name}`}
                    >
                      <Trash2 className="h-3.5 w-3.5" />
                    </button>
                  </div>
                </div>
              ))}
            </div>
          </div>

          {/* Global Announcements with Delete */}
          <div className="rounded-[28px] liquid-glass p-6 space-y-4">
            <h2 className="font-display text-base font-bold text-slate-900 dark:text-white flex items-center gap-2">
              <Megaphone className="h-4 w-4 text-emerald-500" />
              Global Announcements
            </h2>
            <form
              onSubmit={async (e) => {
                e.preventDefault();
                const res = await authFetch('/api/admin/announcements', {
                  method: 'POST',
                  body: JSON.stringify({ title: annTitle, message: annMsg }),
                });
                if (res.ok) {
                  flash('Announcement published.');
                  setAnnTitle('');
                  setAnnMsg('');
                  await loadAll();
                }
              }}
              className="space-y-2.5 text-xs"
            >
              <div>
                <label className="block text-[11px] font-medium text-slate-500 mb-1">Announcement Title *</label>
                <input
                  type="text"
                  required
                  value={annTitle}
                  onChange={(e) => setAnnTitle(e.target.value)}
                  placeholder="Headline for users"
                  className="w-full rounded-xl liquid-glass-subtle px-3 py-2 text-slate-900 dark:text-white"
                />
              </div>
              <div>
                <label className="block text-[11px] font-medium text-slate-500 mb-1">Announcement Message *</label>
                <textarea
                  rows={3}
                  required
                  value={annMsg}
                  onChange={(e) => setAnnMsg(e.target.value)}
                  placeholder="Write your announcement message..."
                  className="w-full rounded-xl liquid-glass-subtle px-3 py-2 text-slate-900 dark:text-white"
                />
              </div>
              <button type="submit" className="w-full rounded-xl py-2 font-semibold text-white liquid-glass-cta">
                Broadcast Announcement
              </button>
            </form>
            <div className="space-y-2 max-h-56 overflow-y-auto text-xs">
              {announcements.map((a) => (
                <div key={a.id} className="rounded-xl liquid-glass-subtle p-3 flex items-start justify-between gap-2">
                  <div>
                    <p className="font-semibold text-slate-900 dark:text-white">{a.title}</p>
                    <p className="text-slate-600 dark:text-slate-300 mt-0.5">{a.message}</p>
                  </div>
                  <button
                    type="button"
                    onClick={async () => {
                      await authFetch(`/api/admin/announcements/${a.id}`, { method: 'DELETE' });
                      await loadAll();
                    }}
                    className="p-1 text-slate-400 hover:text-red-500 shrink-0"
                    aria-label="Delete announcement"
                  >
                    <Trash2 className="h-3.5 w-3.5" />
                  </button>
                </div>
              ))}
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
