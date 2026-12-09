export type SubscriptionPlanId = 'starter' | 'pro' | 'enterprise';

export type SubscriptionStatus = 'active' | 'trial' | 'past_due' | 'cancelled' | 'expired';

export type SubscriptionBillingCycle = 'monthly' | 'yearly';

export type SubscriptionFeatureKey =
  | 'qr_ordering'
  | 'menu_management'
  | 'table_management'
  | 'billing_pos'
  | 'waiter_dashboard'
  | 'kitchen_kds'
  | 'inventory'
  | 'promotions_marketing'
  | 'reservations_crm'
  | 'reports_analytics'
  | 'multi_branch'
  | 'audit_logs'
  | 'automation_intelligence';

export interface SubscriptionFeatureMeta {
  key: SubscriptionFeatureKey;
  label: string;
  description: string;
  category: 'Core Operations' | 'Kitchen & Growth' | 'Enterprise Governance';
  minPlan: SubscriptionPlanId;
}

export const SUBSCRIPTION_FEATURES_CATALOG: SubscriptionFeatureMeta[] = [
  {
    key: 'qr_ordering',
    label: 'QR Ordering & Play Zone',
    description: 'Table QR scanning, customer menu, shared group cart & Play Zone lounge',
    category: 'Core Operations',
    minPlan: 'starter',
  },
  {
    key: 'menu_management',
    label: 'Digital Menu Studio',
    description: 'Categories, variants, add-ons, combos & dietary filters',
    category: 'Core Operations',
    minPlan: 'starter',
  },
  {
    key: 'table_management',
    label: 'Tables, Floor & Waitlist',
    description: 'Floor plan tables, QR cards & entrance waitlist queue desk',
    category: 'Core Operations',
    minPlan: 'starter',
  },
  {
    key: 'billing_pos',
    label: 'POS Billing & Invoices',
    description: 'Table billing, cash/UPI/card settlements & verified GST receipts',
    category: 'Core Operations',
    minPlan: 'starter',
  },
  {
    key: 'waiter_dashboard',
    label: 'Waiter Floor & Alerts',
    description: 'Waiter Matrix dashboard, mobile companion alerts & 1-Tap requests',
    category: 'Core Operations',
    minPlan: 'starter',
  },
  {
    key: 'kitchen_kds',
    label: 'Kitchen Display System (KDS)',
    description: 'Live kitchen queues, station routing, prep timers & chef performance',
    category: 'Kitchen & Growth',
    minPlan: 'pro',
  },
  {
    key: 'inventory',
    label: 'Inventory & Stock Control',
    description: 'Raw ingredient ledger, auto deductions & vendor purchase orders',
    category: 'Kitchen & Growth',
    minPlan: 'pro',
  },
  {
    key: 'promotions_marketing',
    label: 'Promotions, Campaigns & Rewards',
    description: 'Discount coupons, Play Zone reward vouchers & marketing campaigns',
    category: 'Kitchen & Growth',
    minPlan: 'pro',
  },
  {
    key: 'reservations_crm',
    label: 'Reservations & Customer CRM',
    description: 'Table bookings ledger, diner CRM, reviews & feedback resolution',
    category: 'Kitchen & Growth',
    minPlan: 'pro',
  },
  {
    key: 'reports_analytics',
    label: 'Advanced Reports & Analytics',
    description: 'Item performance, sales breakdowns, tax reports & CSV exports',
    category: 'Kitchen & Growth',
    minPlan: 'pro',
  },
  {
    key: 'multi_branch',
    label: 'Multi-Branch & Transfers',
    description: 'Manage multiple outlets, branch selectors & cross-branch stock transfers',
    category: 'Enterprise Governance',
    minPlan: 'enterprise',
  },
  {
    key: 'audit_logs',
    label: 'Security & Immutable Audit Logs',
    description: 'Staff activity trails, voids, bill edits & compliance inspection',
    category: 'Enterprise Governance',
    minPlan: 'enterprise',
  },
  {
    key: 'automation_intelligence',
    label: 'Automation & Strategy AI',
    description: 'Automated workflows, menu engineering intelligence & strategy center',
    category: 'Enterprise Governance',
    minPlan: 'enterprise',
  },
];

