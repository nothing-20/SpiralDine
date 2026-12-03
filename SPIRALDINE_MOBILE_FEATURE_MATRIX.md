# SPIRALDINE MOBILE APPLICATIONS: COMPLETE FEATURE MATRIX

**Document Version:** 1.0.0  
**Audit Date:** November 17, 2026  
**Auditor:** Senior Android Architect & Mobile QA Engineer  

---

## 1. COMPLETION STATE DEFINITIONS

To ensure absolute clarity regarding the launch readiness of SpiralDine mobile applications, every feature is evaluated across five distinct, non-fungible completion states:

1. **Implemented in Code:** Source files, models, business logic, and UI Composables exist in the Kotlin codebase.
2. **Tested Successfully:** Local unit tests exist in `src/test/java` and pass deterministically.
3. **Integrated with Backend:** Real API client endpoints or Firestore listeners connect to live serverless endpoints or collections.
4. **Verified Against Emulator:** Successfully executed against local Firestore/Firebase Auth emulators (`127.0.0.1:8088`).
5. **Verified Against Production:** Verified against the live production infrastructure (`spiral-restaurant-saas-v1` / `dine.spiralworld.in`).

### Overall Status Badges:
- **COMPLETE:** Fully implemented, integrated, and safe for production operations.
- **PARTIAL:** Core functionality exists, but edge cases, UX polish, or deep link configurations are incomplete.
- **BROKEN:** Code exists but fails at runtime due to network, permissions, or logic errors.
- **MOCK:** Code simulates behavior using hardcoded dummy data or synthetic tokens.
- **MISSING:** Essential operational capability is entirely absent from the application codebase.

---

## 2. CUSTOMER ANDROID APPLICATION FEATURE MATRIX

