const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_eco_123";
const BOB_UID = "bob_eco_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validDrivePayload(userId, overrides = {}) {
  const ts = new Date(Date.now() - 5000);
  return {
    userId,
    startedAtMs: Date.now() - 600000,
    durationSec: 600,
    distanceKm: 8.4,
    avgSpeedKmh: 50.4,
    maxSpeedKmh: 82.0,
    ecoScore: 86,
    harshAccelCount: 1,
    harshBrakeCount: 1,
    sharpTurnCount: 0,
    peakAccelG: 0.42,
    peakBrakeG: 0.48,
    peakLateralG: 0.25,
    sensorSource: "GPS_AND_SENSORS",
    events: [
      {
        type: "HARSH_ACCEL",
        intensityG: 0.42,
        speedKmh: 38.0,
        offsetSec: 120,
      },
    ],
    coachingTips: [],
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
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

test("Unauthenticated user cannot read or write drives", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("drives").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("drives")
      .doc("drive_1")
      .set(validDrivePayload(ALICE_UID))
  );
});

test("Authenticated owner can create, list, update coaching, and delete drive", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const col = aliceDb.collection("users").doc(ALICE_UID).collection("drives");

  // Empty collection list succeeds
  await assertSucceeds(col.orderBy("startedAtMs", "desc").get());

  // Create valid drive (no @DocumentId `id` key)
  await assertSucceeds(col.doc("drive_1").set(validDrivePayload(ALICE_UID)));

  // List query matching Kotlin repository
  await assertSucceeds(col.orderBy("startedAtMs", "desc").get());

  // Partial update with AI coaching fields succeeds
  await assertSucceeds(
    col.doc("drive_1").update({
      coachingSummary: "Smooth overall trip with gentle cornering.",
      coachingHighlight: "Zero sharp turns recorded.",
      coachingTips: [
        "Roll onto the throttle gradually from traffic lights.",
        "Ease off the gas earlier when approaching red lights.",
      ],
      estimatedFuelSavedPct: 9.5,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject immutable field mutation (ecoScore / createdAt)
  await assertFails(
    col.doc("drive_1").update({
      ecoScore: 100,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject unexpected @DocumentId field on create
  await assertFails(
    col.doc("drive_bad_id").set({
      id: "drive_bad_id",
      ...validDrivePayload(ALICE_UID),
    })
  );

  // Reject shadow ghost field on create
  await assertFails(
    col.doc("drive_ghost").set({
      ...validDrivePayload(ALICE_UID),
      isAdmin: true,
    })
  );

  // Reject invalid ecoScore (> 100)
  await assertFails(
    col.doc("drive_score").set(validDrivePayload(ALICE_UID, { ecoScore: 150 }))
  );

  // Reject future timestamp
  await assertFails(
    col.doc("drive_future").set(
      validDrivePayload(ALICE_UID, {
        createdAt: new Date(Date.now() + 60000),
        updatedAt: new Date(Date.now() + 60000),
      })
    )
  );

  // Owner can delete drive
  await assertSucceeds(col.doc("drive_1").delete());
});

test("Cross-user access is strictly denied", async () => {
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertSucceeds(
    bobDb
      .collection("users")
      .doc(BOB_UID)
      .collection("drives")
      .doc("bob_drive_1")
      .set(validDrivePayload(BOB_UID))
  );

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobCol = aliceDb.collection("users").doc(BOB_UID).collection("drives");

  await assertFails(bobCol.get());
  await assertFails(bobCol.doc("bob_drive_1").get());
  await assertFails(
    bobCol.doc("bob_drive_1").update({
      coachingSummary: "Hijacked",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(bobCol.doc("bob_drive_1").delete());
  await assertFails(
    bobCol.doc("spoof").set(validDrivePayload(ALICE_UID))
  );
});
