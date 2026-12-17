import React, { useEffect, useState } from 'react';
import type { CategoryItem } from '../types/store';

interface CategoriesPageProps {
  onNavigate: (path: string) => void;
}

export const CategoriesPage: React.FC<CategoriesPageProps> = ({ onNavigate }) => {
  const [categories, setCategories] = useState<CategoryItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    setLoading(true);
    fetch('/api/home')
      .then((r) => {
        if (!r.ok) throw new Error('Unable to load categories.');
        return r.json();
      })
      .then((d) => setCategories(d.categories || []))
      .catch((err) => setError(err instanceof Error ? err.message : 'Unable to load categories.'))
      .finally(() => setLoading(false));
  }, []);

  return (
    <div className="mx-auto max-w-5xl px-4 sm:px-6 pt-6 space-y-6">
      <h1 className="font-display text-2xl sm:text-3xl font-bold text-slate-900 dark:text-white">
        Categories
      </h1>

      {loading && (
        <div className="grid grid-cols-1 sm:grid-cols-2 md:grid-cols-3 gap-3">
          {[1, 2, 3, 4, 5, 6].map((n) => (
            <div key={n} className="h-16 rounded-2xl liquid-glass animate-pulse" />
          ))}
        </div>
      )}

      {error && !loading && (
        <div className="rounded-2xl liquid-glass p-6 text-sm text-red-500">{error}</div>
      )}

      {!loading && !error && (
        <div className="grid grid-cols-1 sm:grid-cols-2 md:grid-cols-3 gap-3">
          {categories.map((cat) => (
            <button
              key={cat.id}
              type="button"
              onClick={() => onNavigate(`/category/${cat.slug}`)}
              className="rounded-2xl liquid-glass px-5 py-4 flex items-center justify-between gap-3 text-left transition-transform hover:-translate-y-0.5"
            >
              <span className="text-sm font-medium text-slate-900 dark:text-white truncate">
                {cat.name}
              </span>
              <span className="text-xs text-slate-500 dark:text-slate-400 tabular-nums shrink-0">
                {cat.appCount ?? 0}
              </span>
            </button>
          ))}
        </div>
      )}
    </div>
  );
};
