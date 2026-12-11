const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");

const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const DATABASE_ID = "ai-studio-android-ruka-8429a0ac-ef8a-4b7c-8779-63fdba331f57";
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

  // User profile (mirrors FirestoreSyncRepository create/update)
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

  // Workspace create + partial update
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
      name: "General Studio v3",
      description: "Primary workspace",
      systemInstructions: "",
      godotProjectName: "",
      remoteEndpoint: "",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("workspaces").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("workspaces").get());

  // Conversation + append-only message
  const convRef = aliceDb.collection("users").doc(ALICE_UID).collection("conversations").doc("conv_1");
  await assertSucceeds(
    convRef.set({
      userId: ALICE_UID,
      workspaceId: "ws_default",
      title: "Three.js PBR Scene",
      pinned: true,
      providerId: "gemini",
      modelId: "gemini-4-hydrogen",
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
      modelId: "gemini-4-hydrogen",
      tokenCount: 12,
      createdAt: created,
    })
  );
  // Messages are append-only (no update)
  await assertFails(msgRef.update({ content: "Tampered" }));
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("conversations").doc("conv_1").collection("messages").get());
});

test("Schema validation enforces ownership, immutable createdAt, valid timestamps, and shadow-field rejection", async () => {
  const aliceDb = dbFor(ALICE_UID);
  const created = new Date(Date.now() - 10000);

  // Reject userId spoofing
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

  // Reject ghost field / @DocumentId "id" field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("model_collections").doc("col_bad").set({
      id: "col_bad",
      userId: ALICE_UID,
      name: "Favorites",
      modelIds: ["gemini-4-hydrogen"],
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject future client timestamp (> request.time)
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

  // Reject createdAt mutation on update
  const colRef = aliceDb.collection("users").doc(ALICE_UID).collection("model_collections").doc("col_fav");
  await assertSucceeds(
    colRef.set({
      userId: ALICE_UID,
      name: "Personal Favourites",
      modelIds: ["gemini-4-hydrogen"],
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
