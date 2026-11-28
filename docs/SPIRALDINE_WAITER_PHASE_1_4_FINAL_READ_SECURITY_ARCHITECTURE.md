# SPIRALDINE WAITER — PHASE 1.4: FINAL READ SECURITY ARCHITECTURE & BOUNDARY SPECIFICATION

**Target Module:** `:waiter` (`com.spiraldine.waiter`)  
**Scope:** Table Read Security, PII Leakage Elimination, Cross-App Impact Analysis, Definitive Architecture Decision  
**Status:** Audit & Architecture Specification (Zero Production Rules Modified)  

---

## 1. MANDATORY SECURITY INVARIANT & CRITICAL CORRECTION

In Phase 1.3, an operational compromise was proposed: allowing the native Android Waiter app to establish direct Firestore snapshot listeners on `/restaurants/{tenantId}/tables` with client-side query filtering (`.whereEqualTo("branchId", branchId)`), relying on UI-layer suppression of customer phone numbers and financial totals.

**THIS PROPOSAL IS FORMALLY REJECTED AS DANGEROUS AND INSECURE.**

### The Non-Negotiable Invariant
> **A client listener must never receive sensitive fields over the wire merely because the Android UI layer promises not to display them.**  
> Client-side query filtering and UI field suppression are purely visual formatting choices, NOT security boundaries. If a Firestore collection contains sensitive diner PII or financial order totals and is readable via `allow read: if true;`, establishing direct Android client listeners to that collection sends unencrypted customer phone numbers and revenue figures into the mobile device's SQLite cache and memory space.

Therefore, **direct Android Firestore listeners on the existing `/restaurants/{tenantId}/tables` collection MUST NOT BE APPROVED for the Waiter application**.

---

## 2. FORENSIC VERIFICATION OF CURRENT REPOSITORY STATE

