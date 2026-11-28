# SPIRALDINE KITCHEN DASHBOARD: COMPLETE SOURCE CODE AUDIT

**Document Version:** 1.0.0  
**Audit Date:** November 18, 2026  
**Auditor Roles:** Senior Full-Stack Architect, Android Systems Engineer, Firebase Security Auditor  
**Primary Objective:** Exhaustive, line-by-line source code investigation of the SpiralDine Web Kitchen Display System (KDS) and all interconnected services, components, and data pipelines to serve as the definitive blueprint for native Android replication.

---

## 1. ARCHITECTURAL OVERVIEW & ROUTING TOPOLOGY

The SpiralDine Kitchen Display System operates within the enterprise multi-tenant restaurant dashboard, accessible via standard web and tablet browsers. It provides real-time, bidirectional order dispatch, ticket lifecycle management, multi-course sequencing, station-level routing, ingredient-level inventory tracking, and chef workload orchestration.

### 1.1 Registered Application Routes (`src/routes/AppRoutes.tsx:485-495`)
All kitchen routes are protected by `<RoleGuard allowedRoles={['owner', 'admin', 'manager', 'kitchen']} />` and enclosed within `<DashboardLayout />` (`src/shared/ui/layouts/DashboardLayout.tsx`):

| Path | Primary Component | Source Location | Description |
| :--- | :--- | :--- | :--- |
| `/dashboard/kitchen` | `KitchenQueue` | `src/apps/owner/kitchen/KitchenQueue.tsx` | Main real-time KDS interface (Table, Station, Course, Queue, Completed, Inventory views). |
| `/dashboard/kitchen/inventory` | `KitchenInventoryPage` | `src/apps/owner/kitchen/KitchenInventoryPage.tsx` | Raw pantry ingredients, stock adjustments, movements, reorder thresholds. |
| `/dashboard/kitchen/menu-control` | `KitchenMenuControl` | `src/apps/owner/kitchen/KitchenMenuControl.tsx` | Instant 86/availability toggles, recipe validation, linked inventory levels. |
| `/dashboard/kitchen/order-history` | `KitchenOrderHistoryPage` | `src/apps/owner/kitchen/KitchenOrderHistoryPage.tsx` | Completed order archive with filtering by chef, waiter, table, status, date. |
| `/dashboard/kitchen/item-history` | `KitchenItemHistoryPage` | `src/apps/owner/kitchen/KitchenItemHistoryPage.tsx` | Per-dish production analytics, preparation durations, peak demand hours. |
| `/dashboard/kitchen/chef-performance` | `KitchenChefPerformancePage` | `src/apps/owner/kitchen/KitchenChefPerformancePage.tsx` | Chef speed, load metrics, on-time percentage, shift assignments, customer ratings. |
| `/dashboard/kitchen/timeline` | `KitchenTimelinePage` | `src/apps/owner/kitchen/KitchenTimelinePage.tsx` | Chronological audit trail of order transitions, batch preparation, and waste logs. |
| `/dashboard/kitchen/settings` | `KitchenSettingsPage` | `src/apps/owner/kitchen/KitchenSettingsPage.tsx` | KDS configuration rules, SLA targets, audio/visual notification preferences. |

---

## 2. FILE-BY-FILE CODE ANALYSIS

---

### FILE 1: `src/apps/owner/kitchen/KitchenQueue.tsx` (1,441 lines)

#### 1. Purpose & Scope
The core operational screen of the Kitchen Display System. Renders top KPI cards, live navigation tabs, multi-station live tracking, filter pills, quick search, bulk actions, and ticket cards with independent item-level state tracking.

#### 2. Exported Components
- `KitchenQueue`: `React.FC` (Default and Named Export)

