package com.spiraldine.waiter.audio

import android.content.Context
import android.content.SharedPreferences
import android.media.AudioAttributes
import android.media.SoundPool
import android.util.Log
import com.spiraldine.waiter.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Collections
import java.util.LinkedHashSet

/**
 * Production Waiter Audio Notification Engine.
 *
 * Capabilities:
 * 1. High-clarity SoundPool earcon chime routed through [AudioAttributes.USAGE_NOTIFICATION].
 * 2. Deduplication preventing repetitive chime blasts on snapshot re-fetches.
 * 3. Stale alert suppression threshold ([MAX_ALERT_AGE_MINUTES]) protecting against historical replay.
 * 4. Master mute control with persistent storage in [SharedPreferences].
 * 5. Headless testability via optional soundPool provider.
 */
open class WaiterSoundManager(
    private val context: Context? = null,
    private val soundPoolProvider: (() -> SoundPool?)? = null
) {
    companion object {
        private const val TAG = "WaiterSoundManager"
        private const val PREFS_NAME = "spiraldine_waiter_audio"
        private const val KEY_IS_MUTED = "is_muted"
        const val MAX_ANNOUNCED_HISTORY = 1000
        const val MAX_ALERT_AGE_MINUTES = 10L
    }

    private val prefs: SharedPreferences? by lazy {
        context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val _isMuted = MutableStateFlow(prefs?.getBoolean(KEY_IS_MUTED, false) ?: false)
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    // Deduplication history
    private val announcedAlertIds = Collections.synchronizedSet(LinkedHashSet<String>())
    private var isInitialSeedDone = false

    // SoundPool resources
    private var soundPool: SoundPool? = null
    private var chimeSoundId: Int = 0
    private var isChimeLoaded: Boolean = false

    init {
        initializeAudioResources()
    }

    private fun initializeAudioResources() {
        if (context == null && soundPoolProvider == null) {
            // Test / Headless mode
            return
        }

        try {
            soundPool = soundPoolProvider?.invoke() ?: run {
                val audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()

                SoundPool.Builder()
                    .setMaxStreams(3)
                    .setAudioAttributes(audioAttributes)
                    .build()
            }

            soundPool?.setOnLoadCompleteListener { _, sampleId, status ->
                if (status == 0) {
                    isChimeLoaded = true
                    Log.d(TAG, "Waiter alert chime loaded successfully (sampleId=$sampleId)")
                } else {
                    Log.w(TAG, "Failed to load waiter alert chime (status=$status)")
                }
            }

            context?.let { ctx ->
                try {
                    chimeSoundId = soundPool?.load(ctx, R.raw.waiter_alert_chime, 1) ?: 0
                } catch (e: Exception) {
                    Log.w(TAG, "Chime resource R.raw.waiter_alert_chime not available: ${e.message}")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error initializing SoundPool: ${e.message}", e)
        }
    }

    fun isAlertAnnounced(alertId: String): Boolean {
        return announcedAlertIds.contains(alertId)
    }

    fun recordAnnouncedAlert(alertId: String) {
        synchronized(announcedAlertIds) {
            if (announcedAlertIds.size >= MAX_ANNOUNCED_HISTORY) {
                val oldest = announcedAlertIds.firstOrNull()
                if (oldest != null) {
                    announcedAlertIds.remove(oldest)
                }
            }
            announcedAlertIds.add(alertId)
        }
    }

    fun seedExistingAlerts(alertIds: Collection<String>) {
        if (!isInitialSeedDone) {
            alertIds.forEach { recordAnnouncedAlert(it) }
            isInitialSeedDone = true
            Log.d(TAG, "Seeded ${alertIds.size} existing alerts. Subsequent alerts will play audio.")
        }
    }

    /**
     * Plays alert chime if unmuted and alert is fresh (< 10 minutes old).
     * Returns true if chime was triggered, false if muted, stale, or already announced.
     */
    open fun notifyKitchenPickup(
        orderId: String,
        tableNumber: String,
        readyAtMillis: Long,
        currentTimeMillis: Long = System.currentTimeMillis()
    ): Boolean {
        val alertKey = "pickup_$orderId"
        if (isAlertAnnounced(alertKey)) {
            return false
        }

        // Stale check
        val ageMinutes = (currentTimeMillis - readyAtMillis) / (60 * 1000L)
        if (ageMinutes > MAX_ALERT_AGE_MINUTES) {
            recordAnnouncedAlert(alertKey)
            Log.d(TAG, "Suppressed audio for stale pickup alert (age=${ageMinutes}m): table=$tableNumber order=$orderId")
            return false
        }

        recordAnnouncedAlert(alertKey)

        if (_isMuted.value) {
            Log.d(TAG, "Kitchen pickup for Table $tableNumber not chimed (Muted)")
            return false
        }

        return playChime()
    }

    /**
     * Plays alert chime if unmuted and tableside assistance request is fresh (< 10 minutes old).
     */
    open fun notifyAssistanceRequest(
        alertId: String,
        tableNumber: String,
        category: String,
        createdAtMillis: Long,
        currentTimeMillis: Long = System.currentTimeMillis()
    ): Boolean {
        val alertKey = "assist_$alertId"
        if (isAlertAnnounced(alertKey)) {
            return false
        }

        val ageMinutes = (currentTimeMillis - createdAtMillis) / (60 * 1000L)
        if (ageMinutes > MAX_ALERT_AGE_MINUTES) {
            recordAnnouncedAlert(alertKey)
            Log.d(TAG, "Suppressed audio for stale assistance request (age=${ageMinutes}m): table=$tableNumber category=$category")
            return false
        }

        recordAnnouncedAlert(alertKey)

        if (_isMuted.value) {
            Log.d(TAG, "Assistance request for Table $tableNumber not chimed (Muted)")
            return false
        }

        return playChime()
    }

    open fun playChime(): Boolean {
        if (_isMuted.value) return false
        val sp = soundPool
        if (sp != null && chimeSoundId > 0 && isChimeLoaded) {
            sp.play(chimeSoundId, 1.0f, 1.0f, 1, 0, 1.0f)
            return true
        }
        return false
    }

    fun toggleMute(): Boolean {
        val newMuted = !_isMuted.value
        _isMuted.value = newMuted
        prefs?.edit()?.putBoolean(KEY_IS_MUTED, newMuted)?.apply()
        Log.i(TAG, "Master audio mute toggled: $newMuted")
        return newMuted
    }

    fun setMuted(muted: Boolean) {
        _isMuted.value = muted
        prefs?.edit()?.putBoolean(KEY_IS_MUTED, muted)?.apply()
    }

    open fun release() {
        try {
            soundPool?.release()
            soundPool = null
            isChimeLoaded = false
        } catch (e: Exception) {
            Log.w(TAG, "Error releasing SoundPool: ${e.message}")
        }
    }
}
