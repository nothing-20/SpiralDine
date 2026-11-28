# SPIRALDINE MOBILE APPLICATIONS: COMPLETE PUBLIC LAUNCH READINESS AUDIT (M1)

**Document Version:** 1.0.0  
**Audit Date:** November 17, 2026  
**Auditor Roles:** Senior Android Architect, Kotlin Engineer, Firebase Security Architect, Mobile QA Engineer, SaaS Product Release Manager  
**Target Environment:**  
- Production Firebase: `spiral-restaurant-saas-v1` (Region: `asia-south1`)  
- Production Domain: `https://dine.spiralworld.in`  
- Production Storage Bucket: `spiral-restaurant-saas-v1.firebasestorage.app`  
- Legacy Domain Detected in Mobile: `https://spiral-dine.vercel.app`  

---

## 1. EXECUTIVE SUMMARY

An exhaustive, read-only technical audit of all three native Kotlin Android applications in the SpiralDine SaaS repository was conducted:
1. **Customer Android Application** (`android/customer`, package `com.spiraldine.customer` / `com.spiralworld.spiraldine`)
2. **Owner Android Application** (`android/owner`, package `com.spiraldine.owner`)
3. **PrintBridge Android Application** (`android/app`, package `com.spiraldine.printbridge`)

The architecture demonstrates modern Android development standards using Jetpack Compose, Kotlin Coroutines, StateFlow, Navigation 3, and Firebase Firestore/Auth SDKs. However, the applications are **NOT ready for public Google Play Store launch or live production restaurant operations** due to critical security shortcuts, broken payment integration, dangerous unbounded database listeners, cross-platform schema incompatibilities with the web platform, and missing Play Store release configurations.

### Key Audit Highlights:
- **Simulated Payment Gateway (CRITICAL):** The Customer app simulates Razorpay checkout by hardcoding a mock token (`sig_verified_mock_token`) and generating synthetic payment IDs (`pay_sim_...`). The official Razorpay Android SDK (`com.razorpay:checkout`) is not integrated.
- **Insecure Fallback Order Creation (CRITICAL):** In `OrderRepository.kt`, network errors or API 5xx failures trigger a client-side fallback (`submitDirectFirestoreOrder`) that calculates totals client-side and directly invokes `setDoc()` on Firestore. This bypasses backend order validation and violates the upcoming P0-B rule changes.
- **Legacy API URL Configuration (HIGH):** Multiple repositories and deep links across Customer and Owner apps point to `https://spiral-dine.vercel.app` instead of the canonical production domain `https://dine.spiralworld.in`.
- **Database Scalability Hazard (HIGH):** The Owner application establishes **33 active snapshot listeners**, of which **30 are completely unbounded** (no date range, no document limits). In a restaurant with thousands of historical orders and logs, opening the Owner app triggers catastrophic memory pressure, app lag, and massive Firebase billable read spikes.
- **PrintBridge Memory & Scope Defect (HIGH):** PrintBridge downloads the entire historical `kitchenTickets` collection on every startup without filtering for `printStatus == "pending"`. Furthermore, **Bill and Receipt printing is completely absent** from the PrintBridge application (only KOT printing is implemented).
- **Cross-Platform Schema Mismatches (HIGH):** Discrepancies exist between Android and the Web/API schemas for Table IDs (`T-$num` vs `TBL-$num`), Waste logging (`wasteLogs` vs `waste`), Staff records (`restaurants/{id}/staff` vs root `/employees`), Table status casing (`"AVAILABLE"` vs `"Available"`), and Currency unit representations (Rupees vs Paise).
- **Brand Identity Drift (MEDIUM):** None of the three mobile applications adhere to the official SpiralDine brand identity (Deep Teal `#123F46`, Champagne Gold `#C69B55`, Warm Ivory `#F8F5ED`), relying instead on legacy orange, espresso brown, and generic Tailwind green palettes.
- **Google Play Submission Blockers (CRITICAL):** Target SDK is set to 36 (Android 16 Developer Preview) across all modules, exceeding Google Play's current submission requirements (Target SDK 34/35). Release builds have ProGuard/R8 disabled (`isMinifyEnabled = false`) and no release keystore signing configurations exist.

---

## 2. CODEBASE & BUILD CONFIGURATION AUDIT

