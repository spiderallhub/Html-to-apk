import AdmZip from 'adm-zip';
import crypto from 'crypto';
import fs from 'fs';
import path from 'path';
import {
  generateGithubWorkflowYaml,
  validatePackageId,
  type ProjectFile,
} from './androidTemplate.ts';
import { generateAndroidMipmapIcons } from './iconGenerator.ts';

export type StudioLanguage = 'kotlin' | 'java';

export interface StudioProjectMeta {
  id: string;
  name: string;
  packageId: string;
  minSdk: number;
  language: StudioLanguage;
  versionName: string;
  versionCode: number;
  createdAt: string;
  updatedAt: string;
  lastBuildId?: string | null;
}

export interface StudioTreeNode {
  name: string;
  path: string;
  type: 'folder' | 'file';
  size?: number;
  children?: StudioTreeNode[];
}

const DATA_DIR = path.resolve(process.cwd(), 'data');
const STUDIO_DIR = path.join(DATA_DIR, 'studio-projects');
const INDEX_PATH = path.join(STUDIO_DIR, 'projects.json');

function ensureStudioRoot(): void {
  if (!fs.existsSync(DATA_DIR)) {
    fs.mkdirSync(DATA_DIR, { recursive: true });
  }
  if (!fs.existsSync(STUDIO_DIR)) {
    fs.mkdirSync(STUDIO_DIR, { recursive: true });
  }
  if (!fs.existsSync(INDEX_PATH)) {
    fs.writeFileSync(INDEX_PATH, JSON.stringify([], null, 2), 'utf8');
  }
}

function getSafeProjectRoot(projectId: string): string {
  if (!/^stp_[a-zA-Z0-9_-]{4,32}$/.test(projectId)) {
    throw new Error('Invalid Studio project ID.');
  }
  ensureStudioRoot();
  const root = path.resolve(STUDIO_DIR, projectId);
  if (!root.startsWith(STUDIO_DIR + path.sep)) {
    throw new Error('Invalid project path.');
  }
  return root;
}

export function sanitizeRelativeStudioPath(rawPath: string): string {
  if (!rawPath || rawPath.includes('\0')) {
    throw new Error('Invalid file or folder path.');
  }
  const normalized = path.posix
    .normalize(rawPath.replace(/\\/g, '/'))
    .replace(/^\/+/, '')
    .replace(/\/+$/, '');
  if (
    !normalized ||
    normalized === '.' ||
    normalized.startsWith('..') ||
    normalized.includes('/../') ||
    normalized === '.git' ||
    normalized.startsWith('.git/')
  ) {
    throw new Error('Unsafe relative path is not allowed.');
  }
  return normalized;
}

function resolveInsideProject(projectId: string, relPath: string): { root: string; target: string; cleanRel: string } {
  const root = getSafeProjectRoot(projectId);
  if (!fs.existsSync(root)) {
    throw new Error('Studio project does not exist.');
  }
  const cleanRel = sanitizeRelativeStudioPath(relPath);
  const target = path.resolve(root, cleanRel);
  if (target !== root && !target.startsWith(root + path.sep)) {
    throw new Error('Path traversal outside project directory is blocked.');
  }
  return { root, target, cleanRel };
}

function escapeXml(value: string): string {
  return value
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, "\\'");
}

export function listStudioProjects(): StudioProjectMeta[] {
  ensureStudioRoot();
  try {
    const raw = fs.readFileSync(INDEX_PATH, 'utf8');
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed) ? (parsed as StudioProjectMeta[]) : [];
  } catch {
    return [];
  }
}

function writeStudioIndex(projects: StudioProjectMeta[]): void {
  ensureStudioRoot();
  fs.writeFileSync(INDEX_PATH, JSON.stringify(projects, null, 2), 'utf8');
}

export function getStudioProject(projectId: string): StudioProjectMeta | null {
  return listStudioProjects().find((p) => p.id === projectId) || null;
}

export function updateStudioProjectMeta(
  projectId: string,
  patch: Partial<Pick<StudioProjectMeta, 'name' | 'lastBuildId'>>
): StudioProjectMeta | null {
  const projects = listStudioProjects();
  const idx = projects.findIndex((p) => p.id === projectId);
  if (idx < 0) return null;
  const updated: StudioProjectMeta = {
    ...projects[idx],
    ...patch,
    updatedAt: new Date().toISOString(),
  };
  projects[idx] = updated;
  writeStudioIndex(projects);
  return updated;
}

