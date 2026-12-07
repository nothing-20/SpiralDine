import crypto from 'node:crypto';
import type { VercelRequest, VercelResponse } from '@vercel/node';
import type { Firestore } from 'firebase-admin/firestore';
import {
  adminDb,
  deepSanitize,
  FirebaseAdminInitError,
} from '../_lib/firebaseAdmin.js';
import {
  AuthError,
  handleAuthError,
  normalizeRole,
  requireAuthenticatedUser,
  type AuthDependencies,
} from '../_lib/authMiddleware.js';
import {
  assertValidDocId,
  validateDocIdOrSend400,
} from '../_lib/docIdValidator.js';
import { enforceRateLimit } from '../_lib/rateLimiter.js';
import { sendInternalErrorResponse } from '../_lib/errorResponse.js';

export interface OwnerRestaurantsDeps {
  db?: Firestore;
  authDeps?: AuthDependencies;
}

const AUTHORIZED_OWNER_ROLES = new Set(['owner', 'restaurant_owner', 'super_admin']);
const ALLOWED_PLAN_TIERS = new Set(['starter', 'pro', 'enterprise']);
const ALLOWED_OWNER_LIFECYCLE_TARGETS = new Set(['active', 'suspended']);
const PENDING_OR_REJECTED_STATUSES = new Set([
  'pending_approval',
  'pending_review',
  'rejected',
  'more_info_required',
  'deleted',
  'terminated',
]);

function normalizeBoundedString(
  value: unknown,
  fieldName: string,
  minLen: number,
  maxLen: number
): string {
  if (typeof value !== 'string') {
    throw new AuthError(400, 'INVALID_INPUT', `${fieldName} must be a string.`);
  }
  const trimmed = value.trim();
  if (trimmed.length < minLen || trimmed.length > maxLen) {
    throw new AuthError(
      400,
      'INVALID_INPUT',
      `${fieldName} must be between ${minLen} and ${maxLen} characters.`
    );
  }
  return trimmed;
}

function normalizeOptionalString(value: unknown, fallback: string, maxLen: number): string {
  if (typeof value !== 'string') return fallback;
  const trimmed = value.trim();
  return trimmed ? trimmed.slice(0, maxLen) : fallback;
}

function normalizeCuisineList(raw: unknown): string[] {
  let list: string[] = [];
  if (Array.isArray(raw)) {
    list = raw.filter((v): v is string => typeof v === 'string').map((v) => v.trim());
  } else if (typeof raw === 'string') {
    list = raw.split(',').map((s) => s.trim());
  }
  const clean = list.filter(Boolean).slice(0, 15).map((item) => item.slice(0, 40));
  return clean.length > 0 ? clean : ['Multicuisine'];
}

function normalizeAddress(
  rawAddress: unknown,
  cleanCity: string
): { street: string; city: string; zipCode: string } | string {
  if (typeof rawAddress === 'string') {
    const trimmed = rawAddress.trim().slice(0, 200);
    return trimmed ? { street: trimmed, city: cleanCity, zipCode: '' } : '';
  }
  if (rawAddress && typeof rawAddress === 'object' && !Array.isArray(rawAddress)) {
    const addrObj = rawAddress as Record<string, unknown>;
    const street = normalizeOptionalString(addrObj.street, '', 200);
    const city = normalizeOptionalString(addrObj.city, cleanCity, 80);
    const zipCode = normalizeOptionalString(addrObj.zipCode, '', 24);
    return { street, city, zipCode };
  }
  return '';
}

function isDocStatusActive(rawStatus: unknown): boolean {
  if (rawStatus === undefined || rawStatus === null || rawStatus === '') return true;
  const s = String(rawStatus).trim().toLowerCase();
  return s === 'active' || s === 'approved';
}

