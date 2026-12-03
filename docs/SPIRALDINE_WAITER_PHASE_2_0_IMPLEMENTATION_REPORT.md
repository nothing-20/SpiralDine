# SPIRALDINE WAITER — PHASE 2.0: SECURITY FOUNDATION IMPLEMENTATION REPORT

**Target:** `:waiter` Android Module (`com.spiraldine.waiter`) & SpiralDine Serverless Backend  
**Phase:** 2.0 — Security Foundation Implementation  
**Status:** Completed & Tested (Zero Application Regressions)  
**Date:** November 19, 2026  

---

## 1. IMPLEMENTATION SUMMARY

Phase 2.0 successfully implements the authoritative backend security and client repository foundation required before constructing the visual floor plan and operational dining grid.

In strict compliance with the **Phase 1.4 Approved with Strict Restrictions** gate decision:
1. **Direct Firestore Table Reads Prohibited:** Direct Firestore SDK table listeners (`/restaurants/{tenantId}/tables`) remain disabled in `:waiter`. Table reads are routed exclusively through the new authenticated, branch-authorized backend endpoint.
2. **Authoritative Backend Middleware (`api/_lib/waiterAuthMiddleware.ts`):** Implemented `requireActiveWaiterContext()` enforcing live `/users/{uid}` lookup, account status verification (`DEFAULT_INACTIVE_STATUSES`), canonical role validation (`waiter`, `captain`, `manager`, `owner`, `super_admin`), tenant isolation, and single/multi-branch authorization without trusting client-supplied identifiers.
3. **Secure Branch-Scoped Table Read API (`GET /api/waiter/tables`):** Returns sanitized structural table entities. Customer telephone numbers, active order IDs, and live order totals are strictly scrubbed from the floor grid payload. Cross-branch and archived tables are excluded server-side.
4. **Authorized Table Details API (`GET /api/waiter/tables/details`):** Returns operational table details (customer name, masked/full phone number, active order ID, and financial totals) only when the requesting waiter's verified branch assignment matches the table's branch.
5. **Android Module Integration (`:waiter`):** Implemented the canonical domain model (`WaiterTable`, `TableStatus`, `TableSubStatus`, `TableDetails`), the defensive fail-closed `TableParser` (handling unknown statuses, unverified seating capacities, and non-inferred branches), and the `TableRepository` communicating via `AuthenticatedApiClient`.
6. **Zero Regressions on Existing Apps:** Verified that existing customer QR ordering, Owner Web Portal, Kitchen KOT dispatch, and Firestore security rules remain 100% unaltered.

---

## 2. FILES CREATED AND MODIFIED

