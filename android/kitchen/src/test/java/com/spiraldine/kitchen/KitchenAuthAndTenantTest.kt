package com.spiraldine.kitchen

import com.spiraldine.kitchen.data.model.KitchenRoleAuthorizer
import com.spiraldine.kitchen.data.model.StaffProfile
import com.spiraldine.kitchen.data.model.TenantResolutionState
import com.spiraldine.kitchen.data.repository.FirebaseConfig
import org.junit.Assert.*
import org.junit.Test

class KitchenAuthAndTenantTest {

    @Test
    fun `test kitchen role authorizer allows authorized roles`() {
        val allowedRoles = listOf(
            "chef",
            "CHEF",
            "kitchen",
            "kitchen_staff",
            "manager",
            "admin",
            "owner",
            "restaurant_owner",
            "super_admin"
        )
        for (role in allowedRoles) {
            assertTrue("Role '$role' should be authorized", KitchenRoleAuthorizer.isAuthorized(role))
        }
    }

    @Test
    fun `test kitchen role authorizer rejects unauthorized roles`() {
        val unauthorizedRoles = listOf(
            "customer",
            "CUSTOMER",
            "diner",
            "guest",
            "waiter", // Waiters do not prepare food on kitchen KDS terminal
            "delivery_boy",
            "cashier",
            "unknown",
            "",
            null
        )
        for (role in unauthorizedRoles) {
            assertFalse("Role '$role' should NOT be authorized for kitchen display", KitchenRoleAuthorizer.isAuthorized(role))
        }
    }

    @Test
    fun `test tenant resolution state models`() {
        val profile = StaffProfile(
            uid = "usr_chef_1",
            email = "chef@bistro.com",
            displayName = "Chef Charlie",
            role = "chef",
            tenantId = "tenant_bistro",
            branchId = "main",
            restaurantName = "Bistro Grand"
        )

        val resolved = TenantResolutionState.Resolved(profile)
        assertEquals("tenant_bistro", resolved.profile.tenantId)
        assertEquals("chef", resolved.profile.role)

        val unauth = TenantResolutionState.UnauthorizedRole("customer", "usr_cust_1")
        assertEquals("customer", unauth.role)

        val suspended = TenantResolutionState.AccountSuspended("usr_chef_bad", "Deactivated by owner")
        assertEquals("Deactivated by owner", suspended.reason)
    }

    @Test
    fun `test environment isolation rejects production id in dev flavor`() {
        try {
            FirebaseConfig.resolveValidatedConfig(
                appEnv = "dev",
                configured = true,
                apiKey = "AIzaSyFakeKey1234567890",
                projectId = "spiral-restaurant-saas-v1", // Forbidden in dev
                applicationId = "com.spiraldine.kitchen.dev",
                storageBucket = "spiral-restaurant-saas-v1.firebasestorage.app",
                gcmSenderId = "123456789"
            )
            fail("Expected IllegalStateException due to environment isolation violation")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("refuses to connect to production Firebase project"))
        }
    }

    @Test
    fun `test environment configuration accepts valid isolated dev settings`() {
        val config = FirebaseConfig.resolveValidatedConfig(
            appEnv = "dev",
            configured = true,
            apiKey = "AIzaSyFakeKey1234567890",
            projectId = "spiral-dev-isolated",
            applicationId = "com.spiraldine.kitchen.dev",
            storageBucket = "spiral-dev-isolated.firebasestorage.app",
            gcmSenderId = "123456789"
        )
        assertEquals("spiral-dev-isolated", config.projectId)
        assertEquals("dev", config.appEnv)
    }
}
