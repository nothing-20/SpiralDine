import React, { useState } from 'react';
import { Clock, Utensils } from 'lucide-react';
import { EditableQuantityStepper, type StepperVariant } from './EditableQuantityStepper';

export interface HorizontalMenuItemCardProps {
  id: string;
  name: string;
  description?: string;
  imageUrl?: string;
  isVeg?: boolean;
  isAvailable?: boolean;
  rating?: number | null;
  promoBadge?: string | null;
  prepTime?: number | string | null;
  dietaryTags?: string[];
  spiceLevel?: string;
  hasVariantsOrAddons?: boolean;
  formattedPrice: string;
  formattedOriginalPrice?: string | null;
  quantity: number;
  onQuantityChange: (nextQuantity: number) => void;
  onInitialAdd?: (e: React.MouseEvent<HTMLButtonElement>) => void;
  variant?: StepperVariant;
  addLabel?: string;
}

const formatStarRating = (rawRating: unknown): string | null => {
  const num = Number(rawRating);
  if (!Number.isFinite(num) || num <= 0) return null;
  const clamped = Math.min(5, num);
  const label = Number.isInteger(clamped) ? String(clamped) : clamped.toFixed(1).replace(/\.0$/, '');
  return `${label}★`;
};

/**
 * Unified horizontal menu item card:
 * Left: Image thumbnail | Right: Name + x★ rating, Description, Price + Editable Quantity Stepper.
 */