### 2.1 Gradle Structure & Toolchain
- **Root Gradle Files:** `android/build.gradle.kts`, `android/settings.gradle.kts`, `android/gradle/libs.versions.toml`
- **Gradle Version:** Gradle 9.1.0 (Wrapper `gradle-9.1.0-bin.zip`)
- **Android Gradle Plugin (AGP):** `8.8.0`
- **Kotlin Version:** `2.1.0`
- **Compose Compiler:** Handled by Kotlin 2.1 Compose compiler plugin (`org.jetbrains.kotlin.plugin.compose`)

### 2.2 SDK Levels and Module Configurations
| Module | Application ID | Min SDK | Target SDK | Compile SDK | Minify Enabled (Release) | Signing Config |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **Customer** | `com.spiraldine.customer` | 24 (Android 7.0) | 36 (Android 16 DP) | 36 | `false` | None (`debug` default) |
| **Owner** | `com.spiraldine.owner` | 24 (Android 7.0) | 36 (Android 16 DP) | 36 | `false` | None (`debug` default) |
| **PrintBridge** | `com.spiraldine.printbridge`| 26 (Android 8.0) | 36 (Android 16 DP) | 36 | `false` | None (`debug` default) |

#### Critical Findings in Build System:
1. **Target SDK 36 Incompatibility:** Target SDK 36 represents unfinalized Android 16 APIs. Google Play Console rejects production AAB submissions targeting unfinalized developer preview SDKs. Production apps must target SDK 34 (Android 14) or SDK 35 (Android 15).
2. **Disabled R8 / Code Shrinking:** In all three modules, `buildTypes.release` specifies `isMinifyEnabled = false`. Releasing without R8 results in bloated APK sizes (exceeding 45MB+ per app), exposes raw class and method names to reverse engineering, and risks exceeding multi-dex execution limits.
3. **Missing Release Signing Configurations:** All modules rely solely on the debug keystore. No release keystore properties, environment variable hooks, or signing config blocks are declared in `build.gradle.kts`.

---

## 3. APPLICATION-BY-APPLICATION DEEP DIVE AUDIT

### 3.1 Customer Android Application (`android/customer`)

#### A. Authentication & User Profile
- **Implementation:** `CustomerAuthRepository.kt`, `CustomerAuthViewModel.kt`, `CustomerLoginScreen.kt`, `CustomerProfileScreen.kt`.
- **Status:** **Partially Implemented**.
- **Verified Mechanisms:**
  - Phone OTP authentication using Firebase Auth (`PhoneAuthProvider`).
  - Anonymous QR guest ordering using Firebase Auth (`signInAnonymously()`).
  - Customer profile stored in Firestore at `/customers/{uid}` and syncs displayName, phone, email, and preferences.
- **Vulnerabilities & Deficiencies:**
  - **Account Linking:** When an anonymous user signs in via Phone OTP, account migration (`linkWithCredential`) is incomplete. In-flight dining sessions can become orphaned under the anonymous UID while the user's profile transitions to the phone UID.
  - **Special Benefits / Discounts:** Special benefits verified on Web/SuperAdmin are not validated on the Android client before order submission.

#### B. QR Scanning & Restaurant Discovery
- **Implementation:** `QrScanScreen.kt`, `QrParser.kt`, `RestaurantDiscoveryScreen.kt`, `CustomerRepository.kt`.
- **Status:** **Partially Implemented / Defect in Deep Linking**.
- **Verified Mechanisms:**
  - CameraX-based QR code scanner with automatic ZXing / Google Code Scanner barcode parsing.
  - Table URL parsing extracts `restaurantId` (or slug) and `tableId`.
- **Deficiencies:**
  - In `AndroidManifest.xml` (line 44), the deep link `android:host` is hardcoded strictly to `spiral-dine.vercel.app`. QR codes generated for the production domain (`dine.spiralworld.in`) fail to trigger Android App Links, opening in the system mobile browser instead of the native app.

#### C. Menu Browsing, Categories & Cart
- **Implementation:** `CustomerMenuScreen.kt`, `CustomerCartScreen.kt`, `CartViewModel.kt`, `CartManager.kt`.
- **Status:** **Implemented in Code & Unit Tested**.
- **Verified Mechanisms:**
  - Real-time Firestore snapshot listener on `restaurants/{restaurantId}/menu`.
  - Category filtering, vegetarian/non-vegetarian toggles, item search, and spice level indicators.
  - Customization options (addons, variants, special preparation notes) properly modeled in `CartItem`.
  - Local cart persistence and price recalculation with item addons.

