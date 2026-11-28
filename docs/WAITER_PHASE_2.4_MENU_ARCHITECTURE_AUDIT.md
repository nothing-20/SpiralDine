# SPIRALDINE WAITER — PHASE 2.4
# MENU BROWSING ARCHITECTURE AUDIT REPORT

**Module:** `:waiter`  
**Package:** `com.spiraldine.waiter`  
**Phase:** 2.4 — Menu Browsing Architecture Audit  
**Type:** READ-ONLY ARCHITECTURE AUDIT & TECHNICAL CONTRACT  
**Status:** COMPLETE & APPROVED FOR PHASE 2.4 IMPLEMENTATION  

---

## 1. EXECUTIVE SUMMARY

Phase 2.4 initiates the Menu Browsing subsystem for the SpiralDine Waiter Android application. 
The waiter application must enable floor staff to rapidly search, filter, inspect, and present menu items to diners, view real-time dish availability, and inspect variants and add-ons in preparation for order creation (Phase 2.5).

### Fundamental Architectural Requirement
The Waiter Android application **must not** create a duplicate menu database, mock repository, or divergent schema. It must consume the **exact authoritative menu data** already established, maintained, and operational across:
1. **Owner/Admin Web Dashboard** (`src/apps/owner/pages/MenuManagement.tsx`, `MenuVariantsTab.tsx`, `MenuAddonsTab.tsx`, `MenuCombosTab.tsx`).
2. **Customer Web/Mobile Application** (`src/apps/customer/pages/CustomerMenu.tsx`).
3. **Kitchen Display System (KDS)** (`src/apps/owner/kitchen/KitchenMenuControl.tsx`, `WaiterMenuAvailabilityPage.tsx`).
4. **Backend Order Processing Engine** (`api/orders/create.ts`, `src/shared/services/menuService.ts`).

### Key Security & Governance Guardrail
Although `firestore.rules` grants public read access to `restaurants/{tenantId}/menu/default/*` for customer QR-code ordering, the **Android Waiter client must never query Firestore directly**. Consistent with the core architectural rules verified in Phases 2.0 through 2.3:
- All Waiter data ingestion must flow through an authenticated backend endpoint: `GET /api/waiter/menu`.
- Requests must authenticate via the Waiter Firebase Auth Bearer token, verified via `verifyAuth()`.
- Tenant ID and Branch ID must be extracted from verified claims/session state—not trusted from client request parameters.
- Menu data must be cached locally in Room (`WaiterMenuEntity`, `WaiterCategoryEntity`, `WaiterVariantEntity`, `WaiterAddonEntity`) for offline-resilient, lightning-fast floor operations.

---

## 2. EXISTING AUTHORITATIVE MENU ARCHITECTURE

### 2.1 Component Landscape

```mermaid
flowchart TD
    subgraph Authoritative Cloud Firestore
        M_CAT["restaurants/{tenantId}/menu/default/categories/{catId}"]
        M_ITEM["restaurants/{tenantId}/menu/default/items/{itemId}"]
        M_VAR["restaurants/{tenantId}/menu/default/variants/{varId}"]
        M_ADD["restaurants/{tenantId}/menu/default/addons/{addonId}"]
        M_COMBO["restaurants/{tenantId}/menu/default/combos/{comboId}"]
    end

    subgraph Web Dashboards & Clients
        OWNER["Owner / Manager Web App<br/>(MenuManagement.tsx)"] -->|Write / Update| M_ITEM
        OWNER -->|Write / Update| M_CAT
        OWNER -->|Write / Update| M_VAR
        OWNER -->|Write / Update| M_ADD
        KITCHEN["Kitchen Display System<br/>(isKitchenAvailabilityUpdate)"] -->|Toggle Availability| M_ITEM
        CUST["Customer Web App<br/>(CustomerMenu.tsx)"] -->|Public Read| M_ITEM
    end

    subgraph Backend APIs
        ORD_API["api/orders/create.ts"] -->|Validate Price & Stock| M_ITEM
        WAITER_API["NEW: api/waiter/menu/index.ts<br/>(GET /api/waiter/menu)"] -->|Authenticated Scoped Read| M_CAT
        WAITER_API -->|Authenticated Scoped Read| M_ITEM
        WAITER_API -->|Authenticated Scoped Read| M_VAR
        WAITER_API -->|Authenticated Scoped Read| M_ADD
    end

    subgraph Android Waiter App
        WAITER_API -->|Encrypted HTTPS (Bearer Token)| REPO["WaiterMenuRepository"]
        REPO -->|Upsert Sync| ROOM[("Room SQLite Cache<br/>WaiterMenuDatabase")]
        ROOM -->|Flow<List<WaiterMenuItem>>| VM["MenuBrowsingViewModel"]
        VM -->|Compose State| UI["MenuBrowsingScreen (Jetpack Compose)"]
    end
```

