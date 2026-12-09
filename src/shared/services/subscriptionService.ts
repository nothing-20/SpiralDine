import { auth } from '../firebase/config';
import {
  SubscriptionBillingCycle,
  SubscriptionFeatureKey,
  SubscriptionPlanId,
  SubscriptionStatus,
} from '../domain/subscription/plans';

export interface ISuperAdminSubscriptionRow {
  tenantId: string;
  name: string;
  city: string;
  ownerName: string;
  ownerEmail: string;
  ownerUid: string;
  workspaceStatus: string;
  planTier: SubscriptionPlanId;
  subscriptionStatus: SubscriptionStatus;
  billingCycle: SubscriptionBillingCycle;
  currentPeriodStart: string | null;
  currentPeriodEnd: string | null;
  featureOverrides: Partial<Record<SubscriptionFeatureKey, boolean>>;
  enabledFeaturesCount: number;
  monthlyPriceInr: number;
  yearlyPriceInr: number;
  subscriptionNotes: string;
  updatedAt: string | null;
}

export interface ISubscriptionLogEntry {
  id: string;
  tenantId: string;
  planTier: SubscriptionPlanId;
  planName?: string;
  subscriptionStatus: SubscriptionStatus;
  billingCycle: SubscriptionBillingCycle;
  currentPeriodEnd?: string | null;
  amountInr?: number;
  notes?: string;
  actorEmail?: string;
  actorRole?: string;
  createdAt: string;
}

async function getBearerHeaders(): Promise<Record<string, string>> {
  const token = await auth.currentUser?.getIdToken();
  if (!token) {
    throw new Error('Authentication required. Please sign in again.');
  }
  return {
    'Content-Type': 'application/json',
    Authorization: `Bearer ${token}`,
  };
}

export async function fetchAllTenantSubscriptions(): Promise<ISuperAdminSubscriptionRow[]> {
  const headers = await getBearerHeaders();
  const res = await fetch('/api/super-admin/review-application?action=subscription-list', {
    method: 'GET',
    headers,
  });
  const json = await res.json().catch(() => ({}));
  if (!res.ok || !json?.success) {
    throw new Error(json?.error || 'Failed to load tenant subscriptions.');
  }
  return Array.isArray(json.subscriptions) ? json.subscriptions : [];
}

export async function fetchTenantSubscriptionLogs(tenantId: string): Promise<ISubscriptionLogEntry[]> {
  const headers = await getBearerHeaders();
  const qs = new URLSearchParams({ action: 'subscription-logs', tenantId });
  const res = await fetch(`/api/super-admin/review-application?${qs.toString()}`, {
    method: 'GET',
    headers,
  });
  const json = await res.json().catch(() => ({}));
  if (!res.ok || !json?.success) {
    return [];
  }
  return Array.isArray(json.logs) ? json.logs : [];
}

export async function updateTenantSubscriptionByAdmin(params: {
  tenantId: string;
  planTier: SubscriptionPlanId;
  subscriptionStatus: SubscriptionStatus;
  billingCycle: SubscriptionBillingCycle;
  currentPeriodEnd?: string;
  extendDays?: number;
  featureOverrides?: Partial<Record<SubscriptionFeatureKey, boolean>>;
  notes?: string;
}): Promise<any> {
  const headers = await getBearerHeaders();
  const res = await fetch('/api/super-admin/review-application?action=subscription-update', {
    method: 'POST',
    headers,
    body: JSON.stringify({
      action: 'subscription-update',
      ...params,
    }),
  });
  const json = await res.json().catch(() => ({}));
  if (!res.ok || !json?.success) {
    throw new Error(json?.error || 'Failed to update subscription.');
  }
  return json;
}

export async function fetchOwnerSubscription(tenantId?: string): Promise<{
  tenantId: string;
  restaurantName: string;
  subscription: {
    planTier: SubscriptionPlanId;
    status: SubscriptionStatus;
    billingCycle: SubscriptionBillingCycle;
    currentPeriodStart: string | null;
    currentPeriodEnd: string | null;
    featureOverrides: Partial<Record<SubscriptionFeatureKey, boolean>>;
    enabledFeatures: SubscriptionFeatureKey[];
  };
  logs: ISubscriptionLogEntry[];
}> {
  const headers = await getBearerHeaders();
  const qs = tenantId ? `?tenantId=${encodeURIComponent(tenantId)}` : '';
  const res = await fetch(`/api/owner/subscription${qs}`, {
    method: 'GET',
    headers,
  });
  const json = await res.json().catch(() => ({}));
  if (!res.ok || !json?.success) {
    throw new Error(json?.error || 'Unable to load subscription details.');
  }
  return json;
}

export async function subscribeOwnerPlan(params: {
  tenantId?: string;
  planTier: SubscriptionPlanId;
  billingCycle: SubscriptionBillingCycle;
}): Promise<any> {
  const headers = await getBearerHeaders();
  const res = await fetch('/api/owner/subscription', {
    method: 'POST',
    headers,
    body: JSON.stringify(params),
  });
  const json = await res.json().catch(() => ({}));
  if (!res.ok || !json?.success) {
    throw new Error(json?.error || 'Failed to activate subscription plan.');
  }
  return json;
}
