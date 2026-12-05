# SPIRALDINE CYBERSECURITY — REMEDIATION 3A REPORT
## Remediation of P3-F01, P3-F02, and P3-F03

**Branch:** `security/firestore-access-control-fixes`  
**Base Commit:** `d6c6976` (`security: harden Firestore rules and migrate Web/Android/API workflows`)  
**Remediation Date:** 2026-12-05  
**Production Deployment:** None (all changes remain uncommitted on `security/firestore-access-control-fixes`; zero production resources were modified or deployed).

---

## 1. Files Created and Modified

### New Shared Security Modules & Regression Tests
- [api/_lib/docIdValidator.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/docIdValidator.ts) — Canonical Firestore document ID validator (`CANONICAL_DOC_ID_REGEX = /^[A-Za-z0-9_-]{1,128}$/`), `DocumentIdValidationError` (400), `validateDocIdOrSend400`, `validateRawUrlPathSegment`, and `validateTableNumberInput`.
- [api/_lib/billingAuth.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/billingAuth.ts) — Shared fail-closed billing authorization helpers `requireBillingAccess` and `assertBillingRecordScope`.
- [scripts/test-remediation-3a.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/scripts/test-remediation-3a.ts) — Dedicated 16-test security and regression suite verifying P3-F01, P3-F02, and P3-F03.

### Modified Backend Handlers & Middleware (29 files)
- **Billing Endpoints (P3-F01 + P3-F03):** [api/_waiter/billing/split.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_waiter/billing/split.ts), [api/_waiter/billing/settle.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_waiter/billing/settle.ts), [api/_waiter/billing/generate.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_waiter/billing/generate.ts)
- **Order Creation Endpoint (P3-F02 + P3-F03):** [api/orders/create.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/orders/create.ts)
- **Consolidated Waiter & Order Router (P3-F03):** [api/waiter.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/waiter.ts)
- **Shared Core Libraries:** [api/_lib/authMiddleware.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/authMiddleware.ts), [api/_lib/waiterAuthMiddleware.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/waiterAuthMiddleware.ts), [api/_lib/tableMutationHelper.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/tableMutationHelper.ts), [api/_lib/idempotencyService.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/idempotencyService.ts)
- **Order Lifecycle Endpoints (P3-F03):** [api/_orders/[id]/cancel.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_orders/%5Bid%5D/cancel.ts), [api/_orders/[id]/items/bulk-status.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_orders/%5Bid%5D/items/bulk-status.ts), [api/_orders/[id]/items/[itemId]/status.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_orders/%5Bid%5D/items/%5BitemId%5D/status.ts), [api/_orders/[id]/kot/reprint.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_orders/%5Bid%5D/kot/reprint.ts)
- **Waiter Operations & Tables (P3-F03):** [api/_waiter/tables/details.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_waiter/tables/details.ts), [api/_waiter/tables/assign-waiter.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_waiter/tables/assign-waiter.ts), [api/_waiter/tables/transfer.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_waiter/tables/transfer.ts), [api/_waiter/tables/occupy.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_waiter/tables/occupy.ts), [api/_waiter/tables/start-cleaning.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_waiter/tables/start-cleaning.ts), [api/_waiter/tables/mark-available.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_waiter/tables/mark-available.ts), [api/_waiter/service/respond.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_waiter/service/respond.ts), [api/_waiter/shift/clocker.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_waiter/shift/clocker.ts), [api/_waiter/shift/handover.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_waiter/shift/handover.ts)
- **Payments, Owner CRM, Benefits & Super Admin (P3-F03):** [api/payments/create-order.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/payments/create-order.ts), [api/payments/verify.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/payments/verify.ts), [api/payments/razorpay/webhook.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/payments/razorpay/webhook.ts), [api/owner/customers.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/owner/customers.ts), [api/special-benefits/admin.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/special-benefits/admin.ts), [api/special-benefits/_eligibility.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/special-benefits/_eligibility.ts), [api/super-admin/review-application.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/super-admin/review-application.ts)

*(Existing `firestore.rules` and all Remediation 1 & Remediation 2 client/backend compatibility migrations remain untouched.)*

---

## 2. Root Cause & Fix Summary

