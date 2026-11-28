# SPIRALDINE WAITER — PHASE 0.8
# FIRESTORE BRANCH AND FIELD-LEVEL SECURITY AUDIT GATE

**Project:** SpiralDine Multi-Tenant Restaurant SaaS  
**Component:** Native Android Waiter Module (`:waiter`)  
**Package:** `com.spiraldine.waiter`  
**Reference Document:** `docs/SPIRALDINE_WAITER_PHASE_0_8_FIRESTORE_SECURITY_GATE.md`  
**Audit Date:** 2026-11-19  
**Status:** COMPLETE & AUTHORITATIVE

---

## 1. EXECUTIVE STATEMENT & METHODOLOGY

An independent, rigorous, line-by-line audit of [firestore.rules](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/firestore.rules) was conducted to evaluate server-side security boundaries for the upcoming native Android Waiter module.

### Mandatory Security Axiom:
**Client-side filtering, Room local database filtering, UI component visibility guards, and client-side Firestore transactions are operational conveniences; they are NEVER security boundaries.**

Any operation that allows an authenticated client to read or mutate Firestore documents outside their branch, modify administrative fields, or violate state machine transitions via direct Firebase Client SDK calls (`updateDoc`, `setDoc`, `getDocs`) is classified as **UNSAFE** and **UNRESOLVED AT THE SECURITY RULES LAYER**.

---

## 2. LINE-BY-LINE AUDIT OF CRITICAL FIRESTORE PATHS

