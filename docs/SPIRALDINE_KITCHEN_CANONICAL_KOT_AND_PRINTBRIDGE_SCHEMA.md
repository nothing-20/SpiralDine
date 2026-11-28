# SPIRALDINE KITCHEN — CANONICAL KOT & PRINTBRIDGE ARCHITECTURE

**Document Identifier:** SPIRALDINE-ENG-KDS-DOC-004  
**Target:** Web KDS, Native Android KDS (`:kitchen`), Android PrintBridge (`:app`), and Thermal Printers  
**Verification Date:** November 18, 2026  
**Auditor:** Senior Android Hardware & Embedded Systems Engineer  
**Status:** CANONICAL DATA CONTRACT APPROVED FOR PRE-IMPLEMENTATION (READ-ONLY AUDIT PHASE)  

---

## 1. SEPARATION OF CONCERNS: KOT VS PRINT JOB

`[ARCHITECTURE DECISION]` A critical design rule for SpiralDine is the strict separation between a **Kitchen Order Ticket** and a **Print Job**:

| Dimension | Kitchen Order Ticket (KOT) | Print Job (PJ) |
| :--- | :--- | :--- |
| **Domain Meaning** | The kitchen's authoritative preparation order | One physical attempt to print items on a specific printer |
| **Collection Path** | `restaurants/{tenantId}/kitchenTickets/{ticketId}` | `restaurants/{tenantId}/printJobs/{printJobId}` |
| **Identifier** | Deterministic: `KOT-${cleanOrderId}-R${round}` | Unique: `PJ-${ticketId}-${station}-${attemptNumber}` |
| **Multiplicity** | Exactly 1 per order round | 1 to N (one per target station printer + reprints) |
| **Lifecycle** | `NEW` ──> `PREPARING` ──> `READY` ──> `SERVED` | `PENDING` ──> `CLAIMED` ──> `PRINTED` / `FAILED` |
| **Ownership** | Chefs, Kitchen Display, Floor Waiters | PrintBridge companion daemon, Hardware Transports |

---

## 2. CANONICAL KOT FIRESTORE SCHEMA

`[ARCHITECTURE DECISION]` Every producer (Web KDS, Native Android KDS, Waiter App, POS, Backend API) MUST write KOT documents matching this canonical schema in `restaurants/{tenantId}/kitchenTickets/{ticketId}`:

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
    },
    {
      "orderItemId": "ORD-20261118-0042-item-2",
      "itemId": "item_fresh_lime_soda_03",
      "name": "Fresh Lime Soda",
      "count": 1,
      "pricePerUnit": 90.00,
      "isVeg": true,
      "notes": "Sweet and Salt mixed",
      "station": "BEVERAGES",
      "status": "NOT_STARTED",
      "modifiers": []
    }
  ],
  
  "createdAt": "2026-11-18T10:30:00.000Z",
  "updatedAt": "2026-11-18T10:30:00.000Z",
  "printStatus": "PENDING",
  "stationPrintStatus": {
    "TANDOOR": "PENDING",
    "CHINESE": "PENDING",
    "BEVERAGES": "PENDING"
  },
  "printCount": 0,
  "reprintCount": 0,
  "orderVersion": 1
}
```

---

## 3. DETERMINISTIC SEQUENTIAL TICKET NUMBERING

### 3.1 Defect in Current Query-Based Numbering
`[VERIFIED IN REPOSITORY]` In `src/shared/services/kotService.ts:48-79`, `getNextTicketNumber` queries the latest ticket with `limit(1)` and adds 1.
- *Identified Concurrency Hazard:* Under concurrent order submissions (e.g. two guests ordering simultaneously), both read the same latest ticket and receive duplicate ticket numbers (`KOT #105`).

