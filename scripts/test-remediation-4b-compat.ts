/**
 * SPIRALDINE SECURITY — PROMPT 4B COMPATIBILITY REMEDIATION TEST SUITE
 *
 * Tests Gap 1 (New Owner Registration) and Gap 2 (Multi-Restaurant Creation & Lifecycle Management):
 *  - api/owner/register.ts
 *  - api/owner/restaurants.ts
 *  - Preserved onboarding admin_registration notification (api/send-email.ts)
 *  - Static verification of auth.ts & OwnerRestaurants.tsx migration away from forbidden direct writes
 */

import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import type { VercelRequest, VercelResponse } from '@vercel/node';
import type { DecodedIdToken } from 'firebase-admin/auth';
import type { Firestore } from 'firebase-admin/firestore';
import registerHandler from '../api/owner/register.js';
import restaurantsHandler from '../api/owner/restaurants.js';
import sendEmailHandler from '../api/send-email.js';
import { AuthError, type AuthDependencies } from '../api/_lib/authMiddleware.js';
import { _resetRateLimitStore } from '../api/_lib/rateLimiter.js';

type DocData = Record<string, any>;

class InMemoryFirestore {
  private collections = new Map<string, Map<string, DocData>>();

  private getCol(name: string): Map<string, DocData> {
    if (!this.collections.has(name)) {
      this.collections.set(name, new Map());
    }
    return this.collections.get(name)!;
  }

  seed(colName: string, id: string, data: DocData): void {
    this.getCol(colName).set(id, structuredClone(data));
  }

  read(colName: string, id: string): DocData | null {
    const d = this.getCol(colName).get(id);
    return d ? structuredClone(d) : null;
  }

  collection(colName: string) {
    const colMap = this.getCol(colName);
    const makeDocRef = (id: string) => ({
      id,
      path: `${colName}/${id}`,
      get: async () => {
        const d = colMap.get(id);
        return {
          exists: Boolean(d),
          id,
          data: () => (d ? structuredClone(d) : undefined),
        };
      },
      set: async (data: DocData, opts?: { merge?: boolean }) => {
        const prev = opts?.merge ? colMap.get(id) || {} : {};
        colMap.set(id, structuredClone({ ...prev, ...data }));
      },
      create: async (data: DocData) => {
        if (colMap.has(id)) {
          throw new Error(`Document ${colName}/${id} already exists`);
        }
        colMap.set(id, structuredClone(data));
      },
      update: async (data: DocData) => {
        const prev = colMap.get(id);
        if (!prev) throw new Error(`Document ${colName}/${id} does not exist`);
        colMap.set(id, structuredClone({ ...prev, ...data }));
      },
    });

    const buildQuery = (filters: Array<{ field: string; op: string; val: unknown }>, maxLimit?: number) => ({
      where: (field: string, op: string, val: unknown) =>
        buildQuery([...filters, { field, op, val }], maxLimit),
      limit: (n: number) => buildQuery(filters, n),
      get: async () => {
        const matched: Array<{ id: string; data: () => DocData }> = [];
        for (const [id, data] of colMap.entries()) {
          const ok = filters.every((f) => f.op === '==' && data[f.field] === f.val);
          if (ok) {
            matched.push({ id, data: () => structuredClone(data) });
            if (maxLimit && matched.length >= maxLimit) break;
          }
        }
        return { empty: matched.length === 0, docs: matched };
      },
    });

    return {
      doc: (id: string) => makeDocRef(id),
      where: (field: string, op: string, val: unknown) => buildQuery([{ field, op, val }]),
    };
  }

  async runTransaction<T>(fn: (tx: any) => Promise<T>): Promise<T> {
    const tx = {
      get: async (docRef: any) => docRef.get(),
      create: (docRef: any, data: DocData) => docRef.create(data),
      set: (docRef: any, data: DocData, opts?: { merge?: boolean }) => docRef.set(data, opts),
      update: (docRef: any, data: DocData) => docRef.update(data),
    };
    return fn(tx);
  }
}

function makeReq(opts: {
  method?: string;
  body?: Record<string, any>;
  token?: string | null;
  ip?: string;
}): VercelRequest {
  return {
    method: opts.method || 'POST',
    headers: {
      ...(opts.token ? { authorization: `Bearer ${opts.token}` } : {}),
      'x-forwarded-for': opts.ip || '127.0.0.1',
    },
    query: {},
    body: opts.body || {},
    socket: { remoteAddress: opts.ip || '127.0.0.1' },
  } as unknown as VercelRequest;
}

