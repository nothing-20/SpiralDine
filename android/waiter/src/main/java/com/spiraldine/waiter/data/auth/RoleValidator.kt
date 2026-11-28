package com.spiraldine.waiter.data.auth

/**
 * Enforces canonical staff role authorization for the SpiralDine Waiter application.
 *
 * NON-NEGOTIABLE SECURITY RULE:
 * The only permitted operational role for this application is: "waiter".
 * Any other role (including captain, manager, cashier, owner, admin, chef, customer, or unknown)
 * MUST be strictly rejected. Fail closed.
 */
object RoleValidator {
    const val CANONICAL_WAITER_ROLE = "waiter"

    private val REJECTED_ROLES = setOf(
        "captain",
        "chef",
        "kitchen",
        "kitchen_staff",
        "cashier",
        "manager",
        "owner",
        "restaurant_owner",
        "admin",
        "super_admin",
        "super-admin",
        "guest",
        "customer",
        "staff",
        "reception",
        "cleaner"
    )

    fun isValidRole(role: String?): Boolean {
        if (role.isNullOrBlank()) return false
        val clean = role.trim().lowercase()
        return clean == CANONICAL_WAITER_ROLE
    }

    fun validateRole(role: String?): Result<Unit> {
        if (role.isNullOrBlank()) {
            return Result.failure(
                IllegalArgumentException("Staff role is missing or empty. Access denied.")
            )
        }
        val clean = role.trim().lowercase()
        return if (clean == CANONICAL_WAITER_ROLE) {
            Result.success(Unit)
        } else {
            val message = if (REJECTED_ROLES.contains(clean)) {
                "Role '$clean' is unauthorized for the Waiter application. Only '$CANONICAL_WAITER_ROLE' is permitted."
            } else {
                "Unknown role '$clean' is unauthorized for the Waiter application."
            }
            Result.failure(SecurityException(message))
        }
    }
}
