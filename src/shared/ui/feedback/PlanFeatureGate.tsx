import React from 'react';
import { useNavigate } from 'react-router-dom';
import { ArrowUpRight, Lock, Sparkles } from 'lucide-react';
import { useWorkspace } from '../../../context/WorkspaceContext';
import { useAuth } from '../../../context/AuthContext';
import {
  checkTenantFeatureAccess,
  SUBSCRIPTION_PLANS,
  SubscriptionFeatureKey,
} from '../../domain/subscription/plans';

interface PlanFeatureGateProps {
  feature: SubscriptionFeatureKey;
  children: React.ReactNode;
}

export const PlanFeatureGate: React.FC<PlanFeatureGateProps> = ({ feature, children }) => {
  const { workspace } = useWorkspace();
  const { role, user } = useAuth();
  const navigate = useNavigate();

  const normalizedRole = String(role || user?.role || '').toLowerCase();
  if (normalizedRole === 'super-admin' || normalizedRole === 'super_admin') {
    return <>{children}</>;
  }

  const access = checkTenantFeatureAccess(workspace?.tenant, feature);
  if (access.allowed) {
    return <>{children}</>;
  }

  const currentPlanName = SUBSCRIPTION_PLANS[access.currentPlan].name;
  const requiredPlanMeta = SUBSCRIPTION_PLANS[access.requiredPlan];
  const isOwner = normalizedRole === 'owner' || normalizedRole === 'admin';

  return (
    <div className="min-h-[65vh] flex items-center justify-center p-4 sm:p-8 text-left">
      <div className="max-w-lg w-full bg-white border border-[#E3DED5] rounded-3xl p-7 shadow-sm space-y-5">
        <div className="flex items-start justify-between gap-3">
          <div className="w-12 h-12 rounded-2xl bg-amber-50 border border-amber-200 flex items-center justify-center text-amber-600 shrink-0">
            <Lock className="w-6 h-6" />
          </div>
          <span className="px-3 py-1 rounded-full bg-[#FAF8F4] border border-[#E3DED5] text-[11px] font-extrabold uppercase tracking-wider text-[#5F675F]">
            Current Plan: {currentPlanName}
          </span>
        </div>

        <div className="space-y-1.5">
          <h2 className="text-xl font-black text-[#17202A]">
            {access.featureLabel} Requires {requiredPlanMeta.name}
          </h2>
          <p className="text-xs text-[#5F675F] leading-relaxed">
            Your workspace is currently on the <strong className="text-[#17202A]">{currentPlanName}</strong> plan (status:{' '}
            <strong className="uppercase">{access.status}</strong>). Upgrade to{' '}
            <strong className="text-[#12352D]">{requiredPlanMeta.name}</strong> or contact your Super Admin to unlock this dashboard.
          </p>
        </div>

        <div className="p-4 rounded-2xl bg-[#FAF8F4] border border-[#E3DED5] space-y-2">
          <div className="flex items-center justify-between text-xs font-extrabold text-[#17202A]">
            <span className="flex items-center gap-1.5">
              <Sparkles className="w-4 h-4 text-[#D94F2B]" />
              <span>{requiredPlanMeta.name} Plan Includes</span>
            </span>
            <span className="text-[#12352D]">₹{requiredPlanMeta.monthlyPriceInr.toLocaleString('en-IN')}/mo</span>
          </div>
          <ul className="space-y-1 text-[11px] text-[#5F675F]">
            {requiredPlanMeta.highlights.slice(0, 4).map((h) => (
              <li key={h}>• {h}</li>
            ))}
          </ul>
        </div>

        <div className="flex flex-wrap items-center gap-2.5 pt-1">
          {isOwner ? (
            <button
              type="button"
              onClick={() => navigate('/owner/subscription')}
              className="flex-1 py-3 px-4 rounded-xl bg-[#D94F2B] hover:bg-[#C2411F] text-white text-xs font-extrabold inline-flex items-center justify-center gap-1.5 cursor-pointer transition-colors"
            >
              <span>Manage &amp; Upgrade Subscription</span>
              <ArrowUpRight className="w-4 h-4" />
            </button>
          ) : (
            <div className="w-full p-3 rounded-xl bg-amber-50 border border-amber-200 text-[11px] font-bold text-amber-900">
              Ask your Restaurant Owner to upgrade to {requiredPlanMeta.name} on the Subscription page.
            </div>
          )}
          <button
            type="button"
            onClick={() => navigate(-1)}
            className="py-3 px-4 rounded-xl bg-white border border-[#E3DED5] hover:bg-[#FAF8F4] text-xs font-bold text-[#17202A] cursor-pointer"
          >
            Go Back
          </button>
        </div>
      </div>
    </div>
  );
};

export default PlanFeatureGate;
