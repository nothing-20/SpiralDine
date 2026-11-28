package com.spiraldine.kitchen.audio

import android.content.Context
import android.content.SharedPreferences
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Build
import android.speech.tts.TextToSpeech
import android.util.Log
import com.spiraldine.kitchen.R
import com.spiraldine.kitchen.data.local.KitchenOrderEntity
import com.spiraldine.kitchen.data.model.KdsOrderWithItems
import com.spiraldine.kitchen.ui.util.KitchenTimerUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Collections
import java.util.LinkedHashSet
import java.util.Locale

/**
 * Production Kitchen Audio & Text-to-Speech (TTS) Notification Engine.
 *
 * Capabilities:
 * 1. High-decibel earcon chime via [SoundPool] routed through [AudioAttributes.USAGE_ALARM].
 * 2. Spoken voice announcement via Android [TextToSpeech].
 * 3. Strict deduplication preventing repeated announcements on duplicate Firestore snapshots.
 * 4. Master mute control with persistent storage in [SharedPreferences].
 * 5. Safe lifecycle management (release SoundPool and shutdown TTS).
 */
open class KitchenSoundManager(
    private val context: Context? = null,
    private val soundPoolProvider: (() -> SoundPool?)? = null,
    private val ttsProvider: ((TextToSpeech.OnInitListener) -> TextToSpeech?)? = null
) {
    companion object {
        private const val TAG = "KitchenSoundManager"
        private const val PREFS_NAME = "spiraldine_kds_audio"
        private const val KEY_IS_MUTED = "is_muted"
        const val MAX_ANNOUNCED_HISTORY = 1000
        const val MAX_NEW_ORDER_ALERT_AGE_MINUTES = 60L
    }

    private val prefs: SharedPreferences? by lazy {
        context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val _isMuted = MutableStateFlow(prefs?.getBoolean(KEY_IS_MUTED, false) ?: false)
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    // Bounded synchronized set for order deduplication
    private val announcedOrderIds = Collections.synchronizedSet(LinkedHashSet<String>())
    private var isInitialSeedDone = false

    // SoundPool resources
    private var soundPool: SoundPool? = null
    private var chimeSoundId: Int = 0
    private var isChimeLoaded: Boolean = false

    // TTS engine
    private var tts: TextToSpeech? = null
    private var isTtsReady: Boolean = false

    init {
        initializeAudioResources()
    }

    private fun initializeAudioResources() {
        if (context == null && soundPoolProvider == null && ttsProvider == null) {
            // Test or headless mode
            return
        }

        // 1. Initialize SoundPool with USAGE_ALARM for kitchen environment loudness
        try {
            soundPool = soundPoolProvider?.invoke() ?: run {
                val audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()

                SoundPool.Builder()
                    .setMaxStreams(2)
                    .setAudioAttributes(audioAttributes)
                    .build()
            }

            soundPool?.setOnLoadCompleteListener { _, sampleId, status ->
                if (status == 0) {
                    isChimeLoaded = true
                    Log.d(TAG, "Kitchen earcon chime loaded successfully (sampleId=$sampleId)")
                } else {
                    Log.w(TAG, "Failed to load kitchen chime (status=$status)")
                }
            }

            context?.let { ctx ->
                try {
                    chimeSoundId = soundPool?.load(ctx, R.raw.kds_order_chime, 1) ?: 0
                } catch (e: Exception) {
                    Log.w(TAG, "Notice loading chime resource: ${e.message}")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error initializing SoundPool: ${e.message}", e)
        }

        // 2. Initialize Text-to-Speech asynchronously
        try {
            val initListener = TextToSpeech.OnInitListener { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val currentTts = tts
                    if (currentTts != null) {
                        val langResult = currentTts.setLanguage(Locale.getDefault())
                        if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                            currentTts.setLanguage(Locale.US)
                        }
                        currentTts.setSpeechRate(1.0f)
                        currentTts.setPitch(1.0f)
                        isTtsReady = true
                        Log.d(TAG, "Kitchen TextToSpeech initialized successfully.")
                    }
                } else {
                    isTtsReady = false
                    Log.w(TAG, "TextToSpeech initialization returned status $status")
                }
            }

            tts = ttsProvider?.invoke(initListener) ?: context?.let { ctx ->
                TextToSpeech(ctx.applicationContext, initListener)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error initializing TextToSpeech: ${e.message}", e)
        }
    }

    /**
     * Toggles master audio mute state and persists preference.
     */
    fun toggleMute(): Boolean {
        return setMuted(!_isMuted.value)
    }

    /**
     * Sets master audio mute state. Disables both chime and TTS when muted.
     */
    fun setMuted(muted: Boolean): Boolean {
        _isMuted.value = muted
        prefs?.edit()?.putBoolean(KEY_IS_MUTED, muted)?.apply()
        if (muted) {
            tts?.stop()
        }
        return muted
    }

    /**
     * Evaluates incoming orders list from Firestore listener.
     * Guarantees:
     * - Historical orders present on initial subscription are seeded without audio noise.
     * - Only genuinely NEW orders trigger chime and TTS.
     * - Duplicate snapshots for the same order do NOT re-trigger notifications.
     */
    @Synchronized
    fun processOrdersUpdate(orders: List<KdsOrderWithItems>) {
        val activeIds = orders.map { it.order.orderId }.toSet()

        if (!isInitialSeedDone) {
            // Seed all active orders initially loaded on startup
            for (orderWithItems in orders) {
                recordAnnouncedOrder(orderWithItems.order.orderId, activeIds)
            }
            isInitialSeedDone = true
            Log.d(TAG, "Initial audio seed completed with ${orders.size} existing orders.")
            return
        }

        // Process subsequent updates
        val now = System.currentTimeMillis()
        for (orderWithItems in orders) {
            val order = orderWithItems.order
            val isNewOrder = order.status.uppercase() == "NEW"

            if (isNewOrder && !isOrderAnnounced(order.orderId)) {
                val elapsedMinutes = KitchenTimerUtils.getElapsedMinutes(order.serverCreatedAt, now)
                if (elapsedMinutes <= MAX_NEW_ORDER_ALERT_AGE_MINUTES) {
                    notifyNewOrder(order, orderWithItems.items.size)
                } else {
                    // Stale order that was evicted or created > 60m ago (historical/zombie order).
                    // Suppress audio chime & TTS, but record in history to avoid repeated evaluations.
                    recordAnnouncedOrder(order.orderId, activeIds)
                    Log.d(TAG, "Suppressed audio announcement for stale order #${order.orderId} (${elapsedMinutes}m old)")
                }
            }
        }
    }

    /**
     * Dispatches chime and spoken voice announcement for a verified new order.
     */
    fun notifyNewOrder(order: KitchenOrderEntity, itemCount: Int) {
        if (isOrderAnnounced(order.orderId)) {
            return
        }
        recordAnnouncedOrder(order.orderId)

        if (_isMuted.value) {
            Log.d(TAG, "Audio notification suppressed (Muted): Order #${order.orderId}")
            return
        }

        // 1. Play high-decibel earcon chime
        playChime()

        // 2. Play spoken voice announcement
        val announcementText = formatOrderAnnouncement(order, itemCount)
        speakAnnouncement(announcementText, utteranceId = "order_${order.orderId}")
    }

    /**
     * Plays the earcon chime sound via SoundPool.
     */
    open fun playChime() {
        if (_isMuted.value) return
        try {
            if (isChimeLoaded && chimeSoundId > 0) {
                soundPool?.play(chimeSoundId, 1.0f, 1.0f, 1, 0, 1.0f)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Notice playing kitchen earcon chime: ${e.message}")
        }
    }

    /**
     * Speaks the announcement text via Android TextToSpeech.
     */
    open fun speakAnnouncement(text: String, utteranceId: String) {
        if (_isMuted.value) return
        try {
            if (isTtsReady && tts != null) {
                tts?.speak(text, TextToSpeech.QUEUE_ADD, null, utteranceId)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Notice speaking kitchen announcement: ${e.message}")
        }
    }

    /**
     * Formats the voice announcement text conforming to kitchen operations requirements.
     */
    fun formatOrderAnnouncement(order: KitchenOrderEntity, itemCount: Int): String {
        val count = if (itemCount > 0) itemCount else order.itemCount
        val itemWord = if (count == 1) "1 item" else "$count items"
        val orderType = (order.orderType ?: "dine_in").trim().lowercase()

        return when {
            orderType in listOf("takeaway", "take_away", "pickup") -> {
                "New takeaway order, $itemWord."
            }
            orderType == "delivery" -> {
                "New delivery order, $itemWord."
            }
            !order.tableNumber.isNullOrBlank() && !order.tableNumber.trim().equals("null", ignoreCase = true) -> {
                "New order for Table ${order.tableNumber.trim()}, $itemWord."
            }
            else -> {
                "New order, $itemWord."
            }
        }
    }

    fun isOrderAnnounced(orderId: String): Boolean {
        return announcedOrderIds.contains(orderId)
    }

    fun recordAnnouncedOrder(orderId: String, activeOrderIds: Set<String> = emptySet()) {
        if (orderId.isBlank()) return
        synchronized(announcedOrderIds) {
            if (announcedOrderIds.size >= MAX_ANNOUNCED_HISTORY) {
                // Protect orders currently active on the kitchen board from eviction
                val evictable = if (activeOrderIds.isNotEmpty()) {
                    announcedOrderIds.firstOrNull { it !in activeOrderIds }
                } else null

                val target = evictable ?: announcedOrderIds.firstOrNull()
                if (target != null) {
                    announcedOrderIds.remove(target)
                }
            }
            announcedOrderIds.add(orderId)
        }
    }

    fun clearAnnouncedHistory() {
        announcedOrderIds.clear()
        isInitialSeedDone = false
    }

    /**
     * Safe cleanup on Activity destruction or application termination.
     */
    fun release() {
        try {
            soundPool?.release()
            soundPool = null
            isChimeLoaded = false
        } catch (e: Exception) {
            Log.w(TAG, "Error releasing SoundPool: ${e.message}")
        }

        try {
            tts?.stop()
            tts?.shutdown()
            tts = null
            isTtsReady = false
        } catch (e: Exception) {
            Log.w(TAG, "Error shutting down TextToSpeech: ${e.message}")
        }
    }
}
