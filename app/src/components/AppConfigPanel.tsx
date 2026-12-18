import { Hammer, ImagePlus, Sparkles, Trash2 } from 'lucide-react';
import { useEffect, useRef, useState } from 'react';
import type {
  AppConfig,
  ExternalLinksMode,
  InputMode,
  ScreenOrientationMode,
  StatusBarStyle,
} from '../types';

interface AppConfigPanelProps {
  mode: InputMode;
  config: AppConfig;
  onAppNameChange: (name: string) => void;
  onPackageIdChange: (pkg: string) => void;
  onGenerateUniquePackageId: () => void;
  onChange: (next: AppConfig) => void;
  iconFile: File | null;
  onIconChange: (file: File | null) => void;
  packageError: string | null;
  packageConflictWarning: string | null;
  githubConnected: boolean;
  canBuild: boolean;
  building: boolean;
  buildError: string | null;
  onBuild: () => void;
}

type ConfigTab = 'identity' | 'splash' | 'engine';

const LAUNCH_COLOR_PRESETS = [
  { label: 'Midnight', hex: '#0B1120' },
  { label: 'Pure Light', hex: '#FFFFFF' },
  { label: 'Deep Ocean', hex: '#09192F' },
  { label: 'Emerald', hex: '#071C17' },
];

async function normalizeIconToPng(file: File): Promise<File> {
  // Convert any image (JPG, WebP, SVG, PNG, GIF) into a crisp 512x512 PNG for Android mipmaps
  return new Promise((resolve) => {
    const img = new Image();
    const url = URL.createObjectURL(file);
    img.onload = () => {
      try {
        const size = 512;
        const canvas = document.createElement('canvas');
        canvas.width = size;
        canvas.height = size;
        const ctx = canvas.getContext('2d');
        if (!ctx) {
          URL.revokeObjectURL(url);
          resolve(file);
          return;
        }
        ctx.clearRect(0, 0, size, size);
        // Center-crop / cover inside 512x512
        const scale = Math.max(size / img.width, size / img.height);
        const w = img.width * scale;
        const h = img.height * scale;
        ctx.drawImage(img, (size - w) / 2, (size - h) / 2, w, h);
        canvas.toBlob(
          (blob) => {
            URL.revokeObjectURL(url);
            if (!blob) {
              resolve(file);
              return;
            }
            const baseName = file.name.replace(/\.[^.]+$/, '') || 'icon';
            resolve(new File([blob], `${baseName}.png`, { type: 'image/png' }));
          },
          'image/png',
          0.95
        );
      } catch {
        URL.revokeObjectURL(url);
        resolve(file);
      }
    };
    img.onerror = () => {
      URL.revokeObjectURL(url);
      resolve(file);
    };
    img.src = url;
  });
}

