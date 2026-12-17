import { useCallback, useEffect, useState } from 'react';
import { onAuthStateChanged } from 'firebase/auth';
import { AnimatePresence, motion } from 'framer-motion';
import { auth, authFetch } from './lib/firebase';
import type { UserSessionData } from './types/store';
import { DownloadProvider } from './hooks/useDownloadManager';
import { OfflineIndicator } from './hooks/usePWAInstall';
import { Navbar } from './components/Navbar';
import { MobileBottomNav } from './components/MobileBottomNav';
import { DownloadTray } from './components/DownloadTray';
import { Footer } from './components/Footer';
import { HomePage } from './pages/HomePage';
import { SearchPage } from './pages/SearchPage';
import { AppDetailPage } from './pages/AppDetailPage';
import { ComparePage } from './pages/ComparePage';
import { AccountPage } from './pages/AccountPage';
import { DeveloperPage } from './pages/DeveloperPage';
import { DeveloperProfilePage } from './pages/DeveloperProfilePage';
import { AdminPage } from './pages/AdminPage';
import { AboutPage, ContactPage, PrivacyPage, TermsPage } from './pages/InfoPages';
import { CategoriesPage } from './pages/CategoriesPage';

function getInitialTheme(): 'dark' | 'light' {
  try {
    const saved = localStorage.getItem('spiderstore_theme');
    return saved === 'light' ? 'light' : 'dark';
  } catch {
    return 'dark';
  }
}

