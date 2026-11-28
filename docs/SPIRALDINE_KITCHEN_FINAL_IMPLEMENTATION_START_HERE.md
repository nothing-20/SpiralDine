# SPIRALDINE KITCHEN — FINAL IMPLEMENTATION MASTER SPECIFICATION ("START HERE")

**Document Identifier:** SPIRALDINE-ENG-KDS-DOC-007 (MASTER SPECIFICATION)  
**Target:** Native Android Kitchen Dashboard (`:kitchen`), Web KDS, Backend APIs, Cloud Firestore, and Android PrintBridge (`:app`)  
**Effective Date:** November 18, 2026  
**Status:** ARCHITECTURAL SIGN-OFF COMPLETE — PRE-IMPLEMENTATION MASTER BLUEPRINT  
**Operational Role:** SINGLE SOURCE OF TRUTH (SSOT) FOR THE NEXT IMPLEMENTATION PROMPT  
**Read-Only Audit Assurance:** Zero source code, Firestore rules, or cloud configurations were modified during this audit.  

---

## 1. PURPOSE & ARCHITECTURAL FOUNDATION

This master document reconciles, standardizes, and finalizes all engineering decisions for the SpiralDine Kitchen Display System across:
1. `SPIRALDINE_KITCHEN_FINAL_TECHNICAL_REVIEW.md`
2. `SPIRALDINE_KITCHEN_SECURE_BACKEND_ARCHITECTURE.md`
3. `SPIRALDINE_KITCHEN_UNIFIED_SYNC_AND_CONCURRENCY_DESIGN.md`
4. `SPIRALDINE_KITCHEN_CANONICAL_KOT_AND_PRINTBRIDGE_SCHEMA.md`
5. `SPIRALDINE_KITCHEN_CORRECTED_ANDROID_BUILD_ARCHITECTURE.md`
6. `SPIRALDINE_KITCHEN_FINAL_IMPLEMENTATION_ACCEPTANCE_PLAN.md`

All implementation work authorized in subsequent prompts MUST strictly adhere to this specification without divergence.

### Standardized Audit Labels Applied
- `[VERIFIED IN REPOSITORY]`: Confirmed directly in source code with exact file and line references.
- `[VERIFIED BY TEST]`: Confirmed through an executed test script in the workspace.
- `[ARCHITECTURE DECISION]`: Approved technical design standard for SpiralDine.
- `[PROPOSED]`: Recommended design solution under pre-implementation review.
- `[NOT IMPLEMENTED]`: Feature designed but not yet written in code.
- `[REQUIRES USER APPROVAL]`: Strategic or business decision requiring explicit operator sign-off.
- `[UNKNOWN / NOT VERIFIED]`: Hardware or external behavior that cannot be verified from code alone.

---

## 2. CANONICAL DATA SCHEMAS

### 2.1 Canonical Kitchen Order Ticket (KOT)
- **Path:** `restaurants/{tenantId}/kitchenTickets/{ticketId}`
- **Deterministic ID Formula:** `KOT-${cleanOrderId}-R${round}` `[ARCHITECTURE DECISION]`

```json
{
  "id": "KOT-ORD-20261118-0042-R1",
  "ticketNumber": "KOT #145",
  "numericTicketNumber": 145,
  "tenantId": "rest_omega_77",
  "branchId": "main",
  "orderId": "ORD-20261118-0042",
  "tableId": "TBL-T-04",
  "tableNumber": "T-04",
  "tableName": "Table T-04",
  "sessionId": "SES-98214",
  "round": 1,
  "isSupplementary": false,
  "status": "NEW",
  "source": "customer_qr",
  "customerName": "Ramesh Kumar",
  "waiterId": "emp_waiter_04",
  "waiterName": "Sunil Kumar",
  "specialInstructions": "Make spicy, no coriander",
  
  "primaryStation": "TANDOOR",
  "targetStations": ["TANDOOR", "CHINESE", "BEVERAGES"],
  
  "items": [
    {
      "orderItemId": "ORD-20261118-0042-item-0",
      "itemId": "item_paneer_tikka_01",
      "name": "Paneer Tikka",
      "count": 2,
      "pricePerUnit": 280.00,
      "isVeg": true,
      "notes": "Extra crispy, lemon on side",
      "station": "TANDOOR",
      "status": "NOT_STARTED",
      "modifiers": [
        { "name": "Spice Level", "option": "Spicy" }
      ]
    },
    {
      "orderItemId": "ORD-20261118-0042-item-1",
      "itemId": "item_veg_hakka_noodles_02",
      "name": "Veg Hakka Noodles",
      "count": 1,
      "pricePerUnit": 220.00,
      "isVeg": true,
      "notes": "No MSG",
      "station": "CHINESE",
      "status": "NOT_STARTED",
      "modifiers": []
    }
  ],
  
  "createdAt": "2026-11-18T10:30:00.000Z",
  "updatedAt": "2026-11-18T10:30:00.000Z",
  "printStatus": "PENDING",
  "stationPrintStatus": {
    "TANDOOR": "PENDING",
    "CHINESE": "PENDING"
  },
  "printCount": 0,
  "reprintCount": 0,
  "orderVersion": 1
}
```

