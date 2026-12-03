/**
 * Kitchen Service — Enterprise kitchen operations service.
 * Handles recipe validation, chef availability, station management,
 * announcements, shift tracking, batch prediction, and kitchen load.
 */
import {
  collection, doc, getDoc, getDocs, updateDoc, addDoc,
  query, where, orderBy, limit, onSnapshot
} from 'firebase/firestore';
import { db } from '../../config/firebase';
import {
  IChefAvailability, IKitchenAnnouncement, IShiftRecord,
  IStationConfig, IRecipeValidation, IIngredientCheck,
  TChefStatus, IKdsOrder, TOrderStatus, TItemPreparationStatus
} from '../domain/orders/types';

const ACTIVE_STATUSES: TOrderStatus[] = ['NEW', 'PLACED', 'ACCEPTED', 'CHEF_ASSIGNED', 'PREPARING', 'PAUSED', 'READY', 'PICKED_UP', 'SERVED'];

// ── Recipe Validation ────────────────────────────────────────────────────────

async function validateRecipeIngredients(
  tenantId: string,
  orderItems: Array<{ itemId: string; name: string; count: number }>
): Promise<IRecipeValidation[]> {
  const results: IRecipeValidation[] = [];

  for (const orderItem of orderItems) {
    const ingredients: IIngredientCheck[] = [];
    let canPrepare = true;
    let missingCount = 0;
    let lowStockCount = 0;

    // Check if menu item has recipe/ingredients defined
    try {
      const recipeSnap = await getDocs(
        collection(db, 'restaurants', tenantId, 'menu', 'default', 'items', orderItem.itemId, 'ingredients')
      );

      if (!recipeSnap.empty) {
        for (const ingDoc of recipeSnap.docs) {
          const ingData = ingDoc.data();
          const requiredQty = (ingData.quantityPerUnit || 0) * orderItem.count;

          // Look up current stock level
          let availableQty = 0;
          try {
            const stockDoc = await getDoc(doc(db, 'restaurants', tenantId, 'inventory', ingDoc.id));
            if (stockDoc.exists()) {
              availableQty = stockDoc.data().currentStock || 0;
            }
          } catch { /* stock doc may not exist */ }

          let status: 'available' | 'low' | 'out' = 'available';
          if (availableQty <= 0) {
            status = 'out';
            missingCount++;
            canPrepare = false;
          } else if (availableQty < requiredQty * 2) {
            status = 'low';
            lowStockCount++;
          }

          ingredients.push({
            ingredientId: ingDoc.id,
            ingredientName: ingData.name || ingDoc.id,
            requiredQty,
            availableQty,
            unit: ingData.unit || 'units',
            status,
            portionsRemaining: requiredQty > 0 ? Math.floor(availableQty / (requiredQty / orderItem.count)) : 0,
            suggestedPurchase: status === 'out' ? requiredQty * 5 : status === 'low' ? requiredQty * 3 : 0,
          });
        }
      }

      // Check batch availability
      let batchAvailable: number | undefined;
      try {
        const menuDoc = await getDoc(doc(db, 'restaurants', tenantId, 'menu', 'default', 'items', orderItem.itemId));
        if (menuDoc.exists()) {
          const menuData = menuDoc.data();
          if (menuData.preparationMethod === 'batch' || menuData.productionMode === 'Batch Production') {
            batchAvailable = menuData.availableServings ?? 0;
          }
        }
      } catch { /* ignore */ }

      results.push({
        itemId: orderItem.itemId,
        itemName: orderItem.name,
        ingredients,
        canPrepare: ingredients.length === 0 ? true : canPrepare,
        batchAvailable,
        missingCount,
        lowStockCount,
      });
    } catch (err) {
      console.error('[KitchenService] Recipe validation error:', err);
      results.push({
        itemId: orderItem.itemId,
        itemName: orderItem.name,
        ingredients: [],
        canPrepare: true, // Allow if recipe check fails
        missingCount: 0,
        lowStockCount: 0,
      });
    }
  }

  return results;
}

// ── Kitchen Staff Role Utilities ─────────────────────────────────────────────