### 2.1 Verified Implementation Facts
1. **Public Read Rule:** In [firestore.rules#L541-L543](file:///firestore.rules#L541-L543):
   ```javascript
   match /tables/{tableId} {
     allow read: if true;
     allow create, delete: if isTenantManager(tenantId);
     allow update: if isTenantStaff(tenantId) || ( ... );
   }
   ```
   **Fact:** Any anonymous or authenticated network request to Firestore can read all table documents in any tenant.
2. **PII and Revenue Embedded in Table Documents:** In [src/shared/domain/tables/types.ts#L15-L57](file:///src/shared/domain/tables/types.ts#L15-L57):
   ```typescript
   export interface ITable {
     id: string;
     tenantId: string;
     branchId?: string;
     tableNumber: string;
     status: TTableStatus | string;
     customerName?: string;
     customerPhone?: string;      // SENSITIVE PII
     activeOrderId?: string;      // SENSITIVE ORDER REF
     currentOrderTotal?: number;  // SENSITIVE FINANCIAL PREVIEW
     assignedWaiterId?: string;
     assignedWaiterName?: string;
     guestsCount?: number;
     seatingTime?: string;
   }
   ```
   **Fact:** The web Owner and Waiter portals directly persist diner telephone numbers and active order totals into the root of each table document during walk-in seating and ordering.
3. **Dining Sessions Collection:** In [src/shared/utils/diningSession.ts#L4-L27](file:///src/shared/utils/diningSession.ts#L4-L27) and [firestore.rules#L713-L732](file:///firestore.rules#L713-L732):
   ```javascript
   match /diningSessions/{sessionId} {
     allow read: if true;
     ...
   }
   ```
   **Fact:** Dining sessions also permit public reads and replicate customer names, phone numbers, and order references.

---

## 3. COMPARATIVE EVALUATION OF THREE READ ARCHITECTURES

### Architecture A: Backend-Only Branch-Authorized Table Reads (`GET /api/waiter/tables`)
The Android Waiter app issues authenticated HTTP GET requests with Bearer tokens to a dedicated serverless endpoint.
- **Mechanism:** The backend invokes `requireActiveWaiterContext()`, verifies active `/users/{uid}` status, checks tenant and branch alignment, queries Firestore using the Admin SDK, strips diner PII if unauthorized, and returns branch-isolated tables.
- **Real-Time Sync:** Handled via polling (5s-10s interval), Server-Sent Events (SSE), or manual swipe-to-refresh.

### Architecture B: Separate Structural Table Documents & Sensitive Operational Documents
Split table data into two distinct Firestore entities:
1. `restaurants/{tenantId}/tables/{tableId}` (STRUCTURAL ONLY): `id`, `tableNumber`, `seatingCapacity`, `floor`, `section`, `qrCodeUrl`, `status` (`Available`/`Occupied`/`Cleaning`). **Zero customer PII or financial fields.**
2. `restaurants/{tenantId}/tables/{tableId}/activeSession/current` (OPERATIONAL & SENSITIVE): `customerName`, `customerPhone`, `activeOrderId`, `currentOrderTotal`, `assignedWaiterId`. Gated by strict security rules: `allow read: if isTenantStaff(tenantId) && isBranchAllowed(resource.data.branchId);`.

### Architecture C: Existing Table Documents with Direct Branch-Filtered Firestore Listeners
Android app connects directly to `/restaurants/{tenantId}/tables` with `.whereEqualTo("branchId", activeBranchId)`.
- **Verdict:** **REJECTED.** Violates the mandatory security invariant because sensitive PII is transmitted over the wire from a publicly readable collection.

---

## 4. TEN-DIMENSION COMPARATIVE EVALUATION MATRIX

| Evaluation Dimension | Architecture A: Backend-Only Read API | Architecture B: Split Structural vs. Operational | Architecture C: Direct Firestore Listener (REJECTED) |
| :--- | :--- | :--- | :--- |
| **1. Authorization Enforcement** | **100% Cryptographic Server-Side** | Database Rule-Level via Security Rules | **ZERO** (Client-side filtering only) |
| **2. Cross-Branch Data Leakage** | **IMPOSSIBLE** (Backend returns only caller's branch) | **BLOCKED** by subcollection rules | **HIGH RISK** (Attacker queries collection unconstrained) |
| **3. Customer QR Ordering** | **100% COMPATIBLE** (QR app reads existing Firestore) | **COMPATIBLE** (Diners read structural table doc) | COMPATIBLE |
| **4. Owner Portal Compatibility** | **100% COMPATIBLE** (Web app unaltered) | Requires web app schema refactoring | COMPATIBLE |
| **5. Kitchen Compatibility** | **100% COMPATIBLE** (Kitchen uses KOTs/printJobs) | COMPATIBLE | COMPATIBLE |
| **6. Real-Time Synchronization** | Polling / SSE required (sub-second latency requires backend connection) | **NATIVE SUB-SECOND** (Firestore snapshot listeners) | NATIVE SUB-SECOND |
| **7. Customer PII Exposure** | **ZERO OVER-THE-WIRE LEAKAGE** | **SECURED** inside protected subcollection | **CRITICAL LEAKAGE** (Phone/Name sent over wire) |
| **8. Financial Info Exposure** | **ZERO OVER-THE-WIRE LEAKAGE** | **SECURED** inside protected subcollection | **CRITICAL LEAKAGE** (Order totals sent over wire) |
| **9. Migration Complexity** | **LOW** (Implement 1 backend API endpoint; no database migration) | **HIGH** (Schema migration across Web POS, Customer app, Firestore) | ZERO |
| **10. Backward Compatibility** | **100% PRESERVED** across all existing apps | **BREAKING** without coordinated multi-app release | 100% PRESERVED |

---

## 5. THE CORRECTED READ ARCHITECTURE FOR SPIRALDINE WAITER

To guarantee immediate security for Phase 2 without breaking existing production apps, SpiralDine adopts **Architecture A (Backend-Only Branch-Authorized Table Reads)** for the Android Waiter module, with a staged migration roadmap toward **Architecture B**.

```mermaid
graph TD
    WaiterApp["Android Waiter App (:waiter)"] -->|GET /api/waiter/tables<br/>Authorization: Bearer <token>| BackendAPI["Vercel Serverless: api/waiter/tables.ts"]
    BackendAPI -->|requireActiveWaiterContext()| AuthCheck{"Active Waiter<br/>& Branch Match?"}
    AuthCheck -->|No| Reject["403 Forbidden"]
    AuthCheck -->|Yes| AdminDB["Firebase Admin Firestore<br/>(Bypasses public rules safely)"]
    AdminDB -->|Fetch tables WHERE branchId == user.branchId| Scrubber["Sanitize / Scrub Unassigned PII"]
    Scrubber -->|JSON Response (Branch Tables Only)| WaiterApp
    WaiterApp -->|Upsert| RoomDB["Local Encrypted Room Cache"]
```

### 5.1 Structural Data Contract (Received by Waiter App)
```json
{
  "id": "TBL-01",
  "tableNumber": "1",
  "tenantId": "rest_001",
  "branchId": "branch_downtown",
  "floor": "Ground Floor",
  "section": "Main Dining",
  "seatingCapacity": 4,
  "status": "Occupied",
  "subStatus": "dining",
  "assignedWaiterId": "waiter_123",
  "assignedWaiterName": "Alice",
  "guestsCount": 3,
  "seatingTime": 1732001000000,
  "hasActiveOrder": true
}
```
*Note: Customer phone numbers and financial order totals are excluded from the general floor grid payload.*

### 5.2 Sensitive Operational Data Contract (`GET /api/waiter/tables/{id}/details`)
When a waiter taps a table to inspect seated diners:
```json
{
  "tableId": "TBL-01",
  "customerName": "Rahul S.",
  "customerPhone": "+91 98765 43210",
  "activeOrderId": "ORD-9912",
  "currentOrderTotal": 1450.00,
  "seatingTime": 1732001000000,
  "assignedWaiterId": "waiter_123",
  "assignedWaiterName": "Alice"
}
```
*Only returned if the caller's verified `branchId` matches `table.branchId`.*

---

## 6. EXPLICIT AUDIT CLASSIFICATION

- **Verified Existing Implementation:** `firestore.rules` allows public reads on `/tables`; tables contain customer phone numbers and order totals; client-side `.whereEqualTo("branchId", ...)` does not prevent data eavesdropping.
- **Proposed Architecture:** Native Waiter app reads table data **exclusively through `GET /api/waiter/tables`** backed by `requireActiveWaiterContext()`. Direct Firestore listeners to `/tables` are **PROHIBITED** in `:waiter`.
- **Unresolved Questions:** Whether the web Owner portal should eventually migrate to Architecture B to eliminate public table reads entirely.
- **Security Limitations:** Polling introduces a 5-second latency compared to direct WebSockets; SSE or WebSocket gateway required for true sub-second push in a later phase.
- **Required Implementation Work:** Implement `GET /api/waiter/tables` and `GET /api/waiter/tables/[id]/details` in `api/waiter/` before enabling table browsing in the Android app.
