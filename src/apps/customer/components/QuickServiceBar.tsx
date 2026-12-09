import React, { useState } from 'react';
import { Bell, Check, Droplets, Sparkles, Utensils } from 'lucide-react';
import toast from 'react-hot-toast';
import { sendQuickServiceRequest } from '../../../features/playzone/customerExtrasApi';

interface QuickServiceBarProps {
  tenantId?: string;
  tableNumber?: string;
  tableId?: string;
  branchId?: string;
  sessionId?: string;
  compact?: boolean;
  layout?: 'row' | 'grid';
}

type ServiceActionType = 'Water Refill' | 'Extra Plates/Cutlery' | 'Clean Table' | 'Call Waiter';

const QUICK_ACTIONS: Array<{
  type: ServiceActionType;
  label: string;
  icon: React.FC<{ className?: string }>;
}> = [
  { type: 'Water Refill', label: 'Water', icon: Droplets },
  { type: 'Extra Plates/Cutlery', label: 'Cutlery', icon: Utensils },
  { type: 'Clean Table', label: 'Clean Table', icon: Sparkles },
  { type: 'Call Waiter', label: 'Call Waiter', icon: Bell },
];

export const QuickServiceBar: React.FC<QuickServiceBarProps> = ({
  tenantId,
  tableNumber,
  tableId,
  branchId,
  sessionId,
  compact = false,
  layout = 'row',
}) => {
  const [sendingType, setSendingType] = useState<ServiceActionType | null>(null);
  const [sentAtMap, setSentAtMap] = useState<Partial<Record<ServiceActionType, number>>>({});

  if (!tenantId) return null;

  const handleTap = async (type: ServiceActionType) => {
    const lastSent = sentAtMap[type] || 0;
    if (Date.now() - lastSent < 15000) {
      toast(`${type} was just requested — staff is on the way!`, { id: `qs-${type}` });
      return;
    }

    setSendingType(type);
    try {
      await sendQuickServiceRequest({
        tenantId,
        tableNumber: tableNumber || 'Bar',
        tableId,
        branchId,
        sessionId,
        type,
      });
      setSentAtMap((prev) => ({ ...prev, [type]: Date.now() }));
      toast.success(`${type} requested for Table ${tableNumber || 'Bar'}!`);
    } catch (err: any) {
      toast.error(err?.message || 'Unable to send request right now.');
    } finally {
      setSendingType(null);
    }
  };

  const containerClass =
    layout === 'grid'
      ? 'grid grid-cols-2 gap-2 w-full'
      : `grid grid-cols-2 sm:flex sm:flex-wrap sm:items-center gap-1.5 ${compact ? '' : 'pt-1'}`;

  return (
    <div className={containerClass}>
      {QUICK_ACTIONS.map(({ type, label, icon: Icon }) => {
        const isSent = Boolean(sentAtMap[type] && Date.now() - (sentAtMap[type] || 0) < 15000);
        const isBusy = sendingType === type;
        return (
          <button
            key={type}
            type="button"
            disabled={isBusy}
            onClick={() => handleTap(type)}
            className={`inline-flex items-center justify-center gap-1.5 px-3 py-2 min-h-[36px] rounded-xl border text-[11px] font-bold transition-all cursor-pointer active:scale-95 ${
              isSent
                ? 'bg-emerald-50 border-emerald-300 text-emerald-800'
                : 'bg-[#FAF8F5] hover:bg-[#F0FDF4] border-[#E5E7EB] hover:border-[#16A34A]/40 text-[#111827]'
            }`}
          >
            {isSent ? (
              <Check className="w-3.5 h-3.5 text-emerald-600 shrink-0" />
            ) : (
              <Icon className="w-3.5 h-3.5 text-[#16A34A] shrink-0" />
            )}
            <span className="truncate">{isBusy ? 'Sending...' : isSent ? `${label} Sent` : label}</span>
          </button>
        );
      })}
    </div>
  );
};

export default QuickServiceBar;