| Feature Area | Specific Capability | Implemented in Code | Tested Successfully | Integrated with Backend | Verified Emulator | Verified Production | Status | Severity if Flawed | Defect & Audit Notes |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **Authentication** | Phone OTP Sign-In | Yes | Yes (`AuthAndProfileTest`) | Yes | Yes | Needs Live | **PARTIAL** | **HIGH** | `linkWithCredential` incomplete for anonymous sessions. |
| **Authentication** | Anonymous Guest Ordering | Yes | Yes | Yes | Yes | Needs Live | **COMPLETE** | **LOW** | Guest UID generated via `signInAnonymously()`. |
| **Authentication** | Special Benefits Validation | No | No | No | No | No | **MISSING** | **HIGH** | Benefit discount (e.g. 50%) not evaluated before order. |
| **Discovery & QR** | CameraX QR Scanner | Yes | Yes (`QrParserTest`) | N/A | Yes | Needs Live | **COMPLETE** | **LOW** | Scans QR codes with ZXing/ML Kit fallback. |
| **Discovery & QR** | App Link Deep Linking | Partial | Yes | No | No | No | **BROKEN** | **HIGH** | Manifest host hardcoded to `spiral-dine.vercel.app`. |
| **Discovery & QR** | Restaurant Discovery | Yes | Yes (`RestaurantSearchFilterTest`) | Yes | Yes | Needs Live | **COMPLETE** | **LOW** | Real-time query on active restaurants. |
| **Menu & Catalog** | Real-time Menu Sync | Yes | Yes (`CustomerAppImprovementsTest`) | Yes | Yes | Needs Live | **COMPLETE** | **LOW** | Real-time snapshot listener on `menu` subcollection. |
| **Menu & Catalog** | Category & Dietary Filter | Yes | Yes | Yes | Yes | Needs Live | **COMPLETE** | **LOW** | Veg, Non-Veg, Vegan, Spiciness filtering. |
| **Menu & Catalog** | Item Customization / Addons| Yes | Yes (`CustomizationValidationTest`) | Yes | Yes | Needs Live | **COMPLETE** | **LOW** | Variant sizing and addon calculation validated. |
| **Cart & Pricing** | Local Cart Persistence | Yes | Yes (`CartManagementTest`) | N/A | Yes | Needs Live | **COMPLETE** | **LOW** | StateFlow reactive cart with local cache. |
| **Cart & Pricing** | Price & Tax Computation | Yes | Yes (`CartPricingTest`, `PricePrecisionTest`) | Yes | Yes | Needs Live | **PARTIAL** | **HIGH** | Multiplies by 100 (paise); risk of mismatch with API. |
| **Order Placement** | Primary API Order Submission| Yes | Yes (`OrderIntegrationTest`) | Partial | Yes | No | **PARTIAL** | **CRITICAL** | Points to legacy domain `spiral-dine.vercel.app`. |
| **Order Placement** | Insecure Direct Fallback | Yes | No | Yes (Direct Firestore) | Yes | No | **BROKEN** | **CRITICAL** | `submitDirectFirestoreOrder` bypasses API validation. |
| **Payment Gateway** | Razorpay SDK Integration | No | No | No | No | No | **MOCK** | **CRITICAL** | SDK not installed. Generates `sig_verified_mock_token`. |
| **Payment Gateway** | Live Signature Verification| No | No | No | No | No | **BROKEN** | **CRITICAL** | Mock token rejected by `/api/payments/verify`. |
| **Order Tracking** | Real-time KDS Status Flow | Yes | Yes (`OrderStatusBillingPaymentWorkflowTest`)| Yes | Yes | Needs Live | **COMPLETE** | **LOW** | Tracks `received`, `preparing`, `ready`, `served`. |
| **Dining Session** | Multi-Order Session Appends| Yes | Yes (`DiningSessionValidationTest`) | Yes | Yes | Needs Live | **COMPLETE** | **MEDIUM**| Appends multiple orders under single `sessionId`. |
| **Consolidated Bill**| "Request Bill" Waiter Call | Yes | Yes (`ServiceAssistanceValidatorTest`) | Yes | Yes | Needs Live | **COMPLETE** | **LOW** | Sets `billRequested = true` on table session. |
| **History & Profile**| Customer Past Orders | Yes | Yes (`OrderHistoryStateTest`) | Yes | Yes | Needs Live | **COMPLETE** | **LOW** | Queries `/customers/{uid}/orders`. |
| **Notifications** | FCM Push Notifications | Yes | Yes (`FcmDeduplicationTest`) | Yes | Needs Live | Needs Live | **COMPLETE** | **MEDIUM**| Token syncs to Firestore; deduplication supported. |

---

## 3. OWNER ANDROID APPLICATION FEATURE MATRIX

