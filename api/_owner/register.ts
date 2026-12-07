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
  invalidateAuthRevocationCache,
  normalizeRole,
  requireNonAnonymousUser,
  type AuthDependencies,
} from '../_lib/authMiddleware.js';
import { assertValidDocId } from '../_lib/docIdValidator.js';
import { enforceRateLimit } from '../_lib/rateLimiter.js';
import { sendInternalErrorResponse } from '../_lib/errorResponse.js';

export interface OwnerRegisterDeps {
  db?: Firestore;
  authDeps?: AuthDependencies;
}

const CURRENCY_SYMBOLS: Record<string, string> = {
  INR: '₹',
  USD: '$',
  EUR: '€',
  GBP: '£',
  AED: 'د.إ',
  SGD: 'S$',
  AUD: 'A$',
  CAD: 'C$',
  JPY: '¥',
};

const BLOCKED_APPLICANT_STATUSES = new Set([
  'suspended',
  'disabled',
  'revoked',
  'deleted',
  'rejected',
  'blocked',
  'terminated',
]);

function slugifyRestaurantName(text: string): string {
  const slug = text
    .toLowerCase()
    .trim()
    .replace(/\s+/g, '-')
    .replace(/[^a-z0-9-]+/g, '')
    .replace(/-+/g, '-')
    .replace(/^-+|-+$/g, '');
  return (slug || 'restaurant').slice(0, 48);
}

