import React, { useEffect, useState, useMemo, useCallback } from 'react';
import { Link } from 'react-router-dom';
import { 
  collection, 
  getDocs, 
  doc, 
  getDoc,
  setDoc, 
  updateDoc, 
  query, 
  where, 
  onSnapshot 
} from 'firebase/firestore';
import { auth, db } from '../../../config/firebase';
import { useAuth } from '../../../context/AuthContext';
import { ITenant } from '../../../types';
import { logAuditEvent } from '../../../shared/services/auditService';
import { formatCurrency, isTodayInTimezone } from '../../../utils/format';

// UI Kit components
import Card from '../../../components/ui/Card/Card';
import Badge from '../../../components/ui/Badge/Badge';
import Button from '../../../components/ui/Button/Button';
import Input from '../../../components/ui/Input/Input';
import Select from '../../../components/ui/Select/Select';
import Modal from '../../../components/ui/Modal/Modal';
import Dialog from '../../../components/ui/Dialog/Dialog';
import SearchBar from '../../../components/ui/SearchBar/SearchBar';
import LoadingSpinner from '../../../components/ui/LoadingSpinner/LoadingSpinner';
import EmptyState from '../../../components/ui/EmptyState/EmptyState';

// Icons & Toast
import toast from 'react-hot-toast';
import { 
  Building2, 
  Plus, 
  Search, 
  MapPin, 
  Phone, 
  UserCheck, 
  Users, 
  DollarSign, 
  ShoppingBag, 
  CheckCircle2, 
  XCircle, 
  Eye, 
  Edit2, 
  Power, 
  UtensilsCrossed, 
  QrCode,
  Sparkles,
  ExternalLink,
  ChevronRight,
  TrendingUp,
  Clock
} from 'lucide-react';

interface IRestaurantWithStats extends ITenant {
  todaySales?: number;
  todayOrders?: number;
  tableCount?: number;
  staffCount?: number;
  managerName?: string;
  managerId?: string;
  city?: string;
}

interface IBranchSummary {
  id: string;
  name: string;
  code?: string;
  address?: string;
  city?: string;
  managerName?: string;
  phone?: string;
  tableCount?: number;
  tablesCount?: number;
  activeOrders?: number;
  isDefault?: boolean;
  isActive?: boolean;
}

