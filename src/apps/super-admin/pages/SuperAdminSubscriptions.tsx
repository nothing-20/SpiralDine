import React, { useEffect, useMemo, useState } from 'react';
import {
  CheckCircle2,
  Clock,
  Crown,
  Edit3,
  Eye,
  History,
  Lock,
  RefreshCw,
  Search,
  ShieldCheck,
  Sparkles,
  Unlock,
  X,
} from 'lucide-react';
import toast from 'react-hot-toast';
import {
  ORDERED_PLAN_IDS,
  SUBSCRIPTION_FEATURES_CATALOG,
  SUBSCRIPTION_PLANS,
  SubscriptionBillingCycle,
  SubscriptionFeatureKey,
  SubscriptionPlanId,
  SubscriptionStatus,
} from '../../../shared/domain/subscription/plans';
import {
  fetchAllTenantSubscriptions,
  fetchTenantSubscriptionLogs,
  ISubscriptionLogEntry,
  ISuperAdminSubscriptionRow,
  updateTenantSubscriptionByAdmin,
} from '../../../shared/services/subscriptionService';
import OwnerSubscriptionPage from '../../owner/pages/OwnerSubscriptionPage';

const STATUS_OPTIONS: Array<{ value: SubscriptionStatus; label: string }> = [
  { value: 'active', label: 'Active' },
  { value: 'trial', label: 'Trial' },
  { value: 'past_due', label: 'Past Due' },
  { value: 'cancelled', label: 'Cancelled' },
  { value: 'expired', label: 'Expired' },
];

