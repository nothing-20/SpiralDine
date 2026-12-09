import React, { useState, useEffect } from 'react';
import { useSearchParams, useNavigate } from 'react-router-dom';
import { useAuth } from '../../../context/AuthContext';
import { 
  collection, getDocs, getDoc, doc, setDoc, deleteDoc, onSnapshot, query, where, orderBy, addDoc 
} from 'firebase/firestore';
import { deleteUser, updateProfile } from 'firebase/auth';
import { db, auth } from '../../../config/firebase';
import { authService } from '../../../shared/services/authService';
import Card from '../../../components/ui/Card/Card';
import Badge from '../../../components/ui/Badge/Badge';
import Button from '../../../components/ui/Button/Button';
import Input from '../../../components/ui/Input/Input';
import { 
  User, Settings, Check, Award, Heart, Bell, ChevronRight, 
  ChevronLeft, MapPin, Calendar, Clock, CreditCard, Wallet, 
  ShieldAlert, BookOpen, LogOut, ArrowRight, Star, Plus, Trash2, Navigation,
  ShoppingBag, Utensils, Receipt, HelpCircle, AlertCircle, FileText, Lock,
  Globe, ShieldCheck, MessageSquare, AlertTriangle, ChevronDown, ChevronUp, Edit3
} from 'lucide-react';
import toast from 'react-hot-toast';
import { getUserFriendlyError } from '../../../shared/utils/userFriendlyError';
import { useCurrency } from '../../../context/CurrencyContext';
import { useTheme, TThemePreference } from '../../../shared/services/ThemeContext';

interface IAddress {
  id: string;
  name: string;
  detail: string;
}

interface IReservation {
  id: string;
  restaurantId: string;
  restaurantName: string;
  date: string;
  time: string;
  guests: number;
  status: string;
  tableNumber?: string;
  specialNotes?: string;
  seatingPreference?: string;
  directions?: string;
  lat?: number;
  lng?: number;
}

interface IReview {
  id: string;
  restaurantName: string;
  starRating: number;
  rating?: string;
  notes: string;
  createdAt: string;
  status: string;
}

interface IReceiptOrder {
  id: string;
  orderId: string;
  restaurantName: string;
  total: number;
  subtotal?: number;
  tax?: number;
  serviceCharge?: number;
  discount?: number;
  paymentStatus: string;
  paymentMethod?: string;
  createdAt: string;
  items?: Array<{ name: string; quantity: number; price: number }>;
}

interface ISupportTicket {
  id: string;
  ticketId: string;
  category: string;
  description: string;
  status: string;
  orderId?: string;
  bookingId?: string;
  createdAt: string;
  responseMessage?: string;
}

