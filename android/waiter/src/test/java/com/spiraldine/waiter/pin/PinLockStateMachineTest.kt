package com.spiraldine.waiter.pin

import com.spiraldine.waiter.data.session.PinLockStateMachine
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class PinLockStateMachineTest {

    private lateinit var stateMachine: PinLockStateMachine

    @Before
    fun setup() {
        stateMachine = PinLockStateMachine(
            maxAttempts = 5,
            inactivityTimeoutMs = 60_000L
        )
    }

    @Test
    fun `initial state is unlocked and bound to no user`() {
        assertFalse(stateMachine.isLocked)
        assertFalse(stateMachine.isPermanentlyLocked)
        assertEquals(5, stateMachine.remainingAttempts)
        assertNull(stateMachine.boundUid)
    }

    @Test
    fun `inactivity after 60 seconds triggers lock`() {
        val baseTime = 1_000_000L
        stateMachine.bindUser("waiter_john")
        stateMachine.recordActivity(baseTime)

        // 30 seconds elapsed -> not locked
        assertFalse(stateMachine.checkInactivity(baseTime + 30_000L))
        assertFalse(stateMachine.isLocked)

        // 59 seconds elapsed -> not locked
        assertFalse(stateMachine.checkInactivity(baseTime + 59_999L))
        assertFalse(stateMachine.isLocked)

        // 60 seconds elapsed -> locked
        assertTrue(stateMachine.checkInactivity(baseTime + 60_000L))
        assertTrue(stateMachine.isLocked)
    }

    @Test
    fun `activity resets the inactivity timer`() {
        val baseTime = 1_000_000L
        stateMachine.bindUser("waiter_john")
        stateMachine.recordActivity(baseTime)

        // Active at 50 seconds
        stateMachine.recordActivity(baseTime + 50_000L)

        // At 70 seconds from baseTime (only 20s from last activity) -> still unlocked
        assertFalse(stateMachine.checkInactivity(baseTime + 70_000L))
        assertFalse(stateMachine.isLocked)

        // At 111 seconds (61s from last activity) -> locked
        assertTrue(stateMachine.checkInactivity(baseTime + 111_000L))
        assertTrue(stateMachine.isLocked)
    }

    @Test
    fun `enrolled PIN unlocks the session correctly`() {
        stateMachine.bindUser("waiter_john")
        stateMachine.enrollPin("waiter_john", "4321")
        stateMachine.lockNow()
        assertTrue(stateMachine.isLocked)

        val unlocked = stateMachine.unlock("4321")
        assertTrue(unlocked)
        assertFalse(stateMachine.isLocked)
        assertEquals(5, stateMachine.remainingAttempts)
    }

    @Test
    fun `incorrect PIN does not unlock and decrements remaining attempts`() {
        stateMachine.bindUser("waiter_john")
        stateMachine.enrollPin("waiter_john", "4321")
        stateMachine.lockNow()

        val unlocked = stateMachine.unlock("9999")
        assertFalse(unlocked)
        assertTrue(stateMachine.isLocked)
        assertEquals(4, stateMachine.remainingAttempts)
        assertEquals(1, stateMachine.failedAttempts)
    }

    @Test
    fun `exceeding attempt limit permanently locks the terminal`() {
        stateMachine.bindUser("waiter_john")
        stateMachine.enrollPin("waiter_john", "4321")
        stateMachine.lockNow()

        repeat(5) {
            stateMachine.unlock("0000")
        }

        assertTrue(stateMachine.isLocked)
        assertTrue(stateMachine.isPermanentlyLocked)
        assertEquals(0, stateMachine.remainingAttempts)

        // Even entering the correct PIN now fails
        assertFalse(stateMachine.unlock("4321"))
        assertTrue(stateMachine.isPermanentlyLocked)
    }

    @Test
    fun `PIN unlock never alters the bound authenticated staff UID`() {
        val originalUid = "waiter_exclusive_uid_999"
        stateMachine.bindUser(originalUid)
        stateMachine.enrollPin(originalUid, "7890")
        stateMachine.lockNow()

        assertEquals(originalUid, stateMachine.boundUid)

        stateMachine.unlock("7890")
        assertEquals(originalUid, stateMachine.boundUid)
    }

    @Test
    fun `reset clears enrolled PIN and restores clean state`() {
        stateMachine.bindUser("waiter_john")
        stateMachine.enrollPin("waiter_john", "1111")
        stateMachine.lockNow()

        stateMachine.reset()

        assertFalse(stateMachine.isLocked)
        assertFalse(stateMachine.isPermanentlyLocked)
        assertNull(stateMachine.boundUid)
        assertFalse(stateMachine.isPinEnrolled())
    }
}
