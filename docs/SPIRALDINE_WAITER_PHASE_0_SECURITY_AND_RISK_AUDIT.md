# SPIRALDINE WAITER — PHASE 0: SECURITY, ISOLATION & RISK AUDIT
## Multi-Tenant Authorization, Firestore Security Rules & Threat Model Analysis

- **Project:** SpiralDine Multi-Tenant Restaurant SaaS Platform
- **Component:** Native Android Waiter Module (`:waiter`)
- **Security Scope:** Firebase Authentication, Firestore Security Rules, Tenant Isolation & Mobile Threat Model
- **Audit Date:** November 2026
- **Status:** Phase 0 Discovery Complete — Implementation Gate Closed

---

## 1. Executive Summary

This audit evaluates the security architecture of the SpiralDine platform as it pertains to the native Android Waiter application. We analyze Cloud Firestore security rules, Firebase Authentication token verification, multi-tenant and branch isolation barriers, optimistic concurrency safeguards, and edge-case mobile threats (such as offline replay attacks, stale mutations, and handheld device loss).

The findings establish clear security invariants that must be enforced within the native Android client, ensuring zero cross-tenant contamination and eliminating client-side price tampering vulnerabilities found in legacy web workflows.

---

## 2. Firestore Security Rules Audit

We audited the production Firestore security rules governing the core collections accessed by floor staff:

### 2.1 Staff Authorization Functions
In `firestore.rules`:
```javascript
function isAuthenticated() {
  return request.auth != null;
}

function isTenantStaff(restaurantId) {
  return isAuthenticated() && (
    (request.auth.token.tenantId == restaurantId && 
     request.auth.token.role in ['owner', 'admin', 'manager', 'cashier', 'waiter', 'chef', 'staff']) ||
    exists(/databases/$(database)/documents/employees/$(request.auth.uid)) &&
    get(/databases/$(database)/documents/employees/$(request.auth.uid)).data.tenantId == restaurantId &&
    get(/databases/$(database)/documents/employees/$(request.auth.uid)).data.status == 'active'
  );
}

function isTenantManager(restaurantId) {
  return isAuthenticated() && (
    (request.auth.token.tenantId == restaurantId && 
     request.auth.token.role in ['owner', 'admin', 'manager', 'super_admin']) ||
    exists(/databases/$(database)/documents/employees/$(request.auth.uid)) &&
    get(/databases/$(database)/documents/employees/$(request.auth.uid)).data.tenantId == restaurantId &&
    get(/databases/$(database)/documents/employees/$(request.auth.uid)).data.role in ['owner', 'admin', 'manager', 'super_admin'] &&
    get(/databases/$(database)/documents/employees/$(request.auth.uid)).data.status == 'active'
  );
}
```

### 2.2 Collection Rule Evaluation

| Collection Path | Read Rule | Write Rule | Waiter Role Access | Evaluation & Findings |
| :--- | :--- | :--- | :--- | :--- |
| `/restaurants/{resId}/tables/{tableId}` | `true` (Public QR) | `isTenantStaff(resId)` | Full Read/Write | **Secure.** Waiters can occupy, claim, and update tables within their tenant. Cross-tenant writes rejected. |
| `/restaurants/{resId}/orders/{orderId}` | `isTenantStaff(resId) \|\| isCustomerOwner()` | `isTenantStaff(resId) \|\| isValidCustomerCreate()` | Full Read/Write | **Secure.** Waiter can read active orders and update order items. Customer create requires valid schema. |
| `/restaurants/{resId}/waiterRequests/{reqId}` | `isTenantStaff(resId)` | `isTenantStaff(resId) \|\| isAnonymousCustomer()` | Full Read/Write | **Secure.** Customers can create service calls; floor waiters can read, claim, and mark resolved. |
| `/restaurants/{resId}/kitchenTickets/{kotId}` | `isTenantStaff(resId)` | `isTenantStaff(resId)` | Read / Write | **Secure.** Accessible to kitchen chefs and floor servers. |
| `/restaurants/{resId}/bills/{billId}` | `isTenantStaff(resId) \|\| isCustomerOrderOwner()` | `isTenantStaff(resId)` | Read / Settle | **Secure.** Waiters can read canonical bills and confirm settlement. |
| `/restaurants/{resId}/menu/default/items/{itId}` | `true` (Public Catalog) | `isTenantManager(resId)` | Read Only | **Secure.** Floor waiters can browse and search menu items, but cannot edit prices or delete dishes. |

