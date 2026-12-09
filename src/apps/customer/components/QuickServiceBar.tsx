import React, { useState } from 'react';
import { Bell, Check, Droplets, Sparkles, Utensils } from 'lucide-react';
import toast from 'react-hot-toast';
import { sendQuickServiceRequest } from '../../../features/playzone/customerExtrasApi';

interface QuickServiceBarProps {
  tenantId?: string;
  tableNumber?: string;
  branchId?: string;
  sessionId?: string;
  compact?: boolean;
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
  branchId,
  sessionId,
  compact = false,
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

  return (
    <div className={`flex flex-wrap items-center gap-1.5 ${compact ? '' : 'pt-1'}`}>
      {QUICK_ACTIONS.map(({ type, label, icon: Icon }) => {
        const isSent = Boolean(sentAtMap[type] && Date.now() - (sentAtMap[type] || 0) < 15000);
        const isBusy = sendingType === type;
        return (
          <button
            key={type}
            type="button"
            disabled={isBusy}
            onClick={() => handleTap(type)}
            className={`inline-flex items-center gap-1 px-2.5 py-1 rounded-xl border text-[11px] font-bold transition-all cursor-pointer active:scale-95 ${
              isSent
                ? 'bg-emerald-50 border-emerald-300 text-emerald-800'
                : 'bg-[#FAF8F5] hover:bg-[#F0FDF4] border-[#E5E7EB] hover:border-[#16A34A]/40 text-[#111827]'
            }`}
          >
            {isSent ? (
              <Check className="w-3 h-3 text-emerald-600 shrink-0" />
            ) : (
              <Icon className="w-3 h-3 text-[#16A34A] shrink-0" />
            )}
            <span>{isBusy ? 'Sending...' : isSent ? `${label} Sent` : label}</span>
          </button>
        );
      })}
    </div>
  );
};

export default QuickServiceBar;
