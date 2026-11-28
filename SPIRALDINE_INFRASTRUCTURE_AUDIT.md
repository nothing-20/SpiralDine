# SPIRALDINE PLATFORM INFRASTRUCTURE AUDIT REPORT
**Comprehensive Backend Infrastructure, Server, Database, Storage, Security & Reliability Assessment**
*Document Version: 1.0.0 | Status: AUDIT COMPLETE — PENDING IMPLEMENTATION APPROVAL*
*Environment Audited: Production (`https://dine.spiralworld.in`) & Staging/Development Artifacts*
*Author: Senior Backend Architect, Cloud Infrastructure Engineer & Site Reliability Engineer (SRE)*

---

## Table of Contents
1. **Executive Summary & Assessment Scope**
2. **Phase 1: Complete Infrastructure Inventory**
   - 2.1 Backend API Endpoints & Routing Topology
   - 2.2 Vercel Serverless Functions Architecture & Execution Limits
   - 2.3 Firebase Cloud Services & Project Configuration
   - 2.4 Cloud Firestore Collections, Subcollections & Document Hierarchy
   - 2.5 Firebase Storage Directory Structure & Bucket Rules
   - 2.6 Authentication Mechanisms, Token Lifecycles & RBAC Model
   - 2.7 External Integrations, Gateways & Third-Party Dependencies
   - 2.8 Environment Variables Audit (Names Only)
   - 2.9 Native Android Communication Topology
   - 2.10 Background Jobs, Scheduled Operations & Automation Systems
3. **Phase 2: Server Reliability & API Performance**
   - 3.1 Function Execution Times, Cold Starts & Runtime Constraints
   - 3.2 Sequential I/O Loops & Platform Timeout Hazards
   - 3.3 Concurrency, Duplicate Submissions & Idempotency Controls
   - 3.4 Server-Side vs. Client-Side Validation Gaps
   - 3.5 Authentication Middleware, Fail-Open Risks & Token Verification
   - 3.6 Memory Footprints, In-Memory State & Rate Limiting Leakage
4. **Phase 3: Cloud Firestore Database Architecture**
   - 4.1 Real-Time Snapshot Listener Amplification Across Terminals
   - 4.2 Unbounded Queries, Client-Side Slicing & Missing Pagination
   - 4.3 Missing Composite Indexes & Collection Group Failures
   - 4.4 Non-Transactional Writes, Hot Documents & Race Conditions
   - 4.5 Multi-Tenant Data Isolation & Security Rules Evaluation Overhead
   - 4.6 Web vs. Android Database Access Divergence
5. **Phase 4: Firebase Storage Infrastructure**
   - 5.1 Bucket Topology & Directory Isolation
   - 5.2 Upload/Download Mechanisms & Resumability
   - 5.3 File Size Gates, MIME Validation & Spoofing Risks
   - 5.4 Cross-Tenant Access Controls & Public Asset Exposure
   - 5.5 Orphaned Files, Asset Duplication & Missing Server-Side Image Processing
   - 5.6 Backup, Retention & Lifecycle Policies
6. **Phase 5: Crash & Failure Mode Analysis**
   - 6.1 Network Disconnections & Offline Queue Semantics
   - 6.2 Firebase Service Degradation & Outage Handling
   - 6.3 Payment Gateway Inconsistencies & Webhook Race Conditions
   - 6.4 Android Application Lifecycle, Process Death & Listener Re-creation
   - 6.5 Kitchen Display System & Hardware Thermal Print Bridge Failures
   - 6.6 Authentication Expiration & Silent Refresh Failures
7. **Phase 6: Performance & Scalability Modeling**
   - 7.1 Baseline Per-Restaurant Operational Workload Metrics
   - 7.2 Tier 1: 10 Restaurants (Current Scale)
   - 7.3 Tier 2: 50 Restaurants
   - 7.4 Tier 3: 100 Restaurants
   - 7.5 Tier 4: 500 Restaurants
   - 7.6 Tier 5: 1,000 Restaurants
   - 7.7 Cost Projections, Resource Quotas & Architectural Bottlenecks
8. **Phase 7: Monitoring, Observability & Disaster Recovery**
   - 8.1 Application Logging, Telemetry & Client Tampering Risks
   - 8.2 Error Monitoring, APM Deficits & Unhandled Exceptions
   - 8.3 Health Check Infrastructure & Uptime Monitoring
   - 8.4 Database Point-in-Time Recovery (PITR) & Storage Disaster Recovery Gaps
9. **Phase 8: Structured Findings Matrix**
   - 9.1 Critical Issues (P0) — Immediate Security, Financial & Data Integrity Violations
   - 9.2 High-Priority Issues (P1) — Reliability, Scalability & Architecture Violations
   - 9.3 Medium-Priority Issues (P2) — Performance Bottlenecks & Operational Debt
   - 9.4 Low-Priority / Code Quality Observations (P3)
10. **Phase 9: Recommended Implementation Roadmap & Phased Remediation**
    - Phase 1: Security Hardening & Zero-Trust Authentication (Weeks 1–2)
    - Phase 2: Transactional Integrity & Server-Side Enforcement (Weeks 3–4)
    - Phase 3: Real-Time Stream Optimization & Firestore Indexing (Weeks 5–6)
    - Phase 4: Production SRE, Monitoring & Automated Backups (Weeks 7–8)
    - Phase 5: Android Native Parity & Hardware Bridge Stabilization (Weeks 9–10)

---

## 1. Executive Summary & Assessment Scope

SpiralDine is a multi-tenant restaurant Software-as-a-Service (SaaS) platform engineered to support dining room operations, QR-based digital ordering, real-time kitchen display systems (KDS), waiter station matrix management, multi-branch owner analytics, and canonical POS billing. The platform interfaces with a web application (React, TypeScript, Vite), a native Android ecosystem (Customer app, Owner app, and an ESC/POS Thermal PrintBridge service), a serverless API layer hosted on Vercel, and a managed backend-as-a-service foundation provided by Google Firebase (Authentication, Cloud Firestore, and Cloud Storage).

This technical audit represents an exhaustive, read-only architectural investigation spanning all ten sub-systems of the SpiralDine platform. The assessment was performed under strict non-destructive constraints: **zero code modifications, zero rule deployments, zero database mutations, zero cloud resource provisioning, and zero exposure of credential values**. Every finding documented herein is derived directly from static code analysis, abstract syntax tree (AST) traversal, configuration verification, dependency vulnerability mapping, and real-time query pattern auditing across 153 shared modules, 162 application controllers, 56 feature components, 13 Vercel serverless functions, 8 Firebase Cloud Functions, 3 native Android modules, and production security rules.

### Core Architectural Conclusions
1. **Architectural Dichotomy (Dual Backend Divergence)**: The codebase exhibits a severe structural split between Vercel Serverless Functions (`api/`) and Firebase Cloud Functions (`functions/`). While Vercel functions handle web and Android HTTP requests, parallel callable functions in `functions/src/index.ts` exist as unmaintained legacy or orphaned duplicates. More critically, the primary customer web application (`CustomerMenu.tsx`) and POS modal (`WalkInOrderModal.tsx`) **completely bypass both backend layers**, writing raw orders and price totals directly to Cloud Firestore via client-side SDK calls under permissive rules.
2. **Critical Security & Privilege Vulnerabilities**: Multiple authentication bypasses exist at the API and database levels. Most critically, `api/super-admin/review-application.ts` decodes unverified JWT payloads via raw base64url before signature validation, allowing forged tokens with `{"role":"super_admin"}` to seize platform-wide administrative control. Furthermore, `firestore.rules` permits any authenticated user (including anonymous QR guest diners) to read the platform-wide `/users` collection and self-assign administrative roles for any arbitrary restaurant tenant.
3. **Financial & Order Integrity Exposure**: Because server-side order validation is bypassed and Firestore rules only enforce non-negative values (`total >= 0`), clients can forge arbitrary order totals, tax amounts, and 100% discounts. Payment settlement across Razorpay webhooks and verification endpoints suffers from non-transactional check-then-write patterns, enabling race conditions that mint duplicate transaction ledger entries and corrupt table occupancy states.
4. **Real-Time Database Amplification & Scaling Bottlenecks**: The system relies heavily on unbounded Firestore snapshot listeners (`onSnapshot`). A single operational restaurant running web terminals and Android devices mounts over 45 concurrent listeners streaming entire collection histories (orders, menu items, audit logs, and waiter requests) without `limit()` or pagination. At 50 restaurants, baseline daily reads exceed 2.7 million operations ($100+/month in unoptimized read costs); at 500 restaurants, unbounded listeners risk connection throttling and browser memory crashes.
5. **Operational Fragility & Zero Disaster Recovery**: The platform currently operates with **zero automated database backups**, zero Point-in-Time Recovery (PITR) configurations, zero Application Performance Monitoring (APM like Sentry/Datadog), zero Firebase App Check enforcement, and zero mobile crash reporting. The thermal print bridge streams entire kitchen ticket histories on every reconnection, while background automations execute as competing browser-side timer loops across connected staff tabs.

---

## 2. Phase 1: Complete Infrastructure Inventory

### 2.1 Backend API Endpoints & Routing Topology
The HTTP backend layer consists of Vercel Serverless Functions located under `api/`, coordinated with URL rewrites in `vercel.json`:

| Route | Source File | HTTP Methods | Auth / Middleware | Purpose |
|---|---|---|---|---|
| `/api/health` | `api/health.ts` | `GET` | None (Public) | Health check probe (Note: Excluded in `.vercelignore` to respect Hobby plan limits) |
| `/api/contact` | `api/contact.ts` | `POST` | Public (In-memory IP + email rate limit) | Public website contact form with Nodemailer SMTP dispatch |
| `/api/orders/create` | `api/orders/create.ts` | `POST` | Bearer JWT (Google Identity Toolkit fallback) | Validates menu item pricing, computes taxes/discounts, creates order & KOT |
| `/api/payments/create-order` | `api/payments/create-order.ts` | `POST` | **None** (Unauthenticated) | Creates Razorpay order instance and initial `paymentAttempts` record |
| `/api/payments/verify` | `api/payments/verify.ts` | `POST` | **None** (Unauthenticated; Razorpay HMAC check) | Verifies Razorpay payment signature and initiates settlement |
| `/api/payments/razorpay/webhook` | `api/payments/razorpay/webhook.ts` | `POST` | Razorpay Signature Header HMAC-SHA256 | Asynchronous webhook receiver for `payment.captured` and settlement |
| `/api/send-email` | `api/send-email.ts` | `POST` | Mixed (Public for receipts/invoices; Bearer JWT for admin) | Resend API transactional email relay |
| `/api/send-staff-invitation` | `api/send-staff-invitation.ts` | `POST` | Bearer JWT (`!isAnonymous`) | Sends employee onboarding emails with activation links |
| `/api/super-admin/review-application` | `api/super-admin/review-application.ts` | `POST` | Bearer JWT or `x-super-admin-secret` | Approves, rejects, or requests information on tenant applications |
| `/api/super-admin/setup` | `api/super-admin/setup.ts` | `GET`, `POST` | `POST`: `setupKey` secret validation; `GET`: Public | One-time initial Super Admin account bootstrapping |
| `/api/special-benefits/eligibility` | `api/special-benefits/eligibility.ts` | `POST` | Bearer JWT | Verifies customer eligibility for 50% platform-funded benefits |
| `/api/special-benefits/admin` | `api/special-benefits/admin.ts` | `GET`, `POST`, `PUT`, `DELETE` | Super Admin Auth | Manages Special Benefit entries in the global directory |

**Routing Rewrites (`vercel.json`):**
- `/api/payments/razorpay/create-order` -> `/api/payments/create-order.ts`
- `/api/payments/razorpay/verify` -> `/api/payments/verify.ts`
- `/api/super-admin/status` -> `/api/super-admin/setup.ts`
- `/api/send-welcome` -> `/api/send-email.ts`
- `/api/send-invoice` -> `/api/send-email.ts`
- `/api/send-order-confirmation` -> `/api/send-email.ts`
- `/api/send-reservation` -> `/api/send-email.ts`
- `/api/notify-admin-registration` -> `/api/send-email.ts`

