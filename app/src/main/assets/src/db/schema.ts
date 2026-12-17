import { relations } from 'drizzle-orm';
import {
  bigint,
  boolean,
  customType,
  index,
  integer,
  jsonb,
  numeric,
  pgTable,
  primaryKey,
  serial,
  text,
  timestamp,
  uniqueIndex,
} from 'drizzle-orm/pg-core';

const bytea = customType<{ data: Buffer; driverData: Buffer }>({
  dataType() {
    return 'bytea';
  },
});

export interface MirrorEntry {
  name: string;
  region: string;
  code: string;
  status: 'online' | 'degraded';
}

export const users = pgTable(
  'users',
  {
    id: serial('id').primaryKey(),
    uid: text('uid').notNull().unique(),
    email: text('email').notNull(),
    role: text('role').notNull().default('user'), // 'user' | 'developer' | 'admin'
    isBlocked: boolean('is_blocked').notNull().default(false),
    emailVerified: boolean('email_verified').notNull().default(false),
    createdAt: timestamp('created_at').defaultNow().notNull(),
    updatedAt: timestamp('updated_at').defaultNow().notNull(),
  },
  (t) => [uniqueIndex('users_uid_idx').on(t.uid), index('users_email_idx').on(t.email)],
);

export const profiles = pgTable('profiles', {
  id: serial('id').primaryKey(),
  userId: integer('user_id')
    .references(() => users.id, { onDelete: 'cascade' })
    .notNull()
    .unique(),
  displayName: text('display_name').notNull(),
  avatarUrl: text('avatar_url'),
  bio: text('bio').default(''),
  themePreference: text('theme_preference').notNull().default('dark'), // 'dark' | 'light'
  updatedAt: timestamp('updated_at').defaultNow().notNull(),
});

export const developers = pgTable(
  'developers',
  {
    id: serial('id').primaryKey(),
    userId: integer('user_id')
      .references(() => users.id, { onDelete: 'cascade' })
      .notNull()
      .unique(),
    studioName: text('studio_name').notNull(),
    website: text('website').default(''),
    supportEmail: text('support_email').notNull(),
    bio: text('bio').default(''),
    avatarUrl: text('avatar_url').default(''),
    verified: boolean('verified').notNull().default(false),
    status: text('status').notNull().default('pending'), // 'pending' | 'approved' | 'rejected'
    createdAt: timestamp('created_at').defaultNow().notNull(),
  },
  (t) => [index('developers_status_idx').on(t.status)],
);

export const categories = pgTable(
  'categories',
  {
    id: serial('id').primaryKey(),
    slug: text('slug').notNull().unique(),
    name: text('name').notNull(),
    description: text('description').notNull().default(''),
    iconName: text('icon_name').notNull().default('Grid'),
    sortOrder: integer('sort_order').notNull().default(0),
  },
  (t) => [uniqueIndex('categories_slug_idx').on(t.slug)],
);

export const applications = pgTable(
  'applications',
  {
    id: serial('id').primaryKey(),
    slug: text('slug').notNull().unique(),
    name: text('name').notNull(),
    packageName: text('package_name').notNull().unique(),
    developerId: integer('developer_id').references(() => developers.id, { onDelete: 'set null' }),
    developerName: text('developer_name').notNull(),
    shortDescription: text('short_description').notNull(),
    description: text('description').notNull(),
    whatsNew: text('whats_new').notNull().default(''),
    iconUrl: text('icon_url').notNull(),
    bannerUrl: text('banner_url'),
    primaryCategory: text('primary_category').notNull().default('Utilities'),
    status: text('status').notNull().default('pending'), // 'published' | 'pending' | 'unpublished' | 'rejected'
    isFeatured: boolean('is_featured').notNull().default(false),
    isTrending: boolean('is_trending').notNull().default(false),
    isEditorsChoice: boolean('is_editors_choice').notNull().default(false),
    isRecommended: boolean('is_recommended').notNull().default(false),
    isGame: boolean('is_game').notNull().default(false),
    ratingAvg: numeric('rating_avg', { precision: 3, scale: 2 }).notNull().default('0.00'),
    ratingCount: integer('rating_count').notNull().default(0),
    downloadCount: integer('download_count').notNull().default(0),
    permissions: jsonb('permissions').$type<string[]>().notNull().default([]),
    latestVersion: text('latest_version').notNull().default('1.0.0'),
    minAndroid: text('min_android').notNull().default('Android 8.0+'),
    releaseDate: timestamp('release_date').defaultNow().notNull(),
    updatedAt: timestamp('updated_at').defaultNow().notNull(),
    createdAt: timestamp('created_at').defaultNow().notNull(),
  },
  (t) => [
    uniqueIndex('applications_slug_idx').on(t.slug),
    uniqueIndex('applications_pkg_idx').on(t.packageName),
    index('applications_status_idx').on(t.status),
    index('applications_downloads_idx').on(t.downloadCount),
    index('applications_updated_idx').on(t.updatedAt),
  ],
);

