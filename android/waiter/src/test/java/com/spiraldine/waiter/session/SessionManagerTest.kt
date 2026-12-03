package com.spiraldine.waiter.session

import com.spiraldine.waiter.data.model.SessionState
import com.spiraldine.waiter.data.model.WaiterUserProfile
import com.spiraldine.waiter.data.session.InactivityPinLockManager
import com.spiraldine.waiter.data.session.SessionManager
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class SessionManagerTest {

    private val testDispatcher = StandardTestDispatcher()
    private val testScope = TestScope(testDispatcher)
    private lateinit var sessionManager: SessionManager
    private var cacheCleanCount = 0

    @Before
    fun setup() {
        cacheCleanCount = 0
        sessionManager = SessionManager(
            pinLockManager = InactivityPinLockManager(),
            firestoreProvider = { throw UnsupportedOperationException("No Firestore in unit test") },
            coroutineScope = testScope,
            ioDispatcher = testDispatcher,
            cacheCleaner = {
                cacheCleanCount++
            }
        )
    }

    @Test
    fun `initial state is Unauthenticated`() {
        assertEquals(SessionState.Unauthenticated, sessionManager.sessionState.value)
        assertNull(sessionManager.activeProfile)
        assertNull(sessionManager.currentUid)
    }

    @Test
    fun `valid profile establishes authenticated session`() {
        val profile = WaiterUserProfile(
            uid = "waiter_123",
            email = "waiter@spiraldine.com",
            displayName = "Alice Waiter",
            role = "waiter",
            tenantId = "rest_001",
            branchId = "branch_downtown",
            status = "active"
        )

        sessionManager.bindActiveProfile(profile)

        val state = sessionManager.sessionState.value
        assertTrue(state is SessionState.Authenticated)
        val authenticated = state as SessionState.Authenticated
        assertEquals("waiter_123", authenticated.profile.uid)
        assertEquals("rest_001", authenticated.profile.tenantId)
        assertEquals("branch_downtown", authenticated.profile.branchId)
        assertFalse(authenticated.isVerificationDegraded)
        assertNull(authenticated.degradationReason)
        assertEquals(profile, sessionManager.activeProfile)
    }

    @Test
    fun `inactive profile is rejected and transitions to Suspended`() = runTest(testDispatcher) {
        val inactiveProfile = WaiterUserProfile(
            uid = "waiter_inactive",
            email = "inactive@spiraldine.com",
            displayName = "Suspended Waiter",
            role = "waiter",
            tenantId = "rest_001",
            branchId = "branch_main",
            status = "suspended"
        )

        sessionManager.bindActiveProfile(inactiveProfile)
        advanceUntilIdle()

        val state = sessionManager.sessionState.value
        assertTrue(state is SessionState.Suspended)
        assertNull(sessionManager.activeProfile)
        assertEquals(1, cacheCleanCount)
    }

    @Test
    fun `unauthorized role is rejected and transitions to Unauthorized`() = runTest(testDispatcher) {
        val captainProfile = WaiterUserProfile(
            uid = "captain_user",
            email = "captain@spiraldine.com",
            displayName = "Captain User",
            role = "captain",
            tenantId = "rest_001",
            branchId = "branch_main",
            status = "active"
        )

        sessionManager.bindActiveProfile(captainProfile)
        advanceUntilIdle()

        val state = sessionManager.sessionState.value
        assertTrue(state is SessionState.Unauthorized)
        assertNull(sessionManager.activeProfile)
        assertEquals(1, cacheCleanCount)
    }

    @Test
    fun `repeated cleanup calls are safe and idempotent`() = runTest(testDispatcher) {
        val profile = WaiterUserProfile(
            uid = "waiter_test",
            email = "test@spiraldine.com",
            displayName = "Test",
            role = "waiter",
            tenantId = "rest_001",
            branchId = "branch_1",
            status = "active"
        )
        sessionManager.bindActiveProfile(profile)

        // Multiple cleanups should never crash or throw
        sessionManager.cleanup()
        sessionManager.cleanup()
        sessionManager.cleanup()
        advanceUntilIdle()

        assertNull(sessionManager.activeProfile)
        assertNull(sessionManager.currentUid)
        assertEquals(3, cacheCleanCount)
    }

    @Test
    fun `explicit logout clears active profile, wipes cache, and sets Unauthenticated state`() = runTest(testDispatcher) {
        val profile = WaiterUserProfile(
            uid = "waiter_alice",
            email = "alice@spiraldine.com",
            displayName = "Alice",
            role = "waiter",
            tenantId = "rest_001",
            branchId = "branch_1",
            status = "active"
        )
        sessionManager.bindActiveProfile(profile)
        assertTrue(sessionManager.sessionState.value is SessionState.Authenticated)

        sessionManager.logout()
        advanceUntilIdle()

        assertEquals(SessionState.Unauthenticated, sessionManager.sessionState.value)
        assertNull(sessionManager.activeProfile)
        assertEquals(1, cacheCleanCount)
    }

    @Test
    fun `employee suspension triggers immediate cache cleanup`() = runTest(testDispatcher) {
        val profile = WaiterUserProfile(
            uid = "waiter_bob",
            email = "bob@spiraldine.com",
            displayName = "Bob",
            role = "waiter",
            tenantId = "rest_001",
            branchId = "branch_1",
            status = "active"
        )
        sessionManager.bindActiveProfile(profile)
        assertTrue(sessionManager.sessionState.value is SessionState.Authenticated)

        sessionManager.terminateSessionSuspended("Staff account has been suspended by administrator.")
        advanceUntilIdle()

        val state = sessionManager.sessionState.value
        assertTrue(state is SessionState.Suspended)
        assertNull(sessionManager.activeProfile)
        assertEquals(1, cacheCleanCount)
    }

    @Test
    fun `deleted user profile triggers immediate cache cleanup and Unauthorized state`() = runTest(testDispatcher) {
        val profile = WaiterUserProfile(
            uid = "waiter_charlie",
            email = "charlie@spiraldine.com",
            displayName = "Charlie",
            role = "waiter",
            tenantId = "rest_001",
            branchId = "branch_1",
            status = "active"
        )
        sessionManager.bindActiveProfile(profile)
        assertTrue(sessionManager.sessionState.value is SessionState.Authenticated)

        sessionManager.terminateSessionUnauthorized("User profile was removed. Session terminated.")
        advanceUntilIdle()

        val state = sessionManager.sessionState.value
        assertTrue(state is SessionState.Unauthorized)
        assertNull(sessionManager.activeProfile)
        assertEquals(1, cacheCleanCount)
    }

    @Test
    fun `account switching wipes cache before binding new profile`() = runTest(testDispatcher) {
        val user1 = WaiterUserProfile(
            uid = "waiter_1",
            email = "user1@spiraldine.com",
            displayName = "User 1",
            role = "waiter",
            tenantId = "tenant_A",
            branchId = "branch_A1",
            status = "active"
        )
        val user2 = WaiterUserProfile(
            uid = "waiter_2",
            email = "user2@spiraldine.com",
            displayName = "User 2",
            role = "waiter",
            tenantId = "tenant_B",
            branchId = "branch_B1",
            status = "active"
        )

        sessionManager.bindActiveProfile(user1)
        assertEquals("waiter_1", sessionManager.currentUid)

        // Switch account by logging out first
        sessionManager.logout()
        advanceUntilIdle()
        assertEquals(1, cacheCleanCount)
        assertNull(sessionManager.activeProfile)

        // New employee logs in
        sessionManager.bindActiveProfile(user2)
        assertEquals("waiter_2", sessionManager.currentUid)
        assertEquals("tenant_B", sessionManager.currentTenantId)
    }

    @Test
    fun `temporary listener network error transitions to degraded verification without terminating session`() {
        val profile = WaiterUserProfile(
            uid = "waiter_dan",
            email = "dan@spiraldine.com",
            displayName = "Dan",
            role = "waiter",
            tenantId = "rest_001",
            branchId = "branch_1",
            status = "active"
        )
        sessionManager.bindActiveProfile(profile)
        assertFalse(sessionManager.isListenerDegraded.value)

        val networkError = IOException("Network connection lost. Firestore transport unreachable.")
        sessionManager.handleProfileListenerError(networkError)

        assertTrue(sessionManager.isListenerDegraded.value)
        val state = sessionManager.sessionState.value
        assertTrue(state is SessionState.Authenticated)
        val authenticated = state as SessionState.Authenticated
        assertTrue(authenticated.isVerificationDegraded)
        assertNotNull(authenticated.degradationReason)
        assertTrue(authenticated.degradationReason!!.contains("Live profile verification unavailable"))
        // Profile remains preserved in read-only degraded mode
        assertEquals("waiter_dan", sessionManager.currentUid)
        // Cache was NOT wiped because this is a temporary network issue, NOT confirmed deactivation
        assertEquals(0, cacheCleanCount)
    }

    @Test
    fun `permission denied listener error terminates session and wipes cache immediately`() = runTest(testDispatcher) {
        val profile = WaiterUserProfile(
            uid = "waiter_eve",
            email = "eve@spiraldine.com",
            displayName = "Eve",
            role = "waiter",
            tenantId = "rest_001",
            branchId = "branch_1",
            status = "active"
        )
        sessionManager.bindActiveProfile(profile)

        // Mock a FirestoreException with PERMISSION_DENIED
        val permError = com.google.firebase.firestore.FirebaseFirestoreException(
            "Missing or insufficient permissions.",
            com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED
        )
        sessionManager.handleProfileListenerError(permError)
        advanceUntilIdle()

        val state = sessionManager.sessionState.value
        assertTrue(state is SessionState.Unauthorized)
        assertFalse(state is SessionState.Suspended)
        val unauthorized = state as SessionState.Unauthorized
        assertTrue(unauthorized.reason.contains("denied by security rules"))
        assertNull(sessionManager.activeProfile)
        assertEquals(1, cacheCleanCount)
    }

    @Test
    fun `confirmed inactive profile snapshot terminates session with Suspended state`() = runTest(testDispatcher) {
        val profile = WaiterUserProfile(
            uid = "waiter_snapshot_test",
            email = "snap@spiraldine.com",
            displayName = "Snap Test",
            role = "waiter",
            tenantId = "rest_001",
            branchId = "branch_1",
            status = "active"
        )
        sessionManager.bindActiveProfile(profile)

        sessionManager.handleProfileSnapshot(mapOf("status" to "suspended", "role" to "waiter"))
        advanceUntilIdle()

        val state = sessionManager.sessionState.value
        assertTrue(state is SessionState.Suspended)
        assertFalse(state is SessionState.Unauthorized)
        assertNull(sessionManager.activeProfile)
        assertEquals(1, cacheCleanCount)
    }

    @Test
    fun `confirmed removed profile snapshot terminates session with Unauthorized state`() = runTest(testDispatcher) {
        val profile = WaiterUserProfile(
            uid = "waiter_removed_test",
            email = "removed@spiraldine.com",
            displayName = "Removed Test",
            role = "waiter",
            tenantId = "rest_001",
            branchId = "branch_1",
            status = "active"
        )
        sessionManager.bindActiveProfile(profile)

        sessionManager.handleProfileMissing()
        advanceUntilIdle()

        val state = sessionManager.sessionState.value
        assertTrue(state is SessionState.Unauthorized)
        assertFalse(state is SessionState.Suspended)
        assertNull(sessionManager.activeProfile)
        assertEquals(1, cacheCleanCount)
    }

    @Test
    fun `valid active snapshot restores verified state after degraded state`() {
        val profile = WaiterUserProfile(
            uid = "waiter_dan",
            email = "dan@spiraldine.com",
            displayName = "Dan",
            role = "waiter",
            tenantId = "rest_001",
            branchId = "branch_1",
            status = "active"
        )
        sessionManager.bindActiveProfile(profile)
        assertFalse(sessionManager.isListenerDegraded.value)

        // 1. Enter degraded state via transport/network error
        val networkError = IOException("Network connection lost. Firestore transport unreachable.")
        sessionManager.handleProfileListenerError(networkError)
        assertTrue(sessionManager.isListenerDegraded.value)
        val degradedState = sessionManager.sessionState.value as SessionState.Authenticated
        assertTrue(degradedState.isVerificationDegraded)
        assertNotNull(degradedState.degradationReason)

        // 2. Active snapshot arrives when connection is restored
        sessionManager.handleProfileSnapshot(mapOf("status" to "active", "role" to "waiter"))

        assertFalse(sessionManager.isListenerDegraded.value)
        val restoredState = sessionManager.sessionState.value as SessionState.Authenticated
        assertFalse(restoredState.isVerificationDegraded)
        assertNull(restoredState.degradationReason)
        assertEquals("waiter_dan", sessionManager.currentUid)
    }

    @Test
    fun `cache cleanup completes before new account becomes authenticated`() = runTest(testDispatcher) {
        val user1 = WaiterUserProfile(
            uid = "waiter_1",
            email = "user1@spiraldine.com",
            displayName = "User 1",
            role = "waiter",
            tenantId = "tenant_A",
            branchId = "branch_A1",
            status = "active"
        )
        val user2 = WaiterUserProfile(
            uid = "waiter_2",
            email = "user2@spiraldine.com",
            displayName = "User 2",
            role = "waiter",
            tenantId = "tenant_B",
            branchId = "branch_B1",
            status = "active"
        )

        sessionManager.bindActiveProfile(user1)
        sessionManager.logout()

        // Verify that awaitAndVerifyCacheCleaned joins the cleanup before user2 binds
        val cleanupResult = sessionManager.awaitAndVerifyCacheCleaned()
        assertTrue(cleanupResult.isSuccess)
        assertEquals(1, cacheCleanCount)
        assertTrue(sessionManager.lastCleanupSucceeded)

        sessionManager.bindActiveProfile(user2)
        assertEquals("waiter_2", sessionManager.currentUid)
        assertEquals("tenant_B", sessionManager.currentTenantId)
    }

    @Test
    fun `failed cache cleanup fails closed and rejects binding new user profile`() = runTest(testDispatcher) {
        val user1 = WaiterUserProfile(
            uid = "waiter_1",
            email = "user1@spiraldine.com",
            displayName = "User 1",
            role = "waiter",
            tenantId = "tenant_A",
            branchId = "branch_A1",
            status = "active"
        )
        val user2 = WaiterUserProfile(
            uid = "waiter_2",
            email = "user2@spiraldine.com",
            displayName = "User 2",
            role = "waiter",
            tenantId = "tenant_B",
            branchId = "branch_B1",
            status = "active"
        )

        sessionManager.bindActiveProfile(user1)

        // Make cache cleaner fail (simulate SQLite disk full or locked)
        sessionManager.cacheCleaner = {
            throw IOException("Disk I/O failure: SQLite database locked")
        }

        sessionManager.logout()
        advanceUntilIdle()

        // Cache cleanup failed
        assertFalse(sessionManager.lastCleanupSucceeded)

        // Attempting to await cleanup returns failure
        val cleanupResult = sessionManager.awaitAndVerifyCacheCleaned()
        assertTrue(cleanupResult.isFailure)
        assertTrue(cleanupResult.exceptionOrNull() is SecurityException)

        // Attempting to bind a new profile must fail closed immediately
        sessionManager.bindActiveProfile(user2)

        val state = sessionManager.sessionState.value
        assertTrue(state is SessionState.Unauthorized)
        val unauthorized = state as SessionState.Unauthorized
        assertTrue(unauthorized.reason.contains("previous session cache cleanup failed"))
        assertNull(sessionManager.activeProfile)
    }

    @Test
    fun `recovery from failed cleanup allows new session once cache is successfully wiped`() = runTest(testDispatcher) {
        val user1 = WaiterUserProfile(
            uid = "waiter_1",
            email = "user1@spiraldine.com",
            displayName = "User 1",
            role = "waiter",
            tenantId = "tenant_A",
            branchId = "branch_A1",
            status = "active"
        )
        val user2 = WaiterUserProfile(
            uid = "waiter_2",
            email = "user2@spiraldine.com",
            displayName = "User 2",
            role = "waiter",
            tenantId = "tenant_B",
            branchId = "branch_B1",
            status = "active"
        )

        sessionManager.bindActiveProfile(user1)

        var shouldFail = true
        sessionManager.cacheCleaner = {
            if (shouldFail) throw IOException("Database locked")
            cacheCleanCount++
        }

        sessionManager.logout()
        advanceUntilIdle()
        assertFalse(sessionManager.lastCleanupSucceeded)

        // Now database unlocks, retry succeeds
        shouldFail = false
        val cleanupResult = sessionManager.awaitAndVerifyCacheCleaned()
        assertTrue(cleanupResult.isSuccess)
        assertTrue(sessionManager.lastCleanupSucceeded)

        sessionManager.bindActiveProfile(user2)
        val state = sessionManager.sessionState.value
        assertTrue(state is SessionState.Authenticated)
        assertEquals("waiter_2", sessionManager.currentUid)
    }
}
