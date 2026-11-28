package com.spiraldine.waiter.auth

import com.spiraldine.waiter.data.auth.RoleValidator
import org.junit.Assert.*
import org.junit.Test

class RoleValidatorTest {

    @Test
    fun `canonical waiter role is accepted`() {
        assertTrue(RoleValidator.isValidRole("waiter"))
        assertTrue(RoleValidator.isValidRole("WAITER"))
        assertTrue(RoleValidator.isValidRole(" waiter "))
        assertTrue(RoleValidator.validateRole("waiter").isSuccess)
    }

    @Test
    fun `captain role is strictly rejected`() {
        assertFalse(RoleValidator.isValidRole("captain"))
        assertFalse(RoleValidator.isValidRole("CAPTAIN"))
        val result = RoleValidator.validateRole("captain")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is SecurityException)
        assertTrue(result.exceptionOrNull()?.message?.contains("captain") == true)
    }

    @Test
    fun `manager role is strictly rejected`() {
        assertFalse(RoleValidator.isValidRole("manager"))
        val result = RoleValidator.validateRole("manager")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is SecurityException)
    }

    @Test
    fun `customer and guest roles are strictly rejected`() {
        assertFalse(RoleValidator.isValidRole("customer"))
        assertFalse(RoleValidator.isValidRole("guest"))
        assertTrue(RoleValidator.validateRole("customer").isFailure)
        assertTrue(RoleValidator.validateRole("guest").isFailure)
    }

    @Test
    fun `other staff roles like cashier, owner, admin, chef are rejected`() {
        assertFalse(RoleValidator.isValidRole("cashier"))
        assertFalse(RoleValidator.isValidRole("owner"))
        assertFalse(RoleValidator.isValidRole("admin"))
        assertFalse(RoleValidator.isValidRole("chef"))
        assertFalse(RoleValidator.isValidRole("kitchen_staff"))
    }

    @Test
    fun `unknown roles are strictly rejected`() {
        assertFalse(RoleValidator.isValidRole("super_hero"))
        assertFalse(RoleValidator.isValidRole("floor_supervisor"))
        val result = RoleValidator.validateRole("some_random_role")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("some_random_role") == true)
    }

    @Test
    fun `null and empty roles are strictly rejected`() {
        assertFalse(RoleValidator.isValidRole(null))
        assertFalse(RoleValidator.isValidRole(""))
        assertFalse(RoleValidator.isValidRole("   "))

        val nullResult = RoleValidator.validateRole(null)
        assertTrue(nullResult.isFailure)
        assertTrue(nullResult.exceptionOrNull() is IllegalArgumentException)

        val emptyResult = RoleValidator.validateRole("  ")
        assertTrue(emptyResult.isFailure)
        assertTrue(emptyResult.exceptionOrNull() is IllegalArgumentException)
    }
}
