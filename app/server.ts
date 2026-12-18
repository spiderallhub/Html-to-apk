import crypto from 'crypto';
import dotenv from 'dotenv';
import express, { type Request, type Response } from 'express';
import fs from 'fs';
import multer from 'multer';
import path from 'path';
import {
  buildGeneratedAndroidProject,
  buildWebAssetsFromMultiFiles,
  extractAndroidProjectZip,
  extractWebBundleZip,
  validatePackageId,
  type AppBuildConfig,
  type ExternalLinksMode,
  type InputMode,
  type ProjectFile,
  type ScreenOrientationMode,
  type StatusBarStyle,
} from './server/androidTemplate.ts';
import {
  cacheApkLocally,
  clearBuildsByScope,
  deleteBuild,
  getBuildById,
  listBuilds,
  readCachedApk,
  saveBuild,
  updateBuild,
  type BuildRecord,
} from './server/buildStore.ts';
import {
  downloadAndExtractApk,
  pollBuildStatus,
  pushProjectAtomically,
  verifyGitHubConnection,
  type GitHubRepoInfo,
  type GitHubUser,
} from './server/githubService.ts';
import {
  createStudioFolder,
  createStudioProject,
  deleteStudioEntry,
  deleteStudioProject,
  exportStudioProjectAsZip,
  exportStudioProjectForBuild,
  getStudioProject,
  importStudioFiles,
  listStudioProjects,
  listStudioTree,
  readStudioFile,
  renameStudioEntry,
  updateStudioProjectMeta,
  writeStudioFile,
  type StudioLanguage,
} from './server/studioStore.ts';

dotenv.config();

interface GitHubSession {
  token: string;
  user: GitHubUser;
  repo: GitHubRepoInfo;
  owner: string;
  scopesWarning: string | null;
  createdAt: number;
}

const sessions = new Map<string, GitHubSession>();

const upload = multer({
  storage: multer.memoryStorage(),
  limits: {
    fileSize: 30 * 1024 * 1024, // 30 MB max upload (within Cloud Run HTTP/1.1 32 MB cap)
  },
});

const COOKIE_NAME = 'cab_session';

function parseCookies(cookieHeader: string | undefined): Record<string, string> {
  if (!cookieHeader) return {};
  const result: Record<string, string> = {};
  for (const part of cookieHeader.split(';')) {
    const idx = part.indexOf('=');
    if (idx <= 0) continue;
    const key = part.slice(0, idx).trim();
    const val = part.slice(idx + 1).trim();
    if (key) result[key] = decodeURIComponent(val);
  }
  return result;
}

function isSameOriginOrCustomHeader(req: Request): boolean {
  if (req.headers['x-requested-with'] === 'CloudApkBuilder') {
    return true;
  }
  const origin = req.headers.origin;
  const host = (req.headers['x-forwarded-host'] as string | undefined) || req.headers.host;
  if (origin && host) {
    try {
      return new URL(origin).host === host;
    } catch {
      return false;
    }
  }
  return false;
}

function setSessionCookie(res: Response, sessionToken: string, maxAgeSeconds: number): void {
  const cookie = `${COOKIE_NAME}=${encodeURIComponent(sessionToken)}; Path=/; Max-Age=${maxAgeSeconds}; HttpOnly; Secure; SameSite=None; Partitioned`;
  res.setHeader('Set-Cookie', cookie);
}

function getSessionFromRequest(req: Request, allowCookie = true): { session: GitHubSession; sid: string; viaCookie: boolean } | null {
  const auth = req.headers.authorization;
  if (auth && auth.startsWith('Bearer ')) {
    const sid = auth.slice(7).trim();
    const found = sessions.get(sid);
    if (found) return { session: found, sid, viaCookie: false };
  }
  if (allowCookie) {
    const cookies = parseCookies(req.headers.cookie);
    const cookieSid = cookies[COOKIE_NAME];
    if (cookieSid) {
      const found = sessions.get(cookieSid);
      if (found) return { session: found, sid: cookieSid, viaCookie: true };
    }
  }
  return null;
}

