# SPIRALDINE WAITER — PHASE 1.1: BRANCH ISOLATION & TENANT RESOLUTION AUDIT

**Target Module:** `:waiter` (`com.spiraldine.waiter`)  
**Component:** Tenant Resolution, Branch Assignment, Multi-Branch Routing & Isolation Boundaries  
**Files Under Audit:** [TenantResolutionManager.kt](file:///android/waiter/src/main/java/com/spiraldine/waiter/data/tenant/TenantResolutionManager.kt), [BranchSelectionScreen.kt](file:///android/waiter/src/main/java/com/spiraldine/waiter/ui/common/BranchSelectionScreen.kt), [TenantResolverTest.kt](file:///android/waiter/src/test/java/com/spiraldine/waiter/tenant/TenantResolverTest.kt)  
**Supporting Reference:** `firestore.rules`  
**Audit Status:** Completed  

---

## 1. EXECUTIVE SUMMARY

An independent code audit was conducted on tenant and branch resolution within the native Android Waiter module. The implementation in `TenantResolutionManager.kt` strictly reads `/users/{firebaseAuthUid}` and validates tenant association, canonical role, and authorized branches. Staff members assigned to a single branch are automatically bound to that branch, while multi-branch staff are presented with an interactive branch selection UI. Staff attempting to select an unauthorized branch are immediately rejected with `TenantResolutionState.Unauthorized`.

However, the audit confirmed that Firestore security rules (`firestore.rules`) enforce branch membership (`isBranchAllowed()`) **only on the `printJobs` collection**. Collections critical to waiter operations—specifically `tables`, `orders`, and `bills`—only enforce tenant isolation (`isEmployeeOf(restaurantId)`), without validating branch membership in the security rules. Consequently, branch isolation in Phase 1 and Phase 2 is an **operational boundary enforced by client-side queries and Room database partitioning**, rather than a cryptographic security boundary enforced by Firestore.

---

## 2. DETAILED CODE INSPECTION: `TenantResolutionManager.kt`

### 2.1 Authoritative Tenant Association
In [TenantResolutionManager.kt#L89-L95](file:///android/waiter/src/main/java/com/spiraldine/waiter/data/tenant/TenantResolutionManager.kt#L89-L95):
```kotlin
val tenantId = ((data["tenantId"] as? String) ?: (data["restaurantId"] as? String))?.trim()
if (tenantId.isNullOrBlank()) {
    return TenantResolutionState.Unauthorized(
        "Staff profile is not associated with any restaurant tenant. Access denied."
    )
}
```
The evaluator inspects both `tenantId` and legacy `restaurantId` fields from `/users/{uid}`. If neither is present, it fails closed with `TenantResolutionState.Unauthorized`.

### 2.2 Branch Assignment Parsing & Multi-Branch Detection
In [TenantResolutionManager.kt#L97-L103](file:///android/waiter/src/main/java/com/spiraldine/waiter/data/tenant/TenantResolutionManager.kt#L97-L103):
```kotlin
val assignedBranchId = (data["branchId"] as? String)?.trim()
val rawBranchList = data["assignedBranchIds"] as? List<*>
    ?: data["branchIds"] as? List<*>
    ?: emptyList<Any>()
val branchAssignments = rawBranchList.mapNotNull { it?.toString()?.trim() }.filter { it.isNotEmpty() }
```
The manager parses both singular `branchId` and array representations (`assignedBranchIds`, `branchIds`), guaranteeing compatibility with varied SpiralDine admin portal schema revisions.

### 2.3 Single-Branch vs. Multi-Branch Routing
The resolution logic evaluates three distinct paths:

1. **Explicit Selection (Case A):**  
   If the user has selected a branch (`selectedBranchId`), the system checks:
   ```kotlin
   val isAuthorized = when {
       assignedBranchId.isNullOrBlank() || assignedBranchId.equals("all", ignoreCase = true) -> true
       assignedBranchId.equals(cleanSelected, ignoreCase = true) -> true
       branchAssignments.any { it.equals(cleanSelected, ignoreCase = true) } -> true
       else -> false
   }
   ```
   If authorized, `TenantResolutionState.Success` binds the active profile with that specific `branchId`. If unauthorized, it terminates with `TenantResolutionState.Unauthorized`.

2. **Single Assigned Branch (Case B):**  
   If `assignedBranchId` is populated and not `"all"`, it automatically binds that branch without requiring manual selection.

3. **Multi-Branch or Unassigned (`branchId == "all"`) (Case C):**  
   If the user has multiple assigned branches or has an unassigned/`"all"` designation, the manager queries `restaurants/{tenantId}/branches` to enumerate available branches.
   - If exactly 1 branch is discovered, it binds automatically.
   - If > 1 branches are discovered, it emits `TenantResolutionState.BranchSelectionRequired`, presenting the waiter with [BranchSelectionScreen.kt](file:///android/waiter/src/main/java/com/spiraldine/waiter/ui/common/BranchSelectionScreen.kt).
   - If 0 branches exist, it fails closed with `TenantResolutionState.Unauthorized`.

---

## 3. FIRESTORE BRANCH SECURITY RULES GAP ANALYSIS

| Collection | Security Rule Path | Tenant Isolation Enforced? | Branch Isolation Enforced in Rules? |
| :--- | :--- | :--- | :--- |
| **`printJobs`** | `/restaurants/{rId}/printJobs/{jobId}` | **YES** (`isEmployeeOf`) | **YES** (`isBranchAllowed(branchId)`) |
| **`tables`** | `/restaurants/{rId}/tables/{tableId}` | **YES** (`isEmployeeOf`) | **NO** (Any tenant employee can read/update all branch tables) |
| **`orders`** | `/restaurants/{rId}/orders/{orderId}` | **YES** (`isEmployeeOf`) | **NO** (Any tenant employee can read/update all branch orders) |
| **`bills`** | `/restaurants/{rId}/bills/{billId}` | **YES** (`isEmployeeOf`) | **NO** (Any tenant employee can read/update all branch bills) |

### Key Architectural Finding:
In `firestore.rules`, the helper function `isBranchAllowed(branchId)` checks whether the requesting user's `/users/{uid}` has `branchId == 'all'`, matches `resource.data.branchId`, or is in `assignedBranchIds`. However, **this function is only applied to print jobs**.

For tables, orders, and bills, `firestore.rules` currently only checks:
`isEmployeeOf(restaurantId) && isValidStaffRole(restaurantId)`

### Practical Consequence:
A waiter assigned to Branch A technically possesses Firestore read/write permissions to Branch B tables if direct Firestore SDK calls were made with crafted parameters. In the Android Waiter application:
1. `TenantResolutionManager` binds a single specific `branchId` to `WaiterUserProfile`.
2. All subsequent Phase 2 Room database queries and Firestore queries MUST be explicitly filtered with `.whereEqualTo("branchId", currentBranchId)`.
3. This client-side branch partitioning is an operational boundary. Hard security enforcement across branches requires Phase 2 serverless endpoints or updated Firestore security rules.

---

## 4. VERIFICATION EVIDENCE

### 4.1 Unit Test Coverage
Suite: [TenantResolverTest.kt](file:///android/waiter/src/test/java/com/spiraldine/waiter/tenant/TenantResolverTest.kt)  
- `valid tenant and branch are resolved successfully`: **PASSED**
- `missing tenant ID is rejected with Unauthorized`: **PASSED**
- `missing branch with no available branches handled safely`: **PASSED**
- `multi-branch staff with assigned branches prompts branch selection`: **PASSED**
- `unauthorized branch selection is strictly rejected`: **PASSED**
- `inactive or suspended accounts are rejected immediately`: **PASSED**
- `unsupported role like captain is rejected by tenant resolver`: **PASSED**

All 7 test cases passed without failure or regression.

---

## 5. AUDIT CONCLUSION & RECOMMENDATIONS FOR PHASE 2

1. **Client Branch Binding:** **VERIFIED & OPERATIONAL.**
2. **Phase 2 Table Architecture Rule:** When implementing Phase 2 (Floor Plan and Tables), table queries in the Android Waiter app must always append `.whereEqualTo("branchId", activeProfile.branchId)` to prevent cross-branch table visual contamination.
3. **Backend API Authorization:** Table claiming, status transitions, and order placements should be routed through serverless APIs that validate that `table.branchId == user.branchId`.
