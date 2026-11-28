package com.spiraldine.kitchen

import com.spiraldine.kitchen.audio.KitchenSoundManager
import com.spiraldine.kitchen.data.local.KitchenOrderEntity
import com.spiraldine.kitchen.data.local.KitchenOrderItemEntity
import com.spiraldine.kitchen.data.model.KdsOrderWithItems
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.time.Instant

/**
 * Phase 10 Final Security, Data Consistency & Pilot Gate Audit.
 *
 * Dedicated Edge-Case Audio & Deduplication Test Suite.
 * Explicitly validates the 10 scenarios requested by the Phase 10 Pilot Gate Audit:
 * 1. Fresh order received within one minute
 * 2. Fresh order received after a 5-minute delay
 * 3. Order received after a 12-minute network interruption (compares 10m vs resilient policy)
 * 4. Existing order received during initial snapshot (startup noise protection)
 * 5. Stale order reappearing after cache eviction
 * 6. Missing timestamp fallback
 * 7. Malformed timestamp fallback
 * 8. Future timestamp (tablet clock skew)
 * 9. Master mute enabled
 * 10. Master mute disabled after several orders arrive while muted
 * 11. Active order eviction protection (active orders stay in deduplication set)
 * 12. Branch switching reset (clears announced history so new branch orders seed silently)
 */
