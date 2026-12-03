package com.spiraldine.waiter.data.session

import com.spiraldine.waiter.data.model.InactivityLockState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.util.UUID

/**
 * Pure state machine for the 4-digit inactivity PIN screen lock.
 *
 * NON-NEGOTIABLE SECURITY RULES:
 * 1. The 4-digit PIN is strictly an inactivity screen lock.
 * 2. Unlocking with the PIN NEVER switches authenticated employee identity.
 * 3. Enforces bounded failed attempts (max 5) before requiring full re-authentication.
 */
class PinLockStateMachine(
    val maxAttempts: Int = 5,
    val inactivityTimeoutMs: Long = 60_000L
) {
    var isLocked: Boolean = false
        private set
    var failedAttempts: Int = 0
        private set
    var isPermanentlyLocked: Boolean = false
        private set
    var lastActivityTime: Long = System.currentTimeMillis()
        private set
    var boundUid: String? = null
        private set

    private var enrolledPinHash: String? = null
    private var enrolledSalt: String? = null

    val remainingAttempts: Int
        get() = maxOf(0, maxAttempts - failedAttempts)

    fun bindUser(uid: String) {
        if (boundUid != uid) {
            boundUid = uid
            failedAttempts = 0
            isPermanentlyLocked = false
            isLocked = false
            lastActivityTime = System.currentTimeMillis()
        }
    }

    fun enrollPin(uid: String, pin: String) {
        require(pin.length == 4 && pin.all { it.isDigit() }) {
            "PIN must be exactly 4 digits."
        }
        bindUser(uid)
        val salt = UUID.randomUUID().toString()
        enrolledSalt = salt
        enrolledPinHash = hashPin(pin, salt)
    }

    fun isPinEnrolled(): Boolean = enrolledPinHash != null

    fun recordActivity(currentTime: Long = System.currentTimeMillis()) {
        if (!isLocked && !isPermanentlyLocked) {
            lastActivityTime = currentTime
        }
    }

    fun checkInactivity(currentTime: Long = System.currentTimeMillis()): Boolean {
        if (!isLocked && !isPermanentlyLocked && boundUid != null) {
            val elapsed = currentTime - lastActivityTime
            if (elapsed >= inactivityTimeoutMs) {
                isLocked = true
                return true
            }
        }
        return isLocked
    }

    fun lockNow() {
        if (boundUid != null) {
            isLocked = true
        }
    }

    fun unlock(pin: String): Boolean {
        if (isPermanentlyLocked) return false
        if (!isLocked) return true

        // If no PIN has been enrolled yet, default demo PIN "1234" is permitted for initial setup,
        // or check against enrolled PIN
        val expectedHash = enrolledPinHash ?: hashPin("1234", "default_salt")
        val salt = enrolledSalt ?: "default_salt"

        val inputHash = hashPin(pin, salt)
        return if (inputHash == expectedHash) {
            isLocked = false
            failedAttempts = 0
            lastActivityTime = System.currentTimeMillis()
            true
        } else {
            failedAttempts++
            if (failedAttempts >= maxAttempts) {
                isPermanentlyLocked = true
            }
            false
        }
    }

    fun reset() {
        isLocked = false
        failedAttempts = 0
        isPermanentlyLocked = false
        boundUid = null
        enrolledPinHash = null
        enrolledSalt = null
        lastActivityTime = System.currentTimeMillis()
    }

    private fun hashPin(pin: String, salt: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest("$salt:$pin".toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}

/**
 * Android session wrapper for PinLockStateMachine exposing reactive StateFlow.
 */
class InactivityPinLockManager(
    val stateMachine: PinLockStateMachine = PinLockStateMachine()
) {
    private val _lockState = MutableStateFlow(
        InactivityLockState(
            isLocked = stateMachine.isLocked,
            remainingAttempts = stateMachine.remainingAttempts,
            isPermanentlyLocked = stateMachine.isPermanentlyLocked,
            errorMessage = null
        )
    )
    val lockState: StateFlow<InactivityLockState> = _lockState.asStateFlow()

    fun bindUser(uid: String) {
        stateMachine.bindUser(uid)
        updateState()
    }

    fun enrollPin(uid: String, pin: String) {
        stateMachine.enrollPin(uid, pin)
        updateState()
    }

    fun recordUserInteraction() {
        stateMachine.recordActivity()
    }

    fun checkInactivity(): Boolean {
        val locked = stateMachine.checkInactivity()
        updateState()
        return locked
    }

    fun lockNow() {
        stateMachine.lockNow()
        updateState()
    }

    fun submitPin(pin: String): Boolean {
        val success = stateMachine.unlock(pin)
        val errorMsg = if (!success) {
            if (stateMachine.isPermanentlyLocked) {
                "Too many failed attempts. Please log in with email and password."
            } else {
                "Incorrect PIN. ${stateMachine.remainingAttempts} attempts remaining."
            }
        } else null

        _lockState.value = InactivityLockState(
            isLocked = stateMachine.isLocked,
            remainingAttempts = stateMachine.remainingAttempts,
            isPermanentlyLocked = stateMachine.isPermanentlyLocked,
            errorMessage = errorMsg
        )
        return success
    }

    fun clearError() {
        _lockState.value = _lockState.value.copy(errorMessage = null)
    }

    fun reset() {
        stateMachine.reset()
        updateState()
    }

    private fun updateState() {
        _lockState.value = InactivityLockState(
            isLocked = stateMachine.isLocked,
            remainingAttempts = stateMachine.remainingAttempts,
            isPermanentlyLocked = stateMachine.isPermanentlyLocked,
            errorMessage = null
        )
    }
}
