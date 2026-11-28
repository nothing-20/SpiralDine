/**
 * SPIRALDINE WAITER — PHASE 2.3 AUTOMATED TABLE MUTATION & CONCURRENCY TEST SUITE
 *
 * Verifies all 8 table mutation endpoints, OCC version conflict handling,
 * persistent idempotency replay and conflict detection, and role access controls:
 * 1. POST /api/waiter/tables/claim - Successful claim & version increment
 * 2. POST /api/waiter/tables/claim - Version conflict (OCC expectedVersion mismatch -> 409)
 * 3. POST /api/waiter/tables/claim - Already claimed conflict rejection
 * 4. POST /api/waiter/tables/occupy - Seating walk-in diners & session ID generation
 * 5. POST /api/waiter/tables/occupy - Capacity limit enforcement without manager override
 * 6. POST /api/waiter/tables/release - Releasing table without active orders
 * 7. POST /api/waiter/tables/release - Rejecting release when active orders exist
 * 8. POST /api/waiter/tables/assign-waiter - Captain/Manager assigning staff to table
 * 9. POST /api/waiter/tables/assign-waiter - Non-management waiter rejected (403)
 * 10. POST /api/waiter/tables/transfer - Transferring table & updating active order waiter
 * 11. POST /api/waiter/tables/start-cleaning - Starting sanitization after bill settlement
 * 12. POST /api/waiter/tables/start-cleaning - Rejecting cleaning when unpaid order exists
 * 13. POST /api/waiter/tables/mark-available - Concluding cleaning & restoring Available state
 * 14. Idempotency: Replaying exact same request returns identical cached result
 * 15. Idempotency: Reusing idempotency key with different payload returns 409 Conflict
 * 16. Cross-branch isolation: Waiter mutating table in another branch is rejected (403)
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
import handleStartCleaning from '../api/waiter/tables/start-cleaning.js';
import handleMarkAvailable from '../api/waiter/tables/mark-available.js';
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
}): VercelRequest {
  return {
    method: options.method || 'POST',
    headers: {
      authorization: 'Bearer mock-token-waiter',
      ...options.headers,
    },
    query: options.query || {},
    body: options.body || {},
  } as unknown as VercelRequest;
}

/**
 * In-memory Mock Firestore for unit testing transactions, OCC, and idempotency
 */
function createMockDb(initialData: {
  tables: Record<string, Record<string, unknown>>;
  users: Record<string, Record<string, unknown>>;
  orders?: Record<string, Record<string, unknown>>;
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
                        set: async (data: any) => {
                          tables.set(tableId, { ...data });
                        },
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
          }
        },
      };
      return await updateFunction(tx);
    },
  };

  return mockDb;
}

function createMockAuthDeps(userProfiles: Record<string, Record<string, unknown>>): AuthDependencies {
  return {
    verifyIdToken: async (token: string) => {
      return {
        uid: 'usr_waiter_alice',
        email: 'alice@spiraldine.com',
        name: 'Alice Waiter',
        tenantId: 'rest_001',
      } as unknown as DecodedIdToken;
    },
    loadUserDoc: async (uid: string) => {
      return userProfiles[uid] || null;
    },
  };
}

