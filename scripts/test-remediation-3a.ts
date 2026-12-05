/**
 * SPIRALDINE CYBERSECURITY — REMEDIATION 3A SECURITY & REGRESSION SUITE
 *
 * Verifies:
 *  - P3-F01: Cross-tenant bill generation, splitting, and settlement isolation (fail-closed)
 *  - P3-F02: Duplicate orderId IDOR protection & atomic concurrency handling
 *  - P3-F03: Canonical Firestore document ID validation & encoded-slash router defense
 */

delete process.env.FIRESTORE_EMULATOR_HOST;
process.env.FIREBASE_PROJECT_ID = 'demo-spiral-sec-3a';
process.env.NODE_ENV = 'test';

import assert from 'node:assert/strict';
import type { VercelRequest, VercelResponse } from '@vercel/node';
import type { DecodedIdToken } from 'firebase-admin/auth';
import type { Firestore } from 'firebase-admin/firestore';
import type { AuthDependencies } from '../api/_lib/authMiddleware.js';
import waiterRouterHandler from '../api/waiter.js';
import ordersCreateHandler from '../api/orders/create.js';
import handleGenerateBill from '../api/_waiter/billing/generate.js';
import handleSplitBill from '../api/_waiter/billing/split.js';
import handleSettleBill from '../api/_waiter/billing/settle.js';
import { handleGetTableDetails } from '../api/_waiter/tables/details.js';
import handleAssignWaiter from '../api/_waiter/tables/assign-waiter.js';
import handleServiceRespond from '../api/_waiter/service/respond.js';
import handleShiftClocker from '../api/_waiter/shift/clocker.js';
import ownerCustomersHandler from '../api/owner/customers.js';
import paymentsCreateOrderHandler from '../api/payments/create-order.js';
import paymentsVerifyHandler from '../api/payments/verify.js';
import { isValidDocId, validateRawUrlPathSegment, validateTableNumberInput } from '../api/_lib/docIdValidator.js';

interface MockResponse extends VercelResponse {
  statusCode: number;
  headers: Record<string, string>;
  body: Record<string, unknown> | undefined;
}

function createMockRes(): MockResponse {
  const res = {
    statusCode: 200,
    headers: {} as Record<string, string>,
    body: undefined as Record<string, unknown> | undefined,
    setHeader(name: string, value: string) {
      this.headers[name.toLowerCase()] = value;
      return this;
    },
    status(code: number) {
      this.statusCode = code;
      return this;
    },
    json(payload: Record<string, unknown>) {
      this.body = payload;
      return this;
    },
    end() {
      return this;
    },
  };
  return res as unknown as MockResponse;
}

function createMockReq(opts: {
  method?: string;
  url?: string;
  token?: string;
  query?: Record<string, unknown>;
  body?: unknown;
  headers?: Record<string, string>;
}): VercelRequest {
  const headers: Record<string, string> = {
    'x-forwarded-for': '127.0.0.1',
    ...(opts.headers || {}),
  };
  if (opts.token) {
    headers.authorization = `Bearer ${opts.token}`;
  }
  return {
    method: opts.method ?? 'POST',
    url: opts.url ?? '/api/test',
    headers,
    query: opts.query ?? {},
    body: opts.body,
  } as unknown as VercelRequest;
}

class TrackingMockFirestore {
  public store = new Map<string, Record<string, unknown>>();
  public reads: string[] = [];
  public writes: string[] = [];
  private txTail: Promise<void> = Promise.resolve();

  constructor(seed: Record<string, Record<string, unknown>> = {}) {
    for (const [path, data] of Object.entries(seed)) {
      this.store.set(path, structuredClone(data));
    }
  }

  public resetTracking() {
    this.reads = [];
    this.writes = [];
  }

  private makeSnap(path: string) {
    const d = this.store.get(path);
    const id = path.split('/').filter(Boolean).pop() ?? '';
    return {
      exists: d !== undefined,
      id,
      ref: this.doc(path),
      data: () => (d ? structuredClone(d) : undefined),
    };
  }

