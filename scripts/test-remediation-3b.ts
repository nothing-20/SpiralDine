/**
 * SPIRALDINE CYBERSECURITY — REMEDIATION 3B SECURITY & REGRESSION SUITE
 *
 * Verifies:
 *  - P3-F04: Email endpoint authorization (admin_registration) & strict input type/length safety
 *  - P3-F05: Input validation, numeric bounds (NaN/Infinity), invalid date handling, prototype hardening
 *  - P3-F06: Android ReceiptHtmlEscaper & print WebView hardening verification
 *  - P3-F07: Internal 500 error message masking with server log correlation IDs (preserving 4xx codes)
 *  - P3-F08: Customer login redirect URL validation (open-redirect & XSS prevention)
 */

delete process.env.FIRESTORE_EMULATOR_HOST;
process.env.FIREBASE_PROJECT_ID = 'demo-spiral-sec-3b';
process.env.NODE_ENV = 'test';

import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import type { VercelRequest, VercelResponse } from '@vercel/node';
import type { DecodedIdToken } from 'firebase-admin/auth';
import type { AuthDependencies } from '../api/_lib/authMiddleware.js';
import sendEmailHandler from '../api/send-email.js';
import specialBenefitsAdminHandler from '../api/special-benefits/admin.js';
import specialBenefitsEligibilityHandler from '../api/special-benefits/_eligibility.js';
import ordersCreateHandler from '../api/orders/create.js';
import handleGenerateBill from '../api/_waiter/billing/generate.js';
import handleSplitBill from '../api/_waiter/billing/split.js';
import handleSettleBill from '../api/_waiter/billing/settle.js';
import { deepSanitize } from '../api/_lib/firebaseAdmin.js';
import { sendInternalErrorResponse } from '../api/_lib/errorResponse.js';
import {
  isValidInternalRedirectPath,
  resolveSafeCustomerRedirect,
} from '../src/shared/utils/redirectValidation.js';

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
  public throwOnNextOp: Error | null = null;

  constructor(seed: Record<string, Record<string, unknown>> = {}) {
    for (const [docPath, data] of Object.entries(seed)) {
      this.store.set(docPath, structuredClone(data));
    }
  }

  private checkFault() {
    if (this.throwOnNextOp) {
      const err = this.throwOnNextOp;
      this.throwOnNextOp = null;
      throw err;
    }
  }

  private makeSnap(docPath: string) {
    const d = this.store.get(docPath);
    const id = docPath.split('/').filter(Boolean).pop() ?? '';
    return {
      exists: d !== undefined,
      id,
      ref: this.doc(docPath),
      data: () => (d ? structuredClone(d) : undefined),
    };
  }

  private makeQuery(colPath: string, filters: Array<{ field: string; op: string; val: unknown }> = []) {
    return {
      where: (field: string, op: string, val: unknown) =>
        this.makeQuery(colPath, [...filters, { field, op, val }]),
      limit: (_n: number) => this.makeQuery(colPath, filters),
      orderBy: (_f: string, _d?: string) => this.makeQuery(colPath, filters),
      get: async () => {
        this.checkFault();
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
        return this.doc(joined);
      },
    };
  }

  doc(docPath: string) {
    return {
      path: docPath,
      id: docPath.split('/').pop() ?? '',
      collection: (subCol: string) => this.collection(`${docPath}/${subCol}`),
      get: async () => {
        this.checkFault();
        return this.makeSnap(docPath);
      },
      set: async (data: Record<string, unknown>, opts?: { merge?: boolean }) => {
        this.checkFault();
        const prev = opts?.merge ? this.store.get(docPath) ?? {} : {};
        this.store.set(docPath, { ...prev, ...structuredClone(data) });
      },
      update: async (data: Record<string, unknown>) => {
        this.checkFault();
        const prev = this.store.get(docPath);
        if (!prev) throw new Error(`Missing document to update: ${docPath}`);
        this.store.set(docPath, { ...prev, ...structuredClone(data) });
      },
      delete: async () => {
        this.checkFault();
        this.store.delete(docPath);
      },
    };
  }

  async runTransaction<T>(fn: (tx: any) => Promise<T>): Promise<T> {
    this.checkFault();
    const tx = {
      get: async (ref: { get: () => Promise<unknown> }) => ref.get(),
      set: (ref: { path: string }, data: Record<string, unknown>, opts?: { merge?: boolean }) => {
        const prev = opts?.merge ? this.store.get(ref.path) ?? {} : {};
        this.store.set(ref.path, { ...prev, ...structuredClone(data) });
      },
      update: (ref: { path: string }, data: Record<string, unknown>) => {
        const prev = this.store.get(ref.path);
        if (!prev) throw new Error(`Missing document in tx: ${ref.path}`);
        this.store.set(ref.path, { ...prev, ...structuredClone(data) });
      },
    };
    return fn(tx);
  }
}

