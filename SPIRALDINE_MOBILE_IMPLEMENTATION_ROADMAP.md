# SPIRALDINE MOBILE APPLICATIONS: IMPLEMENTATION & RELEASE ROADMAP

**Document Version:** 1.0.0  
**Target Release Phase:** Mobile Wave 2 & Wave 3 (M2 / M3)  
**Author Roles:** Senior Android Architect, SaaS Release Manager, Lead Mobile QA  

---

## 1. STRATEGIC EXECUTION PRINCIPLES

To achieve 100% public launch readiness across the three SpiralDine Android applications without disrupting ongoing web restaurant operations or introducing regressions, the remediation plan follows four core principles:

1. **Hardware-First Stabilization:** Harden PrintBridge before deploying customer order flows, ensuring physical restaurants can immediately print both KOTs and guest receipts.
2. **Zero Financial Shortcuts:** Eliminate mock payment tokens and unvalidated direct Firestore fallbacks. Enforce cryptographic signature verification and server-side order calculation.
3. **Database Scalability by Default:** Enforce bounded queries across all snapshot listeners to safeguard against memory crashes and billable read spikes.
4. **Targeted Release Packaging:** Align SDK targets with Google Play policies (Target SDK 35), enable R8 code shrinking, and automate signed Android App Bundle (AAB) generation.

---

## 2. FOUR-STAGE IMPLEMENTATION SEQUENCE

```mermaid
flowchart TD
    subgraph STAGE_1 ["Stage 1: PrintBridge Hardening (M2-PB)"]
        PB1["Constrain KOT Listener (Pending only)"] --> PB2["Implement Bill / Receipt Data Model & Listener"]
        PB2 --> PB3["ESC/POS 58mm/80mm Tax Invoice Formatter"]
        PB3 --> PB4["Socket Write Timeout Protection (5s)"]
    end

    subgraph STAGE_2 ["Stage 2: Customer App Hardening (M2-CA)"]
        CA1["Integrate Official Razorpay SDK"] --> CA2["Remove Mock Token & Verify Live Signature"]
        CA2 --> CA3["Eliminate Insecure Firestore Fallback"]
        CA3 --> CA4["Update API & Deep Links to dine.spiralworld.in"]
        CA4 --> CA5["Align Brand Colors to #123F46 / #C69B55"]
    end

    subgraph STAGE_3 ["Stage 3: Owner App Optimization (M2-OA)"]
        OA1["Bound 30 Unbounded Snapshot Listeners"] --> OA2["Harmonize Schemas (TBL-XX, /employees, waste)"]
        OA2 --> OA3["Implement PhotoPicker & Firebase Storage Upload"]
        OA3 --> OA4["Add Android 13+ POST_NOTIFICATIONS"]
        OA4 --> OA5["Align Brand Colors to #123F46 / #C69B55"]
    end

    subgraph STAGE_4 ["Stage 4: Release Engineering & Play Store (M3-REL)"]
        RE1["Standardize Target SDK 35 & Compile SDK 35"] --> RE2["Enable R8 Shrinking & ProGuard Rules"]
        RE2 --> RE3["Configure Release Keystore Signing"]
        RE3 --> RE4["Generate Production Signed AABs"]
    end

    STAGE_1 --> STAGE_2
    STAGE_2 --> STAGE_3
    STAGE_3 --> STAGE_4
```

---

## 3. DETAILED IMPLEMENTATION STAGES

### STAGE 1: PrintBridge Hardening & Receipt Printing (M2-PB)
**Estimated Duration:** 1 Day  
**Risk Level:** Low (Hardware bridge, isolated module)  
**Dependencies:** None  

#### Tasks:
1. **Query Bounding (`KotFirestoreListener.kt`):**
   - Refactor `kitchenTickets` snapshot listener to include:
     ```kotlin
     firestore.collection("restaurants").document(tenantId)
         .collection("kitchenTickets")
         .whereEqualTo("printStatus", "pending")
         .whereGreaterThanOrEqualTo("createdAt", startOfToday)
     ```
2. **Receipt Printing Subsystem:**
   - Author `BillTicket.kt` model with fields: `billId`, `tableNumber`, `sessionId`, `items`, `subtotal`, `cgst`, `sgst`, `serviceCharge`, `discount`, `grandTotal`, `restaurantGstin`, `paymentMethod`.
   - Create `EscPosReceiptFormatter.kt` implementing standard ESC/POS commands:
     - Center-aligned restaurant header and GSTIN.
     - Table number and invoice timestamp.
     - Itemized table with quantity, item name, and price.
     - Tax breakdown (CGST 2.5%, SGST 2.5%) and discounts.
     - Bold grand total and QR payment footer.
     - Paper feed and partial cut command (`GS V 66 0`).
   - Implement `BillFirestoreListener.kt` listening to `restaurants/{tenantId}/bills` where `printStatus == "pending"`.
   - Update `PrintQueueProcessor.kt` to multiplex KOT and Bill print jobs with priority queues.
3. **Socket Write Safety (`NetworkTransport.kt`):**
   - Wrap socket writes in a coroutine `withTimeout(5000L)` to prevent print thread hangs when printers run out of paper.

---

### STAGE 2: Customer App Launch Readiness (M2-CA)
**Estimated Duration:** 1.5 Days  
**Risk Level:** High (Direct customer financial transactions)  
**Dependencies:** Stage 1  

