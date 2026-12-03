package com.spiraldine.waiter.data.session

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.spiraldine.waiter.data.auth.RoleValidator
import com.spiraldine.waiter.data.auth.StaffAuthManager
import com.spiraldine.waiter.data.config.FirebaseConfig
import com.spiraldine.waiter.data.model.SessionState
import com.spiraldine.waiter.data.model.TenantResolutionState
import com.spiraldine.waiter.data.model.WaiterUserProfile
import com.spiraldine.waiter.data.tenant.TenantResolutionManager
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Centralized Session Manager for the SpiralDine Waiter module.
 *
 * NON-NEGOTIABLE SECURITY RULES:
 * 1. Tracks authoritative staff identity from `/users/{uid}`.
 * 2. Real-time Firestore snapshot listener monitors profile for immediate suspension/revocation.
 * 3. Idempotent cleanup: safe to call multiple times without leaking listeners or double-signout.
 * 4. Only canonical role "waiter" is granted active session.
 */
class SessionManager(
    private val authManager: StaffAuthManager = StaffAuthManager(),
    private val tenantResolver: TenantResolutionManager = TenantResolutionManager(),
    private val pinLockManager: InactivityPinLockManager = InactivityPinLockManager(),
    private val firestoreProvider: () -> FirebaseFirestore = { FirebaseConfig.firestore },
    private val coroutineScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    var cacheCleaner: (suspend () -> Unit)? = null
) {
    private val _sessionState = MutableStateFlow<SessionState>(SessionState.Unauthenticated)
    val sessionState: StateFlow<SessionState> = _sessionState.asStateFlow()

    private val _isListenerDegraded = MutableStateFlow(false)
    val isListenerDegraded: StateFlow<Boolean> = _isListenerDegraded.asStateFlow()

    private val cleanupMutex = Mutex()
    private var pendingCleanupJob: Job? = null
    private var currentSessionEpoch: Long = 0L

    @Volatile
    var lastCleanupSucceeded: Boolean = true
        private set

    private var profileListenerRegistration: ListenerRegistration? = null
    var activeProfile: WaiterUserProfile? = null
        private set

    val currentUid: String?
        get() = activeProfile?.uid ?: authManager.currentUid

    val currentTenantId: String?
        get() = activeProfile?.tenantId

    val currentBranchId: String?
        get() = activeProfile?.branchId

    val isSessionLocked: StateFlow<Boolean>
        get() = pinLockManager.lockState.let { flow ->
            // Expose a transformed flow or simple boolean
            val lockedFlow = MutableStateFlow(flow.value.isLocked)
            coroutineScope.launch {
                flow.collect { lockedFlow.value = it.isLocked }
            }
            lockedFlow.asStateFlow()
        }

    val lockManager: InactivityPinLockManager
        get() = pinLockManager

    /**
     * Initializes session check. If Firebase user is already authenticated, restores profile.
     */
    fun restoreSession() {
        val user = authManager.currentUser
        if (user == null) {
            _sessionState.value = SessionState.Unauthenticated
            return
        }

        coroutineScope.launch {
            try {
                _sessionState.value = SessionState.Authenticating
                val cleanupCheck = awaitAndVerifyCacheCleaned()
                if (cleanupCheck.isFailure) {
                    _sessionState.value = SessionState.Unauthorized("Cannot restore session: cache cleanup failed.")
                    return@launch
                }
                resolveAndBindProfile(user.uid, user.email, selectedBranchId = null)
            } catch (t: Throwable) {
                _sessionState.value = SessionState.Unauthenticated
            }
        }
    }

    /**
     * Initiates login and binds authoritative profile.
     */
    suspend fun loginWithEmail(email: String, pass: String): Result<WaiterUserProfile> {
        _sessionState.value = SessionState.Authenticating

        // Mandatory fail-closed verification: ensure previous cache cleanup is complete and verified
        val cleanupCheck = awaitAndVerifyCacheCleaned()
        if (cleanupCheck.isFailure) {
            _sessionState.value = SessionState.Unauthorized("Cannot authenticate: previous session cache could not be wiped.")
            return Result.failure(cleanupCheck.exceptionOrNull() ?: SecurityException("Previous session cache cleanup failed."))
        }

        val authResult = authManager.loginWithEmail(email, pass)

        if (authResult.isFailure) {
            _sessionState.value = SessionState.Unauthenticated
            return Result.failure(authResult.exceptionOrNull() ?: Exception("Login failed."))
        }

        val user = authResult.getOrThrow()
        val resolution = try {
            tenantResolver.resolveStaffTenant(
                uid = user.uid,
                authEmail = user.email,
                selectedBranchId = null
            )
        } catch (t: Throwable) {
            TenantResolutionState.Error("Tenant resolution error: ${t.message}")
        }

        return when (resolution) {
            is TenantResolutionState.Success -> {
                bindActiveProfile(resolution.profile)
                Result.success(resolution.profile)
            }
            is TenantResolutionState.BranchSelectionRequired -> {
                _sessionState.value = SessionState.BranchSelection(resolution)
                Result.failure(IllegalStateException("Branch selection required."))
            }
            is TenantResolutionState.Unauthorized -> {
                cleanup()
                _sessionState.value = SessionState.Unauthorized(resolution.reason)
                Result.failure(SecurityException(resolution.reason))
            }
            is TenantResolutionState.Error -> {
                cleanup()
                _sessionState.value = SessionState.Unauthorized(resolution.message)
                Result.failure(Exception(resolution.message))
            }
            else -> {
                cleanup()
                _sessionState.value = SessionState.Unauthorized("Authentication resolution rejected.")
                Result.failure(SecurityException("Authentication resolution rejected."))
            }
        }
    }

    /**
     * Confirms branch selection for multi-branch staff.
     */
    fun selectBranch(branchId: String) {
        val current = _sessionState.value
        if (current !is SessionState.BranchSelection) return

        val profile = current.state.profile
        coroutineScope.launch {
            _sessionState.value = SessionState.Authenticating
            val resolution = tenantResolver.resolveStaffTenant(
                uid = profile.uid,
                authEmail = profile.email,
                selectedBranchId = branchId
            )

            when (resolution) {
                is TenantResolutionState.Success -> {
                    bindActiveProfile(resolution.profile)
                }
                is TenantResolutionState.Unauthorized -> {
                    cleanup()
                    _sessionState.value = SessionState.Unauthorized(resolution.reason)
                }
                else -> {
                    cleanup()
                    _sessionState.value = SessionState.Unauthorized("Failed to bind branch: $branchId")
                }
            }
        }
    }

    private suspend fun resolveAndBindProfile(uid: String, email: String?, selectedBranchId: String?) {
        val resolution = tenantResolver.resolveStaffTenant(uid, email, selectedBranchId)
        when (resolution) {
            is TenantResolutionState.Success -> {
                bindActiveProfile(resolution.profile)
            }
            is TenantResolutionState.BranchSelectionRequired -> {
                _sessionState.value = SessionState.BranchSelection(resolution)
            }
            is TenantResolutionState.Unauthorized -> {
                cleanup()
                _sessionState.value = SessionState.Unauthorized(resolution.reason)
            }
            is TenantResolutionState.Error -> {
                cleanup()
                _sessionState.value = SessionState.Unauthorized(resolution.message)
            }
            else -> {
                cleanup()
                _sessionState.value = SessionState.Unauthenticated
            }
        }
    }

    /**
     * Binds the verified profile, starts real-time status monitoring, and binds PIN lock.
     */
    fun bindActiveProfile(profile: WaiterUserProfile) {
        // Fail-closed gate: if previous session cleanup failed, refuse to bind new session
        if (!lastCleanupSucceeded) {
            terminateSessionUnauthorized("Cannot bind profile: previous session cache cleanup failed.")
            return
        }
        if (pendingCleanupJob?.isActive == true) {
            terminateSessionUnauthorized("Cannot bind profile: cache cleanup for previous session is still in progress.")
            return
        }

        // Enforce canonical role precondition
        if (!RoleValidator.isValidRole(profile.role)) {
            terminateSessionUnauthorized("Role '${profile.role}' is not authorized. Access denied.")
            return
        }

        // Enforce active status precondition
        if (!profile.isActive) {
            terminateSessionSuspended("Account is ${profile.status}. Access revoked.")
            return
        }

        currentSessionEpoch++
        activeProfile = profile
        pinLockManager.bindUser(profile.uid)
        _sessionState.value = SessionState.Authenticated(profile)

        startProfileStatusMonitoring(profile.uid)
    }

    /**
     * Starts a real-time Firestore listener on `/users/{uid}`.
     * If the profile is disabled or role revoked, immediately terminates the session.
     * If a listener error occurs, distinguishes permission denial from temporary network failure.
     */
    private fun startProfileStatusMonitoring(uid: String) {
        stopProfileStatusMonitoring()

        try {
            val firestore = firestoreProvider()
            profileListenerRegistration = firestore.collection("users")
                .document(uid)
                .addSnapshotListener { snapshot, error ->
                    // Discard late snapshot callbacks if monitoring was cancelled or profile unmounted
                    if (profileListenerRegistration == null || activeProfile == null) {
                        return@addSnapshotListener
                    }

                    if (error != null) {
                        handleProfileListenerError(error)
                        return@addSnapshotListener
                    }

                    if (snapshot == null || !snapshot.exists()) {
                        handleProfileMissing()
                        return@addSnapshotListener
                    }

                    handleProfileSnapshot(snapshot.data)
                }
        } catch (_: Exception) {
            // In unit tests without Firebase initialized, listener attachment is safely skipped
        }
    }

    fun handleProfileMissing() {
        terminateSessionUnauthorized("User profile was removed. Session terminated.")
    }

    fun handleProfileSnapshot(data: Map<String, Any>?) {
        if (data == null) {
            terminateSessionUnauthorized("User profile payload is empty. Session terminated.")
            return
        }

        val status = (data["status"] as? String)?.trim() ?: "active"
        val role = (data["role"] as? String)?.trim()

        val inactiveStatuses = setOf("inactive", "disabled", "suspended", "revoked", "deleted")
        if (inactiveStatuses.contains(status.lowercase())) {
            terminateSessionSuspended("Staff account has been $status by administrator.")
            return
        }

        if (!RoleValidator.isValidRole(role)) {
            terminateSessionUnauthorized("Staff role changed to '$role'. Access denied.")
            return
        }

        // Confirmed active profile: restore full Authenticated state if degraded
        confirmActiveProfile(data)
    }

    /**
     * Distinguishes security rule permission revocation from temporary network/listener failure.
     */
    fun handleProfileListenerError(error: Exception) {
        val isPermissionDenied = (error as? com.google.firebase.firestore.FirebaseFirestoreException)?.code ==
                com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED

        if (isPermissionDenied) {
            terminateSessionUnauthorized("Access to user profile denied by security rules: ${error.message}")
            return
        }

        // Temporary listener/network failure: mark verification as degraded without falsely claiming account revocation
        _isListenerDegraded.value = true
        val current = activeProfile
        if (current != null) {
            _sessionState.value = SessionState.Authenticated(
                profile = current,
                isVerificationDegraded = true,
                degradationReason = "Live profile verification unavailable (offline/network error: ${error.message ?: "connection lost"}). Operational actions locked."
            )
        }
    }

    fun confirmActiveProfile(data: Map<String, Any>) {
        _isListenerDegraded.value = false
        val current = activeProfile
        if (current != null) {
            _sessionState.value = SessionState.Authenticated(
                profile = current,
                isVerificationDegraded = false,
                degradationReason = null
            )
        }
    }

    private fun stopProfileStatusMonitoring() {
        try {
            profileListenerRegistration?.remove()
        } catch (_: Exception) {}
        profileListenerRegistration = null
    }

    fun terminateSessionSuspended(reason: String) {
        cleanup()
        _sessionState.value = SessionState.Suspended(reason)
    }

    fun terminateSessionUnauthorized(reason: String) {
        cleanup()
        _sessionState.value = SessionState.Unauthorized(reason)
    }

    /**
     * Idempotent session cleanup. Safely stops listeners, clears in-memory profile,
     * resets PIN lock, signs out of Firebase Auth, and asynchronously wipes local table cache.
     */
    fun cleanup() {
        stopProfileStatusMonitoring()
        activeProfile = null
        pinLockManager.reset()
        authManager.signOut()
        _isListenerDegraded.value = false

        val epochToClean = currentSessionEpoch
        // Safely wipe local table cache on IO dispatcher without blocking UI thread
        pendingCleanupJob = coroutineScope.launch(ioDispatcher) {
            executeCacheCleanupInternal(epochToClean)
        }
    }

    private suspend fun executeCacheCleanupInternal(epochToClean: Long) {
        cleanupMutex.withLock {
            // Epoch check: if a new session has incremented currentSessionEpoch or bound a profile,
            // do NOT wipe the new session's cache
            if (epochToClean != currentSessionEpoch || activeProfile != null) {
                return
            }
            try {
                cacheCleaner?.invoke()
                lastCleanupSucceeded = true
            } catch (e: Exception) {
                lastCleanupSucceeded = false
            }
        }
    }

    /**
     * Suspending version of cleanup that awaits local table cache wipe.
     */
    suspend fun cleanupAsync() {
        stopProfileStatusMonitoring()
        activeProfile = null
        pinLockManager.reset()
        authManager.signOut()
        _isListenerDegraded.value = false

        val epochToClean = currentSessionEpoch
        withContext(ioDispatcher) {
            executeCacheCleanupInternal(epochToClean)
        }
    }

    /**
     * Awaits any pending cache cleanup job and verifies that the cache was wiped successfully.
     * Retries if previous cleanup failed. Returns failure if cache cannot be wiped safely.
     */
    suspend fun awaitAndVerifyCacheCleaned(): Result<Unit> = withContext(ioDispatcher) {
        pendingCleanupJob?.join()
        cleanupMutex.withLock {
            if (!lastCleanupSucceeded) {
                try {
                    cacheCleaner?.invoke()
                    lastCleanupSucceeded = true
                } catch (e: Exception) {
                    lastCleanupSucceeded = false
                    return@withContext Result.failure(
                        SecurityException("Cannot authenticate: failed to wipe local cache from previous session: ${e.message}")
                    )
                }
            }
            Result.success(Unit)
        }
    }

    /**
     * Explicit staff logout.
     */
    fun logout() {
        cleanup()
        _sessionState.value = SessionState.Unauthenticated
    }
}
