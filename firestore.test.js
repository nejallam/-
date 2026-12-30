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
  const db = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);

  await assertFails(db.collection("users").doc(ALICE_UID).collection("expenses").get());
  await assertFails(
    db.collection("users").doc(ALICE_UID).collection("expenses").doc("exp_1").set({
      userId: ALICE_UID,
      title: "خبز وحليب",
      amount: 25,
      category: "FOOD",
      entryType: "PURCHASE",
      purchased: true,
      monthKey: "2026-12",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(db.collection("users").doc(ALICE_UID).collection("settings").doc("preferences").get());
  await assertFails(db.collection("users").doc(ALICE_UID).collection("budgets").doc("2026-12").get());
});

test("Owner can create, read, list, update, and delete expenses matching Kotlin model", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const updated = new Date(Date.now() - 1000);

  const expRef = aliceDb.collection("users").doc(ALICE_UID).collection("expenses").doc("exp_1");
  await assertSucceeds(
    expRef.set({
      userId: ALICE_UID,
      title: "خضار وفواكه",
      amount: 85.5,
      category: "FOOD",
      entryType: "PURCHASE",
      purchased: true,
      monthKey: "2026-12",
      transcript: "اشتريت خضار وفواكه بـ 85 درهم ونصف",
      storeName: "السوق المركزي",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Requirement without optional transcript or storeName
  const reqRef = aliceDb.collection("users").doc(ALICE_UID).collection("expenses").doc("req_1");
  await assertSucceeds(
    reqRef.set({
      userId: ALICE_UID,
      title: "فاتورة الكهرباء",
      amount: 240,
      category: "BILLS",
      entryType: "REQUIREMENT",
      purchased: false,
      monthKey: "2026-12",
      createdAt: created,
      updatedAt: created,
    })
  );

  // List query matching repository: where("monthKey", "==", "2026-12")
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("expenses").where("monthKey", "==", "2026-12").get()
  );

  // Mark requirement as purchased (partial update preserving createdAt & userId)
  await assertSucceeds(
    reqRef.update({
      purchased: true,
      entryType: "PURCHASE",
      updatedAt: updated,
    })
  );

  // Update and clear storeName
  await assertSucceeds(
    reqRef.update({
      storeName: "مرجان",
      updatedAt: updated,
    })
  );
  await assertSucceeds(
    reqRef.update({
      storeName: null,
      updatedAt: updated,
    })
  );
  // Reject oversized storeName (> 80 chars)
  await assertFails(
    reqRef.update({
      storeName: "أ".repeat(81),
      updatedAt: updated,
    })
  );

  // Reject ghost field / @DocumentId 'id' injection
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("expenses").doc("exp_bad").set({
      id: "exp_bad",
      userId: ALICE_UID,
      title: "اختبار",
      amount: 10,
      category: "OTHER",
      entryType: "PURCHASE",
      purchased: true,
      monthKey: "2026-12",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject invalid category
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("expenses").doc("exp_cat").set({
      userId: ALICE_UID,
      title: "اختبار",
      amount: 10,
      category: "INVALID_CAT",
      entryType: "PURCHASE",
      purchased: true,
      monthKey: "2026-12",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("expenses").doc("exp_future").set({
      userId: ALICE_UID,
      title: "مستقبلي",
      amount: 10,
      category: "OTHER",
      entryType: "PURCHASE",
      purchased: true,
      monthKey: "2026-12",
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Reject immutable createdAt mutation
  await assertFails(
    expRef.update({
      createdAt: updated,
      updatedAt: updated,
    })
  );

  await assertSucceeds(expRef.delete());
});

test("Cross-user access is strictly denied", async () => {
  const created = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const adminDb = ctx.firestore();
    await adminDb.collection("users").doc(BOB_UID).collection("expenses").doc("bob_1").set({
      userId: BOB_UID,
      title: "بنزين",
      amount: 150,
      category: "TRANSPORT",
      entryType: "PURCHASE",
      purchased: true,
      monthKey: "2026-12",
      createdAt: created,
      updatedAt: created,
    });
    await adminDb.collection("users").doc(BOB_UID).collection("settings").doc("preferences").set({
      userId: BOB_UID,
      monthlyBudget: 5000,
      currency: "د.م.",
      voiceLocale: "ar-MA",
      ttsEnabled: true,
      createdAt: created,
      updatedAt: created,
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("expenses").doc("bob_1").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("expenses").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("expenses").doc("bob_1").delete());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("settings").doc("preferences").get());
});

test("Owner can manage preferences and monthly budget documents", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);
  const updated = new Date(Date.now() - 1000);

  const prefsRef = aliceDb.collection("users").doc(ALICE_UID).collection("settings").doc("preferences");
  await assertSucceeds(
    prefsRef.set({
      userId: ALICE_UID,
      monthlyBudget: 4000,
      currency: "ر.س.",
      voiceLocale: "ar-SA",
      ttsEnabled: true,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    prefsRef.update({
      monthlyBudget: 5500,
      updatedAt: updated,
    })
  );
  // Reject wrong settings doc ID
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("settings").doc("other").set({
      userId: ALICE_UID,
      monthlyBudget: 4000,
      currency: "ر.س.",
      voiceLocale: "ar-SA",
      ttsEnabled: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  const budgetRef = aliceDb.collection("users").doc(ALICE_UID).collection("budgets").doc("2026-12");
  await assertSucceeds(
    budgetRef.set({
      userId: ALICE_UID,
      monthKey: "2026-12",
      budgetLimit: 6000,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    budgetRef.update({
      budgetLimit: 6500,
      updatedAt: updated,
    })
  );
  // Reject mismatched monthKey
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("budgets").doc("2026-11").set({
      userId: ALICE_UID,
      monthKey: "2026-12",
      budgetLimit: 6000,
      createdAt: created,
      updatedAt: created,
    })
  );
});
