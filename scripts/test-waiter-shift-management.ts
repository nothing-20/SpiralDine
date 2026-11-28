import type { DecodedIdToken } from 'firebase-admin/auth';
import type { AuthDependencies } from '../api/_lib/authMiddleware.js';
import handleShiftClocker from '../api/waiter/shift/clocker.js';
import handleShiftHandover from '../api/waiter/shift/handover.js';
import handleShiftCloseRequest from '../api/waiter/shift/close-request.js';
import handleShiftStatus from '../api/waiter/shift/status.js';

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
                exists: true,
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
      add: async (data: any) => {
        const autoId = `auto_${Date.now()}_${Math.random().toString(36).substring(2, 7)}`;
        const docPath = `${path}/${autoId}`;
        self.docs.set(docPath, { id: autoId, ...data });
        return self.doc(docPath);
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

// Test Runner
async function runShiftManagementTestSuite() {
  console.log('--- Starting Waiter Phase 2.8 Shift Management & Handover Test Suite ---');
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
  const TENANT_ID = 'rest_shift_tenant';
  const BRANCH_ID = 'branch_flagship';
  const OTHER_BRANCH = 'branch_suburb';

  const usersMap: Record<string, any> = {
    'token_w1': {
      uid: 'uid_w1',
      displayName: 'Alice Server',
      email: 'alice@spiraldine.test',
      role: 'waiter',
      status: 'active',
      tenantId: TENANT_ID,
      branchId: BRANCH_ID,
      assignedBranchIds: [BRANCH_ID],
    },
    'token_w2': {
      uid: 'uid_w2',
      displayName: 'Bob Server',
      email: 'bob@spiraldine.test',
      role: 'waiter',
      status: 'active',
      tenantId: TENANT_ID,
      branchId: BRANCH_ID,
      assignedBranchIds: [BRANCH_ID],
    },
    'token_w3': {
      uid: 'uid_w3',
      displayName: 'Charlie Server',
      email: 'charlie@spiraldine.test',
      role: 'waiter',
      status: 'active',
      tenantId: TENANT_ID,
      branchId: BRANCH_ID,
      assignedBranchIds: [BRANCH_ID],
    },
    'token_suspended': {
      uid: 'uid_suspended',
      displayName: 'Inactive Server',
      email: 'inactive@spiraldine.test',
      role: 'waiter',
      status: 'suspended',
      tenantId: TENANT_ID,
      branchId: BRANCH_ID,
      assignedBranchIds: [BRANCH_ID],
    },
    'token_other_branch': {
      uid: 'uid_other',
      displayName: 'Suburb Server',
      email: 'suburb@spiraldine.test',
      role: 'waiter',
      status: 'active',
      tenantId: TENANT_ID,
      branchId: OTHER_BRANCH,
      assignedBranchIds: [OTHER_BRANCH],
    },
  };

  // Seed colleague directory
  db.docs.set(`users/uid_w1`, usersMap['token_w1']);
  db.docs.set(`users/uid_w2`, usersMap['token_w2']);
  db.docs.set(`users/uid_w3`, usersMap['token_w3']);

  const authDeps: AuthDependencies = {
    verifyIdToken: async (token: string): Promise<DecodedIdToken> => {
      const u = usersMap[token];
      if (!u) throw new Error('auth/invalid-token');
      return { uid: u.uid, email: u.email, name: u.displayName } as any;
    },
    loadUserDoc: async (uid: string) => {
      for (const u of Object.values(usersMap)) {
        if (u.uid === uid) return u;
      }
      return null;
    },
  };

  // Seed Tables assigned to Alice (w1)
  db.docs.set(`restaurants/${TENANT_ID}/tables/table_10`, {
    id: 'table_10',
    tableNumber: '10',
    branchId: BRANCH_ID,
    status: 'OCCUPIED',
    assignedWaiterId: 'uid_w1',
    assignedWaiterName: 'Alice Server',
  });

  db.docs.set(`restaurants/${TENANT_ID}/tables/table_11`, {
    id: 'table_11',
    tableNumber: '11',
    branchId: BRANCH_ID,
    status: 'OCCUPIED',
    assignedWaiterId: 'uid_w1',
    assignedWaiterName: 'Alice Server',
  });

  // 1. Unauthenticated Clocker Request (401)
  {
    const req = createMockReq({ method: 'POST', body: { tenantId: TENANT_ID, action: 'CLOCK_IN' } });
    const res = createMockRes();
    await handleShiftClocker(req, res, { db, authDeps });
    assert(res._status === 401, 'Unauthenticated clocker request rejected with 401');
  }

  // 2. Suspended Staff Request (403)
  {
    const req = createMockReq({
      method: 'POST',
      token: 'token_suspended',
      body: { tenantId: TENANT_ID, branchId: BRANCH_ID, action: 'CLOCK_IN' },
    });
    const res = createMockRes();
    await handleShiftClocker(req, res, { db, authDeps });
    assert(res._status === 403, 'Suspended staff clocker request rejected with 403');
  }

  // 3. Cross-Branch Request (403)
  {
    const req = createMockReq({
      method: 'POST',
      token: 'token_other_branch',
      body: { tenantId: TENANT_ID, branchId: BRANCH_ID, action: 'CLOCK_IN' },
    });
    const res = createMockRes();
    await handleShiftClocker(req, res, { db, authDeps });
    assert(res._status === 403, 'Cross-branch request rejected with 403');
  }

  // 4. CLOCK_IN by Alice (200 OK)
  let aliceShiftId = '';
  {
    const req = createMockReq({
      method: 'POST',
      token: 'token_w1',
      body: { tenantId: TENANT_ID, branchId: BRANCH_ID, action: 'CLOCK_IN' },
    });
    const res = createMockRes();
    await handleShiftClocker(req, res, { db, authDeps });
    assert(res._status === 200, 'Alice clocks in successfully with 200', `Got ${res._status}`);
    assert(res._json?.status === 'OPEN', 'Shift status is OPEN');
    aliceShiftId = res._json?.shiftId;
    assert(Boolean(aliceShiftId), 'Generated shiftId returned');
  }

  // 5. CLOCK_IN Replay when already open (returns existing open shift)
  {
    const req = createMockReq({
      method: 'POST',
      token: 'token_w1',
      body: { tenantId: TENANT_ID, branchId: BRANCH_ID, action: 'CLOCK_IN' },
    });
    const res = createMockRes();
    await handleShiftClocker(req, res, { db, authDeps });
    assert(res._status === 200, 'Subsequent clock-in returns existing shift with 200');
    assert(res._json?.alreadyClockedIn === true, 'Response indicates alreadyClockedIn');
    assert(res._json?.shiftId === aliceShiftId, 'Same shiftId retained');
  }

  // 6. START_BREAK by Alice (200 OK)
  {
    const req = createMockReq({
      method: 'POST',
      token: 'token_w1',
      body: { tenantId: TENANT_ID, branchId: BRANCH_ID, action: 'START_BREAK' },
    });
    const res = createMockRes();
    await handleShiftClocker(req, res, { db, authDeps });
    assert(res._status === 200, 'Alice starts break with 200', `Got ${res._status}`);
    assert(res._json?.status === 'ON_BREAK', 'Shift status transitioned to ON_BREAK');
  }

  // 7. Duplicate START_BREAK rejected (400)
  {
    const req = createMockReq({
      method: 'POST',
      token: 'token_w1',
      body: { tenantId: TENANT_ID, branchId: BRANCH_ID, action: 'START_BREAK' },
    });
    const res = createMockRes();
    await handleShiftClocker(req, res, { db, authDeps });
    assert(res._status === 400, 'Duplicate start break rejected with 400');
    assert(res._json?.code === 'ALREADY_ON_BREAK', 'Error code is ALREADY_ON_BREAK');
  }

  // 8. END_BREAK by Alice (200 OK)
  {
    const req = createMockReq({
      method: 'POST',
      token: 'token_w1',
      body: { tenantId: TENANT_ID, branchId: BRANCH_ID, action: 'END_BREAK' },
    });
    const res = createMockRes();
    await handleShiftClocker(req, res, { db, authDeps });
    assert(res._status === 200, 'Alice ends break with 200', `Got ${res._status}`);
    assert(res._json?.status === 'OPEN', 'Shift status returned to OPEN');
  }

  // 9. Handover Request: Alice requests handover to Bob (w2)
  let handoverId = '';
  {
    const req = createMockReq({
      method: 'POST',
      token: 'token_w1',
      body: {
        tenantId: TENANT_ID,
        branchId: BRANCH_ID,
        action: 'REQUEST_HANDOVER',
        targetStaffId: 'uid_w2',
        targetStaffName: 'Bob Server',
        notes: 'Taking evening break, please take tables 10 and 11',
      },
    });
    const res = createMockRes();
    await handleShiftHandover(req, res, { db, authDeps });
    assert(res._status === 200, 'Alice initiates table handover to Bob', `Got ${res._status}`);
    assert(res._json?.status === 'Pending', 'Handover status is Pending');
    assert(res._json?.tablesCount === 2, '2 tables identified for handover');
    handoverId = res._json?.handoverId;
  }

  // 10. Self-handover attempt rejected (400)
  {
    const req = createMockReq({
      method: 'POST',
      token: 'token_w1',
      body: {
        tenantId: TENANT_ID,
        branchId: BRANCH_ID,
        action: 'REQUEST_HANDOVER',
        targetStaffId: 'uid_w1', // self
      },
    });
    const res = createMockRes();
    await handleShiftHandover(req, res, { db, authDeps });
    assert(res._status === 400, 'Self-handover attempt rejected with 400');
    assert(res._json?.code === 'SELF_HANDOVER_FORBIDDEN', 'Error code is SELF_HANDOVER_FORBIDDEN');
  }

  // 11. Unauthorized Handover Accept: Charlie (w3) attempts to accept Bob's handover (403)
  {
    const req = createMockReq({
      method: 'POST',
      token: 'token_w3',
      body: {
        tenantId: TENANT_ID,
        branchId: BRANCH_ID,
        action: 'ACCEPT_HANDOVER',
        handoverId,
      },
    });
    const res = createMockRes();
    await handleShiftHandover(req, res, { db, authDeps });
    assert(res._status === 403, 'Unauthorized staff accepting handover rejected with 403');
    assert(res._json?.code === 'UNAUTHORIZED_HANDOVER_RECIPIENT', 'Error code is UNAUTHORIZED_HANDOVER_RECIPIENT');
  }

  // 12. Valid Handover Accept: Bob (w2) accepts the handover (200 OK)
  {
    const req = createMockReq({
      method: 'POST',
      token: 'token_w2',
      body: {
        tenantId: TENANT_ID,
        branchId: BRANCH_ID,
        action: 'ACCEPT_HANDOVER',
        handoverId,
      },
    });
    const res = createMockRes();
    await handleShiftHandover(req, res, { db, authDeps });
    assert(res._status === 200, 'Bob successfully accepts handover with 200', `Got ${res._status}`);
    assert(res._json?.status === 'Accepted', 'Handover status is Accepted');
    assert(res._json?.reassignedTablesCount === 2, '2 tables reassigned');

    // Verify database table documents reflect Bob as assigned waiter
    const t10 = db.docs.get(`restaurants/${TENANT_ID}/tables/table_10`);
    const t11 = db.docs.get(`restaurants/${TENANT_ID}/tables/table_11`);
    assert(t10?.assignedWaiterId === 'uid_w2', 'Table 10 reassigned to Bob (uid_w2)');
    assert(t10?.assignedWaiterName === 'Bob Server', 'Table 10 assignedWaiterName updated to Bob');
    assert(t11?.assignedWaiterId === 'uid_w2', 'Table 11 reassigned to Bob (uid_w2)');
  }

  // 13. Shift Close Request by Alice (now has 0 open tables)
  let closeRequestId = '';
  {
    const req = createMockReq({
      method: 'POST',
      token: 'token_w1',
      body: {
        tenantId: TENANT_ID,
        branchId: BRANCH_ID,
        notes: 'Handover completed, signing off.',
      },
    });
    const res = createMockRes();
    await handleShiftCloseRequest(req, res, { db, authDeps });
    assert(res._status === 200, 'Alice submits shift closing request', `Got ${res._status}`);
    assert(res._json?.status === 'pending', 'Request status is pending');
    assert(res._json?.report?.tablesServed !== undefined, 'Report contains tablesServed');
    closeRequestId = res._json?.requestId;
  }

  // 14. Shift Close Request blocked for Bob who now has 2 open occupied tables (400)
  {
    const req = createMockReq({
      method: 'POST',
      token: 'token_w2',
      body: {
        tenantId: TENANT_ID,
        branchId: BRANCH_ID,
      },
    });
    const res = createMockRes();
    await handleShiftCloseRequest(req, res, { db, authDeps });
    assert(res._status === 400, 'Shift close blocked for Bob with active occupied tables', `Got ${res._status}`);
    assert(res._json?.code === 'OPEN_TABLES_REMAIN', 'Error code is OPEN_TABLES_REMAIN');
    assert(res._json?.openTablesCount === 2, 'Identified 2 open tables');
  }

  // 15. Shift Status Endpoint Query for Alice
  {
    const req = createMockReq({
      method: 'GET',
      token: 'token_w1',
      query: { tenantId: TENANT_ID, branchId: BRANCH_ID },
    });
    const res = createMockRes();
    await handleShiftStatus(req, res, { db, authDeps });
    assert(res._status === 200, 'Shift status query succeeds with 200');
    assert(res._json?.activeShift?.id === aliceShiftId, 'Returns Alice active shift');
    assert(res._json?.latestClosingRequest?.id === closeRequestId, 'Returns Alice pending closing request');
    assert(res._json?.assignedTablesCount === 0, 'Alice assignedTablesCount is 0');
    assert(Array.isArray(res._json?.availableColleagues), 'Returns availableColleagues directory');
  }

  // 16. CLOCK_OUT by Alice (200 OK)
  {
    const req = createMockReq({
      method: 'POST',
      token: 'token_w1',
      body: { tenantId: TENANT_ID, branchId: BRANCH_ID, action: 'CLOCK_OUT' },
    });
    const res = createMockRes();
    await handleShiftClocker(req, res, { db, authDeps });
    assert(res._status === 200, 'Alice clocks out successfully with 200', `Got ${res._status}`);
    assert(res._json?.status === 'CLOSED', 'Shift status transitioned to CLOSED');
    assert(Boolean(res._json?.endTime), 'End time recorded');
  }

  // 17. CLOCK_OUT blocked for Bob who still has open tables (400)
  {
    // Bob clocks in
    await handleShiftClocker(
      createMockReq({ method: 'POST', token: 'token_w2', body: { tenantId: TENANT_ID, branchId: BRANCH_ID, action: 'CLOCK_IN' } }),
      createMockRes(),
      { db, authDeps }
    );

    const req = createMockReq({
      method: 'POST',
      token: 'token_w2',
      body: { tenantId: TENANT_ID, branchId: BRANCH_ID, action: 'CLOCK_OUT' },
    });
    const res = createMockRes();
    await handleShiftClocker(req, res, { db, authDeps });
    assert(res._status === 400, 'Clock out blocked for Bob while open tables remain');
    assert(res._json?.code === 'OPEN_TABLES_REMAIN', 'Error code is OPEN_TABLES_REMAIN');
  }

  console.log(`\nShift Management & Handover Test Suite Completed: ${passed} passed, ${failed} failed.`);
  if (failed > 0) process.exit(1);
}

runShiftManagementTestSuite().catch((err) => {
  console.error('Fatal test error:', err);
  process.exit(1);
});
