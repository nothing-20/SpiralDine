/**
 * SPIRALDINE P0-A: FIRESTORE SECURITY & TENANT ISOLATION EMULATOR TEST SUITE
 * 
 * Verifies remediation of:
 * - P0-02: Restaurant Ownership Hijacking (restaurants/{tenantId}, tenants/{tenantId})
 * - P0-03: User Directory Enumeration (users/{userId})
 * - P0-04: Staff Invitation Token Exposure (employees/{employeeId})
 * - Core Operational Regressions: Anonymous QR ordering, Waiter operations, POS Billing
 */

const base64 = (obj) => Buffer.from(JSON.stringify(obj)).toString('base64url');

function createMockToken(uid, claims = {}) {
  const header = base64({ alg: 'none', typ: 'JWT' });
  const payload = base64({
    sub: uid,
    user_id: uid,
    aud: 'spiral-restaurant-saas-v1',
    iss: 'https://securetoken.google.com/spiral-restaurant-saas-v1',
    ...claims
  });
  return header + '.' + payload + '.';
}

const BASE_URL = 'http://127.0.0.1:8088/v1/projects/spiral-restaurant-saas-v1/databases/(default)/documents';

let totalTests = 0;
let passedTests = 0;
let failedTests = 0;
const results = [];

function assert(condition, testId, testName, details = '') {
  totalTests++;
  if (condition) {
    console.log(`  ✓ [PASS] [${testId}] ${testName}`);
    passedTests++;
    results.push({ testId, testName, status: 'PASS', details });
  } else {
    console.error(`  ✗ [FAIL] [${testId}] ${testName}`);
    if (details) console.error(`    Details: ${details}`);
    failedTests++;
    results.push({ testId, testName, status: 'FAIL', details });
  }
}

// REST helper to convert simple JS object to Firestore document fields
function toFirestoreFields(obj) {
  const fields = {};
  for (const [key, val] of Object.entries(obj)) {
    if (val === null || val === undefined) {
      fields[key] = { nullValue: null };
    } else if (typeof val === 'boolean') {
      fields[key] = { booleanValue: val };
    } else if (typeof val === 'number') {
      if (Number.isInteger(val)) {
        fields[key] = { integerValue: val.toString() };
      } else {
        fields[key] = { doubleValue: val };
      }
    } else if (typeof val === 'string') {
      fields[key] = { stringValue: val };
    } else if (Array.isArray(val)) {
      fields[key] = {
        arrayValue: {
          values: val.map(v => {
            if (typeof v === 'object' && v !== null) {
              return { mapValue: { fields: toFirestoreFields(v) } };
            }
            return { stringValue: String(v) };
          })
        }
      };
    } else if (typeof val === 'object') {
      fields[key] = { mapValue: { fields: toFirestoreFields(val) } };
    }
  }
  return fields;
}

// REST helper to decode Firestore document fields to simple JS object
function fromFirestoreDoc(doc) {
  if (!doc || !doc.fields) return null;
  const obj = {};
  for (const [key, f] of Object.entries(doc.fields)) {
    if ('stringValue' in f) obj[key] = f.stringValue;
    else if ('integerValue' in f) obj[key] = parseInt(f.integerValue, 10);
    else if ('doubleValue' in f) obj[key] = f.doubleValue;
    else if ('booleanValue' in f) obj[key] = f.booleanValue;
    else if ('nullValue' in f) obj[key] = null;
    else if ('arrayValue' in f) {
      obj[key] = (f.arrayValue.values || []).map(v => {
        if ('mapValue' in v) return fromFirestoreDoc({ fields: v.mapValue.fields });
        return v.stringValue || Object.values(v)[0];
      });
    } else if ('mapValue' in f) {
      obj[key] = fromFirestoreDoc({ fields: f.mapValue.fields });
    }
  }
  return obj;
}

async function getFirestoreDoc(collectionPath, id, token) {
  const res = await fetch(`${BASE_URL}/${collectionPath}/${id}`, {
    headers: token ? { Authorization: `Bearer ${token}` } : {}
  });
  if (res.status === 404) return null;
  if (!res.ok) throw { status: res.status, data: await res.json().catch(() => ({})) };
  const data = await res.json();
  return fromFirestoreDoc(data);
}

