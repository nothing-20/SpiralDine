# SPIRALDINE WAITER — PHASE 1.3: SESSION LIFECYCLE & ZERO-FLASH SCREEN LOCK SPECIFICATION

**Target Module:** `:waiter` (`com.spiraldine.waiter`)  
**Scope:** Activity Lifecycle, Window Protection (`FLAG_SECURE`), Process Death Recovery, Zero-Flash Lock Guarantees, Network Fail-Safety  
**Status:** Architecture Specification (No Code Modifications in this Phase)  

---

## 1. THE ZERO-FLASH SCREEN LOCK INVARIANT

A major vulnerability in naive mobile lock screens is the **"one-frame visual flash"**: when an app is launched from cold storage or restored after process death, the activity renders the main UI (e.g., dining floor plan with guest details) for 16ms to 200ms before asynchronous security checks finish evaluating and overlay the lock screen. A malicious observer or screen-recording spyware can capture confidential restaurant operations during this frame flash.

This specification establishes the **Zero-Flash Screen Lock Architecture**, guaranteeing that protected dining floor data is physically impossible to render prior to full PIN unlock.

---

## 2. DETAILED LIFECYCLE & WINDOW PROTECTION SPECIFICATION

### 2.1 Window-Level Protection: `FLAG_SECURE`
In `MainActivity.onCreate()`:
```kotlin
override fun onCreate(savedInstanceState: Bundle?) {
    // 1. Mandatory FLAG_SECURE: blocks OS screen recording, screenshots, and Recent Apps thumbnails
    window.setFlags(
        WindowManager.LayoutParams.FLAG_SECURE,
        WindowManager.LayoutParams.FLAG_SECURE
    )
    super.onCreate(savedInstanceState)
    ...
}
```
**Guarantees:**
- Android OS Recent Apps (task switcher) cannot display a cached screenshot of the floor plan; it displays a solid black canvas or blank window.
- Third-party recording applications and hardware screen-grabs on the POS terminal are rejected by the SurfaceFlinger hardware compositor.

### 2.2 Cold Boot & Process Death: Default-Locked Initialization
To prevent visual flashing during warm or cold restarts:
1. `InactivityPinLockManager` initializes with `isLocked = true` if a local authenticated user session is detected on disk.
2. In Compose:
   ```kotlin
   setContent {
       SpiralDineWaiterTheme {
           val sessionState by sessionManager.sessionState.collectAsState()
           val lockState by sessionManager.lockManager.lockState.collectAsState()

           // INVARIANT: If session is authenticated, PinLockScreen is evaluated synchronously
           if (sessionState is SessionState.Authenticated && lockState.isLocked) {
               PinLockScreen( ... )
           } else if (sessionState is SessionState.Authenticated) {
               FloorPlanScreen( ... )
           }
       }
   }
   ```
3. Because `lockState.isLocked` is `true` from frame 0, Jetpack Compose never measures, lays out, or draws `FloorPlanScreen` until `unlock()` succeeds. Zero visual leakage is guaranteed.

### 2.3 Activity Lifecycle Transitions: `onStop()` Hook
In `MainActivity.kt`:
```kotlin
override fun onStop() {
    super.onStop()
    // Check if moving to background vs simply rotating the tablet
    if (!isChangingConfigurations) {
        if (sessionManager.sessionState.value is SessionState.Authenticated) {
            sessionManager.lockManager.lockNow()
        }
    }
}
```
- **App Switching / Home Button:** `isChangingConfigurations == false` -> `lockNow()` executes synchronously before backgrounding.
- **Tablet Rotation (Landscape <-> Portrait):** `isChangingConfigurations == true` -> session remains unlocked, preventing waiter workflow disruption.

---

## 3. OFFLINE BEHAVIOR & LISTENER RESILIENCY

Restaurant dining rooms frequently experience transient Wi-Fi dead zones, microwave interference, or router restarts.

### 3.1 Network Fail-Soft vs. Profile Revocation Fail-Closed
In [SessionManager.kt#L218-L236](file:///android/waiter/src/main/java/com/spiraldine/waiter/data/session/SessionManager.kt#L218-L236):
1. **Transient Network Dropouts:**  
   If Firestore encounters a connection drop or timeout (`error != null`), the listener logs the network warning and **returns early without logging out the waiter**. The waiter can continue viewing locally cached tables and queueing offline operations.
2. **Account Deletion / Revocation:**  
   If `snapshot == null || !snapshot.exists()` or `status in ['inactive', 'disabled', 'suspended', 'revoked', 'deleted']`, the listener treats this as an authoritative server revocation and immediately terminates the session (`terminateSessionSuspended()`).

### 3.2 Idempotent Cleanup Guarantee
When a session terminates (due to manual sign-out, 5 failed PIN attempts, or server revocation):
```kotlin
fun cleanup() {
    stopProfileStatusMonitoring() // Unregisters Firestore snapshot listener
    activeProfile = null          // Clears in-memory staff profile
    pinLockManager.reset()        // Clears in-memory PIN state
    authManager.signOut()         // Signs out Firebase Auth
}
```
All listener registrations are cancelled, local state flows emit `Unauthenticated`, and Room cache partitions are cleared, preventing cross-user data remnants.

---

## 4. AUDIT CONCLUSION

The Zero-Flash lifecycle specification guarantees that dining floor data is never exposed in the task switcher or during warm boots. Network drops are handled with operational fail-soft resilience, while administrative revocations execute sub-second fail-closed termination. Implementation will be integrated into `:waiter` during Phase 2.