function makeRes() {
  const state = {
    statusCode: 200,
    headers: {} as Record<string, string>,
    body: null as any,
  };
  const res = {
    setHeader: (k: string, v: string) => {
      state.headers[k] = v;
    },
    status: (code: number) => {
      state.statusCode = code;
      return res;
    },
    json: (payload: any) => {
      state.body = payload;
      return res;
    },
    end: () => res,
  } as unknown as VercelResponse;
  return { res, state };
}

function makeAuthDeps(
  db: InMemoryFirestore,
  tokens: Record<string, Partial<DecodedIdToken>>
): AuthDependencies {
  return {
    verifyIdToken: async (token: string) => {
      const entry = tokens[token];
      if (!entry) {
        throw new AuthError(401, 'INVALID_TOKEN', 'Invalid test token.');
      }
      return {
        uid: entry.uid || 'unknown',
        email: entry.email || `${entry.uid}@spiraldine.test`,
        email_verified: entry.email_verified ?? true,
        firebase: entry.firebase || { sign_in_provider: 'password' },
        ...entry,
      } as DecodedIdToken;
    },
    loadUserDoc: async (uid: string) => db.read('users', uid),
  };
}

let passed = 0;
let failed = 0;

async function runCase(name: string, fn: () => Promise<void> | void) {
  try {
    await fn();
    passed++;
    console.log(`  [PASS] ${name}`);
  } catch (err: any) {
    failed++;
    console.error(`  [FAIL] ${name}:`, err?.stack || err);
  }
}