#### 3. State Variables & Hooks
- `user`: From `useAuth()` (Provides `tenantId`, `displayName`, `email`, `role`).
- `searchParams`, `setSearchParams`: From `useSearchParams()` for URL tab synchronization (`?tab=station`, `?tab=queue`, etc.).
- `allOrders`: `IKdsOrder[]` — In-memory array populated by real-time Firestore listener.
- `employees`: `any[]` — Active restaurant staff populated by Firestore listener on `/employees`.
- `menuItems`: `any[]` — Canonical menu items from `restaurants/{tenantId}/menu/default/items`.
- `isLoading`: `boolean` — Loading spinner indicator during initial connection.
- `activeTab`: `TKdsTab` (`'table' | 'station' | 'course' | 'queue' | 'completed' | 'inventory'`).
- `viewMode`: `'grid' | 'list'` — Layout toggle for Table View.
- `isWalkInModalOpen`: `boolean` — Controls visibility of `WalkInOrderModal`.
- `filterStatus`: `'all' | 'preparing' | 'ready' | 'on_hold' | 'delayed'` — Quick filter pills.
- `searchQuery`: `string` — Search text matching table number, order ID, customer name, chef name, or item name.
- `stationFilter`: `string` — Station filter string (`'all'` or station name like `'Tandoor'`).
- `selectedIds`: `Set<string>` — Order IDs selected for bulk operations.
- `bulkDialog`: `IBulkConfirmDialog` — State for bulk status confirmation dialog.
- `currentTime`: `Date` — 1-second interval ticker for live elapsed time calculations.

#### 4. Real-Time Listeners & Firestore Operations
1. **Orders Snapshot Listener (`useEffect:lines 150-180`):**
   - Collection: `collection(db, 'restaurants', user.tenantId, 'orders')`
   - Ordering: Client-side ascending sort by `new Date(a.createdAt).getTime()`.
   - Error Handling: Disconnect toast and error logging.
2. **Staff Snapshot Listener (`useEffect:lines 183-205`):**
   - Query: `query(collection(db, 'employees'), where('tenantId', '==', user.tenantId), where('status', '==', 'active'))`
3. **Menu Items Snapshot Listener (`useEffect:lines 208-228`):**
   - Collection: `collection(db, 'restaurants', user.tenantId, 'menu', 'default', 'items')`

#### 5. Business Logic & Calculations
- `isOrderActive`: Rejects statuses `['COMPLETED', 'ARCHIVED', 'CANCELLED', 'DELIVERED', 'SERVED']`.
- `summaryMetrics`:
  - `activeOrdersCount`: Length of active orders.
  - `itemsCookingCount`: Sum of item quantities where item status is `PREPARING`.
  - `readyToServeCount`: Sum of item quantities where item status is `READY`.
  - `delayedItemsCount`: Sum of item quantities where elapsed time exceeds target SLA (default 15 mins for order, 12 mins for item).
- `filterCounts`: Dynamically computes counts for All, Preparing, Ready, On Hold, and Delayed orders.
- `filteredActiveOrders`: Multi-criteria filter evaluating `filterStatus`, `stationFilter`, and `searchQuery`.

#### 6. Database Writes & Event Handlers
1. **`handleItemStatusUpdate(orderId, itemKeyOrIndex, nextItemStatus)` (lines 405-490):**
   - Resolves target order and document ID.
   - Maps through `order.items`, identifying target item via `getOrderItemIdentifier`.
   - Sets item-level timestamps (`preparationStartedAt`, `readyAt`, `servedAt`, `pausedAt`).
   - If `nextItemStatus === 'READY'`, triggers `deductBatchItemPortion` for batch-mode dishes.
   - Calculates derived order status via `calculateDerivedOrderStatus(updatedItems, order.status)`.
   - Writes to `restaurants/{tenantId}/orders/{docId}`:
     - `items`: Deep-sanitized JSON array.
     - `status`: New derived order status.
     - `updatedAt`: ISO timestamp.
     - `timeline`: `arrayUnion` event `{ type, title, timestamp, performedBy }`.
     - `cookingStartedAt` / `readyAt` if applicable.