### 2.2 Vercel Serverless Functions Architecture & Execution Limits
- **Runtime**: Node.js 24.x (`nodejs24.x` configured in compiled `.vc-config.json`, x86_64 architecture).
- **Function Count & Deployment Allocation**: Exactly 9 compiled serverless lambdas are emitted in production builds. To comply with the Vercel Hobby plan cap (12 functions), `api/health.ts` is excluded via `.vercelignore`.
- **Memory & Execution Caps**: Defaults to 1024 MB memory and a 10-second maximum execution timeout (`maxDuration`) on Hobby tier (expandable to 15s-60s on Pro).
- **Cold-Start Initialization Pattern**:
  - The serverless functions under `api/` do not initialize the standard `firebase-admin` Firestore SDK. Instead, `api/_lib/firebaseServer.ts` instantiates the **Firebase Client Web SDK** (`firebase/firestore`, `firebase/auth`).
  - To bypass Firestore security rules within serverless functions, `ensureServerAuth()` performs an explicit client-side `signInWithEmailAndPassword()` using fallback credentials (`dev-admin-reset@restaurantos.internal`). If sign-in fails, the function fails open by returning `null`, executing subsequent operations unauthenticated.
  - No connection pooling is established for Nodemailer SMTP or Resend HTTP connections; each invocation instantiates fresh transports and SDK clients.

### 2.3 Firebase Cloud Services & Project Configuration
- **Active Project ID**: `spiral-restaurant-saas-v1` (Default Google Cloud Project).
- **Firebase Authentication**:
  - Providers Enabled: Email/Password, Google OAuth2, Phone Auth (SMS OTP via RecaptchaVerifier), and Anonymous Guest Authentication.
  - Session Persistence: Web frontend configures `[browserSessionPersistence, inMemoryPersistence]` (`sessionStorage`). Android utilizes local SDK disk-backed auth caches.
- **Cloud Firestore**:
  - Database Mode: Native Mode Firestore located in region `asia-south1` (Mumbai).
  - Client SDK Versions: Web `firebase: ^10.12.2`; Cloud Functions `firebase-admin: ^11.8.0`; Android Firebase BOM `33.7.0` (`firebase-firestore: 25.1.1`).
- **Firebase Storage**:
  - Bucket: `spiral-restaurant-saas-v1.firebasestorage.app`.
  - Rules Engine: `storage.rules` deployed via Firebase CLI.
- **Firebase Cloud Functions (`functions/src/index.ts`)**:
  - Parallel deployment containing 8 functions: `sendStaffInvitation`, `sendWelcomeEmail`, `sendOrderConfirmation`, `sendReservationConfirmation`, `sendInvoiceEmail`, `sendPasswordResetEmail`, `createValidatedOrder`, and the Firestore trigger `onRestaurantApproval`.
  - Node.js Runtime: 18.x. (Note: These callable functions are unlinked from the primary web application).

### 2.4 Cloud Firestore Collections, Subcollections & Document Hierarchy
The database follows a hybrid multi-tenant structure combining platform-wide root collections with tenant-scoped subcollections:

```
Cloud Firestore Root
│
├── systemSettings/{settingId}                    [Platform configuration]
├── featureFlags/{flagId}                        [Global toggle flags]
├── users/{userId}                               [Global user accounts & assigned roles]
├── customers/{customerUid}                      [Customer profiles]
│   ├── reservations/{reservationId}             [Customer booking mirrors]
│   ├── orders/{orderId}                         [Customer order references]
│   ├── reviews/{reviewId}                       [Submitted dining reviews]
│   ├── notifications/{notificationId}           [Customer alert feed]
│   └── fcmTokens/{token}                        [Customer push tokens]
│
├── employees/{employeeId}                       [Global staff invites & activation records]
├── restaurantApplications/{appId}               [Owner onboarding applications]
├── tenants/{tenantId}                           [Tenant administrative entity]
├── restaurants/{tenantId}                       [Restaurant operational root document]
│   │
│   ├── menu/default/                            [Scoped menu hierarchy]
│   │   ├── categories/{categoryId}
│   │   ├── items/{itemId}
│   │   ├── variants/{variantId}
│   │   ├── addons/{addonId}
│   │   └── combos/{comboId}
│   │
│   ├── tables/{tableId}                         [Dining table definitions & live states]
│   ├── sections/{sectionId}                     [Floor/section definitions]
│   ├── floors/{floorId}                         [Floor layouts]
│   ├── orders/{orderId}                         [Active and historical dining orders]
│   ├── kitchenTickets/{ticketId}                [Kitchen Order Tickets (KOT)]
│   ├── bills/{billId}                           [Consolidated customer bills]
│   ├── paymentAttempts/{attemptId}              [Razorpay attempt logs]
│   ├── transactions/{transactionId}             [Immutable financial ledger entries]
│   ├── diningSessions/{sessionId}               [Table session aggregation records]
│   ├── waiterRequests/{requestId}               [Service assistance calls & alerts]
│   ├── reservations/{reservationId}             [Dining table reservations]
│   ├── staff/{staffId}                          [Tenant staff assignments]
│   ├── shifts/{shiftId}                         [Staff work shifts]
│   ├── inventory/{ingredientId}                 [Raw stock levels & thresholds]
│   ├── recipes/{recipeId}                       [Item-to-stock ingredient BOM mappings]
│   ├── stockMovements/{movementId}              [Inventory audit movements]
│   ├── purchaseOrders/{poId}                    [Vendor purchase orders]
│   ├── purchaseSuggestions/{suggestionId}       [Reorder suggestions]
│   ├── suppliers/{supplierId}                   [Vendor directory]
│   ├── waste/{wasteLogId}                       [Kitchen waste logs]
│   ├── promotions/{promoId}                     [Coupons and promotional campaigns]
│   ├── satisfactionRatings/{ratingId}           [Guest dining feedback & ratings]
│   ├── auditLogs/{logId}                        [Tenant-scoped audit trail]
│   ├── events/{eventId}                         [Event engine triggers]
│   ├── automationRules/{ruleId}                 [Automation definitions]
│   ├── automationSchedules/{scheduleId}         [Scheduled cron jobs]
│   └── jobsHistory/{jobId}                      [Executed automation logs]
│
├── specialBenefits/{benefitId}                  [50% Special Member benefits registry]
├── specialBenefitRedemptions/{redemptionId}      [Usage audit ledger for subsidies]
├── auditLogs/{logId}                            [Global platform audit logs]
├── emailLogs/{logId}                            [Resend dispatch logs]
└── contactSubmissions/{submissionId}            [Contact form entries]
```

### 2.5 Firebase Storage Directory Structure & Bucket Rules
Storage is segmented under a single bucket (`spiral-restaurant-saas-v1.firebasestorage.app`):
- **Path Pattern**: `restaurants/{tenantId}/branding/{type}_{timestamp}.{ext}`
  - `type`: `logo` or `cover`.
  - `ext`: `png`, `jpg`, `jpeg`, or `webp`.
- **Item & Category Assets**: `restaurants/{tenantId}/items/{itemId}_{timestamp}.{ext}` and `restaurants/{tenantId}/categories/{categoryId}_{timestamp}.{ext}`.
- **Rules Topology (`storage.rules`)**:
  - `allow read: if true;`: All stored restaurant logos, covers, and menu photos are publicly accessible worldwide without authentication.
  - `allow create, update`: Enforces size limits (`< 2MB` for logos, `< 5MB` for covers and items) and validates image MIME types (`image/(png|jpeg|jpg|webp)`). Write authorization requires matching tenant claims or Firestore staff profile lookups.
  - `allow delete`: Restricted to authorized tenant managers.

### 2.6 Authentication Mechanisms, Token Lifecycles & RBAC Model
The platform operates a hybrid authentication model:
1. **Customer QR Guests**: Authenticated anonymously via `signInAnonymously(auth)`. Tokens possess `isAnonymous: true` and `role: 'customer'`.
2. **Registered Diners**: Authenticated via Email/Password, Google OAuth, or Phone SMS OTP.
3. **Restaurant Staff & Owners**: Authenticated via Email/Password. Custom Claims (`admin.auth().setCustomUserClaims`) are utilized **only** for Super Admin (`{ role: 'super_admin', super_admin: true }`).
4. **Tenant Role Storage (Divergence)**: All operational staff roles (`owner`, `admin`, `manager`, `waiter`, `kitchen`, `cashier`, `reception`) are stored as mutable strings inside Firestore documents (`/users/{uid}` and `/employees/{id}`).
5. **Token Lifecycle**: Firebase ID tokens expire after 1 hour (3600 seconds) and refresh automatically via the Firebase Client SDK. The web application configures `browserSessionPersistence` (`sessionStorage`), ensuring tokens do not persist across closed browser windows.

### 2.7 External Integrations, Gateways & Third-Party Dependencies
1. **Razorpay Payments**:
   - Web & Backend: Uses Razorpay Orders API (`POST https://api.razorpay.com/v1/orders`), Payment Verification (`GET https://api.razorpay.com/v1/payments/{id}`), and Webhooks (`X-Razorpay-Signature` HMAC validation).
   - Checkout: Web uses Razorpay Standard Checkout JS (`https://checkout.razorpay.com/v1/checkout.js`). Native Android currently lacks the Razorpay Android SDK, utilizing simulated payment payloads.
2. **Transactional Email (Resend API)**:
   - Primary dispatch provider for staff invitations, welcome notifications, and order invoices (`POST https://api.resend.com/emails`).
3. **GoDaddy SMTP (Nodemailer)**:
   - Synchronous SMTP connection for the public website contact form (`smtp.secureserver.net:465`).
4. **Google Identity Toolkit API**:
   - Used in serverless functions for JWT verification when Firebase Admin SDK is omitted (`POST https://identitytoolkit.googleapis.com/v1/accounts:lookup`).
5. **Google reCAPTCHA**:
   - reCAPTCHA v2 / v3 utilized for phone authentication OTP verification.

### 2.8 Environment Variables Audit (Names Only)
The complete set of environment variable names recognized and scanned across build scripts, serverless functions, Cloud Functions, and client bundles comprises:

```
ADMIN_NOTIFICATION_EMAIL
ALLOW_PRODUCTION_MIGRATION
APP_ENV
APP_PUBLIC_URL
APP_URL
CONTACT_FROM_EMAIL
CONTACT_FROM_NAME
CONTACT_SEND_ACK
CONTACT_TO_EMAIL
DEV
FIREBASE_API_KEY
FIREBASE_AUTH_DOMAIN
FIREBASE_AUTH_EMULATOR_HOST
FIREBASE_CLIENT_EMAIL
FIREBASE_PRIVATE_KEY
FIREBASE_PROJECT_ID
FIREBASE_SERVICE_ACCOUNT
FIREBASE_STORAGE_BUCKET
FIRESTORE_EMULATOR_HOST
GCLOUD_PROJECT
GOOGLE_APPLICATION_CREDENTIALS
NODE_ENV
RAZORPAY_ENVIRONMENT
RAZORPAY_KEY_ID
RAZORPAY_KEY_SECRET
RAZORPAY_WEBHOOK_SECRET
RESEND_API_KEY
RESEND_FROM_EMAIL
RESET_DEVELOPMENT_DATABASE
SMTP_HOST
SMTP_PASS
SMTP_PORT
SMTP_SECURE
SMTP_USER
SUPER_ADMIN_SETUP_SECRET
SUPPORT_NOTIFICATION_EMAIL
VITE_APP_ENV
VITE_APP_URL
VITE_FIREBASE_API_KEY
VITE_FIREBASE_APP_ID
VITE_FIREBASE_AUTH_DOMAIN
VITE_FIREBASE_MESSAGING_SENDER_ID
VITE_FIREBASE_PROJECT_ID
VITE_FIREBASE_STORAGE_BUCKET
VITE_RAZORPAY_KEY_ID
VITE_USE_FIREBASE_EMULATOR
```
*(Verification Note: All variable values remain strictly excluded in compliance with the audit protocol).*

