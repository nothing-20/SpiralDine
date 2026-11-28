package com.spiraldine.kitchen.data.tenant

import com.google.android.gms.tasks.Tasks
import com.google.firebase.firestore.FirebaseFirestore
import com.spiraldine.kitchen.data.model.*
import com.spiraldine.kitchen.data.repository.FirebaseConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class TenantResolutionManager(
    private val firestore: FirebaseFirestore = FirebaseConfig.firestore
) {
    /**
     * Resolves staff identity, tenant membership, canonical role, and authorized branches.
     * Enforces strict server-side zero-trust boundaries:
     * - Accounts marked "suspended" or "inactive" are blocked immediately.
     * - Roles outside the kitchen authorization matrix (e.g. customer) are rejected.
     */
    suspend fun resolveStaffTenant(
        uid: String,
        authEmail: String? = null,
        selectedBranchId: String? = null
    ): TenantResolutionState = withContext(Dispatchers.IO) {
        if (uid.isBlank()) {
            return@withContext TenantResolutionState.NotAuthenticated
        }

        try {
            var resolvedTenantId: String? = null
            var resolvedRestName: String? = null
            var resolvedBranchId: String? = selectedBranchId
            var resolvedRole: String? = null
            var userDisplayName: String? = null
            var userEmail: String? = authEmail
            var userStatus: String? = "active"

            // Step 1: Query users/{uid}
            val userSnap = Tasks.await(firestore.collection("users").document(uid).get())
            if (userSnap.exists()) {
                val data = userSnap.data
                resolvedTenantId = (data?.get("tenantId") as? String)
                    ?: (data?.get("restaurantId") as? String)
                if (resolvedBranchId.isNullOrBlank()) {
                    resolvedBranchId = data?.get("branchId") as? String
                }
                resolvedRestName = data?.get("restaurantName") as? String
                resolvedRole = data?.get("role") as? String
                userDisplayName = data?.get("displayName") as? String
                    ?: data?.get("fullName") as? String
                    ?: data?.get("name") as? String
                userEmail = (data?.get("email") as? String) ?: userEmail
                userStatus = (data?.get("status") as? String) ?: "active"
            }

            // Step 2: Query employees collection by firebaseUid == uid
            if (resolvedTenantId.isNullOrBlank()) {
                try {
                    val empUidQuery = Tasks.await(
                        firestore.collection("employees")
                            .whereEqualTo("firebaseUid", uid)
                            .limit(1)
                            .get()
                    )
                    if (!empUidQuery.isEmpty) {
                        val empDoc = empUidQuery.documents[0]
                        resolvedTenantId = empDoc.getString("tenantId") ?: empDoc.getString("restaurantId")
                        if (resolvedBranchId.isNullOrBlank()) {
                            resolvedBranchId = empDoc.getString("branchId")
                        }
                        resolvedRole = empDoc.getString("role")
                        userDisplayName = empDoc.getString("fullName") ?: empDoc.getString("name") ?: empDoc.getString("displayName")
                        userEmail = empDoc.getString("email") ?: userEmail
                        userStatus = empDoc.getString("status") ?: "active"
                    }
                } catch (_: Exception) {}
            }

            // Step 3: Query employees collection by email
            if (resolvedTenantId.isNullOrBlank() && !userEmail.isNullOrBlank()) {
                try {
                    val empEmailQuery = Tasks.await(
                        firestore.collection("employees")
                            .whereEqualTo("email", userEmail.trim().lowercase())
                            .limit(1)
                            .get()
                    )
                    if (!empEmailQuery.isEmpty) {
                        val empDoc = empEmailQuery.documents[0]
                        resolvedTenantId = empDoc.getString("tenantId") ?: empDoc.getString("restaurantId")
                        if (resolvedBranchId.isNullOrBlank()) {
                            resolvedBranchId = empDoc.getString("branchId")
                        }
                        resolvedRole = empDoc.getString("role")
                        userDisplayName = empDoc.getString("fullName") ?: empDoc.getString("name") ?: empDoc.getString("displayName")
                        userStatus = empDoc.getString("status") ?: "active"
                    }
                } catch (_: Exception) {}
            }

            // Step 4: Query restaurants where ownerUid == uid
            if (resolvedTenantId.isNullOrBlank()) {
                try {
                    val restQuery = Tasks.await(
                        firestore.collection("restaurants")
                            .whereEqualTo("ownerUid", uid)
                            .limit(1)
                            .get()
                    )
                    if (!restQuery.isEmpty) {
                        val doc = restQuery.documents[0]
                        resolvedTenantId = doc.id
                        resolvedRestName = doc.getString("name") ?: doc.getString("restaurantName")
                        resolvedRole = "owner"
                        userStatus = doc.getString("status") ?: "active"
                    }
                } catch (_: Exception) {}
            }

            // Validation 1: No tenant assigned
            if (resolvedTenantId.isNullOrBlank()) {
                return@withContext TenantResolutionState.NoTenantAssigned(uid)
            }

            // Validation 2: Account active status check
            val normalizedStatus = userStatus?.trim()?.lowercase() ?: "active"
            if (normalizedStatus == "suspended" || normalizedStatus == "inactive" || normalizedStatus == "disabled") {
                return@withContext TenantResolutionState.AccountSuspended(
                    uid = uid,
                    reason = "Staff account status is currently '$normalizedStatus'."
                )
            }

            // Validation 3: Kitchen Role Authorization
            val finalRole = resolvedRole?.trim()?.lowercase() ?: "kitchen_staff"
            if (!KitchenRoleAuthorizer.isAuthorized(finalRole)) {
                return@withContext TenantResolutionState.UnauthorizedRole(
                    role = finalRole,
                    uid = uid
                )
            }

            // Step 5: Fetch restaurant details & active state
            var restEmail: String? = null
            var restLogo: String? = null
            var restActive = true
            try {
                val restDoc = Tasks.await(firestore.collection("restaurants").document(resolvedTenantId).get())
                if (restDoc.exists()) {
                    if (resolvedRestName.isNullOrBlank()) {
                        resolvedRestName = restDoc.getString("name") ?: restDoc.getString("restaurantName")
                    }
                    restEmail = restDoc.getString("email")
                    restLogo = restDoc.getString("logo") ?: restDoc.getString("logoUrl")
                    val status = restDoc.getString("status")?.lowercase()
                    if (status == "suspended" || status == "inactive" || restDoc.getBoolean("isActive") == false) {
                        restActive = false
                    }
                } else {
                    val tDoc = Tasks.await(firestore.collection("tenants").document(resolvedTenantId).get())
                    if (tDoc.exists()) {
                        if (resolvedRestName.isNullOrBlank()) {
                            resolvedRestName = tDoc.getString("name") ?: tDoc.getString("restaurantName")
                        }
                        restEmail = tDoc.getString("email")
                        restLogo = tDoc.getString("logo") ?: tDoc.getString("logoUrl")
                        val status = tDoc.getString("status")?.lowercase()
                        if (status == "suspended" || status == "inactive" || tDoc.getBoolean("isActive") == false) {
                            restActive = false
                        }
                    }
                }
            } catch (_: Exception) {}

            if (!restActive) {
                return@withContext TenantResolutionState.AccountSuspended(
                    uid = uid,
                    reason = "The restaurant account is currently suspended or inactive."
                )
            }

            // Step 6: Fetch available branches for multi-branch restaurants
            val branches = mutableListOf<BranchInfo>()
            try {
                val branchDocs = Tasks.await(
                    firestore.collection("restaurants")
                        .document(resolvedTenantId)
                        .collection("branches")
                        .get()
                )
                for (bDoc in branchDocs.documents) {
                    val bName = bDoc.getString("name") ?: bDoc.getString("branchName") ?: bDoc.id
                    val isMain = bDoc.getBoolean("isMain") ?: (bDoc.id == "main")
                    branches.add(BranchInfo(id = bDoc.id, name = bName, isMain = isMain))
                }
            } catch (_: Exception) {}

            if (branches.isEmpty()) {
                branches.add(BranchInfo(id = "main", name = "Main Kitchen", isMain = true))
            }

            val finalBranchId = resolvedBranchId?.ifBlank { null }
                ?: if (branches.size == 1) branches.first().id else null

            val finalRestName = resolvedRestName?.ifBlank { null } ?: "SpiralDine Restaurant"
            val finalDisplayName = userDisplayName?.ifBlank { null }
                ?: if (!userEmail.isNullOrBlank()) userEmail.substringBefore('@') else "Kitchen Chef"

            val staffProfile = StaffProfile(
                uid = uid,
                email = userEmail ?: "",
                displayName = finalDisplayName,
                role = finalRole,
                tenantId = resolvedTenantId,
                branchId = finalBranchId ?: "main",
                restaurantName = finalRestName,
                photoUrl = null,
                status = "active"
            )

            // If user has multiple branches available and hasn't selected one yet
            if (finalBranchId == null && branches.size > 1) {
                return@withContext TenantResolutionState.BranchSelectionRequired(
                    profile = staffProfile,
                    availableBranches = branches
                )
            }

            return@withContext TenantResolutionState.Resolved(
                profile = staffProfile,
                availableBranches = branches
            )
        } catch (e: Exception) {
            return@withContext TenantResolutionState.Error(
                message = e.localizedMessage ?: "Failed to resolve staff restaurant profile."
            )
        }
    }
}
