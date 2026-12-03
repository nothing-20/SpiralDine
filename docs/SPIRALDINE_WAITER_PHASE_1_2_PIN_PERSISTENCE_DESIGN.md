# SPIRALDINE WAITER — PHASE 1.2: PIN LOCK PERSISTENCE ARCHITECTURE DESIGN

**Target Module:** `:waiter` (`com.spiraldine.waiter`)  
**Component:** Inactivity Screen Lock Persistence, Salted Hash Storage, Attempt Bounding & Tamper Resistance  
**Status:** Architectural Design (Dependency & Code Changes Deferred)  

---

## 1. EXECUTIVE SUMMARY

In Phase 1 and Phase 1.1, the 4-digit PIN lock mechanism was verified as an in-memory state machine. However, an attacker on the dining floor who enters 5 invalid PINs can bypass the permanent lockout by simply force-killing and restarting the Android application, because the `failedAttempts` counter resets to 0 upon process initialization.

This document presents the complete architectural specification for **UID-Scoped Persistent PIN Lockout State**. It details how failed attempts, permanent lockouts, and cryptographic salts are persisted across Android process kills without logging sensitive secrets, without cross-account state leakage, and without compromising identity immutability.

---

## 2. DEPENDENCY AUDIT: LOCAL CRYPTO STORAGE OPTIONS

An audit of `android/gradle/libs.versions.toml` and `android/waiter/build.gradle.kts` shows that `androidx.security:security-crypto` (EncryptedSharedPreferences) is **NOT currently present in the project dependencies**.

We evaluate three technical storage mechanisms:

| Mechanism | External Dependencies Required | Platform Availability | Tamper Resistance | Recommendation |
| :--- | :--- | :--- | :--- | :--- |
| **Option 1: `EncryptedSharedPreferences`** (`androidx.security:security-crypto:1.1.0-alpha06`) | Requires adding dependency to `libs.versions.toml` | Android 6.0+ (API 23+) | Hardware-backed KeyStore master key (AES-256 GCM) | **Recommended for future addition** |
| **Option 2: Android KeyStore + Standard `SharedPreferences`** | **ZERO external dependencies** (Native Android SDK) | Android 8.0+ (API 26+, matching `:waiter` minSdk) | Hardware-backed KeyStore cipher encrypts JSON payload | **Immediate Zero-Dependency Alternative** |
| **Option 3: Room Database Entity** | Already in `libs.versions.toml` (`room = "2.6.1"`) | All supported versions | Encrypted values stored in local SQLite database | **Viable if Room is already adopted** |

---

## 3. ARCHITECTURAL DESIGN SPECIFICATION

### 3.1 Interface Abstraction (`PinLockStorage`)
To isolate storage logic from the state machine, define a clean interface:

```kotlin
interface PinLockStorage {
    fun getLockoutState(uid: String): PersistedPinState?
    fun saveLockoutState(uid: String, state: PersistedPinState)
    fun recordFailedAttempt(uid: String): Int
    fun resetAttempts(uid: String)
    fun clearUserData(uid: String)
}

data class PersistedPinState(
    val uid: String,
    val failedAttempts: Int,
    val isPermanentlyLocked: Boolean,
    val lockoutTimestamp: Long?,
    val pinHash: String?,
    val pinSalt: String?
)
```

### 3.2 UID-Scoped State Partitioning
1. **Isolated Storage Keys:**  
   Every persistent record is prefixed by the authenticated user's Firebase UID:  
   `key = "pin_state_${SHA256(uid)}"`  
   This guarantees that if Waiter Alice locks out the tablet with 5 failed attempts and the tablet is signed out, Waiter Bob logging into the same tablet does **not** inherit Alice's locked-out state.
2. **Re-Authentication Reset:**  
   When an employee successfully authenticates with their authoritative email and password via `SessionManager.loginWithEmail()`, the `failedAttempts` and `isPermanentlyLocked` flags for that specific UID are reset to 0 in persistent storage.

### 3.3 Protection Against Plaintext Leakage & Logging
- **No Plaintext PINs:** The 4-digit PIN is NEVER written to disk, SQLite, memory caches, or shared preferences.
- **Per-User Dynamic Salt:** A unique random UUID salt is generated upon PIN enrollment (`UUID.randomUUID().toString()`). The stored hash is `SHA-256(salt + ":" + pin)`.
- **Zero Sensitive Logging:** Proguard rules ([proguard-rules.pro](file:///android/waiter/proguard-rules.pro)) and Timber/Logcat rules explicitly filter out any string containing hashes, salts, or PIN digits.

### 3.4 Process Death & Warm Boot State Machine Flow

```mermaid
sequenceDiagram
    autonumber
    actor Attacker as Attacker / Waiter
    participant App as Android Process (MainActivity)
    participant SM as SessionManager
    participant PL as PinLockStateMachine
    participant Storage as PinLockStorage (Disk)

    Attacker->>App: Launches App after Force Kill
    App->>SM: restoreSession() (Firebase Auth Cached)
    SM->>Storage: getLockoutState(currentUser.uid)
    Storage-->>SM: Returns {failedAttempts: 5, isPermanentlyLocked: true}
    SM->>PL: bindUser(uid, persistedState)
    PL->>PL: Sets isPermanentlyLocked = true, isLocked = true
    PL-->>App: StateFlow(isPermanentlyLocked = true)
    App->>Attacker: Displays PinLockScreen (Locked: "Too many failed attempts. Re-login required.")
    Note over Attacker,App: Attacker cannot enter PIN. Must use Full Email/Password Login.
```

### 3.5 Corruption & Tamper Recovery Strategy
If local stored JSON is corrupted (e.g., sudden battery pull during disk write) or fails decryption:
1. The storage layer catches cryptographic/decoding exceptions.
2. It treats corrupted data as an active security incident.
3. It fails closed: sets `isPermanentlyLocked = true` and forces the user to sign out and re-authenticate via Firebase Auth with their authoritative email and password.
4. It never fails open to `failedAttempts = 0`.

---

## 4. PHASE 2 IMPLEMENTATION PLAN

When authorized in Phase 2:
1. Implement `PinLockStorage` using Android KeyStore + SharedPreferences (or add `androidx.security:security-crypto`).
2. Inject `PinLockStorage` into `PinLockStateMachine`.
3. Add JVM unit tests verifying process-kill simulation and cross-UID isolation.