async function resolveGitHubCredentials(req: Request): Promise<{
  token: string;
  owner: string;
  repo: string;
  source: 'session' | 'env';
  user?: GitHubUser;
} | null> {
  const sessionMatch = getSessionFromRequest(req);
  if (sessionMatch) {
    if (
      sessionMatch.viaCookie &&
      ['POST', 'PUT', 'PATCH', 'DELETE'].includes(req.method) &&
      !isSameOriginOrCustomHeader(req)
    ) {
      return null;
    }
    const { session } = sessionMatch;
    return {
      token: session.token,
      owner: session.owner,
      repo: session.repo.name,
      source: 'session',
      user: session.user,
    };
  }

  const envToken = process.env.GITHUB_TOKEN?.trim();
  if (envToken) {
    const envRepo = process.env.GITHUB_REPO?.trim() || 'cloud-apk-builder-workspace';
    const envOwner = process.env.GITHUB_OWNER?.trim();
    const verified = await verifyGitHubConnection(envToken, envRepo, envOwner);
    return {
      token: envToken,
      owner: verified.repo.full_name.split('/')[0],
      repo: verified.repo.name,
      source: 'env',
      user: verified.user,
    };
  }

  return null;
}

function mapInputLabel(mode: InputMode): BuildRecord['inputType'] {
  switch (mode) {
    case 'html-code':
    case 'html-file':
      return 'HTML';
    case 'web-zip':
      return 'Web ZIP';
    case 'android-zip':
      return 'Android ZIP';
    case 'kotlin-code':
      return 'Kotlin';
  }
}

