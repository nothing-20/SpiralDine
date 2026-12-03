package com.spiraldine.kitchen.data.model

data class StaffProfile(
    val uid: String,
    val email: String,
    val displayName: String,
    val role: String,
    val tenantId: String,
    val branchId: String,
    val restaurantName: String,
    val photoUrl: String? = null,
    val status: String = "active"
)

data class TenantInfo(
    val id: String,
    val name: String,
    val email: String? = null,
    val logoUrl: String? = null,
    val isActive: Boolean = true
)

data class BranchInfo(
    val id: String,
    val name: String,
    val isMain: Boolean = false
)

sealed interface TenantResolutionState {
    data object Idle : TenantResolutionState
    data object Loading : TenantResolutionState
    data object NotAuthenticated : TenantResolutionState
    data class Resolved(
        val profile: StaffProfile,
        val availableBranches: List<BranchInfo> = emptyList()
    ) : TenantResolutionState
    data class BranchSelectionRequired(
        val profile: StaffProfile,
        val availableBranches: List<BranchInfo>
    ) : TenantResolutionState
    data class NoTenantAssigned(val uid: String) : TenantResolutionState
    data class UnauthorizedRole(val role: String, val uid: String) : TenantResolutionState
    data class AccountSuspended(val uid: String, val reason: String? = null) : TenantResolutionState
    data class Error(val message: String) : TenantResolutionState
}

object KitchenRoleAuthorizer {
    private val AUTHORIZED_ROLES = setOf(
        "chef",
        "kitchen",
        "kitchen_staff",
        "manager",
        "admin",
        "owner",
        "restaurant_owner",
        "super_admin"
    )

    fun isAuthorized(role: String?): Boolean {
        if (role == null) return false
        val normalized = role.trim().lowercase()
        return normalized in AUTHORIZED_ROLES
    }
}

/**
 * Domain model combining cached Order metadata with its constituent Order Items.
 * Provides helper queries for station filtering and dish rendering.
 */
data class KdsOrderWithItems(
    val order: com.spiraldine.kitchen.data.local.KitchenOrderEntity,
    val items: List<com.spiraldine.kitchen.data.local.KitchenOrderItemEntity>
) {
    val orderId: String get() = order.orderId
    val tableNumber: String get() = order.tableNumber
    val tableName: String? get() = order.tableName
    val orderType: String get() = order.orderType
    val status: String get() = order.status
    val priority: String get() = order.priority
    val serverCreatedAt: String get() = order.serverCreatedAt
    val kitchenNotes: String? get() = order.kitchenNotes
    val customerName: String get() = order.customerName
    val orderVersion: Long get() = order.orderVersion

    val stations: Set<String> get() = items.map { it.station }.toSet()

    fun matchesStation(filterStation: String): Boolean {
        if (filterStation == "ALL") return true
        return items.any { it.station.equals(filterStation, ignoreCase = true) }
    }

    fun itemsForStation(filterStation: String): List<com.spiraldine.kitchen.data.local.KitchenOrderItemEntity> {
        if (filterStation == "ALL") return items
        return items.filter { it.station.equals(filterStation, ignoreCase = true) }
    }
}