export function deleteStudioProject(projectId: string): boolean {
  const root = getSafeProjectRoot(projectId);
  const projects = listStudioProjects();
  const filtered = projects.filter((p) => p.id !== projectId);
  if (filtered.length === projects.length) return false;
  writeStudioIndex(filtered);
  if (fs.existsSync(root)) {
    fs.rmSync(root, { recursive: true, force: true });
  }
  return true;
}

export function createStudioProject(input: {
  name: string;
  packageId: string;
  minSdk: number;
  language: StudioLanguage;
}): StudioProjectMeta {
  const name = input.name.trim();
  if (!name) {
    throw new Error('Project App Name is required.');
  }
  const packageId = input.packageId.trim().toLowerCase();
  const pkgErr = validatePackageId(packageId);
  if (pkgErr) {
    throw new Error(pkgErr);
  }
  const minSdk = Math.min(35, Math.max(21, Math.floor(Number(input.minSdk) || 24)));
  const language: StudioLanguage = input.language === 'java' ? 'java' : 'kotlin';

  const id = `stp_${crypto.randomBytes(4).toString('hex')}`;
  const root = getSafeProjectRoot(id);
  fs.mkdirSync(root, { recursive: true });

  const pkgPath = packageId.replace(/\./g, '/');
  const starterFiles: Array<{ rel: string; content: string | Buffer }> = [];

  starterFiles.push({
    rel: 'settings.gradle.kts',
    content: `pluginManagement {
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

rootProject.name = "${name.replace(/"/g, '')}"
include(":app")
`,
  });

  starterFiles.push({
    rel: 'build.gradle.kts',
    content: `plugins {
    id("com.android.application") version "8.5.2" apply false
    id("org.jetbrains.kotlin.android") version "1.9.25" apply false
}
`,
  });

  starterFiles.push({
    rel: 'gradle.properties',
    content: `org.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8
android.useAndroidX=true
kotlin.code.style=official
android.nonTransitiveRClass=true
`,
  });

  starterFiles.push({
    rel: 'gradle/wrapper/gradle-wrapper.properties',
    content: `distributionBase=GRADLE_USER_HOME
distributionPath=wrapper/dists
distributionUrl=https\\://services.gradle.org/distributions/gradle-8.7-bin.zip
networkTimeout=10000
validateDistributionUrl=true
zipStoreBase=GRADLE_USER_HOME
zipStorePath=wrapper/dists
`,
  });

  starterFiles.push({
    rel: 'app/build.gradle.kts',
    content: `plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "${packageId}"
    compileSdk = 35

    defaultConfig {
        applicationId = "${packageId}"
        minSdk = ${minSdk}
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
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
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.activity:activity-ktx:1.9.2")
}
`,
  });

  starterFiles.push({
    rel: 'app/proguard-rules.pro',
    content: `# Add project specific ProGuard rules here.\n`,
  });

  starterFiles.push({
    rel: 'app/src/main/AndroidManifest.xml',
    content: `<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">

    <uses-permission android:name="android.permission.INTERNET" />

    <application
        android:allowBackup="true"
        android:icon="@mipmap/ic_launcher"
        android:roundIcon="@mipmap/ic_launcher_round"
        android:label="@string/app_name"
        android:supportsRtl="true"
        android:theme="@style/Theme.CloudStudioApp">
        <activity
            android:name=".MainActivity"
            android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
    </application>

</manifest>
`,
  });

  if (language === 'kotlin') {
    starterFiles.push({
      rel: `app/src/main/java/${pkgPath}/MainActivity.kt`,
      content: `package ${packageId}

import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private var tapCount = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val titleText = findViewById<TextView>(R.id.statusText)
        val actionButton = findViewById<Button>(R.id.actionButton)

        actionButton.setOnClickListener {
            tapCount++
            titleText.text = "Built with Cloud Android Studio\\nTaps: $tapCount"
        }
    }
}
`,
    });
  } else {
    starterFiles.push({
      rel: `app/src/main/java/${pkgPath}/MainActivity.java`,
      content: `package ${packageId};

import android.os.Bundle;
import android.widget.Button;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;

public class MainActivity extends AppCompatActivity {

    private int tapCount = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        TextView statusText = findViewById(R.id.statusText);
        Button actionButton = findViewById(R.id.actionButton);

        actionButton.setOnClickListener(v -> {
            tapCount++;
            statusText.setText("Built with Cloud Android Studio\\nTaps: " + tapCount);
        });
    }
}
`,
    });
  }

  starterFiles.push({
    rel: 'app/src/main/res/layout/activity_main.xml',
    content: `<?xml version="1.0" encoding="utf-8"?>
<LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
    android:layout_width="match_parent"
    android:layout_height="match_parent"
    android:background="@color/studio_bg"
    android:gravity="center"
    android:orientation="vertical"
    android:padding="28dp">

    <TextView
        android:id="@+id/appHeadline"
        android:layout_width="wrap_content"
        android:layout_height="wrap_content"
        android:text="@string/app_name"
        android:textColor="#FFFFFF"
        android:textSize="26sp"
        android:textStyle="bold" />

    <TextView
        android:id="@+id/statusText"
        android:layout_width="wrap_content"
        android:layout_height="wrap_content"
        android:layout_marginTop="12dp"
        android:gravity="center"
        android:text="Native Android Project Ready"
        android:textColor="#94A3B8"
        android:textSize="15sp" />

    <Button
        android:id="@+id/actionButton"
        android:layout_width="wrap_content"
        android:layout_height="wrap_content"
        android:layout_marginTop="24dp"
        android:backgroundTint="#10B981"
        android:paddingHorizontal="24dp"
        android:paddingVertical="12dp"
        android:text="Run Action"
        android:textColor="#052E16" />

</LinearLayout>
`,
  });

  starterFiles.push({
    rel: 'app/src/main/res/values/strings.xml',
    content: `<?xml version="1.0" encoding="utf-8"?>
<resources>
    <string name="app_name">${escapeXml(name)}</string>
</resources>
`,
  });

  starterFiles.push({
    rel: 'app/src/main/res/values/colors.xml',
    content: `<?xml version="1.0" encoding="utf-8"?>
<resources>
    <color name="studio_bg">#0B1120</color>
    <color name="studio_accent">#10B981</color>
</resources>
`,
  });

  starterFiles.push({
    rel: 'app/src/main/res/drawable/launch_screen.xml',
    content: `<?xml version="1.0" encoding="utf-8"?>
<layer-list xmlns:android="http://schemas.android.com/apk/res/android">
    <item android:drawable="@color/studio_bg" />
    <item
        android:width="92dp"
        android:height="92dp"
        android:gravity="center"
        android:drawable="@mipmap/ic_launcher_round" />
</layer-list>
`,
  });

  starterFiles.push({
    rel: 'app/src/main/res/values/themes.xml',
    content: `<?xml version="1.0" encoding="utf-8"?>
<resources>
    <style name="Theme.CloudStudioApp" parent="Theme.Material3.DayNight.NoActionBar">
        <item name="android:windowBackground">@drawable/launch_screen</item>
        <item name="android:statusBarColor">@color/studio_bg</item>
        <item name="android:navigationBarColor">@color/studio_bg</item>
    </style>
</resources>
`,
  });

  starterFiles.push({
    rel: 'app/src/main/res/values-v31/themes.xml',
    content: `<?xml version="1.0" encoding="utf-8"?>
<resources>
    <style name="Theme.CloudStudioApp" parent="Theme.Material3.DayNight.NoActionBar">
        <item name="android:windowBackground">@drawable/launch_screen</item>
        <item name="android:statusBarColor">@color/studio_bg</item>
        <item name="android:navigationBarColor">@color/studio_bg</item>
        <item name="android:windowSplashScreenBackground">@color/studio_bg</item>
        <item name="android:windowSplashScreenAnimatedIcon">@mipmap/ic_launcher_round</item>
        <item name="android:windowSplashScreenIconBackgroundColor">@color/studio_bg</item>
    </style>
</resources>
`,
  });

  const mipmaps = generateAndroidMipmapIcons(null);
  for (const icon of mipmaps) {
    starterFiles.push({ rel: icon.path, content: icon.content });
  }

  for (const file of starterFiles) {
    const dest = path.resolve(root, file.rel);
    fs.mkdirSync(path.dirname(dest), { recursive: true });
    fs.writeFileSync(dest, file.content);
  }

  const now = new Date().toISOString();
  const meta: StudioProjectMeta = {
    id,
    name,
    packageId,
    minSdk,
    language,
    versionName: '1.0.0',
    versionCode: 1,
    createdAt: now,
    updatedAt: now,
    lastBuildId: null,
  };

  const existing = listStudioProjects();
  existing.unshift(meta);
  writeStudioIndex(existing);

  return meta;
}

