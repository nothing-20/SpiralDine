import React, { useEffect, useState, useMemo } from 'react';
import { useParams, useNavigate, useSearchParams } from 'react-router-dom';
import { doc, collection, onSnapshot } from 'firebase/firestore';
import { db } from '../../../config/firebase';
import Card from '../../../components/ui/Card/Card';
import Button from '../../../components/ui/Button/Button';
import Badge from '../../../components/ui/Badge/Badge';
import Modal from '../../../components/ui/Modal/Modal';
import LoadingSpinner from '../../../components/ui/LoadingSpinner/LoadingSpinner';
import { RestaurantDetailsSkeleton, MenuItemSkeleton } from '../components/CustomerSkeletons';
import { formatPrice } from '../../../utils/format';
import { 
  Star, MapPin, Clock, ArrowLeft, Heart, Check, 
  Phone, Compass, Calendar, Coffee, Utensils, Search, 
  AlertCircle, ExternalLink, ChevronRight, X, ShieldAlert, Flame,
  Sparkles, Tag
} from 'lucide-react';
import toast from 'react-hot-toast';
import { getUserFriendlyError } from '../../../shared/utils/userFriendlyError';
import { IPromotion } from '../../../shared/domain/promotions/types';
import { promotionService, isPromotionActive } from '../../../shared/services/promotionEngine';
import TableSelectionModal, { ITableData } from '../components/TableSelectionModal';
import { 
  generateSessionId, 
  getActiveDiningSession, 
  saveActiveDiningSession, 
  syncDiningSessionToFirestore 
} from '../../../shared/utils/diningSession';
import { tableService } from '../../../shared/services/tableService';
import { useAuth } from '../../../context/AuthContext';
import { 
  reviewService, 
  ISatisfactionRatingRecord, 
  IRestaurantRatingSummary 
} from '../../../shared/services/reviewService';
import RestaurantRatingSummaryCard from '../components/reviews/RestaurantRatingSummaryCard';
import RestaurantReviewsList from '../components/reviews/RestaurantReviewsList';
import TablePerksStrip from '../components/TablePerksStrip';
import {
  DEFAULT_DINER_PERKS,
  IDinerPerksConfig,
  resolveDinerPerks,
} from '../../../shared/domain/playzone/types';

interface IRestaurantInfo {
  id: string;
  name: string;
  cuisine: string;
  rating: number | null;
  reviewsCount: number | null;
  priceRange: string | null;
  address: string;
  city: string;
  state: string;
  country: string;
  hours: string | null;
  coverImage: string | null;
  logoUrl: string | null;
  description: string | null;
  phone: string | null;
  googleMapsUrl: string | null;
  currency: string;
  currencySymbol: string;
  facilities: string[];
}

interface IMenuCategoryItem {
  id: string;
  name: string;
  displayOrder: number;
  isActive: boolean;
}

interface IMenuItemData {
  id: string;
  name: string;
  description: string;
  categoryId: string;
  category: string;
  price: number;
  discountPrice?: number;
  imageUrl?: string;
  image?: string;
  isAvailable: boolean;
  available: boolean;
  isVeg: boolean;
  foodType?: string;
  spiceLevel?: string;
  preparationTime?: number;
  rating?: number;
}