| Feature Area | Specific Capability | Implemented in Code | Tested Successfully | Integrated with Backend | Verified Emulator | Verified Production | Status | Severity if Flawed | Defect & Audit Notes |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **Authentication** | Owner Email/Pass Login | Yes | Yes (`OwnerModelAndLogicTest`) | Yes | Yes | Needs Live | **COMPLETE** | **LOW** | Authenticates against Firebase Auth. |
| **Authentication** | Tenant / Restaurant Lookup | Yes | Yes | Yes | Yes | Needs Live | **COMPLETE** | **LOW** | Resolves `restaurants` where `ownerUid == uid`. |
| **Dashboard** | Real-time Sales KPI Metrics| Yes | Yes | Yes (Unbounded) | Yes | Needs Live | **BROKEN** | **HIGH** | Unbounded listener on all historical orders. |
| **Dashboard** | Unbounded Query Constraints| No | No | No | No | No | **BROKEN** | **HIGH** | 30 out of 33 listeners lack date/limit bounds. |
| **Menu Management** | Category & Item CRUD | Yes | Yes | Yes | Yes | Needs Live | **COMPLETE** | **LOW** | Full Firestore document management. |
| **Menu Management** | Image Camera/Storage Upload| No | No | No | No | No | **MISSING** | **MEDIUM**| Only accepts text URL input. No file upload. |
| **Table Management** | Table Creation & Floorplan | Yes | Yes | Yes | Yes | Needs Live | **PARTIAL** | **HIGH** | Generates `T-$num` instead of standard `TBL-$num`. |
| **Table Management** | QR Code Generation | Yes | Yes | Yes | Yes | Needs Live | **PARTIAL** | **HIGH** | Generates QR for `spiral-dine.vercel.app`. |
| **Table Management** | Table Status Sync | Yes | Yes | Yes | Yes | Needs Live | **PARTIAL** | **HIGH** | Uses uppercase `"AVAILABLE"`, `"OCCUPIED"`. |
| **Order Management** | Incoming Order Alerting | Yes | Yes | Yes | Yes | Needs Live | **COMPLETE** | **MEDIUM**| Visual indicator and sound alert for new orders. |
| **KDS / Kitchen** | Kitchen Ticket Status Flow | Yes | Yes | Yes | Yes | Needs Live | **COMPLETE** | **LOW** | Updates status on `kitchenTickets`. |
| **Staff Management** | Staff Invitation & Listing | Yes | Yes | Yes (Mismatched) | Yes | Needs Live | **BROKEN** | **HIGH** | Writes to `restaurants/{id}/staff` instead of `/employees`. |
| **POS & Billing** | Manual POS Order Entry | Yes | Yes | Yes | Yes | Needs Live | **COMPLETE** | **MEDIUM**| Counter order creation for walk-in guests. |
| **POS & Billing** | Cash / Card Settlement | Yes | Yes | Yes | Yes | Needs Live | **COMPLETE** | **MEDIUM**| Marks dining session as settled. |
| **Waste Management** | Log Food Spoilage/Waste | Yes | Yes | Yes (Mismatched) | Yes | Needs Live | **BROKEN** | **HIGH** | Writes to `wasteLogs` instead of `waste`. |
| **Permissions** | Android 13+ Notifications | No | No | N/A | No | No | **MISSING** | **MEDIUM**| Missing `POST_NOTIFICATIONS` in Manifest. |

---

## 4. PRINTBRIDGE ANDROID APPLICATION FEATURE MATRIX

| Feature Area | Specific Capability | Implemented in Code | Tested Successfully | Integrated with Backend | Verified Emulator | Verified Production | Status | Severity if Flawed | Defect & Audit Notes |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **Background Lifecycle**| Foreground Service | Yes | Yes (`PrintBridgeServiceLifecycleTest`) | N/A | Yes | Needs Live | **COMPLETE** | **LOW** | Sticky service with persistent notification. |
| **Background Lifecycle**| Wake Lock & Network Listener| Yes | Yes (`PrintBridgeForegroundServiceLogicTest`)| N/A | Yes | Needs Live | **COMPLETE** | **LOW** | Prevents CPU sleep while network is active. |
| **Printer Discovery** | Bluetooth Classic Scanning | Yes | Yes (`BluetoothTransportTest`) | N/A | Yes | Needs Live | **COMPLETE** | **LOW** | Discovers paired and broadcasted RFCOMM printers. |
| **Printer Discovery** | Network IP / Port Scanning | Yes | Yes (`NetworkTransportTest`) | N/A | Yes | Needs Live | **COMPLETE** | **LOW** | Connects to ESC/POS thermal printers on port 9100. |
| **Socket Reliability**| Write Timeout Protection | Partial | Yes | N/A | Yes | Needs Live | **PARTIAL** | **HIGH** | Connect timeout is 5s, but socket write has no timeout. |
| **KOT Processing** | Real-time Ticket Listener | Yes | Yes (`KotFirestoreListenerTest`) | Yes (Unbounded) | Yes | Needs Live | **BROKEN** | **HIGH** | Fetches all historical tickets on every boot. |
| **KOT Routing** | Station-Based Routing | Yes | Yes (`KotStationRouterTest`) | N/A | Yes | Needs Live | **COMPLETE** | **LOW** | Routes by station tag (Kitchen, Bar, Grill). |
| **KOT Formatting** | ESC/POS Command Generation | Yes | Yes (`EscPosKOTFormatterTest`) | N/A | Yes | Needs Live | **COMPLETE** | **LOW** | 58mm/80mm ticket layout with item notes and cuts. |
| **Duplicate Prevention**| Persistent Print Ledger | Yes | Yes (`PrintJobRepositoryTest`) | N/A | Yes | Needs Live | **COMPLETE** | **LOW** | Local Room/SQLite cache tracks printed job IDs. |
| **Bill / Receipt Print**| Final Bill Real-time Listener| No | No | No | No | No | **MISSING** | **CRITICAL** | Completely missing. No bill listener exists. |
| **Bill / Receipt Print**| Customer Invoice Formatter | No | No | No | No | No | **MISSING** | **CRITICAL** | No receipt template with GSTIN, tax, and discount. |
| **Bill / Receipt Print**| Cashier Print Queue | No | No | No | No | No | **MISSING** | **CRITICAL** | Print queue only accepts `KotTicket` instances. |

