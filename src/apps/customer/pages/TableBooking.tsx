import React, { useState, useEffect, useMemo } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { collection, getDocs, doc, setDoc, deleteDoc, updateDoc, onSnapshot, query, where, runTransaction } from 'firebase/firestore';
import { db } from '../../../config/firebase';
import { useAuth } from '../../../context/AuthContext';
import { 
  Calendar, Users, Clock, CheckCircle2, ArrowLeft, MapPin, Sparkles, 
  Search, AlertCircle, Trash2, Edit2, Navigation, Lock, Utensils, 
  ShieldCheck, Heart, Repeat, FileText, Star, LayoutGrid, UserCheck,
  ChevronRight, ExternalLink
} from 'lucide-react';
import toast from 'react-hot-toast';
import { useToastStore } from '../../../components/ui/Toast/Toast';
import { getUserFriendlyError } from '../../../shared/utils/userFriendlyError';

const showFeedback = (msg: string, type: 'success' | 'error') => {
  if (type === 'success') {
    toast.success(msg);
  } else {
    toast.error(msg);
  }
  try {
    useToastStore.getState().addToast(msg, type);
  } catch (_) {}
};

const HYDERABAD_AREAS = [
  'Jubilee Hills', 'Banjara Hills', 'Hitech City', 'Gachibowli', 'Madhapur', 
  'Tolichowki', 'RTC X Road', 'RTC X Roads', 'Chikkadpally', 'Secunderabad', 
  'Ramgopalpet', 'Madeenaguda', 'Kukatpally', 'Miyapur', 'Begumpet', 
  'Charminar', 'Nallakunta', 'Ameerpet', 'Kondapur', 'Dilsukhnagar',
  'Himayatnagar', 'Somajiguda', 'Abids', 'Mehdipatnam'
];

function extractAreaFromAddress(street: string, fallbackCity: string): string {
  if (!street || typeof street !== 'string') return fallbackCity;
  for (const area of HYDERABAD_AREAS) {
    if (new RegExp(`\\b${area.replace(/\s+/g, '\\s+')}\\b`, 'i').test(street)) {
      if (area.toLowerCase() === 'rtc x roads') return 'RTC X Road';
      return area;
    }
  }
  const parts = street.split(',').map(p => p.trim()).filter(Boolean);
  if (parts.length > 1) {
    const candidate = parts[parts.length - 1];
    if (candidate.length < 35 && !/\d{5,6}/.test(candidate)) {
      return candidate;
    }
  }
  return fallbackCity;
}

function formatCuisines(cuisineInput?: string | string[] | null): string {
  if (!cuisineInput) return '';
  let parts: string[] = [];
  if (Array.isArray(cuisineInput)) {
    parts = cuisineInput.map(p => String(p).trim()).filter(Boolean);
  } else if (typeof cuisineInput === 'string') {
    parts = cuisineInput
      .split(/[/,]/)
      .map(p => p.trim())
      .filter(Boolean);
  }
  if (parts.length === 0) return '';
  return parts.slice(0, 3).join(' · ');
}

function formatLocalityCity(area?: string | null, city?: string | null): string {
  const rawCity = (city || 'Hyderabad').trim();
  const c = rawCity.split(',')[0].trim() || 'Hyderabad';
  if (!area || area === 'All Areas' || area.toLowerCase() === c.toLowerCase()) {
    return c;
  }
  const cleanArea = area.replace(new RegExp(`,?\\s*${c}$`, 'i'), '').trim();
  if (!cleanArea || cleanArea.toLowerCase() === c.toLowerCase()) {
    return c;
  }
  return `${cleanArea}, ${c}`;
}

function formatDisplayDate(dateStr: string): string {
  if (!dateStr) return '';
  try {
    const [year, month, day] = dateStr.split('-').map(Number);
    const d = new Date(year, month - 1, day);
    return d.toLocaleDateString('en-US', { weekday: 'short', day: 'numeric', month: 'short', year: 'numeric' });
  } catch {
    return dateStr;
  }
}

export function parseTimeToMinutes(timeStr: string): number {
  if (!timeStr) return -1;
  const cleaned = timeStr.trim().toUpperCase();
  const isPm = cleaned.includes('PM');
  const isAm = cleaned.includes('AM');
  const parts = cleaned.replace(/[APM\s]/g, '').split(':');
  if (parts.length < 2) return -1;
  let hours = parseInt(parts[0], 10);
  const minutes = parseInt(parts[1], 10);
  if (isNaN(hours) || isNaN(minutes)) return -1;
  if (isPm && hours < 12) hours += 12;
  if (isAm && hours === 12) hours = 0;
  return hours * 60 + minutes;
}

export function formatMinutesTo12Hour(minutes: number): string {
  let hours = Math.floor(minutes / 60) % 24;
  const mins = minutes % 60;
  const ampm = hours >= 12 ? 'PM' : 'AM';
  hours = hours % 12;
  if (hours === 0) hours = 12;
  return `${hours}:${mins < 10 ? '0' : ''}${mins} ${ampm}`;
}

export interface ITableOption {
  id: string;
  tableNumber: string;
  tableName?: string;
  capacity: number;
  section?: string;
  zone?: string;
  isActive: boolean;
  status: string;
}

const DEFAULT_BOOKING_CONFIG = {
  supportsSeatPreference: false,
  supportedSeatZones: [] as string[],
  availableTimeSlots: ['12:00 PM', '1:00 PM', '7:00 PM', '8:00 PM', '9:00 PM'],
  maxGuests: 8
};