class KitchenPhase10AudioEdgeCasesTest {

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
        serverCreatedAt: String = Instant.now().toString()
    ): KitchenOrderEntity {
        return KitchenOrderEntity(
            orderId,
            "tenant_p10",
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
            "tenant_p10",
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

    // ── SCENARIO 1: Fresh order received within one minute ─────────────────────

    @Test
    fun test01_freshOrder_withinOneMinute_triggersAudioAndTts() {
        // Startup seed with 1 initial order
        val initialOrder = createOrder("ORD-INIT-01")
        soundManager.processOrdersUpdate(listOf(KdsOrderWithItems(initialOrder, listOf(createItem(initialOrder.orderId, "item_1")))))
        assertEquals(0, soundManager.chimePlayCount)

        // Fresh order created 30 seconds ago (< 1 minute)
        val thirtySecondsAgoIso = Instant.ofEpochMilli(System.currentTimeMillis() - 30 * 1000L).toString()
        val freshOrder = createOrder("ORD-FRESH-01", tableNumber = "T-05", serverCreatedAt = thirtySecondsAgoIso)

        soundManager.processOrdersUpdate(listOf(
            KdsOrderWithItems(initialOrder, listOf(createItem(initialOrder.orderId, "item_1"))),
            KdsOrderWithItems(freshOrder, listOf(createItem(freshOrder.orderId, "item_fresh")))
        ))

        assertEquals(1, soundManager.chimePlayCount)
        assertEquals(1, soundManager.spokenAnnouncements.size)
        assertEquals("New order for Table T-05, 1 item.", soundManager.spokenAnnouncements[0])
    }

    // ── SCENARIO 2: Fresh order received after a 5-minute delay ────────────────

    @Test
    fun test02_freshOrder_afterFiveMinuteDelay_triggersAudio() {
        val initialOrder = createOrder("ORD-INIT-02")
        soundManager.processOrdersUpdate(listOf(KdsOrderWithItems(initialOrder, listOf(createItem(initialOrder.orderId, "item_2")))))

        // Order created 5 minutes ago
        val fiveMinutesAgoIso = Instant.ofEpochMilli(System.currentTimeMillis() - 5 * 60 * 1000L).toString()
        val delayedOrder = createOrder("ORD-DELAY-05", tableNumber = "T-08", serverCreatedAt = fiveMinutesAgoIso)

        soundManager.processOrdersUpdate(listOf(
            KdsOrderWithItems(initialOrder, listOf(createItem(initialOrder.orderId, "item_2"))),
            KdsOrderWithItems(delayedOrder, listOf(createItem(delayedOrder.orderId, "item_d5")))
        ))

        assertEquals(1, soundManager.chimePlayCount)
        assertEquals(1, soundManager.spokenAnnouncements.size)
        assertEquals("New order for Table T-08, 1 item.", soundManager.spokenAnnouncements[0])
    }

    // ── SCENARIO 3: Order received after a 12-minute network interruption ──────

    @Test
    fun test03_orderReceived_afterTwelveMinuteNetworkInterruption_alertsUnderResilientPolicy() {
        val initialOrder = createOrder("ORD-INIT-03")
        soundManager.processOrdersUpdate(listOf(KdsOrderWithItems(initialOrder, listOf(createItem(initialOrder.orderId, "item_3")))))

        // Tablet lost Wi-Fi for 12 minutes. Customer placed order 12 minutes ago.
        val twelveMinutesAgoIso = Instant.ofEpochMilli(System.currentTimeMillis() - 12 * 60 * 1000L).toString()
        val networkDelayedOrder = createOrder("ORD-NET-12", tableNumber = "T-12", serverCreatedAt = twelveMinutesAgoIso)

        soundManager.processOrdersUpdate(listOf(
            KdsOrderWithItems(initialOrder, listOf(createItem(initialOrder.orderId, "item_3"))),
            KdsOrderWithItems(networkDelayedOrder, listOf(createItem(networkDelayedOrder.orderId, "item_net12")))
        ))

        // Under MAX_NEW_ORDER_ALERT_AGE_MINUTES = 60L, order is legitimately announced
        assertEquals(1, soundManager.chimePlayCount)
        assertEquals(1, soundManager.spokenAnnouncements.size)
        assertEquals("New order for Table T-12, 1 item.", soundManager.spokenAnnouncements[0])
    }

    // ── SCENARIO 4: Existing order received during initial snapshot ────────────

    @Test
    fun test04_existingOrder_duringInitialSnapshot_suppressesAudio() {
        val orders = (1..5).map { i ->
            val order = createOrder("ORD-COLD-$i", tableNumber = "T-$i", status = "NEW")
            KdsOrderWithItems(order, listOf(createItem(order.orderId, "item_$i")))
        }

        soundManager.processOrdersUpdate(orders)

        // Zero chime and zero speech for all historical orders present on cold start
        assertEquals(0, soundManager.chimePlayCount)
        assertEquals(0, soundManager.spokenAnnouncements.size)
        orders.forEach { assertTrue(soundManager.isOrderAnnounced(it.order.orderId)) }
    }

    // ── SCENARIO 5: Stale order reappearing after cache eviction ────────────────

    @Test
    fun test05_staleOrder_reappearingAfterEviction_isSuppressed() {
        val initialOrder = createOrder("ORD-INIT-05")
        soundManager.processOrdersUpdate(listOf(KdsOrderWithItems(initialOrder, listOf(createItem(initialOrder.orderId, "item_5")))))

        // Record ancient order and overflow cache
        soundManager.recordAnnouncedOrder("ORD-ANCIENT-99")
        assertTrue(soundManager.isOrderAnnounced("ORD-ANCIENT-99"))

        val activeSet = setOf(initialOrder.orderId)
        for (i in 1..1005) {
            soundManager.recordAnnouncedOrder("ORD-OVERFLOW-$i", activeSet)
        }
        assertFalse(soundManager.isOrderAnnounced("ORD-ANCIENT-99"))
        assertTrue(soundManager.isOrderAnnounced(initialOrder.orderId))

        // Ancient order created 2 hours ago (> 60m threshold)
        val twoHoursAgoIso = Instant.ofEpochMilli(System.currentTimeMillis() - 120 * 60 * 1000L).toString()
        val ancientOrder = createOrder("ORD-ANCIENT-99", status = "NEW", serverCreatedAt = twoHoursAgoIso)

        soundManager.processOrdersUpdate(listOf(
            KdsOrderWithItems(initialOrder, listOf(createItem(initialOrder.orderId, "item_5"))),
            KdsOrderWithItems(ancientOrder, listOf(createItem(ancientOrder.orderId, "item_anc")))
        ))

        // Zero audio produced for stale ancient order
        assertEquals(0, soundManager.chimePlayCount)
        assertEquals(0, soundManager.spokenAnnouncements.size)
        assertTrue(soundManager.isOrderAnnounced("ORD-ANCIENT-99"))
    }

    // ── SCENARIO 6: Missing timestamp ──────────────────────────────────────────

    @Test
    fun test06_missingTimestamp_fallsBackToAlertingSafely() {
        val initialOrder = createOrder("ORD-INIT-06")
        soundManager.processOrdersUpdate(listOf(KdsOrderWithItems(initialOrder, listOf(createItem(initialOrder.orderId, "item_6")))))

        // Missing timestamp (empty string)
        val orderNoTimestamp = createOrder("ORD-NO-TIME", tableNumber = "T-02", serverCreatedAt = "")

        soundManager.processOrdersUpdate(listOf(
            KdsOrderWithItems(initialOrder, listOf(createItem(initialOrder.orderId, "item_6"))),
            KdsOrderWithItems(orderNoTimestamp, listOf(createItem(orderNoTimestamp.orderId, "item_notime")))
        ))

        assertEquals(1, soundManager.chimePlayCount)
        assertEquals(1, soundManager.spokenAnnouncements.size)
    }

    // ── SCENARIO 7: Malformed timestamp ────────────────────────────────────────

    @Test
    fun test07_malformedTimestamp_fallsBackToAlertingSafely() {
        val initialOrder = createOrder("ORD-INIT-07")
        soundManager.processOrdersUpdate(listOf(KdsOrderWithItems(initialOrder, listOf(createItem(initialOrder.orderId, "item_7")))))

        // Malformed timestamp string
        val orderGarbageTime = createOrder("ORD-GARBAGE-TIME", tableNumber = "T-03", serverCreatedAt = "2026-INVALID-DATE-TIME")

        soundManager.processOrdersUpdate(listOf(
            KdsOrderWithItems(initialOrder, listOf(createItem(initialOrder.orderId, "item_7"))),
            KdsOrderWithItems(orderGarbageTime, listOf(createItem(orderGarbageTime.orderId, "item_gt")))
        ))

        assertEquals(1, soundManager.chimePlayCount)
        assertEquals(1, soundManager.spokenAnnouncements.size)
    }

    // ── SCENARIO 8: Future timestamp (clock skew) ──────────────────────────────

    @Test
    fun test08_futureTimestamp_dueToClockSkew_alertsCleanly() {
        val initialOrder = createOrder("ORD-INIT-08")
        soundManager.processOrdersUpdate(listOf(KdsOrderWithItems(initialOrder, listOf(createItem(initialOrder.orderId, "item_8")))))

        // Order timestamp is 5 minutes in future due to tablet clock skew
        val fiveMinutesInFutureIso = Instant.ofEpochMilli(System.currentTimeMillis() + 5 * 60 * 1000L).toString()
        val orderFutureTime = createOrder("ORD-FUTURE-TIME", tableNumber = "T-04", serverCreatedAt = fiveMinutesInFutureIso)

        soundManager.processOrdersUpdate(listOf(
            KdsOrderWithItems(initialOrder, listOf(createItem(initialOrder.orderId, "item_8"))),
            KdsOrderWithItems(orderFutureTime, listOf(createItem(orderFutureTime.orderId, "item_ft")))
        ))

        assertEquals(1, soundManager.chimePlayCount)
        assertEquals(1, soundManager.spokenAnnouncements.size)
    }

    // ── SCENARIO 9: Master mute enabled ────────────────────────────────────────

    @Test
    fun test09_masterMuteEnabled_suppressesAudioAndRecordsId() {
        soundManager.setMuted(true)
        assertTrue(soundManager.isMuted.value)

        val initialOrder = createOrder("ORD-INIT-09")
        soundManager.processOrdersUpdate(listOf(KdsOrderWithItems(initialOrder, listOf(createItem(initialOrder.orderId, "item_9")))))

        val freshOrder = createOrder("ORD-MUTED-FRESH", tableNumber = "T-07")
        soundManager.processOrdersUpdate(listOf(
            KdsOrderWithItems(initialOrder, listOf(createItem(initialOrder.orderId, "item_9"))),
            KdsOrderWithItems(freshOrder, listOf(createItem(freshOrder.orderId, "item_mf")))
        ))

        assertEquals(0, soundManager.chimePlayCount)
        assertEquals(0, soundManager.spokenAnnouncements.size)
        assertTrue(soundManager.isOrderAnnounced("ORD-MUTED-FRESH"))
    }

    // ── SCENARIO 10: Master mute disabled after several orders arrive ──────────

    @Test
    fun test10_masterMuteDisabledAfterOrdersArrive_doesNotBlastOldOrders() {
        // Start muted
        soundManager.setMuted(true)

        val initialOrder = createOrder("ORD-INIT-10")
        soundManager.processOrdersUpdate(listOf(KdsOrderWithItems(initialOrder, listOf(createItem(initialOrder.orderId, "item_10")))))

        // 3 orders arrive while muted
        val mutedOrders = (1..3).map { i ->
            createOrder("ORD-ARRIVED-MUTED-$i", tableNumber = "T-$i")
        }
        val currentOrders = mutableListOf(KdsOrderWithItems(initialOrder, listOf(createItem(initialOrder.orderId, "item_10"))))
        mutedOrders.forEach { ord ->
            currentOrders.add(KdsOrderWithItems(ord, listOf(createItem(ord.orderId, "it_${ord.orderId}"))))
            soundManager.processOrdersUpdate(currentOrders.toList())
        }

        assertEquals(0, soundManager.chimePlayCount)
        assertEquals(0, soundManager.spokenAnnouncements.size)

        // Staff un-mutes
        soundManager.setMuted(false)
        assertFalse(soundManager.isMuted.value)

        // Snapshot re-emitted with existing orders
        soundManager.processOrdersUpdate(currentOrders.toList())

        // ZERO noise for previously queued orders that arrived while muted!
        assertEquals(0, soundManager.chimePlayCount)
        assertEquals(0, soundManager.spokenAnnouncements.size)

        // Now a brand new order arrives while unmuted
        val brandNewOrder = createOrder("ORD-FRESH-AFTER-UNMUTE", tableNumber = "T-99")
        currentOrders.add(KdsOrderWithItems(brandNewOrder, listOf(createItem(brandNewOrder.orderId, "it_new"))))
        soundManager.processOrdersUpdate(currentOrders.toList())

        // Exactly 1 chime and 1 speech announcement
        assertEquals(1, soundManager.chimePlayCount)
        assertEquals(1, soundManager.spokenAnnouncements.size)
        assertEquals("New order for Table T-99, 1 item.", soundManager.spokenAnnouncements[0])
    }

    // ── SCENARIO 11: Active order eviction protection ──────────────────────────

    @Test
    fun test11_activeOrderEvictionProtection_preservesActiveOrdersInCache() {
        val activeOrderId = "ORD-ACTIVE-STILL-NEW"
        val activeOrder = createOrder(activeOrderId, status = "NEW")
        val activeItems = listOf(KdsOrderWithItems(activeOrder, listOf(createItem(activeOrderId, "it_act"))))

        // Initial seed
        soundManager.processOrdersUpdate(activeItems)
        assertTrue(soundManager.isOrderAnnounced(activeOrderId))

        // 1005 completed orders flood in and out of the restaurant
        val activeIdsSet = setOf(activeOrderId)
        for (i in 1..1005) {
            soundManager.recordAnnouncedOrder("ORD-PAST-$i", activeIdsSet)
        }

        // Active order MUST NOT be evicted because activeIdsSet protected it!
        assertTrue("Active order must be protected from LRU eviction", soundManager.isOrderAnnounced(activeOrderId))

        // Subsequent snapshot with active order still present produces ZERO duplicate audio
        soundManager.processOrdersUpdate(activeItems)
        assertEquals(0, soundManager.chimePlayCount)
        assertEquals(0, soundManager.spokenAnnouncements.size)
    }

    // ── SCENARIO 12: Branch switching reset ────────────────────────────────────

    @Test
    fun test12_branchSwitchingReset_clearsHistoryAndSeedsNewBranchSilently() {
        // Branch A has order A1
        val orderA1 = createOrder("ORD-BRANCH-A-01", status = "NEW")
        soundManager.processOrdersUpdate(listOf(KdsOrderWithItems(orderA1, listOf(createItem(orderA1.orderId, "it_a")))))
        assertEquals(0, soundManager.chimePlayCount)

        // Fresh order arrives in Branch A
        val orderA2 = createOrder("ORD-BRANCH-A-02", status = "NEW")
        soundManager.processOrdersUpdate(listOf(
            KdsOrderWithItems(orderA1, listOf(createItem(orderA1.orderId, "it_a"))),
            KdsOrderWithItems(orderA2, listOf(createItem(orderA2.orderId, "it_a2")))
        ))
        assertEquals(1, soundManager.chimePlayCount)

        // Staff switches to Branch B
        soundManager.clearAnnouncedHistory()
        assertFalse(soundManager.isOrderAnnounced("ORD-BRANCH-A-01"))

        // Branch B already has 3 active orders
        val branchBOrders = (1..3).map { i ->
            val ord = createOrder("ORD-BRANCH-B-$i", status = "NEW")
            KdsOrderWithItems(ord, listOf(createItem(ord.orderId, "it_b$i")))
        }

        // First snapshot in Branch B seeds silently (no audio blast!)
        soundManager.processOrdersUpdate(branchBOrders)
        assertEquals("Branch switch must seed active orders silently", 1, soundManager.chimePlayCount) // Still 1 from Branch A
        assertEquals(1, soundManager.spokenAnnouncements.size)
        branchBOrders.forEach { assertTrue(soundManager.isOrderAnnounced(it.order.orderId)) }
    }
}
