import crypto from 'crypto';
import { assertServerProjectSafe, resolveOptionalServerProjectId } from './firebaseEnv.js';

/**
 * Lightweight, zero-dependency Firebase Authentication Admin client using standard Google REST API.
 * Bypasses jwks-rsa/jose CJS/ESM incompatibilities in Vercel Serverless Functions.
 * 
 * Supports credentials from:
 * - FIREBASE_SERVICE_ACCOUNT (raw JSON string or base64 encoded)
 * - FIREBASE_CLIENT_EMAIL + FIREBASE_PRIVATE_KEY
 */

interface ServiceAccountCredentials {
  projectId: string;
  clientEmail: string;
  privateKey: string;
}

export interface FirebaseAuthAccountState {
  uid: string;
  disabled: boolean;
  validSinceSec: number | null;
}

interface CachedAccessToken {
  cacheKey: string;
  accessToken: string;
  expiresAtMs: number;
}

let cachedGoogleAccessToken: CachedAccessToken | null = null;

/**
 * Clears the cached OAuth2 access token (intended for isolated unit tests).
 */
export function clearCachedGoogleAccessToken(): void {
  cachedGoogleAccessToken = null;
}

export function getServiceAccountCredentials(): ServiceAccountCredentials | null {
  const configuredProjectId = resolveOptionalServerProjectId(process.env);

  // 1. Parse FIREBASE_SERVICE_ACCOUNT
  if (process.env.FIREBASE_SERVICE_ACCOUNT) {
    try {
      const raw = process.env.FIREBASE_SERVICE_ACCOUNT.trim();
      let parsed: Record<string, string | undefined>;
      if (raw.startsWith('{')) {
        parsed = JSON.parse(raw) as Record<string, string | undefined>;
      } else {
        const decoded = Buffer.from(raw, 'base64').toString('utf-8');
        parsed = JSON.parse(decoded) as Record<string, string | undefined>;
      }

      if (parsed.client_email && parsed.private_key) {
        const resolvedProjectId = parsed.project_id || configuredProjectId;
        if (!resolvedProjectId) {
          throw new Error(
            '[firebaseAdminAuth] Service account credentials lack project_id and neither FIREBASE_PROJECT_ID nor VITE_FIREBASE_PROJECT_ID is configured.'
          );
        }
        assertServerProjectSafe(resolvedProjectId, '', '', process.env);
        return {
          projectId: resolvedProjectId,
          clientEmail: parsed.client_email,
          privateKey: parsed.private_key,
        };
      }
    } catch (err: unknown) {
      const errMsg = err instanceof Error ? err.message : '';
      if (errMsg.includes('[firebaseAdminAuth]') || errMsg.includes('[firebaseEnv]')) {
        throw err;
      }
      console.warn('[firebaseAdminAuth] Could not parse FIREBASE_SERVICE_ACCOUNT:', errMsg);
    }
  }

  // 2. Individual env variables
  if (process.env.FIREBASE_CLIENT_EMAIL && process.env.FIREBASE_PRIVATE_KEY) {
    if (!configuredProjectId) {
      throw new Error(
        '[firebaseAdminAuth] FIREBASE_PROJECT_ID or VITE_FIREBASE_PROJECT_ID must be explicitly configured when using FIREBASE_CLIENT_EMAIL and FIREBASE_PRIVATE_KEY.'
      );
    }
    assertServerProjectSafe(configuredProjectId, '', '', process.env);
    return {
      projectId: configuredProjectId,
      clientEmail: process.env.FIREBASE_CLIENT_EMAIL,
      privateKey: process.env.FIREBASE_PRIVATE_KEY.replace(/\\n/g, '\n'),
    };
  }

  return null;
}

/**
 * Mint (and cache up to expiry - 120s) a Google OAuth2 access token for Google Identity Toolkit.
 */