export const OwnerRestaurants: React.FC = () => {
  const { user } = useAuth();
  const currentTenantId = user?.tenantId;

  const [restaurants, setRestaurants] = useState<IRestaurantWithStats[]>([]);
  const [employees, setEmployees] = useState<any[]>([]);
  const [eligibleEmployees, setEligibleEmployees] = useState<any[]>([]);
  const [isLoadingStaff, setIsLoadingStaff] = useState<boolean>(false);
  const [staffError, setStaffError] = useState<string | null>(null);
  const [isLoading, setIsLoading] = useState<boolean>(true);
  const [searchQuery, setSearchQuery] = useState<string>('');
  const [statusFilter, setStatusFilter] = useState<string>('all');
  const [locationFilter, setLocationFilter] = useState<string>('all');

  // Detail Drawer / Modal state
  const [selectedRestaurant, setSelectedRestaurant] = useState<IRestaurantWithStats | null>(null);
  const [isDetailsOpen, setIsDetailsOpen] = useState<boolean>(false);
  const [branches, setBranches] = useState<IBranchSummary[]>([]);
  const [isLoadingDetails, setIsLoadingDetails] = useState<boolean>(false);

  // Add / Edit Modal state
  const [isFormOpen, setIsFormOpen] = useState<boolean>(false);
  const [isEditing, setIsEditing] = useState<boolean>(false);
  const [editingId, setEditingId] = useState<string>('');
  const [formName, setFormName] = useState<string>('');
  const [formCity, setFormCity] = useState<string>('');
  const [formAddress, setFormAddress] = useState<string>('');
  const [formPhone, setFormPhone] = useState<string>('');
  const [formCuisine, setFormCuisine] = useState<string>('');
  const [formPlan, setFormPlan] = useState<'starter' | 'pro' | 'enterprise'>('pro');
  const [isSubmitting, setIsSubmitting] = useState<boolean>(false);

  // Assign Manager Modal state
  const [isAssignManagerOpen, setIsAssignManagerOpen] = useState<boolean>(false);
  const [selectedManagerId, setSelectedManagerId] = useState<string>('');
  const [targetRestaurantForManager, setTargetRestaurantForManager] = useState<IRestaurantWithStats | null>(null);

  // Confirmation for status toggle
  const [statusDialogData, setStatusDialogData] = useState<{ id: string; name: string; currentStatus: string } | null>(null);

  // Add / Edit Branch Modal state
  const [isBranchModalOpen, setIsBranchModalOpen] = useState<boolean>(false);
  const [isEditingBranch, setIsEditingBranch] = useState<boolean>(false);
  const [editingBranchId, setEditingBranchId] = useState<string>('');
  const [branchTargetRestId, setBranchTargetRestId] = useState<string>('');
  const [branchFormName, setBranchFormName] = useState<string>('');
  const [branchFormCode, setBranchFormCode] = useState<string>('');
  const [branchFormCity, setBranchFormCity] = useState<string>('');
  const [branchFormAddress, setBranchFormAddress] = useState<string>('');
  const [branchFormPhone, setBranchFormPhone] = useState<string>('');
  const [branchFormManager, setBranchFormManager] = useState<string>('');
  const [branchFormTables, setBranchFormTables] = useState<string>('12');
  const [isSubmittingBranch, setIsSubmittingBranch] = useState<boolean>(false);

  // 1. Fetch authorized restaurants and employees
  useEffect(() => {
    if (!user) return;
    setIsLoading(true);

    let isMounted = true;

    const loadData = async () => {
      try {
        // Look up restaurants owned by user or where id == currentTenantId
        const restList: IRestaurantWithStats[] = [];

        // Query restaurants by ownerUid if available
        let q = query(collection(db, 'restaurants'));
        if (user.role !== 'super-admin') {
          // If tenantId exists, look up by tenantId or ownerUid
          try {
            const qOwner = query(collection(db, 'restaurants'), where('ownerUid', '==', user.uid));
            const snapOwner = await getDocs(qOwner);
            snapOwner.forEach(d => {
              restList.push({ id: d.id, ...d.data() } as IRestaurantWithStats);
            });
          } catch (_) {}
        }

        // If nothing found yet, fetch tenantId restaurant
        if (currentTenantId && !restList.some(r => r.id === currentTenantId)) {
          try {
            const snapSingle = await getDocs(query(collection(db, 'restaurants'), where('__name__', '==', currentTenantId)));
            snapSingle.forEach(d => {
              restList.push({ id: d.id, ...d.data() } as IRestaurantWithStats);
            });
          } catch (_) {}
        }

        // Also check tenants collection as fallback
        if (restList.length === 0) {
          try {
            const qTenants = query(collection(db, 'tenants'), where('ownerUid', '==', user.uid));
            const snapTenants = await getDocs(qTenants);
            snapTenants.forEach(d => {
              restList.push({ id: d.id, ...d.data() } as IRestaurantWithStats);
            });
          } catch (_) {}
        }

        // Fetch operational metrics for each restaurant
        const enrichedList = await Promise.all(
          restList.map(async (rest) => {
            let sales = 0;
            let orderCount = 0;
            let tablesCount = 0;

            try {
              // 1. Tables count (active, non-archived tables only)
              const tablesSnap = await getDocs(collection(db, 'restaurants', rest.id, 'tables'));
              tablesCount = tablesSnap.docs.filter(d => {
                const dt = d.data();
                return dt.isArchived !== true && dt.archived !== true && dt.isActive !== false;
              }).length;

              // 2. Orders summary (today's settled orders)
              const ordersSnap = await getDocs(collection(db, 'restaurants', rest.id, 'orders'));
              ordersSnap.forEach(o => {
                const od = o.data();
                if (isTodayInTimezone(od.createdAt)) {
                  orderCount++;
                  const pStatus = (od.paymentStatus || '').toLowerCase();
                  const oStatus = (od.status || '').toUpperCase();
                  const isPaid = pStatus === 'paid' || pStatus === 'completed' || pStatus === 'settled' || oStatus === 'COMPLETED' || oStatus === 'SERVED';
                  const isRefundedOrVoid = pStatus === 'refunded' || pStatus === 'voided' || pStatus === 'failed' || oStatus === 'CANCELLED' || oStatus === 'REJECTED';
                  if (isPaid && !isRefundedOrVoid && od.total) {
                    sales += Number(od.total);
                  }
                }
              });
            } catch (_) {}

            return {
              ...rest,
              city: typeof rest.address === 'object' ? rest.address.city : (rest.city || 'Primary City'),
              todaySales: sales, // Canonical amount in INR
              todayOrders: orderCount,
              tableCount: tablesCount
            };
          })
        );

        // Fetch staff directory for manager assignment
        const primaryTenant = currentTenantId || (restList.length > 0 ? restList[0].id : null);
        if (primaryTenant) {
          try {
            const empSnap = await getDocs(query(collection(db, 'employees'), where('tenantId', '==', primaryTenant)));
            const emps: any[] = [];
            empSnap.forEach(d => emps.push({ id: d.id, ...d.data() }));
            if (isMounted) {
              setEmployees(emps);
              setEligibleEmployees(emps.filter(e => e.status !== 'archived' && e.status !== 'suspended'));
            }
          } catch (_) {}
        }

        if (isMounted) {
          setRestaurants(enrichedList);
          setIsLoading(false);
        }
      } catch (err) {
        console.error('Error loading restaurants:', err);
        if (isMounted) {
          toast.error('Failed to load restaurant list');
          setIsLoading(false);
        }
      }
    };

    loadData();

    let firstRestSnap = true;
    const unsubRestaurants = onSnapshot(
      user.role === 'super-admin'
        ? query(collection(db, 'restaurants'))
        : query(collection(db, 'restaurants'), where('ownerUid', '==', user.uid)),
      () => {
        if (firstRestSnap) {
          firstRestSnap = false;
          return;
        }
        if (isMounted) loadData();
      },
      () => {}
    );

    const activeTenant = currentTenantId || '';
    let firstOrderSnap = true;
    const unsubOrders = activeTenant
      ? onSnapshot(
          collection(db, 'restaurants', activeTenant, 'orders'),
          () => {
            if (firstOrderSnap) {
              firstOrderSnap = false;
              return;
            }
            if (isMounted) loadData();
          },
          () => {}
        )
      : () => {};

    let firstBranchSnap = true;
    const unsubBranches = activeTenant
      ? onSnapshot(
          collection(db, 'restaurants', activeTenant, 'branches'),
          () => {
            if (firstBranchSnap) {
              firstBranchSnap = false;
              return;
            }
            if (isMounted) loadData();
          },
          () => {}
        )
      : () => {};

    return () => {
      isMounted = false;
      unsubRestaurants();
      unsubOrders();
      unsubBranches();
    };
  }, [user, currentTenantId]);

  // Unique locations for filter
  const locations = useMemo(() => {
    const set = new Set<string>();
    restaurants.forEach(r => {
      if (r.city) set.add(r.city);
    });
    return Array.from(set);
  }, [restaurants]);

  // Filtered list
  const filteredRestaurants = useMemo(() => {
    return restaurants.filter(r => {
      const matchQuery = 
        !searchQuery ||
        r.name?.toLowerCase().includes(searchQuery.toLowerCase()) ||
        r.id?.toLowerCase().includes(searchQuery.toLowerCase()) ||
        r.city?.toLowerCase().includes(searchQuery.toLowerCase());

      const matchStatus = 
        statusFilter === 'all' || 
        (statusFilter === 'active' && (r.status === 'active' || !r.status)) ||
        (statusFilter === 'inactive' && ((r.status as string) === 'suspended' || (r.status as string) === 'inactive'));

      const matchLoc = locationFilter === 'all' || r.city === locationFilter;

      return matchQuery && matchStatus && matchLoc;
    });
  }, [restaurants, searchQuery, statusFilter, locationFilter]);

  // Open Details view
  const handleViewDetails = async (rest: IRestaurantWithStats) => {
    setSelectedRestaurant(rest);
    setIsDetailsOpen(true);
    setIsLoadingDetails(true);

    try {
      // Load branches for this restaurant
      const branchSnap = await getDocs(collection(db, 'restaurants', rest.id, 'branches'));
      const branchList: IBranchSummary[] = [];
      branchSnap.forEach(b => {
        branchList.push({ id: b.id, ...b.data() } as IBranchSummary);
      });
      setBranches(branchList);
    } catch (err) {
      console.warn('Error loading branches:', err);
    } finally {
      setIsLoadingDetails(false);
    }
  };

  // Open Edit modal
  const handleOpenEdit = (rest: IRestaurantWithStats) => {
    setIsEditing(true);
    setEditingId(rest.id);
    setFormName(rest.name || '');
    setFormCity(rest.city || '');
    setFormAddress(typeof rest.address === 'string' ? rest.address : rest.address?.street || '');
    setFormPhone(rest.phone || '');
    setFormCuisine(Array.isArray(rest.cuisine) ? rest.cuisine.join(', ') : (rest.cuisine || ''));
    setFormPlan(rest.planTier || 'pro');
    setIsFormOpen(true);
  };

  // Open Create modal
  const handleOpenCreate = () => {
    setIsEditing(false);
    setEditingId('');
    setFormName('');
    setFormCity('');
    setFormAddress('');
    setFormPhone('');
    setFormCuisine('');
    setFormPlan('pro');
    setIsFormOpen(true);
  };

  // Submit Add / Edit Form via authenticated server API
  const handleSubmitForm = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!formName.trim()) {
      toast.error('Restaurant name is required');
      return;
    }

    setIsSubmitting(true);
    try {
      const currentUser = auth.currentUser;
      if (!currentUser) {
        throw new Error('Authentication session required. Please sign in again.');
      }
      const idToken = await currentUser.getIdToken(true);
      const cuisineList = formCuisine
        ? formCuisine.split(',').map((s) => s.trim()).filter(Boolean)
        : ['Multicuisine'];

      if (isEditing) {
        const response = await fetch('/api/owner/restaurants', {
          method: 'PATCH',
          headers: {
            'Content-Type': 'application/json',
            'Authorization': `Bearer ${idToken}`,
          },
          body: JSON.stringify({
            restaurantId: editingId,
            action: 'update_details',
            name: formName.trim(),
            city: formCity.trim() || 'Hyderabad',
            address: formAddress.trim(),
            phone: formPhone.trim(),
            cuisine: cuisineList,
            planTier: formPlan,
          }),
        });
        const resData = await response.json().catch(() => ({} as Record<string, any>));
        if (!response.ok || !resData?.success) {
          throw new Error(resData?.error || 'Failed to update restaurant.');
        }

        const updatedFields = resData.restaurant || {};
        setRestaurants((prev) =>
          prev.map((r) => (r.id === editingId ? { ...r, ...updatedFields } : r))
        );
        toast.success('Restaurant profile updated');
      } else {
        const response = await fetch('/api/owner/restaurants', {
          method: 'POST',
          headers: {
            'Content-Type': 'application/json',
            'Authorization': `Bearer ${idToken}`,
          },
          body: JSON.stringify({
            name: formName.trim(),
            city: formCity.trim() || 'Hyderabad',
            address: formAddress.trim(),
            phone: formPhone.trim(),
            cuisine: cuisineList,
            planTier: formPlan,
          }),
        });
        const resData = await response.json().catch(() => ({} as Record<string, any>));
        if (!response.ok || !resData?.restaurant) {
          throw new Error(resData?.error || 'Failed to create restaurant.');
        }

        const createdRest = resData.restaurant;
        const newRecord: IRestaurantWithStats = {
          ...createdRest,
          logoUrl: createdRest.logoUrl || '',
          stripeCustomerId: createdRest.stripeCustomerId || '',
          stripeSubscriptionId: createdRest.stripeSubscriptionId || '',
          todaySales: 0,
          todayOrders: 0,
          tableCount: 0,
        };
        setRestaurants((prev) => [newRecord, ...prev]);
        toast.success('Restaurant added successfully');
      }

      setIsFormOpen(false);
    } catch (err: any) {
      console.error('Save restaurant error:', err);
      toast.error(err.message || 'Failed to save restaurant');
    } finally {
      setIsSubmitting(false);
    }
  };

  // Toggle Activate / Deactivate status via authenticated server API
  const confirmToggleStatus = async () => {
    if (!statusDialogData) return;
    const { id, currentStatus } = statusDialogData;
    const newStatus = currentStatus === 'active' ? 'suspended' : 'active';

    try {
      const currentUser = auth.currentUser;
      if (!currentUser) {
        throw new Error('Authentication session required. Please sign in again.');
      }
      const idToken = await currentUser.getIdToken(true);

      const response = await fetch('/api/owner/restaurants', {
        method: 'PATCH',
        headers: {
          'Content-Type': 'application/json',
          'Authorization': `Bearer ${idToken}`,
        },
        body: JSON.stringify({
          restaurantId: id,
          action: 'update_status',
          status: newStatus,
        }),
      });
      const resData = await response.json().catch(() => ({} as Record<string, any>));
      if (!response.ok || !resData?.success) {
        throw new Error(resData?.error || 'Failed to change restaurant status.');
      }

      setRestaurants((prev) =>
        prev.map((r) => (r.id === id ? { ...r, status: newStatus as any } : r))
      );
      toast.success(`Restaurant ${newStatus === 'active' ? 'activated' : 'deactivated'}`);
      setStatusDialogData(null);
    } catch (err: any) {
      console.error('Toggle status error:', err);
      toast.error(err?.message || 'Failed to change status');
    }
  };

  // Fetch staff directory specifically for target restaurant
  const fetchEmployeesForRestaurant = useCallback(async (rest: IRestaurantWithStats) => {
    setIsLoadingStaff(true);
    setStaffError(null);
    try {
      const targetTenant = rest.id || rest.tenantId || user?.tenantId;
      if (!targetTenant) {
        setEligibleEmployees([]);
        setIsLoadingStaff(false);
        return;
      }

      // Query employees scoped strictly to this restaurant's tenant boundary
      const q = query(collection(db, 'employees'), where('tenantId', '==', targetTenant));
      const snap = await getDocs(q);
      const list: any[] = [];
      snap.forEach(d => {
        list.push({ id: d.id, ...d.data() });
      });

      // Filter eligible employees: active or invited, excluding archived/suspended
      const eligible = list.filter(e => e.status !== 'archived' && e.status !== 'suspended');
      setEligibleEmployees(eligible);
      setEmployees(list);
    } catch (err: any) {
      console.error('Failed to load staff for restaurant:', err);
      setStaffError('Could not load employees for this restaurant.');
      toast.error('Failed to load employees for this location.');
    } finally {
      setIsLoadingStaff(false);
    }
  }, [user?.tenantId]);

  // Open Manager Assignment Modal
  const handleOpenAssignManager = (rest: IRestaurantWithStats) => {
    setTargetRestaurantForManager(rest);
    setSelectedManagerId(rest.managerId || '');
    setIsAssignManagerOpen(true);
    fetchEmployeesForRestaurant(rest);
  };

  // Confirm Manager Assignment
  const handleSaveManager = async () => {
    if (!targetRestaurantForManager) return;
    const allKnown = [...employees, ...eligibleEmployees];
    const managerObj = allKnown.find(e => e.id === selectedManagerId);

    try {
      const updatePayload = {
        managerId: selectedManagerId || null,
        managerName: managerObj ? (managerObj.fullName || managerObj.name || managerObj.email) : null,
        updatedAt: new Date().toISOString()
      };

      await updateDoc(doc(db, 'restaurants', targetRestaurantForManager.id), updatePayload);

      // Keep matching tenant document synchronized if it exists
      try {
        const tenantDocRef = doc(db, 'tenants', targetRestaurantForManager.id);
        const tSnap = await getDoc(tenantDocRef);
        if (tSnap.exists()) {
          await updateDoc(tenantDocRef, {
            managerId: updatePayload.managerId,
            managerName: updatePayload.managerName,
            updatedAt: updatePayload.updatedAt
          });
        }
      } catch (_) {}

      await logAuditEvent({
        userId: user?.uid || '',
        userEmail: user?.email || '',
        userName: user?.displayName || 'Owner',
        userRole: user?.role || 'owner',
        tenantId: targetRestaurantForManager.id,
        restaurantName: targetRestaurantForManager.name,
        module: 'Restaurants',
        action: 'UPDATE',
        targetEntity: `Assigned Branch Manager: ${updatePayload.managerName || 'Unassigned'}`,
        previousValue: {
          managerId: targetRestaurantForManager.managerId || null,
          managerName: targetRestaurantForManager.managerName || 'Unassigned'
        },
        newValue: {
          managerId: updatePayload.managerId || null,
          managerName: updatePayload.managerName || 'Unassigned'
        }
      });

      setRestaurants(prev => prev.map(r => 
        r.id === targetRestaurantForManager.id 
          ? { ...r, managerId: updatePayload.managerId || undefined, managerName: updatePayload.managerName || undefined } 
          : r
      ));

      if (selectedRestaurant?.id === targetRestaurantForManager.id) {
        setSelectedRestaurant(prev => prev ? {
          ...prev,
          managerId: updatePayload.managerId || undefined,
          managerName: updatePayload.managerName || undefined
        } : null);
      }

      toast.success('Branch manager assigned successfully');
      setIsAssignManagerOpen(false);
    } catch (err) {
      console.error('Assign manager error:', err);
      toast.error('Failed to assign manager');
    }
  };

  // Open Branch Add Modal
  const handleOpenAddBranch = (restId: string) => {
    setIsEditingBranch(false);
    setEditingBranchId('');
    setBranchTargetRestId(restId);
    setBranchFormName('');
    setBranchFormCode('');
    setBranchFormCity(selectedRestaurant?.city || '');
    setBranchFormAddress('');
    setBranchFormPhone('');
    setBranchFormManager('');
    setBranchFormTables('12');
    setIsBranchModalOpen(true);
  };

  // Open Branch Edit Modal
  const handleOpenEditBranch = (restId: string, b: IBranchSummary) => {
    setIsEditingBranch(true);
    setEditingBranchId(b.id);
    setBranchTargetRestId(restId);
    setBranchFormName(b.name || '');
    setBranchFormCode(b.code || '');
    setBranchFormCity(b.city || selectedRestaurant?.city || '');
    setBranchFormAddress(b.address || '');
    setBranchFormPhone(b.phone || '');
    setBranchFormManager(b.managerName || '');
    setBranchFormTables((b.tablesCount || b.tableCount || 10).toString());
    setIsBranchModalOpen(true);
  };

  // Submit Add / Edit Branch
  const handleSubmitBranch = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!branchFormName.trim()) {
      toast.error('Branch name is required');
      return;
    }
    const targetRest = branchTargetRestId || selectedRestaurant?.id;
    if (!targetRest) return;

    setIsSubmittingBranch(true);
    try {
      const bId = isEditingBranch ? editingBranchId : `branch-${Date.now().toString(36)}`;
      const payload: any = {
        id: bId,
        name: branchFormName.trim(),
        code: branchFormCode.trim(),
        city: branchFormCity.trim(),
        address: branchFormAddress.trim(),
        phone: branchFormPhone.trim(),
        managerName: branchFormManager.trim(),
        tablesCount: parseInt(branchFormTables, 10) || 10,
        tableCount: parseInt(branchFormTables, 10) || 10,
        isActive: true,
        updatedAt: new Date().toISOString()
      };
      if (!isEditingBranch) {
        payload.createdAt = new Date().toISOString();
        payload.isDefault = branches.length === 0;
      }

      await setDoc(doc(db, 'restaurants', targetRest, 'branches', bId), payload, { merge: true });

      await logAuditEvent({
        userId: user?.uid || '',
        userEmail: user?.email || '',
        userName: user?.displayName || 'Owner',
        userRole: user?.role || 'owner',
        tenantId: targetRest,
        restaurantName: selectedRestaurant?.name || '',
        module: 'Restaurants',
        action: isEditingBranch ? 'UPDATE' : 'CREATE',
        targetEntity: `Branch ${payload.name} (${bId})`
      });

      toast.success(isEditingBranch ? 'Branch details updated' : 'Branch created successfully');
      setIsBranchModalOpen(false);

      setBranches(prev => {
        if (isEditingBranch) {
          return prev.map(item => item.id === bId ? { ...item, ...payload } : item);
        }
        return [...prev, payload];
      });
    } catch (err: any) {
      console.error('Save branch error:', err);
      toast.error(err.message || 'Failed to save branch');
    } finally {
      setIsSubmittingBranch(false);
    }
  };

  return (
    <div className="space-y-6 pb-12 select-none">
      {/* ── Top Header & KPI Summary ── */}
      <div className="flex flex-col md:flex-row md:items-center md:justify-between gap-4">
        <div>
          <div className="flex items-center space-x-2">
            <span className="p-2 rounded-xl bg-[#12352D] text-white shadow-sm">
              <Building2 className="w-5 h-5 text-[#C9533B]" />
            </span>
            <h1 className="text-2xl font-serif font-bold text-[#17202A] tracking-tight">
              Restaurants & Branches
            </h1>
          </div>
          <p className="text-xs text-[#6B7280] mt-1">
            Centralized management of your restaurant portfolio, branches, and branch managers.
          </p>
        </div>

        <Button 
          variant="primary" 
          onClick={handleOpenCreate}
          className="bg-[#C9533B] hover:bg-[#B34530] text-white flex items-center space-x-2 rounded-xl shadow-md"
        >
          <Plus className="w-4 h-4" />
          <span>Add Restaurant</span>
        </Button>
      </div>

      {/* ── Metric Snapshot Cards ── */}
      <div className="grid grid-cols-2 sm:grid-cols-4 gap-4">
        <div className="p-4 rounded-2xl bg-white border border-[#E5E7EB] shadow-sm flex items-center space-x-3">
          <div className="w-10 h-10 rounded-xl bg-[#12352D]/10 flex items-center justify-center text-[#12352D]">
            <Building2 className="w-5 h-5" />
          </div>
          <div>
            <p className="text-[11px] font-semibold text-[#6B7280] uppercase tracking-wider">Total Locations</p>
            <p className="text-xl font-bold font-serif text-[#17202A]">{restaurants.length}</p>
          </div>
        </div>

        <div className="p-4 rounded-2xl bg-white border border-[#E5E7EB] shadow-sm flex items-center space-x-3">
          <div className="w-10 h-10 rounded-xl bg-[#16845B]/10 flex items-center justify-center text-[#16845B]">
            <CheckCircle2 className="w-5 h-5" />
          </div>
          <div>
            <p className="text-[11px] font-semibold text-[#6B7280] uppercase tracking-wider">Active</p>
            <p className="text-xl font-bold font-serif text-[#16845B]">
              {restaurants.filter(r => r.status === 'active' || !r.status).length}
            </p>
          </div>
        </div>

        <div className="p-4 rounded-2xl bg-white border border-[#E5E7EB] shadow-sm flex items-center space-x-3">
          <div className="w-10 h-10 rounded-xl bg-[#C9533B]/10 flex items-center justify-center text-[#C9533B]">
            <ShoppingBag className="w-5 h-5" />
          </div>
          <div>
            <p className="text-[11px] font-semibold text-[#6B7280] uppercase tracking-wider">Total Orders</p>
            <p className="text-xl font-bold font-serif text-[#17202A]">
              {restaurants.reduce((sum, r) => sum + (r.todayOrders || 0), 0)}
            </p>
          </div>
        </div>

        <div className="p-4 rounded-2xl bg-white border border-[#E5E7EB] shadow-sm flex items-center space-x-3">
          <div className="w-10 h-10 rounded-xl bg-amber-500/10 flex items-center justify-center text-amber-600">
            <QrCode className="w-5 h-5" />
          </div>
          <div>
            <p className="text-[11px] font-semibold text-[#6B7280] uppercase tracking-wider">Managed Tables</p>
            <p className="text-xl font-bold font-serif text-[#17202A]">
              {restaurants.reduce((sum, r) => sum + (r.tableCount || 0), 0)}
            </p>
          </div>
        </div>
      </div>

      {/* ── Search & Filter Controls ── */}
      <div className="p-4 rounded-2xl bg-white border border-[#E5E7EB] shadow-sm flex flex-col md:flex-row items-center justify-between gap-3">
        <div className="w-full md:w-80">
          <SearchBar 
            value={searchQuery} 
            onChange={(e) => setSearchQuery(e.target.value)} 
            placeholder="Search by name, city, ID..." 
          />
        </div>

        <div className="flex items-center space-x-2.5 w-full md:w-auto">
          {/* Status Filter */}
          <select 
            value={statusFilter}
            onChange={(e) => setStatusFilter(e.target.value)}
            className="px-3 py-2 text-xs font-semibold rounded-xl border border-[#E5E7EB] bg-[#F8F6F2] text-[#17202A] focus:outline-none focus:ring-1 focus:ring-[#C9533B]"
          >
            <option value="all">All Statuses</option>
            <option value="active">Active</option>
            <option value="inactive">Suspended / Inactive</option>
          </select>

          {/* Location Filter */}
          <select 
            value={locationFilter}
            onChange={(e) => setLocationFilter(e.target.value)}
            className="px-3 py-2 text-xs font-semibold rounded-xl border border-[#E5E7EB] bg-[#F8F6F2] text-[#17202A] focus:outline-none focus:ring-1 focus:ring-[#C9533B]"
          >
            <option value="all">All Locations</option>
            {locations.map(loc => (
              <option key={loc} value={loc}>{loc}</option>
            ))}
          </select>
        </div>
      </div>

      {/* ── Main Content / Cards List ── */}
      {isLoading ? (
        <div className="py-24 flex flex-col items-center justify-center">
          <LoadingSpinner label="Loading your restaurant portfolio..." />
        </div>
      ) : filteredRestaurants.length === 0 ? (
        <EmptyState 
          title="No restaurants found"
          description={searchQuery ? "No restaurant matches your active search filters." : "You haven't added any restaurants to your portfolio yet."}
          actionLabel="Add Your First Restaurant"
          onActionClick={handleOpenCreate}
        />
      ) : (
        <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-5">
          {filteredRestaurants.map((rest) => {
            const isActive = rest.status === 'active' || !rest.status;

            return (
              <div 
                key={rest.id} 
                className="rounded-2xl bg-white border border-[#E5E7EB] hover:border-[#C9533B]/40 transition-all duration-200 shadow-sm overflow-hidden flex flex-col justify-between"
              >
                {/* Card Top */}
                <div className="p-5">
                  <div className="flex items-start justify-between mb-3">
                    <div className="flex items-center space-x-3">
                      <div className="w-11 h-11 rounded-xl bg-[#12352D] text-white flex items-center justify-center font-serif font-bold text-lg shadow-sm">
                        {rest.name?.charAt(0) || 'R'}
                      </div>
                      <div>
                        <h3 className="font-serif font-bold text-base text-[#17202A] line-clamp-1">
                          {rest.name}
                        </h3>
                        <div className="flex items-center text-xs text-[#6B7280] space-x-1 mt-0.5">
                          <MapPin className="w-3.5 h-3.5 text-[#C9533B] shrink-0" />
                          <span className="truncate">{rest.city || 'Main Branch'}</span>
                        </div>
                      </div>
                    </div>

                    <Badge variant={isActive ? 'success' : 'danger'}>
                      {isActive ? 'Active' : 'Suspended'}
                    </Badge>
                  </div>

                  {/* Branch Manager Information */}
                  <div className="mt-3.5 p-2.5 rounded-xl bg-[#F8F6F2] border border-[#E5E7EB]/60 flex items-center justify-between text-xs">
                    <div className="flex items-center space-x-2">
                      <UserCheck className="w-4 h-4 text-[#12352D]" />
                      <div>
                        <p className="text-[10px] text-[#6B7280] uppercase tracking-wider font-semibold">Branch Manager</p>
                        <p className="font-bold text-[#17202A] truncate max-w-[150px]">
                          {rest.managerName || 'Unassigned'}
                        </p>
                      </div>
                    </div>

                    <button 
                      onClick={() => handleOpenAssignManager(rest)}
                      className="text-[11px] font-bold text-[#C9533B] hover:underline"
                    >
                      {rest.managerName ? 'Change' : 'Assign'}
                    </button>
                  </div>

                  {/* Operational Stats Row */}
                  <div className="mt-4 grid grid-cols-3 gap-2 text-center py-2.5 px-3 rounded-xl bg-[#12352D]/5 border border-[#12352D]/10">
                    <div>
                      <p className="text-[10px] font-semibold text-[#6B7280] uppercase">Tables</p>
                      <p className="font-bold font-serif text-[#17202A] text-sm mt-0.5">{rest.tableCount || 0}</p>
                    </div>
                    <div className="border-x border-[#12352D]/10">
                      <p className="text-[10px] font-semibold text-[#6B7280] uppercase">Orders</p>
                      <p className="font-bold font-serif text-[#17202A] text-sm mt-0.5">{rest.todayOrders || 0}</p>
                    </div>
                    <div>
                      <p className="text-[10px] font-semibold text-[#475569] uppercase">Sales</p>
                      <p className="font-bold font-serif text-[#16845B] text-sm mt-0.5">{formatCurrency(rest.todaySales || 0)}</p>
                    </div>
                  </div>
                </div>

                {/* Card Action Footer */}
                <div className="p-3.5 bg-[#F8F6F2] border-t border-[#E5E7EB] flex items-center justify-between text-xs">
                  <button 
                    onClick={() => handleViewDetails(rest)}
                    className="flex items-center space-x-1.5 font-bold text-[#12352D] hover:text-[#C9533B] transition-colors"
                  >
                    <Eye className="w-4 h-4" />
                    <span>View Restaurant</span>
                  </button>

                  <div className="flex items-center space-x-2">
                    <button 
                      onClick={() => handleOpenEdit(rest)}
                      className="p-1.5 rounded-lg text-[#6B7280] hover:text-[#17202A] hover:bg-white transition-colors"
                      title="Edit Restaurant"
                    >
                      <Edit2 className="w-4 h-4" />
                    </button>

                    <button 
                      onClick={() => setStatusDialogData({ id: rest.id, name: rest.name, currentStatus: rest.status || 'active' })}
                      className={`p-1.5 rounded-lg transition-colors ${
                        isActive 
                          ? 'text-[#6B7280] hover:text-red-600 hover:bg-red-50' 
                          : 'text-[#16845B] hover:bg-green-50'
                      }`}
                      title={isActive ? 'Deactivate' : 'Activate'}
                    >
                      <Power className="w-4 h-4" />
                    </button>
                  </div>
                </div>
              </div>
            );
          })}
        </div>
      )}

      {/* ── Detailed Restaurant View Modal / Drawer ── */}
      {isDetailsOpen && selectedRestaurant && (
        <Modal 
          isOpen={isDetailsOpen} 
          onClose={() => setIsDetailsOpen(false)}
          title={`Branch Operational Summary — ${selectedRestaurant.name}`}
          variant="light"
        >
          <div className="space-y-5 p-1 select-none">
            {/* Overview Banner */}
            <div className="p-4 rounded-2xl bg-[#12352D] text-white flex items-center justify-between">
              <div>
                <span className="text-[10px] uppercase font-bold tracking-wider text-[#C9533B] bg-white/10 px-2 py-0.5 rounded">
                  Branch ID: {selectedRestaurant.id}
                </span>
                <h2 className="text-xl font-serif font-bold text-white mt-1">
                  {selectedRestaurant.name}
                </h2>
                <p className="text-xs text-[#A2B5AF] mt-0.5">
                  {selectedRestaurant.city} &middot; {selectedRestaurant.phone || 'No phone recorded'}
                </p>
              </div>

              <Badge variant={selectedRestaurant.status === 'active' || !selectedRestaurant.status ? 'success' : 'danger'}>
                {selectedRestaurant.status === 'active' || !selectedRestaurant.status ? 'Operational' : 'Suspended'}
              </Badge>
            </div>

            {/* Manager and Operations Grid */}
            <div className="grid grid-cols-2 gap-3">
              <div className="p-3.5 rounded-xl border border-[#E5E7EB] bg-[#F8F6F2]">
                <p className="text-[11px] font-semibold text-[#6B7280]">Assigned Manager</p>
                <p className="text-sm font-bold text-[#17202A] mt-0.5">
                  {selectedRestaurant.managerName || 'None Assigned'}
                </p>
              </div>

              <div className="p-3.5 rounded-xl border border-[#E5E7EB] bg-[#F8F6F2]">
                <p className="text-[11px] font-semibold text-[#6B7280]">Plan Subscription</p>
                <p className="text-sm font-bold text-[#C9533B] uppercase mt-0.5">
                  {selectedRestaurant.planTier || 'Pro'}
                </p>
              </div>
            </div>

            {/* Today's Operational Summary */}
            <div>
              <h4 className="text-xs font-bold text-[#17202A] uppercase tracking-wider mb-2">
                Operational Metrics
              </h4>
              <div className="grid grid-cols-3 gap-3">
                <div className="p-3 rounded-xl bg-white border border-[#E5E7EB] text-center">
                  <p className="text-[11px] text-[#475569] font-medium">Recorded Sales</p>
                  <p className="text-lg font-serif font-bold text-[#16845B] mt-0.5">
                    {formatCurrency(selectedRestaurant.todaySales || 0)}
                  </p>
                </div>
                <div className="p-3 rounded-xl bg-white border border-[#E5E7EB] text-center">
                  <p className="text-[11px] text-[#6B7280]">Total Orders</p>
                  <p className="text-lg font-serif font-bold text-[#17202A] mt-0.5">
                    {selectedRestaurant.todayOrders || 0}
                  </p>
                </div>
                <div className="p-3 rounded-xl bg-white border border-[#E5E7EB] text-center">
                  <p className="text-[11px] text-[#6B7280]">Configured Tables</p>
                  <p className="text-lg font-serif font-bold text-[#17202A] mt-0.5">
                    {selectedRestaurant.tableCount || 0}
                  </p>
                </div>
              </div>
            </div>

            {/* Sub-Branches List */}
            <div>
              <div className="flex items-center justify-between mb-2">
                <h4 className="text-xs font-bold text-[#17202A] uppercase tracking-wider">
                  Associated Branches & Sections
                </h4>
                <div className="flex items-center space-x-2">
                  <span className="text-[11px] text-[#6B7280]">{branches.length} registered</span>
                  <Button
                    variant="outline"
                    size="sm"
                    onClick={() => selectedRestaurant && handleOpenAddBranch(selectedRestaurant.id)}
                    className="text-xs h-7 px-2.5 flex items-center space-x-1 border-[#C9533B] text-[#C9533B] hover:bg-[#C9533B]/10 rounded-lg"
                  >
                    <Plus className="w-3.5 h-3.5" />
                    <span>Add Branch</span>
                  </Button>
                </div>
              </div>

              {isLoadingDetails ? (
                <div className="py-6 text-center"><LoadingSpinner label="Loading branches..." /></div>
              ) : branches.length === 0 ? (
                <div className="p-4 rounded-xl border border-dashed border-[#E5E7EB] text-center text-xs text-[#6B7280]">
                  No sub-branches registered for this restaurant. Primary location functions as the single hub.
                </div>
              ) : (
                <div className="space-y-2">
                  {branches.map(b => (
                    <div key={b.id} className="p-3 rounded-xl border border-[#E5E7EB] flex items-center justify-between">
                      <div>
                        <div className="flex items-center space-x-2">
                          <p className="text-xs font-bold text-[#17202A]">{b.name}</p>
                          {b.code && (
                            <span className="text-[10px] font-semibold px-1.5 py-0.5 rounded bg-gray-100 text-[#6B7280]">
                              {b.code}
                            </span>
                          )}
                        </div>
                        <p className="text-[11px] text-[#6B7280]">{b.address || b.city || 'Address pending'}</p>
                        {b.managerName && (
                          <p className="text-[10px] text-[#6B7280]">Mgr: {b.managerName}</p>
                        )}
                      </div>
                      <div className="flex items-center space-x-2">
                        <Badge variant="neutral">{(b.tablesCount || b.tableCount || 0)} tables</Badge>
                        <button
                          type="button"
                          onClick={() => selectedRestaurant && handleOpenEditBranch(selectedRestaurant.id, b)}
                          className="p-1 rounded text-[#6B7280] hover:text-[#17202A] hover:bg-gray-100"
                          title="Edit Branch"
                        >
                          <Edit2 className="w-3.5 h-3.5" />
                        </button>
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </div>

            <div className="pt-2 flex justify-end">
              <Button variant="secondary" onClick={() => setIsDetailsOpen(false)}>
                Close
              </Button>
            </div>
          </div>
        </Modal>
      )}

      {/* ── Add / Edit Restaurant Modal ── */}
      {isFormOpen && (
        <Modal 
          isOpen={isFormOpen} 
          onClose={() => setIsFormOpen(false)}
          title={isEditing ? 'Edit Restaurant' : 'Add New Restaurant'}
          variant="light"
        >
          <form onSubmit={handleSubmitForm} className="space-y-4 p-1">
            <div>
              <label className="block text-xs font-bold text-[#17202A] mb-1">Restaurant Name *</label>
              <Input 
                value={formName} 
                onChange={(e) => setFormName(e.target.value)}
                required
              />
            </div>

            <div className="grid grid-cols-2 gap-3">
              <div>
                <label className="block text-xs font-bold text-[#17202A] mb-1">City / Region *</label>
                <Input 
                  value={formCity} 
                  onChange={(e) => setFormCity(e.target.value)}
                  required
                />
              </div>
              <div>
                <label className="block text-xs font-bold text-[#17202A] mb-1">Contact Phone</label>
                <Input 
                  value={formPhone} 
                  onChange={(e) => setFormPhone(e.target.value)}
                />
              </div>
            </div>

            <div>
              <label className="block text-xs font-bold text-[#17202A] mb-1">Street Address</label>
              <Input 
                value={formAddress} 
                onChange={(e) => setFormAddress(e.target.value)}
              />
            </div>

            <div className="grid grid-cols-2 gap-3">
              <div>
                <label className="block text-xs font-bold text-[#17202A] mb-1">Cuisine Type(s)</label>
                <Input 
                  value={formCuisine} 
                  onChange={(e) => setFormCuisine(e.target.value)}
                />
              </div>
              <div>
                <label className="block text-xs font-bold text-[#17202A] mb-1">Plan Tier</label>
                <select 
                  value={formPlan}
                  onChange={(e) => setFormPlan(e.target.value as any)}
                  className="w-full px-3 py-2 text-xs font-medium rounded-xl border border-[#E5E7EB] bg-white text-[#17202A] focus:outline-none focus:ring-1 focus:ring-[#C9533B]"
                >
                  <option value="starter">Starter</option>
                  <option value="pro">Professional</option>
                  <option value="enterprise">Enterprise</option>
                </select>
              </div>
            </div>

            <div className="pt-3 flex items-center justify-end space-x-2">
              <Button variant="secondary" type="button" onClick={() => setIsFormOpen(false)}>
                Cancel
              </Button>
              <Button 
                variant="primary" 
                type="submit" 
                disabled={isSubmitting}
                className="bg-[#C9533B] hover:bg-[#B34530] text-white"
              >
                {isSubmitting ? 'Saving...' : (isEditing ? 'Update Restaurant' : 'Create Restaurant')}
              </Button>
            </div>
          </form>
        </Modal>
      )}

      {/* ── Assign Branch Manager Modal ── */}
      {isAssignManagerOpen && targetRestaurantForManager && (
        <Modal
          isOpen={isAssignManagerOpen}
          onClose={() => setIsAssignManagerOpen(false)}
          title={`Assign Branch Manager — ${targetRestaurantForManager.name}`}
          variant="light"
        >
          <div className="space-y-4 p-1">
            <p className="text-xs text-[#475569]">
              Select a team member from your staff directory to act as the primary operational branch manager.
            </p>

            {isLoadingStaff ? (
              <div className="py-6 text-center">
                <LoadingSpinner label="Loading staff members..." />
              </div>
            ) : staffError ? (
              <div className="p-3.5 bg-red-50 border border-red-200 rounded-xl text-xs text-red-800 space-y-2">
                <p className="font-medium">{staffError}</p>
                <Button
                  variant="outline"
                  size="sm"
                  onClick={() => targetRestaurantForManager && fetchEmployeesForRestaurant(targetRestaurantForManager)}
                  className="text-xs border-red-300 text-red-700 hover:bg-red-100"
                >
                  Retry Loading Staff
                </Button>
              </div>
            ) : eligibleEmployees.length === 0 ? (
              <div className="p-4 bg-amber-50 border border-amber-200 rounded-xl text-xs text-amber-900 space-y-2">
                <p className="font-semibold text-amber-950">No eligible staff members found</p>
                <p className="text-amber-800 leading-relaxed">
                  To assign a branch manager, first invite or create team members in your Staff Management directory for this restaurant or tenant.
                </p>
                <div className="pt-1">
                  <Link
                    to="/dashboard/owner/staff"
                    className="inline-flex items-center text-xs font-bold text-[#B33E26] hover:underline"
                  >
                    Go to Staff Management &rarr;
                  </Link>
                </div>
              </div>
            ) : (
              <div>
                <label className="block text-xs font-bold text-[#17202A] mb-1">Branch Manager</label>
                <select
                  value={selectedManagerId}
                  onChange={(e) => setSelectedManagerId(e.target.value)}
                  className="w-full px-3 py-2 text-xs font-medium rounded-xl border border-[#E5E7EB] bg-white text-[#17202A] focus:outline-none focus:ring-1 focus:ring-[#C9533B]"
                >
                  <option value="">-- No Manager Assigned --</option>
                  {eligibleEmployees.map(emp => (
                    <option key={emp.id} value={emp.id}>
                      {emp.fullName || emp.name} ({emp.role || 'Staff'}) {emp.department ? `- ${emp.department}` : ''}
                    </option>
                  ))}
                </select>
                <p className="text-[11px] text-[#475569] mt-1.5">
                  Showing {eligibleEmployees.length} eligible team member{eligibleEmployees.length !== 1 ? 's' : ''}.
                </p>
              </div>
            )}

            <div className="pt-3 flex items-center justify-end space-x-2">
              <Button variant="secondary" onClick={() => setIsAssignManagerOpen(false)}>
                Cancel
              </Button>
              <Button 
                variant="primary" 
                onClick={handleSaveManager}
                disabled={isLoadingStaff}
                className="bg-[#12352D] hover:bg-[#1A473C] text-white disabled:opacity-50"
              >
                Save Assignment
              </Button>
            </div>
          </div>
        </Modal>
      )}

      {/* ── Add / Edit Branch Modal ── */}
      {isBranchModalOpen && (
        <Modal
          isOpen={isBranchModalOpen}
          onClose={() => setIsBranchModalOpen(false)}
          title={isEditingBranch ? 'Edit Branch Details' : 'Add New Branch'}
          variant="light"
        >
          <form onSubmit={handleSubmitBranch} className="space-y-4 p-1">
            <div>
              <label className="block text-xs font-bold text-[#17202A] mb-1">Branch Name *</label>
              <Input
                value={branchFormName}
                onChange={(e) => setBranchFormName(e.target.value)}
                required
              />
            </div>

            <div className="grid grid-cols-2 gap-3">
              <div>
                <label className="block text-xs font-bold text-[#17202A] mb-1">Branch Code</label>
                <Input
                  value={branchFormCode}
                  onChange={(e) => setBranchFormCode(e.target.value)}
                />
              </div>
              <div>
                <label className="block text-xs font-bold text-[#17202A] mb-1">City</label>
                <Input
                  value={branchFormCity}
                  onChange={(e) => setBranchFormCity(e.target.value)}
                />
              </div>
            </div>

            <div>
              <label className="block text-xs font-bold text-[#17202A] mb-1">Address</label>
              <Input
                value={branchFormAddress}
                onChange={(e) => setBranchFormAddress(e.target.value)}
              />
            </div>

            <div className="grid grid-cols-2 gap-3">
              <div>
                <label className="block text-xs font-bold text-[#17202A] mb-1">Manager Name</label>
                <Input
                  value={branchFormManager}
                  onChange={(e) => setBranchFormManager(e.target.value)}
                />
              </div>
              <div>
                <label className="block text-xs font-bold text-[#17202A] mb-1">Contact Phone</label>
                <Input
                  value={branchFormPhone}
                  onChange={(e) => setBranchFormPhone(e.target.value)}
                />
              </div>
            </div>

            <div>
              <label className="block text-xs font-bold text-[#17202A] mb-1">Seating Tables Count</label>
              <Input
                type="number"
                value={branchFormTables}
                onChange={(e) => setBranchFormTables(e.target.value)}
                placeholder="12"
              />
            </div>

            <div className="pt-3 flex items-center justify-end space-x-2">
              <Button variant="secondary" type="button" onClick={() => setIsBranchModalOpen(false)}>
                Cancel
              </Button>
              <Button
                variant="primary"
                type="submit"
                disabled={isSubmittingBranch}
                className="bg-[#C9533B] hover:bg-[#B34530] text-white"
              >
                {isSubmittingBranch ? 'Saving...' : (isEditingBranch ? 'Update Branch' : 'Create Branch')}
              </Button>
            </div>
          </form>
        </Modal>
      )}

      {/* ── Status Toggle Confirmation Dialog ── */}
      {statusDialogData && (
        <Dialog
          isOpen={Boolean(statusDialogData)}
          onClose={() => setStatusDialogData(null)}
          onConfirm={confirmToggleStatus}
          title={statusDialogData.currentStatus === 'active' ? 'Deactivate Restaurant' : 'Activate Restaurant'}
          message={`Are you sure you want to ${statusDialogData.currentStatus === 'active' ? 'deactivate' : 'activate'} "${statusDialogData.name}"? Active operational access and ordering for this location will be updated.`}
          confirmLabel={statusDialogData.currentStatus === 'active' ? 'Deactivate' : 'Activate'}
          isDangerous={statusDialogData.currentStatus === 'active'}
        />
      )}
    </div>
  );
};

export default OwnerRestaurants;
