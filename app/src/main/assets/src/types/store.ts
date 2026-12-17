export interface MirrorEntry {
  name: string;
  region: string;
  code: string;
  status: 'online' | 'degraded';
}

export interface ApplicationItem {
  id: number;
  slug: string;
  name: string;
  packageName: string;
  developerId: number | null;
  developerName: string;
  shortDescription: string;
  description: string;
  whatsNew: string;
  iconUrl: string;
  bannerUrl: string | null;
  primaryCategory: string;
  status: 'published' | 'pending' | 'unpublished' | 'rejected';
  isFeatured: boolean;
  isTrending: boolean;
  isEditorsChoice: boolean;
  isRecommended: boolean;
  isGame: boolean;
  ratingAvg: string;
  ratingCount: number;
  downloadCount: number;
  permissions: string[];
  latestVersion: string;
  minAndroid: string;
  releaseDate: string;
  updatedAt: string;
  createdAt: string;
  latestVersionId?: number | null;
  fileSizeLabel?: string | null;
  fileSizeBytes?: number;
  sha256Checksum?: string;
  fileAvailable?: boolean;
}

export interface AppVersionItem {
  id: number;
  appId: number;
  versionName: string;
  versionCode: number;
  fileSizeBytes: number;
  fileSizeLabel: string;
  minAndroid: string;
  sha256Checksum: string;
  storagePath: string;
  fileAvailable: boolean;
  mirrors: MirrorEntry[];
  scanStatus: 'passed' | 'flagged' | 'unscanned';
  scanReport: string;
  releaseNotes: string;
  releaseDate: string;
  isLatest: boolean;
}

export interface CategoryItem {
  id: number;
  slug: string;
  name: string;
  description: string;
  iconName: string;
  sortOrder: number;
  appCount?: number;
}

export interface ScreenshotItem {
  id: number;
  appId: number;
  imageUrl: string;
  caption: string;
  sortOrder: number;
}

export interface ReviewItem {
  id: number;
  appId: number;
  userId: number;
  rating: number;
  title: string;
  body: string;
  reportedCount: number;
  createdAt: string;
  updatedAt: string;
  authorName: string | null;
  authorAvatar: string | null;
}

export interface DeveloperItem {
  id: number;
  userId: number;
  studioName: string;
  website: string;
  supportEmail: string;
  bio: string;
  avatarUrl?: string | null;
  verified: boolean;
  status: string;
  createdAt: string;
}

export interface BannerItem {
  id: number;
  appId: number;
  placement: string;
  title: string;
  subtitle: string;
  bannerUrl: string;
  active?: boolean;
  appSlug: string;
  appName: string;
  appIcon?: string;
  developerName: string;
  latestVersion: string;
  ratingAvg: string;
  downloadCount: number;
  primaryCategory: string;
  latestVersionId?: number | null;
  fileSizeLabel?: string | null;
  fileSizeBytes?: number;
  sha256Checksum?: string;
  fileAvailable?: boolean;
}

export interface NotificationItem {
  id: number;
  userId: number | null;
  type: string;
  title: string;
  message: string;
  appId: number | null;
  isRead: boolean;
  createdAt: string;
}

export interface UserSessionData {
  user: {
    id: number;
    uid: string;
    email: string;
    role: 'user' | 'developer' | 'admin';
    isBlocked: boolean;
    emailVerified: boolean;
  };
  profile: {
    id: number;
    userId: number;
    displayName: string;
    avatarUrl: string | null;
    bio: string;
    themePreference: 'dark' | 'light';
  } | null;
  developer: DeveloperItem | null;
  unreadNotifications: number;
}

export interface CategoryShelf {
  id: number;
  slug: string;
  name: string;
  apps: ApplicationItem[];
}

export interface HomeDataPayload {
  heroBannerEnabled?: boolean;
  banners: BannerItem[];
  announcements: NotificationItem[];
  trending: ApplicationItem[];
  popularGames: ApplicationItem[];
  featured: ApplicationItem[];
  recentlyUpdated: ApplicationItem[];
  newReleases: ApplicationItem[];
  topDownloaded: ApplicationItem[];
  recommended: ApplicationItem[];
  editorsChoice: ApplicationItem[];
  recentlyAdded: ApplicationItem[];
  categories: CategoryItem[];
  categoryShelves?: CategoryShelf[];
}
