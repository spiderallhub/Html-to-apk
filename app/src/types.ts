export type InputMode = 'html-code' | 'html-file' | 'web-zip' | 'android-zip' | 'kotlin-code';

export type ScreenOrientationMode = 'sensor' | 'portrait' | 'landscape';
export type StatusBarStyle = 'auto' | 'light' | 'dark';
export type ExternalLinksMode = 'external' | 'in-app';

export interface AppConfig {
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
  enableSplashScreen: boolean;
  launchBackgroundColor: string;
  statusBarStyle: StatusBarStyle;
  orientation: ScreenOrientationMode;
  keepScreenOn: boolean;
  pullToRefresh: boolean;
  externalLinksMode: ExternalLinksMode;
  enableFileAccess: boolean;
  cameraPermission: boolean;
  microphonePermission: boolean;
  locationPermission: boolean;
  customUserAgent: string;
}

export interface GitHubUser {
  login: string;
  avatar_url: string;
  name: string | null;
  html_url: string;
}

export interface GitHubRepoInfo {
  name: string;
  full_name: string;
  html_url: string;
  default_branch: string;
  private: boolean;
  createdNow?: boolean;
}

export interface GitHubConnectionState {
  connected: boolean;
  source?: 'session' | 'env';
  sessionToken?: string;
  user?: GitHubUser;
  repo?: GitHubRepoInfo;
  owner?: string;
  scopesWarning?: string | null;
}


export interface BuildStepInfo {
  name: string;
  status: string;
  conclusion: string | null;
  number: number;
}

export interface BuildPollResult {
  stage: 'queued' | 'setup' | 'compiling' | 'uploading' | 'completed' | 'failed';
  runId: number | null;
  runNumber: number | null;
  runUrl: string | null;
  status: 'queued' | 'in_progress' | 'completed';
  conclusion: string | null;
  failedStep: string | null;
  failureDetails?: string | null;
  steps: BuildStepInfo[];
  startedAt: string | null;
  updatedAt: string | null;
}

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

export interface ZipInspectionResult {
  valid: boolean;
  fileCount?: number;
  summary?: string;
  filesPreview?: string[];
  error?: string;
}