export function AppConfigPanel({
  mode,
  config,
  onAppNameChange,
  onPackageIdChange,
  onGenerateUniquePackageId,
  onChange,
  iconFile,
  onIconChange,
  packageError,
  packageConflictWarning,
  githubConnected,
  canBuild,
  building,
  buildError,
  onBuild,
}: AppConfigPanelProps) {
  const iconInputRef = useRef<HTMLInputElement>(null);
  const [iconPreviewUrl, setIconPreviewUrl] = useState<string | null>(null);
  const [activeTab, setActiveTab] = useState<ConfigTab>('identity');

  useEffect(() => {
    if (!iconFile) {
      setIconPreviewUrl(null);
      return;
    }
    const url = URL.createObjectURL(iconFile);
    setIconPreviewUrl(url);
    return () => URL.revokeObjectURL(url);
  }, [iconFile]);

  const isAndroidZip = mode === 'android-zip';
  const isWebMode = mode === 'html-code' || mode === 'html-file' || mode === 'web-zip';

  function updateField<K extends keyof AppConfig>(key: K, value: AppConfig[K]) {
    onChange({ ...config, [key]: value });
  }

  async function handleIconPicked(file: File | null) {
    if (!file) {
      onIconChange(null);
      return;
    }
    const normalized = await normalizeIconToPng(file);
    onIconChange(normalized);
  }

  return (
    <aside className="liquid-glass flex h-full flex-col justify-between rounded-2xl p-5">
      <div className="space-y-4">
        <div className="border-b border-white/10 pb-3.5">
          <div className="flex items-center justify-between gap-2">
            <h2 className="text-base font-semibold text-white">
              02. App Configuration
            </h2>
            {!isAndroidZip && (
              <span className="inline-flex items-center gap-1 text-[11px] font-medium text-emerald-300">
                <Sparkles className="h-3 w-3" />
                <span>Pro Studio</span>
              </span>
            )}
          </div>
          <p className="mt-1 text-xs text-slate-400">
            {isAndroidZip
              ? 'Custom Android Gradle ZIPs use their own manifest, Gradle config, and launcher icons.'
              : 'Configure app identity, zero-flash splash screen, all-file access, and native permissions.'}
          </p>

          {!isAndroidZip && (
            <div className="liquid-segment mt-3 grid grid-cols-3 gap-1 rounded-xl p-1">
              {(
                [
                  { id: 'identity', label: 'Identity' },
                  { id: 'splash', label: 'Splash & UI' },
                  { id: 'engine', label: 'Pro Engine' },
                ] as const
              ).map((tab) => (
                <button
                  key={tab.id}
                  type="button"
                  onClick={() => setActiveTab(tab.id)}
                  className={`rounded-lg px-2 py-1.5 text-xs font-medium transition-all whitespace-nowrap shrink-0 ${
                    activeTab === tab.id
                      ? 'liquid-segment-active text-white'
                      : 'text-slate-400 hover:text-slate-100'
                  }`}
                >
                  {tab.label}
                </button>
              ))}
            </div>
          )}
        </div>

        {/* Always show App Name in Android ZIP mode or Identity tab */}
        {(isAndroidZip || activeTab === 'identity') && (
          <div className="space-y-4">
            <div>
              <label htmlFor="app-name" className="block text-xs font-medium text-slate-200">
                App Name
              </label>
              <input
                id="app-name"
                type="text"
                value={config.appName}
                onChange={(e) => onAppNameChange(e.target.value)}
                placeholder="My App"
                className="liquid-well mt-1.5 w-full rounded-xl px-3.5 py-2 text-sm text-white placeholder-slate-500 focus:border-emerald-400/70 focus:outline-none"
              />
            </div>

            {!isAndroidZip && (
              <>
                <div>
                  <div className="flex items-center justify-between gap-2">
                    <label htmlFor="pkg-id" className="block text-xs font-medium text-slate-200">
                      Package Name / Application ID
                    </label>
                    <button
                      type="button"
                      onClick={onGenerateUniquePackageId}
                      className="text-[11px] font-medium text-emerald-400 transition-colors hover:text-emerald-300 whitespace-nowrap shrink-0"
                    >
                      Generate Unique ID
                    </button>
                  </div>
                  <input
                    id="pkg-id"
                    type="text"
                    value={config.packageId}
                    onChange={(e) => onPackageIdChange(e.target.value.toLowerCase())}
                    placeholder="com.cloudapk.myapp"
                    className={`liquid-well mt-1.5 w-full rounded-xl px-3.5 py-2 font-mono text-sm text-white placeholder-slate-500 focus:outline-none ${
                      packageError
                        ? 'border-red-400/70 focus:border-red-400'
                        : 'focus:border-emerald-400/70'
                    }`}
                  />
                  {packageError && (
                    <p className="mt-1 text-xs text-red-400">{packageError}</p>
                  )}
                  {!packageError && packageConflictWarning && (
                    <p className="mt-1.5 text-[11px] leading-relaxed text-amber-300">
                      {packageConflictWarning}
                    </p>
                  )}
                </div>

                <div className="grid grid-cols-2 gap-3">
                  <div>
                    <label htmlFor="ver-name" className="block text-xs font-medium text-slate-200">
                      Version Name
                    </label>
                    <input
                      id="ver-name"
                      type="text"
                      value={config.versionName}
                      onChange={(e) => updateField('versionName', e.target.value)}
                      placeholder="1.0.0"
                      className="liquid-well mt-1.5 w-full rounded-xl px-3.5 py-2 font-mono text-sm tabular-nums text-white focus:border-emerald-400/70 focus:outline-none"
                    />
                  </div>
                  <div>
                    <label htmlFor="ver-code" className="block text-xs font-medium text-slate-200">
                      Version Code
                    </label>
                    <input
                      id="ver-code"
                      type="number"
                      min={1}
                      value={config.versionCode}
                      onChange={(e) =>
                        updateField('versionCode', Math.max(1, parseInt(e.target.value, 10) || 1))
                      }
                      className="liquid-well mt-1.5 w-full rounded-xl px-3.5 py-2 font-mono text-sm tabular-nums text-white focus:border-emerald-400/70 focus:outline-none"
                    />
                  </div>
                </div>

                {/* Universal App Icon Uploader (PNG, JPG, WebP, SVG) */}
                <div>
                  <span className="block text-xs font-medium text-slate-200">
                    App Launcher Icon (PNG, JPG, WebP, SVG)
                  </span>
                  <div className="mt-1.5 flex items-center gap-3">
                    <div className="liquid-well flex h-12 w-12 shrink-0 items-center justify-center overflow-hidden rounded-2xl">
                      {iconPreviewUrl ? (
                        <img
                          src={iconPreviewUrl}
                          alt="App icon preview"
                          className="h-full w-full object-cover"
                        />
                      ) : (
                        <div className="flex h-8 w-8 items-center justify-center rounded-xl bg-emerald-500/20 text-xs font-bold text-emerald-300">
                          APK
                        </div>
                      )}
                    </div>
                    <div className="flex flex-1 items-center gap-2">
                      <input
                        ref={iconInputRef}
                        type="file"
                        accept="image/*"
                        className="hidden"
                        onChange={(e) => handleIconPicked(e.target.files?.[0] || null)}
                      />
                      <button
                        type="button"
                        onClick={() => iconInputRef.current?.click()}
                        className="liquid-btn-secondary inline-flex items-center gap-1.5 rounded-xl px-3 py-2 text-xs font-medium text-slate-100 whitespace-nowrap shrink-0"
                      >
                        <ImagePlus className="h-3.5 w-3.5 text-emerald-400" />
                        <span>{iconFile ? 'Replace Icon' : 'Upload Icon'}</span>
                      </button>
                      {iconFile && (
                        <button
                          type="button"
                          onClick={() => onIconChange(null)}
                          className="rounded-xl p-2 text-slate-400 transition-colors hover:bg-white/10 hover:text-red-400"
                          aria-label="Remove custom icon"
                        >
                          <Trash2 className="h-3.5 w-3.5" />
                        </button>
                      )}
                    </div>
                  </div>
                  <p className="mt-1 text-[11px] text-slate-400">
                    {iconFile
                      ? `${iconFile.name} · Auto-rendered to 512px mdpi–xxxhdpi mipmaps`
                      : 'Accepts any image format; auto-generates crisp Android launcher icons.'}
                  </p>
                </div>

                {/* Quick Summary of Active Defaults */}
                <div className="liquid-well rounded-xl px-3.5 py-2.5 text-[11px] leading-relaxed text-slate-300">
                  <span className="font-semibold text-white">Active Defaults:</span>{' '}
                  {config.enableSplashScreen ? 'Branded Splash Screen' : 'Direct Launch'} ·{' '}
                  {config.enableFileAccess ? 'All-File Upload & Download' : 'Basic WebView'} ·{' '}
                  {config.orientation === 'sensor' ? 'Auto Rotate' : config.orientation}
                </div>
              </>
            )}
          </div>
        )}

        {/* Tab 2: Splash Screen & Appearance (Zero Black Screen) */}
        {!isAndroidZip && activeTab === 'splash' && (
          <div className="space-y-4">
            <ToggleRow
              label="Branded Splash Screen (No Black Flash)"
              hint="Displays app icon & title until first frame paints"
              checked={config.enableSplashScreen}
              onChange={(v) => updateField('enableSplashScreen', v)}
            />

            <div>
              <div className="flex items-center justify-between gap-2">
                <label htmlFor="launch-bg-hex" className="block text-xs font-medium text-slate-200">
                  Launch Window Background
                </label>
                <span className="font-mono text-[11px] text-slate-400">
                  {config.launchBackgroundColor.toUpperCase()}
                </span>
              </div>
              <div className="mt-2 flex flex-wrap items-center gap-2">
                {LAUNCH_COLOR_PRESETS.map((preset) => {
                  const selected =
                    config.launchBackgroundColor.toUpperCase() === preset.hex.toUpperCase();
                  return (
                    <button
                      key={preset.hex}
                      type="button"
                      onClick={() => updateField('launchBackgroundColor', preset.hex)}
                      className={`inline-flex items-center gap-1.5 rounded-lg border px-2.5 py-1 text-[11px] font-medium transition-all ${
                        selected
                          ? 'border-emerald-400/70 bg-emerald-500/15 text-white'
                          : 'border-white/10 bg-white/[0.04] text-slate-300 hover:border-white/25'
                      }`}
                    >
                      <span
                        className="h-3 w-3 rounded-full border border-white/25"
                        style={{ backgroundColor: preset.hex }}
                      />
                      <span>{preset.label}</span>
                    </button>
                  );
                })}
                <input
                  id="launch-bg-hex"
                  type="color"
                  value={config.launchBackgroundColor}
                  onChange={(e) => updateField('launchBackgroundColor', e.target.value.toUpperCase())}
                  aria-label="Custom launch background color"
                  className="h-7 w-9 cursor-pointer rounded-lg border border-white/15 bg-transparent p-0.5"
                />
              </div>
            </div>

            {isWebMode && (
              <>
                <div className="grid grid-cols-2 gap-3">
                  <div>
                    <label htmlFor="screen-orient" className="block text-xs font-medium text-slate-200">
                      Orientation
                    </label>
                    <select
                      id="screen-orient"
                      value={config.orientation}
                      onChange={(e) =>
                        updateField('orientation', e.target.value as ScreenOrientationMode)
                      }
                      className="liquid-well mt-1.5 w-full rounded-xl px-3 py-2 text-xs text-white focus:border-emerald-400/70 focus:outline-none"
                    >
                      <option value="sensor" className="bg-slate-900">Auto (Sensor)</option>
                      <option value="portrait" className="bg-slate-900">Portrait Lock</option>
                      <option value="landscape" className="bg-slate-900">Landscape Lock</option>
                    </select>
                  </div>
                  <div>
                    <label htmlFor="status-bar-style" className="block text-xs font-medium text-slate-200">
                      Status Bar Icons
                    </label>
                    <select
                      id="status-bar-style"
                      value={config.statusBarStyle}
                      onChange={(e) =>
                        updateField('statusBarStyle', e.target.value as StatusBarStyle)
                      }
                      className="liquid-well mt-1.5 w-full rounded-xl px-3 py-2 text-xs text-white focus:border-emerald-400/70 focus:outline-none"
                    >
                      <option value="auto" className="bg-slate-900">Auto Contrast</option>
                      <option value="light" className="bg-slate-900">Light Icons</option>
                      <option value="dark" className="bg-slate-900">Dark Icons</option>
                    </select>
                  </div>
                </div>

                <div className="space-y-2 border-t border-white/10 pt-3">
                  <ToggleRow
                    label="Fullscreen / Immersive Mode"
                    checked={config.fullscreen}
                    onChange={(v) => updateField('fullscreen', v)}
                  />
                  <ToggleRow
                    label="Pull-to-Refresh (Swipe Down)"
                    checked={config.pullToRefresh}
                    onChange={(v) => updateField('pullToRefresh', v)}
                  />
                  <ToggleRow
                    label="Keep Screen Awake"
                    checked={config.keepScreenOn}
                    onChange={(v) => updateField('keepScreenOn', v)}
                  />
                </div>
              </>
            )}
          </div>
        )}

        {/* Tab 3: Pro Engine, File Support & Permissions */}
        {!isAndroidZip && activeTab === 'engine' && (
          <div className="space-y-3">
            <ToggleRow
              label="Internet Permission (INTERNET)"
              checked={config.internetPermission}
              onChange={(v) => updateField('internetPermission', v)}
            />

            {isWebMode && (
              <>
                <ToggleRow
                  label="All-File Upload & Download (*/*)"
                  hint="Supports <input type='file'>, PDF, Docs, Audio, Video, Blob saves"
                  checked={config.enableFileAccess}
                  onChange={(v) => updateField('enableFileAccess', v)}
                />
                <ToggleRow
                  label="Enable JavaScript"
                  checked={config.enableJavaScript}
                  onChange={(v) => updateField('enableJavaScript', v)}
                />
                <ToggleRow
                  label="DOM Storage & IndexedDB"
                  checked={config.enableDomStorage}
                  onChange={(v) => updateField('enableDomStorage', v)}
                />
                <ToggleRow
                  label="Back-Button WebView Navigation"
                  checked={config.enableBackNavigation}
                  onChange={(v) => updateField('enableBackNavigation', v)}
                />
                <ToggleRow
                  label="Enable Pinch-to-Zoom"
                  checked={config.enableZoom}
                  onChange={(v) => updateField('enableZoom', v)}
                />

                <div className="space-y-2 border-t border-white/10 pt-2.5">
                  <span className="block text-[11px] font-semibold uppercase tracking-wider text-slate-400">
                    Hardware & Device Permissions
                  </span>
                  <ToggleRow
                    label="Camera Access (Photo / WebRTC)"
                    checked={config.cameraPermission}
                    onChange={(v) => updateField('cameraPermission', v)}
                  />
                  <ToggleRow
                    label="Microphone Access (Audio / Voice)"
                    checked={config.microphonePermission}
                    onChange={(v) => updateField('microphonePermission', v)}
                  />
                  <ToggleRow
                    label="GPS Location Access"
                    checked={config.locationPermission}
                    onChange={(v) => updateField('locationPermission', v)}
                  />
                </div>

                <div className="space-y-2.5 border-t border-white/10 pt-2.5">
                  <div>
                    <label htmlFor="ext-links" className="block text-xs font-medium text-slate-200">
                      External Links Behavior
                    </label>
                    <select
                      id="ext-links"
                      value={config.externalLinksMode}
                      onChange={(e) =>
                        updateField('externalLinksMode', e.target.value as ExternalLinksMode)
                      }
                      className="liquid-well mt-1.5 w-full rounded-xl px-3 py-2 text-xs text-white focus:border-emerald-400/70 focus:outline-none"
                    >
                      <option value="external" className="bg-slate-900">
                        Open External Links in System Browser
                      </option>
                      <option value="in-app" className="bg-slate-900">
                        Keep All Links Inside App WebView
                      </option>
                    </select>
                  </div>

                  <div>
                    <label htmlFor="custom-ua" className="block text-xs font-medium text-slate-200">
                      Custom User-Agent (optional)
                    </label>
                    <input
                      id="custom-ua"
                      type="text"
                      value={config.customUserAgent}
                      onChange={(e) => updateField('customUserAgent', e.target.value)}
                      placeholder="Default Android System WebView"
                      className="liquid-well mt-1.5 w-full rounded-xl px-3 py-1.5 text-xs text-white placeholder-slate-500 focus:border-emerald-400/70 focus:outline-none"
                    />
                  </div>
                </div>
              </>
            )}
          </div>
        )}
      </div>

      {/* Primary Build Action */}
      <div className="mt-6 space-y-2.5 border-t border-white/10 pt-4">
        {buildError && (
          <div className="rounded-xl border border-red-400/30 bg-red-500/15 px-3 py-2 text-xs text-red-200">
            {buildError}
          </div>
        )}

        {!githubConnected && (
          <p className="text-xs text-amber-300">
            Connect your GitHub workspace above before starting a cloud build.
          </p>
        )}

        <button
          type="button"
          disabled={!canBuild || building}
          onClick={onBuild}
          className="liquid-btn-primary inline-flex w-full items-center justify-center gap-2 rounded-xl px-5 py-3 text-sm font-semibold text-slate-950 disabled:cursor-not-allowed disabled:opacity-50 whitespace-nowrap shrink-0"
        >
          <Hammer className="h-4 w-4" />
          <span>{building ? 'Pushing Project to GitHub...' : 'Build APK'}</span>
        </button>
      </div>
    </aside>
  );
}

function ToggleRow({
  label,
  hint,
  checked,
  onChange,
}: {
  label: string;
  hint?: string;
  checked: boolean;
  onChange: (val: boolean) => void;
}) {
  return (
    <label className="flex cursor-pointer items-start justify-between gap-3 py-0.5 text-xs text-slate-300">
      <div>
        <span className="block text-slate-200">{label}</span>
        {hint && <span className="block text-[11px] text-slate-400">{hint}</span>}
      </div>
      <input
        type="checkbox"
        checked={checked}
        onChange={(e) => onChange(e.target.checked)}
        className="mt-0.5 h-4 w-4 shrink-0 rounded border-white/25 bg-black/40 accent-emerald-400"
      />
    </label>
  );
}
