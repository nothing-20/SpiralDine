# SPIRALDINE WAITER — PHASE 0.5: AUTHENTICATION & SESSION SECURITY AUDIT
## Firebase ID Token Verification, Employee Status Revocation, Inactivity PIN & KeyStore Storage

- **Project:** SpiralDine Multi-Tenant Restaurant SaaS Platform
- **Component:** Native Android Waiter Module (`:waiter`)
- **Scope:** Token lifecycle, revocation checks, disabled employee handling, PIN lock design, KeyStore security
- **Audit Date:** November 2026
- **Status:** Phase 0.5 Architectural Verification Complete — Implementation Gate Closed

---

## 1. Executive Summary

This audit evaluates the end-to-end authentication, authorization, and session security model governing floor staff using the native Android Waiter application. We inspected serverless middleware (`api/_lib/authMiddleware.ts`), backend order creation (`api/orders/create.ts`), production Firestore rules (`firestore.rules`), and the native Android authentication manager established in `:kitchen` (`StaffAuthManager.kt`).

### Critical Audit Findings:
1. **Live Database Status Checking on Every Sensitive Operation:**
   - In `api/_lib/authMiddleware.ts#L469-L474`, `requireTenantAccess` enforces `{ checkRevoked: true, loadUserProfile: true }`.
   - The backend does **not** blindly trust cached token claims. On every sensitive operation, it cryptographically verifies token revocation against Firebase Auth and queries Firestore to verify account status.
2. **Account Revocation Discrepancy:**
   - `authMiddleware.ts#L207-L212` queries the root `/users/{uid}` collection to verify `userStatus`.
   - `firestore.rules#L54` and `useWaiterData.ts#L133` query `/employees/{uid}` to verify `status == 'active'`.
   - **Resolution for Android:** The backend and mobile client must ensure synchronization between `/users/{uid}` and `/employees/{uid}` so that revoking an employee immediately locks both Firestore rules and backend API endpoints.
3. **Inactivity PIN Lock Evaluation:**
   - A handheld tablet left unattended on a counter or table poses a physical security risk.
   - We formally specify that a **Local 4-Digit Inactivity PIN is strictly an on-device UI lock**. It does **not** replace or bypass Firebase ID token authentication.

---

## 2. Token Lifecycle & Verification Audit

### 2.1 Firebase ID Token Handling & Expiry
- **Token Validity:** Firebase Auth ID tokens have an expiration of **1 hour (3600 seconds)**.
- **Client Refresh:** The native Android Firebase Auth SDK automatically handles silent token refresh via long-lived refresh tokens in the background.
- **Network Dispatch:** The Android `WaiterApiClient` uses an `OkHttp` interceptor to attach `Authorization: Bearer <token>` on every API call. If a call returns `401 TOKEN_EXPIRED`, the interceptor forces `getIdToken(true)` and transparently retries the request once.

---

### 2.2 Disabled Employee Immediate Lockout
- **Scenario:** A manager fires or suspends a waiter mid-shift and sets their status to `inactive`.
- **Backend Behavior (`api/_lib/authMiddleware.ts#L354-L357`):**
  ```typescript
  const dbStatus = normalizeStringField(userDoc?.status)?.toLowerCase() ?? null;
  if (dbStatus && DEFAULT_INACTIVE_STATUSES.has(dbStatus)) {
    throw new AuthError(403, 'USER_INACTIVE', 'User account is inactive or suspended.');
  }
  ```
  - `DEFAULT_INACTIVE_STATUSES` contains `'inactive', 'disabled', 'suspended', 'revoked', 'deleted'`.
  - The API immediately rejects the request with HTTP `403 USER_INACTIVE`.
- **Firestore Security Rules Behavior (`firestore.rules#L50-L60`):**
  ```javascript
  exists(/databases/$(database)/documents/employees/$(request.auth.uid)) &&
  get(/databases/$(database)/documents/employees/$(request.auth.uid)).data.status == 'active'
  ```
  - Immediate denial of all client-side Firestore reads and writes.

---

## 3. Inactivity PIN Lock: Architectural Specification

To protect shared tablets carried by servers on the restaurant floor, a 3-minute inactivity timer will be implemented with strict cryptographic and architectural boundaries:

```
┌────────────────────────────────────────────────────────┐
│             ANDROID HANDHELD DEVICE SECURITY           │
├────────────────────────────────────────────────────────┤
│                                                        │
│  ┌────────────────────────┐  ┌──────────────────────┐  │
│  │   LOCAL PIN SAFEGUARD  │  │   FIREBASE AUTH SDK  │  │
│  │   (UI Layer Only)      │  │   (Network Layer)    │  │
│  ├────────────────────────┤  ├──────────────────────┤  │
│  │ • 3-Min Inactivity Lock│  │ • Cryptographic JWT  │  │
│  │ • 4-Digit Staff PIN    │  │ • Bearer Token Auth  │  │
│  │ • KeyStore Salted Hash │  │ • Role/Tenant Claims │  │
│  │ • Fast Server Switch   │  │ • 1-Hour Auto Refresh│  │
│  └────────────────────────┘  └──────────────────────┘  │
│              │                          │              │
│              ▼                          ▼              │
│     [Unlocks UI Screen]        [Authorizes API & DB]   │
└────────────────────────────────────────────────────────┘
```

### Architectural Rules for the Inactivity PIN:
1. **Never a Substitute for Firebase Auth:** The PIN is never transmitted over the network and never used to authenticate serverless endpoints. All API calls carry the cryptographically signed Firebase ID token.
2. **Local Salted Hash Storage:** The 4-digit PIN is hashed using PBKDF2/SHA-256 with a device-unique salt and stored in Android `EncryptedSharedPreferences` backed by the hardware **Android KeyStore**.
3. **Lock Trigger:** A global Compose touch interceptor resets a 3-minute countdown on every user tap. If 180 seconds elapse with zero user input, the app transitions to the `PinLockScreen`, obscuring active orders and table data.
4. **Fast Server Switcher:** On a shared tablet assigned to a dining section, entering a colleague's PIN switches the active local server context without requiring a full email/password re-authentication.

---

## 4. Local Credential Storage Security

The native Android app must adhere to strict zero-plaintext storage rules:

| Item | Storage Mechanism | Security Level |
| :--- | :--- | :--- |
| **Active `tenantId` & `branchId`** | `EncryptedSharedPreferences` (AES-256 GCM) | Hardware KeyStore Backed |
| **Local Staff PIN Hash** | `EncryptedSharedPreferences` (PBKDF2 Salted) | Hardware KeyStore Backed |
| **Room Local Database** | SQLite with file-level app sandbox protection | Private app storage |
| **Firebase Auth Refresh Token** | Handled internally by Firebase SDK | Encrypted System Keystore |
| **Raw Passwords** | **NEVER STORED** | Pure transient memory |

---

## 5. Logout & Session Termination

When staff logs out or ends a shift:
1. Active Firestore listeners are torn down to prevent memory leaks and background data consumption.
2. The local encrypted staff profile and session PIN are securely wiped.
3. Pending actions in `pending_waiter_actions` are inspected; if unsynced actions exist, the user is warned.
4. `FirebaseAuth.getInstance().signOut()` is invoked, invalidating all local tokens.
