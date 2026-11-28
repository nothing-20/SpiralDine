# SPIRALDINE PHASE 1: COMPREHENSIVE INFRASTRUCTURE VERIFICATION & SECURITY REASSESSMENT REPORT
**Authoritative Architectural Reconciliation, Static Code Verification & Security Audit**
*Audit Date: November 17, 2026 | Mode: STRICTLY READ-ONLY | Status: COMPLETED*
*Auditor Roles: Senior Software Architect, Cloud Infrastructure Engineer, Firebase Security Specialist, Backend Security Auditor & SRE*
*Production Targets: Domain: `dine.spiralworld.in` | Firebase Project: `spiral-restaurant-saas-v1` | Storage: `spiral-restaurant-saas-v1.firebasestorage.app`*

---

## 1. Executive Summary

This Phase 1 Verification and Security Reassessment establishes the authoritative ground truth of the SpiralDine SaaS platform. By systematically reconciling the November 17 Infrastructure Audit against the current active codebase (`feature/custom-password-reset`), git history, production build artifacts, and earlier development waves (Wave 2A Backend Security, Phone OTP Authentication, and Security Rules Hardening), this assessment distinguishes verified problems from resolved defects, partial implementations, and regressions.

### Key Architectural & Reconciled Verdicts:
1. **Critical Reconciliations — Major Previous Fixes Confirmed Present in Active Code**:
   - **Super Admin Auth Bypass**: **RESOLVED IN ACTIVE CODE**. `api/super-admin/review-application.ts:236` enforces strict cryptographic signature verification via `requireSuperAdmin` against Google's public x509 certificates (`securetoken@system.gserviceaccount.com`). The raw unverified base64url decode was completely removed in Wave 2A.
   - **Payment Endpoint Authentication**: **RESOLVED IN ACTIVE CODE**. Both `api/payments/create-order.ts:149` and `api/payments/verify.ts:106` enforce mandatory Firebase ID token verification and tenant/customer authorization via `authorizePaymentActor()`.
   - **Payment Settlement Race Condition & Ledger Duplication**: **RESOLVED IN ACTIVE CODE**. `serverBillingService.ts:39-165` executes payment settlement inside an atomic `adminDb.runTransaction()` using deterministic ledger IDs (`TXN-${cleanBillId}`) and idempotency checks.
   - **Razorpay Webhook Lookup & Secret Handling**: **RESOLVED IN ACTIVE CODE**. `api/payments/razorpay/webhook.ts:126` queries `adminDb.collectionGroup('paymentAttempts')` for reliable attempt resolution, and unconfigured webhook secrets return HTTP 500 (not false HTTP 200 ACKs).
   - **Storage Rules Hardening**: **RESOLVED IN ACTIVE LOCAL CODE**. `storage.rules` strictly restricts branding and menu uploads to tenant managers, validates MIME types (`image/(png|jpeg|jpg|webp)`), enforces file size limits (2MB logo, 5MB covers/items), and mandates filename prefix patterns.
   - **Phone OTP Authentication & Customer Provisioning**: **RESOLVED IN ACTIVE CODE**. `src/shared/firebase/auth.ts:229-335` implements atomic profile provisioning via `runTransaction()` with staff-role collision protection, preserving wallet balances and loyalty points.

2. **Persistent Critical Vulnerabilities (Immediate Remediation Required)**:
   - **Direct Client-Side Order Creation Bypassing Server Pricing**: Despite the presence of a secure serverless endpoint (`/api/orders/create`), the primary dining QR ordering interface (`CustomerMenu.tsx:880-1066`) and POS walk-in modal (`WalkInOrderModal.tsx:134`) **never invoke the serverless API**. They calculate totals in browser JavaScript and write directly to Firestore via `setDoc()`.
   - **Permissive Firestore Order Rules**: `firestore.rules:489-492` permits client creation of orders checking only that `total >= 0 && subtotal >= 0 && tax >= 0 && discount >= 0`. Any customer can submit arbitrary order prices directly from DevTools.
   - **Restaurant Tenant Hijacking in Security Rules (`firestore.rules:446`)**: `allow write` on `/restaurants/{tenantId}` checks `request.resource.data.ownerUid == request.auth.uid` without verifying existing document ownership, enabling any signed-in user to overwrite an existing restaurant document and claim ownership.
   - **User Directory Enumeration (`firestore.rules:248`)**: `/users/{userId}` allows `read: if isAuth();`. Because anonymous QR diners pass `isAuth()`, guest diners can harvest user profiles across all restaurants platform-wide.

3. **Infrastructure & Platform Topology**:
   - **Vercel Plan**: Project is assigned to team organization `team_BtqDuPnLjhqT93gk5l0Cg6ss` running Node.js 24.x. Exactly **12 serverless functions** are built (`api/health.ts` is excluded via `.vercelignore`).
   - **Cloud Functions Redundancy**: 8 Cloud Functions in `functions/src/index.ts` exist as uncalled, parallel legacy duplicates of Vercel APIs. No frontend or Android component invokes them via `httpsCallable`.
   - **Android Ecosystem Divergence**: Native Android customer app still uses hardcoded `https://spiral-dine.vercel.app` and mock payment tokens (`"sig_verified_mock_token"`). PrintBridge streams the entire historical `kitchenTickets` collection on startup, creating memory exhaustion risks.

