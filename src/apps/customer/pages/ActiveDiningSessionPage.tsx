import React, { useState, useEffect, useMemo } from 'react';
import { useParams, useNavigate } from 'react-router-dom';
import { 
  collection, 
  query, 
  where, 
  onSnapshot, 
  doc, 
  getDoc, 
  setDoc,
  addDoc
} from 'firebase/firestore';
import { db } from '../../../config/firebase';
import { 
  getActiveDiningSession, 
  IDiningSession 
} from '../../../shared/utils/diningSession';
import { isOrderActive } from '../../../shared/utils/orderUtils';
import { formatPrice } from '../../../utils/format';
import { useAuth } from '../../../context/AuthContext';
import CustomerHeader from '../../../shared/ui/navigation/CustomerHeader';
import LoadingSpinner from '../../../components/ui/LoadingSpinner/LoadingSpinner';
import Modal from '../../../components/ui/Modal/Modal';
import TablePerksStrip from '../components/TablePerksStrip';
import {
  DEFAULT_DINER_PERKS,
  IDinerPerksConfig,
  resolveDinerPerks,
} from '../../../shared/domain/playzone/types';
import toast from 'react-hot-toast';
import { 
  Utensils, 
  ArrowLeft, 
  Clock, 
  CheckCircle2, 
  ChefHat, 
  Coffee, 
  Receipt, 
  ChevronRight, 
  Plus, 
  AlertCircle, 
  Sparkles, 
  Bell, 
  FileText,
  HelpCircle,
  TrendingUp,
  CreditCard,
  ShieldCheck
} from 'lucide-react';

const STATUS_BADGES: Record<string, { label: string; bg: string; text: string; dot: string }> = {
  NEW:           { label: 'Received',   bg: 'bg-blue-500/10 border-blue-500/30', text: 'text-blue-600', dot: 'bg-blue-500' },
  PLACED:        { label: 'Received',   bg: 'bg-blue-500/10 border-blue-500/30', text: 'text-blue-600', dot: 'bg-blue-500' },
  ACCEPTED:      { label: 'Accepted',   bg: 'bg-purple-500/10 border-purple-500/30', text: 'text-purple-600', dot: 'bg-purple-500' },
  CHEF_ASSIGNED: { label: 'Assigned',   bg: 'bg-violet-500/10 border-violet-500/30', text: 'text-violet-600', dot: 'bg-violet-500' },
  PREPARING:     { label: 'Preparing',  bg: 'bg-orange-500/10 border-orange-500/30', text: 'text-orange-600', dot: 'bg-orange-500 animate-pulse' },
  READY:         { label: 'Ready',      bg: 'bg-emerald-500/10 border-emerald-500/30', text: 'text-emerald-600', dot: 'bg-emerald-500' },
  PICKED_UP:     { label: 'Picked Up',  bg: 'bg-indigo-500/10 border-indigo-500/30', text: 'text-indigo-600', dot: 'bg-indigo-500' },
  DELIVERED:     { label: 'Served',     bg: 'bg-teal-500/10 border-teal-500/30', text: 'text-teal-700', dot: 'bg-teal-500' },
  SERVED:        { label: 'Served',     bg: 'bg-teal-500/10 border-teal-500/30', text: 'text-teal-700', dot: 'bg-teal-500' },
  BILL_REQUESTED:{ label: 'Billing',    bg: 'bg-purple-500/10 border-purple-500/30', text: 'text-purple-700', dot: 'bg-purple-500' },
  COMPLETED:     { label: 'Completed',  bg: 'bg-slate-100 border-slate-300', text: 'text-slate-600', dot: 'bg-slate-500' }
};

