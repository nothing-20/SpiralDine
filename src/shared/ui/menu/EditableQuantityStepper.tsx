import React, { useEffect, useState } from 'react';
import { Minus, Plus } from 'lucide-react';

export type StepperVariant = 'customer' | 'staff' | 'kitchen';

export interface EditableQuantityStepperProps {
  quantity: number;
  onChange: (nextQuantity: number) => void;
  itemName: string;
  variant?: StepperVariant;
  compact?: boolean;
  max?: number;
  addLabel?: string;
  hasVariantsOrAddons?: boolean;
  onInitialAdd?: (e: React.MouseEvent<HTMLButtonElement>) => void;
  disabled?: boolean;
  unavailableLabel?: string;
}

const VARIANT_STYLES: Record<
  StepperVariant,
  {
    wrapper: string;
    btn: string;
    input: string;
    addBtn: string;
  }
> = {
  customer: {
    wrapper: 'bg-[#F0FDF4] border-[#E5E7EB]',
    btn: 'bg-white hover:bg-[#E5E7EB] active:bg-[#E5E7EB] text-[#111827]',
    input: 'text-[#111827] focus:ring-[#16A34A]/40 focus:bg-white',
    addBtn: 'bg-[#16A34A] hover:bg-[#166534] text-white',
  },
  staff: {
    wrapper: 'bg-[#FDF0E6] border-[#F6C6B8]',
    btn: 'bg-white hover:bg-stone-100 active:bg-stone-200 text-[#C85A3F]',
    input: 'text-[#C85A3F] font-mono focus:ring-[#C85A3F]/40 focus:bg-white',
    addBtn: 'bg-[#C85A3F] hover:bg-[#B34E35] text-white',
  },
  kitchen: {
    wrapper: 'bg-[#FAF8F5] border-[#E3DED5]',
    btn: 'bg-white hover:bg-stone-100 active:bg-stone-200 text-[#183B2B]',
    input: 'text-[#183B2B] font-mono focus:ring-[#183B2B]/40 focus:bg-white',
    addBtn: 'bg-[#183B2B] hover:bg-[#132E22] text-white',
  },
};

/**
 * Shared quantity stepper supporting +/- buttons and direct keyboard numeric input.
 */
export const EditableQuantityStepper: React.FC<EditableQuantityStepperProps> = ({
  quantity,
  onChange,
  itemName,
  variant = 'customer',
  compact = false,
  max = 999,
  addLabel = 'ADD',
  hasVariantsOrAddons = false,
  onInitialAdd,
  disabled = false,
  unavailableLabel = 'Unavailable',
}) => {
  const styles = VARIANT_STYLES[variant];
  const [isEditing, setIsEditing] = useState(false);
  const [draft, setDraft] = useState(String(quantity));

  useEffect(() => {
    if (!isEditing) {
      setDraft(String(quantity));
    }
  }, [quantity, isEditing]);

  if (disabled) {
    return (
      <span className="inline-block text-center text-[10px] font-bold text-[#6B7280] bg-[#F3F4F6] px-2.5 py-1.5 rounded-lg uppercase">
        {unavailableLabel}
      </span>
    );
  }

  const commitDraft = (rawValue: string) => {
    const trimmed = rawValue.trim();
    if (!trimmed) {
      setDraft(String(quantity));
      return;
    }
    const parsed = parseInt(trimmed, 10);
    if (Number.isNaN(parsed)) {
      setDraft(String(quantity));
      return;
    }
    const clamped = Math.min(max, Math.max(0, parsed));
    setDraft(String(clamped));
    if (clamped !== quantity) {
      onChange(clamped);
    }
  };

  if (quantity <= 0) {
    return (
      <button
        type="button"
        onClick={(e) => {
          e.stopPropagation();
          if (onInitialAdd) {
            onInitialAdd(e);
          } else {
            onChange(1);
          }
        }}
        className={`px-3.5 py-1.5 min-h-[32px] text-xs font-extrabold rounded-xl transition-all shadow-xs flex items-center justify-center gap-1 cursor-pointer active:scale-95 shrink-0 ${styles.addBtn}`}
        aria-label={`Add ${itemName}`}
      >
        <Plus className="w-3.5 h-3.5" />
        <span>{addLabel}</span>
        {hasVariantsOrAddons && <span className="text-[9px] opacity-80">+</span>}
      </button>
    );
  }

  const btnSizeClass = compact ? 'w-6 h-6' : 'w-7 h-7 sm:w-6 sm:h-6';
  const inputSizeClass = compact ? 'w-8 h-6 text-[11px]' : 'w-9 sm:w-8 h-7 sm:h-6 text-xs';

  return (
    <div
      onClick={(e) => e.stopPropagation()}
      className={`inline-flex items-center gap-1 p-0.5 sm:p-1 rounded-xl border shadow-xs shrink-0 ${styles.wrapper}`}
    >
      <button
        type="button"
        onClick={(e) => {
          e.stopPropagation();
          onChange(Math.max(0, quantity - 1));
        }}
        className={`${btnSizeClass} font-extrabold rounded-lg flex items-center justify-center text-xs shadow-xs cursor-pointer transition-colors ${styles.btn}`}
        aria-label={`Decrease ${itemName} quantity`}
      >
        <Minus className="w-3 h-3 sm:w-3.5 sm:h-3.5" />
      </button>

      <input
        type="text"
        inputMode="numeric"
        pattern="[0-9]*"
        aria-label={`${itemName} quantity`}
        value={isEditing ? draft : String(quantity)}
        onFocus={(e) => {
          setIsEditing(true);
          setDraft(String(quantity));
          e.currentTarget.select();
        }}
        onChange={(e) => {
          const sanitized = e.target.value.replace(/[^0-9]/g, '').slice(0, 4);
          setDraft(sanitized);
        }}
        onBlur={() => {
          setIsEditing(false);
          commitDraft(draft);
        }}
        onKeyDown={(e) => {
          if (e.key === 'Enter') {
            e.preventDefault();
            setIsEditing(false);
            commitDraft(draft);
            e.currentTarget.blur();
          } else if (e.key === 'Escape') {
            e.preventDefault();
            setDraft(String(quantity));
            setIsEditing(false);
            e.currentTarget.blur();
          }
        }}
        className={`${inputSizeClass} bg-transparent text-center font-extrabold rounded-md outline-none focus:ring-2 tabular-nums transition-colors`}
      />

      <button
        type="button"
        onClick={(e) => {
          e.stopPropagation();
          onChange(Math.min(max, quantity + 1));
        }}
        className={`${btnSizeClass} font-extrabold rounded-lg flex items-center justify-center text-xs shadow-xs cursor-pointer transition-colors ${styles.btn}`}
        aria-label={`Increase ${itemName} quantity`}
      >
        <Plus className="w-3 h-3 sm:w-3.5 sm:h-3.5" />
      </button>
    </div>
  );
};

export default EditableQuantityStepper;
