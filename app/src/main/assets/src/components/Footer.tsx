import React from 'react';
import { Moon, Shield, Sun } from 'lucide-react';
import { PWAInstallButton } from '../hooks/usePWAInstall';

interface FooterProps {
  theme: 'dark' | 'light';
  onToggleTheme: () => void;
  onNavigate: (path: string) => void;
  isAdmin?: boolean;
}

export const Footer: React.FC<FooterProps> = ({ theme, onToggleTheme, onNavigate, isAdmin }) => {
  return (
    <footer className="mt-20 pb-24 md:pb-12 px-4 sm:px-6 border-t border-slate-900/10 dark:border-white/10">
      <div className="mx-auto max-w-7xl pt-10 flex flex-col gap-8">
        <div className="flex flex-col md:flex-row md:items-center justify-between gap-6">
          <div className="space-y-1.5">
            <div className="flex items-center gap-2.5">
              <img src="/icon.svg" alt="SpiderStore" className="h-6 w-6 rounded-md" />
              <span className="font-display text-base font-bold text-slate-900 dark:text-white">
                SpiderStore
              </span>
            </div>
            <p className="text-xs text-slate-600 dark:text-slate-400">
              Android APK Archive &amp; App Store
            </p>
          </div>

          <div className="flex flex-wrap items-center gap-3">
            <button
              type="button"
              onClick={onToggleTheme}
              className="inline-flex items-center gap-2 rounded-xl px-3.5 py-2 text-xs font-medium liquid-glass-subtle text-slate-800 dark:text-slate-100 hover:opacity-90 whitespace-nowrap shrink-0"
            >
              {theme === 'dark' ? <Sun className="h-3.5 w-3.5" /> : <Moon className="h-3.5 w-3.5" />}
              {theme === 'dark' ? 'Light Liquid Glass' : 'Dark Liquid Glass'}
            </button>
            <PWAInstallButton />
            {isAdmin && (
              <button
                type="button"
                onClick={() => onNavigate('/admin')}
                className="inline-flex items-center gap-1.5 rounded-xl px-3.5 py-2 text-xs font-medium liquid-glass-subtle text-blue-600 dark:text-blue-400 whitespace-nowrap shrink-0"
              >
                <Shield className="h-3.5 w-3.5" />
                Admin Console
              </button>
            )}
          </div>
        </div>

        <div className="flex flex-wrap items-center justify-between gap-4 pt-6 border-t border-slate-900/10 dark:border-white/10 text-xs text-slate-500 dark:text-slate-400">
          <span>© {new Date().getFullYear()} SpiderStore. All rights reserved.</span>
          <div className="flex flex-wrap items-center gap-5">
            <button type="button" onClick={() => onNavigate('/about')} className="hover:text-slate-900 dark:hover:text-white">
              About
            </button>
            <button type="button" onClick={() => onNavigate('/contact')} className="hover:text-slate-900 dark:hover:text-white">
              Contact
            </button>
            <button type="button" onClick={() => onNavigate('/privacy')} className="hover:text-slate-900 dark:hover:text-white">
              Privacy Policy
            </button>
            <button type="button" onClick={() => onNavigate('/terms')} className="hover:text-slate-900 dark:hover:text-white">
              Terms
            </button>
            <button type="button" onClick={() => onNavigate('/developer')} className="hover:text-slate-900 dark:hover:text-white">
              Developer Portal
            </button>
            <a href="/sitemap.xml" className="hover:text-slate-900 dark:hover:text-white">
              Sitemap
            </a>
            <a href="/robots.txt" className="hover:text-slate-900 dark:hover:text-white">
              Robots
            </a>
          </div>
        </div>
      </div>
    </footer>
  );
};
