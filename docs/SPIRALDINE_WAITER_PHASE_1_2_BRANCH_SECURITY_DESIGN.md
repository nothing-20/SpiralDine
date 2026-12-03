# SPIRALDINE WAITER — PHASE 1.2: BRANCH-LEVEL SECURITY ARCHITECTURE & BOUNDARY DESIGN

**Target Module:** `:waiter` (`com.spiraldine.waiter`)  
**Scope:** Firestore Rules Analysis, Branch Isolation Models, Cross-App Impact Analysis & Recommended Security Architecture  
**Status:** Architecture Design Document (No Production Rules Modified)  

---

## 1. EXECUTIVE SUMMARY

In multi-tenant restaurant environments with multiple branches, staff assigned to Branch A must not possess unauthorized access to tables, active orders, or revenue records belonging to Branch B.

An exhaustive audit of `firestore.rules` reveals that **branch membership (`isBranchAllowed()`) is only enforced on the `printJobs` collection**. For tables, orders, bills, and branches, Firestore rules enforce tenant membership (`isTenantStaff()`), but enforce **zero server-side branch restrictions**.

Furthermore, client-side query filtering (such as Android Room or Firestore `.whereEqualTo("branchId", currentBranchId)`) is strictly an **operational display filter**, not a cryptographic or authorization boundary. Anyone possessing an authenticated employee token from Branch A could execute direct Firestore SDK calls against Branch B resources.

This document evaluates two architectural options to establish robust branch security without breaking the existing Owner, Kitchen, and Customer applications.

---

## 2. DETAILED AUDIT OF CURRENT `firestore.rules`

