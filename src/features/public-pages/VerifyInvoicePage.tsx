import React, { useEffect, useState } from 'react';
import { useSearchParams, Link } from 'react-router-dom';
import { doc, getDoc } from 'firebase/firestore';
import { db } from '../../config/firebase';
import { formatPrice, formatAddress } from '../../utils/format';
import { CheckCircle2, Clock, AlertTriangle, ShieldCheck, ArrowLeft, Receipt } from 'lucide-react';

interface VerifiedInvoicePayload {
  verified: boolean;
  invoiceMatch?: boolean;
  isSettled: boolean;
  tenantId: string;
  orderId: string;
  invoiceNumber: string;
  orderNumber?: string;
  restaurantName: string;
  restaurantAddress?: string;
  gstNumber?: string;
  fssaiNumber?: string;
  tableNumber: string;
  customerName: string;
  paymentStatus: string;
  status: string;
  paidAt?: string | null;
  createdAt?: string | null;
  subtotal: number;
  tax: number;
  serviceCharge: number;
  discount: number;
  roundOff: number;
  total: number;
  paymentMethod?: string;
  paymentBreakdown?: Record<string, number>;
  reprintCount?: number;
  items: Array<{
    name: string;
    count: number;
    pricePerUnit: number;
    isComplimentary?: boolean;
  }>;
  error?: string;
}

