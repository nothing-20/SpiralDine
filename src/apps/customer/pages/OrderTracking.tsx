import React, { useEffect, useState, useMemo } from 'react';
import { useParams, useNavigate, useSearchParams } from 'react-router-dom';
import { 
  doc, onSnapshot, getDoc, setDoc, collection, query, 
  where, getDocs, addDoc, updateDoc, increment, limit 
} from 'firebase/firestore';
import { db } from '../../../config/firebase';
import { useCurrency } from '../../../context/CurrencyContext';
import { useAuth } from '../../../context/AuthContext';
import { customerService } from '../../../shared/services/customerService';
import { getMenuItemPath } from '../../../shared/firebase/collections';
import CustomerHeader from '../../../shared/ui/navigation/CustomerHeader';
import CustomerReceiptView from '../components/CustomerReceiptView';
import PostDiningFeedbackView from '../components/reviews/PostDiningFeedbackView';
import ErrorBoundary from '../../../shared/ui/feedback/ErrorBoundary';
import { billingService } from '../../../shared/services/billingService';
import { getActiveDiningSession, clearActiveDiningSession } from '../../../shared/utils/diningSession';
import { IBill } from '../../../shared/domain/billing/types';
import { CanonicalBillModal } from '../../../shared/ui/billing/CanonicalBillModal';
import { IOrder } from '../../../shared/domain/orders/types';
import TablePerksStrip from '../components/TablePerksStrip';
import { resolveDinerPerks } from '../../../shared/domain/playzone/types';

// Icons
import { 
  Check, 
  ArrowLeft, 
  ArrowRight, 
  AlertTriangle, 
  Clock, 
  Bell, 
  DollarSign, 
  CheckCircle2, 
  Star, 
  Sparkles, 
  Utensils, 
  Heart, 
  Plus, 
  AlertCircle, 
  Copy, 
  CheckCheck, 
  Package, 
  Store, 
  MapPin, 
  FileText, 
  ShieldCheck, 
  ShieldAlert, 
  RefreshCw, 
  LifeBuoy, 
  Receipt 
} from 'lucide-react';
import toast from 'react-hot-toast';

// Safe Image Thumbnail Component with Graceful Fallback
const ItemThumbnail: React.FC<{ src?: string; alt: string }> = ({ src, alt }) => {
  const [hasError, setHasError] = useState(false);

  if (!src || hasError) {
    return (
      <div className="w-12 h-12 md:w-14 md:h-14 rounded-xl bg-[#F0FDF4] border border-[#E5E7EB] flex items-center justify-center shrink-0 text-[#16A34A]/70">
        <Utensils className="w-5 h-5 text-[#16A34A]" />
      </div>
    );
  }

  return (
    <img
      src={src}
      alt={alt}
      onError={() => setHasError(true)}
      className="w-12 h-12 md:w-14 md:h-14 rounded-xl object-cover shrink-0 border border-[#E5E7EB]"
    />
  );
};

// Dietary Indicator Badge
const DietaryBadge: React.FC<{ isVeg?: boolean }> = ({ isVeg }) => {
  if (isVeg === undefined) return null;
  return isVeg ? (
    <span className="inline-flex items-center justify-center w-3.5 h-3.5 rounded-sm border border-[#2E8B57] p-0.5" title="Vegetarian">
      <span className="w-2 h-2 rounded-full bg-[#2E8B57]" />
    </span>
  ) : (
    <span className="inline-flex items-center justify-center w-3.5 h-3.5 rounded-sm border border-[#A94332] p-0.5" title="Non-Vegetarian">
      <span className="w-2 h-2 rounded-full bg-[#A94332]" />
    </span>
  );
};

// Safe timestamp ms converter supporting Firestore Timestamp (.toDate(), .seconds), ISO strings, numbers, Date
const getTimestampMs = (val: any): number => {
  if (!val) return Date.now();
  if (typeof val === 'number') return val;
  if (typeof val?.toDate === 'function') {
    try { return val.toDate().getTime(); } catch { return Date.now(); }
  }
  if (typeof val?.seconds === 'number') return val.seconds * 1000;
  const parsed = new Date(val).getTime();
  return isNaN(parsed) ? Date.now() : parsed;
};

// Safe localized order time formatter
const formatOrderTime = (val: any): string => {
  if (!val) return 'Just now';
  try {
    const ms = getTimestampMs(val);
    const d = new Date(ms);
    return isNaN(d.getTime()) ? 'Just now' : d.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' });
  } catch {
    return 'Just now';
  }
};