#### Tasks:
1. **Razorpay Android SDK Integration:**
   - Add `com.razorpay:checkout:1.6.38` to `android/customer/build.gradle.kts`.
   - Register `PaymentResultWithDataListener` in `MainActivity.kt`.
   - Implement native checkout invocation via `Checkout.open()`.
   - Send live `razorpay_payment_id`, `razorpay_order_id`, and `razorpay_signature` to `/api/payments/verify`.
   - Remove `sig_verified_mock_token` and mock timer from `PaymentCheckoutModal.kt`.
2. **Insecure Fallback Removal:**
   - Delete `submitDirectFirestoreOrder` from `OrderRepository.kt`.
   - Implement clean client error handling with an interactive "Retry" dialog on API failures.
3. **Domain & Deep Link Standardization:**
   - Update default `BASE_URL` in `OrderRepository.kt` and `PaymentRepository.kt` to `https://dine.spiralworld.in`.
   - Update `AndroidManifest.xml` intent filters to include `dine.spiralworld.in`.
4. **Brand Design Alignment:**
   - Refactor `Color.kt` to define:
     - `BrandPrimary = Color(0xFF123F46)` (Deep Teal)
     - `BrandAccent = Color(0xFFC69B55)` (Champagne Gold)
     - `BrandSurface = Color(0xFFF8F5ED)` (Warm Ivory)
   - Update buttons, banners, and status cards to reflect the premium identity.

---

### STAGE 3: Owner App Optimization & Schema Harmonization (M2-OA)
**Estimated Duration:** 1.5 Days  
**Risk Level:** Medium  
**Dependencies:** Stage 2  

#### Tasks:
1. **Query Bounding on 30 Snapshot Listeners:**
   - Add `.whereGreaterThanOrEqualTo("createdAt", startOfShift)` to `orders`, `alerts`, `shifts`, `auditLogs`.
   - Apply `.limit(50)` to customer feedback queries.
   - Ensure all listeners are registered inside lifecycle-aware `viewModelScope` blocks.
2. **Cross-Platform Schema Harmonization:**
   - Change table generation in `OwnerRepository.kt` from `T-$number` to `TBL-%02d`.
   - Update table status serialization from `"AVAILABLE"` to `"Available"` (Title Case).
   - Change waste logging subcollection from `wasteLogs` to `waste`.
   - Refactor staff management to read and write to root `/employees/{id}` with `restaurantId` filter.
3. **Native Menu Image Upload:**
   - Add `rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia())` in `OwnerAddEditItemScreen.kt`.
   - Integrate `FirebaseStorage.getInstance().reference.child("restaurants/$tenantId/menu/$itemId.jpg")`.
   - Implement image compression before upload to ensure images remain under 500 KB.
4. **Android 13+ Notification Support:**
   - Add `<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />` to `AndroidManifest.xml`.
   - Implement runtime permission request flow when owner enters dashboard.
5. **Brand Design Alignment:**
   - Migrate `Color.kt` from Terracotta Orange to Deep Teal `#123F46` and Champagne Gold `#C69B55`.

---

### STAGE 4: Release Engineering & Play Store Preparation (M3-REL)
**Estimated Duration:** 1 Day  
**Risk Level:** Medium  
**Dependencies:** Stages 1, 2, 3  

#### Tasks:
1. **Target SDK 35 Migration:**
   - Update `compileSdk = 35` and `targetSdk = 35` across all three modules (`libs.versions.toml` and module build scripts).
2. **R8 / ProGuard Code Shrinking:**
   - Set `isMinifyEnabled = true` and `isShrinkResources = true` in `buildTypes.release`.
   - Add keep rules in `proguard-rules.pro` for:
     - Firebase Firestore, Auth, and Storage data models.
     - Retrofit / OkHttp reflection and serialized classes.
     - Razorpay SDK checkout activities.
3. **Keystore Signing Configuration:**
   - Add `signingConfigs` block reading from gradle properties or environment variables:
     - `RELEASE_KEYSTORE_PATH`
     - `RELEASE_KEYSTORE_PASSWORD`
     - `RELEASE_KEY_ALIAS`
     - `RELEASE_KEY_PASSWORD`
4. **Verification & Bundle Generation:**
   - Execute `./gradlew bundleRelease` for all three applications.
   - Verify bundle sizes remain under 20 MB.
   - Run Android Lint and ensure zero unresolved fatal errors.

---

## 4. ROLLOUT TIMELINE & MILESTONES

| Milestone | Deliverables | Target Timeline | Verification Method |
| :--- | :--- | :--- | :--- |
| **M2-PB** | Hardened PrintBridge with Receipt Printing | Day 1 | ESC/POS thermal printer test (Bluetooth & Network) |
| **M2-CA** | Razorpay SDK & Secure Customer App | Day 2.5 | Razorpay Sandbox UPI checkout verification |
| **M2-OA** | Scalable Owner App with Image Uploads | Day 4 | Memory profiler check with 5,000 mock orders; image upload |
| **M3-REL**| Signed Release AABs (Target SDK 35) | Day 5 | Google Play Console internal test track upload |

---

## 5. RISK MITIGATION STRATEGY

1. **Risk:** Backend serverless endpoints fail under peak restaurant hours.  
   *Mitigation:* Implement idempotency keys (`order_id`) and exponential backoff retry in the Customer App rather than resorting to direct database writes.
2. **Risk:** R8 stripping required reflection models during release builds.  
   *Mitigation:* Retain `@Keep` annotations on all Firestore data transfer objects (DTOs) and test debug vs release builds side-by-side.
3. **Risk:** Thermal printer network drops during mid-service.  
   *Mitigation:* PrintBridge persistent print ledger queues failed jobs locally and retries automatically upon network reconnect.
