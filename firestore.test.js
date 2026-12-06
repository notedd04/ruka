const { describe, it, before, after, beforeEach } = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const { createRequire } = require("node:module");

const rulesPkgPath = require.resolve("@firebase/rules-unit-testing");
const rulesRequire = createRequire(rulesPkgPath);
const {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails,
} = require(rulesPkgPath);
const {
  doc,
  getDoc,
  setDoc,
  updateDoc,
  deleteDoc,
  collection,
  getDocs,
  query,
  orderBy,
  serverTimestamp,
  Timestamp,
} = rulesRequire("firebase/firestore");

const PROJECT_ID = "gen-lang-client-0357345090";
const DATABASE_ID = "ai-studio-android-ruka-2a5755e4-491b-4b2f-8100-d569af9d5e80";

let testEnv;

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules: fs.readFileSync("firestore.rules", "utf8"),
      host: "127.0.0.1",
      port: 8085,
    },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  await testEnv.clearFirestore();
});

function dbFor(uid) {
  const ctx = uid ? testEnv.authenticatedContext(uid) : testEnv.unauthenticatedContext();
  return ctx.firestore(DATABASE_ID);
}

describe("Ruka Firestore Security Rules", () => {
  it("denies all unauthenticated access", async () => {
    const anonDb = dbFor(null);
    await assertFails(getDoc(doc(anonDb, "users", "alice")));
    await assertFails(
      setDoc(doc(anonDb, "users", "alice", "game_projects", "p1"), {
        userId: "alice",
        title: "Test Game",
        engineType: "VELOCITY_3D",
        prompt: "Room demo",
        htmlCode: "<html></html>",
        notes: "",
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      })
    );
  });

  it("allows owner CRUD on profile and game_projects while blocking cross-user access", async () => {
    const aliceDb = dbFor("alice");
    const bobDb = dbFor("bob");

    await assertSucceeds(
      setDoc(doc(aliceDb, "users", "alice"), {
        userId: "alice",
        displayName: "Alice",
        email: "alice@example.com",
        preferredProvider: "GEMINI",
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      })
    );
    await assertSucceeds(getDoc(doc(aliceDb, "users", "alice")));
    await assertFails(getDoc(doc(bobDb, "users", "alice")));

    const projRef = doc(aliceDb, "users", "alice", "game_projects", "room-v1");
    await assertSucceeds(
      setDoc(projRef, {
        userId: "alice",
        title: "Velocity Room",
        engineType: "VELOCITY_3D",
        prompt: "2D to 3D velocity demo",
        htmlCode: "<!doctype html><html><canvas></canvas></html>",
        notes: "Initial pass",
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      })
    );

    const listQ = query(
      collection(aliceDb, "users", "alice", "game_projects"),
      orderBy("updatedAt", "desc")
    );
    const snap = await assertSucceeds(getDocs(listQ));
    assert.equal(snap.size, 1);

    await assertFails(getDocs(collection(bobDb, "users", "alice", "game_projects")));
    await assertFails(deleteDoc(doc(bobDb, "users", "alice", "game_projects", "room-v1")));

    await assertSucceeds(
      updateDoc(projRef, {
        title: "Velocity Room v2",
        updatedAt: serverTimestamp(),
      })
    );
    await assertSucceeds(deleteDoc(projRef));
  });

  it("enforces field validation, bounds, and immutable createdAt", async () => {
    const aliceDb = dbFor("alice");
    const projRef = doc(aliceDb, "users", "alice", "game_projects", "p-invalid");

    await assertFails(
      setDoc(projRef, {
        userId: "bob",
        title: "Spoofed",
        engineType: "CANVAS_2D",
        prompt: "",
        htmlCode: "<html></html>",
        notes: "",
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      })
    );

    await assertFails(
      setDoc(projRef, {
        userId: "alice",
        title: "Bad Engine",
        engineType: "UNREAL",
        prompt: "",
        htmlCode: "<html></html>",
        notes: "",
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      })
    );

    const memRef = doc(aliceDb, "users", "alice", "workspace_memories", "m1");
    await assertSucceeds(
      setDoc(memRef, {
        userId: "alice",
        title: "Engine Goal",
        fact: "Zero shaders, pure 2D vertex + velocity math.",
        guildHint: "",
        pinned: true,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      })
    );

    await assertFails(
      updateDoc(memRef, {
        createdAt: Timestamp.fromMillis(1000),
        updatedAt: serverTimestamp(),
      })
    );
  });
});
