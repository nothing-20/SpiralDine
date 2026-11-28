# SPIRALDINE WAITER — PHASE 1.4: PIN SECURITY & HARDWARE KEYSTORE SPECIFICATION

**Target Module:** `:waiter` (`com.spiraldine.waiter`)  
**Package:** `com.spiraldine.waiter.data.session`  
**Scope:** Inactivity Convenience Lock, Threat Modeling, Android KeyStore, PBKDF2, and Persistent Attempt Bounding  
**Status:** Architecture Specification (No Code Modifications in this Phase)  

---

## 1. THREAT MODELING & CORE SECURITY PRINCIPLE

### The PIN is a Convenience Lock, NOT an Authentication Replacement
The 4-digit PIN is designed strictly as an **inactivity convenience screen lock** to prevent unauthorized casual tampering when a waiter leaves a tablet on a dining room service station. 

**It is NOT an authoritative credential.** The authoritative employee credential is the Firebase Authentication identity (email + complex password) verified against `/users/{uid}`.

### The Low-Entropy Secret Problem
A 4-digit numeric PIN has only $10,000$ possible values (`0000` to `9999`). 
Any offline verification scheme that relies exclusively on mathematical hashing (like SHA-256 or MD5) can be completely exhausted on an attacker's computer in milliseconds if the hash and salt are extracted.

---

## 2. HARDWARE-BACKED CRYPTOGRAPHIC DESIGN

To prevent offline dictionary attacks, verification is bound to hardware-isolated cryptographic primitives via the `AndroidKeyStore` provider.

```mermaid
graph TD
    InputPIN["Staff Enters 4-Digit PIN"] --> PBKDF2["PBKDF2-HMAC-SHA256<br/>(100,000 Iterations + 32-Byte Salt)"]
    PBKDF2 --> KeyStore["Android KeyStore Hardware (StrongBox / TEE)<br/>Alias: spiraldine_waiter_pin_key"]
    KeyStore --> HMAC["Compute KeyStore_HMAC(StretchedPIN)"]
    HMAC --> Compare{"AuthToken Matches<br/>Stored Verification Token?"}
    Compare -->|Match| Success["Unlock Session<br/>Reset Failed Attempts to 0"]
    Compare -->|Mismatch| Fail["Synchronous Disk Increment<br/>failedAttempts++"]
    Fail --> CheckLimit{"failedAttempts >= 5?"}
    CheckLimit -->|Yes| Lockout["isPermanentlyLocked = true<br/>Force Password Re-Authentication"]
```

### 2.1 Layer 1: Computationally Expensive Key Stretching (PBKDF2)
- **Algorithm:** `PBKDF2WithHmacSHA256`
- **Iterations:** `100,000`
- **Salt:** 32-byte cryptographic salt generated via `java.security.SecureRandom`.
- **Derived Key Length:** 256 bits (32 bytes).
- **Latency / Performance:** ~50 milliseconds on modern mobile ARM cores (Cortex-A55 / A78). This is imperceptible to a human entering a PIN, but enforces an immovable compute penalty on repeated local execution.

### 2.2 Layer 2: Android KeyStore Enclave Binding
- **Key Generation:**
  - KeyStore Provider: `"AndroidKeyStore"`
  - Key Alias: `"spiraldine_waiter_pin_key"`
  - Key Algorithm: `KeyProperties.KEY_ALGORITHM_HMAC_SHA256`
  - Purposes: `KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY`
  - Hardware Isolation: `KeyGenParameterSpec.Builder.setIsStrongBoxBacked(true)` (with graceful fallback to standard Trusted Execution Environment (TEE) if StrongBox hardware is absent on budget POS hardware).
- **Offline Immunity:** Even if an attacker extracts the local application storage via physical memory inspection or ADB, the attacker **CANNOT** verify candidate PINs on an external PC because the KeyStore master key is physically locked inside the hardware chip's secure enclave.

---

## 3. PERSISTENT ATTEMPT TRACKING & RECOVERY SPECIFICATION

### 3.1 Synchronous Disk Write Before UI Feedback
In mobile applications, a common race condition occurs when attempt counters are updated asynchronously in memory. An attacker enters 5 incorrect PINs and rapidly pulls the battery or force-stops the app process before the counter flushes to disk.

**Mandatory Invariant:**
When an invalid PIN is entered, the state machine must execute a **synchronous disk write** (`SharedPreferences.Editor.commit()` rather than `apply()`) to guarantee the counter is persisted to physical storage **before** the error message is displayed on screen.

### 3.2 UID-Partitioned Storage
Storage keys are strictly partitioned by the SHA-256 hash of the employee UID:
`storage_key = "pin_vault_" + SHA256(firebaseAuthUid)`

| Security Event | Resulting Behavior |
| :--- | :--- |
| **5 Failed Attempts Entered** | `failedAttempts = 5`, `isPermanentlyLocked = true`. Terminal is locked out. |
| **Process Force-Killed & Reopened** | State reloaded from disk: `isPermanentlyLocked = true`. Attacker is presented with password login. |
| **Account Switch (Sign Out -> Waiter B)** | Waiter B logs in. System loads `pin_vault_SHA256(waiterB)`. Waiter B is NOT locked out. |
| **Full Password Re-Authentication** | When Waiter A logs in with their authoritative password, `failedAttempts` is reset to 0. |

### 3.3 Rooted-Device Threat Limitations
- **Honest Security Transparency:** If an Android device is rooted or compromised at the Linux kernel level, an attacker with root privileges can attach debuggers (e.g. Frida, Xposed) to hook `PinLockStateMachine.unlock()` and force it to return `true`, or dump volatile memory while the app is running in an unlocked state.
- **Hardware Boundary:** Root access **cannot** extract the private HMAC key from a StrongBox/TEE hardware chip, but can bypass software control flows.
- **Enterprise Mitigation:** In enterprise restaurant deployments, waiter tablets must use Android Enterprise Kiosk Mode / MDM (Samsung Knox, Google Mobile Device Management) with USB debugging (ADB) disabled and OEM bootloader locking enforced.

### 3.4 Key Invalidation & Corruption Recovery
- If stored PIN data is corrupted or the KeyStore master key is invalidated by OS changes:
  1. The storage loader catches `GeneralSecurityException` or JSON parsing errors.
  2. The system **fails closed**: sets `isPermanentlyLocked = true` and purges the corrupted PIN token.
  3. The UI renders: `"Terminal security credentials expired or corrupted. Please log in with your email and password."`
  4. It **never** defaults to unlocked or resets `failedAttempts` to 0.

---

## 4. EXPLICIT AUDIT CLASSIFICATION

- **Verified Existing Implementation:** Phase 1 code in `InactivityPinLockManager.kt` uses in-memory salted SHA-256 without KeyStore binding or persistent disk storage.
- **Proposed Architecture:** Two-layer PBKDF2 (100,000 iterations) + `AndroidKeyStore` HMAC hardware binding with synchronous disk-committed attempt counters scoped to `SHA256(uid)`.
- **Unresolved Questions:** Whether target POS hardware deployed in restaurants includes StrongBox Keymaster hardware (most use TEE).
- **Security Limitations:** Device compromise (root) can tamper with application memory flow; MDM kiosk mode is required for physical fleet protection.
- **Required Implementation Work:** Implement `PinLockStorage` and update `PinLockStateMachine` in `:waiter` during Phase 2.
