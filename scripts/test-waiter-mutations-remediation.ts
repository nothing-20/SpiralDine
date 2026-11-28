/**
 * SPIRALDINE WAITER — PHASE 2.3.10 REMEDIATION REGRESSION TEST SUITE
 *
 * Verifies all 9 security findings and remediation requirements:
 * 1. Task 1: Manager Override Authorization (Waiter/Captain rejected 403, Manager/Owner/SuperAdmin permitted)
 * 2. Task 2: Idempotency Actor Validation (Same actor 200 replay, Different actor 403 IDEMPOTENCY_ACTOR_MISMATCH)
 * 3. Task 3: Idempotency Operation & Table Scoping (Cross-op 409, Cross-table 409)
 * 4. Task 4: Cross-Branch Staff Validation (Assign/Transfer cross-branch rejected 403)
 * 5. Task 6: Audit ID Collision-Resistance & Atomicity
 * 6. Task 7: Reservation Validation (Missing 404, Cancelled 400, Already Seated 409, Branch Mismatch 400, Valid Seated 200)
 * 7. Task 8: Idempotency Expiration (>24h rejected 410 IDEMPOTENCY_KEY_EXPIRED)
 * 8. Task 9: Table Version Validation (Missing/Invalid server version 409, Invalid expectedVersion 400)
 * 9. Task 10: Role Matrix Enforcement (Owner/SuperAdmin permitted, Cashier/Kitchen rejected 403)
 */

process.env.FIREBASE_AUTH_EMULATOR_HOST = '127.0.0.1:9099';
process.env.FIREBASE_PROJECT_ID = 'demo-spiral-waiter';
process.env.APP_ENV = 'development';
process.env.NODE_ENV = 'test';

import assert from 'node:assert/strict';
import type { VercelRequest, VercelResponse } from '@vercel/node';
import type { DecodedIdToken } from 'firebase-admin/auth';
import type { AuthDependencies } from '../api/_lib/authMiddleware.js';
import handleClaimTable from '../api/waiter/tables/claim.js';
import handleReleaseTable from '../api/waiter/tables/release.js';
import handleOccupyTable from '../api/waiter/tables/occupy.js';
import handleAssignWaiter from '../api/waiter/tables/assign-waiter.js';
import handleTransferTable from '../api/waiter/tables/transfer.js';
import { computePayloadHash, IDEMPOTENCY_TTL_MILLIS } from '../api/_lib/idempotencyService.js';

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
    setHeader(key: string, val: string) {
      this.headers[key.toLowerCase()] = val;
      return this;
    },
    end() {
      this._ended = true;
      return this;
    },
  };
  return res;
}

function createMockReq(options: {
  method?: string;
  headers?: Record<string, string>;
  query?: Record<string, string>;
  body?: Record<string, unknown>;
  bearerToken?: string;
}): VercelRequest {
  return {
    method: options.method || 'POST',
    headers: {
      authorization: options.bearerToken ? `Bearer ${options.bearerToken}` : 'Bearer mock-token-waiter',
      ...options.headers,
    },
    query: options.query || {},
    body: options.body || {},
  } as unknown as VercelRequest;
}

/**
 * In-memory Mock Firestore with support for tables, users, reservations, idempotency, and audit logs.
 */