### 2.1 Table Operations
- **Firestore Path:** `/restaurants/{tenantId}/tables/{tableId}`
- **Source Reference:** [firestore.rules#L541-L553](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/firestore.rules#L541-L553)
- **Existing Rules:**
  ```javascript
  match /tables/{tableId} {
    allow read: if true;
    allow create, delete: if isTenantManager(tenantId);
    allow update: if isTenantStaff(tenantId) || (
      request.resource.data.diff(resource.data).affectedKeys().hasOnly([
        'status', 'activeOrderId', 'activeOrder', 'currentOrderTotal',
        'customerName', 'seatingTime', 'guestsCount', 'updatedAt'
      ]) &&
      request.resource.data.get('status', '') in ['Occupied', 'Browsing', 'Cleaning']
    );
  }
  ```
- **Tenant Isolation:** **ENFORCED** on write (scoped to `{tenantId}` path). Read is `allow read: if true;` (public read across the entire tenant to permit customer QR landing).
- **Branch Isolation:** **NOT ENFORCED**. `isBranchAllowed` is **NEVER** evaluated on tables. A waiter assigned to Branch 1 can read, claim, modify, or corrupt tables in Branch 2 within the same tenant.
- **Field-Level Restrictions for Staff:** **NOT ENFORCED**. The `affectedKeys().hasOnly(...)` clause is applied **ONLY** to non-staff callers (unauthenticated/customer QR users). Callers satisfying `isTenantStaff(tenantId)` have **ZERO field restrictions**. Staff can overwrite `branchId`, `number`, `capacity`, `qrCodeUrl`, `assignedSection`, etc.
- **State Transition Enforcement:** **NOT ENFORCED**. Staff can transition a table directly from `Cleaning` to `Occupied`, or `Available` to `Cleaning`, bypassing operational workflows.
- **Safe Against Direct Client SDK:** **NO**. An authenticated staff member using direct Firestore SDK can execute `updateDoc(tableRef, { branchId: "other_branch", number: 999 })`.

### 2.2 Order Operations
- **Firestore Path:** `/restaurants/{tenantId}/orders/{orderId}`
- **Source Reference:** [firestore.rules#L556-L592](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/firestore.rules#L556-L592)
- **Existing Rules:**
  ```javascript
  allow read: if isTenantStaff(tenantId) || (
    isAuth() && resource.data.get('customerId', '') != '' && resource.data.get('customerId', '') == request.auth.uid
  );
  allow create: if (
    request.resource.data.get('tenantId', '') == tenantId &&
    (request.resource.data.get('paymentStatus', 'pending') == 'pending' ||
     request.resource.data.get('paymentStatus', 'pending') == 'PENDING') &&
    !('paidAt' in request.resource.data) &&
    (isTenantStaff(tenantId) || ...)
  );
  allow update: if isTenantStaff(tenantId) || (...);
  ```
- **Tenant Isolation:** **ENFORCED**.
- **Branch Isolation:** **NOT ENFORCED**. Any staff member in Tenant A can read, create, or update orders belonging to any branch in Tenant A.
- **Field-Level Restrictions for Staff:** **NOT ENFORCED**. Staff can update any field directly, including `items`, `total`, `discount`, `branchId`, or `status`.
- **Safe Against Direct Client SDK:** **NO**. Cross-branch reading and modification is fully permitted by the rules.

### 2.3 Waiter Service Requests
- **Firestore Path:** `/restaurants/{tenantId}/waiterRequests/{reqId}`
- **Source Reference:** [firestore.rules#L701-L706](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/firestore.rules#L701-L706)
- **Existing Rules:**
  ```javascript
  match /waiterRequests/{reqId} {
    allow read: if true;
    allow create: if true;
    allow update, delete: if isTenantStaff(tenantId) || isSuperAdmin() || (isAuth() && resource.data.get('customerId', '') == request.auth.uid);
  }
  ```
- **Tenant Isolation:** Scoped to path `{tenantId}`.
- **Branch Isolation:** **NOT ENFORCED**. Reads are completely public (`if true;`). Updates have zero branch checks.
- **Field-Level Restrictions:** **NOT ENFORCED**. Staff can mutate or delete any fields.
- **Safe Against Direct Client SDK:** **NO**. Direct client SDK calls can delete or arbitrarily update requests across branches.

### 2.4 Bill Operations
- **Firestore Path:** `/restaurants/{tenantId}/bills/{billId}`
- **Source Reference:** [firestore.rules#L651-L667](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/firestore.rules#L651-L667), [firestore.rules#L101-L133](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/firestore.rules#L101-L133)
- **Existing Rules:**
  - `allow list: if isTenantStaff(tenantId);`
  - `allow get: if isTenantStaff(tenantId) || (resource != null && isAuth() && resource.data.get('customerId', '') == request.auth.uid);`
  - `allow update: if isValidBillUpdate(tenantId);`
  - `allow delete: if false;`
- **Tenant Isolation:** **ENFORCED**.
- **Branch Isolation:** **NOT ENFORCED**. `isBranchAllowed` is absent. Staff can list and view all bills across all branches.
- **Field-Level Restrictions:** **PARTIALLY ENFORCED** via `isValidBillUpdate(tenantId)`:
  - If `paymentStatus == 'paid'`, further updates are rejected.
  - Path 2 allows updating `items`, `total`, `tax`, `discount`, `paymentStatus`, `paidAt`, `paymentMethod`, etc.
- **Safe Against Direct Client SDK:** **NO**. A waiter could use the Firebase Client SDK to directly write `paymentStatus: 'paid'` without using a backend endpoint.

### 2.5 Branch Membership Validation in `firestore.rules`
- **Source Reference:** [firestore.rules#L71-L78](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/firestore.rules#L71-L78)
  ```javascript
  function isBranchAllowed(branchId) {
    return !userExists() || 
      getUserData().get('branchId', '') == '' || 
      branchId == null || 
      branchId == '' || 
      getUserData().get('branchId', '') == branchId;
  }
  ```
- **Usage Across entire rules file:**
  - [firestore.rules#L800](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/firestore.rules#L800): `allow read: if isTenantStaff(tenantId) && isBranchAllowed(resource.data.get('branchId', ''));` (printJobs)
  - [firestore.rules#L805](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/firestore.rules#L805): `allow create: if ... isBranchAllowed(request.resource.data.get('branchId', ''));` (printJobs)
  - [firestore.rules#L813](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/firestore.rules#L813): `allow update: if ... isBranchAllowed(resource.data.get('branchId', ''));` (printJobs)
  - **TOTAL OCCURRENCES OUTSIDE PRINTJOBS: ZERO.**
- **Verdict:** Branch isolation is completely unverified for Waiter operations at the rules level.

### 2.6 Immutable Fields Enforcement
- In `/tables/{tableId}`: **NO IMMUTABLE FIELD RULES EXIST FOR STAFF**.
- In `/orders/{orderId}`: `paidAt` cannot be present on creation by non-staff, but staff has no immutable field restrictions.
- In `/bills/{billId}`: `tenantId` is immutable in `isValidBillUpdate`. Delete is permanently disabled (`allow delete: if false;`).

### 2.7 Staff Field-Level Update Restrictions
- Tables: None.
- Orders: None.
- Waiter Requests: None.
- Bills: Restricted by `isValidBillUpdate(tenantId)` field diff whitelist.

### 2.8 Manager-Only Structural Changes
- Tables: `allow create, delete: if isTenantManager(tenantId);` protects document creation and deletion.
- However, `update` allows any staff member to rewrite `capacity`, `number`, and `branchId`, effectively bypassing structural protections.

### 2.9 Table Claim and Release Authorization
- In `firestore.rules`:
  - There is **no rule** requiring a table to be in `status == 'Available'` before claiming.
  - There is **no rule** preventing overwriting `assignedWaiterId`.
  - There is **no rule** checking whether `activeOrderId` is settled or paid before a table is released back to `status == 'Available'`.
- **Verdict:** Direct client table claiming and release are **UNENFORCED AT THE SERVER/RULES LAYER**.

### 2.10 Cleaning State Transitions
- In `firestore.rules`:
  - Any staff member can set `status: 'Cleaning'` or `status: 'Available'` at any time without precondition checks.
- **Verdict:** State transitions are purely client-driven.

---

## 3. FIRESTORE SECURITY EVALUATION MATRIX

| Operation | Exact Firestore Path | Existing Authorization Expression | Tenant Isolation | Branch Isolation | Field Restrictions | State Transitions | Safe vs Direct Client SDK? |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **Table List/Read** | `/restaurants/{tenantId}/tables/{tableId}` | `allow read: if true;` | ✅ Yes (Path) | ❌ **NONE** | N/A (Read) | N/A | ❌ **UNSAFE** (Reads all branches) |
| **Table Create/Delete** | `/restaurants/{tenantId}/tables/{tableId}` | `isTenantManager(tenantId)` | ✅ Yes | ❌ **NONE** | N/A | N/A | ⚠️ Manager only |
| **Table Update (Staff)**| `/restaurants/{tenantId}/tables/{tableId}` | `isTenantStaff(tenantId)` | ✅ Yes | ❌ **NONE** | ❌ **NONE** | ❌ **NONE** | ❌ **UNSAFE** (Unrestricted fields & branches) |
| **Table Claim** | `/restaurants/{tenantId}/tables/{tableId}` | `isTenantStaff(tenantId)` | ✅ Yes | ❌ **NONE** | ❌ **NONE** | ❌ **NONE** | ❌ **UNSAFE** (Race/overwrite unprevented) |
| **Table Release** | `/restaurants/{tenantId}/tables/{tableId}` | `isTenantStaff(tenantId)` | ✅ Yes | ❌ **NONE** | ❌ **NONE** | ❌ **NONE** | ❌ **UNSAFE** (Can detach unpaid orders) |
| **Mark Cleaning** | `/restaurants/{tenantId}/tables/{tableId}` | `isTenantStaff(tenantId)` | ✅ Yes | ❌ **NONE** | ❌ **NONE** | ❌ **NONE** | ⚠️ Operational risk |
| **Complete Cleaning** | `/restaurants/{tenantId}/tables/{tableId}` | `isTenantStaff(tenantId)` | ✅ Yes | ❌ **NONE** | ❌ **NONE** | ❌ **NONE** | ⚠️ Operational risk |
| **Order List/Read** | `/restaurants/{tenantId}/orders/{orderId}` | `isTenantStaff(tenantId) \|\| customer` | ✅ Yes | ❌ **NONE** | N/A (Read) | N/A | ❌ **UNSAFE** (Cross-branch reads) |
| **Order Create (Staff)**| `/restaurants/{tenantId}/orders/{orderId}` | `isTenantStaff(tenantId)` | ✅ Yes | ❌ **NONE** | ❌ **NONE** | ❌ **NONE** | ❌ **UNSAFE** (Bypasses canonical calculation) |
| **Order Update (Staff)**| `/restaurants/{tenantId}/orders/{orderId}` | `isTenantStaff(tenantId)` | ✅ Yes | ❌ **NONE** | ❌ **NONE** | ❌ **NONE** | ❌ **UNSAFE** (Can modify prices/status) |
| **Waiter Request Read** | `/restaurants/{tenantId}/waiterRequests/{reqId}`| `allow read: if true;` | ✅ Yes | ❌ **NONE** | N/A (Read) | N/A | ❌ **UNSAFE** (Public read) |
| **Waiter Request Update**| `/restaurants/{tenantId}/waiterRequests/{reqId}`| `isTenantStaff(tenantId) \|\| customer` | ✅ Yes | ❌ **NONE** | ❌ **NONE** | ❌ **NONE** | ❌ **UNSAFE** (Cross-branch resolve) |
| **Bill List/Get** | `/restaurants/{tenantId}/bills/{billId}` | `isTenantStaff(tenantId)` | ✅ Yes | ❌ **NONE** | N/A (Read) | N/A | ❌ **UNSAFE** (Cross-branch reads) |
| **Bill Update** | `/restaurants/{tenantId}/bills/{billId}` | `isValidBillUpdate(tenantId)` | ✅ Yes | ❌ **NONE** | ⚠️ Whitelist | ⚠️ Blocks paid | ❌ **UNSAFE** (Staff can set paid directly) |
| **PrintJob Read/Write** | `/restaurants/{tenantId}/printJobs/{jobId}` | `isTenantStaff && isBranchAllowed` | ✅ Yes | ✅ **ENFORCED** | ✅ Enforced | ✅ Enforced | ✅ **SAFE** |

---

## 4. ARCHITECTURAL GATE CONCLUSION

1. **Zero-Trust Classification:** Because `firestore.rules` fails to enforce branch boundaries and staff field restrictions on tables, orders, requests, and bills, **no direct Firestore mutation can be considered a secure operation**.
2. **Mitigation for Phase 1:** Phase 1 is strictly restricted to non-mutating foundation tasks (scaffolding, auth, profile resolution, and branch selection).
3. **Requirement for Phase 2+:** Table release and financial operations must be gated by backend serverless endpoints (`/api/tables/release`, `/api/billing/settle`) that run with Firebase Admin SDK privilege, verifying staff branch membership, field immutability, and state machine preconditions.
