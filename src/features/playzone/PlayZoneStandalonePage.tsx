import React, { useEffect, useState } from 'react';
import { useNavigate, useParams, useSearchParams } from 'react-router-dom';
import { doc, getDoc } from 'firebase/firestore';
import { ArrowLeft } from 'lucide-react';
import { db } from '../../shared/firebase/config';
import { resolveDinerPerks, IDinerPerksConfig, DEFAULT_DINER_PERKS } from '../../shared/domain/playzone/types';
import PlayZoneHub from './PlayZoneHub';

/**
 * Standalone Play Zone route for direct links and Android Jetpack Compose WebView embedding (`?embed=1`).
 */
export const PlayZoneStandalonePage: React.FC = () => {
  const { tenantId } = useParams<{ tenantId: string }>();
  const [searchParams] = useSearchParams();
  const navigate = useNavigate();
  const isEmbedded = searchParams.get('embed') === '1';
  const tableParam = searchParams.get('table') || undefined;
  const roomParam = searchParams.get('room') || undefined;

  const [restaurantName, setRestaurantName] = useState('SpiralDine');
  const [perks, setPerks] = useState<IDinerPerksConfig>(DEFAULT_DINER_PERKS);

  useEffect(() => {
    if (!tenantId) return;
    let active = true;
    const loadInfo = async () => {
      try {
        const tenantSnap = await getDoc(doc(db, 'tenants', tenantId));
        const restSnap = !tenantSnap.exists() ? await getDoc(doc(db, 'restaurants', tenantId)) : null;
        const data = tenantSnap.exists() ? tenantSnap.data() : restSnap?.exists() ? restSnap.data() : null;
        if (active && data) {
          setRestaurantName(String(data.restaurantName || data.name || 'SpiralDine'));
          setPerks(resolveDinerPerks(data));
        }
      } catch {
        // Fallback to defaults silently
      }
    };
    loadInfo();
    return () => {
      active = false;
    };
  }, [tenantId]);

  return (
    <div className="min-h-screen bg-[#FAF8F5] text-[#111827] pb-10">
      {!isEmbedded && (
        <header className="bg-white border-b border-[#E5E7EB] px-4 py-3 sticky top-0 z-20 flex items-center justify-between">
          <button
            type="button"
            onClick={() => navigate(-1)}
            className="inline-flex items-center gap-1.5 text-xs font-extrabold text-[#111827] hover:text-[#16A34A] cursor-pointer"
          >
            <ArrowLeft className="w-4 h-4" />
            <span>Back to {restaurantName}</span>
          </button>
          <span className="text-xs font-black text-[#16A34A]">Play Zone</span>
        </header>
      )}

      <main className="max-w-xl mx-auto p-4">
        <PlayZoneHub
          tenantId={tenantId}
          restaurantName={restaurantName}
          tableNumber={tableParam}
          initialRoomCode={roomParam}
          enabledGames={perks.enabledGames}
        />
      </main>
    </div>
  );
};

export default PlayZoneStandalonePage;
