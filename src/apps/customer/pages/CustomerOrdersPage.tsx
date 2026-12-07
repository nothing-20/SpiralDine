import React, { useEffect, useState, useMemo } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { collection, query, where, onSnapshot, doc, getDoc, setDoc, deleteDoc } from 'firebase/firestore';
import { db } from '../../../config/firebase';
import { useAuth } from '../../../context/AuthContext';
import { useCurrency } from '../../../context/CurrencyContext';
import { 
  Utensils, Clock, ChevronRight, ShoppingBag, 
  CheckCircle2, ArrowRight, RefreshCw, Calendar,
  MapPin, Search, Sparkles, ExternalLink, RotateCcw,
  Receipt, ShieldCheck, Heart, Star, Trash2
} from 'lucide-react';
import { isOrderActive, isOrderTerminal, parseOrderTimestampMs } from '../../../shared/utils/orderUtils';

interface OrderItem {
  itemId?: string;
  name: string;
  count?: number;
  quantity?: number;
  pricePerUnit?: number;
  price?: number;
  notes?: string;
  isVeg?: boolean;
  image?: string;
}

interface CustomerOrder {
  id: string;
  orderId?: string;
  primaryOrderId?: string;
  sessionId?: string;
  tenantId?: string;
  restaurantId?: string;
  restaurantName?: string;
  tableNumber?: string;
  tableId?: string;
  orderType?: string;
  items?: OrderItem[];
  subtotal?: number;
  tax?: number;
  serviceCharge?: number;
  discount?: number;
  tip?: number;
  total?: number;
  totalAmount?: number;
  status?: string;
  paymentStatus?: string;
  specialInstructions?: string;
  createdAt?: string;
  updatedAt?: string;
  submissionsCount?: number;
  submissionOrderIds?: string[];
}

