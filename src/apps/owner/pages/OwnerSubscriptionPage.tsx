import React, { useEffect, useState } from 'react';
import {
  Check,
  CheckCircle2,
  Clock,
  Crown,
  Lock,
  RefreshCw,
  ShieldCheck,
  Sparkles,
  Zap,
} from 'lucide-react';
import toast from 'react-hot-toast';
import { useAuth } from '../../../context/AuthContext';
import { useWorkspace } from '../../../context/WorkspaceContext';
import {
  ORDERED_PLAN_IDS,
  resolveTenantSubscription,
  SUBSCRIPTION_FEATURES_CATALOG,
  SUBSCRIPTION_PLANS,
  SubscriptionBillingCycle,
  SubscriptionPlanId,
} from '../../../shared/domain/subscription/plans';
import {
  fetchOwnerSubscription,
  ISubscriptionLogEntry,
  subscribeOwnerPlan,
} from '../../../shared/services/subscriptionService';

interface OwnerSubscriptionPageProps {
  previewOnly?: boolean;
  previewTenant?: Record<string, any> | null;
}

export const OwnerSubscriptionPage: React.FC<OwnerSubscriptionPageProps> = ({
  previewOnly = false,
  previewTenant = null,
}) => {
  const { user } = useAuth();
  const { workspace, revalidate } = useWorkspace();
  const [billingCycle, setBillingCycle] = useState<SubscriptionBillingCycle>('monthly');
  const [serverSub, setServerSub] = useState<any>(null);
  const [logs, setLogs] = useState<ISubscriptionLogEntry[]>([]);
  const [loading, setLoading] = useState(!previewOnly);
  const [subscribingPlan, setSubscribingPlan] = useState<SubscriptionPlanId | null>(null);

  const loadSubscription = async () => {
    if (previewOnly) return;
    setLoading(true);
    try {
      const data = await fetchOwnerSubscription(user?.tenantId || workspace?.tenant?.id);
      setServerSub(data.subscription);
      setBillingCycle(data.subscription.billingCycle || 'monthly');
      setLogs(data.logs || []);
    } catch {
      // Fall back gracefully to workspace tenant snapshot
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadSubscription();
  }, [previewOnly, user?.tenantId]);

  const effectiveTenant = previewOnly
    ? previewTenant || { name: 'Sample Restaurant', planTier: 'pro', subscriptionStatus: 'active' }
    : {
        ...(workspace?.tenant || {}),
        ...(serverSub
          ? {
              planTier: serverSub.planTier,
              subscriptionStatus: serverSub.status,
              billingCycle: serverSub.billingCycle,
              subscriptionEndsAt: serverSub.currentPeriodEnd,
              featureOverrides: serverSub.featureOverrides,
              subscription: serverSub,
            }
          : {}),
      };

  const resolved = resolveTenantSubscription(effectiveTenant);

  const handleSelectPlan = async (planId: SubscriptionPlanId) => {
    if (previewOnly) {
      toast('Super Admin Preview Mode — use the Subscriptions table to change a tenant plan.', {
        id: 'preview-sub-note',
      });
      return;
    }

    setSubscribingPlan(planId);
    try {
      const res = await subscribeOwnerPlan({
        tenantId: user?.tenantId || workspace?.tenant?.id,
        planTier: planId,
        billingCycle,
      });
      toast.success(res?.message || `Activated ${SUBSCRIPTION_PLANS[planId].name} plan!`);
      await Promise.all([loadSubscription(), revalidate()]);
    } catch (err: any) {
      toast.error(err?.message || 'Unable to update subscription right now.');
    } finally {
      setSubscribingPlan(null);
    }
  };

  return (
    <div className="max-w-6xl mx-auto space-y-6 pb-16 text-left">
      {/* Header & Current Plan Summary */}
      <div className="bg-white border border-[#E3DED5] rounded-3xl p-6 shadow-xs flex flex-col lg:flex-row lg:items-center justify-between gap-4">
        <div className="space-y-1.5">
          <div className="inline-flex items-center gap-1.5 px-3 py-1 rounded-full bg-[#FAF8F4] border border-[#E3DED5] text-[10px] font-extrabold uppercase tracking-wider text-[#12352D]">
            <Crown className="w-3.5 h-3.5 text-[#D94F2B]" />
            <span>
              {previewOnly ? 'Owner Subscription Portal Preview' : 'Restaurant SaaS Subscription'}
            </span>
          </div>
          <h1 className="text-2xl font-serif font-bold text-[#17202A] tracking-tight">
            Subscription Plan &amp; Dashboard Access
          </h1>
          <p className="text-xs text-[#5F675F] max-w-2xl">
            Your active subscription determines which operational dashboards, Kitchen Display System (KDS), Inventory, CRM, and Multi-Branch tools are unlocked for your team.
          </p>
        </div>

        <div className="p-4 rounded-2xl bg-[#FAF8F4] border border-[#E3DED5] min-w-[260px] space-y-1.5">
          <div className="flex items-center justify-between gap-2">
            <span className="text-[10px] font-extrabold uppercase tracking-wider text-[#5F675F]">
              Current Plan
            </span>
            <span
              className={`px-2 py-0.5 rounded-full text-[10px] font-extrabold uppercase ${
                resolved.status === 'active'
                  ? 'bg-emerald-100 text-emerald-800'
                  : resolved.status === 'trial'
                  ? 'bg-amber-100 text-amber-800'
                  : 'bg-rose-100 text-rose-800'
              }`}
            >
              {resolved.status}
            </span>
          </div>
          <div className="flex items-baseline justify-between">
            <span className="text-xl font-black text-[#17202A]">{resolved.planMeta.name}</span>
            <span className="text-xs font-bold text-[#12352D]">
              {resolved.enabledFeatures.size}/{SUBSCRIPTION_FEATURES_CATALOG.length} Dashboards
            </span>
          </div>
          {resolved.currentPeriodEnd && (
            <p className="text-[11px] text-[#5F675F] flex items-center gap-1">
              <Clock className="w-3 h-3" />
              <span>
                Valid until{' '}
                {new Date(resolved.currentPeriodEnd).toLocaleDateString('en-IN', {
                  day: '2-digit',
                  month: 'short',
                  year: 'numeric',
                })}
              </span>
            </p>
          )}
        </div>
      </div>

      {/* Billing Cycle Toggle */}
      <div className="flex items-center justify-between flex-wrap gap-3">
        <div className="inline-flex items-center gap-1.5 bg-white border border-[#E3DED5] p-1 rounded-xl">
          <button
            type="button"
            onClick={() => setBillingCycle('monthly')}
            className={`px-4 py-1.5 rounded-lg text-xs font-extrabold cursor-pointer transition-colors ${
              billingCycle === 'monthly' ? 'bg-[#12352D] text-white' : 'text-[#5F675F]'
            }`}
          >
            Monthly Billing
          </button>
          <button
            type="button"
            onClick={() => setBillingCycle('yearly')}
            className={`px-4 py-1.5 rounded-lg text-xs font-extrabold cursor-pointer transition-colors ${
              billingCycle === 'yearly' ? 'bg-[#12352D] text-white' : 'text-[#5F675F]'
            }`}
          >
            Yearly Billing (2 Months Free)
          </button>
        </div>

        {!previewOnly && (
          <button
            type="button"
            onClick={loadSubscription}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-white border border-[#E3DED5] text-xs font-bold text-[#17202A] hover:bg-[#FAF8F4] cursor-pointer"
          >
            <RefreshCw className={`w-3.5 h-3.5 ${loading ? 'animate-spin' : ''}`} />
            <span>Refresh Status</span>
          </button>
        )}
      </div>

      {/* 3 Plan Cards */}
      <div className="grid grid-cols-1 md:grid-cols-3 gap-5">
        {ORDERED_PLAN_IDS.map((planId) => {
          const plan = SUBSCRIPTION_PLANS[planId];
          const isCurrent = resolved.planTier === planId && resolved.status !== 'expired' && resolved.status !== 'cancelled';
          const price = billingCycle === 'yearly' ? plan.yearlyPriceInr : plan.monthlyPriceInr;
          const periodLabel = billingCycle === 'yearly' ? '/year' : '/month';
          const isPopular = planId === 'pro';

          return (
            <div
              key={planId}
              className={`bg-white rounded-3xl p-6 border flex flex-col justify-between space-y-5 transition-all ${
                isCurrent
                  ? 'border-[#16A34A] ring-2 ring-[#16A34A]/15 shadow-sm'
                  : isPopular
                  ? 'border-[#D94F2B] shadow-md'
                  : 'border-[#E3DED5] shadow-xs'
              }`}
            >
              <div className="space-y-4">
                <div className="flex items-center justify-between gap-2">
                  <span className="text-lg font-black text-[#17202A]">{plan.name}</span>
                  <span
                    className={`px-2.5 py-0.5 rounded-full text-[10px] font-extrabold uppercase ${
                      isCurrent
                        ? 'bg-emerald-100 text-emerald-800'
                        : isPopular
                        ? 'bg-[#FFF0EB] text-[#D94F2B]'
                        : 'bg-[#FAF8F4] text-[#5F675F]'
                    }`}
                  >
                    {isCurrent ? 'Active Plan' : plan.badge}
                  </span>
                </div>

                <p className="text-xs text-[#5F675F] min-h-[34px]">{plan.tagline}</p>

                <div className="flex items-baseline gap-1 pt-1">
                  <span className="text-3xl font-black text-[#17202A] tabular-nums">
                    ₹{price.toLocaleString('en-IN')}
                  </span>
                  <span className="text-xs font-bold text-[#5F675F]">{periodLabel}</span>
                </div>

                <ul className="space-y-2 pt-2 border-t border-[#F0EDE6]">
                  {plan.highlights.map((h) => (
                    <li key={h} className="flex items-start gap-2 text-xs text-[#17202A]">
                      <Check className="w-4 h-4 text-[#16A34A] shrink-0 mt-0.5" />
                      <span>{h}</span>
                    </li>
                  ))}
                </ul>
              </div>

              <button
                type="button"
                disabled={isCurrent || subscribingPlan !== null}
                onClick={() => handleSelectPlan(planId)}
                className={`w-full py-3 rounded-xl text-xs font-extrabold transition-all flex items-center justify-center gap-1.5 cursor-pointer ${
                  isCurrent
                    ? 'bg-emerald-50 border border-emerald-200 text-emerald-800 cursor-default'
                    : isPopular
                    ? 'bg-[#D94F2B] hover:bg-[#C2411F] text-white shadow-sm'
                    : 'bg-[#12352D] hover:bg-[#0D2822] text-white'
                }`}
              >
                {isCurrent ? (
                  <>
                    <CheckCircle2 className="w-4 h-4" />
                    <span>Current Plan Active</span>
                  </>
                ) : subscribingPlan === planId ? (
                  <span>Activating Plan...</span>
                ) : (
                  <>
                    <Zap className="w-4 h-4" />
                    <span>{`Choose ${plan.name}`}</span>
                  </>
                )}
              </button>
            </div>
          );
        })}
      </div>

      {/* Dashboard & Feature Matrix */}
      <div className="bg-white border border-[#E3DED5] rounded-3xl p-6 space-y-4 shadow-xs">
        <div className="flex items-center justify-between flex-wrap gap-2">
          <div>
            <h2 className="text-sm font-extrabold text-[#17202A] flex items-center gap-2">
              <ShieldCheck className="w-4 h-4 text-[#16A34A]" />
              <span>Included Dashboards &amp; Modules for This Workspace</span>
            </h2>
            <p className="text-[11px] text-[#5F675F] mt-0.5">
              Reflects your current plan tier plus any custom overrides granted by SpiralDine Super Admin.
            </p>
          </div>
          <span className="text-xs font-extrabold text-[#12352D] bg-[#FAF8F4] px-3 py-1 rounded-full border border-[#E3DED5]">
            {resolved.enabledFeatures.size} Unlocked
          </span>
        </div>

        <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-2.5">
          {SUBSCRIPTION_FEATURES_CATALOG.map((feat) => {
            const enabled = resolved.enabledFeatures.has(feat.key) && !resolved.isExpired;
            const overrideVal = resolved.featureOverrides[feat.key];
            return (
              <div
                key={feat.key}
                className={`p-3 rounded-2xl border flex items-start justify-between gap-2 ${
                  enabled
                    ? 'bg-emerald-50/70 border-emerald-200'
                    : 'bg-[#FAF8F4] border-[#E3DED5] opacity-80'
                }`}
              >
                <div className="space-y-0.5 min-w-0">
                  <p className="text-xs font-extrabold text-[#17202A] truncate">{feat.label}</p>
                  <p className="text-[10.5px] text-[#5F675F] leading-snug">{feat.description}</p>
                  <div className="flex items-center gap-1.5 pt-1">
                    <span className="text-[9px] font-extrabold uppercase px-1.5 py-0.5 rounded bg-white border border-[#E3DED5] text-[#5F675F]">
                      {SUBSCRIPTION_PLANS[feat.minPlan].name}+
                    </span>
                    {overrideVal !== undefined && (
                      <span className="text-[9px] font-extrabold uppercase px-1.5 py-0.5 rounded bg-amber-100 text-amber-800 flex items-center gap-0.5">
                        <Sparkles className="w-2.5 h-2.5" />
                        Admin Override
                      </span>
                    )}
                  </div>
                </div>
                {enabled ? (
                  <CheckCircle2 className="w-4 h-4 text-emerald-600 shrink-0 mt-0.5" />
                ) : (
                  <Lock className="w-4 h-4 text-[#9E9E9E] shrink-0 mt-0.5" />
                )}
              </div>
            );
          })}
        </div>
      </div>

      {/* Subscription Billing & Change History */}
      {!previewOnly && logs.length > 0 && (
        <div className="bg-white border border-[#E3DED5] rounded-3xl p-6 space-y-3 shadow-xs">
          <h3 className="text-sm font-extrabold text-[#17202A]">Subscription Activity History</h3>
          <div className="divide-y divide-[#F0EDE6]">
            {logs.slice(0, 8).map((log) => (
              <div key={log.id} className="py-2.5 flex items-center justify-between gap-3 text-xs">
                <div>
                  <p className="font-extrabold text-[#17202A]">
                    {log.planName || log.planTier} ({log.billingCycle}) —{' '}
                    <span className="uppercase">{log.subscriptionStatus}</span>
                  </p>
                  <p className="text-[11px] text-[#5F675F]">{log.notes || 'Subscription update'}</p>
                </div>
                <span className="text-[11px] text-[#5F675F] shrink-0">
                  {new Date(log.createdAt).toLocaleDateString('en-IN', {
                    day: '2-digit',
                    month: 'short',
                    year: 'numeric',
                  })}
                </span>
              </div>
            ))}
          </div>
        </div>
      )}
    </div>
  );
};

export default OwnerSubscriptionPage;
