# SPIRALDINE WAITER — PHASE 0.5: BILLING & PAYMENT SYSTEMS AUDIT
## Exhaustive Trace of Financial Pipelines, Gateway Integrations, Settlements & Deficit Remediation

- **Project:** SpiralDine Multi-Tenant Restaurant SaaS Platform
- **Component:** Native Android Waiter Module (`:waiter`)
- **Scope:** Bill generation, Cash, Card, UPI, Gateway integrations, Verification, Split billing, Taxes, Refunds
- **Audit Date:** November 2026
- **Status:** Phase 0.5 Architectural Verification Complete — Implementation Gate Closed

---

## 1. Executive Summary

This audit performs an exhaustive, source-code-level verification of all financial, billing, and payment mechanisms across the SpiralDine platform. We inspected serverless payment endpoints (`api/payments/`), server-side billing routines (`api/_lib/payments/`), client-side billing services (`src/shared/services/billingService.ts`), and UI settlement pages (`WaiterBillingPage.tsx`, `CanonicalBillModal.tsx`).

### Critical Audit Findings & Realities:
1. **Cashfree Integration Reality:** **Zero implementation exists.** A search across all backend endpoints and client libraries returned zero occurrences of Cashfree SDKs, credentials, or webhooks. Only **Razorpay** is implemented.
2. **Cash & Handheld EDC Card Settlements are Client-Side:** Currently, tableside cash collection and handheld card payments execute via direct client-side Firestore writes (`billingService.settleBillPayment`), bypassing serverless backend validation.
3. **Razorpay Online Verification is Robust:** `/api/payments/create-order` and `/api/payments/verify` implement strict Admin SDK authentication, HMAC SHA-256 signature verification, idempotency locks (`paymentStatus === 'paid'`), and atomic transaction settlement.
4. **Refunds are Non-Existent:** There is **no refund API, no refund webhook, and no ledger mechanism** anywhere in the platform.
5. **Split Billing is Fragile & Client-Side Only:** No sub-invoice or split-ledger document schema exists in Firestore.

---

## 2. Exhaustive Payment Operations Trace

### 2.1 Bill Generation & Retrieval
- **Actual Implementation:** `src/shared/services/billingService.ts#L83-L220` (`getOrCreateCanonicalBill`, `getConsolidatedSessionOrder`) and server-side fallback in `api/payments/create-order.ts#L68-L137`.
- **Backend Endpoint:** None for raw generation; performed dynamically by client or automatically when invoking `/api/payments/create-order`.
- **Firestore Documents:** `/restaurants/{tenantId}/bills/BILL-{orderId}`.
- **Authentication & Authorization:** Requires authenticated staff (`isTenantStaff`) or customer dining session token.
- **Transaction Behavior:** Non-transactional in client; single read-then-write via `setDoc(billRef, canonicalBill, { merge: true })`.
- **Idempotency:** High. Deterministic ID `BILL-{orderId}` prevents duplicate bill records for the same order.
- **Consolidation Logic:** Aggregates supplementary orders (`isAdditionalOrder: true`, `sessionId: SES-...`), summing subtotals, tax rates, and discounts.

---

### 2.2 Cash Settlement (Tableside)
- **Actual Implementation:** `src/shared/services/billingService.ts#L499-L625` (`settleBillPayment`).
- **Backend Endpoint:** **None.** (Executes directly from client).
- **Firestore Documents:**
  - Update `/restaurants/{tenantId}/bills/{billId}` (`paymentStatus: 'paid'`, `paymentMethods.cash: total`, `paidAt`).
  - Update `/restaurants/{tenantId}/orders/{orderId}` (`paymentStatus: 'paid'`, `status: 'COMPLETED'`, `paidAt`).
  - Update `/restaurants/{tenantId}/tables/{tableId}` (transitions to `Cleaning`).
- **Authentication & Authorization:** Client checks `validStaffRoles` (`['owner', 'manager', 'cashier', 'waiter']`). Firestore rules permit write under `isTenantStaff`.
- **Transaction Behavior:** Sequential client updates (`updateDoc(billRef, ...)`, `updateDoc(orderRef, ...)`) **without a multi-document atomic transaction**.
- **Idempotency & Duplicate Protection:** Checks `if (bill.paymentStatus === 'paid') return;`.
- **Failure Recovery:** If the bill update succeeds but the order or table update fails (e.g. tablet disconnects), the database is left in a partially settled state.
- **Remediation for Android:** While acceptable under current Firestore rules with local Room queuing, this **should ideally transition to a dedicated backend endpoint** (`POST /api/billing/settle-cash`) that wraps the updates in `adminDb.runTransaction`.

---

### 2.3 Handheld EDC Card Settlement
- **Actual Implementation:** Identical to Cash settlement (`billingService.ts#L499-L625`) with `method: 'card'` and a manual `transactionRef` entered by the waiter.
- **Backend Endpoint:** None.
- **Hardware Integration:** Manual entry; the waiter executes the transaction on a separate physical bank EDC terminal (e.g. Pine Labs, Mosambee) and inputs the authorization code into SpiralDine.

---

### 2.4 Dynamic UPI QR Payment
- **Actual Implementation:**
  - **Path A (Manual/Static UPI):** `billingService.ts#L225-L270` (`generateUpiQrUri`). Constructs a standard NPCI URI: `upi://pay?pa={vpa}&pn={restaurant}&am={amount}&tn={billId}`. Rendered as a QR code on the waiter's tablet.
  - **Path B (Gateway Dynamic UPI):** Uses Razorpay's QR or customer self-scan via `/api/payments/create-order`.
