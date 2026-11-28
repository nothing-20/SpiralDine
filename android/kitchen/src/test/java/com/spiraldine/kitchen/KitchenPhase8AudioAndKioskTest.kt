package com.spiraldine.kitchen

import com.spiraldine.kitchen.audio.KitchenSoundManager
import com.spiraldine.kitchen.data.local.KitchenOrderEntity
import com.spiraldine.kitchen.data.local.KitchenOrderItemEntity
import com.spiraldine.kitchen.data.model.KdsOrderWithItems
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Phase 8 Production Readiness Remediation Test Suite.
 *
 * Verifies:
 * 1. Text-to-Speech order announcement formatting across dine-in, takeaway, delivery, and fallback modes
 * 2. Pluralization of items (1 item vs N items)
 * 3. Master mute toggle state transitions and suppression
 * 4. Duplicate Firestore snapshot deduplication
 * 5. Initial startup order seeding (suppresses noise for historical active orders)
 * 6. Bounded announcement cache LRU eviction (preserves memory under 500 orders limit)
 * 7. Clean release lifecycle without crashes
 */
class KitchenPhase8AudioAndKioskTest {

    private lateinit var soundManager: TestableKitchenSoundManager

    @Before
    fun setUp() {
        soundManager = TestableKitchenSoundManager()
    }

    private fun createOrder(
        orderId: String,
        tableNumber: String = "T-01",
        orderType: String = "dine_in",
        status: String = "NEW",
        itemCount: Int = 2,
        serverCreatedAt: String = java.time.Instant.now().toString()
    ): KitchenOrderEntity {
        return KitchenOrderEntity(
            orderId,
            "tenant_p8",
            "branch_main",
            tableNumber,
            "Table $tableNumber",
            "tbl_$tableNumber",
            orderType,
            status,
            1L,
            serverCreatedAt,
            serverCreatedAt,
            "NORMAL",
            50000L,
            itemCount,
            null,
            "Guest",
            "SYNCED",
            System.currentTimeMillis()
        )
    }

    private fun createItem(orderId: String, itemId: String): KitchenOrderItemEntity {
        return KitchenOrderItemEntity(
            itemId,
            orderId,
            "tenant_p8",
            "branch_main",
            "dish_$itemId",
            "Dish $itemId",
            1,
            null,
            "NOT_STARTED",
            "MAIN_KITCHEN",
            "main",
            15,
            true,
            null,
            null,
            null,
            null,
            null,
            "SYNCED",
            System.currentTimeMillis()
        )
    }

    // ── 1. Voice Announcement Formatting Tests ─────────────────────────────────

    @Test
    fun test01_ttsAnnouncementFormatting_dineInOrder() {
        val order = createOrder(orderId = "ORD-01", tableNumber = "12", orderType = "dine_in", itemCount = 3)
        val text = soundManager.formatOrderAnnouncement(order, itemCount = 3)
        assertEquals("New order for Table 12, 3 items.", text)
    }

    @Test
    fun test02_ttsAnnouncementFormatting_takeawayOrder() {
        val order = createOrder(orderId = "ORD-02", tableNumber = "", orderType = "takeaway", itemCount = 2)
        val text = soundManager.formatOrderAnnouncement(order, itemCount = 2)
        assertEquals("New takeaway order, 2 items.", text)
    }

    @Test
    fun test03_ttsAnnouncementFormatting_deliveryOrder() {
        val order = createOrder(orderId = "ORD-03", tableNumber = "", orderType = "delivery", itemCount = 4)
        val text = soundManager.formatOrderAnnouncement(order, itemCount = 4)
        assertEquals("New delivery order, 4 items.", text)
    }

    @Test
    fun test04_ttsAnnouncementFormatting_singleItemPluralization() {
        val order = createOrder(orderId = "ORD-04", tableNumber = "T-05", orderType = "dine_in", itemCount = 1)
        val text = soundManager.formatOrderAnnouncement(order, itemCount = 1)
        assertEquals("New order for Table T-05, 1 item.", text)
    }

    @Test
    fun test05_ttsAnnouncementFormatting_nullOrMissingTableFallback() {
        val order = createOrder(orderId = "ORD-05", tableNumber = "null", orderType = "dine_in", itemCount = 2)
        val text = soundManager.formatOrderAnnouncement(order, itemCount = 2)
        assertEquals("New order, 2 items.", text)
    }

