import type { VercelRequest, VercelResponse } from '@vercel/node';
import { adminDb, FirebaseAdminInitError } from '../_lib/firebaseAdmin.js';
import {
  AuthError,
  handleAuthError,
  normalizeRole,
  requireAuthenticatedUser,
} from '../_lib/authMiddleware.js';
import { validateDocIdOrSend400 } from '../_lib/docIdValidator.js';
import { enforceRateLimit } from '../_lib/rateLimiter.js';
import { sendInternalErrorResponse } from '../_lib/errorResponse.js';
import {
  normalizePlanId,
  resolveTenantSubscription,
  SUBSCRIPTION_PLANS,
  type SubscriptionBillingCycle,
} from '../../src/shared/domain/subscription/plans.js';

const AUTHORIZED_ROLES = new Set(['owner', 'restaurant_owner', 'super_admin']);

export default async function handleOwnerSubscription(req: VercelRequest, res: VercelResponse) {
  res.setHeader('Cache-Control', 'no-store');
  res.setHeader('X-Content-Type-Options', 'nosniff');

  if (req.method === 'OPTIONS') {
    return res.status(200).end();
  }

  if (!enforceRateLimit(req, res, { keyPrefix: 'owner_subscription', maxRequests: 30, windowMs: 60_000 })) {
    return;
  }

  try {
    const authUser = await requireAuthenticatedUser(req);
    const normalizedRole = normalizeRole(authUser.role);
    if (!normalizedRole || !AUTHORIZED_ROLES.has(normalizedRole)) {
      throw new AuthError(403, 'INSUFFICIENT_ROLE', 'Only restaurant owners can manage SaaS subscriptions.');
    }

    const body = typeof req.body === 'object' && req.body ? req.body : {};
    const rawTenant = req.method === 'GET' ? req.query.tenantId : body.tenantId;
    const requestedTenantId = rawTenant ? validateDocIdOrSend400(res, rawTenant, 'tenantId') : authUser.tenantId;
    if (rawTenant && !requestedTenantId) return;

    const targetTenantId = requestedTenantId || authUser.tenantId;
    if (!targetTenantId) {
      return res.status(400).json({ error: 'Missing restaurant tenant identifier.' });
    }

    // Verify ownership unless Super Admin
    const [tenantSnap, restSnap, userSnap] = await Promise.all([
      adminDb.collection('tenants').doc(targetTenantId).get(),
      adminDb.collection('restaurants').doc(targetTenantId).get(),
      adminDb.collection('users').doc(authUser.uid).get(),
    ]);

    const mergedTenant = {
      ...(restSnap.exists ? restSnap.data() : {}),
      ...(tenantSnap.exists ? tenantSnap.data() : {}),
    } as Record<string, any>;

    const userData = userSnap.exists ? userSnap.data() || {} : {};
    const ownsTenant =
      normalizedRole === 'super_admin' ||
      mergedTenant.ownerUid === authUser.uid ||
      userData.tenantId === targetTenantId ||
      authUser.tenantId === targetTenantId;

    if (!ownsTenant) {
      throw new AuthError(403, 'CROSS_TENANT_FORBIDDEN', 'You do not have permission to manage this workspace subscription.');
    }

    if (req.method === 'GET') {
      const resolved = resolveTenantSubscription(mergedTenant);
      const logsSnap = await adminDb
        .collection('tenants')
        .doc(targetTenantId)
        .collection('subscriptionLogs')
        .orderBy('createdAt', 'desc')
        .limit(15)
        .get()
        .catch(() => null);

      const logs: any[] = [];
      if (logsSnap) {
        logsSnap.forEach((d) => logs.push({ id: d.id, ...d.data() }));
      }

      return res.status(200).json({
        success: true,
        tenantId: targetTenantId,
        restaurantName: mergedTenant.name || mergedTenant.restaurantName || 'Restaurant',
        subscription: {
          planTier: resolved.planTier,
          status: resolved.status,
          billingCycle: resolved.billingCycle,
          currentPeriodStart: resolved.currentPeriodStart,
          currentPeriodEnd: resolved.currentPeriodEnd,
          featureOverrides: resolved.featureOverrides,
          enabledFeatures: Array.from(resolved.enabledFeatures),
        },
        plans: Object.values(SUBSCRIPTION_PLANS),
        logs,
      });
    }

    if (req.method === 'POST') {
      const planTier = normalizePlanId(body.planTier);
      const billingCycle: SubscriptionBillingCycle =
        String(body.billingCycle || '').toLowerCase() === 'yearly' ? 'yearly' : 'monthly';
      const planMeta = SUBSCRIPTION_PLANS[planTier];

      const nowIso = new Date().toISOString();
      const durationDays = billingCycle === 'yearly' ? 365 : 30;
      const currentPeriodEnd = new Date(Date.now() + durationDays * 24 * 60 * 60 * 1000).toISOString();

      // Preserve existing Super Admin manual feature overrides if any
      const existingOverrides =
        mergedTenant.featureOverrides && typeof mergedTenant.featureOverrides === 'object'
          ? mergedTenant.featureOverrides
          : {};

      const subscriptionPayload = {
        planTier,
        status: 'active' as const,
        billingCycle,
        currentPeriodStart: nowIso,
        currentPeriodEnd,
        featureOverrides: existingOverrides,
        updatedAt: nowIso,
        updatedBy: authUser.email || authUser.uid,
        source: 'owner_self_serve',
      };

      const patch = {
        planTier,
        subscriptionStatus: 'active',
        billingCycle,
        subscriptionEndsAt: currentPeriodEnd,
        subscriptionUpdatedAt: nowIso,
        subscriptionUpdatedBy: authUser.email || authUser.uid,
        subscription: subscriptionPayload,
        updatedAt: nowIso,
      };

      await Promise.all([
        adminDb.collection('tenants').doc(targetTenantId).set(patch, { merge: true }),
        adminDb.collection('restaurants').doc(targetTenantId).set(patch, { merge: true }),
        adminDb
          .collection('tenants')
          .doc(targetTenantId)
          .collection('subscriptionLogs')
          .add({
            tenantId: targetTenantId,
            planTier,
            planName: planMeta.name,
            subscriptionStatus: 'active',
            billingCycle,
            currentPeriodEnd,
            amountInr: billingCycle === 'yearly' ? planMeta.yearlyPriceInr : planMeta.monthlyPriceInr,
            notes: `Owner subscribed to ${planMeta.name} (${billingCycle})`,
            actorUid: authUser.uid,
            actorEmail: authUser.email || '',
            actorRole: normalizedRole,
            createdAt: nowIso,
          }),
      ]);

      return res.status(200).json({
        success: true,
        tenantId: targetTenantId,
        subscription: subscriptionPayload,
        message: `Subscribed to ${planMeta.name} (${billingCycle}) successfully!`,
      });
    }

    return res.status(405).json({ error: 'Method Not Allowed' });
  } catch (err: unknown) {
    if (err instanceof AuthError || err instanceof FirebaseAdminInitError) {
      return handleAuthError(res, err);
    }
    return sendInternalErrorResponse(
      res,
      '[owner-subscription] Execution error',
      err,
      'Failed to process owner subscription request.'
    );
  }
}
