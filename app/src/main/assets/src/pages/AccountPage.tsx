import React, { useCallback, useEffect, useState } from 'react';
import {
  Code2,
  LogOut,
  Mail,
  Moon,
  Shield,
  Star,
  Sun,
  User as UserIcon,
} from 'lucide-react';
import type { ApplicationItem, NotificationItem, UserSessionData } from '../types/store';
import {
  auth,
  authFetch,
  logOut,
  registerWithEmail,
  resendVerificationEmail,
  sendPasswordReset,
  signInWithEmail,
  signInWithGoogle,
} from '../lib/firebase';
import { AppIcon } from '../components/AppIcon';

interface LibraryPayload {
  saved: Array<{ wishlistId: number; app: ApplicationItem }>;
  wishlist: Array<{ wishlistId: number; app: ApplicationItem }>;
  downloads: Array<{
    id: number;
    mirrorName: string;
    sha256Verified: boolean;
    createdAt: string;
    appName: string;
    appSlug: string;
    appIcon: string;
    versionName: string;
    fileSizeLabel: string;
    sha256Checksum: string;
  }>;
  reviews: Array<{
    id: number;
    rating: number;
    title: string;
    body: string;
    createdAt: string;
    appName: string;
    appSlug: string;
    appIcon: string;
  }>;
}

interface AccountPageProps {
  session: UserSessionData | null;
  sessionError?: string | null;
  theme: 'dark' | 'light';
  onToggleTheme: () => void;
  onRefreshSession: () => Promise<void>;
  onNavigate: (path: string) => void;
}

