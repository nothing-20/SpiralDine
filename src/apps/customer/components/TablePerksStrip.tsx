import React, { useState } from 'react';
import { createPortal } from 'react-dom';
import { Gamepad2, Instagram, Wifi } from 'lucide-react';
import { IDinerPerksConfig } from '../../../shared/domain/playzone/types';
import WifiConnectModal from './WifiConnectModal';
import PlayZoneModal from '../../../features/playzone/PlayZoneModal';

interface TablePerksStripProps {
  tenantId?: string;
  perks: IDinerPerksConfig;
  restaurantName?: string;
  tableNumber?: string;
  activeOrderStatus?: string | null;
  onViewOrder?: () => void;
  compact?: boolean;
}

/**
 * Compact table-side perks action strip: Free Wi-Fi, Instagram, and SpiralDine Play Zone.
 */
export const TablePerksStrip: React.FC<TablePerksStripProps> = ({
  tenantId,
  perks,
  restaurantName,
  tableNumber,
  activeOrderStatus,
  onViewOrder,
  compact = false,
}) => {
  const [wifiOpen, setWifiOpen] = useState(false);
  const [playZoneOpen, setPlayZoneOpen] = useState(false);

  const showWifi = perks.wifiEnabled && Boolean(perks.wifiSsid);
  const showInstagram = Boolean(perks.instagramUrl);
  const showPlayZone = perks.playZoneEnabled !== false;

  if (!showWifi && !showInstagram && !showPlayZone) return null;

  return (
    <>
      <div className={`flex flex-wrap items-center gap-2 ${compact ? 'pt-1' : 'pt-2'}`}>
        {showWifi && (
          <button
            type="button"
            onClick={() => setWifiOpen(true)}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-sky-50 hover:bg-sky-100 border border-sky-200 text-sky-800 text-[11px] font-extrabold transition-colors cursor-pointer"
          >
            <Wifi className="w-3.5 h-3.5 text-sky-600 shrink-0" />
            <span>Free Wi-Fi</span>
          </button>
        )}

        {showInstagram && (
          <a
            href={perks.instagramUrl}
            target="_blank"
            rel="noopener noreferrer"
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-pink-50 hover:bg-pink-100 border border-pink-200 text-pink-800 text-[11px] font-extrabold transition-colors"
          >
            <Instagram className="w-3.5 h-3.5 text-pink-600 shrink-0" />
            <span>{perks.instagramHandle || 'Instagram'}</span>
          </a>
        )}

        {showPlayZone && (
          <button
            type="button"
            onClick={() => setPlayZoneOpen(true)}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-[#F0FDF4] hover:bg-emerald-100 border border-emerald-300 text-[#166534] text-[11px] font-extrabold transition-colors cursor-pointer"
          >
            <Gamepad2 className="w-3.5 h-3.5 text-[#16A34A] shrink-0" />
            <span>Play Zone</span>
            <span className="px-1.5 py-0.5 rounded-full bg-[#16A34A] text-white text-[9px] font-black leading-none">
              {perks.enabledGames?.length || 7} Games
            </span>
          </button>
        )}
      </div>

      {showWifi &&
        (typeof document !== 'undefined'
          ? createPortal(
              <WifiConnectModal
                isOpen={wifiOpen}
                onClose={() => setWifiOpen(false)}
                restaurantName={restaurantName}
                ssid={perks.wifiSsid}
                password={perks.wifiPassword}
                security={perks.wifiSecurity}
              />,
              document.body
            )
          : (
              <WifiConnectModal
                isOpen={wifiOpen}
                onClose={() => setWifiOpen(false)}
                restaurantName={restaurantName}
                ssid={perks.wifiSsid}
                password={perks.wifiPassword}
                security={perks.wifiSecurity}
              />
            ))}

      {playZoneOpen &&
        (typeof document !== 'undefined'
          ? createPortal(
              <PlayZoneModal
                isOpen={playZoneOpen}
                onClose={() => setPlayZoneOpen(false)}
                tenantId={tenantId}
                restaurantName={restaurantName}
                tableNumber={tableNumber}
                enabledGames={perks.enabledGames}
                rewardPerks={{
                  enabled: perks.playRewardEnabled,
                  title: perks.playRewardTitle,
                  minPoints: perks.playRewardMinPoints,
                  discountAmount: perks.playRewardDiscountAmount,
                  minOrder: perks.playRewardMinOrder,
                }}
                activeOrderStatus={activeOrderStatus}
                onViewOrder={() => {
                  setPlayZoneOpen(false);
                  onViewOrder?.();
                }}
              />,
              document.body
            )
          : (
              <PlayZoneModal
                isOpen={playZoneOpen}
                onClose={() => setPlayZoneOpen(false)}
                tenantId={tenantId}
                restaurantName={restaurantName}
                tableNumber={tableNumber}
                enabledGames={perks.enabledGames}
                rewardPerks={{
                  enabled: perks.playRewardEnabled,
                  title: perks.playRewardTitle,
                  minPoints: perks.playRewardMinPoints,
                  discountAmount: perks.playRewardDiscountAmount,
                  minOrder: perks.playRewardMinOrder,
                }}
                activeOrderStatus={activeOrderStatus}
                onViewOrder={() => {
                  setPlayZoneOpen(false);
                  onViewOrder?.();
                }}
              />
            ))}
    </>
  );
};

export default TablePerksStrip;