async function runTestSuite() {
  console.log('=== SPIRALDINE WAITER — PHASE 2.3 TABLE MUTATIONS TEST SUITE ===\n');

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
    usr_waiter_charlie: {
      uid: 'usr_waiter_charlie',
      email: 'charlie@spiraldine.com',
      displayName: 'Charlie Waiter',
      role: 'waiter',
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
      assignedBranchIds: ['*'],
      status: 'active',
    },
  };

  // 1. Claim Table: Success
  {
    const mockDb = createMockDb({
      tables: {
        'TBL-01': {
          id: 'TBL-01',
          tableNumber: '1',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          status: 'Available',
          version: 1,
          assignedWaiterId: null,
          assignedWaiterName: null,
        },
      },
      users: defaultProfiles,
    });

    const req = createMockReq({
      body: { tableId: 'TBL-01', expectedVersion: 1 },
    });
    const res = createMockRes();

    await handleClaimTable(req, res, {
      authDeps: createMockAuthDeps(defaultProfiles),
      db: mockDb,
    });

    assert.equal(res.statusCode, 200);
    assert.equal(res._jsonData.success, true);
    assert.equal(res._jsonData.version, 2);
    assert.equal(res._jsonData.assignedWaiterId, 'usr_waiter_alice');

    const updated = mockDb.tables.get('TBL-01');
    assert.equal(updated.version, 2);
    assert.equal(updated.assignedWaiterId, 'usr_waiter_alice');
    console.log('[PASS] 1. POST /api/waiter/tables/claim successfully claims table and increments version to 2');
  }

  // 2. Claim Table: OCC Version Conflict
  {
    const mockDb = createMockDb({
      tables: {
        'TBL-01': {
          id: 'TBL-01',
          tableNumber: '1',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          status: 'Available',
          version: 5,
        },
      },
      users: defaultProfiles,
    });

    const req = createMockReq({
      body: { tableId: 'TBL-01', expectedVersion: 4 }, // Stale version
    });
    const res = createMockRes();

    await handleClaimTable(req, res, {
      authDeps: createMockAuthDeps(defaultProfiles),
      db: mockDb,
    });

    assert.equal(res.statusCode, 409);
    assert.equal(res._jsonData.code, 'VERSION_CONFLICT');
    assert.equal(res._jsonData.details.currentVersion, 5);
    console.log('[PASS] 2. POST /api/waiter/tables/claim rejects stale expectedVersion with 409 VERSION_CONFLICT');
  }

  // 3. Claim Table: Already Claimed by Another Staff
  {
    const mockDb = createMockDb({
      tables: {
        'TBL-02': {
          id: 'TBL-02',
          tableNumber: '2',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          status: 'Available',
          version: 1,
          assignedWaiterId: 'usr_waiter_charlie',
          assignedWaiterName: 'Charlie Waiter',
        },
      },
      users: defaultProfiles,
    });

    const req = createMockReq({
      body: { tableId: 'TBL-02' },
    });
    const res = createMockRes();

    await handleClaimTable(req, res, {
      authDeps: createMockAuthDeps(defaultProfiles),
      db: mockDb,
    });

    assert.equal(res.statusCode, 409);
    assert.equal(res._jsonData.code, 'TABLE_ALREADY_CLAIMED');
    assert.equal(res._jsonData.details.assignedWaiterName, 'Charlie Waiter');
    console.log('[PASS] 3. POST /api/waiter/tables/claim rejects claiming table already assigned to another waiter');
  }

  // 4. Occupy Table: Successful seating with Session ID
  {
    const mockDb = createMockDb({
      tables: {
        'TBL-03': {
          id: 'TBL-03',
          tableNumber: '3',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          seatingCapacity: 4,
          status: 'Available',
          version: 1,
        },
      },
      users: defaultProfiles,
    });

    const req = createMockReq({
      body: {
        tableId: 'TBL-03',
        guestsCount: 3,
        customerName: 'Priya Sharma',
        expectedVersion: 1,
      },
    });
    const res = createMockRes();

    await handleOccupyTable(req, res, {
      authDeps: createMockAuthDeps(defaultProfiles),
      db: mockDb,
    });

    assert.equal(res.statusCode, 200);
    assert.equal(res._jsonData.success, true);
    assert.equal(res._jsonData.status, 'Occupied');
    assert.equal(res._jsonData.subStatus, 'SEATED');
    assert.ok(res._jsonData.sessionId.startsWith('SES-'));
    assert.equal(res._jsonData.version, 2);

    const updated = mockDb.tables.get('TBL-03');
    assert.equal(updated.status, 'occupied');
    assert.equal(updated.guestsCount, 3);
    assert.equal(updated.customerName, 'Priya Sharma');
    console.log('[PASS] 4. POST /api/waiter/tables/occupy seats guests and generates canonical sessionId');
  }

  // 5. Occupy Table: Reject capacity exceeded without manager override
  {
    const mockDb = createMockDb({
      tables: {
        'TBL-03': {
          id: 'TBL-03',
          tableNumber: '3',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          seatingCapacity: 2,
          status: 'Available',
          version: 1,
        },
      },
      users: defaultProfiles,
    });

    const req = createMockReq({
      body: { tableId: 'TBL-03', guestsCount: 5, managerOverride: false },
    });
    const res = createMockRes();

    await handleOccupyTable(req, res, {
      authDeps: createMockAuthDeps(defaultProfiles),
      db: mockDb,
    });

    assert.equal(res.statusCode, 400);
    assert.equal(res._jsonData.code, 'EXCEEDS_SEATING_CAPACITY');
    console.log('[PASS] 5. POST /api/waiter/tables/occupy rejects seating party exceeding capacity without override');
  }

  // 6. Release Table: Successful release when no orders
  {
    const mockDb = createMockDb({
      tables: {
        'TBL-04': {
          id: 'TBL-04',
          tableNumber: '4',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          status: 'Occupied',
          subStatus: 'seated',
          customerPresent: true,
          guestsCount: 2,
          activeOrderId: null,
          version: 2,
        },
      },
      users: defaultProfiles,
    });

    const req = createMockReq({
      body: { tableId: 'TBL-04', expectedVersion: 2 },
    });
    const res = createMockRes();

    await handleReleaseTable(req, res, {
      authDeps: createMockAuthDeps(defaultProfiles),
      db: mockDb,
    });

    assert.equal(res.statusCode, 200);
    assert.equal(res._jsonData.status, 'Available');
    assert.equal(res._jsonData.version, 3);

    const updated = mockDb.tables.get('TBL-04');
    assert.equal(updated.status, 'Available');
    assert.equal(updated.customerPresent, false);
    assert.equal(updated.guestsCount, 0);
    console.log('[PASS] 6. POST /api/waiter/tables/release releases table back to Available when no orders exist');
  }

  // 7. Release Table: Rejection when active orders exist
  {
    const mockDb = createMockDb({
      tables: {
        'TBL-05': {
          id: 'TBL-05',
          tableNumber: '5',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          status: 'Occupied',
          activeOrderId: 'ORD-999-ACTIVE',
          version: 2,
        },
      },
      users: defaultProfiles,
    });

    const req = createMockReq({
      body: { tableId: 'TBL-05' },
    });
    const res = createMockRes();

    await handleReleaseTable(req, res, {
      authDeps: createMockAuthDeps(defaultProfiles),
      db: mockDb,
    });

    assert.equal(res.statusCode, 400);
    assert.equal(res._jsonData.code, 'ACTIVE_ORDERS_EXIST');
    console.log('[PASS] 7. POST /api/waiter/tables/release rejects release when active orders exist on the table');
  }

  // 8. Assign Waiter: Captain/Manager assignment success
  {
    const mockDb = createMockDb({
      tables: {
        'TBL-06': {
          id: 'TBL-06',
          tableNumber: '6',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          status: 'Available',
          version: 1,
        },
      },
      users: defaultProfiles,
    });

    const captainAuthDeps: AuthDependencies = {
      verifyIdToken: async () => ({
        uid: 'usr_captain_bob',
        email: 'bob@spiraldine.com',
        name: 'Bob Captain',
      } as any),
      loadUserDoc: async (uid: string) => defaultProfiles[uid] || null,
    };

    const req = createMockReq({
      body: { tableId: 'TBL-06', targetWaiterId: 'usr_waiter_charlie', expectedVersion: 1 },
    });
    const res = createMockRes();

    await handleAssignWaiter(req, res, {
      authDeps: captainAuthDeps,
      db: mockDb,
    });

    assert.equal(res.statusCode, 200);
    assert.equal(res._jsonData.assignedWaiterId, 'usr_waiter_charlie');
    assert.equal(res._jsonData.version, 2);

    const updated = mockDb.tables.get('TBL-06');
    assert.equal(updated.assignedWaiterId, 'usr_waiter_charlie');
    assert.equal(updated.assignedWaiterName, 'Charlie Waiter');
    console.log('[PASS] 8. POST /api/waiter/tables/assign-waiter allows captain/manager to assign staff');
  }

  // 9. Assign Waiter: Rejected for standard waiter role
  {
    const mockDb = createMockDb({
      tables: {
        'TBL-06': {
          id: 'TBL-06',
          tableNumber: '6',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          version: 1,
        },
      },
      users: defaultProfiles,
    });

    const req = createMockReq({
      body: { tableId: 'TBL-06', targetWaiterId: 'usr_waiter_charlie' },
    });
    const res = createMockRes();

    await handleAssignWaiter(req, res, {
      authDeps: createMockAuthDeps(defaultProfiles), // alice is role 'waiter'
      db: mockDb,
    });

    assert.equal(res.statusCode, 403);
    assert.equal(res._jsonData.code, 'INSUFFICIENT_ROLE');
    console.log('[PASS] 9. POST /api/waiter/tables/assign-waiter rejects non-management waiter role with 403');
  }

  // 10. Transfer Table: Handover to peer waiter & active order waiter update
  {
    const mockDb = createMockDb({
      tables: {
        'TBL-07': {
          id: 'TBL-07',
          tableNumber: '7',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          status: 'Occupied',
          assignedWaiterId: 'usr_waiter_alice',
          assignedWaiterName: 'Alice Waiter',
          activeOrderId: 'ORD-777-XFER',
          version: 3,
        },
      },
      users: defaultProfiles,
      orders: {
        'ORD-777-XFER': {
          id: 'ORD-777-XFER',
          waiterId: 'usr_waiter_alice',
          waiterName: 'Alice Waiter',
        },
      },
    });

    const req = createMockReq({
      body: {
        tableId: 'TBL-07',
        destinationWaiterId: 'usr_waiter_charlie',
        transferReason: 'Dinner break',
        expectedVersion: 3,
      },
    });
    const res = createMockRes();

    await handleTransferTable(req, res, {
      authDeps: createMockAuthDeps(defaultProfiles),
      db: mockDb,
    });

    assert.equal(res.statusCode, 200);
    assert.equal(res._jsonData.assignedWaiterId, 'usr_waiter_charlie');
    assert.equal(res._jsonData.version, 4);

    const updatedTable = mockDb.tables.get('TBL-07');
    assert.equal(updatedTable.assignedWaiterId, 'usr_waiter_charlie');

    const updatedOrder = mockDb.orders.get('ORD-777-XFER');
    assert.equal(updatedOrder.waiterId, 'usr_waiter_charlie');
    console.log('[PASS] 10. POST /api/waiter/tables/transfer reassigns table and updates active order attribution');
  }

  // 11. Start Cleaning: Success when orders paid
  {
    const mockDb = createMockDb({
      tables: {
        'TBL-08': {
          id: 'TBL-08',
          tableNumber: '8',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          status: 'Occupied',
          activeOrderId: 'ORD-888-PAID',
          version: 2,
        },
      },
      users: defaultProfiles,
      orders: {
        'ORD-888-PAID': {
          id: 'ORD-888-PAID',
          paymentStatus: 'paid',
        },
      },
    });

    const req = createMockReq({
      body: { tableId: 'TBL-08', cleaningDurationMinutes: 10, expectedVersion: 2 },
    });
    const res = createMockRes();

    await handleStartCleaning(req, res, {
      authDeps: createMockAuthDeps(defaultProfiles),
      db: mockDb,
    });

    assert.equal(res.statusCode, 200);
    assert.equal(res._jsonData.status, 'Cleaning');
    assert.equal(res._jsonData.version, 3);

    const updated = mockDb.tables.get('TBL-08');
    assert.equal(updated.status, 'cleaning');
    assert.equal(updated.activeOrderId, null);
    assert.ok(updated.cleaningStartedAt);
    console.log('[PASS] 11. POST /api/waiter/tables/start-cleaning transitions table to Cleaning when orders are paid');
  }

  // 12. Start Cleaning: Rejection when unpaid orders exist without override
  {
    const mockDb = createMockDb({
      tables: {
        'TBL-09': {
          id: 'TBL-09',
          tableNumber: '9',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          status: 'Occupied',
          activeOrderId: 'ORD-999-UNPAID',
          version: 2,
        },
      },
      users: defaultProfiles,
      orders: {
        'ORD-999-UNPAID': {
          id: 'ORD-999-UNPAID',
          paymentStatus: 'pending',
        },
      },
    });

    const req = createMockReq({
      body: { tableId: 'TBL-09', managerOverride: false },
    });
    const res = createMockRes();

    await handleStartCleaning(req, res, {
      authDeps: createMockAuthDeps(defaultProfiles),
      db: mockDb,
    });

    assert.equal(res.statusCode, 400);
    assert.equal(res._jsonData.code, 'UNPAID_ORDERS_EXIST');
    console.log('[PASS] 12. POST /api/waiter/tables/start-cleaning rejects cleaning when unpaid orders exist');
  }

  // 13. Mark Available: Restoring clean table to Available
  {
    const mockDb = createMockDb({
      tables: {
        'TBL-10': {
          id: 'TBL-10',
          tableNumber: '10',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          status: 'Cleaning',
          cleaningStartedAt: '2026-11-19T09:00:00.000Z',
          version: 3,
        },
      },
      users: defaultProfiles,
    });

    const req = createMockReq({
      body: { tableId: 'TBL-10', expectedVersion: 3 },
    });
    const res = createMockRes();

    await handleMarkAvailable(req, res, {
      authDeps: createMockAuthDeps(defaultProfiles),
      db: mockDb,
    });

    assert.equal(res.statusCode, 200);
    assert.equal(res._jsonData.status, 'Available');
    assert.equal(res._jsonData.version, 4);

    const updated = mockDb.tables.get('TBL-10');
    assert.equal(updated.status, 'Available');
    assert.equal(updated.cleaningStartedAt, null);
    assert.ok(updated.cleaningCompletedAt);
    console.log('[PASS] 13. POST /api/waiter/tables/mark-available concludes sanitization and marks table Available');
  }

  // 14. Idempotency: Replaying exact same request returns original response
  {
    const mockDb = createMockDb({
      tables: {
        'TBL-11': {
          id: 'TBL-11',
          tableNumber: '11',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          status: 'Available',
          version: 1,
        },
      },
      users: defaultProfiles,
    });

    const idempKey = 'IDEMP-TEST-REPLAY-1001';
    const payload = { tableId: 'TBL-11', expectedVersion: 1, idempotencyKey: idempKey };

    // First call
    const req1 = createMockReq({ body: payload });
    const res1 = createMockRes();
    await handleClaimTable(req1, res1, {
      authDeps: createMockAuthDeps(defaultProfiles),
      db: mockDb,
    });
    assert.equal(res1.statusCode, 200);
    const firstBody = res1._jsonData;

    // Second call with same key & payload
    const req2 = createMockReq({ body: payload });
    const res2 = createMockRes();
    await handleClaimTable(req2, res2, {
      authDeps: createMockAuthDeps(defaultProfiles),
      db: mockDb,
    });
    assert.equal(res2.statusCode, 200);
    assert.deepEqual(res2._jsonData, firstBody);
    console.log('[PASS] 14. Idempotency: Replaying exact same key and payload returns cached response without duplicate write');
  }

  // 15. Idempotency: Reusing key with different payload returns 409 Conflict
  {
    const mockDb = createMockDb({
      tables: {
        'TBL-12': {
          id: 'TBL-12',
          tableNumber: '12',
          tenantId: 'rest_001',
          branchId: 'branch_downtown',
          status: 'Available',
          version: 1,
        },
      },
      users: defaultProfiles,
    });

    const idempKey = 'IDEMP-TEST-CONFLICT-2002';
    const payload1 = { tableId: 'TBL-12', expectedVersion: 1, idempotencyKey: idempKey };
    const payload2 = { tableId: 'TBL-12', expectedVersion: 99, idempotencyKey: idempKey }; // Different!

    // First call
    const req1 = createMockReq({ body: payload1 });
    const res1 = createMockRes();
    await handleClaimTable(req1, res1, {
      authDeps: createMockAuthDeps(defaultProfiles),
      db: mockDb,
    });
    assert.equal(res1.statusCode, 200);

    // Second call with reused key but different payload
    const req2 = createMockReq({ body: payload2 });
    const res2 = createMockRes();
    await handleClaimTable(req2, res2, {
      authDeps: createMockAuthDeps(defaultProfiles),
      db: mockDb,
    });
    assert.equal(res2.statusCode, 409);
    assert.equal(res2._jsonData.code, 'IDEMPOTENCY_KEY_REUSE_PAYLOAD_MISMATCH');
    console.log('[PASS] 15. Idempotency: Reusing idempotency key with different payload is rejected with 409 Conflict');
  }

  // 16. Cross-branch isolation: Waiter mutating table in another branch is rejected
  {
    const mockDb = createMockDb({
      tables: {
        'TBL-99': {
          id: 'TBL-99',
          tableNumber: '99',
          tenantId: 'rest_001',
          branchId: 'branch_airport', // Alice is in branch_downtown
          status: 'Available',
          version: 1,
        },
      },
      users: defaultProfiles,
    });

    const req = createMockReq({
      body: { tableId: 'TBL-99' },
    });
    const res = createMockRes();

    await handleClaimTable(req, res, {
      authDeps: createMockAuthDeps(defaultProfiles),
      db: mockDb,
    });

    assert.equal(res.statusCode, 403);
    assert.equal(res._jsonData.code, 'BRANCH_ACCESS_DENIED');
    console.log('[PASS] 16. Cross-branch isolation: Waiter attempting to mutate table in another branch is rejected with 403');
  }

  console.log('\n======================================================');
  console.log('RESULT: 16 of 16 tests PASSED.');
  console.log('======================================================\n');
}

runTestSuite().catch((err) => {
  console.error('Test suite failed:', err);
  process.exit(1);
});
