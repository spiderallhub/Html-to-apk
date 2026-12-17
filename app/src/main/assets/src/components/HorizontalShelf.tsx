import React, { useRef } from 'react';
import { ChevronLeft, ChevronRight } from 'lucide-react';
import type { ApplicationItem } from '../types/store';
import { AppCard } from './AppCard';

interface HorizontalShelfProps {
  title: string;
  subtitle?: string;
  apps: ApplicationItem[];
  onSelectApp: (slug: string) => void;
  onViewAll?: () => void;
}

export const HorizontalShelf: React.FC<HorizontalShelfProps> = ({
  title,
  subtitle,
  apps,
  onSelectApp,
  onViewAll,
}) => {
  const scrollRef = useRef<HTMLDivElement>(null);

  if (apps.length === 0) return null;

  const scrollBy = (delta: number) => {
    scrollRef.current?.scrollBy({ left: delta, behavior: 'smooth' });
  };

  return (
    <section className="space-y-4">
      <div className="flex items-end justify-between gap-4">
        <div className="min-w-0">
          <h2 className="font-display text-lg sm:text-xl font-semibold tracking-tight text-slate-900 dark:text-white">
            {title}
          </h2>
          {subtitle && (
            <p className="mt-1 text-sm text-slate-600 dark:text-slate-400">{subtitle}</p>
          )}
        </div>

        <div className="flex items-center gap-2 shrink-0">
          {onViewAll && (
            <button
              type="button"
              onClick={onViewAll}
              className="px-3 py-1.5 text-xs font-medium text-emerald-700 dark:text-emerald-400 hover:underline whitespace-nowrap shrink-0"
            >
              See more
            </button>
          )}
          <div className="hidden sm:flex items-center gap-1.5">
            <button
              type="button"
              aria-label={`Scroll ${title} left`}
              onClick={() => scrollBy(-320)}
              className="h-9 w-9 rounded-full liquid-glass-subtle flex items-center justify-center text-slate-700 dark:text-slate-200 hover:scale-105 transition-transform"
            >
              <ChevronLeft className="h-4 w-4" />
            </button>
            <button
              type="button"
              aria-label={`Scroll ${title} right`}
              onClick={() => scrollBy(320)}
              className="h-9 w-9 rounded-full liquid-glass-subtle flex items-center justify-center text-slate-700 dark:text-slate-200 hover:scale-105 transition-transform"
            >
              <ChevronRight className="h-4 w-4" />
            </button>
          </div>
        </div>
      </div>

      <div
        ref={scrollRef}
        className="flex gap-4 overflow-x-auto pb-2 snap-x snap-mandatory no-scrollbar"
      >
        {apps.map((app) => (
          <AppCard key={app.id} app={app} onSelect={onSelectApp} compact />
        ))}
      </div>
    </section>
  );
};