export const AccountPage: React.FC<AccountPageProps> = ({
  session,
  sessionError,
  theme,
  onToggleTheme,
  onRefreshSession,
  onNavigate,
}) => {
  const [authMode, setAuthMode] = useState<'login' | 'register' | 'reset'>('login');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [authError, setAuthError] = useState<string | null>(null);
  const [authInfo, setAuthInfo] = useState<string | null>(null);
  const [authBusy, setAuthBusy] = useState(false);

  const [tab, setTab] = useState<'profile' | 'saved' | 'downloads' | 'reviews' | 'notifications'>('profile');
  const [library, setLibrary] = useState<LibraryPayload | null>(null);
  const [notifs, setNotifs] = useState<NotificationItem[]>([]);

  const [displayName, setDisplayName] = useState('');
  const [bio, setBio] = useState('');
  const [avatarUrl, setAvatarUrl] = useState('');
  const [savingProfile, setSavingProfile] = useState(false);
  const [profileNotice, setProfileNotice] = useState<string | null>(null);

  const loadAccountData = useCallback(async () => {
    if (!session) return;
    try {
      const [libRes, notifRes] = await Promise.all([
        authFetch('/api/me/library'),
        authFetch('/api/me/notifications'),
      ]);
      if (libRes.ok) setLibrary(await libRes.json());
      if (notifRes.ok) {
        const nd = await notifRes.json();
        setNotifs(nd.notifications || []);
      }
    } catch {
      // silent
    }
  }, [session]);

  useEffect(() => {
    if (session?.profile) {
      setDisplayName(session.profile.displayName || '');
      setBio(session.profile.bio || '');
      setAvatarUrl(session.profile.avatarUrl || '');
    }
    loadAccountData();
  }, [session, loadAccountData]);

  const handleGoogleLogin = async () => {
    setAuthBusy(true);
    setAuthError(null);
    try {
      await signInWithGoogle();
      await onRefreshSession();
    } catch (err) {
      setAuthError(err instanceof Error ? err.message : 'Google Sign-In cancelled.');
    } finally {
      setAuthBusy(false);
    }
  };

  const handleEmailAuth = async (e: React.FormEvent) => {
    e.preventDefault();
    setAuthBusy(true);
    setAuthError(null);
    setAuthInfo(null);
    try {
      if (authMode === 'reset') {
        await sendPasswordReset(email);
        setAuthInfo('Password reset link sent to your email.');
      } else if (authMode === 'register') {
        await registerWithEmail(email, password);
        setAuthInfo('Account created and verification email dispatched.');
        await onRefreshSession();
      } else {
        await signInWithEmail(email, password);
        await onRefreshSession();
      }
    } catch (err: unknown) {
      const msg = err instanceof Error ? err.message : 'Authentication error.';
      if (msg.includes('operation-not-allowed')) {
        setAuthError('Email/password login is not enabled in Firebase Console yet. Please use Continue with Google above.');
      } else {
        setAuthError(msg);
      }
    } finally {
      setAuthBusy(false);
    }
  };

  const handleSaveProfile = async (e: React.FormEvent) => {
    e.preventDefault();
    setSavingProfile(true);
    setProfileNotice(null);
    try {
      const res = await authFetch('/api/me/profile', {
        method: 'PATCH',
        body: JSON.stringify({
          displayName,
          bio,
          avatarUrl,
          themePreference: theme,
        }),
      });
      const json = await res.json();
      if (!res.ok) throw new Error(json.error);
      await onRefreshSession();
      setProfileNotice('Profile settings saved.');
    } catch (err) {
      setProfileNotice(err instanceof Error ? err.message : 'Unable to save profile.');
    } finally {
      setSavingProfile(false);
    }
  };

  const handleMarkNotificationsRead = async () => {
    await authFetch('/api/me/notifications/read', { method: 'POST' });
    await loadAccountData();
    await onRefreshSession();
  };

  if (!session) {
    return (
      <div className="mx-auto max-w-md px-4 pt-10">
        <div className="rounded-[28px] liquid-glass p-7 space-y-6">
          <div className="text-center space-y-2">
            <img src="/icon.svg" alt="SpiderStore" className="h-12 w-12 mx-auto rounded-2xl" />
            <h1 className="font-display text-2xl font-bold text-slate-900 dark:text-white">
              Sign in to SpiderStore
            </h1>
            <p className="text-xs text-slate-600 dark:text-slate-300">
              Saved apps, download history, and reviews.
            </p>
          </div>

          <button
            type="button"
            disabled={authBusy}
            onClick={handleGoogleLogin}
            className="w-full rounded-2xl py-3 px-4 text-sm font-semibold text-white liquid-glass-cta flex items-center justify-center gap-2.5 disabled:opacity-50"
          >
            <UserIcon className="h-4 w-4" />
            Continue with Google
          </button>

          <div className="flex items-center gap-3 text-xs text-slate-500">
            <div className="h-px flex-1 bg-slate-900/10 dark:bg-white/10" />
            <span>or use email</span>
            <div className="h-px flex-1 bg-slate-900/10 dark:bg-white/10" />
          </div>

          <div className="grid grid-cols-3 gap-1 p-1 rounded-xl liquid-glass-subtle text-xs">
            <button
              type="button"
              onClick={() => setAuthMode('login')}
              className={`py-1.5 rounded-lg font-medium ${
                authMode === 'login' ? 'text-white liquid-glass-cta' : 'text-slate-600 dark:text-slate-300'
              }`}
            >
              Sign In
            </button>
            <button
              type="button"
              onClick={() => setAuthMode('register')}
              className={`py-1.5 rounded-lg font-medium ${
                authMode === 'register' ? 'text-white liquid-glass-cta' : 'text-slate-600 dark:text-slate-300'
              }`}
            >
              Register
            </button>
            <button
              type="button"
              onClick={() => setAuthMode('reset')}
              className={`py-1.5 rounded-lg font-medium ${
                authMode === 'reset' ? 'text-white liquid-glass-cta' : 'text-slate-600 dark:text-slate-300'
              }`}
            >
              Recovery
            </button>
          </div>

          <form onSubmit={handleEmailAuth} className="space-y-3">
            <input
              type="email"
              required
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              placeholder="Email address"
              className="w-full rounded-xl liquid-glass-subtle px-4 py-2.5 text-sm text-slate-900 dark:text-white placeholder:text-slate-500 focus:outline-none focus:ring-2 focus:ring-blue-500/50"
            />
            {authMode !== 'reset' && (
              <input
                type="password"
                required
                minLength={6}
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                placeholder="Password (min 6 chars)"
                className="w-full rounded-xl liquid-glass-subtle px-4 py-2.5 text-sm text-slate-900 dark:text-white placeholder:text-slate-500 focus:outline-none focus:ring-2 focus:ring-blue-500/50"
              />
            )}
            {(authError || sessionError) && (
              <p className="text-xs text-red-500">{authError || sessionError}</p>
            )}
            {authInfo && <p className="text-xs text-emerald-500">{authInfo}</p>}
            <button
              type="submit"
              disabled={authBusy}
              className="w-full rounded-xl py-2.5 text-xs font-semibold liquid-glass-subtle text-slate-900 dark:text-white hover:opacity-90"
            >
              {authMode === 'login'
                ? 'Sign In with Email'
                : authMode === 'register'
                  ? 'Create Account'
                  : 'Send Reset Link'}
            </button>
          </form>
        </div>
      </div>
    );
  }

  return (
    <div className="mx-auto max-w-6xl px-4 sm:px-6 pt-6 space-y-8">
      {/* Account Summary Header */}
      <section className="rounded-[28px] liquid-glass p-6 sm:p-8 flex flex-col md:flex-row md:items-center justify-between gap-6">
        <div className="flex items-center gap-4">
          {session.profile?.avatarUrl ? (
            <img
              src={session.profile.avatarUrl}
              alt={session.profile.displayName}
              referrerPolicy="no-referrer"
              className="h-16 w-16 rounded-2xl object-cover"
            />
          ) : (
            <div className="h-16 w-16 rounded-2xl liquid-glass-subtle flex items-center justify-center text-blue-500">
              <UserIcon className="h-7 w-7" />
            </div>
          )}
          <div>
            <h1 className="font-display text-2xl font-bold text-slate-900 dark:text-white">
              {session.profile?.displayName || session.user.email}
            </h1>
            <p className="text-xs text-slate-500 dark:text-slate-400">
              {session.user.email} · Role: <span className="capitalize font-semibold">{session.user.role}</span>
              {session.user.emailVerified ? ' · Email Verified' : ' · Email Unverified'}
            </p>
            {!auth.currentUser?.emailVerified && (
              <button
                type="button"
                onClick={async () => {
                  await resendVerificationEmail();
                  setProfileNotice('Verification email sent.');
                }}
                className="mt-1 inline-flex items-center gap-1 text-xs text-blue-500 hover:underline"
              >
                <Mail className="h-3 w-3" />
                Resend verification email
              </button>
            )}
          </div>
        </div>

        <div className="flex flex-wrap items-center gap-2.5">
          <button
            type="button"
            onClick={onToggleTheme}
            className="inline-flex items-center gap-1.5 rounded-xl px-3.5 py-2 text-xs font-medium liquid-glass-subtle text-slate-800 dark:text-slate-100"
          >
            {theme === 'dark' ? <Sun className="h-3.5 w-3.5" /> : <Moon className="h-3.5 w-3.5" />}
            {theme === 'dark' ? 'Light Glass' : 'Dark Glass'}
          </button>
          <button
            type="button"
            onClick={() => onNavigate('/developer')}
            className="inline-flex items-center gap-1.5 rounded-xl px-3.5 py-2 text-xs font-medium liquid-glass-subtle text-slate-800 dark:text-slate-100"
          >
            <Code2 className="h-3.5 w-3.5" />
            Developer Portal
          </button>
          {session.user.role === 'admin' && (
            <button
              type="button"
              onClick={() => onNavigate('/admin')}
              className="inline-flex items-center gap-1.5 rounded-xl px-3.5 py-2 text-xs font-semibold text-white liquid-glass-cta"
            >
              <Shield className="h-3.5 w-3.5" />
              Admin Dashboard
            </button>
          )}
          <button
            type="button"
            onClick={() => logOut()}
            className="inline-flex items-center gap-1.5 rounded-xl px-3.5 py-2 text-xs font-medium liquid-glass-subtle text-red-500"
          >
            <LogOut className="h-3.5 w-3.5" />
            Sign Out
          </button>
        </div>
      </section>

      {/* Account Tabs */}
      <div className="flex items-center gap-2 overflow-x-auto pb-1 no-scrollbar">
        {[
          { id: 'profile', label: 'Profile' },
          { id: 'saved', label: 'Saved & Wishlist' },
          { id: 'downloads', label: 'Downloads' },
          { id: 'reviews', label: 'Reviews' },
          {
            id: 'notifications',
            label: `Notifications (${session.unreadNotifications})`,
          },
        ].map((item) => (
          <button
            key={item.id}
            type="button"
            onClick={() => setTab(item.id as typeof tab)}
            className={`rounded-xl px-4 py-2 text-xs font-medium whitespace-nowrap shrink-0 ${
              tab === item.id
                ? 'text-white liquid-glass-cta'
                : 'liquid-glass-subtle text-slate-700 dark:text-slate-300'
            }`}
          >
            {item.label}
          </button>
        ))}
      </div>

      {tab === 'profile' && (
        <form onSubmit={handleSaveProfile} className="rounded-[28px] liquid-glass p-6 sm:p-8 max-w-2xl space-y-4">
          <h2 className="font-display text-lg font-bold text-slate-900 dark:text-white">
            Profile &amp; Appearance
          </h2>
          <div>
            <label className="block text-xs font-medium text-slate-500 mb-1.5">Display Name</label>
            <input
              type="text"
              required
              value={displayName}
              onChange={(e) => setDisplayName(e.target.value)}
              className="w-full rounded-xl liquid-glass-subtle px-4 py-2.5 text-sm text-slate-900 dark:text-white"
            />
          </div>
          <div>
            <label className="block text-xs font-medium text-slate-500 mb-1.5">Profile Picture URL</label>
            <input
              type="url"
              value={avatarUrl}
              onChange={(e) => setAvatarUrl(e.target.value)}
              placeholder="https://..."
              className="w-full rounded-xl liquid-glass-subtle px-4 py-2.5 text-sm text-slate-900 dark:text-white"
            />
          </div>
          <div>
            <label className="block text-xs font-medium text-slate-500 mb-1.5">Bio</label>
            <textarea
              rows={3}
              value={bio}
              onChange={(e) => setBio(e.target.value)}
              className="w-full rounded-xl liquid-glass-subtle px-4 py-2.5 text-sm text-slate-900 dark:text-white"
            />
          </div>
          {profileNotice && <p className="text-xs text-blue-500">{profileNotice}</p>}
          <button
            type="submit"
            disabled={savingProfile}
            className="rounded-xl px-5 py-2.5 text-xs font-semibold text-white liquid-glass-cta"
          >
            {savingProfile ? 'Saving...' : 'Save Profile'}
          </button>
        </form>
      )}

      {tab === 'saved' && (
        <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
          <div className="rounded-[28px] liquid-glass p-6 space-y-4">
            <h2 className="font-display text-lg font-bold text-slate-900 dark:text-white">
              Saved Apps ({library?.saved.length ?? 0})
            </h2>
            {(library?.saved || []).length === 0 ? (
              <p className="text-xs text-slate-500">No saved apps yet.</p>
            ) : (
              <div className="space-y-3">
                {library!.saved.map((item) => (
                  <button
                    key={item.wishlistId}
                    type="button"
                    onClick={() => onNavigate(`/app/${item.app.slug}`)}
                    className="w-full flex items-center gap-3 p-2.5 rounded-2xl liquid-glass-subtle text-left"
                  >
                    <AppIcon src={item.app.iconUrl} alt={item.app.name} className="h-11 w-11 rounded-xl" />
                    <div className="min-w-0">
                      <p className="text-sm font-semibold text-slate-900 dark:text-white truncate">{item.app.name}</p>
                      <p className="text-xs text-slate-500 truncate">v{item.app.latestVersion} · {item.app.primaryCategory}</p>
                    </div>
                  </button>
                ))}
              </div>
            )}
          </div>

          <div className="rounded-[28px] liquid-glass p-6 space-y-4">
            <h2 className="font-display text-lg font-bold text-slate-900 dark:text-white">
              Wishlist ({library?.wishlist.length ?? 0})
            </h2>
            {(library?.wishlist || []).length === 0 ? (
              <p className="text-xs text-slate-500">Your wishlist is empty.</p>
            ) : (
              <div className="space-y-3">
                {library!.wishlist.map((item) => (
                  <button
                    key={item.wishlistId}
                    type="button"
                    onClick={() => onNavigate(`/app/${item.app.slug}`)}
                    className="w-full flex items-center gap-3 p-2.5 rounded-2xl liquid-glass-subtle text-left"
                  >
                    <AppIcon src={item.app.iconUrl} alt={item.app.name} className="h-11 w-11 rounded-xl" />
                    <div className="min-w-0">
                      <p className="text-sm font-semibold text-slate-900 dark:text-white truncate">{item.app.name}</p>
                      <p className="text-xs text-slate-500 truncate">v{item.app.latestVersion} · {item.app.primaryCategory}</p>
                    </div>
                  </button>
                ))}
              </div>
            )}
          </div>
        </div>
      )}

      {tab === 'downloads' && (
        <div className="rounded-[28px] liquid-glass p-6 space-y-4">
          <h2 className="font-display text-lg font-bold text-slate-900 dark:text-white">
            Download History
          </h2>
          {(library?.downloads || []).length === 0 ? (
            <p className="text-xs text-slate-500">You have not downloaded any APKs while signed in yet.</p>
          ) : (
            <div className="divide-y divide-slate-900/10 dark:divide-white/10">
              {library!.downloads.map((d) => (
                <div key={d.id} className="py-3.5 flex items-center justify-between gap-4">
                  <button
                    type="button"
                    onClick={() => onNavigate(`/app/${d.appSlug}`)}
                    className="flex items-center gap-3 text-left min-w-0"
                  >
                    <AppIcon src={d.appIcon} alt={d.appName} className="h-10 w-10 rounded-xl" />
                    <div className="min-w-0">
                      <p className="text-sm font-semibold text-slate-900 dark:text-white truncate">
                        {d.appName} v{d.versionName}
                      </p>
                      <p className="text-xs text-slate-500 truncate">
                        {d.mirrorName} · {d.fileSizeLabel}
                      </p>
                    </div>
                  </button>
                  <div className="text-right shrink-0">
                    <span className="text-xs text-emerald-500 font-medium">
                      Completed
                    </span>
                    <p className="text-[11px] text-slate-500 tabular-nums">
                      {new Date(d.createdAt).toLocaleDateString()}
                    </p>
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>
      )}

      {tab === 'reviews' && (
        <div className="rounded-[28px] liquid-glass p-6 space-y-4">
          <h2 className="font-display text-lg font-bold text-slate-900 dark:text-white">
            Your Reviews ({library?.reviews.length ?? 0})
          </h2>
          {(library?.reviews || []).length === 0 ? (
            <p className="text-xs text-slate-500">You have not reviewed any applications yet.</p>
          ) : (
            <div className="space-y-4">
              {library!.reviews.map((rev) => (
                <div key={rev.id} className="rounded-2xl liquid-glass-subtle p-4 space-y-2">
                  <div className="flex items-center justify-between gap-2">
                    <button
                      type="button"
                      onClick={() => onNavigate(`/app/${rev.appSlug}`)}
                      className="text-sm font-semibold text-slate-900 dark:text-white hover:text-blue-500"
                    >
                      {rev.appName}
                    </button>
                    <span className="inline-flex items-center gap-1 text-xs text-amber-400">
                      <Star className="h-3.5 w-3.5 fill-amber-400" />
                      {rev.rating}.0
                    </span>
                  </div>
                  {rev.title && <p className="text-xs font-semibold text-slate-800 dark:text-slate-200">{rev.title}</p>}
                  <p className="text-xs text-slate-600 dark:text-slate-300">{rev.body}</p>
                </div>
              ))}
            </div>
          )}
        </div>
      )}

      {tab === 'notifications' && (
        <div className="rounded-[28px] liquid-glass p-6 space-y-4">
          <div className="flex items-center justify-between">
            <h2 className="font-display text-lg font-bold text-slate-900 dark:text-white">
              Notifications &amp; Update Alerts
            </h2>
            <button
              type="button"
              onClick={handleMarkNotificationsRead}
              className="text-xs font-medium text-blue-500 hover:underline"
            >
              Mark all read
            </button>
          </div>
          {notifs.length === 0 ? (
            <p className="text-xs text-slate-500">No notifications yet.</p>
          ) : (
            <div className="space-y-3">
              {notifs.map((n) => (
                <div
                  key={n.id}
                  className={`rounded-2xl p-4 ${
                    n.isRead ? 'liquid-glass-subtle opacity-75' : 'liquid-glass-subtle border-blue-500/40'
                  }`}
                >
                  <div className="flex items-center justify-between gap-2">
                    <p className="text-sm font-semibold text-slate-900 dark:text-white">{n.title}</p>
                    <span className="text-[11px] text-slate-500 tabular-nums">
                      {new Date(n.createdAt).toLocaleDateString()}
                    </span>
                  </div>
                  <p className="mt-1 text-xs text-slate-600 dark:text-slate-300">{n.message}</p>
                </div>
              ))}
            </div>
          )}
        </div>
      )}
    </div>
  );
};