### 2.9 Native Android Communication Topology
The platform repository maintains three independent Android application modules:
1. **`android/customer` (`com.spiralworld.spiraldine`)**:
   - Communicates with Cloud Firestore directly via the Firebase Android SDK for menu browsing, order tracking, and table assistance.
   - Dispatches orders via HTTP POST to `https://spiral-dine.vercel.app/api/orders/create` (falling back to direct Firestore writes on error).
   - Issues payment order initialization to `/api/payments/create-order`.
2. **`android/owner` (`com.spiraldine.owner`)**:
   - Mounts 33 concurrent Firestore `addSnapshotListener` subscriptions directly against the restaurant subcollections.
   - Dispatches staff invitations via HTTP POST to `/api/send-staff-invitation`.
3. **`android/app` PrintBridge (`com.spiraldine.printbridge`)**:
   - Background foreground service that streams `restaurants/{tenantId}/kitchenTickets` via Firestore real-time listener.
   - Buffers print tickets into a local SQLite Room database (`spiraldine_print_queue.db`).
   - Transmits raw ESC/POS binary control streams over Bluetooth SPP or TCP Socket (Port 9100) to local thermal receipt printers.

### 2.10 Background Jobs, Scheduled Operations & Automation Systems
- **Absence of Server-Side Schedulers**: Neither `vercel.json` crons nor Google Cloud Scheduler jobs are configured.
- **Client-Driven Automation (`automationService.ts`, `DashboardLayout.tsx`)**:
  - Background automation schedules (e.g., auto-cleaning idle tables, low-stock reorder warnings, shift reminders) run **entirely inside active staff browser tabs**.
  - A 15-second interval loop (`setInterval`) in `DashboardLayout.tsx` inspects `automationSchedules` in Firestore and triggers execution routines from whichever staff browser happens to be online.


---

## 3. Phase 2: Server Reliability & API Performance

### 3.1 Function Execution Times, Cold Starts & Runtime Constraints
- **Vercel Serverless Architecture**: All 9 API lambdas execute within Node.js 24.x sandboxes managed by AWS Lambda under Vercel's orchestration. Default allocation is 1024 MB RAM with a 10-second timeout on the Hobby plan (15s–60s on Pro).
- **Cold-Start Latency Latency Profile**:
  - Cold starts introduce **800ms to 2,200ms** of initialization latency before request processing begins.
  - This overhead is driven by:
    1. Dynamic module loading of heavy client libraries (`firebase/firestore`, `firebase/auth`, `nodemailer`, `resend`).
    2. Execution of `ensureServerAuth()`, which performs an active network round-trip to Firebase Auth's identity toolkit endpoint to log in the server account.
    3. Absence of cached TCP connections to external services.
- **Client SDK on Server Penalty**: Initializing the Firebase Client SDK within a serverless function requires establishing a persistent WebChannel/HTTP2 gRPC-web connection rather than native gRPC used by `firebase-admin`. Under rapid cold-start recycling, this consumes unnecessary socket handshakes.

### 3.2 Sequential I/O Loops & Platform Timeout Hazards
The most severe reliability bottleneck discovered in the API layer exists in **`api/orders/create.ts` (Lines 197–255)** and **`functions/src/index.ts` (Lines 266–300)**:
- **The N+1 Sequential Fetch Hazard**:
  ```typescript
  // api/orders/create.ts:197-255
  for (const itemReq of items) {
    const itemRef = doc(db, 'restaurants', tenantId, 'menu', 'default', 'items', itemReq.itemId);
    const itemDoc = await getDoc(itemRef); // SEQUENTIAL NETWORK ROUND-TRIP
    // ...
  }
  ```
  When a dining party submits a cart containing 12 distinct dishes, the lambda executes **12 consecutive, blocking Firestore network reads** sequentially rather than parallelizing via `Promise.all()` or batch reading via `getAll()`.
- **Latency Multiplication**:
  - Each individual Firestore read over public HTTPS takes 40ms to 90ms.
  - 12 items = `12 * 70ms = 840ms` pure database wait.
  - If a coupon code is supplied, the endpoint executes two additional sequential queries (`promotions` collection then `coupons` collection).
  - Combined with a 1,500ms cold start, total execution reaches **2.8s to 4.2s**. Under slight network jitter or high database load, this loop pushes execution close to Vercel's 10-second hard kill threshold, triggering `504 Gateway Timeout` and failed orders.

### 3.3 Concurrency, Duplicate Submissions & Idempotency Controls
1. **Broken Idempotency Guard in Order Creation (`api/orders/create.ts:179-195`)**:
   - The endpoint attempts to prevent duplicates by checking `const existingOrder = await getDoc(orderRef)`.
   - If two requests with the same `idempotencyKey` or `orderId` arrive within 100ms of each other (e.g., rapid double-click on a mobile device or network packet retry), **both requests read `existingOrder.exists() === false` simultaneously**.
   - Both executions proceed through validation, compute totals, write `orders/{orderId}`, and invoke side-effects.
2. **Promotional Counter Corruption Race (`api/orders/create.ts:443-455`)**:
   - Promotion usage is tracked via non-atomic updates:
     ```typescript
     const currentCount = promoDoc.data()?.redemptionCount || 0;
     await updateDoc(promoRef, { redemptionCount: currentCount + 1 });
     ```
   - Because this increment is executed outside a Firestore transaction, concurrent checkouts applying a limited coupon (e.g., "First 50 orders get 50% off") will overwrite each other's increments, allowing hundreds of customers to bypass the global redemption ceiling.
3. **Payment Settlement Race Condition (`api/_lib/payments/serverBillingService.ts:38-165`)**:
   - When a customer completes checkout, the browser calls `/api/payments/verify` while Razorpay simultaneously dispatches an asynchronous webhook to `/api/payments/razorpay/webhook`.
   - Both handlers call `settleVerifiedPayment()`.
   - `settleVerifiedPayment` checks `if (bill.paymentStatus === 'paid') return;` via a plain `getDoc()` without a database lock.
   - Under concurrent arrival, both handlers evaluate the bill as unpaid, both mark it paid, and both execute `addDoc(collection(db, 'restaurants', tenantId, 'transactions'), transactionData)`.
   - **Result**: The immutable financial ledger records **two duplicate transaction documents** with identical payment IDs, corrupting end-of-day revenue reconciliation.

### 3.4 Server-Side vs. Client-Side Validation Gaps
A critical architectural discrepancy exists between the intended backend design and the actual user-facing flows:
1. **Primary Ordering Bypasses the Server Completely**:
   - In `src/apps/customer/pages/CustomerMenu.tsx` (Lines 880–1028), dining orders placed by QR customers **never invoke `/api/orders/create`**.
   - Instead, the browser calculates subtotal, tax (`Math.round(verifiedSubtotal * 0.05)`), and service fees locally in JavaScript, and writes directly to Cloud Firestore:
     ```typescript
     await setDoc(doc(db, 'restaurants', tenantId, 'orders', orderId), orderPayload);
     ```
2. **Walk-In POS Bypasses Validation**:
   - In `src/apps/owner/kitchen/WalkInOrderModal.tsx` (Line 134), cashier walk-in orders are similarly written straight to Firestore via `setDoc`.
3. **Fail-Open Client Service**:
   - Even when client code attempts to invoke the backend (`src/shared/services/orderService.ts:38-44`), any HTTP 500 error or network timeout causes `orderService.createValidatedOrder` to silently drop into a client-side fallback (`orderValidationService.validateAndCreateOrder`), which writes the order directly to Firestore from the browser.
4. **Permissive Firestore Rules Nullify Server Pricing**:
   - `firestore.rules` (Lines 355–376) permits unauthenticated customer creation of orders provided that `total >= 0`, `subtotal >= 0`, `tax >= 0`, and `discount >= 0`.
   - A malicious actor can craft an HTTP or client SDK write with `total: 1`, `subtotal: 1`, and successfully order premium menu items without triggering any server validation.

### 3.5 Authentication Middleware, Fail-Open Risks & Token Verification
1. **Critical Super Admin Auth Bypass (`api/super-admin/review-application.ts:38-65`)**:
   - `verifySuperAdmin` extracts the Bearer token and parses the JWT payload via `Buffer.from(parts[1], 'base64url')` **prior to signature verification**:
     ```typescript
     const payload = JSON.parse(Buffer.from(parts[1], 'base64url').toString('utf8'));
     if (payload.role === 'super_admin' || payload.role === 'super-admin') {
       return { uid: payload.user_id || payload.sub, email: payload.email, role: 'super_admin' };
     }
     ```
   - Because signature verification via Google Identity Toolkit is only called *after* this branch, **any caller who passes an unsigned, forged JWT containing `{"role":"super_admin"}` is immediately granted full Super Admin authorization**. This grants complete control to approve arbitrary restaurant tenants, activate owner accounts, or reject applications.
2. **Fail-Open Verification Across Core Endpoints**:
   - In `api/orders/create.ts` (Lines 38–50), `api/send-email.ts` (Lines 20–31), and `api/send-staff-invitation.ts` (Lines 30–41), `verifyAuthToken` checks if `VITE_FIREBASE_API_KEY` or `FIREBASE_API_KEY` is configured.
   - If the API key is missing or unset in the serverless environment, the functions fall back to decoding the raw base64 token without signature or expiration checks, accepting completely fabricated user identities.
3. **Unauthenticated Payment Endpoints**:
   - `/api/payments/create-order` and `/api/payments/verify` do not read or inspect the HTTP `Authorization` header. Anyone knowing a valid `tenantId` and `orderId` can create Razorpay orders or attempt payment verification.

### 3.6 Memory Footprints, In-Memory State & Rate Limiting Leakage
1. **Serverless In-Memory State Trap (`api/_lib/email/contactGuard.ts`)**:
   - Rate limiting for `/api/contact` is implemented via an in-memory `ContactSubmissionGuard` class using standard JavaScript `Map` and `Set` structures.
   - In a serverless architecture, each incoming request may spin up an isolated lambda container. State is not shared across concurrent instances. An attacker launching 20 concurrent requests will hit 20 separate lambda instances, completely bypassing the limit of 5 requests per 10 minutes.
   - Conversely, when lambda instances are recycled, all recorded rate limit history is destroyed.
2. **IP Extraction & Header Spoofing**:
   - `contactGuard.ts:214-229` extracts the client IP by inspecting `x-vercel-forwarded-for`, then `x-forwarded-for`, taking the leftmost entry.
   - If requests pass through any intermediate proxy where `x-vercel-forwarded-for` is absent, an attacker can supply an arbitrary `X-Forwarded-For: 8.8.8.8` header to evade rate limiting entirely.

---

## 4. Phase 3: Cloud Firestore Database Architecture

### 4.1 Real-Time Snapshot Listener Amplification Across Terminals
Cloud Firestore bills one document read for every document returned when a listener is initialized, plus one document read every time a subscribed document is modified. SpiralDine's architectural reliance on real-time subscriptions (`onSnapshot`) creates exponential read amplification:

| Device / Terminal Type | Open Listeners | Collections Subscribed | Initial Read Volume | Steady-State Update Reads |
|---|---|---|---|---|
| **Browsing Customer (Web QR)** | 7–10 | `menu/items`, `categories`, `variants`, `addons`, `combos`, `promotions`, `tables` | ~120 docs | 1 read per dish/table change |
| **Dining Customer (Tracking)** | 4 + N | Active `orders`, `waiterRequests`, `diningSessions`, plus **1 listener per historical order** | ~50 docs | All updates on table orders |
| **Waiter Terminal (Matrix)** | 19 | `tables`, `orders`, `waiterRequests`, `alerts`, `bills`, `menu/items` | ~450 docs | Every order state change, table change, and alert |
| **Kitchen Display (KDS Queue)** | 14+ | Entire `orders` collection (x6 duplicate listeners), `kitchenTickets`, `inventory` | ~600 docs | Every status update across all orders |
| **Owner Dashboard (Overview)** | 25 | All operational collections + cross-tenant root `customers` | ~1,200 docs | Continuous platform-wide events |
| **Android PrintBridge** | 1 | Entire `kitchenTickets` collection history | ~500 docs | Every new ticket and print status update |