2. **`handleBulkItemStatusUpdate(orderId, itemKeysOrIndices, nextStatus)` (lines 495-605):**
   - Updates multiple selected items within a single ticket simultaneously in one atomic document write.
3. **`handleOrderStatusUpdate(orderId, nextStatus)` (lines 610-645):**
   - Advances full order status (`ACCEPTED`, `PREPARING`, `READY`, `SERVED`).
4. **`handleAssignChef(orderId, chefId, chefName)` (lines 648-670):**
   - Updates `assignedChefId`, `assignedChefName`, `assignedAt`.
5. **`handlePauseOrder(orderId, reason)` / `handleResumeOrder(orderId)` / `handleRecallOrder(orderId, reason)`:**
   - Modifies order state with audit reasons.
6. **`handleUpdateNotes(orderId, noteType, noteValue)`:**
   - Updates `kitchenNotes` or `chefNotes`.
7. **`handlePrepareBatch(item, size)` (lines 780-805):**
   - Calls `inventoryService.deductIngredientsForBatch` and increments `availableServings` on the menu item.

---

### FILE 2: `src/apps/owner/kitchen/KitchenTicket.tsx` (819 lines)

#### 1. Purpose & Scope
The individual ticket card component. Renders ticket header (table number, order ID, elapsed timer, add-on badge, priority indicator), items list with individual checkboxes and action buttons, special instructions, chef assignment, more-options popover, and adaptive footer action buttons.

#### 2. Constants & Configurations
- `STATUS_CONFIG`:
  - `NEW` / `PLACED`: Normal priority (`#287A55`, top border green).
  - `ACCEPTED` / `CHEF_ASSIGNED`: Yellow (`#D79A24`).
  - `PREPARING`: Yellow pulsing dot (`#D79A24 animate-pulse`).
  - `PAUSED`: Amber (`#D79A24`).
  - `READY`: Green (`#287A55`).
  - `PICKED_UP`: Dark charcoal (`#18201D`).
  - `SERVED` / `DELIVERED`: Green (`#287A55`).
  - `CANCELLED`: Red (`#C7463A`).
- `NEXT_STATUS`:
  - `NEW` / `PLACED` -> `Accept Order` (`ACCEPTED`, dark green button).
  - `ACCEPTED` / `CHEF_ASSIGNED` -> `▶ Start Cooking` (`PREPARING`, terracotta red button `#C84A38`).
  - `PREPARING` -> `✓ Mark Ready` (`READY`, gold button `#D79A24`).

#### 3. Component Props (`IKitchenTicketProps`)
- `order`: `IKdsOrder`
- `isSelected`: `boolean`
- `onToggleSelect`: `(orderId: string) => void`
- `onItemStatusUpdate`: `(orderId, itemKeyOrIndex, nextStatus) => void`
- `onBulkItemStatusUpdate`: `(orderId, itemKeysOrIndices, nextStatus) => void`
- `onStatusUpdate`: `(orderId, nextStatus) => void`
- `employees`: `any[]`
- `onAssignChef`, `onUnassignChef`, `onPauseOrder`, `onResumeOrder`, `onRecallOrder`, `onUpdateNotes`, `onUpdatePriority`
- `menuItems`: `any[]`

#### 4. Key Interactive Elements & Logic
1. **Live Second Counter:**
   - `useEffect` interval updates elapsed seconds every 1,000ms.
   - Dynamically formats as `MM min` or `MM:SS`.
2. **Multi-Item Selection Engine (lines 135-215):**
   - Checkboxes on individual item rows allow selecting arbitrary subsets of items.
   - "Select All Unserved" / "Clear Selection" shortcuts.
