# SPIRALDINE WAITER — PHASE 1.3: PIN SECURITY & KEYSTORE CRYPTOGRAPHIC SPECIFICATION

**Target Module:** `:waiter` (`com.spiraldine.waiter`)  
**Component:** Inactivity Screen Lock, Hardware KeyStore HMAC Verification, Offline Brute-Force Immunity  
**Status:** Architecture Specification (No Code Modifications in this Phase)  

---

## 1. VULNERABILITY ANALYSIS OF STANDARD PIN HASHING

In Phase 1.1, the 4-digit inactivity PIN lock utilized standard `SHA-256(salt + ":" + pin)`:
```kotlin
private fun hashPin(pin: String, salt: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val bytes = digest.digest("$salt:$pin".toByteArray(Charsets.UTF_8))
    return bytes.joinToString("") { "%02x".format(it) }
}
```

### The 10,000-Combination Exhaustion Flaw
A 4-digit decimal PIN consists of only $10^4 = 10,000$ possible permutations (`0000` through `9999`). 
On a standard mobile CPU or modern desktop GPU, SHA-256 can compute over **500,000,000 hashes per second**. 

Even with a unique random UUID salt, if an attacker on the dining floor gains physical access to the tablet and extracts the local application preferences (via ADB backup, physical chip inspection, or rooted Android OS), the attacker can execute an exhaustive offline dictionary attack across all 10,000 candidate PINs in **less than 5 milliseconds**. Standard SHA-256 provides zero offline brute-force resistance for low-entropy secrets.

---

## 2. HARDWARE KEYSTORE-BACKED KEYED VERIFICATION ARCHITECTURE

To neutralize offline dictionary attacks, the verification mechanism must bind PIN validation to **hardware-isolated cryptographic keys** that cannot be exported from the physical Android device.

```mermaid
graph TD
    UserPIN["Staff Enters 4-Digit PIN"] --> PBKDF2["PBKDF2-HMAC-SHA256<br/>(100,000 Iterations + Dynamic Salt)"]
    PBKDF2 --> KeyStore["Android KeyStore Hardware (StrongBox / TEE)<br/>AES-256 GCM Key / HMAC-SHA256"]
    KeyStore --> Comparison{"Does Computed Verification<br/>Match Stored Cipher?"}
    Comparison -->|Match| Unlock["isLocked = false<br/>Reset Failed Attempts"]
    Comparison -->|Mismatch| Fail["Increment Persistent Attempts<br/>Lock at 5 Attempts"]
```

### 2.1 Cryptographic Design: Two-Layer Defense
1. **Layer 1: Computationally Expensive Key Stretching (PBKDF2):**
   - The 4-digit PIN is stretched using `PBKDF2WithHmacSHA256` with:
     - 100,000 iterations.
     - 32-byte cryptographic salt generated via `SecureRandom`.
   - Stretches evaluation time on device to ~50ms per guess, preventing on-device rapid guessing.
2. **Layer 2: Hardware KeyStore HMAC Enclave Binding:**
   - Generate a hardware-backed SecretKey in the `AndroidKeyStore` provider:
     - Alias: `spiraldine_waiter_pin_key`
     - Key Algorithm: `KeyProperties.KEY_ALGORITHM_HMAC_SHA256`
     - Purposes: `KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY`
     - Hardware isolation: `setUserAuthenticationRequired(false)` (since unlocked via PIN), StrongBox-backed if supported by device.
   - Verification token computation:
     `AuthToken = KeyStore_HMAC(PBKDF2(PIN, Salt))`
   - **Offline Immunity:** Even if an attacker extracts the salt and stored `AuthToken`, they **CANNOT** run candidate PINs through HMAC-SHA256 on an external machine because the hardware KeyStore master key never leaves the Android device's secure enclave (TEE/StrongBox).

---

## 3. PERSISTENT ATTEMPT BOUNDING & UID ISOLATION

### 3.1 Persistent Storage Schema
Stored in native Android `SharedPreferences` (encrypted via KeyStore AES-GCM) under a deterministic key scoped to the authenticated employee UID:

`Key = "pin_state_" + SHA256(firebaseAuthUid)`

```json
{
  "uid": "waiter_firebase_uid_123",
  "saltHex": "4a7b9c...",
  "verificationTokenHex": "e3b0c442...",
  "failedAttempts": 2,
  "isPermanentlyLocked": false,
  "lastAttemptTimestamp": 1732001920000,
  "enrolledAt": 1731900000000
}
```

### 3.2 Security Invariants Across Lifecycle Events
1. **Process Death & Force Kill:**
   - Before attempting PIN verification, the attempt counter is loaded from persistent storage.
   - If an invalid PIN is submitted, `failedAttempts` is incremented and **synchronously written to disk** (`apply()` or `commit()`) before UI feedback is rendered.
   - If `failedAttempts >= 5`, `isPermanentlyLocked = true` is persisted.
   - Killing the app process reloads `failedAttempts = 5` and `isPermanentlyLocked = true`. The attacker cannot reset attempts via process kill.
2. **UID Isolation (Account Switching):**
   - Because keys are partitioned by `SHA256(firebaseAuthUid)`, if Waiter Alice locks out the terminal with 5 failed attempts, signing out and logging in as Waiter Bob loads Bob's separate storage partition. Bob is not locked out by Alice's attempts.
3. **Password Re-Authentication Reset:**
   - When an employee successfully authenticates using their authoritative Firebase email and password via `SessionManager.loginWithEmail()`, the persistent record for that specific UID is reset: `failedAttempts = 0` and `isPermanentlyLocked = false`.
4. **Data Corruption & Tamper Recovery:**
   - If stored cryptographic tokens fail MAC verification, are corrupted by sudden battery loss, or the KeyStore key is invalidated by OS changes:
   - The system **fails closed**: marks `isPermanentlyLocked = true` and clears the cached PIN.
   - The user is prompted: `"Local security credentials corrupted. Please log in with your email and password."`
   - It **never** fails open to zero attempts.

---

## 4. AUDIT CONCLUSION

The hardware KeyStore HMAC architecture provides cryptographic immunity to offline brute-force attacks, while persistent UID-scoped storage preserves the 5-attempt boundary across process restarts. Implementation will be integrated into `:waiter` during Phase 2.
