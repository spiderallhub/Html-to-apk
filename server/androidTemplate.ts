import AdmZip from 'adm-zip';
import path from 'path';
import { generateAndroidMipmapIcons } from './iconGenerator.ts';

export type InputMode = 'html-code' | 'html-file' | 'web-zip' | 'android-zip' | 'kotlin-code';
export type ScreenOrientationMode = 'sensor' | 'portrait' | 'landscape';
export type StatusBarStyle = 'auto' | 'light' | 'dark';
export type ExternalLinksMode = 'external' | 'in-app';

export interface AppBuildConfig {
  appName: string;
  packageId: string;
  versionName: string;
  versionCode: number;
  internetPermission: boolean;
  fullscreen: boolean;
  enableJavaScript: boolean;
  enableDomStorage: boolean;
  enableZoom: boolean;
  enableBackNavigation: boolean;
  enableSplashScreen?: boolean;
  launchBackgroundColor?: string;
  statusBarStyle?: StatusBarStyle;
  orientation?: ScreenOrientationMode;
  keepScreenOn?: boolean;
  pullToRefresh?: boolean;
  externalLinksMode?: ExternalLinksMode;
  enableFileAccess?: boolean;
  cameraPermission?: boolean;
  microphonePermission?: boolean;
  locationPermission?: boolean;
  customUserAgent?: string;
}

export interface ProjectFile {
  path: string;
  content: Buffer;
  executable?: boolean;
}

const JAVA_KEYWORDS = new Set([
  'abstract', 'assert', 'boolean', 'break', 'byte', 'case', 'catch', 'char', 'class',
  'const', 'continue', 'default', 'do', 'double', 'else', 'enum', 'extends', 'final',
  'finally', 'float', 'for', 'goto', 'if', 'implements', 'import', 'instanceof', 'int',
  'interface', 'long', 'native', 'new', 'package', 'private', 'protected', 'public',
  'return', 'short', 'static', 'strictfp', 'super', 'switch', 'synchronized', 'this',
  'throw', 'throws', 'transient', 'try', 'void', 'volatile', 'while', 'true', 'false', 'null',
]);

export function validatePackageId(packageId: string): string | null {
  const trimmed = packageId.trim();
  const regex = /^[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)+$/;
  if (!regex.test(trimmed)) {
    return 'Package ID must use lowercase reverse-domain segments (e.g., com.example.myapp).';
  }
  const segments = trimmed.split('.');
  for (const seg of segments) {
    if (JAVA_KEYWORDS.has(seg)) {
      return `Package ID segment "${seg}" is a reserved Java keyword.`;
    }
  }
  return null;
}

function escapeXml(value: string): string {
  return value
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, "\\'");
}

