# SPIRALDINE WAITER — PHASE 1.4: FINAL BACKEND AUTHORIZATION & MIDDLEWARE SPECIFICATION

**Target Module:** `:waiter` (`com.spiraldine.waiter`)  
**Backend Scope:** Vercel Serverless Functions (`api/waiter/*`), Authentication Middleware (`api/_lib/authMiddleware.ts`)  
**Status:** Architecture Specification (No Code Modifications in this Phase)  

---

## 1. FORENSIC VERIFICATION OF ACTUAL AUTHENTICATION MIDDLEWARE

A rigorous inspection of [api/_lib/authMiddleware.ts](file:///api/_lib/authMiddleware.ts) was conducted against the repository codebase:

### 1.1 Verified Implementation Facts
1. **Unused `_checkRevoked` in Direct Verification:** In [authMiddleware.ts#L98-L101](file:///api/_lib/authMiddleware.ts#L98-L101), `verifyFirebaseIdTokenDirect(token, _checkRevoked = false)` parses and cryptographically verifies the token using Google public certificates. The `_checkRevoked` parameter is **completely ignored**. It never contacts Firebase Auth Admin's revocation RPC (`admin.auth().verifyIdToken(token, true)`).
2. **Stateless JWT 60-Minute Window:** A Firebase Auth ID token remains cryptographically valid for up to 3600 seconds. If an employee is disabled in Firebase Auth or the admin web dashboard, their token continues to pass `verifyFirebaseIdTokenDirect()` until expiration.
3. **Live Profile Loading via Firestore Admin:** In [authMiddleware.ts#L338-L358](file:///api/_lib/authMiddleware.ts#L338-L358), setting `loadUserProfile: true` forces a real-time Firestore Admin document read of `/users/{uid}`. This layer checks:
   `DEFAULT_INACTIVE_STATUSES = new Set(['inactive', 'disabled', 'suspended', 'revoked', 'deleted'])`
   If the document status matches any of these, it throws HTTP 403 `USER_INACTIVE`.
4. **Zero-Trust Rule on Request Body:** In existing APIs (e.g. [api/orders/create.ts](file:///api/orders/create.ts)), request bodies frequently include `tenantId`, `branchId`, or `waiterId`. Unless validated against `ctx.tenantId` and `ctx.branchId`, an attacker could spoof another branch.

---

## 2. FINAL WAITER AUTHORIZATION SPECIFICATION: `requireActiveWaiterContext()`

### 2.1 TypeScript Interfaces
```typescript
import type { VercelRequest } from '@vercel/node';
import type { DecodedIdToken } from 'firebase-admin/auth';
import type { VerifiedAuthContext, AuthDependencies } from './authMiddleware.js';

export interface VerifiedWaiterContext extends VerifiedAuthContext {
  readonly waiterUid: string;
  readonly waiterEmail: string | null;
  readonly waiterDisplayName: string;
  readonly canonicalRole: 'waiter' | 'captain' | 'manager' | 'owner' | 'super_admin';
  readonly tenantId: string;
  readonly authorizedBranchId: string;
  readonly isMultiBranch: boolean;
  readonly assignedBranchIds: string[];
}

export interface WaiterAuthOptions {
  readonly allowedRoles?: Array<'waiter' | 'captain' | 'manager' | 'owner' | 'super_admin'>;
  readonly allowManagerBranchOverride?: boolean;
}
```

### 2.2 Authorization Decision Flowchart

```mermaid
flowchart TD
    Start["Incoming Request to /api/waiter/*"] --> ExtractToken["Extract Authorization: Bearer <token>"]
    ExtractToken --> VerifySig["Cryptographic RS256 Verification<br/>(Google Public Certs: aud, iss, exp)"]
    VerifySig -->|Invalid / Expired| Err401["401 Unauthorized (INVALID_TOKEN / TOKEN_EXPIRED)"]
    VerifySig -->|Valid Signature| LoadProfile["Fetch /users/{uid} via Admin Firestore SDK<br/>(FAIL-CLOSED)"]
    
    LoadProfile -->|Doc Missing / Read Error| Err403NotFound["403 Forbidden (USER_NOT_FOUND / AUTH_CONFIG_ERROR)"]
    LoadProfile -->|Doc Exists| CheckStatus{"User Status == 'active'?"}
    
    CheckStatus -->|inactive, disabled, suspended, revoked, deleted| Err403Inactive["403 Forbidden (USER_INACTIVE)"]
    CheckStatus -->|active| CheckRole{"Canonical Role in<br/>[waiter, captain, manager, owner, super_admin]?"}
    
    CheckRole -->|No (cashier, kitchen, customer)| Err403Role["403 Forbidden (INSUFFICIENT_ROLE)"]
    CheckRole -->|Yes| CheckTenant{"Profile tenantId == Target tenantId?"}
    
    CheckTenant -->|Mismatch (Cross-Tenant)| Err403Tenant["403 Forbidden (TENANT_ACCESS_DENIED)"]
    CheckTenant -->|Match| CheckBranch{"Branch Authorized?<br/>(targetBranch == profile.branchId OR in assignedBranchIds OR Owner)"}
    
    CheckBranch -->|Unauthorized Branch| Err403Branch["403 Forbidden (BRANCH_ACCESS_DENIED)"]
    CheckBranch -->|Authorized| GrantAccess["200 OK: Attach VerifiedWaiterContext to Handler"]
```

---

## 3. ROLE-TO-OPERATION AUTHORIZATION MATRIX

| Operation | Canonical Waiter (`waiter`) | Lead Captain (`captain`) | Floor Manager (`manager`) | Restaurant Owner (`owner`) |
| :--- | :--- | :--- | :--- | :--- |
| **`GET /api/waiter/tables`** (Read Floor Plan) | **ALLOWED** (Assigned branch) | **ALLOWED** (Assigned branch) | **ALLOWED** (All tenant branches) | **ALLOWED** (All branches) |
| **`GET /api/waiter/tables/{id}`** (Details/PII) | **ALLOWED** (Assigned branch) | **ALLOWED** (Assigned branch) | **ALLOWED** (All tenant branches) | **ALLOWED** (All branches) |
| **`POST /api/waiter/tables/claim`** | **ALLOWED** (Unclaimed only) | **ALLOWED** | **ALLOWED** | **ALLOWED** |
| **`POST /api/waiter/tables/release`** | **ALLOWED** (Own tables only) | **ALLOWED** (Any table) | **ALLOWED** (Any table) | **ALLOWED** (Any table) |
| **`POST /api/waiter/tables/transfer`** | **ALLOWED** (Own tables) | **ALLOWED** | **ALLOWED** | **ALLOWED** |
| **`POST /api/waiter/tables/occupy`** | **ALLOWED** (Assigned branch) | **ALLOWED** | **ALLOWED** | **ALLOWED** |
| **`POST /api/waiter/tables/cleaning`** | **ALLOWED** (Paid orders only)| **ALLOWED** | **ALLOWED** | **ALLOWED** |
| **`POST /api/waiter/tables/available`** | **ALLOWED** | **ALLOWED** | **ALLOWED** | **ALLOWED** |
| **`POST /api/waiter/tables/assign`** | **DENIED** (403) | **ALLOWED** | **ALLOWED** | **ALLOWED** |
| **`POST /api/waiter/tables/unassign`** | **DENIED** (403) | **ALLOWED** | **ALLOWED** | **ALLOWED** |

---

## 4. BRANCH MEMBERSHIP RESOLUTION LOGIC

### 4.1 Single-Branch vs. Multi-Branch Evaluation Example
```typescript
function resolveBranchAuthorization(
  userDoc: Record<string, unknown>,
  targetBranchId: string,
  canonicalRole: string,
  isSuperAdmin: boolean
): { isAuthorized: boolean; assignedBranches: string[] } {
  // 1. Super Admin and Franchise Owners bypass branch restrictions
  if (isSuperAdmin || canonicalRole === 'owner' || canonicalRole === 'admin') {
    return { isAuthorized: true, assignedBranches: ['*'] };
  }

  // 2. Extract singular branchId
  const primaryBranch = (userDoc.branchId as string)?.trim() ?? '';
  
  // 3. Extract array assignments
  const rawList = (userDoc.assignedBranchIds as unknown[]) 
    ?? (userDoc.branchIds as unknown[]) 
    ?? [];
  const assignedList = rawList
    .map(b => String(b).trim())
    .filter(b => b.length > 0);

  if (primaryBranch && !assignedList.includes(primaryBranch)) {
    assignedList.push(primaryBranch);
  }

  // 4. Check universal access designation
  if (primaryBranch.toLowerCase() === 'all' || assignedList.some(b => b.toLowerCase() === 'all')) {
    return { isAuthorized: true, assignedBranches: assignedList };
  }

  // 5. Check exact branch match (case-insensitive)
  const cleanTarget = targetBranchId.trim().toLowerCase();
  const hasMatch = assignedList.some(b => b.toLowerCase() === cleanTarget);

  return { isAuthorized: hasMatch, assignedBranches: assignedList };
}
```

---

## 5. ERROR RESPONSE CONTRACT

All authorization failures emit standardized, machine-readable JSON:

```json
{
  "error": "Staff account is suspended by administrator.",
  "code": "USER_INACTIVE",
  "statusCode": 403,
  "timestamp": 1732002100000
}
```

| HTTP Status | Error Code | Trigger Condition |
| :--- | :--- | :--- |
| `401` | `MISSING_AUTH_HEADER` | Request omitted `Authorization: Bearer <token>`. |
| `401` | `INVALID_TOKEN` | Token signature failed verification or malformed JWT. |
| `401` | `TOKEN_EXPIRED` | Token timestamp exceeds 3600-second expiration. |
| `403` | `USER_NOT_FOUND` | Profile document does not exist in `/users/{uid}`. |
| `403` | `USER_INACTIVE` | Profile status is `inactive`, `disabled`, `suspended`, `revoked`, or `deleted`. |
| `403` | `INSUFFICIENT_ROLE` | Profile role is not `waiter`, `captain`, `manager`, or `owner`. |
| `403` | `TENANT_ACCESS_DENIED` | Caller's `tenantId` does not match the requested restaurant. |
| `403` | `BRANCH_ACCESS_DENIED` | Caller is not assigned to the requested branch. |

---

## 6. SECURITY TEST CASES (SPECIFICATION)

The following automated test cases will be implemented when creating the helper:

1. **`test_valid_waiter_single_branch_authorized`**: Waiter with `branchId: 'b1'` accessing `b1` -> Returns `200 OK`.
2. **`test_waiter_cross_branch_rejected`**: Waiter with `branchId: 'b1'` accessing `b2` -> Returns `403 BRANCH_ACCESS_DENIED`.
3. **`test_multi_branch_waiter_authorized`**: Waiter with `assignedBranchIds: ['b1', 'b2']` accessing `b2` -> Returns `200 OK`.
4. **`test_deactivated_waiter_rejected`**: Valid JWT but `/users/{uid}.status == 'disabled'` -> Returns `403 USER_INACTIVE`.
5. **`test_missing_profile_fails_closed`**: Valid JWT but document deleted from Firestore -> Returns `403 USER_NOT_FOUND`.
6. **`test_unsupported_role_rejected`**: Valid staff but role is `'cashier'` -> Returns `403 INSUFFICIENT_ROLE`.
7. **`test_owner_multi_branch_override`**: Role `'owner'` accessing branch `b2` (not explicitly listed) -> Returns `200 OK`.
8. **`test_body_spoofing_ignored`**: Body passes `branchId: 'b2'` while URL target is `b1` -> Uses verified target, rejects mismatch.

---

## 7. EXPLICIT AUDIT CLASSIFICATION

- **Verified Existing Implementation:** `verifyFirebaseIdTokenDirect()` ignores `_checkRevoked`; live status checks require `loadUserProfile: true`; existing APIs do not enforce branch boundaries.
- **Proposed Architecture:** `requireActiveWaiterContext()` specification mandating live profile lookup, status checking, canonical role enforcement, and branch array resolution on every Waiter endpoint.
- **Unresolved Questions:** None regarding authorization logic.
- **Security Limitations:** Relies on Firestore Admin SDK read latency (~20ms-50ms per API request) to load the live profile document.
- **Required Implementation Work:** Implement `requireActiveWaiterContext()` inside `api/_lib/authMiddleware.ts` prior to deploying Waiter endpoints.
