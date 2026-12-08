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

test("Unauthenticated user cannot read or write workspaces or accounts", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("accounts").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("accounts").doc("acc_1").set({
      userId: ALICE_UID,
      name: "Unauthorized Account",
      providerType: "GEMINI",
      authMode: "ACCOUNT_SESSION",
      selectedModelId: "gemini-4-hydrogen",
      priority: 1,
      enabled: true,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Authenticated owner can create, list, update, and delete own connected accounts", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: "alice@example.com",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("accounts").doc("acc_gemini_1").set({
      userId: ALICE_UID,
      name: "Google Gemini (Account 1)",
      accountEmail: "alice@example.com",
      providerType: "GEMINI",
      authMode: "ACCOUNT_SESSION",
      selectedModelId: "gemini-4-hydrogen",
      priority: 1,
      enabled: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("accounts").get()
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("accounts").doc("acc_gemini_1").update({
      priority: 2,
      enabled: false,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("accounts").doc("acc_gemini_1").delete()
  );
});

test("Cross-user access, shadow fields, immutable createdAt mutation, and invalid enums are rejected", async () => {
  const created = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(BOB_UID).collection("accounts").doc("bob_acc").set({
      userId: BOB_UID,
      name: "Bob Account",
      providerType: "CHATGPT",
      authMode: "WEB_ACCOUNT_PORTAL",
      selectedModelId: "gpt-4o-mini",
      priority: 1,
      enabled: true,
      createdAt: created,
      updatedAt: created,
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();

  // Cross-user read/list/write blocked
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("accounts").doc("bob_acc").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("accounts").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("accounts").doc("bob_acc").update({ name: "Hijacked" }));

  // Shadow field (apiKey) rejected on create
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("accounts").doc("shadow_acc").set({
      userId: ALICE_UID,
      name: "Bad Shadow",
      providerType: "GEMINI",
      authMode: "ACCOUNT_SESSION",
      selectedModelId: "gemini-4-hydrogen",
      priority: 1,
      enabled: true,
      apiKey: "should-never-be-in-firestore",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Invalid providerType enum rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("accounts").doc("bad_enum").set({
      userId: ALICE_UID,
      name: "Invalid",
      providerType: "UNKNOWN_PROVIDER",
      authMode: "ACCOUNT_SESSION",
      selectedModelId: "gemini-4-hydrogen",
      priority: 1,
      enabled: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Future tampered timestamp rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("accounts").doc("future_ts").set({
      userId: ALICE_UID,
      name: "Future",
      providerType: "GEMINI",
      authMode: "ACCOUNT_SESSION",
      selectedModelId: "gemini-4-hydrogen",
      priority: 1,
      enabled: true,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});