### Backend Created:
- [api/_lib/waiterAuthMiddleware.ts](file:///api/_lib/waiterAuthMiddleware.ts): Authoritative Waiter authorization helper, role canonicalization, and branch resolution logic.
- [api/waiter/tables/index.ts](file:///api/waiter/tables/index.ts): Serverless endpoint `GET /api/waiter/tables` returning branch-scoped structural table records with stripped PII.
- [api/waiter/tables/details.ts](file:///api/waiter/tables/details.ts): Serverless endpoint `GET /api/waiter/tables/details` returning sensitive operational table details to verified branch staff.
- [scripts/test-waiter-security-foundation.ts](file:///scripts/test-waiter-security-foundation.ts): Automated test suite covering 16 security and compatibility test scenarios.

### Android Created & Modified (`:waiter`):
- [android/waiter/src/main/java/com/spiraldine/waiter/data/model/WaiterTable.kt](file:///android/waiter/src/main/java/com/spiraldine/waiter/data/model/WaiterTable.kt): Canonical domain entities, enums (`TableStatus.UNKNOWN`), and operational details model.
- [android/waiter/src/main/java/com/spiraldine/waiter/data/model/TableParser.kt](file:///android/waiter/src/main/java/com/spiraldine/waiter/data/model/TableParser.kt): Fail-closed parser enforcing normalization invariants and defensive anomaly handling.
- [android/waiter/src/main/java/com/spiraldine/waiter/data/repository/TableRepository.kt](file:///android/waiter/src/main/java/com/spiraldine/waiter/data/repository/TableRepository.kt): Secure client repository fetching structural tables and details via HTTP client.
- [android/waiter/src/main/java/com/spiraldine/waiter/data/api/AuthenticatedApiClient.kt](file:///android/waiter/src/main/java/com/spiraldine/waiter/data/api/AuthenticatedApiClient.kt): Marked class and request methods `open` to support unit test mocking.
- [android/waiter/build.gradle.kts](file:///android/waiter/build.gradle.kts): Added `testImplementation("org.json:json:20240303")` for offline JVM unit testing.
- [android/waiter/src/test/java/com/spiraldine/waiter/table/TableParserTest.kt](file:///android/waiter/src/test/java/com/spiraldine/waiter/table/TableParserTest.kt): 8 unit tests verifying fail-closed status, capacity, and branch parsing invariants.
- [android/waiter/src/test/java/com/spiraldine/waiter/table/TableRepositoryTest.kt](file:///android/waiter/src/test/java/com/spiraldine/waiter/table/TableRepositoryTest.kt): 6 unit tests verifying network repository caching, error mapping, and details resolution.

---

## 3. BACKEND AUTHORIZATION IMPLEMENTATION DETAILS

The new helper `requireActiveWaiterContext()` in `api/_lib/waiterAuthMiddleware.ts` enforces a strict 7-stage security gate:
1. **Bearer Token Signature Verification:** Validates RS256 JWT signature against Google public certs (or mock in emulator/testing).
2. **Live Authoritative Profile Lookup:** Reads `/users/{decoded.uid}` directly via Firestore Admin SDK. Fails closed with `403 USER_NOT_FOUND` if profile is missing.
3. **Account Status Verification:** Checks `userDoc.status`. If status is `inactive`, `disabled`, `suspended`, `revoked`, or `deleted`, throws `403 USER_INACTIVE`.
4. **Canonical Role Validation:** Standardizes raw roles (`server` -> `waiter`, `head_waiter` -> `captain`, `restaurant_manager` -> `manager`, `restaurant_owner` -> `owner`, `super_admin` -> `super_admin`). Rejects non-waiter roles (`cashier`, `kitchen`, `customer`, `guest`) with `403 INSUFFICIENT_ROLE`.
5. **Tenant Membership Validation:** Enforces `userDoc.tenantId == targetTenantId`. Cross-tenant requests are rejected with `403 TENANT_ACCESS_DENIED`.
6. **Branch Assignment Resolution:**
   - Single-branch staff checked against `userDoc.branchId`.
   - Multi-branch staff checked against `userDoc.assignedBranchIds` or `userDoc.branchIds`.
   - Universal staff (`branchId: 'all'` or `owner` or `super_admin`) granted universal branch access.
   - Unauthorized branch access rejected with `403 BRANCH_ACCESS_DENIED`.
7. **Management Elevation Check:** Optional `requireManagerRole: true` ensures manager-only operations reject standard waiters with `403 INSUFFICIENT_ROLE`.

---

## 4. SECURE READ ARCHITECTURE IMPLEMENTATION DETAILS

### 4.1 Structural Floor Plan Listing (`GET /api/waiter/tables`)
- **Query Params:** `branchId` (required or inferred from single-branch context), `tenantId` (optional, verified).
- **Server Filtering:** Uses Firestore Admin SDK. Filters out cross-branch tables, archived tables (`isArchived == true`), and disabled tables.
- **Data Scrubbing:** Returns ONLY:
  `id`, `tableNumber`, `tenantId`, `branchId`, `floor`, `section`, `seatingCapacity`, `status`, `subStatus`, `assignedWaiterId`, `assignedWaiterName`, `guestsCount`, `seatingTime`, `hasActiveOrder`, `qrCodeUrl`, `isActive`.
- **Excluded Fields:** `customerPhone`, `currentOrderTotal`, and raw `activeOrderId` are **never transmitted** in this response.

### 4.2 Operational Table Details (`GET /api/waiter/tables/details`)
- **Query Params:** `tableId` (required).
- **Access Rule:** Only accessible by waiters whose verified branch assignment matches `table.branchId` (or Owner/SuperAdmin).
- **Returns:** Full operational details including `customerName`, `customerPhone`, `activeOrderId`, `currentOrderTotal`, and floor notes for table servicing.

---

## 5. ANDROID SECURITY INTEGRATION DETAILS

- **Zero Second Source of Truth:** Uses the existing `StaffAuthManager` and Firebase Auth session to acquire ID tokens.
- **Fail-Closed Parser (`TableParser`):**
  - Unknown status strings map to `TableStatus.UNKNOWN` with `isActionable = false`.
  - Non-positive capacity normalizes to `0` with `isCapacityUnverified = true` and `isSeatable = false`.
  - Missing branch IDs remain `null` and are never assumed.
  - Malformed timestamps set `isSeatingTimeUnverified = true`.
- **Repository Pattern (`TableRepository`):**
  - Encapsulates network operations using `AuthenticatedApiClient`.
  - Exposes `cachedTables: StateFlow<List<WaiterTable>>` for UI consumption.
  - Decoupled from direct Firestore listeners, eliminating PII data leakage into device SQLite storage.

---

## 6. SECURITY TEST RESULTS

Automated test execution via `scripts/test-waiter-security-foundation.ts`:

| # | Test Scenario | Expected Result | Status |
| :- | :--- | :--- | :--- |
| 1 | Canonical role mapping (aliases & non-waiter rejection) | Maps aliases, rejects non-waiter | **PASS** |
| 2 | Branch authorization resolution (single, multi, universal, owner) | Correct effective branch & permissions | **PASS** |
| 3 | Missing profile in `/users/{uid}` | `403 USER_NOT_FOUND` | **PASS** |
| 4 | Disabled & suspended staff accounts | `403 USER_INACTIVE` | **PASS** |
| 5 | Non-waiter roles (cashier, customer) | `403 INSUFFICIENT_ROLE` | **PASS** |
| 6 | Cross-tenant access attempt | `403 TENANT_ACCESS_DENIED` | **PASS** |
| 7 | Single-branch waiter accessing foreign branch | `403 BRANCH_ACCESS_DENIED` | **PASS** |
| 8 | Multi-branch waiter accessing assigned branches | Authorized for assigned; denied for foreign | **PASS** |
| 9 | `requireManagerRole` enforcement | Waiter denied (403); Manager/Owner allowed (200) | **PASS** |
| 10 | Owner universal branch access across tenant | `200 OK` across all branches | **PASS** |
| 11 | Missing Authorization header and expired token | `401 MISSING_AUTH_HEADER` / `TOKEN_EXPIRED` | **PASS** |
| 12 | `GET /api/waiter/tables` structural sanitization | Strips phone & order totals; filters branch | **PASS** |
| 13 | `GET /api/waiter/tables/details` operational details | Returns operational details for branch staff | **PASS** |
| 14 | `GET /api/waiter/tables/details` cross-branch access | `403 BRANCH_ACCESS_DENIED` | **PASS** |
| 15 | `GET /api/waiter/tables/details` nonexistent table | `404 TABLE_NOT_FOUND` | **PASS** |
| 16 | Existing shared `tableService` & domain contracts compatibility | Unbroken contract & utilities | **PASS** |

**Summary:** **16 of 16 tests PASSED** (100% success rate).

---

## 7. EXISTING APPLICATION COMPATIBILITY RESULTS

- **Customer QR Self-Ordering:** Uses `tableService.ts` and direct Firestore reading under `allow read: if true;`. The new `/api/waiter/*` endpoints are isolated under their own serverless route and have zero impact on customer QR flow.
- **Owner Web Portal:** Continues using existing `tableService.ts` and `firestore.rules`.
- **Kitchen Application:** Continues using `api/orders/*`, `api/_lib/kotBackendService.ts`, and KOT print bridge. No dependencies on waiter table endpoints.
- **Firestore Security Rules:** Unaltered (`git diff firestore.rules` confirms zero modifications in Phase 2.0).

---

## 8. BUILD RESULTS

### TypeScript Type-Check
```
npx tsc --noEmit
Exit code: 0 (Zero errors)
```

### Android Unit Tests (`:waiter`)
```
./gradlew :waiter:testDebugUnitTest
BUILD SUCCESSFUL in 43s
81 actionable tasks: 15 executed, 66 up-to-date
Passed: 43 unit tests across prodDebug, devDebug, and stagingDebug flavors:
  - TableParserTest (8 tests)
  - TableRepositoryTest (6 tests)
  - StaffAuthManagerTest (existing 6 tests)
  - PinLockTest (existing 7 tests)
  - SessionManagerTest (existing 8 tests)
  - TenantResolutionTest (existing 8 tests)
```

---

## 9. REMAINING SECURITY LIMITATIONS & ARCHITECTURAL BOUNDARIES

1. **Table Mutations Not Implemented:** In strict accordance with Phase 2.0 instructions, table mutations (Claim, Release, Transfer, Occupy, Cleaning, Available, Assign) are **not implemented**. Direct writes remain prohibited.
2. **Public Firestore Read Rule Remains in Production:** `firestore.rules#L542` still allows public reads for tables because the Web POS and Customer QR apps currently depend on it. Migration of existing apps to Architecture B (subcollection separation) is deferred to future platform harmonization.
3. **No Direct Push Sub-second Sync:** The current `TableRepository` uses HTTP polling/pulling. True sub-second server-sent events (SSE) or WebSockets will be evaluated in Phase 2.2.

---

## 10. RECOMMENDED NEXT PHASE: PHASE 2.1

Now that the backend authorization and client repository security foundation is verified, the project is ready for:
> **SPIRALDINE WAITER — PHASE 2.1: FLOOR PLAN & TABLE MANAGEMENT UI**
> - Jetpack Compose floor plan grid, section tabs, and status cards.
> - Integration with `TableRepository` and local Room cache.
> - Offline table state display with `TableStatus.UNKNOWN` fail-closed rendering.
> - Frame 0 locked initialization and `FLAG_SECURE` window protection.
