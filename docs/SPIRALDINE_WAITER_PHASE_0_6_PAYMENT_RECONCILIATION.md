# SPIRALDINE WAITER — PHASE 0.6: PAYMENT RECONCILIATION & SETTLEMENT CONTRACT
## 5-State Action Lifecycle, Recovery Protocols & Double-Charge Prevention Invariants

- **Project:** SpiralDine Multi-Tenant Restaurant SaaS Platform
- **Component:** Native Android Waiter Module (`:waiter`)
- **Scope:** Tableside settlements, Razorpay verification, payment failure recovery, authoritative lookups
- **Audit Date:** November 2026
- **Status:** Phase 0.6 Architectural Verification Complete — Implementation Gate Closed

---

## 1. Executive Summary

Financial settlements in a busy restaurant environment require absolute determinism. Network timeouts, battery failures, and customer connectivity drops must never result in duplicate credit card charges, erroneous cash ledger double-entries, or unreleased dining tables.

This document defines the authoritative payment lifecycle, five operational action states, edge-case recovery protocols, and authoritative lookup mechanisms for the native Android Waiter app.

---

## 2. Five-Stage Payment Action State Model

> [!NOTE]
> **ACTION STATES VS PERSISTED DATABASE FIELDS:**
> The five states below represent **transient mobile UI and action lifecycle states** in the Android application. 
> The persisted database fields in Cloud Firestore remain strictly canonical: `orders[].paymentStatus` and `bills[].paymentStatus` (`'pending'`, `'paid'`, `'refunded'`, `'failed'`).

```mermaid
stateDiagram-v2
    [*] --> NOT_SUBMITTED: Bill Generated & Presented
    NOT_SUBMITTED --> SUBMITTED: Server Taps "Confirm Cash / Verify UPI"
    SUBMITTED --> CONFIRMED: Server / DB Confirms Settle (200 OK)
    SUBMITTED --> UNKNOWN: Network Timeout / Process Death / Loss of Response
    SUBMITTED --> FAILED: Explicit Gateway Decline / Invalid Amount
    UNKNOWN --> AuthoritativeLookup: Staff Taps [Check Payment Status] / On App Relaunch
    AuthoritativeLookup --> CONFIRMED: bills/{id} is "paid"
    AuthoritativeLookup --> NOT_SUBMITTED: bills/{id} is "pending" (Safe to re-tender)
    AuthoritativeLookup --> FAILED: Attempt marked "failed"
    CONFIRMED --> [*]: Table moves to Cleaning
    FAILED --> NOT_SUBMITTED: Server Changes Tender Mode
```

### Action State Definitions:
1. **`NOT_SUBMITTED`:** Bill is displayed on handheld screen; payment method selected (Cash, Card, UPI); no financial transaction has been dispatched.
2. **`SUBMITTED`:** Waiter confirmed receipt or dispatched verification; network request is in-flight; in-flight UI lock prevents double tapping.
3. **`UNKNOWN`:** Network timeout occurred before response arrived, or app process died while waiting. Transaction status is unresolved.
4. **`CONFIRMED`:** Authoritative confirmation received; `bills/BILL-{orderId}` is verified `paid`; table moves to `Cleaning`.
5. **`FAILED`:** Explicit decline from payment gateway or authorization failure.

---

## 3. Detailed Failure Recovery Scenarios

### Scenario 1: Payment Request Never Reached the Server
- **Failure:** Handheld loses Wi-Fi connection as the waiter taps "Confirm Cash". The HTTP/Firestore write never leaves the device.
- **Authoritative Database State:** `bills/BILL-{orderId}.paymentStatus == 'pending'`.
- **Recovery:**
  1. The app moves from `SUBMITTED` to `UNKNOWN` on timeout.
  2. The app performs an **Authoritative Lookup** on `bills/BILL-{orderId}`.
  3. Reading `paymentStatus == 'pending'`, the app reverts to `NOT_SUBMITTED`.
  4. The waiter is informed: *"Connection timed out. Payment was not recorded. Tap below to re-submit."*

---

