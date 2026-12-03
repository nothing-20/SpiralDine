# SPIRALDINE PHASE 1: PRIORITY MATRIX & REMEDIATION ROADMAP
**Categorized Action Plan for Production Hardening & Scalability**
*Document Version: 1.0.0 | Status: PENDING STAKEHOLDER APPROVAL*
*Platform: SpiralDine Multi-Tenant Restaurant SaaS*

---

## Priority Tier Overview

```
               CRITICALITY & IMPLEMENTATION SEQUENCE
┌────────────────────────────────────────────────────────────────────────┐
│ P0: Critical Security & Financial Integrity     [Immediate Hotfix]     │
│     Zero-trust auth, rule exploits, client price bypasses              │
├────────────────────────────────────────────────────────────────────────┤
│ P1: Database Performance & Consistency          [Sprint 1 - Weeks 1-2] │
│     Index deployment, listener bounding, N+1 query elimination         │
├────────────────────────────────────────────────────────────────────────┤
│ P2: API Reliability & Crash Recovery            [Sprint 2 - Weeks 3-4] │
│     Android payment SDK, print bridge queueing, schema parity          │
├────────────────────────────────────────────────────────────────────────┤
│ P3: Monitoring, Backups & Disaster Recovery     [Sprint 3 - Weeks 5-6] │
│     Firestore PITR, daily backup exports, Sentry/Crashlytics           │
├────────────────────────────────────────────────────────────────────────┤
│ P4: Load Testing & Architecture Scaling         [Sprint 4 - Weeks 7-8] │
│     Cloud Functions deprecation, cursor pagination, bundle chunking    │
└────────────────────────────────────────────────────────────────────────┘
```

---

## P0: Critical Security & Financial Integrity (Immediate Hotfixes)

These issues represent immediate vulnerabilities that could lead to financial theft, tenant takeover, or global data exposure.

| Task ID | Item Title | Component | Root Cause | Proposed Solution | Required Verification | Status |
|---|---|---|---|---|---|---|
| `P0-01` | Close Client-Side Order Creation Price Bypass | `CustomerMenu.tsx:1066`, `firestore.rules:474-495` | `CustomerMenu.tsx` writes directly to Firestore via `setDoc()`; rules check only `total >= 0`. | Route 100% of QR dining and POS orders through `/api/orders/create`. In `firestore.rules`, restrict `orders` creation strictly to serverless Admin SDK or verified staff. | Attempt direct `setDoc` with `total: 1`; verify permission denied. Submit order via menu; verify canonical pricing recalculation. | PENDING_P0B |
| `P0-02` | Fix Restaurant Ownership Hijacking Vector | `firestore.rules:446` | Rule checks `request.resource.data.ownerUid == request.auth.uid` without verifying `resource == null`. | Separate `create`, `update`, `delete` rules. Require `resource != null && resource.data.ownerUid == request.auth.uid` for updates; enforce ownerUid immutability. | Attempt to update foreign restaurant `ownerUid` from an authenticated diner account; verify permission denied. | **REMEDIATED (P0-A)** |
| `P0-03` | Close User Directory Global Enumeration | `firestore.rules:248` | `allow read: if isAuth();` allows anonymous QR diners to query all users. | Restrict `/users/{userId}` `get` strictly to `request.auth.uid == userId`, `isSuperAdmin()`, or tenant manager; restrict `list` strictly to `isSuperAdmin()`. | Query `/users` as an anonymous diner; verify permission denied. | **REMEDIATED (P0-A)** |
| `P0-04` | Restrict Staff Invitation Token Reads | `firestore.rules:408` | `allow get` allows unauthenticated access to employee docs with `activationStatus == 'invited'`. | Restrict `get` and `list` strictly to authenticated tenant staff/manager and linked employee (`!isAnonymousAuth()`); block unauthenticated and anonymous harvesting. | Fetch an invited employee document without credentials or as anonymous; verify permission denied. | **REMEDIATED (P0-A)** |
| `P0-05` | Deploy Storage Security Rules to Production | Google Cloud Storage | Local `storage.rules` is hardened, but deployed status requires verification. | Execute `firebase deploy --only storage` to guarantee production bucket enforcement. | Test upload of a 10MB image; verify storage rule rejection. | PENDING_P0C |

---