### 3.2 Transactional Counter Specification
`[ARCHITECTURE DECISION]` Sequential ticket numbers must be generated atomically via a Firestore transactional counter:
- **Path:** `restaurants/{tenantId}/counters/kitchenTickets_${branchId || 'main'}`
- **Initial Baseline Number:** 101
- **Atomic Increment Algorithm:**
  ```typescript
  const counterRef = db.doc(`restaurants/${tenantId}/counters/kitchenTickets_${branchId || 'main'}`);
  const counterSnap = await transaction.get(counterRef);
  const nextNum = counterSnap.exists ? (Number(counterSnap.data()?.lastTicketNumber || 100) + 1) : 101;
  transaction.set(counterRef, {
    lastTicketNumber: nextNum,
    updatedAt: FieldValue.serverTimestamp()
  }, { merge: true });
  ```
- Because this executes inside the order creation transaction, concurrent requests are serialized by Firestore. Zero duplicate ticket numbers possible.

---

## 4. CANONICAL STATION TAXONOMY & MULTI-STATION ROUTING

### 4.1 Station Alignment (Web vs PrintBridge)
- `[VERIFIED IN REPOSITORY]` Web KDS (`kitchenService.ts:278-285`) defines: `Starters`, `Tandoor`, `Chinese`, `Main Course`, `Beverages`, `Desserts`.
- `[VERIFIED IN REPOSITORY]` PrintBridge (`KotStationRouter.kt:57-71`) defines: `ALL`, `MAIN KITCHEN`, `GRILL`, `FRYER`, `BAR`, `DESSERT`.
- `[ARCHITECTURE DECISION]` Standardize on a unified, uppercase canonical station taxonomy:

| Canonical Station ID | Display Name | Standard Aliases / Heuristics |
| :--- | :--- | :--- |
| `ALL` | Consolidated Kitchen | Full consolidated slip containing all items |
| `TANDOOR` | Tandoor / Grill | `GRILL`, `TIKKA`, `KEBAB`, `BREADS`, `NAAN`, `ROTI`, `BBQ` |
| `CHINESE` | Chinese / Asian | `FRYER`, `NOODLES`, `MANCHURIAN`, `RICE`, `MOMOS`, `WOK` |
| `STARTERS` | Starters / Snacks | `APPETIZERS`, `SNACKS`, `SOUP`, `SALAD`, `FRIES` |
| `MAIN_KITCHEN` | Main Course | `CURRIES`, `DAL`, `GRAVY`, `PIZZA`, `BURGER` |
| `BEVERAGES` | Beverages / Bar | `BAR`, `DRINKS`, `JUICE`, `TEA`, `COFFEE`, `SHAKES`, `SODA` |
| `DESSERTS` | Desserts / Bakery | `DESSERT`, `SWEETS`, `ICE CREAM`, `CAKE`, `PASTRY` |

### 4.2 Exact Routing Behavior (Scenario: 2 Tandoor, 1 Chinese, 1 Beverage)
1. **Consolidated Printer (`stationFilter = "ALL"`):**
   Prints all 4 items grouped with bold station headers (`[STATION: TANDOOR]`, `[STATION: CHINESE]`, `[STATION: BEVERAGES]`).
2. **Dedicated Tandoor Printer (`stationFilter = "TANDOOR"`):**
   Prints only the 2 Paneer Tikka items with header `[PARTIAL TICKET - STATION: TANDOOR (2 items)]`.
3. **Dedicated Chinese Printer (`stationFilter = "CHINESE"`):**
   Prints only the 1 Veg Hakka Noodles item with header `[PARTIAL TICKET - STATION: CHINESE (1 item)]`.
4. **Dedicated Beverage Printer (`stationFilter = "BEVERAGES"`):**
   Prints only the 1 Fresh Lime Soda with header `[PARTIAL TICKET - STATION: BEVERAGES (1 item)]`.
5. **Unmatched Station Printer (e.g. `stationFilter = "DESSERTS"`):**
   `KotStationRouter.kt` returns `StationRoutingResult.Excluded`. The job is marked `ROUTED_OTHER_STATION` in local Room DB without emitting error beeps or alerts.

