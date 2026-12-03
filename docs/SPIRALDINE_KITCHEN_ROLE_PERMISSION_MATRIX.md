# SPIRALDINE KITCHEN DASHBOARD: ROLE & PERMISSION MATRIX

**Document Version:** 1.0.0  
**Audit Date:** November 18, 2026  
**Auditor Roles:** Senior Firebase Security Architect, RBAC Specialist, Mobile Release Lead  
**Scope:** Frontend UI permissions, route-guards, API access rules, and Firestore security rules mapping across all SpiralDine roles.

---

## 1. EVALUATED SYSTEM ROLES

The SpiralDine RBAC hierarchy defines the following relevant operational roles:

1. **Owner (`owner`):** Full tenant owner with unrestricted administrative, financial, operational, and configuration privileges.
2. **Admin (`admin`):** Branch/tenant administrator with full operational privileges.
3. **Manager (`manager`):** Operational floor manager with supervisory access across dining room, kitchen, POS, and staff.
4. **Kitchen / Chef (`kitchen`, `chef`, `head_chef`, `cook`, `line_cook`): Dedicated back-of-house kitchen crew.
5. **Waiter (`waiter`):** Front-of-house service staff. Can view timeline and pickup alerts, but restricted from kitchen management.
6. **Cashier (`cashier`):** Counter billing and settlement operator.
7. **Customer (`customer`):** Guest/diner. Absolutely zero access to kitchen interfaces.

---

## 2. SCREEN-LEVEL ACCESS MATRIX

Access to Kitchen screens is governed at the route layer by `<RoleGuard allowedRoles={[...]} />` (`src/routes/AppRoutes.tsx:486`):

| Route Path | Screen Name | Owner | Admin | Manager | Kitchen / Chef | Waiter | Cashier | Customer | Route Guard Enforcement |
| :--- | :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :--- |
| `/dashboard/kitchen` | Main KDS Queue | **ALLOWED** | **ALLOWED** | **ALLOWED** | **ALLOWED** | BLOCKED | BLOCKED | BLOCKED | `RoleGuard(['owner', 'admin', 'manager', 'kitchen'])` |
| `/dashboard/kitchen/inventory` | Kitchen Inventory | **ALLOWED** | **ALLOWED** | **ALLOWED** | **ALLOWED** | BLOCKED | BLOCKED | BLOCKED | `RoleGuard(['owner', 'admin', 'manager', 'kitchen'])` |
| `/dashboard/kitchen/menu-control` | Menu 86 Control | **ALLOWED** | **ALLOWED** | **ALLOWED** | **ALLOWED** | BLOCKED | BLOCKED | BLOCKED | `RoleGuard(['owner', 'admin', 'manager', 'kitchen'])` |
| `/dashboard/kitchen/order-history` | Order History | **ALLOWED** | **ALLOWED** | **ALLOWED** | **ALLOWED** | BLOCKED | BLOCKED | BLOCKED | `RoleGuard(['owner', 'admin', 'manager', 'kitchen'])` |
| `/dashboard/kitchen/item-history` | Item Analytics | **ALLOWED** | **ALLOWED** | **ALLOWED** | **ALLOWED** | BLOCKED | BLOCKED | BLOCKED | `RoleGuard(['owner', 'admin', 'manager', 'kitchen'])` |
| `/dashboard/kitchen/chef-performance`| Chef Speed & Load| **ALLOWED** | **ALLOWED** | **ALLOWED** | **ALLOWED** | BLOCKED | BLOCKED | BLOCKED | `RoleGuard(['owner', 'admin', 'manager', 'kitchen'])` |
| `/dashboard/kitchen/timeline` | Kitchen Timeline | **ALLOWED** | **ALLOWED** | **ALLOWED** | **ALLOWED** | REDIRECT*| BLOCKED | BLOCKED | `RoleGuard(['owner', 'admin', 'manager', 'kitchen'])` (*Waiter has `/dashboard/waiter/timeline`) |
| `/dashboard/kitchen/settings` | Kitchen Settings | **ALLOWED** | **ALLOWED** | **ALLOWED** | **ALLOWED** | BLOCKED | BLOCKED | BLOCKED | `RoleGuard(['owner', 'admin', 'manager', 'kitchen'])` |

---

## 3. ACTION-LEVEL PERMISSION MATRIX

This table documents which operational actions can be performed by each role within the kitchen subsystems:

