const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");

const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const DATABASE_ID = "ai-studio-android-ruka-5ef2f7ac-325d-497d-bc80-31b7947313d8";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

let testEnv;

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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

function dbFor(uid) {
  const ctx = uid ? testEnv.authenticatedContext(uid) : testEnv.unauthenticatedContext();
  return ctx.firestore(DATABASE_ID);
}

test("Unauthenticated user cannot read or write any user-scoped collection", async () => {
  const unauthDb = dbFor(null);
  const now = new Date(Date.now() - 1000);
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("workspaces").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("projects").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("workspaces").doc("ws_1").set({
      userId: ALICE_UID,
      name: "Unauthorized",
      description: "",
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Authenticated owner CRUD works across profile, workspaces, conversations, and messages while blocking cross-user access", async () => {
  const aliceDb = dbFor(ALICE_UID);
  const bobDb = dbFor(BOB_UID);
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: "alice@example.com",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).update({ displayName: "Hijack", updatedAt: new Date() }));

  const wsRef = aliceDb.collection("users").doc(ALICE_UID).collection("workspaces").doc("ws_default");
  await assertSucceeds(
    wsRef.set({
      userId: ALICE_UID,
      name: "General Studio",
      description: "Primary workspace",
      systemInstructions: "Concise helper",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    wsRef.update({
      name: "General Studio v5",
      description: "Primary workspace",
      systemInstructions: "",
      godotProjectName: "",
      remoteEndpoint: "",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("workspaces").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("workspaces").get());

  const convRef = aliceDb.collection("users").doc(ALICE_UID).collection("conversations").doc("conv_1");
  await assertSucceeds(
    convRef.set({
      userId: ALICE_UID,
      workspaceId: "ws_default",
      title: "Three.js PBR Scene",
      pinned: true,
      providerId: "gemini",
      modelId: "gemini-2.5-pro",
      createdAt: created,
      updatedAt: created,
    })
  );
  const msgRef = convRef.collection("messages").doc("msg_1");
  await assertSucceeds(
    msgRef.set({
      userId: ALICE_UID,
      conversationId: "conv_1",
      role: "user",
      content: "Build a playable 3D forest shrine.",
      providerId: "gemini",
      modelId: "gemini-2.5-pro",
      tokenCount: 12,
      createdAt: created,
    })
  );
  await assertFails(msgRef.update({ content: "Tampered" }));
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("conversations").doc("conv_1").collection("messages").get());
});

test("Cloud-first project runtime: monotonic events, idempotent commands, build jobs, code indexes, and locked identity assets", async () => {
  const aliceDb = dbFor(ALICE_UID);
  const bobDb = dbFor(BOB_UID);
  const created = new Date(Date.now() - 10000);

  const projRef = aliceDb.collection("users").doc(ALICE_UID).collection("projects").doc("proj_music");
  await assertSucceeds(
    projRef.set({
      userId: ALICE_UID,
      name: "Pulse Player",
      lastEventSeq: 1,
      activeBuildJobId: "job_1",
      activeVersionHash: "sha_v1",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Monotonic seq cannot decrease on project update
  await assertFails(
    projRef.update({
      lastEventSeq: 0,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(
    projRef.update({
      lastEventSeq: 2,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Immutable append-only event stream
  const evRef = projRef.collection("events").doc("ev_1");
  await assertSucceeds(
    evRef.set({
      userId: ALICE_UID,
      projectId: "proj_music",
      seq: 1,
      type: "BUILD_PHASE",
      payloadJson: "{\"phase\":\"BUILD\",\"focusingOn\":\"Audio visualizer\"}",
      idempotencyKey: "cmd_1:1",
      actor: "cloud",
      createdAt: created,
    })
  );
  await assertFails(evRef.update({ payloadJson: "{}" }));
  await assertFails(evRef.delete());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("projects").doc("proj_music").collection("events").get());

  // Idempotent command queue + status update
  const cmdRef = projRef.collection("commands").doc("cmd_1");
  await assertSucceeds(
    cmdRef.set({
      userId: ALICE_UID,
      projectId: "proj_music",
      clientCommandId: "cmd_1",
      commandType: "APPLY_PATCH",
      payloadJson: "{\"target\":\"player\"}",
      baseVersionHash: "sha_v1",
      status: "QUEUED",
      assignedSeq: 0,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    cmdRef.update({
      status: "CONFLICT_STALE",
      errorCode: "409_STALE_HASH",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Build job + checkpoint
  const jobRef = projRef.collection("build_jobs").doc("job_1");
  await assertSucceeds(
    jobRef.set({
      userId: ALICE_UID,
      projectId: "proj_music",
      status: "VERIFY_FAILED",
      currentPhase: "VERIFY",
      roadmapStep: "Playwright probe",
      focusingOn: "Verify Failed — 1 issue",
      progressPercent: 99,
      checkpointSeq: 2,
      issueCount: 1,
      activeVersionHash: "sha_v1",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    projRef.collection("build_checkpoints").doc("cp_2").set({
      userId: ALICE_UID,
      projectId: "proj_music",
      jobId: "job_1",
      seq: 2,
      phase: "VERIFY",
      focusingOn: "Audio visualizer",
      snapshotJson: "{\"files\":[\"index.html\"]}",
      createdAt: created,
    })
  );

  // Code index doc + locked identity protection
  await assertSucceeds(
    projRef.collection("code_indexes").doc("index.html").set({
      userId: ALICE_UID,
      projectId: "proj_music",
      filePath: "index.html",
      fileHash: "sha_v1",
      indexVersion: 2,
      coveragePercent: 100,
      indexJson: "{\"schema\":\"AIO_INDEX_V2\"}",
      updatedAt: created,
    })
  );

  const idRef = projRef.collection("identity_assets").doc("primary");
  await assertSucceeds(
    idRef.set({
      userId: ALICE_UID,
      projectId: "proj_music",
      appName: "Pulse Player",
      tagline: "Hi-Fi Audio",
      packageName: "com.aio.pulse",
      iconSvg: "<svg></svg>",
      paletteJson: "{\"accent\":\"#2563EB\"}",
      identityHash: "id_hash_1",
      locked: true,
      createdAt: created,
      updatedAt: created,
    })
  );
  // Locked identityHash cannot be mutated on update
  await assertFails(
    idRef.update({
      identityHash: "id_hash_drifted",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(
    idRef.update({
      tagline: "Hi-Fi Audio Studio",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Composite per-model + per-account provider cooldown persistence
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("provider_cooldowns").doc("gemini__gemini-4-hydrogen__acct1").set({
      userId: ALICE_UID,
      cooldownKey: "gemini__gemini-4-hydrogen__acct1",
      providerId: "gemini",
      modelId: "gemini-4-hydrogen",
      accountKeyHash: "acct1",
      reason: "429_RATE_LIMIT",
      statusCode: 429,
      sourceHeader: "Retry-After: 45",
      retryAfterMillis: 45000,
      resetAtMillis: Date.now() + 45000,
      fallbackProviderId: "",
      updatedAt: created,
    })
  );
  // Reject mismatched cooldownKey
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("provider_cooldowns").doc("gemini__gemini-4-hydrogen__acct1").set({
      userId: ALICE_UID,
      cooldownKey: "wrong_key",
      providerId: "gemini",
      reason: "429_RATE_LIMIT",
      retryAfterMillis: 45000,
      resetAtMillis: Date.now() + 45000,
      updatedAt: created,
    })
  );
});

test("Schema validation enforces ownership, immutable createdAt, valid timestamps, and shadow-field rejection", async () => {
  const aliceDb = dbFor(ALICE_UID);
  const created = new Date(Date.now() - 10000);

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("knowledge").doc("k_spoof").set({
      userId: BOB_UID,
      workspaceId: "ws_default",
      kind: "FACT",
      title: "Spoof",
      body: "Body",
      sourceOrigin: "User Entry",
      verificationStatus: "PROPOSED",
      tags: ["3d"],
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("model_collections").doc("col_bad").set({
      id: "col_bad",
      userId: ALICE_UID,
      name: "Favorites",
      modelIds: ["gemini-2.5-pro"],
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("workflows").doc("wf_future").set({
      userId: ALICE_UID,
      workspaceId: "ws_default",
      name: "Future Flow",
      nodesJson: "[]",
      edgesJson: "[]",
      createdAt: new Date(Date.now() + 60000),
      updatedAt: created,
    })
  );

  const colRef = aliceDb.collection("users").doc(ALICE_UID).collection("model_collections").doc("col_fav");
  await assertSucceeds(
    colRef.set({
      userId: ALICE_UID,
      name: "Personal Favourites",
      modelIds: ["gemini-2.5-pro"],
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertFails(
    colRef.update({
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(colRef.delete());
});
