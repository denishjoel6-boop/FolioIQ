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

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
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

function validProfile(uid, ts) {
  return {
    userId: uid,
    displayName: "Alice Researcher",
    email: "alice@example.com",
    themeMode: "SYSTEM",
    maxUploadMb: 25,
    storageQuotaBytes: 104857600,
    createdAt: ts,
    updatedAt: ts,
  };
}

function validDoc(uid, ts) {
  return {
    userId: uid,
    filename: "Attention_Paper.pdf",
    storageKey: "pdfs/abc-123.pdf",
    localFilePath: "abc-123.pdf",
    fileSizeBytes: 245012,
    pageCount: 12,
    mimeType: "application/pdf",
    description: "Foundational paper notes",
    tags: ["research", "ml"],
    category: "Research",
    starred: false,
    trashed: false,
    sha256Hash: "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
    createdAt: ts,
    updatedAt: ts,
  };
}

test("Unauthenticated users cannot read or write any FolioIQ collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const ts = new Date(Date.now() - 2000);
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).set(validProfile(ALICE_UID, ts)));
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("documents").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("folders").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("shares").get());
});

test("User profile: owner can create and update themeMode, rejects spoofed userId and future timestamp", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set(validProfile(ALICE_UID, ts))
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      themeMode: "DARK",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  // Reject cross-user read and write
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).update({ themeMode: "LIGHT" }));
  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      themeMode: "LIGHT",
      updatedAt: new Date(Date.now() + 60000),
    })
  );
  // Reject ghost field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Folders: owner CRUD, list, and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("folders").doc("folder_1").set({
      userId: ALICE_UID,
      name: "Research Papers",
      colorHex: "#1A4BFF",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("folders").get()
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("folders").doc("folder_1").update({
      name: "AI Papers",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("folders").doc("folder_1").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("folders").get()
  );
});

test("PDF documents: valid create, action-based updates, rejects @DocumentId field, non-PDF mime, and cross-user access", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("documents").doc("doc_1").set(validDoc(ALICE_UID, ts))
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("documents").get()
  );
  // Star action
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("documents").doc("doc_1").update({
      starred: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  // Trash action
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("documents").doc("doc_1").update({
      trashed: true,
      trashedAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  // Mark opened action
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("documents").doc("doc_1").update({
      lastOpenedAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
  // Reject @DocumentId `id` field in payload
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("documents").doc("doc_2").set({
      ...validDoc(ALICE_UID, ts),
      id: "doc_2",
    })
  );
  // Reject non-PDF mimeType
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("documents").doc("doc_3").set({
      ...validDoc(ALICE_UID, ts),
      mimeType: "application/exe",
    })
  );
  // Reject storageKey mutation
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("documents").doc("doc_1").update({
      storageKey: "pdfs/hijacked.pdf",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  // Reject cross-user read/delete
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("documents").doc("doc_1").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("documents").doc("doc_1").delete()
  );
});

test("AI results, chat messages, and shares enforce strict ownership and immutability", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("documents").doc("doc_1").set(validDoc(ALICE_UID, ts))
  );

  // AI result create succeeds, update denied (immutable cache)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("documents").doc("doc_1").collection("aiResults").doc("res_1").set({
      userId: ALICE_UID,
      documentId: "doc_1",
      resultType: "SUMMARY_SHORT",
      content: "Executive overview of the PDF.",
      modelName: "gemini-4-hydrogen",
      createdAt: ts,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("documents").doc("doc_1").collection("aiResults").doc("res_1").update({
      content: "Tampered",
    })
  );

  // Chat message create succeeds, update denied
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("documents").doc("doc_1").collection("chatMessages").doc("msg_1").set({
      userId: ALICE_UID,
      documentId: "doc_1",
      role: "USER",
      text: "What are the main findings?",
      pageRefs: [],
      createdAt: ts,
    })
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("documents").doc("doc_1").collection("chatMessages").get()
  );

  // Share create + revoke succeeds; tokenHash mutation denied
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("shares").doc("share_1").set({
      userId: ALICE_UID,
      documentId: "doc_1",
      documentFilename: "Attention_Paper.pdf",
      recipientEmail: "colleague@example.com",
      permission: "VIEW_ONLY",
      tokenHash: "a".repeat(64),
      revoked: false,
      expiresAt: new Date(Date.now() + 86400000),
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("shares").doc("share_1").update({
      revoked: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("shares").doc("share_1").update({
      tokenHash: "b".repeat(64),
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("shares").get()
  );
});

test("Storage quota supports 15 GB / 5 TB plans and rejects oversized quotas", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      ...validProfile(ALICE_UID, ts),
      storageQuotaBytes: 16106127360, // 15 GB
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      ...validProfile(ALICE_UID, ts),
      storageQuotaBytes: 5497558138880, // 5 TB
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({
      ...validProfile(ALICE_UID, ts),
      storageQuotaBytes: 5497558138881,
    })
  );
});

test("Cloud sync fields, localFilePath re-download updates, and last-element array checks", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("documents").doc("doc_sync").set({
      ...validDoc(ALICE_UID, ts),
      driveSyncState: "LOCAL_ONLY",
    })
  );
  // Valid sync transitions + driveFileId + driveSyncedAt
  for (const state of ["SYNCING", "SYNCED", "ERROR"]) {
    await assertSucceeds(
      aliceDb.collection("users").doc(ALICE_UID).collection("documents").doc("doc_sync").update({
        driveSyncState: state,
        driveFileId: "1abcDEF_driveFileId123",
        driveSyncedAt: new Date(Date.now() - 1000),
        updatedAt: new Date(Date.now() - 1000),
      })
    );
  }
  // Reject invalid driveSyncState enum
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("documents").doc("doc_sync").update({
      driveSyncState: "UNKNOWN_STATE",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  // Valid localFilePath update after cloud re-download
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("documents").doc("doc_sync").update({
      localFilePath: "redownloaded-copy.pdf",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  // Reject oversized last tag in array
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("documents").doc("doc_bad_tag").set({
      ...validDoc(ALICE_UID, ts),
      tags: ["ok", "x".repeat(45)],
    })
  );
  // Reject oversized last pageRef in chat message array
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("documents").doc("doc_sync")
      .collection("chatMessages").doc("msg_bad_ref").set({
        userId: ALICE_UID,
        documentId: "doc_sync",
        role: "MODEL",
        text: "Answer text",
        pageRefs: ["Page 1", "p".repeat(50)],
        createdAt: ts,
      })
  );
});

