import React from 'react';
import { Gamepad2, X } from 'lucide-react';
import { PlayZoneGameId } from '../../shared/domain/playzone/types';
import PlayZoneHub, { PlayZoneRewardPerks } from './PlayZoneHub';

class PlayZoneErrorBoundary extends React.Component<
  { children: React.ReactNode; onReset?: () => void },
  { hasError: boolean }
> {
  constructor(props: { children: React.ReactNode; onReset?: () => void }) {
    super(props);
    this.state = { hasError: false };
  }

  static getDerivedStateFromError(): { hasError: boolean } {
    return { hasError: true };
  }

  render() {
    if (this.state.hasError) {
      return (
        <div className="p-6 text-center space-y-3">
          <p className="text-sm font-extrabold text-[#111827]">Could not load Play Zone right now.</p>
          <p className="text-xs text-[#6B7280]">Tap retry or refresh your page if a new update was just deployed.</p>
          <button
            type="button"
            onClick={() => {
              this.setState({ hasError: false });
              this.props.onReset?.();
            }}
            className="px-4 py-2 rounded-xl bg-[#16A34A] text-white text-xs font-extrabold cursor-pointer"
          >
            Retry
          </button>
        </div>
      );
    }
    return this.props.children;
  }
}

interface PlayZoneModalProps {
  isOpen: boolean;
  onClose: () => void;
  tenantId?: string;
  restaurantName?: string;
  tableNumber?: string;
  enabledGames?: PlayZoneGameId[];
  rewardPerks?: PlayZoneRewardPerks;
  activeOrderStatus?: string | null;
  onViewOrder?: () => void;
}

export const PlayZoneModal: React.FC<PlayZoneModalProps> = ({
  isOpen,
  onClose,
  tenantId,
  restaurantName,
  tableNumber,
  enabledGames,
  rewardPerks,
  activeOrderStatus,
  onViewOrder,
}) => {
  if (!isOpen) return null;

  return (
    <div
      className="fixed inset-0 z-[90] bg-black/65 backdrop-blur-sm flex items-end sm:items-center justify-center p-0 sm:p-4"
      onClick={onClose}
      role="dialog"
      aria-modal="true"
      aria-label="SpiralDine Play Zone"
    >
      <div
        onClick={(e) => e.stopPropagation()}
        className="bg-white border border-[#E5E7EB] w-full sm:max-w-xl rounded-t-3xl sm:rounded-3xl max-h-[92vh] flex flex-col overflow-hidden shadow-2xl"
      >
        <div className="px-4 py-3 border-b border-[#E5E7EB] bg-[#FAF8F5] flex items-center justify-between shrink-0">
          <div className="flex items-center gap-2">
            <div className="w-8 h-8 rounded-xl bg-[#16A34A] text-white flex items-center justify-center">
              <Gamepad2 className="w-4 h-4" />
            </div>
            <div>
              <h2 className="text-sm font-black text-[#111827] leading-tight">SpiralDine Play Zone</h2>
              <p className="text-[10px] text-[#6B7280] font-semibold">
                {restaurantName || 'Restaurant Lounge'}
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="w-8 h-8 rounded-xl bg-white border border-[#E5E7EB] text-[#6B7280] hover:text-[#111827] flex items-center justify-center cursor-pointer"
            aria-label="Close Play Zone"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        <div className="p-4 overflow-y-auto flex-1">
          <PlayZoneErrorBoundary>
            <PlayZoneHub
              tenantId={tenantId}
              restaurantName={restaurantName}
              tableNumber={tableNumber}
              enabledGames={enabledGames}
              rewardPerks={rewardPerks}
              activeOrderStatus={activeOrderStatus}
              onViewOrder={onViewOrder}
            />
          </PlayZoneErrorBoundary>
        </div>
      </div>
    </div>
  );
};

export default PlayZoneModal;
