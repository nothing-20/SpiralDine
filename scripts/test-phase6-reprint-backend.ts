/**
 * SPIRALDINE KITCHEN — PHASE 6 AUTOMATED BACKEND TEST SUITE
 * 
 * Verifies multi-station routing and legitimate reprint protocol:
 * - Legitimate Reprint Generation across stations
 * - Targeted single-station reprint isolation (TANDOOR)
 * - Attempt number progression (initial attempt 1 -> reprint 1 attempt 2 -> reprint 2 attempt 3)
 * - Deterministic PrintJob ID formatting: PJ-${ticketId}-${station}-${attemptNumber}
 * - Auditable reprint log preservation (reprintsLog array, staff uid, station, reason)
 * - Authentication & Role authorization on POST /api/orders/[id]/kot/reprint
 * - Rejection of unauthorized roles, missing tokens, and invalid tenants
 */

process.env.FIRESTORE_EMULATOR_HOST = '127.0.0.1:8088';
process.env.FIREBASE_AUTH_EMULATOR_HOST = '127.0.0.1:9099';
process.env.USE_FIREBASE_EMULATOR = 'true';
process.env.FIREBASE_PROJECT_ID = 'demo-spiral-kds';
process.env.APP_ENV = 'development';
process.env.NODE_ENV = 'test';

import assert from 'node:assert/strict';
import { adminDb } from '../api/_lib/firebaseAdmin.js';
import reprintHandler from '../api/orders/[id]/kot/reprint.js';
import { createOrGetCanonicalKot } from '../api/_lib/kotBackendService.js';
import { createReprintPrintJobs } from '../api/_lib/printJobBackendService.js';
import { normalizeStationId } from '../api/_lib/stationUtils.js';

const TEST_TENANT = 'tenant_phase6_test';
const OTHER_TENANT = 'tenant_unauthorized_attacker';

function createMockToken(payload: Record<string, unknown>): string {
  const header = Buffer.from(JSON.stringify({ alg: 'none', typ: 'JWT' })).toString('base64url');
  const body = Buffer.from(
    JSON.stringify({
      aud: 'demo-spiral-kds',
      iss: 'https://securetoken.google.com/demo-spiral-kds',
      sub: payload.uid || payload.user_id || 'test-user',
      user_id: payload.uid || payload.user_id || 'test-user',
      auth_time: Math.floor(Date.now() / 1000),
      iat: Math.floor(Date.now() / 1000),
      exp: Math.floor(Date.now() / 1000) + 3600,
      firebase: {
        sign_in_provider: payload.isAnonymous ? 'anonymous' : 'password',
      },
      ...payload,
    })
  ).toString('base64url');
  return `${header}.${body}.mock-signature`;
}

interface MockResponse {
  statusCode: number;
  headers: Record<string, string>;
  data: any;
  status(code: number): MockResponse;
  json(data: any): MockResponse;
  end(): MockResponse;
}