  private makeQuery(colPath: string, filters: Array<{ field: string; op: string; val: unknown }> = []) {
    return {
      where: (field: string, op: string, val: unknown) => {
        return this.makeQuery(colPath, [...filters, { field, op, val }]);
      },
      limit: (_n: number) => {
        return this.makeQuery(colPath, filters);
      },
      orderBy: (_f: string, _d?: string) => {
        return this.makeQuery(colPath, filters);
      },
      get: async () => {
        this.reads.push(`QUERY:${colPath}`);
        const prefix = colPath.endsWith('/') ? colPath : `${colPath}/`;
        const depth = colPath.split('/').filter(Boolean).length + 1;
        const docs: Array<{ exists: boolean; id: string; ref: unknown; data: () => Record<string, unknown> | undefined }> = [];
        for (const [p, d] of this.store.entries()) {
          if (!p.startsWith(prefix)) continue;
          if (p.split('/').filter(Boolean).length !== depth) continue;
          let ok = true;
          for (const f of filters) {
            if (f.op === '==' && d[f.field] !== f.val) ok = false;
            if (f.op === 'in' && (!Array.isArray(f.val) || !f.val.includes(d[f.field]))) ok = false;
          }
          if (ok) docs.push(this.makeSnap(p));
        }
        return { empty: docs.length === 0, docs };
      },
    };
  }

  collection(colPath: string) {
    return {
      ...this.makeQuery(colPath),
      doc: (id?: string) => {
        const seg = id ?? `AUTO-${Math.random().toString(36).slice(2, 8)}`;
        const joined = `${colPath}/${seg}`;
        const segCount = joined.split('/').filter(Boolean).length;
        if (seg === '.' || seg === '..' || seg === '' || segCount % 2 !== 0) {
          throw new Error(`Invalid Firestore resource path: ${joined}`);
        }
        return this.doc(joined);
      },
    };
  }

  doc(docPath: string) {
    return {
      path: docPath,
      id: docPath.split('/').pop() ?? '',
      collection: (subCol: string) => {
        return this.collection(`${docPath}/${subCol}`);
      },
      get: async () => {
        this.reads.push(`GET:${docPath}`);
        return this.makeSnap(docPath);
      },
      set: async (data: Record<string, unknown>, opts?: { merge?: boolean }) => {
        this.writes.push(`SET:${docPath}`);
        const prev = opts?.merge ? this.store.get(docPath) ?? {} : {};
        this.store.set(docPath, { ...prev, ...structuredClone(data) });
      },
      update: async (data: Record<string, unknown>) => {
        this.writes.push(`UPDATE:${docPath}`);
        const prev = this.store.get(docPath);
        if (!prev) throw new Error(`Missing document to update: ${docPath}`);
        this.store.set(docPath, { ...prev, ...structuredClone(data) });
      },
    };
  }

  async getAll(...refs: Array<{ path: string }>) {
    return refs.map((r) => {
      this.reads.push(`GET:${r.path}`);
      return this.makeSnap(r.path);
    });
  }

  async runTransaction<T>(
    fn: (tx: {
      get: (ref: { get: () => Promise<unknown> }) => Promise<unknown>;
      set: (ref: { path: string }, data: Record<string, unknown>, opts?: { merge?: boolean }) => void;
      update: (ref: { path: string }, data: Record<string, unknown>) => void;
    }) => Promise<T>
  ): Promise<T> {
    const prevLock = this.txTail;
    let releaseLock!: () => void;
    this.txTail = new Promise<void>((resolve) => {
      releaseLock = resolve;
    });
    await prevLock;
    try {
      const tx = {
        get: async (ref: { get: () => Promise<unknown> }) => ref.get(),
        set: (ref: { path: string }, data: Record<string, unknown>, opts?: { merge?: boolean }) => {
          this.writes.push(`TX_SET:${ref.path}`);
          const prev = opts?.merge ? this.store.get(ref.path) ?? {} : {};
          this.store.set(ref.path, { ...prev, ...structuredClone(data) });
        },
        update: (ref: { path: string }, data: Record<string, unknown>) => {
          this.writes.push(`TX_UPDATE:${ref.path}`);
          const prev = this.store.get(ref.path);
          if (!prev) throw new Error(`Missing document in tx: ${ref.path}`);
          this.store.set(ref.path, { ...prev, ...structuredClone(data) });
        },
      };
      return await fn(tx);
    } finally {
      releaseLock();
    }
  }
}