### P3-F01 — Cross-Tenant Bill Splitting and Settlement
- **Root Cause:** `split.ts` and `settle.ts` previously called `requireAuthenticatedUser(...)` and checked only role + `resolveBranchAuthorization(...)` without comparing `authUser.tenantId` against `body.tenantId`. `generate.ts` checked `if (userRole !== 'super_admin' && authUser.tenantId && authUser.tenantId !== cleanTenantId)`, which failed open if `authUser.tenantId` was missing. Additionally, `requireTenantAccess` bypassed tenant matching whenever `ctx.isSuperAdmin` was true without confirming `ctx.role === 'super_admin'`, and billing handlers did not validate the `tenantId` and `branchId` stored on loaded bill/order/table records prior to mutation.
- **Fix Applied:**
  - Created `requireBillingAccess(...)` and `assertBillingRecordScope(...)` in [api/_lib/billingAuth.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/billingAuth.ts) and tightened `requireTenantAccess` in [api/_lib/authMiddleware.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/authMiddleware.ts#L475-L496) so Super Admin bypasses occur only when both `ctx.isSuperAdmin === true` and `ctx.role === 'super_admin'`.
  - Updated `split.ts`, `settle.ts`, and `generate.ts` to call `requireBillingAccess` **before** reading any restaurant collection, reject missing/mismatched `tenantId` (`403 TENANT_ACCESS_DENIED`), verify branch membership independently (`403 BRANCH_ACCESS_DENIED`), and re-verify `assertBillingRecordScope` against loaded bill, order, and table documents (including inside `settle.ts` `runTransaction` before any bill, transaction ledger, order, session, or table update).

### P3-F02 — Cross-Customer Order IDOR and PII Exposure
- **Root Cause:** `POST /api/orders/create` allows Firebase Anonymous Auth (`allowAnonymous: true`) for guest QR ordering. When `existingOrderRef.get()` matched an existing order for client-supplied `body.orderId`, lines 405–419 unconditionally returned `200 OK` with `existingData` (`customerName`, `phone`, `items`, `sessionId`, `total`), leaking another diner's order without ownership or staff checks, and wrote orders non-atomically via `.set()`.
- **Fix Applied:**
  - Introduced `canAccessExistingOrder(...)` in [api/orders/create.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/orders/create.ts#L430-L465): existing order data is returned only if (1) the caller is verified active tenant staff authorized for the order's branch, OR (2) the caller is non-anonymous and `existingData.customerId === authUser.uid`, OR (3) a server-verified `checkIdempotency(...)` record (`actorUid` + `payloadHash` + `operation`) already proved caller ownership.
  - Unauthorized `orderId` collisions return `409 ORDER_ID_ALREADY_EXISTS` with zero document fields disclosed.
  - Wrapped order creation (`existingOrderRef`) in an atomic `runTransaction` check-and-set so concurrent duplicate/conflicting requests serialize cleanly without overwrites or duplicate orders.

### P3-F03 — Firestore Document Path Injection and Subcollection Traversal
- **Root Cause:** API handlers checked only non-empty strings before `.doc(id)` / `db.doc(...)`, allowing `/`, `.`, `..`, `%2F`, and object-to-string coercion (`[object Object]`) to alter Firestore path depth or cause SDK exceptions. Additionally, `api/waiter.ts` split URL segments and ran `decodeURIComponent`, turning `%2F` into `/` inside `req.query.id` and `req.query.itemId`.
- **Fix Applied:**
  - Enforced canonical single-segment ID validation (`^[A-Za-z0-9_-]{1,128}$`) across all document path parameters (`tenantId`, `branchId`, `tableId`, `orderId`, `itemId`, `variantId`, `addonId`, `billId`, `sessionId`, `primaryOrderId`, `idempotencyKey`, `customerId`, `reservationId`, `benefitId`, `applicationId`, `staffId` / `targetWaiterId` / `destinationWaiterId`, `alertId`, `shiftId`, `handoverId`, `providerOrderId`, `coverId`, and `coupons` code lookup).
  - Updated `api/waiter.ts` (`resolveNormalizedRoute`) to reject `%`, `/`, `\`, `..`, and non-canonical path segments via `validateRawUrlPathSegment` **before** calling `decodeURIComponent` or dispatching, returning `400 INVALID_DOCUMENT_ID`.
  - Enforced upfront `validateTableNumberInput` and item/variant/addon ID validation in `api/orders/create.ts` Step 1 so malformed IDs reject `400 INVALID_DOCUMENT_ID` before any Firestore read or write occurs.

---

## 3. Before-and-After Authorization Behavior

| Scenario | Before Remediation 3A | After Remediation 3A |
|---|---|---|
| Restaurant A staff calls `billing/split` or `billing/settle` with `tenantId: "rest-B"`, `branchId: "main"` | **200 OK** — modifies Restaurant B bill/order/table | **403 `TENANT_ACCESS_DENIED`** — zero Firestore writes |
| Staff user with empty/missing `authUser.tenantId` calls `billing/generate` / `split` / `settle` | `generate.ts` skipped check; `split`/`settle` allowed | **403 `TENANT_ACCESS_DENIED`** — fail-closed, zero writes |
| Wrong-branch staff spoofs own `branchId` targeting another branch's bill | Modified bill if caller omitted/spoofed `branchId` | **403 `BRANCH_ACCESS_DENIED`** via `assertBillingRecordScope` |
| Anonymous or Customer A supplies Customer B's `orderId` to `POST /api/orders/create` | **200 OK** — leaked victim `customerName`, `phone`, `items` | **409 `ORDER_ID_ALREADY_EXISTS`** — zero document data leaked |
| Anonymous QR user retries own order with matching `idempotencyKey` & `payloadHash` | **200 OK** (`isDuplicate: true`) | **200 OK** (`isDuplicate: true`) preserved via `checkIdempotency` |
| Customer B (non-anonymous) or authorized tenant+branch staff retries `orderId` | **200 OK** (`isDuplicate: true`) | **200 OK** (`isDuplicate: true`) preserved |
| Attacker sends `ORD1/sub/DOC`, `ORD1%2Fsub`, `ORD1%252Fsub`, `..`, spaces, or `{}` | Accessed subcollection / `TBL-[object Object]` / 500 error | **400 `INVALID_DOCUMENT_ID`** before DB access |

---

## 4. Exact Test Commands & Results (Post-Final-Edit)

All test suites below were executed after the final code edit:

1. **Remediation 3A Security & Regression Suite (`scripts/test-remediation-3a.ts`):**
   ```powershell
   $env:NODE_PATH = (Resolve-Path ".\node_modules").Path
   .\node_modules\.bin\esbuild.cmd "scripts\test-remediation-3a.ts" --bundle --platform=node --format=cjs --packages=external --define:import.meta.url='"file:///c:/package.json"' --outfile="$env:TEMP\remediation3a-test.cjs"
   node "$env:TEMP\remediation3a-test.cjs"
   ```
   - **Result:** **16 / 16 passed** (`P3-F01.1`–`P3-F01.8`, `P3-F02.1`–`P3-F02.5`, `P3-F03.1`–`P3-F03.3`).

2. **Existing Waiter & Order Suites:**
   Executed sequentially via `esbuild` + `node`:
   - `scripts/test-waiter-billing.ts` — **16 passed, 0 failed**
   - `scripts/test-waiter-orders.ts` — **14 passed, 0 failed**
   - `scripts/test-waiter-mutations.ts` — **16 passed, 0 failed**
   - `scripts/test-waiter-mutations-remediation.ts` — **24 passed, 0 failed**
   - `scripts/test-waiter-service-alerts.ts` — **30 passed, 0 failed**
   - `scripts/test-waiter-shift-management.ts` — **44 passed, 0 failed**
   - `scripts/test-waiter-security-foundation.ts` — **16 passed, 0 failed**

3. **Firestore Emulator Security Suite:**
   ```powershell
   powershell -ExecutionPolicy Bypass -File scripts\run-emulator-test.ps1
   ```
   *(Runs `node scripts/test-phase8-security-regression.js` inside `firebase emulators:exec --only firestore` on project `demo-spiraldine-emulator`.)*
   - **Result:** **49 / 49 passed, 0 failed** (`TOTAL TESTS RUN : 49, PASSED : 49, FAILED : 0`).
   *(Note: Legacy pre-Remediation-1 scripts such as `scripts/test-firestore-rules.js` [11/15] and `scripts/test-p0a-firestore-security.mjs` [21/28] intentionally assert old permissive client direct-write behaviors that Remediation 1 & 2 disabled.)*

4. **ESLint & Production Build:**
   ```powershell
   npx eslint --max-warnings 0 api\_lib\docIdValidator.ts api\_lib\billingAuth.ts api\_lib\authMiddleware.ts api\_lib\waiterAuthMiddleware.ts api\_lib\idempotencyService.ts api\waiter.ts api\_orders\[id]\cancel.ts api\payments\razorpay\webhook.ts api\special-benefits\admin.ts api\special-benefits\_eligibility.ts api\super-admin\review-application.ts api\owner\customers.ts scripts\test-remediation-3a.ts
   npm run build
   ```
   - **Result:** Exit code `0` (`0` ESLint errors/warnings on the listed files; `tsc && vite build` succeeded in `15.29s`).
   *(Repo-wide `npm run lint:api` reports pre-existing `no-empty` and `no-explicit-any` findings in untouched sections of older `api/` handlers; Android files were not modified so Gradle Android tests were not run.)*

---

## 5. Tests Added (`scripts/test-remediation-3a.ts`)

- **P3-F01:** Cross-tenant bill split (`P3-F01.1`), cross-tenant bill settle (`P3-F01.2`), missing `tenantId` on generate (`P3-F01.3`) and settle (`P3-F01.4`), forged non-`super_admin` `super_admin` claim (`P3-F01.5`), branch-spoofed cross-branch bill access (`P3-F01.6`), authorized same-tenant/branch split & settle (`P3-F01.7`), and verified Super Admin billing (`P3-F01.8`).
- **P3-F02:** Anonymous collision (`P3-F02.1`), Customer A → Customer B collision (`P3-F02.2`), Customer B own retry (`P3-F02.3`), authorized tenant+branch staff vs cross-branch staff (`P3-F02.4`), and serialized concurrent `Promise.all` owner retries + anonymous idempotent retry + attacker `409` (`P3-F02.5`).
- **P3-F03:** Canonical validator + type/edge checks (`P3-F03.1`), router `%2F` / `%252F` / `..` blocking before dispatch (`P3-F03.2`), and end-to-end endpoint `400 INVALID_DOCUMENT_ID` enforcement with zero Firestore reads/writes (`P3-F03.3`).

---

## 6. Unresolved Items

- **Medium/Low Prompt 3 Findings Intentionally Deferred to Remediation 3B (outside 3A scope):**
  - `P3-F04`: Gating `api/send-email.ts` Case 5 (`admin_registration`) and adding type guards.
  - `P3-F05`: Date parsing `RangeError` hardening in `api/special-benefits/admin.ts` & unbounded string caps.
  - `P3-F06`: Escaping HTML in Android `ReceiptScreen.kt` `generatePrintableHtml`.
  - `P3-F07` & `P3-F08`: Generic production HTTP 500 error masking & `CustomerLogin.tsx` `redirect` parameter allowlisting.

---

## 7. Git State & Diff Summary

- **Branch:** `security/firestore-access-control-fixes`
- **Base Commit:** `d6c6976` (uncommitted working changes ready for review; not merged, pushed, or committed)
- **Diff Stat (`git diff --stat`):**

```text
 api/_lib/authMiddleware.ts                |   4 +-
 api/_lib/idempotencyService.ts            |  25 ++--
 api/_lib/tableMutationHelper.ts           |  20 ++-
 api/_lib/waiterAuthMiddleware.ts          |   8 ++
 api/_orders/[id]/cancel.ts                |  13 +-
 api/_orders/[id]/items/[itemId]/status.ts |  19 +--
 api/_orders/[id]/items/bulk-status.ts     |  21 ++-
 api/_orders/[id]/kot/reprint.ts           |  19 +--
 api/_waiter/billing/generate.ts           | 102 +++++++-------
 api/_waiter/billing/settle.ts             | 108 +++++++--------
 api/_waiter/billing/split.ts              |  62 +++------
 api/_waiter/service/respond.ts            |   9 +-
 api/_waiter/shift/clocker.ts              |   6 +
 api/_waiter/shift/handover.ts             |   7 +
 api/_waiter/tables/assign-waiter.ts       |  25 +++-
 api/_waiter/tables/details.ts             |  20 +--
 api/_waiter/tables/mark-available.ts      |   3 +-
 api/_waiter/tables/occupy.ts              |  22 ++-
 api/_waiter/tables/start-cleaning.ts      |   3 +-
 api/_waiter/tables/transfer.ts            |  27 ++--
 api/orders/create.ts                      | 215 ++++++++++++++++++++++++++----
 api/owner/customers.ts                    |   8 ++
 api/payments/create-order.ts              |  20 ++-
 api/payments/razorpay/webhook.ts          |  14 +-
 api/payments/verify.ts                    |  22 +--
 api/special-benefits/_eligibility.ts      |   8 +-
 api/special-benefits/admin.ts             |  23 ++--
 api/super-admin/review-application.ts     |   6 +-
 api/waiter.ts                             |  78 +++++++++--
 29 files changed, 600 insertions(+), 317 deletions(-)
```

**Production Deployment Confirmation:** Zero Firebase or Vercel production deployments were executed.
