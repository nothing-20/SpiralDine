# SPIRALDINE WAITER — PHASE 0.8
# ORDER IDEMPOTENCY & CONCURRENCY AUDIT GATE REPORT

**Project:** SpiralDine Multi-Tenant Restaurant SaaS  
**Component:** Native Android Waiter Module (`:waiter`)  
**Package:** `com.spiraldine.waiter`  
**Reference Document:** `docs/SPIRALDINE_WAITER_PHASE_0_8_ORDER_IDEMPOTENCY_GATE.md`  
**Audit Date:** 2026-11-19  
**Status:** COMPLETE & AUTHORITATIVE

---

## 1. EXECUTIVE STATEMENT & METHODOLOGY

A deep, line-by-line concurrency and idempotency audit was conducted across:
- [api/orders/create.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/orders/create.ts)
- [api/_lib/kotBackendService.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/kotBackendService.ts)

### Core Idempotency Principle:
**Never describe physical printing as "exactly-once".**
Database idempotency ensures that documents (`/orders`, `/kitchenTickets`, `/printJobs`) are not duplicated in Cloud Firestore. However, physical thermal printers operate over ESC/POS sockets, serial connections, and Bluetooth; paper jams, printer buffer overflows, and device power cycles mean physical paper delivery is strictly **at-least-once or at-most-once**.

---

## 2. DETAILED 10-POINT CONCURRENCY & IDEMPOTENCY AUDIT (AUDIT 4)