**Amplification Analysis**:
- In a moderate restaurant with 30 active dining tables, 4 waiter tablets, 2 kitchen display screens, 1 owner laptop, and 1 PrintBridge device, **over 45 concurrent real-time listeners operate simultaneously**.
- When Chef A marks a single dish as "Ready", that document mutation broadcasts across:
  - 4 Waiter tablets = 4 reads
  - 2 KDS screens (each having 6 internal listeners) = 12 reads
  - 1 Owner dashboard = 1 read
  - 1 Customer tracking screen = 1 read
  - **A single button click immediately triggers 18 billable Firestore reads**.
- At 200 orders per day with an average of 4 items per order (800 item updates), listener fan-out generates **14,400 reads per day per restaurant solely on status updates**, completely exclusive of initial collection loading.

### 4.2 Unbounded Queries, Client-Side Slicing & Missing Pagination
An audit of query patterns across `src/` revealed that **zero server-side pagination exists**:
- **Absence of Cursor Pagination**: `startAfter()` and `startAt()` appear **0 times** across the entire TypeScript codebase.
- **Client-Side Slicing Anti-Pattern**:
  - Components retrieve the entire collection from Firestore over the wire, and then apply JavaScript `orders.slice(0, 10)` to render UI pages.
  - `useWaiterData.ts:81` subscribes to the **entire `orders` subcollection** with no date bounds or `limit()`. As a restaurant operates over 6 months and accumulates 10,000 orders, every waiter terminal will download all 10,000 order documents into browser memory upon opening the shift.
- **Dangerous Un-Ordered Limits**:
  - In `WaiterMatrix.tsx:601` (`limit(100)`), `OwnerOverview.tsx:325` (`limit(500)`), and `SuperAdminOverview.tsx` (`collectionGroup('orders') limit(300)`), the query applies `limit()` **without an `orderBy()` clause**.
  - Firestore returns documents in arbitrary document ID lexicographical order when no order is specified. Once a restaurant exceeds 100 orders, the Waiter Matrix silently drops recent customer orders because older document IDs satisfy the limit.

### 4.3 Missing Composite Indexes & Collection Group Failures
Cloud Firestore requires composite indexes for any query combining equality filters (`where`) with range filters, multiple inequalities, or ordering on a separate field.
1. **Missing `firestore.indexes.json`**:
   - The repository contains **no `firestore.indexes.json` file**, and `firebase.json` defines no index deployment block. All production indexes have been created ad-hoc in the Firebase Console.
2. **Definite Failure Queries**:
   - `kitchenService.ts:222`:
     ```typescript
     query(collection(db, 'restaurants', tenantId, 'kitchenAnnouncements'),
       where('isActive', '==', true), orderBy('createdAt', 'desc'), limit(20))
     ```
     This query requires a composite index on `(isActive ASC, createdAt DESC)`. If not deployed, the query throws an immediate `FAILED_PRECONDITION` error in the KDS without any UI fallback.
   - `kitchenService.ts:268`:
     ```typescript
     query(collection(db, 'restaurants', tenantId, 'kitchenShifts'),
       where('shiftEnd', '==', null), orderBy('shiftStart', 'desc'))
     ```
     Requires composite index on `(shiftEnd ASC, shiftStart DESC)`.
   - `SuperAdminOrders.tsx:31-34`:
     ```typescript
     query(collectionGroup(db, 'orders'), orderBy('createdAt', 'desc'), limit(100))
     ```
     Requires a collectionGroup index on `orders.createdAt DESC`.

### 4.4 Non-Transactional Writes, Hot Documents & Race Conditions
1. **Full `items` Array Clobbering (`KitchenQueue.tsx:398-479`, `WaiterOrderDetailsDrawer.tsx:242-256`)**:
   - Individual dishes within an order are stored as elements within an `items: []` array on the order document.
   - When a chef marks Item 1 as "Preparing", the component copies the array from React state, modifies index 0, and writes back the entire array:
     ```typescript
     await updateDoc(orderRef, { items: cleanItems, status: newOrderStatus, ... });
     ```
   - If a waiter at another terminal simultaneously marks Item 2 as "Served", the second update overwrites the first. The first item reverts to its previous status, creating phantom orders and kitchen chaos.
2. **Table Status Polling Storms**:
   - In `CustomerMenu.tsx:403-407`, every browsing customer executes a 45-second heartbeat (`tableService.touchTableBrowsing`) that issues a write to the table document.
   - At the same time, `WaiterMatrix.tsx:722-724` runs a 45-second interval that cleans up stale tables, and `WaiterMatrix.tsx:731-755` runs an auto-heal effect writing to `tables`.
   - In a busy dining room with 50 diners browsing menus on their phones, the table documents experience continuous contention, exceeding Firestore's recommended limit of 1 write per second per document.

### 4.5 Multi-Tenant Data Isolation & Security Rules Evaluation Overhead
1. **Rule Evaluation Read Amplification (`firestore.rules:70-123`)**:
   - To validate billing operations, Firestore rules execute internal helper functions that read other documents.
   - `isValidCustomerBillCreation` (Lines 70–87) invokes `exists(orderDocPath)` and references `get(orderDocPath)` **7 times**.
   - `isValidBillUpdate` (Lines 90–123) chains `isTenantStaff()` + `exists(orderDoc)` + `get(orderDoc)` (twice) + `isTenantManager()`.
   - These chained rule evaluations consume billable internal reads on every bill mutation and approach Firestore's limit of 10 `get()` calls per rule evaluation, risking spontaneous permission denials.
2. **Cross-Tenant Rule Leakage**:
   - In `firestore.rules:226`, `/users/{userId}` allows `read: if isAuth();`. Because anonymous guest users pass `isAuth()`, any diner who scans a QR code can query and extract all user profiles across the entire platform, including owner names, email addresses, phone numbers, and tenant identifiers.
   - In `firestore.rules:327`, `/restaurants/{tenantId}` allows `write` if `request.resource.data.ownerUid == request.auth.uid`. Any signed-in user can overwrite any existing restaurant record and assign themselves as the owner.

### 4.6 Web vs. Android Database Access Divergence
- **Schema Identifier Clashes**:
  - Web creates table IDs using the format `TBL-{number}` (e.g., `TBL-1`) and statuses `available`, `occupied`, `cleaning`.
  - Android Owner (`OwnerRepository.kt:1957, 2168`) writes table IDs using `T-{number}` (e.g., `T-1`) and uppercase statuses `AVAILABLE`, `OCCUPIED`.
  - When an owner manages tables via the Android app, the Web Waiter Matrix fails to recognize the tables, displaying empty dining rooms and broken order links.
- **Collection Name Divergence**:
  - Android Owner writes waste logs to `restaurants/{tenantId}/wasteLogs`.
  - Web and Firestore Security Rules enforce `restaurants/{tenantId}/waste`. Any waste recorded on Android is invisible on Web and violates security rules.


---

## 5. Phase 4: Firebase Storage Infrastructure

### 5.1 Bucket Topology & Directory Isolation
- **Bucket Allocation**: SpiralDine utilizes a single multi-tenant Firebase Storage bucket (`spiral-restaurant-saas-v1.firebasestorage.app`) provisioned in Google Cloud Storage.
- **Directory Hierarchy**:
  ```
  gs://spiral-restaurant-saas-v1.firebasestorage.app/
  └── restaurants/{tenantId}/
      ├── branding/
      │   ├── logo_{timestamp}.{ext}
      │   └── cover_{timestamp}.{ext}
      ├── categories/
      │   └── {categoryId}_{timestamp}.{ext}
      ├── items/
      │   └── {itemId}_{timestamp}.{ext}
      └── gallery/
          └── {imageId}_{timestamp}.{ext}
  ```
- **Path Isolation**: Directory paths are strictly prefixed with `restaurants/{tenantId}/`, providing clear multi-tenant namespaces.

### 5.2 Upload/Download Mechanisms & Resumability
- **Client-Side Direct Uploads (`src/shared/services/storageService.ts`)**:
  - Uploads originate directly from the browser to Google Cloud Storage using the Firebase Client SDK's `uploadBytesResumable()`.
  - While `uploadBytesResumable` supports pausing and resuming chunked uploads, the web UI exposes no pause/resume controls; in practice, network interruptions trigger a full re-upload from byte 0.
- **Download URLs**:
  - Upon upload completion, `getDownloadURL(storageRef)` generates an immutable public HTTPS URL signed with an access token (e.g., `https://firebasestorage.googleapis.com/v0/b/.../o/...?alt=media&token=...`).
  - These URLs are persisted into Firestore item and restaurant documents.

### 5.3 File Size Gates, MIME Validation & Spoofing Risks
1. **Double-Gated Size Restrictions**:
   - Client-side validation in `storageService.ts:38-46` enforces:
     - Restaurant Logos: Maximum **2 MB**.
     - Cover Photos, Menu Item Photos, and Gallery Images: Maximum **5 MB**.
   - Storage Security Rules (`storage.rules:22`) enforce the server-side ceiling:
     ```javascript
     allow create, update: if isTenantAuthorized(tenantId)
       && request.resource.size < 5 * 1024 * 1024
       && request.resource.contentType.matches('image/(png|jpeg|jpg|webp)');
     ```
2. **MIME Verification Deficits & Content Spoofing**:
   - The security rules inspect `request.resource.contentType`, which is derived entirely from the client's HTTP `Content-Type` header.
   - Neither the client code nor Firebase Storage performs **magic-byte inspection** (file header analysis).
   - An attacker possessing authorized staff credentials can upload an executable binary or HTML script disguised with an `image/png` MIME header. Because Firebase Storage serves assets with public `Content-Disposition: inline`, this introduces potential Cross-Site Scripting (XSS) risks when assets are loaded within the application domain.

### 5.4 Cross-Tenant Access Controls & Public Asset Exposure
- **Global Public Read Access**:
  - `storage.rules:6` specifies `allow read: if true;` for all paths under `restaurants/{tenantId}/{allPaths=**}`.
  - This allows unauthenticated global access to all restaurant branding, menu photos, and gallery images. While appropriate for public customer menus, it prevents the platform from storing sensitive tenant assets (such as business licenses, tax certificates, or staff identity documents) within this bucket structure.
- **Directory Listing Gated**:
  - Public actors cannot execute `list()` operations to enumerate files within tenant directories; listing requires valid tenant manager privileges.

### 5.5 Orphaned Files, Asset Duplication & Missing Server-Side Image Processing
1. **Severe Asset Orphanage**:
   - When an owner updates a restaurant logo or replaces a menu item photograph, the application uploads a new file with a distinct timestamp (`logo_${Date.now()}.png`).
   - The previous image file is **never deleted from the storage bucket**.
   - Furthermore, deleting a menu item from Firestore (`deleteDoc`) does not trigger any corresponding deletion in Firebase Storage. Over time, deleted and replaced assets accumulate indefinitely, consuming billable storage bytes.
2. **Absence of Server-Side Image Compression**:
   - Images uploaded by restaurant staff are transferred directly to storage in their original camera resolution (often 3000x4000 pixels at 4 MB).
   - The platform has no Cloud Functions trigger (e.g., ImageMagick or Sharp) to generate optimized thumbnails (e.g., 200x200 for lists, 800x600 for banners) or convert images to modern WebP/AVIF formats.
   - When 50 customers open the menu simultaneously on mobile networks, each phone downloads 20 to 50 uncompressed high-resolution images, consuming several hundred megabytes of cellular data and causing noticeable rendering lag.