export const KITCHEN_ELIGIBLE_ROLES = [
  'kitchen',
  'chef',
  'kitchen_staff',
  'cook',
  'head_chef',
  'line_cook',
] as const;

export function isKitchenStaffRole(role?: string | null): boolean {
  if (!role) return false;
  const normalized = role.toLowerCase().trim().replace(/[-\s]/g, '_');
  return (KITCHEN_ELIGIBLE_ROLES as readonly string[]).includes(normalized);
}

export function filterKitchenStaff<T extends { role?: string; status?: string }>(employees: T[]): T[] {
  if (!Array.isArray(employees)) return [];
  return employees.filter(e => (!e.status || e.status === 'active') && isKitchenStaffRole(e.role));
}

// ── Chef Availability ────────────────────────────────────────────────────────

function deriveChefAvailability(
  employees: any[],
  orders: IKdsOrder[]
): IChefAvailability[] {
  const kitchenStaff = filterKitchenStaff(employees);

  const today = new Date();
  today.setHours(0, 0, 0, 0);

  return kitchenStaff.map(chef => {
    const assignedOrders = orders.filter(o => o.assignedChefId === chef.id);
    const activeOrders = assignedOrders.filter(o => ACTIVE_STATUSES.includes(o.status as TOrderStatus));
    const completedToday = assignedOrders.filter(o => {
      if (!['COMPLETED', 'SERVED', 'DELIVERED', 'PAID', 'CLOSED', 'ARCHIVED'].includes(o.status)) return false;
      return new Date(o.createdAt) >= today;
    });

    // Calculate avg cook time from completed orders with timeline
    const prepTimes: number[] = [];
    completedToday.forEach(o => {
      const accepted = (o.timeline || []).find(e => e.type === 'ACCEPTED');
      const ready = (o.timeline || []).find(e => e.type === 'READY');
      if (accepted && ready) {
        const mins = (new Date(ready.timestamp).getTime() - new Date(accepted.timestamp).getTime()) / 60000;
        if (mins > 0 && mins < 120) prepTimes.push(mins);
      }
    });
    const avgCookTime = prepTimes.length > 0
      ? prepTimes.reduce((a, b) => a + b, 0) / prepTimes.length
      : 0;

    // Determine status
    let status: TChefStatus = 'available';
    if (chef.status === 'inactive' || chef.status === 'offline') {
      status = 'offline';
    } else if (activeOrders.length >= 3) {
      status = 'busy';
    } else if (activeOrders.length > 0) {
      status = 'busy';
    }

    return {
      chefId: chef.id,
      chefName: chef.fullName || chef.name || 'Unknown Chef',
      status,
      currentLoad: activeOrders.length,
      ordersAssigned: assignedOrders.filter(o => new Date(o.createdAt) >= today).length,
      ordersCompleted: completedToday.length,
      avgCookTimeMinutes: Math.round(avgCookTime * 10) / 10,
      currentOrderIds: activeOrders.map(o => o.orderId),
    };
  });
}

function suggestBestChef(chefs: IChefAvailability[]): IChefAvailability | null {
  const available = chefs
    .filter(c => c.status === 'available' || c.status === 'busy')
    .sort((a, b) => a.currentLoad - b.currentLoad);
  return available[0] || null;
}

// ── Announcements ────────────────────────────────────────────────────────────

async function createAnnouncement(
  tenantId: string,
  announcement: Omit<IKitchenAnnouncement, 'id'>
): Promise<string> {
  const colRef = collection(db, 'restaurants', tenantId, 'kitchenAnnouncements');
  const docRef = await addDoc(colRef, {
    ...announcement,
    isActive: true,
  });
  return docRef.id;
}

async function dismissAnnouncement(tenantId: string, announcementId: string): Promise<void> {
  const docRef = doc(db, 'restaurants', tenantId, 'kitchenAnnouncements', announcementId);
  await updateDoc(docRef, { isActive: false });
}

