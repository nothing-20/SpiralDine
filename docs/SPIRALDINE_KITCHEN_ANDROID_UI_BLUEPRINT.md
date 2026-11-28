# SPIRALDINE KITCHEN DASHBOARD: NATIVE ANDROID UI & UX BLUEPRINT

**Document Version:** 1.0.0  
**Audit Date:** November 18, 2026  
**Auditor Roles:** Principal Mobile UI/UX Architect, Jetpack Compose Design System Lead  
**Scope:** Design tokens, component hierarchies, responsive tablet/phone breakpoints, ticket card architecture, and interactive behaviors for native Android Jetpack Compose KDS.

---

## 1. DESIGN SYSTEM & COLOR TOKENS

The native Android Kitchen application aligns the web design with SpiralDine's official brand identity while maintaining high contrast and readability under commercial kitchen lighting:

| Token Name | Hex Value | Jetpack Compose Definition | Usage |
| :--- | :--- | :--- | :--- |
| **KdsPrimary** | `#183B2B` | `Color(0xFF183B2B)` | Primary hero cards, active tab backgrounds, main action buttons. |
| **KdsBrandTeal** | `#123F46` | `Color(0xFF123F46)` | Official SpiralDine Deep Teal, header accents, brand navigation rail. |
| **KdsGoldAccent** | `#C69B55` | `Color(0xFFC69B55)` | Official Champagne Gold, badge borders, VIP stars, ready highlights. |
| **KdsBackground** | `#F7F4EE` | `Color(0xFFF7F4EE)` | Main kitchen dashboard background surface. |
| **KdsCardSurface** | `#FFFFFF` | `Color(0xFFFFFFFF)` | Ticket cards, modal surfaces, and container backgrounds. |
| **KdsBorderLight** | `#E3DED5` | `Color(0xFFE3DED5)` | Standard card borders and dividers. |
| **KdsStatusCooking**| `#D79A24` | `Color(0xFFD79A24)` | Preparing / Cooking status dot, amber timer, cooking action button. |
| **KdsStatusReady** | `#287A55` | `Color(0xFF287A55)` | Ready to serve status dot, emerald badge, ready action button. |
| **KdsStatusDelayed**| `#DC2626` | `Color(0xFFDC2626)` | Delayed order SLA alert, red border ring, critical priority badge. |
| **KdsFireRed** | `#C84A38` | `Color(0xFFC84A38)` | Terracotta "Start Cooking" action button. |
| **KdsTextDark** | `#18201D` | `Color(0xFF18201D)` | Primary high-contrast text for table numbers and dish names. |
| **KdsTextMuted** | `#71717A` | `Color(0xFF71717A)` | Timestamps, order IDs, and secondary captions. |

---

## 2. RESPONSIVE FORM FACTORS & BREAKPOINTS

Kitchen Display Systems are deployed across diverse hardware in commercial restaurants:
- **10-Inch & 12-Inch Kitchen Tablets (Wall/Arm Mounted, Landscape):** Primary KDS target.
- **8-Inch Expediter Tablets (Handheld/Pass):** Line expediter and runner target.
- **6-Inch Kitchen Smartphones:** Line cook pocket view.

```mermaid
flowchart TD
    DEVICE{Screen Width}
    DEVICE -->|>= 840dp Large Tablet| LANDSCAPE[4-Column Grid + Navigation Rail + Fixed Station Bar]
    DEVICE -->|600dp - 839dp Medium Tablet| MEDIUM[2-Column Grid + Collapsible Drawer]
    DEVICE -->|< 600dp Compact Phone| PHONE[Single Column Vertical Stack + Bottom Navigation Bar]
```

### Layout Specifications by Form Factor:
1. **Large Tablet (Landscape, Width >= 840dp):**
   - Left Navigation Rail (`NavigationRail`): 72dp width, showing icons for KDS, Inventory, 86 Menu, Performance, Settings.
   - Top Header Bar: Title, live clock, search bar, notification bell, user profile pill.
   - Top Summary Row: 4 equal cards in a single horizontal row (`Row(Modifier.weight(1f))`).
   - Tabs & Filters: Horizontal scrolling chips.
   - Ticket Canvas: `LazyVerticalGrid(GridCells.Adaptive(minSize = 310.dp))` rendering 3-4 columns.
   - Bottom Live Station Bar: Fixed horizontal bar displaying all 6 stations with live counts.
2. **Compact Phone (Portrait, Width < 600dp):**
   - Bottom Navigation Bar (`NavigationBar`): KDS, Inventory, Menu, Settings.
   - Summary Row: 2x2 grid (`GridCells.Fixed(2)`).
   - Ticket Canvas: `LazyColumn` with full-width cards.