---

## 2. Current Architecture

SpiralDine is a multi-tenant restaurant SaaS platform featuring:
- **Web Frontend**: React 18, TypeScript, Vite SPA hosted on Vercel.
- **Serverless API Layer**: 12 Node.js 24.x Vercel Serverless Functions running under AWS Lambda/Vercel orchestration.
- **Database & Identity Layer**: Google Cloud Firestore (Native Mode, `asia-south1` Mumbai) and Firebase Authentication.
- **Object Storage**: Google Cloud Storage bucket `spiral-restaurant-saas-v1.firebasestorage.app`.
- **Payment Gateway**: Razorpay Payment Gateway (Orders API, Webhooks, Standard Checkout JS).
- **Mobile Client Ecosystem**: 3 native Kotlin Android modules (Customer App, Owner App, ESC/POS PrintBridge).

---

## 3. Current Deployment and Environment Status

| Environment / Service | Identifier / Target | Active Status | Configuration Source |
|---|---|---|---|
| **Production Web Domain** | `dine.spiralworld.in` | ACTIVE | Vercel Custom Domain (CNAME / ALIAS) |
| **Vercel Project** | `prj_pnl4TaDSHhNe5rwEpML7yXfjOu7b` (`spiraldine`) | ACTIVE | Team: `team_BtqDuPnLjhqT93gk5l0Cg6ss` |
| **Vercel Node Runtime** | Node.js 24.x (`nodejs24.x`) | ACTIVE | `.vercel/project.json`, `.vc-config.json` |
| **Serverless Functions** | 12 compiled functions (`api/*.func`) | ACTIVE | `.vercel/output/functions/api/` |
| **Google Cloud Project** | `spiral-restaurant-saas-v1` | ACTIVE | `firebase.json`, `.firebaserc` |
| **Cloud Firestore** | Native mode (`asia-south1`) | ACTIVE | `firestore.rules` deployed |
| **Firebase Storage** | `spiral-restaurant-saas-v1.firebasestorage.app` | ACTIVE | `storage.rules` in repo |
| **Firebase Cloud Functions** | `functions/` (Node 18) | UNUSED / PARALLEL | `functions/src/index.ts` (No client calls) |
| **Git Active Branch** | `feature/custom-password-reset` | ACTIVE | Up to date with origin |

---

## 4. Reconciliation with November 17 Audit

### 4.1 Wave 2A Backend Security
- **Centralized Firebase Admin SDK**: **VERIFIED FIXED**. `api/_lib/firebaseAdmin.ts` initializes and exports `adminDb` and `adminAuth` via service account credentials (`FIREBASE_SERVICE_ACCOUNT` or Google Application Default Credentials) with robust error reporting.
- **Cryptographic Firebase ID Token Signature Verification**: **VERIFIED FIXED**. `api/_lib/authMiddleware.ts:98-199` implements `verifyFirebaseIdTokenDirect()`, which downloads Google's official public x509 certificates (`https://www.googleapis.com/robot/v1/metadata/x509/securetoken@system.gserviceaccount.com`), caches them based on `max-age`, and cryptographically verifies token RS256 signatures using Node.js `crypto.verify('RSA-SHA256')`.
- **Removal of Unsigned JWT Super Admin Bypass**: **VERIFIED FIXED**. In `api/super-admin/review-application.ts:236`, the legacy base64url parsing was removed. Authorization is gated by `await requireSuperAdmin(req)`, which verifies cryptographic signatures and requires `isSuperAdmin: true` or `role === 'super_admin'`.
- **Removal of Unsafe Authentication Fallbacks**: **VERIFIED FIXED**. In `api/orders/create.ts:99`, the endpoint requires `await requireAuthenticatedUser(req, { allowAnonymous: true })`. All fail-open unverified base64 decoding was eliminated.
- **Protected Staff Invitation Endpoint**: **PARTIALLY FIXED**. `api/send-staff-invitation.ts:55` now enforces `requireNonAnonymousUser(req)`, rejecting unauthenticated and anonymous users. However, it does not yet verify whether the caller has manager/owner authority for the target `tenantId`.
- **Protected Email Endpoints**: **PARTIALLY FIXED**. `api/send-email.ts:276` enforces `requireSuperAdmin` for `restaurant_application_approved` and line 181 enforces `requireNonAnonymousUser` for `admin_registration`. However, transactional email types (`welcome`, `invoice`, `order_confirmation`, `reservation`) remain unauthenticated public relays.
- **Secure Serverless Order Creation**: **FIXED ON API / UNRESOLVED ON CLIENT**. `/api/orders/create` correctly validates tokens, canonical prices, and writes via Admin SDK. However, `CustomerMenu.tsx` and `WalkInOrderModal.tsx` bypass this endpoint entirely.
- **Fail-Closed Authorization**: **VERIFIED FIXED**. `authMiddleware.ts` defines custom `AuthError` classes and `handleAuthError()` returns strict 401/403 HTTP status codes.

