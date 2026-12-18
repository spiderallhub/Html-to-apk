import { useCallback, useEffect, useMemo, useState } from 'react';
import { AppConfigPanel } from './components/AppConfigPanel';
import { BuildHistoryTable } from './components/BuildHistoryTable';
import { GitHubSetupPanel } from './components/GitHubSetupPanel';
import { LiveBuildPipeline } from './components/LiveBuildPipeline';
import { SourceInputPanel } from './components/SourceInputPanel';
import { AndroidStudioWorkspace } from './components/studio/AndroidStudioWorkspace';
import { TokenGuideModal } from './components/TokenGuideModal';
import { STARTER_HTML, STARTER_KOTLIN } from './constants/templates';
import type {
  AppConfig,
  BuildPollResult,
  BuildRecord,
  GitHubConnectionState,
  InputMode,
  ZipInspectionResult,
} from './types';
import { readApiJson } from './utils/http';

const LOCAL_HISTORY_KEY = 'cloud_apk_builder_history_v1';

const JAVA_KEYWORDS = new Set([
  'abstract', 'assert', 'boolean', 'break', 'byte', 'case', 'catch', 'char', 'class',
  'const', 'continue', 'default', 'do', 'double', 'else', 'enum', 'extends', 'final',
  'finally', 'float', 'for', 'goto', 'if', 'implements', 'import', 'instanceof', 'int',
  'interface', 'long', 'native', 'new', 'package', 'private', 'protected', 'public',
  'return', 'short', 'static', 'strictfp', 'super', 'switch', 'synchronized', 'this',
  'throw', 'throws', 'transient', 'try', 'void', 'volatile', 'while', 'true', 'false', 'null',
]);

function validatePackageIdClient(pkg: string): string | null {
  const trimmed = pkg.trim();
  if (!/^[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)+$/.test(trimmed)) {
    return 'Use lowercase reverse-domain segments (e.g., com.example.myapp).';
  }
  for (const seg of trimmed.split('.')) {
    if (JAVA_KEYWORDS.has(seg)) {
      return `Segment "${seg}" is a reserved Java keyword.`;
    }
  }
  return null;
}

function derivePackageIdFromAppName(appName: string): string {
  let slug = appName
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '')
    .slice(0, 24);
  if (!slug || /^[0-9]/.test(slug)) {
    slug = `app${slug}`;
  }
  if (JAVA_KEYWORDS.has(slug)) {
    slug = `${slug}app`;
  }
  return `com.cloudapk.${slug}`;
}