export const RestaurantDetails: React.FC = () => {
  const { tenantId } = useParams<{ tenantId: string }>();
  const [searchParams] = useSearchParams();
  const navigate = useNavigate();

  // State reset per tenantId to prevent any cross-tenant data leakage
  const [restaurant, setRestaurant] = useState<IRestaurantInfo | null>(null);
  const [dinerPerks, setDinerPerks] = useState<IDinerPerksConfig>(DEFAULT_DINER_PERKS);
  const [categories, setCategories] = useState<IMenuCategoryItem[]>([]);
  const [menuItems, setMenuItems] = useState<IMenuItemData[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);

  // Filter & Search states
  const [promotions, setPromotions] = useState<IPromotion[]>([]);
  const [activeTab, setActiveTab] = useState<'menu' | 'reviews' | 'info'>('menu');
  const [reviews, setReviews] = useState<ISatisfactionRatingRecord[]>([]);
  const [ratingSummary, setRatingSummary] = useState<IRestaurantRatingSummary>(() => reviewService.calculateRatingSummary([]));
  const [isLoadingReviews, setIsLoadingReviews] = useState<boolean>(false);
  const [selectedCategory, setSelectedCategory] = useState<string>('All');
  const [searchQuery, setSearchQuery] = useState('');
  const [vegOnly, setVegOnly] = useState(false);
  const [nonVegOnly, setNonVegOnly] = useState(false);

  // Item details modal
  const [selectedItem, setSelectedItem] = useState<IMenuItemData | null>(null);

  const { user } = useAuth();

  // Table selection modal for Dine-In ordering
  const [isTableModalOpen, setIsTableModalOpen] = useState(false);

  const handleOrderNow = () => {
    if (!restaurant) return;
    // 1. Direct URL table parameter bypasses table modal
    const urlTable = searchParams.get('table') || searchParams.get('t');
    if (urlTable) {
      navigate(`/customer/restaurant/${restaurant.id}/menu?table=${urlTable}`);
      return;
    }
    // 2. Active session explicitly initiated from a QR scan
    const existingSession = getActiveDiningSession(restaurant.id);
    if (existingSession && existingSession.orderSource === 'qr' && (existingSession.tableNumber || existingSession.tableId)) {
      navigate(`/customer/restaurant/${restaurant.id}/menu?table=${existingSession.tableNumber || existingSession.tableId}`);
      return;
    }
    // 3. Otherwise, always prompt for table selection to prevent stale table assignments
    setIsTableModalOpen(true);
  };

  const handleSelectTable = (table: ITableData) => {
    if (!restaurant) return;
    const cleanNum = String(table.tableNumber || table.number || '').replace(/^TBL-/i, '');
    const tableId = table.tableId || table.id;

    // Release any previous browsing table if the user picked a different table
    const existingSession = getActiveDiningSession(restaurant.id);
    if (existingSession && (existingSession.tableNumber || existingSession.tableId)) {
      const prevTable = existingSession.tableNumber || existingSession.tableId;
      if (prevTable !== cleanNum && prevTable !== tableId) {
        tableService.releaseTableBrowsing(restaurant.id, prevTable, {
          sessionId: existingSession.sessionId,
          customerId: user?.uid
        }).catch(err => console.warn('Failed to release previous table browsing:', err));
      }
    }
    
    // Create new explicit dining session for this table
    const sessionId = generateSessionId();
    const session = {
      sessionId,
      restaurantId: restaurant.id,
      tenantId: restaurant.id,
      branchId: table.branchId || 'main',
      tableId: tableId,
      tableNumber: cleanNum,
      tableName: table.tableName || `Table ${cleanNum}`,
      customerId: user?.uid || '',
      orderSource: 'app' as const,
      isLocked: false,
      status: 'active' as const,
      startedAt: new Date().toISOString()
    };
    saveActiveDiningSession(session);
    syncDiningSessionToFirestore(session).catch(() => {});

    setIsTableModalOpen(false);
    navigate(`/customer/restaurant/${restaurant.id}/menu?table=${session.tableNumber}`);
  };

  const [retryTrigger, setRetryTrigger] = useState(0);

  useEffect(() => {
    let isMounted = true;
    if (!tenantId) {
      setLoadError('No restaurant specified.');
      setIsLoading(false);
      return;
    }

    setIsLoading(true);
    setLoadError(null);
    setRestaurant(null);
    setCategories([]);
    setMenuItems([]);
    setSelectedCategory('All');
    setSearchQuery('');
    setVegOnly(false);
    setNonVegOnly(false);
    setSelectedItem(null);

    const applyTenantSnapshot = (data: Record<string, any>, fallbackSummary?: IRestaurantRatingSummary) => {
      const cover = data.coverImageUrl || data.coverImage || null;
      const logo = data.logoUrl || data.logo || null;
      const name = data.restaurantName || data.name || 'Restaurant';
      const street = (data.address && data.address.street) || data.street || '';
      const city = (data.address && data.address.city) || data.city || '';
      const state = (data.address && data.address.state) || data.state || '';
      const country = (data.address && data.address.country) || data.country || 'India';
      const formattedAddress = [street, city, state, country].filter(Boolean).join(', ') || 'Address not listed';

      const hours = data.businessHours
        ? (typeof data.businessHours === 'string'
          ? data.businessHours
          : `${data.businessHours.openingTime || '09:00'} - ${data.businessHours.closingTime || '22:00'}`)
        : (data.hours || null);

      const restInfo: IRestaurantInfo = {
        id: tenantId,
        name,
        cuisine: data.cuisine || 'Dining',
        rating: typeof data.rating === 'number' && data.rating > 0 ? data.rating : null,
        reviewsCount: typeof data.reviewsCount === 'number' && data.reviewsCount > 0 ? data.reviewsCount : null,
        priceRange: data.priceRange || null,
        address: formattedAddress,
        city,
        state,
        country,
        hours,
        coverImage: cover,
        logoUrl: logo,
        description: data.description || null,
        phone: data.phone || null,
        googleMapsUrl: data.googleMapsUrl || null,
        currency: data.currency || 'INR',
        currencySymbol: data.currencySymbol || '₹',
        facilities: Array.isArray(data.facilities) ? data.facilities : []
      };

      if (fallbackSummary?.hasReviews) {
        restInfo.rating = fallbackSummary.averageRating;
        restInfo.reviewsCount = fallbackSummary.totalReviews;
      }

      if (isMounted) {
        setRestaurant(restInfo);
        setDinerPerks(resolveDinerPerks(data));
        setIsLoading(false);
      }
    };

    let currentSummary: IRestaurantRatingSummary | undefined;

    // 1. Live restaurant metadata stream (tenants/{tenantId} -> restaurants/{tenantId} fallback)
    let unsubRestFallback: (() => void) | null = null;
    const unsubTenant = onSnapshot(
      doc(db, 'tenants', tenantId),
      (tenantSnap) => {
        if (tenantSnap.exists()) {
          applyTenantSnapshot(tenantSnap.data(), currentSummary);
        } else if (!unsubRestFallback) {
          unsubRestFallback = onSnapshot(
            doc(db, 'restaurants', tenantId),
            (restSnap) => {
              if (restSnap.exists()) {
                applyTenantSnapshot(restSnap.data(), currentSummary);
              } else if (isMounted) {
                setLoadError('Restaurant profile not found.');
                setIsLoading(false);
              }
            },
            (err) => {
              console.error('[RestaurantDetails] Details load error:', err);
              if (isMounted) {
                setLoadError(getUserFriendlyError(err, 'Unable to load restaurant details. Please check your connection and try again.'));
                setIsLoading(false);
              }
            }
          );
        }
      },
      (err) => {
        console.error('[RestaurantDetails] Listener error:', err);
        if (isMounted) {
          setLoadError(getUserFriendlyError(err, 'Unable to load restaurant details. Please check your connection and try again.'));
          setIsLoading(false);
        }
      }
    );

    // 2. Live Menu Categories: restaurants/{tenantId}/menu/default/categories
    const catCol = collection(db, 'restaurants', tenantId, 'menu', 'default', 'categories');
    const unsubCats = onSnapshot(
      catCol,
      (catSnap) => {
        const catList: IMenuCategoryItem[] = [];
        catSnap.forEach((d) => {
          const cdata = d.data();
          catList.push({
            id: d.id,
            name: cdata.name || 'Category',
            displayOrder: typeof cdata.displayOrder === 'number' ? cdata.displayOrder : 99,
            isActive: cdata.isActive !== false
          });
        });
        catList.sort((a, b) => a.displayOrder - b.displayOrder);
        if (isMounted) {
          setCategories(catList.filter((c) => c.isActive));
        }
      },
      (err) => console.warn('[RestaurantDetails] Live categories warning:', err)
    );

    // 3. Live Menu Items: restaurants/{tenantId}/menu/default/items
    const itemCol = collection(db, 'restaurants', tenantId, 'menu', 'default', 'items');
    const unsubItems = onSnapshot(
      itemCol,
      (itemSnap) => {
        const itemList: IMenuItemData[] = [];
        itemSnap.forEach((d) => {
          const idata = d.data();
          const isAvailable = idata.isAvailable !== false && idata.available !== false;
          const isVeg = idata.isVeg === true || idata.veg === true || idata.foodType === 'veg' || idata.vegetarian === true;
          itemList.push({
            id: d.id,
            name: idata.name || 'Untitled Item',
            description: idata.description || '',
            categoryId: idata.categoryId || '',
            category: idata.category || '',
            price: typeof idata.price === 'number' ? idata.price : 0,
            discountPrice: typeof idata.discountPrice === 'number' ? idata.discountPrice : undefined,
            imageUrl: idata.imageUrl || idata.image || '',
            image: idata.image || idata.imageUrl || '',
            isAvailable,
            available: isAvailable,
            isVeg,
            foodType: idata.foodType || (isVeg ? 'veg' : 'non-veg'),
            spiceLevel: idata.spiceLevel || '',
            preparationTime: idata.preparationTime || idata.prepTime || 15,
            rating: typeof idata.rating === 'number' ? idata.rating : undefined
          });
        });
        if (isMounted) {
          setMenuItems(itemList);
        }
      },
      (err) => console.warn('[RestaurantDetails] Live items warning:', err)
    );

    // 4. Fetch published reviews
    reviewService.getRestaurantReviews(tenantId, { limitCount: 40 })
      .then((reviewsList) => {
        const summaryCalc = reviewService.calculateRatingSummary(reviewsList);
        currentSummary = summaryCalc;
        if (isMounted) {
          setReviews(reviewsList);
          setRatingSummary(summaryCalc);
          if (summaryCalc.hasReviews) {
            setRestaurant((prev) =>
              prev ? { ...prev, rating: summaryCalc.averageRating, reviewsCount: summaryCalc.totalReviews } : prev
            );
          }
        }
      })
      .catch((revErr) => console.warn('[RestaurantDetails] Reviews fetch warning:', revErr));

    return () => {
      isMounted = false;
      unsubTenant();
      if (unsubRestFallback) unsubRestFallback();
      unsubCats();
      unsubItems();
    };
  }, [tenantId, retryTrigger]);

  // Derived category list combining registered categories and items
  const categoryOptions = useMemo(() => {
    const list = new Set<string>();
    categories.forEach(c => list.add(c.name));
    menuItems.forEach(i => {
      if (i.category && i.category.trim()) list.add(i.category.trim());
    });
    return ['All', ...Array.from(list)];
  }, [categories, menuItems]);

  // Filtered menu items
  const filteredMenuItems = useMemo(() => {
    let list = [...menuItems];

    // Category filter: match either category name or categoryId
    if (selectedCategory !== 'All') {
      const activeCatObj = categories.find(c => c.name.toLowerCase() === selectedCategory.toLowerCase());
      const activeCatId = activeCatObj ? activeCatObj.id : null;

      list = list.filter(item => {
        const matchesName = item.category && item.category.toLowerCase() === selectedCategory.toLowerCase();
        const matchesId = activeCatId && item.categoryId === activeCatId;
        return matchesName || matchesId;
      });
    }

    // Search query: match dish name or description
    if (searchQuery.trim()) {
      const q = searchQuery.toLowerCase();
      list = list.filter(item => 
        item.name.toLowerCase().includes(q) || 
        (item.description && item.description.toLowerCase().includes(q))
      );
    }

    // Dietary filter
    if (vegOnly) {
      list = list.filter(item => item.isVeg);
    } else if (nonVegOnly) {
      list = list.filter(item => !item.isVeg);
    }

    return list;
  }, [menuItems, selectedCategory, searchQuery, vegOnly, nonVegOnly, categories]);

  // Subscribe to real-time promotions for this restaurant
  useEffect(() => {
    if (!tenantId) return;
    const unsub = promotionService.subscribeToRestaurantPromotions(tenantId, (promos) => {
      const active = promos.filter(p => isPromotionActive(p));
      setPromotions(active);
    });
    return () => unsub();
  }, [tenantId]);

  if (isLoading) {
    return <RestaurantDetailsSkeleton />;
  }

  if (loadError || !restaurant) {
    return (
      <div className="min-h-[60vh] flex flex-col items-center justify-center p-8 text-center max-w-md mx-auto space-y-4">
        <div className="w-14 h-14 bg-[#FFFFFF] border border-[#E5E7EB] rounded-2xl flex items-center justify-center text-[#16A34A]">
          <ShieldAlert className="w-7 h-7" />
        </div>
        <div className="space-y-1">
          <h3 className="text-base font-extrabold text-[#111827]">Unable to Load Restaurant</h3>
          <p className="text-xs text-[#6B7280]">{loadError || 'The requested dining venue could not be found.'}</p>
        </div>
        <div className="flex gap-2 pt-2">
          <button
            onClick={() => setRetryTrigger(prev => prev + 1)}
            className="px-4 py-2 bg-[#16A34A] hover:bg-[#166534] text-xs font-bold text-white rounded-xl transition-all cursor-pointer shadow-xs"
          >
            Retry
          </button>
          <button
            onClick={() => navigate('/customer/home')}
            className="px-4 py-2 bg-[#FFFFFF] border border-[#E5E7EB] text-xs font-bold text-[#111827] rounded-xl transition-all cursor-pointer"
          >
            Back to Restaurants
          </button>
        </div>
      </div>
    );
  }

  return (
    <div className="space-y-6 text-left max-w-5xl mx-auto pb-16">
      
      {/* 1. Hero Cover Banner */}
      <div className="h-60 md:h-72 w-full relative rounded-3xl overflow-hidden shadow-md border border-[#E5E7EB] bg-gradient-to-br from-slate-900 via-slate-950 to-slate-900 flex items-center justify-center">
        {restaurant.coverImage ? (
          <img src={restaurant.coverImage} alt={restaurant.name} className="h-full w-full object-cover" />
        ) : (
          <div className="text-center p-6 space-y-2">
            <div className="w-16 h-16 rounded-2xl bg-[#16A34A]/20 border border-[#16A34A]/40 flex items-center justify-center text-[#16A34A] mx-auto mb-2">
              <Utensils className="w-8 h-8" />
            </div>
            <h1 className="text-2xl md:text-3xl font-display font-extrabold text-white tracking-wide">{restaurant.name}</h1>
            <p className="text-xs text-slate-300 font-medium">{restaurant.cuisine}</p>
          </div>
        )}
        <div className="absolute inset-0 bg-gradient-to-t from-slate-950 via-slate-950/40 to-transparent pointer-events-none" />
        
        {/* Back Navigation Button */}
        <button 
          onClick={() => navigate(-1)}
          className="absolute top-4 left-4 w-10 h-10 bg-white/90 hover:bg-white border border-[#E5E7EB] rounded-2xl flex items-center justify-center text-[#111827] hover:text-[#16A34A] transition-all shadow-md z-20 cursor-pointer"
          title="Back"
        >
          <ArrowLeft className="w-4.5 h-4.5" />
        </button>
      </div>

      {/* 2. Restaurant Basic Info Section */}
      <div className="flex flex-col md:flex-row justify-between items-start gap-4 p-4 sm:p-6 bg-white border border-[#E5E7EB] rounded-3xl relative -mt-16 mx-2 sm:mx-4 z-10 shadow-sm">
        <div className="flex items-start space-x-3.5 sm:space-x-4 min-w-0">
          <div className="w-14 h-14 sm:w-16 sm:h-16 bg-[#FFFFFF] border border-[#E5E7EB] rounded-2xl overflow-hidden shrink-0 flex items-center justify-center text-[#16A34A] font-display font-extrabold text-xl shadow-inner">
            {restaurant.logoUrl ? (
              <img src={restaurant.logoUrl} alt={restaurant.name} className="h-full w-full object-cover" />
            ) : (
              <span>{restaurant.name.charAt(0).toUpperCase()}</span>
            )}
          </div>
          <div className="space-y-1 min-w-0">
            <h2 className="text-lg sm:text-xl font-display font-extrabold text-[#111827] truncate" title={restaurant.name}>{restaurant.name}</h2>
            <div className="flex flex-wrap items-center gap-1.5 sm:gap-2 text-xs text-[#6B7280] font-semibold">
              <span>{restaurant.cuisine}</span>
              {restaurant.priceRange && (
                <>
                  <span>•</span>
                  <span>{restaurant.priceRange}</span>
                </>
              )}
              {restaurant.rating !== null && (
                <>
                  <span>•</span>
                  <button 
                    type="button"
                    onClick={() => setActiveTab('reviews')}
                    className="text-[#111827] hover:text-[#16A34A] flex items-center gap-0.5 font-bold cursor-pointer transition-colors"
                    title="View reviews and ratings"
                  >
                    <Star className="w-3.5 h-3.5 text-[#F4B942] fill-current" /> {restaurant.rating}
                    {restaurant.reviewsCount !== null && ` (${restaurant.reviewsCount})`}
                  </button>
                </>
              )}
            </div>
            <div className="flex items-center text-xs text-[#888888] font-medium pt-0.5 truncate">
              <MapPin className="w-3.5 h-3.5 text-[#16A34A] mr-1 shrink-0" />
              <span className="truncate max-w-md">{restaurant.address}</span>
            </div>
          </div>
        </div>

        {/* Action Buttons */}
        <div className="flex flex-col sm:flex-row flex-wrap items-stretch sm:items-center gap-2 sm:gap-2.5 w-full md:w-auto pt-2 md:pt-0">
          {restaurant.googleMapsUrl && (
            <a 
              href={restaurant.googleMapsUrl}
              target="_blank" 
              rel="noopener noreferrer"
              className="min-h-[44px] px-4 py-2.5 bg-[#FFFFFF] border border-[#E5E7EB] hover:border-[#16A34A]/40 active:scale-98 text-xs font-bold text-[#16A34A] rounded-xl flex items-center justify-center gap-1.5 transition-all cursor-pointer shadow-xs"
            >
              <MapPin className="w-3.5 h-3.5" />
              <span>View on Maps</span>
              <ExternalLink className="w-3 h-3 text-[#16A34A]/70" />
            </a>
          )}
          <Button 
            onClick={() => navigate(`/customer/booking?tenantId=${restaurant.id}`)}
            className="min-h-[44px] px-4 py-2.5 bg-[#FFFFFF] border border-[#E5E7EB] hover:border-[#16A34A]/40 active:scale-98 text-xs font-extrabold text-[#111827] rounded-xl flex items-center justify-center gap-1.5 transition-all shadow-xs cursor-pointer"
          >
            <Calendar className="w-3.5 h-3.5 text-[#16A34A]" /> Book Table
          </Button>
          <Button 
            onClick={handleOrderNow}
            className="min-h-[44px] px-5 py-2.5 bg-[#16A34A] hover:bg-[#166534] active:scale-98 text-white font-extrabold rounded-xl flex items-center justify-center gap-1.5 transition-all text-xs shadow-xs cursor-pointer"
          >
            <Coffee className="w-3.5 h-3.5" /> Order Now
          </Button>
        </div>
      </div>

      {/* 2.a. Table Perks Strip (Free Wi-Fi, Instagram & Play Zone) */}
      {(dinerPerks.wifiEnabled || dinerPerks.instagramUrl || dinerPerks.playZoneEnabled) && (
        <div className="mx-2 sm:mx-4 p-3.5 sm:px-5 bg-white border border-[#E5E7EB] rounded-2xl shadow-xs flex flex-col sm:flex-row sm:items-center justify-between gap-2">
          <span className="text-xs font-extrabold text-[#111827]">
            Guest Wi-Fi, Social &amp; Play Zone
          </span>
          <TablePerksStrip
            tenantId={restaurant.id}
            perks={dinerPerks}
            restaurantName={restaurant.name}
            tableNumber={searchParams.get('table') || searchParams.get('t') || undefined}
            compact
          />
        </div>
      )}

      {/* 2.b. Active Promotional Banner for this Restaurant */}
      {promotions.length > 0 && (
        <div className="mx-2 sm:mx-4 p-3.5 sm:p-4 bg-gradient-to-r from-[#FFF8F5] via-[#FFFDFB] to-[#FFF8F5] border border-[#D94F2B]/30 rounded-2xl shadow-xs text-left">
          <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
            <div className="flex items-start sm:items-center gap-3">
              <div className="w-9 h-9 rounded-xl bg-[#FAF8F4] border border-[#D8DDD6] flex items-center justify-center text-[#D94F2B] shrink-0">
                <Sparkles className="w-4 h-4 animate-pulse" />
              </div>
              <div className="space-y-0.5">
                <div className="flex flex-wrap items-center gap-2">
                  <span className="text-[10px] font-black uppercase tracking-wider bg-[#D94F2B] text-white px-2 py-0.5 rounded-md shadow-xs">
                    {promotions[0].badgeText || (promotions[0].type === 'bogo' ? 'BUY 1 GET 1' : `${promotions[0].value}% OFF`)}
                  </span>
                  <span className="text-xs sm:text-sm font-extrabold text-[#202820]">
                    {promotions[0].name}
                  </span>
                  {(promotions[0].code || promotions[0].couponCode) && (
                    <button
                      type="button"
                      onClick={() => {
                        const codeVal = promotions[0].code || promotions[0].couponCode || '';
                        navigator.clipboard.writeText(codeVal);
                        toast.success(`Coupon "${codeVal}" copied!`);
                      }}
                      className="inline-flex items-center gap-1 text-[10px] font-extrabold text-[#D94F2B] bg-white hover:bg-[#FAF8F4] px-2 py-0.5 rounded-md border border-[#D94F2B]/30 transition-all cursor-pointer active:scale-95"
                      title="Copy promo code"
                    >
                      <Tag className="w-3 h-3" />
                      <span>CODE: {promotions[0].code || promotions[0].couponCode}</span>
                    </button>
                  )}
                </div>
                <p className="text-[11px] text-[#5F675F] line-clamp-1">
                  {promotions[0].description}
                  {promotions[0].minOrderValue ? ` • Min Order: ₹${promotions[0].minOrderValue}` : ''}
                  {promotions[0].maxDiscountAmount ? ` • Max Discount: ₹${promotions[0].maxDiscountAmount}` : ''}
                </p>
              </div>
            </div>

            <Button
              onClick={handleOrderNow}
              className="bg-[#D94F2B] hover:bg-[#C2411F] text-white text-xs font-extrabold px-3 py-1.5 rounded-xl shrink-0 self-start sm:self-auto cursor-pointer"
            >
              Order &amp; Apply
            </Button>
          </div>
        </div>
      )}

      {/* 3. Section Tabs */}
      <div className="flex space-x-2 border-b border-[#E5E7EB] px-4 overflow-x-auto scrollbar-none">
        {[
          { key: 'menu', label: `Menu (${menuItems.length})`, icon: Utensils },
          { key: 'reviews', label: `Reviews & Ratings (${reviews.length})`, icon: Star },
          { key: 'info', label: 'Info & Facilities', icon: Compass }
        ].map(tab => (
          <button
            key={tab.key}
            onClick={() => setActiveTab(tab.key as any)}
            className={`px-4 py-3 text-xs font-extrabold flex items-center gap-2 border-b-2 transition-all cursor-pointer whitespace-nowrap shrink-0 ${
              activeTab === tab.key 
                ? 'border-[#16A34A] text-[#16A34A]' 
                : 'border-transparent text-[#6B7280] hover:text-[#111827]'
            }`}
          >
            <tab.icon className="w-4 h-4" />
            <span>{tab.label}</span>
          </button>
        ))}
      </div>

      {/* 4. Tab Contents Panel */}
      <div className="px-4">
        
        {/* TAB 1: MENU */}
        {activeTab === 'menu' && (
          <div className="space-y-6">
            
            {/* Search and Dietary Filter Bar */}
            <div className="flex flex-col md:flex-row gap-3 items-center justify-between">
              {/* Search Bar */}
              <div className="relative w-full md:w-80">
                <Search className="absolute left-3.5 top-1/2 -translate-y-1/2 w-4 h-4 text-[#6B7280]" />
                <input 
                  type="text" 
                  placeholder="Search dishes..."
                  value={searchQuery}
                  onChange={(e) => setSearchQuery(e.target.value)}
                  className="w-full pl-10 pr-4 py-2.5 bg-white border border-[#E5E7EB] rounded-xl text-xs text-[#111827] placeholder:text-[#888888] focus:outline-none focus:border-[#16A34A]/50 transition-all shadow-xs"
                />
                {searchQuery && (
                  <button 
                    onClick={() => setSearchQuery('')}
                    className="absolute right-3 top-1/2 -translate-y-1/2 text-[#888888] hover:text-[#111827]"
                  >
                    <X className="w-3.5 h-3.5" />
                  </button>
                )}
              </div>

              {/* Dietary Toggles */}
              <div className="flex items-center space-x-2 w-full md:w-auto">
                <button
                  onClick={() => { setVegOnly(v => !v); setNonVegOnly(false); }}
                  className={`px-3 py-1.5 rounded-full border text-xs font-bold transition-all cursor-pointer flex items-center gap-1.5 ${
                    vegOnly 
                      ? 'bg-[#22A06B] border-[#22A06B] text-white' 
                      : 'bg-white border-[#E5E7EB] text-[#6B7280] hover:border-[#22A06B]/50'
                  }`}
                >
                  <span className="w-2 h-2 rounded-full bg-[#22A06B]" />
                  <span>Veg Only</span>
                </button>
                <button
                  onClick={() => { setNonVegOnly(v => !v); setVegOnly(false); }}
                  className={`px-3 py-1.5 rounded-full border text-xs font-bold transition-all cursor-pointer flex items-center gap-1.5 ${
                    nonVegOnly 
                      ? 'bg-[#16A34A] border-[#16A34A] text-white' 
                      : 'bg-white border-[#E5E7EB] text-[#6B7280] hover:border-[#16A34A]/50'
                  }`}
                >
                  <span className="w-2 h-2 rounded-full bg-[#16A34A]" />
                  <span>Non-Veg Only</span>
                </button>
              </div>
            </div>

            {/* Category Pills Bar */}
            {categoryOptions.length > 1 && (
              <div className="flex space-x-2 overflow-x-auto pb-2 scrollbar-none">
                {categoryOptions.map(catName => (
                  <button
                    key={catName}
                    onClick={() => setSelectedCategory(catName)}
                    className={`px-4 py-2 rounded-full border text-xs font-extrabold whitespace-nowrap transition-all cursor-pointer shadow-xs ${
                      selectedCategory === catName 
                        ? 'bg-[#16A34A] border-[#16A34A] text-white' 
                        : 'bg-white border-[#E5E7EB] text-[#111827] hover:border-[#16A34A]/40'
                    }`}
                  >
                    {catName}
                  </button>
                ))}
              </div>
            )}

            {/* Menu Items Grid */}
            {filteredMenuItems.length === 0 ? (
              <div className="py-16 text-center border-2 border-dashed border-[#E5E7EB] rounded-3xl bg-white p-8 space-y-3 shadow-xs">
                <div className="w-12 h-12 bg-[#FFFFFF] border border-[#E5E7EB] rounded-2xl flex items-center justify-center text-[#16A34A] mx-auto">
                  <Utensils className="w-6 h-6" />
                </div>
                <div className="space-y-1">
                  <h4 className="text-sm font-extrabold text-[#111827]">
                    {menuItems.length === 0 
                      ? "This restaurant hasn't published its menu yet." 
                      : "No dishes match your selected filter."}
                  </h4>
                  <p className="text-xs text-[#6B7280] max-w-sm mx-auto">
                    {menuItems.length === 0 
                      ? "Please check back soon or explore our other verified dining venues." 
                      : "Try clearing search or selecting 'All' categories to see more options."}
                  </p>
                </div>
                {(selectedCategory !== 'All' || searchQuery || vegOnly || nonVegOnly) && (
                  <button 
                    onClick={() => { setSelectedCategory('All'); setSearchQuery(''); setVegOnly(false); setNonVegOnly(false); }}
                    className="px-4 py-2 bg-[#FFFFFF] border border-[#E5E7EB] text-xs font-bold text-[#16A34A] rounded-xl transition-all cursor-pointer"
                  >
                    Reset Filter
                  </button>
                )}
              </div>
            ) : (
              <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
                {filteredMenuItems.map(item => {
                  const rawItemRating = Number((item as any).rating ?? (item as any).avgRating ?? 0);
                  const starRatingLabel =
                    Number.isFinite(rawItemRating) && rawItemRating > 0
                      ? `${Math.min(5, rawItemRating).toFixed(1).replace(/\.0$/, '')}★`
                      : null;

                  return (
                    <Card
                      key={item.id}
                      onClick={() => setSelectedItem(item)}
                      className={`bg-white border border-[#E5E7EB] hover:border-[#16A34A]/40 rounded-2xl p-3 flex items-stretch gap-3 shadow-xs hover:shadow-md transition-all cursor-pointer relative group ${
                        !item.isAvailable ? 'opacity-60' : ''
                      }`}
                    >
                      {/* Left: Square Item Image */}
                      <div className="w-24 h-24 sm:w-28 sm:h-28 rounded-xl overflow-hidden relative bg-gradient-to-br from-slate-900 via-slate-950 to-slate-900 flex items-center justify-center shrink-0 self-center">
                        {(item.imageUrl || item.image) ? (
                          <img
                            src={item.imageUrl || item.image}
                            alt={item.name}
                            loading="lazy"
                            className="h-full w-full object-cover group-hover:scale-105 transition-transform duration-300"
                          />
                        ) : (
                          <div className="flex flex-col items-center justify-center text-center p-2 text-white">
                            <Utensils className="w-5 h-5 text-[#16A34A] mb-1" />
                            <span className="text-[9px] text-slate-300 font-bold truncate max-w-[80px]">{item.category || 'Specialty'}</span>
                          </div>
                        )}

                        {!item.isAvailable && (
                          <div className="absolute inset-0 bg-black/60 flex items-center justify-center p-1">
                            <span className="text-white text-[9px] font-extrabold bg-[#111827]/90 px-2 py-0.5 rounded uppercase">
                              Sold Out
                            </span>
                          </div>
                        )}
                      </div>

                      {/* Right: Name + x★ Rating, Description, Price & Order */}
                      <div className="flex-1 min-w-0 flex flex-col justify-between gap-2 text-left">
                        <div className="space-y-1">
                          <div className="flex items-start justify-between gap-2">
                            <div className="flex items-start gap-1.5 min-w-0">
                              <span
                                className={`inline-flex items-center justify-center w-3.5 h-3.5 border rounded-xs shrink-0 mt-0.5 ${
                                  item.isVeg ? 'border-[#22A06B]' : 'border-[#16A34A]'
                                }`}
                              >
                                <span className={`w-1.5 h-1.5 rounded-full ${item.isVeg ? 'bg-[#22A06B]' : 'bg-[#16A34A]'}`} />
                              </span>
                              <h4 className="text-xs sm:text-sm font-extrabold text-[#111827] line-clamp-2 leading-snug">
                                {item.name}
                              </h4>
                            </div>

                            {starRatingLabel && (
                              <span className="inline-flex items-center shrink-0 px-1.5 py-0.5 rounded-md bg-amber-50 border border-amber-200 text-amber-800 text-[10px] font-extrabold tabular-nums">
                                {starRatingLabel}
                              </span>
                            )}
                          </div>

                          {item.description && (
                            <p className="text-[11px] text-[#6B7280] line-clamp-2 font-medium leading-snug">
                              {item.description}
                            </p>
                          )}
                        </div>

                        <div className="flex items-center justify-between pt-1.5 border-t border-[#E5E7EB]/70 text-xs">
                          <span className="text-xs sm:text-sm font-extrabold text-[#111827] tabular-nums">
                            {formatPrice(item.price, restaurant.currency || 'INR')}
                          </span>
                          <button
                            type="button"
                            onClick={(e) => {
                              e.stopPropagation();
                              if (item.isAvailable) {
                                handleOrderNow();
                              }
                            }}
                            disabled={!item.isAvailable}
                            className={`text-xs font-extrabold px-3 py-1 rounded-xl transition-all ${
                              item.isAvailable
                                ? 'bg-[#16A34A] hover:bg-[#166534] text-white cursor-pointer'
                                : 'text-[#888888] bg-[#F3F4F6] cursor-not-allowed'
                            }`}
                          >
                            {item.isAvailable ? '+ ADD' : 'Unavailable'}
                          </button>
                        </div>
                      </div>
                    </Card>
                  );
                })}
              </div>
            )}

          </div>
        )}

        {/* TAB 2: INFO & FACILITIES */}
        {activeTab === 'info' && (
          <div className="space-y-6 bg-white border border-[#E5E7EB] rounded-3xl p-6 shadow-xs text-left">
            {restaurant.description && (
              <div className="space-y-2">
                <h4 className="text-xs font-extrabold uppercase text-[#111827] tracking-wider">About the Restaurant</h4>
                <p className="text-xs text-[#6B7280] leading-relaxed font-medium">{restaurant.description}</p>
              </div>
            )}
            
            <hr className="border-[#E5E7EB]" />
            
            {/* Contact & Hours Grid */}
            <div className="grid grid-cols-1 md:grid-cols-2 gap-4 text-xs font-semibold text-[#111827]">
              {restaurant.hours && (
                <div className="flex items-center space-x-3">
                  <Clock className="w-4.5 h-4.5 text-[#16A34A] shrink-0" />
                  <span>Operating Hours: {restaurant.hours}</span>
                </div>
              )}
              <div className="flex items-center space-x-3">
                <MapPin className="w-4.5 h-4.5 text-[#16A34A] shrink-0" />
                <span>{restaurant.address}</span>
              </div>
              {restaurant.phone && (
                <div className="flex items-center space-x-3">
                  <Phone className="w-4.5 h-4.5 text-[#16A34A] shrink-0" />
                  <span>Contact: {restaurant.phone}</span>
                </div>
              )}
            </div>

            {/* Facilities / Amenities */}
            {restaurant.facilities.length > 0 && (
              <>
                <hr className="border-[#E5E7EB]" />
                <div className="space-y-3">
                  <h4 className="text-xs font-extrabold uppercase text-[#111827] tracking-wider">Amenities & Features</h4>
                  <div className="grid grid-cols-2 sm:grid-cols-3 gap-2.5">
                    {restaurant.facilities.map((fac, i) => (
                      <div key={i} className="flex items-center space-x-2 text-xs text-[#111827] font-semibold bg-[#FFFFFF] border border-[#E5E7EB] p-2.5 rounded-xl">
                        <Check className="w-3.5 h-3.5 text-[#16A34A] shrink-0" />
                        <span>{fac}</span>
                      </div>
                    ))}
                  </div>
                </div>
              </>
            )}

            {/* Location & Directions */}
            {restaurant.googleMapsUrl && (
              <>
                <hr className="border-[#E5E7EB]" />
                <div className="space-y-3">
                  <h4 className="text-xs font-extrabold uppercase text-[#111827] tracking-wider">Location & Navigation</h4>
                  <div className="p-4 bg-[#FFFFFF] border border-[#E5E7EB] rounded-2xl flex flex-col sm:flex-row items-center justify-between gap-4">
                    <div className="flex items-center space-x-3">
                      <MapPin className="w-6 h-6 text-[#16A34A] shrink-0" />
                      <div>
                        <span className="text-xs font-extrabold text-[#111827] block">{restaurant.name}</span>
                        <span className="text-[11px] text-[#6B7280] block mt-0.5">{restaurant.address}</span>
                      </div>
                    </div>
                    <a
                      href={restaurant.googleMapsUrl}
                      target="_blank"
                      rel="noopener noreferrer"
                      className="px-4 py-2 bg-[#16A34A] hover:bg-[#166534] text-xs font-extrabold text-white rounded-xl flex items-center gap-1.5 transition-all shadow-xs"
                    >
                      <span>Open in Google Maps</span>
                      <ExternalLink className="w-3 h-3" />
                    </a>
                  </div>
                </div>
              </>
            )}
          </div>
        )}

        {/* TAB 3: REVIEWS & RATINGS */}
        {activeTab === 'reviews' && (
          <div className="grid grid-cols-1 lg:grid-cols-12 gap-8 items-start py-4">
            <div className="lg:col-span-5">
              <RestaurantRatingSummaryCard
                summary={ratingSummary}
                restaurantName={restaurant.name}
              />
            </div>
            <div className="lg:col-span-7">
              <RestaurantReviewsList
                reviews={reviews}
                isLoading={isLoadingReviews}
              />
            </div>
          </div>
        )}

      </div>

      {/* 5. Item Details Modal */}
      {selectedItem && (
        <Modal
          isOpen={!!selectedItem}
          onClose={() => setSelectedItem(null)}
          title={selectedItem.name}
          className="max-w-lg"
        >
          <div className="space-y-4 text-left text-xs">
            {/* Dish Image */}
            {(selectedItem.imageUrl || selectedItem.image) ? (
              <div className="w-full h-48 rounded-2xl overflow-hidden bg-slate-900 border border-[#E5E7EB]">
                <img 
                  src={selectedItem.imageUrl || selectedItem.image} 
                  alt={selectedItem.name} 
                  className="w-full h-full object-cover" 
                />
              </div>
            ) : (
              <div className="w-full h-32 rounded-2xl bg-[#FFFFFF] border border-[#E5E7EB] flex flex-col items-center justify-center text-[#16A34A]">
                <Utensils className="w-8 h-8 mb-1" />
                <span className="text-[11px] font-bold text-[#111827]">{selectedItem.category || 'Specialty Dish'}</span>
              </div>
            )}

            {/* Dish Title & Price */}
            <div className="flex justify-between items-start gap-3">
              <div className="space-y-1">
                <h3 className="text-base font-extrabold text-[#111827]">{selectedItem.name}</h3>
                <div className="flex items-center space-x-2 text-[11px] font-bold">
                  <span className={`px-2 py-0.5 rounded-full text-[10px] ${selectedItem.isVeg ? 'bg-[#22A06B]/15 text-[#22A06B]' : 'bg-[#16A34A]/15 text-[#16A34A]'}`}>
                    {selectedItem.isVeg ? 'Vegetarian' : 'Non-Vegetarian'}
                  </span>
                  {selectedItem.category && (
                    <span className="text-[#6B7280]">{selectedItem.category}</span>
                  )}
                </div>
              </div>
              <div className="text-right shrink-0">
                <span className="text-base font-extrabold text-[#16A34A]">
                  {formatPrice(selectedItem.price, restaurant.currency || 'INR')}
                </span>
              </div>
            </div>

            {/* Description */}
            {selectedItem.description && (
              <p className="text-xs text-[#6B7280] leading-relaxed font-medium">
                {selectedItem.description}
              </p>
            )}

            {/* Preparation Details */}
            <div className="flex items-center gap-4 py-2 border-y border-[#E5E7EB] text-[11px] text-[#6B7280]">
              <span className="flex items-center gap-1 font-semibold">
                <Clock className="w-3.5 h-3.5 text-[#16A34A]" />
                {selectedItem.preparationTime ? `${selectedItem.preparationTime} mins preparation` : 'Freshly made'}
              </span>
              {selectedItem.spiceLevel && (
                <span className="flex items-center gap-1 font-semibold">
                  <Flame className="w-3.5 h-3.5 text-[#16A34A]" />
                  Spice: {selectedItem.spiceLevel}
                </span>
              )}
            </div>

            {/* Availability / Order Action */}
            <div className="pt-2">
              {selectedItem.isAvailable ? (
                <button
                  onClick={() => {
                    setSelectedItem(null);
                    handleOrderNow();
                  }}
                  className="w-full py-3 bg-[#16A34A] hover:bg-[#166534] text-white font-extrabold rounded-xl transition-all shadow-xs flex items-center justify-center gap-2 cursor-pointer"
                >
                  <Coffee className="w-4 h-4" />
                  <span>Order in Full Menu</span>
                  <ChevronRight className="w-4 h-4" />
                </button>
              ) : (
                <div className="p-3 bg-slate-100 rounded-xl text-center text-xs font-bold text-slate-500">
                  This dish is currently out of stock or unavailable.
                </div>
              )}
            </div>
          </div>
        </Modal>
      )}

      {restaurant && (
        <TableSelectionModal
          isOpen={isTableModalOpen}
          onClose={() => setIsTableModalOpen(false)}
          tenantId={restaurant.id}
          restaurantName={restaurant.name}
          branchId="main"
          onSelectTable={handleSelectTable}
        />
      )}

    </div>
  );
};

export default RestaurantDetails;