### 4.2 Phone OTP Authentication
- **reCAPTCHA Lifecycle & CSP**: **VERIFIED FIXED**. `src/shared/firebase/auth.ts:456-469` binds reCAPTCHA to container elements cleanly with reset handling. `vercel.json:81` includes Google reCAPTCHA domains in script, connect, and frame CSP directives.
- **Anonymous-to-Phone Account Linking**: **VERIFIED FIXED**. `linkWithCredential` and `linkPhoneWithCredential` (`auth.ts:353-370, 498-505`) preserve user UIDs, dining sessions, and order history upon phone verification.
- **Conflict Handling**: **VERIFIED FIXED**. Explicit handling for `auth/credential-already-in-use` and `auth/email-already-in-use`.
- **Atomic Customer Profile Provisioning**: **VERIFIED FIXED**. `ensureCustomerProfile()` (`auth.ts:229-335`) runs inside `runTransaction()`, checks role precedence (throwing `STAFF_ACCOUNT_CANNOT_BE_CUSTOMER` if a staff account attempts to downgrade), preserves existing wallet balances and loyalty points, and atomically updates both `customers/{uid}` and `users/{uid}`.

### 4.3 Firestore Security Rules
- **Privileged Role Self-Assignment**: **VERIFIED FIXED**. `firestore.rules:255-267` restricts customer self-creation strictly to `role: 'customer'`, empty tenantId, and an explicit field allowlist. Role updates are strictly immutable (`line 299`).
- **Customer Financial Balances Protected**: **VERIFIED FIXED**. `firestore.rules:343-344` forces `walletBalance == 0 && loyaltyPoints == 0` on creation; lines 365-366 enforce exact immutability on updates.
- **Tenant ID Immutability**: **VERIFIED FIXED**. `firestore.rules:339, 367` prevents customer tenant hopping.
- **Customer Profile Update Allowlist**: **VERIFIED FIXED**. `firestore.rules:369-374` restricts customer updates strictly to non-privileged fields using `diff(resource.data).affectedKeys().hasOnly([...])`.
- **Restaurant Ownership Hijacking**: **REGRESSION / UNRESOLVED**. `firestore.rules:446` allows `write` if `request.resource.data.ownerUid == request.auth.uid` without checking whether the document exists, permitting existing restaurant document takeover.
- **User Directory Enumeration**: **UNRESOLVED**. `firestore.rules:248` permits any authenticated user (including anonymous diners) to read all user documents platform-wide.

### 4.4 Firebase Storage Security
- **Tenant-Restricted Uploads**: **VERIFIED FIXED**. `storage.rules:80-122` scopes all uploads under `/restaurants/{tenantId}/` and requires `isTenantManager(tenantId)`.
- **File Size Restrictions**: **VERIFIED FIXED**. `storage.rules:86-87` enforces `<= 2MB` for logos and `<= 5MB` for covers, items, and gallery images.
- **MIME Type Validation**: **VERIFIED FIXED**. `storage.rules:64` restricts uploads strictly to `image/(png|jpeg|jpg|webp)`.
- **Filename Prefix Validation**: **VERIFIED FIXED**. `storage.rules:86-87` requires branding files to match `^logo_.*` or `^cover_.*`.
- **Public Reads Restricted to Appropriate Paths**: **VERIFIED FIXED**. `allow get: if true;` is limited to individual assets; directory `list` requires `isTenantManager(tenantId)`.
- **Deployment Status**: **NEEDS LIVE VERIFICATION**. Local rules file is verified; production deployment status must be confirmed via Firebase CLI.

---

## 5. Detailed Authentication & Security Findings

1. **Unsigned JWT Super Admin Bypass**: **FIXED IN CODE**.
   - Verified file: `api/super-admin/review-application.ts:236`.
   - The endpoint uses `requireSuperAdmin(req)`, which strictly verifies cryptographic signatures using Google public x509 certs. Raw base64 decoding was removed.
2. **Fail-Open Authentication**: **FIXED IN CODE**.
   - Verified files: `api/orders/create.ts:99`, `api/super-admin/review-application.ts:236`, `api/payments/create-order.ts:149`, `api/payments/verify.ts:106`.
   - All serverless endpoints now use `authMiddleware.ts` with fail-closed semantics (`AuthError` -> HTTP 401/403).
3. **Hardcoded Fallback Credentials**: **UNRESOLVED (LOW SEVERITY)**.
   - Verified file: `api/_lib/firebaseServer.ts:43-44`.
   - Hardcoded strings `'dev-admin-reset@restaurantos.internal'` and `'DevResetSecret123!'` remain present as fallback credentials in the legacy client SDK server helper.
4. **Missing Payment Authorization Middleware**: **FIXED IN CODE**.
   - Verified files: `api/payments/create-order.ts:149-156`, `api/payments/verify.ts:106-113`.
   - Both endpoints execute `authorizePaymentActor()`, enforcing token verification, tenant alignment, and customer/staff role authorization.