export const SuperAdminSubscriptions: React.FC = () => {
  const [activeView, setActiveView] = useState<'manage' | 'preview'>('manage');
  const [rows, setRows] = useState<ISuperAdminSubscriptionRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [searchQuery, setSearchQuery] = useState('');
  const [planFilter, setPlanFilter] = useState<string>('all');
  const [statusFilter, setStatusFilter] = useState<string>('all');

  // Preview target restaurant
  const [previewTenantId, setPreviewTenantId] = useState<string>('');

  // Manual Edit Modal state
  const [editingRow, setEditingRow] = useState<ISuperAdminSubscriptionRow | null>(null);
  const [editPlan, setEditPlan] = useState<SubscriptionPlanId>('pro');
  const [editStatus, setEditStatus] = useState<SubscriptionStatus>('active');
  const [editCycle, setEditCycle] = useState<SubscriptionBillingCycle>('monthly');
  const [editEndDate, setEditEndDate] = useState<string>('');
  const [editOverrides, setEditOverrides] = useState<Partial<Record<SubscriptionFeatureKey, boolean>>>({});
  const [editNotes, setEditNotes] = useState<string>('');
  const [saving, setSaving] = useState(false);
  const [tenantLogs, setTenantLogs] = useState<ISubscriptionLogEntry[]>([]);
  const [loadingLogs, setLoadingLogs] = useState(false);

  const loadSubscriptions = async () => {
    setLoading(true);
    try {
      const list = await fetchAllTenantSubscriptions();
      setRows(list);
      if (!previewTenantId && list.length > 0) {
        setPreviewTenantId(list[0].tenantId);
      }
    } catch (err: any) {
      toast.error(err?.message || 'Failed to load restaurant subscriptions.');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadSubscriptions();
  }, []);

  const openEditor = async (row: ISuperAdminSubscriptionRow) => {
    setEditingRow(row);
    setEditPlan(row.planTier);
    setEditStatus(row.subscriptionStatus);
    setEditCycle(row.billingCycle);
    setEditEndDate(
      row.currentPeriodEnd
        ? new Date(row.currentPeriodEnd).toISOString().slice(0, 10)
        : new Date(Date.now() + 30 * 24 * 60 * 60 * 1000).toISOString().slice(0, 10)
    );
    setEditOverrides({ ...(row.featureOverrides || {}) });
    setEditNotes(row.subscriptionNotes || '');
    setLoadingLogs(true);
    try {
      const logs = await fetchTenantSubscriptionLogs(row.tenantId);
      setTenantLogs(logs);
    } finally {
      setLoadingLogs(false);
    }
  };

  const applyExtendDays = (days: number) => {
    const baseMs = editEndDate ? Math.max(Date.now(), new Date(editEndDate).getTime()) : Date.now();
    const nextDate = new Date(baseMs + days * 24 * 60 * 60 * 1000).toISOString().slice(0, 10);
    setEditEndDate(nextDate);
  };

  const setOverrideState = (key: SubscriptionFeatureKey, val: 'default' | true | false) => {
    setEditOverrides((prev) => {
      const next = { ...prev };
      if (val === 'default') {
        delete next[key];
      } else {
        next[key] = val;
      }
      return next;
    });
  };

  const handleSaveManualUpdate = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!editingRow) return;
    setSaving(true);
    try {
      const res = await updateTenantSubscriptionByAdmin({
        tenantId: editingRow.tenantId,
        planTier: editPlan,
        subscriptionStatus: editStatus,
        billingCycle: editCycle,
        currentPeriodEnd: editEndDate ? new Date(`${editEndDate}T23:59:59.000Z`).toISOString() : undefined,
        featureOverrides: editOverrides,
        notes: editNotes.trim(),
      });
      toast.success(res?.message || `Updated ${editingRow.name} subscription!`);
      setEditingRow(null);
      await loadSubscriptions();
    } catch (err: any) {
      toast.error(err?.message || 'Could not update subscription.');
    } finally {
      setSaving(false);
    }
  };

  const metrics = useMemo(() => {
    let activeCount = 0;
    let trialCount = 0;
    let inactiveCount = 0;
    let mrr = 0;
    const planCounts: Record<SubscriptionPlanId, number> = { starter: 0, pro: 0, enterprise: 0 };

    for (const r of rows) {
      planCounts[r.planTier] = (planCounts[r.planTier] || 0) + 1;
      if (r.subscriptionStatus === 'active') {
        activeCount++;
        const monthlyEq = r.billingCycle === 'yearly' ? Math.round(r.yearlyPriceInr / 12) : r.monthlyPriceInr;
        mrr += monthlyEq;
      } else if (r.subscriptionStatus === 'trial') {
        trialCount++;
      } else {
        inactiveCount++;
      }
    }

    return { activeCount, trialCount, inactiveCount, mrr, planCounts };
  }, [rows]);

  const filtered = useMemo(() => {
    const q = searchQuery.toLowerCase().trim();
    return rows.filter((r) => {
      if (planFilter !== 'all' && r.planTier !== planFilter) return false;
      if (statusFilter !== 'all' && r.subscriptionStatus !== statusFilter) return false;
      if (!q) return true;
      return (
        r.name.toLowerCase().includes(q) ||
        r.tenantId.toLowerCase().includes(q) ||
        r.ownerEmail.toLowerCase().includes(q) ||
        r.city.toLowerCase().includes(q)
      );
    });
  }, [rows, searchQuery, planFilter, statusFilter]);

  const previewRow = rows.find((r) => r.tenantId === previewTenantId) || rows[0] || null;

  return (
    <div className="space-y-6 text-left pb-16">
      {/* Page Header & View Switcher */}
      <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold font-display text-white flex items-center gap-2">
            <Crown className="w-6 h-6 text-primary" />
            <span>Restaurant Subscriptions &amp; Feature Control</span>
          </h1>
          <p className="text-xs text-slate-400 mt-1">
            Inspect the owner subscription storefront, monitor plan tiers, and manually override plans or unlocked dashboards.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <div className="inline-flex bg-[#0A0F17] border border-slate-800 p-1 rounded-xl">
            <button
              type="button"
              onClick={() => setActiveView('manage')}
              className={`px-3.5 py-1.5 rounded-lg text-xs font-bold transition-colors cursor-pointer ${
                activeView === 'manage' ? 'bg-primary text-white' : 'text-slate-400 hover:text-white'
              }`}
            >
              Manage Subscriptions ({rows.length})
            </button>
            <button
              type="button"
              onClick={() => setActiveView('preview')}
              className={`px-3.5 py-1.5 rounded-lg text-xs font-bold transition-colors cursor-pointer inline-flex items-center gap-1.5 ${
                activeView === 'preview' ? 'bg-primary text-white' : 'text-slate-400 hover:text-white'
              }`}
            >
              <Eye className="w-3.5 h-3.5" />
              <span>Owner Subscription Page Preview</span>
            </button>
          </div>

          <button
            type="button"
            onClick={loadSubscriptions}
            className="p-2 rounded-xl bg-[#0A0F17] border border-slate-800 text-slate-300 hover:text-white cursor-pointer"
            title="Refresh subscriptions"
          >
            <RefreshCw className={`w-4 h-4 ${loading ? 'animate-spin' : ''}`} />
          </button>
        </div>
      </div>

      {/* View 1: Manage All Restaurant Subscriptions */}
      {activeView === 'manage' ? (
        <>
          {/* KPI Summary */}
          <div className="grid grid-cols-2 lg:grid-cols-4 gap-3.5">
            <div className="p-4 rounded-2xl bg-[#0A0F17] border border-slate-800">
              <span className="text-[10px] font-bold uppercase tracking-wider text-slate-400 block">
                Est. Subscription MRR
              </span>
              <span className="text-2xl font-black text-emerald-400 mt-1 block tabular-nums">
                ₹{metrics.mrr.toLocaleString('en-IN')}
              </span>
              <span className="text-[11px] text-slate-500">{metrics.activeCount} active subscriptions</span>
            </div>
            <div className="p-4 rounded-2xl bg-[#0A0F17] border border-slate-800">
              <span className="text-[10px] font-bold uppercase tracking-wider text-slate-400 block">
                Starter / Pro / Enterprise
              </span>
              <span className="text-xl font-black text-white mt-1 block tabular-nums">
                {metrics.planCounts.starter} / {metrics.planCounts.pro} / {metrics.planCounts.enterprise}
              </span>
              <span className="text-[11px] text-slate-500">Plan distribution</span>
            </div>
            <div className="p-4 rounded-2xl bg-[#0A0F17] border border-slate-800">
              <span className="text-[10px] font-bold uppercase tracking-wider text-slate-400 block">
                Trial Workspaces
              </span>
              <span className="text-2xl font-black text-amber-400 mt-1 block tabular-nums">
                {metrics.trialCount}
              </span>
              <span className="text-[11px] text-slate-500">Evaluation mode</span>
            </div>
            <div className="p-4 rounded-2xl bg-[#0A0F17] border border-slate-800">
              <span className="text-[10px] font-bold uppercase tracking-wider text-slate-400 block">
                Expired / Paused
              </span>
              <span className="text-2xl font-black text-rose-400 mt-1 block tabular-nums">
                {metrics.inactiveCount}
              </span>
              <span className="text-[11px] text-slate-500">Past due, cancelled, expired</span>
            </div>
          </div>

          {/* Search & Filters */}
          <div className="p-3.5 rounded-2xl bg-[#0A0F17] border border-slate-800 flex flex-col md:flex-row gap-3">
            <div className="relative flex-1">
              <Search className="w-4 h-4 absolute left-3 top-1/2 -translate-y-1/2 text-slate-500" />
              <input
                type="text"
                value={searchQuery}
                onChange={(e) => setSearchQuery(e.target.value)}
                placeholder="Search by restaurant, ID, owner email, city..."
                className="w-full pl-9 pr-4 py-2 bg-[#070B11] border border-slate-800 rounded-xl text-xs text-slate-100 placeholder-slate-500 outline-none focus:border-primary"
              />
            </div>
            <select
              value={planFilter}
              onChange={(e) => setPlanFilter(e.target.value)}
              className="px-3 py-2 bg-[#070B11] border border-slate-800 rounded-xl text-xs text-slate-200 outline-none"
            >
              <option value="all">All Plan Tiers</option>
              <option value="starter">Starter</option>
              <option value="pro">Pro</option>
              <option value="enterprise">Enterprise</option>
            </select>
            <select
              value={statusFilter}
              onChange={(e) => setStatusFilter(e.target.value)}
              className="px-3 py-2 bg-[#070B11] border border-slate-800 rounded-xl text-xs text-slate-200 outline-none"
            >
              <option value="all">All Statuses</option>
              {STATUS_OPTIONS.map((opt) => (
                <option key={opt.value} value={opt.value}>
                  {opt.label}
                </option>
              ))}
            </select>
          </div>

          {/* Table */}
          <div className="rounded-2xl bg-[#0A0F17] border border-slate-800 overflow-hidden">
            <div className="overflow-x-auto">
              <table className="w-full text-left border-collapse">
                <thead>
                  <tr className="border-b border-slate-800 text-[10px] font-bold uppercase tracking-wider text-slate-400 bg-[#070B11]/60">
                    <th className="py-3 px-4">Restaurant</th>
                    <th className="py-3 px-4">Plan Tier</th>
                    <th className="py-3 px-4">Status</th>
                    <th className="py-3 px-4">Dashboards</th>
                    <th className="py-3 px-4">Valid Until</th>
                    <th className="py-3 px-4 text-right">Manual Controls</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-800/70 text-xs">
                  {loading ? (
                    <tr>
                      <td colSpan={6} className="py-10 text-center text-slate-400">
                        Loading restaurant subscriptions...
                      </td>
                    </tr>
                  ) : filtered.length === 0 ? (
                    <tr>
                      <td colSpan={6} className="py-10 text-center text-slate-400">
                        No matching restaurant subscriptions found.
                      </td>
                    </tr>
                  ) : (
                    filtered.map((row) => {
                      const overrideCount = Object.keys(row.featureOverrides || {}).length;
                      return (
                        <tr key={row.tenantId} className="hover:bg-slate-900/40">
                          <td className="py-3.5 px-4">
                            <p className="font-bold text-white">{row.name}</p>
                            <p className="text-[11px] text-slate-400 font-mono">
                              {row.tenantId} {row.ownerEmail ? `· ${row.ownerEmail}` : ''}
                            </p>
                          </td>
                          <td className="py-3.5 px-4">
                            <span
                              className={`px-2.5 py-1 rounded-full text-[10px] font-extrabold uppercase ${
                                row.planTier === 'enterprise'
                                  ? 'bg-purple-500/15 text-purple-300 border border-purple-500/30'
                                  : row.planTier === 'pro'
                                  ? 'bg-emerald-500/15 text-emerald-300 border border-emerald-500/30'
                                  : 'bg-slate-800 text-slate-200 border border-slate-700'
                              }`}
                            >
                              {SUBSCRIPTION_PLANS[row.planTier].name} ({row.billingCycle})
                            </span>
                          </td>
                          <td className="py-3.5 px-4">
                            <span
                              className={`px-2.5 py-1 rounded-full text-[10px] font-extrabold uppercase ${
                                row.subscriptionStatus === 'active'
                                  ? 'bg-emerald-500/15 text-emerald-400'
                                  : row.subscriptionStatus === 'trial'
                                  ? 'bg-amber-500/15 text-amber-300'
                                  : 'bg-rose-500/15 text-rose-400'
                              }`}
                            >
                              {row.subscriptionStatus}
                            </span>
                          </td>
                          <td className="py-3.5 px-4">
                            <div className="flex items-center gap-1.5">
                              <span className="font-bold text-slate-200">
                                {row.enabledFeaturesCount}/{SUBSCRIPTION_FEATURES_CATALOG.length}
                              </span>
                              {overrideCount > 0 && (
                                <span className="px-1.5 py-0.5 rounded bg-amber-500/20 text-amber-300 text-[10px] font-bold">
                                  +{overrideCount} custom
                                </span>
                              )}
                            </div>
                          </td>
                          <td className="py-3.5 px-4 text-slate-300">
                            {row.currentPeriodEnd
                              ? new Date(row.currentPeriodEnd).toLocaleDateString('en-IN', {
                                  day: '2-digit',
                                  month: 'short',
                                  year: 'numeric',
                                })
                              : 'Unlimited / No End Set'}
                          </td>
                          <td className="py-3.5 px-4 text-right">
                            <div className="inline-flex items-center gap-2">
                              <button
                                type="button"
                                onClick={() => {
                                  setPreviewTenantId(row.tenantId);
                                  setActiveView('preview');
                                }}
                                className="px-2.5 py-1.5 rounded-lg bg-slate-800 hover:bg-slate-700 text-slate-200 text-[11px] font-bold cursor-pointer inline-flex items-center gap-1"
                              >
                                <Eye className="w-3 h-3" />
                                <span>Preview</span>
                              </button>
                              <button
                                type="button"
                                onClick={() => openEditor(row)}
                                className="px-3 py-1.5 rounded-lg bg-primary hover:bg-primary/90 text-white text-[11px] font-extrabold cursor-pointer inline-flex items-center gap-1"
                              >
                                <Edit3 className="w-3 h-3" />
                                <span>Change Plan</span>
                              </button>
                            </div>
                          </td>
                        </tr>
                      );
                    })
                  )}
                </tbody>
              </table>
            </div>
          </div>
        </>
      ) : (
        /* View 2: Inspect the exact Owner Subscription Page for any Tenant */
        <div className="space-y-4">
          <div className="p-4 rounded-2xl bg-[#0A0F17] border border-slate-800 flex flex-col sm:flex-row sm:items-center justify-between gap-3">
            <div>
              <p className="text-xs font-extrabold text-white">
                Inspecting Owner Subscription Storefront
              </p>
              <p className="text-[11px] text-slate-400">
                Select any restaurant to preview how its Owner sees current plan tiers, unlocked modules, and upgrade choices.
              </p>
            </div>
            <div className="flex items-center gap-2">
              <select
                value={previewTenantId}
                onChange={(e) => setPreviewTenantId(e.target.value)}
                className="px-3 py-2 rounded-xl bg-[#070B11] border border-slate-700 text-xs font-bold text-white outline-none"
              >
                {rows.map((r) => (
                  <option key={r.tenantId} value={r.tenantId}>
                    {r.name} ({SUBSCRIPTION_PLANS[r.planTier].name} · {r.subscriptionStatus})
                  </option>
                ))}
              </select>
              {previewRow && (
                <button
                  type="button"
                  onClick={() => openEditor(previewRow)}
                  className="px-3 py-2 rounded-xl bg-primary text-white text-xs font-extrabold cursor-pointer shrink-0"
                >
                  Edit This Tenant Plan
                </button>
              )}
            </div>
          </div>

          <div className="rounded-3xl bg-[#FAF8F4] p-4 sm:p-6 border border-slate-800">
            <OwnerSubscriptionPage
              previewOnly
              previewTenant={
                previewRow
                  ? {
                      name: previewRow.name,
                      planTier: previewRow.planTier,
                      subscriptionStatus: previewRow.subscriptionStatus,
                      billingCycle: previewRow.billingCycle,
                      subscriptionEndsAt: previewRow.currentPeriodEnd,
                      featureOverrides: previewRow.featureOverrides,
                    }
                  : null
              }
            />
          </div>
        </div>
      )}

      {/* Manual Subscription & Feature Override Modal */}
      {editingRow && (
        <div
          className="fixed inset-0 z-50 bg-black/75 backdrop-blur-xs flex items-center justify-center p-4"
          onClick={() => !saving && setEditingRow(null)}
        >
          <div
            onClick={(e) => e.stopPropagation()}
            className="bg-[#0A0F17] border border-slate-800 rounded-3xl w-full max-w-3xl max-h-[90vh] flex flex-col overflow-hidden shadow-2xl"
          >
            <div className="px-6 py-4 border-b border-slate-800 flex items-center justify-between shrink-0">
              <div>
                <h2 className="text-base font-black text-white flex items-center gap-2">
                  <Crown className="w-4 h-4 text-primary" />
                  <span>Manual Subscription Control — {editingRow.name}</span>
                </h2>
                <p className="text-[11px] text-slate-400 font-mono">{editingRow.tenantId}</p>
              </div>
              <button
                type="button"
                onClick={() => setEditingRow(null)}
                className="p-2 rounded-xl bg-slate-800 text-slate-300 hover:text-white cursor-pointer"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <form onSubmit={handleSaveManualUpdate} className="p-6 overflow-y-auto space-y-5 flex-1">
              {/* Plan, Status, Cycle */}
              <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
                <div>
                  <label className="text-[10px] font-bold uppercase text-slate-400 block mb-1">
                    Plan Tier
                  </label>
                  <select
                    value={editPlan}
                    onChange={(e) => setEditPlan(e.target.value as SubscriptionPlanId)}
                    className="w-full px-3 py-2.5 rounded-xl bg-[#070B11] border border-slate-700 text-xs font-bold text-white outline-none"
                  >
                    {ORDERED_PLAN_IDS.map((pid) => (
                      <option key={pid} value={pid}>
                        {SUBSCRIPTION_PLANS[pid].name} (₹{SUBSCRIPTION_PLANS[pid].monthlyPriceInr}/mo)
                      </option>
                    ))}
                  </select>
                </div>

                <div>
                  <label className="text-[10px] font-bold uppercase text-slate-400 block mb-1">
                    Subscription Status
                  </label>
                  <select
                    value={editStatus}
                    onChange={(e) => setEditStatus(e.target.value as SubscriptionStatus)}
                    className="w-full px-3 py-2.5 rounded-xl bg-[#070B11] border border-slate-700 text-xs font-bold text-white outline-none"
                  >
                    {STATUS_OPTIONS.map((opt) => (
                      <option key={opt.value} value={opt.value}>
                        {opt.label}
                      </option>
                    ))}
                  </select>
                </div>

                <div>
                  <label className="text-[10px] font-bold uppercase text-slate-400 block mb-1">
                    Billing Cycle
                  </label>
                  <select
                    value={editCycle}
                    onChange={(e) => setEditCycle(e.target.value as SubscriptionBillingCycle)}
                    className="w-full px-3 py-2.5 rounded-xl bg-[#070B11] border border-slate-700 text-xs font-bold text-white outline-none"
                  >
                    <option value="monthly">Monthly</option>
                    <option value="yearly">Yearly</option>
                  </select>
                </div>
              </div>

              {/* Expiry Date + Quick Extend */}
              <div className="p-4 rounded-2xl bg-[#070B11] border border-slate-800 space-y-2.5">
                <div className="flex items-center justify-between flex-wrap gap-2">
                  <label className="text-[10px] font-bold uppercase text-slate-400 flex items-center gap-1.5">
                    <Clock className="w-3.5 h-3.5 text-primary" />
                    <span>Subscription Valid Until</span>
                  </label>
                  <div className="flex items-center gap-1.5">
                    {[
                      { label: '+30 Days', days: 30 },
                      { label: '+90 Days', days: 90 },
                      { label: '+1 Year', days: 365 },
                    ].map((preset) => (
                      <button
                        key={preset.label}
                        type="button"
                        onClick={() => applyExtendDays(preset.days)}
                        className="px-2.5 py-1 rounded-lg bg-slate-800 hover:bg-slate-700 text-[10px] font-bold text-slate-200 cursor-pointer"
                      >
                        {preset.label}
                      </button>
                    ))}
                  </div>
                </div>
                <input
                  type="date"
                  value={editEndDate}
                  onChange={(e) => setEditEndDate(e.target.value)}
                  className="w-full sm:w-64 px-3 py-2 rounded-xl bg-[#0A0F17] border border-slate-700 text-xs font-bold text-white outline-none"
                />
              </div>

              {/* Granular Dashboard & Feature Access Overrides */}
              <div className="space-y-2.5">
                <div className="flex items-center justify-between">
                  <span className="text-xs font-extrabold text-white flex items-center gap-1.5">
                    <ShieldCheck className="w-4 h-4 text-emerald-400" />
                    <span>Dashboard &amp; Feature Overrides (Per Restaurant)</span>
                  </span>
                  <button
                    type="button"
                    onClick={() => setEditOverrides({})}
                    className="text-[11px] font-bold text-slate-400 hover:text-white cursor-pointer"
                  >
                    Reset All to Plan Default
                  </button>
                </div>

                <div className="grid grid-cols-1 md:grid-cols-2 gap-2">
                  {SUBSCRIPTION_FEATURES_CATALOG.map((feat) => {
                    const planIncludes = SUBSCRIPTION_PLANS[editPlan].features.includes(feat.key);
                    const override = editOverrides[feat.key];
                    const effective = override !== undefined ? override : planIncludes;
                    return (
                      <div
                        key={feat.key}
                        className={`p-3 rounded-xl border flex items-center justify-between gap-2 ${
                          effective
                            ? 'bg-emerald-950/25 border-emerald-800/50'
                            : 'bg-[#070B11] border-slate-800'
                        }`}
                      >
                        <div className="min-w-0">
                          <p className="text-xs font-bold text-white flex items-center gap-1.5 truncate">
                            {effective ? (
                              <Unlock className="w-3.5 h-3.5 text-emerald-400 shrink-0" />
                            ) : (
                              <Lock className="w-3.5 h-3.5 text-slate-500 shrink-0" />
                            )}
                            <span className="truncate">{feat.label}</span>
                          </p>
                          <p className="text-[10px] text-slate-400">
                            Default in {SUBSCRIPTION_PLANS[editPlan].name}: {planIncludes ? 'Included' : 'Locked'}
                          </p>
                        </div>

                        <div className="inline-flex bg-[#0A0F17] p-0.5 rounded-lg border border-slate-700 shrink-0">
                          <button
                            type="button"
                            onClick={() => setOverrideState(feat.key, 'default')}
                            className={`px-2 py-1 rounded text-[10px] font-bold cursor-pointer ${
                              override === undefined ? 'bg-slate-700 text-white' : 'text-slate-400'
                            }`}
                          >
                            Plan
                          </button>
                          <button
                            type="button"
                            onClick={() => setOverrideState(feat.key, true)}
                            className={`px-2 py-1 rounded text-[10px] font-bold cursor-pointer ${
                              override === true ? 'bg-emerald-600 text-white' : 'text-slate-400'
                            }`}
                          >
                            On
                          </button>
                          <button
                            type="button"
                            onClick={() => setOverrideState(feat.key, false)}
                            className={`px-2 py-1 rounded text-[10px] font-bold cursor-pointer ${
                              override === false ? 'bg-rose-600 text-white' : 'text-slate-400'
                            }`}
                          >
                            Off
                          </button>
                        </div>
                      </div>
                    );
                  })}
                </div>
              </div>

              {/* Admin Notes */}
              <div>
                <label className="text-[10px] font-bold uppercase text-slate-400 block mb-1">
                  Admin Change Reason / Note
                </label>
                <input
                  type="text"
                  value={editNotes}
                  onChange={(e) => setEditNotes(e.target.value)}
                  placeholder="e.g. Complimentary Pro upgrade for 90 days or custom POS agreement"
                  className="w-full px-3.5 py-2.5 rounded-xl bg-[#070B11] border border-slate-700 text-xs text-white outline-none focus:border-primary"
                />
              </div>

              {/* Recent Audit History */}
              <div className="space-y-2 pt-1 border-t border-slate-800">
                <span className="text-[11px] font-bold text-slate-300 flex items-center gap-1.5">
                  <History className="w-3.5 h-3.5 text-slate-400" />
                  <span>Recent Subscription Changes</span>
                </span>
                {loadingLogs ? (
                  <p className="text-[11px] text-slate-500">Loading history...</p>
                ) : tenantLogs.length === 0 ? (
                  <p className="text-[11px] text-slate-500">No recorded manual/self-serve changes yet.</p>
                ) : (
                  <div className="space-y-1.5 max-h-32 overflow-y-auto pr-1">
                    {tenantLogs.slice(0, 6).map((log) => (
                      <div
                        key={log.id}
                        className="p-2 rounded-xl bg-[#070B11] border border-slate-800 flex items-center justify-between gap-2 text-[11px]"
                      >
                        <div className="min-w-0">
                          <span className="font-bold text-white">
                            {log.planName || log.planTier} ({log.subscriptionStatus})
                          </span>
                          <p className="text-slate-400 truncate">{log.notes}</p>
                        </div>
                        <span className="text-slate-500 shrink-0">
                          {new Date(log.createdAt).toLocaleDateString('en-IN')}
                        </span>
                      </div>
                    ))}
                  </div>
                )}
              </div>

              <div className="flex items-center justify-end gap-2.5 pt-3 border-t border-slate-800">
                <button
                  type="button"
                  disabled={saving}
                  onClick={() => setEditingRow(null)}
                  className="px-4 py-2.5 rounded-xl bg-slate-800 hover:bg-slate-700 text-xs font-bold text-slate-200 cursor-pointer"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  disabled={saving}
                  className="px-5 py-2.5 rounded-xl bg-primary hover:bg-primary/90 text-white text-xs font-extrabold inline-flex items-center gap-1.5 cursor-pointer disabled:opacity-60"
                >
                  <CheckCircle2 className="w-4 h-4" />
                  <span>{saving ? 'Applying Changes...' : 'Save Subscription Changes'}</span>
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
};

export default SuperAdminSubscriptions;