function createMockDb(initialData: {
  tables: Record<string, Record<string, unknown>>;
  users: Record<string, Record<string, unknown>>;
  orders?: Record<string, Record<string, unknown>>;
  reservations?: Record<string, Record<string, unknown>>;
  idempotency?: Record<string, Record<string, unknown>>;
  auditLogs?: Record<string, Record<string, unknown>>;
}) {
  const tables = new Map<string, Record<string, unknown>>();
  for (const [k, v] of Object.entries(initialData.tables)) {
    tables.set(k, { ...v });
  }

  const users = new Map<string, Record<string, unknown>>();
  for (const [k, v] of Object.entries(initialData.users)) {
    users.set(k, { ...v });
  }

  const orders = new Map<string, Record<string, unknown>>();
  if (initialData.orders) {
    for (const [k, v] of Object.entries(initialData.orders)) {
      orders.set(k, { ...v });
    }
  }

  const reservations = new Map<string, Record<string, unknown>>();
  if (initialData.reservations) {
    for (const [k, v] of Object.entries(initialData.reservations)) {
      reservations.set(k, { ...v });
    }
  }

  const idempotency = new Map<string, Record<string, unknown>>();
  if (initialData.idempotency) {
    for (const [k, v] of Object.entries(initialData.idempotency)) {
      idempotency.set(k, { ...v });
    }
  }

  const auditLogs = new Map<string, Record<string, unknown>>();
  if (initialData.auditLogs) {
    for (const [k, v] of Object.entries(initialData.auditLogs)) {
      auditLogs.set(k, { ...v });
    }
  }

  const mockDb: any = {
    tables,
    users,
    orders,
    reservations,
    idempotency,
    auditLogs,
    collection(colName: string) {
      if (colName === 'users') {
        return {
          doc(docId: string) {
            return {
              id: docId,
              get: async () => ({
                exists: users.has(docId),
                id: docId,
                data: () => users.get(docId),
              }),
            };
          },
        };
      }
      if (colName === 'restaurants') {
        return {
          doc(tenantId: string) {
            return {
              id: tenantId,
              collection(subColName: string) {
                if (subColName === 'tables') {
                  return {
                    doc(tableId: string) {
                      return {
                        id: tableId,
                        get: async () => ({
                          exists: tables.has(tableId),
                          id: tableId,
                          data: () => tables.get(tableId),
                        }),
                        update: async (data: any) => {
                          const current = tables.get(tableId) || {};
                          tables.set(tableId, { ...current, ...data });
                        },
                      };
                    },
                  };
                }
                if (subColName === 'orders') {
                  return {
                    doc(orderId: string) {
                      return {
                        id: orderId,
                        get: async () => ({
                          exists: orders.has(orderId),
                          id: orderId,
                          data: () => orders.get(orderId),
                        }),
                      };
                    },
                  };
                }
                if (subColName === 'reservations') {
                  return {
                    doc(resId: string) {
                      return {
                        id: resId,
                        get: async () => ({
                          exists: reservations.has(resId),
                          id: resId,
                          data: () => reservations.get(resId),
                        }),
                        update: async (data: any) => {
                          const current = reservations.get(resId) || {};
                          reservations.set(resId, { ...current, ...data });
                        },
                      };
                    },
                  };
                }
                if (subColName === 'idempotency') {
                  return {
                    doc(idempKey: string) {
                      return {
                        id: idempKey,
                        get: async () => ({
                          exists: idempotency.has(idempKey),
                          id: idempKey,
                          data: () => idempotency.get(idempKey),
                        }),
                      };
                    },
                  };
                }
                if (subColName === 'auditLogs') {
                  return {
                    doc(auditId: string) {
                      return {
                        id: auditId,
                        set: async (data: any) => {
                          auditLogs.set(auditId, { ...data });
                        },
                      };
                    },
                  };
                }
                throw new Error(`Unsupported subcollection: ${subColName}`);
              },
            };
          },
        };
      }
      throw new Error(`Unsupported collection: ${colName}`);
    },
    runTransaction: async (updateFunction: (tx: any) => Promise<any>) => {
      const tx: any = {
        _firestore: mockDb,
        get: async (ref: any) => {
          return await ref.get();
        },
        create: (ref: any, data: any) => {
          if (ref.id.startsWith('AUDIT-')) {
            if (auditLogs.has(ref.id)) {
              throw new Error(`Document already exists: ${ref.id}`);
            }
            auditLogs.set(ref.id, { ...data });
          } else {
            idempotency.set(ref.id, { ...data });
          }
        },
        set: (ref: any, data: any) => {
          if (ref.id.startsWith('AUDIT-')) {
            auditLogs.set(ref.id, { ...data });
          } else {
            idempotency.set(ref.id, { ...data });
          }
        },
        update: (ref: any, data: any) => {
          if (tables.has(ref.id)) {
            const current = tables.get(ref.id) || {};
            tables.set(ref.id, { ...current, ...data });
          } else if (orders.has(ref.id)) {
            const current = orders.get(ref.id) || {};
            orders.set(ref.id, { ...current, ...data });
          } else if (reservations.has(ref.id)) {
            const current = reservations.get(ref.id) || {};
            reservations.set(ref.id, { ...current, ...data });
          }
        },
      };
      return await updateFunction(tx);
    },
  };

  return mockDb;
}

function createMockAuthDeps(userProfiles: Record<string, Record<string, unknown>>, defaultUid = 'usr_waiter_alice'): AuthDependencies {
  return {
    verifyIdToken: async (token: string) => {
      const profile = userProfiles[token] || userProfiles[defaultUid];
      if (!profile) {
        throw new Error('User not found for token');
      }
      return {
        uid: profile.uid,
        email: profile.email,
        name: profile.displayName || profile.name,
        tenantId: profile.tenantId,
      } as unknown as DecodedIdToken;
    },
    loadUserDoc: async (uid: string) => {
      return userProfiles[uid] || null;
    },
  };
}