5. **Staff Invitation Token Exposure**: **PARTIALLY FIXED**.
   - Verified file: `firestore.rules:408`.
   - Rule allows `get` if `isAuth() || resource.data.activationStatus in ['invited', 'activated']`. An unauthenticated actor can fetch an individual employee document by ID and read `invitationToken`. However, collection-wide listing is restricted to authenticated staff (`line 409-412`).
6. **Cross-Tenant User Directory Enumeration**: **UNRESOLVED (CRITICAL)**.
   - Verified file: `firestore.rules:248`.
   - `/users/{userId}` allows `read: if isAuth();`. Because anonymous guest diners authenticate via Firebase Anonymous Auth, any diner scanning a QR code passes `isAuth()` and can query and extract all user profiles platform-wide.
7. **Restaurant Tenant Ownership Hijacking**: **REGRESSION / UNRESOLVED (CRITICAL)**.
   - Verified file: `firestore.rules:446`.
   - Rule on `/restaurants/{tenantId}` allows `write: if isAuth() && (isSuperAdmin() || isTenantManager(tenantId) || request.resource.data.ownerUid == request.auth.uid)`.
   - Because `write` covers `update` and does not verify that the target document is new (`resource == null`), any authenticated user can send an update setting `ownerUid: request.auth.uid` on any operational restaurant.

---

## 6. Financial Integrity Findings

### 6.1 Direct Client-Side Order Creation (Critical Gap)
- **Status**: **UNRESOLVED (CRITICAL)**.
- **Affected Files**: `src/apps/customer/pages/CustomerMenu.tsx:880-1066`, `src/apps/owner/kitchen/WalkInOrderModal.tsx:134`, `firestore.rules:474-495`.
- **Evidence**:
  `CustomerMenu.tsx:1066` executes:
  ```typescript
  await setDoc(orderRef, orderPayload);
  ```
  This write occurs directly from the browser SDK. The serverless endpoint `/api/orders/create` is completely bypassed during dining room QR ordering.
- **Rule Vulnerability**:
  `firestore.rules:489-492` validates only non-negativity:
  ```javascript
  request.resource.data.get('total', 0) >= 0 &&
  request.resource.data.get('subtotal', 0) >= 0 &&
  request.resource.data.get('tax', 0) >= 0 &&
  request.resource.data.get('discount', 0) >= 0
  ```
  The rules do not compare item prices against canonical menu items, verify tax calculation (5%), or authenticate discount authorization. A malicious diner can forge an order with `total: 1` and successfully place it.

### 6.2 Payment Settlement & Ledger Atomicity
- **Status**: **FIXED IN CODE**.
- **Affected Files**: `api/_lib/payments/serverBillingService.ts:39-165`, `api/payments/razorpay/webhook.ts:83-140`.
- **Evidence**:
  `serverBillingService.ts:58` wraps settlement inside `const txOutcome = await adminDb.runTransaction(async (tx) => { ... });`. It uses a deterministic document ID (`const txDocId = 'TXN-' + cleanBillId;`) and checks `bill.paymentStatus === 'paid'` and `existingLedgerSnap.exists` within the transaction. Duplicate ledger entries during concurrent verify/webhook execution are completely prevented.

### 6.3 Android Simulated Payments in Production
- **Status**: **UNRESOLVED (HIGH)**.
- **Affected File**: `android/customer/.../PaymentCheckoutModal.kt:208-210`.
- **Evidence**:
  ```kotlin
  val simResult = SdkCheckoutResult(
      success = true,
      razorpayPaymentId = "pay_sim_${System.currentTimeMillis()}",
      razorpayOrderId = state.paymentOrder.providerOrderId.ifBlank { "order_${System.currentTimeMillis()}" },
      razorpaySignature = "sig_verified_mock_token"
  )
  ```
  The native Android customer app does not embed the Razorpay Android SDK. It submits simulated tokens that are rejected by the server's real Razorpay HMAC verification.

---

## 7. Firestore Performance Findings

### 7.1 Active Snapshot Listeners per Role
| Application / Dashboard | Component / Hook | Active `onSnapshot` Listeners | Unbounded Collections |
|---|---|---|---|
| **Customer QR Menu** | `CustomerMenu.tsx:335-388` | 7–10 listeners | `menu/items`, `categories`, `promotions` |
| **Customer Order Tracking** | `OrderTracking.tsx:417, 545` | 4 + N (1 per historical order) | Historical customer orders ($O(N)$) |
| **Waiter Table Matrix** | `useWaiterData.ts:81`, `WaiterMatrix.tsx` | 19 listeners | Entire historical `orders` collection |
| **Kitchen Display (KDS)** | `useKitchenData.ts:23, 47`, `KitchenQueue.tsx:156` | 14+ listeners (6 duplicate `orders`) | Entire historical `orders`, `kitchenTickets` |
| **Owner Desktop Dashboard** | `OwnerOverview.tsx:325-458` | 25 listeners | Operational collections + root `customers` |
| **Android Owner App** | `OwnerRepository.kt:407-1397` | **33 active listeners** | **30 collections unbounded** |
| **Android PrintBridge** | `KotFirestoreListener.kt:61-68` | 1 listener | Entire `kitchenTickets` history |

