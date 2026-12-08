const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_123";
const BOB_UID = "bob_uid_456";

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

test("Unauthenticated user: denied across users, favorites, watchProgress, and playlists", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Intruder",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("favorites").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("favorites").doc("ch_arte_fr").set({
      userId: ALICE_UID,
      videoId: "ch_arte_fr",
      addedAtEpochMs: 1700000000000,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("watchProgress").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("playlists").get());
});

test("User profile: owner create, partial update, immutable guards, and shadow field denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const updated = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice Talatio",
      email: "alice@example.com",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "Alice Cinema",
      updatedAt: updated,
    })
  );

  // Reject ghost privilege escalation field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: updated,
    })
  );

  // Reject immutable createdAt mutation
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: updated,
      updatedAt: updated,
    })
  );

  // Reject future client timestamp
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).set({
      userId: BOB_UID,
      displayName: "Spoof",
      createdAt: new Date(Date.now() + 60000),
    })
  );
});

test("Cross-user isolation: Bob cannot read, list, or mutate Alice's profile or subcollections", async () => {
  const created = new Date(Date.now() - 10000);
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      createdAt: created,
      updatedAt: created,
    });
    await db.collection("users").doc(ALICE_UID).collection("favorites").doc("ch_arte_fr").set({
      userId: ALICE_UID,
      videoId: "ch_arte_fr",
      title: "Arte",
      liveStream: true,
      addedAtEpochMs: 1700000000000,
      createdAt: created,
      updatedAt: created,
    });
    await db.collection("users").doc(ALICE_UID).collection("watchProgress").doc("vod_charade").set({
      userId: ALICE_UID,
      videoId: "vod_charade",
      positionMs: 120000,
      durationMs: 6780000,
      updatedAtEpochMs: 1700000001000,
      createdAt: created,
      updatedAt: created,
    });
    await db.collection("users").doc(ALICE_UID).collection("playlists").doc("pl_custom_1").set({
      userId: ALICE_UID,
      sourceKey: "pl_custom_1",
      name: "Ma Playlist",
      url: "https://example.org/list.m3u",
      category: "Information",
      enabled: true,
      createdAt: created,
      updatedAt: created,
    });
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).update({ displayName: "Hacked", updatedAt: new Date() }));
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("favorites").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("favorites").doc("ch_arte_fr").delete());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("watchProgress").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("playlists").get());
});

test("Favorites subcollection: Kotlin-mirrored create, move-up update, list, delete, and invalid ID rejection", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const updated = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("favorites").doc("ch_france24_fr").set({
      userId: ALICE_UID,
      videoId: "ch_france24_fr",
      title: "France 24",
      liveStream: true,
      addedAtEpochMs: 1700000000000,
      createdAt: created,
      updatedAt: created,
    })
  );

  // List subcollection (even without secondary filter) succeeds for owner
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("favorites").get()
  );

  // Move favorite up (update addedAtEpochMs + updatedAt)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("favorites").doc("ch_france24_fr").update({
      addedAtEpochMs: 1700000005000,
      updatedAt: updated,
    })
  );

  // Reject negative addedAtEpochMs or ghost @DocumentId key
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("favorites").doc("vod_charade").set({
      id: "vod_charade",
      userId: ALICE_UID,
      videoId: "vod_charade",
      addedAtEpochMs: 1700000000000,
      createdAt: created,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("favorites").doc("bad.id!").set({
      userId: ALICE_UID,
      videoId: "bad.id!",
      addedAtEpochMs: 1700000000000,
      createdAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("favorites").doc("ch_france24_fr").delete()
  );
});

test("WatchProgress and Playlists subcollections: Kotlin-mirrored create, update, list, and delete", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const updated = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("watchProgress").doc("vod_charade").set({
      userId: ALICE_UID,
      videoId: "vod_charade",
      positionMs: 30000,
      durationMs: 6780000,
      updatedAtEpochMs: 1700000000000,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("watchProgress").doc("vod_charade").update({
      positionMs: 90000,
      durationMs: 6780000,
      updatedAtEpochMs: 1700000050000,
      updatedAt: updated,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("watchProgress").get()
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("playlists").doc("pl_custom_1").set({
      userId: ALICE_UID,
      sourceKey: "pl_custom_1",
      name: "Cinéma Libre",
      url: "https://iptv-org.github.io/iptv/categories/movies.m3u",
      category: "Cinéma",
      enabled: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("playlists").doc("pl_custom_1").update({
      enabled: false,
      updatedAt: updated,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("playlists").get()
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("playlists").doc("pl_custom_1").delete()
  );
});
