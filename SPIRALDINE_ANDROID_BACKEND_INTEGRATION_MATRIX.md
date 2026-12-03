# SPIRALDINE ANDROID BACKEND INTEGRATION MATRIX

**Document Version:** 1.0.0  
**Audit Date:** November 17, 2026  
**Auditor Roles:** Senior Backend Architect, Firebase Security Engineer, Mobile Integration Lead  
**Target Environments:**  
- Production Firebase: `spiral-restaurant-saas-v1` (Region: `asia-south1`)  
- Production Domain: `https://dine.spiralworld.in`  
- Legacy Staging Domain (in code): `https://spiral-dine.vercel.app`  

---

## 1. BACKEND REST API ENDPOINTS AUDIT

This section maps every HTTP/REST network invocation made by the Android applications to backend serverless functions.

| Application | Caller Class & Location | Endpoint URL | Method | Auth / Headers | Payload Schema | Expected Response | Error & Retry Handling | Risk & Compliance Assessment |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **Customer** | `OrderRepository.kt:98-145` | `https://spiral-dine.vercel.app/api/orders/create` | `POST` | `Bearer <FirebaseIdToken>`, `Content-Type: application/json` | `{ "restaurantId": String, "tableId": String, "items": List<OrderItem>, "specialInstructions": String?, "customerPhone": String?, "diningSessionId": String? }` | `{ "success": true, "orderId": String, "total": Number, "estimatedPrepTime": Number }` | Catches `Exception`; on failure, executes `submitDirectFirestoreOrder` fallback. | **CRITICAL:** 1) Uses legacy domain `spiral-dine.vercel.app`. 2) Insecure fallback writes directly to Firestore without server validation. |
| **Customer** | `PaymentRepository.kt:40-75` | `https://spiral-dine.vercel.app/api/payments/create-order` | `POST` | `Bearer <FirebaseIdToken>`, `Content-Type: application/json` | `{ "restaurantId": String, "orderId": String, "amount": Int (paise), "currency": "INR" }` | `{ "success": true, "razorpayOrderId": String, "amount": Int, "currency": "INR", "keyId": String }` | Catches `HttpException`, returns `Result.failure`. No retry mechanism. | **HIGH:** Uses legacy domain. Hardcodes `amount` as cents/paise; requires exact synchronization with backend currency units. |
| **Customer** | `PaymentRepository.kt:76-115`| `https://spiral-dine.vercel.app/api/payments/verify` | `POST` | `Bearer <FirebaseIdToken>`, `Content-Type: application/json` | `{ "razorpayOrderId": String, "razorpayPaymentId": String, "razorpaySignature": String, "restaurantId": String, "orderId": String }` | `{ "success": true, "verified": Boolean, "status": "PAID" }` | Catches `Exception`, returns `Result.failure`. | **CRITICAL:** Customer UI submits mock token `sig_verified_mock_token`. Production backend fails HMAC verification (400). |
| **Owner** | `OwnerRepository.kt:2012-2035`| `https://spiral-dine.vercel.app/api/send-staff-invitation` | `POST` | `Bearer <FirebaseIdToken>`, `Content-Type: application/json` | `{ "restaurantId": String, "email": String, "role": String, "invitedBy": String }` | `{ "success": true, "invitationId": String }` | Catches `Exception`, sets local error state. | **HIGH:** Uses legacy domain `spiral-dine.vercel.app`. Endpoint must strictly enforce P0-04 invitation token security rules. |

---

## 2. FIRESTORE DATABASE ACCESS MATRIX

This section details every Firestore document path, query constraint, operation type, and listener lifecycle across all three Android modules.

### 2.1 Customer Android Application (`android/customer`)

| Path / Collection | Operation | Query Constraints / Bounds | Calling Class & Location | Listener Lifecycle & Scope | Security Rule Compatibility |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `/restaurants` | `get()` | `.whereEqualTo("status", "ACTIVE").limit(50)` | `CustomerRepository.kt:45` | One-shot coroutine | Compatible with public read rules. |
| `/restaurants/{id}` | `get()` / `listen` | Single document snapshot | `CustomerRepository.kt:82` | Bound to `ViewModel` `viewModelScope` | Compatible with public read rules. |
| `/restaurants/{id}/menu` | `listen` | Single subcollection, no limits | `CustomerRepository.kt:120` | Cancelled on screen navigation | Compatible with public read rules. |
| `/restaurants/{id}/tables/{tableId}` | `listen` | Single document snapshot | `CustomerRepository.kt:185` | Cancelled on checkout | Compatible with public read rules. |
| `/restaurants/{id}/diningSessions/{sessionId}` | `listen` | Single document snapshot | `DiningSessionTracker.kt:65`| Active during dining lifecycle | Compatible with customer session rules. |
| `/restaurants/{id}/orders/{orderId}` | `set()` | **Direct write (Fallback path)** | `OrderRepository.kt:181` | One-shot write | **CRITICAL DEFECT:** Violates upcoming P0-B rule (direct writes forbidden). |
| `/customers/{uid}` | `get()` / `set()` | Single document snapshot | `CustomerAuthRepository.kt:55`| User session bound | Compatible with customer self-service rules. |
| `/customers/{uid}/orders` | `listen` | `.orderBy("createdAt", Query.Direction.DESCENDING).limit(20)` | `CustomerRepository.kt:240` | `viewModelScope` bound | Compatible with customer data access rules. |

