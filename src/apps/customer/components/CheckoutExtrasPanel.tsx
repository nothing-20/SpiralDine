import React, { useState } from 'react';
import { Cake, Check, Plus, Sparkles, Tag, X } from 'lucide-react';
import toast from 'react-hot-toast';
import { IMenuItem } from '../../../types';
import { useCurrency } from '../../../context/CurrencyContext';
import { IPairingSuggestion } from '../utils/menuDiscoveryHelpers';
import { validatePlayZoneVoucherCode } from '../../../features/playzone/customerExtrasApi';

export type SpecialOccasionType = '' | 'Birthday' | 'Anniversary' | 'Celebration';

export interface IAppliedVoucherState {
  code: string;
  title: string;
  discountValue: number;
  minOrderSubtotal: number;
}

interface CheckoutExtrasPanelProps {
  tenantId?: string;
  pairings: IPairingSuggestion[];
  onQuickAddPairing: (item: IMenuItem) => void;
  occasion: SpecialOccasionType;
  onChangeOccasion: (next: SpecialOccasionType) => void;
  appliedVoucher?: IAppliedVoucherState | null;
  onApplyVoucher?: (voucher: IAppliedVoucherState | null) => void;
  subtotal: number;
}

const OCCASIONS: Array<{ id: SpecialOccasionType; label: string }> = [
  { id: '', label: 'Regular Visit' },
  { id: 'Birthday', label: '🎂 Birthday' },
  { id: 'Anniversary', label: '💍 Anniversary' },
  { id: 'Celebration', label: '🎉 Celebration' },
];