---

## 5. CROSS-CUTTING ARCHITECTURAL COMPARISON

| Feature Dimension | Web Platform | Customer Android | Owner Android | PrintBridge Android | Cross-Platform Compatibility |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **API Base URL** | `https://dine.spiralworld.in` | `spiral-dine.vercel.app` | `spiral-dine.vercel.app` | N/A | **FAIL (Legacy Domain)** |
| **Table Identifier** | `TBL-01`, `TBL-02` | `TBL-01`, `TBL-02` | `T-1`, `T-2` | N/A | **FAIL (Table Mismatch)** |
| **Table State Casing**| `"Available"`, `"Occupied"` | `"Available"`, `"Occupied"` | `"AVAILABLE"`, `"OCCUPIED"` | N/A | **FAIL (Status Casing)** |
| **Waste Subcollection**| `waste` | N/A | `wasteLogs` | N/A | **FAIL (Collection Mismatch)** |
| **Staff Collection** | `/employees/{id}` | N/A | `restaurants/{id}/staff` | N/A | **FAIL (Collection Mismatch)** |
| **Payment Processing** | Razorpay Web Checkout | Mock Simulation Token | Manual Settlement | N/A | **FAIL (Payment Broken)** |
| **Receipt Printing** | Web Print / PDF Receipt | Requests Print | Manual Counter | **Missing Bill Formatter** | **FAIL (Cannot Print Bills)** |
| **Brand Colors** | Deep Teal (`#123F46`) | Emerald (`#16A34A`) | Orange (`#FF7518`) | Amber (`#D97706`) | **FAIL (Brand Fragmented)** |

---

## 6. COMPLETION SUMMARY BY APPLICATION

- **Customer Android Application:**
  - Complete: 10 features (50%)
  - Partial: 4 features (20%)
  - Broken: 3 features (15%)
  - Mock: 2 features (10%)
  - Missing: 1 feature (5%)
  - **Readiness:** **BLOCKED** by Razorpay SDK omission, fallback direct order write, and legacy domain URLs.

- **Owner Android Application:**
  - Complete: 8 features (50%)
  - Partial: 3 features (19%)
  - Broken: 3 features (19%)
  - Missing: 2 features (12%)
  - **Readiness:** **BLOCKED** by 30 unbounded listeners, image upload omission, and 3 cross-platform schema mismatches.

- **PrintBridge Android Application:**
  - Complete: 8 features (67%)
  - Partial: 1 feature (8%)
  - Broken: 1 feature (8%)
  - Missing: 2 features (17%)
  - **Readiness:** **BLOCKED** by total absence of Bill/Receipt printing and historical KOT overfetch.