### 2.1 Simultaneous Requests Using the Same Order ID
- **Source Reference:** [api/orders/create.ts#L303-L320](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/orders/create.ts#L303-L320)
- **Finding:** The idempotency check at line 304 uses an asynchronous, non-transactional read:
  ```typescript
  const existingOrderSnap = await existingOrderRef.get();
  if (existingOrderSnap.exists) { return res.status(200).json({ ... isDuplicate: true }); }
  ```
- **Concurrency Flaw:** If two concurrent requests arrive within the same 50ms window before the first write completes, **both will observe `existingOrderSnap.exists == false`** and both will proceed to menu calculation and order writing.
- **Verdict:** **VULNERABLE TO INITIAL RACE CONDITION**.

### 2.2 Order Document Write Transactional Protection
- **Source Reference:** [api/orders/create.ts#L766](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/orders/create.ts#L766)
- **Implementation:**
  ```typescript
  // 8. Persist Order to Firestore
  await existingOrderRef.set(sanitizedOrder);
  ```
- **Finding:** The write is an unconditioned `set()`. It does **NOT** use a Firestore transaction (`runTransaction`) and does **NOT** use precondition `{ exists: false }`.
- **Verdict:** **NON-TRANSACTIONAL WRITE**.

### 2.3 Existing-Order Fast Path Tenant Verification
- **Source Reference:** [api/orders/create.ts#L299-L303](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/orders/create.ts#L299-L303)
- **Finding:** The document path is explicitly anchored to `cleanTenantId` (`adminDb.collection('restaurants').doc(cleanTenantId).collection('orders').doc(targetOrderId)`). A caller cannot retrieve orders belonging to another tenant.
- **Verdict:** **VERIFIED (TENANT ISOLATED)**.

### 2.4 Customer Ownership in Fast Path
- **Source Reference:** [api/orders/create.ts#L306-L320](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/orders/create.ts#L306-L320)
- **Finding:** When `existingOrderSnap.exists` is true, the fast path returns the order data immediately **without checking whether `existingData.customerId === authUser.uid`**.
- **Privacy Implication:** If an unprivileged customer guesses an order ID belonging to someone else within the same restaurant, passing it as `orderId` or `idempotencyKey` returns the full order payload. (For staff using the Waiter App, staff have tenant-wide read permission, so this is not an operational barrier).
- **Verdict:** **CAVEAT IDENTIFIED**.

### 2.5 Reused Idempotency Key with Different Payload
- **Source Reference:** [api/orders/create.ts#L306-L320](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/orders/create.ts#L306-L320)
- **Finding:** The server does not hash or compare the payload. If an idempotency key is reused with different items, the server **discards the new items and returns the old order**.
- **Mandate:** The Android app must generate a unique UUID for every distinct order.

### 2.6 Duplicate KOT Document Prevention
- **Source Reference:** [api/_lib/kotBackendService.ts#L208-L220](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/kotBackendService.ts#L208-L220)
- **Finding:** KOT creation executes inside an atomic Firestore transaction (`adminDb.runTransaction`). Inside the transaction, it re-verifies `inTxSnap = await tx.get(ticketRef)`. If it exists, it aborts write and returns `isExisting: true`.
- **Verdict:** **VERIFIED FULLY PROTECTED AT KOT LAYER**.

### 2.7 Duplicate PrintJob Document Prevention
- **Source Reference:** [api/_lib/kotBackendService.ts#L247-L290](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/kotBackendService.ts#L247-L290)
- **Finding:** PrintJob document IDs are deterministic: `PJ-${ticketId}-${station}-1`. They are written in the exact same transaction as the KOT ticket.
- **Verdict:** **VERIFIED FULLY PROTECTED**.

### 2.8 Overwriting an Order Under Concurrency
- **Finding:** If two requests with the same `orderId` race past the pre-check (Point 2.1), both execute `existingOrderRef.set(sanitizedOrder)`. The second request will overwrite the first request's order document.
- **Mitigation:** The native client must ensure local order IDs are generated via UUID v4, preventing key collision.

### 2.9 Order Created Without Expected KOT (Partial Failure)
- **Source Reference:** [api/orders/create.ts#L766](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/orders/create.ts#L766), [api/orders/create.ts#L846](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/orders/create.ts#L846)
- **Finding:** Line 766 persists the order. Line 846 creates the KOT. Because these are two separate asynchronous operations and not one distributed transaction, if a serverless execution timeout or crash occurs between lines 766 and 846, **the Order document exists in Firestore without a corresponding KOT ticket!**
- **Architectural Recovery:** A retry with the same `orderId` will see `existingOrderSnap.exists` and return without creating the missing KOT. In this failure mode, staff must trigger "Send to Kitchen" from the table dashboard.
- **Verdict:** **PARTIAL FAILURE WINDOW IDENTIFIED**.

### 2.10 Inventory and Payment Deductions
- **Finding:** Real-time inventory deduction is not implemented in `api/orders/create.ts`. Initial `paymentStatus` is always set to `'pending'`. Duplicate order creation requests **CANNOT** trigger duplicate financial charges or double inventory deductions.
- **Verdict:** **VERIFIED SAFE**.

---

## 3. MULTI-LAYER IDEMPOTENCY & PRINT INTEGRITY ARCHITECTURE

```
+-----------------------------------------------------------------------------------+
| LAYER 1: CLIENT ANDROID OUTBOX (Room Database)                                    |
| - Generates deterministic UUID v4 idempotencyKey per draft order.                 |
| - Retries only with the same key. Handles HTTP 200 isDuplicate: true safely.       |
+-----------------------------------------------------------------------------------+
                                         |
                                         v
+-----------------------------------------------------------------------------------+
| LAYER 2: BACKEND ORDER DOCUMENT (/orders/{orderId})                              |
| - Non-transactional pre-check get() + set().                                      |
| - Deduplicates serial retries cleanly.                                            |
+-----------------------------------------------------------------------------------+
                                         |
                                         v
+-----------------------------------------------------------------------------------+
| LAYER 3: KOT & PRINTJOB SERVICE (adminDb.runTransaction)                          |
| - Atomic read/write transaction.                                                  |
| - Deterministic IDs: KOT-{orderId}-R{round} & PJ-{ticketId}-{station}-1.          |
| - Prevents duplicate tickets in Firestore.                                        |
+-----------------------------------------------------------------------------------+
                                         |
                                         v
+-----------------------------------------------------------------------------------+
| LAYER 4: PHYSICAL THERMAL PRINTERS (PrintBridge Poller + Hardware)                |
| - Status lifecycle: PENDING -> CLAIMED -> PRINTED.                                |
| - Physical hardware guarantees: AT-LEAST-ONCE or AT-MOST-ONCE.                    |
| - Hardware cannot guarantee exactly-once: Requires manual "Reprint KOT" UI.       |
+-----------------------------------------------------------------------------------+
```

---

## 4. PHASE 1 IMPLEMENTATION GATE

- **All order submission and KOT creation features are EXCLUDED from Phase 1.**
- In Phase 1, the Outbox entity schema and Room DAOs will be specified, but no network dispatching to `/api/orders/create` will occur until Phase 3.