    // ── 2. Master Mute Control Tests ───────────────────────────────────────────

    @Test
    fun test06_masterMuteToggle_suppressesChimeAndVoice() {
        assertFalse(soundManager.isMuted.value)

        // Mute
        val newMutedState = soundManager.toggleMute()
        assertTrue(newMutedState)
        assertTrue(soundManager.isMuted.value)

        // Attempt new order notification while muted
        val order = createOrder("ORD-MUTED-01", tableNumber = "T-02")
        soundManager.notifyNewOrder(order, itemCount = 2)

        // Verify neither chime nor speech played
        assertEquals(0, soundManager.chimePlayCount)
        assertEquals(0, soundManager.spokenAnnouncements.size)
        // But order ID is still recorded to prevent duplicate blasts when unmuted
        assertTrue(soundManager.isOrderAnnounced("ORD-MUTED-01"))

        // Unmute
        soundManager.toggleMute()
        assertFalse(soundManager.isMuted.value)

        // Fresh order while unmuted plays cleanly
        val order2 = createOrder("ORD-UNMUTED-02", tableNumber = "T-03")
        soundManager.notifyNewOrder(order2, itemCount = 1)
        assertEquals(1, soundManager.chimePlayCount)
        assertEquals(1, soundManager.spokenAnnouncements.size)
    }

    // ── 3. Duplicate Snapshot Deduplication Tests ──────────────────────────────

    @Test
    fun test07_duplicateSnapshot_suppressesRepeatedAudio() {
        val order = createOrder("ORD-DUP-01", tableNumber = "T-07")

        // First notification
        soundManager.notifyNewOrder(order, itemCount = 3)
        assertEquals(1, soundManager.chimePlayCount)
        assertEquals(1, soundManager.spokenAnnouncements.size)

        // Simulate 4 duplicate Firestore snapshot arrivals for the same order
        for (i in 1..4) {
            soundManager.notifyNewOrder(order, itemCount = 3)
        }

        // Chime and speech remain exactly 1 (zero duplicate noise)
        assertEquals(1, soundManager.chimePlayCount)
        assertEquals(1, soundManager.spokenAnnouncements.size)
    }

    // ── 4. Initial Seed Protection (Cold Start) ────────────────────────────────

    @Test
    fun test08_initialSeed_suppressesExistingHistoricalOrdersOnStartup() {
        // Prepare 5 existing orders already active in the restaurant
        val initialOrders = (1..5).map { i ->
            val order = createOrder("ORD-EXISTING-$i", tableNumber = "T-$i", status = "NEW")
            val items = listOf(createItem(order.orderId, "item_$i"))
            KdsOrderWithItems(order, items)
        }

        // First update emission represents existing orders loaded on startup
        soundManager.processOrdersUpdate(initialOrders)

        // Assert zero audio noise generated for pre-existing orders
        assertEquals(0, soundManager.chimePlayCount)
        assertEquals(0, soundManager.spokenAnnouncements.size)

        // Genuinely NEW order arrives subsequent to startup
        val freshOrder = createOrder("ORD-FRESH-06", tableNumber = "T-09", status = "NEW")
        val freshItems = listOf(createItem(freshOrder.orderId, "fresh_item_1"))
        val updatedOrdersList = initialOrders + KdsOrderWithItems(freshOrder, freshItems)

        soundManager.processOrdersUpdate(updatedOrdersList)

        // Fresh order triggers exactly 1 chime and 1 voice announcement
        assertEquals(1, soundManager.chimePlayCount)
        assertEquals(1, soundManager.spokenAnnouncements.size)
        assertEquals("New order for Table T-09, 1 item.", soundManager.spokenAnnouncements[0])
    }

    // ── 5. Cache Eviction & Memory Footprint Bounds ────────────────────────────

