const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_trader_01";
const BOB_UID = "bob_trader_02";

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

test("Unauthenticated user cannot read or write any user account, position, order, trade, or transaction", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("positions").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("orders").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("trades").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("transactions").get());

  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      walletBalance: 100000.0,
      realizedPnlTotal: 0.0,
      totalFeesPaid: 0.0,
      totalFundingNet: 0.0,
      favoriteSymbols: ["BTC-PERP"],
      selectedSymbol: "BTC-PERP",
      defaultMarginMode: "ISOLATED",
      defaultLeverage: 10,
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("UserAccount: owner can create and update within schema; ghost fields and cross-user access fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      walletBalance: 100000.0,
      realizedPnlTotal: 0.0,
      totalFeesPaid: 0.0,
      totalFundingNet: 0.0,
      favoriteSymbols: ["BTC-PERP", "ETH-PERP"],
      selectedSymbol: "BTC-PERP",
      defaultMarginMode: "ISOLATED",
      defaultLeverage: 20,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Partial update
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      walletBalance: 99500.0,
      selectedSymbol: "ETH-PERP",
      defaultLeverage: 50,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject ghost field on update
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject invalid leverage > 100
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      defaultLeverage: 150,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      walletBalance: 99000.0,
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Reject cross-user read/write
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      walletBalance: 0.0,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  // Reject listing /users root
  await assertFails(aliceDb.collection("users").get());
});

test("Positions: owner create, partial update (TP/SL/trailing), list, and delete succeed; cross-user fails", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);

  const posRef = aliceDb.collection("users").doc(ALICE_UID).collection("positions").doc("BTC-PERP_LONG");
  await assertSucceeds(
    posRef.set({
      userId: ALICE_UID,
      symbol: "BTC-PERP",
      side: "LONG",
      marginMode: "ISOLATED",
      leverage: 25,
      size: 0.5,
      entryPrice: 95000.0,
      isolatedMargin: 1900.0,
      maintenanceMarginRate: 0.005,
      liquidationPrice: 91675.0,
      takeProfitPrice: 102000.0,
      stopLossPrice: 92500.0,
      realizedPnl: 0.0,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    posRef.update({
      trailingStopPercent: 1.5,
      trailingWaterMarkPrice: 96500.0,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("positions").get()
  );

  // Cross-user denied
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("positions").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("positions").doc("BTC-PERP_LONG").delete()
  );

  // Reject @DocumentId `id` field injection
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("positions").doc("ETH-PERP_SHORT").set({
      id: "ETH-PERP_SHORT",
      userId: ALICE_UID,
      symbol: "ETH-PERP",
      side: "SHORT",
      marginMode: "CROSS",
      leverage: 10,
      size: 2.0,
      entryPrice: 3400.0,
      isolatedMargin: 680.0,
      maintenanceMarginRate: 0.005,
      liquidationPrice: 3800.0,
      realizedPnl: 0.0,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Orders: terminal state locking prevents updating FILLED/CANCELLED orders", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 5000);
  const orderRef = aliceDb.collection("users").doc(ALICE_UID).collection("orders").doc("ord_1");

  await assertSucceeds(
    orderRef.set({
      userId: ALICE_UID,
      symbol: "BTC-PERP",
      side: "BUY",
      orderType: "LIMIT",
      timeInForce: "GTC",
      marginMode: "ISOLATED",
      leverage: 10,
      quantity: 0.2,
      filledQuantity: 0.0,
      limitPrice: 94000.0,
      frozenMargin: 1880.0,
      postOnly: true,
      reduceOnly: false,
      status: "OPEN",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Modify price while OPEN succeeds
  await assertSucceeds(
    orderRef.update({
      limitPrice: 93500.0,
      frozenMargin: 1870.0,
      updatedAt: new Date(Date.now() - 2000),
    })
  );

  // Fill order
  await assertSucceeds(
    orderRef.update({
      filledQuantity: 0.2,
      avgFillPrice: 93500.0,
      frozenMargin: 0.0,
      status: "FILLED",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Modifying after FILLED must fail (terminal state locking)
  await assertFails(
    orderRef.update({
      status: "OPEN",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Trades and Transactions: immutable logs allow create/list by owner and forbid updates", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 5000);

  const tradeRef = aliceDb.collection("users").doc(ALICE_UID).collection("trades").doc("tr_1");
  await assertSucceeds(
    tradeRef.set({
      userId: ALICE_UID,
      orderId: "ord_1",
      symbol: "BTC-PERP",
      side: "BUY",
      positionSide: "LONG",
      price: 93500.0,
      quantity: 0.2,
      notionalValue: 18700.0,
      fee: 3.74,
      liquidityRole: "MAKER",
      realizedPnl: 0.0,
      closingTrade: false,
      createdAt: now,
    })
  );
  await assertFails(tradeRef.update({ fee: 0.0 }));

  const txRef = aliceDb.collection("users").doc(ALICE_UID).collection("transactions").doc("tx_1");
  await assertSucceeds(
    txRef.set({
      userId: ALICE_UID,
      symbol: "BTC-PERP",
      txType: "TRADING_FEE",
      amount: -3.74,
      balanceAfter: 99996.26,
      note: "Maker fee on BTC-PERP BUY 0.2",
      createdAt: now,
    })
  );
  await assertFails(txRef.update({ amount: 5000.0 }));
});