async function listFirestoreDocs(collectionPath, token) {
  const res = await fetch(`${BASE_URL}/${collectionPath}`, {
    headers: token ? { Authorization: `Bearer ${token}` } : {}
  });
  if (!res.ok) throw { status: res.status, data: await res.json().catch(() => ({})) };
  const data = await res.json();
  return (data.documents || []).map(fromFirestoreDoc);
}

async function patchFirestoreDoc(collectionPath, id, data, token, updateMask = null) {
  const fields = toFirestoreFields(data);
  let url = `${BASE_URL}/${collectionPath}/${id}`;
  if (updateMask && Array.isArray(updateMask)) {
    const maskParams = updateMask.map(f => `updateMask.fieldPaths=${encodeURIComponent(f)}`).join('&');
    url += `?${maskParams}`;
  }
  const res = await fetch(url, {
    method: 'PATCH',
    headers: {
      'Content-Type': 'application/json',
      ...(token ? { Authorization: `Bearer ${token}` } : {})
    },
    body: JSON.stringify({ fields })
  });
  if (!res.ok) throw { status: res.status, data: await res.json().catch(() => ({})) };
  return fromFirestoreDoc(await res.json());
}

async function deleteFirestoreDoc(collectionPath, id, token) {
  const url = `${BASE_URL}/${collectionPath}/${id}`;
  const res = await fetch(url, {
    method: 'DELETE',
    headers: token ? { Authorization: `Bearer ${token}` } : {}
  });
  if (!res.ok) throw { status: res.status, data: await res.json().catch(() => ({})) };
  return true;
}

console.log('========================================================================');
console.log('SPIRALDINE P0-A SECURITY SUITE: EMULATOR TEST EXECUTION');
console.log('Target: 127.0.0.1:8088 | Project: spiral-restaurant-saas-v1');
console.log('Rules: firestore.rules (Hardened: P0-02, P0-03, P0-04 + Regressions)');
console.log('========================================================================\n');

