import fs from 'fs';
import path from 'path';

export interface BuildRecord {
  id: string;
  appName: string;
  packageId: string;
  versionName: string;
  versionCode: number;
  inputType: 'HTML' | 'Web ZIP' | 'Android ZIP' | 'Kotlin' | 'Android Studio';
  owner: string;
  repo: string;
  commitSha: string;
  runId: number | null;
  runNumber: number | null;
  runUrl: string | null;
  status: 'queued' | 'in_progress' | 'completed';
  stage: 'queued' | 'setup' | 'compiling' | 'uploading' | 'completed' | 'failed';
  conclusion: string | null;
  failedStep: string | null;
  failureDetails?: string | null;
  saved?: boolean;
  localApkCached?: boolean;
  apkSizeBytes?: number | null;
  createdAt: string;
  updatedAt: string;
}

const DATA_DIR = path.resolve(process.cwd(), 'data');
const APKS_DIR = path.join(DATA_DIR, 'apks');
const STORE_PATH = path.join(DATA_DIR, 'builds.json');

function ensureStoreExists(): void {
  if (!fs.existsSync(DATA_DIR)) {
    fs.mkdirSync(DATA_DIR, { recursive: true });
  }
  if (!fs.existsSync(APKS_DIR)) {
    fs.mkdirSync(APKS_DIR, { recursive: true });
  }
  if (!fs.existsSync(STORE_PATH)) {
    fs.writeFileSync(STORE_PATH, JSON.stringify([], null, 2), 'utf8');
  }
}

function getSafeApkPath(buildId: string): string | null {
  if (!/^[a-zA-Z0-9_-]{3,40}$/.test(buildId)) {
    return null;
  }
  ensureStoreExists();
  const resolved = path.resolve(APKS_DIR, `${buildId}.apk`);
  if (!resolved.startsWith(APKS_DIR + path.sep)) {
    return null;
  }
  return resolved;
}

export function cacheApkLocally(buildId: string, apkBuffer: Buffer): boolean {
  const target = getSafeApkPath(buildId);
  if (!target) return false;
  fs.writeFileSync(target, apkBuffer);
  return true;
}

export function readCachedApk(buildId: string): Buffer | null {
  const target = getSafeApkPath(buildId);
  if (!target || !fs.existsSync(target)) return null;
  return fs.readFileSync(target);
}

export function removeCachedApk(buildId: string): void {
  const target = getSafeApkPath(buildId);
  if (target && fs.existsSync(target)) {
    try {
      fs.unlinkSync(target);
    } catch {
      // ignore unlink error
    }
  }
}

export function listBuilds(): BuildRecord[] {
  ensureStoreExists();
  try {
    const raw = fs.readFileSync(STORE_PATH, 'utf8');
    const parsed = JSON.parse(raw);
    if (!Array.isArray(parsed)) return [];
    return (parsed as BuildRecord[]).map((b) => {
      const cached = Boolean(readCachedApkPathExists(b.id));
      return { ...b, localApkCached: cached };
    });
  } catch {
    return [];
  }
}

function readCachedApkPathExists(buildId: string): boolean {
  const target = getSafeApkPath(buildId);
  return Boolean(target && fs.existsSync(target));
}

export function getBuildById(id: string): BuildRecord | null {
  return listBuilds().find((b) => b.id === id) || null;
}

export function saveBuild(record: BuildRecord): void {
  ensureStoreExists();
  const builds = listBuilds();
  const idx = builds.findIndex((b) => b.id === record.id);
  if (idx >= 0) {
    builds[idx] = record;
  } else {
    builds.unshift(record);
  }
  // Keep saved builds prioritized + up to 100 recent builds
  const trimmed = builds.slice(0, 100);
  fs.writeFileSync(STORE_PATH, JSON.stringify(trimmed, null, 2), 'utf8');
}

export function updateBuild(id: string, patch: Partial<BuildRecord>): BuildRecord | null {
  ensureStoreExists();
  const builds = listBuilds();
  const idx = builds.findIndex((b) => b.id === id);
  if (idx < 0) return null;
  const updated: BuildRecord = {
    ...builds[idx],
    ...patch,
    updatedAt: new Date().toISOString(),
  };
  builds[idx] = updated;
  fs.writeFileSync(STORE_PATH, JSON.stringify(builds, null, 2), 'utf8');
  return updated;
}

export function deleteBuild(id: string): boolean {
  ensureStoreExists();
  const builds = listBuilds();
  const filtered = builds.filter((b) => b.id !== id);
  if (filtered.length === builds.length) return false;
  removeCachedApk(id);
  fs.writeFileSync(STORE_PATH, JSON.stringify(filtered, null, 2), 'utf8');
  return true;
}

export function clearBuildsByScope(scope: 'unsaved' | 'failed'): { removedCount: number; remaining: BuildRecord[] } {
  ensureStoreExists();
  const builds = listBuilds();
  const remaining: BuildRecord[] = [];
  let removedCount = 0;

  for (const b of builds) {
    const shouldRemove =
      scope === 'unsaved'
        ? !b.saved
        : b.stage === 'failed' && !b.saved;

    if (shouldRemove) {
      removedCount++;
      removeCachedApk(b.id);
    } else {
      remaining.push(b);
    }
  }

  fs.writeFileSync(STORE_PATH, JSON.stringify(remaining, null, 2), 'utf8');
  return { removedCount, remaining };
}
