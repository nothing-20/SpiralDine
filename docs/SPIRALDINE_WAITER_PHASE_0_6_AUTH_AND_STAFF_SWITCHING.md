# SPIRALDINE WAITER — PHASE 0.6: SHARED TABLET AUTHENTICATION & STAFF IDENTITY
## Cryptographic Identity Verification, Shared Handheld Risks & Authoritative Staff Switching

- **Project:** SpiralDine Multi-Tenant Restaurant SaaS Platform
- **Component:** Native Android Waiter Module (`:waiter`)
- **Scope:** Firebase Authentication, shared-device identity, local PIN evaluation, staff switching, account deactivation
- **Audit Date:** November 2026
- **Status:** Phase 0.6 Architectural Verification Complete — Implementation Gate Closed

---

## 1. Executive Summary & Core Verdict

This audit resolves the architectural question of **shared tablet authentication and fast staff switching via local 4-digit PINs**.

### Authoritative Architecture Ruling:
> [!IMPORTANT]
> **NO LOCAL-ONLY PIN IDENTITY SWITCHING:**
> In the absence of a server-side PIN authentication endpoint that issues individual cryptographically signed Firebase tokens, **local PIN-based staff switching is strictly prohibited for identity assignment**. 
> 
> The local 4-digit PIN will function solely as an **on-device screen lock** for the *currently authenticated Firebase staff user*. To switch active server attribution, the device must perform an authentic Firebase Authentication sign-in.

---

## 2. Inconsistency Analysis: Local PIN vs Backend Identity

We conducted a line-by-line inspection of how the backend identifies the acting staff member:

### 2.1 Backend Staff Attribution
- **Verified Source File:** `api/orders/create.ts#L137-L177` and `L731-L736`
  ```typescript
  // api/orders/create.ts#L137-L144
  let isStaffCaller = false;
  let serverStaffAttribution: {
    staffId: string;
    staffRole: string;
    staffName: string;
  } | null = null;

  if (!authUser.isAnonymous) {
    const userDocRef = adminDb.collection('users').doc(authUser.uid);
    ...
    if (isTenantStaff && isUserActive && AUTHORIZED_STAFF_ROLES.has(normalizedUserRole)) {
      isStaffCaller = true;
      serverStaffAttribution = {
        staffId: authUser.uid,
        staffRole: normalizedUserRole,
        staffName: String(userData.name || userData.displayName || authUser.email || 'Staff Member'),
      };
    }
  }

  // api/orders/create.ts#L731-L736
  // Staff attribution derived exclusively from server-side verified token/user doc
  createdByStaffId: serverStaffAttribution?.staffId || undefined,
  createdByStaffRole: serverStaffAttribution?.staffRole || undefined,
  createdByStaffName: serverStaffAttribution?.staffName || undefined,
  waiterId: serverStaffAttribution?.staffRole === 'waiter' ? serverStaffAttribution.staffId : undefined,
  waiterName: serverStaffAttribution?.staffRole === 'waiter' ? serverStaffAttribution.staffName : undefined,
  ```

### 2.2 The Threat of Local PIN Switching
If an Android app allowed Waiter B (UID `uid_waiter_b`) to enter a 4-digit PIN while the tablet was signed into Firebase Auth as Waiter A (UID `uid_waiter_a`):
1. **Server Attribution Desync:** The HTTP request transmits User A's Bearer token. The backend verifies User A's JWT, ignores any client-supplied `waiterId: "uid_waiter_b"`, and records `waiterId = uid_waiter_a` on the order document.
2. **Account Revocation Evasion:** If Waiter B was terminated or suspended by management (`status: 'inactive'`), entering their local PIN on Waiter A's tablet would allow Waiter B to create orders and mutate tables under Waiter A's active credentials, completely bypassing Firebase account revocation.
3. **Audit Trail Corruption:** Kitchen tickets, KOTs, and order audit logs would record User A as the actor, preventing restaurant management from auditing mistakes or theft.

---

## 3. Authoritative Employee Status & Deactivation Pipeline

### 3.1 Dual-Collection Discrepancy & Resolution
- **Source Inspection:**
  - `api/_lib/authMiddleware.ts#L207-L212`: Queries `/users/{uid}`.
  - `firestore.rules#L54-L60`: Queries `/employees/{uid}`.
  - `src/shared/services/roleResolver.ts#L261-L300`: Syncs `/employees` to `/users/{uid}`.
- **Fail-Closed Revocation Policy:**
  When a staff member is suspended or terminated in the management dashboard:
  1. The system must update `/employees/{employeeId}` (`status: 'inactive'`).
  2. The system must update `/users/{uid}` (`status: 'inactive'`).
  3. The system must invoke Firebase Admin `revokeRefreshTokens(uid)`.
  4. Backend middleware (`api/_lib/authMiddleware.ts#L470`) enforces `{ checkRevoked: true, loadUserProfile: true }`:
     - Token revocation check throws `401 TOKEN_REVOKED`.
     - Database status check throws `403 USER_INACTIVE`.
  5. In the native Android app, the `OkHttp` interceptor catches `401 TOKEN_REVOKED` or `403 USER_INACTIVE`, immediately purges local credentials, clears cached orders, and routes the user to `StaffLoginScreen`.

---

## 4. Definitive Shared-Tablet Architecture for Phase 1

```
┌─────────────────────────────────────────────────────────────┐
│                 SHARED TABLET WORKFLOW RULES                │
├─────────────────────────────────────────────────────────────┤
│ 1. Dedicated Tablet Sign-In                                 │
│    • Individual staff member signs in using email & pass.   │
│    • Firebase Auth issues cryptographically signed JWT.     │
│                                                             │
│ 2. Screen Lock vs Identity Switch                           │
│    • Inactivity PIN (3 mins) locks screen for SAME user.    │
│    • Entering the correct 4-digit PIN resumes session.      │
│    • Entering wrong PIN 3 times triggers full logout.       │
│                                                             │
│ 3. Changing Waiters on the Same Tablet                      │
│    • Waiter A taps "Switch Server / Clock Out".             │
│    • App checks that local action queue is empty (0 unsynced)│
│    • App invokes FirebaseAuth.signOut().                    │
│    • Waiter B signs in with their genuine credentials.      │
│                                                             │
│ 4. Future Roadmap for Fast PIN Login (Phase 2+)             │
│    • Requires new backend: POST /api/auth/staff-pin-login   │
│    • Server verifies hash and issues Firebase Custom Token. │
│    • Excluded from MVP (P0/P1).                             │
└─────────────────────────────────────────────────────────────┘
```

---

## 5. Security Invariants & Audit Checklist

- [x] Backend derives acting staff identity **exclusively** from server-verified Firebase ID tokens.
- [x] Client-side local PIN switching between distinct staff members is **strictly blocked**.
- [x] Local PIN operates solely as a UI screen guard for the active authenticated user.
- [x] Disabled employee status (`inactive`/`suspended`) immediately rejects backend API requests with HTTP 403.
- [x] Android interceptor wipes local session and unbinds cache upon receiving `USER_INACTIVE`.