## P1: Database Performance & Consistency (Sprint 1 — Weeks 1–2)

These issues cause excessive billable document reads, browser memory crashes, and query failures under production restaurant traffic.

| Task ID | Item Title | Component | Root Cause | Proposed Solution | Required Verification |
|---|---|---|---|---|---|
| `P1-01` | Deploy Missing Composite Indexes | `firebase.json`, `firestore.indexes.json` | No index file in repository; compound queries fail without manual console intervention. | Generate `firestore.indexes.json` with all required composite and collectionGroup indexes; deploy via CLI. | Run all kitchen and super-admin queries on a clean emulator; verify zero index exceptions. |
| `P1-02` | Bound Real-Time Waiter & Kitchen Snapshot Listeners | `useWaiterData.ts:81`, `useKitchenData.ts:23` | Listeners subscribe to the entire historical `orders` subcollection without date or status filters. | Add query constraints: `where('status', 'in', ['PLACED', 'ACCEPTED', 'PREPARING', 'READY'])` or limit to current calendar day. | Verify initial terminal load downloads fewer than 50 active documents. |
| `P1-03` | Bound Android Owner Dashboard Snapshot Listeners | `android/owner/.../OwnerRepository.kt:407-1397` | 30 out of 33 listeners are completely unbounded. | Add `.whereIn("status", ...)` and `.limit(100)` to all active collection streams. | Profile Android memory during shift operation; verify memory footprint remains stable. |
| `P1-04` | Eliminate N+1 Sequential Reads in Order API | `api/orders/create.ts:197-255` | `for (const itemReq of items)` executes sequential blocking `await getDoc()`. | Batch read menu items in parallel via `Promise.all(refs.map(r => r.get()))` or `adminDb.getAll()`. | Benchmark 15-item cart validation; verify response time under 600ms. |
| `P1-05` | Eliminate Kitchen Item Array Clobbering | `KitchenQueue.tsx:398-479`, `WaiterOrderDetailsDrawer.tsx:242` | Chefs updating single item status clone and overwrite entire `items: []` array. | Migrate order items to an `items` subcollection or update via atomic transaction with item-level status maps. | Simulate two simultaneous chef item updates; confirm both statuses persist without clobbering. |

---

## P2: API Reliability & Crash Recovery (Sprint 2 — Weeks 3–4)

These issues cause cross-platform incompatibilities, broken mobile checkouts, and print service failures.

| Task ID | Item Title | Component | Root Cause | Proposed Solution | Required Verification |
|---|---|---|---|---|---|
| `P2-01` | Integrate Official Razorpay Android SDK | `android/customer/.../PaymentCheckoutModal.kt` | Android app submits mock `"sig_verified_mock_token"` strings, failing server verification. | Embed `com.razorpay:checkout` SDK in `android/customer`; pass real order IDs and receive authentic signatures. | Execute end-to-end checkout on an Android physical device; verify payment capture in Razorpay dashboard. |
| `P2-02` | Bound PrintBridge Kitchen Ticket Streaming | `android/app/.../KotFirestoreListener.kt:61-68` | Listener subscribes to entire collection history; filters old tickets client-side. | Add `.whereEqualTo("printStatus", "pending")` and `.orderBy("createdAt", Query.Direction.DESCENDING).limit(50)`. | Start PrintBridge with 5,000 historical tickets; verify zero historical ticket downloads. |
| `P2-03` | Fix Android PrintBridge Thermal Socket Timeouts | `android/app/.../ThermalPrinterTransport.kt` | Raw Java TCP sockets block indefinitely on printer disconnect or paper-out. | Configure explicit connection timeout (3,000ms) and socket read/write timeout (5,000ms). | Disconnect printer Wi-Fi during print job; verify failure is detected within 5s without freezing the bridge. |
| `P2-04` | Standardize Schema Identifiers Across Web & Android | Web `tableService.ts` vs Android `OwnerRepository.kt` | Table IDs (`TBL-X` vs `T-X`), statuses (`available` vs `AVAILABLE`), collections (`waste` vs `wasteLogs`). | Standardize all schema constants in a shared specification and update Android repositories to match Web. | Create table on Android; verify instant recognition on Web Waiter Matrix. |
| `P2-05` | Update Android API Base URLs | `android/customer/.../OrderRepository.kt:35` | Points to legacy `https://spiral-dine.vercel.app` instead of `https://dine.spiralworld.in`. | Set `apiBaseUrl` via Gradle `BuildConfig.API_BASE_URL` pointing to `https://dine.spiralworld.in`. | Verify all Android network traffic targets the production custom domain. |