function subscribeToAnnouncements(
  tenantId: string,
  callback: (announcements: IKitchenAnnouncement[]) => void
): () => void {
  const colRef = collection(db, 'restaurants', tenantId, 'kitchenAnnouncements');
  const q = query(colRef, where('isActive', '==', true), orderBy('createdAt', 'desc'), limit(20));

  return onSnapshot(q, (snap) => {
    const list: IKitchenAnnouncement[] = [];
    snap.forEach(d => {
      const data = d.data();
      // Auto-expire
      if (data.expiresAt && new Date(data.expiresAt) < new Date()) return;
      list.push({ id: d.id, ...data } as IKitchenAnnouncement);
    });
    callback(list);
  });
}

// ── Shift Management ─────────────────────────────────────────────────────────

async function startShift(tenantId: string, chefId: string, chefName: string): Promise<string> {
  const colRef = collection(db, 'restaurants', tenantId, 'kitchenShifts');
  const docRef = await addDoc(colRef, {
    chefId,
    chefName,
    shiftStart: new Date().toISOString(),
    shiftEnd: null,
    ordersCompleted: 0,
    avgCookTimeMinutes: 0,
    breakTimeMinutes: 0,
    idleTimeMinutes: 0,
    efficiency: 0,
    totalItems: 0,
  });
  return docRef.id;
}

async function endShift(tenantId: string, shiftId: string, stats: Partial<IShiftRecord>): Promise<void> {
  const docRef = doc(db, 'restaurants', tenantId, 'kitchenShifts', shiftId);
  await updateDoc(docRef, {
    shiftEnd: new Date().toISOString(),
    ...stats,
  });
}

function subscribeToActiveShifts(
  tenantId: string,
  callback: (shifts: IShiftRecord[]) => void
): () => void {
  const colRef = collection(db, 'restaurants', tenantId, 'kitchenShifts');
  const q = query(colRef, where('shiftEnd', '==', null), orderBy('shiftStart', 'desc'));
  return onSnapshot(q, (snap) => {
    const list: IShiftRecord[] = [];
    snap.forEach(d => list.push({ id: d.id, ...d.data() } as IShiftRecord));
    callback(list);
  });
}

// ── Station Management ───────────────────────────────────────────────────────

export const DEFAULT_STATIONS: IStationConfig[] = [
  { name: 'Starters', assignedCategories: ['Starters', 'Appetizers', 'Snacks', 'Salads', 'Soup', 'Fries'], assignedChefIds: [], isActive: true, color: '#16a34a' },
  { name: 'Tandoor', assignedCategories: ['Tandoor', 'Tikka', 'Kebabs', 'Breads', 'Naan', 'Roti', 'Grill'], assignedChefIds: [], isActive: true, color: '#f97316' },
  { name: 'Chinese', assignedCategories: ['Chinese', 'Noodles', 'Manchurian', 'Fried Rice', 'Momos'], assignedChefIds: [], isActive: true, color: '#ef4444' },
  { name: 'Main Course', assignedCategories: ['Main Course', 'Curries', 'Biryani', 'Rice', 'Dal', 'Pizza', 'Burgers'], assignedChefIds: [], isActive: true, color: '#eab308' },
  { name: 'Beverages', assignedCategories: ['Beverages', 'Drinks', 'Juice', 'Tea', 'Coffee', 'Chai', 'Soda', 'Shakes'], assignedChefIds: [], isActive: true, color: '#3b82f6' },
  { name: 'Desserts', assignedCategories: ['Desserts', 'Sweets', 'Ice Cream', 'Cakes', 'Jamun', 'Brownie'], assignedChefIds: [], isActive: true, color: '#ec4899' },
];

export function inferCourseForItem(itemName: string, category?: string): string {
  const text = `${itemName} ${category || ''}`.toLowerCase();
  if (/dessert|sweet|ice cream|cake|jamun|brownie|halwa|kheer|pastry|pudding/i.test(text)) return 'Desserts';
  if (/beverage|drink|juice|shake|tea|coffee|chai|soda|mojito|lassi|water|smoothie/i.test(text)) return 'Beverages';
  if (/starter|appetizer|snack|soup|salad|tikka|kebab|roll|crispy|fry|fries|wings|bread|garlic bread|chaat|manchurian/i.test(text)) return 'Starters';
  return 'Main Course';
}

