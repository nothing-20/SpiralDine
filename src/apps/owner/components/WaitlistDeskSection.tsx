import React, { useEffect, useState } from 'react';
import { BellRing, Check, Copy, ExternalLink, QrCode, Ticket, Users, X } from 'lucide-react';
import { collection, onSnapshot } from 'firebase/firestore';
import toast from 'react-hot-toast';
import { db } from '../../../config/firebase';
import { updateWaitlistTokenStatus } from '../../../features/playzone/customerExtrasApi';

interface WaitlistDoc {
  id: string;
  tokenCode: string;
  queueNumber: number;
  name: string;
  phone?: string;
  partySize: number;
  status: 'waiting' | 'notified' | 'seated' | 'cancelled';
  assignedTable?: string | null;
  createdAt?: string;
}

interface WaitlistDeskSectionProps {
  tenantId: string;
  restaurantName?: string;
}

export const WaitlistDeskSection: React.FC<WaitlistDeskSectionProps> = ({
  tenantId,
  restaurantName,
}) => {
  const [entries, setEntries] = useState<WaitlistDoc[]>([]);
  const [busyId, setBusyId] = useState<string | null>(null);
  const [copiedLink, setCopiedLink] = useState(false);

  useEffect(() => {
    if (!tenantId) return;
    const colRef = collection(db, 'restaurants', tenantId, 'waitlist');
    const unsub = onSnapshot(
      colRef,
      (snap) => {
        const rows: WaitlistDoc[] = [];
        snap.forEach((docSnap) => {
          const data = docSnap.data() as any;
          if (['waiting', 'notified'].includes(data.status)) {
            rows.push({
              id: docSnap.id,
              tokenCode: data.tokenCode || `#Q-${data.queueNumber || 1}`,
              queueNumber: Number(data.queueNumber || 0),
              name: data.name || 'Guest',
              phone: data.phone || '',
              partySize: Number(data.partySize || 2),
              status: data.status,
              assignedTable: data.assignedTable || null,
              createdAt: data.createdAt,
            });
          }
        });
        rows.sort((a, b) => a.queueNumber - b.queueNumber);
        setEntries(rows);
      },
      () => {}
    );
    return () => unsub();
  }, [tenantId]);

  const waitlistUrl =
    typeof window !== 'undefined'
      ? `${window.location.origin}/waitlist/${tenantId}`
      : `https://dine.spiralworld.in/waitlist/${tenantId}`;

  const handleAction = async (tokenId: string, status: 'notified' | 'seated' | 'cancelled') => {
    setBusyId(tokenId);
    try {
      await updateWaitlistTokenStatus({ tenantId, tokenId, status });
      toast.success(
        status === 'notified'
          ? 'Guest notified that their table is ready!'
          : status === 'seated'
          ? 'Marked guest seated.'
          : 'Removed from queue.'
      );
    } catch (err: any) {
      toast.error(err?.message || 'Queue update failed.');
    } finally {
      setBusyId(null);
    }
  };

  return (
    <div className="p-4 sm:p-5 rounded-2xl bg-white border border-[#D8DDD6] shadow-2xs space-y-4">
      <div className="flex flex-col md:flex-row md:items-center justify-between gap-3">
        <div className="flex items-center gap-2.5">
          <div className="w-9 h-9 rounded-xl bg-[#FAF8F4] border border-[#D8DDD6] flex items-center justify-center text-[#D94F2B]">
            <Ticket className="w-4 h-4" />
          </div>
          <div>
            <h3 className="text-sm font-extrabold text-[#17202A]">
              Entrance Waitlist Queue ({entries.length} waiting)
            </h3>
            <p className="text-[11px] text-[#5F675F]">
              Place the Entrance QR at your host desk so walk-in guests see wait times and claim live tokens.
            </p>
          </div>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <button
            type="button"
            onClick={() => {
              navigator.clipboard?.writeText(waitlistUrl).catch(() => {});
              setCopiedLink(true);
              toast.success('Entrance waitlist link copied!');
              setTimeout(() => setCopiedLink(false), 2000);
            }}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-[#FAF8F4] border border-[#D8DDD6] hover:border-[#D94F2B] text-xs font-bold text-[#202820] cursor-pointer"
          >
            {copiedLink ? <Check className="w-3.5 h-3.5 text-emerald-600" /> : <Copy className="w-3.5 h-3.5" />}
            <span>{copiedLink ? 'Copied' : 'Copy Entrance QR URL'}</span>
          </button>

          <a
            href={`https://api.qrserver.com/v1/create-qr-code/?size=400x400&data=${encodeURIComponent(waitlistUrl)}`}
            target="_blank"
            rel="noopener noreferrer"
            download={`${(restaurantName || 'restaurant').replace(/\s+/g, '-')}-waitlist-qr.png`}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-[#12352D] text-white text-xs font-extrabold"
          >
            <QrCode className="w-3.5 h-3.5" />
            <span>Entrance QR PNG</span>
            <ExternalLink className="w-3 h-3 opacity-80" />
          </a>
        </div>
      </div>

      {entries.length === 0 ? (
        <div className="p-4 rounded-xl bg-[#FAF8F4] border border-dashed border-[#D8DDD6] text-xs text-[#5F675F] font-semibold">
          No guests in the entrance waitlist right now.
        </div>
      ) : (
        <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-2.5">
          {entries.map((item) => (
            <div
              key={item.id}
              className={`p-3 rounded-xl border space-y-2 ${
                item.status === 'notified'
                  ? 'bg-emerald-50 border-emerald-300'
                  : 'bg-[#FAF8F4] border-[#D8DDD6]'
              }`}
            >
              <div className="flex items-start justify-between gap-2">
                <div>
                  <span className="font-mono text-xs font-black text-[#D94F2B]">{item.tokenCode}</span>
                  <p className="text-xs font-extrabold text-[#17202A]">{item.name}</p>
                  <p className="text-[11px] text-[#5F675F] flex items-center gap-1">
                    <Users className="w-3 h-3" />
                    <span>Party of {item.partySize}</span>
                    {item.phone ? <span>· {item.phone}</span> : null}
                  </p>
                </div>
                <span
                  className={`px-2 py-0.5 rounded-full text-[10px] font-extrabold uppercase ${
                    item.status === 'notified'
                      ? 'bg-emerald-600 text-white'
                      : 'bg-amber-100 text-amber-800'
                  }`}
                >
                  {item.status}
                </span>
              </div>

              <div className="flex items-center gap-1.5 pt-1">
                {item.status === 'waiting' && (
                  <button
                    type="button"
                    disabled={busyId === item.id}
                    onClick={() => handleAction(item.id, 'notified')}
                    className="flex-1 py-1.5 px-2 rounded-lg bg-[#D94F2B] hover:bg-[#C2411F] text-white text-[11px] font-extrabold inline-flex items-center justify-center gap-1 cursor-pointer"
                  >
                    <BellRing className="w-3 h-3" />
                    <span>Notify Ready</span>
                  </button>
                )}
                <button
                  type="button"
                  disabled={busyId === item.id}
                  onClick={() => handleAction(item.id, 'seated')}
                  className="flex-1 py-1.5 px-2 rounded-lg bg-emerald-600 hover:bg-emerald-700 text-white text-[11px] font-extrabold inline-flex items-center justify-center gap-1 cursor-pointer"
                >
                  <Check className="w-3 h-3" />
                  <span>Seated</span>
                </button>
                <button
                  type="button"
                  disabled={busyId === item.id}
                  onClick={() => handleAction(item.id, 'cancelled')}
                  className="p-1.5 rounded-lg bg-white border border-[#D8DDD6] text-[#5F675F] hover:text-rose-600 cursor-pointer"
                  title="Cancel queue token"
                >
                  <X className="w-3.5 h-3.5" />
                </button>
              </div>
            </div>
          ))}
        </div>
      )}
    </div>
  );
};

export default WaitlistDeskSection;