async function runAllTests() {
  const adminToken = createMockToken('super_admin_root', { role: 'super-admin' });
  const ownerAToken = createMockToken('owner_alpha_uid', { tenantId: 'tenant_alpha' });
  const managerAToken = createMockToken('manager_alpha_uid', { tenantId: 'tenant_alpha' });
  const waiterAToken = createMockToken('waiter_alpha_uid', { tenantId: 'tenant_alpha' });
  const ownerBToken = createMockToken('owner_beta_uid', { tenantId: 'tenant_beta' });
  const waiterBToken = createMockToken('waiter_beta_uid', { tenantId: 'tenant_beta' });
  const custAliceToken = createMockToken('cust_alice_uid', {});
  const custBobAttackerToken = createMockToken('cust_bob_attacker_uid', {});
  const anonDinerToken = createMockToken('anon_diner_uid', { firebase: { sign_in_provider: 'anonymous' } });
  const unauthToken = null;

  const now = new Date().toISOString();

  // ---------------------------------------------------------------------------
  // SEEDING TEST STATE AS SUPER ADMIN
  // ---------------------------------------------------------------------------
  console.log('--- Step 0: Seeding Test Directory & IAM Profiles (as Super Admin) ---');
  try {
    // Seed users
    await patchFirestoreDoc('users', 'super_admin_root', {
      uid: 'super_admin_root', role: 'super-admin', status: 'active', email: 'admin@spiraldine.internal'
    }, adminToken);

    await patchFirestoreDoc('users', 'owner_alpha_uid', {
      uid: 'owner_alpha_uid', role: 'owner', tenantId: 'tenant_alpha', status: 'active', email: 'owner@alpha.com', fullName: 'Alpha Owner'
    }, adminToken);

    await patchFirestoreDoc('users', 'manager_alpha_uid', {
      uid: 'manager_alpha_uid', role: 'manager', tenantId: 'tenant_alpha', status: 'active', email: 'manager@alpha.com', fullName: 'Alpha Manager'
    }, adminToken);

    await patchFirestoreDoc('users', 'waiter_alpha_uid', {
      uid: 'waiter_alpha_uid', role: 'waiter', tenantId: 'tenant_alpha', status: 'active', email: 'waiter@alpha.com', fullName: 'Alpha Waiter'
    }, adminToken);

    await patchFirestoreDoc('users', 'owner_beta_uid', {
      uid: 'owner_beta_uid', role: 'owner', tenantId: 'tenant_beta', status: 'active', email: 'owner@beta.com', fullName: 'Beta Owner'
    }, adminToken);

    await patchFirestoreDoc('users', 'waiter_beta_uid', {
      uid: 'waiter_beta_uid', role: 'waiter', tenantId: 'tenant_beta', status: 'active', email: 'waiter@beta.com', fullName: 'Beta Waiter'
    }, adminToken);

    await patchFirestoreDoc('users', 'cust_alice_uid', {
      uid: 'cust_alice_uid', role: 'customer', tenantId: '', status: 'active', email: 'alice@example.com', fullName: 'Alice Customer'
    }, adminToken);

    await patchFirestoreDoc('users', 'cust_bob_attacker_uid', {
      uid: 'cust_bob_attacker_uid', role: 'customer', tenantId: '', status: 'active', email: 'bob@example.com', fullName: 'Bob Attacker'
    }, adminToken);

    // Seed restaurants and tenants
    await patchFirestoreDoc('restaurants', 'tenant_alpha', {
      id: 'tenant_alpha', tenantId: 'tenant_alpha', name: 'Alpha Bistro', ownerUid: 'owner_alpha_uid', status: 'active', createdAt: now, updatedAt: now
    }, adminToken);

    await patchFirestoreDoc('tenants', 'tenant_alpha', {
      id: 'tenant_alpha', tenantId: 'tenant_alpha', name: 'Alpha Bistro', ownerUid: 'owner_alpha_uid', status: 'active', createdAt: now, updatedAt: now
    }, adminToken);

    await patchFirestoreDoc('restaurants', 'tenant_beta', {
      id: 'tenant_beta', tenantId: 'tenant_beta', name: 'Beta Grill', ownerUid: 'owner_beta_uid', status: 'active', createdAt: now, updatedAt: now
    }, adminToken);

    await patchFirestoreDoc('tenants', 'tenant_beta', {
      id: 'tenant_beta', tenantId: 'tenant_beta', name: 'Beta Grill', ownerUid: 'owner_beta_uid', status: 'active', createdAt: now, updatedAt: now
    }, adminToken);

    console.log('  -> Seed profiles initialized successfully.\n');
  } catch (seedErr) {
    console.error('Failed to seed emulator profiles:', seedErr);
    process.exit(1);
  }

  // ---------------------------------------------------------------------------
  // SUITE 1: FINDING P0-02 — RESTAURANT OWNERSHIP HIJACKING
  // ---------------------------------------------------------------------------
  console.log('========================================================================');
  console.log('SUITE 1: FINDING P0-02 — RESTAURANT OWNERSHIP & ISOLATION HARDENING');
  console.log('========================================================================');

  // Test 1.1: Authorized owner can access and update their own restaurant
  try {
    const updated = await patchFirestoreDoc('restaurants', 'tenant_alpha', {
      name: 'Alpha Bistro - Renovated',
      ownerUid: 'owner_alpha_uid',
      tenantId: 'tenant_alpha',
      id: 'tenant_alpha',
      updatedAt: new Date().toISOString()
    }, ownerAToken, ['name', 'updatedAt']);
    assert(updated && updated.name === 'Alpha Bistro - Renovated', 'P0-02-01', 'Authorized owner updates own restaurant profile');
  } catch (err) {
    assert(false, 'P0-02-01', 'Authorized owner updates own restaurant profile', JSON.stringify(err));
  }

  // Test 1.2: Attacker CANNOT overwrite an existing restaurant and claim ownership
  let hijackBlocked = false;
  try {
    await patchFirestoreDoc('restaurants', 'tenant_alpha', {
      ownerUid: 'cust_bob_attacker_uid',
      name: 'Hacked Bistro by Bob',
      updatedAt: new Date().toISOString()
    }, custBobAttackerToken, ['ownerUid', 'name', 'updatedAt']);
  } catch (err) {
    if (err.status === 403) hijackBlocked = true;
  }
  assert(hijackBlocked, 'P0-02-02', 'Attacker blocked from overwriting foreign restaurant to claim ownership (403)');

  // Test 1.3: Customer CANNOT create an active restaurant
  let custCreateBlocked = false;
  try {
    await patchFirestoreDoc('restaurants', 'tenant_malicious', {
      id: 'tenant_malicious',
      tenantId: 'tenant_malicious',
      name: 'Malicious Dine',
      ownerUid: 'cust_bob_attacker_uid',
      status: 'active',
      createdAt: now
    }, custBobAttackerToken);
  } catch (err) {
    if (err.status === 403) custCreateBlocked = true;
  }
  assert(custCreateBlocked, 'P0-02-03', 'Customer blocked from creating active restaurant (403)');

  // Test 1.4: Anonymous user CANNOT claim or create restaurant documents
  let anonClaimBlocked = false;
  try {
    await patchFirestoreDoc('restaurants', 'tenant_alpha', {
      ownerUid: 'anon_diner_uid',
      updatedAt: now
    }, anonDinerToken, ['ownerUid']);
  } catch (err) {
    if (err.status === 403) anonClaimBlocked = true;
  }
  assert(anonClaimBlocked, 'P0-02-04', 'Anonymous user blocked from claiming restaurant ownership (403)');

  // Test 1.5: Owner CANNOT reassign ownerUid on an existing restaurant
  let reassignBlocked = false;
  try {
    await patchFirestoreDoc('restaurants', 'tenant_alpha', {
      ownerUid: 'cust_alice_uid',
      updatedAt: now
    }, ownerAToken, ['ownerUid', 'updatedAt']);
  } catch (err) {
    if (err.status === 403) reassignBlocked = true;
  }
  assert(reassignBlocked, 'P0-02-05', 'Owner blocked from reassigning immutable ownerUid (403)');

  // Test 1.6: Super Admin can manage and update any restaurant
  try {
    const adminUpdate = await patchFirestoreDoc('restaurants', 'tenant_alpha', {
      verifiedByAdmin: true,
      updatedAt: now
    }, adminToken, ['verifiedByAdmin', 'updatedAt']);
    assert(adminUpdate && adminUpdate.verifiedByAdmin === true, 'P0-02-06', 'Super Admin can manage any restaurant record');
  } catch (err) {
    assert(false, 'P0-02-06', 'Super Admin can manage any restaurant record', JSON.stringify(err));
  }

  // Test 1.7: Non-Super Admin cannot delete restaurant documents
  let ownerDeleteBlocked = false;
  try {
    await deleteFirestoreDoc('restaurants', 'tenant_alpha', ownerAToken);
  } catch (err) {
    if (err.status === 403) ownerDeleteBlocked = true;
  }
  assert(ownerDeleteBlocked, 'P0-02-07', 'Owner cannot delete restaurant document (403)');

  // ---------------------------------------------------------------------------
  // SUITE 2: FINDING P0-03 — USER DIRECTORY ENUMERATION HARDENING
  // ---------------------------------------------------------------------------
  console.log('\n========================================================================');
  console.log('SUITE 2: FINDING P0-03 — USER DIRECTORY ENUMERATION HARDENING');
  console.log('========================================================================');

  // Test 2.1: Authenticated user can read their own profile
  try {
    const aliceDoc = await getFirestoreDoc('users', 'cust_alice_uid', custAliceToken);
    assert(aliceDoc && aliceDoc.uid === 'cust_alice_uid', 'P0-03-01', 'Authenticated user reads own profile successfully');
  } catch (err) {
    assert(false, 'P0-03-01', 'Authenticated user reads own profile successfully', JSON.stringify(err));
  }

  // Test 2.2: Authenticated user CANNOT read other users profiles without authorization
  let foreignUserReadBlocked = false;
  try {
    await getFirestoreDoc('users', 'owner_alpha_uid', custAliceToken);
  } catch (err) {
    if (err.status === 403) foreignUserReadBlocked = true;
  }
  assert(foreignUserReadBlocked, 'P0-03-02', 'Regular user blocked from reading other user profiles (403)');

  // Test 2.3: Anonymous user CANNOT read user profiles
  let anonUserReadBlocked = false;
  try {
    await getFirestoreDoc('users', 'cust_alice_uid', anonDinerToken);
  } catch (err) {
    if (err.status === 403) anonUserReadBlocked = true;
  }
  assert(anonUserReadBlocked, 'P0-03-03', 'Anonymous QR diner blocked from reading user profiles (403)');

  // Test 2.4: Anonymous user CANNOT enumerate the user directory (list)
  let anonListBlocked = false;
  try {
    await listFirestoreDocs('users', anonDinerToken);
  } catch (err) {
    if (err.status === 403) anonListBlocked = true;
  }
  assert(anonListBlocked, 'P0-03-04', 'Anonymous user blocked from universal user directory list (403)');

  // Test 2.5: Customer CANNOT enumerate the user directory (list)
  let custListBlocked = false;
  try {
    await listFirestoreDocs('users', custAliceToken);
  } catch (err) {
    if (err.status === 403) custListBlocked = true;
  }
  assert(custListBlocked, 'P0-03-05', 'Regular customer blocked from universal user directory list (403)');

  // Test 2.6: Restaurant staff in Restaurant A CANNOT read staff profile from Restaurant B
  let crossTenantUserReadBlocked = false;
  try {
    await getFirestoreDoc('users', 'waiter_beta_uid', waiterAToken);
  } catch (err) {
    if (err.status === 403) crossTenantUserReadBlocked = true;
  }
  assert(crossTenantUserReadBlocked, 'P0-03-06', 'Restaurant A staff blocked from reading Restaurant B staff profile (403)');

  // Test 2.7: Restaurant Manager CAN read staff profile within their own tenant
  try {
    const alphaStaffDoc = await getFirestoreDoc('users', 'waiter_alpha_uid', managerAToken);
    assert(alphaStaffDoc && alphaStaffDoc.uid === 'waiter_alpha_uid', 'P0-03-07', 'Tenant Manager can read staff profile in own tenant');
  } catch (err) {
    assert(false, 'P0-03-07', 'Tenant Manager can read staff profile in own tenant', JSON.stringify(err));
  }

  // Test 2.8: Super Admin can read and list user profiles
  try {
    const userList = await listFirestoreDocs('users', adminToken);
    assert(Array.isArray(userList) && userList.length > 0, 'P0-03-08', 'Super Admin can list and manage all user profiles');
  } catch (err) {
    assert(false, 'P0-03-08', 'Super Admin can list and manage all user profiles', JSON.stringify(err));
  }

  // ---------------------------------------------------------------------------
  // SUITE 3: FINDING P0-04 — STAFF INVITATION TOKEN EXPOSURE
  // ---------------------------------------------------------------------------
  console.log('\n========================================================================');
  console.log('SUITE 3: FINDING P0-04 — STAFF INVITATION TOKEN EXPOSURE HARDENING');
  console.log('========================================================================');

  // Seed an employee invitation document in employees/{employeeId}
  const empInviteId = 'emp_invite_alpha_101';
  const secretToken = 'super_secret_staff_token_hex_1234567890abcdef';
  await patchFirestoreDoc('employees', empInviteId, {
    fullName: 'Jane Waitress',
    email: 'jane@alpha.com',
    role: 'waiter',
    department: 'Service',
    tenantId: 'tenant_alpha',
    branchId: 'main',
    status: 'pending',
    activationStatus: 'invited',
    invitationToken: secretToken,
    createdAt: now,
    expiresAt: new Date(Date.now() + 86400000).toISOString()
  }, adminToken);

  // Test 3.1: Unauthenticated user CANNOT read staff invitation or token
  let unauthEmpReadBlocked = false;
  try {
    await getFirestoreDoc('employees', empInviteId, unauthToken);
  } catch (err) {
    if (err.status === 403) unauthEmpReadBlocked = true;
  }
  assert(unauthEmpReadBlocked, 'P0-04-01', 'Unauthenticated user blocked from reading staff invitation tokens (403)');

  // Test 3.2: Anonymous QR diner CANNOT read staff invitation or token
  let anonEmpReadBlocked = false;
  try {
    await getFirestoreDoc('employees', empInviteId, anonDinerToken);
  } catch (err) {
    if (err.status === 403) anonEmpReadBlocked = true;
  }
  assert(anonEmpReadBlocked, 'P0-04-02', 'Anonymous QR diner blocked from reading staff invitation records (403)');

  // Test 3.3: Staff member from another restaurant CANNOT read employee records
  let crossTenantEmpReadBlocked = false;
  try {
    await getFirestoreDoc('employees', empInviteId, waiterBToken);
  } catch (err) {
    if (err.status === 403) crossTenantEmpReadBlocked = true;
  }
  assert(crossTenantEmpReadBlocked, 'P0-04-03', 'Staff from Restaurant B blocked from reading Restaurant A invitation (403)');

  // Test 3.4: Staff member from another restaurant CANNOT list employee records
  let crossTenantEmpListBlocked = false;
  try {
    await listFirestoreDocs('employees', waiterBToken);
  } catch (err) {
    if (err.status === 403) crossTenantEmpListBlocked = true;
  }
  assert(crossTenantEmpListBlocked, 'P0-04-04', 'Staff from Restaurant B blocked from enumerating employees (403)');

  // Test 3.5: Authorized Restaurant Manager CAN read employee records in their tenant
  try {
    const empDoc = await getFirestoreDoc('employees', empInviteId, managerAToken);
    assert(empDoc && empDoc.email === 'jane@alpha.com', 'P0-04-05', 'Authorized Restaurant Manager can read employee records');
  } catch (err) {
    assert(false, 'P0-04-05', 'Authorized Restaurant Manager can read employee records', JSON.stringify(err));
  }

  // Test 3.6: Staff activation flow succeeds
  // Step A: Jane creates her Auth account and acquires UID
  const newStaffUid = 'staff_jane_activated_uid';
  const janeStaffToken = createMockToken(newStaffUid, { tenantId: 'tenant_alpha' });

  // Step B: Jane provisions her profile in users/{newStaffUid}
  try {
    await patchFirestoreDoc('users', newStaffUid, {
      uid: newStaffUid,
      email: 'jane@alpha.com',
      fullName: 'Jane Waitress',
      displayName: 'Jane Waitress',
      role: 'waiter',
      tenantId: 'tenant_alpha',
      branchId: 'main',
      department: 'Service',
      status: 'active',
      createdAt: now,
      updatedAt: now
    }, janeStaffToken);
    assert(true, 'P0-04-06A', 'New staff member provisions users profile upon activation');
  } catch (err) {
    assert(false, 'P0-04-06A', 'New staff member provisions users profile upon activation', JSON.stringify(err));
  }

  // Step C: Jane updates employees/{empInviteId} with activationStatus: 'activated' and firebaseUid: newStaffUid
  try {
    const activatedEmp = await patchFirestoreDoc('employees', empInviteId, {
      firebaseUid: newStaffUid,
      userId: newStaffUid,
      status: 'active',
      activationStatus: 'activated',
      tenantId: 'tenant_alpha',
      role: 'waiter',
      activatedAt: new Date().toISOString(),
      updatedAt: new Date().toISOString(),
      invitationToken: null
    }, janeStaffToken, ['firebaseUid', 'userId', 'status', 'activationStatus', 'tenantId', 'role', 'activatedAt', 'updatedAt', 'invitationToken']);
    assert(activatedEmp && activatedEmp.activationStatus === 'activated', 'P0-04-06B', 'Staff activation updates employee document to activated status');
  } catch (err) {
    assert(false, 'P0-04-06B', 'Staff activation updates employee document to activated status', JSON.stringify(err));
  }

  // Step D: Jane as the linked employee can now read her own employee document
  try {
    const verifiedEmp = await getFirestoreDoc('employees', empInviteId, janeStaffToken);
    assert(verifiedEmp && verifiedEmp.firebaseUid === newStaffUid, 'P0-04-06C', 'Activated employee can access linked employee document');
  } catch (err) {
    assert(false, 'P0-04-06C', 'Activated employee can access linked employee document', JSON.stringify(err));
  }

  // ---------------------------------------------------------------------------
  // SUITE 4: REGRESSION VERIFICATION — CORE OPERATIONAL FLOWS
  // ---------------------------------------------------------------------------
  console.log('\n========================================================================');
  console.log('SUITE 4: REGRESSION VERIFICATION — CORE OPERATIONAL WORKFLOWS');
  console.log('========================================================================');

  // Test 4.1: QR Anonymous Diner can place an order under restaurants/{tenantId}/orders
  const orderId = 'ORD_REGRESS_01';
  try {
    const orderDoc = await patchFirestoreDoc(`restaurants/tenant_alpha/orders`, orderId, {
      orderId: orderId,
      tenantId: 'tenant_alpha',
      customerId: 'anon_diner_uid',
      status: 'NEW',
      paymentStatus: 'pending',
      total: 350,
      subtotal: 300,
      tax: 25,
      discount: 0,
      serviceCharge: 25,
      items: [{ name: 'Chicken Biryani', price: 300, quantity: 1 }],
      createdAt: now
    }, anonDinerToken);
    assert(orderDoc && orderDoc.orderId === orderId, 'REG-01', 'Anonymous QR diner can place an order');
  } catch (err) {
    assert(false, 'REG-01', 'Anonymous QR diner can place an order', JSON.stringify(err));
  }

  // Test 4.2: Waiter can view assigned order under restaurants/{tenantId}/orders
  try {
    const fetchedOrder = await getFirestoreDoc(`restaurants/tenant_alpha/orders`, orderId, waiterAToken);
    assert(fetchedOrder && fetchedOrder.orderId === orderId, 'REG-02', 'Authorized tenant waiter can read order');
  } catch (err) {
    assert(false, 'REG-02', 'Authorized tenant waiter can read order', JSON.stringify(err));
  }

  // Test 4.3: Waiter can update order status (e.g. SERVED)
  try {
    const updatedOrder = await patchFirestoreDoc(`restaurants/tenant_alpha/orders`, orderId, {
      status: 'SERVED',
      updatedAt: new Date().toISOString()
    }, waiterAToken, ['status', 'updatedAt']);
    assert(updatedOrder && updatedOrder.status === 'SERVED', 'REG-03', 'Authorized tenant waiter can update order status');
  } catch (err) {
    assert(false, 'REG-03', 'Authorized tenant waiter can update order status', JSON.stringify(err));
  }

  // Test 4.4: POS / Staff can process and settle canonical bill
  const billId = 'BILL-ORD_REGRESS_01';
  try {
    // Create bill by staff
    await patchFirestoreDoc(`restaurants/tenant_alpha/bills`, billId, {
      billId: billId,
      orderId: orderId,
      tenantId: 'tenant_alpha',
      total: 350,
      subtotal: 300,
      tax: 25,
      discount: 0,
      serviceCharge: 25,
      paymentStatus: 'pending',
      items: [{ name: 'Chicken Biryani', price: 300, quantity: 1 }],
      createdAt: now
    }, waiterAToken);

    // Settle bill by staff
    const settledBill = await patchFirestoreDoc(`restaurants/tenant_alpha/bills`, billId, {
      paymentStatus: 'paid',
      paymentMethod: 'cash',
      paidAt: new Date().toISOString(),
      updatedAt: new Date().toISOString()
    }, waiterAToken, ['paymentStatus', 'paymentMethod', 'paidAt', 'updatedAt']);

    assert(settledBill && settledBill.paymentStatus === 'paid', 'REG-04', 'Staff can settle bill to paid status');
  } catch (err) {
    assert(false, 'REG-04', 'Staff can settle bill to paid status', JSON.stringify(err));
  }

  // Test 4.5: Customer can view public menu
  try {
    // Seed menu item
    await patchFirestoreDoc(`restaurants/tenant_alpha/menu/default/items`, 'item_biryani', {
      name: 'Special Chicken Biryani',
      price: 320,
      isAvailable: true,
      categoryId: 'cat_mains'
    }, adminToken);

    const menuItem = await getFirestoreDoc(`restaurants/tenant_alpha/menu/default/items`, 'item_biryani', custAliceToken);
    assert(menuItem && menuItem.name === 'Special Chicken Biryani', 'REG-05', 'Customer can view restaurant menu items');
  } catch (err) {
    assert(false, 'REG-05', 'Customer can view restaurant menu items', JSON.stringify(err));
  }

  // ---------------------------------------------------------------------------
  // SUMMARY REPORT
  // ---------------------------------------------------------------------------
  console.log('\n========================================================================');
  console.log(`TEST RUN COMPLETE: ${passedTests}/${totalTests} PASSED (${Math.round((passedTests / totalTests) * 100)}%)`);
  if (failedTests > 0) {
    console.error(`FAILED TESTS: ${failedTests}`);
  } else {
    console.log('ALL P0-A SECURITY & REGRESSION VERIFICATIONS PASSED WITH 100% SUCCESS');
  }
  console.log('========================================================================\n');

  if (failedTests > 0) {
    process.exit(1);
  }
}

runAllTests().catch((err) => {
  console.error('Test suite runner crashed:', err);
  process.exit(1);
});