3. **Adaptive Split/Single Action Footer (lines 225-330):**
   - If user selected BOTH pending items and cooking items: renders split buttons:
     - Button 1: `Start Cooking (N)`
     - Button 2: `Mark Ready (M)`
   - If user selected ONLY cooking items: renders `✓ MARK SELECTED READY (N)`.
   - If user selected ONLY pending items: renders `▶ START SELECTED (N)`.
   - If NO items selected: contextually renders ticket-level `Start Cooking Next` or `Mark Order Served`.
4. **Thermal KOT Print Action (`handlePrintKot`, lines 335-410):**
   - Constructs `IKitchenTicket` payload with round number, supplementary flag, station routing, and special notes.
   - Invokes `kotPrintService.printTicket`.
5. **Popovers & Dialogs:**
   - Chef Assignment Dropdown (`User` icon): Lists active kitchen staff with current order counts.
   - Priority Selector: Allows manual override to `normal`, `high`, or `critical`.
   - Notes Editor Dialog: Edits kitchen-wide notes or chef-specific prep notes.
   - Pause Order Dialog: Prompts for pause reason (e.g. "Customer requested delay").
   - Timeline Drawer (`OrderTimeline`): Shows full event sequence.

---

### FILE 3: `src/shared/services/kitchenService.ts` (587 lines)

#### 1. Purpose & Scope
Enterprise kitchen operations service. Houses domain business logic for recipe validation, automated station routing, course inference, chef load calculation, announcement management, and shift tracking.

#### 2. Key Exported Functions
1. **`validateRecipeIngredients(tenantId, orderItems)` (lines 24-115):**
   - Queries `restaurants/{tenantId}/menu/default/items/{itemId}/ingredients`.
   - Reads linked inventory stock from `restaurants/{tenantId}/inventory/{ingDoc.id}`.
   - Computes `requiredQty = quantityPerUnit * count`.
   - Flags ingredient status as `'available'`, `'low'`, or `'out'`.
   - Sets `canPrepare = false` if any ingredient is out of stock.
2. **`isKitchenStaffRole(role)` (lines 125-135):**
   - Validates if an employee role qualifies as kitchen staff:
     - `'kitchen'`, `'chef'`, `'kitchen_staff'`, `'cook'`, `'head_chef'`, `'line_cook'`.
3. **`filterKitchenStaff(employees)` (lines 137-142):**
   - Filters active employees matching eligible kitchen roles.
4. **`deriveChefAvailability(employees, orders)` (lines 145-205):**
   - Maps each chef to: `currentLoad` (active orders), `ordersCompleted`, `avgCookTimeMinutes`, and `status` (`'available'`, `'busy'`, `'offline'`).
5. **`suggestBestChef(chefs)` (lines 207-215):**
   - Selects the eligible chef with the minimum current active load.
6. **`inferStationForItem(itemName, category)` (lines 295-325):**
   - Keyword regex matching:
     - Tandoor: `/tandoor|tikka|kebab|naan|roti|kulcha|paratha/i`
     - Chinese: `/chinese|noodle|fried rice|manchurian|chilli|schezwan|momos|dim sum/i`
     - Beverages: `/beverage|drink|juice|shake|tea|coffee|chai|soda|mojito|lassi/i`
     - Desserts: `/dessert|sweet|ice cream|cake|jamun|brownie|halwa|pastry/i`
     - Starters: `/starter|appetizer|snack|soup|salad|roll|crispy|fry|fries|wings/i`
     - Fallback: `'Main Course'`.
7. **`inferCourseForItem(itemName, category)` (lines 280-293):**
   - Categorizes dishes into: `'Starters'`, `'Main Course'`, `'Desserts'`, `'Beverages'`.
8. **`resolveItemPreparationStatus(item, parentOrderStatus)` (lines 330-365):**
   - Strictly enforces item independence:
     - Explicit item status (`READY`, `PREPARING`, `SERVED`, `ON_HOLD`, `CANCELLED`, `NOT_STARTED`).
     - Explicit item timestamps (`readyAt`, `servedAt`, `pausedAt`, `preparationStartedAt`).
     - Defaults to `NOT_STARTED` even if parent order is `PREPARING`.