---

## 3. TICKET CARD COMPONENT ARCHITECTURE (`KitchenTicketCard.kt`)

```
+-------------------------------------------------------------------+
| [Utensils]  Table TBL-02                       [Clock] 08:45 min  |
|             # ORD-20261118-A8F1                     [Normal Pill] |
|             [Add-on Badge]                                        |
+-------------------------------------------------------------------+
|  [x] Starters (1)  ·  Main Course (2)                             |
|  ---------------------------------------------------------------  |
|  [ ] [1] Paneer Tikka                                [Play] START |
|          Mod: "Extra spicy, no onion"                             |
|          Station: Tandoor                                         |
|  ---------------------------------------------------------------  |
|  [x] [2] Chicken Biryani                             [Check] READY|
|          Station: Main Course                                     |
|  ---------------------------------------------------------------  |
|  [!] Special Instructions: "Nut allergy - please clean grill"      |
+-------------------------------------------------------------------+
| [Chef Avatar] Sai K.   [Notes] [Print] [More ...]                 |
| +---------------------------------------------------------------+ |
| |        [>] START COOKING (1)    |    [✓] MARK READY (1)       | |
| +---------------------------------------------------------------+ |
+-------------------------------------------------------------------+
```

### Component Hierarchy in Jetpack Compose:
1. **`ElevatedCard` Container:**
   - Background: `KdsCardSurface` (`#FFFFFF`).
   - Border: 1.dp solid `KdsBorderLight` (or `KdsStatusDelayed` with 1.5.dp border ring if delayed/critical).
   - Top Accent Strip: 4.dp colored top border corresponding to `STATUS_CONFIG` (`#287A55`, `#D79A24`, `#C84A38`).
2. **Header Row:**
   - Table Number: `Text(style = MaterialTheme.typography.titleMedium, fontWeight = Bold)`.
   - Order ID: `Text(fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = KdsTextMuted)`.
   - Live Seconds Counter: `Text` with `Icons.Default.Schedule`, updates every 1,000ms.
3. **Item Rows (`LazyColumn` or `Column` inside card):**
   - Multi-Selection Checkbox: `Checkbox` bound to item unique identifier.
   - Quantity Badge: Rounded box with dark text `Text("${item.count}x")`.
   - Dish Name & Modifiers: Bold dish name with modifier notes highlighted in amber/italics.
   - Individual Action Button: Single-click icon button to advance item:
     - `IconButton` with `Play` icon (Start Cooking).
     - `IconButton` with `Check` icon (Mark Ready).
4. **Card Footer & Split Action Button:**
   - Staff Avatar: Circle with chef initials.
   - Quick Action Icons: Thermal Print, Notes, More Options (`DropdownMenu`).
   - Dynamic Action Button:
     - If both pending and cooking items are checked -> `Row` with split buttons: `Button(Start)` and `Button(Ready)`.
     - If only cooking checked -> Full-width `Button("✓ MARK SELECTED READY (${count})")`.
     - If no items checked -> Contextual `Button("Start Next")` or `Button("Mark Served")`.

---

## 4. SOUND & HAPTIC INTERACTION SPECIFICATION

Kitchen environments are noisy; visual cues must be reinforced with distinct audio feedback:

1. **New Incoming Order Chime:**
   - Trigger: New document inserted into `restaurants/{tenantId}/orders`.
   - Audio Asset: `res/raw/kds_bell_new_order.ogg` (Double high-pitch bell tone, 85dB volume).
   - Haptic Feedback: Heavy double pulse on handheld expediter devices.
2. **Delayed Order Warning Alert:**
   - Trigger: Ticket elapsed time crosses `estimatedPrepTime` (15 minutes).
   - Audio Asset: `res/raw/kds_alert_delayed.ogg` (Low urgent triple chime).
   - Visual Cue: Delayed card border pulses red; top summary delayed counter pulses.
3. **Order Ready Notification:**
   - Trigger: All items on order marked ready.
   - Audio Asset: `res/raw/kds_chime_ready.ogg` (Pleasant chime).
4. **Screen Awakeness (Keep Screen On):**
   - The KDS Activity enforces `window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)` to prevent Android tablets from entering sleep mode during restaurant service.

---

## 5. ANIMATIONS & TRANSITIONS

- **Item Completion Animation:** Marking an item ready triggers an animated checkmark expansion with a brief green fade (`animateColorAsState`).
- **Ticket Reordering:** When new orders arrive, `Modifier.animateItemPlacement()` smoothly shifts existing cards in the grid.
- **Card Exit:** When an order is marked `SERVED`, the card performs an alpha fade and scale-down transition (`AnimatedVisibility(exit = fadeOut() + shrinkVertically())`).
