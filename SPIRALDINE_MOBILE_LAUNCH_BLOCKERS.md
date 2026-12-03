# SPIRALDINE MOBILE APPLICATIONS: LAUNCH BLOCKERS CATALOG

**Document Version:** 1.0.0  
**Audit Date:** November 17, 2026  
**Auditor Roles:** Senior Android Architect, Security Auditor, Mobile Release Manager  
**Scope:** Customer App, Owner App, PrintBridge App  

---

## 1. BLOCKER SEVERITY CLASSIFICATION

Every issue identified across the SpiralDine Android applications is categorized into one of four severity tiers:

- **CRITICAL (Severity 1):** Absolute release blockers. Causes financial loss, security vulnerabilities, fatal runtime crashes, or immediate rejection by Google Play Store submission policies.
- **HIGH (Severity 2):** Production blockers. Causes significant memory exhaustion, Firebase billable read spikes, data desynchronization between web and mobile, or failure of core restaurant operations.
- **MEDIUM (Severity 3):** Operational & UX deficiencies. Missing essential workflow capabilities (e.g. food image uploads, push notifications on Android 13+) or brand identity fragmentation.
- **LOW (Severity 4):** Code hygiene, lint warnings, minor UX inconsistencies, and non-breaking deprecated API usage.

---

## 2. CRITICAL LAUNCH BLOCKERS (SEVERITY 1)

### BLK-CRIT-01: Razorpay Android SDK Omission & Mock Payment Token Generation
- **Affected Module:** Customer App (`android/customer`)
- **File Reference:** `android/customer/src/main/java/com/spiralworld/spiraldine/ui/components/PaymentCheckoutModal.kt:206-211`, `android/customer/build.gradle.kts`
- **Root Cause:** The Customer App simulates payment success without invoking Razorpay's native checkout UI. It hardcodes `sig_verified_mock_token` and emits a synthetic payment ID (`pay_sim_...`). The official Razorpay dependency `com.razorpay:checkout` is completely absent from Gradle build files.
- **Security & Business Impact:**
  1. Customers cannot legitimately pay bills using UPI, Cards, or NetBanking.
  2. Submitting `sig_verified_mock_token` to `/api/payments/verify` fails cryptographic HMAC-SHA256 signature verification, resulting in HTTP 400 rejection and marking orders as unpaid.
  3. Severe financial theft vulnerability if any backend environment accepted mock signatures.
- **Required Remediation:**
  1. Add `com.razorpay:checkout:1.6.38` (or current stable) to `libs.versions.toml` and `android/customer/build.gradle.kts`.
  2. Implement `PaymentResultWithDataListener` in `MainActivity.kt` or a dedicated Activity result launcher.
  3. Replace the mock timer in `PaymentCheckoutModal.kt` with a live call to `Checkout.open()`.
  4. Submit real `razorpay_payment_id`, `razorpay_order_id`, and `razorpay_signature` to `/api/payments/verify`.
- **Acceptance Criteria:** Real UPI payment on a test device executes through Razorpay sandbox, returns a valid cryptographic signature, and is verified with status `PAID` by the serverless backend.

---

### BLK-CRIT-02: Insecure Direct Firestore Order Creation Fallback
- **Affected Module:** Customer App (`android/customer`)
- **File Reference:** `android/customer/src/main/java/com/spiralworld/spiraldine/data/OrderRepository.kt:149, 181-192`
- **Root Cause:** When the primary HTTP POST to `/api/orders/create` fails or times out, `OrderRepository` invokes `submitDirectFirestoreOrder`. This method computes order pricing and tax totals client-side, then executes `setDoc()` directly on `restaurants/{tenantId}/orders/{orderId}` via the Firestore Android SDK.
- **Security & Business Impact:**
  1. Violates the upcoming **P0-B** Firestore security rules, which lock down order creation strictly to Admin SDK serverless endpoints. As soon as P0-B is deployed, this fallback will fail with `403 PERMISSION_DENIED`.
  2. Bypasses server-side item availability checks, kitchen dispatch routing, KOT creation, and allows malicious client tampering with item prices and tax amounts.
- **Required Remediation:**
  1. Remove `submitDirectFirestoreOrder` entirely from `OrderRepository.kt`.
  2. Implement exponential backoff retry with idempotency keys on the `/api/orders/create` endpoint.
  3. If the network is entirely offline, display a clear user-facing error dialog with a "Retry Order" button instead of writing unvalidated documents to Firestore.
- **Acceptance Criteria:** Under network failure, the application prompts the user to retry; no direct Firestore writes are ever attempted from the client.

---