export interface SubscriptionPlanMeta {
  id: SubscriptionPlanId;
  name: string;
  tagline: string;
  badge: string;
  monthlyPriceInr: number;
  yearlyPriceInr: number;
  maxBranches: number;
  maxTables: number;
  maxStaff: number;
  features: SubscriptionFeatureKey[];
  highlights: string[];
}

export const SUBSCRIPTION_PLANS: Record<SubscriptionPlanId, SubscriptionPlanMeta> = {
  starter: {
    id: 'starter',
    name: 'Starter',
    tagline: 'Single-location QR ordering, digital menu, waiter alerts & POS billing.',
    badge: 'Single Location',
    monthlyPriceInr: 999,
    yearlyPriceInr: 9990,
    maxBranches: 1,
    maxTables: 20,
    maxStaff: 10,
    features: [
      'qr_ordering',
      'menu_management',
      'table_management',
      'billing_pos',
      'waiter_dashboard',
    ],
    highlights: [
      'Up to 20 dining tables & 10 staff logins',
      'Table QR ordering, Group Cart & 1-Tap Waiter calls',
      'Waiter Floor Matrix + Waiter Mobile alerts',
      'Billing POS, verified GST invoices & Play Zone',
    ],
  },
  pro: {
    id: 'pro',
    name: 'Pro',
    tagline: 'Synchronized KDS kitchen displays, inventory, promotions, CRM & reports.',
    badge: 'Most Popular',
    monthlyPriceInr: 2499,
    yearlyPriceInr: 24990,
    maxBranches: 3,
    maxTables: 80,
    maxStaff: 50,
    features: [
      'qr_ordering',
      'menu_management',
      'table_management',
      'billing_pos',
      'waiter_dashboard',
      'kitchen_kds',
      'inventory',
      'promotions_marketing',
      'reservations_crm',
      'reports_analytics',
    ],
    highlights: [
      'Everything in Starter + up to 80 tables & 3 outlets',
      'Live Kitchen Display System (KDS) & Chef stations',
      'Real-time Inventory, POs & Auto Stock Deductions',
      'Coupons, Play Zone Vouchers, Reservations & CRM',
      'Full Revenue, Item & Shift Analytics Reports',
    ],
  },
  enterprise: {
    id: 'enterprise',
    name: 'Enterprise',
    tagline: 'Multi-branch governance, stock transfers, audit logs & AI automation.',
    badge: 'Multi-Branch',
    monthlyPriceInr: 5999,
    yearlyPriceInr: 59990,
    maxBranches: 999,
    maxTables: 999,
    maxStaff: 999,
    features: [
      'qr_ordering',
      'menu_management',
      'table_management',
      'billing_pos',
      'waiter_dashboard',
      'kitchen_kds',
      'inventory',
      'promotions_marketing',
      'reservations_crm',
      'reports_analytics',
      'multi_branch',
      'audit_logs',
      'automation_intelligence',
    ],
    highlights: [
      'Everything in Pro with unlimited branches, tables & staff',
      'Multi-Outlet Switching & Cross-Branch Stock Transfers',
      'Immutable Security & Operational Audit Logs',
      'Automation Center, AI Menu Intelligence & Strategy Hub',
      'Dedicated Priority Support & Custom Overrides',
    ],
  },
};

export const ORDERED_PLAN_IDS: SubscriptionPlanId[] = ['starter', 'pro', 'enterprise'];

export function normalizePlanId(raw: unknown): SubscriptionPlanId {
  const s = String(raw || '').trim().toLowerCase();
  if (s === 'starter' || s === 'basic' || s === 'free') return 'starter';
  if (s === 'enterprise' || s === 'scale' || s === 'unlimited') return 'enterprise';
  return 'pro';
}