#### D. Order Placement & Fallback Vulnerability
- **Implementation:** `OrderRepository.kt:98-192`, `CustomerCheckoutScreen.kt`.
- **Status:** **CRITICAL ARCHITECTURAL DEFECT**.
- **Code Inspection:**
  - Primary path: Dispatches HTTP POST to `https://spiral-dine.vercel.app/api/orders/create` with customer auth token.
  - Secondary fallback (`OrderRepository.kt:149, 181`): When the network fails or the API responds with HTTP 5xx, the app executes `submitDirectFirestoreOrder`.
  - In `submitDirectFirestoreOrder`, the Android client calculates its own pricing, taxes, and totals, then writes directly to `restaurants/{tenantId}/orders/{orderId}` via Firestore SDK.
  - **Impact:** Once P0-B rule hardening is deployed (restricting order creation strictly to Admin SDK serverless endpoints), this fallback will immediately throw `FirebaseFirestoreException: PERMISSION_DENIED` (403), causing failed orders to silently abort. Furthermore, client-side order creation enables malicious price tampering.

#### E. Payment Gateway Integration
- **Implementation:** `PaymentRepository.kt:40-105`, `PaymentCheckoutModal.kt:180-225`.
- **Status:** **CRITICAL LAUNCH BLOCKER (MOCK IMPLEMENTATION)**.
- **Code Inspection:**
  - `PaymentCheckoutModal.kt:206-211` simulates payment completion by synthesizing mock tokens:
    ```kotlin
    val mockPaymentId = "pay_sim_" + UUID.randomUUID().toString().take(12)
    val mockSignature = "sig_verified_mock_token"
    onPaymentSuccess(mockPaymentId, mockSignature)
    ```
  - `libs.versions.toml` and `android/customer/build.gradle.kts` contain **no dependency** for the official Razorpay Android SDK (`com.razorpay:checkout:1.6.38` or newer).
  - Calling `/api/payments/verify` with `sig_verified_mock_token` in production fails HMAC-SHA256 signature verification, preventing any customer order from ever being settled legitimately.

#### F. Dining Sessions & Consolidated Billing
- **Implementation:** `DiningSessionTracker.kt`, `CustomerOrderTrackingScreen.kt`, `BillSummaryModal.kt`.
- **Status:** **Partially Implemented**.
- **Verified Mechanisms:**
  - Multiple orders placed from Table #2 correctly append to the active `sessionId`.
  - Real-time status tracker follows KDS workflow: `received` -> `preparing` -> `ready` -> `served`.
  - "Request Bill" sets `billRequested = true` on the dining session document.
- **Deficiencies:**
  - Currency conversion: Customer app sends amounts multiplied by 100 (in paise), whereas certain legacy backend serverless endpoints previously expected rupee integers, causing potential ₹100x calculation mismatches.

---

### 3.2 Owner Android Application (`android/owner`)

#### A. Authentication & Restaurant Resolution
- **Implementation:** `OwnerAuthRepository.kt`, `OwnerAuthViewModel.kt`, `OwnerLoginScreen.kt`.
- **Status:** **Implemented in Code**.
- **Verified Mechanisms:**
  - Email/Password and Google sign-in via Firebase Auth.
  - Fetches associated restaurant profile from `restaurants` where `ownerUid == auth.uid`.
  - Multi-tenant tenant ID resolution correctly cached in memory.

