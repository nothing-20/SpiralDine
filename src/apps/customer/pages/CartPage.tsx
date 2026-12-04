import React, { useState, useEffect, useMemo } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { useCart } from '../../../context/CartContext';
import { useAuth } from '../../../context/AuthContext';
import { useCurrency } from '../../../context/CurrencyContext';
import { doc, getDoc, setDoc, collection, getDocs, onSnapshot, query, where } from 'firebase/firestore';
import { db, auth } from '../../../config/firebase';
import { generateUniqueOrderId, isOrderActive } from '../../../shared/utils/orderUtils';
import { getMenuItemPath } from '../../../shared/firebase/collections';
import TableSelectionModal, { ITableData } from '../components/TableSelectionModal';
import { 
  getActiveDiningSession, 
  saveActiveDiningSession, 
  generateSessionId, 
  syncDiningSessionToFirestore 
} from '../../../shared/utils/diningSession';
import { tableService } from '../../../shared/services/tableService';
import { orderService } from '../../../shared/services/orderService';
import { kotService } from '../../../shared/services/kotService';
import { 
  ShoppingBag, Trash2, ArrowLeft, ArrowRight, Minus, Plus, 
  Tag, Check, Sparkles, ShieldCheck, Utensils, Heart, 
  MapPin, Store, AlertCircle, RefreshCw, FileText, CheckCircle2,
  Lock,
  Award
} from 'lucide-react';
import toast from 'react-hot-toast';
import { IPromotion } from '../../../shared/domain/promotions/types';
import { promotionService, validateCoupon, isPromotionActive } from '../../../shared/services/promotionEngine';
import { clientSpecialBenefitsService } from '../../../shared/services/clientSpecialBenefitsService';


// Safe Food Thumbnail with Graceful Fallback
const CartItemThumbnail: React.FC<{ src?: string; alt: string }> = ({ src, alt }) => {
  const [hasError, setHasError] = useState(false);

  if (!src || hasError) {
    return (
      <div className="w-[72px] h-[72px] sm:w-[85px] sm:h-[85px] md:w-[115px] md:h-[95px] rounded-xl bg-[#F0FDF4] border border-[#E5E7EB] flex flex-col items-center justify-center shrink-0 text-[#16A34A]/70">
        <Utensils className="w-5 h-5 sm:w-6 sm:h-6 text-[#16A34A]" />
      </div>
    );
  }

  return (
    <img
      src={src}
      alt={alt}
      onError={() => setHasError(true)}
      className="w-[72px] h-[72px] sm:w-[85px] sm:h-[85px] md:w-[115px] md:h-[95px] rounded-xl object-cover shrink-0 border border-[#E5E7EB] shadow-xs"
    />
  );
};