export function normalizeSubscriptionStatus(raw: unknown): SubscriptionStatus {
  const s = String(raw || '').trim().toLowerCase();
  if (s === 'trial' || s === 'trialing') return 'trial';
  if (s === 'past_due' || s === 'past-due') return 'past_due';
  if (s === 'cancelled' || s === 'canceled') return 'cancelled';
  if (s === 'expired' || s === 'unpaid') return 'expired';
  return 'active';
}

export interface ResolvedTenantSubscription {
  planTier: SubscriptionPlanId;
  planMeta: SubscriptionPlanMeta;
  status: SubscriptionStatus;
  billingCycle: SubscriptionBillingCycle;
  currentPeriodStart: string | null;
  currentPeriodEnd: string | null;
  featureOverrides: Partial<Record<SubscriptionFeatureKey, boolean>>;
  enabledFeatures: Set<SubscriptionFeatureKey>;
  isExpired: boolean;
}

export function resolveTenantSubscription(tenant: Record<string, any> | null | undefined): ResolvedTenantSubscription {
  const subObj = tenant?.subscription && typeof tenant.subscription === 'object' ? tenant.subscription : {};
  const planTier = normalizePlanId(subObj.planTier || tenant?.planTier || 'pro');
  const status = normalizeSubscriptionStatus(
    subObj.status || tenant?.subscriptionStatus || tenant?.stripeSubscriptionStatus || 'active'
  );
  const billingCycle: SubscriptionBillingCycle =
    String(subObj.billingCycle || tenant?.billingCycle || '').toLowerCase() === 'yearly' ? 'yearly' : 'monthly';

  const currentPeriodStart =
    typeof (subObj.currentPeriodStart || tenant?.subscriptionStartAt) === 'string'
      ? (subObj.currentPeriodStart || tenant?.subscriptionStartAt)
      : null;
  const currentPeriodEnd =
    typeof (subObj.currentPeriodEnd || tenant?.subscriptionEndsAt) === 'string'
      ? (subObj.currentPeriodEnd || tenant?.subscriptionEndsAt)
      : null;

  const isExpired =
    status === 'expired' ||
    status === 'cancelled' ||
    (currentPeriodEnd ? new Date(currentPeriodEnd).getTime() < Date.now() && status !== 'trial' : false);

  const planMeta = SUBSCRIPTION_PLANS[planTier];
  const baseSet = new Set<SubscriptionFeatureKey>(planMeta.features);

  const rawOverrides = subObj.featureOverrides || tenant?.featureOverrides;
  const featureOverrides: Partial<Record<SubscriptionFeatureKey, boolean>> = {};
  if (rawOverrides && typeof rawOverrides === 'object') {
    for (const meta of SUBSCRIPTION_FEATURES_CATALOG) {
      if (typeof rawOverrides[meta.key] === 'boolean') {
        featureOverrides[meta.key] = rawOverrides[meta.key];
        if (rawOverrides[meta.key]) {
          baseSet.add(meta.key);
        } else {
          baseSet.delete(meta.key);
        }
      }
    }
  }

  return {
    planTier,
    planMeta,
    status,
    billingCycle,
    currentPeriodStart,
    currentPeriodEnd,
    featureOverrides,
    enabledFeatures: baseSet,
    isExpired,
  };
}

export function checkTenantFeatureAccess(
  tenant: Record<string, any> | null | undefined,
  feature: SubscriptionFeatureKey
): {
  allowed: boolean;
  currentPlan: SubscriptionPlanId;
  requiredPlan: SubscriptionPlanId;
  status: SubscriptionStatus;
  featureLabel: string;
} {
  const resolved = resolveTenantSubscription(tenant);
  const meta = SUBSCRIPTION_FEATURES_CATALOG.find((f) => f.key === feature);
  const requiredPlan = meta?.minPlan || 'pro';
  const featureLabel = meta?.label || feature;

  if (resolved.status === 'expired' || resolved.status === 'cancelled') {
    return {
      allowed: false,
      currentPlan: resolved.planTier,
      requiredPlan,
      status: resolved.status,
      featureLabel,
    };
  }

  return {
    allowed: resolved.enabledFeatures.has(feature),
    currentPlan: resolved.planTier,
    requiredPlan,
    status: resolved.status,
    featureLabel,
  };
}