function buildTreeRecursive(absDir: string, relPrefix: string): StudioTreeNode[] {
  const entries = fs.readdirSync(absDir, { withFileTypes: true });
  const folders: StudioTreeNode[] = [];
  const files: StudioTreeNode[] = [];

  for (const entry of entries) {
    if (entry.name === '.DS_Store' || entry.name === '.gitkeep') continue;
    const rel = relPrefix ? `${relPrefix}/${entry.name}` : entry.name;
    const abs = path.join(absDir, entry.name);
    if (entry.isDirectory()) {
      folders.push({
        name: entry.name,
        path: rel,
        type: 'folder',
        children: buildTreeRecursive(abs, rel),
      });
    } else if (entry.isFile()) {
      const stat = fs.statSync(abs);
      files.push({
        name: entry.name,
        path: rel,
        type: 'file',
        size: stat.size,
      });
    }
  }

  folders.sort((a, b) => a.name.localeCompare(b.name));
  files.sort((a, b) => a.name.localeCompare(b.name));
  return [...folders, ...files];
}

function countTreeFiles(nodes: StudioTreeNode[]): number {
  let count = 0;
  for (const n of nodes) {
    if (n.type === 'file') count++;
    else if (n.children) count += countTreeFiles(n.children);
  }
  return count;
}