function escapeKotlinString(value: string): string {
  return value
    .replace(/\\/g, '\\\\')
    .replace(/"/g, '\\"')
    .replace(/\$/g, '\\$')
    .replace(/\r?\n/g, ' ');
}

function normalizeHexColor(raw: string | undefined, fallback = '#0B1120'): string {
  if (!raw) return fallback;
  const trimmed = raw.trim();
  if (/^#[0-9a-fA-F]{6}$/.test(trimmed)) {
    return trimmed.toUpperCase();
  }
  if (/^#[0-9a-fA-F]{3}$/.test(trimmed)) {
    const r = trimmed[1];
    const g = trimmed[2];
    const b = trimmed[3];
    return `#${r}${r}${g}${g}${b}${b}`.toUpperCase();
  }
  return fallback;
}

function isColorLight(hexColor: string): boolean {
  const clean = hexColor.replace('#', '');
  const r = parseInt(clean.slice(0, 2), 16) || 0;
  const g = parseInt(clean.slice(2, 4), 16) || 0;
  const b = parseInt(clean.slice(4, 6), 16) || 0;
  const luminance = (0.299 * r + 0.587 * g + 0.114 * b) / 255;
  return luminance > 0.62;
}

function sanitizeZipEntryPath(rawName: string): string | null {
  if (!rawName || rawName.includes('\0')) return null;
  const normalized = path.posix.normalize(rawName.replace(/\\/g, '/')).replace(/^\/+/, '');
  if (
    !normalized ||
    normalized === '.' ||
    normalized.startsWith('..') ||
    normalized.includes('/../') ||
    normalized.startsWith('__MACOSX/') ||
    normalized === '__MACOSX' ||
    normalized.endsWith('/.DS_Store') ||
    normalized === '.DS_Store' ||
    normalized.endsWith('/Thumbs.db') ||
    normalized === 'Thumbs.db' ||
    normalized.startsWith('.git/')
  ) {
    return null;
  }
  return normalized;
}

/**
 * Strips a single top-level wrapper folder when all files inside a ZIP share it.
 */
function stripCommonRootDir(
  entries: Array<{ path: string; data: Buffer; isExecutable?: boolean }>
): Array<{ path: string; data: Buffer; isExecutable?: boolean }> {
  if (entries.length === 0) return entries;
  const firstSegments = entries.map((e) => e.path.split('/')[0]);
  const candidate = firstSegments[0];
  const allNestedInSameRoot =
    Boolean(candidate) && entries.every((e) => e.path.startsWith(`${candidate}/`));

  if (!allNestedInSameRoot) return entries;
  return entries.map((e) => ({
    ...e,
    path: e.path.slice(candidate.length + 1),
  }));
}

export function extractWebBundleZip(zipBuffer: Buffer): ProjectFile[] {
  const zip = new AdmZip(zipBuffer);
  const rawEntries = zip.getEntries();

  const MAX_FILES = 2500;
  const MAX_TOTAL_BYTES = 90 * 1024 * 1024;
  let totalBytes = 0;

  const collected: Array<{ path: string; data: Buffer }> = [];

  for (const entry of rawEntries) {
    if (entry.isDirectory) continue;
    const cleanPath = sanitizeZipEntryPath(entry.entryName);
    if (!cleanPath) continue;

    if (collected.length >= MAX_FILES) {
      throw new Error(`Web bundle contains more than ${MAX_FILES} files.`);
    }

    const data = entry.getData();
    totalBytes += data.length;
    if (totalBytes > MAX_TOTAL_BYTES) {
      throw new Error('Web bundle uncompressed size exceeds 90 MB limit.');
    }

    collected.push({ path: cleanPath, data });
  }

  if (collected.length === 0) {
    throw new Error('The uploaded Web Bundle ZIP is empty.');
  }

  let normalizedEntries = stripCommonRootDir(collected);

  // Check if index.html exists at root (case-insensitive)
  let rootIndex = normalizedEntries.find((e) => e.path.toLowerCase() === 'index.html');

  if (!rootIndex) {
    // Look for nested index.html (e.g., dist/index.html, build/index.html, www/index.html, out/index.html)
    const candidates = normalizedEntries
      .filter((e) => e.path.toLowerCase().endsWith('/index.html'))
      .sort((a, b) => {
        const preferred = ['dist/index.html', 'build/index.html', 'www/index.html', 'out/index.html', 'public/index.html'];
        const aPref = preferred.indexOf(a.path.toLowerCase());
        const bPref = preferred.indexOf(b.path.toLowerCase());
        if (aPref !== -1 && bPref === -1) return -1;
        if (bPref !== -1 && aPref === -1) return 1;
        return a.path.split('/').length - b.path.split('/').length;
      });

    if (candidates.length > 0) {
      const chosen = candidates[0];
      const prefix = chosen.path.slice(0, chosen.path.length - 'index.html'.length);
      const insideChosen = normalizedEntries
        .filter((e) => e.path.startsWith(prefix))
        .map((e) => ({
          ...e,
          path: e.path.slice(prefix.length),
        }));

      if (insideChosen.some((e) => e.path.toLowerCase() === 'index.html')) {
        normalizedEntries = insideChosen;
        rootIndex = normalizedEntries.find((e) => e.path.toLowerCase() === 'index.html');
      }
    }
  }

  if (!rootIndex) {
    // Fallback: if there is a single root .html file (e.g., app.html), copy it as index.html too
    const rootHtml = normalizedEntries.find(
      (e) => !e.path.includes('/') && /\.html?$/i.test(e.path)
    );
    if (rootHtml) {
      normalizedEntries.push({ path: 'index.html', data: rootHtml.data });
      rootIndex = normalizedEntries[normalizedEntries.length - 1];
    }
  }

  if (!rootIndex) {
    throw new Error(
      'Missing index.html in the Web Bundle ZIP. Place index.html at the root or inside dist/ / build/ / a top-level folder.'
    );
  }

  // Ensure exact lowercase index.html so Android AssetsPathHandler always resolves /index.html
  normalizedEntries = normalizedEntries.map((e) =>
    e.path.toLowerCase() === 'index.html' ? { ...e, path: 'index.html' } : e
  );

  return normalizedEntries.map((e) => ({
    path: `app/src/main/assets/${e.path}`,
    content: e.data,
  }));
}

export function buildWebAssetsFromMultiFiles(
  uploadedFiles: Array<{ originalname: string; buffer: Buffer }>
): ProjectFile[] {
  if (!uploadedFiles || uploadedFiles.length === 0) {
    throw new Error('Please upload at least one web file (.html or asset bundle).');
  }

  const normalized: Array<{ path: string; data: Buffer }> = [];
  for (const file of uploadedFiles) {
    const clean = sanitizeZipEntryPath(file.originalname);
    if (!clean) continue;
    normalized.push({ path: clean, data: file.buffer });
  }

  const stripped = stripCommonRootDir(normalized);
  const hasIndex = stripped.some((e) => e.path.toLowerCase() === 'index.html');

  if (!hasIndex) {
    const firstHtml = stripped.find((e) => /\.html?$/i.test(e.path));
    if (!firstHtml) {
      throw new Error('Uploaded web files must include an index.html (or an .html entry file).');
    }
    stripped.push({ path: 'index.html', data: firstHtml.data });
  }

  return stripped.map((e) => ({
    path: `app/src/main/assets/${e.path.toLowerCase() === 'index.html' ? 'index.html' : e.path}`,
    content: e.data,
  }));
}

export function extractAndroidProjectZip(zipBuffer: Buffer): { files: ProjectFile[]; detectedSummary: string } {
  const zip = new AdmZip(zipBuffer);
  const rawEntries = zip.getEntries();

  const MAX_FILES = 2500;
  const MAX_TOTAL_BYTES = 100 * 1024 * 1024;
  let totalBytes = 0;

  const collected: Array<{ path: string; data: Buffer; isExecutable: boolean }> = [];

  for (const entry of rawEntries) {
    if (entry.isDirectory) continue;
    const cleanPath = sanitizeZipEntryPath(entry.entryName);
    if (!cleanPath) continue;

    if (collected.length >= MAX_FILES) {
      throw new Error(`Android project ZIP contains more than ${MAX_FILES} files.`);
    }

    const data = entry.getData();
    totalBytes += data.length;
    if (totalBytes > MAX_TOTAL_BYTES) {
      throw new Error('Android project uncompressed size exceeds 100 MB limit.');
    }

    const attr = entry.header.attr;
    const unixMode = (attr >>> 16) & 0o777;
    const isExecutable = cleanPath.endsWith('gradlew') || (unixMode & 0o111) !== 0;

    collected.push({ path: cleanPath, data, isExecutable });
  }

  if (collected.length === 0) {
    throw new Error('The uploaded Android Project ZIP is empty.');
  }

  let normalizedEntries = stripCommonRootDir(collected);

  const hasRootGradle = normalizedEntries.some(
    (e) =>
      e.path === 'settings.gradle' ||
      e.path === 'settings.gradle.kts' ||
      e.path === 'build.gradle' ||
      e.path === 'build.gradle.kts'
  );
  if (!hasRootGradle) {
    const settingsCandidate = normalizedEntries.find(
      (e) => e.path.endsWith('/settings.gradle.kts') || e.path.endsWith('/settings.gradle')
    );
    if (settingsCandidate) {
      const idx = settingsCandidate.path.lastIndexOf('/');
      const prefix = settingsCandidate.path.slice(0, idx + 1);
      if (normalizedEntries.every((e) => e.path.startsWith(prefix))) {
        normalizedEntries = normalizedEntries.map((e) => ({
          ...e,
          path: e.path.slice(prefix.length),
        }));
      }
    }
  }

  normalizedEntries = normalizedEntries.filter((e) => {
    const p = e.path;
    if (
      p === 'local.properties' ||
      p.endsWith('/local.properties') ||
      p.startsWith('.gradle/') ||
      p.includes('/.gradle/') ||
      p.startsWith('build/') ||
      p.startsWith('app/build/') ||
      p.startsWith('.idea/') ||
      p.includes('/.idea/') ||
      p.endsWith('.iml')
    ) {
      return false;
    }
    return true;
  });

  const filePaths = new Set(normalizedEntries.map((e) => e.path));

  const hasGradleRoot =
    filePaths.has('settings.gradle') ||
    filePaths.has('settings.gradle.kts') ||
    filePaths.has('build.gradle') ||
    filePaths.has('build.gradle.kts');

  const hasAppModule = normalizedEntries.some(
    (e) => e.path.startsWith('app/src/') || e.path === 'app/build.gradle' || e.path === 'app/build.gradle.kts'
  );

  if (!hasGradleRoot || !hasAppModule) {
    throw new Error(
      'Invalid Android Gradle ZIP: could not find settings.gradle(.kts) / build.gradle(.kts) and app/ module files.'
    );
  }

  const appGradleFile = normalizedEntries.find(
    (e) => e.path === 'app/build.gradle.kts' || e.path === 'app/build.gradle'
  );
  const customKeystoreHint = appGradleFile
    ? detectMissingKeystoreHint(appGradleFile.data.toString('utf8'), filePaths)
    : null;

  const preserved: ProjectFile[] = normalizedEntries
    .filter((e) => !e.path.startsWith('.github/workflows/'))
    .map((e) => ({
      path: e.path,
      content: e.data,
      executable: e.isExecutable || e.path === 'gradlew',
    }));

  preserved.push({
    path: '.github/workflows/build-apk.yml',
    content: Buffer.from(generateGithubWorkflowYaml(true, customKeystoreHint), 'utf8'),
  });

  const usesKts = filePaths.has('settings.gradle.kts') || filePaths.has('build.gradle.kts');
  const hasWrapper = filePaths.has('gradlew') && filePaths.has('gradle/wrapper/gradle-wrapper.jar');

  return {
    files: preserved,
    detectedSummary: `Detected ${usesKts ? 'Kotlin DSL' : 'Groovy'} Gradle project (${preserved.length - 1} files${hasWrapper ? ', gradlew included' : ', using runner Gradle'})`,
  };
}

interface MissingKeystoreHint {
  relPath: string;
  storePassword: string;
  keyAlias: string;
  keyPassword: string;
}

function isSafeKeystoreToken(val: string | undefined): val is string {
  return Boolean(val && /^[a-zA-Z0-9._@+-]{1,64}$/.test(val));
}

function detectMissingKeystoreHint(
  gradleText: string,
  filePaths: Set<string>
): MissingKeystoreHint | null {
  const storeMatch = gradleText.match(/storeFile\s*=?\s*(?:rootProject\.)?file\(\s*["']([^"']+)["']\s*\)/);
  if (!storeMatch) return null;

  const rawPath = storeMatch[1].replace(/\\/g, '/').trim();
  const isRootProject = /rootProject\.file/.test(storeMatch[0]);
  const relPath = isRootProject
    ? path.posix.normalize(rawPath).replace(/^\/+/, '')
    : path.posix.normalize(path.posix.join('app', rawPath)).replace(/^\/+/, '');

  if (!relPath || relPath.startsWith('..') || filePaths.has(relPath)) {
    return null;
  }

  const spMatch = gradleText.match(/storePassword\s*=?\s*["']([^"']+)["']/);
  const kaMatch = gradleText.match(/keyAlias\s*=?\s*["']([^"']+)["']/);
  const kpMatch = gradleText.match(/keyPassword\s*=?\s*["']([^"']+)["']/);

  const storePassword = isSafeKeystoreToken(spMatch?.[1]) ? spMatch![1] : 'android';
  const keyAlias = isSafeKeystoreToken(kaMatch?.[1]) ? kaMatch![1] : 'androiddebugkey';
  const keyPassword = isSafeKeystoreToken(kpMatch?.[1]) ? kpMatch![1] : storePassword;

  return { relPath, storePassword, keyAlias, keyPassword };
}

export function generateGithubWorkflowYaml(
  isCustomAndroidZip = false,
  missingKeystore?: MissingKeystoreHint | null
): string {
  const artifactPaths = isCustomAndroidZip
    ? `          path: |\n            app/build/outputs/apk/debug/app-debug.apk\n            **/build/outputs/apk/**/*.apk`
    : `          path: app/build/outputs/apk/debug/app-debug.apk`;

  const customKeystoreStep = missingKeystore
    ? `\n          if [ ! -f "${missingKeystore.relPath}" ]; then\n            mkdir -p "$(dirname "${missingKeystore.relPath}")"\n            if [ "${missingKeystore.storePassword}" = "android" ] && [ "${missingKeystore.keyAlias}" = "androiddebugkey" ] && [ "${missingKeystore.keyPassword}" = "android" ]; then\n              cp ~/.android/debug.keystore "${missingKeystore.relPath}"\n            else\n              keytool -genkeypair -v -keystore "${missingKeystore.relPath}" -storepass "${missingKeystore.storePassword}" -alias "${missingKeystore.keyAlias}" -keypass "${missingKeystore.keyPassword}" -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US"\n            fi\n          fi`
    : '';

  const fallbackDebugKeystoreCopy = isCustomAndroidZip
    ? `${customKeystoreStep}\n          if [ ! -f "./debug.keystore" ]; then cp ~/.android/debug.keystore ./debug.keystore; fi\n          if [ -d "./app" ] && [ ! -f "./app/debug.keystore" ]; then cp ~/.android/debug.keystore ./app/debug.keystore; fi`
    : '';

  return `name: Build Android APK

on:
  push:
  workflow_dispatch:

jobs:
  build:
    name: Build Debug APK
    runs-on: ubuntu-latest
    steps:
      - name: Checkout repository
        uses: actions/checkout@v4

      - name: Set up JDK 17
        uses: actions/setup-java@v4
        with:
          distribution: 'temurin'
          java-version: '17'

      - name: Cache Android Debug Keystore
        id: cache-keystore
        uses: actions/cache@v4
        with:
          path: ~/.android/debug.keystore
          key: android-debug-keystore-\${{ github.repository_id }}-v1

      - name: Ensure Consistent Debug Keystore
        if: steps.cache-keystore.outputs.cache-hit != 'true'
        run: |
          mkdir -p ~/.android
          rm -f ~/.android/debug.keystore
          keytool -genkeypair -v \\
            -keystore ~/.android/debug.keystore \\
            -storepass android \\
            -alias androiddebugkey \\
            -keypass android \\
            -keyalg RSA \\
            -keysize 2048 \\
            -validity 10000 \\
            -dname "CN=Android Debug,O=Android,C=US"

      - name: Setup Android SDK
        run: |
          SDK_ROOT="$ANDROID_HOME"
          if [ -z "$SDK_ROOT" ]; then
            SDK_ROOT="/usr/local/lib/android/sdk"
          fi
          echo "ANDROID_HOME=$SDK_ROOT" >> "$GITHUB_ENV"
          echo "ANDROID_SDK_ROOT=$SDK_ROOT" >> "$GITHUB_ENV"
          SDKMANAGER=$(command -v sdkmanager || find "$SDK_ROOT/cmdline-tools" -name sdkmanager -type f 2>/dev/null | head -n 1)
          if [ -n "$SDKMANAGER" ]; then
            yes | "$SDKMANAGER" --sdk_root="$SDK_ROOT" --licenses > /dev/null 2>&1 || true
            "$SDKMANAGER" --sdk_root="$SDK_ROOT" "platform-tools" "platforms;android-35" "build-tools;35.0.0"
          else
            echo "Using pre-installed Android SDK at $SDK_ROOT"
          fi

      - name: Setup Gradle
        uses: gradle/actions/setup-gradle@v4
        with:
          gradle-version: '8.7'

      - name: Build Debug APK
        run: |
          rm -f local.properties
          if [ -f "gradle.properties" ]; then
            sed -i '/^org\\.gradle\\.java\\.home=/d' gradle.properties || true
          fi${fallbackDebugKeystoreCopy}
          if [ -f "./gradlew" ] && [ -f "./gradle/wrapper/gradle-wrapper.jar" ]; then
            sed -i 's/\\r$//' ./gradlew
            chmod +x ./gradlew
            ./gradlew assembleDebug --no-daemon --stacktrace
          else
            gradle assembleDebug --no-daemon --stacktrace
          fi

      - name: Upload APK Artifact
        uses: actions/upload-artifact@v4
        with:
          name: app-apk
${artifactPaths}
          if-no-files-found: error
`;
}

function generateWebViewMainActivity(config: AppBuildConfig): string {
  const launchHex = normalizeHexColor(config.launchBackgroundColor, '#0B1120');
  const lightBg = isColorLight(launchHex);
  const statusBarStyle = config.statusBarStyle || 'auto';
  const useLightStatusIcons =
    statusBarStyle === 'dark' ? false : statusBarStyle === 'light' ? true : !lightBg;

  const enableSplash = config.enableSplashScreen !== false;
  const enableFileAccess = config.enableFileAccess !== false;
  const pullToRefresh = Boolean(config.pullToRefresh);
  const keepScreenOn = Boolean(config.keepScreenOn);
  const externalInApp = config.externalLinksMode === 'in-app';
  const orientation = config.orientation || 'sensor';
  const customUa = escapeKotlinString((config.customUserAgent || '').trim());
  const safeAppName = escapeKotlinString(config.appName || 'App');

  const orientationCode =
    orientation === 'portrait'
      ? 'requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT'
      : orientation === 'landscape'
        ? 'requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE'
        : '// Auto sensor orientation';

  return `package ${config.packageId}

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.DownloadManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.JavascriptInterface
import android.webkit.MimeTypeMap
import android.webkit.PermissionRequest
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import androidx.webkit.WebViewAssetLoader
import java.io.File
import java.io.FileOutputStream

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private var swipeRefresh: SwipeRefreshLayout? = null
    private var splashOverlay: LinearLayout? = null
    private var splashDismissed = false

    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private var cameraImageUri: Uri? = null
    private var cameraVideoUri: Uri? = null
    private var pendingWebPermissionRequest: PermissionRequest? = null
    private var pendingGeoCallback: GeolocationPermissions.Callback? = null
    private var pendingGeoOrigin: String? = null

    private val fileChooserLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val callback = filePathCallback ?: return@registerForActivityResult
            var results: Array<Uri>? = null

            if (result.resultCode == Activity.RESULT_OK) {
                val data = result.data
                val clip = data?.clipData
                if (clip != null && clip.itemCount > 0) {
                    val uris = ArrayList<Uri>(clip.itemCount)
                    for (i in 0 until clip.itemCount) {
                        clip.getItemAt(i)?.uri?.let { uris.add(it) }
                    }
                    if (uris.isNotEmpty()) {
                        results = uris.toTypedArray()
                    }
                } else if (data?.data != null) {
                    results = arrayOf(data.data!!)
                } else if (cameraImageUri != null) {
                    results = arrayOf(cameraImageUri!!)
                } else if (cameraVideoUri != null) {
                    results = arrayOf(cameraVideoUri!!)
                }
            }

            filePathCallback = null
            cameraImageUri = null
            cameraVideoUri = null
            callback.onReceiveValue(results)
        }

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
            pendingWebPermissionRequest?.let { req ->
                val grantedResources = ArrayList<String>()
                for (resource in req.resources) {
                    when (resource) {
                        PermissionRequest.RESOURCE_VIDEO_CAPTURE -> {
                            if (grants[Manifest.permission.CAMERA] == true ||
                                hasPermission(Manifest.permission.CAMERA)
                            ) {
                                grantedResources.add(resource)
                            }
                        }
                        PermissionRequest.RESOURCE_AUDIO_CAPTURE -> {
                            if (grants[Manifest.permission.RECORD_AUDIO] == true ||
                                hasPermission(Manifest.permission.RECORD_AUDIO)
                            ) {
                                grantedResources.add(resource)
                            }
                        }
                        else -> grantedResources.add(resource)
                    }
                }
                if (grantedResources.isNotEmpty()) {
                    req.grant(grantedResources.toTypedArray())
                } else {
                    req.deny()
                }
                pendingWebPermissionRequest = null
            }

            pendingGeoCallback?.let { geoCb ->
                val ok = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                    grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true ||
                    hasPermission(Manifest.permission.ACCESS_FINE_LOCATION) ||
                    hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                geoCb.invoke(pendingGeoOrigin, ok, false)
                pendingGeoCallback = null
                pendingGeoOrigin = null
            }
        }

    private fun hasPermission(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val launchColor = Color.parseColor("${launchHex}")
        val fgColor = ContextCompat.getColor(this, R.color.launch_fg)
        val subColor = ContextCompat.getColor(this, R.color.launch_sub)

        window.setBackgroundDrawable(ColorDrawable(launchColor))
        ${orientationCode}
        ${keepScreenOn ? 'window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)' : '// Normal screen sleep behavior'}

        val fullscreenMode = ${config.fullscreen ? 'true' : 'false'}
        if (fullscreenMode) {
            WindowCompat.setDecorFitsSystemWindows(window, false)
            val controller = WindowInsetsControllerCompat(window, window.decorView)
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            enableEdgeToEdge()
            val controller = WindowInsetsControllerCompat(window, window.decorView)
            controller.isAppearanceLightStatusBars = ${!useLightStatusIcons ? 'true' : 'false'}
            controller.isAppearanceLightNavigationBars = ${!useLightStatusIcons ? 'true' : 'false'}
        }

        val rootLayout = FrameLayout(this).apply {
            setBackgroundColor(launchColor)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        webView = WebView(this).apply {
            setBackgroundColor(Color.WHITE)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val contentView: View = if (${pullToRefresh ? 'true' : 'false'}) {
            SwipeRefreshLayout(this).apply {
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
                setOnRefreshListener {
                    webView.reload()
                }
                addView(webView)
                swipeRefresh = this
            }
        } else {
            webView
        }

        rootLayout.addView(contentView)

        if (${enableSplash ? 'true' : 'false'}) {
            val splash = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setBackgroundColor(launchColor)
                setPadding(dp(32), dp(32), dp(32), dp(32))
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )

                val iconView = ImageView(context).apply {
                    setImageResource(R.mipmap.ic_launcher_round)
                    layoutParams = LinearLayout.LayoutParams(dp(88), dp(88)).apply {
                        bottomMargin = dp(18)
                    }
                }
                addView(iconView)

                val titleView = TextView(context).apply {
                    text = "${safeAppName}"
                    textSize = 20f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(fgColor)
                    gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        bottomMargin = dp(8)
                    }
                }
                addView(titleView)

                val subtitleView = TextView(context).apply {
                    text = "Loading experience..."
                    textSize = 13f
                    setTextColor(subColor)
                    gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        bottomMargin = dp(20)
                    }
                }
                addView(subtitleView)

                val spinner = ProgressBar(context).apply {
                    isIndeterminate = true
                    layoutParams = LinearLayout.LayoutParams(dp(26), dp(26))
                }
                addView(spinner)
            }
            splashOverlay = splash
            rootLayout.addView(splash)

            Handler(Looper.getMainLooper()).postDelayed({
                dismissSplashOverlay()
            }, 2800)
        }

        setContentView(rootLayout)

        if (!fullscreenMode) {
            ViewCompat.setOnApplyWindowInsetsListener(contentView) { view, windowInsets ->
                val insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
                view.setPadding(insets.left, insets.top, insets.right, insets.bottom)
                WindowInsetsCompat.CONSUMED
            }
        }

        // Mount assets at "/" so both relative (./app.js) and root-absolute (/assets/index.js) paths resolve!
        val assetLoader = WebViewAssetLoader.Builder()
            .addPathHandler("/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)

        webView.settings.apply {
            javaScriptEnabled = ${config.enableJavaScript ? 'true' : 'false'}
            domStorageEnabled = ${config.enableDomStorage ? 'true' : 'false'}
            databaseEnabled = true
            allowFileAccess = true
            allowContentAccess = true
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(false)
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            cacheMode = WebSettings.LOAD_DEFAULT
            setSupportZoom(${config.enableZoom ? 'true' : 'false'})
            builtInZoomControls = ${config.enableZoom ? 'true' : 'false'}
            displayZoomControls = false
            useWideViewPort = true
            loadWithOverviewMode = true
            ${customUa ? `userAgentString = "${customUa}"` : '// Default Android WebView User-Agent'}
        }

        if (${enableFileAccess ? 'true' : 'false'}) {
            webView.addJavascriptInterface(AndroidDownloadBridge(), "AndroidDownloader")

            webView.setDownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
                if (url.isNullOrBlank()) return@setDownloadListener
                val guessedName = URLUtil.guessFileName(url, contentDisposition, mimetype)
                when {
                    url.startsWith("blob:") -> {
                        val safeJsUrl = url.replace("\\\\", "\\\\\\\\").replace("'", "\\\\'")
                        val safeJsName = guessedName.replace("\\\\", "\\\\\\\\").replace("'", "\\\\'")
                        val safeJsMime = (mimetype ?: "application/octet-stream").replace("'", "\\\\'")
                        val js = """
                            (function() {
                              fetch('$safeJsUrl')
                                .then(function(r) { return r.blob(); })
                                .then(function(blob) {
                                  var reader = new FileReader();
                                  reader.onloadend = function() {
                                    if (window.AndroidDownloader) {
                                      window.AndroidDownloader.saveBase64File(reader.result, '$safeJsName', blob.type || '$safeJsMime');
                                    }
                                  };
                                  reader.readAsDataURL(blob);
                                })
                                .catch(function(err) {
                                  if (window.AndroidDownloader) {
                                    window.AndroidDownloader.onDownloadFailed(String(err));
                                  }
                                });
                            })();
                        """.trimIndent()
                        webView.evaluateJavascript(js, null)
                    }
                    url.startsWith("data:") -> {
                        saveBase64DataToDownloads(url, guessedName, mimetype ?: "application/octet-stream")
                    }
                    url.startsWith("http://") || url.startsWith("https://") -> {
                        try {
                            val req = DownloadManager.Request(Uri.parse(url)).apply {
                                setMimeType(mimetype)
                                CookieManager.getInstance().getCookie(url)?.let { addRequestHeader("Cookie", it) }
                                addRequestHeader("User-Agent", userAgent)
                                setTitle(guessedName)
                                setDescription("Downloading file...")
                                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, guessedName)
                            }
                            val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                            dm.enqueue(req)
                            Toast.makeText(this, "Downloading $guessedName...", Toast.LENGTH_SHORT).show()
                        } catch (e: Exception) {
                            Toast.makeText(this, "Download failed: \${e.message}", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                if (!${enableFileAccess ? 'true' : 'false'}) {
                    filePathCallback?.onReceiveValue(null)
                    return false
                }
                this@MainActivity.filePathCallback?.onReceiveValue(null)
                this@MainActivity.filePathCallback = filePathCallback

                val allowMultiple = fileChooserParams?.mode == FileChooserParams.MODE_OPEN_MULTIPLE
                val mimeTypes = resolveMimeTypes(fileChooserParams?.acceptTypes)

                val contentIntent = Intent(Intent.ACTION_GET_CONTENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                    if (allowMultiple) {
                        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                    }
                    if (mimeTypes.isNotEmpty() && !mimeTypes.contains("*/*")) {
                        putExtra(Intent.EXTRA_MIME_TYPES, mimeTypes.toTypedArray())
                    }
                }

                val extraIntents = ArrayList<Intent>()
                val wantsImage = mimeTypes.isEmpty() || mimeTypes.any { it.startsWith("image/") || it == "*/*" }
                val wantsVideo = mimeTypes.isEmpty() || mimeTypes.any { it.startsWith("video/") || it == "*/*" }

                if (hasPermission(Manifest.permission.CAMERA) && (fileChooserParams?.isCaptureEnabled == true || wantsImage || wantsVideo)) {
                    if (wantsImage) {
                        createCameraPhotoIntent()?.let { extraIntents.add(it) }
                    }
                    if (wantsVideo) {
                        createCameraVideoIntent()?.let { extraIntents.add(it) }
                    }
                }

                val chooser = Intent.createChooser(contentIntent, "Choose File").apply {
                    if (extraIntents.isNotEmpty()) {
                        putExtra(Intent.EXTRA_INITIAL_INTENTS, extraIntents.toTypedArray())
                    }
                }

                return try {
                    fileChooserLauncher.launch(chooser)
                    true
                } catch (_: Exception) {
                    this@MainActivity.filePathCallback = null
                    filePathCallback?.onReceiveValue(null)
                    false
                }
            }

            override fun onPermissionRequest(request: PermissionRequest?) {
                if (request == null) return
                runOnUiThread {
                    val needed = ArrayList<String>()
                    val immediate = ArrayList<String>()
                    for (res in request.resources) {
                        when (res) {
                            PermissionRequest.RESOURCE_VIDEO_CAPTURE -> {
                                if (hasPermission(Manifest.permission.CAMERA)) {
                                    immediate.add(res)
                                } else {
                                    needed.add(Manifest.permission.CAMERA)
                                }
                            }
                            PermissionRequest.RESOURCE_AUDIO_CAPTURE -> {
                                if (hasPermission(Manifest.permission.RECORD_AUDIO)) {
                                    immediate.add(res)
                                } else {
                                    needed.add(Manifest.permission.RECORD_AUDIO)
                                }
                            }
                            else -> immediate.add(res)
                        }
                    }

                    if (needed.isEmpty()) {
                        request.grant(request.resources)
                    } else {
                        pendingWebPermissionRequest = request
                        permissionLauncher.launch(needed.distinct().toTypedArray())
                    }
                }
            }

            override fun onGeolocationPermissionsShowPrompt(
                origin: String?,
                callback: GeolocationPermissions.Callback?
            ) {
                if (callback == null) return
                if (hasPermission(Manifest.permission.ACCESS_FINE_LOCATION) ||
                    hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                ) {
                    callback.invoke(origin, true, false)
                } else {
                    pendingGeoOrigin = origin
                    pendingGeoCallback = callback
                    permissionLauncher.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                        )
                    )
                }
            }
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView,
                request: WebResourceRequest
            ): WebResourceResponse? {
                val url = request.url
                var response = assetLoader.shouldInterceptRequest(url)

                if (response == null && url.host == "appassets.androidplatform.net") {
                    val reqPath = url.path ?: "/"
                    if (reqPath.startsWith("/assets/")) {
                        val stripped = url.buildUpon().path(reqPath.removePrefix("/assets")).build()
                        response = assetLoader.shouldInterceptRequest(stripped)
                    }
                    if (response == null && request.isForMainFrame) {
                        val fallbackIndex = url.buildUpon().path("/index.html").build()
                        response = assetLoader.shouldInterceptRequest(fallbackIndex)
                    }
                }

                if (response != null && url.host == "appassets.androidplatform.net") {
                    val fixedMime = guessWebMimeType((url.path ?: "").lowercase())
                    val headers = (response.responseHeaders ?: emptyMap()).toMutableMap()
                    headers["Access-Control-Allow-Origin"] = "*"
                    val mime = fixedMime ?: response.mimeType ?: "application/octet-stream"
                    val safeStatus = if (response.statusCode in 100..599) response.statusCode else 200
                    val safeReason = response.reasonPhrase?.takeIf { it.isNotBlank() } ?: "OK"
                    return WebResourceResponse(
                        mime,
                        response.encoding ?: "utf-8",
                        safeStatus,
                        safeReason,
                        headers,
                        response.data
                    )
                }
                return response
            }

            override fun onPageCommitVisible(view: WebView?, url: String?) {
                super.onPageCommitVisible(view, url)
                dismissSplashOverlay()
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                swipeRefresh?.isRefreshing = false
                dismissSplashOverlay()
            }

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                val url = request.url.toString()
                if (url.startsWith("https://appassets.androidplatform.net/") ||
                    url.startsWith("about:") ||
                    url.startsWith("blob:") ||
                    url.startsWith("data:")
                ) {
                    return false
                }
                if (url.startsWith("http://") || url.startsWith("https://")) {
                    if (${externalInApp ? 'true' : 'false'}) {
                        return false
                    }
                    return try {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        true
                    } catch (_: Exception) {
                        false
                    }
                }
                return try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    true
                } catch (_: Exception) {
                    true
                }
            }
        }

        ${config.enableBackNavigation ? `onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) {
                    webView.goBack()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })` : '// Back button exits activity directly'}

        webView.loadUrl("https://appassets.androidplatform.net/index.html")
    }

    private fun dismissSplashOverlay() {
        if (splashDismissed) return
        splashDismissed = true
        val splash = splashOverlay ?: return
        splash.animate()
            .alpha(0f)
            .setDuration(240)
            .withEndAction {
                splash.visibility = View.GONE
            }
            .start()
    }

    private fun resolveMimeTypes(acceptTypes: Array<String>?): List<String> {
        if (acceptTypes == null || acceptTypes.isEmpty()) return emptyList()
        val out = LinkedHashSet<String>()
        val mimeMap = MimeTypeMap.getSingleton()
        for (raw in acceptTypes) {
            for (token in raw.split(",")) {
                val t = token.trim().lowercase()
                if (t.isEmpty()) continue
                if (t.contains("/")) {
                    out.add(t)
                } else if (t.startsWith(".")) {
                    val ext = t.removePrefix(".")
                    val mapped = mimeMap.getMimeTypeFromExtension(ext) ?: fallbackExtensionMime(ext)
                    if (mapped != null) out.add(mapped)
                }
            }
        }
        return out.toList()
    }

    private fun fallbackExtensionMime(ext: String): String? = when (ext) {
        "pdf" -> "application/pdf"
        "zip" -> "application/zip"
        "json" -> "application/json"
        "csv" -> "text/csv"
        "txt" -> "text/plain"
        "doc" -> "application/msword"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "xls" -> "application/vnd.ms-excel"
        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "apk" -> "application/vnd.android.package-archive"
        else -> null
    }

    private fun guessWebMimeType(lowerPath: String): String? = when {
        lowerPath.endsWith(".html") || lowerPath.endsWith(".htm") -> "text/html"
        lowerPath.endsWith(".js") || lowerPath.endsWith(".mjs") || lowerPath.endsWith(".cjs") -> "application/javascript"
        lowerPath.endsWith(".css") -> "text/css"
        lowerPath.endsWith(".json") || lowerPath.endsWith(".map") || lowerPath.endsWith(".webmanifest") -> "application/json"
        lowerPath.endsWith(".svg") -> "image/svg+xml"
        lowerPath.endsWith(".png") -> "image/png"
        lowerPath.endsWith(".jpg") || lowerPath.endsWith(".jpeg") -> "image/jpeg"
        lowerPath.endsWith(".webp") -> "image/webp"
        lowerPath.endsWith(".gif") -> "image/gif"
        lowerPath.endsWith(".ico") -> "image/x-icon"
        lowerPath.endsWith(".woff") -> "font/woff"
        lowerPath.endsWith(".woff2") -> "font/woff2"
        lowerPath.endsWith(".ttf") -> "font/ttf"
        lowerPath.endsWith(".otf") -> "font/otf"
        lowerPath.endsWith(".mp3") -> "audio/mpeg"
        lowerPath.endsWith(".wav") -> "audio/wav"
        lowerPath.endsWith(".ogg") -> "audio/ogg"
        lowerPath.endsWith(".mp4") -> "video/mp4"
        lowerPath.endsWith(".webm") -> "video/webm"
        lowerPath.endsWith(".wasm") -> "application/wasm"
        lowerPath.endsWith(".pdf") -> "application/pdf"
        lowerPath.endsWith(".txt") -> "text/plain"
        lowerPath.endsWith(".xml") -> "application/xml"
        else -> null
    }

    private fun createCameraPhotoIntent(): Intent? {
        return try {
            val file = File.createTempFile("capture_", ".jpg", cacheDir)
            val uri = FileProvider.getUriForFile(this, "\${applicationContext.packageName}.fileprovider", file)
            cameraImageUri = uri
            Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                putExtra(MediaStore.EXTRA_OUTPUT, uri)
                addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun createCameraVideoIntent(): Intent? {
        return try {
            val file = File.createTempFile("video_", ".mp4", cacheDir)
            val uri = FileProvider.getUriForFile(this, "\${applicationContext.packageName}.fileprovider", file)
            cameraVideoUri = uri
            Intent(MediaStore.ACTION_VIDEO_CAPTURE).apply {
                putExtra(MediaStore.EXTRA_OUTPUT, uri)
                addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun saveBase64DataToDownloads(dataUrl: String, fileName: String, mimeType: String) {
        try {
            val commaIdx = dataUrl.indexOf(',')
            val cleanBase64 = if (commaIdx >= 0) dataUrl.substring(commaIdx + 1) else dataUrl
            val bytes = Base64.decode(cleanBase64, Base64.DEFAULT)
            val safeFileName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "download.bin" }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, safeFileName)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                }
                val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                }
            } else {
                @Suppress("DEPRECATION")
                val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                if (!dir.exists()) dir.mkdirs()
                val outFile = File(dir, safeFileName)
                FileOutputStream(outFile).use { it.write(bytes) }
            }

            runOnUiThread {
                Toast.makeText(this, "Saved to Downloads: $safeFileName", Toast.LENGTH_LONG).show()
            }
        } catch (e: Exception) {
            runOnUiThread {
                Toast.makeText(this, "Save failed: \${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    inner class AndroidDownloadBridge {
        @JavascriptInterface
        fun saveBase64File(dataUrl: String, fileName: String, mimeType: String) {
            saveBase64DataToDownloads(dataUrl, fileName, mimeType)
        }

        @JavascriptInterface
        fun onDownloadFailed(message: String) {
            runOnUiThread {
                Toast.makeText(this@MainActivity, "Download error: $message", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
`;
}