### Scenario 2: Server Processed Payment but Response Was Lost
- **Failure:** The server receives the settlement, updates the bill to `paid`, updates the order to `COMPLETED`, but the handheld's Wi-Fi drops before the `200 OK` response arrives.
- **Authoritative Database State:** `bills/BILL-{orderId}.paymentStatus == 'paid'`.
- **Recovery:**
  1. Handheld enters `UNKNOWN` state.
  2. Background auto-retry is **BLOCKED**.
  3. Upon reconnection or staff tap on **[Check Payment Status]**, the app performs an Authoritative Lookup.
  4. The query discovers `paymentStatus == 'paid'`.
  5. The app transitions directly from `UNKNOWN` to `CONFIRMED`!
  6. **Zero duplicate payment recorded.**

---

### Scenario 3: Razorpay Confirms Payment on Customer Phone but App Disconnects
- **Failure:** Customer pays via Razorpay QR on their own phone; Razorpay webhook or customer verify completes settlement in Firestore, but the waiter's tablet was asleep.
- **Authoritative Database State:** `bills/BILL-{orderId}.paymentStatus == 'paid'`.
- **Recovery:**
  1. The real-time Firestore listener on `bills/BILL-{orderId}` receives the remote update when the tablet wakes up.
  2. The local Room cache updates immediately.
  3. The bill card updates to green: *"Paid Online via Razorpay ₹1,450.00"*.
  4. The waiter is spared from awkwardly asking the customer to pay again.

---

### Scenario 4: App Restarts While Payment Status is Unknown
- **Failure:** The waiter tablet runs out of battery or Android terminates the process while a settlement is in-flight.
- **Recovery:**
  1. On app relaunch, `WaiterActionQueueManager` inspects Room table `pending_waiter_actions`.
  2. If an action of type `PAYMENT_SETTLE` is found:
     - It is **NEVER automatically re-sent**.
     - It is flagged with status `UNKNOWN`.
     - The Table Card displays an amber banner: *"Table 4: Payment Unconfirmed [Check Status]"*.
     - Tapping the banner triggers the Authoritative Lookup.

---

### Scenario 5: Waiter Attempts to Submit the Same Settlement Twice
- **Failure:** An impatient server taps "Confirm Cash" multiple times rapidly.
- **Recovery:**
  1. **UI Debounce:** The "Confirm" button disables immediately upon the first tap.
  2. **Idempotency Guard:** If a duplicate write reaches the server or Firestore:
     - In `api/payments/verify.ts#L156`: `if (billData.paymentStatus === 'paid') return res.status(200).json({ success: true, alreadySettled: true });`
     - In client `billingService.ts#L559`: `if (bill.paymentStatus === 'paid') return { bill, invoiceNumber };`
  3. The second attempt is safely rejected as a no-op without creating a second payment record.

---

## 4. Authoritative Payment-Status Lookup Specification

### Is a New Payment-Status Backend Endpoint Needed?
- **Analysis:**
  - `firestore.rules#L542` and `L558` grant `isTenantStaff(tenantId)` direct read access to `/restaurants/{tenantId}/bills/{billId}` and `/restaurants/{tenantId}/orders/{orderId}`.
  - The client can fetch the authoritative document directly via the Firebase Firestore SDK:
    ```kotlin
    val billSnap = firestore.collection("restaurants")
        .document(tenantId)
        .collection("bills")
        .document("BILL-$orderId")
        .get()
        .await()
    ```
- **Conclusion:** **No new backend endpoint is required for lookup.** The existing Firestore security rules provide authorized, real-time read access to the authoritative bill document.

---

## 5. Summary & Hard Constraints for Android Waiter

1. **Blind Retries are Strictly Prohibited:** No financial settlement action may be auto-replayed by background workers.
2. **Reconciliation First:** Whenever an action is in the `UNKNOWN` state, the client must perform an Authoritative Lookup on `bills/BILL-{orderId}` before allowing any further financial actions on that table.
3. **Deterministic Canonical ID:** All bill queries use `BILL-{orderId}` to prevent ID desynchronization.
