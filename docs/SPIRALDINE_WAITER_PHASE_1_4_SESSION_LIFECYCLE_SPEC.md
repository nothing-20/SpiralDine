# SPIRALDINE WAITER — PHASE 1.4: SESSION LIFECYCLE & ZERO-FLASH SPECIFICATION

**Target Module:** `:waiter` (`com.spiraldine.waiter`)  
**Package:** `com.spiraldine.waiter.ui`, `com.spiraldine.waiter.data.session`  
**Scope:** Activity Lifecycle, Cold/Warm Boot Invariants, Offline Resilience vs. Revocation Boundaries, Test Matrix  
**Status:** Architecture Specification (No Code Modifications in this Phase)  

---

## 1. THE ZERO-FLASH SCREEN LOCK SPECIFICATION

### 1.1 The Threat: One-Frame Visual Leakage
If Compose renders the dining room floor plan for even a single composition frame (~16ms) before evaluating asynchronous security flows, sensitive customer names, table assignments, and order summaries can be visually observed or captured by screen-recording tools.

### 1.2 The Synchronous Frame 0 Invariant
1. In `MainActivity.onCreate()`:
   - Synchronously apply `FLAG_SECURE`:
     `window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)`
   - Blocks Android OS task switcher thumbnails and screen recording at the display compositor level.
2. Initial State Machine Evaluation:
   - When the activity initializes, `SessionState` starts at `SessionState.Authenticating` (or `SessionState.Unauthenticated`).
   - If an active Firebase Auth user is detected on disk, `PinLockStateMachine.isLocked` is initialized **synchronously to `true`**.
   - In Compose:
     ```kotlin
     val sessionState by sessionManager.sessionState.collectAsState()
     val lockState by sessionManager.lockManager.lockState.collectAsState()

     when (val state = sessionState) {
         is SessionState.Authenticated -> {
             if (lockState.isLocked) {
                 PinLockScreen(...) // Rendered on Frame 0
             } else {
                 FloorPlanScreen(...) // ONLY rendered after explicit successful unlock
             }
         }
         is SessionState.Authenticating -> LoadingScreen(...)
         is SessionState.Unauthenticated -> LoginScreen(...)
         is SessionState.Unauthorized -> UnauthorizedScreen(...)
         is SessionState.Suspended -> UnauthorizedScreen(...)
     }
     ```
   - **Guaranteed Result:** It is physically impossible for `FloorPlanScreen` to render prior to full PIN unlock.

---

## 2. REALISTIC REASONING ON NETWORK OUTAGES VS. REVOCATION

### Critical Correction on Offline Administrative Revocation
> **An agent must never claim that administrative account revocation can be detected during a complete network outage.**  
> If an Android tablet is offline (Wi-Fi dead zone, router offline), neither the Firestore snapshot listener nor the backend serverless endpoints can deliver messages. An administrator deactivating an employee in the web portal cannot immediately revoke the offline tablet.

### Explicit Boundary Rules: Fail-Closed vs. Cached Grace Period
| Condition | Operating Boundary | Architectural Behavior |
| :--- | :--- | :--- |
| **Server-Confirmed Revocation** | **FAIL-CLOSED** | Firestore listener receives updated snapshot where `status in ['inactive', 'disabled', 'suspended', 'revoked', 'deleted']`. Sub-second termination, local credentials wiped, session terminated. |
| **Profile Document Removed** | **FAIL-CLOSED** | Snapshot listener receives `exists() == false`. Sub-second termination, local credentials wiped. |
| **5 Failed PIN Attempts** | **FAIL-CLOSED** | Local terminal locked permanently. Full email and password login required. |
| **Storage Corruption / Key Invalidated** | **FAIL-CLOSED** | Fails closed to login screen. |
| **Network Disconnection (Offline)** | **TEMPORARY CACHED GRACE** | The waiter may continue viewing cached floor plans in Room and taking local notes. **However, mutations cannot commit to the authoritative backend until connectivity is restored.** |
| **Token Expiry While Offline** | **FAIL-CLOSED** | When the 1-hour Firebase ID token expires and cannot be refreshed via Google Auth servers, authenticated API requests abort. |