function normalizeUserKotlinCode(kotlinCode: string, targetPackageId: string): string {
  const trimmed = kotlinCode.trim();
  if (/^\s*package\s+[a-zA-Z0-9_.]+/m.test(trimmed)) {
    return trimmed.replace(/^\s*package\s+[a-zA-Z0-9_.]+/m, `package ${targetPackageId}`) + '\n';
  }
  return `package ${targetPackageId}\n\n${trimmed}\n`;
}

export function buildGeneratedAndroidProject(options: {
  mode: 'html-code' | 'html-file' | 'web-zip' | 'kotlin-code';
  config: AppBuildConfig;
  htmlContent?: string;
  webAssets?: ProjectFile[];
  kotlinCode?: string;
  customIconBuffer?: Buffer | null;
}): ProjectFile[] {
  const { mode, config, htmlContent, webAssets, kotlinCode, customIconBuffer } = options;
  const isCompose = mode === 'kotlin-code';
  const pkgPath = config.packageId.replace(/\./g, '/');

  const launchHex = normalizeHexColor(config.launchBackgroundColor, '#0B1120');
  const lightLaunchBg = isColorLight(launchHex);
  const statusBarStyle = config.statusBarStyle || 'auto';
  const lightStatusBarIcons =
    statusBarStyle === 'dark' ? true : statusBarStyle === 'light' ? false : lightLaunchBg;

  const enableFileAccess = config.enableFileAccess !== false;

  const files: ProjectFile[] = [];

  // 1. GitHub Actions Workflow
  files.push({
    path: '.github/workflows/build-apk.yml',
    content: Buffer.from(generateGithubWorkflowYaml(false), 'utf8'),
  });

  // 2. Gradle Root & Wrapper Properties
  const rootBuildGradle = isCompose
    ? `plugins {
    id("com.android.application") version "8.5.2" apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
}
`
    : `plugins {
    id("com.android.application") version "8.5.2" apply false
    id("org.jetbrains.kotlin.android") version "1.9.25" apply false
}
`;

  files.push({ path: 'build.gradle.kts', content: Buffer.from(rootBuildGradle, 'utf8') });

  const settingsGradle = `pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\\\.android.*")
                includeGroupByRegex("com\\\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "CloudApkApp"
include(":app")
`;
  files.push({ path: 'settings.gradle.kts', content: Buffer.from(settingsGradle, 'utf8') });

  const gradleProperties = `org.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8
android.useAndroidX=true
kotlin.code.style=official
android.nonTransitiveRClass=true
`;
  files.push({ path: 'gradle.properties', content: Buffer.from(gradleProperties, 'utf8') });

  const wrapperProps = `distributionBase=GRADLE_USER_HOME
distributionPath=wrapper/dists
distributionUrl=https\\://services.gradle.org/distributions/gradle-8.7-bin.zip
networkTimeout=10000
validateDistributionUrl=true
zipStoreBase=GRADLE_USER_HOME
zipStorePath=wrapper/dists
`;
  files.push({
    path: 'gradle/wrapper/gradle-wrapper.properties',
    content: Buffer.from(wrapperProps, 'utf8'),
  });

  // 3. App Module build.gradle.kts
  const appBuildGradle = isCompose
    ? `plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "${config.packageId}"
    compileSdk = 35

    defaultConfig {
        applicationId = "${config.packageId}"
        minSdk = 24
        targetSdk = 35
        versionCode = ${Math.max(1, Math.floor(config.versionCode || 1))}
        versionName = "${config.versionName.replace(/"/g, '')}"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation(platform("androidx.compose:compose-bom:2024.09.03"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
}
`
    : `plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "${config.packageId}"
    compileSdk = 35

    defaultConfig {
        applicationId = "${config.packageId}"
        minSdk = 24
        targetSdk = 35
        versionCode = ${Math.max(1, Math.floor(config.versionCode || 1))}
        versionName = "${config.versionName.replace(/"/g, '')}"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.9.2")
    implementation("androidx.webkit:webkit:1.11.0")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
}
`;

  files.push({ path: 'app/build.gradle.kts', content: Buffer.from(appBuildGradle, 'utf8') });
  files.push({ path: 'app/proguard-rules.pro', content: Buffer.from('# Proguard rules\n', 'utf8') });

  // 4. AndroidManifest.xml (with conditional permissions & FileProvider for uploads)
  const permissions: string[] = [];
  if (config.internetPermission) {
    permissions.push('    <uses-permission android:name="android.permission.INTERNET" />');
    permissions.push('    <uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />');
  }
  if (!isCompose && enableFileAccess) {
    permissions.push('    <uses-permission android:name="android.permission.READ_MEDIA_IMAGES" />');
    permissions.push('    <uses-permission android:name="android.permission.READ_MEDIA_VIDEO" />');
    permissions.push('    <uses-permission android:name="android.permission.READ_MEDIA_AUDIO" />');
    permissions.push('    <uses-permission android:name="android.permission.READ_EXTERNAL_STORAGE" android:maxSdkVersion="32" />');
    permissions.push('    <uses-permission android:name="android.permission.WRITE_EXTERNAL_STORAGE" android:maxSdkVersion="29" />');
  }
  if (!isCompose && config.cameraPermission) {
    permissions.push('    <uses-permission android:name="android.permission.CAMERA" />');
    permissions.push('    <uses-feature android:name="android.hardware.camera" android:required="false" />');
  }
  if (!isCompose && config.microphonePermission) {
    permissions.push('    <uses-permission android:name="android.permission.RECORD_AUDIO" />');
    permissions.push('    <uses-permission android:name="android.permission.MODIFY_AUDIO_SETTINGS" />');
  }
  if (!isCompose && config.locationPermission) {
    permissions.push('    <uses-permission android:name="android.permission.ACCESS_FINE_LOCATION" />');
    permissions.push('    <uses-permission android:name="android.permission.ACCESS_COARSE_LOCATION" />');
  }

  const permissionsBlock = permissions.length > 0 ? `${permissions.join('\n')}\n\n` : '';
  const providerBlock = !isCompose
    ? `
        <provider
            android:name="androidx.core.content.FileProvider"
            android:authorities="\${applicationId}.fileprovider"
            android:exported="false"
            android:grantUriPermissions="true">
            <meta-data
                android:name="android.support.FILE_PROVIDER_PATHS"
                android:resource="@xml/file_paths" />
        </provider>`
    : '';

  const manifestXml = `<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">

${permissionsBlock}    <application
        android:allowBackup="true"
        android:hardwareAccelerated="true"
        android:icon="@mipmap/ic_launcher"
        android:roundIcon="@mipmap/ic_launcher_round"
        android:label="@string/app_name"
        android:supportsRtl="true"
        android:theme="@style/Theme.CloudApkApp"
        android:usesCleartextTraffic="true">${providerBlock}
        <activity
            android:name=".MainActivity"
            android:configChanges="orientation|screenSize|screenLayout|keyboardHidden|uiMode"
            android:exported="true"
            android:windowSoftInputMode="adjustResize">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
    </application>

</manifest>
`;
  files.push({ path: 'app/src/main/AndroidManifest.xml', content: Buffer.from(manifestXml, 'utf8') });

  if (!isCompose) {
    const filePathsXml = `<?xml version="1.0" encoding="utf-8"?>
<paths>
    <cache-path name="shared_cache" path="." />
    <files-path name="shared_files" path="." />
    <external-cache-path name="external_cache" path="." />
    <external-files-path name="external_files" path="." />
</paths>
`;
    files.push({ path: 'app/src/main/res/xml/file_paths.xml', content: Buffer.from(filePathsXml, 'utf8') });
  }

  // 5. Resources (strings.xml, colors.xml, launch_screen.xml, themes.xml, values-v31/themes.xml, mipmap-* icons)
  const stringsXml = `<?xml version="1.0" encoding="utf-8"?>
<resources>
    <string name="app_name">${escapeXml(config.appName)}</string>
</resources>
`;
  files.push({ path: 'app/src/main/res/values/strings.xml', content: Buffer.from(stringsXml, 'utf8') });

  const colorsXml = `<?xml version="1.0" encoding="utf-8"?>
<resources>
    <color name="launch_bg">${launchHex}</color>
    <color name="launch_fg">${lightLaunchBg ? '#0F172A' : '#F8FAFC'}</color>
    <color name="launch_sub">${lightLaunchBg ? '#475569' : '#94A3B8'}</color>
</resources>
`;
  files.push({ path: 'app/src/main/res/values/colors.xml', content: Buffer.from(colorsXml, 'utf8') });

  const launchScreenDrawable = `<?xml version="1.0" encoding="utf-8"?>
<layer-list xmlns:android="http://schemas.android.com/apk/res/android">
    <item android:drawable="@color/launch_bg" />
    <item
        android:width="92dp"
        android:height="92dp"
        android:gravity="center"
        android:drawable="@mipmap/ic_launcher_round" />
</layer-list>
`;
  files.push({
    path: 'app/src/main/res/drawable/launch_screen.xml',
    content: Buffer.from(launchScreenDrawable, 'utf8'),
  });

  const parentTheme = isCompose
    ? 'android:Theme.Material.Light.NoActionBar'
    : 'Theme.AppCompat.DayNight.NoActionBar';

  const themesXml = `<?xml version="1.0" encoding="utf-8"?>
<resources>
    <style name="Theme.CloudApkApp" parent="${parentTheme}">
        <item name="android:windowBackground">@drawable/launch_screen</item>
        <item name="android:statusBarColor">@color/launch_bg</item>
        <item name="android:navigationBarColor">@color/launch_bg</item>
        <item name="android:windowLightStatusBar">${lightStatusBarIcons ? 'true' : 'false'}</item>
    </style>
</resources>
`;
  files.push({ path: 'app/src/main/res/values/themes.xml', content: Buffer.from(themesXml, 'utf8') });

  const themesV31Xml = `<?xml version="1.0" encoding="utf-8"?>
<resources>
    <style name="Theme.CloudApkApp" parent="${parentTheme}">
        <item name="android:windowBackground">@drawable/launch_screen</item>
        <item name="android:statusBarColor">@color/launch_bg</item>
        <item name="android:navigationBarColor">@color/launch_bg</item>
        <item name="android:windowLightStatusBar">${lightStatusBarIcons ? 'true' : 'false'}</item>
        <item name="android:windowSplashScreenBackground">@color/launch_bg</item>
        <item name="android:windowSplashScreenAnimatedIcon">@mipmap/ic_launcher_round</item>
        <item name="android:windowSplashScreenIconBackgroundColor">@color/launch_bg</item>
    </style>
</resources>
`;
  files.push({ path: 'app/src/main/res/values-v31/themes.xml', content: Buffer.from(themesV31Xml, 'utf8') });

  const mipmaps = generateAndroidMipmapIcons(customIconBuffer);
  for (const icon of mipmaps) {
    files.push({ path: icon.path, content: icon.content });
  }

  // 6. MainActivity.kt + Web Assets
  if (isCompose) {
    if (!kotlinCode || !kotlinCode.trim()) {
      throw new Error('MainActivity.kt source code cannot be empty.');
    }
    const normalizedKt = normalizeUserKotlinCode(kotlinCode, config.packageId);
    files.push({
      path: `app/src/main/java/${pkgPath}/MainActivity.kt`,
      content: Buffer.from(normalizedKt, 'utf8'),
    });
  } else {
    files.push({
      path: `app/src/main/java/${pkgPath}/MainActivity.kt`,
      content: Buffer.from(generateWebViewMainActivity(config), 'utf8'),
    });

    if (webAssets && webAssets.length > 0) {
      files.push(...webAssets);
    } else if (mode === 'web-zip') {
      throw new Error('No web assets were extracted from the uploaded ZIP.');
    } else {
      if (!htmlContent || !htmlContent.trim()) {
        throw new Error('HTML content cannot be empty.');
      }
      files.push({
        path: 'app/src/main/assets/index.html',
        content: Buffer.from(htmlContent, 'utf8'),
      });
    }
  }

  return files;
}