9. **`calculateDerivedOrderStatus(items, currentStatus)` (lines 378-400):**
   - Computes parent order status from active item states:
     - All served -> `SERVED`
     - All ready -> `READY`
     - Any ready -> `PARTIALLY_READY`
     - Any cooking -> `PREPARING`
     - Else -> `ACCEPTED` (or original `NEW`/`PLACED`).
10. **`calculateKitchenLoad(activeOrderCount, maxCapacity)` (lines 405-445):**
    - Returns load percentage, color, and suggestion:
      - `<40%`: Normal (`emerald`)
      - `<60%`: Moderate (`yellow`)
      - `<80%`: Busy (`orange`)
      - `<95%`: High Load (`red`)
      - `>=95%`: Overloaded (`red`).
11. **`predictBatchQuantity(itemName, historicalOrders, hour, day)` (lines 450-515):**
    - Heuristic batch forecasting algorithm based on historical hourly and day-of-week consumption patterns.

---

### FILE 4: `src/shared/services/kotService.ts` (412 lines)

#### 1. Purpose & Scope
Canonical Kitchen Order Ticket (KOT) service. Manages deterministic ticket creation, sequential number generation, multi-station ticket splitting, and KOT Firestore persistence.

#### 2. Key Functions & Workflows
1. **`getDeterministicTicketId(orderId, round)`:**
   - Computes `KOT-${cleanOrderId}-R${round}` to guarantee idempotent KOT generation.
2. **`getNextTicketNumber(tenantId)`:**
   - Queries latest ticket from `restaurants/{tenantId}/kitchenTickets` ordered by `createdAt desc`.
   - Returns next sequential integer starting from `#101`.
3. **`createKotsForOrder(tenantId, order, options)`:**
   - Evaluates if order items belong to multiple stations.
   - Generates station-specific KOT tickets if configured, or a unified kitchen ticket.
   - Writes to `restaurants/{tenantId}/kitchenTickets/{ticketId}` with `printStatus = 'unprinted'`.
4. **`subscribeToKitchenTickets(tenantId, callback)`:**
   - Real-time snapshot listener on `restaurants/{tenantId}/kitchenTickets`.

---

### FILE 5: `src/shared/services/kotPrintService.ts` (327 lines)

#### 1. Purpose & Scope
Thermal print formatting engine. Formats KOT payloads into ESC/POS thermal printer commands or browser-printable HTML for 80mm and 58mm thermal receipt rolls.

#### 2. Key Features
- Dynamic header: Restaurant name, Table number, Ticket number (`KOT #105`), Round badge (`INITIAL ORDER` vs `SUPPLEMENTARY KOT (ROUND #2)`).
- Duplicate / Reprint banner: Displays `*** DUPLICATE / REPRINT #N ***` if `printCount > 0`.
- Itemized listing: Index, Quantity, Item name with `[V]` / `[NV]` indicators, item-level modifiers/notes, station tag.
- Special instructions box: Emphasized warning block for allergy or cooking notes.
- Footer: Waiter name, timestamp, and page cut command.

---

### FILE 6: `src/features/kitchen-dashboard/utils/kitchenMetrics.ts` (264 lines)

#### 1. Purpose & Scope
Pure mathematical and timing utilities for KDS operations. Fully side-effect-free.

#### 2. Key Functions
1. **`calculateSmartPriority(order)`:**
   - Highest-priority rule engine:
     1. Manual override (`priorityOverride === true`).
     2. Rush flag (`isRush === true`) -> `'critical'`.
     3. Delivery deadline (<15m -> `'critical'`, <30m -> `'high'`).
     4. VIP customer -> `'critical'`.
     5. Waiting time (>15m -> `'critical'`, >10m -> `'high'`).
     6. Large order (>6 items) -> `'high'`.
     7. Default -> `'normal'`.