export const HorizontalMenuItemCard: React.FC<HorizontalMenuItemCardProps> = ({
  name,
  description,
  imageUrl,
  isVeg,
  isAvailable = true,
  rating,
  promoBadge,
  prepTime,
  dietaryTags,
  spiceLevel,
  hasVariantsOrAddons = false,
  formattedPrice,
  formattedOriginalPrice,
  quantity,
  onQuantityChange,
  onInitialAdd,
  variant = 'customer',
  addLabel = 'ADD',
}) => {
  const [imgFailed, setImgFailed] = useState(false);
  const starLabel = formatStarRating(rating);

  const borderTheme =
    variant === 'customer'
      ? 'border-[#E5E7EB] hover:border-[#16A34A]/40'
      : variant === 'staff'
      ? 'border-[#E3DED5] hover:border-[#C85A3F]/50'
      : 'border-[#E3DED5] hover:border-[#183B2B]/50';

  const customisableClass =
    variant === 'customer'
      ? 'text-[#16A34A] bg-[#F0FDF4]'
      : 'text-[#C85A3F] bg-[#FDF0E6]';

  return (
    <div
      className={`bg-white border ${borderTheme} rounded-2xl p-2.5 sm:p-3 flex items-stretch gap-3 shadow-xs hover:shadow-md transition-all duration-200 group ${
        !isAvailable ? 'opacity-65' : ''
      }`}
    >
      {/* Left: Square Item Image */}
      <div className="w-24 h-24 sm:w-28 sm:h-28 rounded-xl overflow-hidden bg-[#F9FAFB] border border-[#E5E7EB] relative shrink-0 self-center">
        {imageUrl && !imgFailed ? (
          <img
            src={imageUrl}
            alt={name}
            onError={() => setImgFailed(true)}
            className="w-full h-full object-cover group-hover:scale-105 transition-transform duration-300"
            loading="lazy"
          />
        ) : (
          <div className="w-full h-full flex flex-col items-center justify-center text-[#6B7280] bg-[#F0FDF4]/50 p-1.5 text-center">
            <Utensils className="w-5 h-5 sm:w-6 sm:h-6 text-[#16A34A]/45 mb-0.5" />
            <span className="text-[9px] font-semibold text-[#6B7280] leading-tight">Fresh Dish</span>
          </div>
        )}

        {promoBadge && (
          <span className="absolute top-1 left-1 bg-[#16A34A] text-white text-[8px] font-extrabold uppercase px-1.5 py-0.5 rounded shadow-xs max-w-[88%] truncate">
            {promoBadge}
          </span>
        )}

        {prepTime !== undefined && prepTime !== null && Number(prepTime) > 0 && (
          <span className="absolute bottom-1 right-1 bg-black/75 backdrop-blur-xs text-white text-[9px] font-bold px-1.5 py-0.5 rounded flex items-center gap-0.5">
            <Clock className="w-2.5 h-2.5 text-[#F0FDF4]" />
            <span>{prepTime}m</span>
          </span>
        )}

        {!isAvailable && (
          <div className="absolute inset-0 bg-black/60 backdrop-blur-xs flex items-center justify-center p-1">
            <span className="text-white text-[9px] font-extrabold bg-[#111827]/90 px-2 py-0.5 rounded uppercase tracking-wider text-center">
              Sold Out
            </span>
          </div>
        )}
      </div>

      {/* Right: Name + Rating, Description, Price + Add / Keyboard-Editable Stepper */}
      <div className="flex-1 min-w-0 flex flex-col justify-between gap-2 text-left">
        <div className="space-y-1">
          {/* Top line: Veg dot + Name on left, x★ review badge on right */}
          <div className="flex items-start justify-between gap-2">
            <div className="flex items-start gap-1.5 min-w-0">
              {isVeg !== undefined && (
                <span
                  className={`inline-flex items-center justify-center w-3.5 h-3.5 border rounded-xs shrink-0 mt-0.5 ${
                    isVeg ? 'border-[#2E8B57]' : 'border-rose-600'
                  }`}
                  title={isVeg ? 'Vegetarian' : 'Non-Vegetarian'}
                >
                  <span
                    className={`w-1.5 h-1.5 rounded-full ${
                      isVeg ? 'bg-[#2E8B57]' : 'bg-rose-600'
                    }`}
                  />
                </span>
              )}
              <h3 className="font-extrabold text-xs sm:text-sm text-[#111827] leading-snug line-clamp-2 break-words">
                {name}
              </h3>
            </div>

            {starLabel && (
              <span
                className="inline-flex items-center shrink-0 px-1.5 py-0.5 rounded-md bg-amber-50 border border-amber-200 text-amber-800 text-[10px] sm:text-[11px] font-extrabold tabular-nums"
                title={`Rated ${starLabel}`}
              >
                {starLabel}
              </span>
            )}
          </div>

          {(hasVariantsOrAddons || (dietaryTags && dietaryTags.length > 0) || spiceLevel) && (
            <div className="flex flex-wrap items-center gap-1">
              {hasVariantsOrAddons && (
                <span className={`inline-block text-[9px] font-bold px-1.5 py-0.5 rounded-md w-fit ${customisableClass}`}>
                  Customisable
                </span>
              )}
              {spiceLevel && (
                <span className="inline-block text-[9px] font-bold px-1.5 py-0.5 rounded-md bg-orange-50 text-orange-800 border border-orange-200/80">
                  {spiceLevel}
                </span>
              )}
              {dietaryTags?.slice(0, 2).map((tag) => (
                <span
                  key={tag}
                  className="inline-block text-[9px] font-bold px-1.5 py-0.5 rounded-md bg-emerald-50 text-emerald-800 border border-emerald-200/80"
                >
                  {tag}
                </span>
              ))}
            </div>
          )}

          {description && (
            <p className="text-[11px] text-[#6B7280] line-clamp-2 leading-snug">
              {description}
            </p>
          )}
        </div>

        {/* Bottom line: Price + Add / Stepper */}
        <div className="flex items-center justify-between gap-2 pt-1.5 border-t border-[#F3F4F6]">
          <div className="flex items-baseline gap-1.5 flex-wrap min-w-0">
            <span className="text-xs sm:text-sm font-extrabold text-[#111827] tabular-nums">
              {formattedPrice}
            </span>
            {formattedOriginalPrice && (
              <span className="text-[10px] text-[#6B7280] line-through tabular-nums">
                {formattedOriginalPrice}
              </span>
            )}
          </div>

          <EditableQuantityStepper
            quantity={quantity}
            onChange={onQuantityChange}
            onInitialAdd={onInitialAdd}
            itemName={name}
            variant={variant}
            addLabel={addLabel}
            hasVariantsOrAddons={hasVariantsOrAddons}
            disabled={!isAvailable}
          />
        </div>
      </div>
    </div>
  );
};

export default HorizontalMenuItemCard;
