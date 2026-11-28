package com.spiraldine.waiter.audio

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Handheld Tactile Feedback & Vibration Engine for noisy restaurant floors.
 *
 * Provides distinct hardware vibration patterns for:
 * - Urgent tableside assistance calls (double buzz)
 * - Kitchen food ready pickups (single long buzz)
 * - Operational action confirmations (short tick)
 * - Operational warnings (triple buzz)
 */
open class WaiterHapticManager(
    private val context: Context? = null,
    private val vibratorProvider: (() -> Vibrator?)? = null
) {
    companion object {
        private const val TAG = "WaiterHapticManager"
        private const val PREFS_NAME = "spiraldine_waiter_haptics"
        private const val KEY_IS_ENABLED = "is_haptics_enabled"

        val PATTERN_ASSISTANCE = longArrayOf(0, 180, 80, 180)
        val PATTERN_PICKUP = longArrayOf(0, 300)
        val PATTERN_SUCCESS = longArrayOf(0, 50)
        val PATTERN_WARNING = longArrayOf(0, 100, 60, 100, 60, 100)
    }

    private val prefs: SharedPreferences? by lazy {
        context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val _isHapticsEnabled = MutableStateFlow(prefs?.getBoolean(KEY_IS_ENABLED, true) ?: true)
    val isHapticsEnabled: StateFlow<Boolean> = _isHapticsEnabled.asStateFlow()

    private val vibrator: Vibrator? by lazy {
        vibratorProvider?.invoke() ?: resolveSystemVibrator()
    }

    private fun resolveSystemVibrator(): Vibrator? {
        if (context == null) return null
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to resolve system vibrator: ${e.message}")
            null
        }
    }

    open fun vibrateAssistanceRequest(): Boolean {
        return playWaveform(PATTERN_ASSISTANCE)
    }

    open fun vibrateKitchenPickup(): Boolean {
        return playWaveform(PATTERN_PICKUP)
    }

    open fun vibrateActionSuccess(): Boolean {
        return playWaveform(PATTERN_SUCCESS)
    }

    open fun vibrateWarning(): Boolean {
        return playWaveform(PATTERN_WARNING)
    }

    private fun playWaveform(timings: LongArray): Boolean {
        if (!_isHapticsEnabled.value) return false
        val vib = vibrator ?: return false
        if (!vib.hasVibrator()) return false

        return try {
            val effect = VibrationEffect.createWaveform(timings, -1)
            vib.vibrate(effect)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Vibration failed: ${e.message}")
            false
        }
    }

    fun toggleHaptics(): Boolean {
        val newEnabled = !_isHapticsEnabled.value
        _isHapticsEnabled.value = newEnabled
        prefs?.edit()?.putBoolean(KEY_IS_ENABLED, newEnabled)?.apply()
        Log.i(TAG, "Tactile haptics toggled: $newEnabled")
        return newEnabled
    }

    fun setHapticsEnabled(enabled: Boolean) {
        _isHapticsEnabled.value = enabled
        prefs?.edit()?.putBoolean(KEY_IS_ENABLED, enabled)?.apply()
    }
}