### 7.2 Missing Pagination & Client-Side Slicing
- **Cursor Pagination Absence**: `startAfter()` and `startAt()` appear **0 times** in the frontend codebase.
- **Client-Side Slicing**: All lists (Order History, Invoices, Audit Logs) download entire collections from Firestore over the wire and apply JavaScript `.slice(0, 10)` locally.
- **Missing Composite Indexes**: No `firestore.indexes.json` exists in the repository. Queries such as `kitchenAnnouncements` (`where isActive == true, orderBy createdAt desc`) and `kitchenShifts` throw `FAILED_PRECONDITION` unless created ad-hoc in the Firebase Console.

---

## 8. Vercel Infrastructure Findings

- **Vercel Plan**: Project is assigned to team organization `team_BtqDuPnLjhqT93gk5l0Cg6ss`.
- **Node.js Runtime**: Node.js 24.x (`nodejs24.x`) across all compiled lambdas.
- **Serverless Function Count**: Exactly **12 compiled functions** under `.vercel/output/functions/api/`:
  1. `api/contact.func`
  2. `api/send-email.func`
  3. `api/send-staff-invitation.func`
  4. `api/auth/send-password-reset.func`
  5. `api/orders/create.func`
  6. `api/payments/create-order.func`
  7. `api/payments/verify.func`
  8. `api/payments/razorpay/webhook.func`
  9. `api/special-benefits/admin.func`
  10. `api/special-benefits/eligibility.func`
  11. `api/super-admin/review-application.func`
  12. `api/super-admin/setup.func`
  *(Note: `api/health.ts` is excluded via `.vercelignore` to maintain 12 deployed functions).*
- **Execution Limits**: Memory: 1024 MB; Timeout: Default 10s on Hobby, up to 60s on Pro. No custom function overrides in `vercel.json`.
- **Serverless vs. Physical Server Clarification**: These 12 functions are individual ephemeral lambda artifacts that spin up on demand across AWS Lambda sandboxes; they do not represent 12 physical servers.

---

## 9. Firebase Infrastructure Findings

- **Firebase Authentication**: Providers active: Email/Password, Google OAuth, Phone SMS OTP, Anonymous Guest.
- **Cloud Firestore**: Single native-mode database (`spiral-restaurant-saas-v1`) in `asia-south1` (Mumbai).
- **Firebase Storage**: Single bucket `spiral-restaurant-saas-v1.firebasestorage.app`.
- **Firebase Cloud Functions (`functions/`)**:
  - Contains 8 functions in `functions/src/index.ts`: `sendStaffInvitation`, `sendWelcomeEmail`, `sendOrderConfirmation`, `sendReservationConfirmation`, `sendInvoiceEmail`, `sendPasswordResetEmail`, `createValidatedOrder`, `onRestaurantApproval`.
  - **Verdict**: **UNUSED / LEGACY DUPLICATES**. Zero references to `httpsCallable` exist across `src/` or `android/`. The web app and Android communicate exclusively via Vercel HTTP APIs. `onRestaurantApproval` duplicates email dispatch performed in Vercel's `review-application.ts`.

---

## 10. Storage Findings

- **Security Rules File**: `storage.rules` is thoroughly hardened in local code.
- **Branding Uploads**: Restricted to authorized tenant owners and managers (`isTenantManager(tenantId)`).
- **File Validation**: Enforces `image/(png|jpeg|jpg|webp)`, logo `<= 2MB`, covers `<= 5MB`. Filenames must match `^logo_.*` or `^cover_.*`.
- **Public Reads**: Individual assets are readable (`allow get: if true;`), but directory listing is restricted to tenant managers (`allow list: if isTenantManager(tenantId);`).
- **Orphaned File Accumulation**: When assets are replaced, old storage files are never deleted, resulting in storage bloat over time.
- **Server-Side Compression**: Absent. Images are stored in original resolution without automated thumbnail generation.

---

## 11. Android Reliability Findings

- **Hardcoded Legacy URLs**: `android/customer/.../OrderRepository.kt:35` sets `apiBaseUrl = "https://spiral-dine.vercel.app"` instead of production `https://dine.spiralworld.in`.
- **Missing Razorpay SDK**: Checkout uses simulated mock tokens (`sig_verified_mock_token`), failing server-side payment verification.
- **Direct Order Fallback**: `OrderRepository.kt:144-180` falls back to direct client-priced Firestore order placement on network errors.
- **PrintBridge Memory Risk**: `KotFirestoreListener.kt:61-68` subscribes to the entire `kitchenTickets` collection history without time bounds or status filters, downloading all historical tickets into mobile memory.
- **Jetpack Compose Recomposition Churn**: In `MainActivity.kt` and `ProfileScreen.kt`, flows are collected without `remember`, destroying and re-instantiating snapshot listeners on every UI recomposition.

