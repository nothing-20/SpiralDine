# SPIRALDINE WAITER — PHASE 0.8
# EMPLOYEE AUTHENTICATION & SESSION REVOCATION GATE REPORT

**Project:** SpiralDine Multi-Tenant Restaurant SaaS  
**Component:** Native Android Waiter Module (`:waiter`)  
**Package:** `com.spiraldine.waiter`  
**Reference Document:** `docs/SPIRALDINE_WAITER_PHASE_0_8_SESSION_SECURITY_GATE.md`  
**Audit Date:** 2026-11-19  
**Status:** COMPLETE & AUTHORITATIVE

---

## 1. EXECUTIVE STATEMENT & METHODOLOGY

An exhaustive inspection of authentication middleware, user profiles, session revocation, and token verification was conducted across:
- [api/_lib/authMiddleware.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/authMiddleware.ts)
- [api/orders/create.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/orders/create.ts)
- [api/_lib/payments/paymentAuthorization.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/payments/paymentAuthorization.ts)
- Existing Android Kitchen authentication architecture.

### Core Architectural Principle:
**Do not claim immediate server-side revocation unless the backend enforcement path strictly guarantees it.**
Because standard Firebase ID tokens are stateless JWTs signed by Google with a 1-hour lifetime, disabling a user in Firebase or Firestore does **NOT** instantly invalidate their active cryptographic ID token on endpoints that do not perform real-time database checks.

---

## 2. DETAILED 10-POINT VERIFICATION (AUDIT 2)