export const CustomerOrdersPage: React.FC = () => {
  const { user, ensureGuestAuth } = useAuth();
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const { formatPrice } = useCurrency();

  useEffect(() => {
    ensureGuestAuth().catch(err => {
      console.warn('[CustomerOrdersPage] Background guest auth init warning:', err);
    });
  }, []);

  // Unified orders storage map keyed by orderId/id
  const [ordersMap, setOrdersMap] = useState<Record<string, CustomerOrder>>({});
  const [unresolvableOrders, setUnresolvableOrders] = useState<Record<string, 'missing' | 'denied'>>({});
  const [restaurantMeta, setRestaurantMeta] = useState<Record<string, { name: string; locality?: string; logo?: string }>>({});
  const [isLoading, setIsLoading] = useState(true);
  const [activeTab, setActiveTab] = useState<'all' | 'active' | 'past'>('all');
  const [searchFilter, setSearchFilter] = useState('');

  // Remove a stale/inaccessible order from customer archive & local cache
  const removeStaleOrder = async (order: CustomerOrder) => {
    const oId = order.orderId || order.id;
    if (!oId) return;

    setOrdersMap(prev => {
      const next = { ...prev };
      delete next[oId];
      if (order.id && order.id !== oId) delete next[order.id];
      return next;
    });
    setUnresolvableOrders(prev => {
      const next = { ...prev };
      delete next[oId];
      return next;
    });

    try {
      const localOrdersStr = localStorage.getItem('restaurantos_customer_orders');
      if (localOrdersStr) {
        const list = JSON.parse(localOrdersStr);
        if (Array.isArray(list)) {
          const filtered = list.filter((it: any) => it.orderId !== oId && it.id !== oId);
          localStorage.setItem('restaurantos_customer_orders', JSON.stringify(filtered));
          window.dispatchEvent(new Event('storage'));
        }
      }
    } catch (_) {}

    if (user?.uid) {
      try {
        await deleteDoc(doc(db, 'customers', user.uid, 'orders', oId));
      } catch (err) {
        console.warn(`[OrdersPage] Could not delete archived order ${oId}:`, err);
      }
    }
  };

  // 1. Unified Multi-Source Real-Time Subscriptions
  useEffect(() => {
    setIsLoading(true);
    const unsubs: Array<() => void> = [];
    const activeDocSubs = new Set<string>();

    // Helper to merge newly fetched orders into state
    const mergeOrders = (incoming: CustomerOrder[], isAuthoritative = false) => {
      setOrdersMap(prev => {
        const next = { ...prev };
        incoming.forEach(order => {
          const key = order.orderId || order.id;
          if (!key) return;

          const existing = next[key];
          if (!existing) {
            next[key] = order;
          } else if (isAuthoritative) {
            // Authoritative update from restaurants/{tenantId}/orders/{orderId}
            next[key] = {
              ...existing,
              ...order
            };
          } else {
            // Non-authoritative snapshot (from customers/{uid}/orders or initial localStorage cache)
            // NEVER allow a stale status to overwrite an already terminal order!
            if (isOrderTerminal(existing) && !isOrderTerminal(order)) {
              next[key] = {
                ...order,
                ...existing, // preserve terminal status and paymentStatus
                restaurantName: order.restaurantName || existing.restaurantName
              };
            } else {
              next[key] = {
                ...existing,
                ...order
              };
            }
          }
        });
        return next;
      });
    };

    // Attach authoritative real-time listener to restaurant order document
    const attachAuthoritativeOrderListener = (tenantId: string, orderId: string) => {
      if (!tenantId || !orderId || activeDocSubs.has(orderId)) return;
      activeDocSubs.add(orderId);

      const orderDocRef = doc(db, 'restaurants', tenantId, 'orders', orderId);
      const unsubDoc = onSnapshot(orderDocRef, (snap) => {
        if (snap.exists()) {
          setUnresolvableOrders(prev => {
            if (!prev[orderId]) return prev;
            const next = { ...prev };
            delete next[orderId];
            return next;
          });
          const data = snap.data() as CustomerOrder;
          const mergedItem: CustomerOrder = {
            ...data,
            id: snap.id,
            orderId: snap.id,
            tenantId
          };
          mergeOrders([mergedItem], true);

          // Real-time synchronization: sync terminal status into local storage index
          // so CustomerHome and other tabs immediately update without page reload
          try {
            const localOrdersStr = localStorage.getItem('restaurantos_customer_orders');
            if (localOrdersStr) {
              const list = JSON.parse(localOrdersStr);
              if (Array.isArray(list)) {
                let changed = false;
                const updated = list.map((it: any) => {
                  if (it.orderId === snap.id) {
                    changed = true;
                    return {
                      ...it,
                      status: data.status,
                      paymentStatus: data.paymentStatus
                    };
                  }
                  return it;
                });
                if (changed) {
                  localStorage.setItem('restaurantos_customer_orders', JSON.stringify(updated));
                  window.dispatchEvent(new Event('storage'));
                }
              }
            }
          } catch (_) {}
        } else {
          setUnresolvableOrders(prev => ({ ...prev, [orderId]: 'missing' }));
        }
      }, (err: any) => {
        console.warn(`[OrdersPage] Document stream warning for ${orderId}:`, err);
        setUnresolvableOrders(prev => ({
          ...prev,
          [orderId]: err?.code === 'permission-denied' ? 'denied' : 'missing'
        }));
      });
      unsubs.push(unsubDoc);
    };

    // Source A: Active Table Session in sessionStorage / localStorage
    const savedSessionStr = sessionStorage.getItem('restaurantos_dining_session') || localStorage.getItem('restaurantos_dining_session');
    let sessionTenantId = '';
    if (savedSessionStr) {
      try {
        const parsed = JSON.parse(savedSessionStr);
        sessionTenantId = parsed.restaurantId || parsed.tenantId || '';
      } catch (e) {
        console.error('Failed to parse cached session', e);
      }
    }

    if (sessionTenantId && user?.uid) {
      try {
        const ordersRef = collection(db, 'restaurants', sessionTenantId, 'orders');
        const qOrders = query(ordersRef, where('customerId', '==', user.uid));
        const unsubSession = onSnapshot(qOrders, (snap) => {
          const fetched: CustomerOrder[] = [];
          snap.forEach(d => {
            const data = d.data() as CustomerOrder;
            const oId = d.id;
            fetched.push({ ...data, id: oId, tenantId: sessionTenantId });

            // Self-healing: ensure order index exists in customers/{uid}/orders for cross-platform sync
            if (user?.uid && !user.isAnonymous && sessionTenantId && oId) {
              const custOrderRef = doc(db, 'customers', user.uid, 'orders', oId);
              getDoc(custOrderRef).then(idxSnap => {
                if (!idxSnap.exists()) {
                  setDoc(custOrderRef, {
                    id: oId,
                    orderId: oId,
                    primaryOrderId: data.primaryOrderId || oId,
                    tenantId: sessionTenantId,
                    restaurantName: data.restaurantName || sessionTenantId,
                    tableNumber: data.tableNumber || '',
                    sessionId: data.sessionId || '',
                    items: data.items || [],
                    subtotal: data.subtotal || data.total || 0,
                    tax: data.tax || 0,
                    serviceCharge: data.serviceCharge || 0,
                    discount: data.discount || 0,
                    total: data.total || 0,
                    totalAmount: data.totalAmount || data.total || 0,
                    status: data.status || 'NEW',
                    paymentStatus: data.paymentStatus || 'pending',
                    itemsCount: Array.isArray(data.items) ? data.items.length : 1,
                    createdAt: data.createdAt || new Date().toISOString(),
                    updatedAt: new Date().toISOString()
                  }, { merge: true }).catch(() => {});
                }
              }).catch(() => {});
            }
          });
          mergeOrders(fetched, true); // Authoritative: directly from restaurants/{tenantId}/orders
          setIsLoading(false);
        }, (err) => {
          console.warn('[OrdersPage] Session tenant orders stream warning:', err);
          setIsLoading(false);
        });
        unsubs.push(unsubSession);
      } catch (e) {
        console.warn('[OrdersPage] Could not listen to session tenant orders:', e);
      }
    }

    // Source B: Authenticated User Orders collection (customers/{uid}/orders)
    if (user?.uid) {
      try {
        const userOrdersRef = collection(db, 'customers', user.uid, 'orders');
        const unsubUser = onSnapshot(userOrdersRef, (snap) => {
          const fetched: CustomerOrder[] = [];
          snap.forEach(d => {
            const data = d.data() as CustomerOrder;
            fetched.push({ ...data, id: d.id });

            // Attach authoritative real-time listener to the actual restaurant order document!
            const tId = data.tenantId || data.restaurantId;
            const oId = data.orderId || d.id;
            if (tId && oId) {
              attachAuthoritativeOrderListener(tId, oId);
            }
          });
          mergeOrders(fetched, false);
          setIsLoading(false);
        }, (err) => {
          console.warn('[OrdersPage] User orders stream warning:', err);
          setIsLoading(false);
        });
        unsubs.push(unsubUser);
      } catch (e) {
        console.warn('[OrdersPage] Could not listen to user orders collection:', e);
      }
    }

    // Source C: Stored recent orders in localStorage (Resilience for guests & cross-page navigation)
    try {
      const localOrdersStr = localStorage.getItem('restaurantos_customer_orders');
      if (localOrdersStr) {
        const parsedList = JSON.parse(localOrdersStr);
        if (Array.isArray(parsedList) && parsedList.length > 0) {
          // Pre-populate with cached snapshots
          mergeOrders(parsedList.map(item => ({
            id: item.orderId,
            orderId: item.orderId,
            tenantId: item.tenantId,
            restaurantName: item.restaurantName,
            tableNumber: item.tableNumber,
            total: item.total,
            status: item.status || 'NEW',
            createdAt: item.createdAt
          })), false);

          // Attach individual real-time listeners to the actual restaurant orders
          parsedList.slice(0, 15).forEach(item => {
            const tId = item.tenantId || item.restaurantId;
            const oId = item.orderId || item.id;
            if (tId && oId) {
              attachAuthoritativeOrderListener(tId, oId);
            }
          });
        }
      }
    } catch (storageErr) {
      console.warn('[OrdersPage] Failed reading local storage orders:', storageErr);
    }

    // Fallback timer to disable loading spinner even if no data exists
    const timer = setTimeout(() => {
      setIsLoading(false);
    }, 1200);

    return () => {
      clearTimeout(timer);
      unsubs.forEach(fn => fn());
    };
  }, [user]);

  // 2. Live subscribe to missing restaurant names/metadata for orders
  useEffect(() => {
    const tenantsToWatch = new Set<string>();
    Object.values(ordersMap).forEach((order) => {
      const t = order.tenantId || order.restaurantId;
      if (t) tenantsToWatch.add(t);
    });

    if (tenantsToWatch.size === 0) return;

    const unsubs: (() => void)[] = [];
    tenantsToWatch.forEach((tenantId) => {
      const unsub = onSnapshot(
        doc(db, 'restaurants', tenantId),
        (snap) => {
          if (snap.exists()) {
            const data = snap.data();
            setRestaurantMeta((prev) => ({
              ...prev,
              [tenantId]: {
                name: data.restaurantName || data.name || tenantId,
                locality: data.area || data.address || data.city || '',
                logo: data.logoUrl || data.coverImage || ''
              }
            }));
          }
        },
        (err) => {
          console.warn(`[OrdersPage] Live meta warning for ${tenantId}:`, err);
        }
      );
      unsubs.push(unsub);
    });

    return () => {
      unsubs.forEach((u) => u());
    };
  }, [ordersMap]);

  // 3. Process and Categorize Orders
  const allOrdersList = useMemo(() => {
    const list = Object.values(ordersMap);
    return list.sort((a, b) => {
      const timeA = parseOrderTimestampMs(a.createdAt || a.updatedAt);
      const timeB = parseOrderTimestampMs(b.createdAt || b.updatedAt);
      return (isNaN(timeB) ? 0 : timeB) - (isNaN(timeA) ? 0 : timeA);
    });
  }, [ordersMap]);

  const isStaleUnresolvable = (order: CustomerOrder) => {
    const oId = order.orderId || order.id;
    if (!oId || !unresolvableOrders[oId]) return false;
    const ms = parseOrderTimestampMs(order.createdAt || order.updatedAt);
    const isOlderThan24h = !isNaN(ms) && (Date.now() - ms > 24 * 60 * 60 * 1000);
    const hasNoItems = !Array.isArray(order.items) || order.items.length === 0;
    return isOlderThan24h || hasNoItems;
  };

  // Shared helper: consolidate dine-in ordering rounds into a single visit & single bill card
  const consolidateOrdersBySession = (ordersToGroup: CustomerOrder[]): CustomerOrder[] => {
    const consolidatedMap: Record<string, CustomerOrder> = {};
    const standaloneOrders: CustomerOrder[] = [];

    // Sort chronologically ascending so Round 1 establishes the primaryOrderId cleanly
    const chronological = [...ordersToGroup].sort((a, b) => {
      const seqA = Number((a as any).orderSequence || 1);
      const seqB = Number((b as any).orderSequence || 1);
      if (seqA !== seqB) return seqA - seqB;
      const timeA = parseOrderTimestampMs(a.createdAt || a.updatedAt);
      const timeB = parseOrderTimestampMs(b.createdAt || b.updatedAt);
      return (isNaN(timeA) ? 0 : timeA) - (isNaN(timeB) ? 0 : timeB);
    });

    chronological.forEach(order => {
      const isCancelled = (order.status || '').toUpperCase() === 'CANCELLED';
      const isDineIn = order.orderType === 'dine_in' || Boolean(order.tableNumber || order.tableId);
      const sid = order.sessionId || (order as any).sessionId;
      const primaryId = (order as any).primaryOrderId;
      const tId = order.tenantId || order.restaurantId || '';
      const tableNorm = String(order.tableNumber || order.tableId || '').replace(/^TBL-/i, '').trim().toLowerCase();

      const hasValidSession = Boolean(sid && sid !== 'GUEST-SESSION' && String(sid).startsWith('SES-'));
      const groupKey = !isCancelled && isDineIn && tId
        ? (hasValidSession ? `${tId}_${sid}_${tableNorm}` : (primaryId ? `${tId}_PRI_${primaryId}` : ''))
        : '';

      if (groupKey) {
        if (!consolidatedMap[groupKey]) {
          const canonicalOrderId = primaryId || order.orderId || order.id;
          consolidatedMap[groupKey] = {
            ...order,
            id: canonicalOrderId,
            orderId: canonicalOrderId,
            items: order.items ? [...order.items] : [],
            submissionsCount: 1,
            submissionOrderIds: [order.orderId || order.id]
          };
        } else {
          const parent = consolidatedMap[groupKey];
          if (Array.isArray(order.items)) {
            const merged = [...(parent.items || [])];
            order.items.forEach(newItem => {
              const existingIdx = merged.findIndex(
                m => (m.itemId && newItem.itemId && m.itemId === newItem.itemId) ||
                     (m.name === newItem.name && !m.notes && !newItem.notes)
              );
              if (existingIdx >= 0) {
                const ex = merged[existingIdx];
                const count = (ex.count || ex.quantity || 1) + (newItem.count || newItem.quantity || 1);
                merged[existingIdx] = {
                  ...ex,
                  count,
                  quantity: count
                };
              } else {
                merged.push({ ...newItem });
              }
            });
            parent.items = merged;
          }
          parent.subtotal = (parent.subtotal || 0) + (order.subtotal || 0);
          parent.tax = (parent.tax || 0) + (order.tax || 0);
          parent.serviceCharge = (parent.serviceCharge || 0) + (order.serviceCharge || 0);
          parent.discount = (parent.discount || 0) + (order.discount || 0);
          parent.tip = (parent.tip || 0) + (order.tip || 0);
          parent.total = (parent.total || parent.totalAmount || 0) + (order.total || order.totalAmount || 0);
          parent.totalAmount = parent.total;
          parent.submissionsCount = (parent.submissionsCount || 1) + 1;
          parent.submissionOrderIds = [...(parent.submissionOrderIds || []), order.orderId || order.id];

          // If ANY round in the dining session is still active, keep the consolidated visit active
          if (isOrderActive(order)) {
            parent.status = order.status || parent.status;
          } else if (!isOrderActive(parent) && order.status && order.status !== 'NEW') {
            parent.status = order.status;
          }
          if (parent.paymentStatus === 'paid' && order.paymentStatus !== 'paid') {
            parent.paymentStatus = order.paymentStatus;
          }
          if (primaryId && primaryId !== (order.orderId || order.id)) {
            parent.id = primaryId;
            parent.orderId = primaryId;
          }
          const latestTs = parseOrderTimestampMs(order.updatedAt || order.createdAt);
          const parentTs = parseOrderTimestampMs(parent.updatedAt || parent.createdAt);
          if (!isNaN(latestTs) && (isNaN(parentTs) || latestTs > parentTs)) {
            parent.updatedAt = order.updatedAt || order.createdAt;
          }
        }
      } else {
        standaloneOrders.push(order);
      }
    });

    return [...Object.values(consolidatedMap), ...standaloneOrders].sort((a, b) => {
      const timeA = parseOrderTimestampMs(a.createdAt || a.updatedAt);
      const timeB = parseOrderTimestampMs(b.createdAt || b.updatedAt);
      return (isNaN(timeB) ? 0 : timeB) - (isNaN(timeA) ? 0 : timeA);
    });
  };

  // Consolidate all non-stale rounds first so mixed active+served rounds in one visit stay a single card
  const consolidatedAllOrders = useMemo(() => {
    const clean = allOrdersList.filter(o => !isStaleUnresolvable(o));
    return consolidateOrdersBySession(clean);
  }, [allOrdersList, unresolvableOrders]);

  // Active Orders: Consolidated by dining session for dine-in visits to avoid duplicate fragmented cards
  const activeOrders = useMemo(() => {
    return consolidatedAllOrders.filter(o => isOrderActive(o));
  }, [consolidatedAllOrders]);

  // Past Orders: Consolidated by dining session so settled dine-in visits show one single bill/receipt card
  const pastOrders = useMemo(() => {
    const terminalConsolidated = consolidatedAllOrders.filter(o => isOrderTerminal(o) || !isOrderActive(o));
    const stale = allOrdersList.filter(o => isStaleUnresolvable(o));
    return [...terminalConsolidated, ...stale];
  }, [consolidatedAllOrders, allOrdersList, unresolvableOrders]);

  // Filtered list based on active tab and search filter
  const displayedOrders = useMemo(() => {
    let list = [...activeOrders, ...pastOrders];
    if (activeTab === 'active') list = activeOrders;
    if (activeTab === 'past') list = pastOrders;

    if (searchFilter.trim()) {
      const q = searchFilter.toLowerCase().trim();
      list = list.filter(o => {
        const orderIdMatch = (o.orderId || o.id || '').toLowerCase().includes(q);
        const nameMatch = (o.restaurantName || restaurantMeta[o.tenantId || '']?.name || '').toLowerCase().includes(q);
        const itemsMatch = o.items?.some(it => (it.name || '').toLowerCase().includes(q));
        return orderIdMatch || nameMatch || itemsMatch;
      });
    }

    return list;
  }, [activeOrders, pastOrders, activeTab, searchFilter, restaurantMeta]);

  // Helpers
  const formatOrderTime = (val?: unknown) => {
    const ms = parseOrderTimestampMs(val);
    if (isNaN(ms)) return 'Recent order';
    try {
      const date = new Date(ms);
      return date.toLocaleDateString('en-US', {
        month: 'short',
        day: 'numeric',
        hour: 'numeric',
        minute: '2-digit',
        hour12: true
      });
    } catch {
      return 'Recent order';
    }
  };

  const getStatusDisplay = (status?: string, paymentStatus?: string) => {
    const s = (status || 'NEW').toUpperCase();
    const p = (paymentStatus || 'pending').toLowerCase();
    const isPaid = p === 'paid';

    // 1. Determine Order / Food Lifecycle Label & Styling
    let label = 'Order Received';
    let bg = 'bg-blue-50 text-blue-800 border-blue-200';
    let dot = 'bg-blue-500';
    let pulse = false;

    if (s === 'CANCELLED') {
      label = 'Cancelled';
      bg = 'bg-rose-50 text-rose-800 border-rose-200';
      dot = 'bg-rose-500';
    } else if (s === 'COMPLETED' || s === 'CLOSED' || s === 'ARCHIVED') {
      label = '✓ Completed';
      bg = 'bg-emerald-50 text-emerald-800 border-emerald-200';
      dot = 'bg-[#2E8B57]';
    } else if (s === 'DINING_COMPLETED') {
      label = 'Dining Finished';
      bg = 'bg-amber-50 text-amber-900 border-amber-200';
      dot = 'bg-amber-500';
    } else if (s === 'BILL_REQUESTED') {
      label = 'Bill Requested';
      bg = 'bg-amber-50 text-amber-900 border-amber-200';
      dot = 'bg-amber-500';
      pulse = true;
    } else if (s === 'SERVED' || s === 'DELIVERED') {
      label = '✓ Served';
      bg = 'bg-emerald-50 text-emerald-800 border-emerald-200';
      dot = 'bg-[#2E8B57]';
    } else if (s === 'READY' || s === 'PICKED_UP') {
      label = '🟢 Ready to Serve';
      bg = 'bg-teal-50 text-teal-800 border-teal-200';
      dot = 'bg-teal-500';
      pulse = true;
    } else if (s === 'PREPARING' || s === 'CHEF_ASSIGNED' || s === 'COOKING') {
      label = '🍳 In Kitchen';
      bg = 'bg-[#F0FDF4] text-[#16A34A] border-[#E5E7EB]';
      dot = 'bg-[#16A34A]';
      pulse = true;
    } else if (s === 'ACCEPTED' || s === 'CONFIRMED') {
      label = 'Confirmed';
      bg = 'bg-blue-50 text-blue-800 border-blue-200';
      dot = 'bg-blue-500';
    } else {
      label = 'Order Received';
      bg = 'bg-blue-50 text-blue-800 border-blue-200';
      dot = 'bg-blue-500';
      pulse = true;
    }

    // 2. Determine Payment Lifecycle Label & Styling (Never display ambiguous "Completed")
    const paymentLabel = isPaid 
      ? '✓ Paid' 
      : p === 'refunded' 
      ? 'Refunded' 
      : '⚠ Payment Pending';

    const paymentBadge = isPaid
      ? 'bg-emerald-50 text-[#2E8B57] border-emerald-200'
      : p === 'refunded'
      ? 'bg-slate-50 text-slate-700 border-slate-200'
      : 'bg-amber-50 text-amber-800 border-amber-200';

    return {
      label,
      paymentLabel,
      bg,
      dot,
      paymentBadge,
      pulse
    };
  };

  if (isLoading && allOrdersList.length === 0) {
    return (
      <div className="max-w-4xl mx-auto space-y-6 text-left pb-16 py-6 animate-pulse">
        <div className="space-y-2">
          <div className="h-8 w-44 bg-[#F0FDF4] rounded-xl" />
          <div className="h-4 w-72 bg-[#F0FDF4]/60 rounded-lg" />
        </div>
        <div className="h-12 bg-white border border-[#E5E7EB] rounded-2xl" />
        <div className="space-y-4 pt-2">
          {[1, 2, 3].map(i => (
            <div key={i} className="h-44 bg-white border border-[#E5E7EB] rounded-3xl p-6" />
          ))}
        </div>
      </div>
    );
  }

  return (
    <div className="max-w-4xl mx-auto space-y-6 text-left pb-20 pt-2">
      
      {/* 1. PAGE HEADER */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div className="space-y-1">
          <div className="inline-flex items-center gap-1.5 px-3 py-0.5 rounded-full text-[10px] font-extrabold uppercase tracking-wider bg-[#F0FDF4] text-[#16A34A] border border-[#E5E7EB]">
            <Utensils className="w-3 h-3" />
            <span>Dining Journey</span>
          </div>
          <h1 className="text-2xl md:text-3xl font-display font-extrabold text-[#111827] tracking-tight">
            My Orders
          </h1>
          <p className="text-xs md:text-sm text-[#6B7280] font-medium">
            Track active kitchen preparations and view dining receipt logs.
          </p>
        </div>

        {/* Live sync status pill */}
        <div className="inline-flex items-center gap-2 px-3 py-1.5 rounded-xl bg-white border border-[#E5E7EB] text-[11px] font-extrabold text-[#6B7280] shadow-xs self-start sm:self-auto">
          <span className="w-2 h-2 rounded-full bg-[#2E8B57] animate-pulse" />
          <span>Real-time Live Sync</span>
        </div>
      </div>

      {/* 2. FILTER TABS & SEARCH BAR */}
      <div className="flex flex-col sm:flex-row items-stretch sm:items-center justify-between gap-3 bg-white p-2 border border-[#E5E7EB] rounded-2xl shadow-xs">
        {/* Navigation Tabs */}
        <div className="flex items-center space-x-1.5 overflow-x-auto">
          <button
            onClick={() => setActiveTab('all')}
            className={`px-3.5 py-2 rounded-xl text-xs font-extrabold transition-all cursor-pointer whitespace-nowrap ${
              activeTab === 'all'
                ? 'bg-[#16A34A] text-white shadow-xs'
                : 'text-[#6B7280] hover:bg-[#F0FDF4]/60 hover:text-[#111827]'
            }`}
          >
            All Orders ({allOrdersList.length})
          </button>
          <button
            onClick={() => setActiveTab('active')}
            className={`px-3.5 py-2 rounded-xl text-xs font-extrabold transition-all cursor-pointer whitespace-nowrap flex items-center gap-1.5 ${
              activeTab === 'active'
                ? 'bg-[#16A34A] text-white shadow-xs'
                : 'text-[#6B7280] hover:bg-[#F0FDF4]/60 hover:text-[#111827]'
            }`}
          >
            <span>Active</span>
            {activeOrders.length > 0 && (
              <span className={`px-1.5 py-0.2 rounded-full text-[10px] font-black ${
                activeTab === 'active' ? 'bg-white text-[#16A34A]' : 'bg-[#F0FDF4] text-[#16A34A]'
              }`}>
                {activeOrders.length}
              </span>
            )}
          </button>
          <button
            onClick={() => setActiveTab('past')}
            className={`px-3.5 py-2 rounded-xl text-xs font-extrabold transition-all cursor-pointer whitespace-nowrap ${
              activeTab === 'past'
                ? 'bg-[#16A34A] text-white shadow-xs'
                : 'text-[#6B7280] hover:bg-[#F0FDF4]/60 hover:text-[#111827]'
            }`}
          >
            Past History ({pastOrders.length})
          </button>
        </div>

        {/* Search inside orders */}
        <div className="relative min-w-[220px]">
          <Search className="w-3.5 h-3.5 text-[#6B7280] absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
          <input
            type="text"
            value={searchFilter}
            onChange={(e) => setSearchFilter(e.target.value)}
            placeholder="Search dish or restaurant..."
            className="w-full pl-8 pr-3 py-1.5 bg-[#FFFFFF] border border-[#E5E7EB] focus:border-[#16A34A] rounded-xl text-xs text-[#111827] placeholder-[#6B7280]/70 outline-none transition-colors"
          />
        </div>
      </div>

      {/* 3. ACTIVE ORDERS SPOTLIGHT (If tab is 'all' or 'active') */}
      {activeOrders.length > 0 && activeTab === 'all' && (
        <div className="space-y-3">
          <div className="flex items-center justify-between px-1">
            <h2 className="text-xs font-extrabold uppercase tracking-widest text-[#16A34A] flex items-center gap-1.5">
              <span className="w-2 h-2 rounded-full bg-[#16A34A] animate-ping" />
              <span>In-Kitchen Live Orders ({activeOrders.length})</span>
            </h2>
            <span className="text-[11px] text-[#6B7280] font-medium">Click order to track live kitchen status</span>
          </div>

          <div className="space-y-4">
            {activeOrders.map(order => {
              const targetTenant = order.tenantId || order.restaurantId || '';
              const targetOrderId = order.orderId || order.id;
              const rName = order.restaurantName || (targetTenant ? restaurantMeta[targetTenant]?.name : undefined) || (targetTenant ? targetTenant.replace(/-/g, ' ') : 'Restaurant');
              const statusInfo = getStatusDisplay(order.status, order.paymentStatus);
              const rawTable = order.tableNumber || (order.tableId ? order.tableId.replace(/^TBL-/i, '') : '');
              const tableNum = rawTable && !String(rawTable).toLowerCase().includes('walk') ? `Table #${rawTable}` : 'Walk-in';

              return (
                <div
                  key={targetOrderId}
                  onClick={() => targetTenant && navigate(`/customer/restaurant/${targetTenant}/order/${targetOrderId}`)}
                  className="p-5 md:p-6 bg-gradient-to-r from-[#FFFFFF] via-white to-[#FFFFFF] border-2 border-[#16A34A]/30 hover:border-[#16A34A] rounded-3xl space-y-4 shadow-sm hover:shadow-md transition-all cursor-pointer group"
                >
                  {/* Top Bar */}
                  <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2 pb-3.5 border-b border-[#E5E7EB]">
                    <div className="space-y-0.5">
                      <div className="flex items-center gap-2">
                        <h3 className="text-base font-extrabold text-[#111827] capitalize group-hover:text-[#16A34A] transition-colors">
                          {rName}
                        </h3>
                        <span className="text-[11px] font-bold px-2 py-0.5 bg-[#F0FDF4] text-[#16A34A] rounded-full border border-[#E5E7EB]">
                          {tableNum}
                        </span>
                        {order.submissionsCount && order.submissionsCount > 1 ? (
                          <span className="text-[10px] font-bold px-2 py-0.5 bg-emerald-50 text-[#2E8B57] rounded-full border border-emerald-200">
                            {order.submissionsCount} rounds consolidated
                          </span>
                        ) : null}
                      </div>
                      <p className="text-[11px] text-[#6B7280] font-medium flex items-center gap-1">
                        <Clock className="w-3 h-3 text-[#16A34A]" />
                        <span>Order #{targetOrderId} · {formatOrderTime(order.createdAt)}</span>
                      </p>
                    </div>

                    {/* Status badges */}
                    <div className="flex flex-wrap items-center gap-1.5 self-start sm:self-auto">
                      <div className={`inline-flex items-center gap-1.5 px-3 py-1 rounded-full text-xs font-extrabold border ${statusInfo.bg}`}>
                        <span className={`w-1.5 h-1.5 rounded-full ${statusInfo.dot} ${statusInfo.pulse ? 'animate-ping' : ''}`} />
                        <span>{statusInfo.label}</span>
                      </div>
                      {statusInfo.paymentLabel && (
                        <span className={`inline-flex items-center px-2.5 py-1 rounded-full text-[11px] font-bold border ${statusInfo.paymentBadge}`}>
                          {statusInfo.paymentLabel}
                        </span>
                      )}
                    </div>
                  </div>

                  {/* Items Preview */}
                  <div className="space-y-1.5">
                    {order.items && order.items.length > 0 ? (
                      <div className="grid grid-cols-1 sm:grid-cols-2 gap-2 text-xs">
                        {order.items.slice(0, 4).map((it, idx) => (
                          <div key={idx} className="flex items-center justify-between py-1 px-2.5 bg-white/80 border border-[#E5E7EB] rounded-xl font-medium text-[#111827]">
                            <span className="truncate max-w-[200px] font-bold">
                              {it.name} <span className="text-[#6B7280] font-normal">x{it.count || it.quantity || 1}</span>
                            </span>
                            <span className="font-mono text-[11px] text-[#6B7280] shrink-0">
                              {formatPrice((it.pricePerUnit || it.price || 0) * (it.count || it.quantity || 1))}
                            </span>
                          </div>
                        ))}
                      </div>
                    ) : (
                      <p className="text-xs text-[#6B7280] italic">Dishes routed to kitchen prep queue</p>
                    )}
                    {order.items && order.items.length > 4 && (
                      <span className="text-[11px] text-[#16A34A] font-bold block pt-0.5">
                        +{order.items.length - 4} more dish{order.items.length - 4 === 1 ? '' : 'es'}
                      </span>
                    )}
                  </div>

                  {/* Footer & CTA */}
                  <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 pt-3 border-t border-[#E5E7EB]">
                    <div>
                      <span className="text-[9px] text-[#6B7280] font-extrabold uppercase tracking-wider block">Total Bill</span>
                      <strong className="text-lg font-extrabold text-[#111827]">
                        {formatPrice(order.total || order.totalAmount || 0)}
                      </strong>
                    </div>

                    {unresolvableOrders[targetOrderId] ? (
                      <button
                        onClick={(e) => {
                          e.stopPropagation();
                          removeStaleOrder(order);
                        }}
                        className="px-4 py-2 bg-rose-50 hover:bg-rose-100 border border-rose-200 text-[#A94332] text-xs font-extrabold rounded-xl transition-all flex items-center justify-center gap-1.5 cursor-pointer"
                      >
                        <Trash2 className="w-3.5 h-3.5" />
                        <span>Remove Unavailable Order</span>
                      </button>
                    ) : (
                      <button
                        onClick={(e) => {
                          e.stopPropagation();
                          navigate(`/customer/restaurant/${targetTenant}/order/${targetOrderId}`);
                        }}
                        className="px-5 py-2.5 bg-[#16A34A] hover:bg-[#166534] text-white text-xs font-extrabold rounded-xl transition-all shadow-md shadow-[#16A34A]/20 flex items-center justify-center gap-1.5 cursor-pointer"
                      >
                        <Receipt className="w-3.5 h-3.5" />
                        <span>{((order.paymentStatus || '').toLowerCase() !== 'paid' && ['SERVED', 'DELIVERED', 'DINING_COMPLETED', 'BILL_REQUESTED', 'COMPLETED'].includes((order.status || '').toUpperCase())) ? 'Pay Now' : ['SERVED', 'DINING_COMPLETED', 'BILL_REQUESTED'].includes((order.status || '').toUpperCase()) ? 'View Bill' : 'Track Live Status'}</span>
                        <ChevronRight className="w-3.5 h-3.5 group-hover:translate-x-0.5 transition-transform" />
                      </button>
                    )}
                  </div>
                </div>
              );
            })}
          </div>
        </div>
      )}

      {/* 4. ORDERS LIST (Based on Tab) */}
      <div className="space-y-4">
        {activeTab !== 'all' && (
          <h2 className="text-xs font-extrabold uppercase tracking-widest text-[#6B7280] flex items-center gap-1.5 px-1">
            <Calendar className="w-3.5 h-3.5 text-[#16A34A]" />
            <span>
              {activeTab === 'active' ? `Active Orders (${activeOrders.length})` : `Past Orders History (${pastOrders.length})`}
            </span>
          </h2>
        )}

        {displayedOrders.length === 0 ? (
          <div className="p-12 text-center bg-white border border-[#E5E7EB] rounded-3xl space-y-4 shadow-xs">
            <div className="w-14 h-14 bg-[#F0FDF4] border border-[#E5E7EB] rounded-2xl flex items-center justify-center text-[#16A34A] mx-auto shadow-2xs">
              <ShoppingBag className="w-7 h-7" />
            </div>
            <div className="space-y-1 max-w-sm mx-auto">
              <h3 className="text-base font-extrabold text-[#111827]">
                {searchFilter ? 'No orders match your search' : 'No orders found'}
              </h3>
              <p className="text-xs text-[#6B7280] leading-relaxed">
                {searchFilter 
                  ? 'Try searching with a different dish or restaurant keyword.'
                  : 'Your delicious food orders and dining history will appear right here.'}
              </p>
            </div>
            <div className="flex flex-wrap items-center justify-center gap-2 pt-2">
              {searchFilter ? (
                <button
                  onClick={() => setSearchFilter('')}
                  className="px-4 py-2 bg-[#F0FDF4] text-[#16A34A] text-xs font-extrabold rounded-xl hover:bg-[#E5E7EB] transition-colors cursor-pointer"
                >
                  Clear Search Filter
                </button>
              ) : (
                <>
                  <button
                    onClick={() => navigate('/customer/explore')}
                    className="px-5 py-2.5 bg-[#16A34A] hover:bg-[#166534] text-white text-xs font-extrabold rounded-xl transition-all shadow-md shadow-[#16A34A]/20 cursor-pointer"
                  >
                    Explore Restaurants
                  </button>
                  <button
                    onClick={() => navigate('/customer/home')}
                    className="px-5 py-2.5 bg-white border border-[#E5E7EB] hover:border-[#16A34A] text-[#111827] text-xs font-extrabold rounded-xl transition-all cursor-pointer"
                  >
                    Return Home
                  </button>
                </>
              )}
            </div>
          </div>
        ) : (
          <div className="space-y-3">
            {/* If tab is 'all', only show past orders in this sub-list since active are spotlighted above */}
            {(activeTab === 'all' ? pastOrders : displayedOrders).map(order => {
              const targetTenant = order.tenantId || order.restaurantId || '';
              const targetOrderId = order.orderId || order.id;
              const rName = order.restaurantName || (targetTenant ? restaurantMeta[targetTenant]?.name : undefined) || (targetTenant ? targetTenant.replace(/-/g, ' ') : 'Restaurant');
              const statusInfo = getStatusDisplay(order.status, order.paymentStatus);
              const rawTable = order.tableNumber || (order.tableId ? order.tableId.replace(/^TBL-/i, '') : '');
              const tableNum = rawTable && !String(rawTable).toLowerCase().includes('walk') ? `Table #${rawTable}` : 'Walk-in';
              const isPaid = (order.paymentStatus || '').toLowerCase() === 'paid';
              const isCancelled = (order.status || '').toUpperCase() === 'CANCELLED';
              const isUnresolvable = Boolean(unresolvableOrders[targetOrderId]);
              const orderIsActive = isOrderActive(order) && !isUnresolvable;
              const orderIsTerminal = isOrderTerminal(order) || isUnresolvable;

              return (
                <div
                  key={targetOrderId}
                  onClick={() => {
                    if (!targetTenant) return;
                    if (isUnresolvable) {
                      navigate(`/customer/restaurant/${targetTenant}/order/${targetOrderId}?view=receipt`);
                    } else if (orderIsTerminal && !isCancelled) {
                      navigate(`/customer/restaurant/${targetTenant}/order/${targetOrderId}?view=receipt`);
                    } else if (isCancelled) {
                      navigate(`/customer/restaurant/${targetTenant}/menu`);
                    } else {
                      navigate(`/customer/restaurant/${targetTenant}/order/${targetOrderId}`);
                    }
                  }}
                  className="p-4 sm:p-5 bg-white border border-[#E5E7EB] hover:border-[#16A34A]/50 rounded-2xl flex flex-col sm:flex-row sm:items-center justify-between gap-4 shadow-xs hover:shadow-sm transition-all cursor-pointer group"
                >
                  {/* Left: Info & Items summary */}
                  <div className="space-y-1.5 flex-1 min-w-0">
                    <div className="flex flex-wrap items-center gap-2">
                      <h4 className="text-sm font-extrabold text-[#111827] capitalize group-hover:text-[#16A34A] transition-colors truncate">
                        {rName}
                      </h4>
                      <span className="text-[10px] bg-[#FFFFFF] border border-[#E5E7EB] px-2 py-0.5 rounded-full text-[#6B7280] font-bold">
                        {tableNum}
                      </span>
                      <span className={`inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[10px] font-bold border ${statusInfo.bg}`}>
                        <span className={`w-1.5 h-1.5 rounded-full ${statusInfo.dot}`} />
                        <span>{statusInfo.label}</span>
                      </span>
                      {statusInfo.paymentLabel && (
                        <span className={`inline-flex items-center px-2 py-0.5 rounded-full text-[10px] font-bold border ${statusInfo.paymentBadge}`}>
                          {statusInfo.paymentLabel}
                        </span>
                      )}
                    </div>

                    <div className="text-[11px] text-[#6B7280] font-medium flex items-center space-x-2">
                      <span>Order #{targetOrderId}</span>
                      <span>•</span>
                      <span>{formatOrderTime(order.createdAt)}</span>
                      {order.items && order.items.length > 0 && (
                        <>
                          <span>•</span>
                          <span>{order.items.length} item{order.items.length === 1 ? '' : 's'}</span>
                        </>
                      )}
                    </div>

                    {/* Dish names preview */}
                    {order.items && order.items.length > 0 && (
                      <p className="text-xs text-[#6B7280] truncate max-w-lg font-normal">
                        {order.items.map(it => `${it.name} (x${it.count || it.quantity || 1})`).join(', ')}
                      </p>
                    )}
                  </div>

                  {/* Right: Price and Action Buttons */}
                  <div className="flex sm:flex-col items-center sm:items-end justify-between sm:justify-center gap-2.5 shrink-0 pt-2 sm:pt-0 border-t sm:border-t-0 border-[#E5E7EB]">
                    <span className="text-sm sm:text-base font-extrabold text-[#111827]">
                      {formatPrice(order.total || order.totalAmount || 0)}
                    </span>

                    <div className="flex flex-wrap items-center justify-end gap-1.5 sm:gap-2">
                      {orderIsActive ? (
                        <button
                          onClick={(e) => {
                            e.stopPropagation();
                            navigate(`/customer/restaurant/${targetTenant}/order/${targetOrderId}`);
                          }}
                          className="min-h-[36px] px-3.5 py-1.5 bg-[#16A34A] hover:bg-[#166534] active:scale-95 text-white text-[11px] font-extrabold rounded-xl transition-all shadow-xs cursor-pointer flex items-center gap-1"
                        >
                          <span>{((order.paymentStatus || '').toLowerCase() !== 'paid' && ['SERVED', 'DELIVERED', 'DINING_COMPLETED', 'BILL_REQUESTED', 'COMPLETED'].includes((order.status || '').toUpperCase())) ? 'Pay Now' : ['SERVED', 'DINING_COMPLETED'].includes((order.status || '').toUpperCase()) ? 'View Bill' : 'Track Live'}</span>
                          <ChevronRight className="w-3.5 h-3.5" />
                        </button>
                      ) : orderIsTerminal && !isCancelled ? (
                        <>
                          {!isUnresolvable && (
                            <button
                              onClick={(e) => {
                                e.stopPropagation();
                                navigate(`/customer/restaurant/${targetTenant}/order/${targetOrderId}`);
                              }}
                              className="min-h-[36px] px-3 py-1.5 bg-[#FFFFFF] border border-[#16A34A]/30 hover:border-[#16A34A] active:scale-95 text-[#16A34A] text-[11px] font-extrabold rounded-xl transition-all cursor-pointer flex items-center gap-1 shadow-2xs"
                            >
                              <Star className="w-3 h-3 fill-[#16A34A]" />
                              <span>Rate</span>
                            </button>
                          )}
                          <button
                            onClick={(e) => {
                              e.stopPropagation();
                              navigate(`/customer/restaurant/${targetTenant}/order/${targetOrderId}?view=receipt`);
                            }}
                            className="min-h-[36px] px-3 py-1.5 bg-[#FFFFFF] border border-[#E5E7EB] hover:border-[#16A34A]/50 active:scale-95 text-[#111827] text-[11px] font-bold rounded-xl transition-all cursor-pointer flex items-center gap-1 shadow-2xs"
                          >
                            <Receipt className="w-3 h-3 text-[#6B7280]" />
                            <span>Receipt</span>
                          </button>
                          <button
                            onClick={(e) => {
                              e.stopPropagation();
                              navigate(`/customer/restaurant/${targetTenant}/menu`);
                            }}
                            className="min-h-[36px] px-3 py-1.5 bg-[#FFFFFF] border border-[#E5E7EB] hover:border-[#16A34A]/40 active:scale-95 text-[#16A34A] text-[11px] font-extrabold rounded-xl transition-all cursor-pointer flex items-center gap-1 shadow-2xs"
                          >
                            <RotateCcw className="w-3 h-3 text-[#16A34A]" />
                            <span>Order Again</span>
                          </button>
                          {isUnresolvable && (
                            <button
                              onClick={(e) => {
                                e.stopPropagation();
                                removeStaleOrder(order);
                              }}
                              className="min-h-[36px] px-3 py-1.5 bg-rose-50 border border-rose-200 hover:bg-rose-100 active:scale-95 text-[#A94332] text-[11px] font-extrabold rounded-xl transition-all cursor-pointer flex items-center gap-1 shadow-2xs"
                            >
                              <Trash2 className="w-3 h-3" />
                              <span>Remove</span>
                            </button>
                          )}
                        </>
                      ) : (
                        <button
                          onClick={(e) => {
                            e.stopPropagation();
                            navigate(`/customer/restaurant/${targetTenant}/menu`);
                          }}
                          className="min-h-[36px] px-3.5 py-1.5 bg-[#FFFFFF] border border-[#E5E7EB] hover:border-[#16A34A]/40 active:scale-95 text-[#16A34A] text-[11px] font-extrabold rounded-xl transition-all cursor-pointer flex items-center gap-1 shadow-2xs"
                        >
                          <RotateCcw className="w-3 h-3 text-[#16A34A]" />
                          <span>Order Again</span>
                        </button>
                      )}
                    </div>
                  </div>
                </div>
              );
            })}
          </div>
        )}
      </div>

      {/* 5. BOTTOM REASSURANCE STRIP */}
      <div className="grid grid-cols-1 md:grid-cols-3 gap-4 pt-6 border-t border-[#E5E7EB]">
        <div className="p-4 bg-white border border-[#E5E7EB] rounded-2xl flex items-start gap-3 shadow-2xs">
          <div className="w-8 h-8 rounded-xl bg-[#F0FDF4] flex items-center justify-center shrink-0 text-[#16A34A]">
            <Utensils className="w-4 h-4" />
          </div>
          <div>
            <h4 className="text-xs font-bold text-[#111827]">Fresh Preparation</h4>
            <p className="text-[11px] text-[#6B7280] mt-0.5 leading-relaxed">
              Every dish prepared to order using quality kitchen ingredients.
            </p>
          </div>
        </div>

        <div className="p-4 bg-white border border-[#E5E7EB] rounded-2xl flex items-start gap-3 shadow-2xs">
          <div className="w-8 h-8 rounded-xl bg-[#F0FDF4] flex items-center justify-center shrink-0 text-[#16A34A]">
            <RefreshCw className="w-4 h-4" />
          </div>
          <div>
            <h4 className="text-xs font-bold text-[#111827]">Real-time Updates</h4>
            <p className="text-[11px] text-[#6B7280] mt-0.5 leading-relaxed">
              Direct live sync between your phone and the kitchen display.
            </p>
          </div>
        </div>

        <div className="p-4 bg-white border border-[#E5E7EB] rounded-2xl flex items-start gap-3 shadow-2xs">
          <div className="w-8 h-8 rounded-xl bg-[#F0FDF4] flex items-center justify-center shrink-0 text-[#16A34A]">
            <ShieldCheck className="w-4 h-4" />
          </div>
          <div>
            <h4 className="text-xs font-bold text-[#111827]">Contactless & Safe</h4>
            <p className="text-[11px] text-[#6B7280] mt-0.5 leading-relaxed">
              Seamless digital ordering with transparent digital billing receipts.
            </p>
          </div>
        </div>
      </div>

    </div>
  );
};

export default CustomerOrdersPage;