interface TokenSpec {
  uid: string;
  role: string;
  email: string;
  tenantId?: string;
}

function makeAuthDeps(db: TrackingMockFirestore, tokens: Record<string, TokenSpec>): AuthDependencies {
  return {
    loadUserDoc: async (uid: string) => {
      return db.store.get(`users/${uid}`) ? structuredClone(db.store.get(`users/${uid}`)!) : null;
    },
    verifyIdToken: async (token: string) => {
      const spec = tokens[token];
      if (!spec) {
        const err = new Error('Invalid token') as Error & { code?: string };
        err.code = 'auth/argument-error';
        throw err;
      }
      return {
        uid: spec.uid,
        email: spec.email,
        role: spec.role,
        tenantId: spec.tenantId,
        firebase: { sign_in_provider: 'password' },
      } as unknown as DecodedIdToken;
    },
  };
}

let passed = 0;
let failed = 0;

async function runCase(name: string, fn: () => Promise<void> | void) {
  try {
    await fn();
    console.log(`  PASS: ${name}`);
    passed++;
  } catch (err: any) {
    console.error(`  FAIL: ${name} -> ${err?.stack || err}`);
    failed++;
  }
}

async function main() {
  console.log('=== SPIRALDINE REMEDIATION 3B SECURITY SUITE ===\n');

  const tokens: Record<string, TokenSpec> = {
    'tok-cust': { uid: 'uid-cust-1', role: 'customer', email: 'cust@example.com' },
    'tok-applicant': { uid: 'uid-owner-app', role: 'owner', email: 'applicant@bistro.test' },
    'tok-other-owner': { uid: 'uid-owner-other', role: 'owner', email: 'other@bistro.test', tenantId: 'rest-other' },
    'tok-waiter-a': { uid: 'uid-waiter-a', role: 'waiter', email: 'waiter@restA.test', tenantId: 'rest-a' },
    'tok-super': { uid: 'uid-super', role: 'super_admin', email: 'super@spiraldine.test' },
  };

  const baseSeed = (): Record<string, Record<string, unknown>> => ({
    'users/uid-cust-1': { role: 'customer', email: 'cust@example.com' },
    'users/uid-owner-app': { role: 'owner', tenantId: 'rest-pending', email: 'applicant@bistro.test' },
    'users/uid-owner-other': { role: 'owner', tenantId: 'rest-other', email: 'other@bistro.test' },
    'users/uid-waiter-a': {
      role: 'waiter',
      tenantId: 'rest-a',
      restaurantId: 'rest-a',
      branchId: 'main',
      status: 'active',
    },
    'users/uid-super': { role: 'super_admin', email: 'super@spiraldine.test' },
    'restaurants/rest-pending': {
      id: 'rest-pending',
      name: 'Bistro Authoritative',
      ownerEmail: 'applicant@bistro.test',
      ownerName: 'Chef Owner',
      city: 'Bengaluru',
      status: 'pending_approval',
    },
    'restaurantApplications/rest-pending': {
      tenantId: 'rest-pending',
      ownerUid: 'uid-owner-app',
      ownerEmail: 'applicant@bistro.test',
      ownerName: 'Chef Owner',
      restaurantName: 'Bistro Authoritative',
      status: 'pending_approval',
      submittedAt: '2026-12-01T10:00:00Z',
    },
    'restaurantApplications/rest-approved': {
      tenantId: 'rest-approved',
      ownerUid: 'uid-owner-app',
      ownerEmail: 'applicant@bistro.test',
      restaurantName: 'Already Approved Bistro',
      status: 'approved',
    },
    'restaurants/rest-a': {
      id: 'rest-a',
      tenantId: 'rest-a',
      name: 'Rest A',
      currency: 'INR',
      status: 'active',
    },
    'restaurants/rest-a/tables/TBL-1': {
      id: 'TBL-1',
      tenantId: 'rest-a',
      restaurantId: 'rest-a',
      tableNumber: '1',
      status: 'available',
    },
    'restaurants/rest-a/menu/default/items/ITEM-1': {
      id: 'ITEM-1',
      tenantId: 'rest-a',
      name: 'Masala Dosa',
      price: 150,
      isAvailable: true,
    },
    'restaurants/rest-a/bills/BILL-1': {
      id: 'BILL-1',
      billId: 'BILL-1',
      tenantId: 'rest-a',
      branchId: 'main',
      orderId: 'ORD-1',
      tableNumber: '1',
      subtotal: 1000,
      tax: 50,
      serviceCharge: 50,
      total: 1100,
      paymentStatus: 'unpaid',
      items: [
        { orderItemId: 'ITEM-A', name: 'Dosa', count: 1, unitPriceCents: 500, totalPriceCents: 500 },
        { orderItemId: 'ITEM-B', name: 'Idli', count: 1, unitPriceCents: 500, totalPriceCents: 500 },
      ],
    },
    'restaurants/rest-a/orders/ORD-1': {
      id: 'ORD-1',
      orderId: 'ORD-1',
      tenantId: 'rest-a',
      branchId: 'main',
      tableNumber: '1',
      items: [{ orderItemId: 'ITEM-A', itemId: 'ITEM-1', name: 'Masala Dosa', count: 1, pricePerUnit: 150 }],
    },
  });

  // ---------------------------------------------------------------------------
  // P3-F04: Email Endpoint Authorization & Type Safety
  // ---------------------------------------------------------------------------
  console.log('[P3-F04] Email Authorization & Type Safety');

  await runCase('Customer cannot trigger admin_registration email (403)', async () => {
    const db = new TrackingMockFirestore(baseSeed());
    const authDeps = makeAuthDeps(db, tokens);
    let sent = 0;
    const req = createMockReq({
      token: 'tok-cust',
      body: {
        type: 'admin_registration',
        tenantId: 'rest-pending',
        restaurantName: 'Spoofed Restaurant',
      },
    });
    const res = createMockRes();
    await sendEmailHandler(req, res, {
      db,
      authDeps,
      sendMail: async () => {
        sent++;
        return { success: true, id: 'email-1' };
      },
    });
    assert.equal(res.statusCode, 403);
    assert.equal(res.body?.code, 'APPLICATION_ACCESS_DENIED');
    assert.equal(sent, 0);
  });

  await runCase('Verified applicant with pending_approval triggers admin_registration using authoritative Firestore data', async () => {
    const db = new TrackingMockFirestore(baseSeed());
    const authDeps = makeAuthDeps(db, tokens);
    const capturedSubjects: string[] = [];
    const req = createMockReq({
      token: 'tok-applicant',
      body: {
        type: 'admin_registration',
        tenantId: 'rest-pending',
        restaurantName: '<Spoofed Client Restaurant>',
        ownerEmail: 'attacker@evil.example',
      },
    });
    const res = createMockRes();
    await sendEmailHandler(req, res, {
      db,
      authDeps,
      sendMail: async (payload) => {
        capturedSubjects.push(payload.subject);
        return { success: true, id: 'email-2' };
      },
    });
    assert.equal(res.statusCode, 200);
    assert.equal(res.body?.success, true);
    assert.equal(capturedSubjects.length, 1);
    assert.ok(capturedSubjects[0].includes('Bistro Authoritative'));
    assert.ok(!capturedSubjects[0].includes('Spoofed'));
  });

  await runCase('Non-owner UID cannot trigger admin_registration for another tenant application (403)', async () => {
    const db = new TrackingMockFirestore(baseSeed());
    const authDeps = makeAuthDeps(db, tokens);
    const req = createMockReq({
      token: 'tok-other-owner',
      body: { type: 'admin_registration', tenantId: 'rest-pending' },
    });
    const res = createMockRes();
    await sendEmailHandler(req, res, { db, authDeps });
    assert.equal(res.statusCode, 403);
  });

  await runCase('Non-admin applicant cannot re-trigger admin_registration on approved application (403)', async () => {
    const db = new TrackingMockFirestore(baseSeed());
    const authDeps = makeAuthDeps(db, tokens);
    const req = createMockReq({
      token: 'tok-applicant',
      body: { type: 'admin_registration', tenantId: 'rest-approved' },
    });
    const res = createMockRes();
    await sendEmailHandler(req, res, { db, authDeps });
    assert.equal(res.statusCode, 403);
  });

  await runCase('Super admin is authorized to trigger admin_registration', async () => {
    const db = new TrackingMockFirestore(baseSeed());
    const authDeps = makeAuthDeps(db, tokens);
    let sent = 0;
    const req = createMockReq({
      token: 'tok-super',
      body: { type: 'admin_registration', tenantId: 'rest-pending' },
    });
    const res = createMockRes();
    await sendEmailHandler(req, res, {
      db,
      authDeps,
      sendMail: async () => {
        sent++;
        return { success: true, id: 'email-3' };
      },
    });
    assert.equal(res.statusCode, 200);
    assert.equal(sent, 1);
  });

  await runCase('send-email rejects non-string/object payloads on welcome & invoice cases (400)', async () => {
    const db = new TrackingMockFirestore(baseSeed());
    const authDeps = makeAuthDeps(db, tokens);
    const req = createMockReq({
      token: 'tok-cust',
      body: {
        type: 'invoice',
        to: 'cust@example.com',
        restaurantName: { $ne: '' },
        invoiceId: 'INV-1',
        amount: 100,
      },
    });
    const res = createMockRes();
    await sendEmailHandler(req, res, { db, authDeps });
    assert.equal(res.statusCode, 400);
  });

  // ---------------------------------------------------------------------------
  // P3-F05: Input Validation, Numeric Limits & Prototype Hardening
  // ---------------------------------------------------------------------------
  console.log('\n[P3-F05] Input Validation, Numeric Bounds, Dates & Prototype Hardening');

  await runCase('deepSanitize strips __proto__/constructor/prototype and normalizes NaN/Infinity', () => {
    const malicious: any = JSON.parse('{"safe":"ok","__proto__":{"polluted":true},"nested":{"constructor":{"bad":1},"prototype":{"bad":2}}}');
    malicious.nanVal = Number.NaN;
    malicious.infVal = Number.POSITIVE_INFINITY;
    malicious.arr = [1, Number.NaN, 'two'];

    const cleaned = deepSanitize(malicious);
    assert.equal((({} as any).polluted), undefined);
    assert.equal(Object.prototype.hasOwnProperty.call(cleaned, '__proto__'), false);
    assert.equal(Object.prototype.hasOwnProperty.call(cleaned.nested, 'constructor'), false);
    assert.equal(Object.prototype.hasOwnProperty.call(cleaned.nested, 'prototype'), false);
    assert.equal(cleaned.safe, 'ok');
    assert.equal(cleaned.nanVal, null);
    assert.equal(cleaned.infVal, null);
    assert.deepEqual(cleaned.arr, [1, null, 'two']);
  });

  await runCase('special-benefits/admin returns 400 INVALID_DATE (never 500 RangeError) on invalid dates', async () => {
    const db = new TrackingMockFirestore(baseSeed());
    const authDeps = makeAuthDeps(db, tokens);
    const req = createMockReq({
      token: 'tok-super',
      body: {
        memberName: 'VIP Diner',
        memberEmail: 'vip@example.com',
        startDate: 'not-a-valid-date-xyz',
      },
    });
    const res = createMockRes();
    await specialBenefitsAdminHandler(req, res, { db, authDeps });
    assert.equal(res.statusCode, 400);
    assert.equal(res.body?.code, 'INVALID_DATE');
  });

  await runCase('special-benefits/admin rejects out-of-range numeric bounds and NaN', async () => {
    const db = new TrackingMockFirestore(baseSeed());
    const authDeps = makeAuthDeps(db, tokens);
    const req = createMockReq({
      token: 'tok-super',
      body: {
        memberName: 'VIP Diner',
        memberEmail: 'vip@example.com',
        discountPercentage: Number.NaN,
      },
    });
    const res = createMockRes();
    await specialBenefitsAdminHandler(req, res, { db, authDeps });
    assert.equal(res.statusCode, 400);
    assert.equal(res.body?.code, 'INVALID_NUMERIC_BOUND');
  });

  await runCase('special-benefits/eligibility rejects NaN, negative, and infinite subtotal', async () => {
    const db = new TrackingMockFirestore(baseSeed());
    const authDeps = makeAuthDeps(db, tokens);
    for (const badSubtotal of [Number.NaN, Number.POSITIVE_INFINITY, -1, '500']) {
      const req = createMockReq({
        token: 'tok-cust',
        body: { tenantId: 'rest-a', subtotal: badSubtotal },
      });
      const res = createMockRes();
      await specialBenefitsEligibilityHandler(req, res, { authDeps });
      assert.equal(res.statusCode, 400);
      assert.equal(res.body?.code, 'INVALID_SUBTOTAL');
    }
  });

  await runCase('orders/create rejects NaN discount, invalid orderSequence, oversized strings, and >200 items', async () => {
    const db = new TrackingMockFirestore(baseSeed());
    const authDeps = makeAuthDeps(db, tokens);

    const nanDiscountRes = createMockRes();
    await ordersCreateHandler(
      createMockReq({
        token: 'tok-cust',
        body: {
          tenantId: 'rest-a',
          tableNumber: '1',
          discount: Number.NaN,
          items: [{ itemId: 'ITEM-1', count: 1 }],
        },
      }),
      nanDiscountRes,
      db,
      authDeps
    );
    assert.equal(nanDiscountRes.statusCode, 400);

    const badSeqRes = createMockRes();
    await ordersCreateHandler(
      createMockReq({
        token: 'tok-cust',
        body: {
          tenantId: 'rest-a',
          tableNumber: '1',
          orderSequence: 999999,
          items: [{ itemId: 'ITEM-1', count: 1 }],
        },
      }),
      badSeqRes,
      db,
      authDeps
    );
    assert.equal(badSeqRes.statusCode, 400);

    const longNameRes = createMockRes();
    await ordersCreateHandler(
      createMockReq({
        token: 'tok-cust',
        body: {
          tenantId: 'rest-a',
          tableNumber: '1',
          customerName: 'A'.repeat(200),
          items: [{ itemId: 'ITEM-1', count: 1 }],
        },
      }),
      longNameRes,
      db,
      authDeps
    );
    assert.equal(longNameRes.statusCode, 400);

    const tooManyItemsRes = createMockRes();
    await ordersCreateHandler(
      createMockReq({
        token: 'tok-cust',
        body: {
          tenantId: 'rest-a',
          tableNumber: '1',
          items: Array.from({ length: 201 }, () => ({ itemId: 'ITEM-1', count: 1 })),
        },
      }),
      tooManyItemsRes,
      db,
      authDeps
    );
    assert.equal(tooManyItemsRes.statusCode, 400);
    assert.equal(tooManyItemsRes.body?.code, 'MAX_ITEMS_EXCEEDED');
  });

  await runCase('waiter billing split & settle enforce strict enum allowlists, finite bounds, and doc IDs', async () => {
    const db = new TrackingMockFirestore(baseSeed());
    const authDeps = makeAuthDeps(db, tokens);

    const badSplitTypeRes = createMockRes();
    await handleSplitBill(
      createMockReq({
        token: 'tok-waiter-a',
        body: { tenantId: 'rest-a', billId: 'BILL-1', splitType: 'DROP_TABLE' },
      }),
      badSplitTypeRes,
      db,
      authDeps
    );
    assert.equal(badSplitTypeRes.statusCode, 400);
    assert.equal(badSplitTypeRes.body?.code, 'INVALID_SPLIT_TYPE');

    const badCoversRes = createMockRes();
    await handleSplitBill(
      createMockReq({
        token: 'tok-waiter-a',
        body: { tenantId: 'rest-a', billId: 'BILL-1', splitType: 'EQUAL', coversCount: 999 },
      }),
      badCoversRes,
      db,
      authDeps
    );
    assert.equal(badCoversRes.statusCode, 400);
    assert.equal(badCoversRes.body?.code, 'INVALID_NUMERIC_BOUND');

    const badSettleMethodRes = createMockRes();
    await handleSettleBill(
      createMockReq({
        token: 'tok-waiter-a',
        body: { tenantId: 'rest-a', billId: 'BILL-1', amountCents: 1100, paymentMethod: 'crypto' },
      }),
      badSettleMethodRes,
      db,
      authDeps
    );
    assert.equal(badSettleMethodRes.statusCode, 400);
    assert.equal(badSettleMethodRes.body?.code, 'INVALID_PAYMENT_METHOD');

    const nanCashRes = createMockRes();
    await handleSettleBill(
      createMockReq({
        token: 'tok-waiter-a',
        body: {
          tenantId: 'rest-a',
          billId: 'BILL-1',
          amountCents: 1100,
          paymentMethod: 'cash',
          cashTenderedCents: Number.NaN,
        },
      }),
      nanCashRes,
      db,
      authDeps
    );
    assert.equal(nanCashRes.statusCode, 400);
    assert.equal(nanCashRes.body?.code, 'INVALID_NUMERIC_BOUND');
  });

  // ---------------------------------------------------------------------------
  // P3-F06: Android Receipt HTML Escaping & WebView Settings Source Verification
  // ---------------------------------------------------------------------------
  console.log('\n[P3-F06] Android Receipt HTML Escaping Source Verification');

  await runCase('ReceiptScreen.kt escapes dynamic fields and disables WebView JS/file access', () => {
    const receiptPath = path.resolve(
      process.cwd(),
      'android/customer/src/main/java/com/spiralworld/spiraldine/ui/screens/ReceiptScreen.kt'
    );
    const content = fs.readFileSync(receiptPath, 'utf8');
    assert.ok(content.includes('internal object ReceiptHtmlEscaper'), 'Missing ReceiptHtmlEscaper');
    assert.ok(content.includes('settings.javaScriptEnabled = false'), 'Missing javaScriptEnabled = false');
    assert.ok(content.includes('settings.allowFileAccess = false'), 'Missing allowFileAccess = false');
    assert.ok(content.includes('settings.allowContentAccess = false'), 'Missing allowContentAccess = false');
    assert.ok(content.includes('val esc = ReceiptHtmlEscaper::escapeHtml'), 'Missing HTML escaping in generatePrintableHtml');
  });

  // ---------------------------------------------------------------------------
  // P3-F07: Internal Error Disclosure Masking
  // ---------------------------------------------------------------------------
  console.log('\n[P3-F07] Internal 500 Error Masking & Correlation IDs');

  await runCase('sendInternalErrorResponse masks raw secret message and includes correlation errorId', () => {
    const res = createMockRes();
    const origError = console.error;
    let logged = '';
    console.error = (...args: unknown[]) => {
      logged = args.map((a) => String(a)).join(' ');
    };
    try {
      sendInternalErrorResponse(
        res,
        '[TestContext]',
        new Error('SECRET_DB_CONNECTION_STRING_LEAK: projects/prod-123/databases/(default)')
      );
    } finally {
      console.error = origError;
    }
    assert.equal(res.statusCode, 500);
    assert.ok(typeof res.body?.errorId === 'string' && String(res.body.errorId).startsWith('ERR-'));
    assert.ok(!String(res.body?.error).includes('SECRET_DB_CONNECTION_STRING_LEAK'));
    assert.ok(logged.includes(String(res.body?.errorId)));
  });

  await runCase('orders/create masks unexpected internal exceptions with 500 + errorId', async () => {
    const db = new TrackingMockFirestore(baseSeed());
    const authDeps = makeAuthDeps(db, tokens);
    // Inject unexpected internal database error on the restaurant doc lookup (after staff check)
    const origDoc = db.doc.bind(db);
    db.doc = ((docPath: string) => {
      const d = origDoc(docPath);
      if (docPath === 'restaurants/rest-a') {
        d.get = async () => {
          throw new Error('INTERNAL_FIRESTORE_GRPC_FAILURE_XYZ');
        };
      }
      return d;
    }) as any;

    const res = createMockRes();
    await ordersCreateHandler(
      createMockReq({
        token: 'tok-cust',
        body: {
          tenantId: 'rest-a',
          tableNumber: '1',
          items: [{ itemId: 'ITEM-1', count: 1 }],
        },
      }),
      res,
      db,
      authDeps
    );
    assert.equal(res.statusCode, 500);
    assert.ok(String(res.body?.errorId).startsWith('ERR-'));
    assert.ok(!JSON.stringify(res.body).includes('INTERNAL_FIRESTORE_GRPC_FAILURE_XYZ'));
  });

  await runCase('billing generate/split/settle mask unexpected internal exceptions with 500 + errorId', async () => {
    for (const [label, handler, body] of [
      ['generate', handleGenerateBill, { tenantId: 'rest-a', orderId: 'ORD-1' }],
      ['split', handleSplitBill, { tenantId: 'rest-a', billId: 'BILL-1', splitType: 'EQUAL', coversCount: 2 }],
      ['settle', handleSettleBill, { tenantId: 'rest-a', billId: 'BILL-1', amountCents: 1100, paymentMethod: 'cash' }],
    ] as const) {
      const db = new TrackingMockFirestore(baseSeed());
      const authDeps = makeAuthDeps(db, tokens);
      const origDoc = db.doc.bind(db);
      db.doc = ((docPath: string) => {
        const d = origDoc(docPath);
        if (docPath.startsWith('restaurants/rest-a')) {
          d.get = async () => {
            throw new Error(`INTERNAL_SECRET_${label.toUpperCase()}_STACK`);
          };
        }
        return d;
      }) as any;

      const res = createMockRes();
      await (handler as any)(
        createMockReq({ token: 'tok-waiter-a', body }),
        res,
        db,
        authDeps
      );
      assert.equal(res.statusCode, 500, `${label} should return 500 on unexpected error`);
      assert.ok(String(res.body?.errorId).startsWith('ERR-'), `${label} missing errorId`);
      assert.ok(!JSON.stringify(res.body).includes('INTERNAL_SECRET_'), `${label} leaked internal secret`);
    }
  });

  await runCase('special-benefits/admin and send-email mask unexpected 500 errors without leaking internal details', async () => {
    const db1 = new TrackingMockFirestore(baseSeed());
    const authDeps1 = makeAuthDeps(db1, tokens);
    const origDoc1 = db1.doc.bind(db1);
    db1.doc = ((docPath: string) => {
      const d = origDoc1(docPath);
      if (docPath.startsWith('specialBenefits/')) {
        d.get = async () => {
          throw new Error('SECRET_ADMIN_INTERNAL_FAILURE');
        };
      }
      return d;
    }) as any;

    const adminRes = createMockRes();
    await specialBenefitsAdminHandler(
      createMockReq({ method: 'GET', token: 'tok-super', query: { id: 'BEN-1' } }),
      adminRes,
      { db: db1, authDeps: authDeps1 }
    );
    assert.equal(adminRes.statusCode, 500);
    assert.ok(String(adminRes.body?.errorId).startsWith('ERR-'));
    assert.ok(!JSON.stringify(adminRes.body).includes('SECRET_ADMIN_INTERNAL_FAILURE'));

    const db2 = new TrackingMockFirestore(baseSeed());
    const authDeps2 = makeAuthDeps(db2, tokens);
    const emailRes = createMockRes();
    await sendEmailHandler(
      createMockReq({
        token: 'tok-super',
        body: { type: 'admin_registration', tenantId: 'rest-pending' },
      }),
      emailRes,
      {
        db: db2,
        authDeps: authDeps2,
        sendMail: async () => {
          throw new Error('RESEND_INTERNAL_TOKEN_LEAK');
        },
      }
    );
    assert.equal(emailRes.statusCode, 500);
    assert.ok(String(emailRes.body?.errorId).startsWith('ERR-'));
    assert.ok(!JSON.stringify(emailRes.body).includes('RESEND_INTERNAL_TOKEN_LEAK'));
  });

  // ---------------------------------------------------------------------------
  // P3-F08: Customer Login Redirect Validation
  // ---------------------------------------------------------------------------
  console.log('\n[P3-F08] Customer Login Open-Redirect Validation');

  await runCase('Valid internal customer paths with query & hash are preserved', () => {
    assert.equal(resolveSafeCustomerRedirect('/customer/orders'), '/customer/orders');
    assert.equal(resolveSafeCustomerRedirect('/customer/home?tab=active#top'), '/customer/home?tab=active#top');
    assert.equal(resolveSafeCustomerRedirect('/menu/rest-a?table=4'), '/menu/rest-a?table=4');
    assert.equal(isValidInternalRedirectPath('/customer/cart'), true);
  });

  await runCase('Malicious external, protocol-relative, backslash, and script redirects fall back safely', () => {
    const attacks = [
      'https://evil.example/phish',
      'http://evil.example',
      '//evil.example/phish',
      '///evil.example',
      '/\\evil.example',
      '/%5cevil.example',
      '/%2f/evil.example',
      'javascript:alert(1)',
      '/javascript:alert(1)',
      'data:text/html,<script>alert(1)</script>',
      'customer/orders',
      '/\r\nevil.example',
      'https://spiraldine.com@evil.example/customer/home',
      '',
    ];
    for (const attack of attacks) {
      assert.equal(
        resolveSafeCustomerRedirect(attack),
        '/customer/home',
        `Expected fallback for attack redirect: ${JSON.stringify(attack)}`
      );
      assert.equal(isValidInternalRedirectPath(attack), false);
    }
  });

  console.log(`\n=== SUMMARY: ${passed} passed, ${failed} failed ===`);
  if (failed > 0) {
    process.exit(1);
  }
}

main().catch((err) => {
  console.error('Fatal suite error:', err);
  process.exit(1);
});