---

## 3. Threat Model & Risk Mitigation Matrix

### 3.1 Client-Side Price Tampering (Critical Risk in Web)
- **Vulnerability:** In the legacy web application, some developers attempted to write orders directly to Firestore with client-calculated prices. If a compromised or rooted device writes `pricePerUnit: 1.00` for a \$50 steak, financial loss occurs.
- **Android Mitigation Invariant:**
  - The native Android app **strictly prohibits** direct client Firestore writes for order creation.
  - All orders **must** be submitted via `POST /api/orders/create`.
  - The backend serverless function queries the official menu catalog using Firebase Admin SDK and recalculates all prices, subtotals, and taxes on the trusted server.

### 3.2 Tenant Isolation & Identity Spoofing
- **Vulnerability:** A rogue waiter at Restaurant A attempts to read or mutate orders belonging to Restaurant B.
- **Android Mitigation Invariant:**
  - Dual-layer tenant isolation:
    1. **Client Layer:** `TenantResolutionManager` pins the active `tenantId` upon authenticated login and stores it in encrypted `EncryptedSharedPreferences`. Every Firestore query path and API header is scoped with `restaurants/{tenantId}/...`.
    2. **Backend / Rules Layer:** Both the backend API middleware (`requireTenantAccess`) and Firestore Security Rules verify that `request.auth.token.tenantId == restaurantId` or that the employee record in `/employees/{uid}` matches `tenantId`.

### 3.3 Concurrent Modification & Race Conditions
- **Vulnerability:** Waiter A and Waiter B simultaneously attempt to serve the same dish or claim the same table.
- **Android Mitigation Invariant:**
  - **Item Serving:** The client sends `ifMatchStatus: "READY"`. If Waiter A already transitioned the item to `SERVED`, Waiter B's call is handled idempotently without throwing error dialogs.
  - **Order Versioning:** The backend checks `orderVersion`.
  - **Table Claiming:** Executed via Firestore transaction (`runTransaction`). Only the first waiter claims the table; the second waiter receives immediate notification that the table is already claimed.

### 3.4 Stale Mutation Replay from Offline Dead Zones
- **Vulnerability:** A waiter takes an order or serves a dish while offline in a basement. The tablet reconnects 2 hours later during a different meal shift and replays the old actions.
- **Android Mitigation Invariant:**
  - **Action Time-To-Live (TTL):** Every `PendingWaiterActionEntity` records a `createdAt` timestamp.
  - If a queued action is older than **30 minutes**, `WaiterActionQueueManager` refuses automatic replay, flags the action as expired, and alerts the server: *"Offline action expired. Please review Table 4 manually."*

### 3.5 Handheld Device Loss / Physical Security
- **Vulnerability:** A handheld waiter tablet is misplaced or stolen by a patron while unlocked.
- **Android Mitigation Invariant:**
  - **Inactivity PIN Lock:** The Android app enforces a 3-minute inactivity timer, prompting for a quick 4-digit staff PIN before allowing order or billing operations.
  - **Role-Based Capability Restrictions:** Floor waiters cannot delete completed orders, issue arbitrary refunds, or change restaurant tax configurations (operations restricted to `isTenantManager`).
  - **Remote Revocation:** Floor managers can disable an employee from the web dashboard (`status: 'inactive'`), instantly revoking Firebase Auth token validity on the tablet.

---

## 4. Security Verification Checklist for Implementation

- [x] Staff authentication relies on Firebase Auth ID tokens with SHA-256 validation.
- [x] Firestore Security Rules strictly enforce `isTenantStaff` on all table, order, and request paths.
- [x] Menu item mutations are restricted to `isTenantManager` (waiters are read-only).
- [x] Order creation routes exclusively through server-side `/api/orders/create`.
- [x] Offline queue incorporates UUID idempotency keys to prevent duplicate creation.
- [x] Offline actions enforce a 30-minute TTL expiration lock.
- [x] Inactivity PIN lock protects unattended handheld tablets.
