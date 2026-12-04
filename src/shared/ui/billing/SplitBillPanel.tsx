import React, { useState, useMemo, useEffect } from 'react';
import { IBill, ICoverSplit, TSplitType } from '../../domain/billing/types';
import {
  calculateEqualSplit,
  calculateCustomAmountSplit,
  calculateItemWiseSplit,
  calculateSeatWiseSplit,
  normalizeBillItemEntries
} from '../../utils/billSplitUtils';
import { billingService } from '../../services/billingService';
import { getUserFriendlyError } from '../../utils/userFriendlyError';
import { Users, ListChecks, DollarSign, Armchair, RotateCcw, CheckCircle2, Clock, Sparkles } from 'lucide-react';
import toast from 'react-hot-toast';

export interface SplitBillPanelProps {
  tenantId: string;
  bill: IBill;
  selectedCoverId: string | null;
  onSelectCover: (cover: ICoverSplit | null) => void;
  onBillUpdated: (updated: Partial<IBill>) => void;
  formatPrice: (cents: number) => string;
  currencySymbol?: string;
}

export const SplitBillPanel: React.FC<SplitBillPanelProps> = ({
  tenantId,
  bill,
  selectedCoverId,
  onSelectCover,
  onBillUpdated,
  formatPrice,
  currencySymbol = '₹'
}) => {
  const billId = bill.billId || bill.id || billingService.getCanonicalBillId(bill.orderId);
  const totalCents = Math.round(Number(bill.total || 0));
  const hasPaidCover = Boolean(bill.splits?.some(c => c.isPaid));
  const isAlreadySplit = Boolean(bill.isSplit && bill.splits && bill.splits.length > 0);
  const canEditSplit = bill.paymentStatus !== 'paid' && !hasPaidCover;

  const normalizedItems = useMemo(() => normalizeBillItemEntries(bill.items || []), [bill.items]);

  // Mode selector: null (collapsed/single), or editing/configuring a mode
  const [editorMode, setEditorMode] = useState<TSplitType | null>(null);
  const [isSaving, setIsSaving] = useState(false);

  // Equal split state
  const [equalCount, setEqualCount] = useState<number>(2);

  // Item-wise split state
  const [itemGuestCount, setItemGuestCount] = useState<number>(2);
  const [itemToGuestIdx, setItemToGuestIdx] = useState<Record<string, number>>({});

  // Custom amount split state (amounts stored in rupees strings for easy typing)
  const [customInputs, setCustomInputs] = useState<string[]>(['', '']);

  // Seat-wise split state
  const [seatByItemKey, setSeatByItemKey] = useState<Record<string, number>>({});

  // Initialize item/seat defaults when bill items load
  useEffect(() => {
    const initialItemsMap: Record<string, number> = {};
    const initialSeatsMap: Record<string, number> = {};
    normalizedItems.forEach((it, idx) => {
      initialItemsMap[it.key] = idx % 2;
      initialSeatsMap[it.key] = it.seatNumber ?? ((idx % Math.max(2, Math.min(4, normalizedItems.length))) + 1);
    });
    setItemToGuestIdx(initialItemsMap);
    setSeatByItemKey(initialSeatsMap);
  }, [normalizedItems]);

  // Initialize custom inputs evenly when bill total changes
  useEffect(() => {
    const half = Math.floor(totalCents / 2);
    const other = totalCents - half;
    setCustomInputs([(half / 100).toFixed(2), (other / 100).toFixed(2)]);
  }, [totalCents]);

  const customAmountsCents = useMemo(
    () => customInputs.map(val => Math.round((parseFloat(val) || 0) * 100)),
    [customInputs]
  );
  const customSumCents = useMemo(
    () => customAmountsCents.reduce((s, a) => s + a, 0),
    [customAmountsCents]
  );
  const customRemainingCents = totalCents - customSumCents;

  const commitSplit = async (type: TSplitType, splits: ICoverSplit[]) => {
    if (!tenantId || !billId) return;
    setIsSaving(true);
    try {
      const updated = await billingService.applyBillSplit(tenantId, billId, type, splits, totalCents);
      onBillUpdated(updated);
      const firstUnpaid = splits.find(c => !c.isPaid) || null;
      onSelectCover(firstUnpaid);
      setEditorMode(null);
      toast.success(`Applied ${type.replace('_', ' ').toLowerCase()} split (${splits.length} shares)`);
    } catch (err: any) {
      console.error('[SplitBillPanel] Failed applying split:', err);
      toast.error(getUserFriendlyError(err, 'Unable to apply split right now.'));
    } finally {
      setIsSaving(false);
    }
  };

  const handleResetToSingle = async () => {
    if (!canEditSplit) return;
    setIsSaving(true);
    try {
      const updated = await billingService.clearBillSplit(tenantId, billId, totalCents);
      onBillUpdated(updated);
      onSelectCover(null);
      setEditorMode(null);
      toast.success('Reset to Single Bill');
    } catch (err: any) {
      toast.error(getUserFriendlyError(err, 'Unable to clear split right now.'));
    } finally {
      setIsSaving(false);
    }
  };

  const handleApplyEqual = async (count = equalCount) => {
    try {
      const splits = calculateEqualSplit(billId, totalCents, count);
      await commitSplit('EQUAL', splits);
    } catch (err: any) {
      toast.error(getUserFriendlyError(err, 'Unable to calculate equal split.'));
    }
  };

  const handleApplyByItem = async () => {
    try {
      const splits = calculateItemWiseSplit(bill, itemToGuestIdx);
      await commitSplit('BY_ITEM', splits);
    } catch (err: any) {
      toast.error(getUserFriendlyError(err, 'Please assign items across at least 2 guests.'));
    }
  };

  const handleApplyCustom = async () => {
    try {
      const splits = calculateCustomAmountSplit(billId, totalCents, customAmountsCents);
      await commitSplit('CUSTOM_AMOUNT', splits);
    } catch (err: any) {
      toast.error(getUserFriendlyError(err, 'Please check custom amounts match the bill total.'));
    }
  };

  const handleApplyBySeat = async () => {
    try {
      const splits = calculateSeatWiseSplit(bill, seatByItemKey);
      await commitSplit('BY_SEAT', splits);
    } catch (err: any) {
      toast.error(getUserFriendlyError(err, 'Please assign items to at least 2 distinct seats.'));
    }
  };

  if (bill.paymentStatus === 'paid' && !isAlreadySplit) {
    return null;
  }

  return (
    <div className="p-4 bg-[#FCFAF7] border border-[#E5DCD5] rounded-2xl space-y-3 text-left">
      <div className="flex items-center justify-between gap-2">
        <div className="flex items-center gap-1.5">
          <Sparkles className="w-3.5 h-3.5 text-[#C85A3F]" />
          <span className="text-[11px] font-extrabold uppercase tracking-wider text-[#202124]">
            Split Bill Options
          </span>
        </div>
        {isAlreadySplit && (
          <span className="text-[10px] font-bold px-2 py-0.5 rounded-full bg-[#F3E8DF] text-[#C85A3F] border border-[#E5DCD5]">
            {bill.splitType === 'BY_ITEM'
              ? 'Item-wise'
              : bill.splitType === 'CUSTOM_AMOUNT'
              ? 'Custom Amount'
              : bill.splitType === 'BY_SEAT'
              ? 'Seat-wise'
              : 'Equal Split'}
          </span>
        )}
      </div>

      {/* Mode Selector Chips */}
      {canEditSplit && (
        <div className="grid grid-cols-2 sm:grid-cols-5 gap-1.5">
          <button
            type="button"
            disabled={isSaving}
            onClick={handleResetToSingle}
            className={`px-2 py-1.5 rounded-xl text-[11px] font-bold border transition-all cursor-pointer flex items-center justify-center gap-1 ${
              !isAlreadySplit && !editorMode
                ? 'bg-[#202124] text-white border-[#202124]'
                : 'bg-white text-[#756B64] border-[#E5DCD5] hover:border-[#C85A3F]'
            }`}
          >
            <span>Single</span>
          </button>

          <button
            type="button"
            disabled={isSaving}
            onClick={() => setEditorMode(editorMode === 'EQUAL' ? null : 'EQUAL')}
            className={`px-2 py-1.5 rounded-xl text-[11px] font-bold border transition-all cursor-pointer flex items-center justify-center gap-1 ${
              editorMode === 'EQUAL' || (isAlreadySplit && bill.splitType === 'EQUAL' && !editorMode)
                ? 'bg-[#C85A3F] text-white border-[#C85A3F]'
                : 'bg-white text-[#202124] border-[#E5DCD5] hover:border-[#C85A3F]'
            }`}
          >
            <Users className="w-3 h-3" />
            <span>Equal</span>
          </button>

          <button
            type="button"
            disabled={isSaving || normalizedItems.length < 2}
            onClick={() => setEditorMode(editorMode === 'BY_ITEM' ? null : 'BY_ITEM')}
            className={`px-2 py-1.5 rounded-xl text-[11px] font-bold border transition-all cursor-pointer flex items-center justify-center gap-1 disabled:opacity-45 ${
              editorMode === 'BY_ITEM' || (isAlreadySplit && bill.splitType === 'BY_ITEM' && !editorMode)
                ? 'bg-[#C85A3F] text-white border-[#C85A3F]'
                : 'bg-white text-[#202124] border-[#E5DCD5] hover:border-[#C85A3F]'
            }`}
          >
            <ListChecks className="w-3 h-3" />
            <span>By Item</span>
          </button>

          <button
            type="button"
            disabled={isSaving}
            onClick={() => setEditorMode(editorMode === 'CUSTOM_AMOUNT' ? null : 'CUSTOM_AMOUNT')}
            className={`px-2 py-1.5 rounded-xl text-[11px] font-bold border transition-all cursor-pointer flex items-center justify-center gap-1 ${
              editorMode === 'CUSTOM_AMOUNT' || (isAlreadySplit && bill.splitType === 'CUSTOM_AMOUNT' && !editorMode)
                ? 'bg-[#C85A3F] text-white border-[#C85A3F]'
                : 'bg-white text-[#202124] border-[#E5DCD5] hover:border-[#C85A3F]'
            }`}
          >
            <DollarSign className="w-3 h-3" />
            <span>Custom</span>
          </button>

          <button
            type="button"
            disabled={isSaving || normalizedItems.length < 2}
            onClick={() => setEditorMode(editorMode === 'BY_SEAT' ? null : 'BY_SEAT')}
            className={`col-span-2 sm:col-span-1 px-2 py-1.5 rounded-xl text-[11px] font-bold border transition-all cursor-pointer flex items-center justify-center gap-1 disabled:opacity-45 ${
              editorMode === 'BY_SEAT' || (isAlreadySplit && bill.splitType === 'BY_SEAT' && !editorMode)
                ? 'bg-[#C85A3F] text-white border-[#C85A3F]'
                : 'bg-white text-[#202124] border-[#E5DCD5] hover:border-[#C85A3F]'
            }`}
          >
            <Armchair className="w-3 h-3" />
            <span>By Seat</span>
          </button>
        </div>
      )}

      {/* Editor 1: Equal Split */}
      {editorMode === 'EQUAL' && canEditSplit && (
        <div className="p-3 bg-white border border-[#E5DCD5] rounded-xl space-y-2.5 text-xs">
          <div className="flex items-center justify-between">
            <span className="font-bold text-[#202124]">Number of Guests</span>
            <div className="flex items-center gap-1.5">
              {[2, 3, 4, 5, 6].map(n => (
                <button
                  key={n}
                  type="button"
                  onClick={() => setEqualCount(n)}
                  className={`w-7 h-7 rounded-lg font-bold text-xs border cursor-pointer ${
                    equalCount === n
                      ? 'bg-[#202124] text-white border-[#202124]'
                      : 'bg-[#FCFAF7] text-[#202124] border-[#E5DCD5]'
                  }`}
                >
                  {n}
                </button>
              ))}
            </div>
          </div>
          <div className="flex items-center justify-between text-[11px] text-[#756B64]">
            <span>Per guest share:</span>
            <strong className="text-[#C85A3F] font-mono">
              {formatPrice(Math.round(totalCents / equalCount))} × {equalCount}
            </strong>
          </div>
          <button
            type="button"
            disabled={isSaving}
            onClick={() => handleApplyEqual(equalCount)}
            className="w-full py-2 bg-[#C85A3F] hover:bg-[#A94332] text-white text-xs font-extrabold rounded-xl cursor-pointer disabled:opacity-50"
          >
            {isSaving ? 'Applying...' : `Split Equally (${equalCount} Guests)`}
          </button>
        </div>
      )}

      {/* Editor 2: Item-wise Split */}
      {editorMode === 'BY_ITEM' && canEditSplit && (
        <div className="p-3 bg-white border border-[#E5DCD5] rounded-xl space-y-2.5 text-xs">
          <div className="flex items-center justify-between">
            <span className="font-bold text-[#202124]">Guests ({itemGuestCount})</span>
            <div className="flex items-center gap-1">
              {[2, 3, 4, 5].map(n => (
                <button
                  key={n}
                  type="button"
                  onClick={() => setItemGuestCount(n)}
                  className={`px-2 py-1 rounded-lg font-bold text-[11px] border cursor-pointer ${
                    itemGuestCount === n
                      ? 'bg-[#202124] text-white border-[#202124]'
                      : 'bg-[#FCFAF7] text-[#202124] border-[#E5DCD5]'
                  }`}
                >
                  {n}
                </button>
              ))}
            </div>
          </div>

          <div className="space-y-1.5 max-h-48 overflow-y-auto pr-1">
            {normalizedItems.map(it => {
              const assignedIdx = itemToGuestIdx[it.key] ?? 0;
              return (
                <div
                  key={it.key}
                  className="p-2 bg-[#FCFAF7] border border-[#E5DCD5] rounded-lg flex items-center justify-between gap-2"
                >
                  <div className="min-w-0 flex-1">
                    <p className="font-bold text-[#202124] truncate text-[11px]">
                      {it.name} ×{it.count}
                    </p>
                    <p className="text-[10px] text-[#756B64] font-mono">{formatPrice(it.lineTotalCents)}</p>
                  </div>
                  <div className="flex items-center gap-1 shrink-0">
                    {Array.from({ length: itemGuestCount }, (_, gIdx) => (
                      <button
                        key={gIdx}
                        type="button"
                        onClick={() => setItemToGuestIdx(prev => ({ ...prev, [it.key]: gIdx }))}
                        className={`px-2 py-1 rounded-md text-[10px] font-bold border cursor-pointer ${
                          assignedIdx === gIdx
                            ? 'bg-[#C85A3F] text-white border-[#C85A3F]'
                            : 'bg-white text-[#756B64] border-[#E5DCD5]'
                        }`}
                      >
                        G{gIdx + 1}
                      </button>
                    ))}
                  </div>
                </div>
              );
            })}
          </div>

          <button
            type="button"
            disabled={isSaving}
            onClick={handleApplyByItem}
            className="w-full py-2 bg-[#C85A3F] hover:bg-[#A94332] text-white text-xs font-extrabold rounded-xl cursor-pointer disabled:opacity-50"
          >
            {isSaving ? 'Applying...' : 'Apply Item-wise Split (Includes Tax & Fees)'}
          </button>
        </div>
      )}

      {/* Editor 3: Custom Amount Split */}
      {editorMode === 'CUSTOM_AMOUNT' && canEditSplit && (
        <div className="p-3 bg-white border border-[#E5DCD5] rounded-xl space-y-2.5 text-xs">
          <div className="flex items-center justify-between">
            <span className="font-bold text-[#202124]">Custom Shares ({customInputs.length})</span>
            <div className="flex items-center gap-1">
              {customInputs.length > 2 && (
                <button
                  type="button"
                  onClick={() => setCustomInputs(prev => prev.slice(0, -1))}
                  className="px-2 py-1 rounded-lg bg-[#FCFAF7] border border-[#E5DCD5] text-[10px] font-bold cursor-pointer"
                >
                  − Share
                </button>
              )}
              {customInputs.length < 6 && (
                <button
                  type="button"
                  onClick={() => setCustomInputs(prev => [...prev, '0'])}
                  className="px-2 py-1 rounded-lg bg-[#FCFAF7] border border-[#E5DCD5] text-[10px] font-bold cursor-pointer"
                >
                  + Share
                </button>
              )}
            </div>
          </div>

          <div className="grid grid-cols-2 gap-2">
            {customInputs.map((val, idx) => (
              <div key={idx} className="space-y-1">
                <label className="text-[10px] font-bold text-[#756B64] block">
                  Guest {idx + 1} ({currencySymbol})
                </label>
                <input
                  type="number"
                  min="1"
                  step="0.01"
                  value={val}
                  onChange={e => {
                    const next = [...customInputs];
                    next[idx] = e.target.value;
                    setCustomInputs(next);
                  }}
                  className="w-full px-2.5 py-1.5 bg-[#FCFAF7] border border-[#E5DCD5] rounded-lg font-mono text-xs font-bold text-[#202124] focus:outline-none focus:border-[#C85A3F]"
                />
              </div>
            ))}
          </div>

          <div className="flex items-center justify-between text-[11px]">
            <span className={customRemainingCents === 0 ? 'text-[#2E8B57] font-bold' : 'text-[#A94332] font-bold'}>
              {customRemainingCents === 0
                ? '✓ Total balanced cleanly'
                : customRemainingCents > 0
                ? `Remaining: ${formatPrice(customRemainingCents)}`
                : `Over-allocated: ${formatPrice(Math.abs(customRemainingCents))}`}
            </span>
            {customRemainingCents !== 0 && (
              <button
                type="button"
                onClick={() => {
                  const lastIdx = customInputs.length - 1;
                  const newLastCents = Math.max(0, (customAmountsCents[lastIdx] || 0) + customRemainingCents);
                  const next = [...customInputs];
                  next[lastIdx] = (newLastCents / 100).toFixed(2);
                  setCustomInputs(next);
                }}
                className="text-[10px] font-extrabold text-[#C85A3F] underline cursor-pointer"
              >
                Auto-balance last share
              </button>
            )}
          </div>

          <button
            type="button"
            disabled={isSaving || customRemainingCents !== 0}
            onClick={handleApplyCustom}
            className="w-full py-2 bg-[#C85A3F] hover:bg-[#A94332] text-white text-xs font-extrabold rounded-xl cursor-pointer disabled:opacity-45"
          >
            {isSaving ? 'Applying...' : 'Apply Custom Amount Split'}
          </button>
        </div>
      )}

      {/* Editor 4: Seat-wise Split */}
      {editorMode === 'BY_SEAT' && canEditSplit && (
        <div className="p-3 bg-white border border-[#E5DCD5] rounded-xl space-y-2.5 text-xs">
          <p className="text-[11px] text-[#756B64]">
            Tag each dish to its diner seat (pre-filled from order seat tags). Items group automatically by seat.
          </p>
          <div className="space-y-1.5 max-h-48 overflow-y-auto pr-1">
            {normalizedItems.map(it => {
              const currentSeat = seatByItemKey[it.key] || 1;
              return (
                <div
                  key={it.key}
                  className="p-2 bg-[#FCFAF7] border border-[#E5DCD5] rounded-lg flex items-center justify-between gap-2"
                >
                  <div className="min-w-0 flex-1">
                    <p className="font-bold text-[#202124] truncate text-[11px]">
                      {it.name} ×{it.count}
                    </p>
                    <p className="text-[10px] text-[#756B64] font-mono">{formatPrice(it.lineTotalCents)}</p>
                  </div>
                  <div className="flex items-center gap-1 shrink-0">
                    {[1, 2, 3, 4].map(seatNum => (
                      <button
                        key={seatNum}
                        type="button"
                        onClick={() => setSeatByItemKey(prev => ({ ...prev, [it.key]: seatNum }))}
                        className={`px-2 py-1 rounded-md text-[10px] font-bold border cursor-pointer ${
                          currentSeat === seatNum
                            ? 'bg-[#202124] text-white border-[#202124]'
                            : 'bg-white text-[#756B64] border-[#E5DCD5]'
                        }`}
                      >
                        S{seatNum}
                      </button>
                    ))}
                  </div>
                </div>
              );
            })}
          </div>
          <button
            type="button"
            disabled={isSaving}
            onClick={handleApplyBySeat}
            className="w-full py-2 bg-[#C85A3F] hover:bg-[#A94332] text-white text-xs font-extrabold rounded-xl cursor-pointer disabled:opacity-50"
          >
            {isSaving ? 'Applying...' : 'Apply Seat-wise Split'}
          </button>
        </div>
      )}

      {/* Active Covers / Shares Selector when Split is active */}
      {isAlreadySplit && bill.splits && bill.splits.length > 0 && (
        <div className="space-y-2 pt-1">
          <div className="flex items-center justify-between text-[11px]">
            <span className="font-bold text-[#756B64]">Select Share / Seat to Pay:</span>
            {canEditSplit && (
              <button
                type="button"
                onClick={handleResetToSingle}
                className="inline-flex items-center gap-1 text-[10px] font-bold text-[#C85A3F] hover:underline cursor-pointer"
              >
                <RotateCcw className="w-3 h-3" />
                <span>Clear Split</span>
              </button>
            )}
          </div>

          <div className="grid grid-cols-2 gap-2">
            {bill.splits.map(cov => {
              const isSelected = cov.coverId === selectedCoverId;
              return (
                <button
                  key={cov.coverId}
                  type="button"
                  disabled={cov.isPaid}
                  onClick={() => onSelectCover(cov)}
                  className={`p-2.5 rounded-xl border text-left transition-all ${
                    cov.isPaid
                      ? 'bg-emerald-50/70 border-emerald-200 opacity-80 cursor-default'
                      : isSelected
                      ? 'bg-[#FFF8F2] border-[#C85A3F] ring-2 ring-[#C85A3F]/20 cursor-pointer'
                      : 'bg-white border-[#E5DCD5] hover:border-[#C85A3F]/60 cursor-pointer'
                  }`}
                >
                  <div className="flex items-center justify-between gap-1">
                    <span className="text-xs font-extrabold text-[#202124] truncate">{cov.coverName}</span>
                    {cov.isPaid ? (
                      <span className="inline-flex items-center gap-0.5 text-[9px] font-extrabold text-[#2E8B57] bg-emerald-100 px-1.5 py-0.5 rounded-full">
                        <CheckCircle2 className="w-2.5 h-2.5" /> PAID
                      </span>
                    ) : (
                      <span className="inline-flex items-center gap-0.5 text-[9px] font-extrabold text-amber-800 bg-amber-100 px-1.5 py-0.5 rounded-full">
                        <Clock className="w-2.5 h-2.5" /> UNPAID
                      </span>
                    )}
                  </div>
                  <p className="font-mono text-sm font-black text-[#C85A3F] mt-1">
                    {formatPrice(cov.allocatedAmountCents)}
                  </p>
                  {cov.items && cov.items.length > 0 && (
                    <p className="text-[10px] text-[#756B64] truncate mt-0.5">
                      {cov.items.map(i => `${i.name}×${i.count}`).join(', ')}
                    </p>
                  )}
                </button>
              );
            })}
          </div>
        </div>
      )}
    </div>
  );
};

export default SplitBillPanel;