function buildAuthDeps(): AuthDependencies {
  const users: Record<string, { decoded: Record<string, unknown>; doc: Record<string, unknown> | null }> = {
    'tok-waiter-a': {
      decoded: {
        uid: 'waiter-a',
        email: 'waiter-a@restA.com',
        role: 'waiter',
        tenantId: 'rest-A',
        branchId: 'main',
        firebase: { sign_in_provider: 'password' },
      },
      doc: {
        uid: 'waiter-a',
        role: 'waiter',
        tenantId: 'rest-A',
        branchId: 'main',
        status: 'active',
        displayName: 'Waiter A',
      },
    },
    'tok-waiter-no-tenant': {
      decoded: {
        uid: 'waiter-no-tenant',
        email: 'orphan@example.com',
        role: 'waiter',
        firebase: { sign_in_provider: 'password' },
      },
      doc: {
        uid: 'waiter-no-tenant',
        role: 'waiter',
        branchId: 'main',
        status: 'active',
      },
    },
    'tok-waiter-a-branch2': {
      decoded: {
        uid: 'waiter-a-b2',
        email: 'waiter-b2@restA.com',
        role: 'waiter',
        tenantId: 'rest-A',
        branchId: 'branch-2',
        firebase: { sign_in_provider: 'password' },
      },
      doc: {
        uid: 'waiter-a-b2',
        role: 'waiter',
        tenantId: 'rest-A',
        branchId: 'branch-2',
        status: 'active',
      },
    },
    'tok-super-admin': {
      decoded: {
        uid: 'super-admin-1',
        email: 'admin@spiraldine.com',
        role: 'super_admin',
        super_admin: true,
        firebase: { sign_in_provider: 'password' },
      },
      doc: {
        uid: 'super-admin-1',
        role: 'super_admin',
        status: 'active',
      },
    },
    'tok-fake-super-claim': {
      decoded: {
        uid: 'fake-super',
        email: 'fake@restA.com',
        role: 'waiter',
        super_admin: true,
        tenantId: 'rest-A',
        branchId: 'main',
        firebase: { sign_in_provider: 'password' },
      },
      doc: {
        uid: 'fake-super',
        role: 'waiter',
        tenantId: 'rest-A',
        branchId: 'main',
        status: 'active',
      },
    },
    'tok-anon-attacker': {
      decoded: {
        uid: 'anon-attacker',
        firebase: { sign_in_provider: 'anonymous' },
      },
      doc: null,
    },
    'tok-anon-legit': {
      decoded: {
        uid: 'anon-legit',
        firebase: { sign_in_provider: 'anonymous' },
      },
      doc: null,
    },
    'tok-cust-a': {
      decoded: {
        uid: 'cust-a',
        email: 'custa@example.com',
        email_verified: true,
        firebase: { sign_in_provider: 'password' },
      },
      doc: null,
    },
    'tok-cust-b': {
      decoded: {
        uid: 'cust-b',
        email: 'custb@example.com',
        email_verified: true,
        firebase: { sign_in_provider: 'password' },
      },
      doc: null,
    },
  };

  return {
    verifyIdToken: async (token: string) => {
      const entry = users[token];
      if (!entry) throw new Error('Invalid token');
      return entry.decoded as unknown as DecodedIdToken;
    },
    loadUserDoc: async (uid: string) => {
      for (const entry of Object.values(users)) {
        if (entry.decoded.uid === uid) return entry.doc;
      }
      return null;
    },
  };
}

