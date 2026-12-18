import {
  AlertCircle,
  CheckCircle2,
  Code2,
  FileArchive,
  FileCode2,
  FileUp,
  Monitor,
  Play,
  Smartphone,
  Trash2,
  Upload,
} from 'lucide-react';
import { useEffect, useRef, useState, type DragEvent } from 'react';
import { FILE_STUDIO_HTML, STARTER_HTML } from '../constants/templates';
import type { InputMode, ZipInspectionResult } from '../types';

interface SourceInputPanelProps {
  mode: InputMode;
  onModeChange: (mode: InputMode) => void;
  htmlCode: string;
  onHtmlCodeChange: (val: string) => void;
  htmlFileContent: string;
  htmlFileName: string | null;
  webFiles: File[];
  onWebFilesAdded: (files: File[]) => void;
  onRemoveWebFile: (index: number) => void;
  onClearWebFiles: () => void;
  webZipFile: File | null;
  webZipInspection: ZipInspectionResult | null;
  onWebZipSelected: (file: File | null) => void;
  androidZipFile: File | null;
  androidZipInspection: ZipInspectionResult | null;
  onAndroidZipSelected: (file: File | null) => void;
  kotlinCode: string;
  onKotlinCodeChange: (val: string) => void;
  inspectingZip: boolean;
  appName: string;
  launchBackgroundColor: string;
  enableSplashScreen: boolean;
  iconFile: File | null;
}

type PrimaryTab = 'html-code' | 'html-file' | 'web-zip' | 'native';

function formatBytes(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
}