#### B. Dashboard & Unbounded Snapshot Scalability Hazard
- **Implementation:** `OwnerRepository.kt`, `OwnerDashboardScreen.kt`, `OwnerOrdersViewModel.kt`.
- **Status:** **HIGH SEVERITY PERFORMANCE DEFECT**.
- **Code Inspection:**
  - `OwnerRepository.kt` sets up **33 snapshot listeners**, of which **30 have zero query constraints** (no `.where()`, no `.limit()`, no `.orderBy().startAt()`):
    - `restaurants/{tenantId}/orders` (Entire order history since restaurant inception)
    - `restaurants/{tenantId}/kitchenTickets` (All historical KOTs)
    - `restaurants/{tenantId}/alerts` (All system and waiter call alerts)
    - `restaurants/{tenantId}/auditLogs` (Entire historical audit trail)
    - `restaurants/{tenantId}/shifts` (All staff shifts)
    - `restaurants/{tenantId}/customerFeedback` (All historical reviews)
  - **Memory & Billing Impact:** In a restaurant that has served 5,000 orders over 3 months, opening the Owner app downloads more than 20,000 documents simultaneously. This causes 3-5 seconds of main-thread UI jank, rapid device memory exhaustion (OOM), and generates tens of thousands of billable Firestore reads on every app restart.

#### C. Menu Management & Image Upload Defect
- **Implementation:** `OwnerMenuScreen.kt`, `OwnerAddEditItemScreen.kt:604-635`.
- **Status:** **BROKEN / INCOMPLETE FEATURE**.
- **Code Inspection:**
  - In `OwnerAddEditItemScreen.kt`, the "Item Image" section consists solely of an `OutlinedTextField` where the restaurant owner is required to type or paste a raw HTTPS image URL.
  - There is **no photo picker**, no CameraX integration, and no `FirebaseStorage` upload workflow implemented.
  - Restaurant owners cannot upload food pictures from their Android devices.

#### D. Table & QR Management
- **Implementation:** `OwnerTablesScreen.kt:820-845`, `OwnerTableDetailsScreen.kt`.
- **Status:** **Schema Mismatch & Legacy URL**.
- **Deficiencies:**
  - Line 833: Generated table QR codes encode `https://spiral-dine.vercel.app/customer/restaurant/{tenantId}/table/{tableId}` instead of `https://dine.spiralworld.in/...`.
  - Line 1957, 2168: Table creation uses table ID format `T-$number` (e.g. `T-2`), whereas the Web POS and Customer application format tables as `TBL-$number` (e.g. `TBL-02`).

#### E. Staff Management & Collection Inconsistency
- **Implementation:** `OwnerRepository.kt:738, 2012, 2041`, `OwnerStaffScreen.kt`.
- **Status:** **Schema & Security Inconsistency**.
- **Code Inspection:**
  - Owner app listens to and writes staff documents under `restaurants/{tenantId}/staff/{staffId}`.
  - The Web platform and the hardened P0-A `firestore.rules` maintain employees at the root collection: `/employees/{employeeId}` with a `restaurantId` attribute.
  - Staff created or invited via the Owner app do not appear in the Web Waiter/Staff dashboard.

#### F. Waste Logging Collection Inconsistency
- **Implementation:** `OwnerRepository.kt:921, 2524`, `OwnerWasteScreen.kt`.
- **Status:** **Schema Inconsistency**.
- **Code Inspection:**
  - Owner app writes food waste records to subcollection `restaurants/{tenantId}/wasteLogs/{logId}`.
  - Web platform and `firestore.rules` specify subcollection `restaurants/{tenantId}/waste/{id}`.
  - Waste entries logged on Android fail to display on the web management analytics portal.

#### G. Android Manifest & Permissions
- **Implementation:** `android/owner/src/main/AndroidManifest.xml`.
- **Status:** **Play Store / Android 13+ Defect**.
- **Code Inspection:**
  - Missing `android.permission.POST_NOTIFICATIONS`.
  - On Android 13+ (API 33+), the app cannot post foreground notifications for incoming kitchen orders or waiter assistance calls without explicitly requesting runtime notification permission.

---

### 3.3 PrintBridge Android Application (`android/app`)

#### A. Architecture & Background Execution
- **Implementation:** `PrintBridgeService.kt`, `KotFirestoreListener.kt`, `PrintQueueProcessor.kt`, `BluetoothTransport.kt`, `NetworkTransport.kt`.
- **Status:** **High Quality Core Architecture with 2 Critical Gaps**.
- **Verified Mechanisms:**
  - Implements an Android `ForegroundService` with a persistent notification and `FOREGROUND_SERVICE_CONNECTED_DEVICE` type.
  - Proper `WAKE_LOCK` management and network connectivity state listeners.
  - Supports both Bluetooth ESC/POS printers (via Bluetooth RFCOMM sockets) and Network ESC/POS printers (via raw TCP port 9100 sockets).
  - Station-based routing (`KotStationRouter.kt`): routes drinks to Bar, hot food to Main Kitchen.