---

## 5. PRINT JOB ARCHITECTURE (`restaurants/{tenantId}/printJobs`)

### 5.1 Print Job Document Schema
`[ARCHITECTURE DECISION]` When a KOT is created, the backend (or PrintBridge listener) decomposes the KOT into discrete Print Job documents:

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

### 5.2 Atomic Claim / Lease Mechanism
To prevent two PrintBridge tablets from printing the same job:
1. When a PrintBridge device identifies a `PENDING` job matching its configured station, it executes a Firestore transaction:
   ```typescript
   // Atomic Claim
   if (jobDoc.status === 'PENDING' || (jobDoc.status === 'CLAIMED' && now - jobDoc.claimedAt > 60000)) {
     transaction.update(jobRef, {
       status: 'CLAIMED',
       claimedByDeviceId: myDeviceId,
       claimedAt: FieldValue.serverTimestamp()
     });
   }
   ```
2. If another device already claimed it, the transaction fails and the second device ignores the job.
3. If the claiming device crashes before writing bytes, the lease expires after 60 seconds, allowing recovery.

### 5.3 Per-Printer Print State & Overall KOT Status
- When the Tandoor job completes:
  `transaction.update(ticketRef, { "stationPrintStatus.TANDOOR": "PRINTED" })`
- `[ARCHITECTURE DECISION]` The overall KOT `printStatus` is derived dynamically:
  - If all entries in `stationPrintStatus` are `"PRINTED"` -> `"PRINTED"`
  - If at least one is `"PRINTED"` and others are `"PENDING"` -> `"PARTIALLY_PRINTED"`
  - If all are `"FAILED"` -> `"FAILED"`
  - Else -> `"PENDING"`

---

## 6. LEGITIMATE REPRINT WORKFLOW

1. **Reprint Request:** Staff taps **Reprint** on KOT Card.
2. **Station Scope Selection:** Dialog prompts: *Reprint All Stations* or *Select Station (Tandoor / Chinese / Bar)*.
3. **Backend API Call:** `POST /api/orders/[id]/kot/reprint` with `targetStation`.
4. **Server Verification:** Validates staff token (`authCtx.uid`).
5. **New Print Job Creation:** Server increments `reprintCount: increment(1)` and creates a new document:
   `PJ-KOT-ORD-20261118-0042-R1-TANDOOR-2`
   with `printType: "REPRINT"`, `attemptNumber: 2`.
6. **Physical Thermal Printout:** PrintBridge claims the job and formats ESC/POS with bold header:
   ```
   ================================
        *** REPRINT #1 ***
          SPIRALDINE KOT
             KOT #145
   STATION: TANDOOR (Items 1 of 2)
   Reprinted By: Chef Ramesh
   ================================
   ```
7. **Audit Preservation:** Original print job `PJ-...-1` remains intact in the database as `"PRINTED"`. Full physical and digital audit history is preserved.

---

## 7. PRINTBRIDGE COMPATIBILITY & MIGRATION PLAN

### 7.1 Required PrintBridge Updates (Phase 6)
`[PROPOSED]` In Phase 6 (not now), update PrintBridge Android files:
1. `KotFirestoreListener.kt`: Listen to `printJobs` collection in addition to fallback `kitchenTickets`.
2. `PrintJobEntity.java`: Update `jobId` to accept `PJ-${ticketId}-${station}-${attemptNumber}`.
3. `KotStationRouter.kt`: Replace partial string contains with canonical enum matching `normalizeStationId()`.

### 7.2 Backward Compatibility with Historical Tickets
`[ARCHITECTURE DECISION]` For old historical KOT tickets created before this upgrade:
- If `targetStations` is missing, PrintBridge falls back to `listOf(ticket.primaryStation ?: "MAIN_KITCHEN")`.
- If `orderItemId` is missing, it falls back to `${orderId}-item-${index}`.
- Old tickets remain 100% printable. Zero breaking schema changes.
