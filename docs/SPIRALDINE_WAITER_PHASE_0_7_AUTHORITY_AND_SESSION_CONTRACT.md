# SPIRALDINE WAITER — PHASE 0.7
# AUTHORITATIVE EMPLOYEE IDENTITY & SESSION LIFECYCLE CONTRACT

**Project:** SpiralDine Multi-Tenant Restaurant SaaS Platform  
**Component:** Native Android Waiter Module (`:waiter`)  
**Package:** `com.spiraldine.waiter`  
**Reference Document:** `docs/SPIRALDINE_WAITER_PHASE_0_7_AUTHORITY_AND_SESSION_CONTRACT.md`  
**Audit Date:** 2026-11-19  
**Status:** COMPLETE & AUTHORITATIVE

---

## 1. EXECUTIVE SUMMARY

A deep inspection of employee authentication, role resolution, and session management was conducted across:
- [api/_lib/authMiddleware.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/authMiddleware.ts)
- [api/orders/create.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/orders/create.ts)
- [firestore.rules](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/firestore.rules)
- [src/shared/services/roleResolver.ts](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/src/shared/services/roleResolver.ts)

### Core Findings:
1. **Authoritative Employee Document:** The backend exclusively queries `/users/{uid}`. Subcollection `/restaurants/{tenantId}/employees/{empId}` is used for web UI display only.
2. **Canonical Staff Roles:** The backend recognizes `'owner'`, `'restaurant_owner'`, `'admin'`, `'manager'`, `'cashier'`, `'waiter'`, `'chef'`, `'kitchen_staff'`, and `'super_admin'`. **The role `'captain'` does NOT exist in backend authorization and is REJECTED by `/api/orders/create`.** The Android Waiter App must exclusively target canonical role `'waiter'`.
3. **Session Enforcement:** Backend ID token verification uses direct Google public certificate validation (`verifyFirebaseIdTokenDirect`), meaning token revocation is NOT checked via RPC. Suspended users are only blocked when endpoints explicitly load `/users/{uid}` (`loadUserProfile: true` or manual `adminDb.collection('users').doc(uid).get()`).
4. **Shared-Device Staff Switching:** A local 4-digit PIN CANNOT safely change employee identity without server-side verification. The PIN is authorized solely as an **idle screen lock** for the active authenticated session.

---

## 2. SOURCE-CODE AUDIT & 10 CRITICAL QUESTIONS (AUDIT C)