#### B. Historical KOT Overfetch Defect
- **Implementation:** `KotFirestoreListener.kt:61-68`.
- **Status:** **HIGH SEVERITY PERFORMANCE DEFECT**.
- **Code Inspection:**
  ```kotlin
  // Current code:
  firestore.collection("restaurants").document(tenantId)
      .collection("kitchenTickets")
      .addSnapshotListener { snapshot, error -> ... }
  ```
  - The listener attaches to the entire `kitchenTickets` collection without filtering by `.whereEqualTo("printStatus", "pending")` or restricting to tickets created today (`.whereGreaterThanOrEqualTo("createdAt", startOfToday)`).
  - On app launch in an active restaurant, PrintBridge downloads every historical KOT ever generated. Although `PrintQueueProcessor` filters already-printed tickets locally, the initial sync overfetches thousands of tickets, delaying real-time printing by up to 10-20 seconds.

#### C. Completely Missing Bill & Receipt Printing
- **Implementation:** `android/app/src/main/java/com/spiraldine/printbridge/...`.
- **Status:** **MISSING CORE FEATURE (LAUNCH BLOCKER)**.
- **Code Inspection:**
  - PrintBridge contains models and formatters strictly for KOTs: `KotTicket.kt`, `EscPosKOTFormatter.kt`, `KotStationRouter.kt`.
  - There is **no listener for final bills**, no receipt data model (`ReceiptTicket.kt` or `BillPrintJob.kt`), no customer invoice formatter (tax breakdown, discount line, payment method, restaurant GSTIN), and no bill print queue.
  - In a physical restaurant, PrintBridge cannot print guest checks or tax invoices for customers completing dining sessions.

#### D. Network Socket Timeout Safety
- **Implementation:** `NetworkTransport.kt:42-78`.
- **Status:** **Reliability Hazard**.
- **Code Inspection:**
  - Network printer socket connection specifies `socket.connect(endpoint, timeoutMs)` where `timeoutMs = 5000ms`.
  - However, the subsequent `socket.getOutputStream().write(...)` does not enforce socket write timeouts. If an Ethernet thermal printer runs out of paper or hangs, the print worker thread can block indefinitely until the OS TCP keepalive times out (up to 15-20 minutes).

---

## 4. CROSS-PLATFORM SCHEMA MISMATCH AUDIT

The table below catalogs every confirmed schema mismatch between Android and Web:

| Entity | Customer Android App | Owner Android App | PrintBridge App | Web Application / API | Severity | Impact |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **Table ID** | `TBL-02` / `2` | `T-2` (`OwnerRepo:1957`) | N/A (reads from ticket) | `TBL-02` (`Table 2`) | **HIGH** | Waiter & POS cannot match table status. |
| **Waste Logs** | N/A | `restaurants/{id}/wasteLogs` | N/A | `restaurants/{id}/waste` | **HIGH** | Waste logs invisible on Web dashboard. |
| **Staff Directory**| N/A | `restaurants/{id}/staff` | N/A | Root `/employees/{id}` | **HIGH** | Staff created on Android invisible to Web. |
| **Table Status** | `"Available"`, `"Occupied"`| `"AVAILABLE"`, `"OCCUPIED"`| N/A | `"Available"`, `"Occupied"` | **HIGH** | Status filters fail; tables appear stuck. |
| **Order Base URL** | `spiral-dine.vercel.app` | `spiral-dine.vercel.app` | N/A | `dine.spiralworld.in` | **HIGH** | CORS preflights, extra redirects, route failure. |
| **Currency Unit** | Rupees multiplied by 100 | Rupee floats | N/A | Mixed (Paise in Razorpay, Rupee in UI) | **HIGH** | Risk of 100x pricing calculation mismatch. |
| **Receipt Model** | Expects physical print | Requests POS print | **Missing Completely** | Generates Web/PDF receipt | **CRITICAL** | Restaurant cannot print customer receipts. |

---

## 5. DESIGN & USER EXPERIENCE EVALUATION

