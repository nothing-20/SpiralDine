import { useEffect, useState } from 'react';
import { collection, onSnapshot, query, where, doc, getDoc } from 'firebase/firestore';
import { db } from '../../../config/firebase';
import { useAuth } from '../../../context/AuthContext';
import { IOrder, ITable } from '../../../types';
import {
  buildBranchScopedQuery,
  matchesWaiterBranchScope,
  resolveWaiterBranchScope
} from './waiterBranchScope';

export function useWaiterData() {
  const { user } = useAuth();
  const [tables, setTables] = useState<ITable[]>([]);
  const [orders, setOrders] = useState<IOrder[]>([]);
  const [waiterRequests, setWaiterRequests] = useState<any[]>([]);
  const [employees, setEmployees] = useState<any[]>([]);
  const [menuItems, setMenuItems] = useState<any[]>([]);
  const [restaurantName, setRestaurantName] = useState<string>(() => (user as any)?.restaurantName || '');
  const [isLoading, setIsLoading] = useState(true);

  // 0. Restaurant Info Listener/Fetcher
  useEffect(() => {
    if (!user?.tenantId) return;

    if ((user as any)?.restaurantName) {
      setRestaurantName((user as any).restaurantName);
    }

    const fetchRest = async () => {
      try {
        const rDoc = await getDoc(doc(db, 'restaurants', user.tenantId));
        if (rDoc.exists()) {
          const d = rDoc.data();
          if (d.name || d.restaurantName) {
            setRestaurantName(d.name || d.restaurantName);
          }
        }
      } catch (e) {
        console.warn('Error fetching restaurant info in useWaiterData:', e);
      }
    };
    fetchRest();
  }, [user?.tenantId, (user as any)?.restaurantName]);

  const branchScope = resolveWaiterBranchScope(user);
  const branchScopeKey = branchScope.branchKey;

  // 1. Real-time Tables Listener
  useEffect(() => {
    if (!user?.tenantId) return;
    if (branchScope.mode === 'none') {
      setTables([]);
      setIsLoading(false);
      return;
    }

    setIsLoading(true);
    const tablesRef = collection(db, 'restaurants', user.tenantId, 'tables');
    const unsubscribe = onSnapshot(
      tablesRef,
      (snapshot) => {
        const list: ITable[] = [];
        snapshot.forEach((docSnap) => {
          const data = docSnap.data();
          if (data.isArchived === true || data.archived === true || data.isActive === false) return;
          if (data.branchId && !matchesWaiterBranchScope(data.branchId, branchScope)) return;
          const num = data.number ?? data.tableNumber;
          const name = data.tableName ?? data.name;
          if (!num && !name) return;
          const s = (data.status || data.tableStatus || '').toLowerCase();
          if (s === 'disabled' || s === 'archived' || s === 'deleted') return;
          list.push({ id: docSnap.id, ...data } as ITable);
        });
        list.sort((a, b) => {
          const numA = String(a.number || (a as any).tableNumber || '');
          const numB = String(b.number || (b as any).tableNumber || '');
          return numA.localeCompare(numB, undefined, { numeric: true });
        });
        setTables(list);
      },
      (error) => {
        console.error('Error fetching tables in useWaiterData:', error);
      }
    );

    return () => unsubscribe();
  }, [user?.tenantId, branchScopeKey]);

  // 2. Real-time Orders Listener (branch-scoped for single-branch staff)
  useEffect(() => {
    if (!user?.tenantId) return;

    const ordersRef = collection(db, 'restaurants', user.tenantId, 'orders');
    const scopedOrdersQuery = buildBranchScopedQuery(ordersRef, user);
    if (!scopedOrdersQuery) {
      setOrders([]);
      setIsLoading(false);
      return;
    }

    const unsubscribe = onSnapshot(
      scopedOrdersQuery,
      (snapshot) => {
        const list: IOrder[] = [];
        snapshot.forEach((docSnap) => {
          list.push({ id: docSnap.id, orderId: docSnap.id, ...(docSnap.data() as any) } as IOrder);
        });
        list.sort((a, b) => new Date(b.createdAt).getTime() - new Date(a.createdAt).getTime());
        setOrders(list);
        setIsLoading(false);
      },
      (error) => {
        console.error('Error fetching orders in useWaiterData:', error);
        setIsLoading(false);
      }
    );

    return () => unsubscribe();
  }, [user?.tenantId, branchScopeKey]);

  // 3. Real-time Waiter Requests Listener (branch-scoped for single-branch staff)
  useEffect(() => {
    if (!user?.tenantId) return;

    const reqRef = collection(db, 'restaurants', user.tenantId, 'waiterRequests');
    const scopedReqQuery = buildBranchScopedQuery(reqRef, user);
    if (!scopedReqQuery) {
      setWaiterRequests([]);
      return;
    }

    const unsubscribe = onSnapshot(
      scopedReqQuery,
      (snapshot) => {
        const list: any[] = [];
        snapshot.forEach((docSnap) => {
          const data = docSnap.data();
          // Exclude food order events from customer assistance requests
          if (data.requestType === 'New Order Placed' || data.type === 'New Order Placed') {
            return;
          }
          list.push({ id: docSnap.id, ...data });
        });
        list.sort((a, b) => new Date(b.createdAt).getTime() - new Date(a.createdAt).getTime());
        setWaiterRequests(list);
      },
      (error) => {
        console.error('Error fetching waiterRequests in useWaiterData:', error);
      }
    );

    return () => unsubscribe();
  }, [user?.tenantId, branchScopeKey]);

  // 4. Real-time Employees Listener
  useEffect(() => {
    if (!user?.tenantId) return;

    const employeesRef = collection(db, 'employees');
    const q = query(
      employeesRef,
      where('tenantId', '==', user.tenantId),
      where('status', '==', 'active')
    );
    const unsubscribe = onSnapshot(
      q,
      (snapshot) => {
        const list: any[] = [];
        snapshot.forEach((docSnap) => {
          list.push({ id: docSnap.id, ...docSnap.data() });
        });
        setEmployees(list);
      },
      (error) => {
        console.error('Error fetching employees in useWaiterData:', error);
      }
    );

    return () => unsubscribe();
  }, [user?.tenantId]);

  // 5. Real-time Menu Items Listener
  useEffect(() => {
    if (!user?.tenantId) return;

    const colRef = collection(db, 'restaurants', user.tenantId, 'menu', 'default', 'items');
    const unsubscribe = onSnapshot(
      colRef,
      (snapshot) => {
        const list: any[] = [];
        snapshot.forEach((docSnap) => {
          list.push({ id: docSnap.id, ...docSnap.data() });
        });
        setMenuItems(list);
      },
      (error) => {
        console.error('Error fetching menu items in useWaiterData:', error);
      }
    );

    return () => unsubscribe();
  }, [user?.tenantId]);

  return { tables, orders, waiterRequests, employees, menuItems, restaurantName, isLoading };
}