---

## 3. FIRESTORE SCHEMA & CANONICAL PATHS

The authoritative collection path definitions are codified in [`src/shared/firebase/collections.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/src/shared/firebase/collections.ts) and [`src/shared/firebase/firestore.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/src/shared/firebase/firestore.ts).

All menu entities reside in subcollections scoped under the root restaurant document:
`restaurants/{tenantId}/menu/default/{subcollection}/{documentId}`

### 3.1 Document Schema Reference

| Subcollection | Document ID | Purpose |
| :--- | :--- | :--- |
| `categories` | Auto-generated ID (`CAT-xxx`) | Sections/groupings (e.g., Starters, Main Course, Beverages, Desserts). |
| `items` | Auto-generated ID (`ITEM-xxx`) | Individual dishes/products. |
| `variants` | Auto-generated ID (`VAR-xxx`) | Size/portion configurations (e.g., Small, Medium, Large, Half, Full). |
| `addons` | Auto-generated ID (`ADD-xxx`) | Extra ingredients, modifiers, or side additions (e.g., Extra Cheese, Truffle Dip). |
| `combos` | Auto-generated ID (`COMBO-xxx`) | Bundled dish packages with multiple item components. |

### 3.2 Canonical Field Contracts

#### 1. Menu Category (`IMenuCategory`)
Source: [`src/shared/domain/menu/types.ts#L1-L8`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/src/shared/domain/menu/types.ts#L1-L8)
```typescript
export interface IMenuCategory {
  id: string;              // Primary key
  name: string;            // Display title (e.g., "Main Course")
  description: string;     // Explanatory text
  displayOrder: number;    // Integer sort sequence (0-indexed)
  isActive: boolean;       // Operational category switch
  image: string;           // HTTPS URL to category thumbnail
}
```

#### 2. Menu Item (`IMenuItem`)
Source: [`src/shared/domain/menu/types.ts#L10-L59`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/src/shared/domain/menu/types.ts#L10-L59)
```typescript
export interface IMenuItem {
  id: string;                      // Document identifier
  name: string;                    // Dish name
  description: string;             // Detailed recipe/ingredients description
  categoryId: string;              // Foreign key to category document
  category: string;                // Category title (legacy redundancy)
  price: number;                   // Base price (in cents or primary currency subunit)
  discountPrice?: number;          // Optional promotional price (in cents)
  image: string;                   // CDN image URL
  imageUrl: string;                // Legacy alias for image URL
  preparationTime: number;         // Estimated prep time in minutes
  isVeg: boolean;                  // Dietary flag (true = Vegetarian)
  veg: boolean;                    // Legacy alias for isVeg
  isAvailable: boolean;            // Master availability switch
  available: boolean;              // Legacy alias for isAvailable
  isPublished: boolean;            // Visibility switch for customer/waiter menus
  isBestSeller: boolean;           // Highlight badge flag
  isRecommended: boolean;          // Recommendation flag
  spiceLevel: string;              // 'none' | 'mild' | 'medium' | 'hot'
  tags: string[];                  // Filter keywords (e.g. ['Gluten-Free', 'Chef Special'])
  station?: string;                // KOT station ('Grill', 'Pizza', 'Bar', 'Dessert')
  
  // Batch Prepared Food Management
  preparationMethod?: 'fresh' | 'batch';
  defaultBatchSize?: number;
  availableServings?: number;      // Depleting live inventory counter
  lowStockThreshold?: number;      // Low inventory warning threshold
  autoUnavailable?: boolean;       // Auto-mark unavailable when availableServings <= 0
  showServingsToStaff?: boolean;   // Display remaining count to floor staff
  allowRefill?: boolean;           // Indicates kitchen can prepare another batch
  productionMode?: 'On Demand' | 'Batch Production';
  
  // Auditing & Branch
  branchId?: string;               // Optional branch assignment
  createdAt?: string;
  updatedAt?: string;
}
```

#### 3. Menu Variant (`IMenuVariant`)
Source: [`src/shared/domain/menu/types.ts#L61-L71`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/src/shared/domain/menu/types.ts#L61-L71)
```typescript
export interface IMenuVariant {
  id: string;              // Unique variant ID
  itemId: string;          // Target item foreign key
  name: string;            // Variant label (e.g., 'Small (8")', 'Large (12")')
  price: number;           // Absolute price (in cents)
  priceOffset?: number;    // Optional offset relative to base item price
  isAvailable: boolean;    // Variant-specific stock flag
  createdAt?: string;
  updatedAt?: string;
}
```

#### 4. Menu Add-on (`IMenuAddon`)
Source: [`src/shared/domain/menu/types.ts#L73-L84`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/src/shared/domain/menu/types.ts#L73-L84)
```typescript
export interface IMenuAddon {
  id: string;                      // Unique add-on ID
  itemId?: string;                 // Target item foreign key (if scoped to one dish)
  name: string;                    // Add-on title (e.g., "Extra Jalapeños")
  price: number;                   // Additional price (in cents)
  isAvailable: boolean;            // Availability flag
  isGlobal?: boolean;              // True if applicable to all dishes or a category
  applicableItems?: string[];      // Array of itemIds this add-on attaches to
  createdAt?: string;
  updatedAt?: string;
}
```

#### 5. Menu Combo (`IMenuCombo`)
Source: [`src/shared/domain/menu/types.ts#L92-L106`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/src/shared/domain/menu/types.ts#L92-L106)
```typescript
export interface IMenuCombo {
  id: string;
  name: string;
  description: string;
  price: number;
  items: Array<{ itemId: string; itemName?: string; quantity: number }>;
  isAvailable: boolean;
  isPublished: boolean;
  image?: string;
}
```

---

## 4. EXISTING API CONTRACTS & SERVICES

### 4.1 Frontend Shared Service: `menuService.ts`
Located at [`src/shared/services/menuService.ts`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/src/shared/services/menuService.ts):
- Provides CRUD operations: `getMenuItems`, `createMenuItem`, `updateMenuItem`, `deleteMenuItem`, `batchUpdateAvailability`.
- Listens to changes via Firestore `onSnapshot` in owner web portals.
- Handles variant management (`getVariants`, `createVariant`, `updateVariant`, `deleteVariant`).
- Handles add-on management (`getAddons`, `createAddon`, `updateAddon`, `deleteAddon`).
- Enforces data cleaning through `removeUndefined()` before writing to Firestore.

### 4.2 Order Processing Validation: `api/orders/create.ts`
Located at [`api/orders/create.ts#L355-L420`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/orders/create.ts#L355-L420):
- Validates every item ordered against Firestore:
  ```typescript
  const itemDocRef = db.doc(`restaurants/${tenantId}/menu/default/items/${item.itemId}`);
  // Fallback to legacy path if not found in default
  const legacyRef = db.doc(`restaurants/${tenantId}/menu/${item.itemId}`);
  ```
- Asserts:
  1. `itemDoc.exists` -> returns `ITEM_NOT_FOUND` (400) if missing.
  2. `itemData.isAvailable !== false && itemData.available !== false` -> returns `ITEM_UNAVAILABLE` (400) if sold out.
  3. `itemData.isPublished !== false` -> returns `ITEM_UNPUBLISHED` (400) if hidden.
  4. Unit price matches the authoritative price in the database (or verified variant/add-on pricing) to prevent client-side price tampering.

---

## 5. OWNER & CUSTOMER DASHBOARD INTEGRATION PATTERNS

### 5.1 Owner Dashboard Integration
- **Category Hierarchy:** Categories enforce integer `displayOrder`. In `MenuManagement.tsx`, dishes are grouped by category tabs or listed with category chips.
- **Dietary & Attribute Badges:** High visibility for `isVeg` (green dot icon), `spiceLevel` (flame icons), `isBestSeller` (gold star), `isRecommended` (sparkles).
- **Batch Inventory Controls:** The kitchen and owner dashboards allow real-time adjustment of `availableServings`. When a dish reaches zero servings and `autoUnavailable === true`, it flips `isAvailable = false`.
- **Kitchen Station Tagging:** Items carry a `station` attribute (e.g. `Grill`, `Bar`, `Pantry`) which determines routing on Kitchen Order Tickets (KOT).

### 5.2 Customer App Integration (`CustomerMenu.tsx`)
- **Direct Real-Time Firestore Listeners:** Customer web app listens to `items`, `categories`, `variants`, `addons`, and `combos` in real time.
- **Filtering Capabilities:**
  - Full-text search across item name, category name, and tags.
  - Category selector with counts.
  - Dietary filter: `All` | `Vegetarian Only` | `Non-Vegetarian`.
  - Sort orders: `Recommended`, `Price: Low to High`, `Price: High to Low`, `Rating`.
- **Customization Modal:** When an item has variants or add-ons, clicking "Add" presents a modal allowing selection of:
  - Exact variant (radio button, single selection).
  - Add-ons (checkboxes, multi-selection with additional prices).

---

## 6. SECURITY & CLIENT FIRESTORE RESTRICTIONS

### 6.1 Firestore Rule Analysis
In [`firestore.rules#L744-L753`](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/firestore.rules#L744-L753):
```javascript
match /restaurants/{tenantId}/menu/{menuDoc}/{nestedSubcollection}/{nestedDocId} {
  allow read: if true;
  allow create, delete: if isTenantManager(tenantId);
  allow update: if isTenantManager(tenantId) || isKitchenAvailabilityUpdate(tenantId);
}
```
*Note:* The public `allow read: if true;` was provisioned for unauthenticated customer web browsers scanning QR codes at dining tables.

### 6.2 Strict Waiter Zero-Direct-Firestore Requirement
For the Waiter Android application, direct mobile queries to Firestore are strictly prohibited:
1. **Tenant & Branch Leak Prevention:** Client-side Firestore SDKs on mobile devices carry complex offline caches that can fail to clear or become polluted across fast employee handovers or account switches.
2. **Bandwidth & Performance Constraints:** Restaurant floor staff operate in environments with variable Wi-Fi signal. Directly streaming entire Firestore subcollections consumes excessive device memory and battery.
3. **Harmonized Serverless Gateway:** As established in Phase 2.1-2.3 for tables, the Waiter app must query a single, high-performance, validated endpoint: `GET /api/waiter/menu`.
4. **Server-Side Sanitation:** The backend endpoint strips out internal operational metadata, formats currency and pricing safely, validates tenant claims against employee profile status, and returns a compact, cohesive JSON bundle.

---

## 7. PROPOSED ANDROID WAITER MENU ARCHITECTURE

### 7.1 Data Flow Architecture

```
[ Backend: GET /api/waiter/menu ]
              │ (HTTPS with Bearer Token)
              ▼
[ WaiterMenuRemoteDataSource ]
              │ (Parses WaiterMenuResponse)
              ▼
[ WaiterMenuRepository ]
              │ (Atomically upserts into Room)
              ▼
[ Room Database: WaiterMenuDatabase / Dao ]
  ├── WaiterCategoryEntity
  ├── WaiterMenuItemEntity
  ├── WaiterVariantEntity
  └── WaiterAddonEntity
              │ (Flow<List<...>>)
              ▼
[ MenuBrowsingViewModel ]
  ├── Search filtering (Debounced 200ms)
  ├── Category selection & dietary filtering
  └── Live availability state
              │ (StateFlow<MenuUiState>)
              ▼
[ MenuBrowsingScreen (Jetpack Compose) ]
  ├── SearchBar & Category Filter Bar
  ├── MenuItemList (LazyColumn / Grid)
  ├── MenuItemCard (Veg/Non-Veg, Price, Servings, Badges)
  └── ItemCustomizationSheet (Variants & Addons)
```

### 7.2 Room Database Schema Proposal

The Room database must store menu data partitioned by `tenantId` to ensure total tenant isolation, supporting rapid offline searches on the floor.

#### `WaiterCategoryEntity`
```kotlin
@Entity(
    tableName = "waiter_menu_categories",
    primaryKeys = ["tenantId", "id"]
)
data class WaiterCategoryEntity(
    val tenantId: String,
    val id: String,
    val name: String,
    val description: String,
    val displayOrder: Int,
    val isActive: Boolean,
    val imageUrl: String?,
    val updatedAt: Long
)
```

#### `WaiterMenuItemEntity`
```kotlin
@Entity(
    tableName = "waiter_menu_items",
    primaryKeys = ["tenantId", "id"],
    indices = [
        Index(value = ["tenantId", "categoryId"]),
        Index(value = ["tenantId", "isAvailable"]),
        Index(value = ["tenantId", "name"])
    ]
)
data class WaiterMenuItemEntity(
    val tenantId: String,
    val id: String,
    val name: String,
    val description: String,
    val categoryId: String,
    val categoryName: String,
    val priceCents: Long,
    val discountPriceCents: Long?,
    val imageUrl: String?,
    val preparationTimeMinutes: Int,
    val isVeg: Boolean,
    val isAvailable: Boolean,
    val isPublished: Boolean,
    val isBestSeller: Boolean,
    val isRecommended: Boolean,
    val spiceLevel: String,         // "none", "mild", "medium", "hot"
    val tagsJson: String,           // JSON array of strings
    val station: String?,
    val availableServings: Int?,    // Null if fresh/unlimited, integer if batch
    val lowStockThreshold: Int?,
    val allowRefill: Boolean,
    val updatedAt: Long,
    val lastSyncedAt: Long
)
```

#### `WaiterVariantEntity`
```kotlin
@Entity(
    tableName = "waiter_menu_variants",
    primaryKeys = ["tenantId", "id"],
    indices = [Index(value = ["tenantId", "itemId"])]
)
data class WaiterVariantEntity(
    val tenantId: String,
    val id: String,
    val itemId: String,
    val name: String,
    val priceCents: Long,
    val priceOffsetCents: Long?,
    val isAvailable: Boolean,
    val updatedAt: Long
)
```

#### `WaiterAddonEntity`
```kotlin
@Entity(
    tableName = "waiter_menu_addons",
    primaryKeys = ["tenantId", "id"],
    indices = [Index(value = ["tenantId", "itemId"])]
)
data class WaiterAddonEntity(
    val tenantId: String,
    val id: String,
    val itemId: String?,             // Null if global
    val name: String,
    val priceCents: Long,
    val isAvailable: Boolean,
    val isGlobal: Boolean,
    val applicableItemsJson: String?, // JSON array of item IDs
    val updatedAt: Long
)
```

---

## 8. BACKEND WAITERS API SPECIFICATION: `GET /api/waiter/menu`

To provide the Waiter Android client with a unified, lightweight, authenticated payload, a dedicated endpoint must be implemented in Phase 2.4.

### 8.1 Endpoint Specification
- **Method:** `GET`
- **Path:** `/api/waiter/menu`
- **Authentication:** `Authorization: Bearer <Firebase_ID_Token>`
- **Query Parameters:**
  - `branchId` (optional, validated against token claims)
  - `since` (optional timestamp for delta updates; if omitted, returns full catalog)

### 8.2 Security & Authorization Logic
1. Authenticate calling employee with `verifyAuth(req)`.
2. Ensure employee account is active and has role `waiter`, `captain`, `manager`, `admin`, or `owner`.
3. Resolve `tenantId` strictly from token claims (`auth.tenantId`).
4. Read in parallel from Firestore:
   - `restaurants/{tenantId}/menu/default/categories`
   - `restaurants/{tenantId}/menu/default/items`
   - `restaurants/{tenantId}/menu/default/variants`
   - `restaurants/{tenantId}/menu/default/addons`
5. Filter items:
   - Must have `isPublished !== false`.
   - Must match requested branch if `branchId` is specified on the dish.
6. Assemble compact JSON response.

### 8.3 Expected JSON Response Format
```json
{
  "success": true,
  "tenantId": "tenant_123",
  "syncedAt": 1716200000000,
  "categories": [
    {
      "id": "CAT-001",
      "name": "Starters",
      "description": "Appetizers and quick bites",
      "displayOrder": 0,
      "isActive": true,
      "imageUrl": "https://..."
    }
  ],
  "items": [
    {
      "id": "ITEM-101",
      "name": "Crispy Paneer Bites",
      "description": "Golden fried cottage cheese cubes tossed in spicy herbs",
      "categoryId": "CAT-001",
      "categoryName": "Starters",
      "priceCents": 1250,
      "discountPriceCents": null,
      "imageUrl": "https://...",
      "preparationTimeMinutes": 15,
      "isVeg": true,
      "isAvailable": true,
      "isBestSeller": true,
      "isRecommended": false,
      "spiceLevel": "medium",
      "tags": ["Vegetarian", "Chef Special"],
      "station": "Grill",
      "availableServings": 12,
      "lowStockThreshold": 5,
      "allowRefill": true,
      "updatedAt": 1716190000000
    }
  ],
  "variants": [
    {
      "id": "VAR-201",
      "itemId": "ITEM-101",
      "name": "Regular (6 pcs)",
      "priceCents": 1250,
      "isAvailable": true
    },
    {
      "id": "VAR-202",
      "itemId": "ITEM-101",
      "name": "Large (12 pcs)",
      "priceCents": 2200,
      "isAvailable": true
    }
  ],
  "addons": [
    {
      "id": "ADD-301",
      "name": "Extra Garlic Dip",
      "priceCents": 150,
      "isAvailable": true,
      "isGlobal": true,
      "applicableItems": ["ITEM-101"]
    }
  ]
}
```

---

## 9. MISSING CAPABILITIES & SPECIAL CONSIDERATIONS

During the code audit, several subtle nuances were analyzed across the codebase:

1. **Price Unit Consistency (Cents vs. Dollars):**
   - In Firestore, some legacy web forms save prices as decimal numbers (e.g. `12.50`), whereas other services store cents (`1250`).
   - *Requirement:* The backend `GET /api/waiter/menu` endpoint must normalize all prices into integer cents (`priceCents`) to eliminate floating-point rounding bugs in Android Kotlin code.
2. **Legacy Field Fallbacks:**
   - Dishes frequently possess both `isVeg` and `veg`, `isAvailable` and `available`, `image` and `imageUrl`.
   - *Requirement:* The parser must handle fallbacks cleanly:
     - `isVeg = doc.isVeg ?? doc.veg ?? false`
     - `isAvailable = doc.isAvailable ?? doc.available ?? true`
     - `imageUrl = doc.imageUrl ?? doc.image ?? null`
3. **Batch vs. Fresh Dish Indicator:**
   - Diners often ask floor staff how long a dish takes or if it's currently available.
   - For batch dishes (e.g. Biryani, Soups), `availableServings` gives immediate real-time visibility to floor staff without having to run to the kitchen.
   - If `availableServings <= 0`, the UI should badge the item as "Sold Out" even if `isAvailable` has not yet been toggled manually by a manager.
4. **Allergens & Dietary Constraints:**
   - Although `isVeg` is a dedicated boolean, allergens (Peanuts, Gluten, Dairy) are currently stored inside the `tags: string[]` array.
   - The Waiter UI search bar must match against both `tags` and dish titles.
5. **Combos Handling:**
   - Combos (`IMenuCombo`) represent composite bundles. For initial Phase 2.4 menu browsing, combos can either be presented as a specialized category tab or rendered in a dedicated combo section.

---

## 10. PHASE 2.4 IMPLEMENTATION ROADMAP

Phase 2.4 will execute in strict sequential milestones:

```mermaid
flowchart LR
    M1["Phase 2.4.1<br/>Backend Menu API<br/>(/api/waiter/menu)"] --> M2["Phase 2.4.2<br/>Room Database Entities<br/>& DAOs in :waiter"]
    M2 --> M3["Phase 2.4.3<br/>Remote DataSource &<br/>Repository Layer"]
    M3 --> M4["Phase 2.4.4<br/>Menu Browsing ViewModel<br/>& Search/Filter Engine"]
    M4 --> M5["Phase 2.4.5<br/>Jetpack Compose UI<br/>(Catalog, Cards, Customization)"]
    M5 --> M6["Phase 2.4.6<br/>Automated Testing<br/>& Verification"]
```

1. **Phase 2.4.1 — Backend Endpoint Implementation:**
   - Implement `api/waiter/menu/index.ts`.
   - Unit and integration tests with role verification, tenant scoping, and price normalization.
2. **Phase 2.4.2 — Local Room Database Layer:**
   - Implement `WaiterCategoryEntity`, `WaiterMenuItemEntity`, `WaiterVariantEntity`, `WaiterAddonEntity`.
   - Create `WaiterMenuDao` with transaction upserts, reactive `Flow` queries, and full-text SQLite search.
   - Add entities to `WaiterDatabase` and implement migration.
3. **Phase 2.4.3 — Remote DataSource & Repository:**
   - Implement `WaiterMenuRemoteDataSource` using OkHttp / Retrofit.
   - Implement `WaiterMenuRepository` coordinating background sync, cache invalidation, and session cleanup.
4. **Phase 2.4.4 — Menu Browsing ViewModel:**
   - Implement `MenuBrowsingViewModel` with reactive state flows.
   - Implement instant filtering (categories, veg/non-veg, spice level, search keywords) with debounced search queries.
5. **Phase 2.4.5 — Jetpack Compose UI:**
   - Design and build `MenuBrowsingScreen`.
   - Implement category chips row, search bar, dietary toggle buttons, and responsive item grid/list.
   - Implement `DishDetailModal` / `DishCustomizationSheet` showing variants and add-on pricing.
6. **Phase 2.4.6 — Unit & Integration Testing:**
   - Android Room DAO tests with in-memory database.
   - ViewModel state flow tests with test coroutine dispatchers.
   - API contract tests in TypeScript.

---

## 11. RISKS & DEPENDENCY MATRIX

| Risk | Impact | Probability | Mitigation Strategy |
| :--- | :--- | :--- | :--- |
| **Price Tampering / Format Divergence** | High | Medium | All prices normalized to integer cents on backend. Order creation will re-verify server prices. |
| **Heavy Catalog Memory Overhead** | Medium | Low | Large catalogs (>1,000 items) are stored in SQLite Room and queried via paginated/windowed `Flow`. Image URLs loaded asynchronously with Coil. |
| **Stale Availability during Peak Rush** | High | Medium | Manual pull-to-refresh + periodic background sync (every 60s) + immediate server validation during order placement in Phase 2.5. |
| **Session Bleed Across Staff Handoff** | High | Low | Re-use existing `SessionManager` cache cleanup hook to wipe menu cache upon tenant switch or explicit logout. |

---

## 12. FINAL READINESS DECISION

### Architectural Verdict: **READY TO PROCEED**

The menu system in SpiralDine has a mature, proven Firestore schema across `categories`, `items`, `variants`, and `addons`. 
The Waiter Android application can seamlessly integrate with this authoritative foundation via a dedicated `GET /api/waiter/menu` endpoint and Room database cache.

**Next Immediate Step:**
Await user directive to begin **Phase 2.4.1: Implementation of `GET /api/waiter/menu` Backend Endpoint**.
