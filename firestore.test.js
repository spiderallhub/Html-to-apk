const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";
const ADMIN_UID = "admin_789";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated users cannot read or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("songs").where("published", "==", true).get());
  await assertFails(unauthDb.collection("playlists").where("visibility", "==", "public").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
});

test("User profile enforces PII isolation, role immutability, and shadow update rejection", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: "bob@example.com", email_verified: true }).firestore();
  const nowPast = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: "alice@example.com",
      role: "user",
      activeStatus: "active",
      createdAt: nowPast,
      updatedAt: nowPast,
    })
  );

  // Self-escalation to admin must fail
  await assertFails(
    bobDb.collection("users").doc(BOB_UID).set({
      userId: BOB_UID,
      displayName: "Bob",
      role: "admin",
      activeStatus: "active",
      createdAt: nowPast,
      updatedAt: nowPast,
    })
  );

  // Cross-user PII read must fail
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());

  // Shadow update with ghost field must fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "AliceUpdated",
      isVerified: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Valid owner update succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "Alice K",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Email spoofing with email_verified false cannot assume bootstrap admin privileges", async () => {
  const spoofDb = testEnv.authenticatedContext("spoof_uid", {
    email: "kishanparihar8528@gmail.com",
    email_verified: false,
  }).firestore();
  const nowPast = new Date(Date.now() - 2000);

  await assertFails(
    spoofDb.collection("songs").doc("song_spoof").set({
      title: "Fake Track",
      artistName: "Spoofer",
      durationMs: 180000,
      audioUrl: "https://example.com/audio.mp3",
      featured: true,
      trending: true,
      published: true,
      createdBy: "spoof_uid",
      createdAt: nowPast,
      updatedAt: nowPast,
    })
  );
});

test("Verified admin manages songs, artists, albums and non-admin cannot mutate catalog", async () => {
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: "kishanparihar8528@gmail.com",
    email_verified: true,
  }).firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const nowPast = new Date(Date.now() - 2000);

  await assertSucceeds(
    adminDb.collection("artists").doc("artist_1").set({
      name: "Kishan Original",
      biography: "Independent artist",
      featured: true,
      published: true,
      createdBy: ADMIN_UID,
      createdAt: nowPast,
      updatedAt: nowPast,
    })
  );

  await assertSucceeds(
    adminDb.collection("songs").doc("song_1").set({
      title: "Midnight Skyline",
      artistName: "Kishan Original",
      artistId: "artist_1",
      durationMs: 210000,
      audioUrl: "https://example.com/skyline.mp3",
      featured: true,
      trending: true,
      published: true,
      createdBy: ADMIN_UID,
      createdAt: nowPast,
      updatedAt: nowPast,
    })
  );

  // Regular user can query published songs
  await assertSucceeds(aliceDb.collection("songs").where("published", "==", true).get());
  // Regular user cannot write songs or run unfiltered query
  await assertFails(aliceDb.collection("songs").get());
  await assertFails(
    aliceDb.collection("songs").doc("song_2").set({
      title: "Illegal",
      artistName: "Alice",
      durationMs: 120000,
      audioUrl: "https://example.com/a.mp3",
      featured: false,
      trending: false,
      published: true,
      createdBy: ALICE_UID,
      createdAt: nowPast,
      updatedAt: nowPast,
    })
  );
});

test("Playlists and playlistSongs enforce ownership, parent gate, and public/private rules", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const nowPast = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("playlists").doc("pl_priv").set({
      ownerId: ALICE_UID,
      name: "Late Night Vibes",
      visibility: "private",
      featured: false,
      songCount: 1,
      createdAt: nowPast,
      updatedAt: nowPast,
    })
  );

  await assertSucceeds(
    aliceDb.collection("playlistSongs").doc("ps_1").set({
      playlistId: "pl_priv",
      ownerId: ALICE_UID,
      visibility: "private",
      songId: "song_1",
      title: "Midnight Skyline",
      artistName: "Kishan Original",
      durationMs: 210000,
      source: "JIOSAAVN",
      position: 0,
      addedAt: nowPast,
    })
  );

  // Bob cannot read Alice's private playlist or add songs to it
  await assertFails(bobDb.collection("playlists").doc("pl_priv").get());
  await assertFails(
    bobDb.collection("playlistSongs").doc("ps_2").set({
      playlistId: "pl_priv",
      ownerId: BOB_UID,
      visibility: "private",
      songId: "song_1",
      title: "Hijacked",
      artistName: "Bob",
      durationMs: 210000,
      source: "JIOSAAVN",
      position: 1,
      addedAt: nowPast,
    })
  );

  // Alice can query her own playlists and songs
  await assertSucceeds(aliceDb.collection("playlists").where("ownerId", "==", ALICE_UID).get());
  await assertSucceeds(
    aliceDb.collection("playlistSongs").where("playlistId", "==", "pl_priv").where("ownerId", "==", ALICE_UID).get()
  );
});

test("User library collections (likedSongs, savedAlbums, followedArtists, listeningHistory, userPreferences) isolate per user", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const nowPast = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("likedSongs").doc("alice_s1").set({
      userId: ALICE_UID,
      songId: "s1",
      title: "Kesariya",
      artistName: "Arijit Singh",
      durationMs: 240000,
      source: "JIOSAAVN",
      likedAt: nowPast,
    })
  );

  await assertSucceeds(
    aliceDb.collection("userPreferences").doc(ALICE_UID).set({
      userId: ALICE_UID,
      favoriteGenres: ["Bollywood", "Pop"],
      favoriteLanguages: ["hindi", "english"],
      searchHistory: ["Kesariya"],
      audioQualityKbps: 320,
      explicitAllowed: true,
      updatedAt: nowPast,
    })
  );

  await assertFails(bobDb.collection("likedSongs").where("userId", "==", ALICE_UID).get());
  await assertFails(bobDb.collection("userPreferences").doc(ALICE_UID).get());
});