### 5.1 Brand Styling Non-Compliance
The official SpiralDine brand identity is defined as:
- **Deep Teal:** `#123F46` (Primary brand color, headers, primary buttons)
- **Champagne Gold:** `#C69B55` (Accents, highlights, active states, premium badges)
- **Warm Ivory:** `#F8F5ED` (Surface background, card backgrounds)

#### Current Mobile Palette Audit:
1. **Customer App (`android/customer/src/main/java/com/spiralworld/spiraldine/ui/theme/Color.kt`):**
   - Uses Tailwind Emerald Green (`#16A34A`), Bright Orange (`#F97316`), and Neutral Slate (`#0F172A`).
   - Lacks Deep Teal and Champagne Gold tokens.
2. **Owner App (`android/owner/src/main/java/com/spiraldine/owner/ui/theme/Color.kt`):**
   - Uses Terracotta Orange (`#FF7518`), Espresso Brown (`#63351F`), and Peach Ivory.
   - Distinct from the Customer app, creating an inconsistent brand experience across products.
3. **PrintBridge App (`android/app/src/main/java/com/spiraldine/printbridge/ui/theme/Color.kt`):**
   - Uses Amber Gold (`#D97706`) and Slate Grey.

### 5.2 UX & Interaction Review
- **Loading & Skeleton States:** Customer menu items provide basic shimmering, but table switching exhibits brief empty-screen flicker.
- **Empty States:** Owner dashboard screens have well-composed empty state graphics for zero orders and zero alerts.
- **Android Back-Button Handling:**
  - Customer app handles back navigation smoothly in cart and menu screens.
  - In `CustomerCheckoutScreen.kt`, pressing back during payment processing does not trigger an "Are you sure you want to cancel payment?" confirmation modal.
- **Responsive Layouts / Tablets:**
  - Owner app does not feature master-detail dual-pane layouts for 10-inch Android tablets commonly used as POS terminals in restaurant cashier booths.

---

## 6. TESTING SUITE & QUALITY ASSURANCE AUDIT

### 6.1 Test Inventory
- **Total Test Files:** 40 test files across the repository.
  - Customer App: 24 unit test files.
  - PrintBridge: 13 unit test files.
  - Owner App: 3 unit test files.
- **Total Instrumentation / UI Tests:** **0** (Zero).
- **Firebase Emulator Integration Tests:** **0** (Zero Android tests run against live emulators).

### 6.2 Test Coverage Analysis
| Area | Customer App | Owner App | PrintBridge | QA Assessment |
| :--- | :--- | :--- | :--- | :--- |
| **Cart & Pricing** | Comprehensive (4 test files) | N/A | N/A | Excellent unit coverage of addon math. |
| **KOT Routing & Formatter** | N/A | N/A | Comprehensive (5 test files) | ESC/POS byte generator thoroughly tested. |
| **Order Placement API** | Mocked repository test | Missing | N/A | Untested against live serverless endpoints. |
| **Payment Flow** | Synthetic token test | Missing | N/A | Untested against real Razorpay SDK callbacks. |
| **Firestore Listeners** | Missing lifecycle tests | Missing | Service test only | Untested for memory leaks and unbounded reads. |
| **Cross-Platform Sync** | Synthetic data class test | Missing | Missing | Does not verify real-time web-to-Android sync. |

---

## 7. AUDIT SUMMARY & CONCLUSION

The SpiralDine Android applications demonstrate strong foundational code with modern Kotlin idioms, reactive Compose UI, and well-structured asynchronous coroutines. However, **they cannot be launched publicly in their present state**. 

Before initiating public release on the Google Play Store, the team must execute a coordinated four-stage remediation plan:
1. **Remediate PrintBridge:** Add the missing receipt printing pipeline and constrain the KOT query to pending tickets.
2. **Harden Customer App:** Integrate the official Razorpay SDK, remove mock tokens, eliminate the insecure direct Firestore fallback, update domain URLs, and align colors to `#123F46`.
3. **Optimize Owner App:** Apply `.where()` and `.limit()` constraints to all 30 unbounded listeners, resolve schema mismatches (`T-X`, `wasteLogs`, `staff`), and implement image file uploads.
4. **Release Engineering:** Standardize Target SDK on API 35, configure R8 shrinking with ProGuard keep rules, and configure release keystore signing.

*Detailed feature matrices, backend integration mappings, launch blocker catalogs, and implementation roadmaps are presented in the accompanying deliverable documents.*