async function main() {
  console.log('========================================================================');
  console.log('SPIRALDINE PROMPT 4B COMPATIBILITY REMEDIATION TEST SUITE');
  console.log('========================================================================\n');

  const db = new InMemoryFirestore();
  const tokens: Record<string, Partial<DecodedIdToken>> = {
    'tok-new-owner': { uid: 'uid-new-owner', email: 'newowner@bistro.test' },
    'tok-anon': { uid: 'uid-anon', email: '', firebase: { sign_in_provider: 'anonymous' } as any },
    'tok-customer': { uid: 'uid-cust', email: 'cust@example.com' },
    'tok-waiter': { uid: 'uid-waiter', email: 'waiter@bistro.test' },
    'tok-manager': { uid: 'uid-manager', email: 'mgr@bistro.test' },
    'tok-owner-a': { uid: 'uid-owner-a', email: 'ownera@alpha.test' },
    'tok-owner-b': { uid: 'uid-owner-b', email: 'ownerb@beta.test' },
    'tok-pending-owner': { uid: 'uid-pending', email: 'pending@alpha.test' },
    'tok-suspended-owner': { uid: 'uid-suspended', email: 'susp@alpha.test' },
    'tok-super-admin': { uid: 'uid-sa', email: 'sa@spiralworld.in', role: 'super_admin' },
  };
  const authDeps = makeAuthDeps(db, tokens);
  const asDb = db as unknown as Firestore;

  db.seed('users', 'uid-cust', { uid: 'uid-cust', role: 'customer', tenantId: '', status: 'active' });
  db.seed('users', 'uid-waiter', { uid: 'uid-waiter', role: 'waiter', tenantId: 'tenant-a', branchId: 'main', status: 'active' });
  db.seed('users', 'uid-manager', { uid: 'uid-manager', role: 'manager', tenantId: 'tenant-a', branchId: 'main', status: 'active' });
  db.seed('users', 'uid-owner-a', { uid: 'uid-owner-a', role: 'owner', tenantId: 'tenant-a', status: 'active' });
  db.seed('users', 'uid-owner-b', { uid: 'uid-owner-b', role: 'owner', tenantId: 'tenant-b', status: 'active' });
  db.seed('users', 'uid-pending', { uid: 'uid-pending', role: 'owner', tenantId: 'tenant-pending', status: 'pending_approval' });
  db.seed('users', 'uid-suspended', { uid: 'uid-suspended', role: 'owner', tenantId: 'tenant-a', status: 'suspended' });
  db.seed('users', 'uid-sa', { uid: 'uid-sa', role: 'super_admin', status: 'active' });

  db.seed('tenants', 'tenant-a', { id: 'tenant-a', tenantId: 'tenant-a', ownerUid: 'uid-owner-a', status: 'active', name: 'Alpha Main', currency: 'INR', currencySymbol: '₹', country: 'India', locale: 'en-IN' });
  db.seed('restaurants', 'tenant-a', { id: 'tenant-a', tenantId: 'tenant-a', ownerUid: 'uid-owner-a', status: 'active', name: 'Alpha Main', currency: 'INR', currencySymbol: '₹', country: 'India', locale: 'en-IN' });
  db.seed('tenants', 'tenant-b', { id: 'tenant-b', tenantId: 'tenant-b', ownerUid: 'uid-owner-b', status: 'active', name: 'Beta Grill' });
  db.seed('restaurants', 'tenant-b', { id: 'tenant-b', tenantId: 'tenant-b', ownerUid: 'uid-owner-b', status: 'active', name: 'Beta Grill' });
  db.seed('tenants', 'tenant-pending', { id: 'tenant-pending', tenantId: 'tenant-pending', ownerUid: 'uid-pending', status: 'pending_approval', name: 'Pending Cafe' });
  db.seed('restaurants', 'tenant-pending', { id: 'tenant-pending', tenantId: 'tenant-pending', ownerUid: 'uid-pending', status: 'pending_approval', name: 'Pending Cafe' });

  console.log('[Gap 1] Server-Side New Owner Registration & Onboarding Compatibility');

  await runCase('G1.1: Unauthenticated & anonymous requests rejected on /api/owner/register (401/403)', async () => {
    _resetRateLimitStore();
    const unauth = makeRes();
    await registerHandler(makeReq({ body: { displayName: 'X', restaurantName: 'Y' }, token: null }), unauth.res, { db: asDb, authDeps });
    assert.equal(unauth.state.statusCode, 401);

    const anon = makeRes();
    await registerHandler(makeReq({ body: { displayName: 'X', restaurantName: 'Y' }, token: 'tok-anon' }), anon.res, { db: asDb, authDeps });
    assert.equal(anon.state.statusCode, 403);
  });

  await runCase('G1.2: Existing customer, staff, or suspended accounts cannot self-register as owner (403)', async () => {
    for (const tok of ['tok-customer', 'tok-waiter', 'tok-suspended-owner']) {
      const r = makeRes();
      await registerHandler(
        makeReq({ token: tok, body: { displayName: 'Test', restaurantName: 'Rogue Bistro' } }),
        r.res,
        { db: asDb, authDeps }
      );
      assert.equal(r.state.statusCode, 403, `Expected 403 for ${tok}, got ${r.state.statusCode}`);
    }
  });

  await runCase('G1.3: Rejects client-supplied tenantId, mismatched ownerUid, elevated role, or active status (403)', async () => {
    for (const [label, body] of [
      ['tenantId', { displayName: 'Owner', restaurantName: 'Cafe', tenantId: 'tenant-a' }],
      ['ownerUid', { displayName: 'Owner', restaurantName: 'Cafe', ownerUid: 'uid-owner-a' }],
      ['role', { displayName: 'Owner', restaurantName: 'Cafe', role: 'super_admin' }],
      ['status', { displayName: 'Owner', restaurantName: 'Cafe', status: 'active' }],
    ] as const) {
      const r = makeRes();
      await registerHandler(
        makeReq({ token: 'tok-new-owner', body: body as Record<string, any> }),
        r.res,
        { db: asDb, authDeps }
      );
      assert.equal(r.state.statusCode, 403, `Expected 403 for spoofed ${label}, got ${r.state.statusCode}`);
    }
  });

  let allocatedNewTenantId = '';

  await runCase('G1.4: Valid registration provisions server-generated tenantId, pending docs, users/{uid}, and preserves admin_registration notification', async () => {
    _resetRateLimitStore();
    const reg = makeRes();
    await registerHandler(
      makeReq({
        token: 'tok-new-owner',
        body: {
          displayName: 'Arjun Mehta',
          restaurantName: 'Saffron Courtyard',
          country: 'India',
          currency: 'INR',
          locale: 'en-IN',
        },
      }),
      reg.res,
      { db: asDb, authDeps }
    );
    assert.equal(reg.state.statusCode, 201, `Expected 201, got ${reg.state.statusCode}: ${JSON.stringify(reg.state.body)}`);
    assert.equal(reg.state.body.status, 'pending_approval');
    assert.ok(typeof reg.state.body.tenantId === 'string' && reg.state.body.tenantId.startsWith('saffron-courtyard-'));
    allocatedNewTenantId = reg.state.body.tenantId;

    const uDoc = db.read('users', 'uid-new-owner');
    const tDoc = db.read('tenants', allocatedNewTenantId);
    const rDoc = db.read('restaurants', allocatedNewTenantId);
    const aDoc = db.read('restaurantApplications', allocatedNewTenantId);

    assert.equal(uDoc?.role, 'owner');
    assert.equal(uDoc?.status, 'pending_approval');
    assert.equal(uDoc?.tenantId, allocatedNewTenantId);
    assert.equal(tDoc?.status, 'pending_approval');
    assert.equal(tDoc?.ownerUid, 'uid-new-owner');
    assert.equal(rDoc?.status, 'pending_approval');
    assert.equal(rDoc?.ownerUid, 'uid-new-owner');
    assert.equal(aDoc?.status, 'pending_approval');

    // Duplicate registration attempt must fail with 409
    const dup = makeRes();
    await registerHandler(
      makeReq({ token: 'tok-new-owner', body: { displayName: 'Arjun', restaurantName: 'Another Place' } }),
      dup.res,
      { db: asDb, authDeps }
    );
    assert.equal(dup.state.statusCode, 409);

    // Onboarding admin registration email endpoint succeeds for the newly provisioned pending application
    let dispatchedTo = '';
    const emailRes = makeRes();
    await sendEmailHandler(
      makeReq({
        token: 'tok-new-owner',
        body: { type: 'admin_registration', applicationId: allocatedNewTenantId, tenantId: allocatedNewTenantId },
      }),
      emailRes.res,
      {
        db: asDb,
        authDeps,
        sendMail: async (opts: any) => {
          dispatchedTo = opts.to;
          return { success: true, id: 'email-ok-1' };
        },
      }
    );
    assert.equal(emailRes.state.statusCode, 200, `Expected 200 on admin_registration email, got ${emailRes.state.statusCode}: ${JSON.stringify(emailRes.state.body)}`);
    assert.ok(Boolean(dispatchedTo));

    // Pending owner is still blocked from creating an active second restaurant until Super Admin approval
    const pendingCreate = makeRes();
    await restaurantsHandler(
      makeReq({ token: 'tok-new-owner', body: { name: 'Bypass Location' } }),
      pendingCreate.res,
      { db: asDb, authDeps }
    );
    assert.equal(pendingCreate.state.statusCode, 403);
  });

  console.log('\n[Gap 2] Multi-Restaurant Creation & Lifecycle Management API');

  await runCase('G2.1: Unauthenticated, anonymous, pending, suspended, customer, waiter, and manager denied on /api/owner/restaurants', async () => {
    _resetRateLimitStore();
    for (const [tok, expected] of [
      [null, 401],
      ['tok-anon', 403],
      ['tok-pending-owner', 403],
      ['tok-suspended-owner', 403],
      ['tok-customer', 403],
      ['tok-waiter', 403],
      ['tok-manager', 403],
    ] as const) {
      const r = makeRes();
      await restaurantsHandler(makeReq({ token: tok, body: { name: 'Unauthorized Cafe' } }), r.res, { db: asDb, authDeps });
      assert.equal(r.state.statusCode, expected, `Expected ${expected} for ${tok}, got ${r.state.statusCode}`);
    }
  });

  await runCase('G2.2: Client cannot forge id, tenantId, ownerUid, or invalid status when creating restaurant', async () => {
    for (const [label, body] of [
      ['forged id', { name: 'Test', id: 'tenant-b' }],
      ['forged tenantId', { name: 'Test', tenantId: 'tenant-b' }],
      ['forged ownerUid', { name: 'Test', ownerUid: 'uid-owner-b' }],
      ['forged status', { name: 'Test', status: 'pending_approval' }],
    ] as const) {
      const r = makeRes();
      await restaurantsHandler(makeReq({ token: 'tok-owner-a', body: body as Record<string, any> }), r.res, { db: asDb, authDeps });
      assert.equal(r.state.statusCode, 403, `Expected 403 on ${label}, got ${r.state.statusCode}`);
    }
  });

  let createdSecondaryId = '';

  await runCase('G2.3: Approved owner creates second active restaurant + updates details + transitions active<->suspended cleanly', async () => {
    const createRes = makeRes();
    await restaurantsHandler(
      makeReq({
        token: 'tok-owner-a',
        body: {
          name: 'Alpha Express',
          city: 'Bengaluru',
          address: '100 MG Road',
          phone: '+91-9000011111',
          cuisine: ['South Indian', 'Cafe'],
          planTier: 'enterprise',
        },
      }),
      createRes.res,
      { db: asDb, authDeps }
    );
    assert.equal(createRes.state.statusCode, 201, `Create failed: ${JSON.stringify(createRes.state.body)}`);
    createdSecondaryId = createRes.state.body.restaurant.id;
    assert.ok(createdSecondaryId.startsWith('rest-'));
    assert.equal(createRes.state.body.restaurant.ownerUid, 'uid-owner-a');
    assert.equal(createRes.state.body.restaurant.parentTenantId, 'tenant-a');
    assert.equal(createRes.state.body.restaurant.status, 'active');

    const rDoc = db.read('restaurants', createdSecondaryId);
    const tDoc = db.read('tenants', createdSecondaryId);
    assert.equal(rDoc?.name, 'Alpha Express');
    assert.equal(tDoc?.status, 'active');

    // Update details
    const editRes = makeRes();
    await restaurantsHandler(
      makeReq({
        method: 'PATCH',
        token: 'tok-owner-a',
        body: {
          restaurantId: createdSecondaryId,
          action: 'update_details',
          name: 'Alpha Express Indiranagar',
          city: 'Bengaluru',
          address: '200 100ft Road',
          phone: '+91-9000022222',
          cuisine: ['South Indian'],
          planTier: 'pro',
        },
      }),
      editRes.res,
      { db: asDb, authDeps }
    );
    assert.equal(editRes.state.statusCode, 200);
    assert.equal(db.read('restaurants', createdSecondaryId)?.name, 'Alpha Express Indiranagar');
    assert.equal(db.read('tenants', createdSecondaryId)?.planTier, 'pro');

    // Suspend
    const suspRes = makeRes();
    await restaurantsHandler(
      makeReq({
        method: 'PATCH',
        token: 'tok-owner-a',
        body: { restaurantId: createdSecondaryId, action: 'update_status', status: 'suspended' },
      }),
      suspRes.res,
      { db: asDb, authDeps }
    );
    assert.equal(suspRes.state.statusCode, 200);
    assert.equal(db.read('restaurants', createdSecondaryId)?.status, 'suspended');
    assert.equal(db.read('tenants', createdSecondaryId)?.status, 'suspended');

    // Re-activate
    const actRes = makeRes();
    await restaurantsHandler(
      makeReq({
        method: 'PATCH',
        token: 'tok-owner-a',
        body: { restaurantId: createdSecondaryId, action: 'update_status', status: 'active' },
      }),
      actRes.res,
      { db: asDb, authDeps }
    );
    assert.equal(actRes.state.statusCode, 200);
    assert.equal(db.read('restaurants', createdSecondaryId)?.status, 'active');
  });

  await runCase('G2.4: Blocks cross-tenant modification, pending activation, ownerUid reassignment, and invalid transitions', async () => {
    // Owner B cannot edit or toggle Owner A's primary or secondary restaurant
    const crossEdit = makeRes();
    await restaurantsHandler(
      makeReq({
        method: 'PATCH',
        token: 'tok-owner-b',
        body: { restaurantId: createdSecondaryId, action: 'update_details', name: 'Hijacked' },
      }),
      crossEdit.res,
      { db: asDb, authDeps }
    );
    assert.equal(crossEdit.state.statusCode, 403);

    const crossStatus = makeRes();
    await restaurantsHandler(
      makeReq({
        method: 'PATCH',
        token: 'tok-owner-b',
        body: { restaurantId: 'tenant-a', action: 'update_status', status: 'suspended' },
      }),
      crossStatus.res,
      { db: asDb, authDeps }
    );
    assert.equal(crossStatus.state.statusCode, 403);

    // Owner cannot mutate ownerUid
    const ownerMut = makeRes();
    await restaurantsHandler(
      makeReq({
        method: 'PATCH',
        token: 'tok-owner-a',
        body: { restaurantId: createdSecondaryId, action: 'update_details', ownerUid: 'uid-owner-b', name: 'X' },
      }),
      ownerMut.res,
      { db: asDb, authDeps }
    );
    assert.equal(ownerMut.state.statusCode, 403);

    // Owner cannot activate a pending_approval restaurant even if listed as ownerUid (simulate active owner holding pending secondary doc)
    db.seed('restaurants', 'rest-pend-2', { id: 'rest-pend-2', tenantId: 'rest-pend-2', parentTenantId: 'tenant-a', ownerUid: 'uid-owner-a', status: 'pending_approval', name: 'Pending 2' });
    const pendAct = makeRes();
    await restaurantsHandler(
      makeReq({
        method: 'PATCH',
        token: 'tok-owner-a',
        body: { restaurantId: 'rest-pend-2', action: 'update_status', status: 'active' },
      }),
      pendAct.res,
      { db: asDb, authDeps }
    );
    assert.equal(pendAct.state.statusCode, 403);

    // Invalid target status & duplicate status blocked (400)
    const badStatus = makeRes();
    await restaurantsHandler(
      makeReq({
        method: 'PATCH',
        token: 'tok-owner-a',
        body: { restaurantId: createdSecondaryId, action: 'update_status', status: 'deleted' },
      }),
      badStatus.res,
      { db: asDb, authDeps }
    );
    assert.equal(badStatus.state.statusCode, 400);

    const noopStatus = makeRes();
    await restaurantsHandler(
      makeReq({
        method: 'PATCH',
        token: 'tok-owner-a',
        body: { restaurantId: createdSecondaryId, action: 'update_status', status: 'active' },
      }),
      noopStatus.res,
      { db: asDb, authDeps }
    );
    assert.equal(noopStatus.state.statusCode, 400);
  });

  await runCase('G2.5: Post-approval onboarding simulation grants owner active restaurant & multi-location capability', async () => {
    // Simulate Super Admin review approval updating statuses on allocatedNewTenantId
    db.seed('users', 'uid-new-owner', { ...db.read('users', 'uid-new-owner')!, status: 'active' });
    db.seed('tenants', allocatedNewTenantId, { ...db.read('tenants', allocatedNewTenantId)!, status: 'active' });
    db.seed('restaurants', allocatedNewTenantId, { ...db.read('restaurants', allocatedNewTenantId)!, status: 'active' });

    const r = makeRes();
    await restaurantsHandler(
      makeReq({ token: 'tok-new-owner', body: { name: 'Saffron Courtyard 2', city: 'Mumbai' } }),
      r.res,
      { db: asDb, authDeps }
    );
    assert.equal(r.state.statusCode, 201, `Post-approval create failed: ${JSON.stringify(r.state.body)}`);
    assert.equal(r.state.body.restaurant.parentTenantId, allocatedNewTenantId);
    assert.equal(r.state.body.restaurant.ownerUid, 'uid-new-owner');
  });

  await runCase('G1/G2 Static Migration Check: auth.ts and OwnerRestaurants.tsx use server APIs without direct active tenant writes', () => {
    const authSrc = fs.readFileSync(path.resolve(process.cwd(), 'src/shared/firebase/auth.ts'), 'utf8');
    const restSrc = fs.readFileSync(path.resolve(process.cwd(), 'src/apps/owner/pages/OwnerRestaurants.tsx'), 'utf8');

    assert.ok(authSrc.includes("fetch('/api/owner/register'"));
    assert.ok(!authSrc.includes("setDoc(tenantRef"));
    assert.ok(!authSrc.includes("setDoc(userRef"));

    assert.ok(restSrc.includes("fetch('/api/owner/restaurants'"));
    assert.ok(!restSrc.includes("setDoc(doc(db, 'tenants', restId)"));
    assert.ok(!restSrc.includes("updateDoc(doc(db, 'tenants', id), { status"));
  });

  console.log(`\n=== PROMPT 4B COMPATIBILITY SUMMARY: ${passed} passed, ${failed} failed ===`);
  if (failed > 0) process.exit(1);
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});