| Action / Operation | Code Trigger | Owner | Admin | Manager | Kitchen Chef | Waiter | Cashier | Business Rule & Security Justification |
| :--- | :--- | :---: | :---: | :---: | :---: | :---: | :---: | :--- |
| **Accept New Order** | `onStatusUpdate('ACCEPTED')` | Yes | Yes | Yes | **Yes** | No | No | Kitchen team acknowledges ticket into queue. |
| **Start Cooking (Single Item)**| `onItemStatusUpdate('PREPARING')`| Yes | Yes | Yes | **Yes** | No | No | Chef begins frying, grilling, or assembling dish. |
| **Mark Item Ready** | `onItemStatusUpdate('READY')` | Yes | Yes | Yes | **Yes** | No | No | Dish plated on pass; alerts waiter. |
| **Mark Full Order Ready** | `onStatusUpdate('READY')` | Yes | Yes | Yes | **Yes** | No | No | All dishes on ticket completed; alerts server. |
| **Mark Order Served** | `onStatusUpdate('SERVED')` | Yes | Yes | Yes | **Yes** | **Yes** | No | Waiter or kitchen expediter picks up food. |
| **Pause Order** | `onPauseOrder(orderId, reason)` | Yes | Yes | Yes | **Yes** | No | No | Temporary kitchen delay or customer hold. |
| **Resume Paused Order** | `onResumeOrder(orderId)` | Yes | Yes | Yes | **Yes** | No | No | Resumes cooking sequence. |
| **Recall Completed Order** | `onRecallOrder(orderId, reason)`| Yes | Yes | Yes | **Yes** | No | No | Recalls order if returned by customer or plated wrong. |
| **Assign / Reassign Chef** | `onAssignChef(orderId, chefId)` | Yes | Yes | Yes | **Yes** | No | No | Assigns cook; updates chef workload. |
| **Update Kitchen/Chef Notes** | `onUpdateNotes(orderId, type)` | Yes | Yes | Yes | **Yes** | No | No | Stores allergy or preparation details. |
| **Override Order Priority** | `onUpdatePriority(orderId)` | Yes | Yes | Yes | **Yes** | No | No | Flags rush ticket for VIP or urgent expedite. |
| **Print / Reprint KOT** | `handlePrintKot(e)` | Yes | Yes | Yes | **Yes** | Yes* | Yes* | Prints thermal ticket (*Waiter/Cashier via POS). |
| **Create Walk-in Order** | `handleCreateOrder(e)` | Yes | Yes | Yes | **Yes** | Yes* | Yes* | Counter/walk-in order creation. |
| **86 Menu Item (Stock Toggle)**| `handleToggleItemAvailability` | Yes | Yes | Yes | **Yes** | No | No | Kitchen staff can immediately stop dish sales. |
| **Prepare Batch Portions** | `handlePrepareBatch(item, size)` | Yes | Yes | Yes | **Yes** | No | No | Cooks new pot of Biryani/soup; deducts raw stock. |
| **Record Food Waste / Spoilage**| `handleAdjustPortions('waste')`| Yes | Yes | Yes | **Yes** | No | No | Records expired or burnt batch portions. |
| **Adjust Raw Pantry Stock** | `handleRecordMovement('purchase')`| Yes | Yes | Yes | **Yes** | No | No | Increments raw ingredients upon delivery. |
| **Post Announcement** | `createAnnouncement(...)` | Yes | Yes | Yes | **Yes** | No | No | Broadcasts urgent message (e.g. "Gas refill at 3pm"). |
| **Dismiss Announcement** | `dismissAnnouncement(...)` | Yes | Yes | Yes | **Yes** | No | No | Deactivates broadcast. |
| **Start / End Kitchen Shift** | `startShift(...)` / `endShift(...)` | Yes | Yes | Yes | **Yes** | No | No | Tracks active hours and cook efficiency. |
| **Bulk Status Updates** | `onRequestAction(...)` | Yes | Yes | Yes | **Yes** | No | No | Expedites multiple orders during rush hours. |

---

## 4. FIRESTORE SECURITY RULES COMPLIANCE AUDIT

### 4.1 Backend Security Rules Assessment (`firestore.rules`)
Under the recently hardened **P0-A** security rules:

1. **Orders Collection (`restaurants/{tenantId}/orders/{orderId}`):**
   - Read: `isTenantStaff(restaurantId)` or `isTenantOwner(restaurantId)`. Kitchen staff with active employee records under the tenant have valid read access.
   - Write: `isTenantStaff(restaurantId)` or `isTenantOwner(restaurantId)`. Currently permits staff to update order statuses and item arrays.
   - *P0-B Future Risk:* When P0-B locks order creation to Admin SDK, `WalkInOrderModal.tsx`'s direct `setDoc` will require routing through a dedicated `/api/orders/create` serverless endpoint to avoid permission errors.
2. **Menu Subcollection (`restaurants/{tenantId}/menu/default/items/{itemId}`):**
   - Read: Public read.
   - Write: Permitted for `isTenantStaff` and `isTenantOwner`. Allows kitchen staff to toggle `isAvailable` and `availableServings`.
3. **Kitchen Tickets (`restaurants/{tenantId}/kitchenTickets/{ticketId}`):**
   - Read & Write: Permitted for `isTenantStaff(restaurantId)` and `isTenantOwner(restaurantId)`.
4. **Inventory Subcollection (`restaurants/{tenantId}/inventory/{ingredientId}`):**
   - Read & Write: Governed by tenant staff access rules.
5. **Kitchen Announcements & Shifts (`kitchenAnnouncements`, `kitchenShifts`):**
   - Read & Write: Protected by tenant isolation rules (`request.auth != null && isTenantStaff(restaurantId)`).

### 4.2 Security Recommendations for Android Native Implementation
- In the native Android Kitchen application, authentication must be established using Firebase Auth via staff email/password or PIN code associated with a verified record in `/employees/{employeeId}`.
- The Android app must verify `isKitchenStaffRole(employee.role)` upon login before permitting navigation to the KDS interface.
- Offline state modifications must queue mutations locally using Firestore's offline cache; all writes must preserve server timestamps and user IDs.
