const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_1";
const BOB_UID = "bob_uid_2";
const OWNER_UID = "owner_uid_99";
const OWNER_EMAIL = "rakeshben35@gmail.com";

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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated reads and writes are denied across collections", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("projects").get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).get());
  await assertFails(unauth.collection("jobs").get());
  await assertFails(
    unauth.collection("projects").doc("proj_1").set({
      ownerId: ALICE_UID,
      name: "Unauth App",
      sourceType: "APK_FILE",
      status: "COMPLETED",
      activeVersion: 1,
      fileCount: 2,
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("User registration prevents self-assigned admin role, future timestamps, and spoofing", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      email: "alice@example.com",
      displayName: "Alice",
      role: "user",
      status: "active",
      aiRequestsCount: 0,
      projectsCount: 0,
      apkUploadsCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // User cannot escalate own role or status
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      role: "admin",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Future timestamp rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "FutureAlice",
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Unverified spoofed owner email cannot claim owner role
  const spoofDb = testEnv.authenticatedContext("spoof_uid", {
    email: OWNER_EMAIL,
    email_verified: false,
  }).firestore();
  await assertFails(
    spoofDb.collection("users").doc("spoof_uid").set({
      userId: "spoof_uid",
      email: OWNER_EMAIL,
      displayName: "Spoof",
      role: "owner",
      status: "active",
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Projects enforce owner isolation, partial updates, Kotlin payload parity, and filtered queries", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_alice").set({
      ownerId: ALICE_UID,
      ownerEmail: "alice@example.com",
      name: "Demo APK",
      sourceType: "APK_FILE",
      sourceLocation: "demo.apk",
      status: "COMPLETED",
      summary: "Parsed 120 classes",
      verifiedEvidenceText: "Manifest + DEX facts",
      aiInferredText: "Architecture summary",
      activeVersion: 1,
      fileCount: 4,
      apkPackageName: "com.demo.app",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Partial update preserving createdAt & ownerId succeeds
  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_alice").update({
      name: "Demo APK v2",
      status: "COMPLETED",
      summary: "Updated v2",
      verifiedEvidenceText: "Manifest + DEX facts",
      aiInferredText: "Updated summary",
      activeVersion: 2,
      fileCount: 6,
      apkPackageName: "com.demo.app",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Immutable createdAt mutation fails
  await assertFails(
    aliceDb.collection("projects").doc("proj_alice").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Filtered query matching Kotlin repository succeeds; unfiltered fails
  await assertSucceeds(
    aliceDb.collection("projects").where("ownerId", "==", ALICE_UID).get()
  );
  await assertFails(aliceDb.collection("projects").get());

  // Cross-user read & update fails
  await assertFails(bobDb.collection("projects").doc("proj_alice").get());
  await assertFails(
    bobDb.collection("projects").doc("proj_alice").update({
      name: "Hijacked",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Ghost field (`id`) rejected
  await assertFails(
    aliceDb.collection("projects").doc("proj_bad").set({
      id: "proj_bad",
      ownerId: ALICE_UID,
      name: "Bad",
      sourceType: "APK_FILE",
      status: "COMPLETED",
      activeVersion: 1,
      fileCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Jobs collection enforces user-scoped reads/creates and admin-only updates", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.collection("jobs").doc("job_1").set({
      userId: ALICE_UID,
      projectId: "proj_alice",
      projectName: "Demo APK",
      sourceType: "APK_FILE",
      status: "COMPLETED",
      progress: 100,
      logsSummary: "Parsed APK",
      outputSummary: "Done",
      errorMessage: "",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("jobs").where("userId", "==", ALICE_UID).get()
  );
  await assertFails(aliceDb.collection("jobs").get());
  await assertFails(bobDb.collection("jobs").doc("job_1").get());
  await assertFails(
    aliceDb.collection("jobs").doc("job_1").update({
      status: "FAILED",
      updatedAt: new Date(Date.now() - 200),
    })
  );
});

test("Verified owner admin can bootstrap admin record, manage users, and update platform settings", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const t = new Date(Date.now() - 5000);
    await ctx.firestore().collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      email: "alice@example.com",
      displayName: "Alice",
      role: "user",
      status: "active",
      createdAt: t,
      updatedAt: t,
    });
  });

  const ownerDb = testEnv.authenticatedContext(OWNER_UID, {
    email: OWNER_EMAIL,
    email_verified: true,
  }).firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(
    ownerDb.collection("admins").doc(OWNER_UID).set({
      userId: OWNER_UID,
      email: OWNER_EMAIL,
      createdAt: now,
    })
  );
  await assertSucceeds(ownerDb.collection("users").get());
  await assertSucceeds(
    ownerDb.collection("users").doc(ALICE_UID).update({
      status: "blocked",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertSucceeds(
    ownerDb.collection("platform_settings").doc("global").set({
      defaultModel: "gemini-4-hydrogen",
      maxUploadMb: 50,
      customEndpointsEnabled: true,
      maintenanceMode: false,
      updatedBy: OWNER_UID,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});
