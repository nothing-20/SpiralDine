# SPIRALDINE WAITER — PHASE 0.7
# PAYMENT SETTLEMENT SAFETY & RECONCILIATION CONTRACT

**Project:** SpiralDine Multi-Tenant Restaurant SaaS Platform  
**Component:** Native Android Waiter Module (`:waiter`)  
**Package:** `com.spiraldine.waiter`  
**Reference Document:** `docs/SPIRALDINE_WAITER_PHASE_0_7_PAYMENT_CONTRACT.md`  
**Audit Date:** 2026-11-19  
**Status:** COMPLETE & AUTHORITATIVE

---

## 1. EXECUTIVE SUMMARY & AUDIT FINDINGS

An exhaustive audit of the backend payment handlers and frontend billing implementation was conducted across:
- [api/payments/create-order.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/payments/create-order.ts)
- [api/payments/verify.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/payments/verify.ts)
- [api/payments/razorpay/webhook.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/payments/razorpay/webhook.ts)
- [src/shared/services/billingService.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/src/shared/services/billingService.ts)

### Critical Architectural Verdict:
1. **Online Digital Payments (Razorpay QR / Gateway):** **VERIFIED & SECURE**. Razorpay order creation, cryptographic verification (`HMAC SHA256`), and webhook reconciliation are implemented with transaction safety, rate limiting, and duplicate payment protection via `serverBillingService.settleVerifiedPayment`.
2. **Offline / Physical In-Person Settlement (Cash & Card EDC):** **EXCLUDED FROM ANDROID WAITER MVP**. The existing web app performs cash and physical card settlements via direct, non-atomic, client-side Firestore document mutations (`billingService.ts#L499-L625`). There is **NO backend API endpoint** (e.g. `POST /api/billing/settle`) for physical settlements. Because direct client writes lack server-side idempotency, audit signing, and multi-document ACID transactions, in-person cash/card settlement is **STRICTLY EXCLUDED** from the MVP until a dedicated serverless settlement endpoint is implemented and independently tested.
3. **Cashfree Gateway:** **NON-EXISTENT**. No Cashfree code exists anywhere in the repository.

---

## 2. INDIVIDUAL OPERATION SAFETY AUDIT

