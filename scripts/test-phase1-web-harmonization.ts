/**
 * SPIRALDINE KITCHEN — PHASE 1 WEB HARMONIZATION & CONCURRENCY TEST SUITE
 * 
 * Verifies that:
 * 1. Web staff walk-in order creation via orderService creates canonical KOT & print jobs.
 * 2. Atomic item status updates via kitchenService prevent lost updates across concurrent chefs.
 * 3. Bulk item status updates via kitchenService (e.g. Waiter serving multiple dishes) execute atomically.
 * 4. Optimistic concurrency conflicts (ifMatchStatus) properly reject stale writes.
 * 5. Multi-station concurrent operations on separate items in the same order succeed without clobbering.
 * 
 * Target Environment: Local Firebase Emulator
 */

process.env.FIRESTORE_EMULATOR_HOST = '127.0.0.1:8088';
process.env.FIREBASE_AUTH_EMULATOR_HOST = '127.0.0.1:9099';
process.env.USE_FIREBASE_EMULATOR = 'true';
process.env.FIREBASE_PROJECT_ID = 'demo-spiral-kds';
process.env.APP_ENV = 'development';

import assert from 'node:assert/strict';
import { adminDb } from '../api/_lib/firebaseAdmin.js';
import createOrderHandler from '../api/orders/create.js';
import itemStatusHandler from '../api/orders/[id]/items/[itemId]/status.js';
import bulkStatusHandler from '../api/orders/[id]/items/bulk-status.js';
import cancelOrderHandler from '../api/orders/[id]/cancel.js';

const TEST_TENANT = 'tenant_kds_test';

function createMockToken(payload: { uid: string; email?: string; role?: string; tenantId?: string }) {
  const header = Buffer.from(JSON.stringify({ alg: 'none', typ: 'JWT' })).toString('base64url');
  const now = Math.floor(Date.now() / 1000);
  const body = Buffer.from(
    JSON.stringify({
      aud: 'demo-spiral-kds',
      iss: 'https://securetoken.google.com/demo-spiral-kds',
      sub: payload.uid,
      user_id: payload.uid,
      auth_time: now,
      iat: now,
      exp: now + 3600,
      email: payload.email || `${payload.uid}@test.com`,
      role: payload.role,
      tenantId: payload.tenantId || TEST_TENANT,
    })
  ).toString('base64url');
  return `${header}.${body}.sig`;
}

function createMockRes() {
  const res: {
    statusCode: number;
    headers: Record<string, string>;
    data: any;
    status: (code: number) => typeof res;
    setHeader: (name: string, value: string) => typeof res;
    json: (payload: any) => typeof res;
    send: (payload: any) => typeof res;
    end: () => typeof res;
  } = {
    statusCode: 200,
    headers: {},
    data: null,
    status(code: number) {
      this.statusCode = code;
      return this;
    },
    setHeader(name: string, value: string) {
      this.headers[name.toLowerCase()] = value;
      return this;
    },
    json(payload: any) {
      this.data = payload;
      return this;
    },
    send(payload: any) {
      this.data = payload;
      return this;
    },
    end() {
      return this;
    },
  };
  return res;
}

let totalTests = 0;
let passedTests = 0;
let failedTests = 0;

async function test(id: string, name: string, fn: () => Promise<void>) {
  totalTests++;
  try {
    await fn();
    passedTests++;
    console.log(`  ✓ [PASS] [${id}] ${name}`);
  } catch (err: unknown) {
    failedTests++;
    const errMsg = err instanceof Error ? err.message : String(err);
    console.error(`  ✗ [FAIL] [${id}] ${name}`);
    console.error(`    Details: ${errMsg}`);
  }
}