// Safe Dietary Badge
const DietaryBadge: React.FC<{ isVeg?: boolean }> = ({ isVeg }) => {
  if (isVeg === undefined) return null;
  return isVeg ? (
    <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[10px] font-bold bg-emerald-50 text-[#2E8B57] border border-emerald-200">
      <span className="w-1.5 h-1.5 rounded-full bg-[#2E8B57]" />
      <span>Veg</span>
    </span>
  ) : (
    <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[10px] font-bold bg-rose-50 text-[#A94332] border border-rose-200">
      <span className="w-1.5 h-1.5 rounded-full bg-[#A94332]" />
      <span>Non-Veg</span>
    </span>
  );
};

export const CartPage: React.FC = () => {
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const { user, ensureGuestAuth } = useAuth();
  const { currency, currencySymbol, formatPrice, formatCurrency } = useCurrency();

  useEffect(() => {
    ensureGuestAuth().catch(err => {
      console.warn('[CartPage] Background guest auth init warning:', err);
    });
  }, []);
  
  const { 
    cartItems, 
    updateQuantity, 
    removeItem, 
    clearCart,
    cartSubtotal 
  } = useCart();

  // Optional Seat Number tags per cart item (for Seat-wise Split Bill)
  const [seatMap, setSeatMap] = useState<Record<string, number>>({});

  // Restaurant, Table, and Session context
  const [activeTenantId, setActiveTenantId] = useState<string>('');
  const [restaurantName, setRestaurantName] = useState<string>('');
  const [restaurantData, setRestaurantData] = useState<any>(null);
  const [tableNumber, setTableNumber] = useState<string>('');
  const [session, setSession] = useState<any>(null);
  const [menuLookup, setMenuLookup] = useState<Record<string, any>>({});
  
  // Page UI states
  const [isLoading, setIsLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [showClearConfirm, setShowClearConfirm] = useState(false);
  const [isPlacingOrder, setIsPlacingOrder] = useState(false);

  // Coupon & Promotions states
  const [couponCode, setCouponCode] = useState('');
  const [appliedCouponCode, setAppliedCouponCode] = useState('');
  const [appliedPromotion, setAppliedPromotion] = useState<IPromotion | null>(null);
  const [couponDiscountVal, setCouponDiscountVal] = useState(0);
  const [couponError, setCouponError] = useState('');
  const [availableCoupons, setAvailableCoupons] = useState<IPromotion[]>([]);
  const [isApplyingCoupon, setIsApplyingCoupon] = useState(false);
  const [specialInstructions, setSpecialInstructions] = useState('');
  const [savedAllergens, setSavedAllergens] = useState<string[]>([]);
  const [savedProfilePhone, setSavedProfilePhone] = useState<string>('');
  const [waiterTip, setWaiterTip] = useState<number>(0);

  // Special Benefits membership state
  const [specialBenefit, setSpecialBenefit] = useState<{
    eligible: boolean;
    benefitId?: string;
    discountPercentage?: number;
    discountAmount?: number;
    label?: string;
  } | null>(null);
  const [, setIsLoadingBenefit] = useState(false);

  // Table selection modal state for Dine-In ordering
  const [isChangeTableOpen, setIsChangeTableOpen] = useState(false);

  const handleTableChange = (table: ITableData) => {
    const tNum = String(table.tableNumber || table.number || '').replace(/^TBL-/i, '');
    const tId = table.tableId || table.id;
    const prevTable = tableNumber || session?.tableNumber || session?.tableId;

    if (prevTable && prevTable !== tNum && prevTable !== tId && activeTenantId) {
      tableService.releaseTableBrowsing(activeTenantId, prevTable, {
        customerId: user?.uid,
        customerName: user?.displayName || undefined
      }).catch(err => console.warn('Failed to release previous table browsing:', err));
    }

    const newSession = {
      restaurantId: activeTenantId,
      tenantId: activeTenantId,
      branchId: table.branchId || 'main',
      tableId: tId,
      tableNumber: tNum,
      tableName: table.tableName || `Table ${tNum}`,
      orderSource: 'app',
      isLocked: false,
      startedAt: new Date().toISOString()
    };
    setSession(newSession);
    setTableNumber(tNum);
    sessionStorage.setItem('restaurantos_dining_session', JSON.stringify(newSession));
    localStorage.setItem('restaurantos_dining_session', JSON.stringify(newSession));
    setIsChangeTableOpen(false);
    toast.success(`Table updated to Table ${tNum}`);
  };

  // 1. Initial Tenant, Table & Session Resolution
  useEffect(() => {
    let currentTenant = '';
    let currentTable = '';

    // Check dining session from sessionStorage / localStorage
    const savedSessionStr = sessionStorage.getItem('restaurantos_dining_session') || localStorage.getItem('restaurantos_dining_session');
    if (savedSessionStr) {
      try {
        const parsedSession = JSON.parse(savedSessionStr);
        if (parsedSession) {
          setSession(parsedSession);
          if (parsedSession.restaurantId) {
            currentTenant = parsedSession.restaurantId;
          }
          if (parsedSession.tableId) {
            currentTable = String(parsedSession.tableId).replace('TBL-', '');
            setTableNumber(currentTable);
          }
        }
      } catch (e) {
        console.error('[CartPage] Failed to parse dining session', e);
      }
    }

    // Check table query param (?table=12 or ?tableId=TBL-12 or ?t=12)
    const tableParam = searchParams.get('table') || searchParams.get('tableId') || searchParams.get('t');
    if (tableParam) {
      currentTable = tableParam.replace('TBL-', '');
      setTableNumber(currentTable);
    }

    // Check tenant from cart storage
    const storedCartTenant = localStorage.getItem('restaurantos_cart_tenantId');
    if (storedCartTenant) {
      currentTenant = storedCartTenant;
    } else if (!currentTenant) {
      const urlTenant = searchParams.get('tenantId') || searchParams.get('r');
      if (urlTenant) currentTenant = urlTenant;
    }

    if (!currentTenant) {
      setActiveTenantId('');
      setIsLoading(false);
      return;
    }
    setActiveTenantId(currentTenant);

    // Subscribe in real time to Restaurant Details & Menu items for thumbnail/availability enrichment
    setIsLoading(true);
    setLoadError(null);

    const handleTenantData = (tData: Record<string, any>) => {
      setRestaurantData(tData);
      const name = tData.restaurantName || tData.name || tData.title || 'Restaurant';
      setRestaurantName(name);
    };

    let unsubRestaurantFallback: (() => void) | null = null;
    const unsubTenant = onSnapshot(
      doc(db, 'tenants', currentTenant),
      (tenantSnap) => {
        if (tenantSnap.exists()) {
          handleTenantData(tenantSnap.data());
          setIsLoading(false);
        } else if (!unsubRestaurantFallback) {
          unsubRestaurantFallback = onSnapshot(
            doc(db, 'restaurants', currentTenant),
            (restSnap) => {
              if (restSnap.exists()) {
                handleTenantData(restSnap.data());
              }
              setIsLoading(false);
            },
            () => setIsLoading(false)
          );
        }
      },
      (err) => {
        console.error('[CartPage] Failed to load tenant information:', err);
        setLoadError('Unable to load restaurant information. Please try again.');
        setIsLoading(false);
      }
    );

    const unsubMenu = onSnapshot(
      collection(db, getMenuItemPath(currentTenant)),
      (itemsSnap) => {
        const lookup: Record<string, any> = {};
        itemsSnap.forEach((d) => {
          lookup[d.id] = d.data();
        });
        setMenuLookup(lookup);
      },
      (menuErr) => {
        console.warn('[CartPage] Live menu enrichment unavailable:', menuErr);
      }
    );

    return () => {
      unsubTenant();
      if (unsubRestaurantFallback) unsubRestaurantFallback();
      unsubMenu();
    };
  }, [searchParams]);

  // Subscribe to customer saved allergens & profile phone in real time
  useEffect(() => {
    if (!user?.uid || user.isAnonymous) {
      setSavedAllergens([]);
      setSavedProfilePhone('');
      return;
    }

    let unsubUser: (() => void) | null = null;
    const unsubCust = onSnapshot(
      doc(db, 'customers', user.uid),
      (snap) => {
        if (snap.exists()) {
          const d = snap.data();
          setSavedAllergens(Array.isArray(d.allergens) ? d.allergens.filter(Boolean) : []);
          if (d.phoneNumber || d.phone) setSavedProfilePhone(String(d.phoneNumber || d.phone));
        } else if (!unsubUser) {
          unsubUser = onSnapshot(
            doc(db, 'users', user.uid),
            (uSnap) => {
              if (uSnap.exists()) {
                const ud = uSnap.data();
                setSavedAllergens(Array.isArray(ud.allergens) ? ud.allergens.filter(Boolean) : []);
                if (ud.phoneNumber || ud.phone) setSavedProfilePhone(String(ud.phoneNumber || ud.phone));
              }
            },
            () => {}
          );
        }
      },
      () => {}
    );

    return () => {
      unsubCust();
      if (unsubUser) unsubUser();
    };
  }, [user?.uid, user?.isAnonymous]);

  // Subscribe to active restaurant promotions and coupons
  useEffect(() => {
    if (!activeTenantId) return;
    const unsub = promotionService.subscribeToRestaurantPromotions(activeTenantId, (promos) => {
      const activeCoupons = promos.filter(p => isPromotionActive(p) && (
        p.type === 'COUPON' || 
        Boolean(p.code) || 
        Boolean(p.couponCode) || 
        p.placement === 'CART_CHECKOUT' ||
        (Array.isArray(p.placements) && p.placements.includes('cart_suggestion'))
      ));
      setAvailableCoupons(activeCoupons);
    });
    return () => unsub();
  }, [activeTenantId]);

  // Auto re-validate coupon if cart items or cart subtotal changes
  useEffect(() => {
    if (appliedPromotion) {
      const val = validateCoupon(appliedPromotion, cartSubtotal, cartItems, user?.uid);
      if (!val.valid) {
        setCouponError(`Coupon "${appliedPromotion.code || appliedPromotion.couponCode || appliedPromotion.name}" removed: ${val.message}`);
        setAppliedPromotion(null);
        setAppliedCouponCode('');
        setCouponDiscountVal(0);
        toast.error(`Coupon removed: ${val.message}`);
      } else {
        setCouponDiscountVal(val.discountAmount || 0);
      }
    }
  }, [cartSubtotal, cartItems, appliedPromotion, user?.uid]);

  // Auto-resolve Special Benefits for authenticated member
  useEffect(() => {
    let isCancelled = false;
    const checkSpecialBenefit = async () => {
      if (!user || user.isAnonymous) {
        setSpecialBenefit(null);
        return;
      }
      try {
        setIsLoadingBenefit(true);

        // 1. Direct authoritative evaluation via client Firestore
        const directResult = await clientSpecialBenefitsService.checkEligibility(
          user,
          activeTenantId,
          cartSubtotal
        );

        if (directResult.eligible && !isCancelled) {
          setSpecialBenefit(directResult);
          setAppliedPromotion(null);
          setAppliedCouponCode('');
          setCouponDiscountVal(0);
          return;
        }

        // 2. Secondary API fallback
        const idToken = await auth.currentUser?.getIdToken();
        if (!idToken) {
          if (!isCancelled) setSpecialBenefit(null);
          return;
        }

        const res = await fetch('/api/special-benefits/eligibility', {
          method: 'POST',
          headers: {
            'Content-Type': 'application/json',
            Authorization: `Bearer ${idToken}`,
          },
          body: JSON.stringify({
            tenantId: activeTenantId,
            subtotal: cartSubtotal,
          }),
        });

        if (res.ok) {
          const data = await res.json();
          if (!isCancelled) {
            if (data.eligible) {
              setSpecialBenefit(data);
              setAppliedPromotion(null);
              setAppliedCouponCode('');
              setCouponDiscountVal(0);
            } else {
              setSpecialBenefit(null);
            }
          }
        } else {
          if (!isCancelled) setSpecialBenefit(null);
        }
      } catch (err) {
        console.warn('[CartPage] Special benefit check notice:', err);
        if (!isCancelled) setSpecialBenefit(null);
      } finally {
        if (!isCancelled) setIsLoadingBenefit(false);
      }
    };

    if (cartSubtotal > 0) {
      checkSpecialBenefit();
    }
    return () => {
      isCancelled = true;
    };
  }, [user, activeTenantId, cartSubtotal]);

  // 2. Pricing & Calculation Engine
  const subtotal = cartSubtotal; // in cents / minor currency
  const memberBenefitDiscount = specialBenefit?.eligible && specialBenefit.discountPercentage
    ? Math.round(subtotal * (specialBenefit.discountPercentage / 100))
    : 0;
  const effectiveDiscount = memberBenefitDiscount > 0 ? memberBenefitDiscount : couponDiscountVal;
  const discountVal = effectiveDiscount; // in cents / minor currency
  const taxedSubtotal = Math.max(0, subtotal - discountVal);

  // Configured tax & fee rates (fallback: tax 5%, service fee 5%)
  const taxRatePercent = restaurantData?.taxRate ?? restaurantData?.taxPercent ?? 5;
  const serviceFeePercent = restaurantData?.serviceChargePercent ?? restaurantData?.serviceFeeRate ?? 5;

  const vatTax = taxRatePercent > 0 ? Math.round(taxedSubtotal * (taxRatePercent / 100)) : 0;
  const serviceCharge = serviceFeePercent > 0 ? Math.round(taxedSubtotal * (serviceFeePercent / 100)) : 0;
  
  // Total in cents snapshotted
  const grandTotal = taxedSubtotal + vatTax + serviceCharge + (waiterTip * 100);

  // Total item quantity count (unique products vs total quantity)
  const totalCartQuantity = useMemo(() => {
    return cartItems.reduce((sum, item) => sum + item.count, 0);
  }, [cartItems]);

  // Tip options depending on currency
  const tipAmounts = useMemo(() => {
    return currency === 'INR' || currencySymbol === '₹' ? [0, 20, 50, 100] : [0, 2, 5, 10];
  }, [currency, currencySymbol]);

  // 3. Coupon Application Handler
  const handleApplyCoupon = async (e?: React.FormEvent, codeOverride?: string, promoOverride?: IPromotion) => {
    if (e) e.preventDefault();
    let promo = promoOverride || (codeOverride ? availableCoupons.find(p => (p.code || p.couponCode)?.toUpperCase() === codeOverride.toUpperCase()) : null);
    const rawCode = (codeOverride || promo?.code || promo?.couponCode || promo?.badgeText || promo?.name || couponCode).trim().toUpperCase();
    if (!promo && !rawCode) {
      setCouponError('Please enter a coupon code.');
      return;
    }
    setCouponError('');
    setIsApplyingCoupon(true);
    try {
      if (!promo && activeTenantId) {
        const onlineRes = await promotionService.validateCouponOnline(activeTenantId, rawCode, subtotal, cartItems, user?.uid);
        if (onlineRes.valid && onlineRes.promotion) {
          promo = onlineRes.promotion;
        } else {
          setCouponError(onlineRes.message || 'Invalid or expired coupon code.');
          setIsApplyingCoupon(false);
          return;
        }
      }

      if (!promo) {
        setCouponError(`Coupon code "${rawCode}" not found.`);
        setIsApplyingCoupon(false);
        return;
      }

      const val = validateCoupon(promo, subtotal, cartItems, user?.uid);
      if (!val.valid) {
        setCouponError(val.message || 'Coupon is not applicable to this order.');
        setIsApplyingCoupon(false);
        return;
      }

      const appliedDisplayCode = promo.code || promo.couponCode || promo.badgeText || rawCode;
      setAppliedPromotion(promo);
      setAppliedCouponCode(appliedDisplayCode);
      setCouponDiscountVal(val.discountAmount || 0);
      setCouponCode('');
      setCouponError('');
      toast.success(`${appliedDisplayCode} applied! Savings: ${formatPrice(val.discountAmount || 0)}`);
    } catch (err: any) {
      console.error('Error applying coupon:', err);
      setCouponError('Unable to apply coupon. Please try again.');
    } finally {
      setIsApplyingCoupon(false);
    }
  };

  const handleRemoveCoupon = () => {
    setAppliedPromotion(null);
    setAppliedCouponCode('');
    setCouponDiscountVal(0);
    setCouponCode('');
    setCouponError('');
    toast.success('Coupon removed.');
  };

  // 4. Clear All Confirmation
  const handleConfirmClear = () => {
    clearCart();
    setShowClearConfirm(false);
    toast.success('All items cleared from your cart.');
  };

  // 5. Back Navigation
  const handleBackToMenu = () => {
    if (activeTenantId) {
      navigate(`/customer/restaurant/${activeTenantId}/menu`);
    } else {
      navigate(-1);
    }
  };

  // 6. Checkout / Order Placement Handler
  const isRestaurantClosed = Boolean(
    restaurantData &&
      (restaurantData.status === 'inactive' ||
        restaurantData.status === 'suspended' ||
        restaurantData.isOpen === false)
  );

  const handleCheckout = async (e?: React.FormEvent) => {
    if (e) e.preventDefault();
    if (isPlacingOrder) return;
    if (isRestaurantClosed) {
      toast.error(`${restaurantName} is currently closed and not accepting new orders.`);
      return;
    }
    if (!cartItems || cartItems.length === 0) {
      toast.error('Your cart is empty.');
      return;
    }
    if (subtotal <= 0 || grandTotal <= 0) {
      toast.error('Order total must be greater than ₹0.00 to place an order.');
      return;
    }

    const tenantId = activeTenantId;
    if (!tenantId) {
      toast.error('Please select a restaurant menu before placing an order.');
      return;
    }
    const resolvedBranchId = session?.branchId || 'main';
    const resolvedTableId = session?.tableId || (tableNumber ? (tableNumber.startsWith('TBL-') ? tableNumber : `TBL-${tableNumber}`) : '');

    if (!resolvedTableId || !tableNumber) {
      toast.error('Please select your table before placing a dine-in order.');
      setIsChangeTableOpen(true);
      return;
    }

    setIsPlacingOrder(true);
    try {
      // Security: Validate table existence and tenant ownership
      const tableRef = doc(db, 'restaurants', tenantId, 'tables', resolvedTableId);
      const tableSnap = await getDoc(tableRef);
      let tableData: any = null;

      if (tableSnap.exists()) {
        tableData = tableSnap.data();
      } else {
        const cleanNum = tableNumber.replace(/^TBL-/i, '');
        const q = query(collection(db, 'restaurants', tenantId, 'tables'), where('tableNumber', '==', cleanNum));
        const qSnap = await getDocs(q);
        if (!qSnap.empty) {
          tableData = qSnap.docs[0].data();
        }
      }

      if (!tableData) {
        toast.error('Table verification failed. The selected table does not belong to this restaurant.');
        setIsPlacingOrder(false);
        return;
      }

      if (tableData.isActive === false || String(tableData.status).toLowerCase() === 'disabled') {
        toast.error('The selected table is currently disabled. Please choose another table.');
        setIsChangeTableOpen(true);
        setIsPlacingOrder(false);
        return;
      }

      // 1. Verify items availability, publish state, and canonical pricing
      let verifiedSubtotal = 0;
      const verifiedItems: any[] = [];

      for (const item of cartItems) {
        if (!item.count || item.count <= 0) {
          toast.error(`Invalid quantity for item "${item.name}".`);
          setIsPlacingOrder(false);
          return;
        }

        const lookup = menuLookup[item.itemId];
        if (lookup) {
          if (lookup.isPublished === false || lookup.published === false || lookup.status === 'unpublished') {
            toast.error(`"${lookup.name || item.name}" is currently unavailable. Please remove it from your basket.`);
            setIsPlacingOrder(false);
            return;
          }
          if (lookup.isAvailable === false || lookup.available === false || lookup.availability === false) {
            toast.error(`"${lookup.name || item.name}" is currently sold out. Please remove it from your basket.`);
            setIsPlacingOrder(false);
            return;
          }
        }

        const canonicalPrice = lookup && Number(lookup.discountPrice || lookup.price) > 0 
          ? Number(lookup.discountPrice || lookup.price) 
          : item.pricePerUnit;

        verifiedSubtotal += canonicalPrice * item.count;
        verifiedItems.push({
          itemId: item.itemId,
          name: lookup?.name || item.name,
          count: item.count,
          notes: item.notes || '',
          pricePerUnit: canonicalPrice,
          image: item.image || item.imageUrl || lookup?.imageUrl || lookup?.image || '',
          isVeg: item.isVeg ?? item.veg ?? lookup?.isVeg ?? lookup?.veg
        });
      }

      const verifiedDiscountVal = couponDiscountVal;
      const verifiedTaxable = Math.max(0, verifiedSubtotal - verifiedDiscountVal);
      const verifiedVatTax = taxRatePercent > 0 ? Math.round(verifiedTaxable * (taxRatePercent / 100)) : 0;
      const verifiedServiceCharge = serviceFeePercent > 0 ? Math.round(verifiedTaxable * (serviceFeePercent / 100)) : 0;
      const verifiedGrandTotal = verifiedTaxable + verifiedVatTax + verifiedServiceCharge + (waiterTip * 100);

      // Ensure authentic guest authentication UID before session and order submission
      const authUser = await ensureGuestAuth();
      const authenticUid = authUser?.uid || user?.uid || 'guest-uid';

      // Ensure active dining session exists and has a valid sessionId
      let currentSession = session || getActiveDiningSession(tenantId);
      if (!currentSession || !currentSession.sessionId) {
        currentSession = {
          sessionId: generateSessionId(),
          restaurantId: tenantId,
          tenantId,
          branchId: resolvedBranchId,
          tableId: resolvedTableId,
          tableNumber: tableNumber,
          tableName: session?.tableName || `Table ${tableNumber}`,
          customerId: authenticUid,
          orderSource: session?.orderSource || 'app',
          status: 'active',
          startedAt: new Date().toISOString()
        };
        setSession(currentSession);
        saveActiveDiningSession(currentSession);
        syncDiningSessionToFirestore(currentSession).catch(() => {});
      } else if (!currentSession.customerId || currentSession.customerId === 'guest-uid') {
        currentSession.customerId = authenticUid;
      }

      // Check existing active orders in the current dining session
      let existingCount = 0;
      let primaryOrderId = currentSession?.primaryOrderId || '';
      try {
        if (currentSession?.sessionId) {
          const qSessionOrders = query(
            collection(db, 'restaurants', tenantId, 'orders'),
            where('sessionId', '==', currentSession.sessionId)
          );
          const sessionSnap = await getDocs(qSessionOrders);
          sessionSnap.forEach(d => {
            const od = d.data();
            if (isOrderActive(od)) {
              existingCount++;
              if (!primaryOrderId) {
                primaryOrderId = (od as any).primaryOrderId || od.orderId || d.id;
              }
            }
          });
        }
      } catch (_) {}

      const orderSequence = existingCount + 1;
      const isAdditional = existingCount > 0;
      const orderId = generateUniqueOrderId();
      if (!primaryOrderId) {
        primaryOrderId = orderId;
      }

      console.log('[CartPage] Authoritatively validating and creating order via trusted boundary...');
      const allergenPrefix = savedAllergens.length > 0 ? `[ALLERGIES: ${savedAllergens.join(', ')}]` : '';
      const mergedSpecialInstructions = [allergenPrefix, specialInstructions.trim()]
        .filter(Boolean)
        .join(' | ');
      const resolvedPhone = user?.phoneNumber || savedProfilePhone || '';

      const validatedResult = await orderService.createValidatedOrder({
        tenantId,
        tableNumber,
        tableId: resolvedTableId,
        tableName: currentSession?.tableName || `Table ${tableNumber}`,
        branchId: resolvedBranchId,
        sessionId: currentSession.sessionId,
        primaryOrderId,
        orderSequence,
        isAdditionalOrder: isAdditional,
        customerId: authenticUid,
        customerName: user?.displayName || 'Guest Diner',
        phone: resolvedPhone,
        email: user?.email || undefined,
        orderType: 'dine_in',
        orderSource: currentSession?.orderSource || 'app',
        specialInstructions: mergedSpecialInstructions,
        orderId,
        couponCode: appliedCouponCode || undefined,
        items: cartItems.map(item => ({
          itemId: item.itemId,
          count: item.count,
          notes: item.notes || '',
          ...(seatMap[item.itemId] ? { seatNumber: seatMap[item.itemId] } : {})
        }))
      }, { dbInstance: db });

      const orderPayload = validatedResult.order;

      // Record atomic redemption on the promotion
      if (appliedPromotion?.id && tenantId) {
        promotionService.recordRedemption(
          tenantId,
          appliedPromotion.id,
          orderId,
          authenticUid,
          discountVal
        ).catch(err => {
          console.warn('[CartPage] Non-blocking promo redemption record warning:', err);
        });
      }

      // If Special Benefit was applied, auto-bind memberUid and record redemption
      if (specialBenefit?.eligible && specialBenefit.benefitId && authenticUid) {
        clientSpecialBenefitsService.bindMemberUid(specialBenefit.benefitId, authenticUid).catch((bErr) => {
          console.warn('[CartPage] Bind member UID notice:', bErr);
        });
        clientSpecialBenefitsService.recordRedemption(specialBenefit.benefitId, {
          benefitId: specialBenefit.benefitId,
          orderId,
          tenantId,
          restaurantName: restaurantName || restaurantData?.name || tenantId,
          customerUid: authenticUid,
          customerEmail: user?.email || '',
          customerPhone: user?.phoneNumber || '',
          originalSubtotal: subtotal,
          discountPercentage: specialBenefit.discountPercentage || 50,
          discountAmount: memberBenefitDiscount,
          finalPayableAmount: grandTotal,
          fundingModel: (specialBenefit as any).fundingModel || 'platform_funded',
          platformFundedAmount: (specialBenefit as any).fundingModel === 'platform_funded' ? memberBenefitDiscount : 0,
          restaurantFundedAmount: (specialBenefit as any).fundingModel === 'restaurant_funded' ? memberBenefitDiscount : 0,
          status: 'reserved',
          reservedAt: new Date().toISOString(),
        }).catch((rErr) => {
          console.warn('[CartPage] Record redemption notice:', rErr);
        });
      }

      // Update dining session metadata with primaryOrderId and activeOrderIds
      currentSession.primaryOrderId = primaryOrderId;
      currentSession.activeOrderIds = Array.from(new Set([...(currentSession.activeOrderIds || []), orderId]));
      saveActiveDiningSession(currentSession);
      syncDiningSessionToFirestore(currentSession).catch(() => {});

      // Persist order reference to customer profile if authenticated
      if (user?.uid) {
        try {
          await setDoc(doc(db, 'customers', user.uid, 'orders', orderId), {
            id: orderId,
            orderId,
            primaryOrderId,
            tenantId,
            restaurantName: restaurantName || restaurantData?.name || tenantId,
            tableNumber: tableNumber || 'Walk-in',
            customerName: orderPayload.customerName,
            sessionId: orderPayload.sessionId,
            items: orderPayload.items,
            subtotal: orderPayload.subtotal,
            tax: orderPayload.tax,
            serviceCharge: orderPayload.serviceCharge,
            discount: orderPayload.discount || 0,
            total: grandTotal,
            totalAmount: grandTotal,
            status: 'NEW',
            paymentStatus: 'pending',
            itemsCount: cartItems.length,
            createdAt: orderPayload.createdAt,
            updatedAt: orderPayload.updatedAt
          }, { merge: true });
        } catch (custOrderErr) {
          console.warn('[CartPage] Failed to save customer profile order ref:', custOrderErr);
        }
      }

      // Persist recent order index in localStorage for guest resilience across tabs/pages
      try {
        const existingRecentStr = localStorage.getItem('restaurantos_customer_orders') || '[]';
        const existingRecent = JSON.parse(existingRecentStr);
        const updatedRecent = [
          {
            orderId: primaryOrderId,
            supplementaryOrderId: orderId !== primaryOrderId ? orderId : undefined,
            tenantId,
            restaurantName: restaurantName || restaurantData?.name || tenantId,
            tableNumber: tableNumber || 'Walk-in',
            total: grandTotal,
            status: 'NEW',
            itemsCount: cartItems.length,
            createdAt: orderPayload.createdAt
          },
          ...existingRecent.filter((o: any) => o.orderId !== primaryOrderId && o.orderId !== orderId)
        ].slice(0, 20);
        localStorage.setItem('restaurantos_customer_orders', JSON.stringify(updatedRecent));
        window.dispatchEvent(new Event('storage'));
      } catch (storageErr) {
        console.warn('[CartPage] Failed to update local recent orders index:', storageErr);
      }

      // Robust canonical update to table status: transitions table to Occupied
      if (tenantId && (session?.tableId || tableNumber)) {
        try {
          await tableService.setTableOccupiedWithOrder(
            tenantId,
            session?.tableId || tableNumber,
            primaryOrderId,
            {
              total: grandTotal,
              itemsCount: cartItems.length,
              customerName: session?.customerName || user?.displayName || 'Guest Diner'
            }
          );
        } catch (tableErr) {
          console.warn('[CartPage] Table status occupation warning:', tableErr);
        }
      }

      toast.success('Order successfully routed to kitchen!');
      clearCart();

      // Navigate to order tracking page
      navigate(`/customer/restaurant/${tenantId}/order/${primaryOrderId}`);
    } catch (e) {
      console.error('Failed to submit checkout order:', e);
      toast.error('Checkout failed. Please try again.');
    } finally {
      setIsPlacingOrder(false);
    }
  };

  // Loading skeleton state
  if (isLoading && cartItems.length === 0) {
    return (
      <div className="max-w-[1240px] mx-auto py-4 space-y-6 animate-pulse">
        <div className="h-6 w-32 bg-[#F0FDF4] rounded-md" />
        <div className="space-y-2">
          <div className="h-9 w-48 bg-[#F0FDF4] rounded-lg" />
          <div className="h-4 w-72 bg-[#F0FDF4] rounded-md" />
        </div>
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-8 items-start">
          <div className="lg:col-span-8 bg-white border border-[#E5E7EB] rounded-2xl p-6 space-y-4">
            <div className="h-6 w-40 bg-[#F0FDF4] rounded-md" />
            <div className="h-24 bg-[#FFFFFF] rounded-xl border border-[#E5E7EB]" />
            <div className="h-24 bg-[#FFFFFF] rounded-xl border border-[#E5E7EB]" />
          </div>
          <div className="lg:col-span-4 bg-white border border-[#E5E7EB] rounded-2xl p-6 space-y-4">
            <div className="h-6 w-32 bg-[#F0FDF4] rounded-md" />
            <div className="h-32 bg-[#FFFFFF] rounded-xl border border-[#E5E7EB]" />
            <div className="h-12 bg-[#F0FDF4] rounded-xl" />
          </div>
        </div>
      </div>
    );
  }

  // Error state with retry
  if (loadError && cartItems.length === 0) {
    return (
      <div className="max-w-[1240px] mx-auto py-12 px-4 text-center">
        <div className="max-w-md mx-auto bg-white border border-[#E5E7EB] rounded-3xl p-8 space-y-4 shadow-sm">
          <div className="w-12 h-12 rounded-full bg-rose-50 text-[#A94332] flex items-center justify-center mx-auto">
            <AlertCircle className="w-6 h-6" />
          </div>
          <h3 className="text-base font-extrabold text-[#111827]">Unable to load your cart</h3>
          <p className="text-xs text-[#6B7280]">{loadError}</p>
          <button
            onClick={() => window.location.reload()}
            className="inline-flex items-center gap-1.5 px-5 py-2.5 bg-[#16A34A] hover:bg-[#166534] text-white text-xs font-bold rounded-xl shadow-sm transition-all"
          >
            <RefreshCw className="w-3.5 h-3.5" />
            <span>Retry</span>
          </button>
        </div>
      </div>
    );
  }

  return (
    <div className="max-w-[1240px] mx-auto space-y-5 sm:space-y-6 text-left select-none pb-44 sm:pb-36 lg:pb-12">
      
      {/* 1. TOP CUSTOMER NAVIGATION */}
      <div className="flex items-center justify-between">
        <button 
          type="button"
          onClick={handleBackToMenu}
          className="inline-flex items-center space-x-2 text-xs font-bold text-[#6B7280] hover:text-[#16A34A] transition-colors cursor-pointer group py-2 px-2.5 -ml-2 rounded-xl hover:bg-[#F0FDF4]/60 active:scale-95"
        >
          <ArrowLeft className="w-4 h-4 transition-transform group-hover:-translate-x-0.5" />
          <span>Back to Menu</span>
        </button>

        {/* Decorative Tagline */}
        <span className="hidden sm:block text-xs font-serif italic text-[#16A34A]/80">
          Good Food Brings People Together
        </span>
      </div>

      {/* 2. PAGE HEADER & CONTEXT */}
      <div className="flex flex-col md:flex-row md:items-end justify-between gap-3 pb-2 border-b border-[#E5E7EB]/60">
        <div className="space-y-1">
          <h1 className="text-2xl sm:text-3xl md:text-4xl font-display font-extrabold text-[#111827] tracking-tight">
            Your Cart
          </h1>
          <p className="text-xs md:text-sm text-[#6B7280]">
            Review your selected dishes and customize your order.
          </p>
        </div>

        {/* Restaurant & Table Context Badges */}
        <div className="flex flex-wrap items-center gap-2">
          {restaurantName && (
            <div className="inline-flex items-center gap-1.5 px-3 py-1.5 bg-[#F0FDF4] border border-[#E5E7EB] rounded-full text-xs font-bold text-[#111827]">
              <Store className="w-3.5 h-3.5 text-[#16A34A]" />
              <span>Ordering from: <strong className="text-[#16A34A]">{restaurantName}</strong></span>
            </div>
          )}
          {tableNumber ? (
            <div className="inline-flex items-center gap-2 px-3 py-1.5 bg-emerald-50 border border-emerald-200 rounded-full text-xs font-bold text-[#2E8B57]">
              <MapPin className="w-3.5 h-3.5 text-[#2E8B57]" />
              <span>Ordering at Table {tableNumber}</span>
              {session?.orderSource === 'qr' || session?.isLocked ? (
                <span className="text-[10px] bg-emerald-100 text-emerald-800 px-1.5 py-0.5 rounded-md font-extrabold uppercase tracking-wider">
                  QR
                </span>
              ) : (
                <button
                  type="button"
                  onClick={() => setIsChangeTableOpen(true)}
                  className="text-[11px] font-extrabold text-[#16A34A] hover:underline cursor-pointer ml-0.5"
                >
                  [Change Table]
                </button>
              )}
            </div>
          ) : (
            <div className="inline-flex items-center gap-2 px-3 py-1.5 bg-rose-50 border border-rose-200 rounded-full text-xs font-bold text-rose-800">
              <AlertCircle className="w-3.5 h-3.5 text-rose-600" />
              <span>No Table Selected</span>
              <button
                type="button"
                onClick={() => setIsChangeTableOpen(true)}
                className="text-[11px] font-extrabold text-rose-700 underline cursor-pointer"
              >
                Select Table
              </button>
            </div>
          )}
        </div>
      </div>

      {/* 3. EMPTY CART STATE */}
      {cartItems.length === 0 ? (
        <div className="p-12 md:p-16 text-center bg-white border border-[#E5E7EB] rounded-3xl space-y-5 max-w-xl mx-auto shadow-sm my-8">
          <div className="w-16 h-16 rounded-full bg-[#F0FDF4] flex items-center justify-center mx-auto text-[#16A34A]">
            <ShoppingBag className="w-8 h-8" />
          </div>
          <div className="space-y-1.5">
            <h2 className="text-xl font-extrabold text-[#111827]">Your Cart is Empty</h2>
            <p className="text-xs md:text-sm text-[#6B7280] max-w-sm mx-auto">
              Looks like you haven't added anything yet. Explore our delicious menu and start adding dishes.
            </p>
          </div>
          <div className="flex flex-wrap items-center justify-center gap-3 pt-2">
            <button 
              onClick={() => navigate('/customer/explore')}
              className="bg-[#F0FDF4] hover:bg-[#E5E7EB] text-[#111827] font-bold py-3 px-6 text-xs rounded-xl transition-all cursor-pointer"
            >
              Browse Restaurants
            </button>
            {activeTenantId && (
              <button 
                onClick={() => navigate(`/customer/restaurant/${activeTenantId}/menu`)}
                className="bg-[#16A34A] hover:bg-[#166534] text-white font-bold py-3 px-6 text-xs rounded-xl shadow-md shadow-[#16A34A]/20 transition-all cursor-pointer"
              >
                Back to Menu
              </button>
            )}
          </div>
        </div>
      ) : (
        /* 4. MAIN TWO-COLUMN CART WORKSPACE */
        <form id="cart-checkout-form" onSubmit={handleCheckout} className="grid grid-cols-1 lg:grid-cols-12 gap-8 items-start">
          
          {/* ======================================================== */}
          {/* LEFT COLUMN: CART ITEMS (Approx 68%)                     */}
          {/* ======================================================== */}
          <div className="lg:col-span-8 space-y-6">
            
            <div className="bg-white border border-[#E5E7EB] rounded-2xl p-5 md:p-6 shadow-xs space-y-5">
              
              {/* Card Header: Items Count & Clear All */}
              <div className="flex flex-wrap items-center justify-between gap-2 pb-4 border-b border-[#E5E7EB]">
                <div className="flex items-center space-x-2 flex-wrap gap-y-1">
                  <ShoppingBag className="w-5 h-5 text-[#16A34A] shrink-0" />
                  <h2 className="text-sm md:text-base font-extrabold text-[#111827]">
                    Items in Your Cart
                  </h2>
                  <span className="text-xs font-semibold px-2 py-0.5 rounded-full bg-[#F0FDF4] text-[#6B7280]">
                    {cartItems.length} {cartItems.length === 1 ? 'item' : 'items'} · {totalCartQuantity} total
                  </span>
                </div>

                {/* Clear All Trigger with Confirmation Guard */}
                {!showClearConfirm ? (
                  <button
                    type="button"
                    onClick={() => setShowClearConfirm(true)}
                    className="inline-flex items-center space-x-1.5 text-xs text-[#6B7280] hover:text-[#16A34A] font-bold transition-colors cursor-pointer py-1 px-2 rounded-lg hover:bg-[#F0FDF4] active:scale-95"
                  >
                    <Trash2 className="w-3.5 h-3.5" />
                    <span>Clear All</span>
                  </button>
                ) : (
                  <div className="inline-flex items-center space-x-2 bg-rose-50 border border-rose-200 px-3 py-1 rounded-xl">
                    <span className="text-[11px] font-bold text-[#A94332]">Clear cart?</span>
                    <button
                      type="button"
                      onClick={handleConfirmClear}
                      className="text-[10.5px] font-extrabold text-white bg-[#A94332] px-2 py-0.5 rounded-md hover:bg-rose-700 active:scale-95 transition-all"
                    >
                      Yes, Clear
                    </button>
                    <button
                      type="button"
                      onClick={() => setShowClearConfirm(false)}
                      className="text-[10.5px] font-bold text-[#6B7280] hover:text-[#111827] py-0.5 px-1"
                    >
                      Cancel
                    </button>
                  </div>
                )}
              </div>

              {/* Cart Items List */}
              <div className="divide-y divide-[#E5E7EB]">
                {cartItems.map((item) => {
                  const itemLookup = menuLookup[item.itemId] || {};
                  const thumbSrc = item.imageUrl || item.image || itemLookup.imageUrl || itemLookup.image;
                  const itemDesc = item.description || itemLookup.description;
                  const isVegItem = item.isVeg ?? item.veg ?? itemLookup.isVeg ?? itemLookup.veg;

                  return (
                    <div key={item.itemId} className="py-4.5 first:pt-0 last:pb-0 flex flex-col sm:flex-row sm:items-center justify-between gap-3 sm:gap-4">
                      
                      {/* Left: Food Thumbnail & Details */}
                      <div className="flex items-start space-x-3 sm:space-x-3.5 flex-1 min-w-0">
                        <CartItemThumbnail 
                          src={thumbSrc} 
                          alt={item.name} 
                        />
                        
                        <div className="space-y-1 min-w-0 flex-1">
                          <div className="flex items-center space-x-2 flex-wrap gap-y-1">
                            <h3 className="text-sm md:text-base font-extrabold text-[#111827] line-clamp-2 leading-snug break-words">
                              {item.name}
                            </h3>
                            <DietaryBadge isVeg={isVegItem} />
                          </div>

                          {/* Unit price */}
                          <div className="text-xs font-semibold text-[#6B7280]">
                            {formatPrice(item.pricePerUnit)} each
                          </div>

                          {/* Item description if available */}
                          {itemDesc && (
                            <p className="text-[11px] text-[#6B7280] line-clamp-2 leading-relaxed max-w-md">
                              {itemDesc}
                            </p>
                          )}

                          {/* Customization notes or size/addon pills */}
                          {item.notes && (
                            <div className="pt-1">
                              <span className="inline-flex items-center text-[10.5px] bg-[#F0FDF4] text-[#6B7280] font-medium px-2.5 py-0.5 rounded-lg border border-[#E5E7EB]/80 break-words max-w-full">
                                {item.notes.startsWith('Note:') ? item.notes : `Note: ${item.notes}`}
                              </span>
                            </div>
                          )}

                          {/* Optional Seat Tagging (for Seat-wise bill split) */}
                          <div className="flex flex-wrap items-center gap-1 pt-1.5">
                            <span className="text-[10px] font-bold text-[#6B7280] mr-0.5">Seat:</span>
                            {[1, 2, 3, 4].map(seatNum => {
                              const isSeatActive = seatMap[item.itemId] === seatNum;
                              return (
                                <button
                                  key={seatNum}
                                  type="button"
                                  onClick={() =>
                                    setSeatMap(prev => {
                                      const next = { ...prev };
                                      if (next[item.itemId] === seatNum) delete next[item.itemId];
                                      else next[item.itemId] = seatNum;
                                      return next;
                                    })
                                  }
                                  className={`px-1.5 py-0.5 rounded-md text-[10px] font-bold border transition-colors cursor-pointer ${
                                    isSeatActive
                                      ? 'bg-[#111827] text-white border-[#111827]'
                                      : 'bg-[#FFFFFF] text-[#6B7280] border-[#E5E7EB] hover:border-[#16A34A]'
                                  }`}
                                >
                                  S{seatNum}
                                </button>
                              );
                            })}
                          </div>
                        </div>
                      </div>

                      {/* Right: Stepper Controls, Line Total & Remove */}
                      <div className="flex items-center justify-between sm:justify-end space-x-3 sm:space-x-4 shrink-0 pt-2.5 sm:pt-0 border-t sm:border-t-0 border-[#E5E7EB]/50 w-full sm:w-auto">
                        
                        {/* Quantity Stepper */}
                        <div className="flex items-center space-x-1.5 bg-[#F0FDF4] p-1 rounded-xl border border-[#E5E7EB]">
                          <button
                            type="button"
                            onClick={() => updateQuantity(item.itemId, item.count - 1)}
                            className="w-8 h-8 sm:w-7 sm:h-7 bg-white hover:bg-[#E5E7EB] active:scale-95 rounded-lg flex items-center justify-center text-[#111827] font-bold transition-all cursor-pointer shadow-2xs"
                            aria-label={`Decrease quantity of ${item.name}`}
                          >
                            <Minus className="w-3.5 h-3.5" />
                          </button>
                          <span className="text-xs font-extrabold text-[#111827] min-w-[24px] sm:w-5 text-center select-none">
                            {item.count}
                          </span>
                          <button
                            type="button"
                            onClick={() => updateQuantity(item.itemId, item.count + 1)}
                            className="w-8 h-8 sm:w-7 sm:h-7 bg-white hover:bg-[#E5E7EB] active:scale-95 rounded-lg flex items-center justify-center text-[#111827] font-bold transition-all cursor-pointer shadow-2xs"
                            aria-label={`Increase quantity of ${item.name}`}
                          >
                            <Plus className="w-3.5 h-3.5" />
                          </button>
                        </div>

                        {/* Line Total */}
                        <div className="text-right min-w-[65px] sm:min-w-[70px]">
                          <span className="text-base sm:text-sm md:text-base font-black text-[#111827]">
                            {formatPrice(item.pricePerUnit * item.count)}
                          </span>
                        </div>

                        {/* Remove item button */}
                        <button
                          type="button"
                          onClick={() => removeItem(item.itemId)}
                          className="w-9 h-9 sm:w-8 sm:h-8 flex items-center justify-center text-[#6B7280] hover:text-[#16A34A] active:bg-[#F0FDF4] hover:bg-[#F0FDF4] rounded-xl transition-all cursor-pointer"
                          aria-label={`Remove ${item.name}`}
                          title={`Remove ${item.name}`}
                        >
                          <Trash2 className="w-4 h-4" />
                        </button>
                      </div>

                    </div>
                  );
                })}
              </div>

            </div>

            {/* Special Instructions block */}
            <div className="bg-white border border-[#E5E7EB] rounded-2xl p-5 md:p-6 shadow-xs space-y-2">
              <div className="flex items-center justify-between">
                <div>
                  <h3 className="text-xs font-extrabold uppercase tracking-wider text-[#111827]">
                    Special Instructions <span className="text-[#6B7280] font-normal normal-case">(Optional)</span>
                  </h3>
                  <p className="text-[11px] text-[#6B7280] mt-0.5">
                    Any additional requests or kitchen preferences for your order?
                  </p>
                </div>
                <span className="text-[10px] font-bold text-[#6B7280]">
                  {specialInstructions.length}/200
                </span>
              </div>
              
              <textarea
                value={specialInstructions}
                onChange={(e) => setSpecialInstructions(e.target.value.slice(0, 200))}
                className="w-full p-3 bg-white border border-[#E5E7EB] rounded-xl text-xs text-[#111827] placeholder-[#6B7280]/60 focus:outline-none focus:border-[#16A34A] focus:ring-1 focus:ring-[#16A34A] h-24 resize-none transition-all"
              />
              {savedAllergens.length > 0 && (
                <div className="p-2.5 rounded-xl bg-amber-50 border border-amber-200 text-amber-800 text-[11px] font-bold flex items-center gap-2">
                  <AlertCircle className="w-3.5 h-3.5 shrink-0" />
                  <span>Kitchen allergy alert attached automatically: {savedAllergens.join(', ')}</span>
                </div>
              )}
            </div>

          </div>

          {/* ======================================================== */}
          {/* RIGHT COLUMN: STICKY ORDER SUMMARY (Approx 32%)          */}
          {/* ======================================================== */}
          <div className="lg:col-span-4 lg:sticky lg:top-20 space-y-5">
            
            <div className="bg-white border border-[#E5E7EB] p-5 md:p-6 rounded-2xl shadow-sm space-y-5">
              
              {/* Header */}
              <div className="flex items-center space-x-2 pb-3 border-b border-[#E5E7EB]">
                <FileText className="w-4 h-4 text-[#16A34A]" />
                <h2 className="text-sm font-extrabold uppercase tracking-wider text-[#111827]">
                  Order Summary
                </h2>
              </div>

              {/* Special Benefits Automatic Membership Discount Banner */}
              {specialBenefit?.eligible && (
                <div className="p-3.5 bg-gradient-to-r from-amber-500/10 via-amber-500/15 to-amber-600/10 border border-amber-500/30 rounded-2xl flex items-center justify-between gap-3 animate-fade-in shadow-xs">
                  <div className="flex items-center gap-2.5">
                    <div className="w-8 h-8 rounded-xl bg-amber-500/20 text-amber-700 flex items-center justify-center shrink-0">
                      <Award className="w-4 h-4" />
                    </div>
                    <div>
                      <span className="text-xs font-bold text-amber-950 block">
                        Special member discount applied
                      </span>
                      <span className="text-[11px] text-amber-800">
                        {specialBenefit.discountPercentage}% automatic membership benefit deducted at checkout
                      </span>
                    </div>
                  </div>
                  <span className="text-xs font-black text-amber-700 bg-amber-100/80 px-2 py-1 rounded-lg shrink-0">
                    -{specialBenefit.discountPercentage}%
                  </span>
                </div>
              )}

              {/* Coupon / Voucher Input */}
              <div className="space-y-2.5">
                <div className="flex items-center justify-between">
                  <label className="text-[11px] font-extrabold uppercase tracking-wider text-[#6B7280] block">
                    Offers & Coupons
                  </label>
                  {availableCoupons.length > 0 && !appliedPromotion && !specialBenefit?.eligible && (
                    <span className="text-[10px] font-bold text-[#16A34A] bg-[#F0FDF4] px-2 py-0.5 rounded-full">
                      {availableCoupons.length} available
                    </span>
                  )}
                </div>

                {specialBenefit?.eligible ? (
                  <div className="p-3 bg-[#FAF8F5] border border-[#E5E7EB] rounded-xl text-[11px] text-[#6B7280] flex items-center gap-2">
                    <CheckCircle2 className="w-4 h-4 text-emerald-600 shrink-0" />
                    <span>Special member discount ({specialBenefit.discountPercentage}%) is applied. Restaurant coupons cannot be stacked.</span>
                  </div>
                ) : appliedPromotion ? (
                  <div className="p-3 bg-emerald-50 border border-emerald-200 rounded-xl space-y-1">
                    <div className="flex items-center justify-between">
                      <div className="flex items-center space-x-2">
                        <CheckCircle2 className="w-4 h-4 text-[#2E8B57] shrink-0" />
                        <div>
                          <span className="text-xs font-extrabold text-[#2E8B57] block">
                            {appliedCouponCode} APPLIED
                          </span>
                          <span className="text-[11px] text-[#2E8B57]/90 font-bold">
                            You save {formatPrice(discountVal)}
                          </span>
                        </div>
                      </div>
                      <button
                        type="button"
                        onClick={handleRemoveCoupon}
                        className="text-xs font-bold text-[#16A34A] hover:underline cursor-pointer"
                      >
                        Remove
                      </button>
                    </div>
                    {appliedPromotion.description && (
                      <p className="text-[10px] text-[#6B7280] pt-0.5">
                        {appliedPromotion.description}
                      </p>
                    )}
                  </div>
                ) : (
                  <div className="space-y-2">
                    <div className="flex items-center space-x-2">
                      <input 
                        type="text" 
                        value={couponCode}
                        onChange={(e) => {
                          setCouponCode(e.target.value);
                          setCouponError('');
                        }}
                        onKeyDown={(e) => {
                          if (e.key === 'Enter') {
                            e.preventDefault();
                            handleApplyCoupon();
                          }
                        }}
                        placeholder="Enter coupon code" 
                        className="flex-1 px-3.5 py-2.5 min-h-[42px] bg-white border border-[#E5E7EB] focus:border-[#16A34A] focus:ring-1 focus:ring-[#16A34A] rounded-xl text-xs text-[#111827] focus:outline-none placeholder-[#6B7280]/60 uppercase font-semibold"
                      />
                      <button 
                        type="button"
                        onClick={() => handleApplyCoupon()}
                        disabled={isApplyingCoupon || !couponCode.trim()}
                        className="px-4 py-2.5 min-h-[42px] bg-[#FFFFFF] hover:bg-[#F0FDF4] active:scale-95 border border-[#16A34A] text-xs font-bold text-[#16A34A] rounded-xl transition-all cursor-pointer shrink-0 disabled:opacity-50 disabled:cursor-not-allowed"
                      >
                        {isApplyingCoupon ? 'Verifying...' : 'Apply'}
                      </button>
                    </div>
                    {couponError && (
                      <p className="text-[11px] text-[#A94332] font-semibold pt-0.5">
                        {couponError}
                      </p>
                    )}

                    {/* Available Coupons Suggestions Tray */}
                    {availableCoupons.length > 0 && (
                      <div className="pt-2 space-y-1.5 border-t border-[#E5E7EB]/60">
                        <span className="text-[10px] font-bold uppercase tracking-wider text-[#6B7280] block">
                          Available Coupons
                        </span>
                        <div className="space-y-1.5 max-h-36 overflow-y-auto pr-0.5">
                          {availableCoupons.map((c) => (
                            <div 
                              key={c.id} 
                              className="p-2 bg-[#FFFFFF] border border-[#E5E7EB] rounded-xl flex items-center justify-between text-left hover:border-[#16A34A]/40 transition-colors"
                            >
                              <div className="space-y-0.5 min-w-0 pr-2">
                                <div className="flex items-center gap-1.5">
                                  <span className="text-[10px] font-extrabold uppercase px-1.5 py-0.5 rounded bg-white border border-[#16A34A]/30 text-[#16A34A]">
                                    {c.code || c.couponCode || c.name}
                                  </span>
                                  {c.badgeText && (
                                    <span className="text-[9px] font-bold text-[#6B7280]">
                                      {c.badgeText}
                                    </span>
                                  )}
                                </div>
                                <p className="text-[10px] text-[#6B7280] truncate">
                                  {c.description || `${c.discountValue || c.value || ''}% OFF`}
                                  {c.minOrderSubtotal ? ` • Min ₹${c.minOrderSubtotal}` : c.minOrderValue ? ` • Min ₹${c.minOrderValue}` : ''}
                                  {c.maxDiscountAmount ? ` • Up to ₹${c.maxDiscountAmount}` : ''}
                                </p>
                              </div>
                              <button
                                type="button"
                                onClick={() => handleApplyCoupon(undefined, c.code || c.couponCode || '', c)}
                                disabled={isApplyingCoupon}
                                className="px-2.5 py-1 text-[11px] font-extrabold text-[#16A34A] bg-white hover:bg-[#F0FDF4] border border-[#16A34A]/40 rounded-lg shrink-0 transition-all cursor-pointer active:scale-95"
                              >
                                Apply
                              </button>
                            </div>
                          ))}
                        </div>
                      </div>
                    )}
                  </div>
                )}
              </div>

              {/* Staff Tip Selector */}
              <div className="space-y-2 pt-2 border-t border-[#E5E7EB]/60">
                <div className="flex items-center justify-between">
                  <label className="text-[11px] font-extrabold uppercase tracking-wider text-[#6B7280] block">
                    Support Our Staff <span className="text-[#6B7280]/70 font-normal normal-case">(Optional)</span>
                  </label>
                  <span className="text-[10px] text-[#6B7280] italic">
                    A small tip goes a long way!
                  </span>
                </div>

                <div className="grid grid-cols-4 gap-2">
                  {tipAmounts.map((tip) => (
                    <button
                      key={tip}
                      type="button"
                      onClick={() => setWaiterTip(tip)}
                      className={`py-2.5 min-h-[42px] border text-[11px] font-bold rounded-xl text-center transition-all active:scale-95 cursor-pointer ${
                        waiterTip === tip
                          ? 'bg-[#F0FDF4] border-[#16A34A] text-[#16A34A] shadow-xs'
                          : 'bg-white border-[#E5E7EB] text-[#6B7280] hover:border-[#16A34A]/50 hover:bg-[#FFFFFF]'
                      }`}
                    >
                      {tip === 0 ? 'None' : formatCurrency(tip)}
                    </button>
                  ))}
                </div>
              </div>

              {/* Bill Details Breakdown */}
              <div className="space-y-2.5 pt-3 border-t border-[#E5E7EB] text-xs text-[#6B7280]">
                <div className="flex justify-between">
                  <span>Subtotal</span>
                  <span className="font-bold text-[#111827]">{formatPrice(subtotal)}</span>
                </div>
                
                {memberBenefitDiscount > 0 ? (
                  <div className="flex justify-between text-emerald-600 font-semibold">
                    <span>Membership Discount ({specialBenefit?.discountPercentage}%)</span>
                    <span>-{formatPrice(memberBenefitDiscount)}</span>
                  </div>
                ) : discountVal > 0 ? (
                  <div className="flex justify-between text-[#2E8B57] font-semibold">
                    <span>Coupon Savings ({appliedCouponCode})</span>
                    <span>-{formatPrice(discountVal)}</span>
                  </div>
                ) : null}

                {vatTax > 0 && (
                  <div className="flex justify-between">
                    <span>VAT / Tax ({taxRatePercent}%)</span>
                    <span className="font-bold text-[#111827]">{formatPrice(vatTax)}</span>
                  </div>
                )}

                {serviceCharge > 0 && (
                  <div className="flex justify-between">
                    <span>Service Fee ({serviceFeePercent}%)</span>
                    <span className="font-bold text-[#111827]">{formatPrice(serviceCharge)}</span>
                  </div>
                )}

                {waiterTip > 0 && (
                  <div className="flex justify-between text-[#16A34A] font-semibold">
                    <span>Staff Tip</span>
                    <span>{formatCurrency(waiterTip)}</span>
                  </div>
                )}

                <div className="border-t border-[#E5E7EB] pt-3 flex justify-between items-baseline">
                  <div>
                    <span className="text-xs font-extrabold uppercase tracking-wider text-[#111827] block">
                      Total Amount
                    </span>
                    <span className="text-[10px] text-[#6B7280]">
                      Includes all applicable taxes & charges
                    </span>
                  </div>
                  <span className="text-2xl md:text-3xl font-black text-[#16A34A]">
                    {formatPrice(grandTotal)}
                  </span>
                </div>
              </div>

              {isRestaurantClosed && (
                <div className="p-3 rounded-xl bg-red-50 border border-red-200 text-red-700 text-xs font-bold flex items-center gap-2">
                  <AlertCircle className="w-4 h-4 shrink-0" />
                  <span>{restaurantName} is currently closed and not accepting new orders.</span>
                </div>
              )}

              {/* Primary CTA Button */}
              <button 
                type="submit"
                disabled={isPlacingOrder || cartItems.length === 0 || isRestaurantClosed}
                className="w-full bg-[#16A34A] hover:bg-[#166534] active:scale-[0.99] text-white font-extrabold py-4 px-6 rounded-xl flex items-center justify-center gap-2 text-sm shadow-md shadow-[#16A34A]/25 transition-all cursor-pointer disabled:opacity-50 disabled:cursor-not-allowed"
              >
                {isPlacingOrder ? (
                  <>
                    <RefreshCw className="w-4 h-4 animate-spin" />
                    <span>Placing Order...</span>
                  </>
                ) : (
                  <>
                    <span>Proceed to Checkout</span>
                    <ArrowRight className="w-4 h-4" />
                  </>
                )}
              </button>

              {/* Security Reassurance Note */}
              <div className="flex items-center justify-center space-x-1.5 text-[11px] text-[#6B7280] font-medium pt-1">
                <Lock className="w-3.5 h-3.5 text-[#2E8B57]" />
                <span>Safe & Secure Checkout · Satisfaction Guaranteed</span>
              </div>

            </div>

          </div>

        </form>
      )}

      {/* 5. BOTTOM REASSURANCE STRIP */}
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
          <span>Support Local Restaurants</span>
        </div>
      </div>

      {/* Mobile scroll clearance spacer so content is never obscured by sticky bar */}
      <div className="h-16 lg:hidden" aria-hidden="true" />

      {/* 6. MOBILE STICKY CHECKOUT BAR (Visible on mobile/tablet < lg screens when cart has items) */}
      {cartItems.length > 0 && (
        <div 
          className="fixed bottom-[calc(3.5rem+env(safe-area-inset-bottom,0px))] md:bottom-0 left-0 right-0 z-30 lg:hidden bg-white/95 backdrop-blur-md border-t border-[#E5E7EB] shadow-[0_-8px_24px_rgba(32,33,36,0.08)] px-4 py-3 pb-[calc(0.75rem+env(safe-area-inset-bottom,0px))] md:pb-3"
          role="region"
          aria-label="Mobile Sticky Checkout Bar"
        >
          <div className="max-w-[1240px] mx-auto flex items-center justify-between gap-3">
            {/* Price & Items Summary */}
            <div className="flex flex-col min-w-0">
              <span className="text-[11px] font-extrabold text-[#6B7280] uppercase tracking-wider truncate">
                Total ({totalCartQuantity} {totalCartQuantity === 1 ? 'item' : 'items'})
              </span>
              <div className="flex items-baseline gap-1.5">
                <span className="text-xl sm:text-2xl font-black text-[#16A34A] tracking-tight">
                  {formatPrice(grandTotal)}
                </span>
                <span className="text-[10px] text-[#6B7280] font-medium hidden sm:inline">
                  (incl. taxes)
                </span>
              </div>
            </div>

            {/* Checkout Action Button */}
            <button
              type="submit"
              form="cart-checkout-form"
              onClick={(e) => {
                if (!e.defaultPrevented) {
                  handleCheckout(e);
                }
              }}
              disabled={isPlacingOrder || cartItems.length === 0}
              className="bg-[#16A34A] hover:bg-[#166534] active:scale-95 text-white font-extrabold py-3.5 px-5 sm:px-6 rounded-xl flex items-center justify-center gap-2 text-sm shadow-md shadow-[#16A34A]/25 transition-all cursor-pointer disabled:opacity-50 disabled:cursor-not-allowed shrink-0 min-h-[44px]"
              aria-label={`Proceed to Checkout for ${formatPrice(grandTotal)}`}
            >
              {isPlacingOrder ? (
                <>
                  <RefreshCw className="w-4 h-4 animate-spin" />
                  <span>Placing...</span>
                </>
              ) : (
                <>
                  <span>Proceed to Checkout</span>
                  <ArrowRight className="w-4 h-4" />
                </>
              )}
            </button>
          </div>
        </div>
      )}

      {activeTenantId && (
        <TableSelectionModal
          isOpen={isChangeTableOpen}
          onClose={() => setIsChangeTableOpen(false)}
          tenantId={activeTenantId}
          restaurantName={restaurantName}
          branchId={session?.branchId || 'main'}
          currentTableId={session?.tableId}
          onSelectTable={handleTableChange}
        />
      )}

    </div>
  );
};

export default CartPage;
