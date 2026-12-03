import type { DecodedIdToken } from 'firebase-admin/auth';
import type { AuthDependencies } from '../api/_lib/authMiddleware.js';
import handleServiceAlerts from '../api/waiter/service/alerts.js';
import handleServiceRespond from '../api/waiter/service/respond.js';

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
          forEach: (cb: (doc: any) => void) => results.forEach(cb),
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

// Test harness helpers
function createMockRes() {
  const res: any = {
    _status: 200,
    _json: null,
    status(code: number) {
      this._status = code;
      return this;
    },
    json(data: any) {
      this._json = data;
      return this;
    },
    end() {
      return this;
    },
  };
  return res;
}

function createMockReq(options: {
  method?: string;
  token?: string;
  body?: any;
  query?: any;
  headers?: Record<string, string>;
}) {
  return {
    method: options.method || 'POST',
    headers: {
      ...(options.token ? { authorization: `Bearer ${options.token}` } : {}),
      ...(options.headers || {}),
    },
    body: options.body || {},
    query: options.query || {},
  } as any;
}

// Test Suite
async function runServiceAlertsTestSuite() {
  console.log('--- Starting Waiter Phase 2.7 Service Alerts Test Suite ---');
  let passed = 0;
  let failed = 0;

  function assert(condition: boolean, testName: string, detail?: string) {
    if (condition) {
      console.log(`  [PASS] ${testName}`);
      passed++;
    } else {
      console.error(`  [FAIL] ${testName}${detail ? ` - ${detail}` : ''}`);
      failed++;
    }
  }

  const db = new MockFirestore();
  const TENANT_ID = 'rest_tenant_alpha';
  const BRANCH_ID = 'branch_main';
  const OTHER_BRANCH = 'branch_downtown';

  // Seed Users
  const usersMap: Record<string, any> = {
    'token_waiter_1': {
      uid: 'waiter_uid_1',
      displayName: 'Waiter One',
      email: 'waiter1@spiraldine.test',
      role: 'waiter',
      status: 'active',
      tenantId: TENANT_ID,
      branchId: BRANCH_ID,
      assignedBranchIds: [BRANCH_ID],
    },
    'token_waiter_2': {
      uid: 'waiter_uid_2',
      displayName: 'Waiter Two',
      email: 'waiter2@spiraldine.test',
      role: 'waiter',
      status: 'active',
      tenantId: TENANT_ID,
      branchId: BRANCH_ID,
      assignedBranchIds: [BRANCH_ID],
    },
    'token_suspended': {
      uid: 'waiter_uid_suspended',
      displayName: 'Suspended Waiter',
      email: 'suspended@spiraldine.test',
      role: 'waiter',
      status: 'suspended',
      tenantId: TENANT_ID,
      branchId: BRANCH_ID,
      assignedBranchIds: [BRANCH_ID],
    },
    'token_other_branch': {
      uid: 'waiter_uid_other',
      displayName: 'Downtown Waiter',
      email: 'other@spiraldine.test',
      role: 'waiter',
      status: 'active',
      tenantId: TENANT_ID,
      branchId: OTHER_BRANCH,
      assignedBranchIds: [OTHER_BRANCH],
    },
  };

  const authDeps: AuthDependencies = {
    verifyIdToken: async (token: string): Promise<DecodedIdToken> => {
      const u = usersMap[token];
      if (!u) {
        throw new Error('auth/invalid-token');
      }
      return {
        uid: u.uid,
        email: u.email,
        name: u.displayName,
      } as any;
    },
    loadUserDoc: async (uid: string) => {
      for (const u of Object.values(usersMap)) {
        if (u.uid === uid) return u;
      }
      return null;
    },
  };

  // Seed Tables
  db.docs.set(`restaurants/${TENANT_ID}/tables/table_1`, {
    id: 'table_1',
    tableNumber: '1',
    branchId: BRANCH_ID,
    status: 'OCCUPIED',
    hasActiveAlert: true,
    activeAlertTypes: ['Water'],
  });

  // Seed Ready Orders (Kitchen Pickups)
  db.docs.set(`restaurants/${TENANT_ID}/orders/order_ready_1`, {
    orderId: 'order_ready_1',
    tableId: 'table_1',
    tableNumber: '1',
    branchId: BRANCH_ID,
    status: 'READY',
    readyAt: new Date(Date.now() - 90000).toISOString(), // 90 seconds ago
    createdAt: new Date(Date.now() - 900000).toISOString(),
    items: [
      { name: 'Butter Chicken', quantity: 1, station: 'CURRY' },
      { name: 'Garlic Naan', quantity: 2, station: 'TANDOOR' },
    ],
  });

  db.docs.set(`restaurants/${TENANT_ID}/orders/order_preparing_1`, {
    orderId: 'order_preparing_1',
    tableId: 'table_1',
    tableNumber: '1',
    branchId: BRANCH_ID,
    status: 'PREPARING',
    createdAt: new Date(Date.now() - 600000).toISOString(),
    items: [{ name: 'Paneer Tikka', quantity: 1 }],
  });

  // Seed Tableside Requests
  db.docs.set(`restaurants/${TENANT_ID}/waiterRequests/req_water_1`, {
    id: 'req_water_1',
    tableId: 'table_1',
    tableNumber: '1',
    branchId: BRANCH_ID,
    requestType: 'Water',
    status: 'Pending',
    priority: 'normal',
    description: 'Please bring cold water bottle',
    createdAt: new Date(Date.now() - 45000).toISOString(), // 45 seconds ago
  });

  // 1. Test Unauthenticated Call (401)
  {
    const req = createMockReq({ method: 'GET', query: { tenantId: TENANT_ID, branchId: BRANCH_ID } });
    const res = createMockRes();
    await handleServiceAlerts(req, res, { db, authDeps });
    assert(res._status === 401, 'Unauthenticated request rejected with 401', `Got ${res._status}`);
  }

  // 2. Test Suspended Staff Member (403)
  {
    const req = createMockReq({
      method: 'GET',
      token: 'token_suspended',
      query: { tenantId: TENANT_ID, branchId: BRANCH_ID },
    });
    const res = createMockRes();
    await handleServiceAlerts(req, res, { db, authDeps });
    assert(res._status === 403, 'Suspended staff member rejected with 403', `Got ${res._status}`);
  }

  // 3. Test Wrong Branch Request (403)
  {
    const req = createMockReq({
      method: 'GET',
      token: 'token_other_branch',
      query: { tenantId: TENANT_ID, branchId: BRANCH_ID },
    });
    const res = createMockRes();
    await handleServiceAlerts(req, res, { db, authDeps });
    assert(res._status === 403, 'Cross-branch request rejected with 403', `Got ${res._status}`);
  }

  // 4. Test Fetching Alerts for Authorized Branch (200 OK)
  {
    const req = createMockReq({
      method: 'GET',
      token: 'token_waiter_1',
      query: { tenantId: TENANT_ID, branchId: BRANCH_ID },
    });
    const res = createMockRes();
    await handleServiceAlerts(req, res, { db, authDeps });
    assert(res._status === 200, 'Authorized waiter can fetch active alerts', `Got ${res._status}`);
    const json = res._json;
    assert(json?.success === true, 'Response marked success');
    assert(json?.summary?.pickupCount === 1, 'Exactly 1 pickup alert found for READY order');
    assert(json?.summary?.assistanceCount === 1, 'Exactly 1 assistance request found');
    assert(json?.pickupAlerts[0]?.orderId === 'order_ready_1', 'Pickup alert matches order_ready_1');
    assert(json?.pickupAlerts[0]?.items?.length === 2, 'Pickup alert includes item breakdown');
    assert(json?.assistanceRequests[0]?.id === 'req_water_1', 'Assistance request matches req_water_1');
    assert(json?.assistanceRequests[0]?.status === 'Pending', 'Assistance status is Pending');
  }

  // 5. Test Atomic Claim by Waiter 1 (200 OK)
  {
    const req = createMockReq({
      method: 'POST',
      token: 'token_waiter_1',
      body: {
        tenantId: TENANT_ID,
        branchId: BRANCH_ID,
        action: 'CLAIM',
        alertId: 'req_water_1',
        idempotencyKey: 'idem_claim_req_1',
      },
    });
    const res = createMockRes();
    await handleServiceRespond(req, res, { db, authDeps });
    assert(res._status === 200, 'Waiter 1 successfully claims tableside request', `Got ${res._status}`);
    assert(res._json?.status === 'Accepted', 'Request status transitioned to Accepted');
    assert(res._json?.claimedBy === 'Waiter One', 'Claimed by Waiter One');
  }

  // 6. Test Concurrent Race: Waiter 2 attempts to claim the same request (409 Conflict)
  {
    const req = createMockReq({
      method: 'POST',
      token: 'token_waiter_2',
      body: {
        tenantId: TENANT_ID,
        branchId: BRANCH_ID,
        action: 'CLAIM',
        alertId: 'req_water_1',
      },
    });
    const res = createMockRes();
    await handleServiceRespond(req, res, { db, authDeps });
    assert(res._status === 409, 'Concurrent claim by Waiter 2 rejected with 409 Conflict', `Got ${res._status}`);
    assert(res._json?.code === 'ALERT_ALREADY_CLAIMED', 'Error code is ALERT_ALREADY_CLAIMED');
  }

  // 7. Test Idempotency Replay of Claim by Waiter 1 (returns 200 cached response)
  {
    const req = createMockReq({
      method: 'POST',
      token: 'token_waiter_1',
      body: {
        tenantId: TENANT_ID,
        branchId: BRANCH_ID,
        action: 'CLAIM',
        alertId: 'req_water_1',
        idempotencyKey: 'idem_claim_req_1',
      },
    });
    const res = createMockRes();
    await handleServiceRespond(req, res, { db, authDeps });
    assert(res._status === 200, 'Idempotency replay returns 200', `Got ${res._status}`);
    assert(res._json?.idempotencyReplay === true, 'Response flagged as idempotency replay');
  }

  // 8. Test Resolve Request by Waiter 1 (200 OK & Clears Table Alert Flag)
  {
    const req = createMockReq({
      method: 'POST',
      token: 'token_waiter_1',
      body: {
        tenantId: TENANT_ID,
        branchId: BRANCH_ID,
        action: 'RESOLVE',
        alertId: 'req_water_1',
      },
    });
    const res = createMockRes();
    await handleServiceRespond(req, res, { db, authDeps });
    assert(res._status === 200, 'Waiter 1 successfully resolves request', `Got ${res._status}`);
    assert(res._json?.status === 'Completed', 'Request status transitioned to Completed');

    const tableDoc = db.docs.get(`restaurants/${TENANT_ID}/tables/table_1`);
    assert(tableDoc?.hasActiveAlert === false, 'Table hasActiveAlert cleared when no active requests remain');
  }

  // 9. Test Mark Order Delivered (200 OK & Order Status -> SERVED)
  {
    const req = createMockReq({
      method: 'POST',
      token: 'token_waiter_1',
      body: {
        tenantId: TENANT_ID,
        branchId: BRANCH_ID,
        action: 'MARK_DELIVERED',
        orderId: 'order_ready_1',
      },
    });
    const res = createMockRes();
    await handleServiceRespond(req, res, { db, authDeps });
    assert(res._status === 200, 'Waiter marks ready order as delivered', `Got ${res._status}`);
    assert(res._json?.status === 'SERVED', 'Order status transitioned to SERVED');
    assert(res._json?.waiterName === 'Waiter One', 'Waiter attribution recorded');

    const orderDoc = db.docs.get(`restaurants/${TENANT_ID}/orders/order_ready_1`);
    assert(orderDoc?.status === 'SERVED', 'Order doc in database transitioned to SERVED');
    assert(orderDoc?.waiterId === 'waiter_uid_1', 'Database order records waiterId');
    assert(Array.isArray(orderDoc?.timeline) && orderDoc.timeline.some((e: any) => e.type === 'SERVED'), 'Timeline contains SERVED event');
  }

  // 10. Test Delivery on Non-Ready Order (400 Bad Request)
  {
    const req = createMockReq({
      method: 'POST',
      token: 'token_waiter_1',
      body: {
        tenantId: TENANT_ID,
        branchId: BRANCH_ID,
        action: 'MARK_DELIVERED',
        orderId: 'order_preparing_1', // still preparing
      },
    });
    const res = createMockRes();
    await handleServiceRespond(req, res, { db, authDeps });
    assert(res._status === 400, 'Delivery of non-ready order rejected with 400 Bad Request', `Got ${res._status}`);
    assert(res._json?.code === 'INVALID_ORDER_STATUS', 'Error code is INVALID_ORDER_STATUS');
  }

  // 11. Test Invalid Action (400 Bad Request)
  {
    const req = createMockReq({
      method: 'POST',
      token: 'token_waiter_1',
      body: {
        tenantId: TENANT_ID,
        branchId: BRANCH_ID,
        action: 'INVALID_FOO_ACTION',
      },
    });
    const res = createMockRes();
    await handleServiceRespond(req, res, { db, authDeps });
    assert(res._status === 400, 'Invalid action rejected with 400 Bad Request', `Got ${res._status}`);
  }

  console.log(`\nService Alerts Test Suite Completed: ${passed} passed, ${failed} failed.`);
  if (failed > 0) {
    process.exit(1);
  }
}

runServiceAlertsTestSuite().catch((err) => {
  console.error('Fatal test error:', err);
  process.exit(1);
});