export const VerifyInvoicePage: React.FC = () => {
  const [searchParams] = useSearchParams();
  const tenantId = (searchParams.get('tenant') || '').trim();
  const orderId = (searchParams.get('order') || '').trim();
  const inv = (searchParams.get('inv') || '').trim();

  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [invoice, setInvoice] = useState<VerifiedInvoicePayload | null>(null);

  useEffect(() => {
    let cancelled = false;

    const loadVerification = async () => {
      if (!tenantId || !orderId) {
        setError('Missing invoice verification parameters in QR link.');
        setLoading(false);
        return;
      }

      setLoading(true);
      setError(null);

      try {
        try {
          const apiUrl = `/api/verify-invoice?tenant=${encodeURIComponent(tenantId)}&order=${encodeURIComponent(
            orderId
          )}${inv ? `&inv=${encodeURIComponent(inv)}` : ''}`;
          const res = await fetch(apiUrl, { headers: { Accept: 'application/json' } });
          const contentType = res.headers.get('content-type') || '';

          if (contentType.includes('application/json')) {
            const json = (await res.json()) as VerifiedInvoicePayload;
            if (!cancelled) {
              if (!res.ok || !json.verified) {
                setError(json.error || 'Could not find this settlement record.');
              } else {
                setInvoice(json);
              }
            }
            return;
          }
        } catch {
          // Fallback to direct Firestore read if running in local dev without API functions
        }

        const [orderSnap, tenantSnap, restSnap] = await Promise.all([
          getDoc(doc(db, 'restaurants', tenantId, 'orders', orderId)),
          getDoc(doc(db, 'tenants', tenantId)),
          getDoc(doc(db, 'restaurants', tenantId)),
        ]);

        if (!orderSnap.exists()) {
          if (!cancelled) setError('Settlement record not found or requires authorized access.');
          return;
        }

        const d = orderSnap.data() || {};
        const t = tenantSnap.exists() ? tenantSnap.data() || {} : {};
        const r = restSnap.exists() ? restSnap.data() || {} : {};
        const items = (Array.isArray(d.items) ? d.items : []).map((it: any) => ({
          name: String(it.name || 'Item'),
          count: Number(it.count ?? it.quantity ?? 1) || 1,
          pricePerUnit: Number(it.pricePerUnit ?? it.price ?? 0) || 0,
          isComplimentary: Boolean(it.isComplimentary),
        }));
        const fallbackSub = items.reduce(
          (acc, it) => acc + (it.isComplimentary ? 0 : it.pricePerUnit * it.count),
          0
        );
        const subtotal = Number(d.subtotal || 0) > 0 ? Number(d.subtotal) : fallbackSub;
        const tax = Number(d.tax ?? d.taxAmount ?? 0);
        const serviceCharge = Number(d.serviceCharge ?? 0);
        const discount = Number(d.discount ?? d.discountAmount ?? 0);
        const roundOff = Number(d.roundOff ?? 0);
        const total =
          Number(d.total || 0) > 0
            ? Number(d.total)
            : Math.max(0, subtotal - discount + tax + serviceCharge + roundOff);
        const paymentStatus = String(d.paymentStatus || 'pending').toLowerCase();
        const status = String(d.status || 'PENDING').toUpperCase();

        if (!cancelled) {
          setInvoice({
            verified: true,
            invoiceMatch: !inv || !d.invoiceNumber || String(d.invoiceNumber).toUpperCase() === inv.toUpperCase(),
            isSettled: paymentStatus === 'paid' || status === 'COMPLETED',
            tenantId,
            orderId,
            invoiceNumber: String(d.invoiceNumber || d.orderNumber || `INV-${orderId.slice(-6).toUpperCase()}`),
            restaurantName: String(t.restaurantName || t.name || r.restaurantName || r.name || 'SpiralDine Restaurant'),
            restaurantAddress: formatAddress(t.address || r.address),
            gstNumber: String(t.gstNumber || r.gstNumber || ''),
            fssaiNumber: String(t.fssaiNumber || r.fssaiNumber || ''),
            tableNumber: String(d.tableNumber || 'Walk-In'),
            customerName: String(d.customerName || 'Guest'),
            paymentStatus,
            status,
            paidAt: d.paidAt || null,
            createdAt: d.createdAt || null,
            subtotal,
            tax,
            serviceCharge,
            discount,
            roundOff,
            total,
            paymentMethod: String(d.paymentMethod || ''),
            paymentBreakdown: d.paymentMethods || {},
            reprintCount: Number(d.reprintCount || 0),
            items,
          });
        }
      } catch (err: any) {
        if (!cancelled) {
          setError(err?.message || 'Unable to verify settlement record.');
        }
      } finally {
        if (!cancelled) setLoading(false);
      }
    };

    loadVerification();
    return () => {
      cancelled = true;
    };
  }, [tenantId, orderId, inv]);

  const settlementModes = (() => {
    if (!invoice) return '';
    const m = invoice.paymentBreakdown || {};
    const parts: string[] = [];
    if (m.cash) parts.push(`Cash: ${formatPrice(m.cash, '₹')}`);
    if (m.upi) parts.push(`UPI: ${formatPrice(m.upi, '₹')}`);
    if (m.card) parts.push(`Card: ${formatPrice(m.card, '₹')}`);
    if (m.wallet) parts.push(`Wallet: ${formatPrice(m.wallet, '₹')}`);
    return parts.join(' + ') || invoice.paymentMethod || (invoice.isSettled ? 'Paid' : 'Pending');
  })();

  return (
    <div className="min-h-screen bg-[#F5F2EC] text-[#18201D] py-8 px-4 flex flex-col items-center justify-center">
      <div className="w-full max-w-md space-y-4">
        <div className="bg-white border border-[#E5E0D9] rounded-3xl p-5 sm:p-6 shadow-sm space-y-4 font-mono">
          {loading ? (
            <div className="py-12 text-center space-y-3">
              <div className="w-10 h-10 border-4 border-[#C9533B] border-t-transparent rounded-full animate-spin mx-auto" />
              <p className="text-xs font-sans font-semibold text-[#52606D]">Verifying settlement check...</p>
            </div>
          ) : error || !invoice ? (
            <div className="py-8 text-center space-y-3 font-sans">
              <div className="w-12 h-12 rounded-2xl bg-red-50 border border-red-200 flex items-center justify-center mx-auto">
                <AlertTriangle className="w-6 h-6 text-red-600" />
              </div>
              <h1 className="text-lg font-extrabold text-[#18201D]">Verification Unavailable</h1>
              <p className="text-xs text-[#52606D] leading-relaxed">{error || 'Invoice record could not be verified.'}</p>
            </div>
          ) : (
            <>
              {/* Settlement Verification Banner */}
              <div
                className={`p-3.5 rounded-2xl border flex items-center gap-3 font-sans ${
                  invoice.isSettled
                    ? 'bg-emerald-50 border-emerald-200 text-emerald-900'
                    : 'bg-amber-50 border-amber-200 text-amber-900'
                }`}
              >
                {invoice.isSettled ? (
                  <CheckCircle2 className="w-6 h-6 text-emerald-600 shrink-0" />
                ) : (
                  <Clock className="w-6 h-6 text-amber-600 shrink-0" />
                )}
                <div>
                  <p className="text-sm font-extrabold">
                    {invoice.isSettled ? 'Verified Settled Check' : 'Bill Pending Settlement'}
                  </p>
                  <p className="text-[11px] opacity-85">
                    {invoice.isSettled
                      ? 'Authentic payment settlement confirmed on Spiral Dine servers.'
                      : 'This invoice has not been marked as paid yet.'}
                  </p>
                </div>
              </div>

              {invoice.invoiceMatch === false && (
                <div className="p-2.5 rounded-xl bg-amber-50 border border-amber-200 text-amber-800 text-[11px] font-sans font-semibold">
                  Printed invoice reference ({inv}) differs from server invoice ({invoice.invoiceNumber}). Showing authoritative record.
                </div>
              )}

              {/* Restaurant Header */}
              <div className="text-center space-y-1 pb-3 border-b border-dashed border-[#D8DDD6]">
                <div className="inline-flex items-center gap-1.5 text-[10px] font-sans font-bold uppercase tracking-wider text-[#C9533B]">
                  <ShieldCheck className="w-3.5 h-3.5" />
                  <span>Digital Receipt Verification</span>
                </div>
                <h2 className="text-base font-extrabold uppercase tracking-wider">{invoice.restaurantName}</h2>
                {invoice.restaurantAddress ? (
                  <p className="text-[11px] text-[#52606D]">{invoice.restaurantAddress}</p>
                ) : null}
                {(invoice.gstNumber || invoice.fssaiNumber) && (
                  <p className="text-[10px] text-[#52606D] font-bold">
                    {invoice.gstNumber ? `GSTIN: ${invoice.gstNumber}` : ''}
                    {invoice.gstNumber && invoice.fssaiNumber ? ' · ' : ''}
                    {invoice.fssaiNumber ? `FSSAI: ${invoice.fssaiNumber}` : ''}
                  </p>
                )}
              </div>

              {/* Metadata */}
              <div className="grid grid-cols-2 gap-2 text-[11px] text-[#52606D] border-b border-dashed border-[#D8DDD6] pb-3">
                <div className="space-y-1">
                  <p>
                    INVOICE: <strong className="text-[#18201D]">{invoice.invoiceNumber}</strong>
                  </p>
                  <p>
                    TABLE: <strong className="text-[#C9533B]">T-{invoice.tableNumber}</strong>
                  </p>
                </div>
                <div className="space-y-1 text-right">
                  <p>
                    DATE:{' '}
                    <strong className="text-[#18201D]">
                      {new Date(invoice.paidAt || invoice.createdAt || Date.now()).toLocaleDateString()}
                    </strong>
                  </p>
                  <p>
                    GUEST: <strong className="text-[#18201D]">{invoice.customerName}</strong>
                  </p>
                </div>
              </div>

              {/* Items */}
              <div className="space-y-1.5 border-b border-dashed border-[#D8DDD6] pb-3">
                <div className="flex justify-between text-[10px] text-[#64748B] font-bold uppercase">
                  <span>Item</span>
                  <span>Amount</span>
                </div>
                {invoice.items.map((it, idx) => (
                  <div key={idx} className="flex justify-between text-[11px] gap-2">
                    <span className="truncate font-semibold">
                      {it.count}x {it.name}
                      {it.isComplimentary ? ' (COMP)' : ''}
                    </span>
                    <span className="shrink-0 font-bold tabular-nums">
                      {formatPrice(it.isComplimentary ? 0 : it.pricePerUnit * it.count, '₹')}
                    </span>
                  </div>
                ))}
              </div>

              {/* Totals */}
              <div className="space-y-1.5 text-[11px] text-[#52606D]">
                <div className="flex justify-between">
                  <span>Subtotal:</span>
                  <span className="font-semibold text-[#18201D] tabular-nums">{formatPrice(invoice.subtotal, '₹')}</span>
                </div>
                {invoice.discount > 0 && (
                  <div className="flex justify-between text-emerald-700">
                    <span>Discount:</span>
                    <span className="font-semibold tabular-nums">-{formatPrice(invoice.discount, '₹')}</span>
                  </div>
                )}
                <div className="flex justify-between">
                  <span>Taxes (CGST+SGST):</span>
                  <span className="font-semibold text-[#18201D] tabular-nums">{formatPrice(invoice.tax, '₹')}</span>
                </div>
                {invoice.serviceCharge > 0 && (
                  <div className="flex justify-between">
                    <span>Service Charge:</span>
                    <span className="font-semibold text-[#18201D] tabular-nums">
                      {formatPrice(invoice.serviceCharge, '₹')}
                    </span>
                  </div>
                )}
                <div className="flex justify-between items-center text-sm font-extrabold text-[#18201D] pt-2 border-t border-[#E5E0D9]">
                  <span>Grand Final Total:</span>
                  <span className="text-[#059669] text-base tabular-nums">{formatPrice(invoice.total, '₹')}</span>
                </div>
              </div>

              <div className="bg-[#FAF8F4] border border-[#E5E0D9] rounded-xl p-3 text-[11px]">
                <p className="text-[10px] font-bold uppercase text-[#52606D]">Settlement Info</p>
                <p className="font-bold text-[#18201D] mt-0.5">{settlementModes}</p>
              </div>
            </>
          )}
        </div>

        <div className="flex items-center justify-between px-2 text-xs text-[#52606D]">
          <Link to="/" className="inline-flex items-center gap-1.5 font-semibold hover:text-[#18201D]">
            <ArrowLeft className="w-3.5 h-3.5" />
            <span>Back to SpiralDine</span>
          </Link>
          <span className="inline-flex items-center gap-1 text-[11px]">
            <Receipt className="w-3.5 h-3.5" />
            <span>Verified Receipt</span>
          </span>
        </div>
      </div>
    </div>
  );
};

export default VerifyInvoicePage;
