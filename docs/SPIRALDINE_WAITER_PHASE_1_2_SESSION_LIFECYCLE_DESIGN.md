# SPIRALDINE WAITER — PHASE 1.2: BACKGROUND SESSION LOCK & LIFECYCLE DESIGN

**Target Module:** `:waiter` (`com.spiraldine.waiter`)  
**Component:** Activity Lifecycle, Background Screen Locking, Process Recreation & Tamper Prevention  
**Status:** Architectural Design (Code Changes Deferred)  

---

## 1. EXECUTIVE SUMMARY

In high-pace restaurant environments, waiters frequently put tablets down on service stations, switch to calculator/device settings, or allow the screen to lock automatically. If an Android application does not immediately lock upon moving to the background, sensitive dining floor tables, active customer orders, and revenue previews remain exposed in the Android Recent Apps overview (task switcher) or to any customer who physically taps the device before the 60-second inactivity timer expires.

This specification details the lifecycle architecture to guarantee that **the app locks immediately when backgrounded**, while preventing disruptive false-positive locks during system permission dialogs, orientation changes, or process recreation.

---

## 2. LIFECYCLE EVENT AUDIT & LOCK BOUNDARY ANALYSIS

### 2.1 `onPause()` vs. `onStop()` Security Analysis

| Lifecycle Event | When Triggered | Suitability for Screen Lock | Risk / Tradeoff |
| :--- | :--- | :--- | :--- |
| **`onPause()`** | Partial occlusion: System permissions dialog, volume slider, notification shade pull-down, biometric prompt. | **UNSUITABLE (Causes UX Flaws)** | Locking on `onPause()` causes the app to lock while the user is simply adjusting volume or granting camera permissions for QR scanning. |
| **`onStop()`** | Full backgrounding: User presses Home button, switches apps via Recents, or screen turns off / tablet locks. | **OPTIMAL SECURITY BOUNDARY** | Guarantees the app is fully hidden from user interaction before locking. Prevents visual snooping in the task switcher. |

---

## 3. DETAILED LIFECYCLE SPECIFICATION

### 3.1 `onStop()` Immediate Lock Hook
When the activity transitions into `onStop()`:
1. Check if the session is currently authenticated (`sessionState.value is SessionState.Authenticated`).
2. If authenticated, immediately invoke:
   `sessionManager.lockManager.lockNow()`
3. This transitions `isLocked = true` synchronously before the OS takes the task snapshot for Android Recent Apps overview.
4. Add `window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)` when authenticated to prevent Android from capturing a clear thumbnail in Recents overview.

### 3.2 Activity Recreation vs. True Backgrounding
In Android, an activity can be destroyed and recreated due to configuration changes (e.g., tablet rotation between landscape and portrait). Recreating the activity should NOT trigger an unwanted session lock if the waiter merely rotated the tablet while taking an order.

**Mechanism:**
Android provides `isChangingConfigurations()`.
In `onStop()`:
```kotlin
override fun onStop() {
    super.onStop()
    if (!isChangingConfigurations) {
        if (sessionManager.sessionState.value is SessionState.Authenticated) {
            sessionManager.lockManager.lockNow()
        }
    }
}
```
If `isChangingConfigurations == true` (rotation), the lock is NOT engaged. If the waiter switches apps or turns off the screen (`isChangingConfigurations == false`), the screen locks immediately.

### 3.3 Returning to Application (`onStart()` / `onResume()`)
When the waiter taps the app icon or re-opens the tablet:
1. `onStart()` executes.
2. If `lockState.isLocked == true`, Compose immediately evaluates the state.
3. The Compose UI renders [PinLockScreen.kt](file:///android/waiter/src/main/java/com/spiraldine/waiter/ui/pin/PinLockScreen.kt) on top of the layout hierarchy, completely obscuring the floor plan.
4. Back button navigation is intercepted: pressing Back on `PinLockScreen` moves the task to background (`moveTaskToBack(true)`), rather than popping the overlay or revealing the floor plan.

### 3.4 Process Death & `savedInstanceState` Recovery
When Android OS kills the process in the background to free RAM:
1. When launched again, `MainActivity.onCreate(savedInstanceState)` is called.
2. In `onCreate()`, `savedInstanceState` is checked.
3. `sessionManager.restoreSession()` restores the Firebase Auth identity.
4. If an active session exists, the state machine defaults to `isLocked = true` on initial composition.
5. The floor plan is NEVER flashed on screen during warm boot.

```mermaid
stateDiagram-v2
    [*] --> Unauthenticated: App Launch
    Unauthenticated --> Authenticated: Login Success
    Authenticated --> Backgrounded: Home / App Switch / Screen Off (onStop)
    Backgrounded --> PinLocked: Immediate lockNow() executed
    PinLocked --> Authenticated: Correct 4-Digit PIN
    PinLocked --> Unauthenticated: 5 Failed Attempts (Permanent Lockout)
    PinLocked --> Unauthenticated: Manual Sign Out Clicked
```

---

## 4. PHASE 2 IMPLEMENTATION ACTION ITEMS

When authorized in Phase 2:
1. Implement `FLAG_SECURE` window management in `MainActivity.kt`.
2. Add `onStop()` lifecycle override with `isChangingConfigurations` check to invoke `sessionManager.lockManager.lockNow()`.
3. Add `BackHandler` inside `PinLockScreen` to call `moveTaskToBack(true)`.
4. Test with orientation change, split-screen mode, and power button screen-off events.