---

## 3. LIFECYCLE STATE MACHINE

```mermaid
stateDiagram-v2
    [*] --> ColdBoot
    ColdBoot --> Authenticating: FirebaseAuth.currentUser != null
    ColdBoot --> Unauthenticated: currentUser == null
    
    Authenticating --> PinLocked: Profile Verified + Locked on Frame 0
    Authenticating --> Unauthorized: Role Invalid or Status Inactive
    
    Unauthenticated --> Authenticating: Valid Email/Password
    
    PinLocked --> Authenticated: Correct 4-Digit PIN
    PinLocked --> Unauthenticated: 5 Failed Attempts (Permanent Lockout)
    PinLocked --> Unauthenticated: Explicit Sign Out
    
    Authenticated --> PinLocked: onStop() Background Transition (!isChangingConfigurations)
    Authenticated --> PinLocked: 60s Inactivity Timer Expires
    Authenticated --> Authenticated: Tablet Rotation (isChangingConfigurations == true)
    
    Authenticated --> Suspended: Live Firestore Snapshot (status == disabled)
    PinLocked --> Suspended: Live Firestore Snapshot (status == disabled)
    
    Suspended --> Unauthenticated: Acknowledge & Wipe Session
```

---

## 4. LIFECYCLE TEST MATRIX

| Event / Scenario | Initial State | System Action / Trigger | Expected Result | Pass Criteria |
| :--- | :--- | :--- | :--- | :--- |
| **1. Cold Start (Cached Auth)** | Process dead | App launched from launcher | Renders `PinLockScreen` on Frame 0. Floor plan never flashes. | Zero UI flash, `FLAG_SECURE` active. |
| **2. Tablet Rotation** | `Authenticated` (unlocked) | Rotate 90° landscape <-> portrait | `isChangingConfigurations == true`. Activity recreates. Session remains `Authenticated`. | No unwanted PIN lock prompt. |
| **3. Home Button / App Switch** | `Authenticated` (unlocked) | User presses Home or Recents | `onStop()` triggers `lockNow()`. Task switcher thumbnail is blanked by `FLAG_SECURE`. | Reopening requires PIN unlock. |
| **4. Inactivity Timeout** | `Authenticated` (unlocked) | 60 seconds with no touches | Inactivity timer triggers `lockNow()`. Overlay renders. | Unlocking restores exact scroll position. |
| **5. Network Disconnect** | `Authenticated` (unlocked) | Wi-Fi toggled off | Snapshot listener logs error and returns early. Cached tables visible. | No sudden logout or crash. |
| **6. Admin Deactivation** | `Authenticated` (unlocked) | Admin sets status to `disabled` | Snapshot listener receives update. Invokes `cleanup()`. Renders `UnauthorizedScreen`. | Sub-second lockout, token wiped. |
| **7. Process Death While Locked** | `PinLocked` (3 failed attempts) | Android kills process in background | App restarted. Reloads `failedAttempts = 3`, `isLocked = true`. | Attempt count preserved from disk. |
| **8. Exhaustion Lockout** | `PinLocked` (4 failed attempts) | 5th wrong PIN entered | Synchronous disk write `failedAttempts = 5`, `isPermanentlyLocked = true`. | UI forces password login. |

---

## 5. EXPLICIT AUDIT CLASSIFICATION

- **Verified Existing Implementation:** Phase 1 code in `MainActivity.kt` has basic 60-second polling but lacks `FLAG_SECURE`, `isChangingConfigurations` checks in `onStop()`, and Frame 0 lock initialization.
- **Proposed Architecture:** Complete Zero-Flash Lifecycle specification enforcing Frame 0 lock initialization, `FLAG_SECURE` window protection, and offline grace vs. fail-closed revocation boundaries.
- **Unresolved Questions:** None regarding activity lifecycle mechanics.
- **Security Limitations:** Offline tablets cannot receive remote revocation events until network connectivity returns.
- **Required Implementation Work:** Update `MainActivity.kt` and `SessionManager.kt` during Phase 2.