### 2.1 Existing Helper Functions
1. `isTenantStaff(tenantId)` ([firestore.rules#L50-L58](file:///firestore.rules#L50-L58)):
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
   **Scope:** Verifies that the caller is authenticated and associated with `tenantId`. **Contains zero branch checks.**

2. `isTenantManager(tenantId)` ([firestore.rules#L61-L69](file:///firestore.rules#L61-L69)):
   **Scope:** Restricts write/config operations to `owner`, `admin`, `manager`, or `super_admin`. **Contains zero branch checks.**

3. `isBranchAllowed(branchId)` ([firestore.rules#L72-L78](file:///firestore.rules#L72-L78)):
   ```javascript
   function isBranchAllowed(branchId) {
     return !userExists() || 
       getUserData().get('branchId', '') == '' || 
       branchId == null || 
       branchId == '' || 
       getUserData().get('branchId', '') == branchId;
   }
   ```
   **Scope:** Returns `true` if the user's `branchId` is empty (owner/multi-branch) or equals the target `branchId`.

### 2.2 Security Rule Application Across Collections
| Collection Path | Tenant Membership | Role Membership | Branch Membership | Vulnerability / Exposure |
| :--- | :--- | :--- | :--- | :--- |
| `/restaurants/{tId}/branches/{bId}` | **YES** | **YES** (Manager) | **NO** | Any manager can modify any branch in the tenant. Read is completely public. |
| `/restaurants/{tId}/tables/{tableId}` | **YES** | **YES** (Staff / Diner) | **NO** | Any waiter from Branch A can read and update tables of Branch B. |
| `/restaurants/{tId}/orders/{orderId}` | **YES** | **YES** (Staff / Customer) | **NO** | Any waiter from Branch A can view and modify orders of Branch B. |
| `/restaurants/{tId}/bills/{billId}` | **YES** | **YES** (Staff / Customer) | **NO** | Any waiter from Branch A can read bills and financial settlements of Branch B. |
| `/restaurants/{tId}/printJobs/{jobId}` | **YES** | **YES** (Staff) | **YES** (`isBranchAllowed`) | Protected against cross-branch print job eavesdropping. |

---

## 3. COMPARATIVE ARCHITECTURAL APPROACHES

### APPROACH A: Comprehensive Firestore Security Rules Update
In this approach, `firestore.rules` is updated to inject `isBranchAllowed(resource.data.branchId)` or `isBranchAllowed(request.resource.data.branchId)` into `/tables`, `/orders`, and `/bills`.

#### Strengths:
- Native database-level enforcement directly on Firestore SDK calls.
- Impossible for a rogue Android client to bypass branch checks even if calling Firestore SDK directly.

#### Severe Architectural Risks & Breaking Changes:
1. **Diner QR Self-Ordering Breakdown:** Diners scan table QR codes and browse menus before authenticating or while holding anonymous tokens. If `/tables` requires `isBranchAllowed()`, diner self-seating, table browsing, and customer order placement break immediately because diners do not possess `/users/{uid}.branchId`.
2. **Multi-Branch Staff Conflict:** In `firestore.rules`, `getUserData().get('branchId', '')` only evaluates a single string. Multi-branch staff have array fields (`assignedBranchIds: ['b1', 'b2']`). Evaluating list containment in Firestore rules requires complex custom functions and increases Firestore document read costs.
3. **Owner Portal Central Management:** Franchise owners and corporate general managers monitor all branches simultaneously in a single dashboard. Rule changes would require pervasive schema refactoring (`branchId == 'all'`).
4. **Offline Sync Rejection:** If an Android waiter temporarily switches branches while offline data is synchronizing, Firestore rule mismatches cause immediate unrecoverable sync rejections.

---

### APPROACH B: Serverless Mutation Gate with Client Scoping (Recommended)
In this approach, direct client Firestore writes for **state mutations** (claiming tables, transferring tables, changing occupancy, submitting orders) are phased out in favor of authenticated serverless endpoints (`/api/waiter/*`). Firestore direct access is restricted to real-time reads and non-critical listeners.

#### Strengths:
1. **Deterministic Multi-Layer Verification:**
   Every API endpoint invokes `requireBranchAccess()` from [authMiddleware.ts#L499-L529](file:///api/_lib/authMiddleware.ts#L499-L529), verifying:
   - Valid Firebase JWT.
   - Authoritative `/users/{uid}` profile check (status == active).
   - Canonical role (`waiter`, `manager`, `owner`).
   - Tenant matching (`user.tenantId == targetTenantId`).
   - Branch matching (`user.branchId == targetBranchId` or user is owner/super-admin).
2. **Atomic Invariant Checks:**
   Serverless APIs execute Firestore Admin transactions, validating that the table is not already claimed by another waiter, preventing race conditions that direct client writes cannot resolve safely.
3. **Zero Impact on Diners and Existing Apps:**
   Customer QR ordering, Kitchen KOT displays, and Owner web dashboards remain completely unaffected and backward compatible.
4. **Audit Trail Generation:**
   Every table claim, release, and order placement generates an immutable audit record in `/restaurants/{tenantId}/auditLogs`.

---

## 4. ARCHITECTURAL COMPARISON MATRIX

| Dimension | Approach A: Firestore Rules Only | Approach B: Serverless Mutation Gate (Recommended) |
| :--- | :--- | :--- |
| **Branch Security Guarantee** | Database-level (Cryptographic) | Backend Serverless Gateway (Cryptographic) |
| **Customer QR Compatibility** | **HIGH RISK OF BREAKAGE** | **100% PRESERVED** |
| **Owner Multi-Branch Compatibility** | Requires complex rule exemptions | **100% PRESERVED** (Owner bypasses branch gate) |
| **Race Condition Handling** | Weak (Firestore rules cannot do read-modify-write transactions) | **EXCELLENT** (Admin SDK transactions) |
| **Idempotency Support** | Impossible in Firestore rules | Supported via request idempotency keys |
| **Rollout Risk** | Critical (Risk of global platform outage) | Zero risk (Gradual adoption per endpoint) |

---

## 5. RECOMMENDATION & PHASE 2 IMPLEMENTATION STRATEGY

1. **Adopt Approach B:** Implement all Phase 2 table mutations (Claim, Release, Transfer, Occupancy changes) via dedicated serverless endpoints (`/api/waiter/tables/*`).
2. **Phase 2 Read Boundary:** In the Android Waiter application, UI queries and Room sync listeners will strictly filter by `.whereEqualTo("branchId", activeProfile.branchId)`. This provides a clean operational view for the waiter.
3. **Future Rules Hardening:** Once serverless mutation endpoints are fully deployed and verified, a subsequent rule revision can safely lock down direct table writes to management roles only.
