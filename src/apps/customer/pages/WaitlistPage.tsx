import React, { useEffect, useState } from 'react';
import { useNavigate, useParams } from 'react-router-dom';
import {
  BellRing,
  CheckCircle2,
  Clock,
  RefreshCw,
  Ticket,
  Users,
  Utensils,
} from 'lucide-react';
import toast from 'react-hot-toast';
import {
  fetchWaitlistStatus,
  IWaitlistStatusResponse,
  joinWaitlistQueue,
  updateWaitlistTokenStatus,
} from '../../../features/playzone/customerExtrasApi';

export const WaitlistPage: React.FC = () => {
  const { tenantId } = useParams<{ tenantId: string }>();
  const navigate = useNavigate();

  const storageKey = tenantId ? `spiraldine_waitlist_${tenantId}` : '';
  const [tokenId, setTokenId] = useState<string>(() => {
    if (!storageKey || typeof window === 'undefined') return '';
    try {
      return localStorage.getItem(storageKey) || '';
    } catch {
      return '';
    }
  });

  const [statusData, setStatusData] = useState<IWaitlistStatusResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [name, setName] = useState('');
  const [phone, setPhone] = useState('');
  const [partySize, setPartySize] = useState<number>(2);
  const [submitting, setSubmitting] = useState(false);

  const loadStatus = async (silent = false) => {
    if (!tenantId) return;
    if (!silent) setLoading(true);
    try {
      const data = await fetchWaitlistStatus(tenantId, tokenId || undefined);
      if (data) setStatusData(data);
    } finally {
      if (!silent) setLoading(false);
    }
  };

  useEffect(() => {
    loadStatus(false);
    const interval = setInterval(() => {
      if (!document.hidden) loadStatus(true);
    }, 4500);
    return () => clearInterval(interval);
  }, [tenantId, tokenId]);

  const handleJoin = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!tenantId) return;
    if (!name.trim()) {
      toast.error('Please enter your name for the queue token.');
      return;
    }

    setSubmitting(true);
    try {
      const created = await joinWaitlistQueue({
        tenantId,
        name: name.trim(),
        phone: phone.trim(),
        partySize,
      });
      setTokenId(created.id);
      if (storageKey) {
        try {
          localStorage.setItem(storageKey, created.id);
        } catch {
          // ignore
        }
      }
      toast.success(`Queue Token ${created.tokenCode} issued!`);
      loadStatus(true);
    } catch (err: any) {
      toast.error(err?.message || 'Unable to join waitlist right now.');
    } finally {
      setSubmitting(false);
    }
  };

  const handleCancelToken = async () => {
    if (!tenantId || !tokenId) return;
    try {
      await updateWaitlistTokenStatus({
        tenantId,
        tokenId,
        status: 'cancelled',
      });
      setTokenId('');
      if (storageKey) {
        try {
          localStorage.removeItem(storageKey);
        } catch {
          // ignore
        }
      }
      toast('Removed from waitlist.');
      loadStatus(true);
    } catch (err: any) {
      toast.error(err?.message || 'Could not cancel waitlist token.');
    }
  };

  const myToken = statusData?.myToken;
  const hasLiveToken = myToken && ['waiting', 'notified', 'seated'].includes(myToken.status);

  return (
    <div className="min-h-screen bg-[#FAF8F5] text-[#111827] py-8 px-4">
      <div className="max-w-md mx-auto space-y-5">
        {/* Header Card */}
        <div className="bg-white border border-[#E5E7EB] rounded-3xl p-6 shadow-sm space-y-4 text-left">
          <div className="flex items-start justify-between gap-3">
            <div>
              <span className="text-[10px] font-extrabold uppercase tracking-wider text-[#16A34A] block">
                Entrance Waitlist &amp; Queue Pass
              </span>
              <h1 className="text-xl font-black text-[#111827] mt-0.5">
                {statusData?.restaurantName || 'Restaurant Lounge'}
              </h1>
            </div>
            <button
              type="button"
              onClick={() => loadStatus(false)}
              className="p-2 rounded-xl bg-[#FAF8F5] border border-[#E5E7EB] text-[#6B7280] hover:text-[#111827] cursor-pointer"
              title="Refresh queue status"
            >
              <RefreshCw className={`w-4 h-4 ${loading ? 'animate-spin' : ''}`} />
            </button>
          </div>

          <div className="grid grid-cols-3 gap-2">
            <div className="p-3 rounded-2xl bg-[#FAF8F5] border border-[#E5E7EB]">
              <span className="text-[10px] font-bold uppercase text-[#6B7280] block">Free Tables</span>
              <span className="text-lg font-black text-[#16A34A] tabular-nums">
                {statusData?.availableTables ?? '—'}
              </span>
            </div>
            <div className="p-3 rounded-2xl bg-[#FAF8F5] border border-[#E5E7EB]">
              <span className="text-[10px] font-bold uppercase text-[#6B7280] block">In Queue</span>
              <span className="text-lg font-black text-[#111827] tabular-nums">
                {statusData?.waitingCount ?? 0}
              </span>
            </div>
            <div className="p-3 rounded-2xl bg-[#FAF8F5] border border-[#E5E7EB]">
              <span className="text-[10px] font-bold uppercase text-[#6B7280] block">Est. Wait</span>
              <span className="text-lg font-black text-amber-600 tabular-nums">
                ~{statusData?.estimatedWaitMinutes ?? 0}m
              </span>
            </div>
          </div>

          {(statusData?.availableTables ?? 0) > 0 && !hasLiveToken && (
            <div className="p-3 rounded-2xl bg-emerald-50 border border-emerald-200 flex items-center justify-between gap-2">
              <div className="text-xs font-extrabold text-emerald-900">
                Tables open right now! Ask the host desk or browse our menu while seating.
              </div>
              <button
                type="button"
                onClick={() => navigate(`/customer/restaurant/${tenantId}/menu`)}
                className="px-3 py-1.5 rounded-xl bg-[#16A34A] text-white text-[11px] font-extrabold shrink-0 cursor-pointer"
              >
                View Menu
              </button>
            </div>
          )}
        </div>

        {/* Active Token vs Join Form */}
        {hasLiveToken && myToken ? (
          <div className="bg-white border border-[#E5E7EB] rounded-3xl p-6 shadow-sm space-y-4 text-center">
            {myToken.status === 'notified' ? (
              <div className="p-4 rounded-2xl bg-emerald-50 border border-emerald-400 space-y-1.5 animate-pulse">
                <BellRing className="w-7 h-7 text-emerald-600 mx-auto" />
                <p className="text-sm font-black text-emerald-950">
                  Your Table Is Ready! {myToken.assignedTable ? `Table ${myToken.assignedTable}` : ''}
                </p>
                <p className="text-xs text-emerald-800">
                  Please check in with our host at the entrance desk now.
                </p>
              </div>
            ) : myToken.status === 'seated' ? (
              <div className="p-4 rounded-2xl bg-emerald-50 border border-emerald-300 space-y-1">
                <CheckCircle2 className="w-7 h-7 text-emerald-600 mx-auto" />
                <p className="text-sm font-black text-emerald-950">Seated! Enjoy your meal.</p>
              </div>
            ) : null}

            <div className="py-4 px-5 rounded-2xl bg-[#FAF8F5] border border-[#E5E7EB] space-y-1">
              <span className="text-[10px] font-extrabold uppercase tracking-wider text-[#6B7280]">
                Your Queue Token
              </span>
              <p className="text-3xl font-mono font-black text-[#111827] tracking-wider">
                {myToken.tokenCode}
              </p>
              <p className="text-xs font-bold text-[#6B7280]">
                {myToken.name} · Party of {myToken.partySize}
              </p>
            </div>

            {myToken.status === 'waiting' && (
              <div className="grid grid-cols-2 gap-2 text-left">
                <div className="p-3 rounded-xl bg-white border border-[#E5E7EB]">
                  <span className="text-[10px] font-bold text-[#6B7280] block">Parties Ahead</span>
                  <span className="text-sm font-black text-[#111827]">{myToken.aheadCount}</span>
                </div>
                <div className="p-3 rounded-xl bg-white border border-[#E5E7EB]">
                  <span className="text-[10px] font-bold text-[#6B7280] block">Est. Wait</span>
                  <span className="text-sm font-black text-[#16A34A] flex items-center gap-1">
                    <Clock className="w-3.5 h-3.5" />
                    ~{myToken.estimatedWaitMinutes} mins
                  </span>
                </div>
              </div>
            )}

            <div className="space-y-2 pt-1">
              <button
                type="button"
                onClick={() => navigate(`/customer/restaurant/${tenantId}/menu`)}
                className="w-full py-3 rounded-xl bg-[#16A34A] hover:bg-[#166534] text-white text-xs font-extrabold flex items-center justify-center gap-1.5 cursor-pointer"
              >
                <Utensils className="w-4 h-4" />
                <span>Browse Menu &amp; Play Zone While Waiting</span>
              </button>
              <button
                type="button"
                onClick={handleCancelToken}
                className="w-full py-2 rounded-xl bg-white border border-[#E5E7EB] text-xs font-bold text-[#6B7280] hover:text-rose-600 cursor-pointer"
              >
                Leave Waitlist Queue
              </button>
            </div>
          </div>
        ) : (
          <form
            onSubmit={handleJoin}
            className="bg-white border border-[#E5E7EB] rounded-3xl p-6 shadow-sm space-y-4 text-left"
          >
            <div className="flex items-center gap-2">
              <Ticket className="w-4 h-4 text-[#16A34A]" />
              <h2 className="text-sm font-black text-[#111827]">Reserve Next Available Table</h2>
            </div>

            <div className="space-y-1.5">
              <label className="text-[11px] font-bold text-[#6B7280] block">Guest Name *</label>
              <input
                type="text"
                required
                value={name}
                onChange={(e) => setName(e.target.value)}
                placeholder="e.g. Aarav"
                className="w-full px-3.5 py-2.5 rounded-xl border border-[#E5E7EB] focus:border-[#16A34A] text-xs font-bold text-[#111827] outline-none"
              />
            </div>

            <div className="space-y-1.5">
              <label className="text-[11px] font-bold text-[#6B7280] flex items-center gap-1">
                <Users className="w-3.5 h-3.5" />
                <span>Party Size</span>
              </label>
              <div className="grid grid-cols-4 gap-1.5">
                {[1, 2, 4, 6].map((size) => (
                  <button
                    key={size}
                    type="button"
                    onClick={() => setPartySize(size)}
                    className={`py-2 rounded-xl border text-xs font-extrabold cursor-pointer transition-colors ${
                      partySize === size
                        ? 'bg-[#16A34A] border-[#16A34A] text-white'
                        : 'bg-[#FAF8F5] border-[#E5E7EB] text-[#111827]'
                    }`}
                  >
                    {size === 6 ? '5–6' : size} {size === 1 ? 'Guest' : 'Guests'}
                  </button>
                ))}
              </div>
            </div>

            <div className="space-y-1.5">
              <label className="text-[11px] font-bold text-[#6B7280] block">
                Mobile Number (Optional)
              </label>
              <input
                type="tel"
                value={phone}
                onChange={(e) => setPhone(e.target.value)}
                placeholder="So host can reach you when table is ready"
                className="w-full px-3.5 py-2.5 rounded-xl border border-[#E5E7EB] focus:border-[#16A34A] text-xs font-bold text-[#111827] outline-none"
              />
            </div>

            <button
              type="submit"
              disabled={submitting}
              className="w-full py-3.5 rounded-xl bg-[#16A34A] hover:bg-[#166534] disabled:opacity-60 text-white text-xs font-extrabold shadow-md shadow-[#16A34A]/20 cursor-pointer"
            >
              {submitting ? 'Generating Queue Token...' : 'Get Live Queue Token'}
            </button>
          </form>
        )}
      </div>
    </div>
  );
};

export default WaitlistPage;