### 2.2 Canonical Print Job Schema
- **Path:** `restaurants/{tenantId}/printJobs/{printJobId}`
- **Unique Print Job ID Formula:** `PJ-${ticketId}-${station}-${attemptNumber}` `[ARCHITECTURE DECISION]`

```json
{
  "printJobId": "PJ-KOT-ORD-20261118-0042-R1-TANDOOR-1",
  "ticketId": "KOT-ORD-20261118-0042-R1",
  "orderId": "ORD-20261118-0042",
  "tenantId": "rest_omega_77",
  "branchId": "main",
  "round": 1,
  "station": "TANDOOR",
  "printerTarget": "STATION_TANDOOR",
  "printType": "INITIAL",
  "attemptNumber": 1,
  "status": "PENDING",
  "items": [
    { "name": "Paneer Tikka", "count": 2, "notes": "Extra crispy" }
  ],
  "requestedBy": "system",
  "requestedAt": "2026-11-18T10:30:00.000Z",
  "claimedByDeviceId": null,
  "claimedAt": null,
  "completedAt": null,
  "failureReason": null,
  "retryCount": 0
}
```

### 2.3 Deterministic Inventory Ledger Schema
- **Path:** `restaurants/{tenantId}/inventoryLedger/{ledgerDocId}`
- **Deduction ID:** `DEDUCT_${orderId}_${orderItemId}` `[ARCHITECTURE DECISION]`

```json
{
  "ledgerId": "DEDUCT_ORD-20261118-0042_ORD-20261118-0042-item-0",
  "tenantId": "rest_omega_77",
  "orderId": "ORD-20261118-0042",
  "orderItemId": "ORD-20261118-0042-item-0",
  "menuItemId": "item_mutton_biryani",
  "portionsDeducted": 2,
  "action": "DEDUCTION",
  "deductedAt": "2026-11-18T10:35:00.000Z",
  "chefUid": "usr_chef_anand",
  "status": "COMMITTED"
}
```

---

## 3. CORE BACKEND API CONTRACTS & SECURITY

### 3.1 Staff Walk-In Order Creation (`POST /api/orders/create`)
- `[ARCHITECTURE DECISION]` Zero trust for client-supplied staff metadata. All staff attribution derived from `VerifiedAuthContext` (`authCtx`).
- Server checks `requireTenantAccess` requiring an active staff role (`owner`, `admin`, `manager`, `cashier`, `waiter`, `chef`, `kitchen`).
- Prices, taxes, and discounts calculated server-side from `restaurants/{tenantId}/menu/default/items`.

### 3.2 Atomic Item Status Mutation (`PATCH /api/orders/[id]/items/[itemId]/status`)
- `[ARCHITECTURE DECISION]` Updates target item index/UID inside `db.runTransaction()`.
- Increments `orderVersion: FieldValue.increment(1)`.
- Enforces state progression: `NOT_STARTED -> PREPARING -> READY -> SERVED`. Reversions from `SERVED` are strictly prohibited.
- When dish is batch-produced and transitions to `READY`, executes idempotent deduction via `inventoryLedger`.

---

## 4. MULTI-STATION ROUTING & PRINTBRIDGE INTEGRATION

### 4.1 Canonical Station IDs
`[ARCHITECTURE DECISION]`
- `ALL`: Consolidated kitchen printer (prints all items with station headings).
- `TANDOOR`: Dedicated tandoor/grill printer (aliases: `GRILL`, `TIKKA`, `KEBAB`, `BREADS`).
- `CHINESE`: Dedicated Chinese/fryer printer (aliases: `FRYER`, `NOODLES`, `MANCHURIAN`, `WOK`).
- `STARTERS`: Dedicated starters/snacks printer (aliases: `APPETIZERS`, `SOUP`, `SALAD`).
- `MAIN_KITCHEN`: Dedicated main course printer (aliases: `CURRIES`, `DAL`, `RICE`).
- `BEVERAGES`: Dedicated bar/beverage printer (aliases: `BAR`, `DRINKS`, `JUICE`, `CAFE`).
- `DESSERTS`: Dedicated desserts/bakery printer (aliases: `DESSERT`, `SWEETS`, `BAKERY`).

