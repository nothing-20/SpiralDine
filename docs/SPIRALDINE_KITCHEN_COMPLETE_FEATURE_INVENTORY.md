# SPIRALDINE KITCHEN DASHBOARD: COMPLETE FEATURE & UI INVENTORY

**Document Version:** 1.0.0  
**Audit Date:** November 18, 2026  
**Auditor Roles:** Lead Frontend Engineer, Mobile UI Architect, QA Release Lead  
**Scope:** Every screen, subsection, modal, tab, dropdown, filter, and clickable element in the SpiralDine Kitchen Display System.

---

## 1. COMPREHENSIVE SCREEN & SUBSECTION INVENTORY

The Web Kitchen Dashboard consists of 8 primary operational routes and 6 internal tab views:

### 1.1 Main Real-Time KDS (`/dashboard/kitchen`)
- **Header Section:**
  - Title: *"Kitchen Dashboard"* & Subtitle: *"Live kitchen orders • Prepare, track and serve with ease"*.
  - Global Search Input: Filter by table number, order ID, customer name, chef name, or dish name (with `Ctrl + K` badge).
  - Bell Notification Button: Displays badge counter for delayed items (`summaryMetrics.delayedItemsCount`).
  - Logged-in Staff Badge: Avatar circle (initials), display name, and `"HEAD CHEF"` subtitle.
- **Top Summary Metric Cards (4 Cards):**
  1. *Active Orders:* Dark green hero card (`#183B2B`), live count of open tickets, `Utensils` icon.
  2. *Items Cooking:* White card, live count of dishes actively in `PREPARING` state, `Clock` icon (amber).
  3. *Ready to Serve:* White card, live count of dishes in `READY` state awaiting pickup, `Check` icon (emerald).
  4. *Delayed:* White/Red card (pulsing red icon if > 0), live count of items exceeding SLA target (>12-15 min), `Hourglass` icon.
- **Main View Navigation Tabs (6 Tabs):**
  1. `Table View` (`LayoutGrid` icon): Displays active orders grouped by dining table as interactive ticket cards.
  2. `Station View` (`Layers` icon): Columns for Tandoor, Chinese, Starters, Main Course, Beverages, Desserts.
  3. `Course View` (`UtensilsCrossed` icon): Groups active dishes by Starters, Main Course, Desserts, Beverages.
  4. `Order Queue` (`ListOrdered` icon): Linear FIFO timeline view of all orders in queue.
  5. `Completed` (`CheckCircle2` icon): Historical completed orders for the current service day with Recall button.
  6. `Prepared Inventory` (`Soup` icon): Batch production servings and pre-cooked stock monitoring.
- **Quick Status Filter Pills:**
  - `All Orders (N)`
  - `Preparing (N)`
  - `✓ Ready (N)`
  - `⏸ On Hold (N)`
  - `⚠️ Delayed (N)`
- **Header View Controls:**
  - Layout Mode Toggle: Grid View (`LayoutGrid`) vs List View (`List`).
  - Action Button: `+ New Order (Walk-in)` (`Plus` icon, opens walk-in creation modal).
- **Bottom Live Bar:**
  - `KitchenStationsLiveBar`: 6 station chips with live item counts, cooking counts, and pulsing busy dots.

---

## 2. EXHAUSTIVE CLICKABLE ELEMENTS & INTERACTIONS INVENTORY

The table below catalogs every clickable control, button, dropdown, and interactive trigger in the entire Kitchen system:

