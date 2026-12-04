import type { VercelRequest, VercelResponse } from '@vercel/node';
import {
  adminDb,
  constantTimeEqual,
  FirebaseAdminInitError,
} from '../_lib/firebaseAdmin.js';
import {
  AuthError,
  handleAuthError,
  requireAuthenticatedUser,
} from '../_lib/authMiddleware.js';
import { enforceRateLimit } from '../_lib/rateLimiter.js';

const ALLOWED_STAFF_ROLES = new Set([
  'waiter',
  'cashier',
  'kitchen',
  'chef',
  'manager',
  'reception',
  'staff',
]);

function isInvitationExpired(expiresAt: unknown): boolean {
  if (!expiresAt) return false;
  let expireTime: number | null = null;
  if (typeof expiresAt === 'string') {
    expireTime = new Date(expiresAt).getTime();
  } else if (typeof expiresAt === 'number') {
    expireTime = expiresAt;
  } else if (
    typeof expiresAt === 'object' &&
    expiresAt !== null &&
    'toDate' in expiresAt &&
    typeof (expiresAt as { toDate: () => Date }).toDate === 'function'
  ) {
    expireTime = (expiresAt as { toDate: () => Date }).toDate().getTime();
  } else if (
    typeof expiresAt === 'object' &&
    expiresAt !== null &&
    'seconds' in expiresAt &&
    typeof (expiresAt as { seconds: number }).seconds === 'number'
  ) {
    expireTime = (expiresAt as { seconds: number }).seconds * 1000;
  }
  return expireTime !== null && !Number.isNaN(expireTime) && expireTime < Date.now();
}

function normalizeString(val: unknown): string {
  return typeof val === 'string' ? val.trim() : '';
}

function validateInviteTokenOrEmail(
  inviteData: Record<string, unknown>,
  providedToken: string,
  providedEmail?: string
): { valid: boolean; reason?: string; code?: string } {
  const storedToken = normalizeString(inviteData.invitationToken).toLowerCase();
  const cleanProvidedToken = providedToken.trim().toLowerCase();
  const storedEmail = normalizeString(inviteData.email).toLowerCase();
  const cleanProvidedEmail = (providedEmail || '').trim().toLowerCase();

  if (storedToken) {
    if (!cleanProvidedToken || !constantTimeEqual(cleanProvidedToken, storedToken)) {
      return {
        valid: false,
        code: 'INVALID_TOKEN',
        reason: 'This invitation link is invalid. The security token does not match.',
      };
    }
  } else if (!cleanProvidedEmail || !storedEmail || !constantTimeEqual(cleanProvidedEmail, storedEmail)) {
    return {
      valid: false,
      code: 'EMAIL_MISMATCH',
      reason: 'Invitation verification requires matching invitation credentials.',
    };
  }

  if (cleanProvidedEmail && storedEmail && !constantTimeEqual(cleanProvidedEmail, storedEmail)) {
    return {
      valid: false,
      code: 'EMAIL_MISMATCH',
      reason: `The email address (${cleanProvidedEmail}) does not match this invitation record.`,
    };
  }

  return { valid: true };
}