async function runPhase1Tests() {
  console.log('\n════════════════════════════════════════════════════════════════');
  console.log('SPIRALDINE KITCHEN — PHASE 1 WEB HARMONIZATION & CONCURRENCY TESTS');
  console.log('════════════════════════════════════════════════════════════════\n');

  // ── TEST 1: Web Walk-In Order Flow creates KOT + Print Jobs ───────────────
  await test('WEB-01', 'Web staff walk-in order creates canonical KOT and decoupled print jobs', async () => {
    const waiterToken = createMockToken({ uid: 'user_waiter_1' });
    const orderReq = {
      method: 'POST',
      headers: { authorization: `Bearer ${waiterToken}` },
      body: {
        tenantId: TEST_TENANT,
        orderSource: 'pos',
        orderType: 'dine_in',
        tableNumber: '15',
        tableName: 'Table 15',
        customerName: 'Walk-in Guest',
        specialInstructions: 'Make paneer spicy',
        items: [
          { itemId: 'dish_pizza_1', count: 1 },
          { itemId: 'dish_mojito_1', count: 2 },
        ],
      },
    };
    const res = createMockRes();
    await createOrderHandler(orderReq as any, res as any);
    assert.equal(res.statusCode, 200);
    assert.ok(res.data.orderId);
    assert.ok(res.data.kotTicketId);

    // Verify Order Document
    const orderDoc = await adminDb.collection('restaurants').doc(TEST_TENANT).collection('orders').doc(res.data.orderId).get();
    assert.equal(orderDoc.exists, true);
    const orderData = orderDoc.data()!;
    assert.equal(orderData.status, 'NEW');
    assert.equal(orderData.createdByStaffRole, 'waiter');
    assert.equal(orderData.orderVersion, 1);
    assert.equal(orderData.items.length, 2);

    // Verify Canonical KOT Ticket Document
    const kotDoc = await adminDb.collection('restaurants').doc(TEST_TENANT).collection('kitchenTickets').doc(res.data.kotTicketId).get();
    assert.equal(kotDoc.exists, true);
    const kotData = kotDoc.data()!;
    assert.equal(kotData.tableNumber, '15');
    assert.equal(kotData.status, 'NEW');

    // Verify Decoupled Print Jobs
    const printJobDocs = await adminDb.collection('restaurants').doc(TEST_TENANT).collection('printJobs').where('orderId', '==', res.data.orderId).get();
    assert.ok(printJobDocs.size >= 1);
  });

  // ── TEST 2: Concurrent Multi-Station Chefs updating items in same order ────
  await test('WEB-02', 'Concurrent multi-station chef updates on same order do not clobber each other', async () => {
    const orderId = 'ORD-MULTI-STATION-' + Date.now();
    const item1Id = `${orderId}_item_tandoor`;
    const item2Id = `${orderId}_item_bev`;

    await adminDb.collection('restaurants').doc(TEST_TENANT).collection('orders').doc(orderId).set({
      id: orderId,
      orderId,
      status: 'NEW',
      items: [
        { orderItemId: item1Id, itemId: 'dish_pizza_1', name: 'Pizza', station: 'TANDOOR', status: 'NOT_STARTED', count: 1 },
        { orderItemId: item2Id, itemId: 'dish_mojito_1', name: 'Mojito', station: 'BEVERAGES', status: 'NOT_STARTED', count: 2 },
      ],
      orderVersion: 1,
    });

    const chefToken = createMockToken({ uid: 'user_chef_1' });

    // Tandoor chef marks Pizza PREPARING
    const p1 = (async () => {
      const res = createMockRes();
      await itemStatusHandler(
        {
          method: 'PATCH',
          query: { id: orderId, itemId: item1Id },
          headers: { authorization: `Bearer ${chefToken}` },
          body: { tenantId: TEST_TENANT, status: 'PREPARING' },
        } as any,
        res as any
      );
      return res;
    })();

    // Bar staff marks Mojito PREPARING
    const p2 = (async () => {
      const res = createMockRes();
      await itemStatusHandler(
        {
          method: 'PATCH',
          query: { id: orderId, itemId: item2Id },
          headers: { authorization: `Bearer ${chefToken}` },
          body: { tenantId: TEST_TENANT, status: 'PREPARING' },
        } as any,
        res as any
      );
      return res;
    })();

    const [res1, res2] = await Promise.all([p1, p2]);
    assert.equal(res1.statusCode, 200);
    assert.equal(res2.statusCode, 200);

    // Verify both items in order doc are PREPARING
    const updatedOrder = await adminDb.collection('restaurants').doc(TEST_TENANT).collection('orders').doc(orderId).get();
    const items = updatedOrder.data()?.items || [];
    assert.equal(items[0].status, 'PREPARING');
    assert.equal(items[1].status, 'PREPARING');
    assert.equal(updatedOrder.data()?.orderVersion, 3);
  });

  // ── TEST 3: Optimistic Concurrency Precondition (ifMatchStatus) ───────────
  await test('WEB-03', 'Optimistic concurrency precondition (ifMatchStatus) rejects stale edit with 409', async () => {
    const orderId = 'ORD-OCC-TEST-' + Date.now();
    const item1Id = `${orderId}_item_1`;

    await adminDb.collection('restaurants').doc(TEST_TENANT).collection('orders').doc(orderId).set({
      id: orderId,
      orderId,
      status: 'PREPARING',
      items: [
        { orderItemId: item1Id, itemId: 'dish_pizza_1', name: 'Pizza', status: 'READY', count: 1 },
      ],
      orderVersion: 2,
    });

    const chefToken = createMockToken({ uid: 'user_chef_1' });

    // Client had cached item as 'PREPARING', but in DB it's already 'READY'
    const res = createMockRes();
    await itemStatusHandler(
      {
        method: 'PATCH',
        query: { id: orderId, itemId: item1Id },
        headers: { authorization: `Bearer ${chefToken}` },
        body: { tenantId: TEST_TENANT, status: 'READY', ifMatchStatus: 'PREPARING' },
      } as any,
      res as any
    );

    // Must return 409 Conflict due to stale precondition
    assert.equal(res.statusCode, 409);
    assert.ok(res.data.error.includes('Precondition Failed'));
  });

  // ── TEST 4: Waiter Bulk Serving Workflow ─────────────────────────────────
  await test('WEB-04', 'Waiter bulk serving workflow marks dishes SERVED and updates parent status', async () => {
    const orderId = 'ORD-WAITER-SERVE-' + Date.now();
    const item1Id = `${orderId}_item_1`;
    const item2Id = `${orderId}_item_2`;

    await adminDb.collection('restaurants').doc(TEST_TENANT).collection('orders').doc(orderId).set({
      id: orderId,
      orderId,
      status: 'READY',
      items: [
        { orderItemId: item1Id, itemId: 'dish_pizza_1', name: 'Pizza', status: 'READY', count: 1 },
        { orderItemId: item2Id, itemId: 'dish_mojito_1', name: 'Mojito', status: 'READY', count: 2 },
      ],
      orderVersion: 2,
    });

    const waiterToken = createMockToken({ uid: 'user_waiter_1' });

    const res = createMockRes();
    await bulkStatusHandler(
      {
        method: 'PATCH',
        query: { id: orderId },
        headers: { authorization: `Bearer ${waiterToken}` },
        body: {
          tenantId: TEST_TENANT,
          status: 'SERVED',
          orderItemIds: [item1Id, item2Id],
        },
      } as any,
      res as any
    );

    assert.equal(res.statusCode, 200);
    assert.equal(res.data.updatedCount, 2);
    assert.equal(res.data.derivedOrderStatus, 'SERVED');

    const updatedOrder = await adminDb.collection('restaurants').doc(TEST_TENANT).collection('orders').doc(orderId).get();
    const items = updatedOrder.data()?.items || [];
    assert.equal(items[0].status, 'SERVED');
    assert.equal(items[1].status, 'SERVED');
    assert.equal(updatedOrder.data()?.status, 'SERVED');
  });

  // ── TEST 5: Derived Order Status Partial Ready ─────────────────────────────
  await test('WEB-05', 'Single dish ready transition correctly computes PARTIALLY_READY parent status', async () => {
    const orderId = 'ORD-PARTIAL-READY-' + Date.now();
    const item1Id = `${orderId}_item_1`;
    const item2Id = `${orderId}_item_2`;

    await adminDb.collection('restaurants').doc(TEST_TENANT).collection('orders').doc(orderId).set({
      id: orderId,
      orderId,
      status: 'PREPARING',
      items: [
        { orderItemId: item1Id, itemId: 'dish_pizza_1', name: 'Pizza', status: 'PREPARING', count: 1 },
        { orderItemId: item2Id, itemId: 'dish_mojito_1', name: 'Mojito', status: 'PREPARING', count: 2 },
      ],
      orderVersion: 2,
    });

    const chefToken = createMockToken({ uid: 'user_chef_1' });

    const res = createMockRes();
    await itemStatusHandler(
      {
        method: 'PATCH',
        query: { id: orderId, itemId: item1Id },
        headers: { authorization: `Bearer ${chefToken}` },
        body: { tenantId: TEST_TENANT, status: 'READY' },
      } as any,
      res as any
    );

    assert.equal(res.statusCode, 200);
    assert.equal(res.data.derivedOrderStatus, 'PARTIALLY_READY');

    const updatedOrder = await adminDb.collection('restaurants').doc(TEST_TENANT).collection('orders').doc(orderId).get();
    assert.equal(updatedOrder.data()?.status, 'PARTIALLY_READY');
  });

  console.log('\n════════════════════════════════════════════════════════════════');
  console.log('PHASE 1 TEST SUMMARY');
  console.log('════════════════════════════════════════════════════════════════');
  console.log(`Total Tests Run: ${totalTests}`);
  console.log(`Passed:          ${passedTests}`);
  console.log(`Failed:          ${failedTests}`);

  if (failedTests > 0) {
    process.exit(1);
  }
}

runPhase1Tests().catch((err) => {
  console.error('Test execution fatal error:', err);
  process.exit(1);
});
