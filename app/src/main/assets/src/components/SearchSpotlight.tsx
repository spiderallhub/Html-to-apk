import React, { useEffect, useRef, useState } from 'react';
import { ArrowUpRight, Clock, Search, TrendingUp, X } from 'lucide-react';
import { optionalAuthFetch } from '../lib/firebase';
import { AppIcon } from './AppIcon';

interface SuggestionApp {
  id: number;
  slug: string;
  name: string;
  developerName: string;
  packageName: string;
  primaryCategory: string;
  iconUrl: string;
  latestVersion: string;
  ratingAvg: string;
}

interface SearchSpotlightProps {
  initialQuery?: string;
  onSearchSubmit: (query: string) => void;
  onSelectApp: (slug: string) => void;
  compact?: boolean;
}

export const SearchSpotlight: React.FC<SearchSpotlightProps> = ({
  initialQuery = '',
  onSearchSubmit,
  onSelectApp,
  compact = false,
}) => {
  const [query, setQuery] = useState(initialQuery);
  const [open, setOpen] = useState(false);
  const [suggestions, setSuggestions] = useState<SuggestionApp[]>([]);
  const [popularSearches, setPopularSearches] = useState<string[]>([]);
  const [recentSearches, setRecentSearches] = useState<string[]>([]);
  const containerRef = useRef<HTMLDivElement>(null);
  const inputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    setQuery(initialQuery);
  }, [initialQuery]);

  useEffect(() => {
    const onDocClick = (e: MouseEvent) => {
      if (containerRef.current && !containerRef.current.contains(e.target as Node)) {
        setOpen(false);
      }
    };
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === '/' && document.activeElement?.tagName !== 'INPUT' && document.activeElement?.tagName !== 'TEXTAREA') {
        e.preventDefault();
        inputRef.current?.focus();
        setOpen(true);
      }
    };
    document.addEventListener('mousedown', onDocClick);
    window.addEventListener('keydown', onKeyDown);
    return () => {
      document.removeEventListener('mousedown', onDocClick);
      window.removeEventListener('keydown', onKeyDown);
    };
  }, []);

  useEffect(() => {
    if (!open) return;
    const timer = setTimeout(async () => {
      try {
        const res = await optionalAuthFetch(`/api/search/suggestions?q=${encodeURIComponent(query.trim())}`);
        if (res.ok) {
          const data = await res.json();
          setSuggestions(data.suggestions || []);
          setPopularSearches(data.popularSearches || []);
          setRecentSearches(data.recentSearches || []);
        }
      } catch {
        // silent fallback
      }
    }, 160);
    return () => clearTimeout(timer);
  }, [query, open]);

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    setOpen(false);
    onSearchSubmit(query.trim());
  };

  return (
    <div ref={containerRef} className="relative w-full">
      <form onSubmit={handleSubmit} className="relative">
        <Search className="pointer-events-none absolute left-4 top-1/2 -translate-y-1/2 h-4 w-4 text-slate-500 dark:text-slate-400" />
        <input
          ref={inputRef}
          type="search"
          value={query}
          onFocus={() => setOpen(true)}
          onChange={(e) => {
            setQuery(e.target.value);
            setOpen(true);
          }}
          placeholder="Search apps & games"
          aria-label="Search SpiderStore catalog"
          className={`w-full rounded-full liquid-glass pl-11 pr-24 text-sm text-slate-900 dark:text-white placeholder:text-slate-500 dark:placeholder:text-slate-400 focus:outline-none focus:ring-2 focus:ring-emerald-600/60 ${
            compact ? 'h-11' : 'h-13 sm:h-14'
          }`}
        />
        <div className="absolute right-1.5 top-1/2 -translate-y-1/2 flex items-center gap-1.5">
          {query && (
            <button
              type="button"
              onClick={() => {
                setQuery('');
                inputRef.current?.focus();
              }}
              aria-label="Clear search"
              className="h-8 w-8 rounded-full flex items-center justify-center text-slate-500 hover:text-slate-900 dark:hover:text-white"
            >
              <X className="h-4 w-4" />
            </button>
          )}
          <button
            type="submit"
            className="rounded-full px-4 py-1.5 text-xs font-semibold text-white liquid-glass-cta whitespace-nowrap shrink-0"
          >
            Search
          </button>
        </div>
      </form>

      {open && (
        <div className="absolute left-0 right-0 top-full mt-2 z-40 rounded-3xl liquid-glass p-4 shadow-2xl">
          {suggestions.length > 0 && (
            <div className="space-y-1">
              <p className="px-2 pb-1 text-xs font-medium text-slate-500 dark:text-slate-400">
                Matching Applications
              </p>
              {suggestions.map((item) => (
                <button
                  key={item.id}
                  type="button"
                  onClick={() => {
                    setOpen(false);
                    onSelectApp(item.slug);
                  }}
                  className="w-full flex items-center justify-between gap-3 rounded-2xl p-2.5 text-left hover:bg-slate-900/5 dark:hover:bg-white/10 transition-colors"
                >
                  <div className="flex items-center gap-3 min-w-0">
                    <AppIcon src={item.iconUrl} alt={item.name} className="h-10 w-10 rounded-xl" />
                    <div className="min-w-0">
                      <p className="text-sm font-semibold text-slate-900 dark:text-white truncate">
                        {item.name}
                      </p>
                      <p className="text-xs text-slate-500 dark:text-slate-400 truncate">
                        {item.developerName} · {item.primaryCategory}
                      </p>
                    </div>
                  </div>
                  <ArrowUpRight className="h-4 w-4 text-slate-400 shrink-0" />
                </button>
              ))}
            </div>
          )}

          {recentSearches.length > 0 && (
            <div className={suggestions.length > 0 ? 'mt-3 pt-3 border-t border-slate-900/10 dark:border-white/10' : ''}>
              <p className="px-2 pb-2 text-xs font-medium text-slate-500 dark:text-slate-400 flex items-center gap-1.5">
                <Clock className="h-3.5 w-3.5" />
                Recent Searches
              </p>
              <div className="flex flex-wrap gap-2 px-1">
                {recentSearches.map((term) => (
                  <button
                    key={term}
                    type="button"
                    onClick={() => {
                      setQuery(term);
                      setOpen(false);
                      onSearchSubmit(term);
                    }}
                    className="rounded-xl px-3 py-1.5 text-xs font-medium liquid-glass-subtle text-slate-700 dark:text-slate-200 hover:text-blue-500"
                  >
                    {term}
                  </button>
                ))}
              </div>
            </div>
          )}

          {popularSearches.length > 0 && (
            <div className={suggestions.length > 0 || recentSearches.length > 0 ? 'mt-3 pt-3 border-t border-slate-900/10 dark:border-white/10' : ''}>
              <p className="px-2 pb-2 text-xs font-medium text-slate-500 dark:text-slate-400 flex items-center gap-1.5">
                <TrendingUp className="h-3.5 w-3.5" />
                Popular Searches
              </p>
              <div className="flex flex-wrap gap-2 px-1">
                {popularSearches.map((term) => (
                  <button
                    key={term}
                    type="button"
                    onClick={() => {
                      setQuery(term);
                      setOpen(false);
                      onSearchSubmit(term);
                    }}
                    className="rounded-xl px-3 py-1.5 text-xs font-medium liquid-glass-subtle text-slate-700 dark:text-slate-200 hover:text-blue-500"
                  >
                    {term}
                  </button>
                ))}
              </div>
            </div>
          )}
        </div>
      )}
    </div>
  );
};
