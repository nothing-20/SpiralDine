/**
 * SPIRALDINE PHASE 10: FIRESTORE PRINTJOBS SECURITY & IMMUTABILITY EMULATOR TEST SUITE
 * 
 * Verifies:
 * 1. Tenant Isolation: Only authorized staff belonging to the specific tenant can access printJobs.
 * 2. Role Restriction: Diners, anonymous sessions, and cross-tenant users are forbidden from reading/writing printJobs.
 * 3. Lifecycle Status Enforcement: Only canonical statuses (PENDING, CLAIMED, PRINTED, FAILED) are allowed.
 * 4. Station Enumeration: Only canonical stations (ALL, MAIN_KITCHEN, TANDOOR, CHINESE, STARTERS, BEVERAGES, DESSERTS) allowed.
 * 5. Root Immutability: Core identifiers (tenantId, branchId, orderId, ticketId, station) cannot be mutated.
 * 6. Audit Preservation: Delete operations are strictly forbidden.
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

async function getDoc(path, token) {
  const res = await fetch(`${BASE_URL}/${path}`, {
    headers: token ? { Authorization: `Bearer ${token}` } : {}
  });
  if (res.status === 404) return null;
  if (!res.ok) throw { status: res.status, data: await res.json().catch(() => ({})) };
  return fromFirestoreDoc(await res.json());
}

async function putDoc(path, data, token) {
  const fields = toFirestoreFields(data);
  const res = await fetch(`${BASE_URL}/${path}`, {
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

async function deleteDoc(path, token) {
  const res = await fetch(`${BASE_URL}/${path}`, {
    method: 'DELETE',
    headers: token ? { Authorization: `Bearer ${token}` } : {}
  });
  if (!res.ok) throw { status: res.status, data: await res.json().catch(() => ({})) };
  return true;
}

console.log('========================================================================');
console.log('SPIRALDINE PHASE 10: FIRESTORE PRINTJOBS SECURITY & IMMUTABILITY AUDIT');
console.log('Target: 127.0.0.1:8088 | Project: spiral-restaurant-saas-v1');
console.log('Rules: firestore.rules (Proposed explicit match /printJobs/{jobId})');
console.log('========================================================================\n');

async function runPrintJobsSecuritySuite() {
  const adminToken = createMockToken('super_admin_root', { role: 'super-admin' });
  const tenantId = 'tenant_p10';
  const otherTenantId = 'tenant_other';

  // Tokens
  const kitchenToken = createMockToken('kitchen_staff_p10', {
    tenantId: tenantId,
    role: 'kitchen'
  });
  const otherKitchenToken = createMockToken('kitchen_staff_other', {
    tenantId: otherTenantId,
    role: 'kitchen'
  });
  const customerToken = createMockToken('customer_uid_p10', {
    tenantId: tenantId,
    role: 'customer'
  });
  const anonymousToken = createMockToken('anon_guest_uid', {
    firebase: { sign_in_provider: 'anonymous' }
  });

  // Setup seed user documents in emulator
  console.log('[Setup] Seeding test staff user documents in emulator...');
  await putDoc(`users/kitchen_staff_p10`, {
    uid: 'kitchen_staff_p10',
    tenantId: tenantId,
    branchId: 'main',
    role: 'kitchen',
    status: 'active'
  }, adminToken);

  await putDoc(`users/kitchen_staff_other`, {
    uid: 'kitchen_staff_other',
    tenantId: otherTenantId,
    branchId: 'main',
    role: 'kitchen',
    status: 'active'
  }, adminToken);

  await putDoc(`users/customer_uid_p10`, {
    uid: 'customer_uid_p10',
    tenantId: tenantId,
    role: 'customer',
    status: 'active'
  }, adminToken);

  // Setup initial print job doc using admin token
  const jobPath = `restaurants/${tenantId}/printJobs/PJ-TICKET-1-MAIN_KITCHEN-1`;
  const initialJobData = {
    id: 'PJ-TICKET-1-MAIN_KITCHEN-1',
    jobId: 'PJ-TICKET-1-MAIN_KITCHEN-1',
    ticketId: 'TICKET-1',
    orderId: 'ORD-101',
    tenantId: tenantId,
    branchId: 'main',
    station: 'MAIN_KITCHEN',
    status: 'PENDING',
    attemptNumber: 1,
    maxAttempts: 3,
    printType: 'INITIAL',
    tableNumber: 'T-01',
    tableName: 'Table T-01',
    ticketNumber: 'KOT #1',
    createdAt: new Date().toISOString(),
    updatedAt: new Date().toISOString()
  };

  await putDoc(jobPath, initialJobData, adminToken);
  console.log('[Setup] Seeded test printJob at ' + jobPath + '\n');

  // ── TEST GROUP 1: READ AUTHORIZATION & TENANT ISOLATION ───────────────────
  console.log('--- TEST GROUP 1: Read Authorization & Tenant Isolation ---');

  // Test 1: Tenant staff can read print jobs
  try {
    const doc = await getDoc(jobPath, kitchenToken);
    assert(doc && doc.orderId === 'ORD-101', 'PJ-01', 'Tenant staff can read print jobs for their tenant');
  } catch (err) {
    assert(false, 'PJ-01', 'Tenant staff read failed', JSON.stringify(err));
  }

  // Test 2: Other tenant staff cannot read print jobs (cross-tenant isolation)
  try {
    await getDoc(jobPath, otherKitchenToken);
    assert(false, 'PJ-02', 'Cross-tenant staff read should be blocked');
  } catch (err) {
    assert(err.status === 403, 'PJ-02', 'Cross-tenant staff cannot read print jobs (403 Forbidden)');
  }

  // Test 3: Customer cannot read print jobs
  try {
    await getDoc(jobPath, customerToken);
    assert(false, 'PJ-03', 'Customer read should be blocked');
  } catch (err) {
    assert(err.status === 403, 'PJ-03', 'Customer cannot read print jobs (403 Forbidden)');
  }

  // Test 4: Anonymous guest cannot read print jobs
  try {
    await getDoc(jobPath, anonymousToken);
    assert(false, 'PJ-04', 'Anonymous guest read should be blocked');
  } catch (err) {
    assert(err.status === 403, 'PJ-04', 'Anonymous guest cannot read print jobs (403 Forbidden)');
  }

  // ── TEST GROUP 2: CREATION VALIDATION & STATUS/STATION ENUMERATION ─────────
  console.log('\n--- TEST GROUP 2: Creation Validation & Station/Status Schema ---');

  // Test 5: Tenant staff can create valid print job
  const newJobPath = `restaurants/${tenantId}/printJobs/PJ-TICKET-2-TANDOOR-1`;
  const validNewJob = {
    id: 'PJ-TICKET-2-TANDOOR-1',
    jobId: 'PJ-TICKET-2-TANDOOR-1',
    ticketId: 'TICKET-2',
    orderId: 'ORD-102',
    tenantId: tenantId,
    branchId: 'main',
    station: 'TANDOOR',
    status: 'PENDING',
    attemptNumber: 1,
    maxAttempts: 3,
    printType: 'INITIAL',
    tableNumber: 'T-02',
    createdAt: new Date().toISOString(),
    updatedAt: new Date().toISOString()
  };

  try {
    const doc = await putDoc(newJobPath, validNewJob, kitchenToken);
    assert(doc && doc.station === 'TANDOOR', 'PJ-05', 'Tenant staff can create print job with canonical status and station');
  } catch (err) {
    assert(false, 'PJ-05', 'Valid print job create failed', JSON.stringify(err));
  }

  // Test 6: Create with invalid status rejected
  const invalidStatusJobPath = `restaurants/${tenantId}/printJobs/PJ-INVALID-STATUS`;
  try {
    await putDoc(invalidStatusJobPath, {
      ...validNewJob,
      jobId: 'PJ-INVALID-STATUS',
      status: 'BOGUS_STATUS'
    }, kitchenToken);
    assert(false, 'PJ-06', 'Create with invalid status should be blocked');
  } catch (err) {
    assert(err.status === 403, 'PJ-06', 'Create with invalid status rejected (403 Forbidden)');
  }

  // Test 7: Create with invalid station rejected
  const invalidStationJobPath = `restaurants/${tenantId}/printJobs/PJ-INVALID-STATION`;
  try {
    await putDoc(invalidStationJobPath, {
      ...validNewJob,
      jobId: 'PJ-INVALID-STATION',
      station: 'UNAPPROVED_STATION'
    }, kitchenToken);
    assert(false, 'PJ-07', 'Create with invalid station should be blocked');
  } catch (err) {
    assert(err.status === 403, 'PJ-07', 'Create with non-canonical station rejected (403 Forbidden)');
  }

  // Test 8: Cross-tenant creation mismatch rejected
  const crossTenantJobPath = `restaurants/${tenantId}/printJobs/PJ-CROSS-TENANT`;
  try {
    await putDoc(crossTenantJobPath, {
      ...validNewJob,
      jobId: 'PJ-CROSS-TENANT',
      tenantId: otherTenantId // Mismatch between path tenantId and doc tenantId
    }, kitchenToken);
    assert(false, 'PJ-08', 'Cross-tenant creation mismatch should be blocked');
  } catch (err) {
    assert(err.status === 403, 'PJ-08', 'Cross-tenant creation mismatch rejected (403 Forbidden)');
  }

  // Test 9: Customer cannot create print job
  const customerJobPath = `restaurants/${tenantId}/printJobs/PJ-CUST-CREATE`;
  try {
    await putDoc(customerJobPath, validNewJob, customerToken);
    assert(false, 'PJ-09', 'Customer creation should be blocked');
  } catch (err) {
    assert(err.status === 403, 'PJ-09', 'Customer cannot create print jobs (403 Forbidden)');
  }

  // ── TEST GROUP 3: LIFECYCLE UPDATES & ROOT IMMUTABILITY ─────────────────────
  console.log('\n--- TEST GROUP 3: Lifecycle Updates & Root Immutability ---');

  // Test 10: Tenant staff can update status PENDING -> CLAIMED
  try {
    const updated = await putDoc(jobPath, {
      ...initialJobData,
      status: 'CLAIMED',
      claimedBy: 'printbridge_terminal_1',
      claimedAt: new Date().toISOString()
    }, kitchenToken);
    assert(updated && updated.status === 'CLAIMED', 'PJ-10', 'Staff can transition status from PENDING to CLAIMED');
  } catch (err) {
    assert(false, 'PJ-10', 'Status update to CLAIMED failed', JSON.stringify(err));
  }

  // Test 11: Tenant staff can update status CLAIMED -> PRINTED
  try {
    const updated = await putDoc(jobPath, {
      ...initialJobData,
      status: 'PRINTED',
      printedAt: new Date().toISOString()
    }, kitchenToken);
    assert(updated && updated.status === 'PRINTED', 'PJ-11', 'Staff can transition status from CLAIMED to PRINTED');
  } catch (err) {
    assert(false, 'PJ-11', 'Status update to PRINTED failed', JSON.stringify(err));
  }

  // Test 12: Attempting to mutate immutable ticketId rejected
  try {
    await putDoc(jobPath, {
      ...initialJobData,
      ticketId: 'HIJACKED_TICKET_ID',
      status: 'PRINTED'
    }, kitchenToken);
    assert(false, 'PJ-12', 'Mutating ticketId should be blocked');
  } catch (err) {
    assert(err.status === 403, 'PJ-12', 'Mutating ticketId rejected (root immutability enforced, 403)');
  }

  // Test 13: Attempting to mutate immutable station rejected
  try {
    await putDoc(jobPath, {
      ...initialJobData,
      station: 'BAR',
      status: 'PRINTED'
    }, kitchenToken);
    assert(false, 'PJ-13', 'Mutating station should be blocked');
  } catch (err) {
    assert(err.status === 403, 'PJ-13', 'Mutating station rejected (root immutability enforced, 403)');
  }

  // Test 14: Cross-tenant staff cannot update print jobs
  try {
    await putDoc(jobPath, {
      ...initialJobData,
      status: 'FAILED'
    }, otherKitchenToken);
    assert(false, 'PJ-14', 'Cross-tenant update should be blocked');
  } catch (err) {
    assert(err.status === 403, 'PJ-14', 'Cross-tenant staff cannot update print jobs (403 Forbidden)');
  }

  // ── TEST GROUP 4: PERMANENT AUDIT PRESERVATION (NO DELETION) ────────────────
  console.log('\n--- TEST GROUP 4: Permanent Audit Preservation (Deletion Forbidden) ---');

  // Test 15: Staff cannot delete print jobs
  try {
    await deleteDoc(jobPath, kitchenToken);
    assert(false, 'PJ-15', 'Staff deletion of printJob should be blocked');
  } catch (err) {
    assert(err.status === 403, 'PJ-15', 'Staff cannot delete print jobs (allow delete: if false, 403 Forbidden)');
  }

  // Test 16: Customer cannot delete print jobs
  try {
    await deleteDoc(jobPath, customerToken);
    assert(false, 'PJ-16', 'Customer deletion of printJob should be blocked');
  } catch (err) {
    assert(err.status === 403, 'PJ-16', 'Customer cannot delete print jobs (403 Forbidden)');
  }

  console.log('\n========================================================================');
  console.log(`SUMMARY: Total: ${totalTests} | Passed: ${passedTests} | Failed: ${failedTests}`);
  console.log('========================================================================');

  if (failedTests > 0) {
    process.exit(1);
  }
}

runPrintJobsSecuritySuite().catch(err => {
  console.error('Fatal execution error in test suite:', err);
  process.exit(1);
});