export default async function handler(req: VercelRequest, res: VercelResponse) {
  res.setHeader('Cache-Control', 'no-store');
  res.setHeader('X-Content-Type-Options', 'nosniff');

  if (req.method === 'OPTIONS') {
    return res.status(200).end();
  }

  if (req.method === 'GET') {
    if (
      !enforceRateLimit(req, res, {
        keyPrefix: 'staff_activate_get',
        maxRequests: 25,
        windowMs: 60_000,
      })
    ) {
      return;
    }

    const employeeId = normalizeString(req.query.id);
    const token = normalizeString(req.query.token);
    const email = normalizeString(req.query.email);

    if (!employeeId || !/^[A-Za-z0-9_-]{3,128}$/.test(employeeId)) {
      return res.status(400).json({
        success: false,
        errorCode: 'NOT_FOUND',
        error: 'Invitation ID is missing or invalid.',
      });
    }

    try {
      const empSnap = await adminDb.collection('employees').doc(employeeId).get();
      if (!empSnap.exists) {
        return res.status(404).json({
          success: false,
          errorCode: 'NOT_FOUND',
          error: 'This invitation record was not found. Please contact your restaurant manager.',
        });
      }

      const data = (empSnap.data() || {}) as Record<string, unknown>;

      if (data.activationStatus === 'activated' || data.status === 'active') {
        return res.status(409).json({
          success: false,
          errorCode: 'ALREADY_ACTIVATED',
          error: 'This invitation has already been activated. Please sign in to your staff account.',
        });
      }

      if (data.status !== 'pending' || data.activationStatus !== 'invited') {
        return res.status(403).json({
          success: false,
          errorCode: 'INVALID_STATUS',
          error: 'This invitation is no longer active or has been revoked.',
        });
      }

      if (isInvitationExpired(data.expiresAt)) {
        return res.status(410).json({
          success: false,
          errorCode: 'EXPIRED',
          error: 'This invitation link has expired. Ask your restaurant owner to send a new invitation.',
        });
      }

      const tokenCheck = validateInviteTokenOrEmail(data, token, email);
      if (!tokenCheck.valid) {
        return res.status(403).json({
          success: false,
          errorCode: tokenCheck.code || 'INVALID_TOKEN',
          error: tokenCheck.reason || 'Invalid invitation credentials.',
        });
      }

      const tenantId = normalizeString(data.tenantId);
      let restaurantName = '';
      if (tenantId) {
        try {
          const restSnap = await adminDb.collection('restaurants').doc(tenantId).get();
          if (restSnap.exists) {
            restaurantName = normalizeString(restSnap.data()?.name || restSnap.data()?.restaurantName);
          }
        } catch {
          // Non-blocking
        }
      }

      return res.status(200).json({
        success: true,
        invite: {
          id: empSnap.id,
          fullName: normalizeString(data.fullName),
          email: normalizeString(data.email).toLowerCase(),
          phone: normalizeString(data.phone),
          role: normalizeString(data.role).toLowerCase(),
          department: normalizeString(data.department),
          tenantId,
          branchId: normalizeString(data.branchId) || 'main',
          status: normalizeString(data.status),
          activationStatus: normalizeString(data.activationStatus),
          expiresAt: data.expiresAt || null,
          restaurantName,
        },
      });
    } catch (err: unknown) {
      if (err instanceof FirebaseAdminInitError) {
        return handleAuthError(res, err);
      }
      console.error('[api/staff/activate GET] Error:', err);
      return res.status(500).json({
        success: false,
        errorCode: 'LOOKUP_FAILED',
        error: 'Unable to verify invitation right now.',
      });
    }
  }

  if (req.method !== 'POST') {
    return res.status(405).json({ error: 'Method Not Allowed' });
  }

  if (
    !enforceRateLimit(req, res, {
      keyPrefix: 'staff_activate_post',
      maxRequests: 10,
      windowMs: 60_000,
    })
  ) {
    return;
  }

  try {
    const authUser = await requireAuthenticatedUser(req, {
      allowAnonymous: false,
      checkRevoked: true,
      loadUserProfile: false,
    });

    const body = (req.body || {}) as Record<string, unknown>;
    const employeeId = normalizeString(body.employeeId);
    const token = normalizeString(body.token);

    if (!employeeId || !/^[A-Za-z0-9_-]{3,128}$/.test(employeeId)) {
      return res.status(400).json({ error: 'Valid employeeId is required.' });
    }

    const empRef = adminDb.collection('employees').doc(employeeId);
    const userRef = adminDb.collection('users').doc(authUser.uid);

    const result = await adminDb.runTransaction(async (tx) => {
      const empSnap = await tx.get(empRef);
      if (!empSnap.exists) {
        throw new AuthError(404, 'USER_NOT_FOUND', 'Invitation record was not found.');
      }

      const data = (empSnap.data() || {}) as Record<string, unknown>;
      if (data.activationStatus === 'activated' || data.status === 'active') {
        throw new AuthError(409, 'INVALID_TOKEN', 'This invitation has already been activated.');
      }

      if (data.status !== 'pending' || data.activationStatus !== 'invited') {
        throw new AuthError(403, 'INSUFFICIENT_ROLE', 'This invitation is no longer active or has been revoked.');
      }

      if (isInvitationExpired(data.expiresAt)) {
        throw new AuthError(410, 'TOKEN_EXPIRED', 'This invitation link has expired.');
      }

      const invitedEmail = normalizeString(data.email).toLowerCase();
      const callerEmail = (authUser.email || '').trim().toLowerCase();
      if (!invitedEmail || !callerEmail || !constantTimeEqual(callerEmail, invitedEmail)) {
        throw new AuthError(
          403,
          'INSUFFICIENT_ROLE',
          'Signed-in account email does not match the invited staff email address.'
        );
      }

      const tokenCheck = validateInviteTokenOrEmail(data, token, callerEmail);
      if (!tokenCheck.valid) {
        throw new AuthError(403, 'INVALID_TOKEN', tokenCheck.reason || 'Invalid invitation token.');
      }

      const role = normalizeString(data.role).toLowerCase();
      const tenantId = normalizeString(data.tenantId);
      if (!tenantId || !ALLOWED_STAFF_ROLES.has(role)) {
        throw new AuthError(403, 'INSUFFICIENT_ROLE', 'Invitation contains an invalid staff role or tenant.');
      }

      const branchId = normalizeString(data.branchId) || 'main';
      const department = normalizeString(data.department);
      const fullName = normalizeString(data.fullName) || 'Staff Member';
      const phone = normalizeString(data.phone);
      const nowIso = new Date().toISOString();

      const existingUserSnap = await tx.get(userRef);
      const existingUser = existingUserSnap.exists
        ? ((existingUserSnap.data() || {}) as Record<string, unknown>)
        : {};

      tx.set(
        userRef,
        {
          uid: authUser.uid,
          fullName,
          displayName: fullName,
          email: invitedEmail,
          phone,
          phoneNumber: phone,
          role,
          tenantId,
          branchId,
          department,
          status: 'active',
          createdAt: existingUser.createdAt || nowIso,
          updatedAt: nowIso,
        },
        { merge: true }
      );

      tx.update(empRef, {
        firebaseUid: authUser.uid,
        userId: authUser.uid,
        status: 'active',
        activationStatus: 'activated',
        activatedAt: nowIso,
        updatedAt: nowIso,
        invitationToken: null,
      });

      return { role, tenantId, branchId };
    });

    return res.status(200).json({
      success: true,
      ...result,
    });
  } catch (err: unknown) {
    if (err instanceof AuthError || err instanceof FirebaseAdminInitError) {
      return handleAuthError(res, err);
    }
    const message = err instanceof Error ? err.message : 'Unable to complete staff activation.';
    console.error('[api/staff/activate POST] Error:', err);
    return res.status(500).json({ error: message });
  }
}
