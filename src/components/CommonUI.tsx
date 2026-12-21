import React, { useState } from 'react';
import { AppTab } from '../types';

export const BrandLogo: React.FC<{ className?: string }> = ({ className = 'w-7 h-7' }) => (
  <svg className={`${className} shrink-0`} viewBox="0 0 32 32" fill="none" aria-hidden="true">
    <rect width="32" height="32" rx="9" fill="#161922" />
    <path d="M11 9.5L23 16L11 22.5V9.5Z" fill="#7C5CFF" />
    <path d="M11 9.5L17 16L11 22.5V9.5Z" fill="#00E5FF" fillOpacity="0.85" />
  </svg>
);

interface SafeImageProps {
  src: string;
  alt: string;
  className?: string;
  fallbackTitle?: string;
}

export const SafeImage: React.FC<SafeImageProps> = ({ src, alt, className = '', fallbackTitle }) => {
  const [errored, setErrored] = useState(false);

  if (errored || !src) {
    return (
      <div
        className={`flex flex-col items-center justify-center bg-gradient-to-br from-[#231B3B] via-[#161922] to-[#0D0F14] p-3 text-center ${className}`}
        role="img"
        aria-label={alt}
      >
        <span className="material-symbols-outlined text-2xl text-dark-primary/80 mb-1" aria-hidden="true">
          movie
        </span>
        <span className="text-[11px] font-medium text-dark-on-surface-variant line-clamp-2">
          {fallbackTitle || alt}
        </span>
      </div>
    );
  }

  return (
    <img
      src={src}
      alt={alt}
      referrerPolicy="no-referrer"
      onError={() => setErrored(true)}
      className={className}
    />
  );
};

interface BottomNavProps {
  activeTab: AppTab;
  onNavigate: (tab: AppTab | 'search') => void;
}

export const BottomNav: React.FC<BottomNavProps> = ({ activeTab, onNavigate }) => {
  return (
    <nav
      aria-label="主导航"
      className="fixed bottom-4 left-1/2 -translate-x-1/2 z-40 rounded-full bg-dark-surface-container/90 backdrop-blur-md border border-dark-outline-variant px-2 py-1.5 flex items-center gap-1 shadow-xl shadow-black/40"
    >
      <button
        type="button"
        onClick={() => onNavigate('home')}
        aria-current={activeTab === 'home' ? 'page' : undefined}
        className={`inline-flex items-center gap-1.5 px-4 py-2 rounded-full text-xs font-semibold whitespace-nowrap shrink-0 transition-colors duration-150 ${
          activeTab === 'home'
            ? 'bg-dark-primary text-dark-on-primary'
            : 'text-dark-on-surface-variant hover:text-dark-on-surface'
        }`}
      >
        <span
          className={`material-symbols-outlined text-[18px] ${activeTab === 'home' ? 'ms-filled' : ''}`}
          aria-hidden="true"
        >
          home
        </span>
        <span>探索</span>
      </button>

      <button
        type="button"
        onClick={() => onNavigate('search')}
        className="inline-flex items-center gap-1.5 px-4 py-2 rounded-full text-xs font-semibold text-dark-on-surface-variant hover:text-dark-on-surface whitespace-nowrap shrink-0 transition-colors duration-150"
      >
        <span className="material-symbols-outlined text-[18px]" aria-hidden="true">
          search
        </span>
        <span>搜索</span>
      </button>

      <button
        type="button"
        onClick={() => onNavigate('source-hub')}
        aria-current={activeTab === 'source-hub' ? 'page' : undefined}
        className={`inline-flex items-center gap-1.5 px-4 py-2 rounded-full text-xs font-semibold whitespace-nowrap shrink-0 transition-colors duration-150 ${
          activeTab === 'source-hub'
            ? 'bg-dark-primary text-dark-on-primary'
            : 'text-dark-on-surface-variant hover:text-dark-on-surface'
        }`}
      >
        <span
          className={`material-symbols-outlined text-[18px] ${activeTab === 'source-hub' ? 'ms-filled' : ''}`}
          aria-hidden="true"
        >
          person
        </span>
        <span>我的</span>
      </button>
    </nav>
  );
};

interface SwitchToggleProps {
  checked: boolean;
  onChange: (checked: boolean) => void;
  label: string;
}

export const SwitchToggle: React.FC<SwitchToggleProps> = ({ checked, onChange, label }) => (
  <button
    type="button"
    role="switch"
    aria-checked={checked}
    aria-label={label}
    onClick={(e) => {
      e.stopPropagation();
      onChange(!checked);
    }}
    className={`relative inline-flex h-6 w-11 shrink-0 items-center rounded-full transition-colors duration-150 ${
      checked
        ? 'bg-dark-primary'
        : 'bg-dark-surface-container-highest border border-dark-outline'
    }`}
  >
    <span
      className={`inline-block h-4 w-4 rounded-full transition-transform duration-150 ${
        checked
          ? 'translate-x-6 bg-dark-on-primary'
          : 'translate-x-1 bg-dark-on-surface-variant'
      }`}
    />
  </button>
);

export const Toast: React.FC<{ message: string | null }> = ({ message }) => {
  if (!message) return null;
  return (
    <div
      role="status"
      aria-live="polite"
      className="fixed bottom-22 left-1/2 -translate-x-1/2 z-50 px-4 py-2 rounded-full bg-dark-surface-container-high/95 backdrop-blur-md border border-dark-outline-variant text-xs font-medium text-dark-on-surface shadow-lg animate-toast-in whitespace-nowrap max-w-[90vw] truncate"
    >
      {message}
    </div>
  );
};
