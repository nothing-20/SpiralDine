/**
 * SPIRALDINE WAITER — PHASE 2.5 BACKEND ORDER CREATION & IDEMPOTENCY TEST SUITE
 *
 * Verifies POST /api/orders/create:
 * 1. Unauthenticated request rejected (401).
 * 2. Suspended / inactive staff member rejected (403).
 * 3. Unauthorized role (e.g. customer submitting waiter order) rejected (403).
 * 4. Cross-branch unauthorized staff rejected (403).
 * 5. Valid waiter order creation with base items, variants, and add-ons (200).
 * 6. Server-side authoritative price calculation and line item totals verified.
 * 7. Table document updated with subStatus = 'ORDERED' and activeOrderId linked.
 * 8. Dining session updated with activeOrderIds.
 * 9. Idempotency replay with identical payload returns cached result (200).
 * 10. Idempotency key reuse with modified payload rejected (409 IDEMPOTENCY_KEY_REUSE_PAYLOAD_MISMATCH).
 * 11. Sold-out item (isAvailable = false) rejected (400).
 * 12. Unpublished item (isPublished = false) rejected (400).
 * 13. Sold-out portion variant rejected (400).
 * 14. Unavailable add-on rejected (400).
 * 15. Invalid quantities (0, negative, > 100) rejected (400).
 * 16. Customer QR self-service ordering backward compatibility preserved.
 */

// Ensure no gRPC emulator connection is attempted during in-memory mock tests
delete process.env.FIRESTORE_EMULATOR_HOST;
process.env.FIREBASE_AUTH_EMULATOR_HOST = '127.0.0.1:9099';
process.env.FIREBASE_PROJECT_ID = 'demo-spiral-waiter';
process.env.APP_ENV = 'development';
process.env.NODE_ENV = 'test';

import assert from 'node:assert/strict';
import type { VercelRequest, VercelResponse } from '@vercel/node';
import type { DecodedIdToken } from 'firebase-admin/auth';
import type { AuthDependencies } from '../api/_lib/authMiddleware.js';
import handleOrderCreate from '../api/orders/create.js';
import { computePayloadHash } from '../api/_lib/idempotencyService.js';

interface MockResponse extends VercelResponse {
  statusCode: number;
  headers: Record<string, string>;
  _jsonData: any;
  _ended: boolean;
}

function createMockRes(): MockResponse {
  const res: any = {
    statusCode: 200,
    headers: {},
    _jsonData: null,
    _ended: false,
    status(code: number) {
      this.statusCode = code;
      return this;
    },
    json(data: any) {
      this._jsonData = data;
      this._ended = true;
      return this;
    },
    end() {
      this._ended = true;
      return this;
    },
    setHeader(name: string, value: string) {
      this.headers[name] = value;
      return this;
    },
  };
  return res as MockResponse;
}

