const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ADMIN_UID = "admin_tamim";
const ADMIN_EMAIL = "tamimvhzh@gmail.com";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";
const KEY_1DAY = "TAMIM-EDIT-1DAY-A7K9P";
const KEY_5DAY = "TAMIM-EDIT-5DAY-Z9Q2M";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function adminContext() {
  return testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  });
}

function unverifiedAdminSpoofContext() {
  return testEnv.authenticatedContext("spoof_uid", {
    email: ADMIN_EMAIL,
    email_verified: false,
  });
}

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
  await assertFails(db.collection("accessKeys").doc(KEY_1DAY).get());
  await assertFails(db.collection("accessKeys").get());
  await assertFails(db.collection("users").doc(ALICE_UID).get());
  await assertFails(db.collection("appConfig").doc("public").get());
  await assertFails(
    db.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Anon",
      email: "anon@example.com",
      banned: false,
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Email spoofing (email_verified=false) cannot obtain admin privileges", async () => {
  const spoofDb = unverifiedAdminSpoofContext().firestore();
  const past = new Date(Date.now() - 1000);
  await assertFails(
    spoofDb.collection("accessKeys").doc(KEY_1DAY).set({
      durationDays: 1,
      status: "ACTIVE",
      createdBy: "spoof_uid",
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertFails(spoofDb.collection("users").get());
  await assertFails(
    spoofDb.collection("appConfig").doc("public").set({
      telegramUrl: "https://t.me/spoof",
      supportMessage: "Spoof",
      updatedAt: past,
    })
  );
});

test("Second admin email biddutsheikh500@gmail.com has verified admin access only when verified", async () => {
  const past = new Date(Date.now() - 1000);
  const secondAdminDb = testEnv.authenticatedContext("admin_biddut", {
    email: "biddutsheikh500@gmail.com",
    email_verified: true,
  }).firestore();
  const spoofSecondAdminDb = testEnv.authenticatedContext("spoof_biddut", {
    email: "biddutsheikh500@gmail.com",
    email_verified: false,
  }).firestore();

  await assertSucceeds(
    secondAdminDb.collection("appConfig").doc("public").set({
      telegramUrl: "https://t.me/Tamim_supports",
      supportMessage: "Support via @Tamim_supports",
      updatedAt: past,
    })
  );
  await assertSucceeds(secondAdminDb.collection("users").get());
  await assertFails(spoofSecondAdminDb.collection("users").get());
});

test("Admin can create keys, update appConfig, ban users, and list collections", async () => {
  const db = adminContext().firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    db.collection("accessKeys").doc(KEY_1DAY).set({
      durationDays: 1,
      status: "ACTIVE",
      note: "VIP customer",
      createdBy: ADMIN_UID,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Reject malformed key code
  await assertFails(
    db.collection("accessKeys").doc("BAD-KEY").set({
      durationDays: 1,
      status: "ACTIVE",
      createdBy: ADMIN_UID,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Reject @DocumentId `id` field
  await assertFails(
    db.collection("accessKeys").doc(KEY_5DAY).set({
      id: KEY_5DAY,
      durationDays: 5,
      status: "ACTIVE",
      createdBy: ADMIN_UID,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Admin updates Telegram config
  await assertSucceeds(
    db.collection("appConfig").doc("public").set({
      telegramUrl: "https://t.me/tamim_auto_edit_ai",
      supportMessage: "পাসওয়ার্ড বা হেল্পের জন্য টেলিগ্রামে মেসেজ দিন।",
      updatedAt: past,
    })
  );

  // Admin can list all keys and users
  await assertSucceeds(db.collection("accessKeys").get());
  await assertSucceeds(db.collection("users").get());
});

test("User can create profile, atomically claim unbound ACTIVE key, and read own data only", async () => {
  const adminDb = adminContext().firestore();
  const past = new Date(Date.now() - 10000);
  await assertSucceeds(
    adminDb.collection("accessKeys").doc(KEY_1DAY).set({
      durationDays: 1,
      status: "ACTIVE",
      createdBy: ADMIN_UID,
      createdAt: past,
      updatedAt: past,
    })
  );

  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, {
    email: "bob@example.com",
    email_verified: true,
  }).firestore();

  // Alice creates her own profile (cannot self-assign banned=true or activeKeyCode)
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: "alice@example.com",
      banned: false,
      activeKeyCode: KEY_1DAY,
      expiresAtMillis: Date.now() + 86400000,
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: "alice@example.com",
      banned: false,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Atomic batch claim: key + user profile
  const expiresAt = Date.now() + 86400000 - 10000;
  const claimNow = new Date(Date.now() - 1000);
  const batch = aliceDb.batch();
  batch.update(aliceDb.collection("accessKeys").doc(KEY_1DAY), {
    boundUserId: ALICE_UID,
    boundUserEmail: "alice@example.com",
    boundUserName: "Alice",
    activatedAt: claimNow,
    expiresAtMillis: expiresAt,
    updatedAt: claimNow,
  });
  batch.update(aliceDb.collection("users").doc(ALICE_UID), {
    displayName: "Alice",
    email: "alice@example.com",
    activeKeyCode: KEY_1DAY,
    expiresAtMillis: expiresAt,
    updatedAt: claimNow,
  });
  await assertSucceeds(batch.commit());

  // Filtered query matching Kotlin repository succeeds; unfiltered fails
  await assertSucceeds(
    aliceDb.collection("accessKeys").where("boundUserId", "==", ALICE_UID).get()
  );
  await assertFails(aliceDb.collection("accessKeys").get());

  // Bob cannot claim Alice's already-bound key or read Alice's profile
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("accessKeys").doc(KEY_1DAY).update({
      boundUserId: BOB_UID,
      boundUserEmail: "bob@example.com",
      boundUserName: "Bob",
      activatedAt: new Date(Date.now() - 500),
      expiresAtMillis: Date.now() + 86400000 - 10000,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Banned user cannot update profile or claim keys, and cannot unban self", async () => {
  const adminDb = adminContext().firestore();
  const past = new Date(Date.now() - 10000);
  await adminDb.collection("accessKeys").doc(KEY_5DAY).set({
    durationDays: 5,
    status: "ACTIVE",
    createdBy: ADMIN_UID,
    createdAt: past,
    updatedAt: past,
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await aliceDb.collection("users").doc(ALICE_UID).set({
    userId: ALICE_UID,
    displayName: "Alice",
    email: "alice@example.com",
    banned: false,
    createdAt: past,
    updatedAt: past,
  });

  // Admin bans Alice
  await assertSucceeds(
    adminDb.collection("users").doc(ALICE_UID).update({
      banned: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Alice cannot unban herself or update display name
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      banned: false,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "Hacker",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Tampered expiry or future timestamps are rejected", async () => {
  const adminDb = adminContext().firestore();
  const past = new Date(Date.now() - 10000);
  await adminDb.collection("accessKeys").doc(KEY_1DAY).set({
    durationDays: 1,
    status: "ACTIVE",
    createdBy: ADMIN_UID,
    createdAt: past,
    updatedAt: past,
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  // Try setting 10-day expiry on a 1-day key
  await assertFails(
    aliceDb.collection("accessKeys").doc(KEY_1DAY).update({
      boundUserId: ALICE_UID,
      boundUserEmail: "alice@example.com",
      boundUserName: "Alice",
      activatedAt: new Date(Date.now() - 1000),
      expiresAtMillis: Date.now() + 10 * 86400000,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  // Try future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: "alice@example.com",
      banned: false,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});