function createMockRes(): MockResponse {
  return {
    statusCode: 200,
    headers: {},
    data: null,
    status(code: number) {
      this.statusCode = code;
      return this;
    },
    json(payload: any) {
      this.data = payload;
      return this;
    },
    end() {
      return this;
    },
  };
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

async function seedTestFixtures() {
  console.log('Seeding Phase 6 test fixtures in local Firestore emulator...');

  // Clean up test collections from previous runs
  const collectionsToClean = ['orders', 'kitchenTickets', 'printJobs'];
  for (const colName of collectionsToClean) {
    const snaps = await adminDb.collection('restaurants').doc(TEST_TENANT).collection(colName).get();
    if (!snaps.empty) {
      const batch = adminDb.batch();
      snaps.forEach((doc) => batch.delete(doc.ref));
      await batch.commit();
    }
  }

  // 1. Seed Restaurant
  await adminDb.collection('restaurants').doc(TEST_TENANT).set({
    name: 'SpiralDine Multi-Station Test Kitchen',
    status: 'active',
  });

  // 2. Seed Staff User Profiles
  await adminDb.collection('users').doc('usr_chef_ramesh').set({
    email: 'chef.ramesh@spiraldine.test',
    role: 'chef',
    tenantId: TEST_TENANT,
    status: 'active',
  });

  await adminDb.collection('users').doc('usr_waiter_sunil').set({
    email: 'waiter.sunil@spiraldine.test',
    role: 'waiter',
    tenantId: TEST_TENANT,
    status: 'active',
  });

  await adminDb.collection('users').doc('usr_guest_diner').set({
    email: 'guest@spiraldine.test',
    role: 'customer',
    tenantId: TEST_TENANT,
    status: 'active',
  });

  // 3. Seed Canonical Multi-Station Order
  const orderId = 'ORD-P6-MULTI-01';
  await adminDb.collection('restaurants').doc(TEST_TENANT).collection('orders').doc(orderId).set({
    orderId,
    tenantId: TEST_TENANT,
    branchId: 'main',
    tableNumber: 'T-04',
    tableName: 'Table T-04',
    status: 'PREPARING',
    orderVersion: 1,
    createdAt: new Date().toISOString(),
    items: [
      { orderItemId: `${orderId}_item_1`, itemId: 'item_paneer_tikka', name: 'Paneer Tikka', count: 2, station: 'TANDOOR', status: 'PREPARING' },
      { orderItemId: `${orderId}_item_2`, itemId: 'item_veg_noodles', name: 'Veg Hakka Noodles', count: 1, station: 'CHINESE', status: 'PREPARING' },
      { orderItemId: `${orderId}_item_3`, itemId: 'item_fresh_lime', name: 'Fresh Lime Soda', count: 1, station: 'BEVERAGES', status: 'PREPARING' }
    ]
  });

  // 4. Seed Canonical Initial KOT Ticket
  await createOrGetCanonicalKot({
    tenantId: TEST_TENANT,
    orderId,
    branchId: 'main',
    tableNumber: 'T-04',
    tableName: 'Table T-04',
    round: 1,
    customerName: 'Ramesh Diner',
    items: [
      { orderItemId: `${orderId}_item_1`, itemId: 'item_paneer_tikka', name: 'Paneer Tikka', count: 2, station: 'TANDOOR' },
      { orderItemId: `${orderId}_item_2`, itemId: 'item_veg_noodles', name: 'Veg Hakka Noodles', count: 1, station: 'CHINESE' },
      { orderItemId: `${orderId}_item_3`, itemId: 'item_fresh_lime', name: 'Fresh Lime Soda', count: 1, station: 'BEVERAGES' }
    ]
  });
}

async function runPhase6Tests() {
  console.log('\n============================================================');
  console.log('SPIRALDINE KITCHEN — PHASE 6 BACKEND & REPRINT TEST SUITE');
  console.log('============================================================\n');

  await seedTestFixtures();

  const chefToken = createMockToken({
    uid: 'usr_chef_ramesh',
    email: 'chef.ramesh@spiraldine.test',
    name: 'Chef Ramesh',
    role: 'chef',
    tenantId: TEST_TENANT,
  });

  const waiterToken = createMockToken({
    uid: 'usr_waiter_sunil',
    email: 'waiter.sunil@spiraldine.test',
    name: 'Waiter Sunil',
    role: 'waiter',
    tenantId: TEST_TENANT,
  });

  const customerToken = createMockToken({
    uid: 'usr_guest_diner',
    email: 'guest@spiraldine.test',
    role: 'customer',
    tenantId: TEST_TENANT,
  });

  const foreignTenantToken = createMockToken({
    uid: 'usr_other_hacker',
    email: 'hacker@other.test',
    role: 'chef',
    tenantId: OTHER_TENANT,
  });

  // ── TEST 1: Station Normalization Taxonomy ──────────────────────────────────
  await test('P6-01', 'Canonical station normalization mapping', async () => {
    assert.equal(normalizeStationId('Tandoor'), 'TANDOOR');
    assert.equal(normalizeStationId('GRILL'), 'STARTERS');
    assert.equal(normalizeStationId('Chinese Wok'), 'CHINESE');
    assert.equal(normalizeStationId('FRYER'), 'STARTERS');
    assert.equal(normalizeStationId('Starters'), 'STARTERS');
    assert.equal(normalizeStationId('Bar Counter'), 'BEVERAGES');
    assert.equal(normalizeStationId('Drinks'), 'BEVERAGES');
    assert.equal(normalizeStationId('Ice Cream'), 'DESSERTS');
    assert.equal(normalizeStationId('Curries'), 'MAIN_KITCHEN');
    assert.equal(normalizeStationId('ALL'), 'ALL');
  });

  // ── TEST 2: createReprintPrintJobs across ALL stations ──────────────────────
  await test('P6-02', 'createReprintPrintJobs generates discrete reprint jobs for all stations', async () => {
    const res = await createReprintPrintJobs({
      orderId: 'ORD-P6-MULTI-01',
      tenantId: TEST_TENANT,
      station: 'ALL',
      requestedBy: {
        uid: 'usr_chef_ramesh',
        displayName: 'Chef Ramesh',
        role: 'chef'
      },
      reason: 'Chef lost slip'
    });

    assert.equal(res.ticketId, 'KOT-ORD-P6-MULTI-01-R1');
    assert.equal(res.printJobs.length, 3); // TANDOOR, CHINESE, BEVERAGES

    const tandoorJob = res.printJobs.find(j => j.station === 'TANDOOR');
    assert.ok(tandoorJob);
    assert.equal(tandoorJob.printType, 'REPRINT');
    assert.equal(tandoorJob.attemptNumber, 2);
    assert.equal(tandoorJob.status, 'PENDING');
    assert.equal(tandoorJob.jobId, 'PJ-KOT-ORD-P6-MULTI-01-R1-TANDOOR-2');
    assert.equal(tandoorJob.items.length, 1);
    assert.equal(tandoorJob.items[0].name, 'Paneer Tikka');

    // Verify KOT ticket was updated with reprint count and log
    const ticketSnap = await adminDb.collection('restaurants').doc(TEST_TENANT).collection('kitchenTickets').doc('KOT-ORD-P6-MULTI-01-R1').get();
    const tData = ticketSnap.data();
    assert.equal(tData?.reprintCount, 1);
    assert.ok(Array.isArray(tData?.reprintsLog));
    assert.equal(tData?.reprintsLog.length, 1);
    assert.equal(tData?.reprintsLog[0].reprintedBy, 'usr_chef_ramesh');
    assert.equal(tData?.reprintsLog[0].station, 'ALL');
  });

  // ── TEST 3: createReprintPrintJobs targeting single station (TANDOOR) ───────
  await test('P6-03', 'createReprintPrintJobs isolates single station reprint with incremented attempt number', async () => {
    const res = await createReprintPrintJobs({
      orderId: 'ORD-P6-MULTI-01',
      tenantId: TEST_TENANT,
      station: 'TANDOOR',
      requestedBy: {
        uid: 'usr_chef_ramesh',
        displayName: 'Chef Ramesh',
        role: 'chef'
      },
      reason: 'Grill station ticket fell in grease'
    });

    assert.equal(res.ticketId, 'KOT-ORD-P6-MULTI-01-R1');
    assert.equal(res.printJobs.length, 1); // Only TANDOOR
    assert.equal(res.printJobs[0].station, 'TANDOOR');
    assert.equal(res.printJobs[0].attemptNumber, 3); // Attempt 3 (attempt 1 was initial, attempt 2 was previous reprint)
    assert.equal(res.printJobs[0].jobId, 'PJ-KOT-ORD-P6-MULTI-01-R1-TANDOOR-3');

    // Verify reprintCount is now 2
    const ticketSnap = await adminDb.collection('restaurants').doc(TEST_TENANT).collection('kitchenTickets').doc('KOT-ORD-P6-MULTI-01-R1').get();
    const tData = ticketSnap.data();
    assert.equal(tData?.reprintCount, 2);
    assert.equal(tData?.reprintsLog.length, 2);
    assert.equal(tData?.reprintsLog[1].station, 'TANDOOR');
  });

  // ── TEST 4: POST /api/orders/[id]/kot/reprint Method Validation ────────────
  await test('P6-04', 'POST /api/orders/[id]/kot/reprint rejects non-POST methods with 405', async () => {
    const req: any = { method: 'GET', query: { id: 'ORD-P6-MULTI-01' } };
    const res = createMockRes();
    await reprintHandler(req, res as any);
    assert.equal(res.statusCode, 405);
  });

  // ── TEST 5: POST /api/orders/[id]/kot/reprint Unauthorized Validation ──────
  await test('P6-05', 'POST /api/orders/[id]/kot/reprint rejects unauthenticated requests with 401', async () => {
    const req: any = {
      method: 'POST',
      query: { id: 'ORD-P6-MULTI-01' },
      headers: {},
      body: { tenantId: TEST_TENANT }
    };
    const res = createMockRes();
    await reprintHandler(req, res as any);
    assert.equal(res.statusCode, 401);
  });

  // ── TEST 6: POST /api/orders/[id]/kot/reprint Forbidden Role Validation ────
  await test('P6-06', 'POST /api/orders/[id]/kot/reprint rejects customer/diner role with 403', async () => {
    const req: any = {
      method: 'POST',
      query: { id: 'ORD-P6-MULTI-01' },
      headers: { authorization: `Bearer ${customerToken}` },
      body: { tenantId: TEST_TENANT }
    };
    const res = createMockRes();
    await reprintHandler(req, res as any);
    assert.equal(res.statusCode, 403);
    assert.ok(res.data?.error || res.data?.code);
  });

  // ── TEST 7: POST /api/orders/[id]/kot/reprint Cross-Tenant Rejection ───────
  await test('P6-07', 'POST /api/orders/[id]/kot/reprint rejects token from different tenant with 403', async () => {
    const req: any = {
      method: 'POST',
      query: { id: 'ORD-P6-MULTI-01' },
      headers: { authorization: `Bearer ${foreignTenantToken}` },
      body: { tenantId: TEST_TENANT }
    };
    const res = createMockRes();
    await reprintHandler(req, res as any);
    assert.equal(res.statusCode, 403);
  });

  // ── TEST 8: POST /api/orders/[id]/kot/reprint Verified Staff Success ───────
  await test('P6-08', 'POST /api/orders/[id]/kot/reprint generates reprint jobs successfully for chef', async () => {
    const req: any = {
      method: 'POST',
      query: { id: 'ORD-P6-MULTI-01' },
      headers: { authorization: `Bearer ${chefToken}` },
      body: {
        tenantId: TEST_TENANT,
        station: 'CHINESE',
        reason: 'Chinese wok printer ran out of paper'
      }
    };
    const res = createMockRes();
    await reprintHandler(req, res as any);

    assert.equal(res.statusCode, 200);
    assert.equal(res.data?.success, true);
    assert.equal(res.data?.targetStation, 'CHINESE');
    assert.equal(res.data?.printJobsCount, 1);
    assert.equal(res.data?.printJobs[0].station, 'CHINESE');
  });

  // ── TEST 9: POST /api/orders/[id]/kot/reprint 404 for Missing Order ────────
  await test('P6-09', 'POST /api/orders/[id]/kot/reprint returns 404 for nonexistent order', async () => {
    const req: any = {
      method: 'POST',
      query: { id: 'ORD-DOES-NOT-EXIST' },
      headers: { authorization: `Bearer ${chefToken}` },
      body: { tenantId: TEST_TENANT }
    };
    const res = createMockRes();
    await reprintHandler(req, res as any);

    assert.equal(res.statusCode, 404);
    assert.ok(res.data?.error?.includes('not found'));
  });

  console.log('\n============================================================');
  console.log(`PHASE 6 TEST RESULTS: ${passedTests} / ${totalTests} passed (${failedTests} failed)`);
  console.log('============================================================\n');

  if (failedTests > 0) {
    process.exit(1);
  }
}

runPhase6Tests().catch((err) => {
  console.error('Fatal error running Phase 6 test suite:', err);
  process.exit(1);
});