function makeSeedDocs(): Record<string, Record<string, unknown>> {
  return {
    'users/waiter-a': { uid: 'waiter-a', role: 'waiter', tenantId: 'rest-A', branchId: 'main', status: 'active', displayName: 'Waiter A' },
    'users/waiter-a-b2': { uid: 'waiter-a-b2', role: 'waiter', tenantId: 'rest-A', branchId: 'branch-2', status: 'active' },
    'restaurants/rest-A': { name: 'Rest A', currency: 'INR', currencySymbol: '₹', taxRate: 5, serviceChargeRate: 5 },
    'restaurants/rest-A/tables/TBL-1': { id: 'TBL-1', tableNumber: '1', branchId: 'main', status: 'occupied' },
    'restaurants/rest-A/menu/default/items/ITEM-1': { name: 'Paneer Tikka', price: 250, isAvailable: true, station: 'GRILL' },
    'restaurants/rest-A/orders/ORD-CUST-B': {
      orderId: 'ORD-CUST-B',
      tenantId: 'rest-A',
      branchId: 'main',
      customerId: 'cust-b',
      customerName: 'Priya Private',
      phone: '+919999900001',
      total: 550,
      paymentStatus: 'pending',
      status: 'PREPARING',
      items: [{ orderItemId: 'OI-A1', itemId: 'ITEM-1', name: 'Paneer Tikka', count: 2, pricePerUnit: 250, totalPriceCents: 500 }],
    },
    'restaurants/rest-A/bills/BILL-ORD-CUST-B': {
      id: 'BILL-ORD-CUST-B',
      billId: 'BILL-ORD-CUST-B',
      orderId: 'ORD-CUST-B',
      tenantId: 'rest-A',
      branchId: 'main',
      tableId: 'TBL-1',
      tableNumber: '1',
      total: 1000,
      paidAmountCents: 0,
      paymentStatus: 'pending',
      items: [{ orderItemId: 'OI-A1', name: 'Paneer Tikka', count: 2, unitPriceCents: 450, totalPriceCents: 900 }],
    },
    'restaurants/rest-B': { name: 'Rest B', currency: 'INR', currencySymbol: '₹', taxRate: 5, serviceChargeRate: 5 },
    'restaurants/rest-B/tables/TBL-B1': { id: 'TBL-B1', tableNumber: '1', branchId: 'main', status: 'occupied' },
    'restaurants/rest-B/orders/ORD-B1': {
      orderId: 'ORD-B1',
      tenantId: 'rest-B',
      branchId: 'main',
      status: 'PREPARING',
      paymentStatus: 'pending',
      items: [{ orderItemId: 'OI-B1', itemId: 'ITEM-B1', name: 'Biryani', count: 2, pricePerUnit: 5000, totalPriceCents: 10000 }],
    },
    'restaurants/rest-B/bills/BILL-ORD-B1': {
      id: 'BILL-ORD-B1',
      billId: 'BILL-ORD-B1',
      orderId: 'ORD-B1',
      tenantId: 'rest-B',
      branchId: 'main',
      tableId: 'TBL-B1',
      tableNumber: '1',
      total: 11000,
      paidAmountCents: 0,
      paymentStatus: 'pending',
      items: [{ orderItemId: 'OI-B1', name: 'Biryani', count: 2, unitPriceCents: 5000, totalPriceCents: 10000 }],
    },
  };
}

let passed = 0;
function pass(name: string) {
  passed++;
  console.log(`[PASS] ${name}`);
}