---

## 12. Backup and Disaster Recovery Findings

- **Automated Firestore Backups**: **ABSENT**. Zero automated backup scripts, Cloud Scheduler jobs, or export policies exist.
- **Point-in-Time Recovery (PITR)**: **DISABLED**. Not enabled on project `spiral-restaurant-saas-v1`.
- **Storage Backup & Replication**: **ABSENT**. Bucket operates in a single region without cross-region sync.
- **Application Performance Monitoring (APM)**: **ABSENT**. Zero Sentry, Datadog, or Crashlytics integration across Web, Serverless, and Android.
- **API Health Checks**: **DISABLED IN PRODUCTION**. `api/health.ts` is excluded via `.vercelignore`.
- **Audit Log Tampering**: Client-side audit logging allows any authenticated user (including anonymous diners) to write to `/auditLogs`.

---

## 13. Cross-Platform Consistency Findings

| Operational Domain | Web Implementation | Android Implementation | Compatibility Status | Conflict / Divergence Description |
|---|---|---|---|---|
| **Order Creation** | `CustomerMenu.tsx:1066` (Direct `setDoc`) & `orderService.ts` (Calls `/api/orders/create`) | `OrderRepository.kt:46` (Calls `/api/orders/create`, falls back to `submitDirectFirestoreOrder`) | **INCONSISTENT** | Web QR orders bypass API completely; Android attempts API then falls back to direct client write on 5xx errors. |
| **Order Status Update** | `KitchenQueue.tsx:465` & `WaiterOrderDetailsDrawer.tsx:242` (Overwrites `items: []` array) | `OwnerRepository.kt:1618` (Updates order status with `java.util.Date().toString()`) | **INCONSISTENT** | Android uses non-standard date format; Web overwrites entire item arrays causing lost chef item updates. |
| **KOT Ticket Generation** | `kotService.ts:42` creates `KOT-${orderId}-R${round}` with `ticketNumber`, `station`, `printStatus` | `api/orders/create.ts:462` & Android `OrderRepository.kt:297` create `KOT-${orderId}` | **SCHEMA MISMATCH** | API and Android omit supplementary round suffixes, printCount, and station routing metadata present on Web KDS. |
| **Billing & Settlement** | `billingService.ts:587` & `serverBillingService.ts:39` (Updates bills, orders, tables, and `transactions`) | `OwnerRepository.kt:2366` (`settleBill` updates ONLY `orders/{id}`) | **CRITICAL MISMATCH** | Settling a bill via Android Owner app does NOT update the canonical `bills/{id}` document or create a ledger `transactions` entry. |
| **Table Identifiers** | `tableService.ts` uses `TBL-{number}` and lowercase statuses (`available`, `occupied`, `cleaning`) | `OwnerRepository.kt:1957` uses `T-{number}` and uppercase statuses (`AVAILABLE`, `OCCUPIED`) | **SCHEMA MISMATCH** | Tables created or managed on Android Owner are unrecognized on Web Waiter Matrix and POS. |
| **Payment Status Sync** | `serverBillingService.ts:86` transitions `paymentStatus: 'paid'` atomically | Android `MainActivity.kt:1035` calls direct `orders.update("paymentStatus", "paid")` | **RULE VIOLATION** | Android direct update is blocked by `firestore.rules:496-505` (`paymentStatus` cannot be changed by clients). |
| **Waste Tracking** | Web & Security Rules enforce collection `restaurants/{tenantId}/waste` | `OwnerRepository.kt:920, 2524` writes to `restaurants/{tenantId}/wasteLogs` | **SCHEMA MISMATCH** | Waste recorded on Android is invisible on Web and rejected by Firestore rules. |
| **Staff Directory** | Web & Cloud Functions use root `employees` collection | `OwnerRepository.kt:738, 2041` reads and writes to `restaurants/{tenantId}/staff` | **SCHEMA MISMATCH** | Android Owner staff invitations write to a parallel legacy subcollection. |
| **Pricing Units (Paise vs Rupees)** | Live Firestore & APIs store prices in **Paise** (integers) | `MenuRepository.kt:376` fallback items use **Rupees**; `OwnerRepository.kt:1290` double-multiplies revenue | **MATH BUG** | `revenueTodayPaise = (_orders.value.sumOf { it.total } * 100).toLong()` inflates revenue by 100x on Android Owner dashboard. |

---

## 14. Complete Issue Classification Table