async function startServer() {
  const app = express();
  const PORT = Number(process.env.PORT) || 3000;

  app.set('trust proxy', 1);
  app.use(express.json({ limit: '10mb' }));

  // Health & Environment Default Check
  app.get('/api/github/status', async (req: Request, res: Response) => {
    try {
      const sessionMatch = getSessionFromRequest(req);
      if (sessionMatch) {
        const { session } = sessionMatch;
        return res.json({
          connected: true,
          source: 'session',
          user: session.user,
          repo: session.repo,
          owner: session.owner,
          scopesWarning: session.scopesWarning,
        });
      }

      const envToken = process.env.GITHUB_TOKEN?.trim();
      if (envToken) {
        const envRepo = process.env.GITHUB_REPO?.trim() || 'cloud-apk-builder-workspace';
        const envOwner = process.env.GITHUB_OWNER?.trim();
        const verified = await verifyGitHubConnection(envToken, envRepo, envOwner);
        return res.json({
          connected: true,
          source: 'env',
          user: verified.user,
          repo: verified.repo,
          owner: verified.repo.full_name.split('/')[0],
          scopesWarning: verified.scopesWarning,
        });
      }

      return res.json({
        connected: false,
        hasEnvDefaults: false,
        defaultRepoName: process.env.GITHUB_REPO?.trim() || 'cloud-apk-builder-workspace',
      });
    } catch (err) {
      return res.status(400).json({
        connected: false,
        error: err instanceof Error ? err.message : 'Failed to verify GitHub configuration.',
      });
    }
  });

  // Connect & Verify GitHub PAT + Auto-create single workspace repo
  app.post('/api/github/connect', async (req: Request, res: Response) => {
    try {
      const { token, repoName, owner } = req.body as {
        token?: string;
        repoName?: string;
        owner?: string;
      };

      const trimmedToken = token?.trim();
      if (!trimmedToken) {
        return res.status(400).json({ error: 'GitHub Personal Access Token is required.' });
      }

      const targetRepo = (repoName || 'cloud-apk-builder-workspace').trim();
      const verified = await verifyGitHubConnection(trimmedToken, targetRepo, owner);
      const resolvedOwner = verified.repo.full_name.split('/')[0];

      const sessionToken = crypto.randomBytes(32).toString('hex');
      sessions.set(sessionToken, {
        token: trimmedToken,
        user: verified.user,
        repo: verified.repo,
        owner: resolvedOwner,
        scopesWarning: verified.scopesWarning,
        createdAt: Date.now(),
      });

      setSessionCookie(res, sessionToken, 30 * 24 * 60 * 60);

      return res.json({
        sessionToken,
        user: verified.user,
        repo: verified.repo,
        owner: resolvedOwner,
        scopesWarning: verified.scopesWarning,
      });
    } catch (err) {
      return res.status(400).json({
        error: err instanceof Error ? err.message : 'GitHub verification failed.',
      });
    }
  });

  // Disconnect & purge PAT from memory + expire cookie
  app.post('/api/github/disconnect', (req: Request, res: Response) => {
    const match = getSessionFromRequest(req);
    if (match) {
      if (!match.viaCookie || isSameOriginOrCustomHeader(req)) {
        sessions.delete(match.sid);
      }
    }
    setSessionCookie(res, '', 0);
    return res.json({ disconnected: true });
  });

  // Inspect uploaded ZIP (Web Bundle or Android Project) before build
  app.post('/api/inspect-zip', upload.single('archive'), (req: Request, res: Response) => {
    try {
      const mode = req.body.mode as string;
      if (!req.file) {
        return res.status(400).json({ error: 'No ZIP file was uploaded.' });
      }
      if (mode === 'web-zip') {
        const files = extractWebBundleZip(req.file.buffer);
        const assetPaths = files.map((f) => f.path.replace(/^app\/src\/main\/assets\//, ''));
        return res.json({
          valid: true,
          fileCount: files.length,
          summary: `Detected index.html and ${files.length - 1} asset file(s)`,
          filesPreview: assetPaths.slice(0, 25),
        });
      }
      if (mode === 'android-zip') {
        const { files, detectedSummary } = extractAndroidProjectZip(req.file.buffer);
        return res.json({
          valid: true,
          fileCount: files.length,
          summary: detectedSummary,
          filesPreview: files.slice(0, 25).map((f) => f.path),
        });
      }
      return res.status(400).json({ error: 'Unsupported inspection mode.' });
    } catch (err) {
      return res.status(400).json({
        valid: false,
        error: err instanceof Error ? err.message : 'Failed to inspect ZIP archive.',
      });
    }
  });

  // Trigger a real Cloud APK Build
  app.post(
    '/api/builds',
    upload.fields([
      { name: 'archive', maxCount: 1 },
      { name: 'icon', maxCount: 1 },
      { name: 'webFiles', maxCount: 60 },
    ]),
    async (req: Request, res: Response) => {
      try {
        const creds = await resolveGitHubCredentials(req);
        if (!creds) {
          return res.status(401).json({
            error: 'GitHub is not connected. Connect your GitHub PAT before starting a build.',
          });
        }

        const mode = req.body.mode as InputMode;
        const validModes: InputMode[] = [
          'html-code',
          'html-file',
          'web-zip',
          'android-zip',
          'kotlin-code',
        ];
        if (!validModes.includes(mode)) {
          return res.status(400).json({ error: 'Invalid input mode.' });
        }

        const filesObj = req.files as Record<string, Express.Multer.File[]> | undefined;
        const archiveFile = filesObj?.archive?.[0];
        const iconFile = filesObj?.icon?.[0];
        const uploadedWebFiles = filesObj?.webFiles || [];

        let appName = String(req.body.appName || 'Cloud App').trim();
        let packageId = String(req.body.packageId || 'com.example.cloudapp').trim();
        const versionName = String(req.body.versionName || '1.0.0').trim() || '1.0.0';
        const versionCode = Math.max(1, parseInt(String(req.body.versionCode || '1'), 10) || 1);

        let projectFiles: ProjectFile[];
        let summaryLabel = '';

        if (mode === 'android-zip') {
          if (!archiveFile) {
            return res.status(400).json({ error: 'Please upload an Android Gradle Project .zip file.' });
          }
          const extracted = extractAndroidProjectZip(archiveFile.buffer);
          projectFiles = extracted.files;
          summaryLabel = extracted.detectedSummary;
          if (!req.body.appName) {
            appName = archiveFile.originalname.replace(/\.zip$/i, '') || 'Android Project';
          }
          if (!req.body.packageId) {
            packageId = 'custom.gradle.project';
          }
        } else {
          if (!appName) {
            return res.status(400).json({ error: 'App Name is required.' });
          }
          const pkgErr = validatePackageId(packageId);
          if (pkgErr) {
            return res.status(400).json({ error: pkgErr });
          }

          const rawOrientation = String(req.body.orientation || 'sensor');
          const orientation: ScreenOrientationMode =
            rawOrientation === 'portrait' || rawOrientation === 'landscape' ? rawOrientation : 'sensor';
          const rawStatusBar = String(req.body.statusBarStyle || 'auto');
          const statusBarStyle: StatusBarStyle =
            rawStatusBar === 'light' || rawStatusBar === 'dark' ? rawStatusBar : 'auto';
          const rawExternalLinks = String(req.body.externalLinksMode || 'external');
          const externalLinksMode: ExternalLinksMode =
            rawExternalLinks === 'in-app' ? 'in-app' : 'external';

          const config: AppBuildConfig = {
            appName,
            packageId,
            versionName,
            versionCode,
            internetPermission: req.body.internetPermission !== 'false',
            fullscreen: req.body.fullscreen === 'true',
            enableJavaScript: req.body.enableJavaScript !== 'false',
            enableDomStorage: req.body.enableDomStorage !== 'false',
            enableZoom: req.body.enableZoom === 'true',
            enableBackNavigation: req.body.enableBackNavigation !== 'false',
            enableSplashScreen: req.body.enableSplashScreen !== 'false',
            launchBackgroundColor: String(req.body.launchBackgroundColor || '#0B1120'),
            statusBarStyle,
            orientation,
            keepScreenOn: req.body.keepScreenOn === 'true',
            pullToRefresh: req.body.pullToRefresh === 'true',
            externalLinksMode,
            enableFileAccess: req.body.enableFileAccess !== 'false',
            cameraPermission: req.body.cameraPermission === 'true',
            microphonePermission: req.body.microphonePermission === 'true',
            locationPermission: req.body.locationPermission === 'true',
            customUserAgent: String(req.body.customUserAgent || '').slice(0, 300),
          };

          let webAssets: ProjectFile[] | undefined;
          let htmlContent: string | undefined;
          let kotlinCode: string | undefined;

          if (mode === 'web-zip') {
            if (!archiveFile) {
              return res.status(400).json({ error: 'Please upload a Web Bundle .zip file.' });
            }
            webAssets = extractWebBundleZip(archiveFile.buffer);
          } else if (mode === 'html-file' && uploadedWebFiles.length > 0) {
            webAssets = buildWebAssetsFromMultiFiles(
              uploadedWebFiles.map((f) => ({
                originalname: f.originalname,
                buffer: f.buffer,
              }))
            );
          } else if (mode === 'html-code' || mode === 'html-file') {
            htmlContent = String(req.body.htmlContent || '');
            if (!htmlContent.trim()) {
              return res.status(400).json({ error: 'HTML content cannot be empty.' });
            }
          } else if (mode === 'kotlin-code') {
            kotlinCode = String(req.body.kotlinCode || '');
            if (!kotlinCode.trim()) {
              return res.status(400).json({ error: 'MainActivity.kt code cannot be empty.' });
            }
          }

          projectFiles = buildGeneratedAndroidProject({
            mode,
            config,
            htmlContent,
            webAssets,
            kotlinCode,
            customIconBuffer: iconFile?.buffer || null,
          });
        }

        const buildId = `bld_${crypto.randomBytes(4).toString('hex')}`;
        const commitMessage = `build(${buildId}): ${appName} [${packageId}] v${versionName}`;

        const pushResult = await pushProjectAtomically({
          token: creds.token,
          owner: creds.owner,
          repo: creds.repo,
          files: projectFiles,
          commitMessage,
        });

        const now = new Date().toISOString();
        const record: BuildRecord = {
          id: buildId,
          appName,
          packageId,
          versionName,
          versionCode,
          inputType: mapInputLabel(mode),
          owner: creds.owner,
          repo: creds.repo,
          commitSha: pushResult.commitSha,
          runId: null,
          runNumber: null,
          runUrl: null,
          status: 'queued',
          stage: 'queued',
          conclusion: null,
          failedStep: null,
          createdAt: now,
          updatedAt: now,
        };

        saveBuild(record);

        return res.status(201).json({
          build: record,
          fileCount: projectFiles.length,
          summaryLabel,
        });
      } catch (err) {
        return res.status(400).json({
          error: err instanceof Error ? err.message : 'Failed to start APK build.',
        });
      }
    }
  );

  // List Build History
  app.get('/api/builds', (_req: Request, res: Response) => {
    return res.json({ builds: listBuilds() });
  });

  // Save / Unsave a completed build (and cache its APK locally when saved)
  app.patch('/api/builds/:buildId', async (req: Request, res: Response) => {
    try {
      if (!isSameOriginOrCustomHeader(req)) {
        return res.status(403).json({ error: 'Forbidden cross-origin request.' });
      }
      const record = getBuildById(req.params.buildId);
      if (!record) {
        return res.status(404).json({ error: 'Build record not found.' });
      }

      const wantSaved = Boolean(req.body?.saved);
      let localApkCached = Boolean(readCachedApk(record.id));
      let apkSizeBytes = record.apkSizeBytes ?? null;

      if (wantSaved && !localApkCached && record.stage === 'completed' && record.runId) {
        const creds = await resolveGitHubCredentials(req);
        if (creds) {
          try {
            const { apkBuffer } = await downloadAndExtractApk({
              token: creds.token,
              owner: record.owner,
              repo: record.repo,
              runId: record.runId,
            });
            if (cacheApkLocally(record.id, apkBuffer)) {
              localApkCached = true;
              apkSizeBytes = apkBuffer.length;
            }
          } catch {
            // Still allow saving metadata even if artifact already expired on GitHub
          }
        }
      }

      const updated = updateBuild(record.id, {
        saved: wantSaved,
        localApkCached,
        apkSizeBytes,
      });

      return res.json({ build: updated });
    } catch (err) {
      return res.status(400).json({
        error: err instanceof Error ? err.message : 'Failed to update build.',
      });
    }
  });

  // Bulk-remove unsaved or failed builds while protecting Saved apps
  app.delete('/api/builds', (req: Request, res: Response) => {
    if (!isSameOriginOrCustomHeader(req)) {
      return res.status(403).json({ error: 'Forbidden cross-origin request.' });
    }
    const rawScope = String(req.query.scope || '');
    if (rawScope !== 'failed' && rawScope !== 'unsaved') {
      return res.status(400).json({ error: 'Invalid cleanup scope. Expected "unsaved" or "failed".' });
    }
    const result = clearBuildsByScope(rawScope);
    return res.json(result);
  });

  // Delete a single build from local history
  app.delete('/api/builds/:buildId', (req: Request, res: Response) => {
    if (!isSameOriginOrCustomHeader(req)) {
      return res.status(403).json({ error: 'Forbidden cross-origin request.' });
    }
    const ok = deleteBuild(req.params.buildId);
    return res.json({ deleted: ok });
  });

  // Poll live GitHub Actions build status for a specific build
  app.get('/api/builds/:buildId/status', async (req: Request, res: Response) => {
    try {
      const record = getBuildById(req.params.buildId);
      if (!record) {
        return res.status(404).json({ error: 'Build record not found.' });
      }

      const creds = await resolveGitHubCredentials(req);
      if (!creds) {
        return res.status(401).json({ error: 'GitHub session expired. Reconnect your PAT to poll live status.' });
      }

      const poll = await pollBuildStatus({
        token: creds.token,
        owner: record.owner,
        repo: record.repo,
        commitSha: record.commitSha,
      });

      const updated = updateBuild(record.id, {
        runId: poll.runId ?? record.runId,
        runNumber: poll.runNumber ?? record.runNumber,
        runUrl: poll.runUrl ?? record.runUrl,
        status: poll.status,
        stage: poll.stage,
        conclusion: poll.conclusion,
        failedStep: poll.failedStep,
        failureDetails: poll.failureDetails ?? record.failureDetails ?? null,
      });

      return res.json({
        build: updated || record,
        poll,
      });
    } catch (err) {
      return res.status(400).json({
        error: err instanceof Error ? err.message : 'Failed to poll build status.',
      });
    }
  });

  // Download and extract real .apk binary (serves local vault cache if present, else proxies GitHub artifact)
  app.get('/api/builds/:buildId/download', async (req: Request, res: Response) => {
    try {
      const record = getBuildById(req.params.buildId);
      if (!record) {
        return res.status(404).json({ error: 'Build record not found.' });
      }

      let apkBuffer = readCachedApk(record.id);

      if (!apkBuffer) {
        if (!record.runId) {
          return res.status(400).json({ error: 'GitHub Actions run ID is not available yet.' });
        }

        const creds = await resolveGitHubCredentials(req);
        if (!creds) {
          return res.status(401).json({ error: 'GitHub session required to download build artifacts.' });
        }

        const downloaded = await downloadAndExtractApk({
          token: creds.token,
          owner: record.owner,
          repo: record.repo,
          runId: record.runId,
        });
        apkBuffer = downloaded.apkBuffer;

        // Cache locally if saved or update size metadata
        if (record.saved) {
          cacheApkLocally(record.id, apkBuffer);
          updateBuild(record.id, { localApkCached: true, apkSizeBytes: apkBuffer.length });
        } else {
          updateBuild(record.id, { apkSizeBytes: apkBuffer.length });
        }
      }

      const safeName = record.appName
        .replace(/[^a-zA-Z0-9._-]+/g, '-')
        .replace(/^-+|-+$/g, '') || 'App';
      const safeVer = record.versionName.replace(/[^a-zA-Z0-9._-]+/g, '');
      const filename = `${safeName}-v${safeVer || '1.0.0'}.apk`;

      res.setHeader('Content-Type', 'application/vnd.android.package-archive');
      res.setHeader('Content-Disposition', `attachment; filename="${filename}"`);
      res.setHeader('Content-Length', String(apkBuffer.length));
      return res.send(apkBuffer);
    } catch (err) {
      return res.status(400).json({
        error: err instanceof Error ? err.message : 'Failed to download APK artifact.',
      });
    }
  });

  // =========================================================================
  // Android Studio Module APIs (Projects, File/Folder Explorer, Cloud Build)
  // =========================================================================
  app.get('/api/studio/projects', (_req: Request, res: Response) => {
    return res.json({ projects: listStudioProjects() });
  });

  app.post('/api/studio/projects', (req: Request, res: Response) => {
    try {
      if (!isSameOriginOrCustomHeader(req)) {
        return res.status(403).json({ error: 'Forbidden cross-origin request.' });
      }
      const { name, packageId, minSdk, language } = req.body as {
        name?: string;
        packageId?: string;
        minSdk?: number;
        language?: StudioLanguage;
      };
      const project = createStudioProject({
        name: String(name || ''),
        packageId: String(packageId || ''),
        minSdk: Number(minSdk || 24),
        language: language === 'java' ? 'java' : 'kotlin',
      });
      return res.status(201).json({ project });
    } catch (err) {
      return res.status(400).json({
        error: err instanceof Error ? err.message : 'Failed to create Studio project.',
      });
    }
  });

  app.patch('/api/studio/projects/:projectId', (req: Request, res: Response) => {
    try {
      if (!isSameOriginOrCustomHeader(req)) {
        return res.status(403).json({ error: 'Forbidden cross-origin request.' });
      }
      const nextName = String(req.body?.name || '').trim();
      if (!nextName) {
        return res.status(400).json({ error: 'Project name cannot be empty.' });
      }
      const updated = updateStudioProjectMeta(req.params.projectId, { name: nextName });
      if (!updated) {
        return res.status(404).json({ error: 'Studio project not found.' });
      }
      return res.json({ project: updated });
    } catch (err) {
      return res.status(400).json({
        error: err instanceof Error ? err.message : 'Failed to rename project.',
      });
    }
  });

  app.delete('/api/studio/projects/:projectId', (req: Request, res: Response) => {
    try {
      if (!isSameOriginOrCustomHeader(req)) {
        return res.status(403).json({ error: 'Forbidden cross-origin request.' });
      }
      const ok = deleteStudioProject(req.params.projectId);
      if (!ok) {
        return res.status(404).json({ error: 'Studio project not found.' });
      }
      return res.json({ deleted: true });
    } catch (err) {
      return res.status(400).json({
        error: err instanceof Error ? err.message : 'Failed to delete project.',
      });
    }
  });

  app.get('/api/studio/projects/:projectId/tree', (req: Request, res: Response) => {
    try {
      const result = listStudioTree(req.params.projectId);
      return res.json(result);
    } catch (err) {
      return res.status(400).json({
        error: err instanceof Error ? err.message : 'Failed to list project tree.',
      });
    }
  });

  app.get('/api/studio/projects/:projectId/file', (req: Request, res: Response) => {
    try {
      const filePath = String(req.query.path || '');
      const data = readStudioFile(req.params.projectId, filePath);
      return res.json(data);
    } catch (err) {
      return res.status(400).json({
        error: err instanceof Error ? err.message : 'Failed to read file.',
      });
    }
  });

  app.put('/api/studio/projects/:projectId/file', (req: Request, res: Response) => {
    try {
      if (!isSameOriginOrCustomHeader(req)) {
        return res.status(403).json({ error: 'Forbidden cross-origin request.' });
      }
      const filePath = String(req.body?.path || '');
      const content = String(req.body?.content ?? '');
      const savedPath = writeStudioFile(req.params.projectId, filePath, content);
      return res.json({ saved: true, path: savedPath });
    } catch (err) {
      return res.status(400).json({
        error: err instanceof Error ? err.message : 'Failed to save file.',
      });
    }
  });

  app.post('/api/studio/projects/:projectId/folders', (req: Request, res: Response) => {
    try {
      if (!isSameOriginOrCustomHeader(req)) {
        return res.status(403).json({ error: 'Forbidden cross-origin request.' });
      }
      const folderPath = String(req.body?.path || '');
      const createdPath = createStudioFolder(req.params.projectId, folderPath);
      return res.status(201).json({ created: true, path: createdPath });
    } catch (err) {
      return res.status(400).json({
        error: err instanceof Error ? err.message : 'Failed to create folder.',
      });
    }
  });

  app.post('/api/studio/projects/:projectId/rename', (req: Request, res: Response) => {
    try {
      if (!isSameOriginOrCustomHeader(req)) {
        return res.status(403).json({ error: 'Forbidden cross-origin request.' });
      }
      const oldPath = String(req.body?.oldPath || '');
      const newPath = String(req.body?.newPath || '');
      const renamedPath = renameStudioEntry(req.params.projectId, oldPath, newPath);
      return res.json({ renamed: true, path: renamedPath });
    } catch (err) {
      return res.status(400).json({
        error: err instanceof Error ? err.message : 'Failed to rename entry.',
      });
    }
  });

  app.delete('/api/studio/projects/:projectId/entry', (req: Request, res: Response) => {
    try {
      if (!isSameOriginOrCustomHeader(req)) {
        return res.status(403).json({ error: 'Forbidden cross-origin request.' });
      }
      const targetPath = String(req.query.path || '');
      deleteStudioEntry(req.params.projectId, targetPath);
      return res.json({ deleted: true });
    } catch (err) {
      return res.status(400).json({
        error: err instanceof Error ? err.message : 'Failed to delete entry.',
      });
    }
  });

  app.post(
    '/api/studio/projects/:projectId/import',
    upload.array('files', 60),
    (req: Request, res: Response) => {
      try {
        if (!isSameOriginOrCustomHeader(req)) {
          return res.status(403).json({ error: 'Forbidden cross-origin request.' });
        }
        const targetDir = String(req.body?.targetDir || '');
        const uploaded = (req.files as Express.Multer.File[]) || [];
        const importedCount = importStudioFiles(
          req.params.projectId,
          targetDir,
          uploaded.map((f) => ({ originalname: f.originalname, buffer: f.buffer }))
        );
        return res.json({ importedCount });
      } catch (err) {
        return res.status(400).json({
          error: err instanceof Error ? err.message : 'Failed to import files.',
        });
      }
    }
  );

  app.get('/api/studio/projects/:projectId/export-zip', (req: Request, res: Response) => {
    try {
      const meta = getStudioProject(req.params.projectId);
      if (!meta) {
        return res.status(404).json({ error: 'Studio project not found.' });
      }
      const zipBuffer = exportStudioProjectAsZip(meta.id);
      const safeName = meta.name.replace(/[^a-zA-Z0-9._-]+/g, '-') || 'android-studio-project';
      res.setHeader('Content-Type', 'application/zip');
      res.setHeader('Content-Disposition', `attachment; filename="${safeName}.zip"`);
      res.setHeader('Content-Length', String(zipBuffer.length));
      return res.send(zipBuffer);
    } catch (err) {
      return res.status(400).json({
        error: err instanceof Error ? err.message : 'Failed to export project ZIP.',
      });
    }
  });

  app.post('/api/studio/projects/:projectId/build', async (req: Request, res: Response) => {
    try {
      if (!isSameOriginOrCustomHeader(req)) {
        return res.status(403).json({ error: 'Forbidden cross-origin request.' });
      }
      const creds = await resolveGitHubCredentials(req);
      if (!creds) {
        return res.status(401).json({
          error: 'GitHub is not connected. Connect your GitHub workspace before building APK.',
        });
      }

      const meta = getStudioProject(req.params.projectId);
      if (!meta) {
        return res.status(404).json({ error: 'Studio project not found.' });
      }

      const projectFiles = exportStudioProjectForBuild(meta.id);
      const buildId = `bld_${crypto.randomBytes(4).toString('hex')}`;
      const commitMessage = `studio(${buildId}): ${meta.name} [${meta.packageId}] v${meta.versionName}`;

      const pushResult = await pushProjectAtomically({
        token: creds.token,
        owner: creds.owner,
        repo: creds.repo,
        files: projectFiles,
        commitMessage,
      });

      const now = new Date().toISOString();
      const record: BuildRecord = {
        id: buildId,
        appName: meta.name,
        packageId: meta.packageId,
        versionName: meta.versionName,
        versionCode: meta.versionCode,
        inputType: 'Android Studio',
        owner: creds.owner,
        repo: creds.repo,
        commitSha: pushResult.commitSha,
        runId: null,
        runNumber: null,
        runUrl: null,
        status: 'queued',
        stage: 'queued',
        conclusion: null,
        failedStep: null,
        createdAt: now,
        updatedAt: now,
      };

      saveBuild(record);
      updateStudioProjectMeta(meta.id, { lastBuildId: buildId });

      return res.status(201).json({
        build: record,
        fileCount: projectFiles.length,
      });
    } catch (err) {
      return res.status(400).json({
        error: err instanceof Error ? err.message : 'Failed to trigger Studio APK build.',
      });
    }
  });

  // Ensure unknown /api/* routes return JSON 404 rather than falling through to SPA HTML
  app.use('/api', (_req: Request, res: Response) => {
    return res.status(404).json({ error: 'API endpoint not found.' });
  });

  // Global JSON error handler for Multer / Express errors on /api/*
  app.use(
    '/api',
    (
      err: Error & { code?: string; status?: number },
      _req: Request,
      res: Response,
      _next: express.NextFunction
    ) => {
      if (err.code === 'LIMIT_FILE_SIZE') {
        return res.status(413).json({
          error: 'Uploaded file is too large (maximum 30 MB per archive on Cloud Run).',
        });
      }
      const status = typeof err.status === 'number' ? err.status : 400;
      return res.status(status).json({
        error: err.message || 'Unexpected server error.',
      });
    }
  );

  // Vite dev middleware or production static serving
  if (process.env.NODE_ENV === 'production') {
    const distDir = path.resolve(process.cwd(), 'dist');
    app.use(express.static(distDir));
    app.get('*', (_req: Request, res: Response) => {
      res.sendFile(path.join(distDir, 'index.html'));
    });
  } else {
    const { createServer: createViteServer } = await import('vite');
    const vite = await createViteServer({
      server: { middlewareMode: true },
      appType: 'spa',
    });
    app.use(vite.middlewares);
  }

  app.listen(PORT, '0.0.0.0', () => {
    // Ensure data dir exists on startup
    const dataDir = path.resolve(process.cwd(), 'data');
    if (!fs.existsSync(dataDir)) {
      fs.mkdirSync(dataDir, { recursive: true });
    }
    console.log(`Cloud APK Builder server listening on http://0.0.0.0:${PORT}`);
  });
}

startServer().catch((err) => {
  console.error('Fatal server error:', err);
  process.exit(1);
});
