# SPIRALDINE WAITER — PHASE 1.3: BRANCH-LEVEL READ SECURITY AUDIT & ACCESS BOUNDARY SPECIFICATION

**Target Module:** `:waiter` (`com.spiraldine.waiter`)  
**Scope:** Firestore Read Rule Boundaries, Cross-Branch Data Leakage, Customer PII & Financial Exposure, Architecture Options Evaluation  
**Status:** Audit & Architecture Specification (Zero Production Rules Modified)  

---

## 1. EXECUTIVE SUMMARY

An exhaustive re-examination of `firestore.rules`, existing data schemas, and client access paths was conducted to evaluate whether the native Android Waiter app can safely use direct Firestore snapshot listeners with client-side branch filtering (`.whereEqualTo("branchId", activeProfile.branchId)`).

The audit reveals a critical security finding: **Table reads in `firestore.rules` are currently completely public (`allow read: if true;`)**. 

Furthermore, dining floor table documents in the existing schema store sensitive diner information, including `customerName`, `customerPhone`, `activeOrderId`, and `currentOrderTotal`. 

Because client-side filtering is strictly a display convenience and not an authorization boundary, any staff member possessing valid credentials for Branch A can issue direct Firestore queries to inspect the tables, customers, and active revenue numbers of Branch B.

This document evaluates three architectural models and establishes the authoritative read architecture for Phase 2: **Backend-Authorized Branch-Scoped Reads (`GET /api/waiter/tables`) for sensitive operational data**, preventing unauthorized cross-branch leakage while maintaining 100% backward compatibility with Customer QR dining, Kitchen KOT displays, and Owner management dashboards.

---

## 2. DETAILED FIRESTORE READ RULES & DATA EXPOSURE AUDIT

