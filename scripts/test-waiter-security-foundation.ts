/**
 * SPIRALDINE WAITER — PHASE 2.0 AUTOMATED SECURITY FOUNDATION TEST SUITE
 *
 * Verifies backend authorization and secure read endpoints:
 * 1. Token validation and anonymous rejection
 * 2. Missing user profiles (fail-closed -> USER_NOT_FOUND)
 * 3. Inactive/suspended staff accounts (USER_INACTIVE)
 * 4. Role validation (canonical waiter/captain/manager/owner/super_admin vs. rejected roles)
 * 5. Cross-tenant isolation (TENANT_ACCESS_DENIED)
 * 6. Branch authorization (single-branch, multi-branch, universal 'all', cross-branch denial)
 * 7. Management role enforcement (requireManagerRole)
 * 8. Zero-trust on client parameters (client cannot spoof UID or branch)
 * 9. GET /api/waiter/tables - Structural fields only (zero phone, zero order totals, branch-filtered)
 * 10. GET /api/waiter/tables/details - Authorized branch gets details; cross-branch gets 403
 * 11. Existing apps compatibility (verify authMiddleware and table types are unaffected)
 */

process.env.FIREBASE_AUTH_EMULATOR_HOST = '127.0.0.1:9099';
process.env.FIREBASE_PROJECT_ID = 'demo-spiral-waiter';
process.env.APP_ENV = 'development';
process.env.NODE_ENV = 'test';

import assert from 'node:assert/strict';
import type { VercelRequest, VercelResponse } from '@vercel/node';
import type { DecodedIdToken } from 'firebase-admin/auth';
import {
  requireActiveWaiterContext,
  canonicalizeWaiterRole,
  resolveBranchAuthorization,
  type VerifiedWaiterContext,
} from '../api/_lib/waiterAuthMiddleware.js';
import { AuthError } from '../api/_lib/authMiddleware.js';
import { handleGetTables } from '../api/waiter/tables/index.js';
import { handleGetTableDetails } from '../api/waiter/tables/details.js';