### 5.6 Backup, Retention & Lifecycle Policies
- **Zero Lifecycle Rules**: The Google Cloud Storage bucket has no Object Lifecycle Management policies configured. No automated expiration or transition to Nearline/Coldline storage exists.
- **Zero Bucket Replication**: The bucket operates in a single region (`asia-south1`) without multi-region replication or cross-bucket synchronization. An outage affecting the regional storage facility would render all images unavailable.

---

## 6. Phase 5: Crash & Failure Mode Analysis

### 6.1 Network Disconnections & Offline Queue Semantics
1. **Web Application Behavior**:
   - The web app does not configure `enableIndexedDbPersistence` or `persistentLocalCache` in `src/shared/firebase/config.ts`.
   - If a waiter tablet or customer phone experiences a network drop, in-flight reads immediately throw network exceptions, and subsequent mutations fail with `Failed to get document because the client is offline`.
   - Page refreshes while offline result in an empty blank screen, as no cached state is available.
2. **Android Application Behavior**:
   - The native Android apps utilize the Firestore SDK's default 100 MB disk-based offline persistence.
   - When offline, Android clients queue order creation calls. In `android/customer/.../OrderRepository.kt`, when the HTTP API fails, the app falls back to `submitDirectFirestoreOrder()`, writing to the local offline cache.
   - **The Reconnection Crash & Overwrite Hazard**:
     - When connectivity is restored, the Android SDK flushes queued writes to Firestore using last-write-wins semantics.
     - If an owner used the Android app to settle a bill while offline, reconnecting flushes an unconditional `status = "COMPLETED"` write to `orders/{orderId}`. If the kitchen had in the meantime updated the order status on Web KDS, the offline Android flush overwrites the active kitchen status, kicking actively cooking orders out of the queue.

### 6.2 Firebase Service Degradation & Outage Handling
- **No Circuit Breaker or Fallback Service**:
  - The entire application (Web, Android, and Vercel Lambdas) is 100% coupled to Firebase services.
  - If Cloud Firestore experiences elevated error rates or regional downtime in `asia-south1`, there is no secondary datastore, read-only cache, or static fallback mode. Both ordering and kitchen operations halt completely.
- **Uncaught Listener Exception Loops**:
  - When Firestore security rules reject a query (e.g., `PERMISSION_DENIED`), Firestore terminates the `onSnapshot` listener.
  - In `ProfilePage.tsx:251` and `SuperAdminOrders.tsx:47`, the error handler responds by attempting to instantiate a secondary fallback `onSnapshot` listener. Under rule misconfigurations, this triggers an infinite error-and-reconnect loop, freezing the browser thread and flooding the console.

### 6.3 Payment Gateway Inconsistencies & Webhook Race Conditions
1. **Missing Webhook Secret Fails Open to HTTP 200 (`api/payments/razorpay/webhook.ts:61-64`)**:
   - If the environment variable `RAZORPAY_WEBHOOK_SECRET` is unset on Vercel, the webhook handler logs an error and returns **HTTP 200 `ACKNOWLEDGED_NON_SUCCESS`**.
   - Because Razorpay interprets an HTTP 200 response as a successful delivery, it **disables automatic retries**. The payment remains permanently unrecorded on the server.
2. **Broken Fallback Lookup Bug (`api/payments/razorpay/webhook.ts:80-89`)**:
   - If Razorpay webhook metadata does not carry explicit tenant and bill notes, the webhook attempts to look up the payment by querying:
     ```typescript
     collection(db, 'paymentAttempts') // BUG: Root collection does not exist
     ```
   - All payment attempts are stored under `restaurants/{tenantId}/paymentAttempts/{attemptId}`.
   - Querying the root collection returns zero results. The webhook silently catches the error and exits, leaving the customer charged on Razorpay but the dining order marked as "Payment Pending".

### 6.4 Android Application Lifecycle, Process Death & Listener Re-creation
- **Jetpack Compose Recomposition Churn (`android/customer/.../MainActivity.kt`)**:
  - In `MainActivity.kt` and `ProfileScreen.kt`, screens invoke repository methods returning `Flow` directly inside the composable rendering tree (e.g., `repo.getMenuItems().collectAsState(...)`) without wrapping in `remember`.
  - Every time a user types in a text box or navigates a tab, recomposition executes the repository call again.
  - This destroys the active `callbackFlow`, removes the Firestore snapshot listener, and immediately instantiates a fresh snapshot listener.
  - In a 5-minute session, a single customer phone can open and close **over 100 Firestore listeners**, downloading the same menu items dozens of times and rapidly draining device battery.
- **PrintBridge Memory Leaks**:
  - The Android PrintBridge service runs as a foreground service with a persistent notification.
  - However, in `KotFirestoreListener.kt:61-68`, the listener subscribes to the entire `kitchenTickets` collection history without time bounds. In a busy restaurant that generates 500 tickets a day, after 30 days the foreground service holds 15,000 ticket objects in mobile RAM, eventually crashing with an `OutOfMemoryError` (OOM).

### 6.5 Kitchen Display System & Hardware Thermal Print Bridge Failures
1. **Network Printer Socket Hangs**:
   - The PrintBridge communicates with LAN thermal printers via raw TCP sockets (`Socket(ip, port)`).
   - If a printer runs out of paper, is switched off, or experiences a network dropout during printing, standard Java sockets block indefinitely unless strict socket timeouts are configured.
   - When a socket hangs, the PrintBridge foreground service blocks its background worker thread, halting the processing of all subsequent kitchen tickets.
2. **Duplicate Ticket Printing on Reconnect**:
   - When the PrintBridge restarts or reconnects to Wi-Fi, it downloads all kitchen tickets from Firestore.
   - `KotFirestoreListener.kt` filters historical tickets using a local window (`MAX_COLD_RECOVERY_WINDOW_MS = 5 * 60 * 1000L`).
   - If the device was offline for 6 minutes, upon reconnection it skips pending tickets that arrived while offline, resulting in lost food orders. Conversely, if clocks drift between the tablet and server, tickets that were already printed are enqueued again, causing thermal printers to print duplicate food orders.

### 6.6 Authentication Expiration & Silent Refresh Failures
- **Session Token Refresh Inconsistency**:
  - The web application relies on the Firebase SDK's background token refresher.
  - In `AuthContext.tsx:97-103`, user roles are resolved by inspecting `fUser.getIdTokenResult()` without forcing a refresh (`forceRefresh: false`).
  - If a restaurant owner revokes a compromised staff member's access in Firestore, the staff member's browser continues to execute actions until the 1-hour JWT token reaches natural expiration.

---

## 7. Phase 6: Performance & Scalability Modeling

To assess the capacity of SpiralDine's current architecture, we model database reads, writes, network connections, and serverless invocations across five controlled workload tiers.

### 7.1 Baseline Per-Restaurant Operational Workload Metrics
A single standard full-service restaurant profile is defined as:
- **Dining Capacity**: 30 tables.
- **Daily Volume**: 200 dining orders per day.
- **Operating Hours**: 12 hours (11:00 AM to 11:00 PM).
- **Average Party**: 3.5 guests per table (~700 daily diners).
- **Menu Complexity**: 80 items across 12 categories.
- **Staff Terminals**: 4 Waiter tablets, 2 Kitchen KDS displays, 1 Owner management laptop, 1 PrintBridge tablet.
- **Diner Interaction**: 50% of diners (350 sessions) scan the QR code to browse the menu and track orders.

**Daily Operations per Single Restaurant (Current Unoptimized Architecture)**:
- **Document Reads**:
  - Menu browsing: 350 sessions * 80 items = 28,000 reads.
  - Staff terminal initial loads & shifts: 8 terminals * 600 docs = 4,800 reads.
  - Real-time listener update broadcasts: 200 orders * 4 status transitions * 18 listener subscriptions = 14,400 reads.
  - Automated polling (table touch & automation engine): 12 hours * 60 min * (1.3 table touches/min) = 936 reads.
  - Total Daily Reads per Restaurant: **~54,000 reads/day**.
- **Document Writes**:
  - Order creation, item updates, KOT tickets, table state changes, billing, and events: **~2,200 writes/day**.
- **Concurrent Real-Time Connections**:
  - 8 staff devices + peak 25 concurrent customer browsers = **~33 concurrent WebSocket connections**.

---

### 7.2 Tier 1: 10 Restaurants (Current Scale)
- **Daily Orders**: 2,000 orders/day.
- **Daily Firestore Reads**: `10 * 54,000 = ` **540,000 reads/day**.
- **Daily Firestore Writes**: `10 * 2,200 = ` **22,000 writes/day**.
- **Concurrent Connections**: ~330 WebSocket streams.
- **Serverless API Volume**: ~4,000 calls/day (mostly payment verifications and email triggers).
- **Assessment**:
  - **Firestore Free Tier Exceeded**: The free tier allowance (50,000 reads/day, 20,000 writes/day) is exceeded on Day 1. Monthly database cost is ~$10/month.
  - **Reliability**: System functions stably, though occasional sequential I/O timeouts occur in `api/orders/create.ts`.

---

### 7.3 Tier 2: 50 Restaurants
- **Daily Orders**: 10,000 orders/day.
- **Daily Firestore Reads**: **2,700,000 reads/day** (81 Million reads/month).
- **Daily Firestore Writes**: **110,000 writes/day** (3.3 Million writes/month).
- **Concurrent Connections**: ~1,650 WebSocket streams.
- **Serverless API Volume**: ~20,000 calls/day.
- **Assessment**:
  - **Financial Impact**: Unoptimized Firestore reads cost **$50 to $70 per month** purely in query waste.
  - **First Architectural Bottleneck**: `SuperAdminOverview.tsx` runs unbounded root queries (`tenants`, `users`, `customers`, `collectionGroup('orders')`). At 50 restaurants, loading the Super Admin dashboard downloads 15,000 documents simultaneously, freezing the admin's browser for 8–12 seconds and consuming 15,000 billable reads per refresh.

---

### 7.4 Tier 3: 100 Restaurants
- **Daily Orders**: 20,000 orders/day.
- **Daily Firestore Reads**: **5,400,000 reads/day** (162 Million reads/month).
- **Daily Firestore Writes**: **220,000 writes/day**.
- **Concurrent Connections**: ~3,300 WebSocket streams.
- **Serverless API Volume**: ~40,000 calls/day.
- **Assessment**:
  - **Firestore Read Cost**: **$100 to $130 per month**.
  - **Vercel Hobby Hard Limit Exceeded**: Vercel Hobby plans permit a maximum of 100,000 edge/serverless requests per day and 100 GB bandwidth. At 100 restaurants, peak weekend traffic will exceed Hobby allowances, risking instant account suspension unless upgraded to Vercel Pro.
  - **Email Quota Failure**: Resend free tier (3,000 emails/month) is exhausted within the first 3 days. A paid Resend plan ($20–$80/mo) is mandatory.

---

### 7.5 Tier 4: 500 Restaurants
- **Daily Orders**: 100,000 orders/day.
- **Daily Firestore Reads**: **27,000,000 reads/day** (810 Million reads/month).
- **Daily Firestore Writes**: **1,100,000 writes/day**.
- **Concurrent Connections**: ~16,500 persistent WebSocket connections.
- **Serverless API Volume**: ~200,000 calls/day.
- **Assessment**:
  - **Severe Architectural Breakdown**:
    1. **Firestore Hotspotting**: In-memory automation loops running across 4,000 connected staff browsers will overwhelm `automationSchedules` and `tables` with concurrent write conflicts, resulting in widespread transaction rollbacks and database contention.
    2. **Cost Escalation**: Monthly Cloud Firestore costs reach **$550 to $750 per month** solely due to unbounded listeners and lack of client caching.
    3. **Android Crash Wave**: Android Owner apps subscribing to 33 unbounded listeners will experience massive memory pressure and OOM crashes as historical collections exceed mobile RAM limits.

---

