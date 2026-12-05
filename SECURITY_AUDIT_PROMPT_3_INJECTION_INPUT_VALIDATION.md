# SPIRALDINE CYBERSECURITY AUDIT — PROMPT 3 OF 12
## SQL/NoSQL Injection and API Input Security Assessment

**Assessment Scope:** Full-stack READ-ONLY security assessment covering Vercel serverless APIs (`api/**`), Firebase Admin SDK & Firestore query construction, client-side TypeScript/React input/serialization/HTML sinks (`src/**`), and Android applications (`android/{app,customer,kitchen,waiter}`).  
**Target Git Branch:** `security/firestore-access-control-fixes`  
**Verified Commit:** `d6c6976`  
**Audit Date:** 2026-12-05  
**Production Changes Made:** None (zero production deployments, writes, or destructive probes; zero tracked source, rule, or configuration modifications).

---

## 1. Executive Summary

A comprehensive static inspection and isolated non-destructive behavioral test suite (15 assertions executed locally against real imported TypeScript handlers) was conducted across the SpiralDine codebase following Remediation 1 and Remediation 2.

Because SpiralDine relies exclusively on **Google Cloud Firestore (NoSQL)** on the backend and **AndroidX Room (SQLite)** for local offline caches on Android devices, **classic SQL injection is not exploitable on the backend**, and **all Android Room DAOs use compile-time parameterized `@Query` bindings (`:param`)** with static schema-only `execSQL` migrations in `WaiterDatabase.kt`.

However, **four significant NoSQL, multi-tenant input-trust, IDOR, and validation flaws** were **confirmed** during this audit:

