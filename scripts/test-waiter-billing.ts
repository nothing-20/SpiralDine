import type { DecodedIdToken } from 'firebase-admin/auth';
import type { AuthDependencies } from '../api/_lib/authMiddleware.js';
import handleGenerateBill from '../api/waiter/billing/generate.js';
import handleSplitBill from '../api/waiter/billing/split.js';
import handleSettlePayment from '../api/waiter/billing/settle.js';

// Mock in-memory test fixture store
class MockFirestore {
  public docs = new Map<string, Record<string, any>>();

  doc(path: string) {
    const self = this;
    return {
      id: path.split('/').pop()!,
      path,
      get: async () => {
        const data = self.docs.get(path);
        return {
          id: path.split('/').pop()!,
          exists: data !== undefined,
          data: () => (data ? JSON.parse(JSON.stringify(data)) : undefined),
        };
      },
      set: async (data: any, options?: { merge?: boolean }) => {
        const target = (options?.merge && self.docs.has(path)) ? { ...self.docs.get(path) } : {};
        Object.assign(target, data);
        self.docs.set(path, target);
      },
      update: async (data: any) => {
        const target = self.docs.get(path) ? { ...self.docs.get(path) } : {};
        Object.assign(target, data);
        self.docs.set(path, target);
      },
      collection: (subCol: string) => self.collection(`${path}/${subCol}`),
    };
  }

  private createQuery(path: string, filters: Array<{ field: string; op: string; val: any }>) {
    const self = this;
    return {
      where: (field: string, op: string, val: any) => {
        return self.createQuery(path, [...filters, { field, op, val }]);
      },
      get: async () => {
        const results: any[] = [];
        for (const [p, docData] of self.docs.entries()) {
          if (p.startsWith(`${path}/`) && p.slice(path.length + 1).indexOf('/') === -1) {
            let match = true;
            for (const f of filters) {
              const actual = docData ? docData[f.field] : undefined;
              if (f.op === '==' && actual !== f.val) {
                match = false;
                break;
              }
              if (f.op === 'in' && Array.isArray(f.val) && !f.val.includes(actual)) {
                match = false;
                break;
              }
            }
            if (match) {
              results.push({
                id: p.split('/').pop()!,
                data: () => JSON.parse(JSON.stringify(docData)),
              });
            }
          }
        }
        return {
          empty: results.length === 0,
          docs: results,
        };
      },
    };
  }

  collection(path: string) {
    const self = this;
    return {
      path,
      doc: (id: string) => self.doc(`${path}/${id}`),
      where: (field: string, op: string, val: any) => {
        return self.createQuery(path, [{ field, op, val }]);
      },
      get: async () => {
        return self.createQuery(path, []).get();
      },
    };
  }

  runTransaction(cb: (t: any) => Promise<any>) {
    const self = this;
    const tx = {
      get: async (ref: any) => ref.get(),
      set: (ref: any, data: any) => ref.set(data),
      update: (ref: any, data: any) => ref.update(data),
    };
    return cb(tx);
  }
}

// Mock Response Helper
function createMockRes() {
  const res: any = {
    statusCode: 200,
    headers: {},
    jsonData: null,
    status(code: number) {
      this.statusCode = code;
      return this;
    },
    json(data: any) {
      this.jsonData = data;
      return this;
    },
    end() {
      return this;
    },
    setHeader(name: string, value: string) {
      this.headers[name] = value;
      return this;
    },
  };
  return res;
}

const mockDb = new MockFirestore();

// Seed Mock Data
const TENANT_ID = 'test-restaurant-phase26';
const BRANCH_ID = 'main';
const TABLE_ID = 'TBL-12';
const TABLE_NUM = '12';
const SESSION_ID = 'SES-TABLE12-20261128';
const ORDER_ID = 'ORD-20261128-ABC123';
const BILL_ID = `BILL-${ORDER_ID}`;

// Restaurant Profile
mockDb.doc(`restaurants/${TENANT_ID}`).set({
  name: 'Spiral Stay Bistro',
  currency: 'INR',
  currencySymbol: '₹',
  taxRate: 5,
  serviceChargeRate: 5,
});

