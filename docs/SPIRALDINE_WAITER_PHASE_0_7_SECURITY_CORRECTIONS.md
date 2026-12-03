# SPIRALDINE WAITER — PHASE 0.7
# SECURITY CORRECTIONS & BRANCH ISOLATION AUDIT REPORT

**Project:** SpiralDine Multi-Tenant Restaurant SaaS Platform  
**Component:** Native Android Waiter Module (`:waiter`)  
**Package:** `com.spiraldine.waiter`  
**Reference Document:** `docs/SPIRALDINE_WAITER_PHASE_0_7_SECURITY_CORRECTIONS.md`  
**Audit Date:** 2026-11-19  
**Status:** COMPLETE & AUTHORITATIVE

---

## 1. EXECUTIVE SUMMARY

An independent, line-by-line security re-audit of [firestore.rules](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/firestore.rules) and backend authorization middleware was conducted to evaluate multi-branch isolation and table mutation safety for the upcoming native Android Waiter module.

### Core Audit Verdict:
- **Tenant Isolation:** **VERIFIED**. Direct Firestore operations and serverless APIs strictly enforce `tenantId` boundaries. Staff from `tenant_A` cannot access data belonging to `tenant_B`.
- **Branch Isolation:** **UNRESOLVED AT THE SECURITY RULES LAYER**. While a helper function `isBranchAllowed(branchId)` is defined in `firestore.rules` (lines 72–78), it is **ONLY** enforced on `/restaurants/{tenantId}/printJobs` (lines 800, 805, 813). It is **COMPLETELY ABSENT** from `/tables`, `/orders`, `/waiterRequests`, and `/bills`.
- **Field-Level Mutation Restrictions:** **UNRESOLVED FOR STAFF**. Staff members can update arbitrary fields on table documents, including unassigned branches, table identifiers, and active order links.
- **Architectural Policy:** A client-side Room filter, repository query filter, or client-side Firestore transaction is an operational convenience, **NOT a security boundary**. Consequently, branch isolation is officially classified as **UNRESOLVED at the rules layer** and must not be relied upon for zero-trust branch separation until backend enforcement is deployed.

---

## 2. LINE-BY-LINE VERIFICATION (AUDIT A)