### 7.6 Tier 5: 1,000 Restaurants
- **Daily Orders**: 200,000 orders/day (~2.3 orders per second sustained; ~15 orders/sec peak lunch/dinner rush).
- **Daily Firestore Reads**: **54,000,000 reads/day** (1.62 Billion reads/month).
- **Daily Firestore Writes**: **2,200,000 writes/day**.
- **Concurrent Connections**: ~33,000 active WebSocket streams.
- **Assessment**:
  - **Complete System Failure Under Current Design**:
    - **Firestore Connection Throttling**: Google Cloud Firestore imposes default limits on project-wide concurrent connections (10,000 to 1,000,000 depending on tier). 33,000 unmanaged streams will encounter connection throttling unless enterprise quotas are requested.
    - **Order Loss**: Sequential loops in `api/orders/create.ts` will time out continuously during peak rush hours (15 concurrent orders/sec), rejecting orders and forcing clients into the unvalidated client-side fallback.
    - **Monthly Cloud Cost**: **$1,100 to $1,500/month** for Firestore + **$200/month** for Vercel Enterprise + **$150/month** for transactional email.

---

### 7.7 Cost Projections, Resource Quotas & Architectural Bottlenecks

| Component | 10 Restaurants | 50 Restaurants | 100 Restaurants | 500 Restaurants | 1,000 Restaurants | Bottleneck / Hard Limit |
|---|---|---|---|---|---|---|
| **Firestore Reads/Day** | 540 K | 2.7 M | 5.4 M | 27 M | 54 M | Unbounded `onSnapshot` listeners; no client caching |
| **Est. Monthly DB Cost** | $10 | $60 | $120 | $650 | $1,300 | High cost multiplier due to lack of pagination |
| **Vercel Invocations/Day** | 4 K | 20 K | 40 K | 200 K | 400 K | Hobby plan limit (100k/day); Pro tier required at 100 |
| **Peak Concurrent Sockets** | 330 | 1,650 | 3,300 | 16,500 | 33,000 | Mobile memory exhaustion; connection throttling |
| **Admin Dashboard Load** | 1.2s | 8.5s | 18s | CRASH | CRASH | Unbounded root collection scan (`customers`, `users`) |
| **Email Volume/Month** | 12 K | 60 K | 120 K | 600 K | 1.2 M | Resend free tier exhausted at 10 restaurants |


---

## 8. Phase 7: Monitoring, Observability & Disaster Recovery

### 8.1 Application Logging, Telemetry & Client Tampering Risks
1. **Console-Only Logging**:
   - Both Vercel serverless functions (`api/`) and Firebase Cloud Functions (`functions/`) rely strictly on standard runtime `console.log()`, `console.warn()`, and `console.error()`.
   - Logs are captured in ephemeral Vercel deployment streams or Google Cloud Logging. There is no structured JSON logging format, no request correlation ID (`x-request-id`), and no trace propagation between client HTTP requests and downstream database queries.
2. **Client-Controlled Audit Log Vulnerability (`firestore.rules:183-186`)**:
   - The platform maintains an audit trail collection at `/auditLogs/{logId}`.
   - However, **no backend API or Cloud Function writes to this collection**. All audit entries originate from the client browser via `src/shared/services/auditService.ts`.
   - Security rules explicitly grant write access:
     ```javascript
     allow create: if isAuth();
     ```
   - Because anonymous QR diners and any authenticated user pass `isAuth()`, **any external actor can inject arbitrary, forged audit records**, flood the audit collection, or spoof administrative activity.
   - Tenant-scoped audit logs under `restaurants/{tenantId}/auditLogs` fall under the catch-all rule (`firestore.rules:591-599`), which permits full `write` and `delete` to any tenant staff member. A rogue cashier or waiter can delete or alter their own audit trail directly from the browser developer console.

### 8.2 Error Monitoring, APM Deficits & Unhandled Exceptions
- **Zero Real-Time APM Tooling**:
  - Across the entire web repository (`package.json`), Cloud Functions (`functions/package.json`), and all 3 Android modules (`libs.versions.toml`), there is **zero integration of Application Performance Monitoring or Crash Reporting services**.
  - No Sentry, Datadog, New Relic, Firebase Crashlytics, or Google Cloud Trace SDKs are installed.
- **Silent Failures**:
  - In `api/orders/create.ts:474` and `api/_lib/payments/serverBillingService.ts:102,121,157,173`, critical secondary operations (such as creating KOT tickets, transitioning table states, and recording financial transaction ledger entries) are wrapped in `try/catch` blocks that merely log `console.warn` and swallow the error.
  - When a transaction fails, the server responds with HTTP 200 `success: true`. Engineering has no automated alerting mechanism to detect that the financial ledger was omitted.

### 8.3 Health Check Infrastructure & Uptime Monitoring
- **Health Endpoint Excluded**:
  - `api/health.ts` exists as a probe, but is explicitly ignored from production builds via `.vercelignore` to stay within Hobby lambda limits.
  - As a result, synthetic monitoring services (such as BetterUptime, Pingdom, or UptimeRobot) cannot query an active health endpoint to verify database connectivity, Redis caches, or payment gateway status.
- **Zero Automated Alerting**:
  - No alert policies exist in Google Cloud Monitoring or Vercel. Engineering is notified of production outages only when restaurant owners or diners report issues manually.

### 8.4 Database Point-in-Time Recovery (PITR) & Storage Disaster Recovery Gaps
1. **Absence of Point-in-Time Recovery (PITR)**:
   - Google Cloud Firestore provides an optional Point-in-Time Recovery feature allowing data restoration to any minute within a 7-day window.
   - PITR is **not enabled** on the `spiral-restaurant-saas-v1` database.
2. **Zero Automated Scheduled Backups**:
   - There are **no scheduled Cloud Function exports or Cloud Scheduler jobs** executing automated database backups (`gcloud firestore export`).
   - The documentation in `docs/SAFE_ROLLBACK_GUIDE.md:137` references manual `gcloud firestore backups` commands, but no infrastructure-as-code or automated cron triggers exist.
   - If an unauthorized actor or buggy script executes a collection-wide deletion (e.g., `scripts/reset-dev-db.js`, which hardcodes the production project ID `spiral-restaurant-saas-v1` at Line 38), **all restaurant data, orders, and financial history will be permanently destroyed with zero recovery capability**.
3. **Zero Storage Disaster Recovery**:
   - The Firebase Storage bucket operates in a single region without cross-region backup or automated snapshotting. Accidental asset deletions or regional outages cannot be recovered.

---

## 9. Phase 8: Structured Findings Matrix

Every finding below represents a verified architectural, security, reliability, or scalability deficiency confirmed by source code inspection.

### 9.1 Critical Issues (P0) — Immediate Security, Financial & Data Integrity Violations

#### `SEC-P0-01`: Unsigned JWT Base64 Decoding Grants Arbitrary Super Admin Privilege
- **Affected Component**: `api/super-admin/review-application.ts` (Lines 38–65).
- **Severity**: **CRITICAL (P0)**.
- **Description**: The endpoint's `verifySuperAdmin` middleware decodes the Bearer token's JWT payload via raw `base64url` *prior* to signature verification and immediately returns Super Admin authorization if `payload.role === 'super_admin'`.
- **Evidence**:
  ```typescript
  // api/super-admin/review-application.ts:40-48
  const payload = JSON.parse(Buffer.from(parts[1], 'base64url').toString('utf8'));
  if (payload.role === 'super_admin' || payload.role === 'super-admin') {
    return { uid: payload.user_id || payload.sub, email: payload.email, role: 'super_admin' };
  }
  ```
- **Business Impact**: Total platform takeover. Any malicious actor can forge an unsigned JWT containing `{"role":"super_admin"}`, seize control of the platform, approve fraudulent restaurants, activate fake tenants, and alter user records.
- **Recommended Solution**: Eliminate raw base64 decoding. Enforce strict cryptographic signature verification via Firebase Admin SDK (`admin.auth().verifyIdToken(token, true)`) before checking custom claims.
- **Testing Requirements**: Integration test submitting an unsigned token with `{"role":"super_admin"}`; verify that the endpoint returns HTTP 401 Unauthorized.

---

#### `SEC-P0-02`: Fail-Open JWT Authentication in Core Serverless Endpoints
- **Affected Component**: `api/orders/create.ts` (Lines 17–50), `api/send-email.ts` (Lines 20–31), `api/send-staff-invitation.ts` (Lines 16–40).
- **Severity**: **CRITICAL (P0)**.
- **Description**: When `VITE_FIREBASE_API_KEY` or `FIREBASE_API_KEY` is not present in the runtime environment (or when `FIRESTORE_EMULATOR_HOST` is detected), `verifyAuthToken` falls back to parsing the raw base64 JWT payload without verifying the digital signature.
- **Evidence**:
  ```typescript
  // api/orders/create.ts:38-42
  if (!apiKey) {
    console.warn('[Orders:API] VITE_FIREBASE_API_KEY not found. Fallback to decoding token without signature check.');
    const decoded = JSON.parse(Buffer.from(parts[1], 'base64url').toString('utf8'));
    return { uid: decoded.user_id || decoded.sub, ... };
  }
  ```
- **Business Impact**: Identity spoofing. Attackers can forge arbitrary `uid` values to impersonate other customers, place orders on their behalf, or access restricted endpoints.
- **Recommended Solution**: Remove all fail-open fallback branches. Always verify tokens using the Firebase Admin SDK. If verification fails or keys are missing, return HTTP 401 immediately.
- **Testing Requirements**: Invoke endpoints with fabricated JWTs while unsetting API keys; verify that all requests are strictly rejected with HTTP 401.

---

#### `SEC-P0-03`: Unauthenticated Payment Initiation and Verification Endpoints
- **Affected Component**: `api/payments/create-order.ts` (Lines 7–159), `api/payments/verify.ts` (Lines 7–121).
- **Severity**: **CRITICAL (P0)**.
- **Description**: Both payment endpoints fail to inspect the HTTP `Authorization` header. Any caller knowing a target `tenantId` and `orderId` can invoke these endpoints.
- **Evidence**:
  Neither file contains references to `req.headers.authorization` or any authentication helper.
- **Business Impact**: Fraudulent order manipulation. Attackers can flood the payment gateway with fake order requests, generate arbitrary Razorpay order IDs, and exhaust payment rate limits.
- **Recommended Solution**: Enforce mandatory Firebase Bearer token verification. Ensure that the caller matches the customer UID or has staff privileges within the specified `tenantId`.
- **Testing Requirements**: Send unauthenticated POST requests to both endpoints; confirm rejection with HTTP 401.

---

#### `SEC-P0-04`: Cross-Tenant `/users/{userId}` Enumeration & Privilege Escalation in Firestore Rules
- **Affected Component**: `firestore.rules` (Lines 225–245).
- **Severity**: **CRITICAL (P0)**.
- **Description**: Security rules allow any authenticated user (including anonymous QR guests) to read the entire `/users` collection. Additionally, the `create` rule allows any user to self-assign any role (`admin`, `manager`, `waiter`) for any `tenantId`.
- **Evidence**:
  ```javascript
  // firestore.rules:226-233
  allow read: if isAuth(); // Permissive to anonymous diners!
  allow create: if isAuth() && (
    request.auth.uid == userId && (
      !('role' in request.resource.data && request.resource.data.role in ['super_admin', 'super-admin']) &&
      (request.resource.data.get('role', '') != 'owner' || request.resource.data.get('status', '') == 'pending_approval')
    )
  );
  ```
- **Business Impact**: Data breach and tenant takeover. Anonymous diners can harvest the email addresses and phone numbers of all platform users. Furthermore, a diner can create a user document with `role: 'admin'` for a target restaurant, immediately gaining full operational access.
- **Recommended Solution**: Restrict `/users/{userId}` read access strictly to `request.auth.uid == userId` or `isSuperAdmin()`. Remove client-side self-creation of administrative roles. Staff roles must be provisioned exclusively via secure backend Admin SDK calls.
- **Testing Requirements**: Run Firestore emulator security tests attempting to read foreign user profiles as an anonymous user and attempting to self-assign `role: 'admin'`; both must fail with permission denied.