// Table
mockDb.doc(`restaurants/${TENANT_ID}/tables/${TABLE_ID}`).set({
  id: TABLE_ID,
  tableNumber: TABLE_NUM,
  branchId: BRANCH_ID,
  status: 'occupied',
  subStatus: 'ORDERED',
  sessionId: SESSION_ID,
  activeOrderId: ORDER_ID,
  hasActiveOrder: true,
});

// Primary Order
mockDb.doc(`restaurants/${TENANT_ID}/orders/${ORDER_ID}`).set({
  orderId: ORDER_ID,
  tenantId: TENANT_ID,
  branchId: BRANCH_ID,
  tableId: TABLE_ID,
  tableNumber: TABLE_NUM,
  sessionId: SESSION_ID,
  orderSource: 'waiter',
  status: 'PREPARING',
  paymentStatus: 'unpaid',
  items: [
    {
      orderItemId: 'ITEM-1',
      itemId: 'dish-paneer-tikka',
      name: 'Paneer Tikka',
      count: 2,
      pricePerUnit: 25000, // 250.00
      totalPriceCents: 50000,
    },
    {
      orderItemId: 'ITEM-2',
      itemId: 'dish-garlic-naan',
      name: 'Garlic Naan',
      count: 4,
      pricePerUnit: 5000, // 50.00
      totalPriceCents: 20000,
    },
  ],
  subtotal: 70000, // 700.00
  tax: 3500,       // 5% = 35.00
  serviceCharge: 3500, // 5% = 35.00
  total: 77000,    // 770.00
  createdAt: new Date().toISOString(),
});

// Dining Session
mockDb.doc(`restaurants/${TENANT_ID}/diningSessions/${SESSION_ID}`).set({
  id: SESSION_ID,
  tableId: TABLE_ID,
  tableNumber: TABLE_NUM,
  status: 'active',
  paymentStatus: 'unpaid',
  activeOrderIds: [ORDER_ID],
  totalAmount: 77000,
  createdAt: new Date().toISOString(),
});

// Staff Users Map
const mockUsers: Record<string, Record<string, unknown>> = {
  'uid-waiter-1': {
    role: 'waiter',
    tenantId: TENANT_ID,
    branchId: BRANCH_ID,
    status: 'active',
    email: 'waiter1@spiralstay.com',
  },
  'uid-waiter-wrong-branch': {
    role: 'waiter',
    tenantId: TENANT_ID,
    branchId: 'other-branch',
    status: 'active',
    email: 'waiter2@spiralstay.com',
  },
  'uid-suspended': {
    role: 'waiter',
    tenantId: TENANT_ID,
    branchId: BRANCH_ID,
    status: 'suspended',
    email: 'suspended@spiralstay.com',
  },
};

for (const [uid, userData] of Object.entries(mockUsers)) {
  mockDb.doc(`users/${uid}`).set(userData);
}

function createAuthDeps(users: Record<string, Record<string, unknown>>): AuthDependencies {
  return {
    verifyIdToken: async (token: string) => {
      const uid = token.replace(/^mock-token-/, '');
      if (token === 'invalid-token' || !uid || !users[uid]) {
        throw new Error('Invalid Firebase ID token');
      }
      const user = users[uid];
      return {
        uid,
        email: (user?.email as string) || `${uid}@spiralstay.com`,
        firebase: {
          sign_in_provider: 'password',
        },
        tenantId: (user?.tenantId as string) || TENANT_ID,
      } as unknown as DecodedIdToken;
    },
    loadUserDoc: async (uid: string) => {
      return users[uid] || null;
    },
  };
}

const authDeps = createAuthDeps(mockUsers);

console.log('--- STARTING SPIRALDINE WAITER PHASE 2.6 BILLING & PAYMENT SUITE ---');