| Finding ID | Finding Description | Severity | Affected Component / File | Classification | Previous Fix Existed? | Scope | Recommended Next Action |
|---|---|---|---|---|---|---|---|
| `AUTH-01` | Unsigned JWT Super Admin Auth Bypass | CRITICAL | `api/super-admin/review-application.ts:236` | **FIXED** | Yes (Wave 2A) | Codebase | Maintain cryptographic verification; add automated regression test. |
| `AUTH-02` | Fail-open base64 JWT decoding on missing API key | CRITICAL | `api/orders/create.ts:99`, `api/_lib/authMiddleware.ts` | **FIXED** | Yes (Wave 2A) | Codebase | Retain current strict fail-closed signature verification. |
| `AUTH-03` | Hardcoded fallback credentials in server helper | LOW | `api/_lib/firebaseServer.ts:43-44` | **UNRESOLVED** | No | Codebase | Purge hardcoded fallback email/password strings. |
| `AUTH-04` | Unauthenticated payment creation and verification | CRITICAL | `api/payments/create-order.ts`, `api/payments/verify.ts` | **FIXED** | Yes (Wave 2A) | Codebase | Maintain `authorizePaymentActor` gate; add test assertions. |
| `AUTH-05` | Staff invitation unauthenticated token read | MEDIUM | `firestore.rules:408` | **PARTIALLY FIXED** | Partial | Rules | Restrict `/employees/{id}` `get` strictly to authenticated staff or secure token lookup. |
| `AUTH-06` | Staff invitation endpoint lacking tenant RBAC | MEDIUM | `api/send-staff-invitation.ts:55` | **PARTIALLY FIXED** | Partial (Wave 2A) | API | Verify caller possesses `owner` or `manager` role for `tenantId`. |
| `AUTH-07` | Public transactional email relays (`invoice`, `welcome`) | MEDIUM | `api/send-email.ts:66-175` | **PARTIALLY FIXED** | Partial (Wave 2A) | API | Enforce caller authentication and rate limiting on all email cases. |
| `ISOL-01` | Cross-tenant user directory enumeration | CRITICAL | `firestore.rules:248` | **UNRESOLVED** | No | Rules | Restrict `/users/{userId}` `read` strictly to self (`auth.uid == userId`) or Super Admin. |
| `ISOL-02` | Restaurant tenant ownership hijacking via `ownerUid` | CRITICAL | `firestore.rules:446` | **REGRESSION** | Claimed earlier | Rules | Separate `create` and `update`; require `resource.data.ownerUid == auth.uid` on update. |
| `ISOL-03` | Customer profile privilege escalation & balance tampering | HIGH | `firestore.rules:330-376` | **FIXED** | Yes (Phone Auth Wave) | Rules | Invariants verified; walletBalance and roles are strictly protected. |
| `FIN-01` | Direct client-side order creation bypassing server pricing | CRITICAL | `CustomerMenu.tsx:1066`, `WalkInOrderModal.tsx:134` | **UNRESOLVED** | No | Web / Rules | Close direct client order creation in rules; route all orders through `/api/orders/create`. |
| `FIN-02` | Non-transactional payment settlement & duplicate ledger entries | HIGH | `api/_lib/payments/serverBillingService.ts:58` | **FIXED** | Yes (Wave 2A) | API | Atomic transaction and `TXN-${billId}` deterministic ID verified. |
| `FIN-03` | Webhook paymentAttempts fallback lookup bug | MEDIUM | `api/payments/razorpay/webhook.ts:126` | **FIXED** | Yes (Wave 2A) | API | Verified using `adminDb.collectionGroup('paymentAttempts')`. |
| `FIN-04` | Missing webhook secret returning HTTP 200 ACK | HIGH | `api/payments/razorpay/webhook.ts:87-92` | **FIXED** | Yes (Wave 2A) | API | Verified returning HTTP 500 when secret is unconfigured. |
| `FIN-05` | Android simulated checkout tokens in production | HIGH | `android/customer/.../PaymentCheckoutModal.kt:208` | **UNRESOLVED** | No | Android | Integrate Razorpay Android SDK to handle real checkout signatures. |
| `PERF-01` | Sequential N+1 document fetches in order validation | MEDIUM | `api/orders/create.ts:197-255` | **UNRESOLVED** | No | API | Replace sequential loop with `Promise.all()` or `adminDb.getAll()`. |
| `PERF-02` | Unbounded real-time listeners across Web & Android | HIGH | `useWaiterData.ts:81`, `OwnerRepository.kt:407` | **UNRESOLVED** | No | Web / Android | Add operational status filters and time-window bounds to snapshot listeners. |
| `PERF-03` | Missing `firestore.indexes.json` deployment configuration | MEDIUM | `firebase.json` | **UNRESOLVED** | No | Infra | Define and commit `firestore.indexes.json` to version control. |
| `PERF-04` | Absence of cursor pagination (client-side `.slice()`) | MEDIUM | `src/apps/customer/pages/CustomerOrdersPage.tsx` | **UNRESOLVED** | No | Web | Implement `startAfter()` query pagination on historical feeds. |
| `OPS-01` | Automated Firestore database backups | HIGH | Google Cloud Project | **UNRESOLVED** | No | Infra | Configure daily Cloud Storage export via Cloud Scheduler. |
| `OPS-02` | Firestore Point-in-Time Recovery (PITR) | HIGH | Google Cloud Firestore | **UNRESOLVED** | No | Infra | Enable Firestore PITR (7-day window) via gcloud CLI. |
| `OPS-03` | Application Performance Monitoring (APM) & Crashlytics | MEDIUM | Web / Android | **UNRESOLVED** | No | Infra / Code | Integrate Sentry for Web/API and Firebase Crashlytics for Android. |
| `OPS-04` | API Health check endpoint excluded from deployment | LOW | `api/health.ts`, `.vercelignore:3\` | **UNRESOLVED** | No | Infra | Enable health probe with authenticated diagnostic reporting. |
| `STO-01` | Storage Security Rules hardening | HIGH | `storage.rules` | **FIXED (LOCAL)** | Yes (Storage Wave) | Rules | Local rules verified hardened; verify deployed production status. |
| `STO-02` | Storage rules deployed production status | HIGH | Firebase Storage | **NEEDS LIVE VERIFICATION** | Unknown | Infra | Run live probe to confirm deployed rule version matches local `storage.rules`. |
| `STO-03` | Orphaned asset accumulation & lack of image compression | LOW | `storageService.ts` | **UNRESOLVED** | No | Web / Infra | Implement Cloud Function image compression and asset lifecycle deletion. |
| `AND-01` | Hardcoded legacy API base URL (`spiral-dine.vercel.app`) | MEDIUM | `android/customer/.../OrderRepository.kt:35` | **UNRESOLVED** | No | Android | Update base URL to `https://dine.spiralworld.in` via `BuildConfig`. |
| `AND-02` | PrintBridge unbounded historical ticket streaming | HIGH | `android/app/.../KotFirestoreListener.kt:61` | **UNRESOLVED** | No | Android | Add `whereEqualTo("printStatus", "pending")` to snapshot query. |
| `AND-03` | Android Owner revenue calculation double-multiplication | LOW | `android/owner/.../OwnerRepository.kt:1290` | **UNRESOLVED** | No | Android | Remove redundant `* 100` multiplication on already-paise totals. |
| `ARCH-01` | Unused duplicate Firebase Cloud Functions | LOW | `functions/src/index.ts` | **UNRESOLVED** | No | Codebase | Deprecate uncalled callable functions; retain Vercel as single API gateway. |