- **Backend Verification:**
  - For Path A: Waiter checks payment confirmation on the merchant soundbox/bank app and taps "Confirm Received" (handled as Cash/Manual settlement).
  - For Path B: Gateway triggers `/api/payments/verify`.

---

### 2.5 Razorpay Integration & Verification
- **Verified Source Files:**
  - Factory: `api/_lib/payments/paymentFactory.ts#L25-L53`
  - Provider: `api/_lib/payments/providers/RazorpayProvider.ts`
  - Create Order: `api/payments/create-order.ts#L1-L274`
  - Verify Payment: `api/payments/verify.ts#L1-L274`
- **Backend Endpoints:**
  - `POST /api/payments/create-order`
  - `POST /api/payments/verify`
- **Firestore Documents:**
  - `/restaurants/{tenantId}/paymentAttempts/{providerOrderId}`
  - `/restaurants/{tenantId}/bills/{billId}`
  - `/restaurants/{tenantId}/orders/{orderId}`
- **Authentication & Authorization:** Enforces Bearer token verification + `authorizePaymentActor` (verifies tenant, staff role, or customer session).
- **Transaction & Verification Guarantees:**
  - Cryptographically verifies HMAC SHA-256 signature using `keySecret`.
  - Atomically runs `serverBillingService.settleCanonicalBillInTx` inside a Firestore transaction:
    ```typescript
    // api/_lib/payments/serverBillingService.ts#L60-L120
    tx.update(billRef, { paymentStatus: 'paid', paidAt, transactionRef, ... });
    tx.update(orderRef, { paymentStatus: 'paid', status: 'COMPLETED', ... });
    tx.update(tableRef, { status: 'Cleaning', subStatus: 'cleaning', ... });
    ```
- **Duplicate Payment Protection:** If `billData.paymentStatus === 'paid'`, `/api/payments/verify` immediately returns `{ success: true, alreadySettled: true }` without re-executing settlements.

---

### 2.6 Cashfree Integration Audit
- **Exhaustive Codebase Search:** `Select-String -Path "api/**", "src/**" -Pattern "cashfree"`
- **Result:** **0 matches found.**
- **Architectural Reality:** Cashfree is completely unsupported in the existing codebase. Any UI reference or documentation mentioning Cashfree is aspirational and unimplemented.

---

### 2.7 Discounts, Taxes & Service Charges
- **Price Calculation Rules (`billingService.ts#L170-L208`):**
  - **Discounts:** Subtracted directly from subtotal before tax (`taxableAmount = subtotal - discount`).
  - **Tax (GST):** Configurable tenant percentage (defaults to 8% or 5% CGST+SGST in India). Calculated as `Math.round(taxableAmount * taxRate)`.
  - **Service Charge:** Configurable tenant percentage (defaults to 5%). Calculated as `Math.round(taxableAmount * scRate)`.
  - **Total:** `taxableAmount + tax + serviceCharge + tip + roundOff`.
- **Integrity Requirement:** When creating an order via `POST /api/orders/create`, the backend server recalculates these values from catalog records, ignoring any tampered values submitted by the client.

---

### 2.8 Split Billing & Refunds
- **Split Billing Reality:** Exists only as a preliminary client-side calculation dialog in `WaiterBillingPage.tsx#L400-L450`. No persistent database schema exists for split payments.
- **Refunds Reality:** Non-existent. No endpoints, no webhooks, and no database models exist for processing refunds.

---

## 3. Comprehensive Billing & Payment Operations Matrix

| Operation | Implementation Path | Backend Endpoint | Transaction Safety | Duplicate Protection | Required Action for Android Waiter |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **Bill Retrieval** | `billingService.getOrCreateCanonicalBill` | Fallback in `/api/payments/create-order` | Read-only | High (Deterministic ID) | Observe Room cache + Firestore fallback. |
| **Cash Settlement** | Direct Firestore `updateDoc` | None | Sequential writes (Partial failure risk) | Checks `paymentStatus == 'paid'` | Use strict client transaction in Room/Firestore; enqueue in Action Queue. |
| **Card Settlement** | Direct Firestore `updateDoc` | None | Sequential writes | Checks `paymentStatus == 'paid'` | Record manual EDC reference; enqueue in Action Queue. |
| **UPI Presentation** | Client `generateUpiQrUri` | None (Client NPCI URI) | Presentation only | None (Visual only) | Render native bitmatrix QR on tablet. |
| **Razorpay Verification** | Backend API | `POST /api/payments/verify` | Atomic Firestore Transaction | HMAC SHA-256 + DB lock | Full support via `WaiterApiClient`. |
| **Cashfree** | None | None | None | None | **Mark unsupported & exclude.** |
| **Split Billing** | None | None | None | None | **Mark unsupported & exclude from P0/P1.** |
| **Refunds** | None | None | None | None | **Mark unsupported & exclude from P0/P1.** |

---

## 4. Payment Safety Invariant for Offline Handling

> [!CAUTION]
> **CRITICAL PAYMENT QUEUE INVARIANT:**
> Under no circumstances may payment operations (Cash settlement, Card settlement, or Gateway verification) be automatically replayed by a background worker if a network timeout occurs without explicit idempotency confirmation. Automatic replay of financial settlements risks double-recording ledger entries or corrupting end-of-day cash drawer reconciliation.