export async function getGoogleAccessToken(creds: ServiceAccountCredentials): Promise<string> {
  const cacheKey = `${creds.projectId}:${creds.clientEmail}`;
  const nowMs = Date.now();
  if (
    cachedGoogleAccessToken &&
    cachedGoogleAccessToken.cacheKey === cacheKey &&
    nowMs < cachedGoogleAccessToken.expiresAtMs
  ) {
    return cachedGoogleAccessToken.accessToken;
  }

  const now = Math.floor(nowMs / 1000);
  const header = { alg: 'RS256', typ: 'JWT' };
  const claimSet = {
    iss: creds.clientEmail,
    scope: 'https://www.googleapis.com/auth/identitytoolkit https://www.googleapis.com/auth/cloud-platform',
    aud: 'https://oauth2.googleapis.com/token',
    exp: now + 3600,
    iat: now,
  };

  const b64Header = Buffer.from(JSON.stringify(header)).toString('base64url');
  const b64Claim = Buffer.from(JSON.stringify(claimSet)).toString('base64url');
  const unsigned = `${b64Header}.${b64Claim}`;

  const signer = crypto.createSign('RSA-SHA256');
  signer.update(unsigned);
  const signature = signer.sign(creds.privateKey, 'base64url');
  const assertion = `${unsigned}.${signature}`;

  const tokenRes = await fetch('https://oauth2.googleapis.com/token', {
    method: 'POST',
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: `grant_type=urn:ietf:params:oauth:grant-type:jwt-bearer&assertion=${assertion}`,
  });

  const tokenData = await tokenRes.json();
  if (!tokenRes.ok) {
    throw new Error(tokenData.error_description || tokenData.error || 'Failed to authenticate service account with Google OAuth2.');
  }

  const expiresInSec = Number(tokenData.expires_in) || 3600;
  cachedGoogleAccessToken = {
    cacheKey,
    accessToken: String(tokenData.access_token),
    expiresAtMs: Date.now() + Math.max(60, expiresInSec - 120) * 1000,
  };

  return cachedGoogleAccessToken.accessToken;
}

function parseAccountLookupState(data: any): FirebaseAuthAccountState | null {
  if (!data || !Array.isArray(data.users) || data.users.length === 0) {
    return null;
  }
  const u = data.users[0] as Record<string, unknown>;
  const uid = typeof u.localId === 'string' ? u.localId.trim() : '';
  if (!uid) return null;

  const disabled = Boolean(u.disabled);
  const rawValidSince = u.validSince;
  let validSinceSec: number | null = null;
  if (typeof rawValidSince === 'number' && Number.isFinite(rawValidSince)) {
    validSinceSec = Math.floor(rawValidSince);
  } else if (typeof rawValidSince === 'string' && rawValidSince.trim()) {
    const parsed = Number(rawValidSince.trim());
    if (Number.isFinite(parsed)) {
      validSinceSec = Math.floor(parsed);
    }
  }

  return { uid, disabled, validSinceSec };
}

/**
 * Look up live account disabled/revocation state by UID via Google Identity Toolkit REST API.
 */