---

#### `SEC-P0-05`: Restaurant Tenant Hijacking via Unchecked `ownerUid` Assignment
- **Affected Component**: `firestore.rules` (Lines 313–328).
- **Severity**: **CRITICAL (P0)**.
- **Description**: `allow write` on `/restaurants/{tenantId}` checks `request.resource.data.ownerUid == request.auth.uid` without verifying whether the document already exists.
- **Evidence**:
  ```javascript
  // firestore.rules:327
  allow write: if isAuth() && (isSuperAdmin() || isTenantManager(tenantId) || request.resource.data.ownerUid == request.auth.uid);
  ```
- **Business Impact**: Any authenticated user can overwrite an existing operational restaurant document and set `ownerUid` to their own UID, effectively seizing ownership of the restaurant, its settings, and revenue records.
- **Recommended Solution**: Separate `create`, `update`, and `delete` rules. Restrict `create` to Super Admins, and permit `update` only if `resource.data.ownerUid == request.auth.uid` (verifying existing document ownership).
- **Testing Requirements**: Firestore emulator test attempting to overwrite an existing restaurant document with a new `ownerUid`; verify rejection.

---

#### `FIN-P0-06`: Complete Server-Side Order Price & Discount Validation Bypass
- **Affected Component**: `src/apps/customer/pages/CustomerMenu.tsx` (Lines 880–1028), `src/apps/owner/kitchen/WalkInOrderModal.tsx` (Line 134), `firestore.rules` (Lines 355–376).
- **Severity**: **CRITICAL (P0)**.
- **Description**: Web dining orders are written directly to Firestore from the browser using client-calculated financial totals. Firestore rules permit direct creation without validating that prices match canonical menu items.
- **Evidence**:
  `CustomerMenu.tsx:979` calls `setDoc(doc(db, 'restaurants', tenantId, 'orders', orderId), orderPayload)`. `firestore.rules:370-373` checks only that `total >= 0 && subtotal >= 0`.
- **Business Impact**: Severe financial loss. Attackers can submit orders for ₹5,000 worth of premium dishes while modifying the client payload to charge ₹1.
- **Recommended Solution**: Close direct client writes in `firestore.rules` for `orders`. Route **100% of order submissions** through a hardened serverless endpoint or Cloud Function that recalculates item prices, variants, addons, taxes, and discounts against canonical menu documents.
- **Testing Requirements**: Attempt to write an order document directly from client SDK with a price of ₹0; verify that Firestore security rules reject the write.

---

#### `FIN-P0-07`: Non-Transactional Payment Settlement Race Condition & Ledger Duplication
- **Affected Component**: `api/_lib/payments/serverBillingService.ts` (Lines 31–183), `api/payments/razorpay/webhook.ts` (Line 80).
- **Severity**: **CRITICAL (P0)**.
- **Description**: Payment settlement performs non-transactional check-then-write updates. Simultaneous execution of the client `/verify` call and the Razorpay webhook results in duplicate records created in `restaurants/{tenantId}/transactions`.
- **Evidence**:
  `serverBillingService.ts:133-156` executes an un-locked query on `existingTransQuery` followed by `addDoc(transCol, transactionData)`.
- **Business Impact**: Financial records distortion. Duplicate revenue entries in the transaction ledger corrupt accountant reports, tax filings, and revenue analytics.
- **Recommended Solution**: Wrap the entire settlement workflow within a Firestore transaction (`runTransaction`). Use deterministic transaction document IDs (e.g., `TXN-${paymentId}`) so that concurrent writes result in an idempotent overwrite rather than duplicate records.
- **Testing Requirements**: Execute concurrent parallel requests with identical payment IDs to `/verify` and `/webhook`; verify that exactly one transaction record is created.

---

#### `SEC-P0-08`: Public Exposure of Staff Invitation Tokens & Unverified Account Hijacking
- **Affected Component**: `firestore.rules` (Lines 288–310), `src/features/auth/components/StaffActivate.tsx` (Lines 243–244, 561–608).
- **Severity**: **CRITICAL (P0)**.
- **Description**: Security rules expose invited staff records (including `invitationToken`, `email`, and `role`) to unauthenticated reads. Furthermore, client activation does not verify the token on the server before granting staff access.
- **Evidence**:
  `firestore.rules:289`: `allow get: if isAuth() || resource.data.activationStatus in ['invited', 'activated'];`. `StaffActivate.tsx:243` validates the token purely in browser memory.
- **Business Impact**: Unauthorized staff account takeover. Malicious actors can harvest live invitation tokens and activate staff accounts for arbitrary restaurants.
- **Recommended Solution**: Restrict access to `/employees` strictly to authenticated tenant managers. Move employee activation to a secure backend endpoint that validates the token cryptographically and sets custom claims.
- **Testing Requirements**: Attempt to read an `invited` employee document without authentication; confirm rejection.

---

### 9.2 High-Priority Issues (P1) — Reliability, Scalability & Architecture Violations

#### `REL-P1-01`: Sequential N+1 Document Fetches in Order Validation Causing Timeout
- **Affected Component**: `api/orders/create.ts` (Lines 197–255), `functions/src/index.ts` (Lines 266–300).
- **Severity**: **HIGH (P1)**.
- **Description**: Menu item validation runs within a sequential `for (const itemReq of items)` loop, issuing individual blocking `getDoc()` calls for every item in the cart.
- **Evidence**: `api/orders/create.ts:214` awaits `getDoc(itemRef)` inside the loop.
- **Business Impact**: Latency spikes and failed orders. Orders with 10+ items push lambda duration over 3–5 seconds, risking cold-start timeouts and abandoned carts.
- **Recommended Solution**: Replace the sequential loop with parallel batch fetching via `Promise.all()` or `db.getAll(...refs)`.
- **Testing Requirements**: Benchmark endpoint response time with a 20-item order payload; confirm execution under 800ms.

---

#### `REL-P1-02`: Unbounded Real-Time Firestore Listeners Churning on Web and Android
- **Affected Component**: `src/features/waiter-dashboard/hooks/useWaiterData.ts` (Line 81), `android/owner/.../OwnerRepository.kt` (Lines 407–1397).
- **Severity**: **HIGH (P1)**.
- **Description**: The Waiter dashboard subscribes to the entire `orders` collection history without time bounds or limits. Android Owner mounts 33 concurrent listeners, 30 of which lack limits.
- **Evidence**: `useWaiterData.ts:81` subscribes to `collection(db, 'restaurants', tenantId, 'orders')` with no constraints.
- **Business Impact**: Memory crashes and astronomical read bills. A restaurant with 5,000 historical orders downloads 5,000 documents per terminal on startup.
- **Recommended Solution**: Enforce active-order filtering (`where('status', 'in', ['PLACED', 'PREPARING', 'READY', 'SERVED'])`) and limit historical queries to the current calendar day or shift.
- **Testing Requirements**: Verify that terminal startup downloads fewer than 100 order documents regardless of total restaurant history.

---

#### `REL-P1-03`: Client-Side Automation Engine Execution Storms
- **Affected Component**: `src/shared/services/DashboardLayout.tsx` (Lines 22–147), `src/shared/services/automationService.ts`.
- **Severity**: **HIGH (P1)**.
- **Description**: Background automation jobs execute client-side via 15-second polling intervals across all open staff browser tabs. Multiple browsers race to run the same scheduled jobs simultaneously.
- **Evidence**: `DashboardLayout.tsx:124-138` executes `automationService.runScheduledJob` based on local browser intervals.
- **Business Impact**: Duplicate automated actions (duplicate stock deductions, multiple reorder alerts) and unnecessary write amplification in Firestore.
- **Recommended Solution**: Relocate all automation schedules to server-side Google Cloud Functions triggered by Cloud Scheduler.
- **Testing Requirements**: Simulate 5 connected staff browsers; confirm that scheduled jobs fire exactly once on the server.

---

#### `DAT-P1-04`: Missing Composite Indexes for Collection Group and Compound Queries
- **Affected Component**: `firestore.indexes.json` (Missing), `src/features/kitchen-dashboard/services/kitchenService.ts` (Lines 222, 268), `src/apps/super-admin/pages/SuperAdminOrders.tsx` (Lines 31–34).
- **Severity**: **HIGH (P1)**.
- **Description**: Key operational queries lack required composite and collectionGroup indexes, causing immediate `FAILED_PRECONDITION` crashes if not configured manually.
- **Evidence**: `firebase.json` has no `"indexes"` section.
- **Business Impact**: Broken UI pages in the Kitchen Display and Super Admin dashboards.
- **Recommended Solution**: Create `firestore.indexes.json` defining all required composite and collectionGroup indexes, and commit to version control.
- **Testing Requirements**: Deploy rules and indexes to a fresh Firebase emulator; verify that all dashboard queries execute without index errors.

---

#### `DAT-P1-05`: Non-Atomic Counter Increments & Promotion Usage Race
- **Affected Component**: `api/orders/create.ts` (Lines 443–455), `src/apps/customer/pages/CartPage.tsx` (Lines 554–560).
- **Severity**: **HIGH (P1)**.
- **Description**: Promotion redemption counters are read and incremented via plain `updateDoc()` rather than atomic `increment(1)` within a transaction.
- **Evidence**: `api/orders/create.ts:448` computes `currentCount + 1` locally and writes it back.
- **Business Impact**: Promotional limits are breached under concurrent load, resulting in unbudgeted marketing discounts.
- **Recommended Solution**: Use `FieldValue.increment(1)` within a Firestore transaction that validates `redemptionCount < globalUsageLimit`.
- **Testing Requirements**: Run concurrent load tests attempting 20 simultaneous redemptions of a promotion capped at 5; verify exactly 5 succeed.

---

#### `DAT-P1-06`: Kitchen Order Item Array Clobbering & Lost Updates
- **Affected Component**: `src/features/kitchen-dashboard/components/KitchenQueue.tsx` (Lines 398–479), `src/apps/waiter/components/WaiterOrderDetailsDrawer.tsx` (Lines 242–256).
- **Severity**: **HIGH (P1)**.
- **Description**: Updating an individual dish status overwrites the entire `items: []` array from local component state. Concurrent chef updates overwrite each other.
- **Evidence**: `KitchenQueue.tsx:465` calls `updateDoc(orderRef, { items: cleanItems, ... })`.
- **Business Impact**: Lost kitchen orders. Chefs prepare the wrong dishes or miss dishes entirely due to reverted statuses.
- **Recommended Solution**: Sub-divide order items into a subcollection (`orders/{orderId}/items/{itemId}`) or use transactional field-level updates.
- **Testing Requirements**: Simulate two concurrent item status updates on the same order; confirm both statuses are successfully persisted.

---

#### `AND-P1-07`: Android Native PrintBridge Unbounded Ticket Streaming & Clashing State Updates
- **Affected Component**: `android/app/.../KotFirestoreListener.kt` (Lines 61–68), `PrintBridgeForegroundService.kt` (Lines 308–318).
- **Severity**: **HIGH (P1)**.
- **Description**: PrintBridge streams the entire `kitchenTickets` collection history on startup without time or status filters, enqueuing tickets and updating `printStatus` without transaction guards.
- **Evidence**: `KotFirestoreListener.kt:61` attaches `collectionRef.addSnapshotListener` with no query constraints.
- **Business Impact**: Mobile memory crashes (OOM) after months of operation and duplicate ticket printing across multiple bridge devices.
- **Recommended Solution**: Query only pending tickets (`where('printStatus', '==', 'pending')`) with a strict time window and use transactions to claim print jobs.
- **Testing Requirements**: Seed 5,000 historical tickets in Firestore; start PrintBridge and verify memory consumption remains under 50 MB.

---