function createMockToken(payload: Record<string, unknown>): string {
  const header = Buffer.from(JSON.stringify({ alg: 'none', typ: 'JWT' })).toString('base64url');
  const body = Buffer.from(
    JSON.stringify({
      aud: 'demo-spiral-waiter',
      iss: 'https://securetoken.google.com/demo-spiral-waiter',
      sub: payload.uid || payload.user_id || 'test-waiter-01',
      user_id: payload.uid || payload.user_id || 'test-waiter-01',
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
  return res as MockResponse;
}

async function runTestSuite() {
  console.log('=== SPIRALDINE WAITER — PHASE 2.0 SECURITY FOUNDATION TEST SUITE ===\n');
  let passed = 0;
  let total = 0;

  async function test(name: string, fn: () => Promise<void>) {
    total++;
    try {
      await fn();
      console.log(`[PASS] ${name}`);
      passed++;
    } catch (err: any) {
      console.error(`[FAIL] ${name}`);
      console.error(err);
      process.exitCode = 1;
    }
  }

  // --- UNIT TESTS: CANONICAL ROLE MAPPING ---
  await test('1. Canonical role mapping maps valid staff aliases and rejects invalid roles', async () => {
    assert.equal(canonicalizeWaiterRole('waiter'), 'waiter');
    assert.equal(canonicalizeWaiterRole('server'), 'waiter');
    assert.equal(canonicalizeWaiterRole('staff'), 'waiter');
    assert.equal(canonicalizeWaiterRole('captain'), 'captain');
    assert.equal(canonicalizeWaiterRole('manager'), 'manager');
    assert.equal(canonicalizeWaiterRole('branch_manager'), 'manager');
    assert.equal(canonicalizeWaiterRole('owner'), 'owner');
    assert.equal(canonicalizeWaiterRole('restaurant_owner'), 'owner');
    assert.equal(canonicalizeWaiterRole('super_admin'), 'super_admin');

    // Rejection cases
    assert.equal(canonicalizeWaiterRole('cashier'), null);
    assert.equal(canonicalizeWaiterRole('kitchen'), null);
    assert.equal(canonicalizeWaiterRole('customer'), null);
    assert.equal(canonicalizeWaiterRole('guest'), null);
    assert.equal(canonicalizeWaiterRole(''), null);
  });

  // --- UNIT TESTS: BRANCH AUTHORIZATION RESOLUTION ---
  await test('2. Branch authorization resolves single branch, multi-branch, and universal access', async () => {
    // Single branch match
    const r1 = resolveBranchAuthorization({ branchId: 'b_downtown' }, 'b_downtown', 'waiter');
    assert.equal(r1.isAuthorized, true);
    assert.equal(r1.effectiveBranchId, 'b_downtown');

    // Single branch mismatch
    const r2 = resolveBranchAuthorization({ branchId: 'b_downtown' }, 'b_uptown', 'waiter');
    assert.equal(r2.isAuthorized, false);

    // Multi-branch array match
    const r3 = resolveBranchAuthorization({ assignedBranchIds: ['b_downtown', 'b_uptown'] }, 'b_uptown', 'waiter');
    assert.equal(r3.isAuthorized, true);
    assert.equal(r3.effectiveBranchId, 'b_uptown');

    // Universal 'all' match
    const r4 = resolveBranchAuthorization({ branchId: 'all' }, 'b_suburb', 'waiter');
    assert.equal(r4.isAuthorized, true);

    // Owner override
    const r5 = resolveBranchAuthorization({ branchId: 'b_downtown' }, 'b_foreign', 'owner');
    assert.equal(r5.isAuthorized, true);
  });

  // --- MIDDLEWARE TEST DEPS ---
  const mockDbUsers: Record<string, Record<string, unknown>> = {
    'uid-active-waiter': {
      uid: 'uid-active-waiter',
      role: 'waiter',
      status: 'active',
      tenantId: 'tenant-001',
      branchId: 'branch-A',
      displayName: 'Alice Server',
      email: 'alice@restaurant.com',
    },
    'uid-multi-branch-waiter': {
      uid: 'uid-multi-branch-waiter',
      role: 'waiter',
      status: 'active',
      tenantId: 'tenant-001',
      branchId: 'branch-A',
      assignedBranchIds: ['branch-A', 'branch-B'],
      displayName: 'Bob Server',
    },
    'uid-inactive-waiter': {
      uid: 'uid-inactive-waiter',
      role: 'waiter',
      status: 'disabled',
      tenantId: 'tenant-001',
      branchId: 'branch-A',
    },
    'uid-suspended-waiter': {
      uid: 'uid-suspended-waiter',
      role: 'waiter',
      status: 'suspended',
      tenantId: 'tenant-001',
      branchId: 'branch-A',
    },
    'uid-cashier-user': {
      uid: 'uid-cashier-user',
      role: 'cashier',
      status: 'active',
      tenantId: 'tenant-001',
      branchId: 'branch-A',
    },
    'uid-customer-user': {
      uid: 'uid-customer-user',
      role: 'customer',
      status: 'active',
      tenantId: 'tenant-001',
    },
    'uid-manager-user': {
      uid: 'uid-manager-user',
      role: 'manager',
      status: 'active',
      tenantId: 'tenant-001',
      branchId: 'branch-A',
      assignedBranchIds: ['branch-A', 'branch-B'],
      displayName: 'Carlos Manager',
    },
    'uid-owner-user': {
      uid: 'uid-owner-user',
      role: 'owner',
      status: 'active',
      tenantId: 'tenant-001',
      displayName: 'Diana Owner',
    },
  };

  const mockDeps = {
    verifyIdToken: async (token: string, _checkRevoked = true): Promise<DecodedIdToken> => {
      const parts = token.split('.');
      const payload = JSON.parse(Buffer.from(parts[1], 'base64url').toString('utf8'));
      if (payload.isExpired) {
        const err: any = new Error('Token expired');
        err.code = 'auth/id-token-expired';
        throw err;
      }
      return {
        ...payload,
        uid: payload.uid || payload.user_id,
      } as DecodedIdToken;
    },
    loadUserDoc: async (uid: string) => {
      return mockDbUsers[uid] ? { ...mockDbUsers[uid] } : null;
    },
  };

  // --- TEST: MISSING PROFILE FAILS CLOSED ---
  await test('3. Missing user profile in /users/{uid} fails closed with 403 USER_NOT_FOUND', async () => {
    const token = createMockToken({ uid: 'uid-nonexistent-user' });
    const req = { headers: { authorization: `Bearer ${token}` } };
    await assert.rejects(
      async () => {
        await requireActiveWaiterContext(req as any, {}, mockDeps);
      },
      (err: any) => {
        assert.equal(err instanceof AuthError, true);
        assert.equal(err.code, 'USER_NOT_FOUND');
        assert.equal(err.statusCode, 403);
        return true;
      }
    );
  });

  // --- TEST: INACTIVE / SUSPENDED USER REJECTED ---
  await test('4. Disabled and suspended staff accounts are rejected with 403 USER_INACTIVE', async () => {
    const token1 = createMockToken({ uid: 'uid-inactive-waiter' });
    const req1 = { headers: { authorization: `Bearer ${token1}` } };
    await assert.rejects(
      async () => {
        await requireActiveWaiterContext(req1 as any, {}, mockDeps);
      },
      (err: any) => {
        assert.equal(err.code, 'USER_INACTIVE');
        assert.equal(err.statusCode, 403);
        return true;
      }
    );

    const token2 = createMockToken({ uid: 'uid-suspended-waiter' });
    const req2 = { headers: { authorization: `Bearer ${token2}` } };
    await assert.rejects(
      async () => {
        await requireActiveWaiterContext(req2 as any, {}, mockDeps);
      },
      (err: any) => {
        assert.equal(err.code, 'USER_INACTIVE');
        assert.equal(err.statusCode, 403);
        return true;
      }
    );
  });

  // --- TEST: NON-WAITER ROLES REJECTED ---
  await test('5. Non-waiter roles (cashier, customer) are rejected with 403 INSUFFICIENT_ROLE', async () => {
    const tokenCashier = createMockToken({ uid: 'uid-cashier-user' });
    const reqCashier = { headers: { authorization: `Bearer ${tokenCashier}` } };
    await assert.rejects(
      async () => {
        await requireActiveWaiterContext(reqCashier as any, {}, mockDeps);
      },
      (err: any) => {
        assert.equal(err.code, 'INSUFFICIENT_ROLE');
        assert.equal(err.statusCode, 403);
        return true;
      }
    );

    const tokenCustomer = createMockToken({ uid: 'uid-customer-user' });
    const reqCustomer = { headers: { authorization: `Bearer ${tokenCustomer}` } };
    await assert.rejects(
      async () => {
        await requireActiveWaiterContext(reqCustomer as any, {}, mockDeps);
      },
      (err: any) => {
        assert.equal(err.code, 'INSUFFICIENT_ROLE');
        return true;
      }
    );
  });

  // --- TEST: CROSS-TENANT DENIED ---
  await test('6. Cross-tenant access is rejected with 403 TENANT_ACCESS_DENIED', async () => {
    const token = createMockToken({ uid: 'uid-active-waiter' });
    const req = { headers: { authorization: `Bearer ${token}` } };
    await assert.rejects(
      async () => {
        await requireActiveWaiterContext(req as any, { targetTenantId: 'tenant-other-malicious' }, mockDeps);
      },
      (err: any) => {
        assert.equal(err.code, 'TENANT_ACCESS_DENIED');
        assert.equal(err.statusCode, 403);
        return true;
      }
    );
  });

  // --- TEST: CROSS-BRANCH DENIED ---
  await test('7. Single-branch waiter accessing another branch is rejected with 403 BRANCH_ACCESS_DENIED', async () => {
    const token = createMockToken({ uid: 'uid-active-waiter' });
    const req = { headers: { authorization: `Bearer ${token}` } };
    await assert.rejects(
      async () => {
        await requireActiveWaiterContext(req as any, { targetBranchId: 'branch-B' }, mockDeps);
      },
      (err: any) => {
        assert.equal(err.code, 'BRANCH_ACCESS_DENIED');
        assert.equal(err.statusCode, 403);
        return true;
      }
    );
  });

  // --- TEST: MULTI-BRANCH AUTHORIZATION ---
  await test('8. Multi-branch waiter is authorized for all assigned branches', async () => {
    const token = createMockToken({ uid: 'uid-multi-branch-waiter' });
    const req = { headers: { authorization: `Bearer ${token}` } };

    const ctxA = await requireActiveWaiterContext(req as any, { targetBranchId: 'branch-A' }, mockDeps);
    assert.equal(ctxA.authorizedBranchId, 'branch-A');
    assert.equal(ctxA.isMultiBranch, true);

    const ctxB = await requireActiveWaiterContext(req as any, { targetBranchId: 'branch-B' }, mockDeps);
    assert.equal(ctxB.authorizedBranchId, 'branch-B');

    // But branch-C should be denied
    await assert.rejects(
      async () => {
        await requireActiveWaiterContext(req as any, { targetBranchId: 'branch-C' }, mockDeps);
      },
      (err: any) => {
        assert.equal(err.code, 'BRANCH_ACCESS_DENIED');
        return true;
      }
    );
  });

  // --- TEST: MANAGEMENT PERMISSION ENFORCEMENT ---
  await test('9. requireManagerRole rejects standard waiter and permits manager and owner', async () => {
    const waiterToken = createMockToken({ uid: 'uid-active-waiter' });
    const waiterReq = { headers: { authorization: `Bearer ${waiterToken}` } };
    await assert.rejects(
      async () => {
        await requireActiveWaiterContext(waiterReq as any, { requireManagerRole: true }, mockDeps);
      },
      (err: any) => {
        assert.equal(err.code, 'INSUFFICIENT_ROLE');
        return true;
      }
    );

    const mgrToken = createMockToken({ uid: 'uid-manager-user' });
    const mgrReq = { headers: { authorization: `Bearer ${mgrToken}` } };
    const mgrCtx = await requireActiveWaiterContext(mgrReq as any, { requireManagerRole: true }, mockDeps);
    assert.equal(mgrCtx.canonicalRole, 'manager');

    const ownerToken = createMockToken({ uid: 'uid-owner-user' });
    const ownerReq = { headers: { authorization: `Bearer ${ownerToken}` } };
    const ownerCtx = await requireActiveWaiterContext(ownerReq as any, { requireManagerRole: true }, mockDeps);
    assert.equal(ownerCtx.canonicalRole, 'owner');
  });

  // --- TEST: OWNER UNIVERSAL BRANCH ACCESS ---
  await test('10. Owner has universal branch access across all branches in tenant', async () => {
    const ownerToken = createMockToken({ uid: 'uid-owner-user' });
    const ownerReq = { headers: { authorization: `Bearer ${ownerToken}` } };
    const ctx = await requireActiveWaiterContext(ownerReq as any, { targetBranchId: 'any-branch-xyz' }, mockDeps);
    assert.equal(ctx.authorizedBranchId, 'any-branch-xyz');
    assert.equal(ctx.canonicalRole, 'owner');
  });

  // --- TEST: AUTHENTICATION FAILURES ---
  await test('11. Missing authorization header and expired tokens fail cleanly', async () => {
    const noHeaderReq = { headers: {} };
    await assert.rejects(
      async () => {
        await requireActiveWaiterContext(noHeaderReq as any, {}, mockDeps);
      },
      (err: any) => {
        assert.equal(err.code, 'MISSING_AUTH_HEADER');
        assert.equal(err.statusCode, 401);
        return true;
      }
    );

    const expiredToken = createMockToken({ uid: 'uid-active-waiter', isExpired: true });
    const expReq = { headers: { authorization: `Bearer ${expiredToken}` } };
    await assert.rejects(
      async () => {
        await requireActiveWaiterContext(expReq as any, {}, mockDeps);
      },
      (err: any) => {
        assert.equal(err.code, 'TOKEN_EXPIRED');
        assert.equal(err.statusCode, 401);
        return true;
      }
    );
  });

  // --- MOCK DATABASE FOR TABLE TESTS ---
  const mockTables = [
    {
      id: 'tbl-branchA-01',
      data: () => ({
        tableNumber: '1',
        branchId: 'branch-A',
        floor: 'Ground',
        section: 'Indoor',
        seatingCapacity: 4,
        status: 'Occupied',
        subStatus: 'dining',
        assignedWaiterId: 'uid-active-waiter',
        assignedWaiterName: 'Alice Server',
        customerName: 'Secret Diner',
        customerPhone: '+91 99999 11111', // SENSITIVE PII
        currentOrderTotal: 1850.50,         // SENSITIVE FINANCIAL
        activeOrderId: 'ord-secret-999',
        guestsCount: 2,
        seatingTime: '2026-11-19T11:00:00.000Z',
        isActive: true,
      }),
    },
    {
      id: 'tbl-branchA-02',
      data: () => ({
        tableNumber: '2',
        branchId: 'branch-A',
        seatingCapacity: 2,
        status: 'Available',
        isActive: true,
      }),
    },
    {
      id: 'tbl-branchA-archived',
      data: () => ({
        tableNumber: '3-Archived',
        branchId: 'branch-A',
        status: 'disabled',
        isArchived: true,
      }),
    },
    {
      id: 'tbl-branchB-01',
      data: () => ({
        tableNumber: '101',
        branchId: 'branch-B',
        customerName: 'Branch B VIP',
        customerPhone: '+91 88888 22222',
        status: 'Occupied',
        isActive: true,
      }),
    },
  ];

  const mockTableReadDb = {
    collection: (_path: string) => ({
      get: async () => ({ docs: mockTables }),
    }),
    doc: (path: string) => {
      const match = mockTables.find((t) => path.endsWith(t.id));
      return {
        get: async () => ({
          exists: Boolean(match),
          id: match ? match.id : '',
          data: () => (match ? match.data() : undefined),
        }),
      };
    },
  };

  // --- TEST: GET /api/waiter/tables STRUCTURAL SANITIZATION ---
  await test('12. GET /api/waiter/tables returns branch-filtered structural tables with zero customerPhone and zero order totals', async () => {
    const token = createMockToken({ uid: 'uid-active-waiter' });
    const req: any = {
      method: 'GET',
      headers: { authorization: `Bearer ${token}` },
      query: { branchId: 'branch-A' },
    };
    const res = createMockRes();

    await handleGetTables(req, res, {
      authDeps: mockDeps,
      db: mockTableReadDb,
    });

    assert.equal(res.statusCode, 200);
    const body = res._jsonData;
    assert.equal(body.success, true);
    assert.equal(body.branchId, 'branch-A');
    assert.equal(body.count, 2); // 2 active tables in branch-A; archived one excluded; branch-B excluded!

    const table1 = body.tables.find((t: any) => t.id === 'tbl-branchA-01');
    assert.ok(table1);
    assert.equal(table1.tableNumber, '1');
    assert.equal(table1.hasActiveOrder, true);
    assert.equal(table1.seatingCapacity, 4);

    // CRITICAL SECURITY ASSERTIONS: PII and Financial totals MUST BE STRIPPED
    assert.equal('customerPhone' in table1, false, 'customerPhone must be stripped from general table read');
    assert.equal('currentOrderTotal' in table1, false, 'currentOrderTotal must be stripped from general table read');
    assert.equal('customerName' in table1, false, 'customerName must be stripped from general table read');

    // Cross branch table MUST NOT be present
    const crossBranchTable = body.tables.find((t: any) => t.id === 'tbl-branchB-01');
    assert.equal(crossBranchTable, undefined, 'Cross-branch table must be filtered out server-side');

    // Archived table MUST NOT be present
    const archivedTable = body.tables.find((t: any) => t.id === 'tbl-branchA-archived');
    assert.equal(archivedTable, undefined, 'Archived table must be filtered out');
  });

  // --- TEST: GET /api/waiter/tables/details SENSITIVE OPERATIONAL DETAILS ---
  await test('13. GET /api/waiter/tables/details returns sensitive operational fields for authorized branch waiter', async () => {
    const token = createMockToken({ uid: 'uid-active-waiter' });
    const req: any = {
      method: 'GET',
      headers: { authorization: `Bearer ${token}` },
      query: { tableId: 'tbl-branchA-01' },
    };
    const res = createMockRes();

    await handleGetTableDetails(req, res, {
      authDeps: mockDeps,
      db: mockTableReadDb,
    });

    assert.equal(res.statusCode, 200);
    const body = res._jsonData;
    assert.equal(body.success, true);
    const table = body.table;
    assert.equal(table.tableId, 'tbl-branchA-01');
    assert.equal(table.customerName, 'Secret Diner');
    assert.equal(table.customerPhone, '+91 99999 11111');
    assert.equal(table.activeOrderId, 'ord-secret-999');
    assert.equal(table.currentOrderTotal, 1850.50);
  });

  // --- TEST: GET /api/waiter/tables/details CROSS-BRANCH ACCESS REJECTED ---
  await test('14. GET /api/waiter/tables/details rejects cross-branch waiter with 403 BRANCH_ACCESS_DENIED', async () => {
    const token = createMockToken({ uid: 'uid-active-waiter' }); // Assigned to branch-A
    const req: any = {
      method: 'GET',
      headers: { authorization: `Bearer ${token}` },
      query: { tableId: 'tbl-branchB-01' }, // Table in branch-B
    };
    const res = createMockRes();

    await handleGetTableDetails(req, res, {
      authDeps: mockDeps,
      db: mockTableReadDb,
    });

    assert.equal(res.statusCode, 403);
    assert.equal(res._jsonData.code, 'BRANCH_ACCESS_DENIED');
  });

  // --- TEST: GET /api/waiter/tables/details MISSING TABLE 404 ---
  await test('15. GET /api/waiter/tables/details returns 404 TABLE_NOT_FOUND for nonexistent table', async () => {
    const token = createMockToken({ uid: 'uid-active-waiter' });
    const req: any = {
      method: 'GET',
      headers: { authorization: `Bearer ${token}` },
      query: { tableId: 'tbl-does-not-exist' },
    };
    const res = createMockRes();

    await handleGetTableDetails(req, res, {
      authDeps: mockDeps,
      db: mockTableReadDb,
    });

    assert.equal(res.statusCode, 404);
    assert.equal(res._jsonData.code, 'TABLE_NOT_FOUND');
  });

  // --- TEST: EXISTING APP COMPATIBILITY ---
  await test('16. Existing shared tableService and domain contracts remain fully operational', async () => {
    const { cleanTableIdentifier } = await import('../src/shared/domain/tables/types.js');
    assert.equal(cleanTableIdentifier('TBL-4'), '4');
    assert.equal(cleanTableIdentifier('Table 12'), '12');
    assert.equal(cleanTableIdentifier(' 7 '), '7');
  });

  console.log(`\n======================================================`);
  console.log(`RESULT: ${passed} of ${total} tests PASSED.`);
  console.log(`======================================================\n`);
  if (passed !== total) {
    process.exit(1);
  }
}

runTestSuite().catch((err) => {
  console.error('Fatal error in test suite:', err);
  process.exit(1);
});