export const CheckoutExtrasPanel: React.FC<CheckoutExtrasPanelProps> = ({
  tenantId,
  pairings,
  onQuickAddPairing,
  occasion,
  onChangeOccasion,
  appliedVoucher,
  onApplyVoucher,
  subtotal,
}) => {
  const { formatPrice } = useCurrency();
  const [voucherInput, setVoucherInput] = useState('');
  const [checkingVoucher, setCheckingVoucher] = useState(false);

  const handleApplyCode = async () => {
    const clean = voucherInput.trim().toUpperCase();
    if (!clean || !tenantId || !onApplyVoucher) return;
    setCheckingVoucher(true);
    try {
      const res = await validatePlayZoneVoucherCode(tenantId, clean);
      if (!res.valid || !res.voucher) {
        toast.error(res.error || 'Voucher code not valid for this restaurant.');
        return;
      }
      if (res.voucher.minOrderSubtotal > 0 && subtotal < res.voucher.minOrderSubtotal) {
        toast.error(`Minimum subtotal of ${formatPrice(res.voucher.minOrderSubtotal)} required for ${clean}.`);
        return;
      }
      onApplyVoucher({
        code: res.voucher.code,
        title: res.voucher.title,
        discountValue: res.voucher.discountValue,
        minOrderSubtotal: res.voucher.minOrderSubtotal,
      });
      setVoucherInput('');
      toast.success(`Voucher ${res.voucher.code} applied!`);
    } catch {
      toast.error('Unable to validate voucher right now.');
    } finally {
      setCheckingVoucher(false);
    }
  };

  return (
    <div className="space-y-3 text-left">
      {/* 1. Smart Pairings & Quick Add-ons */}
      {pairings.length > 0 && (
        <div className="bg-[#FAF8F5] border border-[#E5E7EB] rounded-2xl p-3 space-y-2">
          <div className="flex items-center justify-between">
            <span className="text-[10px] font-extrabold uppercase tracking-wider text-[#111827] flex items-center gap-1">
              <Sparkles className="w-3 h-3 text-[#16A34A]" />
              <span>Pairs Well · Quick Add</span>
            </span>
          </div>
          <div className="space-y-1.5">
            {pairings.map(({ item, reason }) => {
              const price = Number(item.discountPrice || item.price || 0);
              return (
                <div
                  key={item.id}
                  className="bg-white border border-[#E5E7EB] rounded-xl px-2.5 py-2 flex items-center justify-between gap-2"
                >
                  <div className="min-w-0 flex-1">
                    <p className="text-[11px] font-extrabold text-[#111827] truncate">{item.name}</p>
                    <p className="text-[10px] text-[#6B7280] truncate">
                      {reason} · <span className="font-bold text-[#111827]">{formatPrice(price)}</span>
                    </p>
                  </div>
                  <button
                    type="button"
                    onClick={() => onQuickAddPairing(item)}
                    className="px-2.5 py-1 rounded-lg bg-[#F0FDF4] hover:bg-[#16A34A] border border-[#16A34A]/30 text-[#16A34A] hover:text-white text-[11px] font-extrabold flex items-center gap-0.5 shrink-0 transition-colors cursor-pointer"
                  >
                    <Plus className="w-3 h-3" />
                    <span>Add</span>
                  </button>
                </div>
              );
            })}
          </div>
        </div>
      )}

      {/* 2. Special Occasion Flag */}
      <div className="space-y-1.5">
        <span className="text-[10px] font-extrabold uppercase tracking-wider text-[#6B7280] flex items-center gap-1">
          <Cake className="w-3 h-3 text-amber-500" />
          <span>Special Occasion (alerts kitchen &amp; waiter)</span>
        </span>
        <div className="flex flex-wrap gap-1.5">
          {OCCASIONS.map((o) => {
            const active = occasion === o.id;
            return (
              <button
                key={o.id || 'regular'}
                type="button"
                onClick={() => onChangeOccasion(o.id)}
                className={`px-2.5 py-1 rounded-xl border text-[11px] font-bold transition-all cursor-pointer ${
                  active
                    ? 'bg-amber-50 border-amber-400 text-amber-900'
                    : 'bg-white border-[#E5E7EB] text-[#6B7280] hover:text-[#111827]'
                }`}
              >
                {o.label}
              </button>
            );
          })}
        </div>
      </div>

      {/* 3. Play Zone Reward / Voucher Code */}
      {tenantId && onApplyVoucher && (
        <div className="space-y-1.5">
          {appliedVoucher ? (
            <div className="px-3 py-2 rounded-xl bg-emerald-50 border border-emerald-300 flex items-center justify-between gap-2 text-xs">
              <div className="flex items-center gap-1.5 min-w-0">
                <Check className="w-3.5 h-3.5 text-emerald-600 shrink-0" />
                <span className="font-extrabold text-emerald-900 truncate">
                  {appliedVoucher.code} (-{formatPrice(appliedVoucher.discountValue)})
                </span>
              </div>
              <button
                type="button"
                onClick={() => onApplyVoucher(null)}
                className="text-emerald-800 hover:text-rose-600 cursor-pointer"
                aria-label="Remove voucher"
              >
                <X className="w-3.5 h-3.5" />
              </button>
            </div>
          ) : (
            <div className="flex items-center gap-1.5">
              <div className="relative flex-1">
                <Tag className="w-3.5 h-3.5 text-[#6B7280] absolute left-2.5 top-1/2 -translate-y-1/2" />
                <input
                  type="text"
                  value={voucherInput}
                  onChange={(e) => setVoucherInput(e.target.value.toUpperCase())}
                  placeholder="Voucher or Play Zone code (PZ-...)"
                  className="w-full pl-8 pr-2.5 py-1.5 rounded-xl bg-white border border-[#E5E7EB] text-[11px] font-bold text-[#111827] uppercase"
                />
              </div>
              <button
                type="button"
                disabled={checkingVoucher || !voucherInput.trim()}
                onClick={handleApplyCode}
                className="px-3 py-1.5 rounded-xl bg-[#111827] hover:bg-[#16A34A] disabled:opacity-40 text-white text-[11px] font-extrabold shrink-0 cursor-pointer transition-colors"
              >
                {checkingVoucher ? '...' : 'Apply'}
              </button>
            </div>
          )}
        </div>
      )}
    </div>
  );
};

export default CheckoutExtrasPanel;
