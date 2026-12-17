import { count } from 'drizzle-orm';
import { db } from './index.ts';
import {
  appCategories,
  applications,
  appVersions,
  categories,
  developers,
  featuredApps,
  notifications,
  profiles,
  reviews,
  screenshots,
  users,
} from './schema.ts';
import { buildSeedApkFile } from '../lib/apk-utils.ts';

const SEED_CATEGORIES = [
  { slug: 'games', name: 'Games', description: 'Mobile games across console-grade 3D, indie, and strategy.', iconName: 'Gamepad2', sortOrder: 1 },
  { slug: 'action', name: 'Action', description: 'Fast-paced combat, arcade, and tactical action titles.', iconName: 'Swords', sortOrder: 2 },
  { slug: 'adventure', name: 'Adventure', description: 'Story-driven exploration and open-world quests.', iconName: 'Compass', sortOrder: 3 },
  { slug: 'racing', name: 'Racing', description: 'High-octane motorsport, drift, and arcade racers.', iconName: 'Gauge', sortOrder: 4 },
  { slug: 'entertainment', name: 'Entertainment', description: 'Streaming, media hubs, and interactive experiences.', iconName: 'Tv', sortOrder: 5 },
  { slug: 'music-audio', name: 'Music & Audio', description: 'Lossless players, DAWs, equalizers, and podcasts.', iconName: 'Headphones', sortOrder: 6 },
  { slug: 'social', name: 'Social', description: 'Communities, decentralized feeds, and creator clubs.', iconName: 'Users', sortOrder: 7 },
  { slug: 'education', name: 'Education', description: 'Languages, STEM sandboxes, and flashcard systems.', iconName: 'GraduationCap', sortOrder: 8 },
  { slug: 'photography', name: 'Photography', description: 'RAW editors, film emulation, and pro camera tools.', iconName: 'Camera', sortOrder: 9 },
  { slug: 'productivity', name: 'Productivity', description: 'Notes, markdown workspaces, calendars, and focus apps.', iconName: 'Briefcase', sortOrder: 10 },
  { slug: 'tools', name: 'Tools', description: 'Developer utilities, file managers, and system monitors.', iconName: 'Wrench', sortOrder: 11 },
  { slug: 'communication', name: 'Communication', description: 'End-to-end encrypted messaging and VoIP clients.', iconName: 'MessageSquare', sortOrder: 12 },
  { slug: 'personalization', name: 'Personalization', description: 'Launchers, icon packs, and adaptive live themes.', iconName: 'Palette', sortOrder: 13 },
  { slug: 'video-players', name: 'Video Players', description: 'Hardware-accelerated 4K HDR media playback.', iconName: 'PlayCircle', sortOrder: 14 },
  { slug: 'utilities', name: 'Utilities', description: 'Everyday calculators, VPNs, vaults, and battery tools.', iconName: 'Sliders', sortOrder: 15 },
];

const DEFAULT_MIRRORS = [
  { name: 'SpiderStore Edge Global', region: 'Anycast CDN', code: 'edge', status: 'online' as const },
  { name: 'US-West Mirror (Oregon)', region: 'North America', code: 'us-west', status: 'online' as const },
  { name: 'EU-Central Mirror (Frankfurt)', region: 'Europe', code: 'eu-central', status: 'online' as const },
  { name: 'AP-Southeast Mirror (Singapore)', region: 'Asia-Pacific', code: 'ap-se', status: 'online' as const },
];

const SEEDED_PACKAGE_NAMES = new Set([
  'org.aethermobile.aurorabrowser',
  'io.pulselabs.audiodsp',
  'net.vaultshield.authenticator',
  'com.carbonshift.velocityrival',
  'com.kestrelgames.obsidianhorizon',
  'studio.lumina.rawcamera',
  'org.prismvideo.player',
  'app.monolith.markdown',
  'dev.kinetix.launcher',
  'edu.cosmoslab.physics',
  'com.ironclad.vectorstrike',
  'social.orbit.client',
]);

