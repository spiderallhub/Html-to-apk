import React from 'react';
import { User } from 'lucide-react';
import type { UserSessionData } from '../types/store';

interface NavbarProps {
  currentPath: string;
  session: UserSessionData | null;
  onNavigate: (path: string) => void;
}

export const Navbar: React.FC<NavbarProps> = ({ currentPath, session, onNavigate }) => {
  const navLinks = [
    { label: 'Apps', path: '/' },
    { label: 'Games', path: '/category/games' },
    { label: 'Categories', path: '/categories' },
    { label: 'Search', path: '/search' },
    { label: 'Developers', path: '/developer' },
  ];

  const displayName = session?.profile?.displayName || session?.user.email?.split('@')[0];

  return (
    <header className="sticky top-0 z-40 px-3 sm:px-6 pt-3">
      <div className="mx-auto max-w-7xl rounded-2xl liquid-glass px-4 sm:px-6 h-14 flex items-center justify-between gap-8">
        {/* Zone 1: Brand Wordmark */}
        <button
          type="button"
          onClick={() => onNavigate('/')}
          className="flex items-center gap-2.5 whitespace-nowrap shrink-0 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600 rounded-lg"
        >
          <img src="/icon.svg" alt="SpiderStore" className="h-7 w-7 rounded-lg" />
          <span className="font-display text-base font-bold tracking-tight text-slate-900 dark:text-white whitespace-nowrap shrink-0">
            SpiderStore
          </span>
        </button>

        {/* Zone 2: 5 concise single-line nav links */}
        <nav aria-label="Primary navigation" className="hidden md:flex items-center gap-6">
          {navLinks.map((link) => {
            const active =
              link.path === '/'
                ? currentPath === '/'
                : currentPath.startsWith(link.path);
            return (
              <button
                key={link.path}
                type="button"
                onClick={() => onNavigate(link.path)}
                className={`text-sm font-medium transition-colors whitespace-nowrap shrink-0 py-1 border-b-2 ${
                  active
                    ? 'text-emerald-700 dark:text-emerald-400 border-emerald-600 dark:border-emerald-400'
                    : 'text-slate-600 dark:text-slate-300 border-transparent hover:text-slate-900 dark:hover:text-white'
                }`}
              >
                {link.label}
              </button>
            );
          })}
        </nav>

        {/* Zone 3: 1 Primary Action */}
        <div className="flex items-center shrink-0">
          <button
            type="button"
            onClick={() => onNavigate(session?.user.role === 'admin' && currentPath !== '/admin' ? '/account' : '/account')}
            className="inline-flex items-center gap-2 rounded-xl px-4 py-2 text-xs font-semibold text-white liquid-glass-cta transition-transform active:scale-[0.98] whitespace-nowrap shrink-0 max-w-[170px]"
          >
            <User className="h-3.5 w-3.5 shrink-0" />
            <span className="truncate">
              {session ? displayName || 'Account' : 'Sign In'}
            </span>
          </button>
        </div>
      </div>
    </header>
  );
};
