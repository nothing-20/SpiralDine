import React, { useEffect, useMemo, useState } from 'react';
import { createPortal } from 'react-dom';
import { Minus, Plus, RefreshCw, ShoppingBag, Trash2, Upload, Users, X } from 'lucide-react';
import toast from 'react-hot-toast';
import { useCurrency } from '../../../context/CurrencyContext';
import {
  fetchGroupTableCart,
  IGroupCartItem,
  mutateGroupTableCart,
} from '../../../features/playzone/customerExtrasApi';

interface LocalCartCandidate {
  itemId: string;
  name: string;
  price: number;
  imageUrl?: string;
  isVeg?: boolean;
  count: number;
  notes?: string;
}

interface GroupTableCartDrawerProps {
  isOpen: boolean;
  onClose: () => void;
  tenantId: string;
  tableNumber: string;
  restaurantName?: string;
  defaultDinerName?: string;
  localCartItems: LocalCartCandidate[];
  onLoadGroupCartToOrder: (items: IGroupCartItem[]) => void;
}

export const GroupTableCartDrawer: React.FC<GroupTableCartDrawerProps> = ({
  isOpen,
  onClose,
  tenantId,
  tableNumber,
  restaurantName,
  defaultDinerName,
  localCartItems,
  onLoadGroupCartToOrder,
}) => {
  const { formatPrice } = useCurrency();
  const [dinerName, setDinerName] = useState(() => {
    try {
      return localStorage.getItem('spiraldine_group_name') || defaultDinerName || 'Diner';
    } catch {
      return defaultDinerName || 'Diner';
    }
  });
  const [groupItems, setGroupItems] = useState<IGroupCartItem[]>([]);
  const [loading, setLoading] = useState(false);
  const [busy, setBusy] = useState(false);

  const loadCart = async () => {
    if (!tenantId || !tableNumber) return;
    setLoading(true);
    try {
      const items = await fetchGroupTableCart(tenantId, tableNumber);
      setGroupItems(items);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    if (!isOpen) return;
    loadCart();
    const timer = setInterval(() => {
      if (!document.hidden) {
        fetchGroupTableCart(tenantId, tableNumber).then(setGroupItems).catch(() => {});
      }
    }, 2200);
    return () => clearInterval(timer);
  }, [isOpen, tenantId, tableNumber]);

  const handleSaveName = (val: string) => {
    setDinerName(val);
    try {
      localStorage.setItem('spiraldine_group_name', val);
    } catch {
      // ignore
    }
  };

  const handleImportMyItems = async () => {
    if (localCartItems.length === 0) {
      toast('Add items to your menu basket first, then share them to the group cart!');
      return;
    }
    setBusy(true);
    try {
      const next = await mutateGroupTableCart({
        tenantId,
        tableNumber,
        op: 'import',
        addedBy: dinerName.trim() || 'Diner',
        items: localCartItems,
      });
      setGroupItems(next);
      toast.success('Added your items to the shared table cart!');
    } catch (err: any) {
      toast.error(err?.message || 'Failed to sync group cart.');
    } finally {
      setBusy(false);
    }
  };

  const handleSetCount = async (item: IGroupCartItem, nextCount: number) => {
    setBusy(true);
    try {
      const next = await mutateGroupTableCart({
        tenantId,
        tableNumber,
        op: 'set',
        addedBy: dinerName.trim() || 'Diner',
        targetAddedBy: item.addedBy,
        itemId: item.itemId,
        count: nextCount,
      });
      setGroupItems(next);
    } catch (err: any) {
      toast.error(err?.message || 'Could not update item.');
    } finally {
      setBusy(false);
    }
  };

  const handleClearGroup = async () => {
    setBusy(true);
    try {
      const next = await mutateGroupTableCart({
        tenantId,
        tableNumber,
        op: 'clear',
        addedBy: dinerName.trim() || 'Diner',
      });
      setGroupItems(next);
      toast.success('Group table cart cleared.');
    } catch (err: any) {
      toast.error(err?.message || 'Could not clear group cart.');
    } finally {
      setBusy(false);
    }
  };

  const totalAmount = useMemo(
    () => groupItems.reduce((sum, item) => sum + Number(item.price || 0) * Number(item.count || 1), 0),
    [groupItems]
  );

  const contributors = useMemo(
    () => Array.from(new Set(groupItems.map((i) => i.addedBy))),
    [groupItems]
  );

  if (!isOpen) return null;

  const modalContent = (
    <div
      className="fixed inset-0 z-[90] bg-black/65 backdrop-blur-sm flex items-end sm:items-center justify-center p-0 sm:p-4"
      onClick={onClose}
      role="dialog"
      aria-modal="true"
      aria-label="Shared Group Table Cart"
    >
      <div
        onClick={(e) => e.stopPropagation()}
        className="bg-white border border-[#E5E7EB] w-full sm:max-w-lg rounded-t-3xl sm:rounded-3xl max-h-[90vh] flex flex-col overflow-hidden shadow-2xl text-left"
      >
        <div className="px-4 py-3.5 border-b border-[#E5E7EB] bg-[#FAF8F5] flex items-center justify-between">
          <div className="flex items-center gap-2.5">
            <div className="w-9 h-9 rounded-xl bg-[#16A34A] text-white flex items-center justify-center shrink-0">
              <Users className="w-4 h-4" />
            </div>
            <div>
              <h3 className="text-sm font-black text-[#111827]">Group Table Cart · Table {tableNumber}</h3>
              <p className="text-[10px] text-[#6B7280] font-semibold">
                {restaurantName || 'Restaurant'} · Live multi-phone basket sync
              </p>
            </div>
          </div>
          <div className="flex items-center gap-1.5">
            <button
              type="button"
              onClick={loadCart}
              className="p-2 rounded-xl bg-white border border-[#E5E7EB] text-[#6B7280] hover:text-[#111827] cursor-pointer"
              aria-label="Refresh group cart"
            >
              <RefreshCw className={`w-3.5 h-3.5 ${loading ? 'animate-spin' : ''}`} />
            </button>
            <button
              type="button"
              onClick={onClose}
              className="p-2 rounded-xl bg-white border border-[#E5E7EB] text-[#6B7280] hover:text-[#111827] cursor-pointer"
              aria-label="Close"
            >
              <X className="w-4 h-4" />
            </button>
          </div>
        </div>

        <div className="p-4 overflow-y-auto space-y-4 flex-1">
          <div className="flex flex-col sm:flex-row gap-2 sm:items-end justify-between bg-[#FAF8F5] border border-[#E5E7EB] p-3 rounded-2xl">
            <div className="flex-1 space-y-1">
              <label className="text-[10px] font-extrabold uppercase text-[#6B7280] block">
                Your Name (shown next to your dishes)
              </label>
              <input
                type="text"
                value={dinerName}
                maxLength={24}
                onChange={(e) => handleSaveName(e.target.value)}
                placeholder="e.g. Rahul"
                className="w-full px-3 py-1.5 rounded-xl bg-white border border-[#E5E7EB] text-xs font-bold text-[#111827]"
              />
            </div>

            <button
              type="button"
              disabled={busy || localCartItems.length === 0}
              onClick={handleImportMyItems}
              className="px-3 py-2 rounded-xl bg-[#16A34A] hover:bg-[#166534] disabled:opacity-50 text-white text-xs font-extrabold flex items-center justify-center gap-1.5 shrink-0 cursor-pointer"
            >
              <Upload className="w-3.5 h-3.5" />
              <span>Share My Basket ({localCartItems.reduce((s, i) => s + i.count, 0)})</span>
            </button>
          </div>

          {contributors.length > 0 && (
            <div className="flex flex-wrap items-center gap-1.5">
              <span className="text-[10px] font-bold uppercase text-[#6B7280]">Ordering at Table:</span>
              {contributors.map((name) => (
                <span
                  key={name}
                  className="px-2 py-0.5 rounded-full bg-emerald-50 border border-emerald-200 text-emerald-800 text-[10px] font-extrabold"
                >
                  {name}
                </span>
              ))}
            </div>
          )}

          {groupItems.length === 0 ? (
            <div className="py-10 text-center space-y-2 border border-dashed border-[#E5E7EB] rounded-2xl">
              <ShoppingBag className="w-8 h-8 text-[#6B7280]/40 mx-auto" />
              <p className="text-xs font-extrabold text-[#111827]">Group Table Cart is empty</p>
              <p className="text-[11px] text-[#6B7280] max-w-xs mx-auto">
                Everyone at Table {tableNumber} can scan the table QR, add dishes on their phone, and click{' '}
                <strong>Share My Basket</strong> so the whole table reviews one combined order!
              </p>
            </div>
          ) : (
            <div className="space-y-2 divide-y divide-[#E5E7EB]/60">
              {groupItems.map((item) => (
                <div key={`${item.itemId}-${item.addedBy}`} className="pt-2.5 first:pt-0 flex items-center justify-between gap-2">
                  <div className="min-w-0 flex-1">
                    <div className="flex items-center gap-1.5">
                      <span className="text-xs font-extrabold text-[#111827] truncate">{item.name}</span>
                      <span className="px-1.5 py-0.5 rounded bg-emerald-50 text-emerald-800 text-[9px] font-extrabold shrink-0">
                        {item.addedBy}
                      </span>
                    </div>
                    <span className="text-[11px] font-bold text-[#6B7280]">
                      {formatPrice(item.price)} × {item.count} = {formatPrice(item.price * item.count)}
                    </span>
                  </div>

                  <div className="inline-flex items-center gap-1 bg-[#F0FDF4] border border-[#16A34A]/30 rounded-xl px-1.5 py-1 shrink-0">
                    <button
                      type="button"
                      disabled={busy}
                      onClick={() => handleSetCount(item, item.count - 1)}
                      className="p-1 text-[#16A34A] hover:bg-white rounded-lg cursor-pointer"
                      aria-label="Decrease quantity"
                    >
                      <Minus className="w-3 h-3" />
                    </button>
                    <span className="text-xs font-black text-[#111827] w-5 text-center tabular-nums">
                      {item.count}
                    </span>
                    <button
                      type="button"
                      disabled={busy}
                      onClick={() => handleSetCount(item, item.count + 1)}
                      className="p-1 text-[#16A34A] hover:bg-white rounded-lg cursor-pointer"
                      aria-label="Increase quantity"
                    >
                      <Plus className="w-3 h-3" />
                    </button>
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>

        {groupItems.length > 0 && (
          <div className="p-4 border-t border-[#E5E7EB] bg-[#FAF8F5] flex items-center justify-between gap-2">
            <div>
              <span className="text-[10px] font-bold uppercase text-[#6B7280] block">Combined Total</span>
              <span className="text-base font-black text-[#111827]">{formatPrice(totalAmount)}</span>
            </div>
            <div className="flex items-center gap-2">
              <button
                type="button"
                disabled={busy}
                onClick={handleClearGroup}
                className="px-3 py-2.5 rounded-xl bg-white border border-[#E5E7EB] text-xs font-bold text-rose-600 flex items-center gap-1 cursor-pointer"
              >
                <Trash2 className="w-3.5 h-3.5" />
                <span>Clear</span>
              </button>
              <button
                type="button"
                onClick={() => {
                  onLoadGroupCartToOrder(groupItems);
                  onClose();
                }}
                className="px-4 py-2.5 rounded-xl bg-[#16A34A] hover:bg-[#166534] text-white text-xs font-extrabold cursor-pointer shadow-sm"
              >
                Review &amp; Place Group Order →
              </button>
            </div>
          </div>
        )}
      </div>
    </div>
  );

  return typeof document !== 'undefined' ? createPortal(modalContent, document.body) : modalContent;
};

export default GroupTableCartDrawer;