export function listStudioTree(projectId: string): { tree: StudioTreeNode[]; fileCount: number } {
  const root = getSafeProjectRoot(projectId);
  if (!fs.existsSync(root)) {
    throw new Error('Studio project not found.');
  }
  const tree = buildTreeRecursive(root, '');
  return { tree, fileCount: countTreeFiles(tree) };
}

const BINARY_EXTENSIONS = new Set([
  '.png', '.jpg', '.jpeg', '.webp', '.gif', '.ico', '.bmp',
  '.mp3', '.wav', '.ogg', '.mp4', '.webm', '.ttf', '.otf', '.woff', '.woff2',
  '.jar', '.keystore', '.jks', '.apk', '.aab', '.zip', '.so', '.pdf',
]);

export function readStudioFile(
  projectId: string,
  relPath: string
): { path: string; content: string; isBinary: boolean; size: number } {
  const { target, cleanRel } = resolveInsideProject(projectId, relPath);
  if (!fs.existsSync(target) || !fs.statSync(target).isFile()) {
    throw new Error(`File not found: ${cleanRel}`);
  }
  const buf = fs.readFileSync(target);
  const ext = path.posix.extname(cleanRel).toLowerCase();
  const isBinary = BINARY_EXTENSIONS.has(ext) || buf.includes(0);
  return {
    path: cleanRel,
    content: isBinary ? `[Binary file · ${buf.length} bytes]` : buf.toString('utf8'),
    isBinary,
    size: buf.length,
  };
}

export function writeStudioFile(projectId: string, relPath: string, content: string | Buffer): string {
  const { target, cleanRel } = resolveInsideProject(projectId, relPath);
  fs.mkdirSync(path.dirname(target), { recursive: true });
  fs.writeFileSync(target, content);
  updateStudioProjectMeta(projectId, {});
  return cleanRel;
}

export function createStudioFolder(projectId: string, relPath: string): string {
  const { target, cleanRel } = resolveInsideProject(projectId, relPath);
  fs.mkdirSync(target, { recursive: true });
  updateStudioProjectMeta(projectId, {});
  return cleanRel;
}

export function renameStudioEntry(projectId: string, oldRelPath: string, newRelPath: string): string {
  const src = resolveInsideProject(projectId, oldRelPath);
  const dst = resolveInsideProject(projectId, newRelPath);
  if (!fs.existsSync(src.target)) {
    throw new Error(`Source not found: ${src.cleanRel}`);
  }
  if (fs.existsSync(dst.target)) {
    throw new Error(`Target already exists: ${dst.cleanRel}`);
  }
  fs.mkdirSync(path.dirname(dst.target), { recursive: true });
  fs.renameSync(src.target, dst.target);
  updateStudioProjectMeta(projectId, {});
  return dst.cleanRel;
}

