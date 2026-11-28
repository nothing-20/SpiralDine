# SPIRALDINE WAITER — PHASE 0.8
# RAZORPAY PAYMENT RECONCILIATION & RECOVERY GATE REPORT

**Project:** SpiralDine Multi-Tenant Restaurant SaaS  
**Component:** Native Android Waiter Module (`:waiter`)  
**Package:** `com.spiraldine.waiter`  
**Reference Document:** `docs/SPIRALDINE_WAITER_PHASE_0_8_PAYMENT_GATE.md`  
**Audit Date:** 2026-11-19  
**Status:** COMPLETE & AUTHORITATIVE

---

## 1. EXECUTIVE STATEMENT & METHODOLOGY

An independent, line-by-line inspection of payment endpoints, server billing transactions, and reconciliation workflows was conducted across:
- [api/payments/create-order.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/payments/create-order.ts)
- [api/payments/verify.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/payments/verify.ts)
- [api/payments/razorpay/webhook.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/payments/razorpay/webhook.ts)
- [api/_lib/payments/serverBillingService.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/payments/serverBillingService.ts)
- [firestore.rules#L651-L685](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/firestore.rules#L651-L685)

### Core Financial Principle:
**A Firestore bill status of `pending` does NOT prove that no payment is in progress.**
If a customer scanned a dynamic UPI QR code on the waiter's tablet and their banking app is processing the debit, the Firestore document remains `pending` until Razorpay issues a webhook or verification completes. The client must never blindly re-attempt or regenerate a payment order during this window.

---

## 2. DETAILED 11-POINT VERIFICATION (AUDIT 3)

### 2.1 Unique Server-Recognized Attempt ID
- **Source Reference:** [api/payments/create-order.ts#L215-L225](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/payments/create-order.ts#L215-L225)
- **Implementation:**
  ```typescript
  const attemptId = orderResult.providerOrderId; // e.g. "order_M123456789"
  const attemptRef = adminDb.collection('restaurants').doc(tenantId).collection('paymentAttempts').doc(attemptId);
  ```
- **Finding:** Every payment attempt is tracked in `/paymentAttempts/{providerOrderId}` bound to `tenantId`, `branchId`, `orderId`, `billId`, and `amount`.
- **Verdict:** **VERIFIED**.

### 2.2 Whether Duplicate `create-order` Requests Are Idempotent
- **Source Reference:** [api/payments/create-order.ts#L180-L215](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/payments/create-order.ts#L180-L215)
- **Finding:** If `billData.paymentStatus === 'paid'`, the endpoint returns HTTP 400 `alreadyPaid`. **However, if the bill is pending, calling `POST /api/payments/create-order` multiple times invokes `provider.createPaymentOrder()` each time**, generating multiple distinct Razorpay orders on Razorpay's infrastructure.
- **Architectural Caveat:** `create-order` is **NOT idempotent at the gateway level**. The Android client must disable the "Generate QR" button and prevent duplicate submission while a request is in flight.
- **Verdict:** **VERIFIED WITH GATEWAY LIMITATION**.

### 2.3 Whether Duplicate Payment Verification Is Safe
- **Source Reference:** [api/_lib/payments/serverBillingService.ts#L78-L98](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/payments/serverBillingService.ts#L78-L98)
- **Finding:** In `serverBillingService.settleVerifiedPayment`, an atomic Firestore transaction (`adminDb.runTransaction`) reads:
  1. `billRef`: If `bill.paymentStatus === 'paid'`, immediately returns `{ alreadySettled: true }`.
  2. `txLedgerRef` (`TXN-${cleanBillId}`): If ledger exists, returns `{ alreadySettled: true }`.
- **Verdict:** **VERIFIED SAFE & IDEMPOTENT**.

### 2.4 Whether Duplicate Webhook Delivery Is Safe
- **Source Reference:** [api/payments/razorpay/webhook.ts#L180-L200](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/payments/razorpay/webhook.ts#L180-L200)
- **Finding:** The webhook calls `serverBillingService.settleVerifiedPayment`. Duplicate webhook deliveries hit the exact same transactional guard and return HTTP 200 without creating duplicate ledger records.
- **Verdict:** **VERIFIED SAFE**.

### 2.5 Whether Different Payment IDs Can Settle the Same Bill
- **Finding:** Because `serverBillingService.settleVerifiedPayment` uses a deterministic transaction document ID `TXN-${cleanBillId}`, the first successful verification wins the transaction. If a second, distinct payment ID attempts verification for the same bill, it reads `bill.paymentStatus === 'paid'` and aborts without modifying financials.
- **Verdict:** **VERIFIED SAFE AGAINST DOUBLE-SETTLEMENT**.

### 2.6 Whether Bill, Order, and Payment Ledger Updates Are Atomic
- **Source Reference:** [api/_lib/payments/serverBillingService.ts#L125-L215](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/payments/serverBillingService.ts#L125-L215)
- **Finding:**
  - `tx.update(billRef, { paymentStatus: 'paid', ... })`
  - `tx.update(orderRef, { paymentStatus: 'paid', status: 'COMPLETED', ... })`
  - `tx.set(txLedgerRef, { id: txDocId, ... })`
  - `tx.update(tableRef, { status: 'cleaning', ... })`
  - `tx.update(attemptRef, { status: 'SUCCESS', ... })`
  All occur inside a single `adminDb.runTransaction`.
- **Verdict:** **VERIFIED FULLY ATOMIC**.

### 2.7 Whether DiningSession Is Also Updated Atomically
- **Source Reference:** [api/_lib/payments/serverBillingService.ts#L100-L115](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/payments/serverBillingService.ts#L100-L115)
- **Finding:** `resolvedSessionId` is used to query `siblingOrderDocs`. **The `diningSessions/{sessionId}` document ITSELF is NOT updated inside the atomic transaction.**
- **Architectural Implication:** DiningSession status transitions must be handled separately or reconciled post-settlement.
- **Verdict:** **NOT ATOMICALLY UPDATED IN TRANSACTION**.

### 2.8 How `payment.failed` Events Are Handled
- **Source Reference:** [api/payments/razorpay/webhook.ts#L145-L165](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/payments/razorpay/webhook.ts#L145-L165)
- **Finding:** On `payment.failed`, the webhook updates `/paymentAttempts/{providerOrderId}` setting `status: 'FAILED'` and logging `failureReason`. The Bill document remains in `paymentStatus: 'pending'`, enabling the customer/waiter to generate a new payment attempt.
- **Verdict:** **VERIFIED SAFE**.

### 2.9 How Indefinitely Pending Payments Are Reconciled
- If a customer completes UPI authorization but the client network drops, the backend Razorpay webhook settles the bill asynchronously in Firestore. The Android client observes this via its Firestore snapshot listener on the Bill document, transitioning to `SETTLED`.

### 2.10 Distinguishing Failed vs. Unknown Payment Outcomes
- **Terminal Failure:** Explicit HTTP 400 from `/api/payments/verify` (signature mismatch) or webhook marking attempt `FAILED`.
- **Unknown Outcome:** Network timeout (`SocketTimeoutException`, HTTP 504) while calling `/api/payments/verify`.
- **Rule:** On unknown outcome, the app **MUST NOT** retry payment. It transitions to `PAYMENT_PENDING_RECONCILIATION` and polls the Bill document.

### 2.11 Whether Existing Firestore Rules Allow Safe Branch-Scoped Bill Reads
- **Source Reference:** [firestore.rules#L653-L657](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/firestore.rules#L653-L657)
- **Finding:** Direct Firestore reads on `/bills/{billId}` have **ZERO `isBranchAllowed` checks**. Any staff member in Tenant A can read bills across all branches.
- **Verdict:** Direct Firestore bill reads are **NOT BRANCH-ISOLATED AT THE RULES LAYER**.

---

## 3. EXACT CLIENT PAYMENT RECOVERY STATE MACHINE

```mermaid
stateDiagram-v2
    [*] --> BILL_VIEW: Waiter opens table bill
    BILL_VIEW --> QR_GENERATING: Tap 'Pay via UPI QR'
    QR_GENERATING --> QR_DISPLAYED: /api/payments/create-order returns orderId & QR
    QR_GENERATING --> BILL_VIEW: Server returns error (can retry)
    
    QR_DISPLAYED --> VERIFYING: Diner confirms payment on device
    QR_DISPLAYED --> RECONCILING: 3 minutes elapsed / Diner app states debited
    
    VERIFYING --> SETTLED: /api/payments/verify returns HTTP 200
    VERIFYING --> VERIFY_FAILED: Signature invalid (HTTP 400)
    VERIFYING --> RECONCILING: SocketTimeoutException / Network Drop
    
    RECONCILING --> SETTLED: Bill listener observes paymentStatus == 'paid'
    RECONCILING --> ATTEMPT_FAILED: Attempt listener observes status == 'FAILED'
    RECONCILING --> RECONCILING: Polling active (up to 5 min)
    RECONCILING --> ESCALATE_TO_POS: Timeout > 5 min without resolution
    
    ATTEMPT_FAILED --> BILL_VIEW: Fresh attempt allowed
    VERIFY_FAILED --> BILL_VIEW: Fresh attempt allowed
    SETTLED --> [*]: Table transitions to Cleaning
```

---

## 4. PHASE 1 IMPLEMENTATION GATE

- **All payment operations are EXCLUDED from Phase 1.**
- In Phase 1, no payment buttons, QR generators, or settlement APIs will be built.
- In Phase 2/3 (when payments are introduced), the above recovery state machine must be strictly implemented in Compose ViewModels.