async function main() {
  const authDeps = buildAuthDeps();

  // =========================================================================
  // P3-F01 TESTS: Cross-Tenant Billing Protection
  // =========================================================================
  {
    const db = new TrackingMockFirestore(makeSeedDocs());
    const res = createMockRes();
    await handleSplitBill(
      createMockReq({
        token: 'tok-waiter-a',
        body: { tenantId: 'rest-B', branchId: 'main', billId: 'BILL-ORD-B1', splitType: 'EQUAL', coversCount: 2 },
      }),
      res,
      db,
      authDeps
    );
    assert.equal(res.statusCode, 403);
    assert.equal(res.body?.code, 'TENANT_ACCESS_DENIED');
    assert.equal(db.writes.length, 0);
    pass('P3-F01.1: Restaurant A staff cannot split Restaurant B bill (403, 0 writes)');
  }

  {
    const db = new TrackingMockFirestore(makeSeedDocs());
    const res = createMockRes();
    await handleSettleBill(
      createMockReq({
        token: 'tok-waiter-a',
        body: { tenantId: 'rest-B', branchId: 'main', billId: 'BILL-ORD-B1', amountCents: 11000, paymentMethod: 'cash' },
      }),
      res,
      db,
      authDeps
    );
    assert.equal(res.statusCode, 403);
    assert.equal(res.body?.code, 'TENANT_ACCESS_DENIED');
    assert.equal(db.writes.length, 0);
    pass('P3-F01.2: Restaurant A staff cannot settle Restaurant B bill (403, 0 writes)');
  }

  {
    const db = new TrackingMockFirestore(makeSeedDocs());
    const res = createMockRes();
    await handleGenerateBill(
      createMockReq({
        token: 'tok-waiter-no-tenant',
        body: { tenantId: 'rest-B', branchId: 'main', orderId: 'ORD-B1' },
      }),
      res,
      db,
      authDeps
    );
    assert.equal(res.statusCode, 403);
    assert.equal(res.body?.code, 'TENANT_ACCESS_DENIED');
    assert.equal(db.writes.length, 0);
    pass('P3-F01.3: Missing authenticated tenantId fails closed on billing generate (403, 0 writes)');
  }

  {
    const db = new TrackingMockFirestore(makeSeedDocs());
    const res = createMockRes();
    await handleSettleBill(
      createMockReq({
        token: 'tok-waiter-no-tenant',
        body: { tenantId: 'rest-A', branchId: 'main', billId: 'BILL-ORD-CUST-B', amountCents: 1000, paymentMethod: 'cash' },
      }),
      res,
      db,
      authDeps
    );
    assert.equal(res.statusCode, 403);
    assert.equal(res.body?.code, 'TENANT_ACCESS_DENIED');
    assert.equal(db.writes.length, 0);
    pass('P3-F01.4: Missing authenticated tenantId fails closed on billing settle (403, 0 writes)');
  }

  {
    const db = new TrackingMockFirestore(makeSeedDocs());
    const res = createMockRes();
    await handleSplitBill(
      createMockReq({
        token: 'tok-fake-super-claim',
        body: { tenantId: 'rest-B', branchId: 'main', billId: 'BILL-ORD-B1', splitType: 'EQUAL', coversCount: 2 },
      }),
      res,
      db,
      authDeps
    );
    assert.equal(res.statusCode, 403);
    assert.equal(db.writes.length, 0);
    pass('P3-F01.5: Claim without super_admin role cannot bypass cross-tenant billing check (403)');
  }

  {
    const db = new TrackingMockFirestore(makeSeedDocs());
    const res = createMockRes();
    await handleSplitBill(
      createMockReq({
        token: 'tok-waiter-a-branch2',
        body: { tenantId: 'rest-A', branchId: 'branch-2', billId: 'BILL-ORD-CUST-B', splitType: 'EQUAL', coversCount: 2 },
      }),
      res,
      db,
      authDeps
    );
    assert.equal(res.statusCode, 403);
    assert.equal(res.body?.code, 'BRANCH_ACCESS_DENIED');
    assert.equal(db.writes.length, 0);
    pass('P3-F01.6: Staff spoofing their own branchId cannot split bill belonging to another branch (403, 0 writes)');
  }

  {
    const db = new TrackingMockFirestore(makeSeedDocs());
    const splitRes = createMockRes();
    await handleSplitBill(
      createMockReq({
        token: 'tok-waiter-a',
        body: { tenantId: 'rest-A', branchId: 'main', billId: 'BILL-ORD-CUST-B', splitType: 'EQUAL', coversCount: 2 },
      }),
      splitRes,
      db,
      authDeps
    );
    assert.equal(splitRes.statusCode, 200);

    const settleRes = createMockRes();
    await handleSettleBill(
      createMockReq({
        token: 'tok-waiter-a',
        body: { tenantId: 'rest-A', branchId: 'main', billId: 'BILL-ORD-CUST-B', amountCents: 1000, paymentMethod: 'cash' },
      }),
      settleRes,
      db,
      authDeps
    );
    assert.equal(settleRes.statusCode, 200);
    assert.equal(db.store.get('restaurants/rest-A/bills/BILL-ORD-CUST-B')?.paymentStatus, 'paid');
    pass('P3-F01.7: Authorized same-tenant & same-branch billing split + settle succeed (200)');
  }

  {
    const db = new TrackingMockFirestore(makeSeedDocs());
    const res = createMockRes();
    await handleSettleBill(
      createMockReq({
        token: 'tok-super-admin',
        body: { tenantId: 'rest-B', branchId: 'main', billId: 'BILL-ORD-B1', amountCents: 11000, paymentMethod: 'cash' },
      }),
      res,
      db,
      authDeps
    );
    assert.equal(res.statusCode, 200);
    assert.equal(db.store.get('restaurants/rest-B/bills/BILL-ORD-B1')?.paymentStatus, 'paid');
    pass('P3-F01.8: Verified Super Admin cross-tenant billing settlement succeeds (200)');
  }

  // =========================================================================
  // P3-F02 TESTS: Duplicate Order IDOR Protection & Concurrency
  // =========================================================================
  {
    const db = new TrackingMockFirestore(makeSeedDocs());
    const res = createMockRes();
    await ordersCreateHandler(
      createMockReq({
        token: 'tok-anon-attacker',
        body: { tenantId: 'rest-A', tableNumber: '1', orderId: 'ORD-CUST-B', items: [{ itemId: 'ITEM-1', count: 1 }] },
      }),
      res,
      db as unknown as Firestore,
      authDeps
    );
    assert.equal(res.statusCode, 409);
    assert.equal(res.body?.code, 'ORDER_ID_ALREADY_EXISTS');
    assert.equal(res.body?.order, undefined);
    assert.equal(db.writes.length, 0);
    pass('P3-F02.1: Anonymous user supplying existing orderId gets 409 without PII disclosure');
  }

  {
    const db = new TrackingMockFirestore(makeSeedDocs());
    const res = createMockRes();
    await ordersCreateHandler(
      createMockReq({
        token: 'tok-cust-a',
        body: { tenantId: 'rest-A', tableNumber: '1', orderId: 'ORD-CUST-B', items: [{ itemId: 'ITEM-1', count: 1 }] },
      }),
      res,
      db as unknown as Firestore,
      authDeps
    );
    assert.equal(res.statusCode, 409);
    assert.equal(res.body?.code, 'ORDER_ID_ALREADY_EXISTS');
    assert.equal(res.body?.order, undefined);
    assert.equal(db.writes.length, 0);
    pass('P3-F02.2: Authenticated Customer A supplying Customer B orderId gets 409 without PII');
  }

  {
    const db = new TrackingMockFirestore(makeSeedDocs());
    const res = createMockRes();
    await ordersCreateHandler(
      createMockReq({
        token: 'tok-cust-b',
        body: { tenantId: 'rest-A', tableNumber: '1', orderId: 'ORD-CUST-B', items: [{ itemId: 'ITEM-1', count: 1 }] },
      }),
      res,
      db as unknown as Firestore,
      authDeps
    );
    assert.equal(res.statusCode, 200);
    assert.equal(res.body?.isDuplicate, true);
    assert.equal((res.body?.order as Record<string, unknown> | undefined)?.customerId, 'cust-b');
    pass('P3-F02.3: Non-anonymous owning Customer B can retry own existing order (200 isDuplicate)');
  }

  {
    const db = new TrackingMockFirestore(makeSeedDocs());
    const okRes = createMockRes();
    await ordersCreateHandler(
      createMockReq({
        token: 'tok-waiter-a',
        body: { tenantId: 'rest-A', branchId: 'main', tableNumber: '1', orderId: 'ORD-CUST-B', items: [{ itemId: 'ITEM-1', count: 1 }] },
      }),
      okRes,
      db as unknown as Firestore,
      authDeps
    );
    assert.equal(okRes.statusCode, 200);
    assert.equal(okRes.body?.isDuplicate, true);

    const wrongBranchRes = createMockRes();
    await ordersCreateHandler(
      createMockReq({
        token: 'tok-waiter-a-branch2',
        body: { tenantId: 'rest-A', branchId: 'branch-2', tableNumber: '1', orderId: 'ORD-CUST-B', items: [{ itemId: 'ITEM-1', count: 1 }] },
      }),
      wrongBranchRes,
      db as unknown as Firestore,
      authDeps
    );
    assert.equal(wrongBranchRes.statusCode, 409);
    assert.equal(wrongBranchRes.body?.code, 'ORDER_ID_ALREADY_EXISTS');
    assert.equal(wrongBranchRes.body?.order, undefined);
    pass('P3-F02.4: Same-tenant/branch staff accesses order (200) while wrong-branch staff gets 409');
  }

  {
    const db = new TrackingMockFirestore(makeSeedDocs());
    const payload = {
      tenantId: 'rest-A',
      tableNumber: '1',
      orderId: 'ORD-CONCURRENT-1',
      idempotencyKey: 'IDEMP-CONCURRENT-1',
      items: [{ itemId: 'ITEM-1', count: 1 }],
    };
    const [r1, r2] = await Promise.all([
      (async () => {
        const res = createMockRes();
        await ordersCreateHandler(createMockReq({ token: 'tok-cust-b', body: payload }), res, db as unknown as Firestore, authDeps);
        return res;
      })(),
      (async () => {
        const res = createMockRes();
        await ordersCreateHandler(createMockReq({ token: 'tok-cust-b', body: payload }), res, db as unknown as Firestore, authDeps);
        return res;
      })(),
    ]);
    assert.equal(r1.statusCode, 200);
    assert.equal(r2.statusCode, 200);
    assert.notEqual(r1.body?.isDuplicate, r2.body?.isDuplicate);

    // Legit anonymous sequential retry using exact idempotencyKey + payloadHash succeeds
    const anonPayload = {
      tenantId: 'rest-A',
      tableNumber: '1',
      orderId: 'ORD-ANON-IDEMP-1',
      idempotencyKey: 'IDEMP-ANON-1',
      items: [{ itemId: 'ITEM-1', count: 1 }],
    };
    const anonFirst = createMockRes();
    await ordersCreateHandler(createMockReq({ token: 'tok-anon-legit', body: anonPayload }), anonFirst, db as unknown as Firestore, authDeps);
    assert.equal(anonFirst.statusCode, 200);
    assert.equal(anonFirst.body?.isDuplicate, false);

    const anonRetry = createMockRes();
    await ordersCreateHandler(createMockReq({ token: 'tok-anon-legit', body: anonPayload }), anonRetry, db as unknown as Firestore, authDeps);
    assert.equal(anonRetry.statusCode, 200);
    assert.equal(anonRetry.body?.isDuplicate, true);

    // Different anonymous attacker trying same orderId gets 409 without leaked doc
    const anonSnatch = createMockRes();
    await ordersCreateHandler(
      createMockReq({
        token: 'tok-anon-attacker',
        body: { tenantId: 'rest-A', tableNumber: '1', orderId: 'ORD-ANON-IDEMP-1', items: [{ itemId: 'ITEM-1', count: 1 }] },
      }),
      anonSnatch,
      db as unknown as Firestore,
      authDeps
    );
    assert.equal(anonSnatch.statusCode, 409);
    assert.equal(anonSnatch.body?.code, 'ORDER_ID_ALREADY_EXISTS');
    assert.equal(anonSnatch.body?.order, undefined);
    pass('P3-F02.5: Concurrent owner retries, anonymous idempotent retry, and attacker 409 collision');
  }

  // =========================================================================
  // P3-F03 TESTS: Canonical Document ID Validation & Router Traversal Defense
  // =========================================================================
  {
    const badIds: unknown[] = [
      'ORD1/subcol/DOC2',
      'ORD1%2Fsubcol',
      'ORD1%252Fsubcol',
      '.',
      '..',
      '../other',
      'ORD 1',
      ' ORD-1',
      '',
      'a'.repeat(129),
      { $ne: '' },
      ['ORD-1'],
      12345,
      null,
    ];
    for (const bad of badIds) {
      assert.equal(isValidDocId(bad), false, `Expected invalid docId for: ${JSON.stringify(bad)}`);
    }

    const goodIds = [
      'ORD-20261205-ABC123',
      'BILL-ORD-20261205-ABC123',
      'SES-20261205-XYZ',
      'TBL-12',
      'res-821720',
      'item_biryani-01',
      'order_Pq9xL',
    ];
    for (const good of goodIds) {
      assert.equal(isValidDocId(good), true, `Expected valid docId for: ${good}`);
    }
    assert.equal(validateRawUrlPathSegment('ORD1%2Fsub'), null);
    assert.equal(validateRawUrlPathSegment('ORD1%252Fsub'), null);
    assert.equal(validateTableNumberInput({ $gt: '' }).ok, false);
    assert.equal(validateTableNumberInput('12/sub').ok, false);
    assert.equal(validateTableNumberInput('12').ok, true);
    pass('P3-F03.1: Validator rejects malicious IDs/types and accepts canonical production IDs');
  }

  {
    for (const maliciousUrl of [
      '/api/orders/ORD1%2Fsubcol%2FDOC2/cancel',
      '/api/orders/ORD1%252Fsubcol%2FDOC2/cancel',
      '/api/orders/..%2Fother/kot/reprint',
      '/api/orders/ORD-1/items/ITEM%2F1/status',
    ]) {
      const res = createMockRes();
      await waiterRouterHandler(createMockReq({ method: 'POST', url: maliciousUrl, body: { tenantId: 'rest-A' } }), res);
      assert.equal(res.statusCode, 400, `Expected 400 for router path: ${maliciousUrl}, got ${res.statusCode}`);
      assert.equal(res.body?.code, 'INVALID_DOCUMENT_ID');
    }
    pass('P3-F03.2: Consolidated Waiter router blocks %2F / %252F / .. before handler dispatch (400)');
  }

  {
    const db = new TrackingMockFirestore(makeSeedDocs());
    const dbInitialReads = db.reads.length;

    const rOrderTenant = createMockRes();
    await ordersCreateHandler(
      createMockReq({ token: 'tok-cust-b', body: { tenantId: 'rest-A/sub/x', tableNumber: '1', items: [{ itemId: 'ITEM-1', count: 1 }] } }),
      rOrderTenant,
      db as unknown as Firestore,
      authDeps
    );
    assert.equal(rOrderTenant.statusCode, 400);

    const rOrderId = createMockRes();
    await ordersCreateHandler(
      createMockReq({ token: 'tok-cust-b', body: { tenantId: 'rest-A', tableNumber: '1', orderId: 'ORD/sub/x', items: [{ itemId: 'ITEM-1', count: 1 }] } }),
      rOrderId,
      db as unknown as Firestore,
      authDeps
    );
    assert.equal(rOrderId.statusCode, 400);

    const rOrderItem = createMockRes();
    await ordersCreateHandler(
      createMockReq({ token: 'tok-cust-b', body: { tenantId: 'rest-A', tableNumber: '1', items: [{ itemId: 'ITEM%2F1', count: 1 }] } }),
      rOrderItem,
      db as unknown as Firestore,
      authDeps
    );
    assert.equal(rOrderItem.statusCode, 400);

    const rSplit = createMockRes();
    await handleSplitBill(
      createMockReq({ token: 'tok-waiter-a', body: { tenantId: 'rest-A', billId: 'BILL/sub/1', splitType: 'EQUAL', coversCount: 2 } }),
      rSplit,
      db,
      authDeps
    );
    assert.equal(rSplit.statusCode, 400);

    const rDetails = createMockRes();
    await handleGetTableDetails(
      createMockReq({ method: 'GET', token: 'tok-waiter-a', query: { tableId: 'TBL-1/secretSub/DOC' } }),
      rDetails,
      { authDeps, db }
    );
    assert.equal(rDetails.statusCode, 400);

    const rAssign = createMockRes();
    await handleAssignWaiter(
      createMockReq({ token: 'tok-super-admin', body: { tableId: 'TBL-1', targetWaiterId: 'uid/sub/1' } }),
      rAssign,
      { authDeps, db: db as unknown as Firestore }
    );
    assert.equal(rAssign.statusCode, 400);

    const rRespond = createMockRes();
    await handleServiceRespond(
      createMockReq({ token: 'tok-waiter-a', body: { action: 'CLAIM', alertId: 'ALRT/sub/1' } }),
      rRespond,
      { authDeps, db }
    );
    assert.equal(rRespond.statusCode, 400);

    const rClocker = createMockRes();
    await handleShiftClocker(
      createMockReq({ token: 'tok-waiter-a', body: { action: 'START_BREAK', shiftId: '../shift' } }),
      rClocker,
      { authDeps, db }
    );
    assert.equal(rClocker.statusCode, 400);

    const rCustomers = createMockRes();
    await ownerCustomersHandler(
      createMockReq({ method: 'GET', token: 'tok-super-admin', query: { tenantId: 'rest-A/sub/x' } }),
      rCustomers,
      { authDeps, db }
    );
    assert.equal(rCustomers.statusCode, 400);

    const rPayCreate = createMockRes();
    await paymentsCreateOrderHandler(
      createMockReq({ body: { tenantId: 'rest-A', orderId: 'ORD/sub/1' } }),
      rPayCreate
    );
    assert.equal(rPayCreate.statusCode, 400);

    const rPayVerifyPost = createMockRes();
    await paymentsVerifyHandler(
      createMockReq({ body: { tenantId: 'rest-A', orderId: 'ORD-1', providerOrderId: 'order%2F123' } }),
      rPayVerifyPost
    );
    assert.equal(rPayVerifyPost.statusCode, 400);

    assert.equal(db.writes.length, 0, 'Invalid IDs must produce zero Firestore writes');
    assert.equal(db.reads.length, dbInitialReads, 'Rejected early invalid IDs performed zero Firestore reads');
    pass('P3-F03.3: All tested endpoints reject invalid IDs with 400 and 0 Firestore writes/reads');
  }

  console.log(`\nALL ${passed}/${passed} REMEDIATION 3A TESTS PASSED!`);
}

main().catch((err) => {
  console.error('Remediation 3A suite failed:', err);
  process.exit(1);
});