async function runRemediationTestSuite() {
  console.log('=== SPIRALDINE WAITER — PHASE 2.3.10 REMEDIATION TEST SUITE ===\n');

  const defaultProfiles: Record<string, Record<string, unknown>> = {
    usr_waiter_alice: {
      uid: 'usr_waiter_alice',
      email: 'alice@spiraldine.com',
      displayName: 'Alice Waiter',
      role: 'waiter',
      tenantId: 'rest_001',
      branchId: 'branch_downtown',
      assignedBranchIds: ['branch_downtown'],
      status: 'active',
    },
    usr_captain_bob: {
      uid: 'usr_captain_bob',
      email: 'bob@spiraldine.com',
      displayName: 'Bob Captain',
      role: 'captain',
      tenantId: 'rest_001',
      branchId: 'branch_downtown',
      assignedBranchIds: ['branch_downtown'],
      status: 'active',
    },
    usr_manager_dan: {
      uid: 'usr_manager_dan',
      email: 'dan@spiraldine.com',
      displayName: 'Dan Manager',
      role: 'manager',
      tenantId: 'rest_001',
      branchId: 'branch_downtown',
      assignedBranchIds: ['branch_downtown'],
      status: 'active',
    },
    usr_owner_elena: {
      uid: 'usr_owner_elena',
      email: 'elena@spiraldine.com',
      displayName: 'Elena Owner',
      role: 'owner',
      tenantId: 'rest_001',
      branchId: 'branch_downtown',
      assignedBranchIds: ['*'],
      status: 'active',
    },
    usr_super_admin: {
      uid: 'usr_super_admin',
      email: 'super@spiraldine.com',
      displayName: 'Super Admin',
      role: 'super_admin',
      tenantId: 'rest_001',
      branchId: '*',
      assignedBranchIds: ['*'],
      status: 'active',
    },
    usr_cashier_fiona: {
      uid: 'usr_cashier_fiona',
      email: 'fiona@spiraldine.com',
      displayName: 'Fiona Cashier',
      role: 'cashier',
      tenantId: 'rest_001',
      branchId: 'branch_downtown',
      assignedBranchIds: ['branch_downtown'],
      status: 'active',
    },
    usr_kitchen_greg: {
      uid: 'usr_kitchen_greg',
      email: 'greg@spiraldine.com',
      displayName: 'Greg Kitchen',
      role: 'kitchen_staff',
      tenantId: 'rest_001',
      branchId: 'branch_downtown',
      assignedBranchIds: ['branch_downtown'],
      status: 'active',
    },
    usr_waiter_uptown_henry: {
      uid: 'usr_waiter_uptown_henry',
      email: 'henry@spiraldine.com',
      displayName: 'Henry Uptown',
      role: 'waiter',
      tenantId: 'rest_001',
      branchId: 'branch_uptown',
      assignedBranchIds: ['branch_uptown'],
      status: 'active',
    },
  };

  // --- TASK 1: MANAGER OVERRIDE AUTHORIZATION ---
  {
    // Test 1: Waiter attempting managerOverride: true is rejected with 403
    const mockDb = createMockDb({
      tables: {
        'TBL-01': {
          id: 'TBL-01',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          status: 'Available',
          seatingCapacity: 4,
          version: 1,
        },
      },
      users: defaultProfiles,
    });

    const req = createMockReq({
      bearerToken: 'usr_waiter_alice',
      body: { tableId: 'TBL-01', guestsCount: 8, managerOverride: true, expectedVersion: 1 },
    });
    const res = createMockRes();

    await handleOccupyTable(req, res, {
      authDeps: createMockAuthDeps(defaultProfiles, 'usr_waiter_alice'),
      db: mockDb,
    });

    assert.equal(res.statusCode, 403);
    assert.equal(res._jsonData.code, 'INSUFFICIENT_ROLE_FOR_OVERRIDE');
    console.log('[PASS] 1. Waiter attempting managerOverride is rejected with 403 INSUFFICIENT_ROLE_FOR_OVERRIDE');
  }

  {
    // Test 2: Captain attempting managerOverride: true is rejected with 403
    const mockDb = createMockDb({
      tables: {
        'TBL-01': {
          id: 'TBL-01',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          status: 'Available',
          seatingCapacity: 4,
          version: 1,
        },
      },
      users: defaultProfiles,
    });

    const req = createMockReq({
      bearerToken: 'usr_captain_bob',
      body: { tableId: 'TBL-01', guestsCount: 8, managerOverride: true, expectedVersion: 1 },
    });
    const res = createMockRes();

    await handleOccupyTable(req, res, {
      authDeps: createMockAuthDeps(defaultProfiles, 'usr_captain_bob'),
      db: mockDb,
    });

    assert.equal(res.statusCode, 403);
    assert.equal(res._jsonData.code, 'INSUFFICIENT_ROLE_FOR_OVERRIDE');
    console.log('[PASS] 2. Captain attempting managerOverride is rejected with 403 INSUFFICIENT_ROLE_FOR_OVERRIDE');
  }

  {
    // Test 3: Manager attempting managerOverride: true succeeds (200) and writes audit log
    const mockDb = createMockDb({
      tables: {
        'TBL-01': {
          id: 'TBL-01',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          status: 'Available',
          seatingCapacity: 4,
          version: 1,
        },
      },
      users: defaultProfiles,
    });

    const req = createMockReq({
      bearerToken: 'usr_manager_dan',
      body: { tableId: 'TBL-01', guestsCount: 8, managerOverride: true, expectedVersion: 1, overrideReason: 'VIP party requested extra chairs' },
    });
    const res = createMockRes();

    await handleOccupyTable(req, res, {
      authDeps: createMockAuthDeps(defaultProfiles, 'usr_manager_dan'),
      db: mockDb,
    });

    assert.equal(res.statusCode, 200);
    assert.equal(res._jsonData.status, 'Occupied');
    assert.equal(res._jsonData.guestsCount, 8);
    // Verify audit log has manager override metadata
    const auditEntries = Array.from((mockDb as any).auditLogs.values());
    const seatAudit = auditEntries.find((a: any) => a.action === 'SEAT_TABLE') as any;
    assert.ok(seatAudit);
    assert.equal(seatAudit.metadata.managerOverride, true);
    assert.equal(seatAudit.metadata.managerOverrideRole, 'manager');
    console.log('[PASS] 3. Manager successfully overrides seating capacity with 200 and audit metadata');
  }

  {
    // Test 4: Owner attempting managerOverride: true succeeds (200)
    const mockDb = createMockDb({
      tables: {
        'TBL-01': {
          id: 'TBL-01',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          status: 'Available',
          seatingCapacity: 4,
          version: 1,
        },
      },
      users: defaultProfiles,
    });

    const req = createMockReq({
      bearerToken: 'usr_owner_elena',
      body: { tableId: 'TBL-01', guestsCount: 7, managerOverride: true, expectedVersion: 1 },
    });
    const res = createMockRes();

    await handleOccupyTable(req, res, {
      authDeps: createMockAuthDeps(defaultProfiles, 'usr_owner_elena'),
      db: mockDb,
    });

    assert.equal(res.statusCode, 200);
    assert.equal(res._jsonData.status, 'Occupied');
    console.log('[PASS] 4. Owner successfully overrides seating capacity with 200');
  }

  {
    // Test 5: Super Admin attempting managerOverride: true succeeds (200)
    const mockDb = createMockDb({
      tables: {
        'TBL-01': {
          id: 'TBL-01',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          status: 'Available',
          seatingCapacity: 4,
          version: 1,
        },
      },
      users: defaultProfiles,
    });

    const req = createMockReq({
      bearerToken: 'usr_super_admin',
      body: { tableId: 'TBL-01', guestsCount: 10, managerOverride: true, expectedVersion: 1 },
    });
    const res = createMockRes();

    await handleOccupyTable(req, res, {
      authDeps: createMockAuthDeps(defaultProfiles, 'usr_super_admin'),
      db: mockDb,
    });

    assert.equal(res.statusCode, 200);
    assert.equal(res._jsonData.status, 'Occupied');
    console.log('[PASS] 5. Super Admin successfully overrides seating capacity with 200');
  }

  // --- TASK 2: IDEMPOTENCY ACTOR VALIDATION ---
  {
    // Test 6: Same actor replaying key receives identical cached 200 response
    const mockDb = createMockDb({
      tables: {
        'TBL-02': {
          id: 'TBL-02',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          status: 'Available',
          version: 1,
        },
      },
      users: defaultProfiles,
    });

    const key = 'idemp_key_claim_01';
    const req1 = createMockReq({
      bearerToken: 'usr_waiter_alice',
      body: { tableId: 'TBL-02', expectedVersion: 1, idempotencyKey: key },
    });
    const res1 = createMockRes();

    await handleClaimTable(req1, res1, {
      authDeps: createMockAuthDeps(defaultProfiles, 'usr_waiter_alice'),
      db: mockDb,
    });
    assert.equal(res1.statusCode, 200);
    assert.equal(res1._jsonData.version, 2);

    // Replay by SAME actor (Alice)
    const req2 = createMockReq({
      bearerToken: 'usr_waiter_alice',
      body: { tableId: 'TBL-02', expectedVersion: 1, idempotencyKey: key },
    });
    const res2 = createMockRes();

    await handleClaimTable(req2, res2, {
      authDeps: createMockAuthDeps(defaultProfiles, 'usr_waiter_alice'),
      db: mockDb,
    });
    assert.equal(res2.statusCode, 200);
    assert.equal(res2._jsonData.version, 2);
    console.log('[PASS] 6. Same-actor idempotency replay returns cached 200 response without side effects');

    // Test 7: Different actor (Bob) attempting to replay Alice's key is rejected with 403 IDEMPOTENCY_ACTOR_MISMATCH
    const req3 = createMockReq({
      bearerToken: 'usr_captain_bob',
      body: { tableId: 'TBL-02', expectedVersion: 1, idempotencyKey: key },
    });
    const res3 = createMockRes();

    await handleClaimTable(req3, res3, {
      authDeps: createMockAuthDeps(defaultProfiles, 'usr_captain_bob'),
      db: mockDb,
    });
    assert.equal(res3.statusCode, 403);
    assert.equal(res3._jsonData.code, 'IDEMPOTENCY_ACTOR_MISMATCH');
    console.log('[PASS] 7. Different-actor idempotency replay is rejected with 403 IDEMPOTENCY_ACTOR_MISMATCH');
  }

  // --- TASK 3: IDEMPOTENCY OPERATION & TABLE SCOPING ---
  {
    // Test 8: Same key reused for a different operation is rejected with 409 IDEMPOTENCY_OPERATION_MISMATCH
    const mockDb = createMockDb({
      tables: {
        'TBL-03': {
          id: 'TBL-03',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          status: 'Available',
          version: 1,
        },
      },
      users: defaultProfiles,
    });

    const key = 'idemp_key_op_test';
    // First operation: CLAIM_TABLE
    const req1 = createMockReq({
      bearerToken: 'usr_waiter_alice',
      body: { tableId: 'TBL-03', expectedVersion: 1, idempotencyKey: key },
    });
    const res1 = createMockRes();
    await handleClaimTable(req1, res1, {
      authDeps: createMockAuthDeps(defaultProfiles, 'usr_waiter_alice'),
      db: mockDb,
    });
    assert.equal(res1.statusCode, 200);

    // Second operation using SAME key: OCCUPY_TABLE
    const req2 = createMockReq({
      bearerToken: 'usr_waiter_alice',
      body: { tableId: 'TBL-03', guestsCount: 2, expectedVersion: 2, idempotencyKey: key },
    });
    const res2 = createMockRes();
    await handleOccupyTable(req2, res2, {
      authDeps: createMockAuthDeps(defaultProfiles, 'usr_waiter_alice'),
      db: mockDb,
    });
    assert.equal(res2.statusCode, 409);
    assert.equal(res2._jsonData.code, 'IDEMPOTENCY_OPERATION_MISMATCH');
    console.log('[PASS] 8. Reusing idempotency key across different operations is rejected with 409 IDEMPOTENCY_OPERATION_MISMATCH');
  }

  {
    // Test 9: Same key reused for a different table is rejected with 409 IDEMPOTENCY_RESOURCE_MISMATCH
    const mockDb = createMockDb({
      tables: {
        'TBL-04': {
          id: 'TBL-04',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          status: 'Available',
          version: 1,
        },
        'TBL-05': {
          id: 'TBL-05',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          status: 'Available',
          version: 1,
        },
      },
      users: defaultProfiles,
    });

    const key = 'idemp_key_res_test';
    const req1 = createMockReq({
      bearerToken: 'usr_waiter_alice',
      body: { tableId: 'TBL-04', expectedVersion: 1, idempotencyKey: key },
    });
    const res1 = createMockRes();
    await handleClaimTable(req1, res1, {
      authDeps: createMockAuthDeps(defaultProfiles, 'usr_waiter_alice'),
      db: mockDb,
    });
    assert.equal(res1.statusCode, 200);

    // Reuse key on table TBL-05
    const req2 = createMockReq({
      bearerToken: 'usr_waiter_alice',
      body: { tableId: 'TBL-05', expectedVersion: 1, idempotencyKey: key },
    });
    const res2 = createMockRes();
    await handleClaimTable(req2, res2, {
      authDeps: createMockAuthDeps(defaultProfiles, 'usr_waiter_alice'),
      db: mockDb,
    });
    assert.equal(res2.statusCode, 409);
    assert.equal(res2._jsonData.code, 'IDEMPOTENCY_RESOURCE_MISMATCH');
    console.log('[PASS] 9. Reusing idempotency key across different tables is rejected with 409 IDEMPOTENCY_RESOURCE_MISMATCH');
  }

  // --- TASK 4: CROSS-BRANCH STAFF VALIDATION ---
  {
    // Test 10: assign-waiter rejects target staff member from another branch with 403 CROSS_BRANCH_ASSIGNMENT
    const mockDb = createMockDb({
      tables: {
        'TBL-06': {
          id: 'TBL-06',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          status: 'Available',
          version: 1,
        },
      },
      users: defaultProfiles,
    });

    const req = createMockReq({
      bearerToken: 'usr_manager_dan',
      body: { tableId: 'TBL-06', targetWaiterId: 'usr_waiter_uptown_henry', expectedVersion: 1 },
    });
    const res = createMockRes();

    await handleAssignWaiter(req, res, {
      authDeps: createMockAuthDeps(defaultProfiles, 'usr_manager_dan'),
      db: mockDb,
    });

    assert.equal(res.statusCode, 403);
    assert.equal(res._jsonData.code, 'CROSS_BRANCH_ASSIGNMENT');
    console.log('[PASS] 10. assign-waiter rejects cross-branch staff assignment with 403 CROSS_BRANCH_ASSIGNMENT');
  }

  {
    // Test 11: transfer rejects destination staff member from another branch with 403 CROSS_BRANCH_TRANSFER
    const mockDb = createMockDb({
      tables: {
        'TBL-07': {
          id: 'TBL-07',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          status: 'Occupied',
          assignedWaiterId: 'usr_waiter_alice',
          version: 2,
        },
      },
      users: defaultProfiles,
    });

    const req = createMockReq({
      bearerToken: 'usr_waiter_alice',
      body: { tableId: 'TBL-07', destinationWaiterId: 'usr_waiter_uptown_henry', expectedVersion: 2 },
    });
    const res = createMockRes();

    await handleTransferTable(req, res, {
      authDeps: createMockAuthDeps(defaultProfiles, 'usr_waiter_alice'),
      db: mockDb,
    });

    assert.equal(res.statusCode, 403);
    assert.equal(res._jsonData.code, 'CROSS_BRANCH_TRANSFER');
    console.log('[PASS] 11. transfer rejects cross-branch staff transfer with 403 CROSS_BRANCH_TRANSFER');
  }

  // --- TASK 6: AUDIT ID COLLISION-RESISTANCE & ATOMICITY ---
  {
    // Test 12: Successive mutations generate unique collision-resistant audit logs
    const mockDb = createMockDb({
      tables: {
        'TBL-08': {
          id: 'TBL-08',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          status: 'Available',
          version: 1,
        },
      },
      users: defaultProfiles,
    });

    const req1 = createMockReq({
      bearerToken: 'usr_waiter_alice',
      body: { tableId: 'TBL-08', expectedVersion: 1 },
    });
    const res1 = createMockRes();
    await handleClaimTable(req1, res1, {
      authDeps: createMockAuthDeps(defaultProfiles, 'usr_waiter_alice'),
      db: mockDb,
    });
    assert.equal(res1.statusCode, 200);

    const req2 = createMockReq({
      bearerToken: 'usr_waiter_alice',
      body: { tableId: 'TBL-08', expectedVersion: 2, reason: 'Test release' },
    });
    const res2 = createMockRes();
    await handleReleaseTable(req2, res2, {
      authDeps: createMockAuthDeps(defaultProfiles, 'usr_waiter_alice'),
      db: mockDb,
    });
    assert.equal(res2.statusCode, 200);

    const auditKeys = Array.from((mockDb as any).auditLogs.keys());
    assert.equal(auditKeys.length, 2);
    assert.notEqual(auditKeys[0], auditKeys[1]);
    console.log('[PASS] 12. Successive mutations generate distinct, collision-resistant audit logs');
  }

  // --- TASK 7: RESERVATION VALIDATION ---
  {
    // Test 13: occupy with missing reservation ID returns 404
    const mockDb = createMockDb({
      tables: {
        'TBL-09': {
          id: 'TBL-09',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          status: 'Available',
          version: 1,
        },
      },
      users: defaultProfiles,
      reservations: {},
    });

    const req = createMockReq({
      bearerToken: 'usr_waiter_alice',
      body: { tableId: 'TBL-09', guestsCount: 2, reservationId: 'RES-NONEXISTENT', expectedVersion: 1 },
    });
    const res = createMockRes();

    await handleOccupyTable(req, res, {
      authDeps: createMockAuthDeps(defaultProfiles, 'usr_waiter_alice'),
      db: mockDb,
    });

    assert.equal(res.statusCode, 404);
    assert.equal(res._jsonData.code, 'RESERVATION_NOT_FOUND');
    console.log('[PASS] 13. occupy with missing reservation ID is rejected with 404 RESERVATION_NOT_FOUND');
  }

  {
    // Test 14: occupy with cancelled reservation is rejected with 400
    const mockDb = createMockDb({
      tables: {
        'TBL-09': {
          id: 'TBL-09',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          status: 'Available',
          version: 1,
        },
      },
      users: defaultProfiles,
      reservations: {
        'RES-CANCELLED': {
          id: 'RES-CANCELLED',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          status: 'Cancelled',
        },
      },
    });

    const req = createMockReq({
      bearerToken: 'usr_waiter_alice',
      body: { tableId: 'TBL-09', guestsCount: 2, reservationId: 'RES-CANCELLED', expectedVersion: 1 },
    });
    const res = createMockRes();

    await handleOccupyTable(req, res, {
      authDeps: createMockAuthDeps(defaultProfiles, 'usr_waiter_alice'),
      db: mockDb,
    });

    assert.equal(res.statusCode, 400);
    assert.equal(res._jsonData.code, 'RESERVATION_CANCELLED');
    console.log('[PASS] 14. occupy with cancelled reservation is rejected with 400 RESERVATION_CANCELLED');
  }

  {
    // Test 15: occupy with already seated reservation is rejected with 409
    const mockDb = createMockDb({
      tables: {
        'TBL-09': {
          id: 'TBL-09',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          status: 'Available',
          version: 1,
        },
      },
      users: defaultProfiles,
      reservations: {
        'RES-SEATED': {
          id: 'RES-SEATED',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          status: 'Seated',
        },
      },
    });

    const req = createMockReq({
      bearerToken: 'usr_waiter_alice',
      body: { tableId: 'TBL-09', guestsCount: 2, reservationId: 'RES-SEATED', expectedVersion: 1 },
    });
    const res = createMockRes();

    await handleOccupyTable(req, res, {
      authDeps: createMockAuthDeps(defaultProfiles, 'usr_waiter_alice'),
      db: mockDb,
    });

    assert.equal(res.statusCode, 409);
    assert.equal(res._jsonData.code, 'RESERVATION_ALREADY_SEATED');
    console.log('[PASS] 15. occupy with already seated reservation is rejected with 409 RESERVATION_ALREADY_SEATED');
  }

  {
    // Test 16: occupy with reservation for different branch is rejected with 400
    const mockDb = createMockDb({
      tables: {
        'TBL-09': {
          id: 'TBL-09',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          status: 'Available',
          version: 1,
        },
      },
      users: defaultProfiles,
      reservations: {
        'RES-UPTOWN': {
          id: 'RES-UPTOWN',
          tenantId: 'rest_001',
          branchId: 'branch_uptown',
          status: 'Confirmed',
        },
      },
    });

    const req = createMockReq({
      bearerToken: 'usr_waiter_alice',
      body: { tableId: 'TBL-09', guestsCount: 2, reservationId: 'RES-UPTOWN', expectedVersion: 1 },
    });
    const res = createMockRes();

    await handleOccupyTable(req, res, {
      authDeps: createMockAuthDeps(defaultProfiles, 'usr_waiter_alice'),
      db: mockDb,
    });

    assert.equal(res.statusCode, 400);
    assert.equal(res._jsonData.code, 'RESERVATION_BRANCH_MISMATCH');
    console.log('[PASS] 16. occupy with reservation for different branch is rejected with 400 RESERVATION_BRANCH_MISMATCH');
  }

  {
    // Test 17: occupy with valid confirmed reservation seats diners and updates reservation to Seated
    const mockDb = createMockDb({
      tables: {
        'TBL-09': {
          id: 'TBL-09',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          status: 'Available',
          version: 1,
        },
      },
      users: defaultProfiles,
      reservations: {
        'RES-VALID': {
          id: 'RES-VALID',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          status: 'Confirmed',
        },
      },
    });

    const req = createMockReq({
      bearerToken: 'usr_waiter_alice',
      body: { tableId: 'TBL-09', guestsCount: 2, reservationId: 'RES-VALID', expectedVersion: 1 },
    });
    const res = createMockRes();

    await handleOccupyTable(req, res, {
      authDeps: createMockAuthDeps(defaultProfiles, 'usr_waiter_alice'),
      db: mockDb,
    });

    assert.equal(res.statusCode, 200);
    assert.equal(res._jsonData.status, 'Occupied');
    const updatedRes = (mockDb as any).reservations.get('RES-VALID');
    assert.equal(updatedRes.status, 'Seated');
    assert.equal(updatedRes.assignedTableId, 'TBL-09');
    console.log('[PASS] 17. occupy with confirmed reservation atomically updates table and reservation to Seated');
  }

  // --- TASK 8: IDEMPOTENCY EXPIRATION ---
  {
    // Test 18: Replay of an expired key (>24 hours) is rejected with 410 IDEMPOTENCY_KEY_EXPIRED
    const expiredTime = Date.now() - 10000;
    const mockDb = createMockDb({
      tables: {
        'TBL-10': {
          id: 'TBL-10',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          status: 'Available',
          version: 1,
        },
      },
      users: defaultProfiles,
      idempotency: {
        'idemp_expired_key': {
          idempotencyKey: 'idemp_expired_key',
          actorUid: 'usr_waiter_alice',
          actorRole: 'waiter',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          operation: 'CLAIM_TABLE',
          targetTableId: 'TBL-10',
          payloadHash: computePayloadHash({
            operation: 'CLAIM_TABLE',
            targetTableId: 'TBL-10',
            payload: { tableId: 'TBL-10', expectedVersion: 1, idempotencyKey: 'idemp_expired_key' },
          }),
          statusCode: 200,
          responseBody: { success: true },
          createdAt: new Date(expiredTime - IDEMPOTENCY_TTL_MILLIS).toISOString(),
          expiresAt: new Date(expiredTime).toISOString(),
          expiresAtMillis: expiredTime,
        },
      },
    });

    const req = createMockReq({
      bearerToken: 'usr_waiter_alice',
      body: { tableId: 'TBL-10', expectedVersion: 1, idempotencyKey: 'idemp_expired_key' },
    });
    const res = createMockRes();

    await handleClaimTable(req, res, {
      authDeps: createMockAuthDeps(defaultProfiles, 'usr_waiter_alice'),
      db: mockDb,
    });

    assert.equal(res.statusCode, 410);
    assert.equal(res._jsonData.code, 'IDEMPOTENCY_KEY_EXPIRED');
    console.log('[PASS] 18. Replay of expired key (>24h) is rejected with 410 IDEMPOTENCY_KEY_EXPIRED');
  }

  // --- TASK 9: TABLE VERSION VALIDATION ---
  {
    // Test 19: Server table with missing version is rejected with 409 INVALID_TABLE_VERSION
    const mockDb = createMockDb({
      tables: {
        'TBL-UNVERSIONED': {
          id: 'TBL-UNVERSIONED',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          status: 'Available',
          // version omitted
        },
      },
      users: defaultProfiles,
    });

    const req = createMockReq({
      bearerToken: 'usr_waiter_alice',
      body: { tableId: 'TBL-UNVERSIONED', expectedVersion: 1 },
    });
    const res = createMockRes();

    await handleClaimTable(req, res, {
      authDeps: createMockAuthDeps(defaultProfiles, 'usr_waiter_alice'),
      db: mockDb,
    });

    assert.equal(res.statusCode, 409);
    assert.equal(res._jsonData.code, 'INVALID_TABLE_VERSION');
    console.log('[PASS] 19. Mutation on table with missing version is rejected with 409 INVALID_TABLE_VERSION');
  }

  {
    // Test 20: Server table with invalid (0 or negative) version is rejected with 409 INVALID_TABLE_VERSION
    const mockDb = createMockDb({
      tables: {
        'TBL-BAD-VER': {
          id: 'TBL-BAD-VER',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          status: 'Available',
          version: -1,
        },
      },
      users: defaultProfiles,
    });

    const req = createMockReq({
      bearerToken: 'usr_waiter_alice',
      body: { tableId: 'TBL-BAD-VER', expectedVersion: 1 },
    });
    const res = createMockRes();

    await handleClaimTable(req, res, {
      authDeps: createMockAuthDeps(defaultProfiles, 'usr_waiter_alice'),
      db: mockDb,
    });

    assert.equal(res.statusCode, 409);
    assert.equal(res._jsonData.code, 'INVALID_TABLE_VERSION');
    console.log('[PASS] 20. Mutation on table with negative version is rejected with 409 INVALID_TABLE_VERSION');
  }

  {
    // Test 21: Client mutation with invalid expectedVersion (e.g. non-positive) is rejected with 400 INVALID_EXPECTED_VERSION
    const mockDb = createMockDb({
      tables: {
        'TBL-11': {
          id: 'TBL-11',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          status: 'Available',
          version: 1,
        },
      },
      users: defaultProfiles,
    });

    const req = createMockReq({
      bearerToken: 'usr_waiter_alice',
      body: { tableId: 'TBL-11', expectedVersion: -1 },
    });
    const res = createMockRes();

    await handleClaimTable(req, res, {
      authDeps: createMockAuthDeps(defaultProfiles, 'usr_waiter_alice'),
      db: mockDb,
    });

    assert.equal(res.statusCode, 400);
    assert.equal(res._jsonData.code, 'INVALID_EXPECTED_VERSION');
    console.log('[PASS] 21. Mutation with non-positive expectedVersion is rejected with 400 INVALID_EXPECTED_VERSION');
  }

  // --- TASK 10: ROLE MATRIX ENFORCEMENT ---
  {
    // Test 22: Owner and Super Admin can execute claim and release operations directly
    const mockDb = createMockDb({
      tables: {
        'TBL-12': {
          id: 'TBL-12',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          status: 'Available',
          version: 1,
        },
      },
      users: defaultProfiles,
    });

    // Owner claims
    const req1 = createMockReq({
      bearerToken: 'usr_owner_elena',
      body: { tableId: 'TBL-12', expectedVersion: 1 },
    });
    const res1 = createMockRes();
    await handleClaimTable(req1, res1, {
      authDeps: createMockAuthDeps(defaultProfiles, 'usr_owner_elena'),
      db: mockDb,
    });
    assert.equal(res1.statusCode, 200);
    assert.equal(res1._jsonData.assignedWaiterId, 'usr_owner_elena');

    // Super Admin releases
    const req2 = createMockReq({
      bearerToken: 'usr_super_admin',
      body: { tableId: 'TBL-12', expectedVersion: 2 },
    });
    const res2 = createMockRes();
    await handleReleaseTable(req2, res2, {
      authDeps: createMockAuthDeps(defaultProfiles, 'usr_super_admin'),
      db: mockDb,
    });
    assert.equal(res2.statusCode, 200);
    assert.equal(res2._jsonData.status, 'Available');
    console.log('[PASS] 22. Owner and Super Admin successfully execute claim and release operations');
  }

  {
    // Test 23: Cashier role is rejected from table mutations with 403 INSUFFICIENT_ROLE
    const mockDb = createMockDb({
      tables: {
        'TBL-13': {
          id: 'TBL-13',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          status: 'Available',
          version: 1,
        },
      },
      users: defaultProfiles,
    });

    const req = createMockReq({
      bearerToken: 'usr_cashier_fiona',
      body: { tableId: 'TBL-13', expectedVersion: 1 },
    });
    const res = createMockRes();

    await handleClaimTable(req, res, {
      authDeps: createMockAuthDeps(defaultProfiles, 'usr_cashier_fiona'),
      db: mockDb,
    });

    assert.equal(res.statusCode, 403);
    assert.equal(res._jsonData.code, 'INSUFFICIENT_ROLE');
    console.log('[PASS] 23. Cashier role is rejected from table mutations with 403 INSUFFICIENT_ROLE');
  }

  {
    // Test 24: Kitchen staff role is rejected from table mutations with 403 INSUFFICIENT_ROLE
    const mockDb = createMockDb({
      tables: {
        'TBL-14': {
          id: 'TBL-14',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          status: 'Available',
          version: 1,
        },
      },
      users: defaultProfiles,
    });

    const req = createMockReq({
      bearerToken: 'usr_kitchen_greg',
      body: { tableId: 'TBL-14', expectedVersion: 1 },
    });
    const res = createMockRes();

    await handleClaimTable(req, res, {
      authDeps: createMockAuthDeps(defaultProfiles, 'usr_kitchen_greg'),
      db: mockDb,
    });

    assert.equal(res.statusCode, 403);
    assert.equal(res._jsonData.code, 'INSUFFICIENT_ROLE');
    console.log('[PASS] 24. Kitchen staff role is rejected from table mutations with 403 INSUFFICIENT_ROLE');
  }

  console.log('\n======================================================');
  console.log('RESULT: All 24 Remediation Regression Tests PASSED.');
  console.log('======================================================\n');
}

runRemediationTestSuite().catch((err) => {
  console.error('\n[FAIL] Test suite encountered an unhandled error:', err);
  process.exit(1);
});