| Finding ID | Severity | Classification | Summary & Location |
|---|---|---|---|
| **P3-F01** | **CRITICAL** | Confirmed Vulnerability | **Cross-Tenant Bill Splitting & Settlement via Unchecked Client `tenantId`** in [`api/_waiter/billing/split.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_waiter/billing/split.ts#L81-L113) and [`api/_waiter/billing/settle.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_waiter/billing/settle.ts#L78-L145) (plus partial skip in [`api/_waiter/billing/generate.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_waiter/billing/generate.ts#L81)). Staff from Restaurant A can split or settle Restaurant B bills across tenant boundaries. |
| **P3-F02** | **HIGH** | Confirmed Vulnerability | **Cross-Customer IDOR & PII Leak via Duplicate `orderId` Fast-Path** in [`api/orders/create.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/orders/create.ts#L388-L419). Because the endpoint permits anonymous/any customer sessions (`allowAnonymous: true`), supplying an existing `orderId` returns `200 OK` with the victim's `customerName`, `phone`, `items`, `sessionId`, and `total` without ownership verification. |
| **P3-F03** | **HIGH** | Confirmed Vulnerability | **Firestore Document Path Injection / Subcollection Traversal** across `.doc(userInput)` and `db.doc(...)` calls missing `/^[A-Za-z0-9_-]{...}$/` validation (e.g., [`api/orders/create.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/orders/create.ts#L305-L461), [`api/_waiter/tables/details.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_waiter/tables/details.ts#L72), [`api/waiter.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/waiter.ts#L42-L50) `%2F` decode into [`api/_orders/[id]/cancel.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_orders/%5Bid%5D/cancel.ts#L44)). |
| **P3-F04** | **MEDIUM** | Confirmed Vulnerability | **Open `admin_registration` Email Trigger & Unguarded Type Coercion** in [`api/send-email.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/send-email.ts#L314-L478), allowing any signed-in non-anonymous user to trigger admin notifications with spoofed `tenantId` / `restaurantName` / `ownerEmail` or trigger unhandled `TypeError` 500 leaks. |
| **P3-F05** | **MEDIUM** | Confirmed Vulnerability | **Type Coercion, Unbounded Numerics & Unhandled Date `RangeError`s** (`tableNumber: {}` → `TBL-[object Object]` in [`api/orders/create.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/orders/create.ts#L301); invalid ISO date `RangeError` 500 in [`api/special-benefits/admin.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/special-benefits/admin.ts#L169-L323)). |
| **P3-F06** | **MEDIUM** | Confirmed Vulnerability | **Unescaped HTML Receipt Interpolation in Android `WebView`** inside `generatePrintableHtml(...)` in [`ReceiptScreen.kt`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/customer/src/main/java/com/spiralworld/spiraldine/ui/screens/ReceiptScreen.kt#L621-L694) (JS disabled by default, but HTML injection into printed receipts is possible). |
| **P3-F07** | **LOW** | Confirmed Vulnerability | **Verbose Internal Error Message (`err.message`) Disclosure** on 400/500 responses across API handlers (`orders/create.ts`, `send-email.ts`, `payments/create-order.ts`, `payments/verify.ts`, `payments/razorpay/webhook.ts`, `special-benefits/admin.ts`, `kot/reprint.ts`, etc.). |
| **P3-F08** | **LOW** | Potential / Defense-in-Depth | **Unvalidated `redirect` Query Parameter** in [`CustomerLogin.tsx`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/src/apps/customer/pages/CustomerLogin.tsx#L78-L89) passed directly to React Router `navigate(...)`. |

Conversely, **server-side price/discount/staff attribution integrity** in `POST /api/orders/create`, **contact form CRLF/header-injection hardening** in [`contactValidation.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/email/contactValidation.ts#L36-L58), **`GET /api/payments/verify` strict ID regex** ([`verify.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/payments/verify.ts#L50)), **`QrParser.kt` regex filtering** ([`QrParser.kt`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/customer/src/main/java/com/spiralworld/spiraldine/data/repository/QrParser.kt#L163-L185)), and **HTML escaping in web print/email templates** were **verified secure**.

---

## 2. Current Git State Confirmation

- **Branch:** `security/firestore-access-control-fixes` (`git branch --show-current`)
- **HEAD Commit:** `d6c6976` (`git rev-parse --short HEAD`)
- **Working Tree Integrity:** Clean prior to report creation (`git status --short` returned zero modified, staged, or deleted repository files). Temporary verification test code and bundled runner were placed solely inside the external session scratch folder (`<appDataDir>/brain/958b4cb6-85e7-44b8-9311-49e5b6910aee/scratch/`). Only this audit report (`SECURITY_AUDIT_PROMPT_3_INJECTION_INPUT_VALIDATION.md`) was written to the repository root.

---

## 3. API Endpoint Inventory & Input Surfaces

Per [`vercel.json`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/vercel.json#L1-L90) and `api/`, every exposed serverless route and consolidated sub-route was inspected:

| Endpoint / Route | Source File | Auth Guard | Key Untrusted Inputs | Validation Posture |
|---|---|---|---|---|
| `POST /api/orders/create` | [`api/orders/create.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/orders/create.ts) | `verifyRequestAuth` (`allowAnonymous: true`) | `tenantId`, `orderId`, `tableId`, `tableNumber`, `branchId`, `sessionId`, `items[].itemId/variantId/addons`, `couponCode`, `orderSequence`, `customerName`, `phone` | Pricing/staff verified; **missing path-segment regex, missing duplicate `orderId` ownership check (P3-F02), `tableNumber` coerces objects (P3-F05)** |
| `GET /api/owner/customers` | [`api/owner/customers.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/owner/customers.ts) | `requireAuthenticatedUser` (`allowAnonymous: false`) + role & tenant check | Query: `tenantId`, `branchId`, `search`, `segment`, `page`, `limit` | **Secure tenant/branch/integer validation**; `search` runs safely in-memory via `.toLowerCase().includes(...)`; missing `^[A-Za-z0-9_-]+$` check on `effectiveTenantId` for Super Admin |
| `POST /api/waiter/billing/generate` | [`api/_waiter/billing/generate.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_waiter/billing/generate.ts) | `requireAuthenticatedUser` + `resolveBranchAuthorization` | `tenantId`, `branchId`, `tableId`, `tableNumber`, `sessionId`, `orderId` | Partial tenant check (`if (... && authUser.tenantId && authUser.tenantId !== cleanTenantId)` skips when `authUser.tenantId` is empty); no path-segment regex |
| `POST /api/waiter/billing/split` | [`api/_waiter/billing/split.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_waiter/billing/split.ts) | `requireAuthenticatedUser` + `resolveBranchAuthorization` | `tenantId`, `branchId`, `billId`, `splitType`, `coversCount`, `customAmountsCents`, `itemAssignments`, `seatAssignments` | **CRITICAL (P3-F01): Zero `tenantId` match check**; unvalidated `billId`/`tenantId` doc paths |
| `POST /api/waiter/billing/settle` | [`api/_waiter/billing/settle.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_waiter/billing/settle.ts) | `requireAuthenticatedUser` + `resolveBranchAuthorization` | `tenantId`, `branchId`, `billId`, `amountCents`, `paymentMethod`, `coverId`, `upiTxnRef`, `cardRef`, `roomNumber`, `notes`, `idempotencyKey` | **CRITICAL (P3-F01): Zero `tenantId` match check**; `notes` unbounded; unvalidated `billId`/`tenantId` doc paths |
| `GET /api/waiter/tables/details` & Table Actions | [`api/_waiter/tables/details.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_waiter/tables/details.ts), [`assign-waiter.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_waiter/tables/assign-waiter.ts), [`occupy.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_waiter/tables/occupy.ts), [`tableMutationHelper.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/tableMutationHelper.ts) | `requireActiveWaiterContext` | `tableId`, `tenantId`, `targetWaiterId`, `reservationId`, `expectedVersion`, `overrideReason` | Strict tenant & branch isolation; **HIGH (P3-F03): `tableId`, `targetWaiterId`, `reservationId` allow `/` subcollection paths** |
| `POST /api/waiter/service/respond`, `shift/{clocker,handover,close-request}`, `GET alerts,status,menu` | [`api/_waiter/service/respond.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_waiter/service/respond.ts), [`shift/clocker.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_waiter/shift/clocker.ts), [`shift/handover.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_waiter/shift/handover.ts) | `requireActiveWaiterContext` | `alertId`, `orderId`, `shiftId`, `handoverId`, `tableId` | Strict tenant & branch isolation; `.doc(id)` lacks slash rejection (`P3-F03`) |
| `POST /api/orders/:id/{cancel,items/bulk-status,items/:itemId/status,kot/reprint}` | [`api/waiter.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/waiter.ts) → `api/_orders/[id]/**` | `requireTenantAccess` | URL path `:id`, `:itemId` (`decodeURIComponent`), `body.tenantId`, `reason` | Tenant access verified; **`decodeURIComponent` in `api/waiter.ts:42,50` turns `%2F` into `/` for `.doc(orderId)` (P3-F03)** |
| `POST /api/payments/create-order` | [`api/payments/create-order.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/payments/create-order.ts) | `authorizePaymentActor` | `tenantId`, `orderId`, `billId`, `coverId` | Canonical server pricing; missing slash regex on IDs; raw `err.message` on 500 (`L285-L289`) |
| `GET / POST /api/payments/verify` (+ `/api/reservations/availability`) | [`api/payments/verify.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/payments/verify.ts), [`reservationAvailability.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/reservationAvailability.ts) | Public GET (rate-limited + HMAC/lookup); Auth POST (`authorizePaymentActor`) | GET: `tenant`, `order`, `date`; POST: `tenantId`, `billId`, `orderId`, `providerOrderId`, signatures | **GET strictly regex-validated (`^[A-Za-z0-9_-]{3,120}$`) & verified secure**; POST lacks slash regex on doc IDs and leaks `err.message` (`L424-L428`) |
| `POST /api/payments/razorpay/webhook` | [`api/payments/razorpay/webhook.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/payments/razorpay/webhook.ts) | `X-Razorpay-Signature` HMAC SHA-256 | Webhook event `notes.tenantId`, `notes.billId`, `providerOrderId` | Signature verified; amount/currency cross-checked; raw `err.message` on 500 (`L245-L247`) |
| `POST /api/send-email` | [`api/send-email.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/send-email.ts) | Case-specific (`assertSelfOrTenantStaffDispatch` vs `requireNonAnonymousUser`) | `type`, `email`, `items`, `tenantId`, `restaurantName`, `ownerEmail` | HTML escaped & URL allowlisted; **Case 5 open to any non-anonymous user + runtime `TypeError` leaks `err.message` (P3-F04)** |
| `POST /api/contact` | [`api/contact.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/contact.ts) | Public (rate-limited + honeypot) | `name`, `email`, `phone`, `restaurantName`, `category`, `subject`, `message` | **Verified Secure**: strict type, regex, length, category allowlist, CRLF/header-injection rejection |
| `POST /api/send-staff-invitation` & `/api/staff/activate` | [`api/send-staff-invitation.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/send-staff-invitation.ts), [`staffActivateHandler.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/staffActivateHandler.ts) | `requireTenantAccess` / `requireNonAnonymousUser` + `constantTimeEqual` | `employeeId`, `token`, `inviteUrl`, `tenantId` | Activation host allowlisted (`ALLOWED_ACTIVATION_HOSTS`), `employeeId` validated (`^[A-Za-z0-9_-]{3,128}$` in `staffActivateHandler.ts`) |
| `POST /api/auth/send-password-reset` | [`api/auth/send-password-reset.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/auth/send-password-reset.ts) | Public (IP + email rate limit) | `email`, `appUrl` | Strict email regex & max 254 chars; `ALLOWED_PUBLIC_HOSTS` allowlist prevents reset-link host poisoning |
| `GET/POST/PATCH/DELETE /api/special-benefits/admin` & `POST /eligibility` | [`api/special-benefits/admin.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/special-benefits/admin.ts), [`_eligibility.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/special-benefits/_eligibility.ts) | `requireSuperAdmin` / `requireAuthenticatedUser` | `benefitId`, `status`, `startDate`, `expiryDate`, `tenantId`, `subtotal` | Super Admin `benefitId` unvalidated path; `new Date(invalid).toISOString()` throws 500 `RangeError` (`P3-F05`) |
| `POST /api/super-admin/review-application` & `/setup` | [`api/super-admin/review-application.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/super-admin/review-application.ts), [`_setup.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/super-admin/_setup.ts) | `requireSuperAdmin` / `constantTimeEqual(SETUP_SECRET)` | `applicationId`, `action`, `notes`, `reason` | Missing slash regex on `cleanAppId` before `.doc(cleanAppId)` (`L268-L269`); raw `err.message` (`L817`) |

---

## 4. SQL Injection Assessment

- **Backend & Web Application — Verified Not Applicable / Secure:** [`package.json`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/package.json#L15-L34) contains zero SQL drivers or ORMs (`pg`, `mysql2`, `sqlite3`, `prisma`, `typeorm`, `sequelize`, `knex`). All backend persistence uses `firebase-admin` Firestore.
- **Android Applications (`PrintBridge`, `Kitchen`, `Waiter`, `Customer`) — Verified Secure:**
  - Swept all source files across `android/{app,customer,kitchen,waiter}/src` for `@Query`, `rawQuery`, `execSQL`, `SupportSQLiteQuery`, and `SimpleSQLiteQuery`.
  - **Zero `rawQuery`, `SupportSQLiteQuery`, or `SimpleSQLiteQuery` usages exist** anywhere in Android source.
  - All DAO queries in `PrintJobDao.java`, `KitchenOrderDao.java`, `KitchenOrderItemDao.java`, `KitchenSyncMetadataDao.java`, `KitchenTicketDao.java`, `PendingKitchenActionDao.java`, `WaiterAlertDao.kt`, `WaiterBillingDao.kt`, `WaiterMenuDao.kt`, and remaining `Waiter*Dao.kt` DAOs exclusively use AndroidX Room compile-time `@Query(...)` annotations with bound `:parameter` placeholders (e.g., `:jobId`, `:orderId`, `:tenantId`, `:branchId`, `:status`, `:limit`).
  - The only `db.execSQL(...)` invocations inside `android/*/src` reside in [`WaiterDatabase.kt`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/waiter/src/main/java/com/spiraldine/waiter/data/local/db/WaiterDatabase.kt#L66-L364) schema migration blocks using hardcoded `CREATE TABLE IF NOT EXISTS` / `CREATE INDEX IF NOT EXISTS` literals with zero user input concatenation.

---

## 5. NoSQL & Firestore Query Manipulation Findings

### 5.1 [CRITICAL — Confirmed] Cross-Tenant Bill Splitting & Settlement via Unchecked Client `tenantId` (`P3-F01`)
- **Affected Files:**
  - [`api/_waiter/billing/split.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_waiter/billing/split.ts#L70-L113)
  - [`api/_waiter/billing/settle.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_waiter/billing/settle.ts#L68-L145)
  - [`api/_waiter/billing/generate.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_waiter/billing/generate.ts#L81-L86) (weaker variant)
- **Root Cause:** Unlike [`requireActiveWaiterContext`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/waiterAuthMiddleware.ts#L263-L282) or [`requireTenantAccess`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/authMiddleware.ts#L458-L500), both `split.ts` and `settle.ts` call `requireAuthenticatedUser(...)`, check only `AUTHORIZED_BILLING_ROLES.has(userRole)` and `resolveBranchAuthorization({ branchId: authUser.branchId }, cleanBranchId || 'main', userRole)`, and **never compare `authUser.tenantId` against `cleanTenantId`**. They immediately build:
  ```ts
  const restaurantRef = firestore.collection('restaurants').doc(cleanTenantId);
  const billRef = restaurantRef.collection('bills').doc(cleanBillId);
  ```
- **Impact:** Any waiter, captain, cashier, manager, or owner from Restaurant A (e.g., `branchId: "main"`) can supply another restaurant's `tenantId` (`"rest-B"`) to `POST /api/waiter/billing/split` or `POST /api/waiter/billing/settle` to split bills, clear existing splits (`splitType: "CLEAR"`), forge cash/UPI/card settlements, insert fraudulent `transactions`, mark Restaurant B orders `COMPLETED`/`paid`, and flip Restaurant B tables to `cleaning`. Verified locally in **Test T5** (`200 OK` on both `split` and `settle`, `rest-B/bills/BILL-B1.paymentStatus === "paid"`).
- **Related Gap:** [`api/_waiter/billing/generate.ts:81`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_waiter/billing/generate.ts#L81) uses `if (userRole !== 'super_admin' && authUser.tenantId && authUser.tenantId !== cleanTenantId)`, which fails open if a staff user record lacks `tenantId`.

### 5.2 [HIGH — Confirmed] Cross-Customer IDOR & Data Leak via Duplicate `orderId` Fast-Path (`P3-F02`)
- **Affected File:** [`api/orders/create.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/orders/create.ts#L388-L419) (paired with `allowAnonymous: true` at `L163`).
- **Root Cause:** Lines `388-405` construct `targetOrderId = rawOrderId || cleanIdempotencyKey || ...` from client-supplied `body.orderId`, fetch `restaurants/{cleanTenantId}/orders/{targetOrderId}`, and when `existingOrderSnap.exists` is true, immediately return `200 OK`:
  ```ts
  return res.status(200).json({
    success: true,
    orderId: targetOrderId,
    order: { ...existingData, id: targetOrderId, orderId: targetOrderId },
    kotTicketId: existingData.kotTicketId || null,
    isDuplicate: true,
  });
  ```
- **Impact:** Any unprivileged or anonymous user (`allowAnonymous: true`) knowing or guessing a tenant's predictable order ID (e.g., `ORD-YYYYMMDD-*`) and supplying any non-empty `items` array with a `tableNumber` receives the victim's full order document (`customerName`, `phone`, `items`, `sessionId`, `total`, `kotTicketId`) without `existingData.customerId === authUser.uid` or staff authorization. Verified in **Test T1** (`status=200`, leaked `customerName="Victim Priya"`, `phone="+919999988888"`).

### 5.3 [HIGH — Confirmed] Firestore Document Path Injection / Subcollection Traversal (`P3-F03`)
- **Affected Files:**
  - [`api/orders/create.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/orders/create.ts#L305-L582) (`tenantId`, `tableId`, `orderId`, `itemId`, `variantId`, `addonId`, `sessionId`)
  - [`api/_waiter/tables/details.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_waiter/tables/details.ts#L72) (`db.doc('restaurants/${ctx.tenantId}/tables/${tableId}')`)
  - [`api/waiter.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/waiter.ts#L42-L50) → [`api/_orders/[id]/cancel.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_orders/%5Bid%5D/cancel.ts#L44), [`bulk-status.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_orders/%5Bid%5D/items/bulk-status.ts), [`status.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_orders/%5Bid%5D/items/%5BitemId%5D/status.ts), [`kot/reprint.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_orders/%5Bid%5D/kot/reprint.ts)
  - [`api/payments/create-order.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/payments/create-order.ts#L82-L96), [`api/payments/verify.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/payments/verify.ts#L238-L266) (POST handler), [`api/special-benefits/admin.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/special-benefits/admin.ts#L46), [`api/super-admin/review-application.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/super-admin/review-application.ts#L268-L269), and `_waiter/{service/respond,shift/clocker,shift/handover,tables/assign-waiter}.ts`.
- **Root Cause:** While `GET /api/payments/verify` (`L50`), [`reservationAvailability.ts:37`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/reservationAvailability.ts#L37), and `GET /api/staff/activate` enforce `^[A-Za-z0-9_-]{3,120}$` regex allowlists, almost all other endpoints only verify `typeof x === 'string' && x.trim().length > 0`. In Firestore Admin SDK, `.doc("DOC1/subcol/DOC2")` or `db.doc(".../${id}")` interprets `/` as hierarchy separators! Additionally, [`api/waiter.ts:42,50`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/waiter.ts#L42-L50) calls `decodeURIComponent(orderId)` **after** splitting URL `/` segments, converting `%2F` directly into `/` inside `req.query.id` before calling order handlers.
- **Impact:** Passing even-segment paths containing `/` causes writes or reads against arbitrary nested subcollections (verified in **Test T2** writing `restaurants/rest-A/orders/ORD-SAFE/nestedCol/DOC-X`, **Test T7** reading `restaurants/rest-A/tables/TBL-1/secretSub/DOC-S`, and **Test T14** decoding `/api/orders/ORD1%2FsecretSub%2FDOC2/cancel`), while odd-segment paths or `.` / `..` throw unhandled Firestore SDK `resource path` exceptions returned to clients (`400`/`500`). Note: `api/_waiter/tables/details.ts` partially limits T7 impact by projecting a fixed output allowlist (`tableId`, `tableNumber`, `notes`, `customerPhone`, etc.) rather than spreading raw `...data`.

### 5.4 [MEDIUM — Audit Observation] Customer `branchId` Spoofable in `POST /api/orders/create`
- In [`api/orders/create.ts:945`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/orders/create.ts#L945), `branchId` defaults to `typeof body.branchId === 'string' && body.branchId ? body.branchId : 'main'`. While staff callers have `branchAuth` checked (`L202-L209`), an anonymous/customer caller can specify any arbitrary `branchId` string instead of resolving `existingTableData.branchId`, affecting branch-filtered owner/waiter dashboards.

### 5.5 Verified Secure NoSQL Query Patterns
- **Operator Injection (`$ne`, `$gt`, `$regex`, `$where`) Blocked:** Unlike MongoDB, Firebase Firestore Admin `.where(field, op, value)` requires a fixed string comparison operator; all audited `.where()` calls (`create.ts:729,736`, `specialBenefitsService.ts:65,78,93`, `shift/clocker.ts:109`, `shift/handover.ts:99`) check `typeof val === 'string'` or derive `uid` from `VerifiedAuthContext` before querying, or perform search filtering in-memory (`api/owner/customers.ts` uses `.toLowerCase().includes(querySearch)`). Object operators (`{ "$ne": "" }`) on `tenantId` are rejected `400` (**Test T4**).
- **Authoritative Server-Side Pricing & Staff Attribution:** Verified by inspection and **Tests T3a/T3b** that `POST /api/orders/create` rejects unauthorized custom discounts (`400`), ignores manipulated item `pricePerUnit`/`total` and client `subtotal`/`tax`/`serviceCharge`, recalculates from Firestore menu documents, and strips forged `staffId`/`createdByStaffId` fields.

---

## 6. Backend Input Validation Gaps

1. **`tableNumber` Object Coercion (`P3-F05` — Confirmed Medium):** In [`api/orders/create.ts:301`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/orders/create.ts#L301), `tableNumber` lacks a `typeof === 'string' || typeof === 'number'` guard (`!tableNumber` passes for any object `{ $gt: "" }`). `String(tableNumber)` coerces objects into `"[object Object]"`, creating/reading `tables/TBL-[object Object]` (**Test T4**).
2. **Open `admin_registration` Email Endpoint & Unguarded Type Crashes (`P3-F04` — Confirmed Medium):** In [`api/send-email.ts:314-404`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/send-email.ts#L314-L404), Case 5 (`admin_registration`) only checks `requireNonAnonymousUser(req)` and logs/sends admin registration alerts using caller-supplied `tenantId`, `applicationId`, `restaurantName`, `ownerEmail`, and `ownerName` with no ownership or Super Admin check. Across Cases 1–6 (`L173-L478`), calling `.trim()` / `.map()` without `typeof === 'string'` / `Array.isArray` type checks throws unhandled `TypeError` caught and returned as `err.message`.
3. **Unhandled `new Date(invalid).toISOString()` `RangeError` (`P3-F05` — Confirmed Low/Medium):** In [`api/special-benefits/admin.ts:169,174,318,323`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/special-benefits/admin.ts#L169-L323), malformed `startDate`/`expiryDate` strings crash `new Date(...).toISOString()` with `RangeError: Invalid time value`, returning HTTP `500` with `error.message` (mitigated by `requireSuperAdmin` guard).
4. **Numeric Edge Cases & Unbounded String Lengths:**
   - **Verified Secure:** `POST /api/orders/create` rejects negative/float/NaN `count` and `count > 100` (`L441-L453`, **Test T13**); `GET /api/owner/customers` rejects non-integer/negative `page` and `limit` (`L133-L142`, **Test T8**); `api/_waiter/billing/settle.ts:91` rejects non-integer/`<= 0` `amountCents`.
   - **Gaps:** `api/orders/create.ts` does not bound lengths on `customerName`, `phone`, `specialInstructions`, `tableName`, or `couponCode`, and `api/_waiter/billing/settle.ts:286` allows unbounded `body.notes` (`String(body.notes)`). `api/special-benefits/_eligibility.ts:58` accepts `Infinity` (`typeof Infinity === 'number' && Infinity > 0`).
5. **JSON & Prototype Pollution Handling:**
   - Standard Express/Vercel `JSON.parse` does not modify `Object.prototype` (**Test T11**: `({}).pollutedAdmin === undefined`), and [`contactValidation.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/email/contactValidation.ts) + [`api/contact.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/contact.ts) safely return `400` on malformed JSON strings (**Test T12**) and CRLF/header-injection inputs (**Test T9**).
   - However, [`deepSanitize`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/firebaseAdmin.ts) strips `undefined` values on plain objects without stripping `__proto__`, `constructor`, or `prototype` keys or guarding against `NaN`/`Infinity` floats when persisting objects.
6. **Verbose Error Leakage (`P3-F07` — Confirmed Low):** Catch blocks in `api/orders/create.ts:1232-1237`, `api/send-email.ts:475-478`, `api/payments/create-order.ts:285-289`, `api/payments/verify.ts:424-428`, `api/payments/razorpay/webhook.ts:245-247`, `api/special-benefits/admin.ts:383-385`, `api/_orders/[id]/kot/reprint.ts:119`, `api/_orders/[id]/cancel.ts:224`, and `_waiter/billing/{generate,split,settle}.ts` return raw `err.message` in JSON error responses.

---

## 7. Frontend & Android Input Serialization, XSS, Redirect & WebView Findings

### 7.1 [MEDIUM — Confirmed] Unescaped HTML Interpolation in Android `WebView` Print Pipeline (`P3-F06`)
- **Affected File:** [`android/customer/src/main/java/com/spiralworld/spiraldine/ui/screens/ReceiptScreen.kt`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/customer/src/main/java/com/spiralworld/spiraldine/ui/screens/ReceiptScreen.kt#L157-L166) & [`L621-L694`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/customer/src/main/java/com/spiralworld/spiraldine/ui/screens/ReceiptScreen.kt#L621-L694).
- **Root Cause:** `generatePrintableHtml(...)` directly interpolates `order.orderId`, `restaurantName`, `restaurantAddress`, `billId`, `tableLabel`, `paymentStatus`, `paymentMethod`, and each `it.name` into an HTML document passed to `webView.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)` **without calling `TextUtils.htmlEncode(...)`**.
- **Risk Assessment:** Android `WebView` leaves `javaScriptEnabled = false` by default (preventing script execution), and `addJavascriptInterface` is not used anywhere in the Android codebase. However, malicious characters (`<img ...>`, `<style>`, markup tags) inside restaurant profile names, addresses, or menu item names inject arbitrary HTML/CSS into the customer's rendered print preview/PDF output.

### 7.2 [LOW — Potential] Unvalidated `redirect` Query Parameter in Web Customer Login (`P3-F08`)
- **Affected File:** [`src/apps/customer/pages/CustomerLogin.tsx`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/src/apps/customer/pages/CustomerLogin.tsx#L78-L89) (`L367`, `L449`).
- **Root Cause:** `getSuccessRedirect()` reads `searchParams.get('redirect')` directly and passes it to React Router `navigate(getSuccessRedirect(), { replace: true })` without enforcing a same-origin leading single slash (`/^\/[^\/]/`). While React Router `navigate()` treats paths internally rather than performing top-level cross-origin `window.location` redirects, arbitrary internal route redirection (including forcing navigation to unintended customer/portal flows via phishing links) is possible.

### 7.3 Verified Secure Client-Side Sinks
- **Web Print Windows & Email Templates:** Audited every `document.write(...)`, `dangerouslySetInnerHTML`, `window.open`, and `window.location.href` occurrence across `src/`:
  - `src/shared/services/kotPrintService.ts`, `src/apps/owner/components/StaffShiftApprovalsCard.tsx`, `src/apps/owner/pages/OwnerTablesManager.tsx`, `src/apps/owner/waiter/WaiterAssignedTablesPage.tsx`, `src/apps/owner/waiter/WaiterShiftReportPage.tsx`, `src/shared/utils/exportUtils.ts`, and `src/shared/services/vendorPurchaseOrderService.ts` (`PurchaseOrdersTab.tsx:689`) all sanitize dynamic strings using `escapeHtml(...)`.
  - Backend email renderers (`src/services/email/emailTemplates.ts`, `approvalEmailTemplate.ts`) apply `escapeHtml(...)` and `sanitizeSafeHttpUrl(...)`.
  - [`CanonicalBillModal.tsx:704`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/src/shared/ui/billing/CanonicalBillModal.tsx#L704) renders `qrSvg` from [`qrCode.ts:256-277`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/src/shared/utils/qrCode.ts#L256-L277), which emits only deterministic `<svg>` / `<rect>` / numeric `<path d="M...">` geometry derived from a Reed-Solomon QR boolean matrix.
  - [`WorkspaceGuard.tsx:43`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/src/routes/WorkspaceGuard.tsx#L43) injects only a static `@keyframes` CSS block.
  - Zero `eval(` or `new Function(` calls exist in `src/`.
- **Android QR Deep-Link Parser:** [`QrParser.kt:163-185`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/android/customer/src/main/java/com/spiralworld/spiraldine/data/repository/QrParser.kt#L163-L185) strictly validates scanned QR URLs, `spiraldine://` deep links, JSON payloads, and shorthands against `^[a-zA-Z0-9_-]{2,64}$` (tenant ID) and `^[a-zA-Z0-9_-]{1,32}$` (table ID/number) before constructing Firestore document references.
- **Dynamic Client Firestore Paths in React (`src/`):** Pages such as [`ActiveDiningSessionPage.tsx:60-125`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/src/apps/customer/pages/ActiveDiningSessionPage.tsx#L60-L125) pass URL params (`useParams()`) directly to client SDK `doc(db, ...)` without pre-validation, which is enforced server-side by the hardened `firestore.rules` but would benefit from client-side ID format checks for cleaner error handling.

---

## 8. Proof-of-Concept & Non-Destructive Test Results

A temporary isolated verification harness (`scratch/prompt3-injection-verification.ts`, bundled via `esbuild` and executed on Node.js `v26.13.1` using injected mock Firestore + mock `AuthDependencies` against unmodified repository handlers) passed **15/15 assertions**:

| Test ID | Target Handler / Module | Payload / Condition Tested | Observed Result |
|---|---|---|---|
| `T1` | `api/orders/create.ts` | Anonymous token submits existing `orderId: "ORD-VICTIM-1"` | **Confirmed Vuln:** `status=200`, `isDuplicate=true`, leaked `customerName="Victim Priya"`, `phone="+919999988888"` |
| `T2` | `api/orders/create.ts` | Customer submits `orderId: "ORD-SAFE/nestedCol/DOC-X"` | **Confirmed Vuln:** `status=200`, `wroteNestedSubcollection=true` inside `restaurants/rest-A/orders/ORD-SAFE/nestedCol/DOC-X` |
| `T3a` | `api/orders/create.ts` | Customer submits `discount: 9999` without valid coupon | **Secure:** `status=400`, `Custom discount without a valid coupon code is not allowed.` |
| `T3b` | `api/orders/create.ts` | Customer submits tampered `pricePerUnit: 1`, `total: 1`, `staffId: "forged-staff"` | **Secure:** `status=200`, server recomputes `subtotal=500`, `total=550`, `createdByStaffId=undefined` |
| `T4` | `api/orders/create.ts` | Operator objects `{ $ne: "" }` in `tenantId`; `{ $gt: "" }` in `tableNumber` | **Mixed:** `tenantObjStatus=400` (blocked); `tableObjStatus=200`, `tableId="TBL-[object Object]"` |
| `T5` | `api/_waiter/billing/{split,settle}.ts` | Waiter in `rest-A` sends `tenantId: "rest-B"`, `branchId: "main"`, `billId: "BILL-B1"` | **Confirmed Vuln:** `splitStatus=200`, `settleStatus=200`, `rest-B/bills/BILL-B1` marked `paymentStatus="paid"` |
| `T6` | `api/_waiter/tables/details.ts` | Waiter in `rest-A` queries `tenantId=rest-B` | **Secure:** `status=403`, `code=TENANT_ACCESS_DENIED` |
| `T7` | `api/_waiter/tables/details.ts` | Waiter in `rest-A` queries `tableId="TBL-1/secretSub/DOC-S"` | **Confirmed Vuln (Path Traversal):** `status=200`, `notes="leaked-subdoc"` |
| `T8` | `api/owner/customers.ts` | Owner A queries `tenantId=rest-B`; Owner A queries `page=1.5` | **Secure:** `crossTenantStatus=403`, `badPageStatus=400` |
| `T9` | `api/_lib/email/contactValidation.ts` | CRLF (`Alice\r\nBcc: evil@evil.com`) and `{ $ne: "" }` in `name` | **Secure:** `crlfCode=VALIDATION_ERROR`, `objCode=VALIDATION_ERROR` |
| `T10` | `api/payments/verify.ts` (GET) | `tenant="rest-A/orders"`, `order="ORD1"` | **Secure:** `status=400`, `Invalid verification parameters.` |
| `T11` | `api/orders/create.ts` | JSON containing `"__proto__": {"pollutedAdmin": true}` | **Secure (Prototype intact):** `Object.prototype.pollutedAdmin=false`, `orderStatus=200` |
| `T12` | `api/contact.ts` | Malformed JSON body `"{bad-json"` | **Secure:** `status=400`, handles error cleanly without crash |
| `T13` | `api/orders/create.ts` | `count: -2`, `count: 1.5`, `orderSequence: "not-a-number"` | **Partial Secure:** `negCount=400`, `floatCount=400`, `orderSequence` defaults safely to `1` (`status=200`) |
| `T14` | `api/waiter.ts` | `POST /api/orders/ORD1%2FsecretSub%2FDOC2/cancel` | **Confirmed Path Decode:** `req.query.id` decoded to `"ORD1/secretSub/DOC2"` prior to handler execution (`401` on missing auth) |

---

## 9. Prioritized Remediation Roadmap

1. **P0 — Critical (Immediate): Enforce Strict Tenant Isolation on Billing Endpoints (`P3-F01`)**
   - Migrate `api/_waiter/billing/split.ts`, `settle.ts`, and `generate.ts` to use `requireActiveWaiterContext` / `requireTenantAccess(req, cleanTenantId, ...)` (ensuring super-admin bypasses only when verified `ctx.isSuperAdmin === true`, and failing closed whenever `authUser.tenantId` is missing or `!== cleanTenantId`).
2. **P1 — High: Fix Cross-Customer Duplicate `orderId` Fast-Path (`P3-F02`)**
   - In `api/orders/create.ts:405-419`, require ownership proof before returning an existing order: allow returning `existingData` only if caller is authorized staff of `cleanTenantId`, OR `!authUser.isAnonymous && existingData.customerId === authUser.uid`, OR a matching server-verified `idempotencyKey` record belonging to `authUser.uid` (`checkIdempotency`). Reject conflicting `orderId` collisions with `409 Conflict` (`ORDER_ID_ALREADY_EXISTS`) without disclosing `existingData`.
3. **P1 — High: Enforce Canonical Document ID Allowlist Across All API Endpoints (`P3-F03`)**
   - Introduce a shared validator `assertValidDocId(id, label)` matching `/^[A-Za-z0-9_-]{1,128}$/` (disallowing `/`, `.`, `..`, `%`, whitespace, and non-strings) and enforce it on every `tenantId`, `branchId`, `tableId`, `orderId`, `itemId`, `billId`, `sessionId`, `reservationId`, `benefitId`, `applicationId`, and `targetWaiterId` across `api/orders/create.ts`, `api/waiter.ts` (`resolveNormalizedRoute`), `api/_orders/**`, `api/_waiter/**`, `api/payments/**`, `api/special-benefits/admin.ts`, and `api/super-admin/review-application.ts`.
4. **P2 — Medium: Harden Input Schema Validation & Restrict `send-email` Case 5 (`P3-F04`, `P3-F05`, `P3-F06`)**
   - Gate `admin_registration` in `api/send-email.ts` to server-side onboarding/review workflows or owner/super-admin verification instead of arbitrary non-anonymous users; enforce strict `typeof` and length caps across all `send-email.ts`, `orders/create.ts` (`tableNumber`, `customerName`, `phone`, `branchId` resolved authoritatively from table/restaurant doc), and `special-benefits/admin.ts` (`!Number.isNaN(parsedDate.getTime())`).
   - Strip `__proto__`, `constructor`, and `prototype` keys and reject non-finite numbers (`NaN`/`Infinity`) inside `deepSanitize` (`api/_lib/firebaseAdmin.ts`).
   - Wrap all dynamic string interpolations inside `ReceiptScreen.kt` `generatePrintableHtml(...)` with `android.text.TextUtils.htmlEncode(...)`.
5. **P3 — Low: Sanitize Production Error Responses & Login Redirects (`P3-F07`, `P3-F08`)**
   - Replace raw `err.message` / `error.message` returns on HTTP 500 blocks with generic error strings + opaque correlation IDs while logging details server-side.
   - Validate `searchParams.get('redirect')` in `CustomerLogin.tsx` against `/^\/(?!\/)[\w\-./?=&%#]*$/` before calling `navigate(...)`.

---

## 10. Audit Methodology & Clean State Attestation

- **Methodology:** Manual security code review of all serverless handlers (`api/**`), middleware, HTML/email renderers, frontend React pages/services (`src/**`), and Android modules (`android/**`); cross-repository static pattern sweeps (`Select-String`); and execution of 15 automated test assertions (`prompt3-injection-verification.ts`) against unmodified handlers.
- **Verification:** Re-verified `git branch --show-current` (`security/firestore-access-control-fixes`), `git rev-parse --short HEAD` (`d6c6976`), and `git status --short` (no tracked source, rules, Android, or config files altered).