| UI Element | Screen / Component | User Action | Function Triggered | Visual & UI Result | Database / Firestore Effect | Authorized Role |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **Search Input** | Header Bar | Type text | `setSearchQuery(e.target.value)` | Filters tickets in real-time across all views | None (Client-side) | All Kitchen Staff |
| **Notification Bell** | Header Bar | Click | Opens notification dropdown / view | Highlights delayed orders | None | All Kitchen Staff |
| **Table View Tab** | Nav Tabs Bar | Click | `handleTabChange('table')` | Switches view to multi-column ticket grid | None (`?tab=table` query param) | All Kitchen Staff |
| **Station View Tab** | Nav Tabs Bar | Click | `handleTabChange('station')` | Displays 6 station columns | None (`?tab=station` query param) | All Kitchen Staff |
| **Course View Tab** | Nav Tabs Bar | Click | `handleTabChange('course')` | Displays 4 course columns (Starters, Mains...) | None (`?tab=course` query param) | All Kitchen Staff |
| **Order Queue Tab** | Nav Tabs Bar | Click | `handleTabChange('queue')` | Displays linear FIFO sequence | None (`?tab=queue` query param) | All Kitchen Staff |
| **Completed Tab** | Nav Tabs Bar | Click | `handleTabChange('completed')` | Displays completed tickets archive | None (`?tab=completed` query param)| All Kitchen Staff |
| **Prepared Inv Tab**| Nav Tabs Bar | Click | `handleTabChange('inventory')`| Displays batch inventory tracker | None (`?tab=inventory` query param)| All Kitchen Staff |
| **All Orders Pill** | Filter Pills Bar | Click | `setFilterStatus('all')` | Shows all active tickets | None (Client-side) | All Kitchen Staff |
| **Preparing Pill** | Filter Pills Bar | Click | `setFilterStatus('preparing')` | Filters to orders containing `PREPARING` | None (Client-side) | All Kitchen Staff |
| **Ready Pill** | Filter Pills Bar | Click | `setFilterStatus('ready')` | Filters to orders containing `READY` | None (Client-side) | All Kitchen Staff |
| **On Hold Pill** | Filter Pills Bar | Click | `setFilterStatus('on_hold')` | Filters to orders containing `ON_HOLD` | None (Client-side) | All Kitchen Staff |
| **Delayed Pill** | Filter Pills Bar | Click | `setFilterStatus('delayed')` | Filters to orders exceeding SLA duration | None (Client-side) | All Kitchen Staff |
| **Grid View Icon** | Filter Right Bar | Click | `setViewMode('grid')` | Renders multi-column responsive grid | None (Local state) | All Kitchen Staff |
| **List View Icon** | Filter Right Bar | Click | `setViewMode('list')` | Renders single-column vertical stack | None (Local state) | All Kitchen Staff |
| **+ New Order Btn** | Filter Right Bar | Click | `setIsWalkInModalOpen(true)` | Opens Walk-In / Takeaway Modal | None (Modal trigger) | Kitchen, Manager, Owner |
| **Item Checkbox** | `KitchenTicket.tsx` | Click | `toggleItemCheckbox(identifier)`| Toggles item selection for bulk card actions | None (Component state) | All Kitchen Staff |
| **Select All Btn** | `KitchenTicket.tsx` | Click | `selectAllUnserved()` | Selects all unserved items in ticket | None (Component state) | All Kitchen Staff |
| **Item Start Btn** | `KitchenTicket.tsx` | Click | `onItemStatusUpdate(orderId, id, 'PREPARING')` | Item badge changes to Cooking (amber) | Updates `items[i].status = 'PREPARING'` & `timeline` | All Kitchen Staff |
| **Item Ready Btn** | `KitchenTicket.tsx` | Click | `onItemStatusUpdate(orderId, id, 'READY')` | Item badge changes to Ready (green) | Updates `items[i].status = 'READY'` & deducts batch stock | All Kitchen Staff |
| **Split Start (N)**| `KitchenTicket.tsx` | Click | `onBulkItemStatusUpdate(ids, 'PREPARING')` | Starts all selected pending items | Batch updates `items[i].status = 'PREPARING'` | All Kitchen Staff |
| **Split Ready (M)**| `KitchenTicket.tsx` | Click | `onBulkItemStatusUpdate(ids, 'READY')` | Marks all selected cooking items ready | Batch updates `items[i].status = 'READY'` | All Kitchen Staff |
| **Mark Selected Ready**| `KitchenTicket.tsx`| Click | `onBulkItemStatusUpdate(ids, 'READY')` | Advances all selected cooking items | Updates `items` & recalculates parent status | All Kitchen Staff |
| **Accept Order** | `KitchenTicket.tsx` | Click | `onStatusUpdate(orderId, 'ACCEPTED')` | Order status changes to `ACCEPTED` | Updates `orders/{id}.status = 'ACCEPTED'` | All Kitchen Staff |
| **Start Cooking** | `KitchenTicket.tsx` | Click | `onStatusUpdate(orderId, 'PREPARING')`| Order status changes to `PREPARING` | Updates `orders/{id}.status = 'PREPARING'` | All Kitchen Staff |
| **Mark Ready** | `KitchenTicket.tsx` | Click | `onStatusUpdate(orderId, 'READY')` | Order status changes to `READY` | Updates `orders/{id}.status = 'READY'` | All Kitchen Staff |
| **Mark Served** | `KitchenTicket.tsx` | Click | `onStatusUpdate(orderId, 'SERVED')` | Order moves to completed/served | Updates `orders/{id}.status = 'SERVED'` | Waiter, Kitchen, Manager |
| **Thermal Print** | `KitchenTicket.tsx` | Click | `handlePrintKot(e)` | Dispatches thermal print to PrintBridge/ESC-POS | Updates `kitchenTickets/{id}.printCount++` | All Kitchen Staff |
| **Assign Chef** | `KitchenTicket.tsx` | Select chef | `onAssignChef(orderId, chefId, chefName)` | Chef initials appear on ticket card | Updates `orders/{id}.assignedChefId` | Kitchen, Manager, Owner |
| **Unassign Chef** | `KitchenTicket.tsx` | Click | `onUnassignChef(orderId)` | Removes chef attribution | Clears `assignedChefId` & `Name` | Kitchen, Manager, Owner |
| **Pause Order** | `KitchenTicket.tsx` | Click + confirm | `onPauseOrder(orderId, reason)` | Ticket turns amber; status `PAUSED` | Updates `orders/{id}.status = 'PAUSED'` | Kitchen, Manager, Owner |
| **Resume Order** | `KitchenTicket.tsx` | Click | `onResumeOrder(orderId)` | Ticket returns to `PREPARING` | Updates `orders/{id}.status = 'PREPARING'` | Kitchen, Manager, Owner |
| **Recall Order** | `KitchenTicket.tsx` | Click | `onRecallOrder(orderId, reason)` | Completed order re-enters `PREPARING` | Updates `orders/{id}.status = 'PREPARING'` | Kitchen, Manager, Owner |
| **Update Notes** | `KitchenTicket.tsx` | Save text | `onUpdateNotes(orderId, type, text)` | Note icon updates with badge | Updates `kitchenNotes` or `chefNotes` | All Kitchen Staff |
| **Set Priority** | `KitchenTicket.tsx` | Select priority | `onUpdatePriority(orderId, priority)`| Card border highlights (red for Critical) | Updates `priority` & `priorityOverride = true` | Kitchen, Manager, Owner |
| **Timeline Icon** | `KitchenTicket.tsx` | Click | `setShowTimeline(true)` | Opens chronological lifecycle drawer | None (UI Drawer) | All Kitchen Staff |
| **Fire Course Btn**| Course View | Click | Fires all items in that course | All items in column set to `PREPARING` | Bulk updates items across multiple orders | All Kitchen Staff |
| **Station Live Chip**| Bottom Bar | Click | Selects station & filters tickets | Shows only tickets for that station | None (Client-side) | All Kitchen Staff |
| **Bulk Accept** | Floating Toolbar | Click | `onRequestAction('ACCEPTED')` | All selected orders accepted | Batch updates `status = 'ACCEPTED'` | All Kitchen Staff |
| **Bulk Cooking** | Floating Toolbar | Click | `onRequestAction('PREPARING')`| All selected orders start cooking | Batch updates `status = 'PREPARING'` | All Kitchen Staff |
| **Bulk Ready** | Floating Toolbar | Click | `onRequestAction('READY')` | All selected orders marked ready | Batch updates `status = 'READY'` | All Kitchen Staff |
| **Bulk Archive** | Floating Toolbar | Click | `onRequestAction('ARCHIVED')` | Orders archived from active board | Batch updates `status = 'ARCHIVED'` | Manager, Owner |
| **Create Walk-in**| Walk-in Modal | Submit form | `handleCreateOrder(e)` | Closes modal; order appears on KDS | `setDoc` to `restaurants/{id}/orders/{orderId}`| Kitchen, Manager, Owner |
| **86 Menu Item** | Menu Control | Toggle switch | `handleToggleItemAvailability(id)` | Item toggles available/unavailable | Updates `menu/{id}.isAvailable = false` | Kitchen, Manager, Owner |
| **Prepare Batch** | Live Prepared Inv | Submit batch | `handlePrepareBatch(item, size)` | Portions added; ingredients deducted | Updates `menu/{id}.availableServings` + inventory | All Kitchen Staff |
| **Waste Portions**| Live Prepared Inv | Submit waste | `handleAdjustPortions(item, -N, 'waste')` | Portions reduced; waste log saved | Updates `availableServings` + `preparedBatchesHistory` | Kitchen, Manager, Owner |
| **Refill Stock** | Inventory Page | Submit refill | `handleRecordMovement('purchase')` | Stock level increments | Updates `inventory/{id}.currentStock` + `movements` | Kitchen, Manager, Owner |
| **Deduct Waste** | Inventory Page | Submit waste | `handleRecordMovement('spoilage')` | Stock level decrements | Updates `inventory/{id}.currentStock` + `movements` | Kitchen, Manager, Owner |

