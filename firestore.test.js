const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_pilot_1";
const BOB_UID = "bob_driver_2";
const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validProfile(uid, ts) {
  return {
    userId: uid,
    displayName: "Atlas Pilot",
    avatarColorHex: "#2EC4B6",
    vehicleAccentHex: "#FF9F1C",
    level: 1,
    xp: 0,
    kills: 0,
    bossesDefeated: 0,
    wood: 10,
    stone: 10,
    crystal: 2,
    scrap: 5,
    fuel: 100,
    weaponLevel: 1,
    armorLevel: 1,
    vehicleLevel: 1,
    planeLevel: 1,
    discoveredWaystones: ["RIDGEVIEW"],
    lastX: 0.0,
    lastY: 18.5,
    lastZ: 0.0,
    lastBiome: "HIGHLANDS",
    createdAt: ts,
    updatedAt: ts,
  };
}

function validPresence(uid, sectorKey, ts) {
  return {
    uid,
    displayName: "Atlas Pilot",
    mode: "SUV",
    accentHex: "#FF9F1C",
    x: 120.5,
    y: 18.0,
    z: -44.2,
    vx: 14.2,
    vz: -3.5,
    yaw: 0.45,
    pitch: 0.02,
    roll: -0.04,
    hp: 100,
    maxHp: 100,
    actionState: "BOOST",
    sectorKey,
    updatedAt: ts,
  };
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: { rules, host: emulatorHost, port: emulatorPort },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated users are denied all collections", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  const ts = new Date(Date.now() - 1000);
  await assertFails(unauth.collection("users").doc(ALICE_UID).get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).set(validProfile(ALICE_UID, ts)));
  await assertFails(unauth.collection("sectors").doc("s_0_0").collection("players").where("sectorKey", "==", "s_0_0").get());
  await assertFails(unauth.collection("bosses").where("active", "==", true).get());
  await assertFails(unauth.collection("beacons").where("active", "==", true).get());
});

test("Player profile enforces owner isolation, immutable fields, and future timestamp rejection", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = new Date(Date.now() - 5000);

  await assertSucceeds(alice.collection("users").doc(ALICE_UID).set(validProfile(ALICE_UID, ts)));
  await assertSucceeds(alice.collection("users").doc(ALICE_UID).get());
  await assertSucceeds(alice.collection("users").where("userId", "==", ALICE_UID).get());
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).update({
      wood: 25,
      xp: 150,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Bob cannot read or mutate Alice's profile
  await assertFails(bob.collection("users").doc(ALICE_UID).get());
  await assertFails(bob.collection("users").doc(ALICE_UID).update({ wood: 999, updatedAt: new Date(Date.now() - 1000) }));

  // Immutable createdAt and ghost field rejected
  await assertFails(alice.collection("users").doc(ALICE_UID).update({ createdAt: new Date(Date.now() - 500) }));
  await assertFails(alice.collection("users").doc(ALICE_UID).update({ isAdmin: true, updatedAt: new Date(Date.now() - 1000) }));

  // Future timestamp rejected
  await assertFails(alice.collection("users").doc(ALICE_UID).update({ updatedAt: new Date(Date.now() + 60000) }));
});

test("Sector presence allows authenticated reads with sectorKey filter and owner-only writes", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = new Date(Date.now() - 1000);
  const sector = "s_0_0";

  await assertSucceeds(
    alice.collection("sectors").doc(sector).collection("players").doc(ALICE_UID).set(validPresence(ALICE_UID, sector, ts))
  );

  // Filtered query matches rule
  await assertSucceeds(
    bob.collection("sectors").doc(sector).collection("players").where("sectorKey", "==", sector).get()
  );

  // Unfiltered query denied
  await assertFails(
    bob.collection("sectors").doc(sector).collection("players").get()
  );

  // Bob cannot hijack Alice's presence
  await assertFails(
    bob.collection("sectors").doc(sector).collection("players").doc(ALICE_UID).update({ x: 500, updatedAt: ts })
  );

  // Mismatched sectorKey denied
  await assertFails(
    bob.collection("sectors").doc(sector).collection("players").doc(BOB_UID).set(validPresence(BOB_UID, "s_9_9", ts))
  );
});

test("World bosses support shared raid damage while protecting immutable identity", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = new Date(Date.now() - 1000);

  const boss = {
    bossId: "boss_highlands",
    biome: "HIGHLANDS",
    name: "Verdant Colossus",
    x: 420.0,
    z: -380.0,
    hp: 2500,
    maxHp: 2500,
    phase: 1,
    lastAttackerUid: ALICE_UID,
    lastAttackerName: "Alice",
    defeatedCount: 0,
    active: true,
    updatedAt: ts,
  };

  await assertSucceeds(alice.collection("bosses").doc("boss_highlands").set(boss));
  await assertSucceeds(bob.collection("bosses").where("active", "==", true).get());
  await assertFails(bob.collection("bosses").get());

  // Bob can deal valid combat damage claiming himself as lastAttackerUid
  await assertSucceeds(
    bob.collection("bosses").doc("boss_highlands").update({
      hp: 2250,
      lastAttackerUid: BOB_UID,
      lastAttackerName: "Bob",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Cannot spoof attacker UID or exceed maxHp or delete boss
  await assertFails(
    bob.collection("bosses").doc("boss_highlands").update({
      hp: 1000,
      lastAttackerUid: ALICE_UID,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    bob.collection("bosses").doc("boss_highlands").update({
      hp: 99999,
      lastAttackerUid: BOB_UID,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(alice.collection("bosses").doc("boss_highlands").delete());
});

test("World beacons enforce owner delete and filtered active queries", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = new Date(Date.now() - 1000);

  await assertSucceeds(
    alice.collection("beacons").doc("b_1").set({
      ownerUid: ALICE_UID,
      ownerName: "Alice",
      label: "Rally Meet",
      biome: "COAST",
      colorHex: "#2EC4B6",
      x: 320.0,
      y: 12.0,
      z: 210.0,
      active: true,
      createdAt: ts,
    })
  );

  await assertSucceeds(bob.collection("beacons").where("active", "==", true).get());
  await assertFails(bob.collection("beacons").get());
  await assertFails(bob.collection("beacons").doc("b_1").delete());
  await assertSucceeds(alice.collection("beacons").doc("b_1").delete());
});