export default function App() {
  const [locationUrl, setLocationUrl] = useState(
    () => window.location.pathname + window.location.search,
  );
  const [theme, setTheme] = useState<'dark' | 'light'>(getInitialTheme);
  const [session, setSession] = useState<UserSessionData | null>(null);
  const [sessionError, setSessionError] = useState<string | null>(null);
  const [compareSlugs, setCompareSlugs] = useState<string[]>([]);

  useEffect(() => {
    const root = document.documentElement;
    if (theme === 'dark') {
      root.classList.add('dark');
    } else {
      root.classList.remove('dark');
    }
    try {
      localStorage.setItem('spiderstore_theme', theme);
    } catch {
      // ignore
    }
  }, [theme]);

  const toggleTheme = useCallback(() => {
    setTheme((prev) => (prev === 'dark' ? 'light' : 'dark'));
  }, []);

  const refreshSession = useCallback(async () => {
    if (!auth.currentUser) {
      setSession(null);
      setSessionError(null);
      return;
    }
    try {
      const res = await authFetch('/api/me');
      if (res.ok) {
        const data = (await res.json()) as UserSessionData;
        setSession(data);
        setSessionError(null);
        if (data.profile?.themePreference === 'light' || data.profile?.themePreference === 'dark') {
          setTheme(data.profile.themePreference);
        }
      } else {
        const errBody = await res.json().catch(() => ({ error: 'Unable to sign in.' })) as { error?: string };
        setSession(null);
        setSessionError(errBody.error || `Sign-in rejected (HTTP ${res.status}).`);
      }
    } catch (err) {
      setSession(null);
      setSessionError(err instanceof Error ? err.message : 'Unable to verify session.');
    }
  }, []);

  useEffect(() => {
    const unsub = onAuthStateChanged(auth, (user) => {
      if (user) {
        refreshSession();
      } else {
        setSession(null);
        setSessionError(null);
      }
    });
    return () => unsub();
  }, [refreshSession]);

  useEffect(() => {
    const onPop = () => {
      setLocationUrl(window.location.pathname + window.location.search);
    };
    window.addEventListener('popstate', onPop);
    return () => window.removeEventListener('popstate', onPop);
  }, []);

  const navigate = useCallback((nextPath: string) => {
    if (nextPath !== window.location.pathname + window.location.search) {
      window.history.pushState({}, '', nextPath);
      setLocationUrl(nextPath);
      window.scrollTo({ top: 0, behavior: 'smooth' });
    }
  }, []);

  const toggleCompare = useCallback((slug: string) => {
    setCompareSlugs((prev) => {
      if (prev.includes(slug)) return prev.filter((s) => s !== slug);
      if (prev.length >= 4) return [...prev.slice(1), slug];
      return [...prev, slug];
    });
  }, []);

  const parsedUrl = new URL(locationUrl, 'https://spiderstore.local');
  const pathname = parsedUrl.pathname;
  const searchParams = parsedUrl.searchParams;

  let pageNode: React.ReactNode;
  if (pathname === '/' || pathname === '') {
    pageNode = <HomePage onNavigate={navigate} />;
  } else if (pathname === '/search') {
    pageNode = (
      <SearchPage
        initialQuery={searchParams.get('q') || ''}
        initialCategory={searchParams.get('category') || 'all'}
        initialSort={searchParams.get('sort') || 'popular'}
        onNavigate={navigate}
      />
    );
  } else if (pathname.startsWith('/category/')) {
    const catSlug = decodeURIComponent(pathname.slice('/category/'.length));
    pageNode = (
      <SearchPage
        initialQuery={searchParams.get('q') || ''}
        initialCategory={catSlug}
        initialSort={searchParams.get('sort') || 'popular'}
        onNavigate={navigate}
      />
    );
  } else if (pathname.startsWith('/app/')) {
    const appSlug = decodeURIComponent(pathname.slice('/app/'.length));
    pageNode = (
      <AppDetailPage
        slug={appSlug}
        session={session}
        compareSlugs={compareSlugs}
        onToggleCompare={toggleCompare}
        onNavigate={navigate}
      />
    );
  } else if (pathname === '/categories') {
    pageNode = <CategoriesPage onNavigate={navigate} />;
  } else if (pathname === '/compare') {
    pageNode = (
      <ComparePage
        compareSlugs={compareSlugs}
        onToggleCompare={toggleCompare}
        onNavigate={navigate}
      />
    );
  } else if (pathname === '/account') {
    pageNode = (
      <AccountPage
        session={session}
        sessionError={sessionError}
        theme={theme}
        onToggleTheme={toggleTheme}
        onRefreshSession={refreshSession}
        onNavigate={navigate}
      />
    );
  } else if (pathname === '/developer') {
    pageNode = (
      <DeveloperPage
        session={session}
        onRefreshSession={refreshSession}
        onNavigate={navigate}
      />
    );
  } else if (pathname.startsWith('/developer/')) {
    const devRef = decodeURIComponent(pathname.slice('/developer/'.length));
    pageNode = <DeveloperProfilePage developerRef={devRef} onNavigate={navigate} />;
  } else if (pathname === '/admin') {
    pageNode = <AdminPage session={session} onNavigate={navigate} />;
  } else if (pathname === '/about') {
    pageNode = <AboutPage />;
  } else if (pathname === '/contact') {
    pageNode = <ContactPage />;
  } else if (pathname === '/privacy') {
    pageNode = <PrivacyPage />;
  } else if (pathname === '/terms') {
    pageNode = <TermsPage />;
  } else {
    pageNode = <HomePage onNavigate={navigate} />;
  }

  return (
    <DownloadProvider>
      <div className="min-h-screen relative flex flex-col bg-[#F2F4F8] dark:bg-[#05060A] text-slate-900 dark:text-slate-100 transition-colors duration-200">
        {/* Ambient Liquid Glass Refraction Backdrops */}
        <div className="pointer-events-none fixed inset-0 overflow-hidden -z-0">
          <div className="absolute -top-40 left-1/4 h-[420px] w-[420px] rounded-full bg-blue-600/15 dark:bg-blue-600/15 blur-[130px]" />
          <div className="absolute top-1/3 -right-32 h-[380px] w-[380px] rounded-full bg-indigo-500/10 dark:bg-indigo-500/12 blur-[130px]" />
        </div>

        <Navbar currentPath={pathname} session={session} onNavigate={navigate} />

        <main className="relative z-10 flex-1">
          <AnimatePresence mode="wait">
            <motion.div
              key={pathname + parsedUrl.search}
              initial={{ opacity: 0, y: 6 }}
              animate={{ opacity: 1, y: 0 }}
              exit={{ opacity: 0, y: -4 }}
              transition={{ duration: 0.16, ease: [0.16, 1, 0.3, 1] }}
            >
              {pageNode}
            </motion.div>
          </AnimatePresence>
        </main>

        <Footer
          theme={theme}
          onToggleTheme={toggleTheme}
          onNavigate={navigate}
          isAdmin={session?.user.role === 'admin'}
        />

        <MobileBottomNav currentPath={pathname} onNavigate={navigate} />
        <DownloadTray />
        <OfflineIndicator />
      </div>
    </DownloadProvider>
  );
}
