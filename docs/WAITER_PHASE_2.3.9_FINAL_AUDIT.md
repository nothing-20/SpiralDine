# SPIRALDINE WAITER — PHASE 2.3.9 FINAL AUDIT REPORT
## Security, Architecture, Integration, and Concurrency Audit of Table Mutation System

**Target Module:** `:waiter` (`com.spiraldine.waiter`), `api/waiter/tables/*`, `api/_lib/*`  
**Phase:** 2.3.9 (Final Audit & Pre-Phase 2.4 Verification)  
**Audit Type:** Comprehensive READ-ONLY Security, Architecture, Concurrency, and Integration Audit  
**Date:** 2026-11-19  
**Final Readiness Decision:** **APPROVED WITH RESTRICTIONS**  

---

## 1. Executive Summary

A comprehensive, read-only security, architecture, integration, and testing audit was performed across the SpiralDine Waiter table mutation system (Phases 2.3.1 through 2.3.8).

The mutation system establishes a secure foundation:
- **Zero Direct Firestore Writes from Mobile:** Mobile clients communicate strictly via Bearer-authenticated Vercel serverless functions.
- **Optimistic Concurrency Control (OCC):** Monotonic integer versioning (`version`) is verified inside Firestore transactions to eliminate race conditions and lost updates.
- **Atomic Operations:** Table updates, audit logs, and idempotency records are committed atomically within single transactions.
- **Fail-Closed Mobile UI:** When profile verification is degraded (offline/network failure), mutation action buttons are disabled.
- **Test Evidence:** 16 of 16 backend mutation tests passed; 16 of 16 backend security foundation tests passed; zero TypeScript compiler errors; and 107 Android unit tests passed with zero failures across all three Gradle build variants (`devDebug`, `prodDebug`, `stagingDebug`).

However, the audit identified **1 High**, **4 Medium**, and **4 Low/Informational** findings. Most notably, `api/waiter/tables/occupy.ts` permits non-management waiters to supply `managerOverride: true` to bypass table seating capacity limits without backend role verification. 

Therefore, the final readiness gate decision is **APPROVED WITH RESTRICTIONS**. The restrictions must be remediated before or during Phase 2.4 (Menu Browsing & Order Taking).

---

## 2. Verified Architecture

### 2.1 Backend Mutation Engine Data Flow
```
[ Waiter Mobile Client ]
         │  (HTTPS POST + Bearer Token + Idempotency-Key)
         ▼
[ api/waiter/tables/{operation}.ts ]
         │
         ├─► [ requireActiveWaiterContext() ]
         │       • Verify Firebase ID Token
         │       • Read authoritative /users/{uid}
         │       • Enforce Active Status (reject disabled/suspended)
         │       • Enforce Canonical Role & Branch Assignment
         │
         ▼
[ executeTableMutation() in tableMutationHelper.ts ]
         │
         ├─► [ runTransaction() ]
         │       1. Check Idempotency (restaurants/{tenantId}/idempotency/{key})
         │          - If Replay & Hash Match: return cached response
         │          - If Replay & Hash Mismatch: 409 IDEMPOTENCY_KEY_REUSE_PAYLOAD_MISMATCH
         │       2. Read Table (restaurants/{tenantId}/tables/{tableId})
         │       3. Enforce Tenant & Branch Isolation
         │       4. Enforce Table Active Status (reject archived/disabled)
         │       5. Enforce OCC Version (currentVersion === expectedVersion)
         │       6. Execute Domain Mutation Callback (validate business rules)
         │       7. Commit Table Patch (version: currentVersion + 1, updatedAt)
         │       8. Commit Audit Record (restaurants/{tenantId}/auditLogs/AUDIT-*)
         │       9. Commit Idempotency Record (restaurants/{tenantId}/idempotency/{key})
         │
         ▼
[ 200 OK Response with newVersion & sanitized state ]
```