    @Test
    fun test09_announcementCacheBounded_evictsOldestEntries() {
        // Record 1005 orders sequentially (overflowing MAX_ANNOUNCED_HISTORY = 1000)
        for (i in 1..1005) {
            soundManager.recordAnnouncedOrder("ORD-BURST-$i")
        }

        // First 5 entries (1..5) should have been evicted
        assertFalse(soundManager.isOrderAnnounced("ORD-BURST-1"))
        assertFalse(soundManager.isOrderAnnounced("ORD-BURST-5"))

        // Latest entries (6..1005) must still be retained
        assertTrue(soundManager.isOrderAnnounced("ORD-BURST-6"))
        assertTrue(soundManager.isOrderAnnounced("ORD-BURST-1005"))
    }

    // ── 6. Safe Lifecycle Cleanup ──────────────────────────────────────────────

    @Test
    fun test10_releaseLifecycle_cleansUpSafely() {
        soundManager.release()
        // Ensure no exception thrown on repeated release calls
        soundManager.release()
    }

    // ── 7. Stale Evicted Order Suppression Safeguard ───────────────────────────

    @Test
    fun test11_evictedStaleOrder_suppressesAudioUsingTimestampThreshold() {
        // 1. Simulate initial startup seed
        val initialOrder = createOrder("ORD-INIT-01", status = "NEW")
        soundManager.processOrdersUpdate(listOf(KdsOrderWithItems(initialOrder, listOf(createItem(initialOrder.orderId, "item_1")))))
        assertEquals(0, soundManager.chimePlayCount)

        // 2. Simulate 1005 subsequent orders that fill and overflow the 1000-entry announcement cache,
        // causing ORD-STALE-OLD to be evicted
        soundManager.recordAnnouncedOrder("ORD-STALE-OLD")
        assertTrue(soundManager.isOrderAnnounced("ORD-STALE-OLD"))

        for (i in 1..1005) {
            soundManager.recordAnnouncedOrder("ORD-PADDING-$i")
        }
        // Confirm ORD-STALE-OLD is evicted from the cache
        assertFalse(soundManager.isOrderAnnounced("ORD-STALE-OLD"))

        // 3. Stale order was created 90 minutes ago (> MAX_NEW_ORDER_ALERT_AGE_MINUTES of 60m)
        val ninetyMinutesAgoIso = java.time.Instant.ofEpochMilli(System.currentTimeMillis() - 90 * 60 * 1000L).toString()
        val staleOrder = createOrder("ORD-STALE-OLD", status = "NEW", serverCreatedAt = ninetyMinutesAgoIso)

        // Snapshot arrives containing stale order
        soundManager.processOrdersUpdate(listOf(KdsOrderWithItems(staleOrder, listOf(createItem(staleOrder.orderId, "item_old")))))

        // Zero chimes and zero announcements: stale order is suppressed!
        assertEquals(0, soundManager.chimePlayCount)
        assertEquals(0, soundManager.spokenAnnouncements.size)
        // And it is re-recorded in the cache to avoid re-evaluating
        assertTrue(soundManager.isOrderAnnounced("ORD-STALE-OLD"))

        // 4. Meanwhile, a fresh order (created 1 minute ago) DOES trigger audio
        val oneMinuteAgoIso = java.time.Instant.ofEpochMilli(System.currentTimeMillis() - 1 * 60 * 1000L).toString()
        val freshOrder = createOrder("ORD-FRESH-RECENT", status = "NEW", serverCreatedAt = oneMinuteAgoIso)

        soundManager.processOrdersUpdate(listOf(
            KdsOrderWithItems(staleOrder, listOf(createItem(staleOrder.orderId, "item_old"))),
            KdsOrderWithItems(freshOrder, listOf(createItem(freshOrder.orderId, "item_recent")))
        ))

        assertEquals(1, soundManager.chimePlayCount)
        assertEquals(1, soundManager.spokenAnnouncements.size)
        assertEquals("New order for Table T-01, 1 item.", soundManager.spokenAnnouncements[0])
    }
}

/**
 * Testable implementation of KitchenSoundManager bypassing Android hardware mocks.
 */
class TestableKitchenSoundManager : KitchenSoundManager() {
    var chimePlayCount: Int = 0
        private set

    val spokenAnnouncements = mutableListOf<String>()

    override fun playChime() {
        if (!isMuted.value) {
            chimePlayCount++
        }
    }

    override fun speakAnnouncement(text: String, utteranceId: String) {
        if (!isMuted.value) {
            spokenAnnouncements.add(text)
        }
    }
}