export function SourceInputPanel({
  mode,
  onModeChange,
  htmlCode,
  onHtmlCodeChange,
  htmlFileContent,
  htmlFileName,
  webFiles,
  onWebFilesAdded,
  onRemoveWebFile,
  onClearWebFiles,
  webZipFile,
  webZipInspection,
  onWebZipSelected,
  androidZipFile,
  androidZipInspection,
  onAndroidZipSelected,
  kotlinCode,
  onKotlinCodeChange,
  inspectingZip,
  appName,
  launchBackgroundColor,
  enableSplashScreen,
  iconFile,
}: SourceInputPanelProps) {
  const [previewLayout, setPreviewLayout] = useState<'split' | 'code' | 'preview'>('split');
  const [phoneViewport, setPhoneViewport] = useState(true);
  const [draggingOver, setDraggingOver] = useState(false);
  const [showingSplashTest, setShowingSplashTest] = useState(false);
  const [iconPreviewUrl, setIconPreviewUrl] = useState<string | null>(null);

  const htmlInputRef = useRef<HTMLInputElement>(null);
  const webZipInputRef = useRef<HTMLInputElement>(null);
  const androidZipInputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    if (!iconFile) {
      setIconPreviewUrl(null);
      return;
    }
    const url = URL.createObjectURL(iconFile);
    setIconPreviewUrl(url);
    return () => URL.revokeObjectURL(url);
  }, [iconFile]);

  const activePrimaryTab: PrimaryTab =
    mode === 'android-zip' || mode === 'kotlin-code' ? 'native' : mode;

  function selectPrimaryTab(tab: PrimaryTab) {
    if (tab === 'native') {
      if (mode !== 'android-zip' && mode !== 'kotlin-code') {
        onModeChange('android-zip');
      }
    } else {
      onModeChange(tab);
    }
  }

  function triggerSplashPreview() {
    setShowingSplashTest(true);
    setTimeout(() => {
      setShowingSplashTest(false);
    }, 1500);
  }

  function handleDrop(e: DragEvent<HTMLDivElement>, target: 'files' | 'web-zip' | 'android-zip') {
    e.preventDefault();
    setDraggingOver(false);
    const dropped = Array.from(e.dataTransfer.files || []);
    if (dropped.length === 0) return;

    if (target === 'files') {
      onWebFilesAdded(dropped);
    } else if (target === 'web-zip') {
      onWebZipSelected(dropped[0]);
    } else {
      onAndroidZipSelected(dropped[0]);
    }
  }

  const tabs: Array<{ id: PrimaryTab; label: string }> = [
    { id: 'html-code', label: 'Paste HTML / Web Code' },
    { id: 'html-file', label: 'Upload Web Files / .html' },
    { id: 'web-zip', label: 'Upload Web Bundle .zip' },
    { id: 'native', label: 'Android Project .zip / Kotlin' },
  ];

  const isLightLaunch = (() => {
    const clean = (launchBackgroundColor || '#0B1120').replace('#', '');
    if (clean.length !== 6) return false;
    const r = parseInt(clean.slice(0, 2), 16) || 0;
    const g = parseInt(clean.slice(2, 4), 16) || 0;
    const b = parseInt(clean.slice(4, 6), 16) || 0;
    return (0.299 * r + 0.587 * g + 0.114 * b) / 255 > 0.62;
  })();

  return (
    <div className="liquid-glass flex h-full flex-col overflow-hidden rounded-2xl">
      {/* Mode Tabs Header */}
      <div className="flex flex-wrap items-center justify-between gap-3 border-b border-white/10 px-5 py-3.5">
        <div className="liquid-segment flex flex-wrap items-center gap-1 rounded-xl p-1">
          {tabs.map((tab) => {
            const active = activePrimaryTab === tab.id;
            return (
              <button
                key={tab.id}
                type="button"
                onClick={() => selectPrimaryTab(tab.id)}
                className={`rounded-lg px-3 py-1.5 text-xs font-medium transition-all whitespace-nowrap shrink-0 ${
                  active
                    ? 'liquid-segment-active text-white'
                    : 'text-slate-400 hover:text-slate-100'
                }`}
              >
                {tab.label}
              </button>
            );
          })}
        </div>

        {(mode === 'html-code' || (mode === 'html-file' && htmlFileContent)) && (
          <div className="flex flex-wrap items-center gap-2">
            {mode === 'html-code' && (
              <div className="liquid-segment flex items-center gap-1 rounded-xl p-1">
                {(['split', 'code', 'preview'] as const).map((layout) => (
                  <button
                    key={layout}
                    type="button"
                    onClick={() => setPreviewLayout(layout)}
                    className={`rounded-lg px-2.5 py-1 text-xs font-medium capitalize transition-all whitespace-nowrap shrink-0 ${
                      previewLayout === layout
                        ? 'liquid-segment-active text-white'
                        : 'text-slate-400 hover:text-slate-100'
                    }`}
                  >
                    {layout}
                  </button>
                ))}
              </div>
            )}
            {enableSplashScreen && (
              <button
                type="button"
                onClick={triggerSplashPreview}
                className="liquid-btn-secondary inline-flex items-center gap-1.5 rounded-xl px-3 py-1.5 text-xs font-medium text-emerald-300 whitespace-nowrap shrink-0"
                title="Preview app launch splash screen animation"
              >
                <Play className="h-3 w-3" />
                <span>Test Splash</span>
              </button>
            )}
            <button
              type="button"
              onClick={() => setPhoneViewport((v) => !v)}
              className="liquid-btn-secondary inline-flex items-center gap-1.5 rounded-xl px-3 py-1.5 text-xs font-medium text-slate-200 whitespace-nowrap shrink-0"
              title="Toggle mobile vs full-width preview"
            >
              {phoneViewport ? (
                <>
                  <Smartphone className="h-3.5 w-3.5 text-emerald-400" />
                  <span>Phone Frame</span>
                </>
              ) : (
                <>
                  <Monitor className="h-3.5 w-3.5 text-slate-300" />
                  <span>Full Width</span>
                </>
              )}
            </button>
          </div>
        )}
      </div>

      {/* Mode 1: Paste HTML / Web Code */}
      {mode === 'html-code' && (
        <div
          className={`grid flex-1 min-h-[560px] ${
            previewLayout === 'split' ? 'grid-cols-1 xl:grid-cols-2' : 'grid-cols-1'
          }`}
        >
          {previewLayout !== 'preview' && (
            <div className="flex flex-col border-b border-white/10 xl:border-b-0 xl:border-r">
              <div className="flex flex-wrap items-center justify-between gap-2 border-b border-white/10 bg-black/25 px-4 py-2 text-xs text-slate-400">
                <span className="inline-flex items-center gap-1.5 font-mono text-slate-300">
                  <Code2 className="h-3.5 w-3.5 text-emerald-400" />
                  <span>assets/index.html</span>
                </span>
                <div className="flex items-center gap-2">
                  <button
                    type="button"
                    onClick={() => onHtmlCodeChange(STARTER_HTML)}
                    className="rounded-md border border-white/10 bg-white/5 px-2 py-0.5 text-[11px] text-slate-300 transition-colors hover:bg-white/10 hover:text-white"
                  >
                    Timer Preset
                  </button>
                  <button
                    type="button"
                    onClick={() => onHtmlCodeChange(FILE_STUDIO_HTML)}
                    className="rounded-md border border-emerald-400/25 bg-emerald-500/10 px-2 py-0.5 text-[11px] text-emerald-300 transition-colors hover:bg-emerald-500/20"
                  >
                    File Upload Preset
                  </button>
                  <span className="tabular-nums">{htmlCode.length.toLocaleString()} chars</span>
                </div>
              </div>
              <textarea
                value={htmlCode}
                onChange={(e) => onHtmlCodeChange(e.target.value)}
                spellCheck={false}
                aria-label="HTML source code editor"
                className="min-h-[500px] flex-1 resize-none bg-black/35 p-4 font-mono text-xs leading-relaxed text-slate-100 placeholder-slate-600 focus:outline-none"
                placeholder="Paste complete HTML/CSS/JS document..."
              />
            </div>
          )}

          {previewLayout !== 'code' && (
            <div className="flex flex-col bg-black/20">
              <div className="flex items-center justify-between border-b border-white/10 bg-black/25 px-4 py-2 text-xs text-slate-400">
                <span>Live Interactive Preview</span>
                <span>Android WebView Simulation</span>
              </div>
              <div className="flex flex-1 items-center justify-center p-5">
                <div
                  className={`relative overflow-hidden transition-all ${
                    phoneViewport
                      ? 'h-[510px] w-[312px] rounded-[34px] border-[6px] border-white/20 shadow-[0_24px_60px_rgba(0,0,0,0.65)]'
                      : 'h-[510px] w-full rounded-xl border border-white/15'
                  }`}
                >
                  <iframe
                    title="Live HTML Preview"
                    srcDoc={htmlCode}
                    sandbox="allow-scripts allow-forms allow-modals"
                    className="h-full w-full bg-white"
                  />

                  {showingSplashTest && (
                    <div
                      className="absolute inset-0 z-10 flex flex-col items-center justify-center p-6 transition-opacity duration-300"
                      style={{
                        backgroundColor: launchBackgroundColor || '#0B1120',
                        color: isLightLaunch ? '#0F172A' : '#F8FAFC',
                      }}
                    >
                      <div className="flex h-20 w-20 items-center justify-center overflow-hidden rounded-3xl border border-white/15 bg-white/10 shadow-xl">
                        {iconPreviewUrl ? (
                          <img src={iconPreviewUrl} alt="Splash icon" className="h-full w-full object-cover" />
                        ) : (
                          <span className="text-sm font-bold text-emerald-400">APK</span>
                        )}
                      </div>
                      <p className="mt-4 text-base font-bold tracking-tight">
                        {appName || 'Cloud App'}
                      </p>
                      <p
                        className="mt-1 text-xs"
                        style={{ color: isLightLaunch ? '#475569' : '#94A3B8' }}
                      >
                        Loading experience...
                      </p>
                    </div>
                  )}
                </div>
              </div>
            </div>
          )}
        </div>
      )}

      {/* Mode 2: Upload Web Files / .html (Multi-File & Any Asset Type Support) */}
      {mode === 'html-file' && (
        <div className="flex-1 space-y-5 p-6">
          <div
            onDragOver={(e) => {
              e.preventDefault();
              setDraggingOver(true);
            }}
            onDragLeave={() => setDraggingOver(false)}
            onDrop={(e) => handleDrop(e, 'files')}
            onClick={() => htmlInputRef.current?.click()}
            className={`liquid-well flex cursor-pointer flex-col items-center justify-center rounded-2xl border border-dashed px-6 py-10 text-center transition-all ${
              draggingOver
                ? 'border-emerald-400 bg-emerald-500/10'
                : 'border-white/20 hover:border-white/35'
            }`}
          >
            <input
              ref={htmlInputRef}
              type="file"
              multiple
              accept="*/*"
              className="hidden"
              onChange={(e) => {
                const picked = Array.from(e.target.files || []);
                if (picked.length > 0) onWebFilesAdded(picked);
                e.target.value = '';
              }}
            />
            <Upload className="h-8 w-8 text-emerald-400" />
            <p className="mt-3 text-sm font-medium text-white">
              {webFiles.length > 0
                ? `${webFiles.length} web file(s) staged · Drop or click to add more`
                : 'Drop .html, CSS, JS, images, audio, video, PDF, or any assets'}
            </p>
            <p className="mt-1 max-w-lg text-xs text-slate-400">
              Upload a single .html file or select multiple files together (HTML + CSS + JS + images/audio/fonts/documents). All file types are bundled cleanly into Android assets.
            </p>
          </div>

          {webFiles.length > 0 && (
            <div className="liquid-well rounded-2xl p-4">
              <div className="flex items-center justify-between gap-2 border-b border-white/10 pb-2.5">
                <div className="flex items-center gap-2 text-xs font-medium text-white">
                  <FileUp className="h-4 w-4 text-emerald-400" />
                  <span>
                    Staged Web Assets ({webFiles.length})
                    {htmlFileName ? ` · Entry: ${htmlFileName}` : ''}
                  </span>
                </div>
                <button
                  type="button"
                  onClick={onClearWebFiles}
                  className="text-xs font-medium text-slate-400 transition-colors hover:text-red-300"
                >
                  Clear Files
                </button>
              </div>
              <div className="mt-2.5 grid max-h-40 gap-1.5 overflow-y-auto pr-1">
                {webFiles.map((f, idx) => (
                  <div
                    key={`${f.name}-${idx}`}
                    className="flex items-center justify-between gap-3 rounded-lg bg-white/[0.04] px-3 py-1.5 text-xs"
                  >
                    <span className="truncate font-mono text-slate-200">{f.name}</span>
                    <div className="flex items-center gap-3 shrink-0">
                      <span className="tabular-nums text-slate-400">{formatBytes(f.size)}</span>
                      <button
                        type="button"
                        onClick={() => onRemoveWebFile(idx)}
                        className="text-slate-400 transition-colors hover:text-red-400"
                        aria-label={`Remove ${f.name}`}
                      >
                        <Trash2 className="h-3.5 w-3.5" />
                      </button>
                    </div>
                  </div>
                ))}
              </div>
            </div>
          )}

          {htmlFileContent && (
            <div className="space-y-3">
              <div className="flex items-center justify-between text-xs text-slate-400">
                <span>Instant Entry Preview · {htmlFileName}</span>
                <span className="tabular-nums">{htmlFileContent.length.toLocaleString()} bytes</span>
              </div>
              <div className="liquid-well flex justify-center rounded-2xl p-5">
                <iframe
                  title="Uploaded HTML Preview"
                  srcDoc={htmlFileContent}
                  sandbox="allow-scripts allow-forms allow-modals"
                  className={`bg-white ${
                    phoneViewport
                      ? 'h-[420px] w-[300px] rounded-[32px] border-[6px] border-white/20 shadow-2xl'
                      : 'h-[420px] w-full rounded-xl border border-white/15'
                  }`}
                />
              </div>
            </div>
          )}
        </div>
      )}

      {/* Mode 3: Upload Web Bundle .zip */}
      {mode === 'web-zip' && (
        <div className="flex-1 space-y-5 p-6">
          <div
            onDragOver={(e) => {
              e.preventDefault();
              setDraggingOver(true);
            }}
            onDragLeave={() => setDraggingOver(false)}
            onDrop={(e) => handleDrop(e, 'web-zip')}
            onClick={() => webZipInputRef.current?.click()}
            className={`liquid-well flex cursor-pointer flex-col items-center justify-center rounded-2xl border border-dashed px-6 py-12 text-center transition-all ${
              draggingOver
                ? 'border-emerald-400 bg-emerald-500/10'
                : 'border-white/20 hover:border-white/35'
            }`}
          >
            <input
              ref={webZipInputRef}
              type="file"
              accept=".zip,application/zip"
              className="hidden"
              onChange={(e) => onWebZipSelected(e.target.files?.[0] || null)}
            />
            <FileArchive className="h-8 w-8 text-emerald-400" />
            <p className="mt-3 text-sm font-medium text-white">
              {webZipFile ? webZipFile.name : 'Drop a Web Bundle .zip here, or click to select'}
            </p>
            <p className="mt-1 max-w-md text-xs text-slate-400">
              Supports Vite / React / Next static dist/, CRA build/, and multi-folder HTML5 bundles. Automatically resolves root paths (/assets/, /js/, ES modules, WASM, audio, video, PDFs) with zero white screen.
            </p>
          </div>

          {inspectingZip && (
            <p className="text-xs text-slate-300">Inspecting ZIP archive contents...</p>
          )}

          {webZipInspection && !inspectingZip && (
            <div
              className={`rounded-2xl border p-4 text-xs backdrop-blur-md ${
                webZipInspection.valid
                  ? 'border-emerald-400/30 bg-emerald-500/10 text-slate-100'
                  : 'border-red-400/30 bg-red-500/15 text-red-200'
              }`}
            >
              <div className="flex items-center gap-2 font-medium">
                {webZipInspection.valid ? (
                  <CheckCircle2 className="h-4 w-4 text-emerald-400" />
                ) : (
                  <AlertCircle className="h-4 w-4 text-red-400" />
                )}
                <span>{webZipInspection.valid ? webZipInspection.summary : webZipInspection.error}</span>
              </div>

              {webZipInspection.valid && webZipInspection.filesPreview && (
                <div className="mt-3 max-h-48 overflow-y-auto border-t border-white/10 pt-3 font-mono text-[11px] text-slate-300">
                  {webZipInspection.filesPreview.map((p) => (
                    <div key={p} className="py-0.5">
                      app/src/main/assets/{p}
                    </div>
                  ))}
                  {(webZipInspection.fileCount || 0) > webZipInspection.filesPreview.length && (
                    <div className="pt-1 text-slate-400">
                      + {(webZipInspection.fileCount || 0) - webZipInspection.filesPreview.length} more files
                    </div>
                  )}
                </div>
              )}
            </div>
          )}
        </div>
      )}

      {/* Mode 4: Android Project .zip OR Paste MainActivity.kt */}
      {(mode === 'android-zip' || mode === 'kotlin-code') && (
        <div className="flex-1 space-y-5 p-6">
          <div className="flex flex-wrap items-center justify-between gap-4 border-b border-white/10 pb-4">
            <div>
              <h3 className="text-sm font-medium text-white">Native Android Source</h3>
              <p className="text-xs text-slate-400">
                Compile a complete Gradle project archive or a Jetpack Compose MainActivity.kt file.
              </p>
            </div>
            <div className="liquid-segment flex items-center gap-1 rounded-xl p-1">
              <button
                type="button"
                onClick={() => onModeChange('android-zip')}
                className={`rounded-lg px-3 py-1.5 text-xs font-medium transition-all whitespace-nowrap shrink-0 ${
                  mode === 'android-zip'
                    ? 'liquid-segment-active text-white'
                    : 'text-slate-400 hover:text-slate-100'
                }`}
              >
                Android Gradle .zip
              </button>
              <button
                type="button"
                onClick={() => onModeChange('kotlin-code')}
                className={`rounded-lg px-3 py-1.5 text-xs font-medium transition-all whitespace-nowrap shrink-0 ${
                  mode === 'kotlin-code'
                    ? 'liquid-segment-active text-white'
                    : 'text-slate-400 hover:text-slate-100'
                }`}
              >
                Paste MainActivity.kt
              </button>
            </div>
          </div>

          {mode === 'android-zip' ? (
            <div className="space-y-4">
              <div
                onDragOver={(e) => {
                  e.preventDefault();
                  setDraggingOver(true);
                }}
                onDragLeave={() => setDraggingOver(false)}
                onDrop={(e) => handleDrop(e, 'android-zip')}
                onClick={() => androidZipInputRef.current?.click()}
                className={`liquid-well flex cursor-pointer flex-col items-center justify-center rounded-2xl border border-dashed px-6 py-12 text-center transition-all ${
                  draggingOver
                    ? 'border-emerald-400 bg-emerald-500/10'
                    : 'border-white/20 hover:border-white/35'
                }`}
              >
                <input
                  ref={androidZipInputRef}
                  type="file"
                  accept=".zip,application/zip"
                  className="hidden"
                  onChange={(e) => onAndroidZipSelected(e.target.files?.[0] || null)}
                />
                <FileCode2 className="h-8 w-8 text-emerald-400" />
                <p className="mt-3 text-sm font-medium text-white">
                  {androidZipFile
                    ? androidZipFile.name
                    : 'Drop an Android Studio / Gradle Project .zip here'}
                </p>
                <p className="mt-1 max-w-md text-xs text-slate-400">
                  Automatically detects settings.gradle(.kts), build.gradle(.kts), and app/src/..., provisions missing debug keystores, and injects the GitHub Actions APK workflow.
                </p>
              </div>

              {inspectingZip && (
                <p className="text-xs text-slate-300">Validating Gradle project structure...</p>
              )}

              {androidZipInspection && !inspectingZip && (
                <div
                  className={`rounded-2xl border p-4 text-xs backdrop-blur-md ${
                    androidZipInspection.valid
                      ? 'border-emerald-400/30 bg-emerald-500/10 text-slate-100'
                      : 'border-red-400/30 bg-red-500/15 text-red-200'
                  }`}
                >
                  <div className="flex items-center gap-2 font-medium">
                    {androidZipInspection.valid ? (
                      <CheckCircle2 className="h-4 w-4 text-emerald-400" />
                    ) : (
                      <AlertCircle className="h-4 w-4 text-red-400" />
                    )}
                    <span>
                      {androidZipInspection.valid
                        ? androidZipInspection.summary
                        : androidZipInspection.error}
                    </span>
                  </div>
                  {androidZipInspection.valid && androidZipInspection.filesPreview && (
                    <div className="mt-3 max-h-44 overflow-y-auto border-t border-white/10 pt-3 font-mono text-[11px] text-slate-300">
                      {androidZipInspection.filesPreview.map((p) => (
                        <div key={p} className="py-0.5">
                          {p}
                        </div>
                      ))}
                    </div>
                  )}
                </div>
              )}
            </div>
          ) : (
            <div className="liquid-well overflow-hidden rounded-2xl">
              <div className="flex items-center justify-between border-b border-white/10 bg-black/25 px-4 py-2 text-xs text-slate-400">
                <span className="font-mono text-slate-300">MainActivity.kt · Jetpack Compose + Material 3</span>
                <span className="tabular-nums">{kotlinCode.length.toLocaleString()} chars</span>
              </div>
              <textarea
                value={kotlinCode}
                onChange={(e) => onKotlinCodeChange(e.target.value)}
                spellCheck={false}
                aria-label="Kotlin MainActivity.kt code editor"
                className="min-h-[420px] w-full resize-y bg-transparent p-4 font-mono text-xs leading-relaxed text-slate-100 focus:outline-none"
              />
            </div>
          )}
        </div>
      )}
    </div>
  );
}