export function inferStationForItem(
  itemName: string,
  categoryOrStations?: string | IStationConfig[],
  maybeStations?: IStationConfig[]
): string {
  let category: string | undefined;
  let stations: IStationConfig[] = DEFAULT_STATIONS;

  if (Array.isArray(categoryOrStations)) {
    stations = categoryOrStations;
  } else {
    category = categoryOrStations;
    if (maybeStations) stations = maybeStations;
  }

  const text = `${itemName || ''} ${category || ''}`.toLowerCase();
  
  if (/tandoor|tikka|kebab|naan|roti|kulcha|paratha/i.test(text)) return 'Tandoor';
  if (/chinese|noodle|fried rice|manchurian|chilli|schezwan|momos|dim sum/i.test(text)) return 'Chinese';
  if (/beverage|drink|juice|shake|tea|coffee|chai|soda|mojito|lassi|smoothie/i.test(text)) return 'Beverages';
  if (/dessert|sweet|ice cream|cake|jamun|brownie|halwa|pastry/i.test(text)) return 'Desserts';
  if (/starter|appetizer|snack|soup|salad|roll|crispy|fry|fries|wings|bread|garlic bread|finger/i.test(text)) return 'Starters';
  
  for (const station of stations) {
    if (station.assignedCategories.some(c => text.includes(c.toLowerCase()))) {
      return station.name;
    }
  }
  return 'Main Course';
}

/**
 * Resolves the preparation status for an individual order item.
 * Strictly maintains item-level independence:
 * Never infers an item is 'PREPARING' just because parent order.status is 'PREPARING'.
 */
export function resolveItemPreparationStatus(
  item: any,
  parentOrderStatus?: string
): TItemPreparationStatus {
  // 1. Explicit status on item
  const raw = (item?.status || item?.prepStatus || '').toUpperCase();
  if (raw === 'READY') return 'READY';
  if (raw === 'PREPARING' || raw === 'COOKING') return 'PREPARING';
  if (raw === 'SERVED' || raw === 'DELIVERED' || raw === 'COMPLETED') return 'SERVED';
  if (raw === 'ON_HOLD' || raw === 'PAUSED') return 'ON_HOLD';
  if (raw === 'CANCELLED') return 'CANCELLED';
  if (raw === 'NOT_STARTED') return 'NOT_STARTED';

  // 2. Explicit timestamps on item
  if (item?.readyAt) return 'READY';
  if (item?.servedAt) return 'SERVED';
  if (item?.pausedAt) return 'ON_HOLD';
  if (item?.preparationStartedAt) return 'PREPARING';

  // 3. Fallback based strictly on final parent order completion (NOT partial/in-flight states)
  const parent = (parentOrderStatus || '').toUpperCase();
  if (parent === 'READY') return 'READY';
  if (['DELIVERED', 'SERVED', 'COMPLETED', 'ARCHIVED'].includes(parent)) return 'SERVED';
  if (parent === 'CANCELLED') return 'CANCELLED';

  // Any other state (NEW, PLACED, ACCEPTED, PREPARING, PARTIALLY_READY) defaults to NOT_STARTED
  return 'NOT_STARTED';
}

/**
 * Generates or retrieves a unique, stable identifier for an individual order item.
 * Ensures isolation even when multiple identical dishes are in the same order.
 */
export function getOrderItemIdentifier(item: any, index: number, orderId?: string): string {
  if (item?.id) return String(item.id);
  if (item?.orderItemId) return String(item.orderItemId);
  if (item?.uid) return String(item.uid);
  const orderPrefix = orderId ? `${orderId}-` : '';
  const itemPrefix = item?.itemId ? `${item.itemId}-` : '';
  return `${orderPrefix}${itemPrefix}item-${index}`;
}