---

## 15. Key Verification Evidence & Code Locations

1. **Cryptographic Token Verification**: `api/_lib/authMiddleware.ts:171-198`.
2. **Super Admin Verification Gate**: `api/super-admin/review-application.ts:236`.
3. **Payment Caller Authorization**: `api/payments/create-order.ts:149-156` & `api/payments/verify.ts:106-113`.
4. **Deterministic Transaction Settlement**: `api/_lib/payments/serverBillingService.ts:47, 58`.
5. **CollectionGroup Webhook Lookup**: `api/payments/razorpay/webhook.ts:126-130`.
6. **Direct Client Order Submission**: `src/apps/customer/pages/CustomerMenu.tsx:1066`.
7. **Permissive Order Security Rules**: `firestore.rules:489-492`.
8. **Restaurant Ownership Hijacking Vector**: `firestore.rules:446`.
9. **User Directory Exposure**: `firestore.rules:248`.
10. **Storage Rules Prefix and Size Guards**: `storage.rules:80-122`.
11. **Android Hardcoded Hostnames**: `android/customer/src/main/java/com/spiralworld/spiraldine/data/repository/OrderRepository.kt:35`.
12. **Android Simulated Razorpay Checkout**: `android/customer/src/main/java/com/spiralworld/spiraldine/ui/components/PaymentCheckoutModal.kt:208-210`.
13. **Android PrintBridge Unbounded Stream**: `android/app/src/main/java/com/spiraldine/printbridge/sync/KotFirestoreListener.kt:61-68`.

---

## 16. Recommended Implementation Roadmap & Phased Remediation

```
Implementation Schedule Overview
┌────────────────────────────────────────────────────────────────────────┐
│ P0: Critical Security & Financial Integrity                (Wave 1)    │
│     - Fix firestore.rules (orders, restaurants, users)                 │
│     - Route CustomerMenu & POS orders through /api/orders/create       │
├────────────────────────────────────────────────────────────────────────┤
│ P1: Database Performance & Consistency                     (Wave 2)    │
│     - Deploy firestore.indexes.json                                    │
│     - Bound real-time listeners on Web & Android                       │
│     - Eliminate N+1 loop in api/orders/create.ts                       │
├────────────────────────────────────────────────────────────────────────┤
│ P2: API Reliability & Crash Recovery                       (Wave 3)    │
│     - Integrate Razorpay Android SDK                                   │
│     - Fix Android PrintBridge ticket streaming & timeouts              │
│     - Standardize schema IDs across Web and Android                    │
├────────────────────────────────────────────────────────────────────────┤
│ P3: Monitoring, Backups & Disaster Recovery                (Wave 4)    │
│     - Enable Firestore PITR and scheduled bucket backups               │
│     - Integrate Sentry & Crashlytics                                   │
├────────────────────────────────────────────────────────────────────────┤
│ P4: Architecture Consolidation & Scaling                   (Wave 5)    │
│     - Deprecate dead Cloud Functions in functions/                     │
│     - Implement cursor pagination (startAfter)                         │
└────────────────────────────────────────────────────────────────────────┘
```