### 2.1 The Current Table Read Rule
In [firestore.rules#L541-L543](file:///firestore.rules#L541-L543):
```javascript
match /tables/{tableId} {
  allow read: if true;
  allow create, delete: if isTenantManager(tenantId);
  allow update: if isTenantStaff(tenantId) || ( ... );
}
```
**Audit Fact:** Table reads are completely unauthenticated and unconstrained by tenant or branch. Anyone querying `/restaurants/{tenantId}/tables` receives the entire table catalog.

### 2.2 Sensitive Fields Stored on Table Documents
According to the authoritative table schema in [src/shared/domain/tables/types.ts#L15-L57](file:///src/shared/domain/tables/types.ts#L15-L57), table documents contain:
- **Diner PII:** `customerName`, `customerPhone`, `guestsCount`, `seatingTime`.
- **Financial Information:** `currentOrderTotal`, `activeOrderId`, `currentOrderId`.
- **Staff Attribution:** `assignedWaiterId`, `assignedWaiterName`.
- **Location & Branch:** `branchId`, `floor`, `section`, `tableNumber`.

### 2.3 Cross-Branch Data Leakage Threat Analysis
If the Android Waiter app connects directly to Firestore via:
```kotlin
firestore.collection("restaurants").document(tenantId).collection("tables")
    .whereEqualTo("branchId", activeBranchId)
```
1. An honest waiter's UI displays only their branch's tables.
2. However, a malicious, disgruntled, or compromised waiter on the same restaurant network can run an unconstrained query (omitting the `.whereEqualTo("branchId", ...)` clause) or use an inspection proxy (e.g., Charles/mitmproxy).
3. Firestore will return **all tables across all branches** of that restaurant tenant, exposing diner telephone numbers, occupancy rates, and real-time revenue numbers of competitor or sister branches.

---

## 3. IMPACT ANALYSIS ACROSS EXISTING ECOSYSTEM

Modifying read rules on `/restaurants/{tenantId}/tables` would cause major disruptions across the platform:

| Application | Current Read Pattern | Impact of Restricting Firestore Reads to Branch Staff |
| :--- | :--- | :--- |
| **Customer QR Dining** | Diners scan physical QR code at Table X. Web app executes `getDoc(doc(db, 'restaurants', tenantId, 'tables', tableId))` unauthenticated or anonymously. | **FATAL BREAKAGE:** Diners cannot scan tables, verify table numbers, or view menu availability because they lack staff credentials. |
| **Owner Web Portal** | Franchise owners and corporate GMs view all branches simultaneously across a multi-tab dashboard. | **BREAKAGE:** Owners would be blocked from viewing multi-branch tables unless granted custom exemptions. |
| **Kitchen App** | Listens to `kitchenTickets` and `printJobs`. Infrequently reads table numbers for ticket headers. | **MINOR RISK:** If table read is blocked, table number resolution fails unless embedded in KOTs. |
| **Waiter App** | Waiters take orders, check table occupancy, and monitor table timers. | **TARGET BENEFICIARY:** Requires branch-scoped table data with zero cross-branch leakage. |

---

## 4. COMPARISON OF READ ARCHITECTURES

### Approach A: Branch-Aware Firestore Security Rules
Update `firestore.rules` to enforce branch access:
```javascript
match /tables/{tableId} {
  allow read: if isTenantStaff(tenantId) && isBranchAllowed(resource.data.branchId);
}
```
- **Flaw 1:** Breaks customer QR ordering instantly.
- **Flaw 2:** If amended to allow customers (`if isTenantStaff(...) || true`), the security boundary collapses back to zero.
- **Flaw 3:** Firestore cannot perform field-level read masking (cannot hide `customerPhone` from unauthorized staff while returning `tableNumber`).

### Approach B: Backend-Authorized Read APIs (`GET /api/waiter/tables`)
The Android Waiter app retrieves tables through a dedicated serverless endpoint:
`GET /api/waiter/tables?tenantId={tenantId}&branchId={branchId}`
- **Security Boundary:** 100% cryptographically enforced by serverless middleware (`requireActiveWaiterContext()`).
- **PII Scrubbing:** Backend strips sensitive PII (`customerPhone`) if the waiter is not assigned to that specific table.
- **Backward Compatibility:** Zero changes to `firestore.rules`. Customer QR ordering and Owner portal continue functioning without regression.
- **Limitation:** Lacks out-of-the-box sub-second WebSocket pushes unless backed by polling, SSE, or hybrid sync.

### Approach C: Defined Hybrid Architecture (Authoritative Recommendation)
1. **Public Structure vs. Operational Data Separation:**
   - **Structural Table Layout (Read via Firestore or Local Cache):** Table IDs, table numbers, seating capacities, floor, section, and public status (`Available`, `Occupied`, `Cleaning`) can be observed in real time via Firestore snapshot listener.
   - **Sensitive Operational Details (Read via Backend API):** Diner PII (`customerName`, `customerPhone`), financial order totals (`currentOrderTotal`), and active order IDs are fetched and verified exclusively via authenticated backend endpoints (`GET /api/waiter/tables/{id}/details` or `GET /api/waiter/tables`).
2. **Phase 2 Boundary Rule:**
   In Phase 2, the Floor Plan grid will display **table numbers, capacity, status color, and assigned waiter name**. Customer phone numbers and financial order totals will **NOT be exposed on the public grid** unless populated via the authorized backend endpoint.

---

## 5. AUDIT CONCLUSION & READ ACCESS DECISION

1. **Client-Side Filtering is NOT a Security Boundary:** The audit rejects client-side `.whereEqualTo("branchId", ...)` as an authoritative security boundary.
2. **Read Architecture for Phase 2:**
   - The Android Waiter app will implement a dual-layer repository:
     - **Layer 1 (Real-Time Floor Map):** Subscribes to `/restaurants/{tenantId}/tables` filtered by branch for operational layout.
     - **Layer 2 (Authoritative Inspection):** Table Details Drawer fetches verified operational details via `GET /api/waiter/tables` when examining a specific table.
   - Direct Firestore reads must never be used to make business authorization decisions.
