import React from 'react';
import { Compass, Grid, Search, User } from 'lucide-react';

interface MobileBottomNavProps {
  currentPath: string;
  onNavigate: (path: string) => void;
}

export const MobileBottomNav: React.FC<MobileBottomNavProps> = ({ currentPath, onNavigate }) => {
  const items = [
    { label: 'Apps', path: '/', icon: Compass },
    { label: 'Search', path: '/search', icon: Search },
    { label: 'Categories', path: '/categories', icon: Grid },
    { label: 'Account', path: '/account', icon: User },
  ];

  return (
    <nav
      aria-label="Mobile navigation"
      className="md:hidden fixed bottom-0 left-0 right-0 z-40 px-3 pb-2 pointer-events-none"
    >
      <div className="mx-auto max-w-md rounded-2xl liquid-glass grid grid-cols-4 h-14 pointer-events-auto">
        {items.map((item) => {
          const Icon = item.icon;
          const active =
            item.path === '/'
              ? currentPath === '/'
              : currentPath.startsWith(item.path);
          return (
            <button
              key={item.path}
              type="button"
              onClick={() => onNavigate(item.path)}
              className={`min-h-[44px] flex flex-col items-center justify-center gap-0.5 transition-colors ${
                active
                  ? 'text-emerald-700 dark:text-emerald-400'
                  : 'text-slate-600 dark:text-slate-400'
              }`}
            >
              <Icon className="h-5 w-5" />
              <span className="text-[10px] font-medium tracking-tight">{item.label}</span>
            </button>
          );
        })}
      </div>
    </nav>
  );
};
