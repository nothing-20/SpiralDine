# SPIRALDINE WAITER — PHASE 0.5: OFFLINE ACTION SAFETY & RECONCILIATION
## State Machine, Idempotency Pipeline, Conflict Resolution & Payment Invariants

- **Project:** SpiralDine Multi-Tenant Restaurant SaaS Platform
- **Component:** Native Android Waiter Module (`:waiter`)
- **Scope:** Offline lifecycle, 6-state mutation model, queue persistence, TTL expiry, process death, payment safety
- **Audit Date:** November 2026
- **Status:** Phase 0.5 Architectural Verification Complete — Implementation Gate Closed

---

## 1. Executive Summary

Restaurant dining areas are prone to transient network disconnections—whether servers step into basement wine cellars, walk through thick kitchen walls, or operate on busy outdoor patios. A production-grade Waiter app must guarantee that the server never experiences a frozen UI, lost order, or duplicate charge when connectivity drops.

By inspecting and extending the queue architecture proven in `:kitchen` (`KitchenActionQueueManager.kt`), this document defines the authoritative offline architecture for the native Android Waiter application.

---

## 2. Six-Stage Action State Model

Every handheld floor interaction must strictly progress through one of six unambiguous operational states:

```mermaid
stateDiagram-v2
    [*] --> LocalDraft: User selects items
    LocalDraft --> QueuedMutation: User taps "Confirm / Submit"
    QueuedMutation --> InFlight: ActionQueueManager initiates request
    InFlight --> ConfirmedServer: 200/201 Success Response
    InFlight --> QueuedMutation: Transient Network Error (Retry Backoff)
    InFlight --> ConflictedOperation: 409 Conflict / 412 Precondition Failed
    QueuedMutation --> ExpiredOperation: Age > 30 minutes without connection
    ConfirmedServer --> [*]
    ConflictedOperation --> StaffResolutionPrompt: Banner / Modal
    ExpiredOperation --> StaffResolutionPrompt: Alert Review
```

### State Definitions:
1. **Local Draft (`DRAFT`):**
   - In-memory Compose state (e.g. cart items, custom notes, guest count).
   - Not yet committed. Can be cancelled or discarded freely by the server without database traces.
2. **Queued Mutation (`QUEUED`):**
   - User tapped "Submit Order", "Serve Dish", or "Claim Table".
   - Persisted immediately to Room table `pending_waiter_actions` with a UUID `idempotencyKey`.
   - Local Room cache (`tables`, `orders`, `order_items`) updates **optimistically (< 16ms)**, so the UI updates instantly.
3. **Submitted Awaiting Confirmation (`IN_FLIGHT`):**
   - `WaiterActionQueueManager` acquired an in-flight execution lock for this action ID.
   - HTTP request or Firestore transaction is currently traversing the network.
   - Prevents duplicate dispatch if the user repeatedly taps the screen.
4. **Confirmed Server Operation (`CONFIRMED`):**
   - Serverless API returned `200 OK` / `201 Created` or Firestore transaction succeeded.
   - The pending action is deleted from `pending_waiter_actions`.
   - Real-time Firestore sync confirms and merges canonical server timestamps and IDs.
5. **Conflicted Operation (`CONFLICTED`):**
   - Backend returned `409 Conflict` or `412 Precondition Failed` (e.g. item was already served by another runner, or table was claimed).
   - **Crucial Rule:** The action does **not** disappear silently. It is flagged `CONFLICTED` in Room. A non-intrusive alert banner notifies the waiter: *"Table 4 was already claimed by Waiter Sarah. Your local draft has been adjusted."*
6. **Expired Operation (`EXPIRED`):**
   - Action stayed in `pending_waiter_actions` for longer than the **30-minute Time-To-Live (TTL)** without successful connection.
   - Automatic execution is halted to prevent stale mutations from executing during a subsequent dining shift.
   - Flagged for explicit staff review.

---

## 3. Queue Ordering & Dependency Graph

Floor actions have strict causal dependencies:
- **Order Item Serving cannot precede Order Creation.**
- **Table Release cannot precede Bill Settlement.**

### Queue Enforcement Rules:
1. **FIFO per Table:** Actions targeting the same `tableId` must execute in strict chronological sequence. If Action 1 (`CREATE_ORDER`) fails, Action 2 (`SERVE_ITEM`) on that same table is blocked until Action 1 resolves.
2. **Independent Table Concurrency:** Actions for Table 3 and Table 8 run independently. A network hiccup on Table 3 does not block orders on Table 8.

---

## 4. Lifecycle Edge-Case Handling

### 4.1 Process Death & App Restart
- `PendingWaiterActionEntity` is persisted in SQLite via Room.
- On Android process death (OS memory reclamation), pending actions remain intact.
- Upon app relaunch, `WaiterActionQueueManager.init()` queries all unconfirmed actions and resumes draining the queue.

### 4.2 Staff Logout & Account Switching
- If Waiter A logs out while pending actions exist in the queue:
  - The app **blocks logout** with an urgent dialog: *"You have 2 pending offline actions. Please reconnect to Wi-Fi to sync before clocking out."*
  - Alternatively, if forced by manager override, pending actions remain tied to `Waiter A's staffId` and `tenantId` in Room; they are not cleared or executed by a different user.

### 4.3 Branch Switching
- If a tablet switches branches, pending actions belonging to the previous branch remain partitioned by `branchId` and drain strictly within their original branch context.

---

## 5. Domain-Specific Recovery Behaviors

### 5.1 Offline Order Creation
- **Optimistic State:** Order appears locally with status `PLACED`, items `NOT_STARTED`.
- **Idempotency Key:** UUID passed in header `Idempotency-Key: {uuid}`.
- **Recovery:** When network resumes, `/api/orders/create` processes the order. If the request was actually received by the server prior to the client timeout, the server returns the existing order safely without duplicating tickets or KOTs.

### 5.2 Item Serving (`READY -> SERVED`)
- **Optimistic State:** Item checkbox marks checked, badge turns green (`SERVED`).
- **Recovery:** Calls `PATCH /api/orders/[id]/items/[itemId]/status` with `ifMatchStatus: "READY"`.
- **Conflict Handling:** If another server already served it, the API returns a no-op success (`isNoOp: true`), cleanly reconciling local Room state.

### 5.3 Table Claiming
- **Optimistic State:** Server name appears on table card.
- **Recovery:** Runs client Firestore transaction. If table is already claimed by someone else, local state reverts to the true assigned server and notifies the waiter.

### 5.4 Payment Operations (CRITICAL INVARIANT)

> [!CAUTION]
> **PAYMENT SAFETY INVARIANT:**
> Payment operations (Cash confirmation, Card authorization entry, or Razorpay verification) **MUST NEVER BE AUTOMATICALLY REPLAYED BY BACKGROUND WORKERS**.
> 
> If a network timeout occurs during bill settlement:
> 1. The settlement is **NOT** queued for silent background retry.
> 2. The UI enters a *"Payment Status Unconfirmed"* state with an explicit button: **[Check Settlement Status]**.
> 3. Tapping the button queries the server for `bills/BILL-{orderId}`. If `paymentStatus == 'paid'`, the local state updates to paid. If still `pending`, the server is prompted: *"Network timed out. Re-confirm payment?"*
> 4. This prevents catastrophic duplicate charges or phantom cash drawer discrepancies.