export async function lookupFirebaseAuthAccountByUid(
  creds: ServiceAccountCredentials,
  uid: string
): Promise<FirebaseAuthAccountState | null> {
  const token = await getGoogleAccessToken(creds);

  const res = await fetch(
    `https://identitytoolkit.googleapis.com/v1/projects/${encodeURIComponent(creds.projectId)}/accounts:lookup`,
    {
      method: 'POST',
      headers: {
        Authorization: `Bearer ${token}`,
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({ localId: [uid] }),
    }
  );

  const data = await res.json();
  if (!res.ok) {
    throw new Error(data?.error?.message || `Identity Toolkit lookup failed with HTTP ${res.status}`);
  }

  return parseAccountLookupState(data);
}

/**
 * Look up live account disabled/revocation state by UID against local Firebase Auth Emulator.
 */
export async function lookupEmulatorAuthAccountByUid(
  emulatorHost: string,
  projectId: string,
  uid: string
): Promise<FirebaseAuthAccountState | null> {
  const cleanHost = emulatorHost.replace(/^https?:\/\//i, '').replace(/\/+$/, '');
  const res = await fetch(
    `http://${cleanHost}/identitytoolkit.googleapis.com/v1/projects/${encodeURIComponent(projectId)}/accounts:lookup`,
    {
      method: 'POST',
      headers: {
        Authorization: 'Bearer owner',
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({ localId: [uid] }),
    }
  );

  const data = await res.json();
  if (!res.ok) {
    throw new Error(data?.error?.message || `Auth emulator lookup failed with HTTP ${res.status}`);
  }

  return parseAccountLookupState(data);
}

/**
 * Create user in Firebase Authentication
 */
export async function createFirebaseAuthUser(
  creds: ServiceAccountCredentials, 
  user: { email: string; password?: string; displayName?: string }
): Promise<{ uid: string; email: string; displayName?: string }> {
  const token = await getGoogleAccessToken(creds);

  const res = await fetch(`https://identitytoolkit.googleapis.com/v1/projects/${creds.projectId}/accounts`, {
    method: 'POST',
    headers: {
      'Authorization': `Bearer ${token}`,
      'Content-Type': 'application/json',
    },
    body: JSON.stringify({
      email: user.email,
      password: user.password,
      displayName: user.displayName,
      emailVerified: true,
    }),
  });

  const data = await res.json();
  if (!res.ok) {
    // If email already exists, look up user
    if (data.error?.message?.includes('EMAIL_EXISTS')) {
      const lookup = await lookupFirebaseAuthUser(creds, user.email);
      if (lookup) {
        // Update user
        if (user.password || user.displayName) {
          await updateFirebaseAuthUser(creds, lookup.uid, {
            password: user.password,
            displayName: user.displayName,
          });
        }
        return lookup;
      }
    }
    throw new Error(data.error?.message || 'Failed to create user in Firebase Authentication.');
  }

  return {
    uid: data.localId,
    email: data.email || user.email,
    displayName: data.displayName || user.displayName,
  };
}

/**
 * Look up user in Firebase Authentication
 */
export async function lookupFirebaseAuthUser(
  creds: ServiceAccountCredentials, 
  email: string
): Promise<{ uid: string; email: string; customAttributes?: Record<string, unknown> } | null> {
  const token = await getGoogleAccessToken(creds);

  const res = await fetch(`https://identitytoolkit.googleapis.com/v1/projects/${creds.projectId}/accounts:lookup`, {
    method: 'POST',
    headers: {
      'Authorization': `Bearer ${token}`,
      'Content-Type': 'application/json',
    },
    body: JSON.stringify({
      email: [email],
    }),
  });

  const data = await res.json();
  if (!res.ok || !data.users || data.users.length === 0) {
    return null;
  }

  const u = data.users[0];
  let customAttributes = {};
  if (u.customAttributes) {
    try {
      customAttributes = JSON.parse(u.customAttributes);
    } catch {
      // ignore
    }
  }

  return {
    uid: u.localId,
    email: u.email,
    customAttributes,
  };
}

/**
 * Update user in Firebase Authentication
 */
export async function updateFirebaseAuthUser(
  creds: ServiceAccountCredentials,
  uid: string,
  updates: { password?: string; displayName?: string }
): Promise<void> {
  const token = await getGoogleAccessToken(creds);

  const res = await fetch(`https://identitytoolkit.googleapis.com/v1/projects/${creds.projectId}/accounts:update`, {
    method: 'POST',
    headers: {
      'Authorization': `Bearer ${token}`,
      'Content-Type': 'application/json',
    },
    body: JSON.stringify({
      localId: uid,
      password: updates.password,
      displayName: updates.displayName,
    }),
  });

  if (!res.ok) {
    const data = await res.json();
    throw new Error(data.error?.message || 'Failed to update Firebase Authentication user.');
  }
}

/**
 * Set custom claims (roles, super_admin, etc.) on a user in Firebase Authentication
 */
export async function setFirebaseAuthCustomClaims(
  creds: ServiceAccountCredentials,
  uid: string,
  claims: Record<string, unknown>
): Promise<void> {
  const token = await getGoogleAccessToken(creds);

  const res = await fetch(`https://identitytoolkit.googleapis.com/v1/projects/${creds.projectId}/accounts:update`, {
    method: 'POST',
    headers: {
      'Authorization': `Bearer ${token}`,
      'Content-Type': 'application/json',
    },
    body: JSON.stringify({
      localId: uid,
      customAttributes: JSON.stringify(claims),
    }),
  });

  if (!res.ok) {
    const data = await res.json();
    throw new Error(data.error?.message || 'Failed to assign custom claims to user.');
  }
}

/**
 * Generate password reset link via Google Identity Toolkit REST API
 */
export async function generateFirebaseAuthResetLink(
  creds: ServiceAccountCredentials,
  email: string,
  continueUrl?: string
): Promise<{ oobCode: string; oobLink: string }> {
  const token = await getGoogleAccessToken(creds);

  const payload: Record<string, unknown> = {
    requestType: 'PASSWORD_RESET',
    email,
    returnOobLink: true,
  };
  if (continueUrl) {
    payload.continueUrl = continueUrl;
  }

  let res = await fetch(
    `https://identitytoolkit.googleapis.com/v1/projects/${creds.projectId}/accounts:sendOobCode`,
    {
      method: 'POST',
      headers: {
        'Authorization': `Bearer ${token}`,
        'Content-Type': 'application/json',
      },
      body: JSON.stringify(payload),
    }
  );

  let data = await res.json();

  // If failed due to continueUrl domain whitelist restrictions, retry without continueUrl
  if (!res.ok && continueUrl && (
    data.error?.message?.includes('UNAUTHORIZED_DOMAIN') ||
    data.error?.message?.includes('INVALID_CONTINUE_URI') ||
    data.error?.message?.includes('DOMAIN')
  )) {
    delete payload.continueUrl;
    res = await fetch(
      `https://identitytoolkit.googleapis.com/v1/projects/${creds.projectId}/accounts:sendOobCode`,
      {
        method: 'POST',
        headers: {
          'Authorization': `Bearer ${token}`,
          'Content-Type': 'application/json',
        },
        body: JSON.stringify(payload),
      }
    );
    data = await res.json();
  }

  if (!res.ok) {
    const err = new Error(data.error?.message || 'Failed to generate password reset link.');
    (err as unknown as Record<string, unknown>).code = data.error?.message;
    throw err;
  }

  return {
    oobCode: data.oobCode,
    oobLink: data.oobLink,
  };
}