---

## 3. MODALS, DIALOGS & OVERLAYS INVENTORY

### 3.1 Walk-In / Takeaway Order Modal (`WalkInOrderModal.tsx`)
- **Trigger:** `+ New Order (Walk-in)` button in the header bar.
- **Fields:**
  - Table Selector: Numeric input (default `"1"`).
  - Order Type Toggle: Dine-In vs Takeaway.
  - Customer Name: Text input (default `"Walk-in Guest"`).
  - Menu Item Selector: Multi-item list with item name, price, veg/non-veg tag, and `[-] [Count] [+]` quantity steppers.
  - Special Instructions / Kitchen Notes: Multi-line textarea.
  - Order Summary Box: Subtotal, Estimated Taxes (5%), Grand Total.
- **Actions:**
  - Cancel (`X` button or `"Cancel"` button).
  - Create Order (`"Create & Send to Kitchen"` button): Validates at least 1 item is selected, assigns unique order item IDs, infers stations, and inserts order document.

### 3.2 Bulk Actions Confirmation Dialog (`IBulkConfirmDialog`)
- **Trigger:** Clicking any action button on the floating `BulkActionsToolbar`.
- **Content:** Displays count of affected orders and the target status transition.
- **Actions:**
  - `"Cancel"`: Aborts operation.
  - `"Confirm Update"`: Executes atomic Firestore batch write across all selected document references.