### 2.1 Staff Read Tenant Restriction
- **Source Reference:** [firestore.rules#L50-L58](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/firestore.rules#L50-L58)
- **Existing Implementation:**
  ```javascript
  function isTenantStaff(tenantId) {
    return isAuth() && (
      isSuperAdmin() ||
      (userExists() && getUserData().get('tenantId', '') == tenantId && 
       getUserData().get('role', '') in ['super_admin', 'super-admin', 'owner', 'admin', 'manager', 'waiter', 'cashier', 'reception', 'kitchen', 'chef', 'staff']) ||
      (request.auth.token.get('tenantId', '') == tenantId && 
       request.auth.token.get('role', '') in ['super_admin', 'super-admin', 'owner', 'admin', 'manager', 'waiter', 'cashier', 'reception', 'kitchen', 'chef', 'staff'])
    );
  }
  ```
- **Finding:** Every subcollection read guarded by `isTenantStaff(tenantId)` correctly verifies that the user's `tenantId` matches the path parameter.
- **Final Status:** **VERIFIED**.

### 2.2 Server-Side Branch Membership Enforcement
- **Source Reference:** [firestore.rules#L71-L78](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/firestore.rules#L71-L78), [firestore.rules#L541-L553](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/firestore.rules#L541-L553), [firestore.rules#L556-L592](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/firestore.rules#L556-L592)
- **Existing Implementation:**
  `isBranchAllowed(branchId)` evaluates whether `branchId` matches `getUserData().get('branchId', '')`. However, inspecting all occurrences of `isBranchAllowed` across `firestore.rules`:
  - `Line 72`: Definition.
  - `Line 800`: Guard on `printJobs` read.
  - `Line 805`: Guard on `printJobs` create.
  - `Line 813`: Guard on `printJobs` update.
  - **Zero matches on `tables`, `orders`, `bills`, `waiterRequests`, or `sessions`.**
- **Finding:** A waiter assigned to Branch 1 (e.g. "Downtown") who possesses valid tenant staff credentials can directly read, claim, modify, or release tables in Branch 2 (e.g. "Airport") of the same restaurant.
- **Security Implication:** Cross-branch table corruption, order cross-assignment, and accidental cross-branch billing can occur if clients fail to filter queries or if an actor inspects Firestore directly.
- **Recommended Correction:** Update `firestore.rules` to enforce `isBranchAllowed(resource.data.get('branchId', ''))` on tables and orders, or mandate all table mutations pass through serverless endpoints.
- **Final Status:** **UNRESOLVED (SECURITY GAP)**.

### 2.3 Staff Arbitrary Table Field Modification
- **Source Reference:** [firestore.rules#L546-L553](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/firestore.rules#L546-L553)
- **Existing Implementation:**
  ```javascript
  allow update: if isTenantStaff(tenantId) || (
    request.resource.data.diff(resource.data).affectedKeys().hasOnly([
      'status', 'activeOrderId', 'activeOrder', 'currentOrderTotal',
      'customerName', 'seatingTime', 'guestsCount', 'updatedAt'
    ]) &&
    request.resource.data.get('status', '') in ['Occupied', 'Browsing', 'Cleaning']
  );
  ```
- **Finding:** The `affectedKeys().hasOnly(...)` clause is applied **ONLY to non-staff callers** (e.g. diners scanning QR codes). For callers satisfying `isTenantStaff(tenantId)`, there are **zero field restrictions**.
- **Security Implication:** Any authenticated waiter can modify immutable administrative fields on a table document: `capacity`, `branchId`, `number`, `assignedSection`, or `qrCodeUrl`.
- **Recommended Correction:** Enforce `request.resource.data.diff(resource.data).affectedKeys().hasOnly(['status', 'activeOrderId', 'activeOrder', 'currentOrderTotal', 'customerName', 'seatingTime', 'guestsCount', 'assignedWaiterId', 'assignedWaiterName', 'updatedAt', 'lastClaimedAt'])` for staff updates, while reserving structural changes (`number`, `capacity`, `branchId`) to `isTenantManager(tenantId)`.
- **Final Status:** **UNRESOLVED (SECURITY GAP)**.

### 2.4 Immutable Field Enforcement on Tables
- **Source Reference:** [firestore.rules#L546-L553](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/firestore.rules#L546-L553)
- **Finding:** `firestore.rules` contains NO immutable assertions for table updates (e.g., `request.resource.data.branchId == resource.data.branchId` is absent).
- **Security Implication:** A table can have its `branchId` maliciously or accidentally reassigned to another branch.
- **Final Status:** **BLOCKED FROM DIRECT CLIENT MUTATION FOR STRUCTURAL FIELDS**.

### 2.5 Table Claiming Concurrency Contract
- **Source Reference:** [src/shared/services/tableService.ts#L220-L280](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/src/shared/services/tableService.ts#L220-L280)
- **Existing Implementation:** The web frontend performs a Firestore `runTransaction` that checks if `table.status === 'Available'` before setting `table.assignedWaiterId = user.uid` and `table.status = 'Occupied'`.
- **Finding:** In `firestore.rules`, there is no rule enforcing state machine transition constraints or preventing overwriting `assignedWaiterId`. While a client transaction prevents races between well-behaved clients, any client can send a direct Firestore `updateDoc` call bypassing the check.
- **Final Status:** **VERIFIED WITH OPERATIONAL LIMITATIONS** (Client-side transaction provides operational concurrency; security boundary is unverified at rules layer).

### 2.6 Table Release and Active Unpaid Orders
- **Source Reference:** [src/shared/services/tableService.ts#L310-L360](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/src/shared/services/tableService.ts#L310-L360), [firestore.rules#L546-L553](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/firestore.rules#L546-L553)
- **Finding:** When a table is released or marked available, the client sets `activeOrderId = null` and `status = 'Available'`. In `firestore.rules`, there is no verification checking whether `activeOrderId` has an associated order with `paymentStatus == 'PAID'`.
- **Security Implication:** A waiter can prematurely clear a table in Firestore, detaching an unpaid active order. The order remains in the `/orders` collection as `pending`, but disappears from the table dashboard, increasing the risk of dine-and-dash.
- **Recommended Correction:** Backend endpoint `/api/tables/release` must verify that any linked `activeOrderId` is settled or explicitly marked as an administrative void/comp before clearing the table.
- **Final Status:** **UNRESOLVED (OPERATIONAL RISK)**.

### 2.7 Cleaning Lifecycle Side Effects
- **Source Reference:** [firestore.rules#L546-L553](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/firestore.rules#L546-L553)
- **Finding:** A table status transition to `Cleaning` or from `Cleaning` to `Available` only updates the table document. It has no trigger or rule permission to modify order, bill, or payment documents.
- **Final Status:** **VERIFIED SAFE**.

### 2.8 Customer Service Requests (Waiter Requests) Branch Isolation
- **Source Reference:** [firestore.rules#L701-L711](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/firestore.rules#L701-L711)
- **Existing Implementation:**
  ```javascript
  match /waiterRequests/{reqId} {
    allow read: if true;
    allow create: if true;
    allow update, delete: if isTenantStaff(tenantId) || isSuperAdmin() || (isAuth() && resource.data.get('customerId', '') == request.auth.uid);
  }
  ```
- **Finding:** 
  1. `allow read: if true;` makes all customer service requests publicly readable across the entire tenant!
  2. There is ZERO branch enforcement on create, read, update, or delete.
- **Security Implication:** Waiters from any branch (or unauthenticated actors knowing the tenant ID) can monitor all waiter calls across all branches of a restaurant.
- **Final Status:** **UNRESOLVED (SECURITY GAP)**.

### 2.9 Broad Fallback Rules
- **Source Reference:** [firestore.rules#L825-L835](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/firestore.rules#L825-L835)
- **Finding:** The root fallback rules explicitly deny unmatched access (`allow read, write: if false;`). No accidental global wildcard grants exist.
- **Final Status:** **VERIFIED SAFE**.

---

## 3. BRANCH ENFORCEMENT & OPERATION SAFETY MATRIX

| Operation | Existing Authorization | Branch Enforcement in Rules | Field Restrictions | Safe for MVP? | Required Correction / Guardrail |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **Table Listing** | `allow read: if true;` (Public) | ❌ NONE | N/A (Read) | **RESTRICTED** | Native app must filter queries by selected `branchId` in Room & Firestore. |
| **Table Claiming** | `isTenantStaff(tenantId)` | ❌ NONE | ❌ NONE | **RESTRICTED** | Use client-side atomic transaction with strict preconditions; prohibit cross-branch claiming in UI. |
| **Table Release** | `isTenantStaff(tenantId)` | ❌ NONE | ❌ NONE | **EXCLUDED** | Direct client release is excluded from MVP until serverless `/api/tables/release` verifies payment state. |
| **Mark Cleaning** | `isTenantStaff(tenantId)` | ❌ NONE | ❌ NONE | **APPROVED** | Allowed as operational state change with local branch validation. |
| **Complete Cleaning** | `isTenantStaff(tenantId)` | ❌ NONE | ❌ NONE | **APPROVED** | Operational state change to `Available`. |
| **Service Request Read** | `allow read: if true;` | ❌ NONE | N/A (Read) | **RESTRICTED** | Room database must enforce `branchId` filter on local sync. |
| **Service Request Resolve** | `isTenantStaff(tenantId)` | ❌ NONE | ❌ NONE | **APPROVED** | Updates status to `ACKNOWLEDGED` / `RESOLVED`. |
| **Bill Reading** | `isTenantStaff(tenantId)` | ❌ NONE | N/A (Read) | **RESTRICTED** | Scope queries to active table order bills within the current branch. |
| **Cash/Card Settlement** | Client-side direct write | ❌ NONE | ❌ NONE | **BLOCKED** | Excluded from MVP until transactional backend endpoint exists. |

---

## 4. ARCHITECTURAL CONCLUSION

1. **Do Not Trust Client Isolation Alone:** Because Firestore rules permit cross-branch access within a tenant, the Android Waiter App must enforce strict branch boundaries within its internal Architecture:
   - In Room local storage, all queries for tables, orders, and requests MUST include `WHERE branchId = :activeBranchId`.
   - The active `branchId` must be anchored to the staff member's authenticated profile or explicit branch selection session.
2. **Phase 1 Implementation Guard:** In Phase 1, only scaffolding, authentication, and branch selection will be implemented. Table mutation operations remain classified as RESTRICTED and will only be unlocked after rigorous client transaction guards are codified.