### 2.1 Which document is authoritative for employee status?
- **Source Reference:** [api/_lib/authMiddleware.ts#L205-L212](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/authMiddleware.ts#L205-L212), [api/orders/create.ts#L147-L150](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/orders/create.ts#L147-L150)
- **Finding:** Backend code exclusively loads:
  ```typescript
  getAdminDb().collection('users').doc(uid).get()
  ```
  `/restaurants/{tenantId}/employees/{empId}` is **NEVER** queried by backend authorization middleware or order creation.
- **Verdict:** `/users/{uid}` is the sole authoritative document for staff identity, active status, role, and tenant membership.

### 2.2 What happens when `/users/{uid}` and `/employees/{empId}` disagree?
- **Finding:** If an administrator disables an employee in `/restaurants/{tenantId}/employees/{empId}` but fails to update `/users/{uid}`, backend APIs (`api/orders/create.ts`) will **STILL ACCEPT** orders from that employee!
- **Implication:** Administrative staff deactivation in the web UI must update BOTH collections, or the backend must be updated to query `/users/{uid}` exclusively. For the Android app, it must bind its identity solely to `/users/{uid}`.

### 2.3 What happens when one document is missing?
- If `/users/{uid}` is missing: `authMiddleware.ts` throws `401 INVALID_TOKEN` or falls back to token claims. `api/orders/create.ts#L148` treats the caller as a non-staff diner (`isStaffCaller = false`).
- If `/employees/{empId}` is missing: Backend operations continue normally with zero degradation.

### 2.4 Does every sensitive API check current employee status?
- **Source Reference:** [api/orders/create.ts#L160-L165](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/orders/create.ts#L160-L165)
- **Finding:** `api/orders/create.ts` explicitly fetches `/users/{uid}` and verifies:
  ```typescript
  const isUserActive = !userData.status || !['inactive', 'disabled', 'suspended', 'revoked', 'deleted'].includes(String(userData.status).toLowerCase());
  ```
  However, endpoints that rely on `verifyRequestAuth` with default options (`loadUserProfile: false`) **DO NOT** check the database and trust the unexpired JWT.
- **Verdict:** VERIFIED WITH LIMITATIONS.

### 2.5 Is Firebase Admin `verifyIdToken` used?
- **Source Reference:** [api/_lib/authMiddleware.ts#L80-L200](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/authMiddleware.ts#L80-L200)
- **Finding:** No standard Firebase Admin SDK RPC is made. The backend uses `verifyFirebaseIdTokenDirect`, fetching Google's public x509 certs and verifying the RSA-SHA256 signature locally with `node:crypto`.
- **Reason:** Minimizes latency and bypasses Firebase Admin SDK cold starts on Vercel serverless functions.

### 2.6 Is revoked-token checking enabled?
- **Source Reference:** [api/_lib/authMiddleware.ts#L81](file:///c:/Users/Geetha%20Krishna/OneDrive/Desktop/Project%20Saas%20for%20all/api/_lib/authMiddleware.ts#L81)
- **Finding:** The signature is `verifyFirebaseIdTokenDirect(token: string, _checkRevoked = false)`. Notice the leading underscore on `_checkRevoked`. Because cryptographic public key verification is purely local, token revocation cannot be checked without an outbound network call to Firebase Auth.
- **Verdict:** Revocation checking is **NOT ENABLED** in token verification.

### 2.7 Does account deactivation revoke refresh tokens?
- **Finding:** Deactivation workflows in `staffService.ts` update Firestore documents. They **DO NOT** invoke `admin.auth().revokeRefreshTokens(uid)`.
- **Implication:** When an employee is deactivated, their current 1-hour ID token remains valid until expiry unless the server endpoint explicitly loads `/users/{uid}`.

### 2.8 What happens if token revocation fails?
- The client continues to hold a cryptographically valid JWT until its expiration timestamp (`exp`).

### 2.9 Can Firestore listeners continue to expose cached information after account suspension?
- **Finding:** **YES**. Firestore real-time listeners (`onSnapshot`) establish a persistent WebSocket/gRPC stream. If a user is deactivated in Firestore, the existing stream continues to deliver updates until the token refreshes or the security rules reject the next read. Furthermore, Room local database caches remain on the device until wiped.

### 2.10 Does the Android application clear its local authenticated session safely?
- **Architecture Specification:** The Android Waiter App must implement an explicit `SessionManager`:
  1. On HTTP 401, HTTP 403 `USER_INACTIVE`, or explicit sign-out:
  2. Invoke `FirebaseAuth.getInstance().signOut()`.
  3. Execute `appDatabase.clearAllTables()` on a background thread.
  4. Purge encrypted DataStore / SharedPreferences.
  5. Cancel all active CoroutineScopes and WorkManager jobs.
  6. Direct user to the Login screen with an immutable backstack (`Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK`).

---

## 3. CANONICAL STAFF ROLES CONFIRMATION

| Role in Codebase | Source Reference | Recognized by Backend APIs? | Allowed to Create Waiter Orders? | MVP Action |
| :--- | :--- | :--- | :--- | :--- |
| **`waiter`** | `api/orders/create.ts#L86` | ✅ YES (`AUTHORIZED_STAFF_ROLES`) | ✅ YES | **CANONICAL TARGET ROLE** |
| **`cashier`** | `api/orders/create.ts#L85` | ✅ YES (`AUTHORIZED_STAFF_ROLES`) | ✅ YES | Supported |
| **`manager`** | `api/orders/create.ts#L84` | ✅ YES (`AUTHORIZED_STAFF_ROLES`) | ✅ YES | Supported |
| **`admin`** | `api/orders/create.ts#L83` | ✅ YES (`AUTHORIZED_STAFF_ROLES`) | ✅ YES | Supported |
| **`owner`** / `restaurant_owner` | `api/orders/create.ts#L81` | ✅ YES (`AUTHORIZED_STAFF_ROLES`) | ✅ YES | Supported |
| **`captain`** | `src/shared/services/roleResolver.ts` | ❌ **NO** (Missing from `api/orders/create.ts`) | ❌ **REJECTED AS NON-STAFF** | **EXCLUDED / DO NOT USE** |
| **`guest`** / `customer` | Various | N/A | ❌ Non-staff | Blocked from Waiter App |

> [!CRITICAL]
> **Role `captain` is strictly prohibited in the Android Waiter App.**
> If an employee is assigned `captain` in Firestore, `/api/orders/create` evaluates `AUTHORIZED_STAFF_ROLES.has('captain') === false`. The server treats the request as a diner order and rejects staff walk-ins with HTTP 403. All floor staff using the Android app must have `role: 'waiter'`.

---

## 4. SHARED TABLET ARCHITECTURE & LOCAL PIN SPECIFICATION

### Architectural Policy:
- In restaurant environments, multiple waiters frequently share a physical Android tablet.
- **Security Vulnerability of Fast PIN Switching:** Storing 4-digit PINs locally or in Firestore and switching `activeStaffId` in memory without Firebase Authentication produces an unverified identity. When the tablet sends an order to `/api/orders/create`, the `Authorization: Bearer <token>` belongs to Waiter A, while the payload claims `waiterId: Waiter B`. This creates audit log falsification and bypasses security rules.

### Authorized Native Solution:
1. **Device-Level Authentication:**
   - Every staff member logs in using their own email/phone and password or individual staff credentials via Firebase Authentication.
2. **Inactivity Screen Lock (4-Digit PIN):**
   - The 4-digit PIN is strictly a **Screen Lock** for the currently authenticated employee.
   - When the tablet is idle for 60 seconds, Compose displays a PIN lock overlay.
   - Entering the correct PIN dismisses the overlay for the **SAME** authenticated user.
   - To switch to a different waiter, the user taps **"Switch Account"**, which triggers a complete Firebase sign-out and requires the new waiter to log in.