export const appCategories = pgTable(
  'app_categories',
  {
    appId: integer('app_id')
      .references(() => applications.id, { onDelete: 'cascade' })
      .notNull(),
    categoryId: integer('category_id')
      .references(() => categories.id, { onDelete: 'cascade' })
      .notNull(),
  },
  (t) => [primaryKey({ columns: [t.appId, t.categoryId] })],
);

export const appVersions = pgTable(
  'app_versions',
  {
    id: serial('id').primaryKey(),
    appId: integer('app_id')
      .references(() => applications.id, { onDelete: 'cascade' })
      .notNull(),
    versionName: text('version_name').notNull(),
    versionCode: integer('version_code').notNull(),
    fileSizeBytes: bigint('file_size_bytes', { mode: 'number' }).notNull().default(0),
    fileSizeLabel: text('file_size_label').notNull().default('0 MB'),
    minAndroid: text('min_android').notNull().default('Android 8.0+'),
    sha256Checksum: text('sha256_checksum').notNull(),
    storagePath: text('storage_path').notNull(),
    fileAvailable: boolean('file_available').notNull().default(false),
    mirrors: jsonb('mirrors').$type<MirrorEntry[]>().notNull().default([]),
    scanStatus: text('scan_status').notNull().default('unscanned'), // 'passed' | 'flagged' | 'unscanned'
    scanReport: text('scan_report').notNull().default(''),
    releaseNotes: text('release_notes').notNull().default(''),
    releaseDate: timestamp('release_date').defaultNow().notNull(),
    isLatest: boolean('is_latest').notNull().default(false),
    createdAt: timestamp('created_at').defaultNow().notNull(),
  },
  (t) => [index('app_versions_app_idx').on(t.appId)],
);

export const screenshots = pgTable(
  'screenshots',
  {
    id: serial('id').primaryKey(),
    appId: integer('app_id')
      .references(() => applications.id, { onDelete: 'cascade' })
      .notNull(),
    imageUrl: text('image_url').notNull(),
    caption: text('caption').default(''),
    sortOrder: integer('sort_order').notNull().default(0),
  },
  (t) => [index('screenshots_app_idx').on(t.appId)],
);

export const downloads = pgTable(
  'downloads',
  {
    id: serial('id').primaryKey(),
    appId: integer('app_id')
      .references(() => applications.id, { onDelete: 'cascade' })
      .notNull(),
    versionId: integer('version_id')
      .references(() => appVersions.id, { onDelete: 'cascade' })
      .notNull(),
    userId: integer('user_id').references(() => users.id, { onDelete: 'set null' }),
    mirrorName: text('mirror_name').notNull().default('Primary Edge'),
    sha256Verified: boolean('sha256_verified').notNull().default(true),
    userAgent: text('user_agent').default(''),
    createdAt: timestamp('created_at').defaultNow().notNull(),
  },
  (t) => [
    index('downloads_app_idx').on(t.appId),
    index('downloads_user_idx').on(t.userId),
    index('downloads_created_idx').on(t.createdAt),
  ],
);

export const reviews = pgTable(
  'reviews',
  {
    id: serial('id').primaryKey(),
    appId: integer('app_id')
      .references(() => applications.id, { onDelete: 'cascade' })
      .notNull(),
    userId: integer('user_id')
      .references(() => users.id, { onDelete: 'cascade' })
      .notNull(),
    rating: integer('rating').notNull(),
    title: text('title').notNull().default(''),
    body: text('body').notNull(),
    reportedCount: integer('reported_count').notNull().default(0),
    status: text('status').notNull().default('visible'), // 'visible' | 'hidden'
    createdAt: timestamp('created_at').defaultNow().notNull(),
    updatedAt: timestamp('updated_at').defaultNow().notNull(),
  },
  (t) => [
    uniqueIndex('reviews_app_user_idx').on(t.appId, t.userId),
    index('reviews_app_idx').on(t.appId),
  ],
);

export const ratings = pgTable(
  'ratings',
  {
    id: serial('id').primaryKey(),
    appId: integer('app_id')
      .references(() => applications.id, { onDelete: 'cascade' })
      .notNull(),
    userId: integer('user_id')
      .references(() => users.id, { onDelete: 'cascade' })
      .notNull(),
    score: integer('score').notNull(),
    updatedAt: timestamp('updated_at').defaultNow().notNull(),
  },
  (t) => [uniqueIndex('ratings_app_user_idx').on(t.appId, t.userId)],
);

export const wishlists = pgTable(
  'wishlists',
  {
    id: serial('id').primaryKey(),
    userId: integer('user_id')
      .references(() => users.id, { onDelete: 'cascade' })
      .notNull(),
    appId: integer('app_id')
      .references(() => applications.id, { onDelete: 'cascade' })
      .notNull(),
    listType: text('list_type').notNull().default('saved'), // 'saved' | 'wishlist'
    createdAt: timestamp('created_at').defaultNow().notNull(),
  },
  (t) => [uniqueIndex('wishlists_user_app_type_idx').on(t.userId, t.appId, t.listType)],
);