2. **`formatElapsedSeconds(seconds)`:**
   - Formats seconds into `MM:SS`.
3. **`getElapsedColor(seconds)`:**
   - 5-tier color scale: 0-5m (`emerald`), 5-10m (`yellow`), 10-15m (`orange`), 15-20m (`red`), 20m+ (`red animate-pulse`).
4. **`getPrepTimeMinutes(order)` & `getTotalTimeMinutes(order)`:**
   - Computes exact duration between timeline events (`ACCEPTED` -> `READY` and `ORDER_CREATED` -> `DELIVERED`).

---

### FILE 7: `src/apps/owner/kitchen/KitchenInventoryPage.tsx` (1,275 lines)

#### 1. Purpose & Scope
Full kitchen pantry and raw ingredients management. Tracks stock levels, units of measure, minimum thresholds, reorder points, storage locations, stock movement history, and quick adjustments.

#### 2. Features & Firestore Operations
- **Collection:** `restaurants/{tenantId}/inventory/{ingredientId}`
- **Subcollection:** `restaurants/{tenantId}/inventory/{ingredientId}/movements`
- **12 Pantry Essentials Quick Setup:** Red Onions, Tomatoes, Cooking Oil, Basmati Rice, Paneer, Chicken Breast, Garlic, etc.
- **Stock Adjustment Modal:** Allows positive refills (`type = 'purchase' | 'manual_add'`) or negative deductions (`type = 'waste' | 'spoilage' | 'manual_remove'`) with notes and staff attribution.
- **Stock Status Filter:** `'all'`, `'in_stock'`, `'low_stock'`, `'out_of_stock'`.
- **Category Filter:** `'All'`, `'Vegetables'`, `'Dairy'`, `'Meat'`, `'Dry Goods'`, `'Spices'`.

---

### FILE 8: `src/apps/owner/kitchen/KitchenMenuControl.tsx` (525 lines)

#### 1. Purpose & Scope
Kitchen menu control console. Allows chefs to 86 items, manage batch production servings, and view ingredient-level availability warnings.

#### 2. Key Functions
- Real-time snapshot listener on `restaurants/{tenantId}/menu/default/items`.
- **Instant Availability Toggle (`handleToggleItemAvailability`):**
  - Toggles `isAvailable` and `available` on the Firestore menu document.
  - Automatically pushes immediate updates to Customer QR ordering and Waiter tablets.
- **Batch Servings Adjustment:**
  - Direct numeric input for `availableServings`.

---

### FILE 9: `src/apps/owner/kitchen/KitchenStationsLiveBar.tsx` (145 lines)

#### 1. Purpose & Scope
Horizontal live station monitoring bar. Aggregates active items across 6 default stations:
1. Starters (`UtensilsCrossed` icon, emerald)
2. Tandoor (`Flame` icon, orange)
3. Chinese (`UtensilsCrossed` icon, amber)
4. Main Course (`Soup` icon, rose)
5. Beverages (`Coffee` icon, amber)
6. Desserts (`Cake` icon, purple)

#### 2. Interactive Behavior
- Computes total items and actively cooking items per station.
- Shows live pulse dot (`bg-amber-500 animate-pulse` when busy, `bg-emerald-500` when normal, `bg-stone-300` when idle).
- Clicking any station activates `stationFilter` and switches active tab to Station View.

---

### FILE 10: `src/apps/owner/kitchen/WalkInOrderModal.tsx` (332 lines)

#### 1. Purpose & Scope
Modal allowing kitchen staff or counter operators to create manual walk-in or takeaway orders directly on the KDS.

#### 2. Workflow & Data Generation
- Inputs: Table number (or Takeaway toggle), Customer name, Dish selections (+ / - count), Kitchen notes.
- Generates `orderId: "ORD-" + Date.now().toString().slice(-8)`.
- Prepopulates items with `status = 'NOT_STARTED'`, inferred course, and inferred station.
- Writes new order document to `restaurants/{tenantId}/orders/{orderId}`.