### BLK-CRIT-03: Completely Missing Bill & Receipt Printing in PrintBridge
- **Affected Module:** PrintBridge App (`android/app`)
- **File Reference:** `android/app/src/main/java/com/spiraldine/printbridge/` (Entire Module)
- **Root Cause:** PrintBridge only implements KOT data models (`KotTicket.kt`), KOT formatting (`EscPosKOTFormatter.kt`), and KOT Firestore listeners (`KotFirestoreListener.kt`). There is zero code, queue, or listener for guest checks or final customer tax invoices.
- **Business Impact:** In a physical restaurant, staff cannot print receipts or dining checks for paying customers. The cashier must manually rewrite bills or rely on the web browser print dialog, defeating the entire purpose of the PrintBridge hardware bridge.
- **Required Remediation:**
  1. Create `BillTicket.kt` model capturing restaurant GSTIN, table number, itemized totals, CGST, SGST, service charges, special benefits/discounts, and payment method.
  2. Implement `EscPosReceiptFormatter.kt` with standard 58mm/80mm receipt templates.
  3. Add `BillFirestoreListener.kt` listening to `restaurants/{tenantId}/bills` (or completed dining sessions) where `printStatus == "pending"`.
  4. Extend `PrintQueueProcessor.kt` to handle both `KotTicket` and `BillTicket` print jobs.
- **Acceptance Criteria:** When a customer or cashier requests a bill on the Web POS or Customer App, PrintBridge automatically receives the event and prints an itemized tax invoice on the designated thermal printer.

---

### BLK-CRIT-04: Target SDK 36 Google Play Console Rejection
- **Affected Module:** All Modules (`android/customer`, `android/owner`, `android/app`)
- **File Reference:** `android/customer/build.gradle.kts:12`, `android/owner/build.gradle.kts:12`, `android/app/build.gradle.kts:12`
- **Root Cause:** All modules specify `targetSdk = 36` and `compileSdk = 36`. Android 16 (API 36) is an unfinalized Developer Preview. Google Play Console policy strictly forbids publishing production Android App Bundles (AAB) targeting developer preview SDKs.
- **Play Store Impact:** Google Play Console will reject the APK/AAB upload during submission review with an error: *"Your app targets an invalid API level"*.
- **Required Remediation:**
  1. Standardize `targetSdk = 35` (Android 15) and `compileSdk = 35` across all three modules.
  2. Verify that `minSdk` remains `24` for Customer/Owner and `26` for PrintBridge.
- **Acceptance Criteria:** `gradlew assembleRelease` compiles cleanly targeting API 35, and Google Play Console pre-launch report accepts the bundle without API level warnings.

---

### BLK-CRIT-05: Disabled Code Shrinking (R8 / ProGuard) & Missing Release Signing
- **Affected Module:** All Modules (`android/customer`, `android/owner`, `android/app`)
- **File Reference:** `build.gradle.kts` in all three modules under `buildTypes.release`
- **Root Cause:** `isMinifyEnabled = false` and `isShrinkResources = false` in release build configurations. No keystore or signing configurations are defined.
- **Play Store & Security Impact:**
  1. Unminified APK sizes exceed 45-50 MB, hurting download conversion on Indian mobile networks.
  2. All class, method, and variable names remain exposed in plaintext bytecode, facilitating easy reverse engineering of API endpoints and business logic.
  3. Play Console requires signed release bundles.