export const TableBooking: React.FC = () => {
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const { user, ensureGuestAuth } = useAuth();

  useEffect(() => {
    ensureGuestAuth().catch((err) => {
      console.warn('[TableBooking] Background guest auth init warning:', err);
    });
  }, []);
  
  const queryTenantId = searchParams.get('tenantId') || '';

  // Data Loading States
  const [allRestaurants, setAllRestaurants] = useState<any[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [searchQuery, setSearchQuery] = useState('');
  
  // Selection Form States
  const [selectedRest, setSelectedRest] = useState<any | null>(null);
  const [imgError, setImgError] = useState(false);
  const [guestsCount, setGuestsCount] = useState<number>(2);
  const [bookDate, setBookDate] = useState<string>(() => {
    const tomorrow = new Date();
    tomorrow.setDate(tomorrow.getDate() + 1);
    return tomorrow.toISOString().split('T')[0];
  });
  const [selectedTime, setSelectedTime] = useState<string>('');
  const [isCustomTime, setIsCustomTime] = useState<boolean>(false);
  const [customTimeInput, setCustomTimeInput] = useState<string>('19:30');
  const [customTimeError, setCustomTimeError] = useState<string | null>(null);
  const [seatingPreference, setSeatingPreference] = useState<string>('');
  const [specialNotes, setSpecialNotes] = useState<string>('');

  // Step E: Table Selection States
  const [restaurantTables, setRestaurantTables] = useState<ITableOption[]>([]);
  const [selectedTable, setSelectedTable] = useState<ITableOption | null>(null);
  const [isLoadingTables, setIsLoadingTables] = useState(false);
  const [existingReservationsForDate, setExistingReservationsForDate] = useState<any[]>([]);

  // Editing existing booking states
  const [isModifying, setIsModifying] = useState(false);
  const [modifyingBookingId, setModifyingBookingId] = useState<string>('');

  // Processing & Success states
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [bookingConfirmed, setBookingConfirmed] = useState<any | null>(null);

  // Active Customer Reservations State (persisted & synced real-time)
  const [customerReservations, setCustomerReservations] = useState<any[]>(() => {
    try {
      return JSON.parse(localStorage.getItem('spiral_dine_customer_reservations') || '[]');
    } catch {
      return [];
    }
  });

  // Keep reservations visible until dining is completed/finished or until the booking is cancelled/rejected
  const activeReservations = useMemo(() => {
    return customerReservations.filter((res: any) => {
      const s = (res?.status || 'pending').toLowerCase();
      return (
        s !== 'completed' &&
        s !== 'finished' &&
        s !== 'cancelled' &&
        s !== 'rejected'
      );
    });
  }, [customerReservations]);

  // Real-time listener for customer reservations (both Firestore customer records and central restaurant updates)
  useEffect(() => {
    const unsubs: (() => void)[] = [];
    const localKey = 'spiral_dine_customer_reservations';

    // 1. Initial read from local storage
    let initialList: any[] = [];
    try {
      initialList = JSON.parse(localStorage.getItem(localKey) || '[]');
      if (Array.isArray(initialList) && initialList.length > 0) {
        setCustomerReservations(initialList);
      }
    } catch (_) {}

    // 2. Real-time Firestore customer reservations listener
    if (user?.uid) {
      try {
        const custColRef = collection(db, 'customers', user.uid, 'reservations');
        const unsubCust = onSnapshot(custColRef, (snapshot) => {
          const fetched: any[] = [];
          snapshot.forEach(d => {
            fetched.push({ id: d.id, ...d.data() });
          });
          if (fetched.length > 0) {
            setCustomerReservations(prev => {
              const map = new Map<string, any>();
              prev.forEach(item => { if (item?.id) map.set(item.id, item); });
              fetched.forEach(item => { if (item?.id) map.set(item.id, { ...(map.get(item.id) || {}), ...item }); });
              const merged = Array.from(map.values());
              try {
                localStorage.setItem(localKey, JSON.stringify(merged));
              } catch (_) {}
              return merged;
            });
          }
        }, (err) => {
          console.warn('[TableBooking] Customer reservations listener error:', err);
        });
        unsubs.push(unsubCust);
      } catch (e) {
        console.warn('[TableBooking] Error setting customer reservations listener:', e);
      }
    }

    // 3. For every reservation in state/local storage, subscribe directly to the central restaurant reservation doc
    // This guarantees that table assignments, waiter allocations, and acceptance from the Owner Dashboard reflect in real time!
    const subscribedDocIds = new Set<string>();
    const attachRestaurantDocListener = (resItem: any) => {
      if (!resItem?.id || !resItem?.restaurantId || subscribedDocIds.has(resItem.id)) return;
      subscribedDocIds.add(resItem.id);

      try {
        const restDocRef = doc(db, 'restaurants', resItem.restaurantId, 'reservations', resItem.id);
        const unsubRestDoc = onSnapshot(restDocRef, (snap) => {
          if (snap.exists()) {
            const data = { id: snap.id, ...snap.data() };
            setCustomerReservations(prev => {
              const updated = prev.map(item => item.id === data.id ? { ...item, ...data } : item);
              if (!prev.some(item => item.id === data.id)) {
                updated.unshift(data);
              }
              try {
                localStorage.setItem(localKey, JSON.stringify(updated));
              } catch (_) {}
              return updated;
            });
          }
        }, (err) => {
          console.warn('[TableBooking] Restaurant reservation doc listener error:', err);
        });
        unsubs.push(unsubRestDoc);
      } catch (e) {
        console.warn('[TableBooking] Failed to attach rest reservation listener:', e);
      }
    };

    initialList.forEach(attachRestaurantDocListener);

    return () => {
      unsubs.forEach(u => u());
    };
  }, [user?.uid]);

  // Today's minimum selectable date
  const todayStr = useMemo(() => new Date().toISOString().split('T')[0], []);

  // Format date nicely for customer preview
  const formattedDatePreview = useMemo(() => {
    if (!bookDate) return '';
    try {
      const [year, month, day] = bookDate.split('-').map(Number);
      const d = new Date(year, month - 1, day);
      return d.toLocaleDateString('en-US', { weekday: 'short', day: 'numeric', month: 'short', year: 'numeric' });
    } catch {
      return bookDate;
    }
  }, [bookDate]);

  const parseVenueSnapshot = (snap: any) => {
    const list: any[] = [];
    snap.forEach((d: any) => {
      const data = d.data();
      const tenantId = d.id;

      // Skip suspended or inactive tenants
      const status = data.status || 'active';
      if (status === 'suspended' || status === 'inactive') {
        return;
      }

      const city = typeof data.address === 'object' && data.address?.city
        ? data.address.city
        : (data.city || 'Hyderabad');
      const street = typeof data.address === 'string'
        ? data.address
        : (data.address?.street || data.street || '');
      const rawArea = (typeof data.address === 'object' && data.address?.area) || data.area || '';
      const area = rawArea || extractAreaFromAddress(street, city);

      const config = data.settings?.bookingConfig || DEFAULT_BOOKING_CONFIG;

      const availableSlots = data.availableTimeSlots || data.settings?.availableTimeSlots || config.availableTimeSlots || ['6:00 PM', '7:30 PM', '9:00 PM', '10:00 PM'];
      const supportedZones = data.supportedSeatZones || config.supportedSeatZones || [];
      const maxGuests = Number(data.maxGuests || config.maxGuests || 8);
      const supportsSeatPref = data.supportsSeatPreference !== undefined ? Boolean(data.supportsSeatPreference) : Boolean(config.supportsSeatPreference);

      let numRating: number | null = null;
      if (typeof data.rating === 'number' && !isNaN(data.rating)) {
        numRating = data.rating;
      } else if (typeof data.rating === 'string') {
        const p = parseFloat(data.rating);
        if (!isNaN(p)) numRating = p;
      }

      let numReviews: number | null = null;
      if (typeof data.reviewsCount === 'number' && !isNaN(data.reviewsCount)) {
        numReviews = data.reviewsCount;
      } else if (typeof data.reviewsCount === 'string') {
        const p = parseInt(data.reviewsCount, 10);
        if (!isNaN(p)) numReviews = p;
      }

      const openTime = data.businessHours?.openingTime || data.openingHours || data.openingTime || '09:00';
      const closeTime = data.businessHours?.closingTime || data.closingHours || data.closingTime || '22:00';

      list.push({
        id: tenantId,
        name: data.restaurantName || data.name || 'Restaurant',
        cuisine: data.cuisine || 'Multi-Cuisine',
        address: street || data.address || '',
        landmark: data.landmark || '',
        area,
        city,
        rating: numRating,
        reviewsCount: numReviews,
        status,
        openNow: status === 'active' || data.openNow !== false,
        latitude: typeof data.latitude === 'number' ? data.latitude : null,
        longitude: typeof data.longitude === 'number' ? data.longitude : null,
        image: data.coverImageUrl || data.coverImage || data.image || data.logoUrl || data.logo || null,
        availableTimeSlots: availableSlots,
        supportedSeatZones: supportedZones,
        supportsSeatPreference: supportsSeatPref,
        maxGuests,
        openingTime: openTime,
        closingTime: closeTime
      });
    });
    return list;
  };

  // Real-time restaurant listener (tenants with restaurants collection fallback)
  const [retryTick, setRetryTick] = useState(0);
  const fetchRestaurants = () => setRetryTick((t) => t + 1);

  useEffect(() => {
    setIsLoading(true);
    setLoadError(null);
    let unsubFallback: (() => void) | null = null;

    const unsubTenants = onSnapshot(
      collection(db, 'tenants'),
      (snap) => {
        if (!snap.empty) {
          setAllRestaurants(parseVenueSnapshot(snap));
          setIsLoading(false);
        } else if (!unsubFallback) {
          unsubFallback = onSnapshot(
            collection(db, 'restaurants'),
            (rSnap) => {
              setAllRestaurants(parseVenueSnapshot(rSnap));
              setIsLoading(false);
            },
            (err) => {
              console.error('[TableBooking] Failed to stream restaurants fallback:', err);
              setLoadError('Unable to load restaurants. Please try again.');
              setIsLoading(false);
            }
          );
        } else {
          setAllRestaurants([]);
          setIsLoading(false);
        }
      },
      (e) => {
        console.error('[TableBooking] Failed to stream tenants:', e);
        setLoadError('Unable to load restaurants. Please try again.');
        showFeedback('Failed to load restaurants.', 'error');
        setIsLoading(false);
      }
    );

    return () => {
      unsubTenants();
      if (unsubFallback) unsubFallback();
    };
  }, [retryTick]);

  // Pre-select restaurant from URL parameter if available
  useEffect(() => {
    if (queryTenantId && allRestaurants.length > 0) {
      const matched = allRestaurants.find(r => r.id === queryTenantId);
      if (matched) {
        handleSelectRestaurant(matched);
      }
    }
  }, [queryTenantId, allRestaurants]);

  // Filter restaurants based on user search
  const filteredRestaurants = useMemo(() => {
    const q = searchQuery.toLowerCase().trim();
    if (!q) return allRestaurants;
    return allRestaurants.filter(r => 
      (r.name || '').toLowerCase().includes(q) ||
      (r.cuisine || '').toLowerCase().includes(q) ||
      (r.area || '').toLowerCase().includes(q) ||
      (r.city || '').toLowerCase().includes(q)
    );
  }, [allRestaurants, searchQuery]);

  // Real-time table synchronization from restaurants/{tenantId}/tables
  useEffect(() => {
    if (!selectedRest?.id) {
      setRestaurantTables([]);
      setSelectedTable(null);
      return;
    }

    setIsLoadingTables(true);
    const tablesCol = collection(db, 'restaurants', selectedRest.id, 'tables');
    const unsub = onSnapshot(tablesCol, (snap) => {
      const list: ITableOption[] = [];
      snap.forEach(d => {
        const data = d.data();
        if (data.isArchived === true || data.archived === true || data.isActive === false || data.status === 'Disabled') {
          return;
        }
        const cap = Number(data.seatingCapacity || data.capacity || 4);
        const num = String(data.tableNumber || data.number || d.id).replace(/^TBL-/i, '');
        list.push({
          id: d.id,
          tableNumber: num,
          tableName: data.tableName || data.name || `Table ${num}`,
          capacity: isNaN(cap) || cap <= 0 ? 4 : cap,
          section: data.section || data.zone || 'Main Dining',
          zone: data.zone || data.section || '',
          isActive: data.isActive !== false,
          status: data.status || 'Available'
        });
      });
      list.sort((a, b) => {
        const numA = parseInt(a.tableNumber, 10);
        const numB = parseInt(b.tableNumber, 10);
        if (!isNaN(numA) && !isNaN(numB)) return numA - numB;
        return a.tableNumber.localeCompare(b.tableNumber);
      });
      setRestaurantTables(list);
      setIsLoadingTables(false);
    }, (err) => {
      console.warn('[TableBooking] Error fetching tables:', err);
      setIsLoadingTables(false);
    });

    return () => unsub();
  }, [selectedRest?.id]);

  // Fetch non-PII slot availability via API for chosen restaurant & date to evaluate slot conflicts
  useEffect(() => {
    if (!selectedRest?.id || !bookDate) {
      setExistingReservationsForDate([]);
      return;
    }

    let cancelled = false;
    const loadAvailability = async () => {
      try {
        const res = await fetch(
          `/api/reservations/availability?tenantId=${encodeURIComponent(selectedRest.id)}&date=${encodeURIComponent(bookDate)}`,
          { headers: { Accept: 'application/json' } }
        );
        if (res.ok) {
          const json = await res.json();
          if (!cancelled && json?.success && Array.isArray(json.slots)) {
            setExistingReservationsForDate(json.slots);
            return;
          }
        }
      } catch (err) {
        console.warn('[TableBooking] Slot availability fetch notice:', err);
      }
    };

    loadAvailability();
    const timer = setInterval(loadAvailability, 20000);
    return () => {
      cancelled = true;
      clearInterval(timer);
    };
  }, [selectedRest?.id, bookDate]);

  // Set default slot and clear table selection when restaurant selected
  const handleSelectRestaurant = (rest: any) => {
    setSelectedRest(rest);
    setSelectedTable(null);
    setImgError(false);
    setGuestsCount(2);
    setIsCustomTime(false);
    setCustomTimeError(null);
    if (rest.availableTimeSlots && rest.availableTimeSlots.length > 0) {
      setSelectedTime(rest.availableTimeSlots[0]);
    } else {
      setSelectedTime('');
    }
    if (rest.supportsSeatPreference && rest.supportedSeatZones && rest.supportedSeatZones.length > 0) {
      setSeatingPreference(rest.supportedSeatZones[0]);
    } else {
      setSeatingPreference('');
    }
  };

  const handleCustomTimeChange = (timeValue: string) => {
    setCustomTimeInput(timeValue);
    if (!timeValue) {
      setCustomTimeError('Please enter a time');
      return;
    }
    const mins = parseTimeToMinutes(timeValue);
    if (mins < 0) {
      setCustomTimeError('Invalid time format');
      return;
    }
    const openMins = parseTimeToMinutes(selectedRest?.openingTime || '09:00');
    const closeMins = parseTimeToMinutes(selectedRest?.closingTime || '22:00');
    if (openMins >= 0 && closeMins >= 0 && (mins < openMins || mins > closeMins)) {
      setCustomTimeError(`Restaurant operates between ${formatMinutesTo12Hour(openMins)} and ${formatMinutesTo12Hour(closeMins)}`);
      return;
    }
    if (bookDate === todayStr) {
      const now = new Date();
      const currentMins = now.getHours() * 60 + now.getMinutes();
      if (mins <= currentMins) {
        setCustomTimeError('Selected time has already passed for today');
        return;
      }
    }
    setCustomTimeError(null);
    setSelectedTime(formatMinutesTo12Hour(mins));
  };

  const handleSelectStandardSlot = (slot: string) => {
    setIsCustomTime(false);
    setCustomTimeError(null);
    setSelectedTime(slot);
  };

  // Submit Reservation with Atomic Double-Booking Protection
  const handleSubmitBooking = async (e?: React.FormEvent) => {
    if (e) {
      e.preventDefault();
      e.stopPropagation();
    }
    if (!selectedRest) {
      showFeedback('Please select a restaurant first.', 'error');
      return;
    }
    if (!bookDate) {
      showFeedback('Please select a booking date.', 'error');
      return;
    }
    if (isCustomTime && customTimeError) {
      showFeedback(customTimeError, 'error');
      return;
    }
    if (!selectedTime) {
      showFeedback('Please select an available time slot or custom time.', 'error');
      return;
    }
    if (!selectedTable) {
      showFeedback('Please select an available table.', 'error');
      return;
    }

    setIsSubmitting(true);
    try {
      const authUser = user?.uid ? user : await ensureGuestAuth();
      const verifiedUid = authUser?.uid;
      if (!verifiedUid) {
        throw new Error('Unable to establish booking session. Please refresh and try again.');
      }

      const cleanTimeKey = selectedTime.replace(/[^a-zA-Z0-9]/g, '').toLowerCase();
      const lockDocId = `LOCK_${selectedTable.id}_${bookDate}_${cleanTimeKey}`;
      const bookingId = isModifying && modifyingBookingId ? modifyingBookingId : `RES-${Math.floor(100000 + Math.random() * 900000)}`;
      const notifId = `NOT-${Math.floor(100000 + Math.random() * 900000)}`;
      const nowIso = new Date().toISOString();
      
      const bookingPayload = {
        id: bookingId,
        bookingId,
        customerId: verifiedUid,
        customerName: user?.displayName || user?.email || 'Guest Diner',
        customerEmail: user?.email || '',
        customerPhone: user?.phoneNumber || '',
        restaurantId: selectedRest.id,
        restaurantName: selectedRest.name,
        date: bookDate,
        time: selectedTime,
        guests: guestsCount,
        tableId: selectedTable.id,
        tableNumber: selectedTable.tableNumber,
        assignedTableId: selectedTable.id,
        assignedTableNumber: selectedTable.tableNumber,
        seatingPreference: selectedRest.supportsSeatPreference ? seatingPreference : (selectedTable.section || ''),
        specialNotes: (specialNotes || '').trim(),
        specialRequests: (specialNotes || '').trim(),
        status: isModifying ? 'Modified' : 'Pending',
        directions: `${selectedRest.landmark ? `Near ${selectedRest.landmark}, ` : ''}${selectedRest.address || formatLocalityCity(selectedRest.area, selectedRest.city)}`,
        lat: selectedRest.latitude || null,
        lng: selectedRest.longitude || null,
        createdAt: nowIso,
        updatedAt: nowIso
      };

      // Atomic conflict validation and double-booking slot locking
      await runTransaction(db, async (transaction) => {
        const tableRef = doc(db, 'restaurants', selectedRest.id, 'tables', selectedTable.id);
        const lockRef = doc(db, 'restaurants', selectedRest.id, 'reservations', lockDocId);

        const [tableSnap, lockSnap] = await Promise.all([
          transaction.get(tableRef),
          transaction.get(lockRef)
        ]);

        if (!tableSnap.exists()) {
          throw new Error(`Table ${selectedTable.tableNumber} is no longer available.`);
        }
        const tData = tableSnap.data();
        if (tData.isActive === false || (tData.status && tData.status.toLowerCase() === 'disabled')) {
          throw new Error(`Table ${selectedTable.tableNumber} is currently disabled.`);
        }
        const cap = Number(tData.seatingCapacity || tData.capacity || 4);
        if (guestsCount > cap) {
          throw new Error(`Table ${selectedTable.tableNumber} capacity (${cap} seats) is insufficient for ${guestsCount} guests.`);
        }

        if (lockSnap.exists()) {
          const lData = lockSnap.data();
          const lStatus = (lData?.status || 'Pending').toLowerCase();
          if (lStatus !== 'cancelled' && lStatus !== 'rejected' && lData?.bookingId !== bookingId) {
            throw new Error(`Table ${selectedTable.tableNumber} is already booked for ${selectedTime}. Please choose another table.`);
          }
        }

        // 1. Acquire atomic slot lock
        transaction.set(lockRef, {
          id: lockDocId,
          bookingId,
          restaurantId: selectedRest.id,
          tableId: selectedTable.id,
          tableNumber: selectedTable.tableNumber,
          date: bookDate,
          time: selectedTime,
          status: isModifying ? 'Modified' : 'Pending',
          customerId: verifiedUid,
          createdAt: nowIso
        });

        // 2. Write canonical restaurant reservation
        const restResRef = doc(db, 'restaurants', selectedRest.id, 'reservations', bookingId);
        transaction.set(restResRef, bookingPayload);
      });

      // 3. Write booking details to Customer Profile Reservations History (both customers/{uid} and users/{uid})
      await Promise.allSettled([
        setDoc(doc(db, 'customers', verifiedUid, 'reservations', bookingId), bookingPayload),
        setDoc(doc(db, 'users', verifiedUid, 'reservations', bookingId), bookingPayload)
      ]);

      // 4. Fallback tenant write for legacy readers
      try {
        await setDoc(doc(db, 'tenants', selectedRest.id, 'reservations', bookingId), bookingPayload);
      } catch (_) {}

      // 5. Generate Central Booking Notification for Dashboards (non-blocking)
      try {
        const notificationPayload = {
          id: notifId,
          type: 'reservation',
          bookingId,
          customerName: user?.displayName || user?.email || 'Guest Diner',
          guests: guestsCount,
          date: bookDate,
          time: selectedTime,
          tableNumber: selectedTable.tableNumber,
          restaurantName: selectedRest.name,
          restaurantId: selectedRest.id,
          branchName: 'Main Branch',
          tableStatus: isModifying ? 'Modified' : 'Pending',
          specialNotes: (specialNotes || '').trim(),
          bookingStatus: isModifying ? 'Modified' : 'Pending',
          notificationStatus: 'unread',
          timestamp: nowIso
        };
        
        await setDoc(doc(db, 'restaurants', selectedRest.id, 'notifications', notifId), notificationPayload);
      } catch (notifErr) {
        console.warn('[TableBooking] Notification write warning (non-fatal):', notifErr);
      }

      // 6. Save to local storage for persistent guest/customer reservation history
      try {
        const localKey = 'spiral_dine_customer_reservations';
        const existing = JSON.parse(localStorage.getItem(localKey) || '[]');
        const updated = [bookingPayload, ...existing.filter((item: any) => item.id !== bookingId)];
        localStorage.setItem(localKey, JSON.stringify(updated));
      } catch (_) {}

      // Update in-memory customer reservations state immediately
      setCustomerReservations(prev => {
        const filtered = prev.filter((item: any) => item.id !== bookingId);
        return [bookingPayload, ...filtered];
      });

      setBookingConfirmed(bookingPayload);
      showFeedback(isModifying ? 'Reservation successfully updated!' : 'Reservation successfully confirmed!', 'success');
      setIsModifying(false);
      setModifyingBookingId('');
    } catch (e: any) {
      console.error('[TableBooking] Error submitting reservation:', e);
      showFeedback(
        getUserFriendlyError(e, 'Unable to confirm your reservation right now. Please try again.'),
        'error'
      );
    } finally {
      setIsSubmitting(false);
    }
  };

  // Modify active reservation from list (prefills form and scrolls to it)
  const handleModifyActiveReservation = (res: any) => {
    setIsModifying(true);
    setModifyingBookingId(res.id);
    
    // Find restaurant record or build fallback
    const matched = allRestaurants.find(r => r.id === res.restaurantId);
    if (matched) {
      setSelectedRest(matched);
    } else {
      setSelectedRest({
        id: res.restaurantId,
        name: res.restaurantName || 'Restaurant',
        cuisine: 'Multi-Cuisine',
        address: res.directions || '',
        area: '',
        city: 'Hyderabad',
        maxGuests: 12,
        availableTimeSlots: ['12:00 PM', '1:00 PM', '2:30 PM', '7:00 PM', '8:30 PM', '9:30 PM']
      });
    }
    setGuestsCount(res.guests || 2);
    setBookDate(res.date || todayStr);
    setSelectedTime(res.time || '');
    setSeatingPreference(res.seatingPreference || '');
    setSpecialNotes(res.specialNotes || '');
    setBookingConfirmed(null);
    window.scrollTo({ top: 0, behavior: 'smooth' });
    showFeedback('Reservation details loaded. Update your preferred slot.', 'success');
  };

  // Cancel an active reservation directly from the active reservations card
  const handleCancelActiveReservation = async (res: any) => {
    const isConfirmed = window.confirm(`Are you sure you want to cancel your reservation #${res.bookingId || res.id} at ${res.restaurantName}?`);
    if (!isConfirmed) return;

    try {
      const cancelPayload = { 
        status: 'Cancelled', 
        cancelledAt: new Date().toISOString(),
        updatedAt: new Date().toISOString()
      };

      // 1. Update in customer/user records
      if (user?.uid) {
        await Promise.allSettled([
          updateDoc(doc(db, 'customers', user.uid, 'reservations', res.id), cancelPayload),
          updateDoc(doc(db, 'users', user.uid, 'reservations', res.id), cancelPayload)
        ]);
      }

      // 2. Update in restaurant / tenant records
      if (res.restaurantId) {
        await Promise.allSettled([
          updateDoc(doc(db, 'restaurants', res.restaurantId, 'reservations', res.id), cancelPayload),
          updateDoc(doc(db, 'tenants', res.restaurantId, 'reservations', res.id), cancelPayload)
        ]);
        if (res.tableId && res.date && res.time) {
          const cleanTimeKey = res.time.replace(/[^a-zA-Z0-9]/g, '').toLowerCase();
          const lockDocId = `LOCK_${res.tableId}_${res.date}_${cleanTimeKey}`;
          updateDoc(doc(db, 'restaurants', res.restaurantId, 'reservations', lockDocId), cancelPayload).catch(() => {});
        }
      }

      // 3. Update localStorage
      try {
        const localKey = 'spiral_dine_customer_reservations';
        const existing = JSON.parse(localStorage.getItem(localKey) || '[]');
        const updated = existing.map((item: any) => item.id === res.id ? { ...item, ...cancelPayload } : item);
        localStorage.setItem(localKey, JSON.stringify(updated));
      } catch (_) {}

      // 4. Update local state
      setCustomerReservations(prev => prev.map((item: any) => item.id === res.id ? { ...item, ...cancelPayload } : item));
      showFeedback('Reservation has been cancelled.', 'success');
    } catch (e: any) {
      console.error('[TableBooking] Error cancelling reservation:', e);
      showFeedback('Failed to cancel reservation. Please try again.', 'error');
    }
  };

  // Modify reservation (prefills form and sets editing mode)
  const handleModifyBooking = () => {
    if (!bookingConfirmed) return;
    setIsModifying(true);
    setModifyingBookingId(bookingConfirmed.id);
    
    // Find restaurant record
    const matched = allRestaurants.find(r => r.id === bookingConfirmed.restaurantId);
    if (matched) {
      setSelectedRest(matched);
    }
    setGuestsCount(bookingConfirmed.guests);
    setBookDate(bookingConfirmed.date);
    setSelectedTime(bookingConfirmed.time);
    setSeatingPreference(bookingConfirmed.seatingPreference || '');
    setSpecialNotes(bookingConfirmed.specialNotes || '');
    setBookingConfirmed(null);
    showFeedback('Form loaded. Update your reservation details.', 'success');
  };

  // Cancel Reservation (Preserves record and releases atomic lock)
  const handleCancelBooking = async () => {
    if (!bookingConfirmed) return;
    try {
      const cancelPayload = { 
        status: 'Cancelled', 
        cancelledAt: new Date().toISOString(),
        updatedAt: new Date().toISOString()
      };

      if (user?.uid) {
        await Promise.allSettled([
          updateDoc(doc(db, 'customers', user.uid, 'reservations', bookingConfirmed.id), cancelPayload),
          updateDoc(doc(db, 'users', user.uid, 'reservations', bookingConfirmed.id), cancelPayload)
        ]);
      }
      if (bookingConfirmed.restaurantId) {
        await Promise.allSettled([
          updateDoc(doc(db, 'restaurants', bookingConfirmed.restaurantId, 'reservations', bookingConfirmed.id), cancelPayload),
          updateDoc(doc(db, 'tenants', bookingConfirmed.restaurantId, 'reservations', bookingConfirmed.id), cancelPayload)
        ]);
        if (bookingConfirmed.tableId && bookingConfirmed.date && bookingConfirmed.time) {
          const cleanTimeKey = bookingConfirmed.time.replace(/[^a-zA-Z0-9]/g, '').toLowerCase();
          const lockDocId = `LOCK_${bookingConfirmed.tableId}_${bookingConfirmed.date}_${cleanTimeKey}`;
          updateDoc(doc(db, 'restaurants', bookingConfirmed.restaurantId, 'reservations', lockDocId), cancelPayload).catch(() => {});
        }
      }

      // Update in local storage
      try {
        const localKey = 'spiral_dine_customer_reservations';
        const existing = JSON.parse(localStorage.getItem(localKey) || '[]');
        const updated = existing.map((item: any) => item.id === bookingConfirmed.id ? { ...item, ...cancelPayload } : item);
        localStorage.setItem(localKey, JSON.stringify(updated));
      } catch (_) {}

      setCustomerReservations(prev => prev.map((item: any) => item.id === bookingConfirmed.id ? { ...item, ...cancelPayload } : item));
      showFeedback('Reservation booking cancelled.', 'success');
      setBookingConfirmed(null);
      setSelectedRest(null);
      setIsModifying(false);
    } catch (e) {
      console.error('[TableBooking] Error cancelling booking:', e);
      showFeedback('Failed to cancel reservation.', 'error');
    }
  };

  // Polished Skeleton Loading State
  if (isLoading) {
    return (
      <div className="max-w-5xl mx-auto space-y-6 text-left pb-12 px-4 sm:px-6">
        <div className="h-4 bg-[#F0FDF4] rounded w-32 animate-pulse" />
        <div className="space-y-2">
          <div className="h-8 bg-[#F0FDF4] rounded w-64 animate-pulse" />
          <div className="h-4 bg-[#F0FDF4]/60 rounded w-96 max-w-full animate-pulse" />
        </div>
        <div className="bg-white border border-[#E5E7EB] rounded-2xl p-5 shadow-xs flex flex-col sm:flex-row gap-4 animate-pulse">
          <div className="w-full sm:w-56 aspect-[16/9] bg-[#F0FDF4] rounded-xl" />
          <div className="flex-1 space-y-3">
            <div className="h-3 bg-[#F0FDF4] rounded w-28" />
            <div className="h-6 bg-[#F0FDF4] rounded w-48" />
            <div className="h-3 bg-[#F0FDF4]/70 rounded w-36" />
            <div className="h-3 bg-[#F0FDF4]/50 rounded w-44" />
          </div>
        </div>
        <div className="bg-white border border-[#E5E7EB] rounded-2xl p-6 space-y-6 animate-pulse">
          <div className="h-16 bg-[#F0FDF4]/40 rounded-xl" />
          <div className="h-16 bg-[#F0FDF4]/40 rounded-xl" />
          <div className="h-24 bg-[#F0FDF4]/40 rounded-xl" />
          <div className="h-14 bg-[#16A34A]/30 rounded-xl" />
        </div>
      </div>
    );
  }

  // Error State
  if (loadError) {
    return (
      <div className="max-w-md mx-auto py-16 px-4 text-center space-y-4">
        <div className="w-14 h-14 bg-[#F0FDF4] rounded-full flex items-center justify-center mx-auto text-[#16A34A]">
          <AlertCircle className="w-7 h-7" />
        </div>
        <div className="space-y-1">
          <h3 className="text-lg font-extrabold text-[#111827]">Unable to load restaurants</h3>
          <p className="text-xs text-[#6B7280]">Please check your connection and try again.</p>
        </div>
        <button
          onClick={fetchRestaurants}
          className="px-6 py-2.5 bg-[#16A34A] hover:bg-[#166534] text-white text-xs font-bold rounded-xl shadow-xs transition-colors cursor-pointer"
        >
          Retry
        </button>
      </div>
    );
  }

  // Booking Confirmation View (Customer Palette)
  if (bookingConfirmed) {
    return (
      <div className="max-w-lg mx-auto p-6 sm:p-8 space-y-6 text-center bg-white border border-[#E5E7EB] rounded-3xl mt-4 sm:mt-8 shadow-sm">
        {/* Success Icon */}
        <div className="w-16 h-16 bg-[#2E8B57]/10 border border-[#2E8B57]/20 rounded-full flex items-center justify-center mx-auto shadow-xs text-[#2E8B57]">
          <CheckCircle2 className="w-8 h-8" />
        </div>
        
        {/* Title */}
        <div className="space-y-1">
          <h2 className="text-2xl font-display font-extrabold text-[#111827]">Booking Confirmed!</h2>
          <p className="text-xs sm:text-sm text-[#6B7280] leading-relaxed max-w-sm mx-auto">
            Your dining table reservation has been requested and sent to the restaurant dashboard.
          </p>
        </div>

        {/* Details Card */}
        <div className="p-5 bg-[#FFFFFF] border border-[#E5E7EB] rounded-2xl space-y-3.5 text-left text-xs text-[#6B7280]">
          <div className="flex justify-between items-center font-bold border-b border-[#E5E7EB] pb-2.5 text-[#111827]">
            <span>Reservation ID</span>
            <span className="text-[#16A34A] font-mono font-extrabold text-sm">{bookingConfirmed.id}</span>
          </div>
          <div className="flex justify-between items-center">
            <span>Restaurant Name</span>
            <span className="font-extrabold text-[#111827]">{bookingConfirmed.restaurantName}</span>
          </div>
          <div className="flex justify-between items-center">
            <span>Diners Count</span>
            <span className="font-extrabold text-[#111827]">{bookingConfirmed.guests} Guests</span>
          </div>
          <div className="flex justify-between items-center">
            <span>Booking Date</span>
            <span className="font-extrabold text-[#111827]">{formatDisplayDate(bookingConfirmed.date)}</span>
          </div>
          <div className="flex justify-between items-center">
            <span>Selected Time</span>
            <span className="font-extrabold text-[#111827]">{bookingConfirmed.time}</span>
          </div>
          {bookingConfirmed.tableNumber && (
            <div className="flex justify-between items-center">
              <span>Reserved Table</span>
              <span className="font-extrabold text-[#111827]">Table #{bookingConfirmed.tableNumber}</span>
            </div>
          )}
          {bookingConfirmed.seatingPreference && (
            <div className="flex justify-between items-center">
              <span>Seating Preference</span>
              <span className="font-extrabold text-[#111827]">{bookingConfirmed.seatingPreference}</span>
            </div>
          )}
          <div className="flex justify-between items-center">
            <span>Booking Status</span>
            <span className="inline-flex items-center px-2.5 py-0.5 rounded-full text-[9px] font-extrabold uppercase tracking-wide bg-[#F0FDF4] text-[#16A34A] border border-[#E5E7EB]">
              {bookingConfirmed.status}
            </span>
          </div>

          {/* Directions / Address section */}
          {bookingConfirmed.directions && (
            <div className="flex flex-col gap-1 border-t border-[#E5E7EB] pt-2.5 text-[11px]">
              <span className="text-[#6B7280] font-extrabold uppercase tracking-wider block text-[9.5px]">Directions & Address</span>
              <div className="flex items-start gap-1.5 text-[#111827]">
                <MapPin className="w-4 h-4 text-[#16A34A] shrink-0 mt-0.5" />
                <div className="flex-1 space-y-1">
                  <p className="font-medium text-[#6B7280]">{bookingConfirmed.directions}</p>
                  {bookingConfirmed.lat && bookingConfirmed.lng && (
                    <a 
                      href={`https://www.google.com/maps/search/?api=1&query=${bookingConfirmed.lat},${bookingConfirmed.lng}`}
                      target="_blank" 
                      rel="noopener noreferrer"
                      className="text-[#16A34A] hover:underline text-[10px] font-bold inline-flex items-center gap-1 mt-1 bg-[#F0FDF4]/80 border border-[#E5E7EB] py-1 px-2.5 rounded-lg w-fit transition-colors"
                    >
                      <Navigation className="w-3 h-3 text-[#16A34A]" />
                      <span>Open in Google Maps</span>
                    </a>
                  )}
                </div>
              </div>
            </div>
          )}
        </div>

        {/* Actions */}
        <div className="flex flex-col gap-2.5 pt-1">
          <div className="grid grid-cols-2 gap-2.5">
            <button 
              onClick={handleModifyBooking}
              className="py-3 bg-[#FFFFFF] hover:bg-white border border-[#E5E7EB] hover:border-[#16A34A]/50 text-[#111827] font-extrabold rounded-xl text-xs transition-all flex items-center justify-center gap-1.5 cursor-pointer shadow-2xs"
            >
              <Edit2 className="w-3.5 h-3.5 text-[#16A34A]" />
              <span>Modify</span>
            </button>
            <button 
              onClick={handleCancelBooking}
              className="py-3 bg-red-50 hover:bg-red-100 border border-red-200 text-red-600 font-extrabold rounded-xl text-xs transition-all flex items-center justify-center gap-1.5 cursor-pointer shadow-2xs"
            >
              <Trash2 className="w-3.5 h-3.5" />
              <span>Cancel</span>
            </button>
          </div>
          <button 
            onClick={() => {
              setBookingConfirmed(null);
              setSelectedRest(null);
            }}
            className="w-full bg-[#16A34A] hover:bg-[#166534] text-white font-extrabold py-3.5 rounded-xl text-xs transition-colors shadow-xs cursor-pointer"
          >
            Find Another Restaurant
          </button>
        </div>
      </div>
    );
  }

  // Generate party size options up to maxGuests
  const maxParty = selectedRest?.maxGuests || 8;
  const partyOptions = [1, 2, 3, 4, 5, 6, 8].filter(n => n <= maxParty);
  if (!partyOptions.includes(maxParty) && maxParty > 0 && maxParty <= 12) {
    partyOptions.push(maxParty);
    partyOptions.sort((a, b) => a - b);
  }

  return (
    <div className="max-w-5xl mx-auto space-y-6 text-left pb-16 px-4 sm:px-6">
      
      {/* PAGE HEADER */}
      <div className="flex items-center justify-between">
        <button 
          type="button"
          onClick={() => {
            if (selectedRest) {
              navigate(`/customer/restaurant/${selectedRest.id}`);
            } else {
              navigate('/customer/home');
            }
          }}
          className="inline-flex items-center gap-1.5 text-xs font-extrabold text-[#6B7280] hover:text-[#16A34A] transition-colors cursor-pointer group"
        >
          <ArrowLeft className="w-4 h-4 group-hover:-translate-x-0.5 transition-transform" />
          <span>{selectedRest ? 'Back to Restaurant' : 'Back to Home'}</span>
        </button>

        {/* Decorative subtle script phrase */}
        <span className="hidden sm:inline-block text-xs font-serif italic text-[#16A34A]/80">
          Good Food Brings People Together
        </span>
      </div>

      {/* MAIN TITLE & SUBTITLE */}
      <div className="space-y-1">
        <h1 className="text-2xl sm:text-3xl md:text-4xl font-display font-extrabold text-[#111827] tracking-tight">
          Reserve Your Table {isModifying && <span className="ml-2 text-xs font-bold text-[#16A34A] bg-[#F0FDF4] px-2.5 py-0.5 rounded-full">Modifying</span>}
        </h1>
        <p className="text-xs sm:text-sm text-[#6B7280] font-medium leading-relaxed">
          Choose your preferred date, time and party size. We'll keep your table ready.
        </p>
      </div>

      {/* PHASE 1: SEARCH & CHOOSE RESTAURANT (When no restaurant is selected) */}
      {!selectedRest ? (
        <div className="space-y-6">

          {/* ACTIVE & UPCOMING RESERVATIONS BANNER & CARDS */}
          {activeReservations.length > 0 && (
            <div className="space-y-4">
              <div className="flex items-center justify-between">
                <div className="flex items-center gap-2">
                  <span className="relative flex h-2.5 w-2.5">
                    <span className="animate-ping absolute inline-flex h-full w-full rounded-full bg-[#2E8B57] opacity-75"></span>
                    <span className="relative inline-flex rounded-full h-2.5 w-2.5 bg-[#2E8B57]"></span>
                  </span>
                  <h2 className="text-base sm:text-lg font-display font-extrabold text-[#111827]">
                    Your Active Reservations
                  </h2>
                  <span className="px-2.5 py-0.5 rounded-full text-[10px] font-extrabold bg-[#F0FDF4] text-[#16A34A] border border-[#E5E7EB]">
                    {activeReservations.length} {activeReservations.length === 1 ? 'Booking' : 'Bookings'}
                  </span>
                </div>
                <span className="text-[11px] font-bold text-[#6B7280] hidden sm:inline-block">
                  Live synced with Restaurant Host
                </span>
              </div>

              <div className="space-y-4">
                {activeReservations.map((res: any) => {
                  const status = (res.status || 'Pending').toLowerCase();
                  const isConfirmed = status === 'confirmed';
                  const isSeated = status === 'seated';
                  const isArrived = status === 'arrived';
                  const isModified = status === 'modified';

                  return (
                    <div 
                      key={res.id} 
                      className="bg-white border-2 border-[#E5E7EB] hover:border-[#16A34A]/50 rounded-3xl p-5 sm:p-6 shadow-xs hover:shadow-md transition-all space-y-4 text-left"
                    >
                      {/* Top Bar: Restaurant Name, Booking Ref, Status Pill */}
                      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 pb-3 border-b border-[#F0FDF4]">
                        <div>
                          <div className="flex flex-wrap items-center gap-2">
                            <h3 className="text-base sm:text-lg font-extrabold text-[#111827] tracking-tight">
                              {res.restaurantName || 'Restaurant'}
                            </h3>
                            <span className="text-xs font-mono font-extrabold text-[#16A34A] bg-[#F0FDF4] px-2.5 py-0.5 rounded-lg border border-[#E5E7EB]">
                              Ref: {res.bookingId || res.id}
                            </span>
                          </div>
                          {res.directions && (
                            <p className="text-xs text-[#6B7280] font-medium flex items-center gap-1.5 mt-1">
                              <MapPin className="w-3.5 h-3.5 text-[#16A34A] shrink-0" />
                              <span className="truncate max-w-md">{res.directions}</span>
                            </p>
                          )}
                        </div>

                        {/* Status Badge */}
                        <div className="shrink-0">
                          {isConfirmed && (
                            <span className="inline-flex items-center gap-1.5 px-3 py-1 rounded-full text-xs font-extrabold uppercase tracking-wide bg-emerald-50 text-emerald-700 border border-emerald-200 shadow-2xs">
                              <CheckCircle2 className="w-3.5 h-3.5 text-emerald-600" />
                              <span>Confirmed by Host</span>
                            </span>
                          )}
                          {isSeated && (
                            <span className="inline-flex items-center gap-1.5 px-3 py-1 rounded-full text-xs font-extrabold uppercase tracking-wide bg-indigo-50 text-indigo-700 border border-indigo-200 shadow-2xs">
                              <span className="relative flex h-2 w-2">
                                <span className="animate-ping absolute inline-flex h-full w-full rounded-full bg-indigo-400 opacity-75"></span>
                                <span className="relative inline-flex rounded-full h-2 w-2 bg-indigo-600"></span>
                              </span>
                              <span>Party Seated · Dining Active</span>
                            </span>
                          )}
                          {isArrived && (
                            <span className="inline-flex items-center gap-1.5 px-3 py-1 rounded-full text-xs font-extrabold uppercase tracking-wide bg-blue-50 text-blue-700 border border-blue-200 shadow-2xs">
                              <UserCheck className="w-3.5 h-3.5 text-blue-600" />
                              <span>Guest Arrived</span>
                            </span>
                          )}
                          {!isConfirmed && !isSeated && !isArrived && (
                            <span className="inline-flex items-center gap-1.5 px-3 py-1 rounded-full text-xs font-extrabold uppercase tracking-wide bg-amber-50 text-amber-800 border border-amber-200 shadow-2xs">
                              <Clock className="w-3.5 h-3.5 text-amber-600" />
                              <span>{isModified ? 'Modified · Awaiting Confirmation' : 'Awaiting Confirmation'}</span>
                            </span>
                          )}
                        </div>
                      </div>

                      {/* 4 Detail Badges */}
                      <div className="grid grid-cols-1 xs:grid-cols-2 sm:grid-cols-4 gap-2.5 sm:gap-3">
                        {/* 1. Date & Time */}
                        <div className="bg-[#FFFFFF] border border-[#E5E7EB] rounded-2xl p-2.5 sm:p-3 space-y-1 min-w-0">
                          <span className="text-[10px] font-extrabold text-[#6B7280] uppercase tracking-wider flex items-center gap-1">
                            <Calendar className="w-3 h-3 text-[#16A34A]" />
                            <span>Date & Time</span>
                          </span>
                          <p className="text-xs font-extrabold text-[#111827] truncate">
                            {formatDisplayDate(res.date)}
                          </p>
                          <p className="text-[11px] font-bold text-[#16A34A] truncate">
                            {res.time}
                          </p>
                        </div>

                        {/* 2. Party Size */}
                        <div className="bg-[#FFFFFF] border border-[#E5E7EB] rounded-2xl p-2.5 sm:p-3 space-y-1 min-w-0">
                          <span className="text-[10px] font-extrabold text-[#6B7280] uppercase tracking-wider flex items-center gap-1">
                            <Users className="w-3 h-3 text-[#16A34A]" />
                            <span>Party Size</span>
                          </span>
                          <p className="text-xs font-extrabold text-[#111827] truncate">
                            {res.guests || 2} {Number(res.guests) === 1 ? 'Guest' : 'Guests'}
                          </p>
                          <p className="text-[11px] text-[#6B7280] font-medium truncate">
                            {res.seatingPreference ? `${res.seatingPreference} Seating` : 'Reserved Table'}
                          </p>
                        </div>

                        {/* 3. Table Assigned */}
                        <div className="bg-[#FFFFFF] border border-[#E5E7EB] rounded-2xl p-2.5 sm:p-3 space-y-1 min-w-0">
                          <span className="text-[10px] font-extrabold text-[#6B7280] uppercase tracking-wider flex items-center gap-1">
                            <LayoutGrid className="w-3 h-3 text-[#16A34A]" />
                            <span>Assigned Table</span>
                          </span>
                          <p className="text-xs font-extrabold text-[#111827] truncate">
                            {res.assignedTableNumber ? `Table ${res.assignedTableNumber}` : (res.assignedTableId || 'Allocated on arrival')}
                          </p>
                          <p className="text-[11px] text-[#6B7280] font-medium truncate">
                            {res.assignedTableNumber ? 'Table Assigned' : 'Host allocates upon arrival'}
                          </p>
                        </div>

                        {/* 4. Staff Waiter */}
                        <div className="bg-[#FFFFFF] border border-[#E5E7EB] rounded-2xl p-2.5 sm:p-3 space-y-1 min-w-0">
                          <span className="text-[10px] font-extrabold text-[#6B7280] uppercase tracking-wider flex items-center gap-1">
                            <UserCheck className="w-3 h-3 text-[#16A34A]" />
                            <span>Staff Waiter</span>
                          </span>
                          <p className="text-xs font-extrabold text-[#111827] truncate">
                            {res.assignedWaiterName || 'Unassigned'}
                          </p>
                          <p className="text-[11px] text-[#6B7280] font-medium truncate">
                            {res.assignedWaiterName ? 'Dedicated Server' : 'Floor service team'}
                          </p>
                        </div>
                      </div>

                      {/* Special Request */}
                      {res.specialNotes && (
                        <div className="bg-[#FFFFFF] border border-[#E5E7EB] rounded-xl p-3 text-xs text-[#6B7280] flex items-start gap-2">
                          <FileText className="w-3.5 h-3.5 text-[#16A34A] shrink-0 mt-0.5" />
                          <p>
                            <strong className="text-[#111827]">Special Note:</strong> {res.specialNotes}
                          </p>
                        </div>
                      )}

                      {/* Card Footer Actions */}
                      <div className="flex flex-wrap items-center justify-between gap-2.5 pt-2 border-t border-[#F0FDF4]">
                        <div className="flex flex-wrap items-center gap-2">
                          {res.lat && res.lng && (
                            <a 
                              href={`https://www.google.com/maps/search/?api=1&query=${res.lat},${res.lng}`}
                              target="_blank" 
                              rel="noopener noreferrer"
                              className="inline-flex items-center gap-1 text-xs font-bold text-[#6B7280] hover:text-[#16A34A] bg-[#FFFFFF] hover:bg-white border border-[#E5E7EB] py-1.5 px-3 rounded-xl transition-colors"
                            >
                              <Navigation className="w-3.5 h-3.5 text-[#16A34A]" />
                              <span>Get Directions</span>
                            </a>
                          )}
                          <button 
                            type="button"
                            onClick={() => navigate(`/customer/restaurant/${res.restaurantId}`)}
                            className="inline-flex items-center gap-1 text-xs font-bold text-[#6B7280] hover:text-[#111827] bg-[#FFFFFF] hover:bg-white border border-[#E5E7EB] py-1.5 px-3 rounded-xl transition-colors cursor-pointer"
                          >
                            <Utensils className="w-3.5 h-3.5 text-[#16A34A]" />
                            <span>View Restaurant</span>
                          </button>
                        </div>

                        <div className="flex items-center gap-2 w-full xs:w-auto xs:ml-auto justify-end pt-1 xs:pt-0">
                          {isSeated && (
                            <button
                              type="button"
                              onClick={() => navigate(`/customer/restaurant/${res.restaurantId}`)}
                              className="inline-flex items-center gap-1.5 px-3.5 py-1.5 bg-[#2E8B57] hover:bg-[#247045] text-white font-extrabold text-xs rounded-xl shadow-xs transition-colors cursor-pointer"
                            >
                              <Utensils className="w-3.5 h-3.5" />
                              <span>View Menu & Orders</span>
                            </button>
                          )}
                          <button
                            type="button"
                            onClick={() => handleModifyActiveReservation(res)}
                            className="inline-flex items-center gap-1 px-3 py-1.5 bg-[#FFFFFF] hover:bg-white border border-[#E5E7EB] hover:border-[#16A34A]/50 text-[#111827] font-bold text-xs rounded-xl shadow-2xs transition-colors cursor-pointer"
                          >
                            <Edit2 className="w-3.5 h-3.5 text-[#16A34A]" />
                            <span>Modify</span>
                          </button>
                          <button
                            type="button"
                            onClick={() => handleCancelActiveReservation(res)}
                            className="inline-flex items-center gap-1 px-3 py-1.5 bg-rose-50 hover:bg-rose-100 border border-rose-200 text-rose-700 font-bold text-xs rounded-xl shadow-2xs transition-colors cursor-pointer"
                          >
                            <Trash2 className="w-3.5 h-3.5" />
                            <span>Cancel</span>
                          </button>
                        </div>
                      </div>
                    </div>
                  );
                })}
              </div>

              {/* Sub-header for browsing more restaurants */}
              <div className="pt-3 pb-1 border-t border-[#E5E7EB] flex flex-col sm:flex-row sm:items-center justify-between gap-1">
                <div>
                  <h3 className="text-sm font-extrabold text-[#111827]">
                    Reserve Another Table or Explore Restaurants
                  </h3>
                  <p className="text-[11px] text-[#6B7280]">
                    Browse all available dining places across Hyderabad
                  </p>
                </div>
              </div>
            </div>
          )}

          {/* SEARCH BAR */}
          <div className="relative bg-white border border-[#E5E7EB] rounded-2xl shadow-xs focus-within:border-[#16A34A]/60 transition-colors">
            <Search className="absolute left-3.5 top-1/2 -translate-y-1/2 w-4 h-4 text-[#6B7280]" />
            <input 
              type="text" 
              placeholder="Search restaurant by name, cuisine, area, city..."
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              className="w-full pl-10 pr-4 py-3.5 bg-transparent text-xs text-[#111827] placeholder-[#6B7280] focus:outline-none"
            />
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-5">
            {filteredRestaurants.map(rest => {
              const cuisines = formatCuisines(rest.cuisine);
              const locality = formatLocalityCity(rest.area, rest.city);

              return (
                <div 
                  key={rest.id}
                  onClick={() => handleSelectRestaurant(rest)}
                  className="bg-white border border-[#E5E7EB] hover:border-[#16A34A]/50 rounded-2xl overflow-hidden shadow-xs hover:shadow-md transition-all cursor-pointer flex flex-col justify-between group"
                >
                  <div className="space-y-3">
                    <div className="w-full aspect-[16/9] overflow-hidden bg-gradient-to-br from-[#F0FDF4] to-[#E5E7EB] relative flex items-center justify-center">
                      {rest.image ? (
                        <img 
                          src={rest.image} 
                          alt={rest.name} 
                          loading="lazy" 
                          className="h-full w-full object-cover group-hover:scale-105 transition-transform duration-300" 
                        />
                      ) : (
                        <div className="flex flex-col items-center justify-center text-center p-3">
                          <div className="w-10 h-10 rounded-xl bg-white border border-[#E5E7EB] flex items-center justify-center text-[#16A34A] font-extrabold text-sm mb-1 shadow-2xs">
                            {rest.name ? rest.name.charAt(0).toUpperCase() : <Utensils className="w-4 h-4 text-[#16A34A]" />}
                          </div>
                          <span className="text-xs font-extrabold text-[#111827] truncate max-w-[140px]">{rest.name}</span>
                        </div>
                      )}

                      {/* Status badge */}
                      <span className="absolute top-2.5 right-2.5">
                        {rest.openNow ? (
                          <span className="inline-flex items-center px-2 py-0.5 rounded-full text-[9px] font-extrabold uppercase tracking-wide bg-[#2E8B57] text-white shadow-2xs">
                            Open Now
                          </span>
                        ) : (
                          <span className="inline-flex items-center px-2 py-0.5 rounded-full text-[9px] font-extrabold uppercase tracking-wide bg-[#6B7280] text-white shadow-2xs">
                            Closed
                          </span>
                        )}
                      </span>

                      {/* Rating */}
                      {rest.rating !== null && rest.rating !== undefined && rest.rating > 0 && (
                        <div className="absolute bottom-2.5 right-2.5 z-10 bg-white/95 backdrop-blur-xs px-2 py-0.5 rounded-md border border-[#E5E7EB] shadow-2xs flex items-center gap-1 text-[10px] font-extrabold text-[#111827]">
                          <Star className="w-3 h-3 text-[#E5A93C] fill-[#E5A93C]" />
                          <span>{rest.rating.toFixed(1)}</span>
                        </div>
                      )}
                    </div>

                    <div className="p-3.5 space-y-1">
                      <h4 className="text-sm font-extrabold text-[#111827] group-hover:text-[#16A34A] transition-colors truncate">
                        {rest.name}
                      </h4>
                      {cuisines && (
                        <p className="text-xs text-[#6B7280] font-medium truncate">
                          {cuisines}
                        </p>
                      )}
                      <div className="flex items-center text-xs text-[#6B7280] font-medium truncate pt-0.5">
                        <MapPin className="w-3.5 h-3.5 text-[#16A34A] shrink-0 mr-1" />
                        <span className="truncate">{locality}</span>
                      </div>
                    </div>
                  </div>

                  <div className="p-3.5 pt-2 border-t border-[#F0FDF4] flex justify-between items-center text-xs">
                    <span className="text-[#6B7280] font-medium text-[11px]">Max: {rest.maxGuests} diners</span>
                    <span className="text-[#16A34A] font-extrabold flex items-center gap-1 group-hover:translate-x-0.5 transition-transform">
                      Select Restaurant →
                    </span>
                  </div>
                </div>
              );
            })}
          </div>
        </div>
      ) : (
        /* PHASE 2: BOOKING FORM WITH SELECTED RESTAURANT CARD */
        <div className="space-y-6">
          
          {/* SELECTED RESTAURANT INFORMATION PANEL */}
          <div className="bg-white border border-[#E5E7EB] rounded-2xl p-4 sm:p-5 shadow-xs flex flex-col sm:flex-row items-stretch sm:items-center gap-4 sm:gap-5">
            {/* Cover Image */}
            <div className="relative w-full sm:w-52 md:w-60 aspect-[16/9] sm:aspect-[4/3] rounded-xl overflow-hidden bg-gradient-to-br from-[#F0FDF4] to-[#E5E7EB] border border-[#E5E7EB] shrink-0 flex items-center justify-center">
              {selectedRest.image && !imgError ? (
                <img 
                  src={selectedRest.image} 
                  alt={selectedRest.name} 
                  onError={() => setImgError(true)}
                  className="w-full h-full object-cover" 
                />
              ) : (
                <div className="flex flex-col items-center justify-center p-3 text-center">
                  <div className="w-10 h-10 rounded-xl bg-white border border-[#E5E7EB] flex items-center justify-center text-[#16A34A] font-extrabold text-sm mb-1 shadow-2xs">
                    {selectedRest.name ? selectedRest.name.charAt(0).toUpperCase() : <Utensils className="w-4 h-4 text-[#16A34A]" />}
                  </div>
                  <span className="text-xs font-extrabold text-[#111827] truncate max-w-[140px]">{selectedRest.name}</span>
                </div>
              )}
            </div>

            {/* Information & Change button */}
            <div className="flex-1 flex flex-col justify-between min-w-0 space-y-2">
              <div className="flex items-center justify-between gap-2">
                <span className="text-[10px] font-extrabold text-[#6B7280] uppercase tracking-wider">
                  Restaurant Selected
                </span>
                {selectedRest.openNow ? (
                  <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-[10px] font-extrabold uppercase tracking-wide bg-[#2E8B57]/10 text-[#2E8B57] border border-[#2E8B57]/20">
                    <span className="w-1.5 h-1.5 rounded-full bg-[#2E8B57]"></span>
                    <span>Open Now</span>
                  </span>
                ) : (
                  <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-[10px] font-extrabold uppercase tracking-wide bg-[#6B7280]/10 text-[#6B7280] border border-[#6B7280]/20">
                    <span className="w-1.5 h-1.5 rounded-full bg-[#6B7280]"></span>
                    <span>Closed</span>
                  </span>
                )}
              </div>

              <div>
                <h3 className="text-lg sm:text-xl font-extrabold text-[#111827] truncate" title={selectedRest.name}>
                  {selectedRest.name}
                </h3>

                {/* Rating & Review Count */}
                {selectedRest.rating !== null && selectedRest.rating !== undefined && selectedRest.rating > 0 && (
                  <div className="flex items-center gap-1.5 text-xs text-[#111827] font-bold mt-0.5">
                    <span className="text-[#E5A93C]">⭐</span>
                    <span>{selectedRest.rating.toFixed(1)}</span>
                    {selectedRest.reviewsCount && typeof selectedRest.reviewsCount === 'number' && selectedRest.reviewsCount > 0 && (
                      <span className="text-[#6B7280] font-medium">
                        · {selectedRest.reviewsCount >= 1000 ? `${(selectedRest.reviewsCount / 1000).toFixed(1).replace(/\.0$/, '')}k` : selectedRest.reviewsCount} reviews
                      </span>
                    )}
                  </div>
                )}

                {/* Cuisines */}
                {formatCuisines(selectedRest.cuisine) && (
                  <p className="text-xs text-[#6B7280] font-medium truncate mt-0.5">
                    {formatCuisines(selectedRest.cuisine)}
                  </p>
                )}

                {/* Locality + City */}
                <div className="flex items-center text-xs text-[#6B7280] font-medium truncate mt-1">
                  <MapPin className="w-3.5 h-3.5 text-[#16A34A] shrink-0 mr-1" />
                  <span className="truncate">{formatLocalityCity(selectedRest.area, selectedRest.city)}</span>
                </div>
              </div>

              {/* Change Restaurant Action */}
              <div className="pt-2 flex justify-end">
                <button 
                  type="button" 
                  onClick={() => {
                    setSelectedRest(null);
                    setIsModifying(false);
                  }}
                  className="inline-flex items-center gap-1.5 px-3.5 py-1.5 border border-[#16A34A] text-[#16A34A] hover:bg-[#16A34A] hover:text-white rounded-xl text-xs font-bold transition-all shadow-2xs cursor-pointer"
                >
                  <Repeat className="w-3.5 h-3.5" />
                  <span>Change Restaurant</span>
                </button>
              </div>
            </div>
          </div>

          {/* MAIN RESERVATION FORM */}
          <form onSubmit={handleSubmitBooking} className="bg-white border border-[#E5E7EB] p-5 sm:p-7 rounded-2xl shadow-xs space-y-6">
            
            {/* 1. PARTY SIZE */}
            <div className="space-y-2.5">
              <div className="flex justify-between items-baseline">
                <div>
                  <label className="text-xs font-extrabold uppercase tracking-wider text-[#111827] flex items-center gap-1.5">
                    <Users className="w-4 h-4 text-[#16A34A]" />
                    <span>Party Size</span>
                  </label>
                  <p className="text-[11px] text-[#6B7280] font-medium mt-0.5">How many diners?</p>
                </div>
                <span className="text-[11px] font-bold text-[#6B7280]">
                  {selectedRest.maxGuests ? `Max ${selectedRest.maxGuests} guests` : ''}
                </span>
              </div>

              <div className="flex flex-wrap items-center gap-2">
                {partyOptions.map((num) => {
                  const isSelected = guestsCount === num;
                  return (
                    <button
                      key={num}
                      type="button"
                      onClick={() => setGuestsCount(num)}
                      className={`min-w-10 h-10 px-3.5 rounded-xl text-xs font-extrabold transition-all border cursor-pointer ${
                        isSelected
                          ? 'bg-[#16A34A] border-[#16A34A] text-white shadow-xs'
                          : 'bg-[#FFFFFF] hover:bg-white border-[#E5E7EB] hover:border-[#16A34A]/50 text-[#111827]'
                      }`}
                    >
                      {num >= 8 && selectedRest.maxGuests > 8 ? `${num}+` : num}
                    </button>
                  );
                })}

                {/* Fine-tune +/- Stepper */}
                <div className="flex items-center w-full xs:w-auto xs:ml-auto justify-between xs:justify-start bg-[#FFFFFF] border border-[#E5E7EB] rounded-xl p-1 gap-2 mt-1 xs:mt-0">
                  <button 
                    type="button" 
                    onClick={() => setGuestsCount(g => Math.max(1, g - 1))}
                    disabled={guestsCount <= 1}
                    className="w-9 h-9 sm:w-8 sm:h-8 bg-white border border-[#E5E7EB] hover:border-[#16A34A]/50 rounded-lg flex items-center justify-center text-[#111827] disabled:opacity-40 font-bold transition-all active:scale-95 cursor-pointer disabled:cursor-not-allowed"
                    aria-label="Decrease party size"
                  >
                    -
                  </button>
                  <span className="text-xs font-extrabold text-[#111827] min-w-[55px] text-center">
                    {guestsCount} {guestsCount === 1 ? 'Diner' : 'Diners'}
                  </span>
                  <button 
                    type="button" 
                    onClick={() => setGuestsCount(g => Math.min(selectedRest.maxGuests || 12, g + 1))}
                    disabled={guestsCount >= (selectedRest.maxGuests || 12)}
                    className="w-9 h-9 sm:w-8 sm:h-8 bg-white border border-[#E5E7EB] hover:border-[#16A34A]/50 rounded-lg flex items-center justify-center text-[#111827] disabled:opacity-40 font-bold transition-all active:scale-95 cursor-pointer disabled:cursor-not-allowed"
                    aria-label="Increase party size"
                  >
                    +
                  </button>
                </div>
              </div>
            </div>

            {/* 2. BOOKING DATE */}
            <div className="space-y-2">
              <div className="flex justify-between items-baseline">
                <div>
                  <label className="text-xs font-extrabold uppercase tracking-wider text-[#111827] flex items-center gap-1.5">
                    <Calendar className="w-4 h-4 text-[#16A34A]" />
                    <span>Booking Date</span>
                  </label>
                  <p className="text-[11px] text-[#6B7280] font-medium mt-0.5">Select a date</p>
                </div>
                {formattedDatePreview && (
                  <span className="text-xs font-extrabold text-[#16A34A] bg-[#F0FDF4] px-2.5 py-0.5 rounded-lg">
                    {formattedDatePreview}
                  </span>
                )}
              </div>

              <div className="relative">
                <input 
                  type="date"
                  min={todayStr}
                  value={bookDate}
                  onChange={(e) => setBookDate(e.target.value)}
                  className="w-full p-3 bg-[#FFFFFF] border border-[#E5E7EB] focus:border-[#16A34A] rounded-xl text-xs text-[#111827] font-bold focus:outline-none transition-colors cursor-pointer shadow-2xs"
                />
              </div>
            </div>

            {/* 3. SELECT TIME SLOT & CUSTOM TIME */}
            <div className="space-y-2.5">
              <div className="flex justify-between items-baseline">
                <div>
                  <label className="text-xs font-extrabold uppercase tracking-wider text-[#111827] flex items-center gap-1.5">
                    <Clock className="w-4 h-4 text-[#16A34A]" />
                    <span>Select Time Slot</span>
                  </label>
                  <p className="text-[11px] text-[#6B7280] font-medium mt-0.5">Choose an available slot or enter a custom time</p>
                </div>
                {selectedTime && (
                  <span className="text-xs font-extrabold text-[#16A34A] bg-[#F0FDF4] px-2.5 py-0.5 rounded-lg">
                    {selectedTime}
                  </span>
                )}
              </div>

              <div className="grid grid-cols-2 sm:grid-cols-4 gap-2.5">
                {(selectedRest.availableTimeSlots || []).map((slot: string) => {
                  const isSelected = !isCustomTime && selectedTime === slot;
                  return (
                    <button
                      key={slot}
                      type="button"
                      onClick={() => handleSelectStandardSlot(slot)}
                      className={`py-3 px-3 text-xs font-extrabold rounded-xl border transition-all text-center cursor-pointer ${
                        isSelected
                          ? 'bg-[#16A34A] border-[#16A34A] text-white shadow-xs'
                          : 'bg-[#FFFFFF] hover:bg-white border-[#E5E7EB] hover:border-[#16A34A]/50 text-[#111827]'
                      }`}
                    >
                      {slot}
                    </button>
                  );
                })}
                {/* Custom Time Selector Toggle Button */}
                <button
                  type="button"
                  onClick={() => {
                    setIsCustomTime(true);
                    if (customTimeInput) {
                      handleCustomTimeChange(customTimeInput);
                    }
                  }}
                  className={`py-3 px-3 text-xs font-extrabold rounded-xl border transition-all text-center cursor-pointer flex items-center justify-center gap-1.5 ${
                    isCustomTime
                      ? 'bg-[#16A34A] border-[#16A34A] text-white shadow-xs'
                      : 'bg-[#FFFFFF] hover:bg-white border-[#E5E7EB] hover:border-[#16A34A]/50 text-[#16A34A]'
                  }`}
                >
                  <Sparkles className="w-3.5 h-3.5" />
                  <span>Custom Time</span>
                </button>
              </div>

              {/* Custom Time Input & Live Bounds Validation Box */}
              {isCustomTime && (
                <div className="p-3.5 bg-[#FFFFFF] border border-[#E5E7EB] rounded-xl space-y-2 mt-2">
                  <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2">
                    <div>
                      <span className="text-xs font-extrabold text-[#111827] block">Set Preferred Dining Time</span>
                      <span className="text-[10px] text-[#6B7280]">
                        Operating Hours: {selectedRest.openingTime || '09:00'} – {selectedRest.closingTime || '22:00'}
                      </span>
                    </div>
                    <input 
                      type="time" 
                      value={customTimeInput}
                      onChange={(e) => handleCustomTimeChange(e.target.value)}
                      className="px-3 py-1.5 bg-white border border-[#E5E7EB] rounded-lg text-xs font-bold text-[#111827] focus:outline-none focus:border-[#16A34A]"
                    />
                  </div>
                  {customTimeError ? (
                    <div className="text-[11px] font-bold text-red-600 flex items-center gap-1">
                      <AlertCircle className="w-3.5 h-3.5" />
                      <span>{customTimeError}</span>
                    </div>
                  ) : (
                    <div className="text-[11px] font-bold text-[#2E8B57] flex items-center gap-1">
                      <CheckCircle2 className="w-3.5 h-3.5" />
                      <span>Valid time selected: {selectedTime}</span>
                    </div>
                  )}
                </div>
              )}
            </div>

            {/* 4. PREFERRED SEATING ZONE (If restaurant supports it) */}
            {selectedRest.supportsSeatPreference && selectedRest.supportedSeatZones && selectedRest.supportedSeatZones.length > 0 && (
              <div className="space-y-2.5">
                <div>
                  <label className="text-xs font-extrabold uppercase tracking-wider text-[#111827] flex items-center gap-1.5">
                    <Sparkles className="w-4 h-4 text-[#16A34A]" />
                    <span>Preferred Seating Area</span>
                  </label>
                  <p className="text-[11px] text-[#6B7280] font-medium mt-0.5">Subject to table availability upon arrival</p>
                </div>
                <div className="grid grid-cols-2 sm:grid-cols-4 gap-2 text-xs">
                  {selectedRest.supportedSeatZones.map((zone: string) => {
                    const isSelected = seatingPreference === zone;
                    return (
                      <button
                        key={zone}
                        type="button"
                        onClick={() => setSeatingPreference(zone)}
                        className={`py-2.5 px-3 border rounded-xl font-bold text-center transition-all cursor-pointer ${
                          isSelected
                            ? 'bg-[#16A34A] border-[#16A34A] text-white shadow-xs'
                            : 'bg-[#FFFFFF] hover:bg-white border-[#E5E7EB] hover:border-[#16A34A]/50 text-[#111827]'
                        }`}
                      >
                        {zone}
                      </button>
                    );
                  })}
                </div>
              </div>
            )}

            {/* STEP E: SELECT TABLE */}
            <div className="space-y-2.5">
              <div className="flex justify-between items-baseline">
                <div>
                  <label className="text-xs font-extrabold uppercase tracking-wider text-[#111827] flex items-center gap-1.5">
                    <LayoutGrid className="w-4 h-4 text-[#16A34A]" />
                    <span>Select a Table</span>
                    <span className="text-[10px] text-red-500 font-extrabold">*</span>
                  </label>
                  <p className="text-[11px] text-[#6B7280] font-medium mt-0.5">
                    Choose an available dining table configured at this venue
                  </p>
                </div>
                {selectedTable && (
                  <span className="text-xs font-extrabold text-[#2E8B57] bg-[#2E8B57]/10 border border-[#2E8B57]/20 px-2.5 py-0.5 rounded-lg flex items-center gap-1">
                    <CheckCircle2 className="w-3.5 h-3.5" />
                    <span>Table #{selectedTable.tableNumber} Selected</span>
                  </span>
                )}
              </div>

              {isLoadingTables ? (
                <div className="p-5 bg-[#FFFFFF] border border-[#E5E7EB] rounded-xl text-center flex items-center justify-center gap-2.5 text-xs text-[#6B7280]">
                  <div className="w-4 h-4 border-2 border-[#16A34A] border-t-transparent rounded-full animate-spin" />
                  <span>Loading venue table availability...</span>
                </div>
              ) : restaurantTables.length === 0 ? (
                <div className="p-4 bg-[#FFFFFF] border border-[#E5E7EB] rounded-xl text-center space-y-1">
                  <p className="text-xs font-extrabold text-[#111827]">No tables configured for this restaurant.</p>
                  <p className="text-[11px] text-[#6B7280]">Please contact the venue host or select another restaurant.</p>
                </div>
              ) : (
                <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-3">
                  {restaurantTables.map((tbl) => {
                    const cleanTime = (selectedTime || '').replace(/[^a-zA-Z0-9]/g, '').toLowerCase();
                    const isReserved = existingReservationsForDate.some(r => {
                      const tableMatch = r.tableId === tbl.id || String(r.tableNumber) === tbl.tableNumber;
                      if (!tableMatch) return false;
                      const rTime = (r.time || '').replace(/[^a-zA-Z0-9]/g, '').toLowerCase();
                      if (cleanTime && rTime === cleanTime) return true;
                      
                      const selectedMins = parseTimeToMinutes(selectedTime);
                      const resMins = parseTimeToMinutes(r.time);
                      if (selectedMins >= 0 && resMins >= 0) {
                        return Math.abs(selectedMins - resMins) < 90;
                      }
                      return false;
                    });
                    const hasCapacity = tbl.capacity >= guestsCount;
                    const isSelectable = tbl.isActive && tbl.status !== 'Disabled' && hasCapacity && !isReserved;
                    const isSelected = selectedTable?.id === tbl.id;

                    return (
                      <div
                        key={tbl.id}
                        onClick={() => {
                          if (isSelectable) setSelectedTable(tbl);
                        }}
                        className={`p-3.5 rounded-xl border transition-all flex flex-col justify-between ${
                          isSelected
                            ? 'bg-[#F0FDF4] border-[#16A34A] ring-1 ring-[#16A34A] shadow-xs cursor-pointer'
                            : isSelectable
                            ? 'bg-[#FFFFFF] hover:bg-white border-[#E5E7EB] hover:border-[#16A34A]/50 shadow-2xs cursor-pointer'
                            : 'bg-slate-50 border-slate-200 opacity-60 cursor-not-allowed'
                        }`}
                      >
                        <div className="flex items-center justify-between">
                          <div className="flex items-center gap-2">
                            <span className={`w-8 h-8 rounded-lg flex items-center justify-center text-xs font-black ${
                              isSelected
                                ? 'bg-[#16A34A] text-white'
                                : isSelectable
                                ? 'bg-white border border-[#E5E7EB] text-[#111827]'
                                : 'bg-slate-200 text-slate-500'
                            }`}>
                              #{tbl.tableNumber}
                            </span>
                            <div>
                              <h5 className="text-xs font-extrabold text-[#111827]">{tbl.tableName || `Table ${tbl.tableNumber}`}</h5>
                              <span className="text-[10px] text-[#6B7280] font-medium">{tbl.section || 'Dining Area'}</span>
                            </div>
                          </div>
                          <span className="text-[11px] font-extrabold text-[#6B7280] flex items-center gap-1">
                            <Users className="w-3 h-3 text-[#16A34A]" />
                            <span>{tbl.capacity} seats</span>
                          </span>
                        </div>

                        <div className="pt-2.5 mt-2 border-t border-[#E5E7EB]/60 flex items-center justify-between text-[10px]">
                          {isReserved ? (
                            <span className="text-red-600 font-extrabold flex items-center gap-1">
                              <span className="w-1.5 h-1.5 rounded-full bg-red-500" />
                              <span>Booked at {selectedTime || 'this slot'}</span>
                            </span>
                          ) : !hasCapacity ? (
                            <span className="text-amber-700 font-bold flex items-center gap-1">
                              <span className="w-1.5 h-1.5 rounded-full bg-amber-500" />
                              <span>Max {tbl.capacity} (Need {guestsCount})</span>
                            </span>
                          ) : isSelected ? (
                            <span className="text-[#16A34A] font-extrabold flex items-center gap-1">
                              <CheckCircle2 className="w-3 h-3" />
                              <span>Selected Table</span>
                            </span>
                          ) : (
                            <span className="text-[#2E8B57] font-extrabold flex items-center gap-1">
                              <span className="w-1.5 h-1.5 rounded-full bg-[#2E8B57]" />
                              <span>Available</span>
                            </span>
                          )}

                          {isSelectable && !isSelected && (
                            <span className="text-[#16A34A] font-bold group-hover:underline">
                              Select Table →
                            </span>
                          )}
                        </div>
                      </div>
                    );
                  })}
                </div>
              )}
            </div>

            {/* 5. SPECIAL REQUESTS */}
            <div className="space-y-1.5">
              <div className="flex justify-between items-baseline">
                <div>
                  <label className="text-xs font-extrabold uppercase tracking-wider text-[#111827] flex items-center gap-1.5">
                    <FileText className="w-4 h-4 text-[#16A34A]" />
                    <span>Special Requests</span>
                    <span className="text-[10px] font-normal text-[#6B7280] lowercase">(optional)</span>
                  </label>
                  <p className="text-[11px] text-[#6B7280] font-medium mt-0.5">Let us know if you have any special requirements</p>
                </div>
                <span className="text-[10px] font-bold text-[#6B7280]">
                  {specialNotes.length} / 200
                </span>
              </div>

              <textarea
                value={specialNotes}
                maxLength={200}
                onChange={(e) => setSpecialNotes(e.target.value)}
                className="w-full p-3.5 bg-[#FFFFFF] border border-[#E5E7EB] focus:border-[#16A34A] rounded-xl text-xs text-[#111827] placeholder-[#6B7280] focus:outline-none h-24 resize-none transition-colors shadow-2xs"
              />
            </div>

            {/* 6. PRIMARY CTA: CONFIRM BOOKING */}
            <div className="pt-2 space-y-2">
              <button
                type="button"
                id="confirm-booking-btn"
                onClick={() => handleSubmitBooking()}
                disabled={isSubmitting}
                className="w-full h-14 bg-[#16A34A] hover:bg-[#166534] text-white font-extrabold rounded-xl flex items-center justify-center gap-2 text-sm sm:text-base shadow-sm hover:shadow transition-all cursor-pointer disabled:opacity-60 disabled:cursor-not-allowed active:scale-[0.99]"
              >
                {isSubmitting ? (
                  <>
                    <div className="w-5 h-5 border-2 border-white border-t-transparent rounded-full animate-spin" />
                    <span>Confirming Reservation...</span>
                  </>
                ) : (
                  <>
                    <Calendar className="w-4.5 h-4.5" />
                    <span>{isModifying ? 'Update Booking Slot' : 'Confirm Booking →'}</span>
                  </>
                )}
              </button>

              <p className="text-[11px] text-center text-[#6B7280] font-medium flex items-center justify-center gap-1.5 pt-1">
                <Lock className="w-3.5 h-3.5 text-[#16A34A]" />
                <span>Your reservation request is submitted directly to the restaurant host.</span>
              </p>
            </div>

          </form>

          {/* TRUST / REASSURANCE SECTION */}
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-4 pt-2">
            <div className="bg-white border border-[#E5E7EB] rounded-2xl p-4 flex items-center gap-3 shadow-2xs">
              <div className="w-10 h-10 rounded-full bg-[#F0FDF4] flex items-center justify-center text-[#16A34A] shrink-0">
                <Utensils className="w-5 h-5" />
              </div>
              <div>
                <h5 className="text-xs font-extrabold text-[#111827]">Easy Reservations</h5>
                <p className="text-[11px] text-[#6B7280] font-medium">Quick & hassle-free</p>
              </div>
            </div>

            <div className="bg-white border border-[#E5E7EB] rounded-2xl p-4 flex items-center gap-3 shadow-2xs">
              <div className="w-10 h-10 rounded-full bg-[#F0FDF4] flex items-center justify-center text-[#16A34A] shrink-0">
                <ShieldCheck className="w-5 h-5" />
              </div>
              <div>
                <h5 className="text-xs font-extrabold text-[#111827]">Secure Booking</h5>
                <p className="text-[11px] text-[#6B7280] font-medium">Your data is safe</p>
              </div>
            </div>

            <div className="bg-white border border-[#E5E7EB] rounded-2xl p-4 flex items-center gap-3 shadow-2xs">
              <div className="w-10 h-10 rounded-full bg-[#F0FDF4] flex items-center justify-center text-[#16A34A] shrink-0">
                <Heart className="w-5 h-5" />
              </div>
              <div>
                <h5 className="text-xs font-extrabold text-[#111827]">Great Dining</h5>
                <p className="text-[11px] text-[#6B7280] font-medium">We can't wait to serve you</p>
              </div>
            </div>
          </div>

        </div>
      )}

    </div>
  );
};

export default TableBooking;
