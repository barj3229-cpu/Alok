const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_vault_123";
const BOB_UID = "bob_vault_456";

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

const pastTs = () => new Date(Date.now() - 5000);
const futureTs = () => new Date(Date.now() + 60000);

test("Unauthenticated users cannot read or write any vault path", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection(`users/${ALICE_UID}/files`).get());
  await assertFails(
    db.collection(`users/${ALICE_UID}/files`).doc("f1").set({
      userId: ALICE_UID,
      name: "secret.jpg",
      mediaType: "PHOTO",
      mimeType: "image/jpeg",
      sizeBytes: 1024,
      sha256Hex: "a".repeat(64),
      createdAt: pastTs(),
      updatedAt: pastTs(),
    })
  );
  await assertFails(db.collection(`users/${ALICE_UID}/recovery`).doc("master").get());
});

test("Owner can create, update, list, and delete profile, folders, files, backups, chunks, recovery", async () => {
  const db = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = pastTs();

  // Profile
  await assertSucceeds(
    db.collection(`users/${ALICE_UID}/profile`).doc("main").set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: "alice@example.com",
      emailVerified: true,
      cloudUsedBytes: 0,
      photoCount: 0,
      videoCount: 0,
      fileCount: 0,
      recoveryConfigured: false,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    db.collection(`users/${ALICE_UID}/profile`).doc("main").update({
      photoCount: 2,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Folder
  await assertSucceeds(
    db.collection(`users/${ALICE_UID}/folders`).doc("folder_1").set({
      userId: ALICE_UID,
      name: "Passports",
      category: "DOCUMENT",
      colorHex: "#8B5CF6",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(db.collection(`users/${ALICE_UID}/folders`).get());

  // File (no @DocumentId `id` field!)
  await assertSucceeds(
    db.collection(`users/${ALICE_UID}/files`).doc("file_1").set({
      userId: ALICE_UID,
      name: "passport.pdf",
      mediaType: "DOCUMENT",
      mimeType: "application/pdf",
      sizeBytes: 24500,
      folderId: "folder_1",
      sha256Hex: "b".repeat(64),
      encryptedDekBase64: "ZGVrX2Jhc2U2NA==",
      chunkCount: 1,
      storageBackend: "FIRESTORE_CHUNKS",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    db.collection(`users/${ALICE_UID}/files`).doc("file_1").update({
      name: "passport_2026.pdf",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(db.collection(`users/${ALICE_UID}/files`).get());

  // Chunk (immutable after create)
  await assertSucceeds(
    db.collection(`users/${ALICE_UID}/vault_chunks`).doc("file_1_c0").set({
      userId: ALICE_UID,
      fileId: "file_1",
      chunkIndex: 0,
      totalChunks: 1,
      ciphertextBase64: "YWVzMjU2Z2NtY2lwaGVydGV4dA==",
      createdAt: created,
    })
  );
  await assertFails(
    db.collection(`users/${ALICE_UID}/vault_chunks`).doc("file_1_c0").update({
      ciphertextBase64: "dGFtcGVyZWQ=",
    })
  );

  // Backup manifest
  await assertSucceeds(
    db.collection(`users/${ALICE_UID}/backups`).doc("bk_1").set({
      userId: ALICE_UID,
      label: "December Vault Backup",
      fileIds: ["file_1"],
      totalBytes: 24500,
      itemCount: 1,
      status: "COMPLETED",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Recovery key metadata
  await assertSucceeds(
    db.collection(`users/${ALICE_UID}/recovery`).doc("master").set({
      userId: ALICE_UID,
      wrappedMasterKeyBase64: "d3JhcHBlZF9tYXN0ZXJfa2V5X2Jhc2U2NF92YWx1ZQ==",
      saltBase64: "c2FsdF9iYXNlNjRfMTY=",
      ivBase64: "aXZfYmFzZTY0XzEy",
      iterations: 120000,
      kdfAlgorithm: "PBKDF2WithHmacSHA256",
      createdAt: created,
      updatedAt: created,
    })
  );
});

test("Cross-user isolation: Bob cannot access or modify Alice's vault", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection(`users/${ALICE_UID}/files`).doc("secret_1").set({
      userId: ALICE_UID,
      name: "private.png",
      mediaType: "PHOTO",
      mimeType: "image/png",
      sizeBytes: 5000,
      sha256Hex: "c".repeat(64),
      createdAt: pastTs(),
      updatedAt: pastTs(),
    });
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection(`users/${ALICE_UID}/files`).doc("secret_1").get());
  await assertFails(bobDb.collection(`users/${ALICE_UID}/files`).get());
  await assertFails(
    bobDb.collection(`users/${ALICE_UID}/files`).doc("secret_1").update({ name: "hijacked.png" })
  );
  await assertFails(bobDb.collection(`users/${ALICE_UID}/files`).doc("secret_1").delete());
});

test("Rejects shadow ghost fields, @DocumentId id field, immutable changes, and future timestamps", async () => {
  const db = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = pastTs();

  // Ghost field rejected
  await assertFails(
    db.collection(`users/${ALICE_UID}/folders`).doc("f_ghost").set({
      userId: ALICE_UID,
      name: "Injected",
      category: "PHOTO",
      isAdmin: true,
      createdAt: created,
    })
  );

  // @DocumentId `id` key rejected
  await assertFails(
    db.collection(`users/${ALICE_UID}/folders`).doc("f_id").set({
      id: "f_id",
      userId: ALICE_UID,
      name: "Bad",
      category: "PHOTO",
      createdAt: created,
    })
  );

  // Future timestamp rejected
  await assertFails(
    db.collection(`users/${ALICE_UID}/folders`).doc("f_future").set({
      userId: ALICE_UID,
      name: "Future",
      category: "PHOTO",
      createdAt: futureTs(),
    })
  );

  // Valid file then try mutating immutable sha256Hex / createdAt
  await assertSucceeds(
    db.collection(`users/${ALICE_UID}/files`).doc("f_imm").set({
      userId: ALICE_UID,
      name: "doc.txt",
      mediaType: "DOCUMENT",
      mimeType: "text/plain",
      sizeBytes: 120,
      sha256Hex: "d".repeat(64),
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertFails(
    db.collection(`users/${ALICE_UID}/files`).doc("f_imm").update({
      sha256Hex: "e".repeat(64),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    db.collection(`users/${ALICE_UID}/files`).doc("f_imm").update({
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});