### 2.1 How Firebase ID Tokens Are Validated
- **Source Reference:** [api/_lib/authMiddleware.ts#L80-L200](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/authMiddleware.ts#L80-L200)
- **Implementation:** The backend does **NOT** use the standard Firebase Admin SDK RPC (`admin.auth().verifyIdToken()`). Instead, it uses `verifyFirebaseIdTokenDirect`:
  1. Fetches Google's public x509 certificates from `https://www.googleapis.com/robot/v1/metadata/x509/securetoken@system.gserviceaccount.com`.
  2. Caches certificates in memory with `max-age` HTTP cache-control parsing.
  3. Parses the 3-part JWT (`header`, `payload`, `signature`).
  4. Verifies timestamp bounds: `exp` (not expired), `iat` (not in future), `auth_time` (valid).
  5. Verifies project claims: `aud == expectedProjectId`, `iss == https://securetoken.google.com/{expectedProjectId}`.
  6. Cryptographically verifies RSA-SHA256 signature using `node:crypto.createPublicKey(cert)` and `crypto.verify()`.
- **Finding:** Token validation is purely mathematical and local; no network call is made to Firebase Auth servers during token verification.

### 2.2 Whether Token Revocation Is Checked
- **Source Reference:** [api/_lib/authMiddleware.ts#L81](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/authMiddleware.ts#L81)
- **Implementation:**
  ```typescript
  export async function verifyFirebaseIdTokenDirect(
    token: string,
    _checkRevoked = false
  ): Promise<DecodedIdToken>
  ```
- **Finding:** Notice the parameter name `_checkRevoked` prefixed with an underscore. In `verifyFirebaseIdTokenDirect`, revocation checking is **COMPLETELY UNIMPLEMENTED**. Because public cert signature verification cannot inspect Firebase Auth's internal revocation list without an outbound RPC, revoked tokens are **NOT DETECTED** by JWT validation alone.
- **Verdict:** Token revocation check is **FALSE / INACTIVE**.

### 2.3 Which APIs Reload `/users/{uid}`
- **Source Reference:**
  1. [api/orders/create.ts#L147-L150](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/orders/create.ts#L147-L150): Directly queries `adminDb.collection('users').doc(authUser.uid).get()`.
  2. [api/_lib/payments/paymentAuthorization.ts#L61](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/payments/paymentAuthorization.ts#L61): Calls `requireAuthenticatedUser(req, { loadUserProfile: true })`, which triggers `defaultLoadUserDoc(uid)`.
- **Finding:** Only order creation and payment authorization explicitly reload `/users/{uid}`.

### 2.4 Which APIs Rely Only on the Token
- Any API calling `requireAuthenticatedUser(req)` without `{ loadUserProfile: true }` relies entirely on claims encoded inside the JWT (`tenantId`, `role`). If a user was suspended 10 minutes ago, their unexpired 1-hour token will continue to authenticate against these endpoints.

### 2.5 What Happens When `/users/{uid}` Is Disabled
- When an API reloads `/users/{uid}`:
  - In `authMiddleware.ts#L339`:
    ```typescript
    const dbStatus = normalizeStringField(userDoc?.status)?.toLowerCase() ?? null;
    if (dbStatus && DEFAULT_INACTIVE_STATUSES.has(dbStatus)) {
      throw new AuthError(403, 'USER_INACTIVE', 'User account is inactive or suspended.');
    }
    ```
    `DEFAULT_INACTIVE_STATUSES` contains: `'inactive'`, `'disabled'`, `'suspended'`, `'revoked'`, `'deleted'`.
  - In `api/orders/create.ts#L160-L165`: Checks `!['inactive', 'disabled', 'suspended', 'revoked', 'deleted'].includes(...)`. If disabled, `isStaffCaller` remains `false`, blocking staff order creation.
- **Verdict:** Server-side blocking on suspension works **ONLY** for APIs that explicitly reload `/users/{uid}`.

### 2.6 Whether Employee Deactivation Updates the Authoritative User Record
- **Finding:** The web staff management UI writes to `/restaurants/{tenantId}/employees/{empId}`. In historical workflows, if the root `/users/{uid}` document was not updated simultaneously, the user remained active on the backend!
- **Mandate:** Deactivation must set `status: 'inactive'` on `/users/{uid}` to ensure immediate backend rejection.

### 2.7 Whether Firestore Listeners Are Stopped After Suspension
- **Finding:** **NO**. Real-time Firestore snapshot listeners (`onSnapshot`) establish persistent WebSocket/gRPC streams. Until the token expires (up to 60 minutes) or the client explicitly terminates the listener, the stream continues to deliver real-time table and order updates to the suspended device.

### 2.8 Whether Room Caches Are Cleared Automatically
- **Finding:** **NO**. SQLite / Room local storage lives on device persistent storage. Android OS does not clear local SQLite databases upon token invalidation unless the application code explicitly catches the suspension and calls `clearAllTables()`.

### 2.9 Whether WorkManager Jobs Can Continue
- **Finding:** **YES**. If background tasks (such as offline outbox sync) are scheduled in Android `WorkManager`, they will continue to execute on network reconnects until explicitly cancelled via `WorkManager.getInstance(context).cancelAllWork()`.

### 2.10 Whether a Failed Profile Lookup Is Treated as Unauthorized
- **Source Reference:** [api/_lib/authMiddleware.ts#L330-L336](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/authMiddleware.ts#L330-L336)
- **Finding:**
  ```typescript
  try {
    userDoc = await resolvedDeps.loadUserDoc(decoded.uid);
  } catch (err: unknown) {
    throw new AuthError(500, 'AUTH_CONFIG_ERROR', 'Failed to load user authorization profile.');
  }
  ```
  If profile loading fails due to a database error, the request is rejected with HTTP 500 `AUTH_CONFIG_ERROR`. It is **NEVER** allowed to proceed with unverified privileges.
- **Verdict:** **VERIFIED SAFE**.

---

## 3. THREE-TIER SESSION ARCHITECTURE SPECIFICATION

To guarantee watertight session revocation, the Android Waiter App must maintain a strict separation across three layers:

```mermaid
flowchart TD
    subgraph Layer1["Layer 1: Client Session Lifecycle"]
        L1A["401/403 USER_INACTIVE Received"] --> L1B["FirebaseAuth.signOut()"]
        L1B --> L1C["Clear DataStore & EncryptedSharedPrefs"]
        L1C --> L1D["appDatabase.clearAllTables()"]
        L1D --> L1E["WorkManager.cancelAllWork()"]
        L1E --> L1F["Navigate to Login (CLEAR_TASK)"]
    end

    subgraph Layer2["Layer 2: Real-time Listener Lifecycle"]
        L2A["User Suspended in /users/{uid}"] --> L2B["Active Snapshot Listener detects status"]
        L2B --> L2C["listenerRegistration.remove()"]
        L2C --> L2D["Close gRPC / Firestore Streams"]
    end

    subgraph Layer3["Layer 3: Backend Authorization Boundary"]
        L3A["Incoming HTTP Request"] --> L3B["verifyFirebaseIdTokenDirect (Cryptographic)"]
        L3B --> L3C["loadUserDoc(/users/{uid})"]
        L3C --> L3D{"Status Inactive?"}
        L3D -- Yes --> L3E["HTTP 403 USER_INACTIVE"]
        L3D -- No --> L3F["Authorize Request"]
    end
```

---

## 4. PHASE 1 IMPLEMENTATION MANDATE

1. **Active Profile Listener:** During active operation, the native app must maintain a dedicated Firestore listener on `/users/{currentUid}`. If `status` changes to any inactive value, immediately trigger the Layer 1 cleanup.
2. **Inactivity Lock:** The local 4-digit PIN is strictly an idle screen lock for the current authenticated user. It does not replace or modify Firebase Authentication.
3. **Canonical Role Validation:** On login and on every profile sync, the app verifies `role == 'waiter'`. If `role` is `'captain'` or any other value, the user is redirected to `UnauthorizedScreen` and session is purged.
