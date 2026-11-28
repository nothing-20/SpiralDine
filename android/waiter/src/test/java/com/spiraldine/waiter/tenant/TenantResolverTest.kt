package com.spiraldine.waiter.tenant

import com.spiraldine.waiter.data.model.TenantResolutionState
import com.spiraldine.waiter.data.tenant.TenantResolutionManager
import org.junit.Assert.*
import org.junit.Test

class TenantResolverTest {

    private val resolver = TenantResolutionManager(firestoreProvider = {
        throw UnsupportedOperationException("Firestore not invoked in pure unit test")
    })

    @Test
    fun `valid tenant and branch are resolved successfully`() {
        val data = mapOf(
            "role" to "waiter",
            "tenantId" to "rest_downtown_01",
            "branchId" to "branch_main",
            "displayName" to "John Waiter",
            "status" to "active"
        )

        val result = resolver.evaluateProfileData(
            uid = "staff_uid_123",
            authEmail = "john@example.com",
            data = data,
            selectedBranchId = null
        )

        assertTrue("Expected Success, got $result", result is TenantResolutionState.Success)
        val success = result as TenantResolutionState.Success
        assertEquals("rest_downtown_01", success.profile.tenantId)
        assertEquals("branch_main", success.profile.branchId)
        assertEquals("waiter", success.profile.role)
        assertEquals("John Waiter", success.profile.displayName)
    }

    @Test
    fun `missing tenant ID is rejected with Unauthorized`() {
        val data = mapOf(
            "role" to "waiter",
            "branchId" to "branch_main",
            "status" to "active"
        )

        val result = resolver.evaluateProfileData(
            uid = "staff_uid_123",
            authEmail = "john@example.com",
            data = data
        )

        assertTrue(result is TenantResolutionState.Unauthorized)
        val unauthorized = result as TenantResolutionState.Unauthorized
        assertTrue(unauthorized.reason.contains("restaurant tenant"))
    }

    @Test
    fun `missing branch with no available branches handled safely`() {
        val data = mapOf(
            "role" to "waiter",
            "tenantId" to "rest_downtown_01",
            "status" to "active"
        )

        val result = resolver.evaluateProfileData(
            uid = "staff_uid_123",
            authEmail = "john@example.com",
            data = data
        )

        // Fails closed if branch cannot be resolved
        assertTrue(result is TenantResolutionState.Unauthorized)
        val unauthorized = result as TenantResolutionState.Unauthorized
        assertTrue(unauthorized.reason.contains("No active branches found"))
    }

    @Test
    fun `multi-branch staff with assigned branches prompts branch selection`() {
        val data = mapOf(
            "role" to "waiter",
            "tenantId" to "rest_downtown_01",
            "branchIds" to listOf("branch_north", "branch_south"),
            "status" to "active"
        )

        val result = resolver.evaluateProfileData(
            uid = "staff_uid_123",
            authEmail = "john@example.com",
            data = data
        )

        assertTrue(result is TenantResolutionState.BranchSelectionRequired)
        val selection = result as TenantResolutionState.BranchSelectionRequired
        assertEquals(2, selection.availableBranches.size)
        assertEquals("branch_north", selection.availableBranches[0].branchId)
        assertEquals("branch_south", selection.availableBranches[1].branchId)
    }

    @Test
    fun `unauthorized branch selection is strictly rejected`() {
        val data = mapOf(
            "role" to "waiter",
            "tenantId" to "rest_downtown_01",
            "branchId" to "branch_main",
            "status" to "active"
        )

        val result = resolver.evaluateProfileData(
            uid = "staff_uid_123",
            authEmail = "john@example.com",
            data = data,
            selectedBranchId = "branch_unauthorized_99"
        )

        assertTrue(result is TenantResolutionState.Unauthorized)
        val unauthorized = result as TenantResolutionState.Unauthorized
        assertTrue(unauthorized.reason.contains("not authorized"))
    }

    @Test
    fun `inactive or suspended accounts are rejected immediately`() {
        val statuses = listOf("inactive", "disabled", "suspended", "revoked", "deleted")

        for (status in statuses) {
            val data = mapOf(
                "role" to "waiter",
                "tenantId" to "rest_downtown_01",
                "branchId" to "branch_main",
                "status" to status
            )

            val result = resolver.evaluateProfileData(
                uid = "staff_uid_123",
                authEmail = "john@example.com",
                data = data
            )

            assertTrue("Status $status should be unauthorized", result is TenantResolutionState.Unauthorized)
            val unauthorized = result as TenantResolutionState.Unauthorized
            assertTrue(unauthorized.reason.contains(status, ignoreCase = true))
        }
    }

    @Test
    fun `unsupported role like captain is rejected by tenant resolver`() {
        val data = mapOf(
            "role" to "captain",
            "tenantId" to "rest_downtown_01",
            "branchId" to "branch_main",
            "status" to "active"
        )

        val result = resolver.evaluateProfileData(
            uid = "staff_uid_123",
            authEmail = "john@example.com",
            data = data
        )

        assertTrue(result is TenantResolutionState.Unauthorized)
        val unauthorized = result as TenantResolutionState.Unauthorized
        assertTrue(unauthorized.reason.contains("captain", ignoreCase = true))
    }
}