export const ProfilePage: React.FC = () => {
  const { user, logout } = useAuth();
  const { setThemePreference } = useTheme();
  const navigate = useNavigate();
  const [searchParams, setSearchParams] = useSearchParams();
  const { formatCurrency } = useCurrency();

  const [activeSection, setActiveSection] = useState<string>(() => {
    return searchParams.get('section') || 'menu';
  });

  useEffect(() => {
    const section = searchParams.get('section');
    if (section) {
      setActiveSection(section);
    } else {
      setActiveSection('menu');
    }
  }, [searchParams]);

  const handleSectionChange = (section: string) => {
    if (section === 'menu') {
      searchParams.delete('section');
      setSearchParams(searchParams);
    } else {
      setSearchParams({ section });
    }
    setActiveSection(section);
  };

  // State: Personal Information
  const [displayName, setDisplayName] = useState(user?.displayName || user?.email?.split('@')[0] || 'Customer');
  const [phoneNumber, setPhoneNumber] = useState(user?.phoneNumber || '');
  const [contactEmail, setContactEmail] = useState(user?.email || '');
  const [preferredCity, setPreferredCity] = useState(() => {
    try {
      const saved = localStorage.getItem('diner_location');
      if (saved) {
        const parsed = JSON.parse(saved);
        if (parsed.city) return parsed.city;
      }
    } catch {}
    return 'Hyderabad';
  });
  const [dateOfBirth, setDateOfBirth] = useState('');
  const [anniversaryDate, setAnniversaryDate] = useState('');
  const [gender, setGender] = useState('');
  const [diningBio, setDiningBio] = useState('');
  const [avatarColor, setAvatarColor] = useState('#16A34A');
  const [isSavingPersonal, setIsSavingPersonal] = useState(false);
  const [dietaryPrefs, setDietaryPrefs] = useState<string[]>([]);
  const [allergens, setAllergens] = useState<string[]>([]);
  const [preferredCuisines, setPreferredCuisines] = useState<string[]>([]);
  const [diningMethod, setDiningMethod] = useState('Dine In');
  const [isVeg, setIsVeg] = useState(false);

  // State: Saved Addresses
  const [addresses, setAddresses] = useState<IAddress[]>([]);
  const [newAddrName, setNewAddrName] = useState('');
  const [newAddrDetail, setNewAddrDetail] = useState('');

  // State: Reservations
  const [reservations, setReservations] = useState<IReservation[]>([]);
  const [isReservationsLoading, setIsReservationsLoading] = useState(false);

  // State: Wallet
  const [walletBalance, setWalletBalance] = useState(0);
  const [topUpAmount, setTopUpAmount] = useState('');
  const [loyaltyPoints, setLoyaltyPoints] = useState(120);

  // State: Favourites
  const [favourites, setFavourites] = useState<any[]>([]);
  const [isFavouritesLoading, setIsFavouritesLoading] = useState(false);

  // State: Reviews
  const [customerReviews, setCustomerReviews] = useState<IReview[]>([]);

  // State: Receipts
  const [receiptOrders, setReceiptOrders] = useState<IReceiptOrder[]>([]);
  const [selectedReceipt, setSelectedReceipt] = useState<IReceiptOrder | null>(null);

  // State: Notifications preferences
  const [notifOrder, setNotifOrder] = useState(true);
  const [notifBooking, setNotifBooking] = useState(true);
  const [notifBill, setNotifBill] = useState(true);
  const [notifPromo, setNotifPromo] = useState(false);
  const [notifPush, setNotifPush] = useState(true);
  const [notifEmail, setNotifEmail] = useState(false);

  // State: App Settings
  const [appTheme, setAppTheme] = useState('System');
  const [appLang, setAppLang] = useState('English');
  const [appTextSize, setAppTextSize] = useState('Medium');

  // State: Support Tickets
  const [supportTickets, setSupportTickets] = useState<ISupportTicket[]>([]);
  const [supportCategory, setSupportCategory] = useState('Order Issue');
  const [supportDesc, setSupportDesc] = useState('');
  const [supportRefId, setSupportRefId] = useState('');
  const [isSubmittingTicket, setIsSubmittingTicket] = useState(false);

  // Modals
  const [showPrivacyModal, setShowPrivacyModal] = useState(false);
  const [showTermsModal, setShowTermsModal] = useState(false);
  const [showDeleteModal, setShowDeleteModal] = useState(false);

  // Stream profile document
  useEffect(() => {
    if (!user?.uid) return;

    let unsubUser = () => {};
    let unsubAddr = () => {};

    const setupProfileStream = async () => {
      let targetCol = 'customers';
      try {
        const custSnap = await getDoc(doc(db, 'customers', user.uid));
        if (!custSnap.exists()) {
          const userSnap = await getDoc(doc(db, 'users', user.uid));
          if (userSnap.exists()) targetCol = 'users';
        }
      } catch (_e) {}

      const userDocRef = doc(db, targetCol, user.uid);
      unsubUser = onSnapshot(userDocRef, (snap) => {
        if (snap.exists()) {
          const d = snap.data();
          if (d.displayName) setDisplayName(d.displayName);
          else if (d.fullName) setDisplayName(d.fullName);
          if (d.phoneNumber || d.phone) setPhoneNumber(d.phoneNumber || d.phone);
          if (d.email || user?.email) setContactEmail(d.email || user?.email || '');
          if (d.preferredCity) setPreferredCity(d.preferredCity);
          if (d.dateOfBirth) setDateOfBirth(d.dateOfBirth);
          if (d.anniversaryDate) setAnniversaryDate(d.anniversaryDate);
          if (d.gender) setGender(d.gender);
          if (d.diningBio) setDiningBio(d.diningBio);
          if (d.avatarColor) setAvatarColor(d.avatarColor);
          if (d.walletBalance !== undefined) setWalletBalance(d.walletBalance);
          if (d.loyaltyPoints !== undefined) setLoyaltyPoints(d.loyaltyPoints);
          if (d.dietaryPrefs) setDietaryPrefs(d.dietaryPrefs);
          if (d.allergens) setAllergens(d.allergens);
          if (d.preferredCuisines) setPreferredCuisines(d.preferredCuisines);
          if (d.diningMethod) setDiningMethod(d.diningMethod);
          if (d.isVeg !== undefined) setIsVeg(d.isVeg);
          if (d.theme) {
            setAppTheme(d.theme);
            const normalized = String(d.theme).toLowerCase();
            if (normalized === 'light' || normalized === 'dark' || normalized === 'system') {
              setThemePreference(normalized as TThemePreference);
            }
          }
          if (d.language) setAppLang(d.language);
          if (d.textSize) setAppTextSize(d.textSize);
          if (d.notificationPreferences) {
            const np = d.notificationPreferences;
            if (np.orderUpdates !== undefined) setNotifOrder(np.orderUpdates);
            if (np.bookingUpdates !== undefined) setNotifBooking(np.bookingUpdates);
            if (np.billUpdates !== undefined) setNotifBill(np.billUpdates);
            if (np.promotionalOffers !== undefined) setNotifPromo(np.promotionalOffers);
            if (np.pushEnabled !== undefined) setNotifPush(np.pushEnabled);
            if (np.emailEnabled !== undefined) setNotifEmail(np.emailEnabled);
          }
        }
      });

      // Stream addresses
      const addrRef = collection(db, targetCol, user.uid, 'addresses');
      unsubAddr = onSnapshot(addrRef, (snap) => {
        const list: IAddress[] = [];
        snap.forEach(docSnap => list.push({ id: docSnap.id, ...docSnap.data() } as IAddress));
        setAddresses(list);
      }, () => setAddresses([]));
    };

    setupProfileStream();

    return () => {
      unsubUser();
      unsubAddr();
    };
  }, [user?.uid]);

  // Stream reservations
  useEffect(() => {
    if (!user?.uid) return;
    setIsReservationsLoading(true);

    const colRef = collection(db, 'customers', user.uid, 'reservations');
    const unsub = onSnapshot(colRef, (snap) => {
      const list: IReservation[] = [];
      snap.forEach(d => {
        list.push({ id: d.id, ...d.data() } as IReservation);
      });
      list.sort((a, b) => new Date(b.date).getTime() - new Date(a.date).getTime());
      setReservations(list);
      setIsReservationsLoading(false);
    }, () => {
      // Fallback to users/{uid}/reservations
      const fallbackRef = collection(db, 'users', user.uid, 'reservations');
      onSnapshot(fallbackRef, (fSnap) => {
        const list: IReservation[] = [];
        fSnap.forEach(d => list.push({ id: d.id, ...d.data() } as IReservation));
        list.sort((a, b) => new Date(b.date).getTime() - new Date(a.date).getTime());
        setReservations(list);
        setIsReservationsLoading(false);
      }, () => {
        setReservations([]);
        setIsReservationsLoading(false);
      });
    });

    return () => unsub();
  }, [user?.uid]);

  // Stream favourites in real-time from Firestore
  useEffect(() => {
    if (!user?.uid) return;
    setIsFavouritesLoading(true);

    const favRef = collection(db, 'customers', user.uid, 'favorites');
    const unsub = onSnapshot(favRef, async (snap) => {
      const favList: any[] = [];
      for (const d of snap.docs) {
        const data = d.data();
        const restId = d.id;
        let restName = data.restaurantName || data.name || '';
        let restCuisine = data.cuisine || '';
        let restRating = data.rating || 4.5;

        // Attempt to fetch name/cuisine from restaurant document if missing
        if (!restName) {
          try {
            const restSnap = await getDoc(doc(db, 'restaurants', restId));
            if (restSnap.exists()) {
              const rData = restSnap.data();
              restName = rData.name || 'Restaurant';
              restCuisine = (rData.cuisines && rData.cuisines[0]) || rData.cuisine || '';
              restRating = rData.rating || 4.5;
            }
          } catch (_e) {}
        }

        favList.push({
          id: restId,
          name: restName || 'Spiral Partner Bistro',
          cuisine: restCuisine || 'Multi-Cuisine',
          rating: restRating
        });
      }
      setFavourites(favList);
      setIsFavouritesLoading(false);
    }, () => {
      setFavourites([]);
      setIsFavouritesLoading(false);
    });

    return () => unsub();
  }, [user?.uid]);

  // Stream reviews
  useEffect(() => {
    if (!user?.uid) return;

    const revRef = collection(db, 'customers', user.uid, 'reviews');
    const unsub = onSnapshot(revRef, (snap) => {
      const list: IReview[] = [];
      snap.forEach(d => {
        const data = d.data();
        list.push({
          id: d.id,
          restaurantName: data.restaurantName || 'Restaurant',
          starRating: data.starRating || 5,
          rating: data.rating || 'Excellent',
          notes: data.notes || data.comments || '',
          createdAt: data.createdAt || '',
          status: data.status || 'Published'
        });
      });
      list.sort((a, b) => new Date(b.createdAt).getTime() - new Date(a.createdAt).getTime());
      setCustomerReviews(list);
    }, () => setCustomerReviews([]));

    return () => unsub();
  }, [user?.uid]);

  // Stream Receipts / Orders
  useEffect(() => {
    if (!user?.uid) return;

    const ordersRef = collection(db, 'customers', user.uid, 'orders');
    const unsub = onSnapshot(ordersRef, (snap) => {
      const list: IReceiptOrder[] = [];
      snap.forEach(d => {
        const data = d.data();
        list.push({
          id: d.id,
          orderId: data.orderId || d.id,
          restaurantName: data.restaurantName || 'Spiral Dine Partner',
          total: data.total || 0,
          subtotal: data.subtotal || data.total || 0,
          tax: data.tax || 0,
          serviceCharge: data.serviceCharge || 0,
          discount: data.discount || 0,
          paymentStatus: data.paymentStatus || 'paid',
          paymentMethod: data.paymentMethod || 'Online',
          createdAt: data.createdAt || '',
          items: data.items || []
        });
      });
      list.sort((a, b) => new Date(b.createdAt).getTime() - new Date(a.createdAt).getTime());
      setReceiptOrders(list);
    }, () => setReceiptOrders([]));

    return () => unsub();
  }, [user?.uid]);

  // Stream Support Tickets
  useEffect(() => {
    if (!user?.uid) return;

    const q = query(
      collection(db, 'supportTickets'),
      where('customerId', '==', user.uid)
    );
    const unsub = onSnapshot(q, (snap) => {
      const list: ISupportTicket[] = [];
      snap.forEach(d => {
        const data = d.data();
        list.push({
          id: d.id,
          ticketId: data.ticketId || d.id,
          category: data.category || 'General Inquiry',
          description: data.description || '',
          status: data.status || 'open',
          orderId: data.orderId,
          bookingId: data.bookingId,
          createdAt: data.createdAt || '',
          responseMessage: data.responseMessage
        });
      });
      list.sort((a, b) => new Date(b.createdAt).getTime() - new Date(a.createdAt).getTime());
      setSupportTickets(list);
    }, () => setSupportTickets([]));

    return () => unsub();
  }, [user?.uid]);

  // Handlers
  const handleSavePersonalInfo = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!user?.uid) return;

    const cleanName = displayName.trim();
    if (!cleanName) {
      toast.error('Please enter your name.');
      return;
    }

    setIsSavingPersonal(true);
    try {
      const nowIso = new Date().toISOString();
      const cleanEmail = (user?.email || contactEmail || '').trim().toLowerCase();
      const cleanPhone = phoneNumber.trim();
      const cleanCity = preferredCity.trim();
      const payload = {
        uid: user.uid,
        role: user.role || 'customer',
        displayName: cleanName,
        fullName: cleanName,
        phoneNumber: cleanPhone,
        phone: cleanPhone,
        ...(cleanEmail ? { email: cleanEmail } : {}),
        preferredCity: cleanCity,
        dateOfBirth: dateOfBirth.trim(),
        anniversaryDate: anniversaryDate.trim(),
        gender: gender.trim(),
        diningBio: diningBio.trim(),
        avatarColor: avatarColor || '#16A34A',
        updatedAt: nowIso
      };

      await setDoc(doc(db, 'customers', user.uid), payload, { merge: true });
      await setDoc(doc(db, 'users', user.uid), payload, { merge: true }).catch(() => {});

      if (auth.currentUser) {
        await updateProfile(auth.currentUser, { displayName: cleanName }).catch(() => {});
      }

      if (cleanCity) {
        try {
          const prevRaw = localStorage.getItem('diner_location');
          const prevObj = prevRaw ? JSON.parse(prevRaw) : {};
          localStorage.setItem('diner_location', JSON.stringify({ ...prevObj, city: cleanCity }));
          window.dispatchEvent(new Event('diner_location_changed'));
        } catch {}
      }

      toast.success('Profile updated successfully!');
      handleSectionChange('menu');
    } catch (err: any) {
      console.error(err);
      toast.error('Failed to update profile.');
    } finally {
      setIsSavingPersonal(false);
    }
  };

  const handleSaveDiningPreferences = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!user?.uid) return;

    try {
      const nowIso = new Date().toISOString();
      const payload = {
        dietaryPrefs,
        allergens,
        preferredCuisines,
        diningMethod,
        isVeg,
        updatedAt: nowIso
      };

      await setDoc(doc(db, 'customers', user.uid), payload, { merge: true });
      await setDoc(doc(db, 'users', user.uid), payload, { merge: true }).catch(() => {});
      toast.success('Dining preferences synchronized.');
      handleSectionChange('menu');
    } catch (err) {
      console.error(err);
      toast.error('Failed to save dining preferences.');
    }
  };

  const handleSaveNotificationPreferences = async () => {
    if (!user?.uid) return;

    try {
      const nowIso = new Date().toISOString();
      const payload = {
        notificationPreferences: {
          orderUpdates: notifOrder,
          bookingUpdates: notifBooking,
          billUpdates: notifBill,
          promotionalOffers: notifPromo,
          pushEnabled: notifPush,
          emailEnabled: notifEmail
        },
        updatedAt: nowIso
      };

      await setDoc(doc(db, 'customers', user.uid), payload, { merge: true });
      toast.success('Notification preferences updated.');
    } catch (err) {
      console.error(err);
      toast.error('Failed to update notifications.');
    }
  };

  const handleSaveAppSettings = async () => {
    if (!user?.uid) return;

    try {
      const nowIso = new Date().toISOString();
      const payload = {
        theme: appTheme,
        language: appLang,
        textSize: appTextSize,
        updatedAt: nowIso
      };

      await setDoc(doc(db, 'customers', user.uid), payload, { merge: true });
      toast.success('App preferences saved.');
    } catch (err) {
      console.error(err);
      toast.error('Failed to save settings.');
    }
  };

  const handlePasswordReset = async () => {
    if (!user?.email) {
      toast.error('No registered email found.');
      return;
    }
    try {
      await authService.resetPassword(user.email);
      toast.success(`Password reset instructions sent to ${user.email}`);
    } catch (err: any) {
      console.error('[ProfilePage] Reset password error:', err);
      toast.error(getUserFriendlyError(err, 'Unable to send password reset instructions. Please try again.'));
    }
  };

  const handleDeleteAccount = async () => {
    if (!user) return;
    try {
      const nowIso = new Date().toISOString();
      await setDoc(doc(db, 'customers', user.uid), {
        displayName: 'Deleted User',
        phoneNumber: null,
        isDeleted: true,
        deletedAt: nowIso,
        updatedAt: nowIso
      }, { merge: true });

      if (auth.currentUser) {
        await deleteUser(auth.currentUser);
      }
      setShowDeleteModal(false);
      toast.success('Account permanently deleted.');
      navigate('/customer/login');
    } catch (err: any) {
      console.error(err);
      toast.error(getUserFriendlyError(err, 'For your security, please sign in again before deleting your account.'));
    }
  };

  const handleRemoveFavourite = async (restaurantId: string) => {
    if (!user?.uid) return;
    try {
      await deleteDoc(doc(db, 'customers', user.uid, 'favorites', restaurantId));
      setFavourites(prev => prev.filter(f => f.id !== restaurantId));
      toast.success('Removed from favourites.');
    } catch (e) {
      toast.error('Failed to remove favourite.');
    }
  };

  const handleCancelBooking = async (resId: string, restId: string) => {
    try {
      if (user?.uid) {
        await deleteDoc(doc(db, 'customers', user.uid, 'reservations', resId)).catch(() => {});
        await deleteDoc(doc(db, 'users', user.uid, 'reservations', resId)).catch(() => {});
      }
      await deleteDoc(doc(db, 'restaurants', restId, 'reservations', resId));
      setReservations(reservations.filter(r => r.id !== resId));
      toast.success('Reservation booking cancelled.');
    } catch (e) {
      console.error(e);
      toast.error('Failed to cancel reservation.');
    }
  };

  const handleSubmitSupportTicket = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!user?.uid) return;
    if (!supportDesc.trim()) {
      toast.error('Please describe your issue.');
      return;
    }

    setIsSubmittingTicket(true);
    try {
      const nowIso = new Date().toISOString();
      const ticketId = `TICK-${Math.floor(100000 + Math.random() * 900000)}`;

      await setDoc(doc(db, 'supportTickets', ticketId), {
        id: ticketId,
        ticketId,
        customerId: user.uid,
        customerName: displayName,
        customerEmail: user.email || '',
        category: supportCategory,
        description: supportDesc.trim(),
        orderId: supportRefId.trim() || null,
        status: 'open',
        createdAt: nowIso,
        updatedAt: nowIso
      });

      toast.success('Support request logged. We will get back to you!');
      setSupportDesc('');
      setSupportRefId('');
      setIsSubmittingTicket(false);
    } catch (err) {
      console.error(err);
      toast.error('Failed to submit support request.');
      setIsSubmittingTicket(false);
    }
  };

  const handleAddAddress = (e: React.FormEvent) => {
    e.preventDefault();
    if (!newAddrName.trim() || !newAddrDetail.trim()) return;
    const newAddr: IAddress = {
      id: Date.now().toString(),
      name: newAddrName,
      detail: newAddrDetail
    };
    setAddresses([...addresses, newAddr]);
    setNewAddrName('');
    setNewAddrDetail('');
    toast.success('New address book location registered.');
  };

  const handleDeleteAddress = (id: string) => {
    setAddresses(addresses.filter(a => a.id !== id));
    toast.success('Address removed.');
  };

  const handleWalletTopUp = (e: React.FormEvent) => {
    e.preventDefault();
    const val = parseFloat(topUpAmount);
    if (isNaN(val) || val <= 0) {
      toast.error('Enter a valid amount.');
      return;
    }
    setWalletBalance(b => b + val);
    setTopUpAmount('');
    toast.success(`Top Up of ${formatCurrency(val)} completed successfully!`);
  };

  const triggerLogout = async () => {
    try {
      await logout();
      toast.success('Logged out successfully.');
      navigate('/customer/login');
    } catch (e) {
      console.error(e);
      toast.error('Failed to sign out.');
    }
  };

  const MenuRow = ({ icon: Icon, title, desc, onClick }: { icon: any, title: string, desc: string, onClick: () => void }) => (
    <button 
      onClick={onClick}
      className="w-full p-4 bg-white border border-[#E5E7EB] hover:border-[#16A34A]/40 rounded-2xl flex items-center justify-between transition-all shadow-xs hover:shadow-md cursor-pointer"
    >
      <div className="flex items-center space-x-3.5">
        <div className="w-10 h-10 bg-[#FFFFFF] border border-[#E5E7EB] rounded-xl flex items-center justify-center text-[#16A34A]">
          <Icon className="w-4.5 h-4.5" />
        </div>
        <div className="text-left space-y-0.5">
          <h4 className="text-xs font-extrabold text-[#111827]">{title}</h4>
          <p className="text-[10px] text-[#6B7280] font-medium">{desc}</p>
        </div>
      </div>
      <ChevronRight className="w-4 h-4 text-[#6B7280]" />
    </button>
  );

  return (
    <div className="max-w-4xl mx-auto space-y-6 text-left px-4 sm:px-6 py-6">
      
      {/* HEADER SECTION */}
      {activeSection !== 'menu' && (
        <button 
          onClick={() => handleSectionChange('menu')}
          className="flex items-center space-x-1.5 text-xs text-[#16A34A] hover:underline font-extrabold transition-all cursor-pointer"
        >
          <ChevronLeft className="w-4 h-4" />
          <span>Back to Profile Hub</span>
        </button>
      )}

      {/* RENDER DYNAMIC SUB-SECTIONS */}
      {activeSection === 'menu' && (
        <div className="space-y-6">
          {/* Profile Quick Summary */}
          <div className="bg-white border border-[#E5E7EB] p-4 sm:p-6 rounded-3xl flex flex-col sm:flex-row sm:items-center justify-between gap-4 shadow-xs">
            <div className="flex items-center space-x-3 sm:space-x-4 min-w-0 flex-1">
              <div
                style={{ backgroundColor: avatarColor || '#16A34A' }}
                className="w-12 h-12 sm:w-14 sm:h-14 rounded-2xl flex items-center justify-center text-base sm:text-lg font-extrabold text-white shadow-md shrink-0"
              >
                {displayName.trim().substring(0, 2).toUpperCase() || 'SD'}
              </div>
              <div className="space-y-1 min-w-0 flex-1">
                <h3 className="text-sm sm:text-base font-extrabold text-[#111827] truncate">{displayName}</h3>
                <div className="flex flex-wrap items-center gap-1.5 sm:gap-2">
                  <span className="text-[9px] bg-[#FFFFFF] text-[#16A34A] border border-[#E5E7EB] px-2 py-0.5 rounded-full uppercase tracking-wider font-extrabold block shrink-0">
                    Verified Customer
                  </span>
                  {(user?.email || contactEmail) && (
                    <span className="text-[10.5px] sm:text-[11px] text-[#6B7280] font-medium truncate max-w-[180px] sm:max-w-none">{user?.email || contactEmail}</span>
                  )}
                  {phoneNumber && (
                    <span className="text-[10.5px] sm:text-[11px] text-[#6B7280] font-medium">{phoneNumber}</span>
                  )}
                </div>
                {(preferredCity || diningBio) && (
                  <p className="text-[11px] text-[#6B7280] truncate">
                    {[preferredCity, diningBio].filter(Boolean).join(' · ')}
                  </p>
                )}
              </div>
            </div>
            <button
              type="button"
              onClick={() => handleSectionChange('personal')}
              className="inline-flex items-center justify-center gap-1.5 px-4 py-2 rounded-xl bg-[#FAF8F5] hover:bg-[#F0FDF4] border border-[#E5E7EB] hover:border-[#16A34A] text-xs font-extrabold text-[#111827] transition-all cursor-pointer shrink-0"
            >
              <Edit3 className="w-3.5 h-3.5 text-[#16A34A]" />
              <span>Edit Profile</span>
            </button>
          </div>

          {/* Wallet Balance Card Teaser */}
          <div className="p-5 bg-gradient-to-br from-[#FFFFFF] via-[#FFFCF9] to-[#FFF3EB] border border-[#E5E7EB] rounded-3xl flex items-center justify-between shadow-xs">
            <div className="flex items-center space-x-3.5">
              <div className="w-10 h-10 bg-[#16A34A]/10 border border-[#16A34A]/20 rounded-2xl flex items-center justify-center text-[#16A34A]">
                <Wallet className="w-5 h-5" />
              </div>
              <div>
                <span className="text-[9px] text-[#6B7280] font-extrabold uppercase block tracking-wider">Spiral Dine Pay Balance</span>
                <span className="text-base font-extrabold text-[#111827]">{formatCurrency(walletBalance)}</span>
              </div>
            </div>
            <button 
              onClick={() => handleSectionChange('wallet')}
              className="text-xs bg-[#16A34A] hover:bg-[#166534] text-white font-extrabold px-4 py-2 rounded-xl shadow-md shadow-[#16A34A]/20 cursor-pointer transition-all"
            >
              Add Money
            </button>
          </div>

          {/* 1. MY ACTIVITY */}
          <div className="space-y-2">
            <h4 className="text-xs font-extrabold text-[#111827] uppercase tracking-wider px-1">My Activity</h4>
            <div className="space-y-2.5">
              <MenuRow 
                icon={ShoppingBag} 
                title="My Orders" 
                desc="Track active kitchen orders and view completed dining sessions" 
                onClick={() => navigate('/customer/orders')}
              />
              <MenuRow 
                icon={Calendar} 
                title="My Table Bookings" 
                desc="Upcoming, confirmed & past table reservations" 
                onClick={() => handleSectionChange('reservations')}
              />
              <MenuRow 
                icon={Heart} 
                title="My Favourites" 
                desc="Saved dining spots & quick access to menus" 
                onClick={() => handleSectionChange('favorites')}
              />
              <MenuRow 
                icon={Star} 
                title="My Reviews & Ratings" 
                desc="Your submitted dining feedback and restaurant ratings" 
                onClick={() => handleSectionChange('reviews')}
              />
              <MenuRow 
                icon={Receipt} 
                title="My Receipts" 
                desc="Verified tax invoices and payment summaries" 
                onClick={() => handleSectionChange('receipts')}
              />
            </div>
          </div>

          {/* 2. PREFERENCES & SETTINGS */}
          <div className="space-y-2">
            <h4 className="text-xs font-extrabold text-[#111827] uppercase tracking-wider px-1">Preferences & Personalization</h4>
            <div className="space-y-2.5">
              <MenuRow 
                icon={User} 
                title="Personal Information" 
                desc="Update name, registered email, and contact phone" 
                onClick={() => handleSectionChange('personal')}
              />
              <MenuRow 
                icon={Utensils} 
                title="Dining Preferences" 
                desc="Pure veg toggle, preferred cuisines, food allergies & dietary habits" 
                onClick={() => handleSectionChange('dining_prefs')}
              />
              <MenuRow 
                icon={Settings} 
                title="App Settings" 
                desc="Theme selection (Light/Dark), app language, and text size" 
                onClick={() => handleSectionChange('settings')}
              />
              <MenuRow 
                icon={Bell} 
                title="Notification Preferences" 
                desc="Order status alerts, table booking reminders, bills & offers" 
                onClick={() => handleSectionChange('notifications')}
              />
              <MenuRow 
                icon={CreditCard} 
                title="Payment Preferences" 
                desc="Payment security protocols and billing options" 
                onClick={() => handleSectionChange('payments')}
              />
              <MenuRow 
                icon={MapPin} 
                title="Saved Addresses" 
                desc="Home, work, and dining delivery locations" 
                onClick={() => handleSectionChange('addresses')}
              />
            </div>
          </div>

          {/* 3. HELP & SUPPORT */}
          <div className="space-y-2">
            <h4 className="text-xs font-extrabold text-[#111827] uppercase tracking-wider px-1">Help & Information</h4>
            <div className="space-y-2.5">
              <MenuRow 
                icon={HelpCircle} 
                title="Help Centre & Support" 
                desc="Frequently asked questions, report an issue, and ticket history" 
                onClick={() => handleSectionChange('support')}
              />
            </div>
          </div>

          {/* Logout button */}
          <button
            onClick={triggerLogout}
            className="w-full p-4 bg-red-50 hover:bg-red-100/60 border border-red-200 rounded-2xl flex items-center justify-between text-red-600 font-extrabold transition-all cursor-pointer shadow-xs"
          >
            <div className="flex items-center space-x-3.5">
              <LogOut className="w-5 h-5 text-red-600" />
              <span>Sign Out</span>
            </div>
            <ArrowRight className="w-4 h-4 text-red-600" />
          </button>
        </div>
      )}

      {/* SUB-SECTION 1: PERSONAL INFORMATION */}
      {activeSection === 'personal' && (
        <form onSubmit={handleSavePersonalInfo} className="bg-white border border-[#E5E7EB] p-6 rounded-3xl space-y-5 shadow-xs">
          <div className="flex items-center justify-between gap-3">
            <div className="space-y-1">
              <h3 className="text-sm font-extrabold text-[#111827]">Edit Personal Profile</h3>
              <p className="text-[10px] text-[#6B7280]">Update your name, contact info, city, special dates, and avatar badge.</p>
            </div>
            <div
              style={{ backgroundColor: avatarColor || '#16A34A' }}
              className="w-11 h-11 rounded-2xl flex items-center justify-center text-sm font-extrabold text-white shrink-0 shadow-xs"
            >
              {displayName.trim().substring(0, 2).toUpperCase() || 'SD'}
            </div>
          </div>

          <div className="space-y-1.5">
            <label className="text-[10px] text-[#6B7280] font-extrabold uppercase tracking-wider block">Avatar Color</label>
            <div className="flex items-center gap-2">
              {[
                { hex: '#16A34A', label: 'Emerald' },
                { hex: '#EA580C', label: 'Warm Orange' },
                { hex: '#2563EB', label: 'Royal Blue' },
                { hex: '#7C3AED', label: 'Violet' },
                { hex: '#DB2777', label: 'Rose' },
              ].map((c) => (
                <button
                  key={c.hex}
                  type="button"
                  title={c.label}
                  onClick={() => setAvatarColor(c.hex)}
                  style={{ backgroundColor: c.hex }}
                  className={`w-7 h-7 rounded-full cursor-pointer transition-transform ${
                    avatarColor === c.hex ? 'ring-2 ring-offset-2 ring-[#111827] scale-110' : 'opacity-80 hover:opacity-100'
                  }`}
                />
              ))}
            </div>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
            <Input 
              label="Full Name *" 
              value={displayName} 
              onChange={(e) => setDisplayName(e.target.value)} 
              placeholder="Your full name"
              required 
              className="bg-[#FAFAFA] border-[#E5E7EB] text-[#111827]"
            />
            <Input 
              label="Phone Number" 
              value={phoneNumber} 
              onChange={(e) => setPhoneNumber(e.target.value)}
              placeholder="+91 98765 43210"
              className="bg-[#FAFAFA] border-[#E5E7EB] text-[#111827]"
            />
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
            <div>
              <label className="text-[10px] text-[#6B7280] font-extrabold uppercase tracking-wider block mb-1">
                {user?.email ? 'Registered Email Address' : 'Contact Email Address'}
              </label>
              <input 
                type="email" 
                value={user?.email || contactEmail} 
                disabled={Boolean(user?.email)}
                onChange={(e) => setContactEmail(e.target.value)}
                placeholder="you@example.com"
                className={`w-full border border-[#E5E7EB] text-xs p-3 rounded-xl ${
                  user?.email ? 'bg-[#F5F5F5] text-[#6B7280] cursor-not-allowed' : 'bg-[#FAFAFA] text-[#111827]'
                }`}
              />
              {user?.email && (
                <span className="text-[9px] text-[#6B7280] mt-1 block">Sign-in email managed via Firebase Auth.</span>
              )}
            </div>
            <Input 
              label="Home City" 
              value={preferredCity} 
              onChange={(e) => setPreferredCity(e.target.value)}
              placeholder="e.g. Hyderabad"
              className="bg-[#FAFAFA] border-[#E5E7EB] text-[#111827]"
            />
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
            <Input 
              label="Birthday (For Offers)" 
              type="date"
              value={dateOfBirth} 
              onChange={(e) => setDateOfBirth(e.target.value)}
              className="bg-[#FAFAFA] border-[#E5E7EB] text-[#111827]"
            />
            <Input 
              label="Anniversary Date" 
              type="date"
              value={anniversaryDate} 
              onChange={(e) => setAnniversaryDate(e.target.value)}
              className="bg-[#FAFAFA] border-[#E5E7EB] text-[#111827]"
            />
            <div>
              <label className="text-[10px] text-[#6B7280] font-extrabold uppercase tracking-wider block mb-1">Gender</label>
              <select
                value={gender}
                onChange={(e) => setGender(e.target.value)}
                className="w-full bg-[#FAFAFA] border border-[#E5E7EB] text-[#111827] text-xs p-3 rounded-xl outline-none"
              >
                <option value="">Prefer not to say</option>
                <option value="Male">Male</option>
                <option value="Female">Female</option>
                <option value="Non-binary">Non-binary</option>
              </select>
            </div>
          </div>

          <div>
            <label className="text-[10px] text-[#6B7280] font-extrabold uppercase tracking-wider block mb-1">
              Default Table &amp; Food Note
            </label>
            <input
              type="text"
              value={diningBio}
              onChange={(e) => setDiningBio(e.target.value)}
              placeholder="e.g. Window table preferred · Less spicy"
              className="w-full bg-[#FAFAFA] border border-[#E5E7EB] text-[#111827] text-xs p-3 rounded-xl outline-none"
            />
          </div>

          <div className="grid grid-cols-3 gap-2 pt-1">
            <button
              type="button"
              onClick={() => handleSectionChange('dining_prefs')}
              className="py-2 px-3 rounded-xl bg-[#FAF8F5] border border-[#E5E7EB] hover:border-[#16A34A] text-[11px] font-bold text-[#111827] cursor-pointer"
            >
              Diet &amp; Allergens
            </button>
            <button
              type="button"
              onClick={() => handleSectionChange('addresses')}
              className="py-2 px-3 rounded-xl bg-[#FAF8F5] border border-[#E5E7EB] hover:border-[#16A34A] text-[11px] font-bold text-[#111827] cursor-pointer"
            >
              Addresses
            </button>
            <button
              type="button"
              onClick={() => handleSectionChange('settings')}
              className="py-2 px-3 rounded-xl bg-[#FAF8F5] border border-[#E5E7EB] hover:border-[#16A34A] text-[11px] font-bold text-[#111827] cursor-pointer"
            >
              Theme &amp; App
            </button>
          </div>

          <Button
            type="submit"
            disabled={isSavingPersonal}
            className="w-full bg-[#16A34A] hover:bg-[#166534] text-white font-extrabold py-3.5 rounded-xl shadow-md shadow-[#16A34A]/20"
          >
            {isSavingPersonal ? 'Saving Profile...' : 'Save Profile Changes'}
          </Button>
        </form>
      )}

      {/* SUB-SECTION 2: DINING PREFERENCES */}
      {activeSection === 'dining_prefs' && (
        <form onSubmit={handleSaveDiningPreferences} className="bg-white border border-[#E5E7EB] p-6 rounded-3xl space-y-6 shadow-xs">
          <div className="space-y-1">
            <h3 className="text-sm font-extrabold text-[#111827]">Dining Preferences & Allergens</h3>
            <p className="text-[10px] text-[#6B7280]">Personalize your restaurant menus and record kitchen allergy precautions.</p>
          </div>

          {/* Pure Veg Toggle */}
          <div className="p-4 bg-[#FFFFFF] border border-[#E5E7EB] rounded-2xl flex items-center justify-between">
            <div>
              <h5 className="text-xs font-extrabold text-[#111827]">Pure Vegetarian Preference</h5>
              <p className="text-[10px] text-[#6B7280]">Filter restaurants and dishes to show only vegetarian choices.</p>
            </div>
            <input 
              type="checkbox" 
              checked={isVeg} 
              onChange={e => setIsVeg(e.target.checked)} 
              className="w-5 h-5 accent-[#2E7D32]"
            />
          </div>

          {/* Dining Method */}
          <div className="space-y-2">
            <label className="text-[10px] text-[#6B7280] font-extrabold uppercase tracking-wider block">Preferred Dining Method</label>
            <div className="grid grid-cols-3 gap-2">
              {['Dine In', 'Takeaway', 'Delivery'].map(m => (
                <button
                  key={m}
                  type="button"
                  onClick={() => setDiningMethod(m)}
                  className={`py-2 px-3 border rounded-xl text-xs font-bold transition-all ${
                    diningMethod === m 
                      ? 'bg-[#16A34A] border-[#16A34A] text-white shadow-xs' 
                      : 'bg-white border-[#E5E7EB] text-[#111827] hover:border-[#16A34A]/40'
                  }`}
                >
                  {m}
                </button>
              ))}
            </div>
          </div>

          {/* Preferred Cuisines */}
          <div className="space-y-2">
            <label className="text-[10px] text-[#6B7280] font-extrabold uppercase tracking-wider block">Preferred Cuisines</label>
            <div className="flex flex-wrap gap-2 text-xs">
              {['North Indian', 'South Indian', 'Italian', 'Chinese', 'Continental', 'Mexican', 'Japanese', 'Thai', 'Mughlai', 'Bakery'].map(c => (
                <button
                  key={c}
                  type="button"
                  onClick={() => setPreferredCuisines(prev => prev.includes(c) ? prev.filter(item => item !== c) : [...prev, c])}
                  className={`py-1.5 px-3 border rounded-full font-bold transition-all ${
                    preferredCuisines.includes(c)
                      ? 'bg-[#16A34A] border-[#16A34A] text-white'
                      : 'bg-[#FAFAFA] border-[#E5E7EB] text-[#111827] hover:border-[#16A34A]/30'
                  }`}
                >
                  {c}
                </button>
              ))}
            </div>
          </div>

          {/* Dietary Habits */}
          <div className="space-y-2">
            <label className="text-[10px] text-[#6B7280] font-extrabold uppercase tracking-wider block">Dietary Profile</label>
            <div className="flex flex-wrap gap-2 text-xs">
              {['Vegetarian', 'Vegan', 'Gluten-Free', 'Halal', 'Jain', 'Keto', 'Nut-Free', 'Dairy-Free'].map(d => (
                <button
                  key={d}
                  type="button"
                  onClick={() => setDietaryPrefs(prev => prev.includes(d) ? prev.filter(item => item !== d) : [...prev, d])}
                  className={`py-1.5 px-3 border rounded-full font-bold transition-all ${
                    dietaryPrefs.includes(d)
                      ? 'bg-[#2E7D32] border-[#2E7D32] text-white'
                      : 'bg-[#FAFAFA] border-[#E5E7EB] text-[#111827] hover:border-[#2E7D32]/30'
                  }`}
                >
                  {d}
                </button>
              ))}
            </div>
          </div>

          {/* Allergens warning lists */}
          <div className="space-y-2">
            <div className="flex items-center gap-1.5 text-red-600">
              <AlertTriangle className="w-3.5 h-3.5" />
              <label className="text-[10px] font-extrabold uppercase tracking-wider">Food Allergies & Intolerances</label>
            </div>
            <p className="text-[10px] text-[#6B7280]">Allergy information is forwarded to restaurant kitchen tickets as a precaution. Always confirm with staff before eating.</p>
            <div className="flex flex-wrap gap-2 text-xs">
              {['Peanuts', 'Tree Nuts', 'Milk / Dairy', 'Eggs', 'Shellfish', 'Fish', 'Soy', 'Wheat / Gluten', 'Mustard', 'Sesame'].map(all => (
                <button
                  key={all}
                  type="button"
                  onClick={() => setAllergens(prev => prev.includes(all) ? prev.filter(a => a !== all) : [...prev, all])}
                  className={`py-1.5 px-3 border rounded-full font-bold transition-all ${
                    allergens.includes(all)
                      ? 'bg-red-500 border-red-500 text-white'
                      : 'bg-[#FAFAFA] border-[#E5E7EB] text-[#111827] hover:border-red-300'
                  }`}
                >
                  {all}
                </button>
              ))}
            </div>
          </div>

          <Button type="submit" className="w-full bg-[#16A34A] hover:bg-[#166534] text-white font-extrabold py-3.5 rounded-xl shadow-md shadow-[#16A34A]/20">
            Save Dining Preferences
          </Button>
        </form>
      )}

      {/* SUB-SECTION 3: RESERVATIONS */}
      {activeSection === 'reservations' && (
        <div className="space-y-4">
          <div className="flex justify-between items-center px-1">
            <div>
              <h3 className="text-sm font-extrabold text-[#111827]">My Table Bookings</h3>
              <p className="text-[10px] text-[#6B7280]">Manage upcoming and completed table reservations.</p>
            </div>
            <button 
              onClick={() => navigate('/customer/booking')}
              className="text-xs bg-[#16A34A] hover:bg-[#166534] text-white px-3.5 py-1.5 rounded-xl font-extrabold transition-all"
            >
              Book a Table
            </button>
          </div>

          {isReservationsLoading ? (
            <div className="py-12 text-center text-[#6B7280] text-xs">Loading reservations...</div>
          ) : reservations.length === 0 ? (
            <div className="py-12 text-center border border-[#E5E7EB] border-dashed rounded-3xl bg-white p-6 space-y-3">
              <Calendar className="w-10 h-10 text-[#6B7280] mx-auto opacity-50" />
              <h4 className="text-sm font-bold text-[#111827]">No table bookings found</h4>
              <p className="text-xs text-[#6B7280]">Reserve tables ahead of time at partner restaurants.</p>
              <button 
                onClick={() => navigate('/customer/booking')}
                className="mt-2 px-4 py-2 bg-[#16A34A] text-white text-xs font-bold rounded-xl"
              >
                Explore Restaurants & Book
              </button>
            </div>
          ) : (
            <div className="space-y-3.5">
              {reservations.map(res => (
                <div key={res.id} className="p-5 bg-white border border-[#E5E7EB] rounded-2xl flex flex-col justify-between gap-3 shadow-xs">
                  <div className="flex justify-between items-start">
                    <div className="space-y-1">
                      <h4 className="text-sm font-extrabold text-[#111827]">{res.restaurantName}</h4>
                      <div className="flex items-center gap-3 text-xs text-[#6B7280] font-medium">
                        <span className="flex items-center gap-1">
                          <Calendar className="w-3.5 h-3.5 text-[#16A34A]" />
                          {res.date}
                        </span>
                        <span className="flex items-center gap-1">
                          <Clock className="w-3.5 h-3.5 text-[#16A34A]" />
                          {res.time}
                        </span>
                        <span className="flex items-center gap-1">
                          <User className="w-3.5 h-3.5 text-[#16A34A]" />
                          {res.guests} Diners
                        </span>
                      </div>
                      {res.tableNumber && (
                        <p className="text-xs text-[#2E7D32] font-bold">Assigned Table: #{res.tableNumber}</p>
                      )}
                      {res.specialNotes && (
                        <p className="text-[11px] text-[#6B7280]">Special Note: {res.specialNotes}</p>
                      )}
                    </div>
                    <span className={`text-[10px] font-extrabold uppercase px-2.5 py-1 rounded-full ${
                      res.status === 'Confirmed' ? 'bg-green-100 text-green-700' :
                      res.status === 'Cancelled' ? 'bg-red-100 text-red-700' :
                      'bg-amber-100 text-amber-800'
                    }`}>
                      {res.status}
                    </span>
                  </div>

                  {(res.status === 'Pending' || res.status === 'Confirmed') && (
                    <div className="flex justify-end gap-2 pt-2 border-t border-[#E5E7EB]">
                      <button 
                        onClick={() => handleCancelBooking(res.id, res.restaurantId)}
                        className="px-3.5 py-1.5 border border-red-300 hover:bg-red-50 text-red-600 text-xs font-bold rounded-xl transition-all"
                      >
                        Cancel Reservation
                      </button>
                    </div>
                  )}
                </div>
              ))}
            </div>
          )}
        </div>
      )}

      {/* SUB-SECTION 4: FAVOURITES */}
      {activeSection === 'favorites' && (
        <div className="space-y-4">
          <div className="px-1">
            <h3 className="text-sm font-extrabold text-[#111827]">My Favourites</h3>
            <p className="text-[10px] text-[#6B7280]">Saved dining destinations across your devices.</p>
          </div>

          {isFavouritesLoading ? (
            <div className="py-12 text-center text-[#6B7280] text-xs">Loading saved favourites...</div>
          ) : favourites.length === 0 ? (
            <div className="py-12 text-center border border-[#E5E7EB] border-dashed rounded-3xl bg-white p-6 space-y-3">
              <Heart className="w-10 h-10 text-[#6B7280] mx-auto opacity-40" />
              <h4 className="text-sm font-bold text-[#111827]">No favourite restaurants yet.</h4>
              <p className="text-xs text-[#6B7280]">Save your go-to dining venues to access them quickly.</p>
              <button 
                onClick={() => navigate('/customer')}
                className="mt-2 px-4 py-2 bg-[#16A34A] text-white text-xs font-bold rounded-xl"
              >
                Explore Restaurants
              </button>
            </div>
          ) : (
            <div className="space-y-3">
              {favourites.map(fav => (
                <div 
                  key={fav.id} 
                  className="p-4 bg-white border border-[#E5E7EB] hover:border-[#16A34A]/40 rounded-2xl flex items-center justify-between shadow-xs transition-all"
                >
                  <div 
                    onClick={() => navigate(`/customer/restaurant/${fav.id}`)}
                    className="flex items-center space-x-3.5 cursor-pointer flex-1"
                  >
                    <div className="w-10 h-10 bg-[#FFFFFF] border border-[#E5E7EB] rounded-xl flex items-center justify-center text-[#16A34A]">
                      <Utensils className="w-5 h-5" />
                    </div>
                    <div>
                      <h4 className="text-xs font-extrabold text-[#111827]">{fav.name}</h4>
                      <p className="text-[10px] text-[#6B7280] font-medium">{fav.cuisine}</p>
                      {fav.rating && (
                        <div className="flex items-center gap-1 text-[11px] font-bold text-[#111827] mt-0.5">
                          <Star className="w-3 h-3 text-[#FFB300] fill-current" />
                          <span>{fav.rating}</span>
                        </div>
                      )}
                    </div>
                  </div>

                  <button 
                    onClick={() => handleRemoveFavourite(fav.id)}
                    className="p-2 text-red-500 hover:bg-red-50 rounded-xl transition-all"
                    title="Remove from favourites"
                  >
                    <Heart className="w-4.5 h-4.5 fill-current" />
                  </button>
                </div>
              ))}
            </div>
          )}
        </div>
      )}

      {/* SUB-SECTION 5: REVIEWS */}
      {activeSection === 'reviews' && (
        <div className="space-y-4">
          <div className="px-1">
            <h3 className="text-sm font-extrabold text-[#111827]">My Reviews & Ratings</h3>
            <p className="text-[10px] text-[#6B7280]">Feedback and ratings submitted from your orders.</p>
          </div>

          {customerReviews.length === 0 ? (
            <div className="py-12 text-center border border-[#E5E7EB] border-dashed rounded-3xl bg-white p-6 space-y-2">
              <Star className="w-10 h-10 text-[#6B7280] mx-auto opacity-40" />
              <h4 className="text-sm font-bold text-[#111827]">No reviews submitted yet.</h4>
              <p className="text-xs text-[#6B7280]">Rate dishes after completing dining orders to help improve service.</p>
            </div>
          ) : (
            <div className="space-y-3">
              {customerReviews.map(rev => (
                <div key={rev.id} className="p-5 bg-white border border-[#E5E7EB] rounded-2xl space-y-2 shadow-xs">
                  <div className="flex justify-between items-start">
                    <div>
                      <h4 className="text-xs font-extrabold text-[#111827]">{rev.restaurantName}</h4>
                      <span className="text-[10px] text-[#6B7280]">{rev.createdAt ? new Date(rev.createdAt).toLocaleDateString() : 'Recent'}</span>
                    </div>
                    <div className="flex items-center text-[#FFB300]">
                      {Array.from({ length: rev.starRating || 5 }).map((_, i) => (
                        <Star key={i} className="w-3.5 h-3.5 fill-current" />
                      ))}
                    </div>
                  </div>
                  {rev.notes && (
                    <p className="text-xs text-[#111827] bg-[#FAFAFA] p-3 rounded-xl border border-[#E5E7EB]">
                      "{rev.notes}"
                    </p>
                  )}
                  <div className="flex justify-end">
                    <span className="text-[9px] bg-green-50 text-green-700 font-bold px-2 py-0.5 rounded">
                      {rev.status}
                    </span>
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>
      )}

      {/* SUB-SECTION 6: RECEIPTS */}
      {activeSection === 'receipts' && (
        <div className="space-y-4">
          <div className="px-1">
            <h3 className="text-sm font-extrabold text-[#111827]">My Order Receipts</h3>
            <p className="text-[10px] text-[#6B7280]">Verified invoices for completed and settled dining sessions.</p>
          </div>

          {receiptOrders.length === 0 ? (
            <div className="py-12 text-center border border-[#E5E7EB] border-dashed rounded-3xl bg-white p-6 space-y-2">
              <Receipt className="w-10 h-10 text-[#6B7280] mx-auto opacity-40" />
              <h4 className="text-sm font-bold text-[#111827]">No receipts available yet.</h4>
              <p className="text-xs text-[#6B7280]">Tax receipts are generated when orders are completed and bills paid.</p>
            </div>
          ) : (
            <div className="space-y-3">
              {receiptOrders.map(order => (
                <div key={order.id} className="p-5 bg-white border border-[#E5E7EB] rounded-2xl flex items-center justify-between shadow-xs">
                  <div className="space-y-1">
                    <h4 className="text-xs font-extrabold text-[#111827]">{order.restaurantName}</h4>
                    <p className="text-[10px] text-[#6B7280]">
                      Order #{order.orderId.substring(order.orderId.length - 6).toUpperCase()} • {order.createdAt ? new Date(order.createdAt).toLocaleDateString() : ''}
                    </p>
                    <span className="text-xs font-extrabold text-[#111827] block">
                      {formatCurrency(order.total)}
                    </span>
                  </div>
                  <div className="text-right space-y-2">
                    <span className="text-[9px] bg-green-50 text-green-700 font-bold px-2.5 py-1 rounded-full uppercase block">
                      {order.paymentStatus}
                    </span>
                    <button 
                      onClick={() => setSelectedReceipt(order)}
                      className="text-xs text-[#16A34A] font-bold hover:underline"
                    >
                      View Invoice →
                    </button>
                  </div>
                </div>
              ))}
            </div>
          )}

          {/* Receipt Modal */}
          {selectedReceipt && (
            <div className="fixed inset-0 bg-black/40 z-50 flex items-center justify-center p-4">
              <div className="bg-white rounded-3xl max-w-md w-full p-6 space-y-4 shadow-xl border border-[#E5E7EB]">
                <div className="flex justify-between items-center border-b border-[#E5E7EB] pb-3">
                  <div>
                    <h4 className="text-sm font-extrabold text-[#111827]">Tax Invoice & Receipt</h4>
                    <span className="text-[10px] text-[#6B7280]">ID: {selectedReceipt.orderId}</span>
                  </div>
                  <button 
                    onClick={() => setSelectedReceipt(null)}
                    className="text-[#6B7280] hover:text-[#111827] text-xs font-bold"
                  >
                    Close
                  </button>
                </div>

                <div className="space-y-2 text-xs">
                  <div className="flex justify-between py-1">
                    <span className="text-[#6B7280]">Restaurant</span>
                    <span className="font-bold text-[#111827]">{selectedReceipt.restaurantName}</span>
                  </div>
                  <div className="flex justify-between py-1">
                    <span className="text-[#6B7280]">Date</span>
                    <span className="font-bold text-[#111827]">{new Date(selectedReceipt.createdAt).toLocaleString()}</span>
                  </div>
                  <div className="flex justify-between py-1">
                    <span className="text-[#6B7280]">Payment Method</span>
                    <span className="font-bold text-[#111827]">{selectedReceipt.paymentMethod}</span>
                  </div>
                  <div className="flex justify-between py-1">
                    <span className="text-[#6B7280]">Payment Status</span>
                    <span className="font-bold text-green-600 uppercase">{selectedReceipt.paymentStatus}</span>
                  </div>

                  <div className="border-t border-[#E5E7EB] pt-2 mt-2 space-y-1">
                    <div className="flex justify-between text-[#6B7280]">
                      <span>Subtotal</span>
                      <span>{formatCurrency(selectedReceipt.subtotal || selectedReceipt.total)}</span>
                    </div>
                    {selectedReceipt.tax ? (
                      <div className="flex justify-between text-[#6B7280]">
                        <span>Taxes & GST</span>
                        <span>{formatCurrency(selectedReceipt.tax)}</span>
                      </div>
                    ) : null}
                    <div className="flex justify-between font-extrabold text-[#111827] text-sm pt-2 border-t border-[#E5E7EB]">
                      <span>Total Paid</span>
                      <span>{formatCurrency(selectedReceipt.total)}</span>
                    </div>
                  </div>
                </div>

                <button 
                  onClick={() => setSelectedReceipt(null)}
                  className="w-full bg-[#16A34A] text-white py-2.5 rounded-xl font-bold text-xs"
                >
                  Done
                </button>
              </div>
            </div>
          )}
        </div>
      )}

      {/* SUB-SECTION 7: APP SETTINGS */}
      {activeSection === 'settings' && (
        <div className="bg-white border border-[#E5E7EB] p-6 rounded-3xl space-y-6 shadow-xs">
          <div className="space-y-1">
            <h3 className="text-sm font-extrabold text-[#111827]">App Preferences & Privacy</h3>
            <p className="text-[10px] text-[#6B7280]">Configure appearance, language, and security policies.</p>
          </div>

          <div className="space-y-4">
            {/* Theme */}
            <div className="space-y-2">
              <label className="text-[10px] text-[#6B7280] font-extrabold uppercase tracking-wider block">Theme Preference</label>
              <div className="grid grid-cols-3 gap-2">
                {['System', 'Light', 'Dark'].map(t => (
                  <button
                    key={t}
                    type="button"
                    onClick={() => {
                      setAppTheme(t);
                      setThemePreference(t.toLowerCase() as TThemePreference);
                    }}
                    className={`py-2 px-3 border rounded-xl text-xs font-bold transition-all ${
                      appTheme === t
                        ? 'bg-[#16A34A] border-[#16A34A] text-white shadow-xs'
                        : 'bg-[#FAFAFA] border-[#E5E7EB] text-[#111827]'
                    }`}
                  >
                    {t}
                  </button>
                ))}
              </div>
            </div>

            {/* Language */}
            <div className="space-y-2">
              <label className="text-[10px] text-[#6B7280] font-extrabold uppercase tracking-wider block">Language</label>
              <select 
                value={appLang} 
                onChange={e => setAppLang(e.target.value)}
                className="w-full bg-[#FAFAFA] border border-[#E5E7EB] text-[#111827] p-3 rounded-xl text-xs font-bold focus:outline-none"
              >
                <option value="English">English</option>
                <option value="Hindi">Hindi (हिन्दी)</option>
                <option value="Spanish">Spanish (Español)</option>
                <option value="Telugu">Telugu (తెలుగు)</option>
              </select>
            </div>

            {/* Text Size */}
            <div className="space-y-2">
              <label className="text-[10px] text-[#6B7280] font-extrabold uppercase tracking-wider block">Text Size</label>
              <div className="grid grid-cols-3 gap-2">
                {['Small', 'Medium', 'Large'].map(s => (
                  <button
                    key={s}
                    type="button"
                    onClick={() => setAppTextSize(s)}
                    className={`py-2 px-3 border rounded-xl text-xs font-bold transition-all ${
                      appTextSize === s
                        ? 'bg-[#16A34A] border-[#16A34A] text-white shadow-xs'
                        : 'bg-[#FAFAFA] border-[#E5E7EB] text-[#111827]'
                    }`}
                  >
                    {s}
                  </button>
                ))}
              </div>
            </div>

            <Button onClick={handleSaveAppSettings} className="w-full bg-[#16A34A] text-white font-bold py-3 rounded-xl">
              Save App Preferences
            </Button>

            <div className="border-t border-[#E5E7EB] pt-4 space-y-3">
              <h5 className="text-xs font-extrabold text-[#111827]">Security & Legal</h5>
              <div className="space-y-2">
                <button 
                  onClick={handlePasswordReset}
                  className="w-full p-3 bg-[#FAFAFA] border border-[#E5E7EB] hover:border-[#16A34A]/30 rounded-xl text-xs font-bold text-[#111827] flex items-center justify-between"
                >
                  <span>Reset / Change Password</span>
                  <Lock className="w-4 h-4 text-[#6B7280]" />
                </button>
                <button 
                  onClick={() => setShowPrivacyModal(true)}
                  className="w-full p-3 bg-[#FAFAFA] border border-[#E5E7EB] hover:border-[#16A34A]/30 rounded-xl text-xs font-bold text-[#111827] flex items-center justify-between"
                >
                  <span>Privacy Policy</span>
                  <FileText className="w-4 h-4 text-[#6B7280]" />
                </button>
                <button 
                  onClick={() => setShowTermsModal(true)}
                  className="w-full p-3 bg-[#FAFAFA] border border-[#E5E7EB] hover:border-[#16A34A]/30 rounded-xl text-xs font-bold text-[#111827] flex items-center justify-between"
                >
                  <span>Terms & Conditions</span>
                  <FileText className="w-4 h-4 text-[#6B7280]" />
                </button>
                <button 
                  onClick={() => setShowDeleteModal(true)}
                  className="w-full p-3 bg-red-50 border border-red-200 hover:bg-red-100 rounded-xl text-xs font-bold text-red-600 flex items-center justify-between"
                >
                  <span>Delete Customer Account</span>
                  <Trash2 className="w-4 h-4 text-red-600" />
                </button>
              </div>
            </div>
          </div>
        </div>
      )}

      {/* SUB-SECTION 8: NOTIFICATION PREFERENCES */}
      {activeSection === 'notifications' && (
        <div className="bg-white border border-[#E5E7EB] p-6 rounded-3xl space-y-5 shadow-xs">
          <div className="space-y-1">
            <h3 className="text-sm font-extrabold text-[#111827]">Notification Preferences</h3>
            <p className="text-[10px] text-[#6B7280]">Select which updates you want to receive across devices.</p>
          </div>

          <div className="space-y-3 text-xs text-[#111827]">
            <div className="flex justify-between items-center py-2.5 border-b border-[#E5E7EB]">
              <div>
                <h5 className="font-extrabold">Order Status Updates</h5>
                <p className="text-[10px] text-[#6B7280]">Live notifications as dishes are prepared and served.</p>
              </div>
              <input 
                type="checkbox" 
                checked={notifOrder} 
                onChange={e => setNotifOrder(e.target.checked)} 
                className="w-4.5 h-4.5 accent-[#16A34A]"
              />
            </div>

            <div className="flex justify-between items-center py-2.5 border-b border-[#E5E7EB]">
              <div>
                <h5 className="font-extrabold">Table Booking Alerts</h5>
                <p className="text-[10px] text-[#6B7280]">Reminders, confirmations, and modifications for reservations.</p>
              </div>
              <input 
                type="checkbox" 
                checked={notifBooking} 
                onChange={e => setNotifBooking(e.target.checked)} 
                className="w-4.5 h-4.5 accent-[#16A34A]"
              />
            </div>

            <div className="flex justify-between items-center py-2.5 border-b border-[#E5E7EB]">
              <div>
                <h5 className="font-extrabold">Bill & Payment Receipts</h5>
                <p className="text-[10px] text-[#6B7280]">Invoices and payment settlement confirmations.</p>
              </div>
              <input 
                type="checkbox" 
                checked={notifBill} 
                onChange={e => setNotifBill(e.target.checked)} 
                className="w-4.5 h-4.5 accent-[#16A34A]"
              />
            </div>

            <div className="flex justify-between items-center py-2.5 border-b border-[#E5E7EB]">
              <div>
                <h5 className="font-extrabold">Promotional Offers</h5>
                <p className="text-[10px] text-[#6B7280]">Discounts, happy hours, and dining perks.</p>
              </div>
              <input 
                type="checkbox" 
                checked={notifPromo} 
                onChange={e => setNotifPromo(e.target.checked)} 
                className="w-4.5 h-4.5 accent-[#16A34A]"
              />
            </div>

            <div className="flex justify-between items-center py-2.5 border-b border-[#E5E7EB]">
              <div>
                <h5 className="font-extrabold">Push Notifications</h5>
                <p className="text-[10px] text-[#6B7280]">Instant browser and device push alerts.</p>
              </div>
              <input 
                type="checkbox" 
                checked={notifPush} 
                onChange={e => setNotifPush(e.target.checked)} 
                className="w-4.5 h-4.5 accent-[#16A34A]"
              />
            </div>

            <div className="flex justify-between items-center py-2.5">
              <div>
                <h5 className="font-extrabold">Email Notifications</h5>
                <p className="text-[10px] text-[#6B7280]">Receive receipts and reservation confirmations via email.</p>
              </div>
              <input 
                type="checkbox" 
                checked={notifEmail} 
                onChange={e => setNotifEmail(e.target.checked)} 
                className="w-4.5 h-4.5 accent-[#16A34A]"
              />
            </div>
          </div>

          <Button onClick={handleSaveNotificationPreferences} className="w-full bg-[#16A34A] text-white font-bold py-3 rounded-xl">
            Save Notification Settings
          </Button>
        </div>
      )}

      {/* SUB-SECTION 9: PAYMENT PREFERENCES */}
      {activeSection === 'payments' && (
        <div className="bg-white border border-[#E5E7EB] p-6 rounded-3xl space-y-5 shadow-xs">
          <div className="space-y-1">
            <h3 className="text-sm font-extrabold text-[#111827]">Payment Preferences & Security</h3>
            <p className="text-[10px] text-[#6B7280]">Secure transaction gateways and invoice receipts.</p>
          </div>

          <div className="p-4 bg-[#FFFFFF] border border-[#E5E7EB] rounded-2xl flex items-center space-x-3 text-xs text-[#111827]">
            <ShieldCheck className="w-6 h-6 text-[#2E7D32] shrink-0" />
            <p className="text-[11px] text-[#6B7280]">
              SpiralDine does not store raw credit/debit card numbers, CVVs, or UPI PINs on any database. All transactions are securely processed through RBI-compliant, PCI-DSS certified payment gateways.
            </p>
          </div>

          <div className="space-y-3">
            <h5 className="text-xs font-extrabold text-[#111827]">Supported Payment Methods</h5>
            <div className="grid grid-cols-2 gap-2 text-xs">
              <div className="p-3 bg-[#FAFAFA] border border-[#E5E7EB] rounded-xl flex items-center gap-2">
                <CreditCard className="w-4 h-4 text-[#16A34A]" />
                <span className="font-bold">UPI / QR Pay</span>
              </div>
              <div className="p-3 bg-[#FAFAFA] border border-[#E5E7EB] rounded-xl flex items-center gap-2">
                <CreditCard className="w-4 h-4 text-[#16A34A]" />
                <span className="font-bold">Cards (Visa / Master)</span>
              </div>
              <div className="p-3 bg-[#FAFAFA] border border-[#E5E7EB] rounded-xl flex items-center gap-2">
                <Wallet className="w-4 h-4 text-[#16A34A]" />
                <span className="font-bold">Spiral Dine Wallet</span>
              </div>
              <div className="p-3 bg-[#FAFAFA] border border-[#E5E7EB] rounded-xl flex items-center gap-2">
                <Receipt className="w-4 h-4 text-[#16A34A]" />
                <span className="font-bold">Cash at Counter</span>
              </div>
            </div>
          </div>

          <button 
            onClick={() => handleSectionChange('receipts')}
            className="w-full p-3 bg-[#FAFAFA] border border-[#E5E7EB] hover:border-[#16A34A]/40 text-xs font-bold text-[#16A34A] rounded-xl flex items-center justify-center gap-1.5"
          >
            <Receipt className="w-4 h-4" />
            <span>View All Payment Receipts & Invoices</span>
          </button>
        </div>
      )}

      {/* SUB-SECTION 10: SAVED ADDRESSES */}
      {activeSection === 'addresses' && (
        <div className="space-y-6">
          <div className="bg-white border border-[#E5E7EB] p-6 rounded-3xl space-y-4 shadow-xs">
            <h3 className="text-sm font-extrabold text-[#111827]">Saved Address Book</h3>
            <div className="space-y-3">
              {addresses.map(a => (
                <div key={a.id} className="p-3 bg-[#FAFAFA] border border-[#E5E7EB] rounded-xl flex justify-between items-start">
                  <div className="space-y-0.5">
                    <span className="text-[9px] bg-white border border-[#E5E7EB] px-2 py-0.5 rounded text-[#16A34A] font-bold uppercase">{a.name}</span>
                    <p className="text-xs text-[#111827] mt-1">{a.detail}</p>
                  </div>
                  <button onClick={() => handleDeleteAddress(a.id)} className="text-red-500 hover:text-red-700 p-1">
                    <Trash2 className="w-3.5 h-3.5" />
                  </button>
                </div>
              ))}
            </div>
          </div>

          <form onSubmit={handleAddAddress} className="bg-white border border-[#E5E7EB] p-6 rounded-3xl space-y-3 shadow-xs">
            <h4 className="text-xs font-bold text-[#111827] uppercase tracking-wider">Register New Address</h4>
            <Input 
              label="Address Label" 
              value={newAddrName} 
              onChange={e => setNewAddrName(e.target.value)} 
              required
              className="bg-[#FAFAFA] border-[#E5E7EB]"
            />
            <Input 
              label="Complete Address Detail" 
              value={newAddrDetail} 
              onChange={e => setNewAddrDetail(e.target.value)} 
              placeholder="Door number, street, area..." 
              required
              className="bg-[#FAFAFA] border-[#E5E7EB]"
            />
            <Button type="submit" className="w-full bg-[#16A34A] text-white font-bold py-3">
              <Plus className="w-3.5 h-3.5 mr-1 inline-block" /> Add to Address Book
            </Button>
          </form>
        </div>
      )}

      {/* SUB-SECTION 11: HELP & SUPPORT */}
      {activeSection === 'support' && (
        <div className="space-y-6">
          {/* FAQ Accordion */}
          <div className="bg-white border border-[#E5E7EB] p-6 rounded-3xl space-y-4 shadow-xs">
            <h3 className="text-sm font-extrabold text-[#111827]">Frequently Asked Questions</h3>
            <div className="space-y-2.5 text-xs">
              {[
                { q: "How do I place an order at my table?", a: "Scan the QR code placed on your table to open the live digital menu, select items, and send orders straight to the restaurant kitchen." },
                { q: "How do I request my bill and pay?", a: "Tap 'Request Bill' on your active session. You can pay online via UPI / Cards or request cash payment from your waiter." },
                { q: "Can I cancel or modify my table reservation?", a: "Yes, upcoming bookings can be cancelled under My Table Bookings prior to the reserved dining time." },
                { q: "How are food allergies communicated?", a: "Food allergies recorded under Dining Preferences are automatically shown on kitchen tickets for your orders." }
              ].map((faq, i) => (
                <details key={i} className="p-3 bg-[#FAFAFA] border border-[#E5E7EB] rounded-xl cursor-pointer">
                  <summary className="font-extrabold text-[#111827]">{faq.q}</summary>
                  <p className="mt-2 text-[#6B7280] leading-relaxed">{faq.a}</p>
                </details>
              ))}
            </div>
          </div>

          {/* Report an Issue Form */}
          <form onSubmit={handleSubmitSupportTicket} className="bg-white border border-[#E5E7EB] p-6 rounded-3xl space-y-4 shadow-xs">
            <div className="space-y-1">
              <h3 className="text-sm font-extrabold text-[#111827]">Report an Issue / Contact Support</h3>
              <p className="text-[10px] text-[#6B7280]">Submit a request to the SpiralDine helpdesk.</p>
            </div>

            <div>
              <label className="text-[10px] text-[#6B7280] font-extrabold uppercase tracking-wider block mb-1">Issue Category</label>
              <select 
                value={supportCategory} 
                onChange={e => setSupportCategory(e.target.value)}
                className="w-full bg-[#FAFAFA] border border-[#E5E7EB] text-[#111827] p-3 rounded-xl text-xs font-bold focus:outline-none"
              >
                <option value="Order Issue">Order Issue</option>
                <option value="Payment Issue">Payment Issue</option>
                <option value="Table Booking">Table Booking</option>
                <option value="Restaurant Service">Restaurant Service</option>
                <option value="App Bug">App Bug</option>
                <option value="General Inquiry">General Inquiry</option>
              </select>
            </div>

            <Input 
              label="Related Order ID or Booking ID (Optional)"
              value={supportRefId}
              onChange={e => setSupportRefId(e.target.value)}
              className="bg-[#FAFAFA] border-[#E5E7EB]"
            />

            <div>
              <label className="text-[10px] text-[#6B7280] font-extrabold uppercase tracking-wider block mb-1">Describe what happened</label>
              <textarea 
                rows={3}
                value={supportDesc}
                onChange={e => setSupportDesc(e.target.value)}
                placeholder="Provide details about the issue..."
                required
                className="w-full bg-[#FAFAFA] border border-[#E5E7EB] text-[#111827] p-3 rounded-xl text-xs focus:outline-none"
              />
            </div>

            <Button 
              type="submit" 
              disabled={isSubmittingTicket} 
              className="w-full bg-[#16A34A] text-white font-extrabold py-3 rounded-xl shadow-md shadow-[#16A34A]/20"
            >
              {isSubmittingTicket ? 'Submitting...' : 'Submit Support Request'}
            </Button>
          </form>

          {/* My Support Tickets */}
          {supportTickets.length > 0 && (
            <div className="bg-white border border-[#E5E7EB] p-6 rounded-3xl space-y-4 shadow-xs">
              <h3 className="text-sm font-extrabold text-[#111827]">My Support Tickets</h3>
              <div className="space-y-3">
                {supportTickets.map(ticket => (
                  <div key={ticket.id} className="p-4 bg-[#FAFAFA] border border-[#E5E7EB] rounded-2xl space-y-2">
                    <div className="flex justify-between items-start">
                      <div>
                        <h5 className="text-xs font-extrabold text-[#111827]">{ticket.ticketId}</h5>
                        <span className="text-[10px] text-[#6B7280] font-medium">{ticket.category}</span>
                      </div>
                      <span className={`text-[9px] font-extrabold uppercase px-2 py-0.5 rounded ${
                        ticket.status === 'resolved' ? 'bg-green-100 text-green-700' : 'bg-orange-100 text-orange-700'
                      }`}>
                        {ticket.status}
                      </span>
                    </div>
                    <p className="text-xs text-[#111827]">{ticket.description}</p>
                    {ticket.responseMessage && (
                      <p className="text-xs text-[#2E7D32] bg-green-50 p-2.5 rounded-xl border border-green-200">
                        Response: {ticket.responseMessage}
                      </p>
                    )}
                  </div>
                ))}
              </div>
            </div>
          )}
        </div>
      )}

      {/* SUB-SECTION 12: WALLET */}
      {activeSection === 'wallet' && (
        <div className="space-y-6">
          <div className="p-6 bg-gradient-to-r from-[#FFFFFF] via-[#FFFCF9] to-[#FFF3EB] border border-[#E5E7EB] rounded-3xl space-y-4 shadow-xs">
            <div>
              <span className="text-[9px] text-[#6B7280] font-extrabold uppercase tracking-wider block">Available Balance</span>
              <h3 className="text-2xl font-extrabold text-[#111827]">{formatCurrency(walletBalance)}</h3>
            </div>

            <form onSubmit={handleWalletTopUp} className="flex gap-2">
              <input 
                type="number" 
                value={topUpAmount}
                onChange={e => setTopUpAmount(e.target.value)}
                placeholder="Enter amount"
                className="flex-1 bg-white border border-[#E5E7EB] focus:border-[#16A34A] focus:outline-none rounded-xl text-xs px-3.5 py-3 text-[#111827]"
              />
              <button 
                type="submit" 
                className="bg-[#16A34A] hover:bg-[#166534] text-white text-xs font-extrabold px-5 rounded-xl transition-all shadow-md shadow-[#16A34A]/20"
              >
                Top Up
              </button>
            </form>
          </div>
        </div>
      )}

      {/* PRIVACY POLICY MODAL */}
      {showPrivacyModal && (
        <div className="fixed inset-0 bg-black/40 z-50 flex items-center justify-center p-4">
          <div className="bg-white rounded-3xl max-w-lg w-full p-6 space-y-4 shadow-xl border border-[#E5E7EB]">
            <h4 className="text-sm font-extrabold text-[#111827]">Privacy Policy</h4>
            <div className="text-xs text-[#6B7280] space-y-2 max-h-60 overflow-y-auto leading-relaxed">
              <p>SpiralDine respects your privacy. We collect minimal personal details (name, email, phone number) to deliver dining orders, verify table reservations, and provide receipts.</p>
              <p>We do not sell customer data to third parties. Raw card credentials and UPI PINs are processed via certified payment gateways and are never stored on our servers.</p>
            </div>
            <button onClick={() => setShowPrivacyModal(false)} className="w-full bg-[#16A34A] text-white py-2.5 rounded-xl font-bold text-xs">
              Close
            </button>
          </div>
        </div>
      )}

      {/* TERMS MODAL */}
      {showTermsModal && (
        <div className="fixed inset-0 bg-black/40 z-50 flex items-center justify-center p-4">
          <div className="bg-white rounded-3xl max-w-lg w-full p-6 space-y-4 shadow-xl border border-[#E5E7EB]">
            <h4 className="text-sm font-extrabold text-[#111827]">Terms & Conditions</h4>
            <div className="text-xs text-[#6B7280] space-y-2 max-h-60 overflow-y-auto leading-relaxed">
              <p>By using SpiralDine dining features, you agree that table allocations are subject to restaurant capacity.</p>
              <p>Dietary and allergen records are communicated to kitchens as a helpful precaution. Diners must independently verify allergens with restaurant servers prior to consumption.</p>
            </div>
            <button onClick={() => setShowTermsModal(false)} className="w-full bg-[#16A34A] text-white py-2.5 rounded-xl font-bold text-xs">
              Close
            </button>
          </div>
        </div>
      )}

      {/* DELETE ACCOUNT MODAL */}
      {showDeleteModal && (
        <div className="fixed inset-0 bg-black/40 z-50 flex items-center justify-center p-4">
          <div className="bg-white rounded-3xl max-w-md w-full p-6 space-y-4 shadow-xl border border-[#E5E7EB]">
            <h4 className="text-sm font-extrabold text-red-600">Delete Account Permanently?</h4>
            <p className="text-xs text-[#6B7280] leading-relaxed">
              This action cannot be undone. Your login credentials and personal profile fields will be cleared immediately. Historical tax receipts and restaurant transaction ledgers are retained anonymously for legal compliance.
            </p>
            <div className="flex gap-2 pt-2">
              <button 
                onClick={() => setShowDeleteModal(false)} 
                className="flex-1 bg-[#FAFAFA] border border-[#E5E7EB] text-[#111827] py-2.5 rounded-xl font-bold text-xs"
              >
                Cancel
              </button>
              <button 
                onClick={handleDeleteAccount} 
                className="flex-1 bg-red-600 hover:bg-red-700 text-white py-2.5 rounded-xl font-bold text-xs"
              >
                Confirm Delete
              </button>
            </div>
          </div>
        </div>
      )}

    </div>
  );
};

export default ProfilePage;