export const ActiveDiningSessionPage: React.FC = () => {
  const { tenantId: routeTenantId } = useParams<{ tenantId: string }>();
  const navigate = useNavigate();
  const { user, ensureGuestAuth } = useAuth();

  useEffect(() => {
    ensureGuestAuth().catch(err => {
      console.warn('[ActiveDiningSessionPage] Background guest auth init warning:', err);
    });
  }, []);

  const [activeSession, setActiveSession] = useState<IDiningSession | null>(null);
  const [resolvedTenantId, setResolvedTenantId] = useState<string>(routeTenantId || '');
  const [restaurantName, setRestaurantName] = useState<string>('Restaurant');
  const [dinerPerks, setDinerPerks] = useState<IDinerPerksConfig>(DEFAULT_DINER_PERKS);
  const [orders, setOrders] = useState<any[]>([]);
  const [isLoading, setIsLoading] = useState<boolean>(true);
  const [isCallingWaiter, setIsCallingWaiter] = useState<boolean>(false);
  const [isRequestingBill, setIsRequestingBill] = useState<boolean>(false);
  const [isBillModalOpen, setIsBillModalOpen] = useState<boolean>(false);

  // 1. Resolve active session from storage / parameters
  useEffect(() => {
    let tId = routeTenantId || '';
    const storedSession = getActiveDiningSession(tId || undefined);

    if (storedSession) {
      setActiveSession(storedSession);
      if (!tId) {
        tId = storedSession.tenantId || storedSession.restaurantId;
      }
    }
    setResolvedTenantId(tId);
  }, [routeTenantId]);

  // 2. Fetch Restaurant Info
  useEffect(() => {
    if (!resolvedTenantId) return;

    const fetchInfo = async () => {
      try {
        let snap = await getDoc(doc(db, 'tenants', resolvedTenantId));
        let restSnap = await getDoc(doc(db, 'restaurants', resolvedTenantId)).catch(() => null);
        const merged = {
          ...(restSnap?.exists() ? restSnap.data() : {}),
          ...(snap.exists() ? snap.data() : {}),
        };
        if (snap.exists() || restSnap?.exists()) {
          setRestaurantName(merged.restaurantName || merged.name || 'Restaurant');
          setDinerPerks(resolveDinerPerks(merged));
        }
      } catch (err) {
        console.warn('[ActiveDiningSessionPage] Error loading restaurant details:', err);
      }
    };
    fetchInfo();
  }, [resolvedTenantId]);

  // 3. Subscribe to real-time orders for this session & table
  useEffect(() => {
    if (!resolvedTenantId || !user?.uid) {
      setIsLoading(false);
      return;
    }

    const tableNum = activeSession?.tableNumber;
    const ordersCol = collection(db, 'restaurants', resolvedTenantId, 'orders');

    // Query customer-owned orders for this session/table (satisfies Firestore rules)
    let q = query(ordersCol, where('customerId', '==', user.uid));
    if (activeSession?.sessionId && activeSession.sessionId.startsWith('SES-')) {
      q = query(
        ordersCol,
        where('customerId', '==', user.uid),
        where('sessionId', '==', activeSession.sessionId)
      );
    } else if (tableNum) {
      q = query(
        ordersCol,
        where('customerId', '==', user.uid),
        where('tableNumber', '==', String(tableNum).replace(/^TBL-/i, ''))
      );
    }

    const unsub = onSnapshot(q, (snapshot) => {
      const list: any[] = [];
      snapshot.forEach((docSnap) => {
        const data = docSnap.data();
        if (isOrderActive(data)) {
          // If sessionId is present on session, match it or match table orders within dining window
          if (
            !activeSession?.sessionId ||
            data.sessionId === activeSession.sessionId ||
            !data.sessionId ||
            data.sessionId === 'GUEST-SESSION'
          ) {
            list.push({ id: docSnap.id, ...data });
          }
        }
      });

      // Sort chronological: oldest first for sequence #1, #2...
      list.sort((a, b) => {
        const tA = new Date(a.createdAt || 0).getTime();
        const tB = new Date(b.createdAt || 0).getTime();
        return tA - tB;
      });

      setOrders(list);
      setIsLoading(false);
    }, (err) => {
      console.error('[ActiveDiningSessionPage] Orders error:', err);
      setIsLoading(false);
    });

    return () => unsub();
  }, [resolvedTenantId, user?.uid, activeSession?.tableNumber, activeSession?.sessionId]);

  // Financial aggregates across all orders in session
  const { combinedSubtotal, combinedTax, combinedServiceCharge, grandTotal, totalItemsCount, totalPaidAmount, outstandingAmount } = useMemo(() => {
    let sub = 0;
    let tax = 0;
    let sc = 0;
    let total = 0;
    let itemsCount = 0;
    let paid = 0;

    orders.forEach((o) => {
      const orderTot = Number(o.total || o.totalAmount) || 0;
      sub += Number(o.subtotal) || 0;
      tax += Number(o.tax) || 0;
      sc += Number(o.serviceCharge) || 0;
      total += orderTot;

      const pStatus = (o.paymentStatus || '').toLowerCase();
      if (pStatus === 'paid' || o.isPaid === true) {
        paid += orderTot;
      }

      if (Array.isArray(o.items)) {
        o.items.forEach((item: any) => {
          itemsCount += Number(item.count || item.quantity || 1);
        });
      }
    });

    const outstanding = Math.max(0, total - paid);

    return {
      combinedSubtotal: sub,
      combinedTax: tax,
      combinedServiceCharge: sc,
      grandTotal: total,
      totalItemsCount: itemsCount,
      totalPaidAmount: paid,
      outstandingAmount: outstanding
    };
  }, [orders]);

  // Service Request: Call Waiter
  const handleCallWaiter = async () => {
    if (!resolvedTenantId) return;
    setIsCallingWaiter(true);
    try {
      const authUser = await ensureGuestAuth();
      if (!authUser?.uid) {
        throw new Error('Authentication session required.');
      }
      const tableNumber = activeSession?.tableNumber || 'Table';
      const reqId = `REQ-${Math.random().toString(36).substring(2, 8).toUpperCase()}`;
      const reqRef = doc(db, 'restaurants', resolvedTenantId, 'waiterRequests', reqId);
      await setDoc(reqRef, {
        id: reqId,
        requestId: reqId,
        tenantId: resolvedTenantId,
        branchId: (activeSession as any)?.branchId || 'main',
        sessionId: activeSession?.sessionId || '',
        customerId: authUser.uid,
        tableNumber: String(tableNumber).replace(/^TBL-/i, ''),
        type: 'Assistance',
        requestType: 'Assistance Requested',
        status: 'Pending',
        createdAt: new Date().toISOString()
      });
      toast.success(`Waiter notified! Someone will assist Table ${tableNumber} shortly.`);
    } catch (e) {
      console.error(e);
      toast.error('Failed to notify waiter.');
    } finally {
      setIsCallingWaiter(false);
    }
  };

  // Service Request: Request Bill
  const handleRequestBill = async () => {
    if (!resolvedTenantId) return;
    setIsRequestingBill(true);
    try {
      const authUser = await ensureGuestAuth();
      if (!authUser?.uid) {
        throw new Error('Authentication session required.');
      }
      const tableNumber = activeSession?.tableNumber || 'Table';
      const reqId = `REQ-BILL-${Math.random().toString(36).substring(2, 8).toUpperCase()}`;
      const reqRef = doc(db, 'restaurants', resolvedTenantId, 'waiterRequests', reqId);
      await setDoc(reqRef, {
        id: reqId,
        requestId: reqId,
        tenantId: resolvedTenantId,
        branchId: (activeSession as any)?.branchId || 'main',
        sessionId: activeSession?.sessionId || '',
        customerId: authUser.uid,
        tableNumber: String(tableNumber).replace(/^TBL-/i, ''),
        type: 'Bill',
        requestType: 'Bill Requested',
        status: 'Pending',
        createdAt: new Date().toISOString(),
        totalAmount: grandTotal
      });

      // Also set table status to bill_requested if tableId known
      if (activeSession?.tableId) {
        try {
          const tRef = doc(db, 'restaurants', resolvedTenantId, 'tables', activeSession.tableId);
          await setDoc(tRef, { status: 'bill_requested' }, { merge: true });
        } catch (_) {}
      }

      toast.success(`Bill requested! The server has been notified.`);
      setIsBillModalOpen(true);
    } catch (e) {
      console.error(e);
      toast.error('Failed to request bill.');
    } finally {
      setIsRequestingBill(false);
    }
  };

  if (isLoading) {
    return (
      <div className="min-h-screen bg-[#FFFFFF] flex flex-col items-center justify-center p-6 space-y-4">
        <LoadingSpinner label="Loading active dining session..." />
      </div>
    );
  }

  const currentTable = activeSession?.tableNumber || 'Your Table';

  return (
    <div className="min-h-screen bg-[#FFFFFF] text-[#111827] antialiased selection:bg-[#F0FDF4] pb-32 sm:pb-24 pb-[calc(6rem+env(safe-area-inset-bottom,0px))]">
      {/* Header */}
      <CustomerHeader tableNumber={currentTable} restaurantName={restaurantName} />

      <main className="max-w-4xl mx-auto px-4 sm:px-6 py-5 sm:py-6 space-y-5 sm:space-y-6">
        
        {/* Navigation & Title */}
        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 sm:gap-4">
          <div className="flex items-center gap-3 min-w-0">
            <button
              onClick={() => navigate(`/customer/restaurant/${resolvedTenantId}/menu`)}
              className="w-11 h-11 sm:w-10 sm:h-10 bg-white border border-[#E5E7EB] hover:border-[#16A34A] rounded-2xl flex items-center justify-center text-[#111827] hover:text-[#16A34A] transition-all active:scale-95 cursor-pointer shadow-xs shrink-0"
              title="Back to Menu"
              aria-label="Back to Menu"
            >
              <ArrowLeft className="w-4 h-4" />
            </button>
            <div className="min-w-0">
              <div className="flex items-center gap-2 flex-wrap">
                <span className="inline-flex items-center gap-1 bg-emerald-50 border border-emerald-200 text-emerald-700 text-[10px] font-extrabold uppercase px-2.5 py-0.5 rounded-full">
                  <span className="w-1.5 h-1.5 rounded-full bg-emerald-500 animate-pulse" />
                  Active Dining Session
                </span>
                <span className="text-xs font-bold text-[#6B7280] font-mono">
                  Table {currentTable}
                </span>
              </div>
              <h1 className="text-2xl sm:text-3xl font-display font-extrabold text-[#111827] tracking-tight mt-0.5 truncate">
                Current Table Session
              </h1>
            </div>
          </div>

          {/* Quick Action: Add More Food */}
          <button
            onClick={() => navigate(`/customer/restaurant/${resolvedTenantId}/menu`)}
            className="w-full sm:w-auto min-h-[44px] px-5 py-2.5 bg-[#16A34A] hover:bg-[#166534] active:scale-95 text-white font-extrabold text-xs rounded-xl shadow-xs transition-all flex items-center justify-center gap-2 cursor-pointer shrink-0"
          >
            <Plus className="w-4 h-4" />
            <span>Add More Food</span>
          </button>
        </div>

        {/* 1. Dining Session Overview Banner */}
        <div className="bg-white border border-[#E5E7EB] rounded-3xl p-5 sm:p-6 shadow-xs relative overflow-hidden">
          <div className="absolute top-0 right-0 w-48 h-48 bg-gradient-to-bl from-[#16A34A]/5 to-transparent rounded-bl-full pointer-events-none" />
          
          <div className="grid grid-cols-2 sm:grid-cols-4 gap-3.5 sm:gap-4 text-left">
            <div className="min-w-0">
              <span className="text-[10px] text-[#6B7280] font-extrabold uppercase tracking-wider block">
                Table Context
              </span>
              <span className="text-base sm:text-lg font-extrabold text-[#111827] truncate block">
                Table {currentTable}
              </span>
              <span className="text-[11px] text-[#6B7280] block truncate">
                {activeSession?.tableName || `Dine-In Table ${currentTable}`}
              </span>
            </div>

            <div className="min-w-0">
              <span className="text-[10px] text-[#6B7280] font-extrabold uppercase tracking-wider block">
                Orders Placed
              </span>
              <span className="text-base sm:text-lg font-extrabold text-[#111827] truncate block">
                {orders.length} {orders.length === 1 ? 'Order' : 'Orders'}
              </span>
              <span className="text-[11px] text-[#6B7280] block truncate">
                {totalItemsCount} total items
              </span>
            </div>

            <div className="min-w-0">
              <span className="text-[10px] text-[#6B7280] font-extrabold uppercase tracking-wider block">
                Session Started
              </span>
              <span className="text-base sm:text-lg font-extrabold text-[#111827] truncate block">
                {activeSession?.startedAt 
                  ? new Date(activeSession.startedAt).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })
                  : 'Active Now'}
              </span>
              <span className="text-[11px] text-emerald-700 font-bold flex items-center gap-1">
                <span className="w-1.5 h-1.5 rounded-full bg-emerald-500 animate-pulse" />
                Live Visit
              </span>
            </div>

            <div className="min-w-0">
              <span className="text-[10px] text-[#6B7280] font-extrabold uppercase tracking-wider block">
                {totalPaidAmount > 0 && outstandingAmount > 0 ? 'Remaining Due' : totalPaidAmount > 0 ? 'Payment Status' : 'Current Total'}
              </span>
              <span className="text-lg sm:text-xl font-extrabold text-[#16A34A] truncate block">
                {totalPaidAmount > 0 && outstandingAmount === 0 ? 'Paid in Full' : formatPrice(outstandingAmount > 0 ? outstandingAmount : grandTotal)}
              </span>
              <span className="text-[10px] text-emerald-700 font-bold block truncate">
                {totalPaidAmount > 0 ? `Paid: ${formatPrice(totalPaidAmount)}` : 'Incl. taxes & fees'}
              </span>
            </div>
          </div>

          <div className="pt-4 mt-4 border-t border-[#E5E7EB] flex flex-wrap items-center justify-between gap-2">
            <span className="text-[11px] font-extrabold text-[#6B7280] uppercase tracking-wide">
              Table Lounge &amp; Perks
            </span>
            <TablePerksStrip
              tenantId={resolvedTenantId}
              perks={dinerPerks}
              restaurantName={restaurantName}
              tableNumber={currentTable}
              activeOrderStatus={orders[0]?.status || null}
              compact
            />
          </div>
        </div>

        {/* 2. Chronological Orders Breakdown */}
        <div className="space-y-4">
          <div className="flex items-center justify-between gap-2 flex-wrap">
            <h2 className="text-base font-extrabold text-[#111827] flex items-center gap-2">
              <Utensils className="w-4 h-4 text-[#16A34A]" />
              <span>Orders Placed in this Visit</span>
            </h2>
            <span className="text-[11px] sm:text-xs text-[#6B7280] font-semibold">
              Updated live from kitchen & waitstaff
            </span>
          </div>

          {orders.length === 0 ? (
            <div className="bg-white border border-[#E5E7EB] rounded-3xl p-8 sm:p-10 text-center space-y-3">
              <div className="w-14 h-14 mx-auto rounded-2xl bg-[#FFFFFF] border border-[#E5E7EB] flex items-center justify-center text-[#6B7280]">
                <Utensils className="w-6 h-6 opacity-40" />
              </div>
              <h3 className="text-sm font-extrabold text-[#111827]">No Orders Placed Yet</h3>
              <p className="text-xs text-[#6B7280] max-w-sm mx-auto leading-relaxed">
                You are currently seated at Table {currentTable}. Browse the menu and submit your first order.
              </p>
              <button
                onClick={() => navigate(`/customer/restaurant/${resolvedTenantId}/menu`)}
                className="min-h-[44px] px-5 py-2.5 bg-[#16A34A] hover:bg-[#166534] active:scale-95 text-white font-extrabold text-xs rounded-xl shadow-xs transition-all cursor-pointer"
              >
                Browse Menu
              </button>
            </div>
          ) : (
            <div className="space-y-4">
              {orders.map((order, index) => {
                const seqNumber = order.orderSequence || (index + 1);
                const statusInfo = STATUS_BADGES[order.status] || STATUS_BADGES['NEW'];
                const orderTime = order.createdAt 
                  ? new Date(order.createdAt).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })
                  : '';
                const isPreparing = order.status === 'PREPARING' || order.status === 'CHEF_ASSIGNED' || order.status === 'COOKING';
                const isReady = order.status === 'READY' || order.status === 'PICKED_UP';
                const isServed = order.status === 'SERVED' || order.status === 'DELIVERED';
                const isOrderPaid = (order.paymentStatus || '').toLowerCase() === 'paid' || order.isPaid === true;

                return (
                  <div
                    key={order.id || order.orderId}
                    className={`bg-white border rounded-3xl p-4 sm:p-6 shadow-xs space-y-3.5 text-left transition-all ${
                      isPreparing 
                        ? 'border-orange-300 ring-1 ring-orange-200' 
                        : isReady 
                        ? 'border-emerald-300 ring-1 ring-emerald-200'
                        : 'border-[#E5E7EB] hover:border-[#16A34A]/40'
                    }`}
                  >
                    {/* Order Ticket Header */}
                    <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2.5 pb-3 border-b border-[#F0FDF4]">
                      <div className="flex items-center gap-2.5 min-w-0 flex-1">
                        <span className="w-8 h-8 rounded-xl bg-[#FFFFFF] border border-[#E5E7EB] text-xs font-black text-[#111827] flex items-center justify-center font-mono shrink-0">
                          #{String(seqNumber).padStart(2, '0')}
                        </span>
                        <div className="min-w-0 flex-1">
                          <div className="flex items-center gap-2 flex-wrap">
                            <h3 className="text-sm font-extrabold text-[#111827] font-mono break-all sm:break-normal">
                              Order #{order.orderId || order.id}
                            </h3>
                            {seqNumber > 1 && (
                              <span className="text-[10px] bg-amber-50 border border-amber-200 text-amber-800 font-extrabold px-2 py-0.5 rounded-md">
                                Add-on Order
                              </span>
                            )}
                            {isOrderPaid && (
                              <span className="text-[10px] bg-emerald-50 border border-emerald-200 text-emerald-800 font-extrabold px-2 py-0.5 rounded-md">
                                Paid
                              </span>
                            )}
                          </div>
                          {orderTime && (
                            <span className="text-[11px] text-[#6B7280] flex items-center gap-1 mt-0.5">
                              <Clock className="w-3 h-3" />
                              <span>Placed at {orderTime}</span>
                            </span>
                          )}
                        </div>
                      </div>

                      {/* Status + Individual Tracker Link */}
                      <div className="flex items-center justify-between sm:justify-end gap-2 w-full sm:w-auto pt-2 sm:pt-0 border-t sm:border-t-0 border-[#F0FDF4]/60 shrink-0">
                        <span className={`inline-flex items-center gap-1.5 px-3 py-1 rounded-full border text-xs font-bold ${statusInfo.bg} ${statusInfo.text}`}>
                          <span className={`w-1.5 h-1.5 rounded-full ${statusInfo.dot}`} />
                          <span>{statusInfo.label}</span>
                        </span>
                        <button
                          onClick={() => navigate(`/customer/restaurant/${resolvedTenantId}/order/${order.orderId || order.id}`)}
                          className="min-h-[38px] px-3.5 py-1.5 bg-[#FFFFFF] hover:bg-[#F0FDF4] active:scale-95 border border-[#E5E7EB] text-[#111827] hover:text-[#16A34A] text-xs font-bold rounded-xl transition-all flex items-center gap-1 cursor-pointer"
                        >
                          <span>Track</span>
                          <ChevronRight className="w-3.5 h-3.5" />
                        </button>
                      </div>
                    </div>

                    {/* Live Course Preparation / Serving Indicator */}
                    {isPreparing && (
                      <div className="flex items-center gap-2 px-3 py-2 bg-orange-50 border border-orange-200/80 rounded-xl text-orange-900 text-xs font-bold">
                        <ChefHat className="w-4 h-4 text-orange-600 animate-pulse shrink-0" />
                        <span>Kitchen is actively preparing this course</span>
                      </div>
                    )}
                    {isReady && (
                      <div className="flex items-center gap-2 px-3 py-2 bg-emerald-50 border border-emerald-200/80 rounded-xl text-emerald-900 text-xs font-bold">
                        <Sparkles className="w-4 h-4 text-emerald-600 animate-bounce shrink-0" />
                        <span>Food is ready and being brought to your table</span>
                      </div>
                    )}
                    {isServed && (
                      <div className="flex items-center gap-2 px-3 py-2 bg-teal-50 border border-teal-200/80 rounded-xl text-teal-900 text-xs font-bold">
                        <CheckCircle2 className="w-4 h-4 text-teal-600 shrink-0" />
                        <span>Served at your table</span>
                      </div>
                    )}

                    {/* Order Items Table / List */}
                    <div className="space-y-1.5 divide-y divide-[#F0FDF4]/50">
                      {Array.isArray(order.items) && order.items.map((item: any, iIdx: number) => {
                        const qty = Number(item.count || item.quantity || 1);
                        const price = Number(item.pricePerUnit || item.price || 0);

                        return (
                          <div key={iIdx} className="flex items-start justify-between text-xs pt-1.5 first:pt-0 gap-2">
                            <div className="flex items-start gap-2 min-w-0 flex-1">
                              <span className="w-5 h-5 rounded-md bg-[#F0FDF4] text-[#16A34A] font-black text-[11px] flex items-center justify-center shrink-0 mt-0.5">
                                {qty}×
                              </span>
                              <div className="min-w-0 flex-1">
                                <span className="font-bold text-[#111827] block break-words">
                                  {item.name || 'Dish'}
                                </span>
                                {item.notes && (
                                  <span className="text-[10.5px] text-[#6B7280] italic block break-words mt-0.5">
                                    Note: {item.notes}
                                  </span>
                                )}
                              </div>
                            </div>
                            <span className="font-extrabold text-[#111827] shrink-0 ml-2 font-mono text-xs">
                              {formatPrice(price * qty)}
                            </span>
                          </div>
                        );
                      })}
                    </div>

                    {/* Order Financial Footer */}
                    <div className="pt-3 border-t border-[#F0FDF4] flex items-center justify-between text-xs">
                      <span className="text-[#6B7280] font-semibold">
                        Order #{seqNumber} Total
                      </span>
                      <span className="font-extrabold text-[#111827] text-sm font-mono">
                        {formatPrice(order.total || order.totalAmount || 0)}
                      </span>
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </div>

        {/* 3. Overall Bill Summary & Final Checkout Bar */}
        {orders.length > 0 && (
          <div className="bg-white border border-[#E5E7EB] rounded-3xl p-5 sm:p-6 shadow-xs space-y-4 text-left">
            <h3 className="text-sm font-extrabold text-[#111827] border-b border-[#F0FDF4] pb-3 flex items-center gap-2">
              <Receipt className="w-4 h-4 text-[#16A34A]" />
              <span>Current Dining Bill Breakdown</span>
            </h3>

            <div className="space-y-2 text-xs font-semibold text-[#6B7280]">
              <div className="flex justify-between">
                <span>Items Subtotal ({totalItemsCount} items)</span>
                <span className="text-[#111827] font-bold font-mono">{formatPrice(combinedSubtotal)}</span>
              </div>
              <div className="flex justify-between">
                <span>Taxes & GST</span>
                <span className="text-[#111827] font-bold font-mono">{formatPrice(combinedTax)}</span>
              </div>
              <div className="flex justify-between">
                <span>Service Fee</span>
                <span className="text-[#111827] font-bold font-mono">{formatPrice(combinedServiceCharge)}</span>
              </div>
              {totalPaidAmount > 0 && (
                <div className="flex justify-between text-emerald-700 font-bold">
                  <span>Amount Paid</span>
                  <span className="font-mono">-{formatPrice(totalPaidAmount)}</span>
                </div>
              )}
              <div className="flex justify-between text-base font-extrabold text-[#111827] pt-3 border-t border-[#F0FDF4]">
                <span>{totalPaidAmount > 0 ? 'Remaining Due' : 'Current Dining Total'}</span>
                <span className="text-[#16A34A] font-black font-mono">{formatPrice(totalPaidAmount > 0 ? outstandingAmount : grandTotal)}</span>
              </div>
            </div>

            {/* Action Buttons Row */}
            <div className="pt-2 grid grid-cols-1 sm:grid-cols-3 gap-2.5 sm:gap-3">
              <button
                onClick={() => navigate(`/customer/restaurant/${resolvedTenantId}/menu`)}
                className="py-3.5 px-4 bg-[#16A34A] hover:bg-[#166534] active:scale-95 text-white font-extrabold text-xs rounded-xl shadow-xs transition-all flex items-center justify-center gap-2 cursor-pointer min-h-[44px]"
              >
                <Plus className="w-4 h-4" />
                <span>Add More Food</span>
              </button>

              <button
                onClick={handleCallWaiter}
                disabled={isCallingWaiter}
                className="py-3.5 px-4 bg-white hover:bg-[#FFFFFF] active:scale-95 border border-[#E5E7EB] text-[#111827] font-bold text-xs rounded-xl transition-all flex items-center justify-center gap-2 cursor-pointer min-h-[44px] disabled:opacity-50"
              >
                <Bell className="w-4 h-4 text-amber-500" />
                <span>{isCallingWaiter ? 'Calling Server...' : 'Call Waiter'}</span>
              </button>

              <button
                onClick={handleRequestBill}
                disabled={isRequestingBill}
                className="py-3.5 px-4 bg-[#111827] hover:bg-[#333] active:scale-95 text-white font-extrabold text-xs rounded-xl shadow-xs transition-all flex items-center justify-center gap-2 cursor-pointer min-h-[44px] disabled:opacity-50"
              >
                <FileText className="w-4 h-4 text-emerald-400" />
                <span>{isRequestingBill ? 'Requesting Bill...' : 'Request Bill'}</span>
              </button>
            </div>
          </div>
        )}

      </main>

      {/* Bill Preview Modal */}
      {isBillModalOpen && (
        <Modal
          isOpen={isBillModalOpen}
          onClose={() => setIsBillModalOpen(false)}
          title={`Bill for Table ${currentTable}`}
          variant="light"
          className="max-w-md bg-white border border-[#E5E7EB]"
        >
          <div className="p-4 space-y-4 text-left text-xs">
            <div className="p-3 bg-emerald-50 border border-emerald-200 rounded-2xl flex items-center gap-2 text-emerald-800">
              <CheckCircle2 className="w-5 h-5 text-emerald-600 shrink-0" />
              <span>Your waiter has been notified and will bring your invoice shortly.</span>
            </div>

            <div className="border border-[#E5E7EB] rounded-2xl p-4 space-y-3 bg-[#FFFFFF]">
              <div className="text-center pb-2 border-b border-[#E5E7EB]">
                <h4 className="font-extrabold text-sm text-[#111827]">{restaurantName}</h4>
                <p className="text-[11px] text-[#6B7280]">Table {currentTable} • Dining Session</p>
              </div>

              <div className="space-y-1.5 max-h-48 overflow-y-auto">
                {orders.map((o, idx) => (
                  <div key={o.id} className="border-b border-[#E5E7EB]/60 pb-1.5 last:border-0">
                    <span className="font-bold text-[#111827] block">Order #{o.orderSequence || (idx + 1)}:</span>
                    {Array.isArray(o.items) && o.items.map((it: any, i: number) => (
                      <div key={i} className="flex justify-between text-[#6B7280]">
                        <span>{it.count || it.quantity || 1}× {it.name}</span>
                        <span>{formatPrice((Number(it.pricePerUnit || it.price) || 0) * Number(it.count || it.quantity || 1))}</span>
                      </div>
                    ))}
                  </div>
                ))}
              </div>

              <div className="border-t border-[#E5E7EB] pt-2 space-y-1">
                <div className="flex justify-between text-[#6B7280]">
                  <span>Subtotal</span>
                  <span>{formatPrice(combinedSubtotal)}</span>
                </div>
                <div className="flex justify-between text-[#6B7280]">
                  <span>Taxes & GST</span>
                  <span>{formatPrice(combinedTax)}</span>
                </div>
                <div className="flex justify-between text-[#6B7280]">
                  <span>Service Charge</span>
                  <span>{formatPrice(combinedServiceCharge)}</span>
                </div>
                <div className="flex justify-between font-black text-sm text-[#111827] pt-1 border-t border-[#E5E7EB]">
                  <span>Grand Total</span>
                  <span className="text-[#16A34A]">{formatPrice(grandTotal)}</span>
                </div>
              </div>
            </div>

            <button
              onClick={() => setIsBillModalOpen(false)}
              className="w-full py-2.5 bg-[#16A34A] text-white font-extrabold rounded-xl"
            >
              Close
            </button>
          </div>
        </Modal>
      )}
    </div>
  );
};

export default ActiveDiningSessionPage;