export default async function handler(
  req: VercelRequest,
  res: VercelResponse,
  deps?: OwnerRestaurantsDeps
) {
  res.setHeader('Cache-Control', 'no-store');
  res.setHeader('X-Content-Type-Options', 'nosniff');

  if (req.method === 'OPTIONS') {
    return res.status(200).end();
  }

  if (req.method !== 'POST' && req.method !== 'PATCH') {
    return res.status(405).json({ error: 'Method Not Allowed. Use POST or PATCH.' });
  }

  if (
    !enforceRateLimit(req, res, {
      keyPrefix: 'owner_restaurants',
      maxRequests: 30,
      windowMs: 60_000,
    })
  ) {
    return;
  }

  let authUser;
  try {
    authUser = await requireAuthenticatedUser(
      req,
      {
        allowAnonymous: false,
        checkRevoked: true,
        loadUserProfile: true,
        allowCachedRevocation: false,
      },
      deps?.authDeps
    );
  } catch (authErr: unknown) {
    return handleAuthError(res, authErr);
  }

  if (!authUser.userDoc) {
    return res.status(403).json({
      error: 'Forbidden: Authoritative user profile is required.',
      code: 'USER_NOT_FOUND',
    });
  }

  const normalizedRole = normalizeRole(authUser.role);
  if (!normalizedRole || !AUTHORIZED_OWNER_ROLES.has(normalizedRole)) {
    return res.status(403).json({
      error: `Forbidden: Role '${authUser.role || 'unassigned'}' is not authorized for restaurant portfolio management.`,
      code: 'INSUFFICIENT_ROLE',
    });
  }

  const isSuperAdmin = authUser.isSuperAdmin === true && normalizedRole === 'super_admin';
  const firestore = deps?.db ?? adminDb;

  try {
    const rawBody =
      req.body && typeof req.body === 'object' && !Array.isArray(req.body)
        ? (req.body as Record<string, unknown>)
        : {};
    const body = deepSanitize(rawBody) as Record<string, unknown>;

    // =========================================================================
    // POST: Create additional restaurant for an approved active owner
    // =========================================================================
    if (req.method === 'POST') {
      if (
        body.ownerUid !== undefined &&
        body.ownerUid !== null &&
        String(body.ownerUid).trim() !== '' &&
        (!isSuperAdmin || String(body.ownerUid).trim() !== authUser.uid)
      ) {
        return res.status(403).json({
          error: 'Forbidden: Cannot assign arbitrary ownerUid during restaurant creation.',
          code: 'OWNER_MISMATCH',
        });
      }

      if (
        (body.id !== undefined && body.id !== null && String(body.id).trim() !== '') ||
        (body.tenantId !== undefined &&
          body.tenantId !== null &&
          String(body.tenantId).trim() !== '' &&
          String(body.tenantId).trim() !== (authUser.tenantId || ''))
      ) {
        return res.status(403).json({
          error: 'Forbidden: Restaurant identifiers are generated server-side.',
          code: 'UNAUTHORIZED_TENANT_ASSIGNMENT',
        });
      }

      if (body.status !== undefined && body.status !== null) {
        const requestedStatus = String(body.status).trim().toLowerCase();
        if (requestedStatus && requestedStatus !== 'active') {
          return res.status(403).json({
            error: 'Forbidden: New owner-created locations must initialize cleanly as active only after owner approval.',
            code: 'INVALID_STATUS_TRANSITION',
          });
        }
      }

      const name = normalizeBoundedString(body.name, 'name', 2, 120);
      const city = normalizeOptionalString(body.city, 'Hyderabad', 80);
      const address = normalizeAddress(body.address, city);
      const phone = normalizeOptionalString(body.phone, '', 32);
      const cuisine = normalizeCuisineList(body.cuisine);
      const rawPlan =
        typeof body.planTier === 'string' ? body.planTier.trim().toLowerCase() : 'pro';
      if (!ALLOWED_PLAN_TIERS.has(rawPlan)) {
        return res.status(400).json({
          error: 'Invalid planTier. Must be starter, pro, or enterprise.',
          code: 'INVALID_INPUT',
        });
      }

      const primaryTenantId = authUser.tenantId || '';
      if (!isSuperAdmin && !primaryTenantId) {
        return res.status(403).json({
          error: 'Forbidden: An approved primary restaurant tenant is required before creating additional locations.',
          code: 'TENANT_NOT_ACTIVE',
        });
      }

      let primaryCurrency = 'USD';
      let primaryCurrencySymbol = '$';
      let primaryCountry = 'Global';
      let primaryLocale = 'en-US';

      if (!isSuperAdmin) {
        assertValidDocId(primaryTenantId, 'tenantId');
        const [primaryTenantSnap, primaryRestSnap] = await Promise.all([
          firestore.collection('tenants').doc(primaryTenantId).get(),
          firestore.collection('restaurants').doc(primaryTenantId).get(),
        ]);

        const primaryDoc = primaryRestSnap.exists
          ? (primaryRestSnap.data() as Record<string, unknown>)
          : primaryTenantSnap.exists
          ? (primaryTenantSnap.data() as Record<string, unknown>)
          : null;

        if (!primaryDoc) {
          return res.status(403).json({
            error: 'Forbidden: Primary tenant record could not be verified.',
            code: 'TENANT_NOT_ACTIVE',
          });
        }

        const primaryOwner =
          (typeof primaryDoc.ownerUid === 'string' && primaryDoc.ownerUid.trim()) ||
          (typeof primaryDoc.ownerId === 'string' && primaryDoc.ownerId.trim()) ||
          '';
        if (primaryOwner && primaryOwner !== authUser.uid) {
          return res.status(403).json({
            error: 'Forbidden: Primary tenant ownership mismatch.',
            code: 'TENANT_ACCESS_DENIED',
          });
        }

        const tStatusOk = !primaryTenantSnap.exists || isDocStatusActive(primaryTenantSnap.data()?.status);
        const rStatusOk = !primaryRestSnap.exists || isDocStatusActive(primaryRestSnap.data()?.status);
        if (!tStatusOk || !rStatusOk) {
          return res.status(403).json({
            error: 'Forbidden: Primary tenant is pending approval or suspended.',
            code: 'TENANT_NOT_ACTIVE',
          });
        }

        primaryCurrency = normalizeOptionalString(primaryDoc.currency, 'USD', 16);
        primaryCurrencySymbol = normalizeOptionalString(primaryDoc.currencySymbol, '$', 8);
        primaryCountry = normalizeOptionalString(primaryDoc.country, 'Global', 64);
        primaryLocale = normalizeOptionalString(primaryDoc.locale, 'en-US', 24);
      }

      const nowIso = new Date().toISOString();
      const createdRecord = await firestore.runTransaction(async (tx) => {
        let restId = '';
        for (let attempt = 0; attempt < 3; attempt++) {
          const candidate = `rest-${Date.now().toString(36)}-${crypto.randomBytes(2).toString('hex')}`;
          assertValidDocId(candidate, 'restaurantId');
          const [rSnap, tSnap] = await Promise.all([
            tx.get(firestore.collection('restaurants').doc(candidate)),
            tx.get(firestore.collection('tenants').doc(candidate)),
          ]);
          if (!rSnap.exists && !tSnap.exists) {
            restId = candidate;
            break;
          }
        }

        if (!restId) {
          throw new Error('Failed to allocate unique restaurant ID.');
        }

        const payload = {
          id: restId,
          tenantId: restId,
          parentTenantId: primaryTenantId || restId,
          name,
          restaurantName: name,
          ownerUid: authUser.uid,
          ownerEmail: authUser.email || '',
          city,
          address,
          phone,
          cuisine,
          planTier: rawPlan as 'starter' | 'pro' | 'enterprise',
          country: primaryCountry,
          currency: primaryCurrency,
          currencyCode: primaryCurrency,
          currencySymbol: primaryCurrencySymbol,
          locale: primaryLocale,
          status: 'active' as const,
          createdAt: nowIso,
          updatedAt: nowIso,
        };

        tx.create(firestore.collection('restaurants').doc(restId), payload);
        tx.create(firestore.collection('tenants').doc(restId), payload);

        const logId = `audit-${Date.now().toString(36)}-${crypto.randomBytes(3).toString('hex')}`;
        tx.create(firestore.collection('auditLogs').doc(logId), {
          id: logId,
          userId: authUser.uid,
          userEmail: authUser.email || '',
          userRole: normalizedRole,
          tenantId: primaryTenantId || restId,
          targetTenantId: restId,
          restaurantName: name,
          module: 'Restaurants',
          action: 'CREATE',
          targetEntity: `Restaurant ${name} (${restId})`,
          newValue: payload,
          timestamp: nowIso,
        });

        return payload;
      });

      return res.status(201).json({
        success: true,
        restaurant: createdRecord,
      });
    }

    // =========================================================================
    // PATCH: Update lifecycle status or non-ownership details for owned restaurant
    // =========================================================================
    const restaurantId = validateDocIdOrSend400(res, body.restaurantId, 'restaurantId');
    if (!restaurantId) return;

    const action = typeof body.action === 'string' ? body.action.trim() : '';
    if (action !== 'update_status' && action !== 'update_details') {
      return res.status(400).json({
        error: 'Invalid action. Must be update_status or update_details.',
        code: 'INVALID_ACTION',
      });
    }

    if (
      body.ownerUid !== undefined &&
      body.ownerUid !== null &&
      String(body.ownerUid).trim() !== ''
    ) {
      return res.status(403).json({
        error: 'Forbidden: Restaurant ownerUid is immutable.',
        code: 'IMMUTABLE_OWNERSHIP',
      });
    }

    if (
      body.tenantId !== undefined &&
      body.tenantId !== null &&
      String(body.tenantId).trim() !== '' &&
      String(body.tenantId).trim() !== restaurantId
    ) {
      return res.status(403).json({
        error: 'Forbidden: Restaurant tenantId cannot be reassigned.',
        code: 'IMMUTABLE_OWNERSHIP',
      });
    }

    const nowIso = new Date().toISOString();
    const restRef = firestore.collection('restaurants').doc(restaurantId);
    const tenantRef = firestore.collection('tenants').doc(restaurantId);

    const patchResult = await firestore.runTransaction(async (tx) => {
      const [restSnap, tenantSnap] = await Promise.all([tx.get(restRef), tx.get(tenantRef)]);

      if (!restSnap.exists && !tenantSnap.exists) {
        throw new AuthError(404, 'RESTAURANT_NOT_FOUND', 'Target restaurant record not found.');
      }

      const existingData = (
        restSnap.exists ? restSnap.data() : tenantSnap.data()
      ) as Record<string, unknown>;

      const docOwnerUid =
        (typeof existingData.ownerUid === 'string' && existingData.ownerUid.trim()) ||
        (typeof existingData.ownerId === 'string' && existingData.ownerId.trim()) ||
        '';
      const parentTenantId =
        typeof existingData.parentTenantId === 'string' ? existingData.parentTenantId.trim() : '';

      if (!isSuperAdmin) {
        if (!authUser.tenantId) {
          throw new AuthError(403, 'TENANT_ACCESS_DENIED', 'Owner tenant assignment is missing.');
        }
        if (docOwnerUid) {
          if (docOwnerUid !== authUser.uid) {
            throw new AuthError(
              403,
              'TENANT_ACCESS_DENIED',
              'Forbidden: You do not own the requested restaurant.'
            );
          }
          if (
            restaurantId !== authUser.tenantId &&
            parentTenantId &&
            parentTenantId !== authUser.tenantId
          ) {
            throw new AuthError(
              403,
              'TENANT_ACCESS_DENIED',
              'Forbidden: Cross-tenant restaurant modification is denied.'
            );
          }
        } else if (restaurantId !== authUser.tenantId) {
          throw new AuthError(
            403,
            'TENANT_ACCESS_DENIED',
            'Forbidden: Cross-tenant restaurant modification is denied.'
          );
        }
      }

      const currentStatusRaw =
        typeof existingData.status === 'string' && existingData.status.trim()
          ? existingData.status.trim().toLowerCase()
          : 'active';

      if (action === 'update_status') {
        const requestedStatus =
          typeof body.status === 'string' ? body.status.trim().toLowerCase() : '';
        if (!ALLOWED_OWNER_LIFECYCLE_TARGETS.has(requestedStatus)) {
          throw new AuthError(
            400,
            'INVALID_STATUS_TRANSITION',
            "Invalid target status. Must be 'active' or 'suspended'."
          );
        }

        if (!isSuperAdmin && PENDING_OR_REJECTED_STATUSES.has(currentStatusRaw)) {
          throw new AuthError(
            403,
            'PENDING_ACTIVATION_FORBIDDEN',
            'Forbidden: Pending, rejected, or terminated restaurants cannot be activated by an owner.'
          );
        }

        const currentNormalized =
          currentStatusRaw === 'approved' ? 'active' : currentStatusRaw === 'inactive' ? 'suspended' : currentStatusRaw;

        if (
          currentNormalized !== 'active' &&
          currentNormalized !== 'suspended' &&
          !isSuperAdmin
        ) {
          throw new AuthError(
            403,
            'INVALID_STATUS_TRANSITION',
            `Cannot transition restaurant from status '${currentStatusRaw}'.`
          );
        }

        if (currentNormalized === requestedStatus) {
          throw new AuthError(
            400,
            'INVALID_STATUS_TRANSITION',
            `Restaurant is already '${requestedStatus}'.`
          );
        }

        const statusUpdate = { status: requestedStatus, updatedAt: nowIso };
        if (restSnap.exists) tx.update(restRef, statusUpdate);
        if (tenantSnap.exists) tx.update(tenantRef, statusUpdate);

        const logId = `audit-${Date.now().toString(36)}-${crypto.randomBytes(3).toString('hex')}`;
        tx.create(firestore.collection('auditLogs').doc(logId), {
          id: logId,
          userId: authUser.uid,
          userEmail: authUser.email || '',
          userRole: normalizedRole,
          tenantId: authUser.tenantId || restaurantId,
          targetTenantId: restaurantId,
          restaurantName: String(existingData.name || ''),
          module: 'Restaurants',
          action: 'STATUS_CHANGE',
          targetEntity: `Restaurant status changed to ${requestedStatus}`,
          previousValue: currentStatusRaw,
          newValue: requestedStatus,
          timestamp: nowIso,
        });

        return {
          action: 'update_status' as const,
          restaurantId,
          status: requestedStatus,
        };
      }

      // action === 'update_details'
      if (
        body.status !== undefined &&
        body.status !== null &&
        String(body.status).trim().toLowerCase() !== currentStatusRaw
      ) {
        throw new AuthError(
          403,
          'INVALID_STATUS_TRANSITION',
          'Use action=update_status to change restaurant lifecycle status.'
        );
      }

      const name = normalizeBoundedString(body.name, 'name', 2, 120);
      const city = normalizeOptionalString(body.city, 'Hyderabad', 80);
      const address = normalizeAddress(body.address, city);
      const phone = normalizeOptionalString(body.phone, '', 32);
      const cuisine = normalizeCuisineList(body.cuisine);
      const rawPlan =
        typeof body.planTier === 'string' ? body.planTier.trim().toLowerCase() : 'pro';
      if (!ALLOWED_PLAN_TIERS.has(rawPlan)) {
        throw new AuthError(
          400,
          'INVALID_INPUT',
          'Invalid planTier. Must be starter, pro, or enterprise.'
        );
      }

      const detailsUpdate = {
        name,
        restaurantName: name,
        city,
        address,
        phone,
        cuisine,
        planTier: rawPlan as 'starter' | 'pro' | 'enterprise',
        updatedAt: nowIso,
      };

      if (restSnap.exists) tx.update(restRef, detailsUpdate);
      if (tenantSnap.exists) tx.update(tenantRef, detailsUpdate);

      const logId = `audit-${Date.now().toString(36)}-${crypto.randomBytes(3).toString('hex')}`;
      tx.create(firestore.collection('auditLogs').doc(logId), {
        id: logId,
        userId: authUser.uid,
        userEmail: authUser.email || '',
        userRole: normalizedRole,
        tenantId: authUser.tenantId || restaurantId,
        targetTenantId: restaurantId,
        restaurantName: name,
        module: 'Restaurants',
        action: 'UPDATE',
        targetEntity: `Restaurant ${name} (${restaurantId})`,
        newValue: detailsUpdate,
        timestamp: nowIso,
      });

      return {
        action: 'update_details' as const,
        restaurantId,
        restaurant: detailsUpdate,
      };
    });

    return res.status(200).json({
      success: true,
      ...patchResult,
    });
  } catch (err: unknown) {
    if (err instanceof AuthError || err instanceof FirebaseAdminInitError) {
      return handleAuthError(res, err);
    }
    return sendInternalErrorResponse(
      res,
      '[api/owner/restaurants] Error',
      err,
      'Failed to process restaurant management request.'
    );
  }
}