### 2.2 Client-Side Data Flow
```
[ FloorPlanScreen.kt ]
         │  Observes
         ▼
[ FloorPlanViewModel.kt ]
         │  Exposes uiState & mutationState
         │  Catches VERSION_CONFLICT -> triggers refresh()
         ▼
[ WaiterTableRepositoryImpl.kt ]
         │  Serializes concurrent syncs via Mutex
         ├─► [ WaiterTableLocalDataSource ] -> [ Room Database: waiter_tables ]
         └─► [ WaiterTableRemoteDataSource ] -> [ AuthenticatedApiClient ]
```

---

## 3. Findings Matrix by Severity

| ID | Category | Severity | Summary | Location |
| :--- | :--- | :---: | :--- | :--- |
| **FINDING-01** | Role Security | **HIGH** | `managerOverride` in `occupy.ts` is not verified against staff role | [`api/waiter/tables/occupy.ts:48,84`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/waiter/tables/occupy.ts#L48-L84) |
| **FINDING-02** | Idempotency | **MEDIUM** | Idempotency replay does not verify `actorUid` | [`api/_lib/idempotencyService.ts:89-101`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/idempotencyService.ts#L89-L101) |
| **FINDING-03** | Idempotency | **MEDIUM** | Idempotency documents lack `operation` and `targetTableId` composite scoping | [`api/_lib/tableMutationHelper.ts:81-97`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/tableMutationHelper.ts#L81-L97) |
| **FINDING-04** | Role Security | **MEDIUM** | Cross-branch staff assignment is not validated in `assign-waiter.ts` and `transfer.ts` | [`api/waiter/tables/assign-waiter.ts:69-86`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/waiter/tables/assign-waiter.ts#L69-L86), [`transfer.ts:70-87`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/waiter/tables/transfer.ts#L70-L87) |
| **FINDING-05** | Android Safety | **MEDIUM** | Android client lacks in-flight idempotency key retention for network retries | [`WaiterTableRemoteDataSource.kt:170-270`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/src/main/java/com/spiraldine/waiter/data/datasource/WaiterTableRemoteDataSource.kt#L170-L270) |
| **FINDING-06** | Audit Security | **LOW** | Fallback audit ID generation using timestamp could overwrite if keys collide | [`api/_lib/tableMutationHelper.ts:174,214`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/tableMutationHelper.ts#L174-L214) |
| **FINDING-07** | Entity Consistency | **LOW** | `occupy.ts` seats reservations without checking if current reservation status is `Cancelled` | [`api/waiter/tables/occupy.ts:121-131`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/waiter/tables/occupy.ts#L121-L131) |
| **FINDING-08** | Idempotency | **LOW** | `expiresAt` is formatted as ISO string and not evaluated during replay lookup | [`api/_lib/idempotencyService.ts:84-101`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/idempotencyService.ts#L84-L101) |
| **FINDING-09** | Android Safety | **LOW** | Table versions silently default to 1 on Android and backend when missing | [`TableParser.kt:91-95`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/src/main/java/com/spiraldine/waiter/data/model/TableParser.kt#L91-L95), [`tableMutationHelper.ts:148`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/tableMutationHelper.ts#L148) |

---

## 4. Detailed Audit Verifications

### 4.1 AUDIT 1 – IDEMPOTENCY
1. **Binding to authenticated actor UID:**
   - *Status:* **PARTIAL / DEFICIENT**.
   - *Evidence:* While [`tableMutationHelper.ts:222`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/tableMutationHelper.ts#L222) saves `actorUid: ctx.waiterUid` into the idempotency document, [`idempotencyService.ts:89-95`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/idempotencyService.ts#L89-L95) only compares `data.payloadHash !== params.payloadHash`. It never asserts `data.actorUid === ctx.waiterUid`. Another staff member in the same tenant who submits the identical key and payload can replay the cached response.
2. **Scoping to tenant, branch, operation and target resource:**
   - *Status:* **PARTIAL**.
   - *Evidence:* Keys are stored under `restaurants/{tenantId}/idempotency/{key}`. Scoping to tenant is enforced. However, the document ID does not include `operation` or `targetTableId`. If two different endpoints receive the same key with identical JSON bodies, an unexpected replay could occur.
3. **Payload hashes include all meaningful mutation inputs:**
   - *Status:* **VERIFIED WITH CAVEAT**.
   - *Evidence:* [`computePayloadHash()`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/idempotencyService.ts#L50-L54) sorts keys recursively to produce deterministic SHA-256 hashes. Caveat: If an endpoint extracts parameters from `req.query` (e.g. `?tableId=t1`) rather than `req.body`, `rawPayload` (which is `req.body`) does not include the query parameter.
4. **Reusing a key with a different payload is rejected:**
   - *Status:* **VERIFIED**.
   - *Evidence:* [`idempotencyService.ts:90-94`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/idempotencyService.ts#L90-L94) throws `IdempotencyConflictError` (`IDEMPOTENCY_KEY_REUSE_PAYLOAD_MISMATCH`, HTTP 409). Verified by Test 15 in `scripts/test-waiter-mutations.ts`.
5. **Different actor replaying another actor's result:**
   - *Status:* **NOT BLOCKED** (See Finding-02).
6. **Mutation, audit record and idempotency record committed atomically:**
   - *Status:* **VERIFIED**.
   - *Evidence:* In [`tableMutationHelper.ts:90-242`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/tableMutationHelper.ts#L90-L242), `tx.update(tableRef, ...)`, `tx.set(auditRef, ...)`, and `tx.set(idempRef, ...)` execute within `db.runTransaction()`.
7. **Concurrent requests using the same key cannot execute twice:**
   - *Status:* **VERIFIED**.
   - *Evidence:* Firestore transactions lock read documents and detect conflicts. The first transaction writes the record; the second transaction reads the committed record and returns `isReplay: true`.
8. **Expired keys and retention policy:**
   - *Status:* **DEFICIENT**.
   - *Evidence:* [`tableMutationHelper.ts:218`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/tableMutationHelper.ts#L218) sets TTL to 48 hours. However, [`checkIdempotencyInTx()`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/idempotencyService.ts#L84-L101) does not check `if (new Date(data.expiresAt) < new Date())`. The record remains replayable indefinitely unless a background task or native TTL policy deletes it.
9. **Failed transactions do not leave completed records:**
   - *Status:* **VERIFIED**.
   - *Evidence:* `tx.set(docRef, record)` is committed only upon transaction completion. If the transaction throws or aborts, no document is written.

---

### 4.2 AUDIT 2 – AUTHORIZATION AND ROLE SECURITY

#### Role-versus-Operation Permission Matrix

| Operation | Endpoint | Waiter | Captain | Manager | Owner | Super Admin | Other Roles (Cashier, Kitchen, Customer) |
| :--- | :--- | :---: | :---: | :---: | :---: | :---: | :---: |
| **Claim Table** | `/api/waiter/tables/claim` | **YES** (unassigned/self) | **YES** (unassigned/self) | **YES** (any table) | **NO** (403)* | **NO** (403)* | **NO** (403) |
| **Release Table** | `/api/waiter/tables/release` | **YES** (if no orders) | **YES** (if no orders) | **YES** (if no orders) | **NO** (403)* | **NO** (403)* | **NO** (403) |
| **Occupy / Seat** | `/api/waiter/tables/occupy` | **YES** | **YES** | **YES** | **NO** (403)* | **NO** (403)* | **NO** (403) |
| **Capacity Override** | `/api/waiter/tables/occupy` | **YES (VULN)** | **YES (VULN)** | **YES** | **NO** (403)* | **NO** (403)* | **NO** (403) |
| **Assign Waiter** | `/api/waiter/tables/assign-waiter` | **NO** (403) | **YES** | **YES** | **YES** | **YES** | **NO** (403) |
| **Transfer Table** | `/api/waiter/tables/transfer` | **YES** (assigned only) | **YES** | **YES** | **YES** | **YES** | **NO** (403) |
| **Start Cleaning** | `/api/waiter/tables/start-cleaning` | **YES** (if paid) | **YES** (if paid) | **YES** | **YES** | **YES** | **NO** (403) |
| **Cleaning Override**| `/api/waiter/tables/start-cleaning` | **NO** (403) | **NO** (403) | **YES** | **YES** | **YES** | **NO** (403) |
| **Mark Available** | `/api/waiter/tables/mark-available` | **YES** (if paid) | **YES** (if paid) | **YES** | **YES** | **YES** | **NO** (403) |

*\*Note on Owner/SuperAdmin in Claim/Release/Occupy:* In [`claim.ts:55`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/waiter/tables/claim.ts#L55), [`release.ts:56`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/waiter/tables/release.ts#L56), and [`occupy.ts:61`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/waiter/tables/occupy.ts#L61), `allowedRoles` is set to `['waiter', 'captain', 'manager']`. An owner token directly invoking these endpoints receives HTTP 403 `INSUFFICIENT_ROLE`.

1. **Token Validation & Live Profile Lookup:**
   - *Status:* **VERIFIED**.
   - *Evidence:* [`waiterAuthMiddleware.ts:178,199`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/waiterAuthMiddleware.ts#L178-L199) verifies Firebase ID token via Admin SDK and executes live document lookup at `/users/{uid}`.
2. **Active Account Enforcement:**
   - *Status:* **VERIFIED**.
   - *Evidence:* [`waiterAuthMiddleware.ts:220-227`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/waiterAuthMiddleware.ts#L220-L227) checks `INACTIVE_STATUSES` (`inactive`, `disabled`, `suspended`, `revoked`, `deleted`).
3. **No client-supplied identity is trusted:**
   - *Status:* **VERIFIED**.
   - *Evidence:* Actor identity is strictly taken from `ctx.waiterUid`, `ctx.waiterDisplayName`, and `ctx.canonicalRole`.
4. **Independent authorization of `managerOverride`:**
   - *Status:* **FAILED in `occupy.ts`** (See Finding-01). Enforced in `start-cleaning.ts:100`, but completely omitted in `occupy.ts:84`.
5. **Target Waiter Validation:**
   - *Status:* **VERIFIED FOR TENANT; MISSING FOR BRANCH**.
   - *Evidence:* `assign-waiter.ts:69-86` and `transfer.ts:70-87` fetch `/users/{targetWaiterId}`, verify active status, and verify matching `tenantId`. However, they do not check `branchAssignments`.

---

### 4.3 AUDIT 3 – TABLE AND RELATED ENTITY CONSISTENCY

1. **Current table status & expected version checks:**
   - *Status:* **VERIFIED**.
   - *Evidence:* [`tableMutationHelper.ts:148-158`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/tableMutationHelper.ts#L148-L158) checks `currentVersion !== expectedVersion` and throws `VERSION_CONFLICT` (409).
2. **Atomic Version Increments:**
   - *Status:* **VERIFIED**.
   - *Evidence:* [`tableMutationHelper.ts:162-171`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/tableMutationHelper.ts#L162-L171) calculates `nextVersion = currentVersion + 1` and updates `tableRef`.
3. **Active orders protection against accidental detachment:**
   - *Status:* **VERIFIED**.
   - *Evidence:* `release.ts:75-82` rejects release if `activeOrderId` exists (`ACTIVE_ORDERS_EXIST`). `start-cleaning.ts:79-98` and `mark-available.ts:77-96` check `paymentStatus === 'paid'`.
4. **Dining session consistency:**
   - *Status:* **VERIFIED**.
   - *Evidence:* `occupy.ts:109` generates `SES-YYYYMMDD-XXXXXX` and commits `sessionId` to table data.
5. **Reservation check-in consistency:**
   - *Status:* **VERIFIED WITH CAVEAT**.
   - *Evidence:* `occupy.ts:122-130` updates `reservations/{reservationId}` inside the same Firestore transaction. Caveat: Does not assert `resData.status !== 'Cancelled'`.
6. **Transfers update related active orders:**
   - *Status:* **VERIFIED**.
   - *Evidence:* `transfer.ts:116-129` updates `orders/{activeOrderId}` with `waiterId: destinationWaiterId` and `waiterName: destDisplayName` inside the transaction.

---

### 4.4 AUDIT 4 – AUDIT LOG SECURITY

1. **Atomic creation with mutations:**
   - *Status:* **VERIFIED**.
   - *Evidence:* In [`tableMutationHelper.ts:175-214`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/tableMutationHelper.ts#L175-L214), `tx.set(auditRef, auditEntry)` is executed in the mutation transaction.
2. **Audit attributes captured:**
   - *Status:* **VERIFIED**.
   - *Evidence:* `auditEntry` records `userId`, `userEmail`, `userName`, `userRole`, `tenantId`, `branchId`, `module`, `action`, `targetEntity`, `targetId`, `previousVersion`, `newVersion`, `previousValue`, `newValue`, `idempotencyKey`, `metadata`, and ISO timestamp.
3. **Client modification & deletion restrictions:**
   - *Status:* **VERIFIED IMMUTABLE AGAINST CLIENTS**.
   - *Evidence:* Audit logs are stored in the subcollection `restaurants/{tenantId}/auditLogs/{auditId}`. In [`firestore.rules`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas/firestore.rules), there is NO `match` statement for `restaurants/{tenantId}/auditLogs`. By default Firestore security rules rule-matching, all un-matched subcollections default to DENY ALL. Direct client create, update, and delete calls from Android/web SDKs are rejected by Firestore rules.
4. **Audit ID collision behavior:**
   - *Status:* **POTENTIAL OVERWRITE ON COLLISION**.
   - *Evidence:* Line 174 defines `auditId = cleanIdempKey ? 'AUDIT-' + cleanIdempKey : 'AUDIT-' + cleanTableId + '-' + Date.now()`. Line 214 executes `tx.set(auditRef, auditEntry)`. In Firestore Admin SDK, `tx.set()` overwrites an existing document if the ID collides. Recommendation: Use `tx.create()` or include random entropy.

---

### 4.5 AUDIT 5 – ANDROID SAFETY

1. **Missing table versions behavior:**
   - *Status:* **DEFAULTS TO 1**.
   - *Evidence:* [`TableParser.kt:91-95`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas/android/waiter/src/main/java/com/spiraldine/waiter/data/model/TableParser.kt#L91-L95) and [`WaiterTable.kt:33`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas/android/waiter/src/main/java/com/spiraldine/waiter/data/model/WaiterTable.kt#L33) default `version` to 1 if null or absent in server JSON. This is compatible with legacy data, but does not strictly reject unversioned records.
2. **Fresh idempotency keys for new actions:**
   - *Status:* **VERIFIED**.
   - *Evidence:* Each repository mutation method assigns `idempotencyKey: String = java.util.UUID.randomUUID().toString()`.
3. **Network retries reuse the same key:**
   - *Status:* **DEFICIENT**.
   - *Evidence:* There is no client-side retry queue or outbox pattern. If a network call drops, re-clicking the UI button generates a fresh UUID.
4. **`VERSION_CONFLICT` refreshes authoritative data:**
   - *Status:* **VERIFIED**.
   - *Evidence:* [`FloorPlanViewModel.kt:282`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas/android/waiter/src/main/java/com/spiraldine/waiter/ui/floorplan/FloorPlanViewModel.kt#L282) catches `code == "VERSION_CONFLICT"` and invokes `refresh()`. Tested and verified in [`FloorPlanViewModelTest.kt:557-573`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas/android/waiter/src/test/java/com/spiraldine/waiter/ui/FloorPlanViewModelTest.kt#L557-L573).
5. **Failed requests do not optimistically alter local Room state:**
   - *Status:* **VERIFIED**.
   - *Evidence:* [`WaiterTableRepositoryImpl.kt:98,116,155`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas/android/waiter/src/main/java/com/spiraldine/waiter/data/repository/WaiterTableRepositoryImpl.kt#L98) only calls `syncAfterMutation()` if `result.isSuccess` is true.
6. **Mutation actions disabled when verification is degraded:**
   - *Status:* **VERIFIED**.
   - *Evidence:* [`TableDetailsBottomSheet.kt:205-226`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas/android/waiter/src/main/java/com/spiraldine/waiter/ui/floorplan/TableDetailsBottomSheet.kt#L205-L226) renders a locked notification and omits action buttons when `isVerificationDegraded == true`.
7. **Branch switching and logout cache isolation:**
   - *Status:* **VERIFIED**.
   - *Evidence:* Room queries in [`WaiterTableDao.kt`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas/android/waiter/src/main/java/com/spiraldine/waiter/data/local/dao/WaiterTableDao.kt) enforce `tenantId = :tenantId AND branchId = :branchId`. Logout executes `localDataSource.clearAll()`.

---

### 4.6 AUDIT 6 – TEST EVIDENCE

#### 1. Backend Test Evidence
- **Test File:** [`scripts/test-waiter-mutations.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas/scripts/test-waiter-mutations.ts)
- **Command:** `npx tsx scripts/test-waiter-mutations.ts`
- **Type:** In-memory Mock Firestore Unit Tests
- **Results:**
  - Total Tests Executed: **16**
  - Passed: **16**
  - Failed: **0**
  - Skipped: **0**
- **Test Breakdown:**
  1. `POST /api/waiter/tables/claim` claims table & increments version to 2: **PASS**
  2. `POST /api/waiter/tables/claim` rejects stale expectedVersion with 409 VERSION_CONFLICT: **PASS**
  3. `POST /api/waiter/tables/claim` rejects claiming table already assigned to another waiter: **PASS**
  4. `POST /api/waiter/tables/occupy` seats guests & generates canonical sessionId: **PASS**
  5. `POST /api/waiter/tables/occupy` rejects seating party exceeding capacity without override: **PASS**
  6. `POST /api/waiter/tables/release` releases table back to Available when no orders exist: **PASS**
  7. `POST /api/waiter/tables/release` rejects release when active orders exist on the table: **PASS**
  8. `POST /api/waiter/tables/assign-waiter` allows captain/manager to assign staff: **PASS**
  9. `POST /api/waiter/tables/assign-waiter` rejects non-management waiter role with 403: **PASS**
  10. `POST /api/waiter/tables/transfer` reassigns table and updates active order attribution: **PASS**
  11. `POST /api/waiter/tables/start-cleaning` transitions table to Cleaning when orders are paid: **PASS**
  12. `POST /api/waiter/tables/start-cleaning` rejects cleaning when unpaid orders exist: **PASS**
  13. `POST /api/waiter/tables/mark-available` concludes sanitization & marks table Available: **PASS**
  14. Idempotency: Replaying exact same key and payload returns cached response: **PASS**
  15. Idempotency: Reusing idempotency key with different payload is rejected with 409 Conflict: **PASS**
  16. Cross-branch isolation: Waiter attempting to mutate table in another branch rejected with 403: **PASS**

- **Security Foundation Test Suite:** [`scripts/test-waiter-security-foundation.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas/scripts/test-waiter-security-foundation.ts)
  - Executed: **16** | Passed: **16** | Failed: **0**

- **TypeScript Compilation:** `npx tsc --noEmit`
  - Exit code: **0** (Zero type errors).

#### 2. Android Gradle Test Evidence
- **Command:** `cmd /c "cd android && gradlew.bat :waiter:testDebugUnitTest"`
- **Target Tasks:** `:waiter:testDevDebugUnitTest`, `:waiter:testProdDebugUnitTest`, `:waiter:testStagingDebugUnitTest`
- **XML Report Directory:** `android/waiter/build/test-results/`
- **Test Counts per Build Variant:**

| Test Class | Tests | Skipped | Failures | Errors | Result |
| :--- | :---: | :---: | :---: | :---: | :---: |
| `com.spiraldine.waiter.auth.RoleValidatorTest` | 7 | 0 | 0 | 0 | **PASS** |
| `com.spiraldine.waiter.local.RoomDatabaseTest` | 8 | 0 | 0 | 0 | **PASS** |
| `com.spiraldine.waiter.pin.PinLockStateMachineTest` | 8 | 0 | 0 | 0 | **PASS** |
| `com.spiraldine.waiter.repository.WaiterTableRepositoryTest` | 21 | 0 | 0 | 0 | **PASS** |
| `com.spiraldine.waiter.session.SessionManagerTest` | 17 | 0 | 0 | 0 | **PASS** |
| `com.spiraldine.waiter.table.TableParserTest` | 11 | 0 | 0 | 0 | **PASS** |
| `com.spiraldine.waiter.table.TableRepositoryTest` | 7 | 0 | 0 | 0 | **PASS** |
| `com.spiraldine.waiter.tenant.TenantResolverTest` | 7 | 0 | 0 | 0 | **PASS** |
| `com.spiraldine.waiter.ui.FloorPlanViewModelTest` | 21 | 0 | 0 | 0 | **PASS** |
| **Total per Variant** | **107** | **0** | **0** | **0** | **100% PASS** |
| **Grand Total (3 Variants: dev, prod, staging)** | **321** | **0** | **0** | **0** | **BUILD SUCCESSFUL** |

---

## 5. Security and Operational Risks

1. **Unchecked Seating Capacity Overrides:** A rogue or junior waiter can seat large parties beyond physical fire/safety capacity by setting `managerOverride: true` in the HTTP body, since the backend fails to check for manager role.
2. **Cross-Branch Staff Misattribution:** A manager in a multi-branch tenant can accidentally assign staff members to a branch they do not work at, corrupting tip allocation, order routing, and table notifications.
3. **Idempotency Replay Impersonation:** While scoped to the tenant, a staff member who re-submits another staff member's idempotency key and payload receives a cached response rather than an authorization rejection.
4. **Transient Network Retry Spurious Conflicts:** On mobile cellular drops, tapping an action twice sends two distinct UUIDs, causing the second tap to receive HTTP 409 `VERSION_CONFLICT` instead of a seamless replay.

---

## 6. Required Corrections Prior to Phase 2.4

The following targeted fixes must be applied before or at the start of Phase 2.4:

1. **Fix `managerOverride` Role Verification in `api/waiter/tables/occupy.ts`:**
   ```typescript
   if (managerOverride && ctx.canonicalRole !== 'manager' && ctx.canonicalRole !== 'owner' && ctx.canonicalRole !== 'super_admin') {
     throw new MutationError('INSUFFICIENT_ROLE_FOR_OVERRIDE', 'Manager override requires manager or owner privileges.', 403);
   }
   ```
2. **Enforce `actorUid` in `api/_lib/idempotencyService.ts`:**
   ```typescript
   if (data.actorUid !== params.actorUid) {
     throw new IdempotencyConflictError(`Idempotency conflict: key was created by another actor.`);
   }
   ```
3. **Validate Branch Membership in `assign-waiter.ts` and `transfer.ts`:**
   Verify that `targetData.branchAssignments` or `targetData.branchId` includes `tableData.branchId` (unless target staff is universal/super_admin).
4. **Include `tableId` and `operation` in Idempotency Scoping:**
   Construct document path or verify in-document that `data.operation === operation` and `data.targetTableId === tableId`.
5. **Add Owner/SuperAdmin to `claim`, `release`, and `occupy` `allowedRoles`:**
   Include `'owner'` and `'super_admin'` in `allowedRoles` arrays so management can perform dining floor actions directly if necessary.

---

## 7. Final Readiness Decision

### Decision: **APPROVED WITH RESTRICTIONS**

**Justification:**
- The core concurrency model (OCC version increment, transaction isolation, atomic audit logging, zero client Firestore writes) is fully implemented and functionally verified.
- The Android Waiter module compiles cleanly and passes all 321 automated test suite runs across all build flavors.
- The identified restrictions (principally the `managerOverride` role check and cross-branch target staff validation) are bounded backend checks that can be cleanly resolved before introducing Phase 2.4 order mutations.