export function calculateDerivedOrderStatus(items: any[], currentStatus: TOrderStatus): TOrderStatus {
  if (!items || items.length === 0) return currentStatus;
  
  const activeItems = items.filter(it => (it.status || '').toUpperCase() !== 'CANCELLED');
  if (activeItems.length === 0) return 'CANCELLED';
  
  const statuses = activeItems.map(it => resolveItemPreparationStatus(it, currentStatus));
  
  const allServed = statuses.every(s => s === 'SERVED');
  if (allServed) return 'SERVED';
  
  const allReady = statuses.every(s => s === 'READY' || s === 'SERVED');
  if (allReady) return 'READY';
  
  const anyReady = statuses.some(s => s === 'READY');
  const anyCooking = statuses.some(s => s === 'PREPARING');
  
  if (anyReady) return 'PARTIALLY_READY';
  if (anyCooking) return 'PREPARING';
  
  return currentStatus === 'NEW' || currentStatus === 'PLACED' ? currentStatus : 'ACCEPTED';
}

// ── Kitchen Load ─────────────────────────────────────────────────────────────

function calculateKitchenLoad(
  activeOrderCount: number,
  maxCapacity: number = 20
): { loadPct: number; label: string; color: string; suggestion: string } {
  const loadPct = Math.min(Math.round((activeOrderCount / maxCapacity) * 100), 100);

  let label: string;
  let color: string;
  let suggestion: string;

  if (loadPct < 40) {
    label = 'Normal';
    color = 'emerald';
    suggestion = 'Kitchen is running smoothly.';
  } else if (loadPct < 60) {
    label = 'Moderate';
    color = 'yellow';
    suggestion = 'Consider preparing batch items in advance.';
  } else if (loadPct < 80) {
    label = 'Busy';
    color = 'orange';
    suggestion = 'Assign additional staff if available.';
  } else if (loadPct < 95) {
    label = 'High Load';
    color = 'red';
    suggestion = 'Consider pausing new dine-in orders.';
  } else {
    label = 'Overloaded';
    color = 'red';
    suggestion = 'Stop accepting new orders temporarily.';
  }

  return { loadPct, label, color, suggestion };
}

// ── Smart Batch Prediction ───────────────────────────────────────────────────

function predictBatchQuantity(
  itemName: string,
  historicalOrders: IKdsOrder[],
  currentHour: number,
  dayOfWeek: number
): { suggestedQty: number; confidence: string; reasoning: string } {
  // Count how many times this item was ordered in past orders
  let totalOrdered = 0;
  let relevantOrders = 0;

  historicalOrders.forEach(order => {
    const orderDate = new Date(order.createdAt);
    const orderHour = orderDate.getHours();
    const orderDay = orderDate.getDay();

    // Weight orders from similar time and day higher
    const isRelevantTime = Math.abs(orderHour - currentHour) <= 2;
    const isRelevantDay = orderDay === dayOfWeek;

    order.items.forEach(item => {
      if (item.name.toLowerCase() === itemName.toLowerCase()) {
        const weight = (isRelevantTime ? 2 : 1) * (isRelevantDay ? 1.5 : 1);
        totalOrdered += item.count * weight;
        relevantOrders++;
      }
    });
  });

  const avgPerPeriod = relevantOrders > 0 ? Math.ceil(totalOrdered / Math.max(relevantOrders / 5, 1)) : 10;
  const suggestedQty = Math.max(Math.ceil(avgPerPeriod * 1.2), 5); // 20% buffer

  let confidence = 'Low';
  let reasoning = 'Not enough historical data. Using default estimate.';

  if (relevantOrders > 50) {
    confidence = 'High';
    reasoning = `Based on ${relevantOrders} historical orders at similar times.`;
  } else if (relevantOrders > 20) {
    confidence = 'Medium';
    reasoning = `Based on ${relevantOrders} historical orders. More data improves accuracy.`;
  }

  return { suggestedQty, confidence, reasoning };
}

// ── Heat Map Data ────────────────────────────────────────────────────────────