---

### 2.2 Owner Android Application (`android/owner`)

The Owner application sets up **33 snapshot listeners**. The table below catalogs the critical unbounded query hazards:

| Path / Subcollection | Operation | Query Filter in Code | Recommended Bounded Query | Calling Class & Location | Memory & Read Spike Risk |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `restaurants/{id}/orders` | `listen` | **None (Unbounded)** | `.whereGreaterThanOrEqualTo("createdAt", startOfShift).limit(100)` | `OwnerRepository.kt:312` | **HIGH:** Streams every historical order ever placed. |
| `restaurants/{id}/kitchenTickets` | `listen` | **None (Unbounded)** | `.whereEqualTo("status", "pending")` | `OwnerRepository.kt:450` | **HIGH:** Streams all historical KOTs. |
| `restaurants/{id}/alerts` | `listen` | **None (Unbounded)** | `.whereEqualTo("resolved", false).limit(50)` | `OwnerRepository.kt:520` | **HIGH:** Streams all resolved and historical alerts. |
| `restaurants/{id}/shifts` | `listen` | **None (Unbounded)** | `.whereGreaterThanOrEqualTo("shiftDate", today)` | `OwnerRepository.kt:610` | **HIGH:** Streams all past shifts across all employees. |
| `restaurants/{id}/customerFeedback`| `listen` | **None (Unbounded)** | `.orderBy("createdAt", DESCENDING).limit(50)` | `OwnerRepository.kt:680` | **HIGH:** Streams all customer reviews and ratings. |
| `restaurants/{id}/auditLogs` | `listen` | **None (Unbounded)** | `.orderBy("timestamp", DESCENDING).limit(100)` | `OwnerRepository.kt:850` | **HIGH:** Streams entire audit trail. |
| `restaurants/{id}/staff` | `listen` | **None (Mismatched Schema)**| Root `/employees` with `whereEqualTo("restaurantId", id)` | `OwnerRepository.kt:738` | **HIGH:** Reads wrong collection (`staff` instead of `/employees`). |
| `restaurants/{id}/wasteLogs` | `listen` | **None (Mismatched Schema)**| Subcollection `waste` with date bound | `OwnerRepository.kt:921` | **HIGH:** Reads wrong collection (`wasteLogs` instead of `waste`). |
| `restaurants/{id}/inventory` | `listen` | None | `.limit(200)` | `OwnerRepository.kt:1015` | **MEDIUM:** Streams full inventory catalog. |
| `restaurants/{id}/tables` | `listen` | None | Expected behavior for current floorplan | `OwnerRepository.kt:1120` | **LOW:** Number of tables is naturally bounded (<100). |
| `restaurants/{id}/menu` | `listen` | None | Expected behavior for menu management | `OwnerRepository.kt:1240` | **LOW:** Menu items naturally bounded (<500). |

---

### 2.3 PrintBridge Android Application (`android/app`)

| Path / Collection | Operation | Query Filter in Current Code | Required Hardened Query | Calling Class & Location | Severity & Defect Description |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `restaurants/{id}/kitchenTickets` | `listen` | **None (Unbounded)** | `.whereEqualTo("printStatus", "pending").whereGreaterThanOrEqualTo("createdAt", startOfToday)` | `KotFirestoreListener.kt:61-68` | **HIGH:** Downloads every past KOT on every boot. Must add `whereEqualTo("printStatus", "pending")`. |
| `restaurants/{id}/bills` | **None** | **Missing Feature** | `.whereEqualTo("printStatus", "pending")` | *Missing Class* | **CRITICAL:** No listener exists for guest checks or customer tax invoices. |

---

## 3. CROSS-PLATFORM SCHEMA MISMATCH MAPPING