### 3.3 Pause Order Dialog
- **Trigger:** `Pause Order` in the Ticket card's `MoreHorizontal` menu.
- **Content:** Prompt input for pause reason (e.g. "Customer requested delay", "Waiting for missing ingredient").
- **Actions:**
  - `"Cancel"`.
  - `"Confirm Pause"`: Sets `orders/{id}.status = 'PAUSED'` and stores `pauseReason`.

### 3.4 Notes Editor Dialog
- **Trigger:** `Edit Notes` in the Ticket card's `MoreHorizontal` menu.
- **Content:** Two tabs:
  1. *Kitchen Notes:* Visible to all kitchen stations.
  2. *Chef Notes:* Specific preparation instructions for the assigned cook.
- **Actions:**
  - `"Save Notes"`: Writes updated strings to Firestore.

### 3.5 Priority Override Modal
- **Trigger:** `Change Priority` in the Ticket card's `MoreHorizontal` menu.
- **Content:** Radio buttons for `Normal`, `High`, `Critical`.
- **Actions:**
  - `"Update Priority"`: Writes `priority` and sets `priorityOverride = true`.

### 3.6 Batch Preparation Modal (`LivePreparedInventory.tsx`)
- **Trigger:** `Prepare New Batch` button on a batch-production dish card.
- **Content:**
  - Dish name and currently available servings.
  - Target batch size stepper (e.g. 25, 50, 100 portions).
  - Linked ingredient requirements preview (checks whether enough stock exists in raw inventory).
- **Actions:**
  - `"Confirm Batch Preparation"`: Automatically deducts linked ingredients and adds finished servings.

### 3.7 Raw Ingredient Adjustment Modal (`KitchenInventoryPage.tsx`)
- **Trigger:** `Adjust Stock` (+ / -) button on any pantry item card.
- **Content:**
  - Current stock level and unit.
  - Movement Type selector: `Purchase Refill`, `Manual Count Correction`, `Kitchen Spoilage / Waste`.
  - Adjustment quantity input.
  - Movement notes text input.
- **Actions:**
  - `"Record Movement"`: Atomically updates `currentStock` and appends movement record.
