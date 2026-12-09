import type { VercelRequest, VercelResponse } from '@vercel/node';
import {
  handleAuthError,
  requireSuperAdmin,
  type AuthDependencies,
} from './authMiddleware.js';
import { validateDocIdOrSend400 } from './docIdValidator.js';
import {
  normalizePlanId,
  normalizeSubscriptionStatus,
  resolveTenantSubscription,
  SUBSCRIPTION_FEATURES_CATALOG,
  SUBSCRIPTION_PLANS,
  type SubscriptionBillingCycle,
  type SubscriptionFeatureKey,
} from '../../src/shared/domain/subscription/plans.js';

export const SUPER_ADMIN_SUBSCRIPTION_ACTIONS = new Set([
  'subscription-list',
  'subscription-update',
  'subscription-logs',
]);

const VALID_FEATURE_KEYS = new Set<string>(SUBSCRIPTION_FEATURES_CATALOG.map((f) => f.key));

function sanitizeFeatureOverrides(raw: unknown): Partial<Record<SubscriptionFeatureKey, boolean>> {
  const out: Partial<Record<SubscriptionFeatureKey, boolean>> = {};
  if (!raw || typeof raw !== 'object') return out;
  for (const [k, v] of Object.entries(raw as Record<string, unknown>)) {
    if (VALID_FEATURE_KEYS.has(k) && typeof v === 'boolean') {
      out[k as SubscriptionFeatureKey] = v;
    }
  }
  return out;
}