---

### FILE 11: `src/apps/owner/kitchen/LivePreparedInventory.tsx` (512 lines)

#### 1. Purpose & Scope
Pre-cooked batch inventory tracker. Dedicated to items produced in batches (e.g. Biryani, Dal Makhani, Gravies, Soups, Desserts).

#### 2. Key Actions
- Refill Batch (`onPrepareBatch`): Deducts raw ingredients via `inventoryService` and increments available servings.
- Direct Portion Adjustments: Quick +1 / -1 / +10 buttons.
- Waste Logging: Records discarded portions with reasons in `restaurants/{tenantId}/preparedBatchesHistory`.

---

### FILE 12: `src/apps/owner/kitchen/BulkActionsToolbar.tsx` (101 lines)

#### 1. Purpose & Scope
Floating action bar docked at the bottom of the screen when multiple orders are selected.

#### 2. Action Controls
- Select All / Clear Selection toggle (`CheckSquare` / `Square`).
- Action Buttons:
  - `Accept` -> Dispatches `ACCEPTED`
  - `Start Cooking` -> Dispatches `PREPARING`
  - `Mark Ready` -> Dispatches `READY`
  - `Archive` -> Dispatches `ARCHIVED`
  - `Cancel` (`X` icon).

---

### FILE 13: `src/apps/owner/kitchen/OrderHistoryTab.tsx` (261 lines)

#### 1. Purpose & Scope
Historical order browser. Provides multi-faceted filters:
- Search input (Order ID or dish name)
- Assigned Chef filter dropdown
- Waiter filter dropdown
- Table number filter dropdown
- Status filter dropdown
- Date range filter: `'all'`, `'today'`, `'week'`, `'month'`
- 10-item pagination with chronological descending sort.

---

### FILE 14: `src/apps/owner/kitchen/ItemHistoryTab.tsx` (241 lines)

#### 1. Purpose & Scope
Dish-level performance analytics tab.
- Calculates total orders and volume served per menu item.
- Calculates average preparation time in minutes.
- Calculates peak ordering hour (e.g. `1:00 PM`, `8:00 PM`).
- Visualizes hourly volume distribution.

---

### FILE 15: `src/apps/owner/kitchen/ChefPerformanceTab.tsx` (211 lines)

#### 1. Purpose & Scope
Chef speed and productivity leaderboard.
- Filters kitchen employees from `employees` collection.
- Calculates per chef: Completed orders, Delayed orders, Average cook time, Fastest/Slowest cook times, Currently active orders, On-time percentage rate.
- Displays customer satisfaction rating from `restaurants/{tenantId}/satisfactionRatings`.

---

### FILE 16: `src/apps/owner/kitchen/KitchenTimelineTab.tsx` & `OrderTimeline.tsx` (296 lines combined)

#### 1. Purpose & Scope
Real-time audit trail and event ledger.
- Combines events from order lifecycle timelines (`order.timeline`) and batch inventory movements (`preparedBatchesHistory`).
- Displays chronological feed with user attributions, timestamps, and status advancement tags.

---

### FILE 17: `src/apps/owner/kitchen/KitchenSettingsPage.tsx` (89 lines)

#### 1. Purpose & Scope
Configuration and rules management screen.
- Configures: Display Settings, SLA Targets, Notification Preferences, Station Configuration, Shift Rules, Capacity Settings.

---

### FILE 18: `src/shared/services/voiceNotificationService.ts` (145 lines)

#### 1. Purpose & Scope
Audio and voice notification event queue.
- Events: `NEW_ORDER`, `ORDER_READY`, `ORDER_DELAYED`, `ORDER_CANCELLED`, `RUSH_ORDER`, `SPECIAL_INSTRUCTION`, `STATION_BOTTLENECK`, `CHEF_ASSIGNED`.
- Manages subscription handlers, audio queueing, and acknowledgement tracking.
