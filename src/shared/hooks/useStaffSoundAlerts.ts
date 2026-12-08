import { useEffect, useRef } from 'react';
import { collection, limit, onSnapshot, query } from 'firebase/firestore';
import toast from 'react-hot-toast';
import { db } from '../firebase/config';
import { useAuth } from '../../context/AuthContext';
import { soundNotificationService } from '../services/soundNotificationService';
import {
  buildBranchScopedQuery,
  resolveWaiterBranchScope,
} from '../../apps/owner/waiter/waiterBranchScope';
import { parseOrderTimestampMs } from '../utils/orderUtils';

const MAX_ALERT_AGE_MS = 15 * 60 * 1000;

/**
 * Listens globally inside DashboardLayout for new orders, kitchen-ready pickups,
 * and customer waiter/bill requests so Kitchen & Waiter staff hear real-time chimes
 * regardless of which sub-tab is open.
 */
export const useStaffSoundAlerts = () => {
  const { user, role } = useAuth();
  const tenantId = user?.tenantId;
  const normalizedRole = String(role || user?.role || '').toLowerCase();

  const ordersSeededRef = useRef(false);
  const requestsSeededRef = useRef(false);

  const isKitchenRole =
    normalizedRole === 'kitchen' || normalizedRole === 'chef';
  const isWaiterRole =
    normalizedRole === 'waiter' || normalizedRole === 'captain';
  const isManagerOrOwner =
    normalizedRole === 'owner' ||
    normalizedRole === 'restaurant_owner' ||
    normalizedRole === 'admin' ||
    normalizedRole === 'manager' ||
    normalizedRole === 'branch_manager' ||
    normalizedRole === 'restaurant_manager' ||
    normalizedRole === 'floor_manager' ||
    normalizedRole === 'cashier';

  const branchScope = resolveWaiterBranchScope(user);
  const branchScopeKey = branchScope.branchKey;

  useEffect(() => {
    ordersSeededRef.current = false;
    requestsSeededRef.current = false;

    if (!tenantId) return;
    if (!isKitchenRole && !isWaiterRole && !isManagerOrOwner) return;

    const ordersCol = collection(db, 'restaurants', tenantId, 'orders');
    const qOrders =
      buildBranchScopedQuery(ordersCol, user, [limit(60)]) ??
      (isKitchenRole ? query(ordersCol, limit(60)) : null);

    const unsubOrders = qOrders
      ? onSnapshot(
          qOrders,
          (snap) => {
            const nowMs = Date.now();

            if (!ordersSeededRef.current) {
              snap.forEach((d) => {
                const data = d.data();
                const st = String(data.status || '').toUpperCase();
                soundNotificationService.markAnnounced(`order_new_${d.id}`);
                if (st === 'READY') {
                  soundNotificationService.markAnnounced(`order_ready_${d.id}`);
                }
              });
              ordersSeededRef.current = true;
              return;
            }

            let playedKitchenOrder = false;
            let playedReadyOrder = false;

            snap.forEach((d) => {
              const data = d.data();
              const st = String(data.status || '').toUpperCase();
              const tableLabel = data.tableNumber ? `Table #${data.tableNumber}` : 'Walk-in';
              const createdMs = parseOrderTimestampMs(data.createdAt || data.updatedAt);
              const updatedMs = parseOrderTimestampMs(data.updatedAt || data.createdAt);

              if ((st === 'NEW' || st === 'PLACED')) {
                const newKey = `order_new_${d.id}`;
                if (!soundNotificationService.hasAnnounced(newKey)) {
                  soundNotificationService.markAnnounced(newKey);
                  const isFresh = isNaN(createdMs) || nowMs - createdMs <= MAX_ALERT_AGE_MS;
                  if (isFresh && (isKitchenRole || isWaiterRole || isManagerOrOwner) && !playedKitchenOrder) {
                    playedKitchenOrder = true;
                    soundNotificationService.playKitchenNewOrder();
                    toast.success(`New Order — ${tableLabel}`, { id: newKey, duration: 4000 });
                  }
                }
              }

              if (st === 'READY') {
                const readyKey = `order_ready_${d.id}`;
                if (!soundNotificationService.hasAnnounced(readyKey)) {
                  soundNotificationService.markAnnounced(readyKey);
                  const isFresh = isNaN(updatedMs) || nowMs - updatedMs <= MAX_ALERT_AGE_MS;
                  if (isFresh && (isWaiterRole || isManagerOrOwner) && !playedReadyOrder) {
                    playedReadyOrder = true;
                    soundNotificationService.playOrderReadyBell();
                    toast(`Order Ready for Pickup — ${tableLabel}`, { id: readyKey, icon: '🍽️', duration: 4500 });
                  }
                }
              }
            });
          },
          (err) => {
            console.warn('[useStaffSoundAlerts] Orders listener warning:', err);
          }
        )
      : () => {};

    // Listen to customer assistance / waiter requests for Waiter & Manager roles
    let unsubRequests = () => {};
    if (isWaiterRole || isManagerOrOwner) {
      const reqCol = collection(db, 'restaurants', tenantId, 'waiterRequests');
      const qReq = buildBranchScopedQuery(reqCol, user, [limit(40)]);
      if (qReq) {
        unsubRequests = onSnapshot(
          qReq,
          (snap) => {
            const nowMs = Date.now();

            if (!requestsSeededRef.current) {
              snap.forEach((d) => {
                soundNotificationService.markAnnounced(`waiter_req_${d.id}`);
              });
              requestsSeededRef.current = true;
              return;
            }

            let playedRequest = false;
            snap.forEach((d) => {
              const data = d.data();
              if (data.requestType === 'New Order Placed' || data.type === 'New Order Placed') {
                return;
              }
              const reqStatus = String(data.status || 'pending').toLowerCase();
              if (reqStatus !== 'pending' && reqStatus !== 'new') {
                return;
              }

              const reqKey = `waiter_req_${d.id}`;
              if (!soundNotificationService.hasAnnounced(reqKey)) {
                soundNotificationService.markAnnounced(reqKey);
                const createdMs = parseOrderTimestampMs(data.createdAt || data.updatedAt);
                const isFresh = isNaN(createdMs) || nowMs - createdMs <= MAX_ALERT_AGE_MS;
                if (isFresh && !playedRequest) {
                  playedRequest = true;
                  const tableLabel = data.tableNumber ? `Table #${data.tableNumber}` : 'Table Request';
                  const reqType = data.requestType || data.type || 'Assistance';
                  soundNotificationService.playWaiterRequestBell();
                  toast(`${reqType} — ${tableLabel}`, { id: reqKey, icon: '🔔', duration: 4500 });
                }
              }
            });
          },
          (err) => {
            console.warn('[useStaffSoundAlerts] WaiterRequests listener warning:', err);
          }
        );
      }
    }

    return () => {
      unsubOrders();
      unsubRequests();
    };
  }, [tenantId, normalizedRole, branchScopeKey]);
};
