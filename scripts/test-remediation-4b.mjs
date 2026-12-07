/**
 * SPIRALDINE CYBERSECURITY — PROMPT 4B FIRESTORE EMULATOR SECURITY & REGRESSION SUITE
 *
 * Verifies remediation of:
 *  - P4-F05: supportTickets cross-tenant isolation, pending/anon blocking, customer preservation
 *  - P4-F07: systemSettings anonymous/client read removal, active tenant creation/activation lock,
 *            and WorkspaceContext self-heal removal
 *  - P4-F10: 1,000-expression cap elimination on orders/bills & branch-authorized staff workflows
 */

import fs from 'node:fs';
import path from 'node:path';

const base64 = (obj) => Buffer.from(JSON.stringify(obj)).toString('base64url');

function createMockToken(uid, claims = {}) {
  const header = base64({ alg: 'none', typ: 'JWT' });
  const payload = base64({
    sub: uid,
    user_id: uid,
    aud: 'spiral-restaurant-saas-v1',
    iss: 'https://securetoken.google.com/spiral-restaurant-saas-v1',
    ...claims,
  });
  return `${header}.${payload}.`;
}

const BASE_URL = 'http://127.0.0.1:8088/v1/projects/spiral-restaurant-saas-v1/databases/(default)/documents';

function toFirestoreValue(val) {
  if (val === null || val === undefined) return { nullValue: null };
  if (typeof val === 'boolean') return { booleanValue: val };
  if (typeof val === 'number') {
    return Number.isInteger(val) ? { integerValue: String(val) } : { doubleValue: val };
  }
  if (typeof val === 'string') return { stringValue: val };
  if (Array.isArray(val)) return { arrayValue: { values: val.map(toFirestoreValue) } };
  if (typeof val === 'object') return { mapValue: { fields: toFirestoreFields(val) } };
  return { stringValue: String(val) };
}

function toFirestoreFields(obj) {
  const fields = {};
  for (const [k, v] of Object.entries(obj)) {
    fields[k] = toFirestoreValue(v);
  }
  return fields;
}

async function fsReq(method, docPath, token, bodyObj = null, updateMask = null) {
  const headers = { 'Content-Type': 'application/json' };
  if (token) headers.Authorization = `Bearer ${token}`;
  let url = `${BASE_URL}/${docPath}`;
  if (Array.isArray(updateMask) && updateMask.length > 0) {
    url += '?' + updateMask.map((f) => `updateMask.fieldPaths=${encodeURIComponent(f)}`).join('&');
  }
  const res = await fetch(url, {
    method,
    headers,
    body: bodyObj ? JSON.stringify({ fields: toFirestoreFields(bodyObj) }) : undefined,
  });
  const data = await res.json().catch(() => ({}));
  return { status: res.status, data };
}

let passed = 0;
let failed = 0;

async function runCase(name, fn) {
  try {
    await fn();
    passed++;
    console.log(`  [PASS] ${name}`);
  } catch (err) {
    failed++;
    console.error(`  [FAIL] ${name}:`, err?.message || err);
  }
}

function assert(cond, msg) {
  if (!cond) throw new Error(msg);
}