---

## P3: Monitoring, Backups & Disaster Recovery (Sprint 3 — Weeks 5–6)

These issues expose the platform to catastrophic data loss and leave operations blind to production errors.

| Task ID | Item Title | Component | Root Cause | Proposed Solution | Required Verification |
|---|---|---|---|---|---|
| `P3-01` | Enable Cloud Firestore Point-in-Time Recovery (PITR) | Google Cloud Project | PITR is not enabled; accidental deletions are permanent. | Run `gcloud firestore databases update --enable-pitr` on `spiral-restaurant-saas-v1`. | Verify 7-day PITR retention active in Google Cloud Console. |
| `P3-02` | Configure Automated Scheduled Firestore Backups | Google Cloud Platform | Zero automated database backup routines exist. | Deploy a daily Cloud Scheduler job triggering `gcloud firestore export` to a dedicated backup bucket. | Trigger backup export manually; verify export artifacts in Cloud Storage bucket. |
| `P3-03` | Integrate Sentry Real-Time Error Tracking | Web SPA & Vercel API | All errors are logged strictly to ephemeral console streams. | Install `@sentry/react` and `@sentry/node`; configure environment release tracking and alerts. | Trigger deliberate test exception; verify real-time alert delivery in Sentry dashboard. |
| `P3-04` | Integrate Firebase Crashlytics on Android | All 3 Android Modules | App crashes on customer and staff tablets are unmonitored. | Apply Google Services Gradle plugin and install `firebase-crashlytics` in `libs.versions.toml`. | Force test crash in Android app; verify crash report in Firebase Console. |
| `P3-05` | Re-Enable Production Health Check Probe | `api/health.ts`, `.vercelignore` | Health probe was excluded to comply with Hobby 12-function limit. | Optimize endpoint count or whitelist health check; connect to external uptime monitor (BetterUptime). | Ping `/api/health`; verify HTTP 200 with database health status. |

---

## P4: Architecture Consolidation & Scaling (Sprint 4 — Weeks 7–8)

These issues represent architectural technical debt, unneeded duplication, and bundle bloat.

| Task ID | Item Title | Component | Root Cause | Proposed Solution | Required Verification |
|---|---|---|---|---|---|
| `P4-01` | Deprecate Unused Firebase Cloud Functions | `functions/src/index.ts` | 8 callable functions exist as uncalled duplicates of Vercel APIs. | Archive legacy callable functions; standardize on Vercel as the single API gateway. | Verify all web and mobile flows operate normally without Cloud Functions callable endpoints. |
| `P4-02` | Implement Cursor-Based Pagination | `src/apps/customer/pages/CustomerOrdersPage.tsx`, `OwnerReports.tsx` | All lists download full collections and slice in memory. | Implement `startAfter()` pagination with infinite scroll or 20-item pages. | Verify memory usage and network payload size remain constant as collections grow. |
| `P4-03` | Optimize Vite Bundle Code-Splitting | `src/routes/AppRoutes.tsx:70-91` | Eager static imports in `ResponsiveOwnerPages.tsx` bundle all 24 owner pages into main chunk. | Convert all owner desktop and mobile pages to dynamic `React.lazy()` imports; configure Rollup vendor chunks. | Inspect production build output; verify initial bundle size drops below 600 KB. |
| `P4-04` | Implement Automated Image Compression & Asset Cleanup | Firebase Storage & Cloud Functions | Uploaded images are stored uncompressed; replaced assets are never purged. | Deploy a Cloud Storage trigger to compress images to WebP/AVIF and delete orphaned assets. | Upload a 4MB photo; verify compressed 250KB WebP variant is generated. |

---

## Conclusion & Governance

This priority matrix provides an actionable, risk-prioritized roadmap for transforming SpiralDine into an enterprise-grade, secure, and resilient SaaS platform. 

**Governance Directive**: In compliance with the audit protocol, **no fixes have been implemented**. Remediation must begin only upon formal approval of the sequence outlined above.
