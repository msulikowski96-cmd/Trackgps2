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

test("Unauthenticated user cannot read or write any user collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      routeCount: 1,
      dayCount: 0,
      vehicleCount: 0,
      lastSyncAtMillis: 1700000000000,
      appVersion: "1.00",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("route_groups").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("day_sessions").get());
});

test("Owner can create, update, and list UserProfile, routes, stops, sessions, vehicles, refills, services, preferences", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const updated = new Date(Date.now() - 1000);

  // 1. UserProfile create & partial update
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Jan Kowalski",
      email: "jan@example.com",
      routeCount: 1,
      dayCount: 1,
      vehicleCount: 1,
      lastSyncAtMillis: 1700000000000,
      appVersion: "1.00",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      routeCount: 2,
      lastSyncAtMillis: 1700000100000,
      updatedAt: updated,
    })
  );

  // Reject UserProfile collection list & immutable createdAt tampering
  await assertFails(aliceDb.collection("users").get());
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: updated,
      updatedAt: updated,
    })
  );

  // 2. RouteGroup & RouteStop
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("route_groups").doc("grp_1").set({
      userId: ALICE_UID,
      localId: 1,
      name: "Trasa Poranna",
      groupCreatedAt: 1700000000000,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("route_groups").get()
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("route_stops").doc("stop_1").set({
      userId: ALICE_UID,
      localId: 10,
      groupKey: "grp_1",
      groupLocalId: 1,
      name: "Klient A",
      address: "Marszałkowska 1, Warszawa",
      latitude: 52.2297,
      longitude: 21.0122,
      orderIndex: 0,
      note: "Brama nr 2",
      geocodeFailedFlag: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  // 3. DaySession
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("day_sessions").doc("day_2026_12_18_1").set({
      userId: ALICE_UID,
      localId: 5,
      dateString: "2026-12-18",
      formattedDate: "18 grudnia 2026",
      startTime: 1700000000000,
      endTime: 1700020000000,
      totalDistanceMeters: 12450.5,
      activeFlag: false,
      tripCount: 1,
      placeCount: 1,
      startOdometerKm: 120000,
      endOdometerKm: 120012.5,
      trips: [{ startTime: 1700000000000, endTime: 1700010000000, distanceMeters: 12450.5 }],
      places: [{ placeName: "Klient A", latitude: 52.2297, longitude: 21.0122 }],
      stopVisits: [],
      points: [{ latitude: 52.2297, longitude: 21.0122, timestamp: 1700000000000 }],
      createdAt: created,
      updatedAt: created,
    })
  );

  // 4. Vehicle, FuelRefill, ServiceEntry, Preferences
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("vehicles").doc("veh_1").set({
      userId: ALICE_UID,
      localId: 1,
      name: "Skoda Octavia",
      licensePlate: "WA12345",
      odometerKm: 120012.5,
      fuelType: "DIESEL",
      defaultFlag: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("fuel_refills").doc("refill_1").set({
      userId: ALICE_UID,
      vehicleKey: "veh_1",
      dateMillis: 1700000000000,
      liters: 45.2,
      pricePerLiter: 6.49,
      totalCost: 293.35,
      odometerKm: 120000,
      fullTankFlag: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("service_entries").doc("svc_1").set({
      userId: ALICE_UID,
      vehicleKey: "veh_1",
      dateMillis: 1700000000000,
      title: "Wymiana oleju",
      cost: 420.0,
      odometerKm: 119500,
      category: "OIL_FILTERS",
      notes: "5W30",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("preferences").doc("parked_car").set({
      userId: ALICE_UID,
      prefType: "parked_car",
      data: { latitude: 52.23, longitude: 21.01, savedAt: 1700000000000, automatic: false },
      createdAt: created,
      updatedAt: created,
    })
  );
});

test("Cross-user access and invalid/ghost payloads are rejected", async () => {
  const created = new Date(Date.now() - 10000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(BOB_UID).collection("route_groups").doc("bob_grp").set({
      userId: BOB_UID,
      localId: 1,
      name: "Bob Route",
      groupCreatedAt: 1700000000000,
      createdAt: created,
      updatedAt: created,
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();

  // Cross-user read, list, update, delete must fail
  await assertFails(aliceDb.collection("users").doc(BOB_UID).get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("route_groups").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("route_groups").doc("bob_grp").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("route_groups").doc("bob_grp").delete());

  // Ghost key ("id" or "isAdmin") must fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("route_groups").doc("grp_ghost").set({
      id: "grp_ghost",
      userId: ALICE_UID,
      localId: 2,
      name: "Ghost",
      groupCreatedAt: 1700000000000,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Future timestamp must fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("route_groups").doc("grp_future").set({
      userId: ALICE_UID,
      localId: 3,
      name: "Future",
      groupCreatedAt: 1700000000000,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: created,
    })
  );

  // Spoofed userId inside own subcollection must fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("route_groups").doc("grp_spoof").set({
      userId: BOB_UID,
      localId: 4,
      name: "Spoof",
      groupCreatedAt: 1700000000000,
      createdAt: created,
      updatedAt: created,
    })
  );
});

test("Optimized queries with ordering, pagination limits, and batched writes succeed for owner", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  // Batched write for Alice
  const batch = aliceDb.batch();
  for (let i = 1; i <= 5; i++) {
    const docRef = aliceDb.collection("users").doc(ALICE_UID).collection("day_sessions").doc(`session_${i}`);
    batch.set(docRef, {
      userId: ALICE_UID,
      localId: i,
      dateString: `2026-12-1${i}`,
      formattedDate: `1${i} grudnia 2026`,
      startTime: 1700000000000 + i * 1000,
      endTime: 1700020000000 + i * 1000,
      totalDistanceMeters: 1000.0 * i,
      activeFlag: false,
      tripCount: 1,
      placeCount: 1,
      startOdometerKm: 10000,
      endOdometerKm: 10000 + i,
      trips: [],
      places: [],
      stopVisits: [],
      points: [],
      createdAt: created,
      updatedAt: created,
    });
  }
  await assertSucceeds(batch.commit());

  // Ordered + limited query
  const querySnapshot = await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("day_sessions")
      .orderBy("startTime", "desc")
      .limit(3)
      .get()
  );
  if (querySnapshot.size !== 3) {
    throw new Error(`Expected 3 documents, got ${querySnapshot.size}`);
  }

  // Bob cannot run ordered queries against Alice's collection
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("day_sessions")
      .orderBy("startTime", "desc")
      .limit(3)
      .get()
  );

  // Mixed batch attempting to write to both Alice and Bob fails atomically
  const maliciousBatch = aliceDb.batch();
  maliciousBatch.set(aliceDb.collection("users").doc(ALICE_UID).collection("route_groups").doc("alice_grp_2"), {
    userId: ALICE_UID,
    localId: 2,
    name: "Valid Alice",
    groupCreatedAt: 1700000000000,
    createdAt: created,
    updatedAt: created,
  });
  maliciousBatch.set(aliceDb.collection("users").doc(BOB_UID).collection("route_groups").doc("bob_grp_malicious"), {
    userId: BOB_UID,
    localId: 99,
    name: "Malicious Bob write",
    groupCreatedAt: 1700000000000,
    createdAt: created,
    updatedAt: created,
  });
  await assertFails(maliciousBatch.commit());
});