export const notifications = pgTable(
  'notifications',
  {
    id: serial('id').primaryKey(),
    userId: integer('user_id').references(() => users.id, { onDelete: 'cascade' }), // null = global announcement
    type: text('type').notNull(), // 'new_app' | 'app_update' | 'download' | 'announcement' | 'saved_alert'
    title: text('title').notNull(),
    message: text('message').notNull(),
    appId: integer('app_id').references(() => applications.id, { onDelete: 'set null' }),
    isRead: boolean('is_read').notNull().default(false),
    createdAt: timestamp('created_at').defaultNow().notNull(),
  },
  (t) => [index('notifications_user_idx').on(t.userId)],
);

export const adminLogs = pgTable(
  'admin_logs',
  {
    id: serial('id').primaryKey(),
    adminUserId: integer('admin_user_id')
      .references(() => users.id, { onDelete: 'set null' }),
    action: text('action').notNull(),
    targetType: text('target_type').notNull(),
    targetId: text('target_id').notNull().default(''),
    details: text('details').notNull().default(''),
    createdAt: timestamp('created_at').defaultNow().notNull(),
  },
  (t) => [index('admin_logs_created_idx').on(t.createdAt)],
);

export const featuredApps = pgTable('featured_apps', {
  id: serial('id').primaryKey(),
  appId: integer('app_id')
    .references(() => applications.id, { onDelete: 'cascade' })
    .notNull(),
  placement: text('placement').notNull().default('hero'), // 'hero' | 'spotlight' | 'editors'
  title: text('title').notNull(),
  subtitle: text('subtitle').notNull().default(''),
  bannerUrl: text('banner_url').notNull(),
  sortOrder: integer('sort_order').notNull().default(0),
  active: boolean('active').notNull().default(true),
  createdAt: timestamp('created_at').defaultNow().notNull(),
});

export const searchHistory = pgTable(
  'search_history',
  {
    id: serial('id').primaryKey(),
    userId: integer('user_id').references(() => users.id, { onDelete: 'cascade' }),
    query: text('query').notNull(),
    resultCount: integer('result_count').notNull().default(0),
    createdAt: timestamp('created_at').defaultNow().notNull(),
  },
  (t) => [index('search_history_query_idx').on(t.query)],
);

export const contactMessages = pgTable('contact_messages', {
  id: serial('id').primaryKey(),
  name: text('name').notNull(),
  email: text('email').notNull(),
  subject: text('subject').notNull(),
  message: text('message').notNull(),
  createdAt: timestamp('created_at').defaultNow().notNull(),
});

export const storeSettings = pgTable('store_settings', {
  key: text('key').primaryKey(),
  value: text('value').notNull(),
  updatedAt: timestamp('updated_at').defaultNow().notNull(),
});

export const apkFileChunks = pgTable(
  'apk_file_chunks',
  {
    id: serial('id').primaryKey(),
    versionId: integer('version_id')
      .references(() => appVersions.id, { onDelete: 'cascade' })
      .notNull(),
    chunkIndex: integer('chunk_index').notNull(),
    data: bytea('data').notNull(),
  },
  (t) => [uniqueIndex('apk_file_chunks_ver_idx').on(t.versionId, t.chunkIndex)],
);

export const mediaFiles = pgTable(
  'media_files',
  {
    id: serial('id').primaryKey(),
    filename: text('filename').notNull().unique(),
    mimeType: text('mime_type').notNull(),
    sizeBytes: integer('size_bytes').notNull(),
    data: bytea('data').notNull(),
    createdAt: timestamp('created_at').defaultNow().notNull(),
  },
  (t) => [uniqueIndex('media_files_filename_idx').on(t.filename)],
);

export const usersRelations = relations(users, ({ one, many }) => ({
  profile: one(profiles, { fields: [users.id], references: [profiles.userId] }),
  developer: one(developers, { fields: [users.id], references: [developers.userId] }),
  reviews: many(reviews),
  wishlists: many(wishlists),
  downloads: many(downloads),
  notifications: many(notifications),
}));

export const applicationsRelations = relations(applications, ({ one, many }) => ({
  developer: one(developers, { fields: [applications.developerId], references: [developers.id] }),
  versions: many(appVersions),
  screenshots: many(screenshots),
  reviews: many(reviews),
  appCategories: many(appCategories),
}));

export const appVersionsRelations = relations(appVersions, ({ one }) => ({
  application: one(applications, { fields: [appVersions.appId], references: [applications.id] }),
}));

export const appCategoriesRelations = relations(appCategories, ({ one }) => ({
  application: one(applications, { fields: [appCategories.appId], references: [applications.id] }),
  category: one(categories, { fields: [appCategories.categoryId], references: [categories.id] }),
}));

export const reviewsRelations = relations(reviews, ({ one }) => ({
  application: one(applications, { fields: [reviews.appId], references: [applications.id] }),
  author: one(users, { fields: [reviews.userId], references: [users.id] }),
}));
