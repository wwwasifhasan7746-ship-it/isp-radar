const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ADMIN_UID = "admin_uid_1";
const CUSTOMER_UID = "customer_uid_2";
const INTRUDER_UID = "intruder_uid_3";
const CODE = "482910";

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

function pastDate(offsetMs = 2000) {
  return new Date(Date.now() - offsetMs);
}

test("Unauthenticated users cannot read or write remote_sessions", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("remote_sessions").doc(CODE).get());
  await assertFails(
    unauthDb.collection("remote_sessions").where("participantUids", "array-contains", ADMIN_UID).get()
  );
  await assertFails(
    unauthDb.collection("remote_sessions").doc(CODE).set({
      code: CODE,
      adminUid: ADMIN_UID,
      adminName: "ISP Admin",
      status: "WAITING",
      participantUids: [ADMIN_UID],
      expiresAtEpochMs: Date.now() + 600000,
      sessionDeadlineEpochMs: 0,
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );
});

test("Admin creates valid 6-digit WAITING session; invalid doc IDs, future timestamps, and ghost fields fail", async () => {
  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();

  await assertSucceeds(
    adminDb.collection("remote_sessions").doc(CODE).set({
      code: CODE,
      adminUid: ADMIN_UID,
      adminName: "Alex Support",
      status: "WAITING",
      participantUids: [ADMIN_UID],
      expiresAtEpochMs: Date.now() + 600000,
      sessionDeadlineEpochMs: 0,
      lastActionSummary: "Generated 6-digit code",
      createdAt: pastDate(3000),
      updatedAt: pastDate(3000),
    })
  );

  // Reject non-6-digit doc ID
  await assertFails(
    adminDb.collection("remote_sessions").doc("12345").set({
      code: "12345",
      adminUid: ADMIN_UID,
      adminName: "Alex Support",
      status: "WAITING",
      participantUids: [ADMIN_UID],
      expiresAtEpochMs: Date.now() + 600000,
      sessionDeadlineEpochMs: 0,
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );

  // Reject future timestamp
  await assertFails(
    adminDb.collection("remote_sessions").doc("999111").set({
      code: "999111",
      adminUid: ADMIN_UID,
      adminName: "Alex Support",
      status: "WAITING",
      participantUids: [ADMIN_UID],
      expiresAtEpochMs: Date.now() + 600000,
      sessionDeadlineEpochMs: 0,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: pastDate(),
    })
  );

  // Reject ghost field / @DocumentId id injection
  await assertFails(
    adminDb.collection("remote_sessions").doc("888222").set({
      id: "888222",
      code: "888222",
      adminUid: ADMIN_UID,
      adminName: "Alex Support",
      status: "WAITING",
      participantUids: [ADMIN_UID],
      expiresAtEpochMs: Date.now() + 600000,
      sessionDeadlineEpochMs: 0,
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );
});

test("Customer joins WAITING session; intruder cannot read PII once CONNECTED; unfiltered list fails", async () => {
  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();
  const customerDb = testEnv.authenticatedContext(CUSTOMER_UID).firestore();
  const intruderDb = testEnv.authenticatedContext(INTRUDER_UID).firestore();

  await assertSucceeds(
    adminDb.collection("remote_sessions").doc(CODE).set({
      code: CODE,
      adminUid: ADMIN_UID,
      adminName: "Alex Support",
      status: "WAITING",
      participantUids: [ADMIN_UID],
      expiresAtEpochMs: Date.now() + 600000,
      sessionDeadlineEpochMs: 0,
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    })
  );

  // Customer looks up WAITING doc by exact 6-digit code
  await assertSucceeds(customerDb.collection("remote_sessions").doc(CODE).get());

  // Unfiltered list must fail even for Admin
  await assertFails(adminDb.collection("remote_sessions").get());

  // Customer joins with valid auto-discovered router payload
  await assertSucceeds(
    customerDb.collection("remote_sessions").doc(CODE).update({
      status: "CONNECTED",
      customerUid: CUSTOMER_UID,
      customerName: "Rahim",
      customerPhone: "",
      routerGatewayIp: "192.168.0.1",
      routerBrand: "TP-Link",
      routerFound: true,
      wifiSsid: "Rahim Home",
      wifiSignalDbm: -54,
      phoneModel: "Pixel 8",
      tunnelEndpoint: "ws://127.0.0.1:45821",
      participantUids: [ADMIN_UID, CUSTOMER_UID],
      sessionDeadlineEpochMs: Date.now() + 1800000,
      lastActionSummary: "Customer connected via phone bridge",
      updatedAt: pastDate(2000),
    })
  );

  // Admin can update manual gateway override while CONNECTED
  await assertSucceeds(
    adminDb.collection("remote_sessions").doc(CODE).update({
      routerGatewayIp: "192.168.1.1",
      routerBrand: "Tenda",
      routerFound: true,
      lastActionSummary: "Admin updated gateway IP to 192.168.1.1",
      updatedAt: pastDate(1500),
    })
  );

  // Intruder cannot read CONNECTED session containing customer PII
  await assertFails(intruderDb.collection("remote_sessions").doc(CODE).get());
  await assertFails(
    intruderDb.collection("remote_sessions").where("participantUids", "array-contains", CUSTOMER_UID).get()
  );

  // Admin & Customer scoped list queries succeed
  await assertSucceeds(
    adminDb.collection("remote_sessions").where("participantUids", "array-contains", ADMIN_UID).get()
  );
  await assertSucceeds(
    customerDb.collection("remote_sessions").where("participantUids", "array-contains", CUSTOMER_UID).get()
  );
});

test("Audit logs and tunnel frames enforce parent gate, immutability, and terminal session lock", async () => {
  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();
  const customerDb = testEnv.authenticatedContext(CUSTOMER_UID).firestore();
  const intruderDb = testEnv.authenticatedContext(INTRUDER_UID).firestore();

  await assertSucceeds(
    adminDb.collection("remote_sessions").doc(CODE).set({
      code: CODE,
      adminUid: ADMIN_UID,
      adminName: "Alex Support",
      status: "WAITING",
      participantUids: [ADMIN_UID],
      expiresAtEpochMs: Date.now() + 600000,
      sessionDeadlineEpochMs: 0,
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    })
  );

  // Cannot create tunnel frame before CONNECTED
  await assertFails(
    adminDb.collection("remote_sessions").doc(CODE).collection("tunnel_frames").doc("frame_1").set({
      sessionCode: CODE,
      senderUid: ADMIN_UID,
      participantUids: [ADMIN_UID, CUSTOMER_UID],
      direction: "ADMIN_TO_PHONE",
      actionType: "FETCH_PAGE",
      targetPath: "/",
      payload: "GET /",
      frameStatus: "PENDING",
      httpCode: 0,
      createdAt: pastDate(3000),
      updatedAt: pastDate(3000),
    })
  );

  await assertSucceeds(
    customerDb.collection("remote_sessions").doc(CODE).update({
      status: "CONNECTED",
      customerUid: CUSTOMER_UID,
      customerName: "Sam Customer",
      customerPhone: "+1-555-0100",
      routerGatewayIp: "192.168.0.1",
      tunnelEndpoint: "ws://127.0.0.1:45821",
      participantUids: [ADMIN_UID, CUSTOMER_UID],
      sessionDeadlineEpochMs: Date.now() + 1800000,
      updatedAt: pastDate(4000),
    })
  );

  // Admin creates tunnel frame & Customer responds
  await assertSucceeds(
    adminDb.collection("remote_sessions").doc(CODE).collection("tunnel_frames").doc("frame_1").set({
      sessionCode: CODE,
      senderUid: ADMIN_UID,
      participantUids: [ADMIN_UID, CUSTOMER_UID],
      direction: "ADMIN_TO_PHONE",
      actionType: "FETCH_PAGE",
      targetPath: "/",
      payload: "GET /",
      frameStatus: "PENDING",
      httpCode: 0,
      createdAt: pastDate(3000),
      updatedAt: pastDate(3000),
    })
  );

  await assertSucceeds(
    customerDb.collection("remote_sessions").doc(CODE).collection("tunnel_frames").doc("frame_1").update({
      payload: "HTTP 200 OK - Router Admin",
      frameStatus: "DONE",
      httpCode: 200,
      updatedAt: pastDate(2000),
    })
  );

  // Audit log creation succeeds for participant; update/delete fails; intruder fails
  await assertSucceeds(
    adminDb.collection("remote_sessions").doc(CODE).collection("audit_logs").doc("log_1").set({
      sessionCode: CODE,
      adminUid: ADMIN_UID,
      adminName: "Alex Support",
      actorUid: ADMIN_UID,
      participantUids: [ADMIN_UID, CUSTOMER_UID],
      action: "SET_WIFI",
      whatChanged: "Updated Wi-Fi SSID to 'HomeNet' (passphrase redacted)",
      createdAt: pastDate(2000),
    })
  );

  await assertFails(
    adminDb.collection("remote_sessions").doc(CODE).collection("audit_logs").doc("log_1").update({
      whatChanged: "Tampered log",
    })
  );
  await assertFails(
    intruderDb.collection("remote_sessions").doc(CODE).collection("audit_logs").doc("log_1").get()
  );

  // Customer disconnects in 1 tap -> terminal state locks further updates
  await assertSucceeds(
    customerDb.collection("remote_sessions").doc(CODE).update({
      status: "DISCONNECTED",
      lastActionSummary: "Customer tapped Disconnect",
      updatedAt: pastDate(1000),
    })
  );

  await assertFails(
    adminDb.collection("remote_sessions").doc(CODE).update({
      status: "CONNECTED",
      updatedAt: pastDate(500),
    })
  );
});