- **Required Remediation:**
  1. Set `isMinifyEnabled = true` and `isShrinkResources = true` in `buildTypes.release`.
  2. Add ProGuard keep rules for Retrofit, Gson/Kotlinx.serialization, Firebase SDKs, and Razorpay in `proguard-rules.pro`.
  3. Configure signing block referencing release keystore via environment variables (`KEYSTORE_PATH`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`).
- **Acceptance Criteria:** Release build generates obfuscated, signed AAB under 18 MB with no runtime reflection crashes.

---

## 3. HIGH PRODUCTION BLOCKERS (SEVERITY 2)

### BLK-HIGH-01: 30 Unbounded Snapshot Listeners in Owner App
- **Affected Module:** Owner App (`android/owner`)
- **File Reference:** `android/owner/src/main/java/com/spiraldine/owner/data/OwnerRepository.kt:300-1100`
- **Root Cause:** 30 out of 33 snapshot listeners attach to collections (e.g. `orders`, `kitchenTickets`, `alerts`, `auditLogs`, `shifts`) without `.where()` date filtering or `.limit()` constraints.
- **Operational Impact:** High memory consumption (OOM crashes) and explosive Firebase read costs. In a restaurant with 5,000 historical orders, opening the Owner app consumes 20,000+ document reads in 3 seconds.
- **Required Remediation:** Apply `.whereGreaterThanOrEqualTo("createdAt", startOfShift)` or `.limit(100)` to all operational collections.

---

### BLK-HIGH-02: Historical KOT Overfetch on PrintBridge Startup
- **Affected Module:** PrintBridge App (`android/app`)
- **File Reference:** `android/app/src/main/java/com/spiraldine/printbridge/sync/KotFirestoreListener.kt:61-68`
- **Root Cause:** The snapshot listener subscribes to the entire `kitchenTickets` collection without filtering for `printStatus == "pending"`.
- **Operational Impact:** On launch, PrintBridge downloads thousands of past tickets before filtering in memory, causing startup delays and unnecessary Firestore read consumption.
- **Required Remediation:** Add `.whereEqualTo("printStatus", "pending")` and `.whereGreaterThanOrEqualTo("createdAt", startOfToday)` to the query.

---

### BLK-HIGH-03: Hardcoded Legacy Base URLs & Broken Deep Link Host
- **Affected Module:** Customer App (`android/customer`), Owner App (`android/owner`)
- **File Reference:**
  - `OrderRepository.kt:35, 40` (`https://spiral-dine.vercel.app`)
  - `PaymentRepository.kt:57` (`https://spiral-dine.vercel.app`)
  - `OwnerRepository.kt:2012` (`https://spiral-dine.vercel.app`)
  - `OwnerTablesScreen.kt:833` (`https://spiral-dine.vercel.app`)
  - `Customer AndroidManifest.xml:44` (`android:host="spiral-dine.vercel.app"`)
- **Root Cause:** Hardcoded references to legacy Vercel domain instead of the canonical production domain `dine.spiralworld.in`.
- **Operational Impact:** Customer QR scans in production open the mobile browser instead of the native app; API calls experience extra redirects or CORS preflights.
- **Required Remediation:** Standardize all base URLs and deep link manifest intent filters to `https://dine.spiralworld.in` via `BuildConfig.BASE_URL`.

---

### BLK-HIGH-04: Cross-Platform Schema Incompatibilities
- **Affected Module:** Owner App (`android/owner`)
- **File Reference:** `OwnerRepository.kt:738, 921, 1957, 2168, 2524`
- **Root Cause:**
  1. Table ID format: Owner app creates `T-$num`; Web and Customer expect `TBL-$num`.
  2. Waste logging: Owner app writes to `wasteLogs`; Web and security rules expect `waste`.
  3. Staff directory: Owner app writes to `restaurants/{id}/staff`; Web and security rules use root `/employees`.
  4. Table status casing: Owner app sets uppercase `"AVAILABLE"`, `"OCCUPIED"`; Web expects `"Available"`, `"Occupied"`.
- **Operational Impact:** Data logged or edited on Android is invisible or broken when viewed on the Web dashboard.
- **Required Remediation:** Update all model serialization strings and collection paths to match the Web/Firestore rule specifications.

---

## 4. MEDIUM OPERATIONAL & UX BLOCKERS (SEVERITY 3)

### BLK-MED-01: Missing Image File Upload in Owner App
- **Affected Module:** Owner App (`android/owner`)
- **File Reference:** `android/owner/src/main/java/com/spiraldine/owner/ui/screens/OwnerAddEditItemScreen.kt:604-635`
- **Root Cause:** Image input is restricted to typing an HTTPS URL into a text field. There is no camera or photo picker integration, and no `FirebaseStorage` upload pipeline.
- **Remediation:** Implement Jetpack Compose `rememberLauncherForActivityResult` with `ActivityResultContracts.PickVisualMedia()` and upload compressed image bitmaps to `restaurants/{tenantId}/menu/` in Firebase Storage.

---

### BLK-MED-02: Missing Android 13+ Notification Permission in Owner App
- **Affected Module:** Owner App (`android/owner`)
- **File Reference:** `android/owner/src/main/AndroidManifest.xml`
- **Root Cause:** Manifest lacks `android.permission.POST_NOTIFICATIONS`.
- **Remediation:** Declare `POST_NOTIFICATIONS` in Manifest and prompt the owner for runtime permission on first launch.

---

### BLK-MED-03: Brand Styling Fragmentation Across Modules
- **Affected Module:** All Modules
- **File Reference:** `Color.kt` across all 3 modules
- **Root Cause:** Customer app uses Tailwind Emerald (`#16A34A`), Owner app uses Terracotta Orange (`#FF7518`), PrintBridge uses Amber (`#D97706`). None implement the official Deep Teal (`#123F46`) and Champagne Gold (`#C69B55`) palette.
- **Remediation:** Refactor `Color.kt` and `Theme.kt` across all three applications to inherit from a unified design system.

---

## 5. SUMMARY OF LAUNCH BLOCKERS

| Severity Tier | Count | Key Focus |
| :--- | :--- | :--- |
| **CRITICAL (Severity 1)** | 5 | Payment Gateway SDK, Insecure Fallback, Receipt Printing, Target SDK 35, R8 Obfuscation |
| **HIGH (Severity 2)** | 4 | 30 Unbounded Listeners, Historical KOT Overfetch, Legacy URLs, Schema Mismatches |
| **MEDIUM (Severity 3)** | 3 | Image Uploads, Android 13 Notifications, Brand Identity Alignment |
| **LOW (Severity 4)** | 2 | Lint Cleanups, Deprecated API Refactorings |
| **TOTAL BLOCKERS** | **14** | |

*Remediation sequencing and execution stages are detailed in `SPIRALDINE_MOBILE_IMPLEMENTATION_ROADMAP.md`.*
