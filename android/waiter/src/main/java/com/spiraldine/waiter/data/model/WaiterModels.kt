package com.spiraldine.waiter.data.model

/**
 * Authoritative staff profile retrieved from `/users/{firebaseAuthUid}`.
 */
data class WaiterUserProfile(
    val uid: String,
    val email: String?,
    val displayName: String?,
    val role: String,
    val tenantId: String,
    val branchId: String?,
    val branchAssignments: List<String> = emptyList(),
    val status: String = "active",
    val restaurantName: String? = null
) {
    val staffId: String
        get() = uid

    val isActive: Boolean
        get() = !status.equals("inactive", ignoreCase = true) &&
                !status.equals("disabled", ignoreCase = true) &&
                !status.equals("suspended", ignoreCase = true) &&
                !status.equals("revoked", ignoreCase = true) &&
                !status.equals("deleted", ignoreCase = true)
}

data class BranchInfo(
    val branchId: String,
    val branchName: String,
    val isDefault: Boolean = false
)

/**
 * Result state of tenant and profile resolution.
 */
sealed class TenantResolutionState {
    object Idle : TenantResolutionState()
    object Loading : TenantResolutionState()
    object NotAuthenticated : TenantResolutionState()
    data class Success(val profile: WaiterUserProfile) : TenantResolutionState()
    data class BranchSelectionRequired(
        val tenantId: String,
        val availableBranches: List<BranchInfo>,
        val profile: WaiterUserProfile
    ) : TenantResolutionState()
    data class Unauthorized(val reason: String) : TenantResolutionState()
    data class Error(val message: String) : TenantResolutionState()
}

/**
 * Centralized application session state.
 */
sealed class SessionState {
    object Unauthenticated : SessionState()
    object Authenticating : SessionState()
    data class Authenticated(
        val profile: WaiterUserProfile,
        val isVerificationDegraded: Boolean = false,
        val degradationReason: String? = null
    ) : SessionState()
    data class BranchSelection(val state: TenantResolutionState.BranchSelectionRequired) : SessionState()
    data class Unauthorized(val reason: String) : SessionState()
    data class Suspended(val reason: String) : SessionState()
}

/**
 * Inactivity PIN screen lock state.
 */
data class InactivityLockState(
    val isLocked: Boolean = false,
    val remainingAttempts: Int = 5,
    val isPermanentlyLocked: Boolean = false,
    val errorMessage: String? = null
)

/**
 * Result data class for table mutation operations.
 */
data class TableMutationResult(
    val success: Boolean,
    val tableId: String,
    val status: String,
    val newVersion: Int,
    val isReplay: Boolean = false,
    val sessionId: String? = null,
    val message: String? = null
)

/**
 * Domain exception for table mutations carrying backend error code and HTTP status code.
 */
class TableMutationException(
    val code: String,
    val statusCode: Int,
    override val message: String,
    val isRetryable: Boolean = statusCode == 409 || statusCode >= 500
) : Exception(message)