export async function seedDatabaseIfEmpty() {
  const [catCount] = await db.select({ total: count() }).from(categories);
  if (catCount && catCount.total > 0) {
    // Only restore built-in demo sample APKs if missing on disk; NEVER overwrite user/admin/developer uploaded APKs.
    const existingVersions = await db
      .select({
        id: appVersions.id,
        versionName: appVersions.versionName,
        versionCode: appVersions.versionCode,
        fileSizeBytes: appVersions.fileSizeBytes,
        storagePath: appVersions.storagePath,
        appName: applications.name,
        slug: applications.slug,
        packageName: applications.packageName,
        permissions: applications.permissions,
      })
      .from(appVersions)
      .innerJoin(applications, (await import('drizzle-orm')).eq(appVersions.appId, applications.id));

    const fs = await import('node:fs');
    const path = await import('node:path');
    const { eq } = await import('drizzle-orm');
    const { APK_STORAGE_DIR, ensureStorageDirectories } = await import('../lib/apk-utils.ts');
    ensureStorageDirectories();

    for (const v of existingVersions) {
      if (!SEEDED_PACKAGE_NAMES.has(v.packageName)) {
        continue;
      }
      if (v.storagePath) {
        const full = path.resolve(APK_STORAGE_DIR, path.basename(v.storagePath));
        const needsUpgrade = Number(v.fileSizeBytes) < 100_000 || !fs.existsSync(full);
        if (needsUpgrade) {
          const targetBytes = 1_400_000 + ((v.id * 437_000) % 3_200_000);
          const rebuilt = buildSeedApkFile({
            slug: v.slug,
            appName: v.appName,
            packageName: v.packageName,
            versionName: v.versionName,
            versionCode: v.versionCode,
            permissions: v.permissions || ['INTERNET'],
            targetSizeBytes: targetBytes,
          });
          await db
            .update(appVersions)
            .set({
              storagePath: rebuilt.storageFileName,
              fileSizeBytes: rebuilt.sizeBytes,
              fileSizeLabel: rebuilt.sizeLabel,
              sha256Checksum: rebuilt.sha256,
            })
            .where(eq(appVersions.id, v.id));
        }
      }
    }
    return;
  }

  console.log('Seeding SpiderStore PostgreSQL catalog and verified APK packages...');

  const insertedCategories = await db.insert(categories).values(SEED_CATEGORIES).returning();
  const catBySlug = new Map(insertedCategories.map((c) => [c.slug, c.id]));

  const [seedUser] = await db
    .insert(users)
    .values({
      uid: 'seed-curator-system',
      email: 'curators@spiderstore.app',
      role: 'developer',
      emailVerified: true,
    })
    .returning();

  await db.insert(profiles).values({
    userId: seedUser.id,
    displayName: 'SpiderStore Curators',
    bio: 'Official SpiderStore verified application curators and open-source Android builders.',
    themePreference: 'dark',
  });

  const [studioOne] = await db
    .insert(developers)
    .values({
      userId: seedUser.id,
      studioName: 'Aether Mobile Labs',
      website: 'https://aethermobile.example.org',
      supportEmail: 'support@aethermobile.example.org',
      bio: 'Independent Android studio building privacy-first browsers, audio DSP engines, and high-craft utilities.',
      verified: true,
      status: 'approved',
    })
    .returning();

  const appsSeed = [
    {
      slug: 'aurora-glass-browser',
      name: 'Aurora Glass Browser',
      packageName: 'org.aethermobile.aurorabrowser',
      developerName: 'Aether Mobile Labs',
      shortDescription: 'Hardware-accelerated privacy browser with zero telemetry and adaptive tracker shielding.',
      description:
        'Aurora Glass Browser is engineered for modern Android hardware. Built on a stripped-down Chromium Blink core with strict DNS-over-HTTPS, per-tab fingerprint isolation, smooth 120Hz gesture navigation, and built-in extension filtering.',
      whatsNew: 'Added adaptive WebGPU acceleration, refined bottom address bar ergonomics, and reduced cold startup memory by 22%.',
      iconUrl: '/src/assets/images/app_icon_aurora_browser_1797494209649.jpg',
      bannerUrl: '/src/assets/images/hero_liquid_showcase_1797494212207.jpg',
      primaryCategory: 'Communication',
      categories: ['communication', 'utilities', 'productivity'],
      isFeatured: true,
      isTrending: true,
      isEditorsChoice: true,
      isRecommended: true,
      isGame: false,
      ratingAvg: '4.88',
      ratingCount: 3,
      downloadCount: 2840920,
      permissions: ['INTERNET', 'ACCESS_NETWORK_STATE', 'POST_NOTIFICATIONS', 'WRITE_EXTERNAL_STORAGE'],
      minAndroid: 'Android 9.0+',
      versions: [
        { versionName: '4.2.1', versionCode: 421, notes: 'WebGPU acceleration + CVE security patch.', sizeHint: 96000, daysAgo: 2 },
        { versionName: '4.1.0', versionCode: 410, notes: 'Bottom tab strip redesign and DNS-over-QUIC.', sizeHint: 92000, daysAgo: 38 },
        { versionName: '4.0.2', versionCode: 402, notes: 'Initial v4 Glass engine release.', sizeHint: 88000, daysAgo: 94 },
      ],
    },
    {
      slug: 'pulse-studio-audio',
      name: 'Pulse Audio DSP',
      packageName: 'io.pulselabs.audiodsp',
      developerName: 'Pulse Acoustic Systems',
      shortDescription: 'Bit-perfect FLAC/DSD player with 32-band parametric EQ and spatializer.',
      description:
        'Pulse Audio DSP bypasses Android system resampling via USB Audio Class 2.0 and Hi-Res Direct output. Features real-time spectrum analysis, replay-gain normalization, and wireless LDAC preset profiles.',
      whatsNew: 'New 32-band parametric shelf presets for open-back planar headphones and gapless FLAC cue sheet support.',
      iconUrl: '/src/assets/images/app_icon_pulse_audio_1797494211107.jpg',
      bannerUrl: null,
      primaryCategory: 'Music & Audio',
      categories: ['music-audio', 'entertainment'],
      isFeatured: true,
      isTrending: true,
      isEditorsChoice: false,
      isRecommended: true,
      isGame: false,
      ratingAvg: '4.92',
      ratingCount: 2,
      downloadCount: 1420310,
      permissions: ['READ_MEDIA_AUDIO', 'FOREGROUND_SERVICE', 'BLUETOOTH_CONNECT'],
      minAndroid: 'Android 10.0+',
      versions: [
        { versionName: '3.8.0', versionCode: 380, notes: 'Added 32-band parametric EQ presets and USB DAC telemetry.', sizeHint: 64000, daysAgo: 4 },
        { versionName: '3.7.4', versionCode: 374, notes: 'Fixed LDAC latency drift on Snapdragon 8 Gen 3.', sizeHint: 61000, daysAgo: 45 },
      ],
    },
    {
      slug: 'vault-shield-authenticator',
      name: 'VaultShield Auth',
      packageName: 'net.vaultshield.authenticator',
      developerName: 'VaultShield Security',
      shortDescription: 'Zero-knowledge TOTP/FIDO2 authenticator with hardware-backed Keystore encryption.',
      description:
        'VaultShield protects two-factor tokens using Android StrongBox Keymaster hardware encryption. Includes encrypted local backups, biometric unlock, and instant QR import without cloud dependency.',
      whatsNew: 'Added Passkey / WebAuthn backup export and Material You dynamic monochrome widget.',
      iconUrl: '/src/assets/images/app_icon_vault_shield_1797494210788.jpg',
      bannerUrl: null,
      primaryCategory: 'Utilities',
      categories: ['utilities', 'tools', 'productivity'],
      isFeatured: false,
      isTrending: true,
      isEditorsChoice: true,
      isRecommended: true,
      isGame: false,
      ratingAvg: '4.95',
      ratingCount: 2,
      downloadCount: 1965400,
      permissions: ['CAMERA', 'USE_BIOMETRIC'],
      minAndroid: 'Android 9.0+',
      versions: [
        { versionName: '2.9.0', versionCode: 290, notes: 'StrongBox hardware key attestation and Passkey export.', sizeHint: 44000, daysAgo: 1 },
        { versionName: '2.8.1', versionCode: 281, notes: 'Biometric prompt reliability fix for Android 15.', sizeHint: 42000, daysAgo: 62 },
      ],
    },
    {
      slug: 'velocity-rival-apex',
      name: 'Velocity Rival: Apex',
      packageName: 'com.carbonshift.velocityrival',
      developerName: 'CarbonShift Interactive',
      shortDescription: '120fps telemetry-driven street & circuit racing with Vulkan ray-traced reflections.',
      description:
        'Built natively on Vulkan 1.3 for flagship Android GPUs, Velocity Rival delivers full tire-temperature physics, controller haptics, cockpit telemetry, and cross-platform ghost time trials.',
      whatsNew: 'Season 4 Night Circuit expansion, dynamic rain puddles, and DualSense trigger vibration profiles.',
      iconUrl: '/src/assets/images/app_icon_velo_racer_1797494212099.jpg',
      bannerUrl: '/src/assets/images/featured_game_banner_1797494211357.jpg',
      primaryCategory: 'Racing',
      categories: ['games', 'racing', 'action'],
      isFeatured: true,
      isTrending: true,
      isEditorsChoice: true,
      isRecommended: false,
      isGame: true,
      ratingAvg: '4.78',
      ratingCount: 2,
      downloadCount: 4185000,
      permissions: ['INTERNET', 'ACCESS_NETWORK_STATE', 'VIBRATE'],
      minAndroid: 'Android 11.0+',
      versions: [
        { versionName: '5.4.0', versionCode: 540, notes: 'Season 4 Night Circuit + Vulkan 1.3 shader cache optimization.', sizeHint: 185000, daysAgo: 3 },
        { versionName: '5.3.2', versionCode: 532, notes: 'Balanced GT3 aero downforce & multiplayer netcode.', sizeHint: 178000, daysAgo: 31 },
      ],
    },
    {
      slug: 'obsidian-horizon-rpg',
      name: 'Obsidian Horizon',
      packageName: 'com.kestrelgames.obsidianhorizon',
      developerName: 'Kestrel Interactive',
      shortDescription: 'Open-world sci-fi action RPG with offline campaign and co-op raids.',
      description:
        'Explore the fractured crystalline valleys of Kepler-442b. Craft modular exo-rigs, master elemental blade combos, and traverse seamless terrain with zero energy timers or pay-to-win walls.',
      whatsNew: 'Chapter IV: Crystalline Spire dungeon, 60fps tablet mode, and cloud save sync.',
      iconUrl: '/icons/obsidian-horizon.svg',
      bannerUrl: '/src/assets/images/featured_game_banner_1797494211357.jpg',
      primaryCategory: 'Adventure',
      categories: ['games', 'adventure', 'action'],
      isFeatured: true,
      isTrending: true,
      isEditorsChoice: true,
      isRecommended: true,
      isGame: true,
      ratingAvg: '4.84',
      ratingCount: 1,
      downloadCount: 3120400,
      permissions: ['INTERNET', 'ACCESS_NETWORK_STATE', 'VIBRATE'],
      minAndroid: 'Android 10.0+',
      versions: [
        { versionName: '2.1.0', versionCode: 210, notes: 'Chapter IV release + full gamepad mapping.', sizeHint: 164000, daysAgo: 5 },
        { versionName: '2.0.0', versionCode: 200, notes: 'Major engine upgrade to PBR terrain.', sizeHint: 158000, daysAgo: 40 },
      ],
    },
    {
      slug: 'lumina-raw-camera',
      name: 'Lumina RAW Pro',
      packageName: 'studio.lumina.rawcamera',
      developerName: 'Lumina Optics',
      shortDescription: 'Manual 14-bit DNG camera with focus peaking, zebra exposure, and LUT previews.',
      description:
        'Unlock full Camera2 API sensor control on Android. Shoot uncompressed 14-bit DNG RAW bursts, monitor live RGB histograms, lock shutter speed up to 30s, and apply custom .cube film LUTs.',
      whatsNew: 'Added telephoto periscope lens manual focus bracketing and Leica-inspired monochrome LUT pack.',
      iconUrl: '/icons/lumina-raw.svg',
      bannerUrl: null,
      primaryCategory: 'Photography',
      categories: ['photography', 'tools'],
      isFeatured: false,
      isTrending: false,
      isEditorsChoice: true,
      isRecommended: true,
      isGame: false,
      ratingAvg: '4.76',
      ratingCount: 1,
      downloadCount: 980450,
      permissions: ['CAMERA', 'RECORD_AUDIO', 'WRITE_EXTERNAL_STORAGE'],
      minAndroid: 'Android 10.0+',
      versions: [
        { versionName: '3.2.5', versionCode: 325, notes: 'Periscope lens focus bracketing + Android 15 Ultra HDR.', sizeHint: 74000, daysAgo: 7 },
        { versionName: '3.1.9', versionCode: 319, notes: 'Improved DNG noise reduction pipeline.', sizeHint: 71000, daysAgo: 54 },
      ],
    },
    {
      slug: 'prism-4k-player',
      name: 'Prism 4K Media',
      packageName: 'org.prismvideo.player',
      developerName: 'Prism Codec Foundation',
      shortDescription: 'Hardware-accelerated AV1, HEVC, and Dolby Vision local & SMB/WebDAV player.',
      description:
        'Prism 4K Media plays every modern container (MKV, MP4, WebM, ISO) smoothly with libmpv hardware decoding, ASS/SSA styled subtitle rendering, SMBv3 NAS streaming, and PiP mode.',
      whatsNew: 'Added AV1 10-bit hardware decode toggle and gesture-based chapter scrubbing.',
      iconUrl: '/icons/prism-video.svg',
      bannerUrl: null,
      primaryCategory: 'Video Players',
      categories: ['video-players', 'entertainment', 'utilities'],
      isFeatured: false,
      isTrending: true,
      isEditorsChoice: false,
      isRecommended: true,
      isGame: false,
      ratingAvg: '4.81',
      ratingCount: 1,
      downloadCount: 2310800,
      permissions: ['READ_MEDIA_VIDEO', 'INTERNET', 'WAKE_LOCK'],
      minAndroid: 'Android 8.0+',
      versions: [
        { versionName: '6.0.3', versionCode: 603, notes: 'libmpv 0.39 core update and SMBv3 throughput boost.', sizeHint: 82000, daysAgo: 6 },
      ],
    },
    {
      slug: 'monolith-notes-md',
      name: 'Monolith Notes',
      packageName: 'app.monolith.markdown',
      developerName: 'Monolith Workspace',
      shortDescription: 'Local-first bi-directional Markdown knowledge base with Git & WebDAV sync.',
      description:
        'Own your thoughts forever in plain UTF-8 Markdown files. Monolith supports backlinks, graph visualization, KaTeX math blocks, Vim keybindings, and encrypted WebDAV synchronization.',
      whatsNew: 'Added split-pane tablet canvas, instant fuzzy command palette, and PDF export.',
      iconUrl: '/icons/monolith-notes.svg',
      bannerUrl: null,
      primaryCategory: 'Productivity',
      categories: ['productivity', 'education', 'tools'],
      isFeatured: false,
      isTrending: false,
      isEditorsChoice: true,
      isRecommended: true,
      isGame: false,
      ratingAvg: '4.89',
      ratingCount: 1,
      downloadCount: 845200,
      permissions: ['READ_EXTERNAL_STORAGE', 'WRITE_EXTERNAL_STORAGE', 'INTERNET'],
      minAndroid: 'Android 9.0+',
      versions: [
        { versionName: '1.9.4', versionCode: 194, notes: 'Split-pane tablet layout and faster graph indexing.', sizeHint: 52000, daysAgo: 9 },
      ],
    },
    {
      slug: 'kinetix-launcher',
      name: 'Kinetix Glass Launcher',
      packageName: 'dev.kinetix.launcher',
      developerName: 'Kinetix UI Studio',
      shortDescription: 'Ultra-lightweight gesture launcher with adaptive frosted dock and icon masking.',
      description:
        'Transform any Android homescreen with real-time blur dock folders, zero-lag app drawer search, custom icon pack engine, and programmable swipe gestures.',
      whatsNew: 'Added per-folder frosted glass opacity sliders and foldable dual-screen grid support.',
      iconUrl: '/icons/kinetix-launcher.svg',
      bannerUrl: null,
      primaryCategory: 'Personalization',
      categories: ['personalization', 'tools'],
      isFeatured: false,
      isTrending: true,
      isEditorsChoice: false,
      isRecommended: false,
      isGame: false,
      ratingAvg: '4.72',
      ratingCount: 1,
      downloadCount: 1640000,
      permissions: ['QUERY_ALL_PACKAGES', 'SET_WALLPAPER'],
      minAndroid: 'Android 10.0+',
      versions: [
        { versionName: '3.0.2', versionCode: 302, notes: 'Foldable screen grid persistence + 120Hz spring physics.', sizeHint: 38000, daysAgo: 8 },
      ],
    },
    {
      slug: 'cosmos-stem-sandbox',
      name: 'Cosmos Lab: Physics',
      packageName: 'edu.cosmoslab.physics',
      developerName: 'Cosmos Open Learning',
      shortDescription: 'Interactive orbital mechanics, wave optics, and circuit simulation workbench.',
      description:
        'Designed for students and curious minds. Simulate N-body gravity, double-slit wave interference, RLC circuits, and organic chemistry bonding in real time offline.',
      whatsNew: 'Added relativistic perihelion precession sandbox and dark lab notebook export.',
      iconUrl: '/icons/cosmos-lab.svg',
      bannerUrl: null,
      primaryCategory: 'Education',
      categories: ['education', 'tools'],
      isFeatured: false,
      isTrending: false,
      isEditorsChoice: false,
      isRecommended: true,
      isGame: false,
      ratingAvg: '4.85',
      ratingCount: 1,
      downloadCount: 612900,
      permissions: ['WRITE_EXTERNAL_STORAGE'],
      minAndroid: 'Android 8.0+',
      versions: [
        { versionName: '2.3.0', versionCode: 230, notes: 'Relativity simulator + interactive quiz modules.', sizeHint: 69000, daysAgo: 12 },
      ],
    },
    {
      slug: 'vector-strike-tactics',
      name: 'Vector Strike: Zero',
      packageName: 'com.ironclad.vectorstrike',
      developerName: 'Ironclad Tactical',
      shortDescription: 'Competitive 5v5 tactical arena shooter with zero auto-aim and native 120Hz.',
      description:
        'Precision gunplay, destructible cover physics, and dedicated regional servers. Built with anti-cheat kernel verification and customizable four-finger claw HUD layouts.',
      whatsNew: 'New Orbital Foundry map, replay theater mode, and gyroscope micro-aim curves.',
      iconUrl: '/icons/vector-strike.svg',
      bannerUrl: null,
      primaryCategory: 'Action',
      categories: ['games', 'action'],
      isFeatured: false,
      isTrending: true,
      isEditorsChoice: false,
      isRecommended: false,
      isGame: true,
      ratingAvg: '4.69',
      ratingCount: 1,
      downloadCount: 3590100,
      permissions: ['INTERNET', 'ACCESS_NETWORK_STATE', 'RECORD_AUDIO'],
      minAndroid: 'Android 10.0+',
      versions: [
        { versionName: '1.14.0', versionCode: 1140, notes: 'Orbital Foundry map & 120Hz server tickrate.', sizeHint: 192000, daysAgo: 4 },
      ],
    },
    {
      slug: 'orbit-social-deck',
      name: 'Orbit Social Deck',
      packageName: 'social.orbit.client',
      developerName: 'Orbit Collective',
      shortDescription: 'Chronological multi-feed client for ActivityPub, Mastodon, and Bluesky.',
      description:
        'Unify your open social feeds without algorithmic manipulation. Supports multi-account columns, offline drafts, media alt-text reminders, and custom muted keyword filters.',
      whatsNew: 'Unified thread composer, custom list pinning, and smoother media lightbox.',
      iconUrl: '/icons/orbit-social.svg',
      bannerUrl: null,
      primaryCategory: 'Social',
      categories: ['social', 'communication'],
      isFeatured: false,
      isTrending: false,
      isEditorsChoice: false,
      isRecommended: true,
      isGame: false,
      ratingAvg: '4.74',
      ratingCount: 1,
      downloadCount: 734500,
      permissions: ['INTERNET', 'POST_NOTIFICATIONS', 'READ_MEDIA_IMAGES'],
      minAndroid: 'Android 9.0+',
      versions: [
        { versionName: '2.5.1', versionCode: 251, notes: 'Multi-account column gestures & faster media cache.', sizeHint: 49000, daysAgo: 10 },
      ],
    },
  ];

  for (const appData of appsSeed) {
    const latestVer = appData.versions[0];
    const [insertedApp] = await db
      .insert(applications)
      .values({
        slug: appData.slug,
        name: appData.name,
        packageName: appData.packageName,
        developerId: studioOne.id,
        developerName: appData.developerName,
        shortDescription: appData.shortDescription,
        description: appData.description,
        whatsNew: appData.whatsNew,
        iconUrl: appData.iconUrl,
        bannerUrl: appData.bannerUrl,
        primaryCategory: appData.primaryCategory,
        status: 'published',
        isFeatured: appData.isFeatured,
        isTrending: appData.isTrending,
        isEditorsChoice: appData.isEditorsChoice,
        isRecommended: appData.isRecommended,
        isGame: appData.isGame,
        ratingAvg: appData.ratingAvg,
        ratingCount: appData.ratingCount,
        downloadCount: appData.downloadCount,
        permissions: appData.permissions,
        latestVersion: latestVer.versionName,
        minAndroid: appData.minAndroid,
        releaseDate: new Date(Date.now() - appData.versions[appData.versions.length - 1].daysAgo * 86400000),
        updatedAt: new Date(Date.now() - latestVer.daysAgo * 86400000),
      })
      .returning();

    for (const catSlug of appData.categories) {
      const catId = catBySlug.get(catSlug);
      if (catId) {
        await db.insert(appCategories).values({ appId: insertedApp.id, categoryId: catId }).onConflictDoNothing();
      }
    }

    for (let i = 0; i < appData.versions.length; i++) {
      const ver = appData.versions[i];
      const built = buildSeedApkFile({
        slug: appData.slug,
        appName: appData.name,
        packageName: appData.packageName,
        versionName: ver.versionName,
        versionCode: ver.versionCode,
        permissions: appData.permissions,
        targetSizeBytes: ver.sizeHint,
      });

      await db.insert(appVersions).values({
        appId: insertedApp.id,
        versionName: ver.versionName,
        versionCode: ver.versionCode,
        fileSizeBytes: built.sizeBytes,
        fileSizeLabel: built.sizeLabel,
        minAndroid: appData.minAndroid,
        sha256Checksum: built.sha256,
        storagePath: built.storageFileName,
        fileAvailable: true,
        mirrors: DEFAULT_MIRRORS,
        scanStatus: 'passed',
        scanReport: 'Local APK integrity, AndroidManifest.xml structure, and Zip-Slip verification passed.',
        releaseNotes: ver.notes,
        releaseDate: new Date(Date.now() - ver.daysAgo * 86400000),
        isLatest: i === 0,
      });
    }

    // Add curated screenshots
    const shotUrls = appData.bannerUrl
      ? [appData.bannerUrl, '/src/assets/images/hero_liquid_showcase_1797494212207.jpg']
      : ['/src/assets/images/hero_liquid_showcase_1797494212207.jpg', '/src/assets/images/featured_game_banner_1797494211357.jpg'];

    for (let sIdx = 0; sIdx < shotUrls.length; sIdx++) {
      await db.insert(screenshots).values({
        appId: insertedApp.id,
        imageUrl: shotUrls[sIdx],
        caption: `${appData.name} Preview ${sIdx + 1}`,
        sortOrder: sIdx,
      });
    }

    if (appData.isFeatured && appData.bannerUrl) {
      await db.insert(featuredApps).values({
        appId: insertedApp.id,
        placement: 'hero',
        title: appData.name,
        subtitle: appData.shortDescription,
        bannerUrl: appData.bannerUrl,
        sortOrder: appData.isGame ? 2 : 1,
        active: true,
      });
    }

    await db.insert(reviews).values({
      appId: insertedApp.id,
      userId: seedUser.id,
      rating: 5,
      title: 'Clean, fast, and SHA-256 verified',
      body: `${appData.name} runs smoothly at 120Hz with zero bloatware and verified package integrity.`,
      status: 'visible',
    });
  }

  await db.insert(notifications).values([
    {
      userId: null,
      type: 'announcement',
      title: 'Welcome to SpiderStore Liquid Glass',
      message: 'Every APK hosted on SpiderStore undergoes mandatory structural verification and SHA-256 checksum validation before release.',
      isRead: false,
    },
    {
      userId: null,
      type: 'new_app',
      title: 'Velocity Rival: Apex v5.4.0 Available',
      message: 'Season 4 Night Circuit expansion with Vulkan 1.3 reflections is now ready to download.',
      isRead: false,
    },
  ]);

  console.log('SpiderStore database seed complete.');
}