export function deleteStudioEntry(projectId: string, relPath: string): void {
  const { target, cleanRel } = resolveInsideProject(projectId, relPath);
  if (!fs.existsSync(target)) {
    throw new Error(`Path not found: ${cleanRel}`);
  }
  fs.rmSync(target, { recursive: true, force: true });
  updateStudioProjectMeta(projectId, {});
}

export function importStudioFiles(
  projectId: string,
  targetDir: string,
  files: Array<{ originalname: string; buffer: Buffer }>
): number {
  const root = getSafeProjectRoot(projectId);
  if (!fs.existsSync(root)) {
    throw new Error('Studio project not found.');
  }
  if (!files || files.length === 0) {
    throw new Error('No files were uploaded.');
  }

  let baseRel = '';
  if (targetDir && targetDir.trim()) {
    baseRel = sanitizeRelativeStudioPath(targetDir);
  }

  let imported = 0;

  for (const file of files) {
    if (/\.zip$/i.test(file.originalname)) {
      const zip = new AdmZip(file.buffer);
      for (const entry of zip.getEntries()) {
        if (entry.isDirectory) continue;
        const cleanEntry = entry.entryName.replace(/\\/g, '/').replace(/^\/+/, '');
        if (!cleanEntry || cleanEntry.includes('..') || cleanEntry.startsWith('__MACOSX/')) continue;
        const joinedRel = baseRel ? `${baseRel}/${cleanEntry}` : cleanEntry;
        const { target } = resolveInsideProject(projectId, joinedRel);
        fs.mkdirSync(path.dirname(target), { recursive: true });
        fs.writeFileSync(target, entry.getData());
        imported++;
      }
    } else {
      const safeName = path.posix.basename(file.originalname.replace(/\\/g, '/'));
      if (!safeName || safeName === '.' || safeName === '..') continue;
      const joinedRel = baseRel ? `${baseRel}/${safeName}` : safeName;
      const { target } = resolveInsideProject(projectId, joinedRel);
      fs.mkdirSync(path.dirname(target), { recursive: true });
      fs.writeFileSync(target, file.buffer);
      imported++;
    }
  }

  updateStudioProjectMeta(projectId, {});
  return imported;
}

function collectAllProjectFiles(absDir: string, relPrefix: string, out: ProjectFile[]): void {
  const entries = fs.readdirSync(absDir, { withFileTypes: true });
  for (const entry of entries) {
    if (
      entry.name === '.DS_Store' ||
      entry.name === '.gitkeep' ||
      entry.name === 'local.properties' ||
      entry.name === '.gradle' ||
      entry.name === 'build' ||
      entry.name === '.idea'
    ) {
      continue;
    }
    const rel = relPrefix ? `${relPrefix}/${entry.name}` : entry.name;
    const abs = path.join(absDir, entry.name);
    if (entry.isDirectory()) {
      collectAllProjectFiles(abs, rel, out);
    } else if (entry.isFile()) {
      const stat = fs.statSync(abs);
      out.push({
        path: rel,
        content: fs.readFileSync(abs),
        executable: entry.name === 'gradlew' || (stat.mode & 0o111) !== 0,
      });
    }
  }
}

export function exportStudioProjectForBuild(projectId: string): ProjectFile[] {
  const root = getSafeProjectRoot(projectId);
  if (!fs.existsSync(root)) {
    throw new Error('Studio project not found.');
  }
  const files: ProjectFile[] = [];
  collectAllProjectFiles(root, '', files);

  const withoutWorkflow = files.filter((f) => !f.path.startsWith('.github/workflows/'));
  withoutWorkflow.push({
    path: '.github/workflows/build-apk.yml',
    content: Buffer.from(generateGithubWorkflowYaml(true, null), 'utf8'),
  });

  return withoutWorkflow;
}

export function exportStudioProjectAsZip(projectId: string): Buffer {
  const root = getSafeProjectRoot(projectId);
  if (!fs.existsSync(root)) {
    throw new Error('Studio project not found.');
  }
  const files: ProjectFile[] = [];
  collectAllProjectFiles(root, '', files);
  const zip = new AdmZip();
  for (const f of files) {
    zip.addFile(f.path, f.content);
  }
  return zip.toBuffer();
}