async function main() {
  console.log('========================================================================');
  console.log('SPIRALDINE PROMPT 4B: P4-F05, P4-F07, P4-F10 EMULATOR VERIFICATION SUITE');
  console.log('========================================================================\n');

  const adminBypass = 'owner';
  const now = new Date().toISOString();

  // Tokens
  const superAdminToken = createMockToken('sa-root', {
    role: 'super_admin',
    super_admin: true,
    firebase: { sign_in_provider: 'password' },
  });
  const ownerAToken = createMockToken('owner-a', {
    firebase: { sign_in_provider: 'password' },
  });
  const ownerBToken = createMockToken('owner-b', {
    firebase: { sign_in_provider: 'password' },
  });
  const suspendedOwnerAToken = createMockToken('owner-a-susp', {
    firebase: { sign_in_provider: 'password' },
  });
  const waiterMainToken = createMockToken('waiter-main', {
    firebase: { sign_in_provider: 'password' },
  });
  const multiBranchMgrToken = createMockToken('mgr-multi', {
    firebase: { sign_in_provider: 'password' },
  });
  const waiterEastToken = createMockToken('waiter-east', {
    firebase: { sign_in_provider: 'password' },
  });
  const custAToken = createMockToken('cust-a', {
    firebase: { sign_in_provider: 'password' },
  });
  const custBToken = createMockToken('cust-b', {
    firebase: { sign_in_provider: 'password' },
  });
  const anonToken = createMockToken('anon-1', {
    firebase: { sign_in_provider: 'anonymous' },
  });
  const pendingAttackerToken = createMockToken('attacker-pending', {
    firebase: { sign_in_provider: 'password' },
  });

  // Seed base state with emulator bypass
  await fsReq('PATCH', 'users/sa-root', adminBypass, {
    uid: 'sa-root', role: 'super_admin', status: 'active',
  });
  await fsReq('PATCH', 'users/owner-a', adminBypass, {
    uid: 'owner-a', role: 'owner', tenantId: 'tenant-a', status: 'active',
  });
  await fsReq('PATCH', 'users/owner-b', adminBypass, {
    uid: 'owner-b', role: 'owner', tenantId: 'tenant-b', status: 'active',
  });
  await fsReq('PATCH', 'users/owner-a-susp', adminBypass, {
    uid: 'owner-a-susp', role: 'owner', tenantId: 'tenant-a', status: 'suspended',
  });
  await fsReq('PATCH', 'users/waiter-main', adminBypass, {
    uid: 'waiter-main', role: 'waiter', tenantId: 'tenant-a', branchId: 'branch-main', status: 'active',
  });
  await fsReq('PATCH', 'users/mgr-multi', adminBypass, {
    uid: 'mgr-multi',
    role: 'manager',
    tenantId: 'tenant-a',
    branchId: 'branch-main',
    assignedBranchIds: ['branch-main', 'branch-west'],
    status: 'active',
  });
  await fsReq('PATCH', 'users/waiter-east', adminBypass, {
    uid: 'waiter-east', role: 'waiter', tenantId: 'tenant-a', branchId: 'branch-east', status: 'active',
  });
  await fsReq('PATCH', 'users/cust-a', adminBypass, {
    uid: 'cust-a', role: 'customer', tenantId: '', status: 'active',
  });
  await fsReq('PATCH', 'users/cust-b', adminBypass, {
    uid: 'cust-b', role: 'customer', tenantId: '', status: 'active',
  });
  await fsReq('PATCH', 'systemSettings/platformAdminLock', adminBypass, {
    isSetupComplete: true,
    superAdminEmail: 'founder@spiraldine.example',
  });
  await fsReq('PATCH', 'featureFlags/global', adminBypass, {
    enableStrategy: true,
  });
  await fsReq('PATCH', 'supportTickets/tick-a', adminBypass, {
    id: 'tick-a',
    customerId: 'cust-a',
    tenantId: 'tenant-a',
    subject: 'Tenant A billing question',
    description: 'Need receipt clarification',
    status: 'open',
    createdAt: now,
  });
  await fsReq('PATCH', 'supportTickets/tick-platform', adminBypass, {
    id: 'tick-platform',
    customerId: 'cust-a',
    subject: 'Account help',
    description: 'Platform ticket without tenantId',
    status: 'open',
    createdAt: now,
  });
  await fsReq('PATCH', 'restaurants/tenant-a', adminBypass, {
    id: 'tenant-a', tenantId: 'tenant-a', ownerUid: 'owner-a', status: 'active', name: 'Tenant A',
  });
  await fsReq('PATCH', 'tenants/tenant-a', adminBypass, {
    id: 'tenant-a', tenantId: 'tenant-a', ownerUid: 'owner-a', status: 'active', name: 'Tenant A',
  });
  await fsReq('PATCH', 'restaurants/tenant-a/orders/ord-main-1', adminBypass, {
    orderId: 'ord-main-1',
    tenantId: 'tenant-a',
    branchId: 'branch-main',
    customerId: 'cust-a',
    status: 'NEW',
    paymentStatus: 'pending',
    total: 500,
    subtotal: 500,
    tax: 0,
    serviceCharge: 0,
    discount: 0,
    items: [],
  });
  await fsReq('PATCH', 'restaurants/tenant-a/bills/BILL-ord-main-1', adminBypass, {
    billId: 'BILL-ord-main-1',
    orderId: 'ord-main-1',
    tenantId: 'tenant-a',
    branchId: 'branch-main',
    customerId: 'cust-a',
    paymentStatus: 'pending',
    total: 500,
    subtotal: 500,
    tax: 0,
    serviceCharge: 0,
    discount: 0,
    paidAmountCents: 0,
    items: [],
  });
  await fsReq('PATCH', 'restaurants/tenant-a/bills/BILL-ord-west-1', adminBypass, {
    billId: 'BILL-ord-west-1',
    orderId: 'ord-west-1',
    tenantId: 'tenant-a',
    branchId: 'branch-west',
    customerId: 'cust-b',
    paymentStatus: 'pending',
    total: 700,
    subtotal: 700,
    tax: 0,
    serviceCharge: 0,
    discount: 0,
    paidAmountCents: 0,
    items: [],
  });

  // ------------------------------------------------------------------------
  // P4-F05: supportTickets
  // ------------------------------------------------------------------------
  console.log('[P4-F05] supportTickets Tenant & Lifecycle Isolation');

  await runCase('P4-F05.1: Self-registered pending_approval owner CANNOT read or tamper other tenant/customer tickets (403)', async () => {
    const createProfile = await fsReq('PATCH', 'users/attacker-pending', pendingAttackerToken, {
      uid: 'attacker-pending',
      email: 'attacker@evil.test',
      role: 'owner',
      status: 'pending_approval',
      tenantId: '',
    });
    assert(createProfile.status === 200, `Expected 200 seeding pending profile, got ${createProfile.status}`);

    const readTickA = await fsReq('GET', 'supportTickets/tick-a', pendingAttackerToken);
    assert(readTickA.status === 403, `Expected 403 reading tick-a, got ${readTickA.status}`);

    const readPlatform = await fsReq('GET', 'supportTickets/tick-platform', pendingAttackerToken);
    assert(readPlatform.status === 403, `Expected 403 reading tick-platform, got ${readPlatform.status}`);

    const patchTickA = await fsReq(
      'PATCH',
      'supportTickets/tick-a',
      pendingAttackerToken,
      { status: 'closed' },
      ['status']
    );
    assert(patchTickA.status === 403, `Expected 403 updating tick-a, got ${patchTickA.status}`);
  });

  await runCase('P4-F05.2: Tenant B active owner & suspended Tenant A owner CANNOT read/update Tenant A tickets (403)', async () => {
    assert((await fsReq('GET', 'supportTickets/tick-a', ownerBToken)).status === 403, 'Owner B read must fail 403');
    assert((await fsReq('GET', 'supportTickets/tick-platform', ownerBToken)).status === 403, 'Owner B platform ticket read must fail 403');
    assert(
      (await fsReq('PATCH', 'supportTickets/tick-a', ownerBToken, { status: 'closed' }, ['status'])).status === 403,
      'Owner B update must fail 403'
    );
    assert((await fsReq('GET', 'supportTickets/tick-a', suspendedOwnerAToken)).status === 403, 'Suspended owner read must fail 403');
  });

  await runCase('P4-F05.3: Anonymous guest & unrelated Customer B blocked from supportTickets (403)', async () => {
    assert((await fsReq('GET', 'supportTickets/tick-a', anonToken)).status === 403, 'Anon read must fail 403');
    assert(
      (await fsReq('PATCH', 'supportTickets/tick-anon-new', anonToken, {
        id: 'tick-anon-new', customerId: 'anon-1', status: 'open', description: 'Anon spam',
      })).status === 403,
      'Anon create must fail 403'
    );
    assert((await fsReq('GET', 'supportTickets/tick-a', custBToken)).status === 403, 'Cust B read must fail 403');
  });

  await runCase('P4-F05.4: Legitimate Customer A & Tenant A Owner & Super Admin support ticket workflows work (200)', async () => {
    // Customer A creates & reads & edits description of own ticket, but cannot force status/adminNote
    const custCreate = await fsReq('PATCH', 'supportTickets/tick-cust-a-new', custAToken, {
      id: 'tick-cust-a-new',
      customerId: 'cust-a',
      category: 'Order Issue',
      description: 'Missing item',
      status: 'open',
      createdAt: now,
    });
    assert(custCreate.status === 200, `Customer create failed: ${custCreate.status}`);
    assert((await fsReq('GET', 'supportTickets/tick-cust-a-new', custAToken)).status === 200, 'Customer get own ticket must succeed');
    assert(
      (await fsReq('PATCH', 'supportTickets/tick-cust-a-new', custAToken, { description: 'Updated note' }, ['description'])).status === 200,
      'Customer description update must succeed'
    );
    assert(
      (await fsReq('PATCH', 'supportTickets/tick-cust-a-new', custAToken, { status: 'RESOLVED' }, ['status'])).status === 403,
      'Customer self-resolving ticket status must fail 403'
    );

    // Tenant A active owner reads/updates own tenant ticket (tick-a) but NOT platform ticket without tenantId
    assert((await fsReq('GET', 'supportTickets/tick-a', ownerAToken)).status === 200, 'Tenant A owner read tick-a must succeed');
    assert((await fsReq('GET', 'supportTickets/tick-platform', ownerAToken)).status === 403, 'Tenant A owner read unscoped ticket must fail 403');

    // Super Admin resolves tick-platform cleanly
    assert(
      (await fsReq('PATCH', 'supportTickets/tick-platform', superAdminToken, { status: 'RESOLVED', adminNote: 'Handled' }, ['status', 'adminNote'])).status === 200,
      'Super Admin update must succeed'
    );
  });

  // ------------------------------------------------------------------------
  // P4-F07: systemSettings, tenants creation/activation, WorkspaceContext
  // ------------------------------------------------------------------------
  console.log('\n[P4-F07] systemSettings, Tenant Creation/Activation, & WorkspaceContext');

  await runCase('P4-F07.1: Anonymous & non-super-admin users blocked from reading/writing systemSettings (403); Super Admin allowed', async () => {
    assert((await fsReq('GET', 'systemSettings/platformAdminLock', anonToken)).status === 403, 'Anon systemSettings read must fail 403');
    assert((await fsReq('GET', 'featureFlags/global', anonToken)).status === 403, 'Anon featureFlags read must fail 403');
    assert((await fsReq('GET', 'systemSettings/platformAdminLock', custAToken)).status === 403, 'Customer systemSettings read must fail 403');
    assert((await fsReq('GET', 'systemSettings/platformAdminLock', ownerAToken)).status === 403, 'Owner systemSettings read must fail 403');
    assert((await fsReq('GET', 'systemSettings/platformAdminLock', superAdminToken)).status === 200, 'Super Admin systemSettings read must succeed');
  });

  await runCase('P4-F07.2: Client blocked from creating active tenants/restaurants or self-activating pending_approval', async () => {
    const activeTenantTry = await fsReq('PATCH', 'tenants/rogue-active', custAToken, {
      id: 'rogue-active', tenantId: 'rogue-active', ownerUid: 'cust-a', status: 'active', name: 'Rogue',
    });
    assert(activeTenantTry.status === 403, `Direct active tenant create must fail 403, got ${activeTenantTry.status}`);

    const activeRestTry = await fsReq('PATCH', 'restaurants/rogue-active', ownerAToken, {
      id: 'rogue-active', tenantId: 'rogue-active', ownerUid: 'owner-a', status: 'active', name: 'Rogue Rest',
    });
    assert(activeRestTry.status === 403, `Client active restaurant create must fail 403, got ${activeRestTry.status}`);

    // Legitimate pending_approval onboarding creation succeeds
    const pendCreate = await fsReq('PATCH', 'tenants/onboard-pending', custAToken, {
      id: 'onboard-pending', tenantId: 'onboard-pending', ownerUid: 'cust-a', status: 'pending_approval', name: 'Legit Pending',
    });
    assert(pendCreate.status === 200, `Onboarding pending_approval create must succeed, got ${pendCreate.status}`);

    // Applicant CANNOT self-activate pending tenant via client update
    const selfActivate = await fsReq(
      'PATCH',
      'tenants/onboard-pending',
      custAToken,
      { status: 'active' },
      ['status']
    );
    assert(selfActivate.status === 403, `Self-activation via update must fail 403, got ${selfActivate.status}`);

    // Approved active owner CAN update own active tenant branding/settings (non-status)
    const ownerUpdate = await fsReq(
      'PATCH',
      'tenants/tenant-a',
      ownerAToken,
      { name: 'Tenant A Updated', updatedAt: now },
      ['name', 'updatedAt']
    );
    assert(ownerUpdate.status === 200, `Approved owner settings update must succeed, got ${ownerUpdate.status}`);
  });

  await runCase('P4-F07.3: WorkspaceContext & WorkspaceGuard contain zero client self-heal tenant writes or active-tenant fallback', () => {
    const wsPath = path.resolve(process.cwd(), 'src/shared/services/WorkspaceContext.tsx');
    const guardPath = path.resolve(process.cwd(), 'src/routes/WorkspaceGuard.tsx');
    const wsSrc = fs.readFileSync(wsPath, 'utf8');
    const guardSrc = fs.readFileSync(guardPath, 'utf8');

    assert(!wsSrc.includes("setDoc(doc(db, 'tenants'"), 'WorkspaceContext must not self-create tenants doc');
    assert(!wsSrc.includes("setDoc(doc(db, 'restaurants'"), 'WorkspaceContext must not self-create restaurants doc');
    assert(!wsSrc.includes('Self-healing tenant'), 'Self-healing comment/block must be removed');
    assert(!guardSrc.includes("if (isOwner) {\n      return <Outlet />;\n    }"), 'WorkspaceGuard must not bypass missing workspace for owners');
  });

  // ------------------------------------------------------------------------
  // P4-F10: Orders/Bills Expression Limit Elimination & Branch Staff Workflows
  // ------------------------------------------------------------------------
  console.log('\n[P4-F10] Staff Order & Bill Operations Within Expression Limit');

  await runCase('P4-F10.1: Branch-assigned waiter creates/reads/updates branch order without 1,000-expression overflow (200)', async () => {
    const createOrd = await fsReq('PATCH', 'restaurants/tenant-a/orders/ord-staff-1', waiterMainToken, {
      orderId: 'ord-staff-1',
      tenantId: 'tenant-a',
      branchId: 'branch-main',
      status: 'NEW',
      paymentStatus: 'pending',
      total: 400,
    });
    assert(createOrd.status === 200, `Staff branch order create failed (${createOrd.status}): ${JSON.stringify(createOrd.data)}`);

    const getOrd = await fsReq('GET', 'restaurants/tenant-a/orders/ord-staff-1', waiterMainToken);
    assert(getOrd.status === 200, `Staff branch order get failed (${getOrd.status}): ${JSON.stringify(getOrd.data)}`);

    const updOrd = await fsReq(
      'PATCH',
      'restaurants/tenant-a/orders/ord-staff-1',
      waiterMainToken,
      { status: 'SERVED', updatedAt: now },
      ['status', 'updatedAt']
    );
    assert(updOrd.status === 200, `Staff branch order update failed (${updOrd.status}): ${JSON.stringify(updOrd.data)}`);
  });

  await runCase('P4-F10.2: Branch waiter settles bill, multi-branch manager adjusts bill across assigned branches cleanly (200)', async () => {
    const waiterSettle = await fsReq(
      'PATCH',
      'restaurants/tenant-a/bills/BILL-ord-main-1',
      waiterMainToken,
      { paymentStatus: 'paid', paymentMethod: 'cash', paidAt: now, updatedAt: now },
      ['paymentStatus', 'paymentMethod', 'paidAt', 'updatedAt']
    );
    assert(waiterSettle.status === 200, `Waiter settle bill failed (${waiterSettle.status}): ${JSON.stringify(waiterSettle.data)}`);

    // Multi-branch manager (assigned ['branch-main', 'branch-west']) adjusts discount via Path 3 on branch-west
    const mgrAdjust = await fsReq(
      'PATCH',
      'restaurants/tenant-a/bills/BILL-ord-west-1',
      multiBranchMgrToken,
      { customDiscountReason: 'VIP Comp', discount: 100, total: 600 },
      ['customDiscountReason', 'discount', 'total']
    );
    assert(mgrAdjust.status === 200, `Multi-branch manager adjustment failed (${mgrAdjust.status}): ${JSON.stringify(mgrAdjust.data)}`);
  });

  await runCase('P4-F10.3: Cross-branch waiter, cross-tenant owner, and unauthorized customer splits remain strictly blocked (403) without expression overflow', async () => {
    const eastReadMain = await fsReq('GET', 'restaurants/tenant-a/orders/ord-main-1', waiterEastToken);
    assert(eastReadMain.status === 403, `Cross-branch order get must fail 403, got ${eastReadMain.status}`);
    assert(!JSON.stringify(eastReadMain.data).includes('maximum of 1000 expressions'), 'Hit 1000-expression limit!');

    const eastSettleWest = await fsReq(
      'PATCH',
      'restaurants/tenant-a/bills/BILL-ord-west-1',
      waiterEastToken,
      { paymentStatus: 'paid' },
      ['paymentStatus']
    );
    assert(eastSettleWest.status === 403, `Cross-branch bill settle must fail 403, got ${eastSettleWest.status}`);
    assert(!JSON.stringify(eastSettleWest.data).includes('maximum of 1000 expressions'), 'Hit 1000-expression limit!');

    const multiMgrEast = await fsReq('GET', 'restaurants/tenant-a/orders/ord-east-nonexistent', multiBranchMgrToken);
    assert(multiMgrEast.status === 403, `Non-existent doc read by mgr must fail cleanly 403 (no Null error/1000 limit), got ${multiMgrEast.status}`);
    assert(!JSON.stringify(multiMgrEast.data).includes('Null value error'), 'Null value error occurred!');

    const ownerBCrossBill = await fsReq('GET', 'restaurants/tenant-a/bills/BILL-ord-west-1', ownerBToken);
    assert(ownerBCrossBill.status === 403, `Cross-tenant owner bill read must fail 403, got ${ownerBCrossBill.status}`);

    // Diner Path 4: Cust B configures split cleanly without touching total/paymentStatus; tampering total blocked
    const custSplitOk = await fsReq(
      'PATCH',
      'restaurants/tenant-a/bills/BILL-ord-west-1',
      custBToken,
      { isSplit: true, splitType: 'equal', updatedAt: now },
      ['isSplit', 'splitType', 'updatedAt']
    );
    assert(custSplitOk.status === 200, `Customer legitimate split failed (${custSplitOk.status}): ${JSON.stringify(custSplitOk.data)}`);

    const custTamperTotal = await fsReq(
      'PATCH',
      'restaurants/tenant-a/bills/BILL-ord-west-1',
      custBToken,
      { total: 1 },
      ['total']
    );
    assert(custTamperTotal.status === 403, `Customer tampering bill total must fail 403, got ${custTamperTotal.status}`);
  });

  console.log(`\n=== PROMPT 4B EMULATOR SUMMARY: ${passed} passed, ${failed} failed ===`);
  if (failed > 0) process.exit(1);
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});