| Dimension | Web App & Serverless API | Customer Android App | Owner Android App | PrintBridge Android App | Resolution / Harmonization Rule |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **Table ID Convention** | `TBL-01`, `TBL-02` | `TBL-01`, `TBL-02` | `T-1`, `T-2` | Derived from KOT payload | **Harmonize to `TBL-XX`:** Update `OwnerRepository.kt:1957, 2168` to pad digits and prefix with `TBL-`. |
| **Table Status Enum** | `"Available"`, `"Occupied"`, `"Cleaning"`, `"Reserved"` | `"Available"`, `"Occupied"` | `"AVAILABLE"`, `"OCCUPIED"`, `"CLEANING"` | N/A | **Harmonize to Title Case:** Update `OwnerTable.kt` to serialize using Title Case strings to match Web. |
| **Waste Subcollection** | `restaurants/{id}/waste/{wasteId}` | N/A | `restaurants/{id}/wasteLogs/{logId}` | N/A | **Harmonize to `waste`:** Update `OwnerRepository.kt:921, 2524` to point to `waste` subcollection. |
| **Staff Collection** | `/employees/{employeeId}` (`restaurantId` attr) | N/A | `restaurants/{id}/staff/{staffId}` | N/A | **Harmonize to `/employees`:** Refactor Owner App staff management to query `/employees` with `restaurantId`. |
| **Order Status Enum** | `"received"`, `"preparing"`, `"ready"`, `"served"`, `"completed"` | `"received"`, `"preparing"`, `"ready"`, `"served"` | `"PLACED"`, `"IN_KITCHEN"`, `"READY"`, `"SERVED"` | `"pending"`, `"printed"` | **Harmonize to Lowercase:** Ensure all status listeners and writers serialize consistent lowercase tokens. |
| **Payment Status Enum** | `"PAID"`, `"PENDING"`, `"FAILED"`, `"REFUNDED"` | `"PAID"`, `"PENDING"` | `"PAID"`, `"UNPAID"` | N/A | **Harmonize to `"PAID"` / `"PENDING"`:** Align Owner POS settlement with Web billing states. |
| **Currency Representation**| Rupees in DB (`428.00`), Paise in Razorpay (`42800`) | Multiplies by 100 on client | Rupee float | N/A | **Enforce Backend Standard:** Pass rupees as float to `/api/orders/create`; API converts to paise for Razorpay. |
| **Bill / Receipt Entity** | `restaurants/{id}/bills/{billId}` | Reads total from session | Counter checkout | **Missing Completely** | **Implement in PrintBridge:** Add `BillFirestoreListener` and `EscPosReceiptFormatter` for customer bills. |

---

## 4. SECURITY & AUTHENTICATION TOKEN AUDIT

### 4.1 Firebase ID Token Lifecycle
- **Customer App:** Tokens are retrieved via `FirebaseAuth.getInstance().currentUser?.getIdToken(forceRefresh)` prior to dispatching HTTP calls. If the token is expired, `forceRefresh = false` attempts cache refresh.
- **Owner App:** Uses standard Firebase Auth tokens for API invitations.
- **PrintBridge App:** Authenticates using dedicated service credentials (`FirebaseAuthManager.kt`). Uses `signInWithCustomToken` or authorized machine email/password to listen to tenant tickets.

### 4.2 Security Rules Compatibility (P0-A & P0-B Impact)
- Under the recently remediated **P0-A** rules (`firestore.rules`):
  - Owner app access to `restaurants/{id}` is strictly protected by `isTenantOwner(restaurantId)`.
  - Customer app reading active restaurants and menus is permitted under public catalog rules.
  - Staff management via `restaurants/{id}/staff` is currently rejected or orphaned because security rules govern `/employees/{employeeId}`.
- Under upcoming **P0-B** rules:
  - Direct client writes to `restaurants/{id}/orders` will be completely disabled.
  - The Customer App's fallback `submitDirectFirestoreOrder` will immediately fail with `403 PERMISSION_DENIED`.

---

## 5. REVENUE & FINANCIAL IMPACT OF INTEGRATION DEFECTS

1. **Unsettled Transactions from Mock Payments:**
   - Because `PaymentCheckoutModal.kt` emits `sig_verified_mock_token`, restaurants running the Customer Android app cannot collect real customer payments through UPI, Cards, or NetBanking.
2. **Order Loss from Insecure Direct Write Fallback:**
   - When API calls fail, writing orders directly to Firestore produces inconsistent data schemas (missing server timestamps, unverified tax breakdowns, missing KOT routing tags). Kitchen staff never receive KOTs for fallback orders.
3. **Database Billing Runaway:**
   - 30 unbounded listeners in the Owner app reading thousands of past orders on every launch can escalate Firebase billing from cents to hundreds of dollars per busy multi-outlet restaurant.

---

## 6. INTEGRATION REMEDIATION SUMMARY

To achieve reliable, secure backend communication, the following three fixes are mandatory:
1. **Canonical Domain Migration:** Replace all instances of `https://spiral-dine.vercel.app` with `https://dine.spiralworld.in` in `OrderRepository.kt`, `PaymentRepository.kt`, `OwnerRepository.kt`, and `AndroidManifest.xml`.
2. **Schema Harmonization:** Refactor Owner App table creation to `TBL-XX`, waste subcollection to `waste`, staff collection to `/employees`, and table status to title case.
3. **Receipt Printing Extension:** Introduce `restaurants/{tenantId}/bills` real-time listener in PrintBridge with ESC/POS tax invoice formatting.
