import React, { useState } from 'react';
import { Package } from 'lucide-react';

interface AppIconProps {
  src: string;
  alt: string;
  className?: string;
}

export const AppIcon: React.FC<AppIconProps> = ({ src, alt, className = 'h-14 w-14 rounded-2xl' }) => {
  const [failed, setFailed] = useState(false);

  if (failed || !src) {
    return (
      <div
        className={`flex items-center justify-center bg-gradient-to-br from-slate-800 to-slate-950 text-blue-400 border border-white/10 shrink-0 ${className}`}
        aria-label={alt}
      >
        <Package className="h-1/2 w-1/2" />
      </div>
    );
  }

  return (
    <img
      src={src}
      alt={alt}
      referrerPolicy="no-referrer"
      onError={() => setFailed(true)}
      className={`object-cover bg-slate-900 shrink-0 select-none ${className}`}
    />
  );
};