function calculateHeatMapData(orders: IKdsOrder[]): {
  hourlyData: Array<{ hour: number; count: number; avgPrepTime: number }>;
  dailyData: Array<{ day: number; dayName: string; count: number }>;
  peakHour: number;
  slowHour: number;
  busiestDay: string;
  avgOrdersPerHour: number;
} {
  const hourCounts: Record<number, { count: number; prepTimes: number[] }> = {};
  const dayCounts: Record<number, number> = {};
  const dayNames = ['Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];

  // Initialize
  for (let h = 0; h < 24; h++) hourCounts[h] = { count: 0, prepTimes: [] };
  for (let d = 0; d < 7; d++) dayCounts[d] = 0;

  orders.forEach(order => {
    const date = new Date(order.createdAt);
    const hour = date.getHours();
    const day = date.getDay();

    hourCounts[hour].count++;
    dayCounts[day]++;

    // Prep time calculation
    const accepted = (order.timeline || []).find(e => e.type === 'ACCEPTED');
    const ready = (order.timeline || []).find(e => e.type === 'READY');
    if (accepted && ready) {
      const mins = (new Date(ready.timestamp).getTime() - new Date(accepted.timestamp).getTime()) / 60000;
      if (mins > 0 && mins < 120) hourCounts[hour].prepTimes.push(mins);
    }
  });

  const hourlyData = Object.entries(hourCounts).map(([h, data]) => ({
    hour: Number(h),
    count: data.count,
    avgPrepTime: data.prepTimes.length > 0
      ? Math.round(data.prepTimes.reduce((a, b) => a + b, 0) / data.prepTimes.length * 10) / 10
      : 0,
  }));

  const dailyData = Object.entries(dayCounts).map(([d, count]) => ({
    day: Number(d),
    dayName: dayNames[Number(d)],
    count,
  }));

  const totalOrders = orders.length;
  const operatingHours = hourlyData.filter(h => h.count > 0).length || 1;

  const peakHour = hourlyData.reduce((max, h) => h.count > max.count ? h : max, hourlyData[0]).hour;
  const slowHour = hourlyData.filter(h => h.count > 0).reduce((min, h) => h.count < min.count ? h : min, hourlyData[peakHour]).hour;
  const busiestDay = dailyData.reduce((max, d) => d.count > max.count ? d : max, dailyData[0]).dayName;

  return {
    hourlyData,
    dailyData,
    peakHour,
    slowHour,
    busiestDay,
    avgOrdersPerHour: Math.round(totalOrders / operatingHours * 10) / 10,
  };
}

// ── Authoritative Atomic Status API Services ──────────────────────────────────

/**
 * Authoritative single-item status update.
 * In browser, calls PATCH /api/orders/[id]/items/[itemId]/status with Firebase ID token.
 * If offline or network error, falls back to an atomic client Firestore transaction.
 */
export async function updateOrderItemStatusApi(
  tenantId: string,
  orderId: string,
  orderItemId: string,
  targetStatus: TItemPreparationStatus,
  options?: {
    ifMatchStatus?: string;
    targetDocId?: string;
    station?: string;
  }
): Promise<{ success: boolean; data?: any; error?: string }> {
  if (typeof window !== 'undefined' && typeof fetch !== 'undefined') {
    try {
      const { auth } = await import('../firebase/config');
      const token = await auth.currentUser?.getIdToken();
      const headers: Record<string, string> = { 'Content-Type': 'application/json' };
      if (token) {
        headers['Authorization'] = `Bearer ${token}`;
      }
      const res = await fetch(`/api/orders/${encodeURIComponent(orderId)}/items/${encodeURIComponent(orderItemId)}/status`, {
        method: 'PATCH',
        headers,
        body: JSON.stringify({
          tenantId,
          status: targetStatus,
          ifMatchStatus: options?.ifMatchStatus,
          station: options?.station,
        }),
      });
      if (res.ok) {
        const data = await res.json();
        return { success: true, data };
      }
      const errData = await res.json().catch(() => ({}));
      if (res.status === 409 || res.status === 400 || res.status === 403) {
        return { success: false, error: errData.error || `Request failed with status ${res.status}` };
      }
      throw new Error(errData.error || `Server status update failed with status ${res.status}`);
    } catch (err: any) {
      if (err.message && !err.message.includes('Failed to fetch') && !err.message.includes('NetworkError') && !err.message.includes('Load failed')) {
        return { success: false, error: err.message };
      }
      console.warn('[kitchenService] /api/orders/.../status network unreachable, attempting client transaction fallback:', err);
    }
  }

  // Client Firestore Transaction fallback (ensures atomic update without full array overwrite)
  try {
    const { db, auth } = await import('../firebase/config');
    const { runTransaction, doc: fsDoc } = await import('firebase/firestore');
    const docId = options?.targetDocId || orderId;
    const orderRef = fsDoc(db, 'restaurants', tenantId, 'orders', docId);

    const txResult = await runTransaction(db, async (tx) => {
      const snap = await tx.get(orderRef);
      if (!snap.exists()) {
        throw new Error(`Order ${orderId} does not exist`);
      }
      const orderData = snap.data();
      const items = Array.isArray(orderData.items) ? [...orderData.items] : [];

      const itemIdx = items.findIndex((it, idx) => {
        const iId = getOrderItemIdentifier(it, idx, orderId);
        return iId === orderItemId || String(it.orderItemId) === orderItemId || String(it.itemId) === orderItemId || String(idx) === orderItemId;
      });

      if (itemIdx === -1) {
        throw new Error(`Item ${orderItemId} not found in order ${orderId}`);
      }

      const currentItem = items[itemIdx];
      const currentItemStatus = resolveItemPreparationStatus(currentItem, orderData.status);

      if (options?.ifMatchStatus && currentItemStatus !== options.ifMatchStatus) {
        throw new Error(`Item status conflict: Expected ${options.ifMatchStatus}, but found ${currentItemStatus}`);
      }

      const nowIso = new Date().toISOString();
      const updatedItem = {
        ...currentItem,
        status: targetStatus,
        prepStatus: targetStatus,
        updatedAt: nowIso,
      };

      if (targetStatus === 'PREPARING') {
        updatedItem.preparationStartedAt = nowIso;
      } else if (targetStatus === 'READY') {
        updatedItem.readyAt = nowIso;
      } else if (targetStatus === 'SERVED') {
        updatedItem.servedAt = nowIso;
        updatedItem.servedBy = auth.currentUser?.displayName || 'Staff';
        updatedItem.servedByUid = auth.currentUser?.uid || '';
      }

      items[itemIdx] = updatedItem;

      const newOrderStatus = calculateDerivedOrderStatus(items, orderData.status);
      const newVersion = (Number(orderData.orderVersion) || 1) + 1;

      tx.update(orderRef, {
        items,
        status: newOrderStatus,
        orderVersion: newVersion,
        updatedAt: nowIso,
      });

      return {
        orderId,
        orderItemId,
        status: targetStatus,
        derivedOrderStatus: newOrderStatus,
        orderVersion: newVersion,
      };
    });

    return { success: true, data: txResult };
  } catch (txErr: any) {
    console.error('[kitchenService] Transaction fallback failed:', txErr);
    return { success: false, error: txErr.message || 'Transaction failed' };
  }
}

/**
 * Authoritative bulk-item status update.
 * Calls PATCH /api/orders/[id]/items/bulk-status with Firebase ID token.
 * Fallback to atomic client transaction.
 */
export async function updateBulkItemStatusApi(
  tenantId: string,
  orderId: string,
  targetStatus: TItemPreparationStatus,
  options?: {
    orderItemIds?: string[];
    station?: string;
    targetDocId?: string;
  }
): Promise<{ success: boolean; data?: any; error?: string }> {
  if (typeof window !== 'undefined' && typeof fetch !== 'undefined') {
    try {
      const { auth } = await import('../firebase/config');
      const token = await auth.currentUser?.getIdToken();
      const headers: Record<string, string> = { 'Content-Type': 'application/json' };
      if (token) {
        headers['Authorization'] = `Bearer ${token}`;
      }
      const res = await fetch(`/api/orders/${encodeURIComponent(orderId)}/items/bulk-status`, {
        method: 'PATCH',
        headers,
        body: JSON.stringify({
          tenantId,
          status: targetStatus,
          orderItemIds: options?.orderItemIds,
          station: options?.station,
        }),
      });
      if (res.ok) {
        const data = await res.json();
        return { success: true, data };
      }
      const errData = await res.json().catch(() => ({}));
      if (res.status === 400 || res.status === 403 || res.status === 409) {
        return { success: false, error: errData.error || `Request failed with status ${res.status}` };
      }
      throw new Error(errData.error || `Server bulk status update failed with status ${res.status}`);
    } catch (err: any) {
      if (err.message && !err.message.includes('Failed to fetch') && !err.message.includes('NetworkError') && !err.message.includes('Load failed')) {
        return { success: false, error: err.message };
      }
      console.warn('[kitchenService] /api/orders/.../bulk-status network unreachable, attempting client transaction fallback:', err);
    }
  }

  // Client Firestore Transaction fallback
  try {
    const { db, auth } = await import('../firebase/config');
    const { runTransaction, doc: fsDoc } = await import('firebase/firestore');
    const docId = options?.targetDocId || orderId;
    const orderRef = fsDoc(db, 'restaurants', tenantId, 'orders', docId);

    const txResult = await runTransaction(db, async (tx) => {
      const snap = await tx.get(orderRef);
      if (!snap.exists()) {
        throw new Error(`Order ${orderId} does not exist`);
      }
      const orderData = snap.data();
      const items = Array.isArray(orderData.items) ? [...orderData.items] : [];
      const targetIdsSet = options?.orderItemIds ? new Set(options.orderItemIds.map(String)) : null;
      const targetStation = options?.station;
      const nowIso = new Date().toISOString();
      let updatedCount = 0;

      const updatedItems = items.map((it, idx) => {
        const iId = getOrderItemIdentifier(it, idx, orderId);
        const matchesId = !targetIdsSet || targetIdsSet.has(iId) || targetIdsSet.has(String(it.orderItemId)) || targetIdsSet.has(String(it.itemId)) || targetIdsSet.has(String(idx));
        const matchesStation = !targetStation || (it.station || '').toUpperCase() === targetStation.toUpperCase();

        if (matchesId && matchesStation) {
          updatedCount++;
          const updated = {
            ...it,
            status: targetStatus,
            prepStatus: targetStatus,
            updatedAt: nowIso,
          };
          if (targetStatus === 'PREPARING') updated.preparationStartedAt = nowIso;
          else if (targetStatus === 'READY') updated.readyAt = nowIso;
          else if (targetStatus === 'SERVED') {
            updated.servedAt = nowIso;
            updated.servedBy = auth.currentUser?.displayName || 'Staff';
          }
          return updated;
        }
        return it;
      });

      const newOrderStatus = calculateDerivedOrderStatus(updatedItems, orderData.status);
      const newVersion = (Number(orderData.orderVersion) || 1) + 1;

      tx.update(orderRef, {
        items: updatedItems,
        status: newOrderStatus,
        orderVersion: newVersion,
        updatedAt: nowIso,
      });

      return {
        orderId,
        updatedCount,
        status: targetStatus,
        derivedOrderStatus: newOrderStatus,
        orderVersion: newVersion,
      };
    });

    return { success: true, data: txResult };
  } catch (txErr: any) {
    console.error('[kitchenService] Bulk transaction fallback failed:', txErr);
    return { success: false, error: txErr.message || 'Bulk transaction failed' };
  }
}

// ── Export ────────────────────────────────────────────────────────────────────

export const kitchenService = {
  // Authoritative Atomic Status Updates
  updateOrderItemStatusApi,
  updateBulkItemStatusApi,

  // Role & Eligibility
  isKitchenStaffRole,
  filterKitchenStaff,
  KITCHEN_ELIGIBLE_ROLES,

  // Recipe Validation
  validateRecipeIngredients,

  // Chef Availability
  deriveChefAvailability,
  suggestBestChef,

  // Announcements
  createAnnouncement,
  dismissAnnouncement,
  subscribeToAnnouncements,

  // Shift Management
  startShift,
  endShift,
  subscribeToActiveShifts,

  // Stations
  DEFAULT_STATIONS,
  inferStationForItem,
  inferCourseForItem,
  calculateDerivedOrderStatus,
  resolveItemPreparationStatus,
  getOrderItemIdentifier,

  // Kitchen Load
  calculateKitchenLoad,

  // Batch Prediction
  predictBatchQuantity,

  // Heat Map
  calculateHeatMapData,
};