function normalizeBoundedString(
  value: unknown,
  fieldName: string,
  minLen: number,
  maxLen: number
): string {
  if (typeof value !== 'string') {
    throw new AuthError(400, 'INVALID_INPUT', `${fieldName} must be a non-empty string.`);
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
  if (!trimmed) return fallback;
  return trimmed.slice(0, maxLen);
}

export default async function handler(
  req: VercelRequest,
  res: VercelResponse,
  deps?: OwnerRegisterDeps
) {
  res.setHeader('Cache-Control', 'no-store');
  res.setHeader('X-Content-Type-Options', 'nosniff');

  if (req.method === 'OPTIONS') {
    return res.status(200).end();
  }

  if (req.method !== 'POST') {
    return res.status(405).json({ error: 'Method Not Allowed. Use POST.' });
  }

  if (
    !enforceRateLimit(req, res, {
      keyPrefix: 'owner_register',
      maxRequests: 10,
      windowMs: 60_000,
    })
  ) {
    return;
  }

  let authUser;
  try {
    authUser = await requireNonAnonymousUser(
      req,
      {
        checkRevoked: true,
        loadUserProfile: true,
        allowPendingApproval: true,
        allowCachedRevocation: false,
      },
      deps?.authDeps
    );
  } catch (authErr: unknown) {
    return handleAuthError(res, authErr);
  }

  try {
    const rawBody =
      req.body && typeof req.body === 'object' && !Array.isArray(req.body)
        ? (req.body as Record<string, unknown>)
        : {};
    const body = deepSanitize(rawBody) as Record<string, unknown>;

    // Never allow clients to choose tenantId, hijack ownerUid, elevate role, or activate status
    if (
      body.tenantId !== undefined &&
      body.tenantId !== null &&
      String(body.tenantId).trim() !== ''
    ) {
      return res.status(403).json({
        error: 'Forbidden: Client-supplied tenantId cannot be assigned during owner registration.',
        code: 'UNAUTHORIZED_TENANT_ASSIGNMENT',
      });
    }

    if (
      body.ownerUid !== undefined &&
      body.ownerUid !== null &&
      String(body.ownerUid).trim() !== '' &&
      String(body.ownerUid).trim() !== authUser.uid
    ) {
      return res.status(403).json({
        error: 'Forbidden: Cannot submit an owner registration on behalf of another user.',
        code: 'UNAUTHORIZED_OWNER_ASSIGNMENT',
      });
    }

    if (body.role !== undefined && body.role !== null) {
      const requestedRole = normalizeRole(body.role);
      if (requestedRole && requestedRole !== 'owner') {
        return res.status(403).json({
          error: 'Forbidden: Owner registration role cannot be overridden.',
          code: 'UNAUTHORIZED_ROLE_ASSIGNMENT',
        });
      }
    }

    if (body.status !== undefined && body.status !== null) {
      const requestedStatus = String(body.status).trim().toLowerCase();
      if (requestedStatus && requestedStatus !== 'pending_approval') {
        return res.status(403).json({
          error: 'Forbidden: Owner applications always initialize in pending_approval status.',
          code: 'UNAUTHORIZED_STATUS_ASSIGNMENT',
        });
      }
    }

    const ownerEmail = (authUser.email || '').trim().toLowerCase();
    if (!ownerEmail) {
      return res.status(400).json({
        error: 'Authenticated email address is required for owner registration.',
        code: 'EMAIL_REQUIRED',
      });
    }

    const displayName = normalizeBoundedString(body.displayName, 'displayName', 1, 120);
    const restaurantName = normalizeBoundedString(body.restaurantName, 'restaurantName', 2, 120);
    const selectedCountry = normalizeOptionalString(body.country, 'Global', 64);
    const selectedCurrency = normalizeOptionalString(body.currency, 'USD', 16).toUpperCase();
    const selectedLocale = normalizeOptionalString(body.locale, 'en-US', 24);
    const timezone = normalizeOptionalString(body.timezone, 'UTC', 64);
    const symbol = CURRENCY_SYMBOLS[selectedCurrency] || '$';

    const firestore = deps?.db ?? adminDb;

    // Prevent existing owners/staff with applications from duplicating or overwriting onboarding state
    const existingRestSnap = await firestore
      .collection('restaurants')
      .where('ownerUid', '==', authUser.uid)
      .limit(1)
      .get();
    if (!existingRestSnap.empty) {
      return res.status(409).json({
        error: 'An application or restaurant already exists for this account.',
        code: 'APPLICATION_ALREADY_EXISTS',
      });
    }

    const existingAppSnap = await firestore
      .collection('restaurantApplications')
      .where('ownerUid', '==', authUser.uid)
      .limit(1)
      .get();
    if (!existingAppSnap.empty) {
      return res.status(409).json({
        error: 'A registration application has already been submitted for this account.',
        code: 'APPLICATION_ALREADY_EXISTS',
      });
    }

    const userRef = firestore.collection('users').doc(authUser.uid);
    const slug = slugifyRestaurantName(restaurantName);
    const nowIso = new Date().toISOString();

    const created = await firestore.runTransaction(async (tx) => {
      const userSnap = await tx.get(userRef);
      if (userSnap.exists) {
        const uData = (userSnap.data() as Record<string, unknown>) || {};
        const existingRole = normalizeRole(uData.role);
        const existingStatus =
          typeof uData.status === 'string' ? uData.status.trim().toLowerCase() : '';
        const existingTenantId =
          typeof uData.tenantId === 'string' ? uData.tenantId.trim() : '';

        if (existingStatus && BLOCKED_APPLICANT_STATUSES.has(existingStatus)) {
          throw new AuthError(
            403,
            'USER_INACTIVE',
            'This account is restricted and cannot register as a restaurant owner.'
          );
        }

        if (existingRole && existingRole !== 'owner') {
          throw new AuthError(
            403,
            'ROLE_CONFLICT',
            'Existing non-owner accounts cannot register as a restaurant applicant.'
          );
        }

        if (existingTenantId) {
          throw new AuthError(
            409,
            'APPLICATION_ALREADY_EXISTS',
            'This owner account is already associated with a tenant.'
          );
        }

        throw new AuthError(
          409,
          'APPLICATION_ALREADY_EXISTS',
          'Owner registration profile already exists for this account.'
        );
      }

      // Server-side cryptographic tenantId allocation with collision verification
      let allocatedTenantId = '';
      for (let attempt = 0; attempt < 3; attempt++) {
        const candidate = `${slug}-${crypto.randomBytes(3).toString('hex')}`;
        assertValidDocId(candidate, 'tenantId');
        const [tSnap, rSnap, aSnap] = await Promise.all([
          tx.get(firestore.collection('tenants').doc(candidate)),
          tx.get(firestore.collection('restaurants').doc(candidate)),
          tx.get(firestore.collection('restaurantApplications').doc(candidate)),
        ]);
        if (!tSnap.exists && !rSnap.exists && !aSnap.exists) {
          allocatedTenantId = candidate;
          break;
        }
      }

      if (!allocatedTenantId) {
        throw new Error('Failed to allocate unique tenant identifier.');
      }

      const tenantRef = firestore.collection('tenants').doc(allocatedTenantId);
      const restRef = firestore.collection('restaurants').doc(allocatedTenantId);
      const appRef = firestore.collection('restaurantApplications').doc(allocatedTenantId);

      tx.create(tenantRef, {
        id: allocatedTenantId,
        tenantId: allocatedTenantId,
        name: restaurantName,
        restaurantName,
        ownerUid: authUser.uid,
        ownerEmail,
        ownerName: displayName,
        logoUrl: null,
        logo: null,
        coverImageUrl: null,
        coverImage: null,
        planTier: 'starter',
        status: 'pending_approval',
        country: selectedCountry,
        currency: selectedCurrency,
        currencyCode: selectedCurrency,
        currencySymbol: symbol,
        locale: selectedLocale,
        address: { street: '', city: '', zipCode: '' },
        stripeCustomerId: '',
        stripeSubscriptionId: '',
        settings: {
          currency: selectedCurrency,
          currencySymbol: symbol,
          locale: selectedLocale,
          timezone,
          taxPercent: 5,
          serviceCharge: 0,
          tableServiceEnabled: true,
          qrOrderingEnabled: true,
          language: 'en',
        },
        createdAt: nowIso,
        updatedAt: nowIso,
      });

      tx.create(restRef, {
        id: allocatedTenantId,
        tenantId: allocatedTenantId,
        name: restaurantName,
        restaurantName,
        ownerUid: authUser.uid,
        ownerEmail,
        ownerName: displayName,
        logoUrl: null,
        logo: null,
        coverImageUrl: null,
        coverImage: null,
        country: selectedCountry,
        currency: selectedCurrency,
        currencyCode: selectedCurrency,
        currencySymbol: symbol,
        locale: selectedLocale,
        cuisine: [],
        rating: 0,
        reviewCount: 0,
        priceRange: '$$',
        status: 'pending_approval',
        address: { street: '', city: '', zipCode: '' },
        createdAt: nowIso,
        updatedAt: nowIso,
      });

      tx.create(appRef, {
        id: allocatedTenantId,
        tenantId: allocatedTenantId,
        restaurantName,
        ownerUid: authUser.uid,
        ownerEmail,
        ownerName: displayName,
        country: selectedCountry,
        currency: selectedCurrency,
        currencyCode: selectedCurrency,
        currencySymbol: symbol,
        locale: selectedLocale,
        status: 'pending_approval',
        submittedAt: nowIso,
        createdAt: nowIso,
        updatedAt: nowIso,
      });

      tx.create(userRef, {
        uid: authUser.uid,
        email: ownerEmail,
        fullName: displayName,
        displayName,
        tenantId: allocatedTenantId,
        role: 'owner',
        status: 'pending_approval',
        branchId: '',
        createdAt: nowIso,
        updatedAt: nowIso,
      });

      return { tenantId: allocatedTenantId, applicationId: allocatedTenantId };
    });

    invalidateAuthRevocationCache(authUser.uid);

    return res.status(201).json({
      success: true,
      tenantId: created.tenantId,
      applicationId: created.applicationId,
      ownerUid: authUser.uid,
      status: 'pending_approval',
    });
  } catch (err: unknown) {
    if (err instanceof AuthError || err instanceof FirebaseAdminInitError) {
      return handleAuthError(res, err);
    }
    return sendInternalErrorResponse(
      res,
      '[api/owner/register] Error',
      err,
      'Failed to register restaurant owner application.'
    );
  }
}