export const OrderTracking: React.FC = () => {
  const { tenantId, orderId } = useParams<{ tenantId: string; orderId: string }>();
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const isReceiptRequested = searchParams.get('view') === 'receipt';
  const { user, ensureGuestAuth } = useAuth();
  const { formatPrice, formatCurrency } = useCurrency();

  useEffect(() => {
    ensureGuestAuth().catch(err => {
      console.warn('[OrderTracking] Background guest auth init warning:', err);
    });
  }, []);

  // Core Data States
  const [order, setOrder] = useState<any | null>(null);
  const [restaurantData, setRestaurantData] = useState<any | null>(null);
  const [restaurantName, setRestaurantName] = useState('Restaurant');
  const [restaurantImage, setRestaurantImage] = useState<string>('');
  const [restaurantLocality, setRestaurantLocality] = useState<string>('');
  const [waiterRequests, setWaiterRequests] = useState<any[]>([]);
  const [menuLookup, setMenuLookup] = useState<Record<string, any>>({});
  const [session, setSession] = useState<any>(null);

  // Status & Timers
  const [isLoading, setIsLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [elapsedMinutes, setElapsedMinutes] = useState(0);
  const [hasCopiedOrderId, setHasCopiedOrderId] = useState(false);
  const [retryCount, setRetryCount] = useState(0);

  // UI / Modal States
  const [isRequestAlertOpen, setIsRequestAlertOpen] = useState(false);
  const [isSubmittingRequest, setIsSubmittingRequest] = useState(false);
  const [cancelDialogRequest, setCancelDialogRequest] = useState<any | null>(null);
  const [isCancellingRequest, setIsCancellingRequest] = useState(false);
  
  // Canonical Bill States (real-time sync across Customer, Waiter, and Owner)
  const [resolvedTenantId, setResolvedTenantId] = useState<string>(tenantId || '');
  const [canonicalBill, setCanonicalBill] = useState<IBill | null>(null);
  const [isCanonicalBillModalOpen, setIsCanonicalBillModalOpen] = useState(false);
  const [isMarkingDiningCompleted, setIsMarkingDiningCompleted] = useState(false);
  const [paymentCompleted, setPaymentCompleted] = useState(false);

  // Feedback form states
  const [ratingCategory, setRatingCategory] = useState<'Excellent' | 'Good' | 'Neutral' | 'Needs Attention' | 'Complaint'>('Excellent');
  const [foodRating, setFoodRating] = useState(5);
  const [serviceRating, setServiceRating] = useState(5);
  const [cleanlinessRating, setCleanlinessRating] = useState(5);
  const [ambienceRating, setAmbienceRating] = useState(5);
  const [comments, setComments] = useState('');
  const [repeatCustomer, setRepeatCustomer] = useState(true);
  const [feedbackSubmitted, setFeedbackSubmitted] = useState(false);

  // Consolidated session orders for multi-round dining sessions
  const [sessionOrders, setSessionOrders] = useState<IOrder[]>([]);
  const [consolidatedOrder, setConsolidatedOrder] = useState<IOrder | null>(null);

  // Status mapping and explanation for the compact status card
  const getStatusMeta = (status?: string) => {
    const s = (status || 'NEW').toUpperCase();
    switch (s) {
      case 'NEW':
      case 'PLACED':
        return {
          label: 'Order Received',
          desc: 'Your ticket is placed and queued in the kitchen prep stream.',
          badgeBg: 'bg-blue-50 text-blue-700 border-blue-200',
          dotBg: 'bg-blue-500',
          pulse: true,
          icon: Clock
        };
      case 'ACCEPTED':
      case 'CONFIRMED':
        return {
          label: 'Accepted',
          desc: 'The kitchen has accepted your order and assigned a station.',
          badgeBg: 'bg-blue-50 text-blue-700 border-blue-200',
          dotBg: 'bg-blue-600',
          pulse: true,
          icon: CheckCircle2
        };
      case 'PREPARING':
      case 'CHEF_ASSIGNED':
      case 'COOKING':
        return {
          label: 'Preparing',
          desc: 'The chefs are actively cooking and preparing your dishes.',
          badgeBg: 'bg-[#F0FDF4] text-[#16A34A] border-[#E5E7EB]',
          dotBg: 'bg-[#16A34A]',
          pulse: true,
          icon: Utensils
        };
      case 'READY':
      case 'PICKED_UP':
        return {
          label: 'Ready to Serve',
          desc: 'Food is plated and on its way to your table.',
          badgeBg: 'bg-teal-50 text-teal-800 border-teal-200',
          dotBg: 'bg-teal-500',
          pulse: true,
          icon: Sparkles
        };
      case 'SERVED':
      case 'DELIVERED':
        return {
          label: 'Served',
          desc: 'Food has arrived at your table. Enjoy your meal!',
          badgeBg: 'bg-emerald-50 text-emerald-800 border-emerald-200',
          dotBg: 'bg-emerald-600',
          pulse: false,
          icon: CheckCircle2
        };
      case 'DINING_COMPLETED':
      case 'COMPLETED':
        return {
          label: 'Dining Completed',
          desc: 'Dining completed. You can review your bill and settle payment.',
          badgeBg: 'bg-amber-50 text-amber-900 border-amber-200',
          dotBg: 'bg-amber-600',
          pulse: false,
          icon: CheckCheck
        };
      case 'CANCELLED':
        return {
          label: 'Cancelled',
          desc: 'This order was cancelled by the restaurant management.',
          badgeBg: 'bg-rose-50 text-rose-800 border-rose-200',
          dotBg: 'bg-rose-500',
          pulse: false,
          icon: AlertTriangle
        };
      default:
        return {
          label: status || 'In Progress',
          desc: 'Your table order is in progress.',
          badgeBg: 'bg-[#F0FDF4] text-[#6B7280] border-[#E5E7EB]',
          dotBg: 'bg-[#6B7280]',
          pulse: false,
          icon: Clock
        };
    }
  };

  // Status Timeline Steps (Strict separation: Order Lifecycle vs Payment Lifecycle)
  const trackingSteps = [
    { key: 'NEW', label: 'Order Received', desc: 'Your ticket is in the kitchen queue.' },
    { key: 'ACCEPTED', label: 'Accepted', desc: 'The kitchen has accepted your order.' },
    { key: 'PREPARING', label: 'Preparing', desc: 'The chef is cooking your dishes.' },
    { key: 'READY', label: 'Ready', desc: 'Food is plated and ready for serving.' },
    { key: 'SERVED', label: 'Served', desc: 'Food is delivered to your table. Enjoy!' },
    { key: 'DINING_COMPLETED', label: 'Dining Completed', desc: 'Dining finished. Settle your canonical bill.' }
  ];

  const getStepIndex = (status: string) => {
    switch (status?.toUpperCase()) {
      case 'NEW':
      case 'PLACED': return 0;
      case 'ACCEPTED': return 1;
      case 'PREPARING': return 2;
      case 'READY': return 3;
      case 'DELIVERED':
      case 'SERVED': return 4;
      case 'DINING_COMPLETED':
      case 'COMPLETED': return 5;
      default: return 0;
    }
  };

  // 1. Fetch dining session from sessionStorage / localStorage
  useEffect(() => {
    const savedSessionStr = sessionStorage.getItem('restaurantos_dining_session') || localStorage.getItem('restaurantos_dining_session');
    if (savedSessionStr) {
      try {
        setSession(JSON.parse(savedSessionStr));
      } catch (e) {
        console.error('[OrderTracking] Failed to parse cached session', e);
      }
    }
  }, []);

  // 1.5. Real-time Canonical Bill Listener & Sync (resolves to primary order canonical bill)
  useEffect(() => {
    const effectiveTenant = order?.tenantId || resolvedTenantId || tenantId;
    const targetBillId = (order as any)?.primaryOrderId || orderId;
    if (!effectiveTenant || !targetBillId) return;
    const unsub = billingService.subscribeToCanonicalBill(effectiveTenant, targetBillId, (b) => {
      setCanonicalBill(b);
      if (b?.paymentStatus === 'paid') {
        setPaymentCompleted(true);
      }
    });
    return () => unsub();
  }, [tenantId, resolvedTenantId, order?.tenantId, (order as any)?.primaryOrderId, orderId]);

  // 1.6. Real-time Session Orders Listener & Consolidation
  useEffect(() => {
    const effectiveTenant = order?.tenantId || resolvedTenantId || tenantId;
    const currentSessionId = (order as any)?.sessionId || (session as any)?.sessionId;
    const effectiveCustomerId = (order as any)?.customerId || user?.uid;
    if (!effectiveTenant || !currentSessionId || currentSessionId === 'GUEST-SESSION' || !String(currentSessionId).startsWith('SES-') || !effectiveCustomerId) {
      if (order) {
        const hasPrimaryLink = Boolean((order as any).primaryOrderId || (order as any).isAdditionalOrder);
        if (effectiveTenant && hasPrimaryLink) {
          billingService.getConsolidatedSessionOrder(effectiveTenant, order, { includePaid: true })
            .then((c) => setConsolidatedOrder(c))
            .catch(() => setConsolidatedOrder(order));
        } else {
          setConsolidatedOrder(order);
        }
      }
      return;
    }

    const q = query(
      collection(db, 'restaurants', effectiveTenant, 'orders'),
      where('customerId', '==', effectiveCustomerId),
      where('sessionId', '==', currentSessionId)
    );

    const unsub = onSnapshot(q, (snap) => {
      const orders: IOrder[] = [];
      snap.forEach(d => {
        const o = { orderId: d.id, ...d.data() } as IOrder;
        if (o.status !== 'CANCELLED' && o.status !== 'ARCHIVED') {
          orders.push(o);
        }
      });
      orders.sort((a, b) => new Date(a.createdAt).getTime() - new Date(b.createdAt).getTime());
      setSessionOrders(orders);

      if (orders.length > 0 && order) {
        setConsolidatedOrder(billingService.consolidateOrderList(orders, order));
      } else if (order) {
        setConsolidatedOrder(order);
      }
    }, (err) => {
      console.warn('[OrderTracking] Session orders stream warning:', err);
    });

    return () => unsub();
  }, [tenantId, resolvedTenantId, order?.tenantId, (order as any)?.sessionId, (session as any)?.sessionId, order?.orderId]);

  // Canonical bill generation trigger: Only generate when dining is explicitly completed
  useEffect(() => {
    const effectiveTenant = order?.tenantId || resolvedTenantId || tenantId;
    if (!effectiveTenant || !order || !orderId) return;
    const st = (order.status || '').toUpperCase();
    if (st === 'DINING_COMPLETED' && !canonicalBill) {
      billingService.getOrCreateCanonicalBill(effectiveTenant, order, restaurantData).catch(err => {
        console.warn('[OrderTracking] Canonical bill auto-generation warning:', err);
      });
    }
  }, [tenantId, resolvedTenantId, order?.tenantId, orderId, order?.status, canonicalBill, restaurantData]);

  // Auto-leave active table session as soon as the bill / order is settled
  useEffect(() => {
    const paidNow =
      (order?.paymentStatus || '').toLowerCase() === 'paid' ||
      canonicalBill?.paymentStatus === 'paid';
    if (!paidNow) return;
    const effectiveTenant = order?.tenantId || resolvedTenantId || tenantId;
    if (!effectiveTenant) return;
    const cached = getActiveDiningSession(effectiveTenant);
    if (!cached) return;
    const orderSessionId = (order as any)?.sessionId;
    const cachedPrimary = cached.primaryOrderId || (cached as any).orderId;
    const matchesSession =
      (orderSessionId && cached.sessionId === orderSessionId) ||
      (cachedPrimary && (cachedPrimary === orderId || cachedPrimary === order?.orderId || cachedPrimary === (order as any)?.primaryOrderId)) ||
      (order?.tableNumber && String(cached.tableNumber) === String(order.tableNumber));
    if (matchesSession) {
      clearActiveDiningSession();
      setSession(null);
    }
  }, [order?.paymentStatus, canonicalBill?.paymentStatus, order?.tenantId, resolvedTenantId, tenantId, orderId, order?.orderId]);

  // 2. Real-time Listeners for Order & Waiter Requests, plus Tenant & Menu Info
  useEffect(() => {
    if (!tenantId || !orderId) return;

    setIsLoading(true);
    setLoadError(null);

    let isSubscribed = true;
    let unsubOrderListener = () => {};
    let unsubRequestsListener = () => {};

    const initializeTracking = async () => {
      try {
        // Guarantee authentic user session before attaching Firestore listener
        await ensureGuestAuth();
        if (!isSubscribed) return;

        // A. Resolve Tenant / Restaurant ID (handling slugs vs document IDs)
        let effectiveTenantId = tenantId;
        let tenantDoc = await getDoc(doc(db, 'tenants', effectiveTenantId));
        let restDocSnapshot = await getDoc(doc(db, 'restaurants', effectiveTenantId)).catch(() => null);
        if (!tenantDoc.exists() && restDocSnapshot?.exists()) {
          tenantDoc = restDocSnapshot;
        }

        // If not found directly, check by slug
        if (!tenantDoc.exists()) {
          try {
            const qSlug = query(collection(db, 'tenants'), where('slug', '==', tenantId), limit(1));
            const snapSlug = await getDocs(qSlug);
            if (!snapSlug.empty) {
              tenantDoc = snapSlug.docs[0];
              effectiveTenantId = tenantDoc.id;
            } else {
              const qRestSlug = query(collection(db, 'restaurants'), where('slug', '==', tenantId), limit(1));
              const snapRestSlug = await getDocs(qRestSlug);
              if (!snapRestSlug.empty) {
                tenantDoc = snapRestSlug.docs[0];
                effectiveTenantId = tenantDoc.id;
              }
            }
          } catch (slugErr) {
            console.warn('[OrderTracking] Slug lookup warning:', slugErr);
          }
        }

        setResolvedTenantId(effectiveTenantId);

        if (tenantDoc.exists() || restDocSnapshot?.exists()) {
          const restFallback = (restDocSnapshot?.exists() ? restDocSnapshot.data() : {}) as Record<string, any>;
          const tenantPrimary = (tenantDoc.exists() ? tenantDoc.data() : {}) as Record<string, any>;
          const tData: Record<string, any> = {
            ...restFallback,
            ...tenantPrimary,
            ...(restFallback?.dinerPerks && !tenantPrimary?.dinerPerks ? { dinerPerks: restFallback.dinerPerks } : {}),
          };
          setRestaurantData(tData);
          setRestaurantName(tData.restaurantName || tData.name || tData.title || 'Restaurant');
          setRestaurantImage(tData.coverImageUrl || tData.coverImage || tData.bannerImage || tData.logoUrl || tData.logo || '');

          const city = typeof tData.address === 'object' && tData.address?.city ? tData.address.city : (tData.city || '');
          const street = typeof tData.address === 'string' ? tData.address : (tData.address?.street || tData.address?.area || tData.area || '');
          const locationStr = [street, city].filter(Boolean).join(', ');
          setRestaurantLocality(locationStr || 'Hyderabad, India');
        }

        // Fetch menu collection once for image & dietary lookup
        try {
          const itemsSnap = await getDocs(collection(db, getMenuItemPath(effectiveTenantId)));
          const lookup: Record<string, any> = {};
          itemsSnap.forEach(d => {
            lookup[d.id] = d.data();
          });
          setMenuLookup(lookup);
        } catch (menuErr) {
          console.warn('[OrderTracking] Menu items lookup warning:', menuErr);
        }

        // B. Real-time Order Subscription with Resilient Order ID + Customer Profile Fallback
        const findFallbackOrder = async (): Promise<any | null> => {
          const targetNorm = orderId.trim().toUpperCase();
          const effectiveUid = user?.uid;

          if (effectiveUid) {
            // 1. Check authenticated user's own orders in restaurant collection
            try {
              const qOwner = query(
                collection(db, 'restaurants', effectiveTenantId, 'orders'),
                where('customerId', '==', effectiveUid),
                limit(25)
              );
              const ownerSnap = await getDocs(qOwner);
              for (const d of ownerSnap.docs) {
                const curId = d.id.trim().toUpperCase();
                const dataId = (d.data().orderId || '').trim().toUpperCase();
                const primId = (d.data().primaryOrderId || '').trim().toUpperCase();
                if (curId === targetNorm || dataId === targetNorm || primId === targetNorm) {
                  return { id: d.id, ...d.data() };
                }
                if (curId.length === targetNorm.length && curId.startsWith('ORD-')) {
                  let diffs = 0;
                  for (let i = 0; i < curId.length; i++) {
                    if (curId[i] !== targetNorm[i]) diffs++;
                  }
                  if (diffs <= 2) {
                    return { id: d.id, ...d.data() };
                  }
                }
              }
            } catch (ownerErr) {
              console.warn('[OrderTracking] Owner orders query fallback warning:', ownerErr);
            }

            // 2. Check customer's private order archive at customers/{uid}/orders/{orderId}
            try {
              const custOrderSnap = await getDoc(doc(db, 'customers', effectiveUid, 'orders', orderId));
              if (custOrderSnap.exists()) {
                return { id: custOrderSnap.id, customerId: effectiveUid, ...custOrderSnap.data() };
              }
            } catch (custErr) {
              console.warn('[OrderTracking] Customer profile order fallback warning:', custErr);
            }
          }

          // 3. Check local recent orders cache
          try {
            const localOrdersStr = localStorage.getItem('restaurantos_customer_orders');
            if (localOrdersStr) {
              const list = JSON.parse(localOrdersStr);
              if (Array.isArray(list)) {
                const hit = list.find((it: any) =>
                  (it.orderId || '').trim().toUpperCase() === targetNorm ||
                  (it.supplementaryOrderId || '').trim().toUpperCase() === targetNorm
                );
                if (hit) {
                  return { id: hit.orderId || orderId, customerId: effectiveUid || 'guest-uid', ...hit };
                }
              }
            }
          } catch {
            // Ignore localStorage parse errors
          }

          return null;
        };

        const applyResolvedOrder = (resolvedData: any) => {
          setOrder(resolvedData);
          setLoadError(null);
          if (resolvedData.createdAt) {
            const diffMs = Date.now() - getTimestampMs(resolvedData.createdAt);
            setElapsedMinutes(Math.max(0, Math.floor(diffMs / 60000)));
          }
          if ((resolvedData.paymentStatus || '').toLowerCase() === 'paid') {
            setPaymentCompleted(true);
          }
          setIsLoading(false);
        };

        const targetOrderRef = doc(db, 'restaurants', effectiveTenantId, 'orders', orderId);

        unsubOrderListener = onSnapshot(targetOrderRef, async (docSnap) => {
          if (!isSubscribed) return;

          if (docSnap.exists()) {
            const orderData = docSnap.data();
            applyResolvedOrder({ id: docSnap.id, ...orderData });

            // Synchronize status with local recent orders index
            try {
              const localOrdersStr = localStorage.getItem('restaurantos_customer_orders');
              if (localOrdersStr) {
                const list = JSON.parse(localOrdersStr);
                if (Array.isArray(list)) {
                  let changed = false;
                  const updated = list.map((it: any) => {
                    if (it.orderId === docSnap.id) {
                      changed = true;
                      return {
                        ...it,
                        status: orderData.status,
                        paymentStatus: orderData.paymentStatus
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
            } catch {
              // Ignore localStorage sync errors in restricted contexts
            }
          } else {
            const fallback = await findFallbackOrder();
            if (!isSubscribed) return;
            if (fallback) {
              applyResolvedOrder(fallback);
            } else {
              setOrder(null);
              setIsLoading(false);
            }
          }
        }, async (err: any) => {
          if (!isSubscribed) return;
          console.error('[OrderTracking] Order subscription error:', err);

          // Try customer's own authenticated order sources before showing permission denied
          if (err?.code === 'permission-denied') {
            const fallback = await findFallbackOrder();
            if (!isSubscribed) return;
            if (fallback) {
              applyResolvedOrder(fallback);
              return;
            }
            setLoadError('This order could not be loaded under your current account or session.');
          } else if (err?.code === 'unavailable') {
            setLoadError('Network connection issue. Unable to connect to restaurant order service.');
          } else {
            setLoadError('Unable to connect to real-time order tracking.');
          }
          setIsLoading(false);
        });

        // C. Subscribe to Diner Requests scoped to authenticated diner UID
        const reqColRef = user?.uid
          ? query(
              collection(db, 'restaurants', effectiveTenantId, 'waiterRequests'),
              where('customerId', '==', user.uid)
            )
          : null;
        if (reqColRef) {
          unsubRequestsListener = onSnapshot(reqColRef, (snap) => {
            if (!isSubscribed) return;
            const list: any[] = [];
            snap.forEach(docSnap => {
              list.push({ id: docSnap.id, ...docSnap.data() });
            });
            list.sort((a, b) => getTimestampMs(b.createdAt) - getTimestampMs(a.createdAt));
            setWaiterRequests(list);
          }, (err) => {
            console.warn('[OrderTracking] waiterRequests subscription warning:', err);
          });
        }

      } catch (err: any) {
        if (!isSubscribed) return;
        console.error('[OrderTracking] Initialization error:', err);
        setLoadError('Unable to load restaurant and order details.');
        setIsLoading(false);
      }
    };

    initializeTracking();

    return () => {
      isSubscribed = false;
      unsubOrderListener();
      unsubRequestsListener();
    };
  }, [tenantId, orderId, user?.uid, retryCount]);

  // 3. Elapsed Timer increment interval
  useEffect(() => {
    if (!order?.createdAt) return;

    const updateElapsed = () => {
      const ms = getTimestampMs(order.createdAt);
      const diffMs = Date.now() - ms;
      setElapsedMinutes(Math.max(0, Math.floor(diffMs / 60000)));
    };

    updateElapsed();
    const timer = setInterval(updateElapsed, 60000);
    return () => clearInterval(timer);
  }, [order?.createdAt]);

  // Copy Order ID to clipboard
  const handleCopyOrderId = () => {
    if (!orderId) return;
    navigator.clipboard.writeText(orderId);
    setHasCopiedOrderId(true);
    toast.success('Order ID copied to clipboard');
    setTimeout(() => setHasCopiedOrderId(false), 2000);
  };

  // Helper to determine if a request status is active
  const isRequestActive = (status?: string) => {
    const s = (status || '').toLowerCase();
    return s === 'pending' || s === 'accepted' || s === 'in_progress' || s === 'acknowledged';
  };

  const isRequestPending = (status?: string) => {
    const s = (status || '').toLowerCase();
    return s === 'pending';
  };

  // 4. Submit Waiter / Dining alerts with duplicate prevention
  const handleCallWaiter = async (requestType: string) => {
    if (!tenantId || !order) return;
    if (isSubmittingRequest) return;

    // Check if an active request for this service type already exists for this table/order
    const existingActive = waiterRequests.find(r => 
      r.requestType === requestType &&
      (r.orderId ? r.orderId === orderId : r.tableNumber === order.tableNumber) &&
      isRequestActive(r.status)
    );

    if (existingActive) {
      toast.error(`A request for "${requestType}" is already pending.`);
      setIsRequestAlertOpen(false);
      return;
    }

    setIsSubmittingRequest(true);

    try {
      const authUser = user?.uid ? user : await ensureGuestAuth();
      const verifiedUid = authUser?.uid;
      if (!verifiedUid) {
        throw new Error('Authentication required to send service request.');
      }
      const requestId = `REQ-${Math.random().toString(36).substring(2, 9).toUpperCase()}`;
      const requestRef = doc(db, 'restaurants', tenantId, 'waiterRequests', requestId);

      const resolvedBranchId = (order as any).branchId || session?.branchId || 'main';
      const priority = requestType === 'Bill Request' ? 'high' : 'normal';
      const requestPayload = {
        id: requestId,
        requestId,
        tenantId,
        branchId: resolvedBranchId,
        orderId: orderId || null,
        tableNumber: order.tableNumber || 'Walk-in',
        requestType,
        type: requestType,
        status: 'Pending',
        priority,
        createdAt: new Date().toISOString(),
        deviceId: localStorage.getItem('restaurantos_device_id') || 'unknown',
        sessionId: session?.sessionId || 'ANON-SESSION',
        customerId: verifiedUid,
        cancelledAt: null,
        cancelledBy: null
      };

      await setDoc(requestRef, requestPayload);

      // Trigger Audit event logs
      await customerService.logCustomerEvent(tenantId, 'Waiter Alert', `Diner requested assistance: ${requestType} from Table ${order.tableNumber}`, {
        tableNumber: order.tableNumber,
        requestType,
        priority
      });

      toast.success(`Request for "${requestType}" sent to staff!`);
      setIsRequestAlertOpen(false);
    } catch (e) {
      console.error(e);
      toast.error('Failed to submit request. Please try again.');
    } finally {
      setIsSubmittingRequest(false);
    }
  };

  // 5. Submit Bill Request with single-active-request guarantee & deterministic key
  const handleRequestBill = async () => {
    if (!tenantId || !orderId || !order) return;
    if (isSubmittingRequest) return;

    // Guard against duplicate active bill request
    const existingActiveBill = waiterRequests.find(r => 
      r.requestType === 'Bill Request' &&
      (r.orderId ? r.orderId === orderId : r.tableNumber === order.tableNumber) &&
      isRequestActive(r.status)
    );

    if (existingActiveBill) {
      toast.error('Our staff has already been notified of your bill request.');
      return;
    }

    setIsSubmittingRequest(true);

    try {
      const authUser = user?.uid ? user : await ensureGuestAuth();
      const verifiedUid = authUser?.uid;
      if (!verifiedUid) {
        throw new Error('Authentication required to request the bill.');
      }
      const requestId = `BILL-${orderId}`;
      const requestRef = doc(db, 'restaurants', tenantId, 'waiterRequests', requestId);

      await setDoc(requestRef, {
        id: requestId,
        requestId,
        tenantId,
        branchId: (order as any).branchId || session?.branchId || 'main',
        orderId,
        tableNumber: order.tableNumber || 'Walk-in',
        requestType: 'Bill Request',
        type: 'Bill Request',
        status: 'Pending',
        priority: 'high',
        createdAt: new Date().toISOString(),
        customerId: verifiedUid,
        sessionId: session?.sessionId || 'ANON-SESSION',
        deviceId: localStorage.getItem('restaurantos_device_id') || 'unknown',
        cancelledAt: null,
        cancelledBy: null
      }, { merge: true });

      // Update Order billRequestedAt + transition to DINING_COMPLETED if needed for customer bill creation rule
      const nowIso = new Date().toISOString();
      const orderRef = doc(db, 'restaurants', tenantId, 'orders', orderId);
      const curOrderStatus = (order.status || '').toUpperCase();
      const orderUpdates: Record<string, any> = {
        billRequestedAt: nowIso,
        updatedAt: nowIso
      };
      let nextOrder = order;
      if (curOrderStatus !== 'DINING_COMPLETED' && curOrderStatus !== 'COMPLETED') {
        orderUpdates.status = 'DINING_COMPLETED';
        orderUpdates.diningCompletedAt = nowIso;
        nextOrder = { ...order, status: 'DINING_COMPLETED', billRequestedAt: nowIso };
      }
      await updateDoc(orderRef, orderUpdates);
      setOrder(nextOrder);

      // Update Table Status to 'bill_requested'
      const tableId = session?.tableId || (order.tableNumber ? `TBL-${order.tableNumber}` : '');
      if (tableId) {
        try {
          const tableRef = doc(db, 'restaurants', tenantId, 'tables', tableId);
          await updateDoc(tableRef, {
            status: 'bill_requested'
          });
        } catch (tableErr) {
          console.warn('[OrderTracking] Table bill_requested notice:', tableErr);
        }
      }

      // Generate or fetch canonical authoritative bill for immediate display
      const bill = await billingService.getOrCreateCanonicalBill(tenantId, nextOrder, restaurantData);
      setCanonicalBill(bill);
      setIsCanonicalBillModalOpen(true);

      // Log event
      await customerService.logCustomerEvent(tenantId, 'Bill Requested', `Customer requested bill for Table ${order.tableNumber}`, {
        tableNumber: order.tableNumber,
        orderId
      });

      toast.success('Bill generated & staff notified!');
    } catch (e) {
      console.error(e);
      toast.error('Unable to send your bill request. Please try again.');
    } finally {
      setIsSubmittingRequest(false);
    }
  };

  // 5.2. Mark Dining Completed (lifecycle transition: SERVED -> DINING_COMPLETED)
  const handleCompleteDining = async () => {
    if (!tenantId || !orderId || !order) return;
    setIsMarkingDiningCompleted(true);
    try {
      const orderRef = doc(db, 'restaurants', tenantId, 'orders', orderId);
      await updateDoc(orderRef, {
        status: 'DINING_COMPLETED',
        diningCompletedAt: new Date().toISOString()
      });

      const bill = await billingService.getOrCreateCanonicalBill(tenantId, {
        ...order,
        status: 'DINING_COMPLETED'
      }, restaurantData);
      setCanonicalBill(bill);
      setIsCanonicalBillModalOpen(true);
      toast.success('Dining completed! Here is your bill.');
    } catch (e) {
      console.error('[OrderTracking] Dining completion error:', e);
      toast.error('Could not complete dining. Opening bill anyway.');
      setIsCanonicalBillModalOpen(true);
    } finally {
      setIsMarkingDiningCompleted(false);
    }
  };

  // 5.5. Customer Cancel / Withdraw Request
  const handleConfirmCancelRequest = async () => {
    if (!cancelDialogRequest || !tenantId) return;
    const req = cancelDialogRequest;
    setIsCancellingRequest(true);

    try {
      const requestRef = doc(db, 'restaurants', tenantId, 'waiterRequests', req.id);
      await updateDoc(requestRef, {
        status: 'Cancelled',
        cancelledAt: new Date().toISOString(),
        cancelledBy: 'customer'
      });

      // If this was a Bill Request, also clear billRequestedAt on the order
      if (req.requestType === 'Bill Request' && orderId) {
        try {
          const orderRef = doc(db, 'restaurants', tenantId, 'orders', orderId);
          await updateDoc(orderRef, {
            billRequestedAt: null
          });
        } catch (orderErr) {
          console.warn('[OrderTracking] Clear billRequestedAt notice:', orderErr);
        }

        // Reset dining status safely for verified diner session (never spoof staff-only status)
        const tableId = session?.tableId || (order.tableNumber ? `TBL-${order.tableNumber}` : '');
        if (tableId) {
          try {
            await updateDoc(doc(db, 'restaurants', tenantId, 'tables', tableId), {
              diningStatus: 'ordered',
              updatedAt: new Date().toISOString()
            });
          } catch (tableErr) {
            console.warn('[OrderTracking] Reset diningStatus notice:', tableErr);
          }
        }
      }

      toast.success('Request cancelled successfully.');
      setCancelDialogRequest(null);
    } catch (e) {
      console.error(e);
      toast.error('Unable to cancel the request. Please try again.');
    } finally {
      setIsCancellingRequest(false);
    }
  };

  // 6. Open Canonical Authoritative Bill (Shared modal across Customer, Waiter, and Owner)
  const handleOpenCanonicalBill = async () => {
    const effectiveTenant = order?.tenantId || resolvedTenantId || tenantId;
    const effectiveOrderId = order?.orderId || orderId;
    if (!effectiveTenant || !effectiveOrderId) return;

    // Open modal immediately so user receives clear, instant UI feedback
    setIsCanonicalBillModalOpen(true);

    try {
      // If the order is not yet in DINING_COMPLETED or COMPLETED status,
      // transition order to DINING_COMPLETED first so that customer canonical bill creation
      // satisfies Firestore security rules (isValidCustomerBillCreation).
      const currentStatus = (order?.status || '').toUpperCase();
      let activeOrder = order;

      if (currentStatus !== 'DINING_COMPLETED' && currentStatus !== 'COMPLETED') {
        try {
          const orderRef = doc(db, 'restaurants', effectiveTenant, 'orders', effectiveOrderId);
          await updateDoc(orderRef, {
            status: 'DINING_COMPLETED',
            diningCompletedAt: new Date().toISOString(),
            updatedAt: new Date().toISOString()
          });
          activeOrder = { ...order, status: 'DINING_COMPLETED' };
          setOrder(activeOrder);
        } catch (statusErr) {
          console.warn('[OrderTracking] Dining completion sync warning:', statusErr);
        }
      }

      const bill = await billingService.getOrCreateCanonicalBill(
        effectiveTenant, 
        activeOrder || { orderId: effectiveOrderId, tenantId: effectiveTenant, total: order?.total || 0, items: order?.items || [] }, 
        restaurantData
      );
      setCanonicalBill(bill);
    } catch (e: any) {
      console.warn('[OrderTracking] Open bill warning:', e);
      // CanonicalBillModal also handles real-time loading/fallback if the bill document is still syncing
    }
  };

  // 7. Submit Ratings and Feedback review
  const handleSubmitFeedback = async () => {
    if (!tenantId || !orderId || !order) return;

    try {
      const isPositive = ratingCategory === 'Excellent' || ratingCategory === 'Good';
      const isComplaint = ratingCategory === 'Complaint' || ratingCategory === 'Needs Attention';

      const feedbackPayload = {
        rating: ratingCategory,
        starRating: ratingCategory === 'Excellent' ? 5 : ratingCategory === 'Good' ? 4 : ratingCategory === 'Neutral' ? 3 : ratingCategory === 'Needs Attention' ? 2 : 1,
        foodQuality: foodRating,
        serviceSpeed: serviceRating,
        cleanliness: cleanlinessRating,
        ambience: ambienceRating,
        repeatCustomer,
        notes: comments.trim() || 'No comments',
        submittedBy: user?.displayName || 'Table Guest',
        submittedByName: user?.displayName || 'Table Guest',
        submittedAt: new Date().toISOString(),
        orderId,
        tableNumber: order.tableNumber || 'Walk-in',
        tenantId,
        isPositive,
        isComplaint
      };

      const reviewsCol = collection(db, 'restaurants', tenantId, 'satisfactionRatings');
      const ratingRef = await addDoc(reviewsCol, feedbackPayload);

      // If a complaint is raised, trigger manager review tasks
      if (isComplaint) {
        const taskRef = collection(db, 'restaurants', tenantId, 'tasks');
        await addDoc(taskRef, {
          tenantId,
          customerIssue: `Diner rating: ${ratingCategory}. Comments: ${comments || 'None'}`,
          priority: ratingCategory === 'Complaint' ? 'Critical' : 'High',
          assignedManager: 'Pending',
          resolutionStatus: 'Pending',
          resolutionNotes: '',
          submittedAt: new Date().toISOString(),
          submittedByName: user?.displayName || 'Table Guest',
          submittedBy: 'customer',
          tableNumber: order.tableNumber || 'Walk-in',
          rating: ratingCategory,
          satisfactionRatingId: ratingRef.id
        });
      }

      // Note: Table status transitions to 'cleaning' on bill settlement and remains
      // in cleaning until the waiter inspects and confirms the table is sanitized.
      // Do NOT reset table to Available here.

      // Clear local dining session cache
      clearActiveDiningSession();

      await customerService.logCustomerEvent(tenantId, 'Feedback Submitted', `Customer submitted satisfaction rating: ${ratingCategory}`, {
        rating: ratingCategory,
        orderId
      });

      setFeedbackSubmitted(true);
      toast.success('Thank you for your feedback!');
    } catch (e) {
      console.error('[Feedback] Submit error:', e);
      toast.error('Failed to log review details.');
    }
  };

  // Active step and state computations (defensively computed at top level to obey Rules of Hooks)
  const activeIndex = getStepIndex(order?.status || '');
  const isCancelled = (order?.status || '').toUpperCase() === 'CANCELLED';

  // Consolidated or single order computations
  const effectiveDisplayOrder = consolidatedOrder || order;
  const orderSubtotal = Number(effectiveDisplayOrder?.subtotal ?? order?.subtotal ?? 0);
  const orderTax = Number(effectiveDisplayOrder?.tax ?? order?.tax ?? 0);
  const orderServiceCharge = Number(effectiveDisplayOrder?.serviceCharge ?? order?.serviceCharge ?? 0);
  const orderDiscount = Number(effectiveDisplayOrder?.discount ?? order?.discount ?? 0);
  const orderTip = Number((effectiveDisplayOrder as any)?.tip ?? (order as any)?.tip ?? 0);
  const isCanonicalBillComplete = Boolean(
    canonicalBill &&
    (sessionOrders.length <= 1 ||
      Number(canonicalBill.total || 0) >= Number(effectiveDisplayOrder?.total || 0) - 50)
  );
  const orderTotal = Number(
    (isCanonicalBillComplete ? canonicalBill?.total : undefined) ??
    effectiveDisplayOrder?.total ??
    effectiveDisplayOrder?.totalAmount ??
    order?.total ??
    order?.totalAmount ??
    (orderSubtotal + orderTax + orderServiceCharge - orderDiscount + orderTip)
  );

  // Scoped requests strictly for this specific order / table session (unconditional hooks)
  const orderRequests = useMemo(() => {
    if (!order) return [];
    const targetOrderId = order.orderId || order.id || orderId;
    const targetTableNumber = order.tableNumber;
    return waiterRequests.filter(r => {
      if (r.orderId && targetOrderId) {
        return r.orderId === targetOrderId;
      }
      return targetTableNumber ? r.tableNumber === targetTableNumber : false;
    });
  }, [waiterRequests, orderId, order?.orderId, order?.id, order?.tableNumber]);

  // Active bill request for this order (at most ONE)
  const activeBillRequest = useMemo(() => {
    return orderRequests.find(r => 
      r.requestType === 'Bill Request' && isRequestActive(r.status)
    );
  }, [orderRequests]);

  // Active service assistance requests (excluding Bill Requests)
  const activeServiceRequests = useMemo(() => {
    return orderRequests.filter(r => 
      r.requestType !== 'Bill Request' && isRequestActive(r.status)
    );
  }, [orderRequests]);

  // Placed At Formatted Timestamp (safe across all timestamp types)
  const placedAtFormatted = order?.createdAt ? formatOrderTime(order.createdAt) : 'Just now';

  // Estimated preparation time calculation
  const estimatedTimeText = restaurantData?.avgPrepTime 
    ? `${restaurantData.avgPrepTime}–${restaurantData.avgPrepTime + 10} minutes`
    : '20–30 minutes';

  // Customer Authorization & Tenant Isolation check
  const isAuthorized = (() => {
    if (!order) return true;
    // When customer account exists and order specifies customerId
    if (user?.uid && order.customerId && order.customerId !== 'guest-uid') {
      return order.customerId === user.uid;
    }
    // Matching active dining session for walk-ins / guest table QR
    if (session?.sessionId && order.sessionId) {
      return order.sessionId === session.sessionId;
    }
    // Guest or walk-in order without customerId attached
    if (!order.customerId || order.customerId === 'guest-uid') return true;
    // Authenticated customer trying to access another customer's order
    if (user?.uid && order.customerId && order.customerId !== user.uid) {
      return false;
    }
    return true;
  })();

  // Loading skeleton state
  if (isLoading) {
    return (
      <div className="min-h-screen bg-[#FFFFFF] text-left">
        <CustomerHeader />
        <div className="max-w-[1240px] mx-auto px-4 md:px-8 py-8 space-y-8 animate-pulse">
          <div className="h-5 w-36 bg-[#F0FDF4] rounded-md" />
          <div className="flex items-center space-x-4">
            <div className="w-16 h-16 rounded-2xl bg-[#F0FDF4]" />
            <div className="space-y-2">
              <div className="h-8 w-64 bg-[#F0FDF4] rounded-lg" />
              <div className="h-4 w-48 bg-[#F0FDF4] rounded-md" />
            </div>
          </div>
          <div className="grid grid-cols-1 lg:grid-cols-12 gap-8 items-start">
            <div className="lg:col-span-8 bg-white border border-[#E5E7EB] rounded-2xl p-6 space-y-4">
              <div className="h-6 w-48 bg-[#F0FDF4] rounded-md" />
              <div className="h-64 bg-[#FFFFFF] rounded-xl border border-[#E5E7EB]" />
            </div>
            <div className="lg:col-span-4 bg-white border border-[#E5E7EB] rounded-2xl p-6 space-y-4">
              <div className="h-6 w-40 bg-[#F0FDF4] rounded-md" />
              <div className="h-48 bg-[#FFFFFF] rounded-xl border border-[#E5E7EB]" />
            </div>
          </div>
        </div>
      </div>
    );
  }

  // Error state with retry and navigation
  if (loadError) {
    return (
      <div className="min-h-screen bg-[#FFFFFF] text-left">
        <CustomerHeader />
        <div className="max-w-[1240px] mx-auto px-4 py-16 text-center">
          <div className="max-w-md mx-auto bg-white border border-[#E5E7EB] rounded-3xl p-8 space-y-4 shadow-sm">
            <div className="w-14 h-14 rounded-full bg-rose-50 text-[#A94332] flex items-center justify-center mx-auto">
              <AlertCircle className="w-7 h-7" />
            </div>
            <h2 className="text-lg font-extrabold text-[#111827]">Unable to load your order</h2>
            <p className="text-xs text-[#6B7280]">{loadError}</p>
            <div className="flex items-center justify-center gap-2 pt-2">
              <button
                onClick={() => {
                  setLoadError(null);
                  setIsLoading(true);
                  setRetryCount(c => c + 1);
                }}
                className="inline-flex items-center gap-1.5 px-4 py-2.5 bg-white border border-[#E5E7EB] hover:border-[#16A34A] text-[#111827] text-xs font-bold rounded-xl shadow-2xs transition-all cursor-pointer"
              >
                <RefreshCw className="w-3.5 h-3.5" />
                <span>Retry</span>
              </button>
              <button
                onClick={() => navigate('/customer/orders')}
                className="inline-flex items-center gap-1.5 px-4 py-2.5 bg-[#16A34A] hover:bg-[#166534] text-white text-xs font-bold rounded-xl shadow-sm transition-all cursor-pointer"
              >
                <ArrowLeft className="w-3.5 h-3.5" />
                <span>Back to My Orders</span>
              </button>
            </div>
          </div>
        </div>
      </div>
    );
  }

  // Order Not Found state
  if (!order) {
    return (
      <div className="min-h-screen bg-[#FFFFFF] text-left">
        <CustomerHeader />
        <div className="max-w-[1240px] mx-auto px-4 py-16 text-center">
          <div className="max-w-md mx-auto bg-white border border-[#E5E7EB] rounded-3xl p-8 space-y-5 shadow-sm">
            <div className="w-14 h-14 rounded-full bg-[#F0FDF4] text-[#16A34A] flex items-center justify-center mx-auto">
              <Package className="w-7 h-7" />
            </div>
            <div className="space-y-1.5">
              <h2 className="text-xl font-extrabold text-[#111827]">Order Not Found</h2>
              <p className="text-xs text-[#6B7280] leading-relaxed">
                We could not locate order <span className="font-mono font-bold text-[#111827]">#{orderId}</span>.
                It may have expired or been removed.
              </p>
            </div>
            <div className="flex items-center justify-center gap-2 pt-2">
              <button
                onClick={() => {
                  setLoadError(null);
                  setIsLoading(true);
                  setRetryCount(c => c + 1);
                }}
                className="inline-flex items-center gap-1.5 px-4 py-2.5 bg-white border border-[#E5E7EB] hover:border-[#16A34A] text-[#111827] text-xs font-bold rounded-xl shadow-2xs transition-all cursor-pointer"
              >
                <RefreshCw className="w-3.5 h-3.5" />
                <span>Retry</span>
              </button>
              <button
                onClick={() => navigate('/customer/orders')}
                className="inline-flex items-center gap-1.5 px-5 py-2.5 bg-[#16A34A] hover:bg-[#166534] text-white text-xs font-bold rounded-xl shadow-sm transition-all cursor-pointer"
              >
                <ArrowLeft className="w-4 h-4" />
                <span>Back to My Orders</span>
              </button>
              {tenantId && (
                <button
                  onClick={() => navigate(`/customer/restaurant/${tenantId}`)}
                  className="inline-flex items-center gap-1.5 px-5 py-2.5 bg-white border border-[#E5E7EB] hover:border-[#16A34A] text-[#111827] text-xs font-bold rounded-xl shadow-2xs transition-all cursor-pointer"
                >
                  <Store className="w-4 h-4 text-[#16A34A]" />
                  <span>Restaurant Page</span>
                </button>
              )}
            </div>
          </div>
        </div>
      </div>
    );
  }

  if (!isAuthorized) {
    return (
      <div className="min-h-screen bg-[#FFFFFF] text-left">
        <CustomerHeader />
        <div className="max-w-[1240px] mx-auto px-4 py-16 text-center">
          <div className="max-w-md mx-auto bg-white border border-[#E5E7EB] rounded-3xl p-8 space-y-5 shadow-sm">
            <div className="w-14 h-14 rounded-full bg-rose-50 text-[#A94332] flex items-center justify-center mx-auto">
              <ShieldAlert className="w-7 h-7" />
            </div>
            <div className="space-y-1.5">
              <h2 className="text-xl font-extrabold text-[#111827]">Access Denied</h2>
              <p className="text-xs text-[#6B7280] leading-relaxed">
                You don't have access to this order.
              </p>
            </div>
            <button
              onClick={() => navigate('/customer/orders')}
              className="inline-flex items-center gap-1.5 px-6 py-3 bg-[#16A34A] hover:bg-[#166534] text-white text-xs font-bold rounded-xl shadow-sm transition-all cursor-pointer"
            >
              <ArrowLeft className="w-4 h-4" />
              <span>Back to My Orders</span>
            </button>
          </div>
        </div>
      </div>
    );
  }

  // Authoritative Payment Settlement Status
  const isOrderPaid = (order.paymentStatus || '').toLowerCase() === 'paid' || canonicalBill?.paymentStatus === 'paid';
  const isCompleted = (order.status || '').toUpperCase() === 'COMPLETED' && isOrderPaid;

  // 1. Explicit Receipt View Request (?view=receipt)
  if (isReceiptRequested) {
    const receiptOrder = effectiveDisplayOrder
      ? {
          ...order,
          ...effectiveDisplayOrder,
          id: effectiveDisplayOrder.orderId || order.id,
          orderId: effectiveDisplayOrder.orderId || order.orderId,
          subtotal: orderSubtotal,
          tax: orderTax,
          serviceCharge: orderServiceCharge,
          discount: orderDiscount,
          tip: orderTip,
          total: orderTotal,
          totalAmount: orderTotal,
          billId: canonicalBill?.billId || order.billId,
          invoiceNumber: canonicalBill?.invoiceNumber || (effectiveDisplayOrder as any).invoiceNumber || order.invoiceNumber,
          paymentStatus: canonicalBill?.paymentStatus || effectiveDisplayOrder.paymentStatus || order.paymentStatus,
          paymentMethods: canonicalBill?.paymentMethods || (effectiveDisplayOrder as any).paymentMethods || (order as any).paymentMethods,
        }
      : order;
    return (
      <CustomerReceiptView
        order={receiptOrder}
        restaurantData={restaurantData}
        tenantId={tenantId}
      />
    );
  }

  // 2. Thank You Exit Screen after Feedback Submission
  if (feedbackSubmitted) {
    return (
      <div className="min-h-screen bg-[#FFFFFF] text-left">
        <CustomerHeader />
        <div className="max-w-md mx-auto px-4 py-16 text-center">
          <div className="bg-white border border-[#E5E7EB] rounded-3xl p-8 space-y-6 shadow-sm">
            <div className="w-16 h-16 rounded-full bg-emerald-50 border border-emerald-200 text-[#2E8B57] flex items-center justify-center mx-auto">
              <Heart className="w-8 h-8 fill-current animate-pulse" />
            </div>
            <div className="space-y-2">
              <h2 className="text-2xl font-display font-extrabold text-[#111827]">Thank You for Dining!</h2>
              <p className="text-xs text-[#6B7280] leading-relaxed">
                Your feedback helps us continually refine our recipes and dining experience. Have a wonderful rest of your day!
              </p>
            </div>
            <div className="space-y-2.5 pt-2">
              <button
                onClick={() => navigate('?view=receipt')}
                className="w-full text-xs font-bold py-3 bg-[#FFFFFF] border border-[#E5E7EB] hover:bg-[#F0FDF4] text-[#111827] rounded-xl transition-all cursor-pointer"
              >
                View Final Receipt
              </button>
              <button
                onClick={() => navigate('/customer/home')}
                className="w-full text-xs font-bold py-3 bg-[#16A34A] hover:bg-[#166534] text-white rounded-xl shadow-md transition-all cursor-pointer"
              >
                Finish & Return Home
              </button>
            </div>
          </div>
        </div>
      </div>
    );
  }

  // 3. Post-Payment Dining Experience Feedback Loop (Triggered after bill is settled)
  if (paymentCompleted || isOrderPaid) {
    return (
      <PostDiningFeedbackView
        tenantId={tenantId || resolvedTenantId || 'restaurant'}
        orderId={orderId || order?.orderId || order?.id || 'ORD-CURRENT'}
        restaurantName={restaurantName}
        restaurantImage={restaurantImage}
        googleMapsUrl={(restaurantData as any)?.googleMapsUrl || (restaurantData as any)?.mapsUrl || ''}
        orderDate={placedAtFormatted}
        tableNumber={order?.tableNumber}
        customerName={user?.displayName || (order as any)?.customerName || 'Table Guest'}
        customerId={user?.uid || order?.customerId}
        onSkipReceipt={() => navigate('?view=receipt')}
        onFinishHome={() => navigate('/customer/home')}
      />
    );
  }

  // Fallback for terminal/completed orders where feedback wasn't triggered
  if (isCompleted) {
    return (
      <CustomerReceiptView
        order={order}
        restaurantData={restaurantData}
        tenantId={tenantId}
      />
    );
  }

  return (
    <div className="min-h-screen bg-[#FFFFFF] text-left pb-36 sm:pb-24 pb-[calc(7rem+env(safe-area-inset-bottom,0px))]">
      
      {/* 1. TOP CUSTOMER NAVIGATION */}
      <CustomerHeader />

      <div className="max-w-[1240px] mx-auto px-4 md:px-8 py-5 sm:py-6 space-y-5 sm:space-y-6">
        
        {/* Navigation Breadcrumb & Quick Actions */}
        <div className="flex items-center justify-between gap-2 flex-wrap">
          <div className="flex items-center gap-2">
            <button
              onClick={() => navigate(tenantId ? `/customer/restaurant/${tenantId}/menu` : -1 as any)}
              className="inline-flex items-center space-x-2 text-xs font-bold text-[#6B7280] hover:text-[#16A34A] transition-colors cursor-pointer group py-2 px-2.5 -ml-2 rounded-xl hover:bg-[#F0FDF4]/60 active:scale-95"
            >
              <ArrowLeft className="w-4 h-4 transition-transform group-hover:-translate-x-0.5" />
              <span>Back to Menu</span>
            </button>

            {tenantId && (
              <button
                type="button"
                onClick={() => navigate(`/customer/restaurant/${tenantId}/active-order`)}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 bg-emerald-50 hover:bg-emerald-100 border border-emerald-300 text-emerald-800 text-xs font-bold rounded-xl transition-all active:scale-95 cursor-pointer shadow-2xs"
                title="View all orders for your table visit"
              >
                <span className="w-2 h-2 rounded-full bg-emerald-500 animate-pulse" />
                <span>Dining Session</span>
              </button>
            )}
          </div>

          <span className="hidden sm:block text-xs font-serif italic text-[#16A34A]/80">
            Real-Time Dining Updates
          </span>
        </div>

        {/* 2. RESTAURANT CONTEXT HEADER */}
        <div className="bg-white border border-[#E5E7EB] rounded-2xl p-5 md:p-6 shadow-xs flex flex-col md:flex-row md:items-center justify-between gap-4">
          <div className="flex items-center space-x-4">
            {/* Restaurant Cover / Logo image */}
            {restaurantImage ? (
              <img
                src={restaurantImage}
                alt={restaurantName}
                className="w-14 h-14 md:w-16 md:h-16 rounded-2xl object-cover border border-[#E5E7EB] shadow-xs shrink-0"
              />
            ) : (
              <div className="w-14 h-14 md:w-16 md:h-16 rounded-2xl bg-[#F0FDF4] border border-[#E5E7EB] flex items-center justify-center shrink-0 text-[#16A34A]">
                <Store className="w-7 h-7" />
              </div>
            )}

            <div className="space-y-1">
              <h1 className="text-2xl md:text-3xl font-display font-extrabold text-[#111827] tracking-tight">
                {restaurantName}
              </h1>
              <div className="flex flex-wrap items-center gap-x-3 gap-y-1 text-xs text-[#6B7280]">
                <span className="flex items-center gap-1">
                  <MapPin className="w-3.5 h-3.5 text-[#16A34A]" />
                  <span>{restaurantLocality}</span>
                </span>
                {(order.tableNumber || order.tableId) && (
                  <>
                    <span className="text-[#E5E7EB]">•</span>
                    <span className="font-bold text-[#111827]">
                      {(() => {
                        const raw = String(order.tableNumber || order.tableId?.replace(/^TBL-/i, '') || '');
                        return raw.toLowerCase().includes('walk') ? 'Walk-in' : `Table #${raw}`;
                      })()}
                    </span>
                  </>
                )}
              </div>
            </div>
          </div>

          {/* Status Badge Top Right */}
          <div className="flex items-center space-x-2 shrink-0">
            <span className={`inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded-full text-xs font-extrabold border ${
              isCancelled 
                ? 'bg-rose-50 text-[#A94332] border-rose-200' 
                : activeIndex >= 4 
                  ? 'bg-emerald-50 text-[#2E8B57] border-emerald-200' 
                  : 'bg-[#F0FDF4] text-[#16A34A] border-[#E5E7EB]'
            }`}>
              <span className={`w-2 h-2 rounded-full ${
                isCancelled ? 'bg-[#A94332]' : activeIndex >= 4 ? 'bg-[#2E8B57]' : 'bg-[#16A34A] animate-pulse'
              }`} />
              <span>
                {isCancelled ? 'Cancelled' : activeIndex === 5 ? 'Completed' : activeIndex === 4 ? 'Delivered' : 'In Preparation'}
              </span>
            </span>
          </div>
        </div>

        {/* 3. MAIN TWO-COLUMN DASHBOARD */}
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-8 items-start">
          
          {/* ======================================================== */}
          {/* LEFT COLUMN: ORDER TRACKING TIMELINE & WHILE YOU WAIT   */}
          {/* ======================================================== */}
          <div className="lg:col-span-8 space-y-6">
            
            {/* Card 1: Compact Order Status & Session Card (Replaces the large 6-stage vertical timeline) */}
            <div className="bg-white border border-[#E5E7EB] rounded-2xl p-6 md:p-8 shadow-xs space-y-6">
              
              {/* Header Title & Context */}
              <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 pb-4 border-b border-[#E5E7EB]">
                <div className="space-y-1">
                  <div className="flex items-center gap-2 flex-wrap">
                    <h2 className="text-xl font-display font-extrabold text-[#111827]">
                      {restaurantName}
                    </h2>
                    <span className="text-xs font-bold px-2.5 py-0.5 rounded-full bg-[#F0FDF4] text-[#16A34A] border border-[#E5E7EB]">
                      {(() => {
                        const raw = String(order.tableNumber || order.tableId?.replace(/^TBL-/i, '') || '');
                        return raw.toLowerCase().includes('walk') ? 'Walk-in' : `Table #${raw}`;
                      })()}
                    </span>
                  </div>
                  <div className="flex flex-wrap items-center gap-2 text-xs text-[#6B7280]">
                    <span className="font-mono font-bold text-[#111827]">
                      Order #{orderId}
                    </span>
                    {(session?.sessionId || order?.sessionId) && (
                      <>
                        <span>•</span>
                        <span className="font-mono text-[11px] text-[#6B7280] bg-[#FFFFFF] px-2 py-0.5 rounded-md border border-[#E5E7EB]">
                          Session {session?.sessionId || order?.sessionId}
                        </span>
                      </>
                    )}
                  </div>
                </div>

                {/* Status Badges: Actual persisted order status & payment status */}
                <div className="flex flex-wrap items-center gap-2 self-start sm:self-auto">
                  {(() => {
                    const sm = getStatusMeta(order.status);
                    return (
                      <div className={`inline-flex items-center gap-1.5 px-3 py-1 rounded-full text-xs font-extrabold border ${sm.badgeBg}`}>
                        <span className={`w-2 h-2 rounded-full ${sm.dotBg} ${sm.pulse ? 'animate-ping' : ''}`} />
                        <span>{sm.label}</span>
                      </div>
                    );
                  })()}
                  <div className={`inline-flex items-center gap-1 px-3 py-1 rounded-full text-xs font-bold border ${
                    paymentCompleted || canonicalBill?.paymentStatus === 'paid'
                      ? 'bg-emerald-50 text-emerald-800 border-emerald-200'
                      : 'bg-amber-50 text-amber-800 border-amber-200'
                  }`}>
                    {paymentCompleted || canonicalBill?.paymentStatus === 'paid' ? (
                      <>
                        <Check className="w-3.5 h-3.5 text-emerald-600" />
                        <span>Paid</span>
                      </>
                    ) : (
                      <>
                        <Clock className="w-3.5 h-3.5 text-amber-600" />
                        <span>Payment Pending</span>
                      </>
                    )}
                  </div>
                </div>
              </div>

              {/* Order Meta Strip */}
              <div className="bg-[#FFFFFF] border border-[#E5E7EB] rounded-xl p-3 sm:p-3.5 grid grid-cols-3 gap-2 text-xs">
                <div className="min-w-0">
                  <span className="text-[10px] font-extrabold text-[#6B7280] uppercase tracking-wider block truncate">
                    Order ID
                  </span>
                  <div className="flex items-center space-x-1 mt-0.5 min-w-0">
                    <strong className="font-mono font-bold text-[#111827] text-xs md:text-sm uppercase truncate">
                      {orderId}
                    </strong>
                    <button
                      type="button"
                      onClick={handleCopyOrderId}
                      className="text-[#6B7280] hover:text-[#16A34A] p-1 rounded transition-colors cursor-pointer shrink-0"
                      title="Copy Order ID"
                      aria-label="Copy Order ID"
                    >
                      {hasCopiedOrderId ? (
                        <CheckCheck className="w-3.5 h-3.5 text-[#2E8B57]" />
                      ) : (
                        <Copy className="w-3.5 h-3.5" />
                      )}
                    </button>
                  </div>
                </div>

                <div className="min-w-0">
                  <span className="text-[10px] font-extrabold text-[#6B7280] uppercase tracking-wider block truncate">
                    Placed At
                  </span>
                  <strong className="font-bold text-[#111827] text-xs md:text-sm block mt-0.5 truncate">
                    {placedAtFormatted}
                  </strong>
                </div>

                <div className="min-w-0">
                  <span className="text-[10px] font-extrabold text-[#6B7280] uppercase tracking-wider block truncate">
                    Elapsed
                  </span>
                  <div className="flex items-center space-x-1 text-[#16A34A] font-bold text-xs md:text-sm mt-0.5 truncate">
                    <Clock className="w-3.5 h-3.5 shrink-0" />
                    <span>{elapsedMinutes}m</span>
                  </div>
                </div>
              </div>

              {/* Multi-Segment Visual Progress Tracker */}
              {!isCancelled && (
                <div className="space-y-2 pt-1 pb-1">
                  {/* 5-Segment Connected Progress Track */}
                  <div className="grid grid-cols-5 gap-1.5 sm:gap-2">
                    {trackingSteps.slice(0, 5).map((step, idx) => {
                      const isStepDone = activeIndex > idx;
                      const isStepCurrent = activeIndex === idx;
                      return (
                        <div key={step.key} className="space-y-1">
                          <div 
                            className={`h-2 sm:h-2.5 rounded-full transition-all ${
                              isStepDone 
                                ? 'bg-[#2E8B57]' 
                                : isStepCurrent 
                                ? 'bg-[#16A34A] animate-pulse' 
                                : 'bg-[#E5E7EB]'
                            }`}
                            title={`${step.label}: ${isStepDone ? 'Completed' : isStepCurrent ? 'In Progress' : 'Pending'}`}
                          />
                          <span className={`text-[10px] font-bold block truncate text-center hidden sm:block ${
                            isStepDone ? 'text-[#2E8B57]' : isStepCurrent ? 'text-[#16A34A]' : 'text-[#6B7280]/70'
                          }`}>
                            {step.label}
                          </span>
                        </div>
                      );
                    })}
                  </div>

                  {/* Active Step Indicator Pill for Mobile Viewports */}
                  <div className="flex items-center justify-between text-[11px] text-[#6B7280] sm:hidden pt-0.5">
                    <span className="font-extrabold text-[#16A34A] flex items-center gap-1.5">
                      <span className="w-2 h-2 rounded-full bg-[#16A34A] animate-ping" />
                      <span>Step {Math.min(activeIndex + 1, 5)} of 5: {trackingSteps[Math.min(activeIndex, 4)]?.label}</span>
                    </span>
                    <span className="text-[#6B7280] font-medium font-mono">
                      {elapsedMinutes}m elapsed
                    </span>
                  </div>
                </div>
              )}

              {/* Order Cancelled Alert */}
              {isCancelled ? (
                <div className="p-4 bg-rose-50 border border-rose-200 rounded-2xl flex items-center gap-3 text-[#A94332] text-xs font-semibold">
                  <AlertTriangle className="w-6 h-6 shrink-0" />
                  <span>This order has been cancelled by the restaurant. Please consult your server or manager.</span>
                </div>
              ) : (
                /* Compact Status Card */
                <div className="bg-[#FFFFFF] border border-[#E5E7EB] rounded-xl p-4 flex items-start gap-3.5">
                  {(() => {
                    const sm = getStatusMeta(order.status);
                    const StatusIcon = sm.icon;
                    return (
                      <>
                        <div className={`w-9 h-9 rounded-xl flex items-center justify-center shrink-0 border ${sm.badgeBg}`}>
                          <StatusIcon className="w-5 h-5" />
                        </div>
                        <div className="space-y-0.5 flex-1 min-w-0">
                          <div className="flex items-center justify-between gap-2">
                            <h3 className="text-sm font-extrabold text-[#111827]">
                              Current Status: {sm.label}
                            </h3>
                            <span className="text-xs text-[#6B7280] font-medium flex items-center gap-1">
                              <Clock className="w-3.5 h-3.5 text-[#16A34A]" />
                              <span>{elapsedMinutes} mins elapsed</span>
                            </span>
                          </div>
                          <p className="text-xs text-[#6B7280] leading-relaxed">
                            {sm.desc}
                          </p>
                        </div>
                      </>
                    );
                  })()}
                </div>
              )}

              {/* Itemized Session Order Section */}
              <div className="space-y-3">
                <div className="flex items-center justify-between">
                  <h3 className="text-xs font-extrabold uppercase tracking-wider text-[#6B7280] flex items-center gap-1.5">
                    <Utensils className="w-3.5 h-3.5 text-[#16A34A]" />
                    <span>Itemized Dining Order ({effectiveDisplayOrder.items?.length || 0} items)</span>
                  </h3>
                  {sessionOrders.length > 1 && (
                    <span className="text-[11px] font-bold text-[#16A34A] bg-[#F0FDF4] px-2 py-0.5 rounded-full border border-[#E5E7EB]">
                      {sessionOrders.length} Submissions Consolidated
                    </span>
                  )}
                </div>

                {/* Items list */}
                <div className="space-y-2 border border-[#E5E7EB] rounded-xl p-3 bg-white divide-y divide-[#E5E7EB]/60 max-h-72 overflow-y-auto">
                  {effectiveDisplayOrder.items && effectiveDisplayOrder.items.length > 0 ? (
                    effectiveDisplayOrder.items.map((item: any, idx: number) => {
                      const lookup = menuLookup[item.itemId] || {};
                      const isVegItem = item.isVeg ?? item.veg ?? lookup.isVeg ?? lookup.veg;
                      const qty = Number(item.count || item.quantity || 1);
                      const unitPrice = Number(item.pricePerUnit || item.price || 0);

                      return (
                        <div key={idx} className="flex items-start justify-between py-2 first:pt-0 last:pb-0 gap-2.5 text-xs">
                          <div className="flex items-start space-x-2.5 min-w-0 flex-1">
                            <span className="mt-0.5 shrink-0">
                              <DietaryBadge isVeg={isVegItem} />
                            </span>
                            <div className="min-w-0 flex-1">
                              <p className="font-extrabold text-[#111827] break-words">
                                {item.name || 'Dish'}
                              </p>
                              {item.notes && (
                                <p className="text-[11px] text-[#6B7280] break-words mt-0.5">
                                  Note: {item.notes}
                                </p>
                              )}
                            </div>
                          </div>
                          <div className="flex items-center space-x-2.5 shrink-0 ml-2">
                            <span className="px-2 py-0.5 bg-[#F0FDF4]/60 text-[#111827] font-bold rounded-md text-[11px]">
                              ×{qty}
                            </span>
                            <span className="font-mono font-bold text-[#111827] text-xs min-w-[55px] text-right">
                              {formatPrice(unitPrice * qty)}
                            </span>
                          </div>
                        </div>
                      );
                    })
                  ) : (
                    <p className="text-xs text-[#6B7280] py-2 text-center">No order items recorded</p>
                  )}
                </div>
              </div>

              {/* Consolidated Bill Amount Summary */}
              <div className="bg-[#FFFFFF] border border-[#E5E7EB] rounded-xl p-4 space-y-2.5">
                <div className="flex items-center justify-between text-xs text-[#6B7280]">
                  <span>Session Subtotal</span>
                  <span className="font-mono font-medium">{formatPrice(orderSubtotal)}</span>
                </div>
                {orderDiscount > 0 && (
                  <div className="flex items-center justify-between text-xs text-[#2E8B57]">
                    <span>Discount</span>
                    <span className="font-mono font-medium">-{formatPrice(orderDiscount)}</span>
                  </div>
                )}
                {orderTax > 0 && (
                  <div className="flex items-center justify-between text-xs text-[#6B7280]">
                    <span>Taxes & GST</span>
                    <span className="font-mono font-medium">{formatPrice(orderTax)}</span>
                  </div>
                )}
                {orderServiceCharge > 0 && (
                  <div className="flex items-center justify-between text-xs text-[#6B7280]">
                    <span>Service Charge</span>
                    <span className="font-mono font-medium">{formatPrice(orderServiceCharge)}</span>
                  </div>
                )}
                {orderTip > 0 && (
                  <div className="flex items-center justify-between text-xs text-[#6B7280]">
                    <span>Staff Tip</span>
                    <span className="font-mono font-medium">{formatCurrency(orderTip / 100)}</span>
                  </div>
                )}
                <div className="flex items-center justify-between pt-2.5 border-t border-[#E5E7EB]">
                  <div>
                    <span className="text-[10px] font-extrabold uppercase tracking-wider text-[#6B7280] block">
                      Consolidated Bill Total
                    </span>
                    <div className="flex items-center gap-2 mt-0.5">
                      <span className="text-lg md:text-xl font-extrabold text-[#111827]">
                        {formatPrice(orderTotal)}
                      </span>
                    </div>
                  </div>
                  <span className={`text-xs font-extrabold px-3 py-1 rounded-full border ${
                    paymentCompleted || canonicalBill?.paymentStatus === 'paid'
                      ? 'bg-emerald-50 text-emerald-800 border-emerald-200'
                      : 'bg-amber-50 text-amber-800 border-amber-200'
                  }`}>
                    {paymentCompleted || canonicalBill?.paymentStatus === 'paid' ? '✓ Paid in Full' : 'Payment Due'}
                  </span>
                </div>
              </div>

            </div>

            {/* Card 2: Contextual "While You Wait" Card */}
            <div className="bg-white border border-[#E5E7EB] rounded-2xl p-6 shadow-xs space-y-4">
              <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
                <div className="space-y-1">
                  <div className="flex items-center space-x-2">
                    <Sparkles className="w-4 h-4 text-[#16A34A]" />
                    <h3 className="text-sm md:text-base font-extrabold text-[#111827]">
                      {activeIndex >= 5 ? 'Enjoyed your meal?' : 'While you wait...'}
                    </h3>
                  </div>
                  <p className="text-xs text-[#6B7280] leading-relaxed max-w-md">
                    {activeIndex >= 5 
                      ? `Thank you for dining at ${restaurantName}. We hope to serve you again soon!`
                      : `Explore more dishes, connect to free Wi-Fi, or play a game while your food is prepared at ${restaurantName}.`
                    }
                  </p>
                </div>

                <div className="flex flex-wrap items-center gap-2 shrink-0">
                  <button
                    onClick={() => navigate(`/customer/restaurant/${tenantId}/active-order`)}
                    className="inline-flex items-center justify-center space-x-1.5 px-4 py-2.5 bg-emerald-50 hover:bg-emerald-100 border border-emerald-300 text-emerald-800 font-bold text-xs rounded-xl transition-all cursor-pointer"
                  >
                    <span className="w-2 h-2 rounded-full bg-emerald-500 animate-pulse" />
                    <span>Active Dining Session</span>
                  </button>
                  <button
                    onClick={() => navigate(`/customer/restaurant/${tenantId}/menu`)}
                    className="inline-flex items-center justify-center space-x-1.5 px-4 py-2.5 bg-[#F0FDF4] hover:bg-[#E5E7EB] text-[#16A34A] hover:text-[#A94332] font-bold text-xs rounded-xl transition-all cursor-pointer"
                  >
                    <span>Order More Food</span>
                    <ArrowRight className="w-4 h-4" />
                  </button>
                </div>
              </div>

              <div className="pt-3 border-t border-[#F3F4F6] flex flex-wrap items-center justify-between gap-2">
                <span className="text-[11px] font-extrabold text-[#6B7280] uppercase tracking-wide">
                  Table Lounge &amp; Play Zone
                </span>
                <TablePerksStrip
                  tenantId={resolvedTenantId || tenantId}
                  perks={resolveDinerPerks(restaurantData)}
                  restaurantName={restaurantName}
                  tableNumber={String(order?.tableNumber || '')}
                  activeOrderStatus={order?.status || null}
                  compact
                />
              </div>
            </div>

          </div>

          {/* ======================================================== */}
          {/* RIGHT COLUMN: STICKY ORDER SUMMARY & SERVICE ASSISTANCE  */}
          {/* ======================================================== */}
          <div className="lg:col-span-4 space-y-6 lg:sticky lg:top-20">
            
            {/* Card 1: Order Summary */}
            <div className="bg-white border border-[#E5E7EB] rounded-2xl p-6 shadow-sm space-y-5">
              
              <div className="flex items-center space-x-2 pb-3 border-b border-[#E5E7EB]">
                <FileText className="w-4 h-4 text-[#16A34A]" />
                <h2 className="text-sm font-extrabold uppercase tracking-wider text-[#111827]">
                  Order Summary
                </h2>
              </div>

              {/* Items List */}
              <div className="space-y-3 divide-y divide-[#E5E7EB]/60 max-h-64 overflow-y-auto pr-1">
                {effectiveDisplayOrder.items && effectiveDisplayOrder.items.length > 0 ? (
                  effectiveDisplayOrder.items.map((item: any, idx: number) => {
                    const lookup = menuLookup[item.itemId] || {};
                    const thumb = item.image || item.imageUrl || lookup.imageUrl || lookup.image;
                    const isVegItem = item.isVeg ?? item.veg ?? lookup.isVeg ?? lookup.veg;
                    const qty = Number(item.count || item.quantity || 1);
                    const unitPrice = Number(item.pricePerUnit || item.price || 0);

                    return (
                      <div key={idx} className="flex items-center justify-between pt-3 first:pt-0 gap-3">
                        <div className="flex items-center space-x-2.5 min-w-0">
                          <ItemThumbnail src={thumb} alt={item.name || 'Dish'} />
                          <div className="min-w-0 space-y-0.5">
                            <div className="flex items-center space-x-1.5">
                              <DietaryBadge isVeg={isVegItem} />
                              <h4 className="text-xs font-bold text-[#111827] truncate">
                                {item.name || item.itemName || 'Dish'}
                              </h4>
                            </div>
                            <span className="text-[11px] font-semibold text-[#6B7280] block">
                              Qty: ×{qty}
                            </span>
                            {item.notes && (
                              <span className="text-[10px] text-[#16A34A] font-medium block truncate max-w-[150px]">
                                "{item.notes}"
                              </span>
                            )}
                          </div>
                        </div>

                        <span className="text-xs font-extrabold text-[#111827] shrink-0 font-mono">
                          {formatPrice(unitPrice * qty)}
                        </span>
                      </div>
                    );
                  })
                ) : (
                  <div className="py-4 text-center text-xs text-[#6B7280]">
                    No items recorded for this order.
                  </div>
                )}
              </div>

              {/* Price Calculations Breakdown (from historical order snapshot) */}
              <div className="bg-[#FFFFFF] border border-[#E5E7EB] p-4 rounded-xl text-xs text-[#6B7280] space-y-2">
                <div className="flex justify-between">
                  <span>Subtotal</span>
                  <span className="font-bold text-[#111827]">{formatPrice(orderSubtotal)}</span>
                </div>

                {orderDiscount > 0 && (
                  <div className="flex justify-between text-[#2E8B57] font-semibold">
                    <span className="flex items-center gap-1.5">
                      <span>Discount</span>
                      {(order.couponCode || order.discountLabel) && (
                        <span className="text-[10px] uppercase font-bold px-1.5 py-0.5 rounded bg-emerald-100 text-emerald-800">
                          {order.couponCode || order.discountLabel}
                        </span>
                      )}
                    </span>
                    <span>-{formatPrice(orderDiscount)}</span>
                  </div>
                )}

                {orderTax > 0 && (
                  <div className="flex justify-between">
                    <span>VAT / Tax</span>
                    <span className="font-bold text-[#111827]">{formatPrice(orderTax)}</span>
                  </div>
                )}

                {orderServiceCharge > 0 && (
                  <div className="flex justify-between">
                    <span>Service Fee</span>
                    <span className="font-bold text-[#111827]">{formatPrice(orderServiceCharge)}</span>
                  </div>
                )}

                {orderTip > 0 && (
                  <div className="flex justify-between text-[#16A34A] font-semibold">
                    <span>Staff Tip</span>
                    <span>{formatCurrency(orderTip / 100)}</span>
                  </div>
                )}

                <div className="border-t border-[#E5E7EB] pt-2.5 flex justify-between items-baseline">
                  <span className="text-xs font-extrabold uppercase tracking-wider text-[#111827]">
                    Grand Total
                  </span>
                  <span className="text-2xl font-black text-[#16A34A]">
                    {formatPrice(orderTotal)}
                  </span>
                </div>
              </div>

              {/* Estimated Prep Time Banner */}
              <div className="bg-emerald-50 border border-emerald-200 rounded-xl p-3 flex items-center space-x-2.5 text-xs text-[#2E8B57]">
                <Clock className="w-4 h-4 shrink-0" />
                <div>
                  <span className="font-bold block">Estimated Prep Time: {estimatedTimeText}</span>
                  <span className="text-[10.5px] text-[#2E8B57]/80">Freshly prepared to order by the kitchen</span>
                </div>
              </div>

              {/* Invoicing / Canonical Bill Section */}
              <div className="pt-1 space-y-3">
                {order.paymentStatus === 'paid' ? (
                  <div className="space-y-2">
                    <div className="w-full py-3 bg-emerald-50 border border-emerald-200 rounded-xl text-center text-xs font-bold text-[#2E8B57] flex items-center justify-center gap-1.5">
                      <CheckCircle2 className="w-4 h-4" />
                      <span>Invoice Settled Successfully</span>
                    </div>
                    <button
                      type="button"
                      onClick={() => navigate(`?view=receipt`)}
                      className="w-full py-2.5 bg-white hover:bg-[#FFFFFF] border border-[#E5E7EB] text-[#111827] rounded-xl text-xs font-bold transition-all flex items-center justify-center gap-1.5 shadow-2xs cursor-pointer"
                    >
                      <Receipt className="w-3.5 h-3.5 text-[#16A34A]" />
                      <span>View Official Tax Receipt</span>
                    </button>
                  </div>
                ) : (
                  <>
                    {/* Prompt to mark dining completed when food has been served */}
                    {(order.status === 'SERVED' || order.status === 'DELIVERED') && (
                      <div className="bg-[#FFFFFF] border border-[#16A34A]/30 rounded-xl p-3.5 space-y-2 text-left">
                        <div className="flex items-center gap-2 text-xs font-bold text-[#111827]">
                          <Sparkles className="w-4 h-4 text-[#16A34A]" />
                          <span>Finished your meal?</span>
                        </div>
                        <p className="text-[11px] text-[#6B7280]">
                          Click below to wrap up your dining experience and generate your final bill.
                        </p>
                        <button
                          type="button"
                          disabled={isMarkingDiningCompleted}
                          onClick={handleCompleteDining}
                          className="w-full min-h-[44px] py-2.5 bg-[#16A34A] hover:bg-[#166534] active:scale-98 text-white rounded-xl text-xs font-bold transition-all shadow-xs flex items-center justify-center gap-1.5 cursor-pointer disabled:opacity-50"
                        >
                          <Utensils className="w-3.5 h-3.5" />
                          <span>{isMarkingDiningCompleted ? 'Finalizing Bill...' : 'Done Eating — Get Bill'}</span>
                        </button>
                      </div>
                    )}

                    {/* Canonical Authoritative Bill Card */}
                    {canonicalBill ? (
                      <div className="bg-white border-2 border-[#16A34A]/30 rounded-xl p-4 space-y-3 text-left shadow-xs">
                        <div className="flex items-start justify-between">
                          <div className="flex items-center space-x-2.5">
                            <div className="w-8 h-8 rounded-xl bg-[#F0FDF4] flex items-center justify-center text-[#16A34A] shrink-0">
                              <Receipt className="w-4 h-4" />
                            </div>
                            <div>
                              <h4 className="text-xs font-bold text-[#111827]">Canonical Bill Ready</h4>
                              <p className="text-[10.5px] text-[#6B7280] font-mono">#{canonicalBill.billId}</p>
                            </div>
                          </div>
                          <span className="px-2 py-0.5 rounded-full text-[10px] font-extrabold bg-amber-100 text-amber-800 border border-amber-300">
                            {canonicalBill.paymentStatus.toUpperCase()}
                          </span>
                        </div>
                        <button
                          type="button"
                          onClick={handleOpenCanonicalBill}
                          className="w-full min-h-[44px] bg-[#16A34A] hover:bg-[#166534] active:scale-98 text-white font-extrabold py-3 px-4 rounded-xl text-xs shadow-md shadow-[#16A34A]/25 transition-all flex items-center justify-center gap-2 cursor-pointer"
                        >
                          <DollarSign className="w-4 h-4" />
                          <span>View & Settle Bill</span>
                        </button>
                      </div>
                    ) : activeBillRequest ? (
                      isRequestPending(activeBillRequest.status) ? (
                        <div className="bg-amber-50/90 border border-amber-200 rounded-xl p-4 space-y-3 text-left">
                          <div className="flex items-start justify-between">
                            <div className="flex items-center space-x-2.5">
                              <div className="w-8 h-8 rounded-xl bg-amber-100 flex items-center justify-center text-amber-700 shrink-0">
                                <Receipt className="w-4 h-4" />
                              </div>
                              <div>
                                <h4 className="text-xs font-bold text-amber-950">Bill Request — Pending</h4>
                                <p className="text-[11px] text-amber-700">Staff has been notified and is preparing your bill.</p>
                              </div>
                            </div>
                            <span className="px-2 py-0.5 rounded-full text-[10px] font-extrabold bg-amber-100 text-amber-800 border border-amber-300 shrink-0">
                              Pending
                            </span>
                          </div>
                          <div className="flex items-center justify-between pt-2 border-t border-amber-200/60">
                            <span className="text-[10.5px] text-amber-700">Need to cancel?</span>
                            <button
                              type="button"
                              onClick={() => setCancelDialogRequest(activeBillRequest)}
                              className="min-h-[36px] px-3.5 py-1.5 bg-white hover:bg-amber-100/60 active:scale-95 text-amber-900 border border-amber-300 rounded-lg text-xs font-bold transition-all shadow-2xs cursor-pointer"
                            >
                              Cancel Request
                            </button>
                          </div>
                          <button
                            type="button"
                            onClick={handleOpenCanonicalBill}
                            className="w-full min-h-[44px] bg-[#16A34A] hover:bg-[#166534] active:scale-98 text-white font-extrabold py-2.5 px-4 rounded-xl text-xs shadow-xs transition-all flex items-center justify-center gap-2 cursor-pointer"
                          >
                            <DollarSign className="w-3.5 h-3.5" />
                            <span>Open Bill & Settle</span>
                          </button>
                        </div>
                      ) : (
                        <div className="bg-blue-50/90 border border-blue-200 rounded-xl p-4 space-y-3 text-left">
                          <div className="flex items-start justify-between">
                            <div className="flex items-center space-x-2.5">
                              <div className="w-8 h-8 rounded-xl bg-blue-100 flex items-center justify-center text-blue-700 shrink-0">
                                <Receipt className="w-4 h-4" />
                              </div>
                              <div>
                                <h4 className="text-xs font-bold text-blue-950">Staff is Preparing Your Bill</h4>
                                <p className="text-[11px] text-blue-700">Your server has acknowledged the request.</p>
                              </div>
                            </div>
                            <span className="px-2 py-0.5 rounded-full text-[10px] font-extrabold bg-blue-100 text-blue-800 border border-blue-300 shrink-0">
                              Acknowledged
                            </span>
                          </div>
                          <button
                            type="button"
                            onClick={handleOpenCanonicalBill}
                            className="w-full min-h-[44px] bg-[#16A34A] hover:bg-[#166534] active:scale-98 text-white font-extrabold py-3 px-4 rounded-xl text-xs shadow-md shadow-[#16A34A]/25 transition-all flex items-center justify-center gap-2 cursor-pointer"
                          >
                            <DollarSign className="w-4 h-4" />
                            <span>View & Settle Bill</span>
                          </button>
                        </div>
                      )
                    ) : (
                      <button
                        type="button"
                        disabled={isSubmittingRequest}
                        onClick={handleRequestBill}
                        className="w-full min-h-[44px] bg-white hover:bg-[#F0FDF4] active:scale-98 border-2 border-[#16A34A] text-[#16A34A] hover:text-[#A94332] font-extrabold py-3.5 px-4 rounded-xl text-xs transition-all shadow-xs flex items-center justify-center gap-2 cursor-pointer disabled:opacity-50"
                      >
                        <Receipt className="w-4 h-4" />
                        <span>{isSubmittingRequest ? 'Requesting Bill...' : 'Request Bill & Pay'}</span>
                      </button>
                    )}
                  </>
                )}
              </div>

            </div>

            {/* Card 2: Service Assistance */}
            <div className="bg-white border border-[#E5E7EB] rounded-2xl p-6 shadow-sm space-y-4">
              <div className="flex items-center justify-between pb-3 border-b border-[#E5E7EB]">
                <div className="flex items-center space-x-2">
                  <LifeBuoy className="w-4 h-4 text-[#16A34A]" />
                  <h3 className="text-xs font-extrabold uppercase tracking-wider text-[#111827]">
                    Service Assistance
                  </h3>
                </div>
                <button
                  onClick={() => setIsRequestAlertOpen(true)}
                  className="inline-flex items-center space-x-1 text-xs font-bold text-[#16A34A] hover:underline cursor-pointer"
                >
                  <Plus className="w-3.5 h-3.5" />
                  <span>+ New Request</span>
                </button>
              </div>

              <p className="text-xs text-[#6B7280] leading-relaxed">
                Need extra water, plates, or a server? Our staff is here to help.
              </p>

              {/* Table requests status stream */}
              {activeServiceRequests.length === 0 ? (
                <div className="bg-[#FFFFFF] border border-[#E5E7EB] rounded-xl p-3 text-center text-[11px] font-semibold text-[#6B7280]">
                  No active assistance requests.
                </div>
              ) : (
                <div className="space-y-2 max-h-48 overflow-y-auto pr-1">
                  {activeServiceRequests.map((req) => (
                    <div key={req.id} className="bg-[#FFFFFF] p-2.5 border border-[#E5E7EB] rounded-xl flex justify-between items-center text-xs">
                      <div className="space-y-0.5">
                        <span className="font-bold text-[#111827] block">{req.requestType}</span>
                        <span className="text-[9.5px] text-[#6B7280] block">
                          {formatOrderTime(req.createdAt)}
                        </span>
                      </div>
                      <div className="flex items-center space-x-2">
                        <span className={`px-2 py-0.5 rounded-full text-[10px] font-bold ${
                          req.status === 'Completed' 
                            ? 'bg-emerald-50 text-[#2E8B57] border border-emerald-200' 
                            : req.status === 'Accepted' || req.status === 'Acknowledged'
                            ? 'bg-blue-50 text-blue-700 border border-blue-200'
                            : 'bg-amber-50 text-amber-700 border border-amber-200'
                        }`}>
                          {req.status}
                        </span>
                        {isRequestPending(req.status) && (
                          <button
                            type="button"
                            onClick={() => setCancelDialogRequest(req)}
                            className="text-[10.5px] font-bold text-rose-600 hover:text-rose-700 hover:underline px-1 py-0.5 cursor-pointer"
                          >
                            Cancel
                          </button>
                        )}
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </div>

          </div>

        </div>

        {/* 4. BOTTOM TRUST STRIP */}
        <div className="border-t border-[#E5E7EB] pt-8 mt-12 grid grid-cols-1 sm:grid-cols-3 gap-6 text-center">
          <div className="flex items-center justify-center gap-2.5 text-xs text-[#6B7280] font-semibold">
            <Sparkles className="w-4 h-4 text-[#16A34A]" />
            <span>Freshly Prepared to Order</span>
          </div>
          <div className="flex items-center justify-center gap-2.5 text-xs text-[#6B7280] font-semibold">
            <ShieldCheck className="w-4 h-4 text-[#2E8B57]" />
            <span>Secure & Contactless Ordering</span>
          </div>
          <div className="flex items-center justify-center gap-2.5 text-xs text-[#6B7280] font-semibold">
            <Heart className="w-4 h-4 text-[#16A34A]" />
            <span>Support Local Dining</span>
          </div>
        </div>

      </div>

      {/* 5. NEW ASSISTANCE ALERT SELECTOR MODAL */}
      {isRequestAlertOpen && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/40 backdrop-blur-xs p-4">
          <div className="bg-white border border-[#E5E7EB] rounded-3xl p-6 max-w-md w-full shadow-xl space-y-4 text-left">
            <div className="flex items-center justify-between pb-2 border-b border-[#E5E7EB]">
              <div className="flex items-center space-x-2">
                <Bell className="w-4 h-4 text-[#16A34A]" />
                <h3 className="text-base font-extrabold text-[#111827]">Request Service Staff</h3>
              </div>
              <button
                onClick={() => setIsRequestAlertOpen(false)}
                className="text-[#6B7280] hover:text-[#111827] font-bold text-xs p-1"
              >
                ✕
              </button>
            </div>

            <p className="text-xs text-[#6B7280] leading-relaxed">
              Select an alert below. A notification will route to the server commands desk.
            </p>

            <div className="grid grid-cols-2 gap-2.5 pt-1 max-h-[60vh] overflow-y-auto pr-1">
              {[
                { label: 'Water', desc: 'Fresh drinking water' },
                { label: 'Extra Plates', desc: 'Clean dining plates' },
                { label: 'Cutlery', desc: 'Forks, spoons & knives' },
                { label: 'Tissues', desc: 'Paper napkins' },
                { label: 'Condiments', desc: 'Salt, pepper, sauces' },
                { label: 'Call Waiter', desc: 'Staff assistance' },
                { label: 'Request Bill', desc: 'Prepare final check', isBill: true },
                { label: 'Table Cleaning', desc: 'Wipe & sanitize table' },
                { label: 'Change Table', desc: 'Request seat change' },
                { label: 'Other Assistance', desc: 'Special requests' }
              ].map(opt => (
                <button
                  key={opt.label}
                  disabled={isSubmittingRequest}
                  onClick={() => {
                    if (opt.isBill) {
                      setIsRequestAlertOpen(false);
                      handleRequestBill();
                    } else {
                      handleCallWaiter(opt.label);
                    }
                  }}
                  className="p-3 min-h-[54px] bg-[#FFFFFF] hover:bg-[#F0FDF4] active:scale-95 border border-[#E5E7EB] hover:border-[#16A34A]/50 rounded-xl flex flex-col items-center justify-center text-center gap-1.5 transition-all cursor-pointer group"
                >
                  <span className="font-bold text-xs text-[#111827] group-hover:text-[#16A34A]">
                    {opt.label}
                  </span>
                  <span className="text-[10px] text-[#6B7280]">
                    {opt.desc}
                  </span>
                </button>
              ))}
            </div>
          </div>
        </div>
      )}

      {/* 6. CANONICAL AUTHORITATIVE BILL & PAYMENT MODAL */}
      {isCanonicalBillModalOpen && (order?.tenantId || resolvedTenantId || tenantId) && (
        <CanonicalBillModal
          isOpen={isCanonicalBillModalOpen}
          onClose={() => setIsCanonicalBillModalOpen(false)}
          tenantId={order?.tenantId || resolvedTenantId || tenantId}
          orderId={orderId || order?.orderId}
          initialBill={canonicalBill}
          mode="customer"
          restaurantName={restaurantName}
          restaurantLogo={restaurantImage}
          onPaymentSettled={(settledBill) => {
            setCanonicalBill(settledBill);
            setPaymentCompleted(true);
          }}
          onOpenReceipt={() => {
            setIsCanonicalBillModalOpen(false);
            navigate(`?view=receipt`);
          }}
        />
      )}

      {/* 7. CANCEL REQUEST CONFIRMATION MODAL */}
      {cancelDialogRequest && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/40 backdrop-blur-xs p-4">
          <div className="bg-white border border-[#E5E7EB] rounded-3xl p-6 max-w-sm w-full shadow-2xl space-y-4 text-left">
            <div className="flex items-start space-x-3.5">
              <div className="w-10 h-10 rounded-2xl bg-amber-50 border border-amber-200 flex items-center justify-center text-amber-700 shrink-0">
                <AlertTriangle className="w-5 h-5" />
              </div>
              <div className="space-y-1">
                <h3 className="text-sm font-extrabold text-[#111827]">
                  {cancelDialogRequest.requestType === 'Bill Request' ? 'Cancel bill request?' : 'Cancel service request?'}
                </h3>
                <p className="text-xs text-[#6B7280] leading-relaxed">
                  {cancelDialogRequest.requestType === 'Bill Request'
                    ? 'Are you sure you want to cancel your bill request? You can request it again later.'
                    : `Are you sure you want to cancel your request for "${cancelDialogRequest.requestType}"?`}
                </p>
              </div>
            </div>

            <div className="flex items-center justify-end space-x-2 pt-3 border-t border-[#E5E7EB]">
              <button
                type="button"
                disabled={isCancellingRequest}
                onClick={() => setCancelDialogRequest(null)}
                className="px-4 py-2 text-xs font-bold text-[#6B7280] hover:bg-[#F0FDF4] rounded-xl transition-all cursor-pointer"
              >
                Keep Request
              </button>
              <button
                type="button"
                disabled={isCancellingRequest}
                onClick={handleConfirmCancelRequest}
                className="px-4 py-2 text-xs font-extrabold text-white bg-rose-600 hover:bg-rose-700 rounded-xl transition-all shadow-sm cursor-pointer disabled:opacity-50"
              >
                {isCancellingRequest ? 'Cancelling...' : 'Cancel Request'}
              </button>
            </div>
          </div>
        </div>
      )}

    </div>
  );
};

export const OrderTrackingWrapper: React.FC = () => {
  const [searchParams] = useSearchParams();
  const navigate = useNavigate();
  const isReceiptRequested = searchParams.get('view') === 'receipt';

  return (
    <ErrorBoundary
      fallbackTitle={isReceiptRequested ? "Unable to load your receipt" : "Unable to load order tracking"}
      fallbackSubtitle={
        isReceiptRequested
          ? "An unexpected issue occurred while rendering your receipt. Please return to your orders or try again."
          : "An unexpected issue occurred while rendering your live order tracking. Please check back shortly."
      }
      onReset={() => navigate('/customer/orders')}
    >
      <OrderTracking />
    </ErrorBoundary>
  );
};

export default OrderTrackingWrapper;