### 4.2 Legitimate Reprint Protocol
1. Staff taps **Reprint** on KOT Card.
2. Serverless endpoint `POST /api/orders/[id]/kot/reprint` validates staff token.
3. Server creates new print job `PJ-${ticketId}-${station}-${attemptNumber}` with `printType: "REPRINT"`.
4. PrintBridge claims the job and formats ESC/POS bytes with bold header `*** REPRINT #N ***`.
5. Original print job history is preserved intact.

---

## 5. NATIVE ANDROID `:kitchen` MODULE ARCHITECTURE

`[VERIFIED IN REPOSITORY]` Built strictly against verified version catalog `android/gradle/libs.versions.toml`:

```kotlin
// In android/kitchen/build.gradle.kts
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.spiraldine.kitchen"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.spiraldine.kitchen"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            // Environment-injected production release keystore (NEVER debug keys)
            storeFile = file(System.getenv("SPIRALDINE_KEYSTORE_PATH") ?: "release.keystore")
            storePassword = System.getenv("SPIRALDINE_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("SPIRALDINE_KEY_ALIAS")
            keyPassword = System.getenv("SPIRALDINE_KEY_PASSWORD")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("release")
        }
    }
}
```

### 5.1 Architecture Stack
- **UI:** Jetpack Compose + Material Design 3 (`androidxComposeBom = "2026.03.01"`)
- **Navigation:** Navigation 3 (`nav3Core = "1.0.1"`, `lifecycleViewmodelNav3 = "2.10.0"`)
- **Database:** Room 2.6.1 (`androidx.room.runtime`, `androidx.room.ktx`, `annotationProcessor`)
- **DI:** Factory / Provider Pattern with Navigation 3 scoping (No Hilt / No KSP)
- **Audio:** `SoundPool` earcon chimes (`USAGE_ALARM`) + Android `TextToSpeech` voice announcer
- **Hardware WakeLock:** `WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON`

---

## 6. PHASED IMPLEMENTATION PLAN

Implementation MUST proceed strictly in this sequence:

```
Phase 0: Canonical Data & API Contracts (Backend Schemas, Auth Middleware, Status APIs)
   │
Phase 1: Backend & Web Harmonization (Deploy APIs, migrate Web KDS & Waiter array writes)
   │
Phase 2: Android Kitchen Foundation (Create :kitchen, setup environment isolation & auth)
   │
Phase 3: Local Data & Real-Time Sync (Room DB, Firestore listeners, durable pending queue)
   │
Phase 4: Kitchen Board & Acoustic Alerts (Compose UI, KOT cards, live timers, audio engine)
   │
Phase 5: Kitchen Operational Workflows (Item actions, bulk actions, walk-in modal, batch prep)
   │
Phase 6: PrintBridge Multi-Station Integration (Update PrintBridge listener for printJobs)
   │
Phase 7: Testing, 16-Hour Burn-In & Release (Multi-device testing, offline recovery, release APK)
```

---

## 7. REMAINING DECISIONS & OPERATOR SIGN-OFF

Before beginning Phase 0, the operator confirms the following:
1. `[ARCHITECTURE DECISION]` **SDK Version:** Target SDK 36 is approved as standard.
2. `[ARCHITECTURE DECISION]` **DI Framework:** Factory/Provider pattern with Navigation 3 is approved.
3. `[ARCHITECTURE DECISION]` **Hardware Coupling:** Kitchen KDS and PrintBridge communicate asynchronously via Cloud Firestore with zero local Bluetooth/AIDL coupling.
4. `[REQUIRES USER APPROVAL]` **Kiosk Provisioning Mode:** Operator confirms whether tablets will use Android Enterprise Device Owner enrollment or Immersive Sticky Mode.

---

## 8. INSTRUCTION FOR NEXT DEVELOPMENT TURN

When authorized to begin development:
1. Open this document: `SPIRALDINE_KITCHEN_FINAL_IMPLEMENTATION_START_HERE.md`.
2. Begin with **Phase 0: Canonical Data & API Contracts**.
3. Implement the dual-path authorization patch in `api/orders/create.ts`.
4. Implement `api/orders/[id]/items/[itemId]/status.ts`.
5. Verify with automated cURL tests before proceeding to Phase 1.

*Architectural sign-off complete. Ready for Phase 0 implementation upon user authorization.*