export async function handleSuperAdminSubscriptionAction(
  req: VercelRequest,
  res: VercelResponse,
  firestore: any,
  action: string,
  body: Record<string, any>,
  authDeps?: AuthDependencies
) {
  let adminUser;
  try {
    adminUser = await requireSuperAdmin(req, authDeps);
  } catch (err) {
    return handleAuthError(res, err);
  }

  // 1. List all restaurants + resolved subscriptions + summary MRR
  if (action === 'subscription-list') {
    const [tenantsSnap, restaurantsSnap] = await Promise.all([
      firestore.collection('tenants').get(),
      firestore.collection('restaurants').get(),
    ]);

    const restMap = new Map<string, Record<string, any>>();
    restaurantsSnap.forEach((docSnap: any) => {
      restMap.set(docSnap.id, docSnap.data() || {});
    });

    const rows: any[] = [];
    const seen = new Set<string>();

    tenantsSnap.forEach((docSnap: any) => {
      seen.add(docSnap.id);
      const tData = docSnap.data() || {};
      const rData = restMap.get(docSnap.id) || {};
      const merged = { ...rData, ...tData };
      const resolved = resolveTenantSubscription(merged);

      rows.push({
        tenantId: docSnap.id,
        name: merged.name || merged.restaurantName || docSnap.id,
        city: typeof merged.address === 'object' ? merged.address?.city || merged.city || '' : merged.city || '',
        ownerName: merged.ownerName || '',
        ownerEmail: merged.ownerEmail || '',
        ownerUid: merged.ownerUid || '',
        workspaceStatus: merged.status || 'active',
        planTier: resolved.planTier,
        subscriptionStatus: resolved.status,
        billingCycle: resolved.billingCycle,
        currentPeriodStart: resolved.currentPeriodStart,
        currentPeriodEnd: resolved.currentPeriodEnd,
        featureOverrides: resolved.featureOverrides,
        enabledFeaturesCount: resolved.enabledFeatures.size,
        monthlyPriceInr: resolved.planMeta.monthlyPriceInr,
        yearlyPriceInr: resolved.planMeta.yearlyPriceInr,
        subscriptionNotes: merged.subscriptionNotes || merged.subscription?.notes || '',
        updatedAt: merged.subscriptionUpdatedAt || merged.updatedAt || merged.createdAt || null,
      });
    });

    // Include any restaurants missing a tenants/{id} mirror
    restaurantsSnap.forEach((docSnap: any) => {
      if (seen.has(docSnap.id)) return;
      const rData = docSnap.data() || {};
      const resolved = resolveTenantSubscription(rData);
      rows.push({
        tenantId: docSnap.id,
        name: rData.name || rData.restaurantName || docSnap.id,
        city: rData.city || '',
        ownerName: rData.ownerName || '',
        ownerEmail: rData.ownerEmail || '',
        ownerUid: rData.ownerUid || '',
        workspaceStatus: rData.status || 'active',
        planTier: resolved.planTier,
        subscriptionStatus: resolved.status,
        billingCycle: resolved.billingCycle,
        currentPeriodStart: resolved.currentPeriodStart,
        currentPeriodEnd: resolved.currentPeriodEnd,
        featureOverrides: resolved.featureOverrides,
        enabledFeaturesCount: resolved.enabledFeatures.size,
        monthlyPriceInr: resolved.planMeta.monthlyPriceInr,
        yearlyPriceInr: resolved.planMeta.yearlyPriceInr,
        subscriptionNotes: rData.subscriptionNotes || '',
        updatedAt: rData.subscriptionUpdatedAt || rData.updatedAt || rData.createdAt || null,
      });
    });

    rows.sort((a, b) => String(a.name).localeCompare(String(b.name)));

    return res.status(200).json({
      success: true,
      subscriptions: rows,
      plans: Object.values(SUBSCRIPTION_PLANS),
      featuresCatalog: SUBSCRIPTION_FEATURES_CATALOG,
    });
  }

  // 2. Fetch subscription change history for a restaurant
  if (action === 'subscription-logs') {
    const rawTenant = req.method === 'GET' ? req.query.tenantId : body.tenantId;
    const tenantId = validateDocIdOrSend400(res, rawTenant, 'tenantId');
    if (!tenantId) return;

    const logsSnap = await firestore
      .collection('tenants')
      .doc(tenantId)
      .collection('subscriptionLogs')
      .orderBy('createdAt', 'desc')
      .limit(30)
      .get()
      .catch(() => null);

    const logs: any[] = [];
    if (logsSnap) {
      logsSnap.forEach((d: any) => logs.push({ id: d.id, ...d.data() }));
    }

    return res.status(200).json({
      success: true,
      tenantId,
      logs,
    });
  }

  // 3. Super Admin manual subscription update + feature overrides
  if (req.method === 'POST' && action === 'subscription-update') {
    const tenantId = validateDocIdOrSend400(res, body.tenantId, 'tenantId');
    if (!tenantId) return;

    const planTier = normalizePlanId(body.planTier);
    const subscriptionStatus = normalizeSubscriptionStatus(body.subscriptionStatus);
    const billingCycle: SubscriptionBillingCycle =
      String(body.billingCycle || '').toLowerCase() === 'yearly' ? 'yearly' : 'monthly';
    const featureOverrides = sanitizeFeatureOverrides(body.featureOverrides);
    const notes = typeof body.notes === 'string' ? body.notes.trim().slice(0, 400) : '';

    const nowIso = new Date().toISOString();
    let currentPeriodEnd: string | null = null;
    if (typeof body.currentPeriodEnd === 'string' && body.currentPeriodEnd.trim()) {
      const parsed = new Date(body.currentPeriodEnd.trim());
      if (!Number.isNaN(parsed.getTime())) {
        currentPeriodEnd = parsed.toISOString();
      }
    } else if (typeof body.extendDays === 'number' && Number.isFinite(body.extendDays) && body.extendDays > 0) {
      const days = Math.min(3650, Math.round(body.extendDays));
      currentPeriodEnd = new Date(Date.now() + days * 24 * 60 * 60 * 1000).toISOString();
    } else {
      const days = billingCycle === 'yearly' ? 365 : 30;
      currentPeriodEnd = new Date(Date.now() + days * 24 * 60 * 60 * 1000).toISOString();
    }

    const planMeta = SUBSCRIPTION_PLANS[planTier];
    const subscriptionPayload = {
      planTier,
      status: subscriptionStatus,
      billingCycle,
      currentPeriodStart: nowIso,
      currentPeriodEnd,
      featureOverrides,
      notes,
      updatedAt: nowIso,
      updatedBy: adminUser.email || adminUser.uid,
      source: 'super_admin_manual',
    };

    const tenantPatch: Record<string, any> = {
      planTier,
      subscriptionStatus,
      billingCycle,
      subscriptionEndsAt: currentPeriodEnd,
      featureOverrides,
      subscriptionNotes: notes,
      subscriptionUpdatedAt: nowIso,
      subscriptionUpdatedBy: adminUser.email || adminUser.uid,
      subscription: subscriptionPayload,
      updatedAt: nowIso,
    };

    await Promise.all([
      firestore.collection('tenants').doc(tenantId).set(tenantPatch, { merge: true }),
      firestore.collection('restaurants').doc(tenantId).set(tenantPatch, { merge: true }),
      firestore
        .collection('tenants')
        .doc(tenantId)
        .collection('subscriptionLogs')
        .add({
          tenantId,
          planTier,
          planName: planMeta.name,
          subscriptionStatus,
          billingCycle,
          currentPeriodEnd,
          featureOverrides,
          notes: notes || `Super Admin manually set plan to ${planMeta.name} (${subscriptionStatus})`,
          actorUid: adminUser.uid,
          actorEmail: adminUser.email || '',
          actorRole: 'super_admin',
          createdAt: nowIso,
        }),
    ]);

    return res.status(200).json({
      success: true,
      tenantId,
      subscription: subscriptionPayload,
      message: `Updated ${tenantId} to ${planMeta.name} (${subscriptionStatus}).`,
    });
  }

  return res.status(405).json({ error: 'Invalid method or action.' });
}