export default function App() {
  const [connection, setConnection] = useState<GitHubConnectionState>({ connected: false });
  const [loadingConnection, setLoadingConnection] = useState(true);
  const [tokenGuideOpen, setTokenGuideOpen] = useState(false);
  const [activeWorkspace, setActiveWorkspace] = useState<'converter' | 'studio'>('converter');

  const [mode, setMode] = useState<InputMode>('html-code');
  const [htmlCode, setHtmlCode] = useState(STARTER_HTML);
  const [htmlFileName, setHtmlFileName] = useState<string | null>(null);
  const [htmlFileContent, setHtmlFileContent] = useState('');
  const [webFiles, setWebFiles] = useState<File[]>([]);
  const [webZipFile, setWebZipFile] = useState<File | null>(null);
  const [webZipInspection, setWebZipInspection] = useState<ZipInspectionResult | null>(null);
  const [androidZipFile, setAndroidZipFile] = useState<File | null>(null);
  const [androidZipInspection, setAndroidZipInspection] = useState<ZipInspectionResult | null>(null);
  const [inspectingZip, setInspectingZip] = useState(false);
  const [kotlinCode, setKotlinCode] = useState(STARTER_KOTLIN);

  const [config, setConfig] = useState<AppConfig>({
    appName: 'Focus Sprint',
    packageId: 'com.cloudapk.focussprint',
    versionName: '1.0.0',
    versionCode: 1,
    internetPermission: true,
    fullscreen: false,
    enableJavaScript: true,
    enableDomStorage: true,
    enableZoom: false,
    enableBackNavigation: true,
    enableSplashScreen: true,
    launchBackgroundColor: '#0B1120',
    statusBarStyle: 'auto',
    orientation: 'sensor',
    keepScreenOn: false,
    pullToRefresh: false,
    externalLinksMode: 'external',
    enableFileAccess: true,
    cameraPermission: false,
    microphonePermission: false,
    locationPermission: false,
    customUserAgent: '',
  });
  const [packageManuallyEdited, setPackageManuallyEdited] = useState(false);
  const [iconFile, setIconFile] = useState<File | null>(null);

  const [building, setBuilding] = useState(false);
  const [buildError, setBuildError] = useState<string | null>(null);

  const [builds, setBuilds] = useState<BuildRecord[]>(() => {
    try {
      const cached = localStorage.getItem(LOCAL_HISTORY_KEY);
      return cached ? (JSON.parse(cached) as BuildRecord[]) : [];
    } catch {
      return [];
    }
  });
  const [activeBuildId, setActiveBuildId] = useState<string | null>(null);
  const [pollData, setPollData] = useState<BuildPollResult | null>(null);
  const [pollError, setPollError] = useState<string | null>(null);
  const [downloadingId, setDownloadingId] = useState<string | null>(null);
  const [savingId, setSavingId] = useState<string | null>(null);
  const [clearingScope, setClearingScope] = useState<'unsaved' | 'failed' | null>(null);

  const authHeaders = useMemo((): Record<string, string> => {
    if (connection.sessionToken) {
      return { Authorization: `Bearer ${connection.sessionToken}` };
    }
    return {};
  }, [connection.sessionToken]);

  // Initial check for server env GitHub config + backend build history
  useEffect(() => {
    async function bootstrap() {
      try {
        const [ghRes, buildsRes] = await Promise.all([
          fetch('/api/github/status', { credentials: 'include' }),
          fetch('/api/builds', { credentials: 'include' }),
        ]);
        if (ghRes.ok) {
          const ghData = await readApiJson<GitHubConnectionState>(ghRes);
          if (ghData.connected) {
            setConnection({
              connected: true,
              source: ghData.source,
              user: ghData.user,
              repo: ghData.repo,
              owner: ghData.owner,
              scopesWarning: ghData.scopesWarning,
            });
          }
        }
        if (buildsRes.ok) {
          const buildsData = await readApiJson<{ builds?: BuildRecord[] }>(buildsRes);
          if (Array.isArray(buildsData.builds) && buildsData.builds.length > 0) {
            setBuilds(buildsData.builds);
            setActiveBuildId((prev) => prev || buildsData.builds![0].id);
          }
        }
      } catch {
        // Keep initial state cleanly
      } finally {
        setLoadingConnection(false);
      }
    }
    bootstrap();
  }, []);

  // Sync build metadata into localStorage (zero tokens stored)
  useEffect(() => {
    try {
      localStorage.setItem(LOCAL_HISTORY_KEY, JSON.stringify(builds.slice(0, 50)));
    } catch {
      // Ignore storage quota errors
    }
  }, [builds]);

  const activeBuild = useMemo(
    () => builds.find((b) => b.id === activeBuildId) || null,
    [builds, activeBuildId]
  );

  // Real-time 4-second polling while build is active
  useEffect(() => {
    if (!activeBuild) return;
    if (activeBuild.stage === 'completed' || activeBuild.stage === 'failed') {
      return;
    }
    if (!connection.connected) return;

    let cancelled = false;

    async function fetchPoll() {
      if (!activeBuild) return;
      try {
        const res = await fetch(`/api/builds/${activeBuild.id}/status`, {
          credentials: 'include',
          headers: authHeaders,
        });
        const data = await readApiJson<{ build?: BuildRecord; poll?: BuildPollResult; error?: string }>(res);
        if (!res.ok) {
          if (!cancelled) setPollError(data.error || 'Polling error.');
          return;
        }
        if (cancelled || !data.build || !data.poll) return;

        setPollError(null);
        setPollData(data.poll);
        setBuilds((prev) =>
          prev.map((b) => (b.id === activeBuild.id ? data.build! : b))
        );
      } catch {
        if (!cancelled) setPollError('Temporary connection issue while polling GitHub Actions.');
      }
    }

    fetchPoll();
    const interval = setInterval(fetchPoll, 4000);
    return () => {
      cancelled = true;
      clearInterval(interval);
    };
  }, [activeBuild?.id, activeBuild?.stage, connection.connected, authHeaders]);

  const inspectZipFile = useCallback(async (file: File, targetMode: 'web-zip' | 'android-zip') => {
    setInspectingZip(true);
    try {
      const formData = new FormData();
      formData.append('mode', targetMode);
      formData.append('archive', file);

      const res = await fetch('/api/inspect-zip', {
        method: 'POST',
        body: formData,
      });
      const data = await readApiJson<ZipInspectionResult>(res);
      if (targetMode === 'web-zip') {
        setWebZipInspection(data);
      } else {
        setAndroidZipInspection(data);
      }
    } catch {
      const errRes: ZipInspectionResult = {
        valid: false,
        error: 'Unable to inspect the uploaded ZIP archive.',
      };
      if (targetMode === 'web-zip') setWebZipInspection(errRes);
      else setAndroidZipInspection(errRes);
    } finally {
      setInspectingZip(false);
    }
  }, []);

  function handleAppNameChange(nextName: string) {
    setConfig((prev) => ({
      ...prev,
      appName: nextName,
      packageId: packageManuallyEdited
        ? prev.packageId
        : derivePackageIdFromAppName(nextName),
    }));
  }

  function handlePackageIdChange(nextPkg: string) {
    setPackageManuallyEdited(true);
    setConfig((prev) => ({ ...prev, packageId: nextPkg }));
  }

  function handleGenerateUniquePackageId() {
    const suffix = Math.random().toString(36).slice(2, 6);
    const base = derivePackageIdFromAppName(config.appName || 'app');
    setPackageManuallyEdited(true);
    setConfig((prev) => ({ ...prev, packageId: `${base}.v${suffix}` }));
  }

  function handleWebZipSelected(file: File | null) {
    setWebZipFile(file);
    setWebZipInspection(null);
    if (file) {
      const base = file.name.replace(/\.zip$/i, '').trim();
      if (base) {
        setConfig((c) => ({
          ...c,
          appName: base,
          packageId: packageManuallyEdited ? c.packageId : derivePackageIdFromAppName(base),
        }));
      }
      inspectZipFile(file, 'web-zip');
    }
  }

  function syncEntryHtmlPreview(filesList: File[]) {
    const entry =
      filesList.find((f) => f.name.toLowerCase() === 'index.html') ||
      filesList.find((f) => /\.html?$/i.test(f.name));
    if (!entry) {
      setHtmlFileName(null);
      setHtmlFileContent('');
      return;
    }
    setHtmlFileName(entry.name);
    const reader = new FileReader();
    reader.onload = () => {
      setHtmlFileContent(typeof reader.result === 'string' ? reader.result : '');
    };
    reader.readAsText(entry);
    const base = entry.name.replace(/\.(html|htm)$/i, '').trim();
    if (base && base.toLowerCase() !== 'index') {
      setConfig((c) => ({
        ...c,
        appName: base,
        packageId: packageManuallyEdited ? c.packageId : derivePackageIdFromAppName(base),
      }));
    }
  }

  function handleWebFilesAdded(incoming: File[]) {
    setWebFiles((prev) => {
      const merged = [...prev];
      for (const file of incoming) {
        const idx = merged.findIndex((f) => f.name === file.name);
        if (idx >= 0) merged[idx] = file;
        else merged.push(file);
      }
      syncEntryHtmlPreview(merged);
      return merged;
    });
  }

  function handleRemoveWebFile(index: number) {
    setWebFiles((prev) => {
      const next = prev.filter((_, i) => i !== index);
      syncEntryHtmlPreview(next);
      return next;
    });
  }

  function handleClearWebFiles() {
    setWebFiles([]);
    setHtmlFileName(null);
    setHtmlFileContent('');
  }

  function handleAndroidZipSelected(file: File | null) {
    setAndroidZipFile(file);
    setAndroidZipInspection(null);
    if (file) {
      const base = file.name.replace(/\.zip$/i, '').trim();
      if (base) {
        setConfig((c) => ({ ...c, appName: base }));
      }
      inspectZipFile(file, 'android-zip');
    }
  }

  const packageError = mode === 'android-zip' ? null : validatePackageIdClient(config.packageId);

  const packageConflictWarning = useMemo(() => {
    if (mode === 'android-zip' || packageError) return null;
    const trimmedPkg = config.packageId.trim().toLowerCase();
    const trimmedName = config.appName.trim().toLowerCase();
    const conflicting = builds.find(
      (b) =>
        b.stage === 'completed' &&
        b.packageId.toLowerCase() === trimmedPkg &&
        b.appName.trim().toLowerCase() !== trimmedName
    );
    if (!conflicting) return null;
    return `Package ID "${config.packageId}" was already used for "${conflicting.appName}". Installing both on the same device will conflict unless you change the Package ID.`;
  }, [builds, config.packageId, config.appName, mode, packageError]);

  const sourceReady = useMemo(() => {
    switch (mode) {
      case 'html-code':
        return htmlCode.trim().length > 0;
      case 'html-file':
        return (
          htmlFileContent.trim().length > 0 ||
          webFiles.some((f) => /\.html?$/i.test(f.name))
        );
      case 'web-zip':
        return Boolean(webZipFile && webZipInspection?.valid);
      case 'android-zip':
        return Boolean(androidZipFile && androidZipInspection?.valid);
      case 'kotlin-code':
        return kotlinCode.trim().length > 0;
    }
  }, [
    mode,
    htmlCode,
    htmlFileContent,
    webFiles,
    webZipFile,
    webZipInspection,
    androidZipFile,
    androidZipInspection,
    kotlinCode,
  ]);

  const canBuild =
    connection.connected &&
    sourceReady &&
    !inspectingZip &&
    (mode === 'android-zip' || (config.appName.trim().length > 0 && !packageError));

  async function handleStartBuild() {
    if (!canBuild) return;
    setBuildError(null);
    setBuilding(true);
    setPollData(null);
    setPollError(null);

    try {
      const formData = new FormData();
      formData.append('mode', mode);
      formData.append('appName', config.appName.trim());
      formData.append('packageId', config.packageId.trim());
      formData.append('versionName', config.versionName.trim() || '1.0.0');
      formData.append('versionCode', String(config.versionCode || 1));
      formData.append('internetPermission', String(config.internetPermission));
      formData.append('fullscreen', String(config.fullscreen));
      formData.append('enableJavaScript', String(config.enableJavaScript));
      formData.append('enableDomStorage', String(config.enableDomStorage));
      formData.append('enableZoom', String(config.enableZoom));
      formData.append('enableBackNavigation', String(config.enableBackNavigation));
      formData.append('enableSplashScreen', String(config.enableSplashScreen));
      formData.append('launchBackgroundColor', config.launchBackgroundColor);
      formData.append('statusBarStyle', config.statusBarStyle);
      formData.append('orientation', config.orientation);
      formData.append('keepScreenOn', String(config.keepScreenOn));
      formData.append('pullToRefresh', String(config.pullToRefresh));
      formData.append('externalLinksMode', config.externalLinksMode);
      formData.append('enableFileAccess', String(config.enableFileAccess));
      formData.append('cameraPermission', String(config.cameraPermission));
      formData.append('microphonePermission', String(config.microphonePermission));
      formData.append('locationPermission', String(config.locationPermission));
      formData.append('customUserAgent', config.customUserAgent.trim());

      if (mode === 'html-code') {
        formData.append('htmlContent', htmlCode);
      } else if (mode === 'html-file') {
        if (webFiles.length > 0) {
          for (const wf of webFiles) {
            formData.append('webFiles', wf, wf.name);
          }
        } else {
          formData.append('htmlContent', htmlFileContent);
        }
      } else if (mode === 'web-zip' && webZipFile) {
        formData.append('archive', webZipFile);
      } else if (mode === 'android-zip' && androidZipFile) {
        formData.append('archive', androidZipFile);
      } else if (mode === 'kotlin-code') {
        formData.append('kotlinCode', kotlinCode);
      }

      if (iconFile && mode !== 'android-zip') {
        formData.append('icon', iconFile);
      }

      const res = await fetch('/api/builds', {
        method: 'POST',
        credentials: 'include',
        headers: {
          ...authHeaders,
          'X-Requested-With': 'CloudApkBuilder',
        },
        body: formData,
      });

      const data = await readApiJson<{ build?: BuildRecord; error?: string }>(res);
      if (!res.ok || !data.build) {
        throw new Error(data.error || 'Failed to push project to GitHub.');
      }

      const created: BuildRecord = data.build;
      setBuilds((prev) => [created, ...prev.filter((b) => b.id !== created.id)]);
      setActiveBuildId(created.id);

      document.getElementById('pipeline')?.scrollIntoView({ behavior: 'smooth', block: 'nearest' });
    } catch (err) {
      setBuildError(err instanceof Error ? err.message : 'Build trigger failed.');
    } finally {
      setBuilding(false);
    }
  }

  async function handleDownloadApk(build: BuildRecord) {
    setDownloadingId(build.id);
    setPollError(null);
    try {
      const res = await fetch(`/api/builds/${build.id}/download`, {
        credentials: 'include',
        headers: authHeaders,
      });
      if (!res.ok) {
        const errData = await readApiJson<{ error?: string }>(res).catch(() => ({ error: undefined }));
        throw new Error(errData.error || 'Failed to download APK artifact.');
      }

      const blob = await res.blob();
      const safeName =
        build.appName.replace(/[^a-zA-Z0-9._-]+/g, '-').replace(/^-+|-+$/g, '') || 'App';
      const filename = `${safeName}-v${build.versionName || '1.0.0'}.apk`;

      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = filename;
      document.body.appendChild(a);
      a.click();
      a.remove();
      URL.revokeObjectURL(url);
    } catch (err) {
      setPollError(err instanceof Error ? err.message : 'APK extraction failed.');
    } finally {
      setDownloadingId(null);
    }
  }

  async function handleToggleSave(build: BuildRecord) {
    setSavingId(build.id);
    setPollError(null);
    try {
      const res = await fetch(`/api/builds/${build.id}`, {
        method: 'PATCH',
        credentials: 'include',
        headers: {
          'Content-Type': 'application/json',
          'X-Requested-With': 'CloudApkBuilder',
          ...authHeaders,
        },
        body: JSON.stringify({ saved: !build.saved }),
      });
      const data = await readApiJson<{ build?: BuildRecord; error?: string }>(res);
      if (!res.ok || !data.build) {
        throw new Error(data.error || 'Failed to save app.');
      }
      setBuilds((prev) => prev.map((b) => (b.id === build.id ? data.build! : b)));
    } catch (err) {
      setPollError(err instanceof Error ? err.message : 'Unable to save app.');
    } finally {
      setSavingId(null);
    }
  }

  async function handleClearScope(scope: 'unsaved' | 'failed') {
    setClearingScope(scope);
    setPollError(null);
    try {
      const res = await fetch(`/api/builds?scope=${scope}`, {
        method: 'DELETE',
        credentials: 'include',
        headers: {
          'X-Requested-With': 'CloudApkBuilder',
          ...authHeaders,
        },
      });
      const data = await readApiJson<{ remaining?: BuildRecord[]; error?: string }>(res);
      if (!res.ok || !Array.isArray(data.remaining)) {
        throw new Error(data.error || 'Failed to clear builds.');
      }
      const nextBuilds = data.remaining;
      setBuilds(nextBuilds);
      if (activeBuildId && !nextBuilds.some((b) => b.id === activeBuildId)) {
        setActiveBuildId(nextBuilds[0]?.id || null);
        setPollData(null);
      }
    } catch (err) {
      setPollError(err instanceof Error ? err.message : 'Failed to clear builds.');
    } finally {
      setClearingScope(null);
    }
  }

  async function handleDeleteBuild(buildId: string) {
    setBuilds((prev) => prev.filter((b) => b.id !== buildId));
    if (activeBuildId === buildId) {
      setActiveBuildId(null);
      setPollData(null);
    }
    try {
      await fetch(`/api/builds/${buildId}`, {
        method: 'DELETE',
        credentials: 'include',
        headers: {
          'X-Requested-With': 'CloudApkBuilder',
          ...authHeaders,
        },
      });
    } catch {
      // ignore
    }
  }

  return (
    <div className="liquid-canvas min-h-screen text-slate-100">
      {/* 3-Zone Top Bar Contract */}
      <header className="liquid-glass-header sticky top-0 z-30">
        <div className="mx-auto flex max-w-[1440px] items-center justify-between gap-8 px-6 py-3.5">
          <a
            href="#workspace"
            className="font-display text-base font-bold tracking-tight text-white whitespace-nowrap shrink-0"
          >
            Cloud APK Builder
          </a>

          <nav className="flex items-center gap-2 sm:gap-5 text-sm font-medium text-slate-300/80">
            <a
              href="#workspace"
              className="hidden md:inline-block transition-colors hover:text-white whitespace-nowrap shrink-0"
            >
              GitHub Setup
            </a>
            <div className="liquid-segment flex items-center gap-1 rounded-xl p-1">
              <button
                type="button"
                onClick={() => setActiveWorkspace('converter')}
                className={`rounded-lg px-2.5 py-1 text-xs font-medium transition-all whitespace-nowrap shrink-0 ${
                  activeWorkspace === 'converter'
                    ? 'liquid-segment-active text-white'
                    : 'text-slate-400 hover:text-white'
                }`}
              >
                HTML / ZIP Builder
              </button>
              <button
                type="button"
                onClick={() => setActiveWorkspace('studio')}
                className={`rounded-lg px-2.5 py-1 text-xs font-medium transition-all whitespace-nowrap shrink-0 ${
                  activeWorkspace === 'studio'
                    ? 'liquid-segment-active text-emerald-300'
                    : 'text-slate-400 hover:text-white'
                }`}
              >
                Studio
              </button>
            </div>
            <a
              href="#pipeline"
              className="hidden lg:inline-block transition-colors hover:text-white whitespace-nowrap shrink-0"
            >
              Build Pipeline
            </a>
            <a
              href="#history"
              className="hidden md:inline-block transition-colors hover:text-white whitespace-nowrap shrink-0"
            >
              Saved Apps
            </a>
          </nav>

          <div className="shrink-0">
            <button
              type="button"
              onClick={() => setTokenGuideOpen(true)}
              className="liquid-btn-secondary rounded-xl px-3.5 py-2 text-xs font-medium text-slate-100 whitespace-nowrap shrink-0"
            >
              Token Guide
            </button>
          </div>
        </div>
      </header>

      <main className="mx-auto max-w-[1440px] space-y-6 px-6 py-7">
        {/* Step 1: Single Reusable GitHub Repo Setup */}
        <GitHubSetupPanel
          connection={connection}
          loadingInitial={loadingConnection}
          onConnected={(state) => setConnection(state)}
          onDisconnected={() => setConnection({ connected: false })}
          onOpenTokenGuide={() => setTokenGuideOpen(true)}
        />

        {activeWorkspace === 'studio' ? (
          <AndroidStudioWorkspace
            githubConnected={connection.connected}
            authHeaders={authHeaders}
            builds={builds}
            activeBuildId={activeBuildId}
            pollData={pollData}
            pollError={pollError}
            downloadingId={downloadingId}
            savingId={savingId}
            onBuildCreated={(created) => {
              setBuilds((prev) => [created, ...prev.filter((b) => b.id !== created.id)]);
              setActiveBuildId(created.id);
              setPollData(null);
              setPollError(null);
            }}
            onDownloadApk={handleDownloadApk}
            onToggleSave={handleToggleSave}
          />
        ) : (
          <>
            {/* Step 2: Source Input Workbench + App Config Panel */}
            <section id="builder" className="grid grid-cols-1 gap-6 lg:grid-cols-12 lg:items-stretch">
          <div className="lg:col-span-8">
            <SourceInputPanel
              mode={mode}
              onModeChange={(next) => {
                setMode(next);
                setBuildError(null);
              }}
              htmlCode={htmlCode}
              onHtmlCodeChange={setHtmlCode}
              htmlFileContent={htmlFileContent}
              htmlFileName={htmlFileName}
              webFiles={webFiles}
              onWebFilesAdded={handleWebFilesAdded}
              onRemoveWebFile={handleRemoveWebFile}
              onClearWebFiles={handleClearWebFiles}
              webZipFile={webZipFile}
              webZipInspection={webZipInspection}
              onWebZipSelected={handleWebZipSelected}
              androidZipFile={androidZipFile}
              androidZipInspection={androidZipInspection}
              onAndroidZipSelected={handleAndroidZipSelected}
              kotlinCode={kotlinCode}
              onKotlinCodeChange={setKotlinCode}
              inspectingZip={inspectingZip}
              appName={config.appName}
              launchBackgroundColor={config.launchBackgroundColor}
              enableSplashScreen={config.enableSplashScreen}
              iconFile={iconFile}
            />
          </div>

          <div className="lg:col-span-4 flex">
            <div className="w-full">
              <AppConfigPanel
                mode={mode}
                config={config}
                onAppNameChange={handleAppNameChange}
                onPackageIdChange={handlePackageIdChange}
                onGenerateUniquePackageId={handleGenerateUniquePackageId}
                onChange={setConfig}
                iconFile={iconFile}
                onIconChange={setIconFile}
                packageError={packageError}
                packageConflictWarning={packageConflictWarning}
                githubConnected={connection.connected}
                canBuild={canBuild}
                building={building}
                buildError={buildError}
                onBuild={handleStartBuild}
              />
            </div>
          </div>
        </section>

            {/* Step 3: Live Cloud Build Pipeline */}
            <LiveBuildPipeline
              activeBuild={activeBuild}
              pollData={pollData}
              pollError={pollError}
              downloadingId={downloadingId}
              savingId={savingId}
              onDownloadApk={handleDownloadApk}
              onToggleSave={handleToggleSave}
            />
          </>
        )}

        {/* Step 4: Persistent Saved Apps & Build History */}
        <BuildHistoryTable
          builds={builds}
          activeBuildId={activeBuildId}
          downloadingId={downloadingId}
          savingId={savingId}
          clearingScope={clearingScope}
          onSelectBuild={(b) => {
            setActiveBuildId(b.id);
            setPollData(null);
            setPollError(null);
          }}
          onDownloadApk={handleDownloadApk}
          onToggleSave={handleToggleSave}
          onDeleteBuild={handleDeleteBuild}
          onClearScope={handleClearScope}
        />
      </main>

      <TokenGuideModal open={tokenGuideOpen} onClose={() => setTokenGuideOpen(false)} />
    </div>
  );
}