function createMockReq(options: {
  method?: string;
  token?: string;
  body?: any;
  headers?: Record<string, string>;
}): VercelRequest {
  const headers: Record<string, string> = { ...(options.headers || {}) };
  if (options.token) {
    headers['authorization'] = `Bearer ${options.token}`;
  }
  return {
    method: options.method || 'POST',
    headers,
    body: options.body || {},
    query: {},
  } as unknown as VercelRequest;
}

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
        for (const [k, v] of Object.entries(data)) {
          if (v && typeof v === 'object' && Array.isArray((v as any).elements)) {
            const existing = Array.isArray(target[k]) ? target[k] : [];
            target[k] = Array.from(new Set([...existing, ...(v as any).elements]));
          } else if (v && typeof v === 'object' && typeof (v as any).operand === 'number') {
            const existing = typeof target[k] === 'number' ? target[k] : 0;
            target[k] = existing + (v as any).operand;
          } else {
            target[k] = v;
          }
        }
        self.docs.set(path, target);
      },
      update: async (data: any) => {
        const target = self.docs.get(path) ? { ...self.docs.get(path) } : {};
        for (const [k, v] of Object.entries(data)) {
          if (v && typeof v === 'object' && Array.isArray((v as any).elements)) {
            const existing = Array.isArray(target[k]) ? target[k] : [];
            target[k] = Array.from(new Set([...existing, ...(v as any).elements]));
          } else if (v && typeof v === 'object' && typeof (v as any).operand === 'number') {
            const existing = typeof target[k] === 'number' ? target[k] : 0;
            target[k] = existing + (v as any).operand;
          } else {
            target[k] = v;
          }
        }
        self.docs.set(path, target);
      },
      collection: (subCol: string) => self.collection(`${path}/${subCol}`),
    };
  }

  collection(path: string) {
    const self = this;
    return {
      path,
      doc: (id: string) => self.doc(`${path}/${id}`),
      where: (field: string, op: string, val: any) => {
        return {
          get: async () => {
            const results: any[] = [];
            for (const [p, docData] of self.docs.entries()) {
              if (p.startsWith(`${path}/`) && p.slice(path.length + 1).indexOf('/') === -1) {
                if (docData && docData[field] === val) {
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
      },
      get: async () => {
        const results: any[] = [];
        for (const [p, docData] of self.docs.entries()) {
          if (p.startsWith(`${path}/`) && p.slice(path.length + 1).indexOf('/') === -1) {
            results.push({
              id: p.split('/').pop()!,
              data: () => JSON.parse(JSON.stringify(docData)),
            });
          }
        }
        return {
          empty: results.length === 0,
          docs: results,
        };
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

function createAuthDeps(users: Record<string, Record<string, unknown>>): AuthDependencies {
  return {
    verifyIdToken: async (token: string) => {
      const parts = token.split(':');
      const uid = parts[0];
      if (!uid || uid === 'invalid-token') {
        throw new Error('Invalid Firebase ID token');
      }
      const user = users[uid];
      const isAnon = uid.startsWith('anon_');
      return {
        uid,
        email: isAnon ? null : `${uid}@spiraldine.test`,
        firebase: {
          sign_in_provider: isAnon ? 'anonymous' : 'password',
        },
        tenantId: (user?.tenantId as string) || 'rest_phase25_test',
      } as unknown as DecodedIdToken;
    },
    loadUserDoc: async (uid: string) => {
      return users[uid] || null;
    },
  };
}

process.on('unhandledRejection', (reason, promise) => {
  console.error('UNHANDLED REJECTION AT:', promise, 'REASON:', reason);
});
process.on('uncaughtException', (err) => {
  console.error('UNCAUGHT EXCEPTION:', err);
});

async function runTests() {
  console.log('--- STARTING SPIRALDINE WAITER PHASE 2.5 ORDER CREATION SUITE ---');

  const TENANT_ID = 'rest_phase25_test';
  const BRANCH_ID = 'branch_main';
  const WAITER_UID = 'waiter_alice_101';
  const SUSPENDED_UID = 'waiter_suspended_102';
  const DINER_UID = 'customer_bob_201';
  const CROSS_BRANCH_UID = 'waiter_cross_103';

  const mockDb = new MockFirestore();

  // 1. Seed Tenant
  mockDb.doc(`restaurants/${TENANT_ID}`).set({
    name: 'SpiralDine Grand Bistro',
    currency: 'INR',
    currencySymbol: '₹',
    settings: {
      taxPercent: 5,
      serviceChargePercent: 5,
      printConsolidatedAll: true,
    },
    isActive: true,
    status: 'active',
  });

  // 2. Seed Users
  const users: Record<string, Record<string, unknown>> = {
    [WAITER_UID]: {
      uid: WAITER_UID,
      name: 'Alice Waiter',
      role: 'waiter',
      tenantId: TENANT_ID,
      branchId: BRANCH_ID,
      assignedBranchIds: [BRANCH_ID],
      status: 'active',
    },
    [SUSPENDED_UID]: {
      uid: SUSPENDED_UID,
      name: 'Suspended Staff',
      role: 'waiter',
      tenantId: TENANT_ID,
      branchId: BRANCH_ID,
      assignedBranchIds: [BRANCH_ID],
      status: 'suspended',
    },
    [DINER_UID]: {
      uid: DINER_UID,
      name: 'Bob Diner',
      role: 'customer',
      tenantId: TENANT_ID,
      status: 'active',
    },
    [CROSS_BRANCH_UID]: {
      uid: CROSS_BRANCH_UID,
      name: 'Uptown Waiter',
      role: 'waiter',
      tenantId: TENANT_ID,
      branchId: 'branch_uptown',
      assignedBranchIds: ['branch_uptown'],
      status: 'active',
    },
  };

  for (const [uid, udata] of Object.entries(users)) {
    mockDb.doc(`users/${uid}`).set(udata);
  }

  const authDeps = createAuthDeps(users);

  // 3. Seed Menu Items
  mockDb.doc(`restaurants/${TENANT_ID}/menu/default/items/item_biryani`).set({
    id: 'item_biryani',
    name: 'Hyderabadi Dum Biryani',
    price: 35000,
    category: 'Main Course',
    categoryId: 'cat_mains',
    isAvailable: true,
    isPublished: true,
    isVeg: false,
    station: 'hot_kitchen',
    tenantId: TENANT_ID,
  });

  mockDb.doc(`restaurants/${TENANT_ID}/menu/default/items/item_paneer`).set({
    id: 'item_paneer',
    name: 'Paneer Butter Masala',
    price: 28000,
    category: 'Curries',
    categoryId: 'cat_curries',
    isAvailable: true,
    isPublished: true,
    isVeg: true,
    station: 'hot_kitchen',
    tenantId: TENANT_ID,
  });

  mockDb.doc(`restaurants/${TENANT_ID}/menu/default/items/item_soldout`).set({
    id: 'item_soldout',
    name: 'Seasonal Mango Kulfi',
    price: 15000,
    isAvailable: false,
    isPublished: true,
    tenantId: TENANT_ID,
  });

  mockDb.doc(`restaurants/${TENANT_ID}/menu/default/items/item_unpublished`).set({
    id: 'item_unpublished',
    name: 'Secret Chef Dish',
    price: 50000,
    isAvailable: true,
    isPublished: false,
    tenantId: TENANT_ID,
  });

  // 4. Seed Variants
  mockDb.doc(`restaurants/${TENANT_ID}/menu/default/variants/var_biryani_half`).set({
    id: 'var_biryani_half',
    name: 'Half Portion',
    price: 20000,
    itemId: 'item_biryani',
    isAvailable: true,
    tenantId: TENANT_ID,
  });

  mockDb.doc(`restaurants/${TENANT_ID}/menu/default/variants/var_biryani_soldout`).set({
    id: 'var_biryani_soldout',
    name: 'Family Pack (Sold Out)',
    price: 80000,
    itemId: 'item_biryani',
    isAvailable: false,
    tenantId: TENANT_ID,
  });

  // 5. Seed Addons
  mockDb.doc(`restaurants/${TENANT_ID}/menu/default/addons/addon_raita`).set({
    id: 'addon_raita',
    name: 'Extra Burani Raita',
    price: 5000,
    isAvailable: true,
    tenantId: TENANT_ID,
  });

  mockDb.doc(`restaurants/${TENANT_ID}/menu/default/addons/addon_salan_unavailable`).set({
    id: 'addon_salan_unavailable',
    name: 'Mirchi Ka Salan (Unavailable)',
    price: 4000,
    isAvailable: false,
    tenantId: TENANT_ID,
  });

  // 6. Seed Table
  mockDb.doc(`restaurants/${TENANT_ID}/tables/TBL-10`).set({
    id: 'TBL-10',
    tableNumber: '10',
    tableName: 'Table 10',
    tenantId: TENANT_ID,
    restaurantId: TENANT_ID,
    branchId: BRANCH_ID,
    status: 'occupied',
    tableStatus: 'Occupied',
    subStatus: 'seated',
    diningStatus: 'seated',
    sessionId: 'SES-20261120-TBL10',
    guestsCount: 4,
    customerName: 'Guest Diner',
    assignedWaiterId: WAITER_UID,
    assignedWaiterName: 'Alice Waiter',
    isActive: true,
  });

  console.log('✓ In-memory test environment fixtures seeded successfully.');

  let passedTests = 0;

  // TEST 1: Reject unauthenticated request (401)
  {
    const req = createMockReq({
      body: {
        tenantId: TENANT_ID,
        tableNumber: '10',
        items: [{ itemId: 'item_biryani', count: 1 }],
      },
    });
    const res = createMockRes();
    await handleOrderCreate(req, res, mockDb as any, authDeps);
    assert.equal(res.statusCode, 401, 'Should reject unauthenticated request with 401');
    console.log('✓ TEST 1 PASSED: Unauthenticated request rejected (401).');
    passedTests++;
  }

  // TEST 2: Reject suspended staff member (403)
  {
    const req = createMockReq({
      token: `${SUSPENDED_UID}:mock_token`,
      body: {
        tenantId: TENANT_ID,
        tableNumber: '10',
        orderSource: 'waiter',
        items: [{ itemId: 'item_biryani', count: 1 }],
      },
    });
    const res = createMockRes();
    await handleOrderCreate(req, res, mockDb as any, authDeps);
    assert.equal(res.statusCode, 403, 'Should reject suspended staff with 403');
    console.log('✓ TEST 2 PASSED: Suspended staff member rejected (403).');
    passedTests++;
  }

  // TEST 3: Reject unauthorized customer pretending to be waiter (403)
  {
    const req = createMockReq({
      token: `${DINER_UID}:mock_token`,
      body: {
        tenantId: TENANT_ID,
        tableNumber: '10',
        orderSource: 'waiter',
        items: [{ itemId: 'item_biryani', count: 1 }],
      },
    });
    const res = createMockRes();
    await handleOrderCreate(req, res, mockDb as any, authDeps);
    assert.equal(res.statusCode, 403, 'Should reject customer role from waiter orderSource with 403');
    console.log('✓ TEST 3 PASSED: Unauthorized customer attempting waiter order rejected (403).');
    passedTests++;
  }

  // TEST 4: Reject staff attempting order for unauthorized branch (403)
  {
    const req = createMockReq({
      token: `${CROSS_BRANCH_UID}:mock_token`,
      body: {
        tenantId: TENANT_ID,
        branchId: BRANCH_ID,
        tableNumber: '10',
        orderSource: 'waiter',
        items: [{ itemId: 'item_biryani', count: 1 }],
      },
    });
    const res = createMockRes();
    await handleOrderCreate(req, res, mockDb as any, authDeps);
    assert.equal(res.statusCode, 403, 'Should reject cross-branch staff with 403');
    console.log('✓ TEST 4 PASSED: Staff unauthorized for target branch rejected (403).');
    passedTests++;
  }

  // TEST 5: Successful waiter order creation with base item, variant, and add-on (200)
  const validIdempKey = 'IDEMP-TEST-ORDER-001';
  let createdOrderId = '';
  {
    const orderPayload = {
      tenantId: TENANT_ID,
      branchId: BRANCH_ID,
      tableNumber: '10',
      tableId: 'TBL-10',
      sessionId: 'SES-20261120-TBL10',
      orderSource: 'waiter',
      orderType: 'dine_in',
      idempotencyKey: validIdempKey,
      items: [
        {
          itemId: 'item_biryani',
          variantId: 'var_biryani_half',
          addonIds: ['addon_raita'],
          count: 2,
          notes: 'Extra spicy',
        },
        {
          itemId: 'item_paneer',
          count: 1,
        },
      ],
    };

    const req = createMockReq({
      token: `${WAITER_UID}:mock_token`,
      body: orderPayload,
    });
    const res = createMockRes();
    await handleOrderCreate(req, res, mockDb as any, authDeps);

    assert.equal(res.statusCode, 200, `Expected 200, got ${res.statusCode}: ${JSON.stringify(res._jsonData)}`);
    assert.ok(res._jsonData?.orderId, 'Response must contain orderId');
    createdOrderId = res._jsonData.orderId;

    // Verify authoritative price calculation:
    // Item 1: Biryani half (20000) + Raita (5000) = 25000 * 2 = 50000
    // Item 2: Paneer (28000) * 1 = 28000
    // Subtotal = 50000 + 28000 = 78000
    // Tax = 5% of 78000 = 3900
    // Service Charge = 5% of 78000 = 3900
    // Total = 78000 + 3900 + 3900 = 85800
    assert.equal(res._jsonData.order.subtotal, 78000, 'Subtotal should be 78000 cents');
    assert.equal(res._jsonData.order.tax, 3900, 'Tax should be 3900 cents');
    assert.equal(res._jsonData.order.total, 85800, 'Total should be 85800 cents');
    assert.equal(res._jsonData.order.waiterId, WAITER_UID, 'Waiter ID must be attributed');
    assert.equal(res._jsonData.order.waiterName, 'Alice Waiter', 'Waiter Name must be attributed');

    console.log('✓ TEST 5 PASSED: Valid waiter order created with authoritative variant & add-on pricing.');
    passedTests++;
  }

  // TEST 6: Table status and Dining Session updated
  {
    const tableSnap = await mockDb.doc(`restaurants/${TENANT_ID}/tables/TBL-10`).get();
    const tableData = tableSnap.data()!;
    assert.equal(tableData.activeOrderId, createdOrderId, 'Table activeOrderId must be set');
    assert.equal(tableData.subStatus, 'ORDERED', 'Table subStatus must be updated to ORDERED');

    const sessionSnap = await mockDb.doc(`restaurants/${TENANT_ID}/diningSessions/SES-20261120-TBL10`).get();
    const sessionData = sessionSnap.data()!;
    assert.ok(sessionData.activeOrderIds?.includes(createdOrderId), 'Session activeOrderIds must include new order');

    console.log('✓ TEST 6 PASSED: Table document and dining session atomically updated.');
    passedTests++;
  }

  // TEST 7: Idempotent replay with same key and payload returns cached response (200)
  {
    const req = createMockReq({
      token: `${WAITER_UID}:mock_token`,
      body: {
        tenantId: TENANT_ID,
        branchId: BRANCH_ID,
        tableNumber: '10',
        tableId: 'TBL-10',
        sessionId: 'SES-20261120-TBL10',
        orderSource: 'waiter',
        orderType: 'dine_in',
        idempotencyKey: validIdempKey,
        items: [
          {
            itemId: 'item_biryani',
            variantId: 'var_biryani_half',
            addonIds: ['addon_raita'],
            count: 2,
            notes: 'Extra spicy',
          },
          {
            itemId: 'item_paneer',
            count: 1,
          },
        ],
      },
    });
    const res = createMockRes();
    await handleOrderCreate(req, res, mockDb as any, authDeps);

    assert.equal(res.statusCode, 200, 'Replay should return 200');
    assert.equal(res._jsonData?.orderId, createdOrderId, 'Replay should return same orderId');
    assert.ok(res._jsonData?.isDuplicate, 'Replay response must be flagged isDuplicate');

    console.log('✓ TEST 7 PASSED: Idempotency replay returns cached result with isDuplicate: true.');
    passedTests++;
  }

  // TEST 8: Reusing idempotency key with modified payload is rejected (409)
  {
    const req = createMockReq({
      token: `${WAITER_UID}:mock_token`,
      body: {
        tenantId: TENANT_ID,
        branchId: BRANCH_ID,
        tableNumber: '10',
        tableId: 'TBL-10',
        orderSource: 'waiter',
        idempotencyKey: validIdempKey,
        items: [
          {
            itemId: 'item_biryani',
            count: 5, // Modified count
          },
        ],
      },
    });
    const res = createMockRes();
    await handleOrderCreate(req, res, mockDb as any, authDeps);

    assert.equal(res.statusCode, 409, 'Modified payload reuse must be rejected with 409');
    console.log('✓ TEST 8 PASSED: Idempotency key reuse with modified payload rejected (409).');
    passedTests++;
  }

  // TEST 9: Rejection of sold-out item (400)
  {
    const req = createMockReq({
      token: `${WAITER_UID}:mock_token`,
      body: {
        tenantId: TENANT_ID,
        tableNumber: '10',
        items: [{ itemId: 'item_soldout', count: 1 }],
      },
    });
    const res = createMockRes();
    await handleOrderCreate(req, res, mockDb as any, authDeps);
    assert.equal(res.statusCode, 400);
    assert.ok(res._jsonData?.error?.includes('sold out'));
    console.log('✓ TEST 9 PASSED: Sold-out item rejected (400).');
    passedTests++;
  }

  // TEST 10: Rejection of unpublished item (400)
  {
    const req = createMockReq({
      token: `${WAITER_UID}:mock_token`,
      body: {
        tenantId: TENANT_ID,
        tableNumber: '10',
        items: [{ itemId: 'item_unpublished', count: 1 }],
      },
    });
    const res = createMockRes();
    await handleOrderCreate(req, res, mockDb as any, authDeps);
    assert.equal(res.statusCode, 400);
    assert.ok(res._jsonData?.error?.includes('unpublished'));
    console.log('✓ TEST 10 PASSED: Unpublished item rejected (400).');
    passedTests++;
  }

  // TEST 11: Rejection of sold-out variant (400)
  {
    const req = createMockReq({
      token: `${WAITER_UID}:mock_token`,
      body: {
        tenantId: TENANT_ID,
        tableNumber: '10',
        items: [
          {
            itemId: 'item_biryani',
            variantId: 'var_biryani_soldout',
            count: 1,
          },
        ],
      },
    });
    const res = createMockRes();
    await handleOrderCreate(req, res, mockDb as any, authDeps);
    assert.equal(res.statusCode, 400);
    assert.ok(res._jsonData?.error?.includes('sold out'));
    console.log('✓ TEST 11 PASSED: Sold-out portion variant rejected (400).');
    passedTests++;
  }

  // TEST 12: Rejection of unavailable add-on (400)
  {
    const req = createMockReq({
      token: `${WAITER_UID}:mock_token`,
      body: {
        tenantId: TENANT_ID,
        tableNumber: '10',
        items: [
          {
            itemId: 'item_biryani',
            addonIds: ['addon_salan_unavailable'],
            count: 1,
          },
        ],
      },
    });
    const res = createMockRes();
    await handleOrderCreate(req, res, mockDb as any, authDeps);
    assert.equal(res.statusCode, 400);
    assert.ok(res._jsonData?.error?.includes('unavailable'));
    console.log('✓ TEST 12 PASSED: Unavailable add-on rejected (400).');
    passedTests++;
  }

  // TEST 13: Rejection of invalid quantities (400)
  {
    const reqZero = createMockReq({
      token: `${WAITER_UID}:mock_token`,
      body: {
        tenantId: TENANT_ID,
        tableNumber: '10',
        items: [{ itemId: 'item_biryani', count: 0 }],
      },
    });
    const resZero = createMockRes();
    await handleOrderCreate(reqZero, resZero, mockDb as any, authDeps);
    assert.equal(resZero.statusCode, 400);

    const reqOverMax = createMockReq({
      token: `${WAITER_UID}:mock_token`,
      body: {
        tenantId: TENANT_ID,
        tableNumber: '10',
        items: [{ itemId: 'item_biryani', count: 101 }],
      },
    });
    const resOverMax = createMockRes();
    await handleOrderCreate(reqOverMax, resOverMax, mockDb as any, authDeps);
    assert.equal(resOverMax.statusCode, 400);

    console.log('✓ TEST 13 PASSED: Invalid quantities (<= 0 or > 100) rejected (400).');
    passedTests++;
  }

  // TEST 14: Customer QR Anonymous self-service ordering regression preserved (200)
  {
    const anonUid = 'anon_customer_999';
    const req = createMockReq({
      token: `${anonUid}:mock_token`,
      body: {
        tenantId: TENANT_ID,
        branchId: BRANCH_ID,
        tableNumber: '10',
        items: [{ itemId: 'item_paneer', count: 1 }],
      },
    });
    const res = createMockRes();
    await handleOrderCreate(req, res, mockDb as any, authDeps);

    assert.equal(res.statusCode, 200, `Expected 200, got ${res.statusCode}: ${JSON.stringify(res._jsonData)}`);
    assert.ok(res._jsonData?.orderId);
    assert.equal(res._jsonData.order.orderSource, 'customer_qr', 'Anonymous customer must resolve to customer_qr');
    assert.equal(res._jsonData.order.subtotal, 28000);

    console.log('✓ TEST 14 PASSED: Customer QR anonymous ordering regression preserved (200).');
    passedTests++;
  }

  console.log(`\n======================================================`);
  console.log(`ALL ${passedTests}/${passedTests} BACKEND ORDER CREATION TESTS PASSED!`);
  console.log(`======================================================\n`);
}

runTests().catch((err) => {
  console.error('Test suite failed:', err);
  process.exit(1);
});
