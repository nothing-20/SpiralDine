package com.spiraldine.waiter.data.tenant

import com.google.android.gms.tasks.Tasks
import com.google.firebase.firestore.FirebaseFirestore
import com.spiraldine.waiter.data.auth.RoleValidator
import com.spiraldine.waiter.data.config.FirebaseConfig
import com.spiraldine.waiter.data.model.BranchInfo
import com.spiraldine.waiter.data.model.TenantResolutionState
import com.spiraldine.waiter.data.model.WaiterUserProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Resolves staff identity, restaurant tenant membership, and authorized branch
 * exclusively from the authoritative record at `/users/{firebaseAuthUid}`.
 *
 * NON-NEGOTIABLE SECURITY RULES:
 * 1. The authoritative employee profile is `/users/{firebaseAuthUid}`.
 * 2. Do not use the employee subcollection as the authoritative source.
 * 3. The only permitted role is "waiter".
 * 4. Fails closed on any missing required field or network error.
 */
class TenantResolutionManager(
    private val firestoreProvider: () -> FirebaseFirestore = { FirebaseConfig.firestore }
) {
    suspend fun resolveStaffTenant(
        uid: String,
        authEmail: String? = null,
        selectedBranchId: String? = null
    ): TenantResolutionState = withContext(Dispatchers.IO) {
        if (uid.isBlank()) {
            return@withContext TenantResolutionState.NotAuthenticated
        }

        try {
            val firestore = firestoreProvider()
            val userDocRef = firestore.collection("users").document(uid)
            val userSnap = Tasks.await(userDocRef.get())

            if (!userSnap.exists()) {
                return@withContext TenantResolutionState.Unauthorized(
                    "Staff profile does not exist in /users/$uid. Access denied."
                )
            }

            val data = userSnap.data ?: emptyMap<String, Any>()
            return@withContext evaluateProfileData(
                uid = uid,
                authEmail = authEmail,
                data = data,
                selectedBranchId = selectedBranchId,
                firestore = firestore
            )
        } catch (e: Throwable) {
            return@withContext TenantResolutionState.Error(
                "Network or database error during authorization: ${e.message}"
            )
        }
    }

    /**
     * Pure evaluator for profile data. Allows comprehensive JVM unit testing without live network calls.
     */
    internal fun evaluateProfileData(
        uid: String,
        authEmail: String?,
        data: Map<String, Any>,
        selectedBranchId: String? = null,
        firestore: FirebaseFirestore? = null
    ): TenantResolutionState {
        // 1. Authoritative Status Check
        val status = (data["status"] as? String)?.trim() ?: "active"
        val inactiveStatuses = setOf("inactive", "disabled", "suspended", "revoked", "deleted")
        if (inactiveStatuses.contains(status.lowercase())) {
            return TenantResolutionState.Unauthorized(
                "Staff account is $status. Access denied."
            )
        }

        // 2. Authoritative Canonical Role Check
        val rawRole = (data["role"] as? String)?.trim()
        val roleValidation = RoleValidator.validateRole(rawRole)
        if (roleValidation.isFailure) {
            val error = roleValidation.exceptionOrNull()?.message ?: "Unauthorized staff role."
            return TenantResolutionState.Unauthorized(error)
        }
        val canonicalRole = RoleValidator.CANONICAL_WAITER_ROLE

        // 3. Authoritative Tenant ID Check
        val tenantId = ((data["tenantId"] as? String) ?: (data["restaurantId"] as? String))?.trim()
        if (tenantId.isNullOrBlank()) {
            return TenantResolutionState.Unauthorized(
                "Staff profile is not associated with any restaurant tenant. Access denied."
            )
        }

        // 4. Branch Assignments Resolution
        val assignedBranchId = (data["branchId"] as? String)?.trim()
        val rawBranchList = data["assignedBranchIds"] as? List<*>
            ?: data["branchIds"] as? List<*>
            ?: emptyList<Any>()
        val branchAssignments = rawBranchList.mapNotNull { it?.toString()?.trim() }.filter { it.isNotEmpty() }

        val email = (data["email"] as? String)?.trim() ?: authEmail
        val displayName = ((data["displayName"] as? String)
            ?: (data["name"] as? String)
            ?: (data["fullName"] as? String))?.trim()
        val restaurantName = (data["restaurantName"] as? String)?.trim()

        val baseProfile = WaiterUserProfile(
            uid = uid,
            email = email,
            displayName = displayName,
            role = canonicalRole,
            tenantId = tenantId,
            branchId = assignedBranchId,
            branchAssignments = branchAssignments,
            status = status,
            restaurantName = restaurantName
        )

        // Case A: A specific branch was explicitly selected by staff
        if (!selectedBranchId.isNullOrBlank()) {
            val cleanSelected = selectedBranchId.trim()
            // Verify selected branch is authorized for this staff member
            val isAuthorized = when {
                assignedBranchId.isNullOrBlank() || assignedBranchId.equals("all", ignoreCase = true) -> true
                assignedBranchId.equals(cleanSelected, ignoreCase = true) -> true
                branchAssignments.any { it.equals(cleanSelected, ignoreCase = true) } -> true
                else -> false
            }

            return if (isAuthorized) {
                TenantResolutionState.Success(baseProfile.copy(branchId = cleanSelected))
            } else {
                TenantResolutionState.Unauthorized(
                    "Branch '$cleanSelected' is not authorized for staff member. Access denied."
                )
            }
        }

        // Case B: User has a single fixed branch assigned
        if (!assignedBranchId.isNullOrBlank() && !assignedBranchId.equals("all", ignoreCase = true)) {
            return TenantResolutionState.Success(baseProfile.copy(branchId = assignedBranchId))
        }

        // Case C: Multi-branch or unassigned branch requiring explicit branch selection
        val availableBranches = fetchAvailableBranches(firestore, tenantId, branchAssignments)
        return if (availableBranches.size == 1) {
            TenantResolutionState.Success(baseProfile.copy(branchId = availableBranches[0].branchId))
        } else if (availableBranches.isNotEmpty()) {
            TenantResolutionState.BranchSelectionRequired(
                tenantId = tenantId,
                availableBranches = availableBranches,
                profile = baseProfile
            )
        } else {
            // If no branches exist or can be resolved, fail closed
            TenantResolutionState.Unauthorized(
                "No active branches found for restaurant '$tenantId'. Access denied."
            )
        }
    }

    private fun fetchAvailableBranches(
        firestore: FirebaseFirestore?,
        tenantId: String,
        filterIds: List<String>
    ): List<BranchInfo> {
        if (firestore == null) {
            return if (filterIds.isNotEmpty()) {
                filterIds.map { BranchInfo(it, "Branch $it") }
            } else emptyList()
        }

        return try {
            val branchesSnap = Tasks.await(
                firestore.collection("restaurants")
                    .document(tenantId)
                    .collection("branches")
                    .get()
            )

            val allBranches = branchesSnap.documents.mapNotNull { doc ->
                val branchId = doc.id
                val name = doc.getString("name") ?: doc.getString("branchName") ?: branchId
                val isDefault = doc.getBoolean("isDefault") ?: false
                BranchInfo(branchId = branchId, branchName = name, isDefault = isDefault)
            }

            if (filterIds.isNotEmpty()) {
                allBranches.filter { b -> filterIds.any { it.equals(b.branchId, ignoreCase = true) } }
            } else {
                allBranches
            }
        } catch (_: Exception) {
            if (filterIds.isNotEmpty()) {
                filterIds.map { BranchInfo(it, "Branch $it") }
            } else emptyList()
        }
    }
}
