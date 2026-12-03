package com.spiraldine.waiter.hardening

import com.spiraldine.waiter.audio.WaiterHapticManager
import com.spiraldine.waiter.audio.WaiterSoundManager
import com.spiraldine.waiter.util.NetworkConnectivityMonitor
import com.spiraldine.waiter.util.NetworkStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WaiterPhase29HardeningTest {

    @Test
    fun testSoundManagerMuteControls() {
        val soundManager = WaiterSoundManager()
        assertFalse(soundManager.isMuted.value)

        val mutedState = soundManager.toggleMute()
        assertTrue(mutedState)
        assertTrue(soundManager.isMuted.value)

        soundManager.setMuted(false)
        assertFalse(soundManager.isMuted.value)
    }

    @Test
    fun testSoundManagerDeduplicationAndInitialSeed() {
        val soundManager = WaiterSoundManager()

        // Seed initial alerts
        val initialAlerts = listOf("alert_seed_1", "alert_seed_2", "alert_seed_3")
        soundManager.seedExistingAlerts(initialAlerts)

        assertTrue(soundManager.isAlertAnnounced("alert_seed_1"))
        assertTrue(soundManager.isAlertAnnounced("alert_seed_2"))
        assertTrue(soundManager.isAlertAnnounced("alert_seed_3"))
        assertFalse(soundManager.isAlertAnnounced("alert_fresh_1"))

        // Record a new alert
        soundManager.recordAnnouncedAlert("alert_fresh_1")
        assertTrue(soundManager.isAlertAnnounced("alert_fresh_1"))
    }

    @Test
    fun testSoundManagerStaleAlertSuppression() {
        val soundManager = WaiterSoundManager()
        val now = 1000000000L

        // Alert A: 15 minutes old (> 10m threshold) -> Suppressed
        val staleReadyTime = now - (15 * 60 * 1000L)
        val staleResult = soundManager.notifyKitchenPickup(
            orderId = "ord_stale_1",
            tableNumber = "4",
            readyAtMillis = staleReadyTime,
            currentTimeMillis = now
        )
        assertFalse("Stale pickup alert (>10m) must be suppressed", staleResult)
        assertTrue(soundManager.isAlertAnnounced("pickup_ord_stale_1"))

        // Alert B: Stale assistance call (12 minutes old) -> Suppressed
        val staleCreateTime = now - (12 * 60 * 1000L)
        val staleAssistResult = soundManager.notifyAssistanceRequest(
            alertId = "req_stale_1",
            tableNumber = "5",
            category = "Water",
            createdAtMillis = staleCreateTime,
            currentTimeMillis = now
        )
        assertFalse("Stale assistance request (>10m) must be suppressed", staleAssistResult)
        assertTrue(soundManager.isAlertAnnounced("assist_req_stale_1"))
    }

    @Test
    fun testSoundManagerHistoryEvictionBound() {
        val soundManager = WaiterSoundManager()

        // Push 1005 alerts (exceeding MAX_ANNOUNCED_HISTORY = 1000)
        for (i in 1..1005) {
            soundManager.recordAnnouncedAlert("alert_evict_$i")
        }

        // Oldest 5 entries should have been evicted
        assertFalse(soundManager.isAlertAnnounced("alert_evict_1"))
        assertFalse(soundManager.isAlertAnnounced("alert_evict_5"))

        // Recent entries should remain
        assertTrue(soundManager.isAlertAnnounced("alert_evict_6"))
        assertTrue(soundManager.isAlertAnnounced("alert_evict_1005"))
    }

    @Test
    fun testHapticManagerToggleAndPatternTimings() {
        val hapticManager = WaiterHapticManager()
        assertTrue(hapticManager.isHapticsEnabled.value)

        val toggled = hapticManager.toggleHaptics()
        assertFalse(toggled)
        assertFalse(hapticManager.isHapticsEnabled.value)

        hapticManager.setHapticsEnabled(true)
        assertTrue(hapticManager.isHapticsEnabled.value)

        // Verify timing constants
        assertEquals(4, WaiterHapticManager.PATTERN_ASSISTANCE.size)
        assertEquals(0L, WaiterHapticManager.PATTERN_ASSISTANCE[0])
        assertEquals(180L, WaiterHapticManager.PATTERN_ASSISTANCE[1])

        assertEquals(2, WaiterHapticManager.PATTERN_PICKUP.size)
        assertEquals(0L, WaiterHapticManager.PATTERN_PICKUP[0])
        assertEquals(300L, WaiterHapticManager.PATTERN_PICKUP[1])

        assertEquals(2, WaiterHapticManager.PATTERN_SUCCESS.size)
        assertEquals(50L, WaiterHapticManager.PATTERN_SUCCESS[1])

        assertEquals(6, WaiterHapticManager.PATTERN_WARNING.size)
    }

    @Test
    fun testNetworkConnectivityMonitorTransitions() {
        val monitor = NetworkConnectivityMonitor(initialStatus = NetworkStatus.ONLINE)
        assertTrue(monitor.isOnline)
        assertEquals(NetworkStatus.ONLINE, monitor.networkStatus.value)

        monitor.setStatusForTesting(NetworkStatus.OFFLINE)
        assertFalse(monitor.isOnline)
        assertEquals(NetworkStatus.OFFLINE, monitor.networkStatus.value)

        monitor.setStatusForTesting(NetworkStatus.ONLINE)
        assertTrue(monitor.isOnline)
        assertEquals(NetworkStatus.ONLINE, monitor.networkStatus.value)
    }
}