async function runTests() {
  let passed = 0;
  let failed = 0;

  function assertTest(name: string, condition: boolean, extra?: any) {
    if (condition) {
      console.log(`✓ TEST PASSED: ${name}`);
      passed++;
    } else {
      console.error(`✗ TEST FAILED: ${name}`, extra !== undefined ? extra : '');
      failed++;
    }
  }

  // TEST 1: Unauthenticated request rejected (401)
  {
    const req: any = { method: 'POST', headers: {}, body: { tenantId: TENANT_ID, tableId: TABLE_ID } };
    const res = createMockRes();
    await handleGenerateBill(req, res, mockDb, authDeps);
    assertTest('1. Unauthenticated request rejected (401)', res.statusCode === 401);
  }

  // TEST 2: Suspended staff rejected (403)
  {
    const req: any = {
      method: 'POST',
      headers: { authorization: 'Bearer mock-token-uid-suspended' },
      body: { tenantId: TENANT_ID, tableId: TABLE_ID },
    };
    const res = createMockRes();
    await handleGenerateBill(req, res, mockDb, authDeps);
    assertTest('2. Suspended staff rejected (403)', res.statusCode === 403);
  }

  // TEST 3: Staff with wrong branch rejected (403)
  {
    const req: any = {
      method: 'POST',
      headers: { authorization: 'Bearer mock-token-uid-waiter-wrong-branch' },
      body: { tenantId: TENANT_ID, branchId: BRANCH_ID, tableId: TABLE_ID },
    };
    const res = createMockRes();
    await handleGenerateBill(req, res, mockDb, authDeps);
    assertTest('3. Staff with wrong branch rejected (403)', res.statusCode === 403);
  }

  // TEST 4: Valid Bill Generation (200) with minor-unit calculation
  let generatedBill: any = null;
  {
    const req: any = {
      method: 'POST',
      headers: { authorization: 'Bearer mock-token-uid-waiter-1' },
      body: { tenantId: TENANT_ID, branchId: BRANCH_ID, tableId: TABLE_ID, sessionId: SESSION_ID },
    };
    const res = createMockRes();
    await handleGenerateBill(req, res, mockDb, authDeps);
    generatedBill = res.jsonData?.bill;
    assertTest(
      '4. Valid Bill Generation with authoritative minor-unit totals',
      res.statusCode === 200 &&
        res.jsonData?.success === true &&
        generatedBill != null &&
        generatedBill.subtotal === 70000 &&
        generatedBill.tax === 3500 &&
        generatedBill.serviceCharge === 3500 &&
        generatedBill.total === 77000 &&
        res.jsonData?.currencySymbol === '₹'
    );
  }

  // TEST 5: Split Bill - Equal Split across 3 covers (200)
  {
    const req: any = {
      method: 'POST',
      headers: { authorization: 'Bearer mock-token-uid-waiter-1' },
      body: {
        tenantId: TENANT_ID,
        branchId: BRANCH_ID,
        billId: BILL_ID,
        splitType: 'EQUAL',
        coversCount: 3,
      },
    };
    const res = createMockRes();
    await handleSplitBill(req, res, mockDb, authDeps);
    const covers = res.jsonData?.covers;
    const sumAllocated = covers?.reduce((acc: number, c: any) => acc + c.allocatedAmountCents, 0);
    assertTest(
      '5. Equal Split across 3 covers with exact cent allocation matching total (77000)',
      res.statusCode === 200 &&
        res.jsonData?.success === true &&
        covers?.length === 3 &&
        sumAllocated === 77000
    );
  }

  // TEST 6: Split Bill - Custom Amount Over-Allocation rejected (400)
  {
    const req: any = {
      method: 'POST',
      headers: { authorization: 'Bearer mock-token-uid-waiter-1' },
      body: {
        tenantId: TENANT_ID,
        branchId: BRANCH_ID,
        billId: BILL_ID,
        splitType: 'CUSTOM_AMOUNT',
        customAmountsCents: [50000, 30000], // 80000 > 77000
      },
    };
    const res = createMockRes();
    await handleSplitBill(req, res, mockDb, authDeps);
    assertTest('6. Custom Amount Over-Allocation rejected (400)', res.statusCode === 400);
  }

  // TEST 7: Split Bill - Custom Amount Under-Allocation rejected (400)
  {
    const req: any = {
      method: 'POST',
      headers: { authorization: 'Bearer mock-token-uid-waiter-1' },
      body: {
        tenantId: TENANT_ID,
        branchId: BRANCH_ID,
        billId: BILL_ID,
        splitType: 'CUSTOM_AMOUNT',
        customAmountsCents: [40000, 30000], // 70000 < 77000
      },
    };
    const res = createMockRes();
    await handleSplitBill(req, res, mockDb, authDeps);
    assertTest('7. Custom Amount Under-Allocation rejected (400)', res.statusCode === 400);
  }

  // TEST 8: Split Bill - Valid Custom Amount Split (200)
  {
    const req: any = {
      method: 'POST',
      headers: { authorization: 'Bearer mock-token-uid-waiter-1' },
      body: {
        tenantId: TENANT_ID,
        branchId: BRANCH_ID,
        billId: BILL_ID,
        splitType: 'CUSTOM_AMOUNT',
        customAmountsCents: [40000, 37000], // 40000 + 37000 = 77000
      },
    };
    const res = createMockRes();
    await handleSplitBill(req, res, mockDb, authDeps);
    assertTest(
      '8. Valid Custom Amount Split perfectly totaling 77000 (200)',
      res.statusCode === 200 && res.jsonData?.success === true && res.jsonData?.covers?.length === 2
    );
  }

  // TEST 9: Split Bill - By Item Assignment Duplicate Item Error (400)
  {
    const req: any = {
      method: 'POST',
      headers: { authorization: 'Bearer mock-token-uid-waiter-1' },
      body: {
        tenantId: TENANT_ID,
        branchId: BRANCH_ID,
        billId: BILL_ID,
        splitType: 'BY_ITEM',
        itemAssignments: {
          'cover-1': ['ITEM-1'],
          'cover-2': ['ITEM-1', 'ITEM-2'], // ITEM-1 assigned twice!
        },
      },
    };
    const res = createMockRes();
    await handleSplitBill(req, res, mockDb, authDeps);
    assertTest('9. By-Item duplicate assignment rejected (400)', res.statusCode === 400);
  }

  // TEST 10: Cash Settlement - Insufficient cash tendered rejected (400)
  {
    const req: any = {
      method: 'POST',
      headers: { authorization: 'Bearer mock-token-uid-waiter-1' },
      body: {
        tenantId: TENANT_ID,
        branchId: BRANCH_ID,
        billId: BILL_ID,
        amountCents: 40000,
        paymentMethod: 'cash',
        cashTenderedCents: 35000, // 350.00 < 400.00
      },
    };
    const res = createMockRes();
    await handleSettlePayment(req, res, mockDb, authDeps);
    assertTest('10. Insufficient cash tendered rejected (400)', res.statusCode === 400);
  }

  // TEST 11: Cash Settlement - Valid Partial Cover 1 Settlement with Change (200)
  const idempKey1 = `IDEMP-SETTLE-COV1-${Date.now()}`;
  {
    const req: any = {
      method: 'POST',
      headers: { authorization: 'Bearer mock-token-uid-waiter-1' },
      body: {
        tenantId: TENANT_ID,
        branchId: BRANCH_ID,
        billId: BILL_ID,
        coverId: `COVER-${BILL_ID}-1`,
        amountCents: 40000,
        paymentMethod: 'cash',
        cashTenderedCents: 50000, // 500.00 -> Change: 100.00 (10000 cents)
        idempotencyKey: idempKey1,
      },
    };
    const res = createMockRes();
    await handleSettlePayment(req, res, mockDb, authDeps);
    assertTest(
      '11. Partial Cash Settlement with change calculated (200)',
      res.statusCode === 200 &&
        res.jsonData?.success === true &&
        res.jsonData?.changeDueCents === 10000 &&
        res.jsonData?.remainingBalanceCents === 37000 &&
        res.jsonData?.isFullySettled === false,
      { status: res.statusCode, data: res.jsonData }
    );
  }

  // TEST 12: Idempotency Replay on Partial Cash Settlement returns cached result (200, isDuplicate: true)
  {
    const req: any = {
      method: 'POST',
      headers: { authorization: 'Bearer mock-token-uid-waiter-1' },
      body: {
        tenantId: TENANT_ID,
        branchId: BRANCH_ID,
        billId: BILL_ID,
        coverId: `COVER-${BILL_ID}-1`,
        amountCents: 40000,
        paymentMethod: 'cash',
        cashTenderedCents: 50000,
        idempotencyKey: idempKey1,
      },
    };
    const res = createMockRes();
    await handleSettlePayment(req, res, mockDb, authDeps);
    assertTest(
      '12. Idempotency replay returns cached 200 with isDuplicate: true',
      res.statusCode === 200 && res.jsonData?.isDuplicate === true
    );
  }

  // TEST 13: Room Charge Settlement - Missing Room Number rejected (400)
  {
    const req: any = {
      method: 'POST',
      headers: { authorization: 'Bearer mock-token-uid-waiter-1' },
      body: {
        tenantId: TENANT_ID,
        branchId: BRANCH_ID,
        billId: BILL_ID,
        amountCents: 37000,
        paymentMethod: 'room_charge',
        // missing roomNumber
      },
    };
    const res = createMockRes();
    await handleSettlePayment(req, res, mockDb, authDeps);
    assertTest('13. Room Charge missing roomNumber rejected (400)', res.statusCode === 400);
  }

  // TEST 14: Overpayment beyond outstanding balance rejected (400)
  {
    const req: any = {
      method: 'POST',
      headers: { authorization: 'Bearer mock-token-uid-waiter-1' },
      body: {
        tenantId: TENANT_ID,
        branchId: BRANCH_ID,
        billId: BILL_ID,
        amountCents: 50000, // Remaining balance is 37000!
        paymentMethod: 'card',
        cardRef: 'AUTH-9988',
        cardLast4: '4242',
      },
    };
    const res = createMockRes();
    await handleSettlePayment(req, res, mockDb, authDeps);
    assertTest('14. Overpayment beyond remaining balance rejected (400)', res.statusCode === 400);
  }

  // TEST 15: Valid Final Cover 2 Settlement via UPI / Card (200, isFullySettled: true)
  const idempKey2 = `IDEMP-SETTLE-COV2-${Date.now()}`;
  {
    const req: any = {
      method: 'POST',
      headers: { authorization: 'Bearer mock-token-uid-waiter-1' },
      body: {
        tenantId: TENANT_ID,
        branchId: BRANCH_ID,
        billId: BILL_ID,
        coverId: `COVER-${BILL_ID}-2`,
        amountCents: 37000,
        paymentMethod: 'upi',
        upiTxnRef: 'UPI-REF-99887766',
        idempotencyKey: idempKey2,
      },
    };
    const res = createMockRes();
    await handleSettlePayment(req, res, mockDb, authDeps);
    assertTest(
      '15. Final Cover Settlement via UPI completes bill (200, isFullySettled: true)',
      res.statusCode === 200 &&
        res.jsonData?.success === true &&
        res.jsonData?.remainingBalanceCents === 0 &&
        res.jsonData?.isFullySettled === true &&
        res.jsonData?.paymentStatus === 'paid'
    );
  }

  // TEST 16: Already Paid Bill Settlement attempt returns early (already settled)
  {
    const req: any = {
      method: 'POST',
      headers: { authorization: 'Bearer mock-token-uid-waiter-1' },
      body: {
        tenantId: TENANT_ID,
        branchId: BRANCH_ID,
        billId: BILL_ID,
        amountCents: 1000,
        paymentMethod: 'cash',
      },
    };
    const res = createMockRes();
    await handleSettlePayment(req, res, mockDb, authDeps);
    assertTest(
      '16. Settlement on already paid bill returns alreadySettled / remainingBalance 0',
      res.statusCode === 200 && res.jsonData?.remainingBalanceCents === 0
    );
  }

  console.log(`\n======================================================`);
  console.log(`RESULTS: ${passed} PASSED, ${failed} FAILED.`);
  console.log(`======================================================`);

  if (failed > 0) {
    process.exit(1);
  }
}

runTests().catch((err) => {
  console.error('Fatal error in test suite:', err);
  process.exit(1);
});