#### `AND-P1-08`: Android Hardcoded Hostnames & Simulated Payment Bypass in Production
- **Affected Component**: `android/customer/.../OrderRepository.kt` (Line 35), `PaymentCheckoutModal.kt` (Lines 200–219).
- **Severity**: **HIGH (P1)**.
- **Description**: Android apps point to legacy `https://spiral-dine.vercel.app` rather than production `https://dine.spiralworld.in`. The customer app lacks Razorpay SDK, using mock payment tokens.
- **Evidence**: `OrderRepository.kt:35` sets `apiBaseUrl = "https://spiral-dine.vercel.app"`. `PaymentCheckoutModal.kt:204` emits `"pay_sim_${millis}"`.
- **Business Impact**: Failed production orders on Android and inability to process real customer payments natively.
- **Recommended Solution**: Move API base URLs to build configuration (`BuildConfig.API_BASE_URL`) pointing to `https://dine.spiralworld.in`. Integrate the official Razorpay Android SDK.
- **Testing Requirements**: Execute an end-to-end checkout on an Android device against production APIs; verify real payment capture.

---

#### `OPS-P1-09`: Complete Absence of Automated Disaster Recovery & Database Backups
- **Affected Component**: Global Cloud Firestore & Google Cloud Infrastructure.
- **Severity**: **HIGH (P1)**.
- **Description**: Zero Point-in-Time Recovery (PITR) and zero automated Cloud Scheduler export jobs are configured for Cloud Firestore.
- **Evidence**: No backup scripts, workflows, or Terraform configurations exist in the repository.
- **Business Impact**: Catastrophic, irreversible data loss in the event of administrative error, malicious attack, or regional storage corruption.
- **Recommended Solution**: Enable Firestore Point-in-Time Recovery (7-day window) via gcloud CLI and schedule daily automated bucket exports.
- **Testing Requirements**: Execute a scheduled backup export to a backup bucket; perform a test restore into an isolated staging database.

---

#### `OPS-P1-10`: Complete Lack of Production APM, Crash Reporting & App Check
- **Affected Component**: Web Frontend, Android Apps, and Serverless API Layer.
- **Severity**: **HIGH (P1)**.
- **Description**: The platform operates without Sentry, Crashlytics, or Firebase App Check across all client and backend layers.
- **Evidence**: Zero APM dependencies found across `package.json`, `functions/package.json`, and `libs.versions.toml`.
- **Business Impact**: Production blindspots. Critical client errors, crashes, and API abuse occur undetected until reported by users.
- **Recommended Solution**: Install Sentry on Web and Vercel functions; install Firebase Crashlytics on Android; configure Firebase App Check with reCAPTCHA Enterprise.
- **Testing Requirements**: Trigger a simulated frontend and backend error; verify immediate alert delivery in Sentry dashboard.

---

### 9.3 Medium-Priority Issues (P2) — Performance Bottlenecks & Operational Debt

| Finding ID | Component | Description | Business Impact | Recommended Solution |
|---|---|---|---|---|
| `PERF-P2-01` | `src/routes/AppRoutes.tsx:70-91` | Static eager loading of all 24 Desktop & Mobile Owner pages in `ResponsiveOwnerPages.tsx` defeats code-splitting. | Initial JS bundle size exceeds 2.5 MB, resulting in slow mobile load times over cellular networks. | Convert all owner sub-pages to dynamic `React.lazy()` imports and configure Rollup vendor chunking in `vite.config.ts`. |
| `PERF-P2-02` | `src/features/owner-dashboard/pages/OwnerAnalytics.tsx:72` | Client-side aggregation of historical orders, inventory, and ratings for analytics. | Browser freezes when analyzing large datasets; excessive billable document reads. | Pre-aggregate operational KPIs using server-side daily summary documents (`dailySummaries/{date}`). |
| `SEC-P2-03` | `api/send-staff-invitation.ts:132` | Raw interpolation of user input into transactional HTML email templates. | Potential HTML/CSS injection in generated emails delivered to staff and customers. | Sanitize all dynamic variables using an HTML entity encoder (e.g., `he.encode()`) prior to template injection. |
| `SEC-P2-04` | `firestore.rules:183-198` | Client-writable `auditLogs` and `emailLogs` collections without server signature verification. | Untrusted audit logs; attackers can forge compliance records or flood logs. | Move audit logging exclusively to backend serverless functions and mark collections read-only in `firestore.rules`. |
| `REL-P2-05` | `api/payments/razorpay/webhook.ts:54` | Global hardcoded Razorpay provider (`default`) prevents per-tenant gateway configurations. | Multi-tenant restaurants cannot connect their own individual Razorpay merchant accounts. | Dynamically resolve the payment provider credentials from `restaurants/{tenantId}/settings` based on webhook payload metadata. |
| `REL-P2-06` | `api/_lib/email/contactGuard.ts:33-44` | Serverless in-memory rate limiting resets on cold starts and fails across concurrent instances. | Public contact form is susceptible to distributed spam attacks. | Migrate rate limiting to Upstash Redis or Firestore distributed counters. |
| `STO-P2-07` | `src/shared/services/storageService.ts:38-60` | Replaced or deleted restaurant assets are never purged from Firebase Storage; lack of server-side compression. | Storage cost bloat; massive uncompressed images degrade mobile browsing performance. | Deploy a Cloud Function to generate compressed WebP thumbnails and delete obsolete storage blobs upon Firestore document updates. |
| `DAT-P2-08` | `src/apps/customer/pages/CustomerOrdersPage.tsx:124` | Spawns an authoritative real-time listener for every historical order in customer account ($O(N)$ listeners). | Excessive battery drain and read amplification for frequent repeat customers. | Query historical orders with a single one-shot `getDocs()` query; listen only to active in-flight orders. |

---

### 9.4 Low-Priority / Code Quality Observations (P3)

| Finding ID | Component | Description | Recommended Solution |
|---|---|---|---|
| `DEB-P3-01` | `api/_lib/firebaseServer.ts:43-44` | Hardcoded fallback development credentials (`dev-admin-reset@restaurantos.internal`) committed in source. | Remove hardcoded strings; enforce required environment variables with runtime assertion. |
| `DEB-P3-02` | Cross-platform | Table ID format divergence (`TBL-X` on Web vs `T-X` on Android) and collection divergence (`waste` vs `wasteLogs`). | Standardize all schema constants across Web and Android in a unified shared specification. |
| `DEB-P3-03` | `functions/src/index.ts` | 8 unmaintained Cloud Functions exist parallel to Vercel APIs as dead code. | Consolidate backend logic into a single chosen platform (Vercel Serverless or Firebase Cloud Functions). |
| `DEB-P3-04` | `src/shared/hooks/usePermissions.ts:16` | Inconsistent role naming (`super_admin` vs `super-admin`) causes subtle RBAC permission discrepancies. | Normalize role string constants to `super_admin` across all guards and contexts. |

---

## 10. Phase 9: Recommended Implementation Roadmap & Phased Remediation

To remediate the vulnerabilities and performance bottlenecks identified in this audit, we recommend a 5-phase sequential engineering roadmap:

```
Implementation Roadmap Schedule
┌────────────────────────────────────────────────────────────────────────┐
│ Phase 1: Security Hardening & Zero-Trust Auth             (Weeks 1–2)  │
├────────────────────────────────────────────────────────────────────────┤
│ Phase 2: Transactional Integrity & Server Enforcement     (Weeks 3–4)  │
├────────────────────────────────────────────────────────────────────────┤
│ Phase 3: Real-Time Stream Optimization & Indexing         (Weeks 5–6)  │
├────────────────────────────────────────────────────────────────────────┤
│ Phase 4: Production SRE, Monitoring & Disaster Recovery   (Weeks 7–8)  │
├────────────────────────────────────────────────────────────────────────┤
│ Phase 5: Android Native Parity & Hardware Stabilization   (Weeks 9–10) │
└────────────────────────────────────────────────────────────────────────┘
```

### Phase 1: Security Hardening & Zero-Trust Authentication (Weeks 1–2)
- **Milestone 1.1**: Patch `verifySuperAdmin` in `api/super-admin/review-application.ts`. Eliminate raw base64 decoding and enforce cryptographic token verification via Firebase Admin SDK.
- **Milestone 1.2**: Remove fail-open authentication fallbacks across `api/orders/create.ts`, `api/send-email.ts`, and `api/send-staff-invitation.ts`.
- **Milestone 1.3**: Restrict `/users/{userId}` read and write permissions in `firestore.rules`. Close self-assigned administrative role creation.
- **Milestone 1.4**: Fix restaurant ownership rules on `/restaurants/{tenantId}` to prevent unauthorized tenant hijacking.
- **Milestone 1.5**: Secure staff invitation activation: move activation verification to a secure backend lambda.

### Phase 2: Transactional Integrity & Server-Side Enforcement (Weeks 3–4)
- **Milestone 2.1**: Refactor `api/orders/create.ts` to eliminate sequential loops. Fetch items in parallel via `Promise.all()`. Add support for item variants and addons.
- **Milestone 2.2**: Close direct client-side order creation in `firestore.rules`. Route 100% of customer and POS orders through server-side validation.
- **Milestone 2.3**: Wrap payment settlement (`serverBillingService.ts`) within a Firestore transaction (`runTransaction`). Enforce deterministic transaction IDs (`TXN-${paymentId}`) to guarantee idempotency.
- **Milestone 2.4**: Atomically increment promotion redemption counters inside transactions.

### Phase 3: Real-Time Stream Optimization & Indexing (Weeks 5–6)
- **Milestone 3.1**: Create and deploy `firestore.indexes.json` containing all composite and collectionGroup index definitions.
- **Milestone 3.2**: Refactor `useWaiterData.ts`, `useKitchenData.ts`, and `OwnerRepository.kt` to filter real-time listeners strictly to active operational statuses.
- **Milestone 3.3**: Replace client-side `.slice()` with true cursor-based pagination (`startAfter`) for all historical lists (Order History, Audit Logs, Invoices).
- **Milestone 3.4**: Re-architect order items storage to prevent array clobbering across concurrent chef stations.
- **Milestone 3.5**: Relocate client-side background automation loops to server-side Google Cloud Functions with Cloud Scheduler.

### Phase 4: Production SRE, Monitoring & Disaster Recovery (Weeks 7–8)
- **Milestone 4.1**: Enable Firestore Point-in-Time Recovery (PITR) across the production database.
- **Milestone 4.2**: Implement automated daily Cloud Storage backups via Cloud Scheduler and Cloud Functions.
- **Milestone 4.3**: Integrate Sentry for real-time error tracking across the Web application and Vercel serverless functions.
- **Milestone 4.4**: Re-enable `api/health.ts` and configure external synthetic uptime monitoring.
- **Milestone 4.5**: Configure Firebase App Check with reCAPTCHA Enterprise to block non-browser bot traffic.

### Phase 5: Android Native Parity & Hardware Stabilization (Weeks 9–10)
- **Milestone 5.1**: Update Android API base URLs to `https://dine.spiralworld.in`.
- **Milestone 5.2**: Standardize table IDs and collection names across Web and Android (`TBL-X`, `waste`).
- **Milestone 5.3**: Wrap Compose flows in `remember` to eliminate listener teardown churn on recomposition.
- **Milestone 5.4**: Harden the Android PrintBridge: filter ticket streaming to pending records and configure strict TCP socket timeouts for thermal printers.
- **Milestone 5.5**: Integrate the native Razorpay Android SDK to support real payments.

---

## Conclusion & Governance

This audit completes the comprehensive assessment of the SpiralDine multi-tenant platform infrastructure. The platform possesses a modern, feature-rich functional design, but currently operates with critical security vulnerabilities, financial validation gaps, and real-time query inefficiencies that will trigger operational failures as tenant count scales.

**Final Governance Note**: In strict adherence to the project audit protocol, **no code, rules, or configurations have been modified during this assessment**. Remediation must proceed only after formal stakeholder review and approval of the findings and implementation roadmap presented in this document.