### 2.1 Razorpay Order Creation
- **Source Reference:** [api/payments/create-order.ts#L40-L120](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/payments/create-order.ts#L40-L120)
- **Implementation:** Resolves canonical bill or order from Firestore Admin SDK. Re-verifies line-item totals and creates a server-authenticated Razorpay order via Razorpay Node SDK. Stores the pending payment attempt in `/restaurants/{tenantId}/bills/{billId}/paymentAttempts/{attemptId}`.
- **Safety Verdict:** **VERIFIED IMPLEMENTED & SAFE**.

### 2.2 Razorpay Payment Verification
- **Source Reference:** [api/payments/verify.ts#L45-L160](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/payments/verify.ts#L45-L160)
- **Implementation:** Validates cryptographic signature:
  `generated_signature = hmac_sha256(order_id + "|" + payment_id, secret)`.
  Upon valid signature, atomically updates Bill, Order, and creates payment ledger record via `serverBillingService.settleVerifiedPayment`.
- **Safety Verdict:** **VERIFIED IMPLEMENTED & SAFE**.

### 2.3 Razorpay Webhook Reconciliation
- **Source Reference:** [api/payments/razorpay/webhook.ts#L40-L180](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/payments/razorpay/webhook.ts#L40-L180)
- **Implementation:** Validates `X-Razorpay-Signature` against `process.env.RAZORPAY_WEBHOOK_SECRET`. Handles `payment.captured` and `order.paid` events. Calls `serverBillingService.settleVerifiedPayment`. Protects against duplicate processing by checking whether the payment is already settled.
- **Safety Verdict:** **VERIFIED IMPLEMENTED & SAFE**.

### 2.4 Cash Settlement
- **Source Reference:** [src/shared/services/billingService.ts#L499-L550](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/src/shared/services/billingService.ts#L499-L550)
- **Implementation:** Web client calls `updateDoc(doc(db, 'restaurants', tenantId, 'bills', billId), { paymentStatus: 'PAID', paymentMethod: 'cash' })` followed by sequential updates to order and table.
- **Flaw:** Zero backend verification; zero server-side audit logs; vulnerable to client crash mid-update leaving partially paid state.
- **Safety Verdict:** **NOT IMPLEMENTED ON BACKEND — EXCLUDED FROM MVP**.

### 2.5 Card / EDC Settlement
- **Source Reference:** [src/shared/services/billingService.ts#L551-L600](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/src/shared/services/billingService.ts#L551-L600)
- **Implementation:** Direct client-side write identical to cash flow.
- **Safety Verdict:** **NOT IMPLEMENTED ON BACKEND — EXCLUDED FROM MVP**.

### 2.6 UPI Manual Confirmation
- **Source Reference:** [src/shared/services/billingService.ts#L601-L625](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/src/shared/services/billingService.ts#L601-L625)
- **Implementation:** Waiter manually inputs a UTR / transaction ID and marks bill as paid via direct client write.
- **Safety Verdict:** **NOT IMPLEMENTED ON BACKEND — EXCLUDED FROM MVP**.

### 2.7 Duplicate Settlement Protection
- **Online (Razorpay):** `serverBillingService.settleVerifiedPayment` checks if `bill.paymentStatus === 'PAID'`. If already paid, it logs an idempotent no-op and returns HTTP 200 without creating duplicate ledger records. **VERIFIED**.
- **Offline (Cash/Card):** None. Sequential client writes can create multiple payment records on network retries.

### 2.8 Payment Status Recovery After Timeout
- If a client times out while awaiting `/api/payments/verify`, the client must NOT re-attempt payment. The native app enters state `PAYMENT_PENDING_RECONCILIATION`, polling the Bill document until Firestore listener reflects webhook settlement or explicit failure.

---

## 3. PAYMENT CAPABILITY MATRIX

| Payment Channel | Backend Endpoint | Server Verification | Idempotency Protection | Audit Ledger | MVP Status |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **Razorpay Dynamic QR** | `POST /api/payments/create-order` | ✅ HMAC SHA256 Signature | ✅ Transactional | ✅ Server Ledger | **APPROVED (P1)** |
| **Razorpay App/Link** | `POST /api/payments/verify` | ✅ Server-to-Server API | ✅ Transactional | ✅ Server Ledger | **APPROVED (P1)** |
| **Razorpay Webhook** | `POST /api/payments/razorpay/webhook` | ✅ Webhook Signature | ✅ Transactional | ✅ Server Ledger | **APPROVED (P1)** |
| **Cash at Table** | ❌ None (Client-side only) | ❌ None | ❌ None | ❌ Incomplete | **EXCLUDED FROM MVP** |
| **Card / EDC Machine**| ❌ None (Client-side only) | ❌ None | ❌ None | ❌ Incomplete | **EXCLUDED FROM MVP** |
| **Manual UPI Ref** | ❌ None (Client-side only) | ❌ None | ❌ None | ❌ Incomplete | **EXCLUDED FROM MVP** |
| **Cashfree** | ❌ None | ❌ None | ❌ None | ❌ None | **DO NOT IMPLEMENT** |

---

## 4. STRICT PAYMENT INVARIANTS & RECOVERY STATE MACHINE

### The 7 Non-Negotiable Financial Invariants:
1. **No Blind Replay:** Never automatically retry an unverified payment attempt. An ambiguous timeout MUST freeze the payment UI.
2. **Unique Attempt Tracking:** Every payment initialization generates a UUID `attemptId` submitted to `/api/payments/create-order`.
3. **No Duplicate Ledgering:** The server rejects double settlement; duplicate webhooks are idempotent.
4. **Authoritative Server Settle:** Only the backend server (`adminDb`) can transition a Bill to `PAID`.
5. **No Premature Release:** A table CANNOT be marked `Available` or released while its `activeOrderId` has `paymentStatus != 'PAID'`.
6. **Immutable Unresolved States:** Unknown outcomes stay in `PAYMENT_VERIFYING` until the server or webhook reconciles them.
7. **Cross-Document Atomic Settle:** Bill, Order, and DiningSession MUST settle together in one database transaction.

### Exact Recovery State Transitions:

```mermaid
stateDiagram-v2
    [*] --> IDLE
    IDLE --> CREATING_ATTEMPT: Waiter triggers Bill Settlement
    CREATING_ATTEMPT --> AWAITING_CUSTOMER_PAYMENT: Server returns QR / Order ID
    CREATING_ATTEMPT --> ERROR_CAN_RETRY: Server rejects (HTTP 4xx/5xx)
    
    AWAITING_CUSTOMER_PAYMENT --> VERIFYING: Customer completes payment on device
    AWAITING_CUSTOMER_PAYMENT --> TIMEOUT_POLLING: Client network drops or timeout occurs
    
    VERIFYING --> SETTLED: /api/payments/verify returns HTTP 200
    VERIFYING --> TIMEOUT_POLLING: Network timeout during verify call
    
    TIMEOUT_POLLING --> SETTLED: Firestore listener observes Webhook settle (status == PAID)
    TIMEOUT_POLLING --> FAILED_RESOLVED: Server/Gateway marks attempt FAILED
    TIMEOUT_POLLING --> MANUAL_INVESTIGATION_REQUIRED: Exceeds 5-minute timeout window
    
    SETTLED --> [*]
    FAILED_RESOLVED --> IDLE: Waiter may generate a fresh attempt
    MANUAL_INVESTIGATION_REQUIRED --> [*]: Locked for Manager/Admin review
```

---

## 5. SPECIFICATION FOR REQUIRED CASH/CARD BACKEND ENDPOINT (POST-MVP)

Before Cash or Card settlements can ever be authorized in the Android Waiter App, the backend must deploy:
- **Endpoint:** `POST /api/billing/settle`
- **Headers:** `Authorization: Bearer <token>`
- **Payload:**
  ```json
  {
    "tenantId": "rest_123",
    "branchId": "branch_main",
    "billId": "BILL-ORD-123",
    "orderId": "ORD-123",
    "paymentMethod": "CASH",
    "settlementAmount": 1250,
    "receivedAmount": 1500,
    "changeReturned": 250,
    "idempotencyKey": "UUID-v4-ATTEMPT-1",
    "tableId": "table_4"
  }
  ```
- **Server Guarantees:** Atomic transaction across `/bills/{billId}`, `/orders/{orderId}`, `/tables/{tableId}`, and `/payments/{paymentId}`. Checks that user has staff role and is assigned to the matching `branchId`.

Until `POST /api/billing/settle` is deployed and verified, the Android Waiter App will **ONLY display bill totals and generate Razorpay QR codes** for diner self-settlement. Cash collection remains restricted to the Web POS.
