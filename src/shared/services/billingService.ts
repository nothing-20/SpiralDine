import { 
  collection, 
  doc, 
  addDoc, 
  setDoc,
  getDoc,
  updateDoc, 
  query, 
  orderBy, 
  getDocs,
  onSnapshot,
  where,
  limit,
  Unsubscribe
} from 'firebase/firestore';
import { db, auth } from '../firebase/config';
import { IOrder, IBill, IShiftReport, IPaymentBreakdown, TPaymentStatus, ICoverSplit, TSplitType } from '../domain/index';
import { logEvent } from './eventEngine';
import { tableService } from './tableService';

async function persistBillSplitWithFallback(
  tenantId: string,
  billIdOrOrderId: string,
  splitType: TSplitType | 'CLEAR',
  payload: Record<string, any>,
  splits?: ICoverSplit[]
): Promise<Partial<IBill>> {
  const billId = billingService.getCanonicalBillId(billIdOrOrderId);
  const orderId = billId.replace(/^BILL-/i, '');
  const billRef = doc(db, 'restaurants', tenantId, 'bills', billId);
  try {
    await updateDoc(billRef, payload);
    return payload;
  } catch (err: any) {
    const code = String(err?.code || '').toLowerCase();
    const msg = String(err?.message || '').toLowerCase();
    const shouldFallbackToServer =
      code.includes('permission-denied') ||
      code.includes('not-found') ||
      msg.includes('permission') ||
      msg.includes('not found') ||
      msg.includes('no document to update');
    if (!shouldFallbackToServer || typeof window === 'undefined' || typeof fetch === 'undefined') {
      throw err;
    }
    const idToken = await auth.currentUser?.getIdToken().catch(() => null);
    if (!idToken) throw err;
    const resp = await fetch('/api/payments/create-order?action=split-bill', {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${idToken}`
      },
      body: JSON.stringify({
        action: 'split-bill',
        tenantId,
        orderId,
        billId,
        splitType,
        ...(splits ? { splits } : {})
      })
    });
    const json = await resp.json().catch(() => ({}));
    if (!resp.ok || !json?.success) {
      const apiErr: any = new Error(json?.error || err?.message || 'Split failed');
      apiErr.code = resp.status === 403 ? 'permission-denied' : err?.code;
      throw apiErr;
    }
    return {
      isSplit: json.isSplit ?? payload.isSplit,
      splitType: json.splitType ?? payload.splitType,
      splits: json.splits ?? payload.splits,
      remainingAmountCents: json.remainingAmountCents ?? payload.remainingAmountCents,
      updatedAt: json.updatedAt ?? payload.updatedAt
    };
  }
}

export interface ISettlePaymentParams {
  method: 'cash' | 'upi' | 'card' | 'wallet' | 'mixed';
  breakdown?: IPaymentBreakdown;
  transactionRef?: string;
  notes?: string;
  coverId?: string;
  amountCents?: number;
  actor?: {
    uid: string;
    displayName?: string;
    email?: string;
    role?: string;
  };
  processedBy?: string;
  processedByName?: string;
  processedByRole?: 'customer' | 'waiter' | 'owner' | 'cashier';
  invoiceNumber?: string;
  roundOff?: number;
  tip?: number;
  requestId?: string;
}

export interface IUpiUriParams {
  vpa: string;
  payeeName: string;
  amountInCents: number;
  billId: string;
  orderId: string;
  tableNumber?: string;
  currency?: string;
}

export const billingService = {
  /**
   * Retrieves orders for a tenant.
   */
  getOrders: async (tenantId: string): Promise<IOrder[]> => {
    const colRef = collection(db, 'restaurants', tenantId, 'orders');
    const snap = await getDocs(colRef);
    return snap.docs.map(d => ({ id: d.id, orderId: d.id, ...(d.data() as any) } as IOrder));
  },

  /**
   * Shift report operations
   */
  getShifts: async (tenantId: string): Promise<IShiftReport[]> => {
    const colRef = collection(db, 'restaurants', tenantId, 'shifts');
    const snap = await getDocs(query(colRef, orderBy('openedAt', 'desc')));
    return snap.docs.map(d => ({ id: d.id, ...(d.data() as any) } as IShiftReport));
  },

  openShift: async (tenantId: string, shiftData: Omit<IShiftReport, 'id'>) => {
    const colRef = collection(db, 'restaurants', tenantId, 'shifts');
    return addDoc(colRef, shiftData);
  },

  updateShift: async (tenantId: string, shiftId: string, shiftData: Partial<IShiftReport>) => {
    const docRef = doc(db, 'restaurants', tenantId, 'shifts', shiftId);
    return updateDoc(docRef, shiftData);
  },

  /**
   * Deterministic Canonical Bill ID for an order
   */
  getCanonicalBillId: (orderId: string): string => {
    const cleanId = orderId.trim().toUpperCase();
    return cleanId.startsWith('BILL-') ? cleanId : `BILL-${cleanId}`;
  },

  /**
   * Synchronously consolidates an ordered list of round submissions into a single cumulative visit order.
   */
  consolidateOrderList: (ordersList: IOrder[], primaryOrder: IOrder): IOrder => {
    if (!Array.isArray(ordersList) || ordersList.length <= 1) {
      return ordersList?.[0] || primaryOrder;
    }

    const sorted = [...ordersList].sort(
      (a, b) => new Date(a.createdAt || 0).getTime() - new Date(b.createdAt || 0).getTime()
    );

    const combinedItems: any[] = [];
    let totalSubtotal = 0;
    let totalDiscount = 0;
    let totalTax = 0;
    let totalServiceCharge = 0;
    let totalTip = 0;
    let totalStoredGrand = 0;

    sorted.forEach((so) => {
      if (Array.isArray(so.items)) {
        so.items.forEach((itm: any) => {
          const count = Number(itm.count || itm.quantity || 1);
          const price = Number(itm.pricePerUnit ?? itm.price ?? 0);
          const notes = String(itm.notes || '');
          const existingIdx = combinedItems.findIndex(
            (m) =>
              ((m.itemId && itm.itemId && m.itemId === itm.itemId) || (!m.itemId && m.name === itm.name)) &&
              Number(m.pricePerUnit ?? m.price ?? 0) === price &&
              String(m.notes || '') === notes
          );
          if (existingIdx >= 0) {
            const prevCount = Number(combinedItems[existingIdx].count || combinedItems[existingIdx].quantity || 1);
            combinedItems[existingIdx] = {
              ...combinedItems[existingIdx],
              count: prevCount + count,
              quantity: prevCount + count,
            };
          } else {
            combinedItems.push({ ...itm, count, quantity: count });
          }
        });
      }
      totalSubtotal += Number(so.subtotal || 0);
      totalDiscount += Number(so.discount || 0);
      totalTax += Number(so.tax || 0);
      totalServiceCharge += Number(so.serviceCharge || 0);
      totalTip += Number((so as any).tip || 0);
      totalStoredGrand += Number(so.total ?? (so as any).totalAmount ?? 0);
    });

    const rootOrder = sorted[0] || primaryOrder;
    const taxRate = (rootOrder as any).taxPercent
      ? ((rootOrder as any).taxPercent / 100)
      : (rootOrder.subtotal && rootOrder.tax ? (Number(rootOrder.tax) / Number(rootOrder.subtotal)) : 0.08);
    const scRate = (rootOrder as any).serviceChargePercent
      ? ((rootOrder as any).serviceChargePercent / 100)
      : (rootOrder.subtotal && rootOrder.serviceCharge ? (Number(rootOrder.serviceCharge) / Number(rootOrder.subtotal)) : 0.05);

    const taxableAmount = Math.max(0, totalSubtotal - totalDiscount);
    const finalTax = totalStoredGrand > 0 ? totalTax : Math.round(taxableAmount * taxRate);
    const finalServiceCharge = totalStoredGrand > 0 ? totalServiceCharge : Math.round(taxableAmount * scRate);
    const finalTotal = totalStoredGrand > 0
      ? totalStoredGrand
      : taxableAmount + finalTax + finalServiceCharge + totalTip;

    const latestOrder = sorted[sorted.length - 1] || rootOrder;
    const rootPrimaryId =
      ((rootOrder as any).primaryOrderId && (rootOrder as any).primaryOrderId !== rootOrder.orderId
        ? (rootOrder as any).primaryOrderId
        : rootOrder.orderId) || primaryOrder.orderId;

    return {
      ...rootOrder,
      id: rootPrimaryId,
      orderId: rootPrimaryId,
      completedAt: (latestOrder as any).completedAt || latestOrder.updatedAt || (rootOrder as any).completedAt,
      updatedAt: latestOrder.updatedAt || rootOrder.updatedAt,
      items: combinedItems,
      subtotal: totalSubtotal,
      discount: totalDiscount,
      tax: finalTax,
      serviceCharge: finalServiceCharge,
      tip: totalTip,
      total: finalTotal,
      roundOff: 0
    } as IOrder;
  },

  /**
   * Consolidates billable items across multiple active orders for a running dining session or table.
   * Guarantees that each submitted item appears exactly once, avoiding duplicate billing.
   * Strictly scopes by valid active sessionId or primaryOrderId and prevents cross-table merging.
   */
  getConsolidatedSessionOrder: async (
    tenantId: string,
    primaryOrder: IOrder,
    options?: { includePaid?: boolean }
  ): Promise<IOrder> => {
    if (!tenantId || !primaryOrder) return primaryOrder;
    
    try {
      const ordersCol = collection(db, 'restaurants', tenantId, 'orders');
      const sessionId = (primaryOrder as any).sessionId;
      const primaryOrderId = (primaryOrder as any).primaryOrderId || primaryOrder.orderId;
      const customerId = (primaryOrder as any).customerId;
      const includePaid =
        options?.includePaid ??
        ((primaryOrder.paymentStatus || '').toLowerCase() === 'paid');
      const normTable = (val: any) =>
        String(val || '').replace(/^(tbl-|table\s*#?|#)/i, '').trim().toLowerCase();
      const cleanTableNum = normTable(primaryOrder.tableNumber || primaryOrder.tableId);

      // Only consolidate if an unambiguous session or primaryOrderId identity exists
      const isValidSession = Boolean(sessionId && sessionId !== 'GUEST-SESSION' && String(sessionId).startsWith('SES-'));
      const hasPrimaryLink = Boolean((primaryOrder as any).primaryOrderId || (primaryOrder as any).isAdditionalOrder);

      if (!isValidSession && !hasPrimaryLink) {
        // Safe fallback: do NOT blindly combine based solely on tableNumber
        return primaryOrder;
      }

      let activeSessionOrders: IOrder[] = [];

      const shouldIncludeOrder = (o: IOrder) => {
        const st = (o.status || '').toUpperCase();
        return st !== 'CANCELLED' && st !== 'ARCHIVED' && (includePaid || (o.paymentStatus || '').toLowerCase() !== 'paid');
      };

      if (isValidSession) {
        // Query strictly by sessionId (include customerId constraint when present so Firestore rules permit customer reads)
        const sessionConstraints: any[] = [where('sessionId', '==', sessionId)];
        if (customerId && customerId !== 'guest-uid') {
          sessionConstraints.unshift(where('customerId', '==', customerId));
        }
        const qSession = query(ordersCol, ...sessionConstraints);
        const snapSession = await getDocs(qSession);
        
        snapSession.forEach(d => {
          const o = { orderId: d.id, ...d.data() } as IOrder;
          // Double verify table matches to guarantee strict table isolation
          const oTable = normTable(o.tableNumber || o.tableId);
          if (shouldIncludeOrder(o) && (!cleanTableNum || !oTable || oTable === cleanTableNum)) {
            activeSessionOrders.push(o);
          }
        });
      }

      // If no session orders found or not valid session, try primaryOrderId linkage
      if (activeSessionOrders.length <= 1 && primaryOrderId) {
        const primaryConstraints: any[] = [where('primaryOrderId', '==', primaryOrderId)];
        if (customerId && customerId !== 'guest-uid') {
          primaryConstraints.unshift(where('customerId', '==', customerId));
        }
        const qPrimary = query(ordersCol, ...primaryConstraints);
        const snapPrimary = await getDocs(qPrimary);
        
        const linkedMap: Record<string, IOrder> = {};
        activeSessionOrders.forEach(o => { linkedMap[o.orderId] = o; });

        snapPrimary.forEach(d => {
          const o = { orderId: d.id, ...d.data() } as IOrder;
          if (shouldIncludeOrder(o)) {
            linkedMap[o.orderId] = o;
          }
        });

        // Also fetch the root primary order if not in map
        if (!linkedMap[primaryOrderId]) {
          const primaryDocSnap = await getDoc(doc(db, 'restaurants', tenantId, 'orders', primaryOrderId));
          if (primaryDocSnap.exists()) {
            const po = { orderId: primaryDocSnap.id, ...primaryDocSnap.data() } as IOrder;
            if (shouldIncludeOrder(po)) {
              linkedMap[primaryOrderId] = po;
            }
          }
        }

        activeSessionOrders = Object.values(linkedMap);
      }

      if (activeSessionOrders.length <= 1) {
        return primaryOrder;
      }

      return billingService.consolidateOrderList(activeSessionOrders, primaryOrder);
    } catch (err) {
      console.warn('[billingService] Session consolidation fallback to primary order:', err);
      return primaryOrder;
    }
  },

  /**
   * Get or create a single, canonical, authoritative bill for an order.
   * Completely idempotent: calling multiple times returns the existing bill.
   */
  getOrCreateCanonicalBill: async (
    tenantId: string,
    order: IOrder,
    actor?: { uid?: string; displayName?: string; email?: string; role?: string }
  ): Promise<IBill> => {
    if (!tenantId || !order?.orderId) {
      throw new Error('Tenant ID and Order ID are required to resolve a canonical bill.');
    }

    // Determine the authoritative order ID: supplementary orders point to the primary order's canonical bill
    const authoritativeOrderId = (order as any).primaryOrderId || order.orderId;

    // Consolidate billable items across multiple active ordering rounds if applicable
    let effectiveOrder = order;
    try {
      if ((order as any).sessionId || (order as any).primaryOrderId || (order as any).isAdditionalOrder || ((order as any).orderSequence && (order as any).orderSequence > 1)) {
        effectiveOrder = await billingService.getConsolidatedSessionOrder(tenantId, order);
      }
    } catch (_) {}

    const billId = billingService.getCanonicalBillId(authoritativeOrderId);
    const billRef = doc(db, 'restaurants', tenantId, 'bills', billId);

    // 1. Check if canonical bill already exists (idempotency check)
    const existingSnap = await getDoc(billRef);
    if (existingSnap.exists()) {
      const existingData = existingSnap.data() as IBill;

      // If already paid, the bill is authoritative, permanently finalized and immutable
      if (existingData.paymentStatus === 'paid') {
        return { id: existingSnap.id, billId: existingSnap.id, ...existingData };
      }

      // If pending payment, synchronize with latest order items & totals
      // This guarantees that any newly added order items are never excluded from the bill
      let currentSubtotal = Number(effectiveOrder.subtotal || 0);
      if (currentSubtotal === 0 && effectiveOrder.items?.length) {
        currentSubtotal = effectiveOrder.items.reduce((acc, it) => acc + (Number(it.price || it.pricePerUnit || 0) * Number(it.count || 1)), 0);
      }
      const currentDiscount = Number(effectiveOrder.discount || 0);
      const currentTax = Number(effectiveOrder.tax || 0);
      const currentServiceCharge = Number(effectiveOrder.serviceCharge || 0);
      const currentTip = Number((effectiveOrder as any).tip || 0);
      const currentRoundOff = Number(effectiveOrder.roundOff || 0);
      let currentTotal = Number(effectiveOrder.total ?? (effectiveOrder as any).totalAmount ?? 0);
      if (currentTotal === 0 && currentSubtotal > 0) {
        currentTotal = currentSubtotal - currentDiscount + currentTax + currentServiceCharge + currentTip + currentRoundOff;
      }

      const hasChanged = 
        existingData.total !== currentTotal || 
        existingData.subtotal !== currentSubtotal ||
        (existingData.items?.length || 0) !== (effectiveOrder.items?.length || 0) ||
        (effectiveOrder.status && effectiveOrder.status !== existingData.orderStatus);

      if (hasChanged) {
        const syncedBill: Partial<IBill> = {
          items: effectiveOrder.items || [],
          subtotal: currentSubtotal,
          discount: currentDiscount,
          tax: currentTax,
          serviceCharge: currentServiceCharge,
          tip: currentTip,
          roundOff: currentRoundOff,
          total: currentTotal,
          orderStatus: effectiveOrder.status === 'COMPLETED' ? 'COMPLETED' : 'DINING_COMPLETED',
          customerName: effectiveOrder.customerName || existingData.customerName,
          customerPhone: (effectiveOrder as any).customerPhone || effectiveOrder.phone || existingData.customerPhone
        };
        await updateDoc(billRef, syncedBill);
        return { id: existingSnap.id, billId: existingSnap.id, ...existingData, ...syncedBill };
      }

      return { id: existingSnap.id, billId: existingSnap.id, ...existingData };
    }

    // 2. Generate a structured invoice number based on current date & order sequence
    const dateStr = new Date().toISOString().slice(0, 10).replace(/-/g, '');
    const seq = Math.floor(1000 + Math.random() * 9000);
    const invoiceNumber = order.invoiceNumber || `INV-${dateStr}-${seq}`;

    // Extract financials from the effective order (authoritative source of truth)
    let subtotal = Number(effectiveOrder.subtotal || 0);
    if (subtotal === 0 && effectiveOrder.items?.length) {
      subtotal = effectiveOrder.items.reduce((acc, it) => acc + (Number(it.price || it.pricePerUnit || 0) * Number(it.count || 1)), 0);
    }
    const discount = Number(effectiveOrder.discount || 0);
    const tax = Number(effectiveOrder.tax || 0);
    const serviceCharge = Number(effectiveOrder.serviceCharge || 0);
    const tip = Number((effectiveOrder as any).tip || 0);
    const roundOff = Number(effectiveOrder.roundOff || 0);
    let total = Number(effectiveOrder.total ?? (effectiveOrder as any).totalAmount ?? 0);
    if (total === 0 && subtotal > 0) {
      total = subtotal - discount + tax + serviceCharge + tip + roundOff;
    }

    const initialPaymentMethods: IPaymentBreakdown = effectiveOrder.paymentMethods || {
      cash: 0,
      upi: 0,
      card: 0,
      wallet: 0
    };

    const isAlreadyPaid = (order.paymentStatus || '').toLowerCase() === 'paid';
    const initialStatus: TPaymentStatus = isAlreadyPaid ? 'paid' : 'pending';

    const cleanTableNumber = String(order.tableNumber || (order.tableId ? String(order.tableId).replace(/^TBL-/i, '') : 'Walk-in'));

    let resolvedRestaurantName = (order as any).restaurantName || (actor as any)?.restaurantName || (actor as any)?.name || '';
    if (!resolvedRestaurantName) {
      try {
        const restDoc = await getDoc(doc(db, 'restaurants', tenantId));
        if (restDoc.exists()) {
          resolvedRestaurantName = restDoc.data()?.name || restDoc.data()?.restaurantName || '';
        }
      } catch (_) {}
    }

    const canonicalBill: IBill = {
      id: billId,
      billId,
      orderId: authoritativeOrderId,
      tenantId,
      branchId: order.branchId || 'main',
      tableId: order.tableId || (cleanTableNumber !== 'Walk-in' ? `TBL-${cleanTableNumber}` : ''),
      tableNumber: cleanTableNumber,
      customerId: (order as any).customerId || '',
      customerName: order.customerName || 'Guest Diner',
      customerPhone: (order as any).customerPhone || order.phone || '',
      restaurantName: resolvedRestaurantName,
      waiterName: order.waiterName || '',
      waiterId: order.waiterId || '',
      invoiceNumber,
      items: effectiveOrder.items || [],
      subtotal,
      discount,
      discountType: order.discountType || 'percentage',
      discountPercent: order.discountPercent || 0,
      discountLabel: order.discountLabel || '',
      tax,
      taxPercent: (order as any).taxPercent || 8,
      serviceCharge,
      serviceChargePercent: (order as any).serviceChargePercent || 5,
      tip,
      roundOff,
      total,
      currency: (order as any).currency || 'INR',
      orderStatus: order.status === 'COMPLETED' ? 'COMPLETED' : 'DINING_COMPLETED',
      paymentStatus: initialStatus,
      paymentMethods: initialPaymentMethods,
      processedBy: actor?.uid || '',
      processedByName: actor?.displayName || actor?.email || 'System Auto-Bill',
      createdAt: new Date().toISOString(),
      ...(isAlreadyPaid && order.paidAt ? { paidAt: order.paidAt } : {})
    };

    // Save canonical bill to Firestore
    await setDoc(billRef, canonicalBill, { merge: true });

    // Sync order reference
    try {
      const orderRef = doc(db, 'restaurants', tenantId, 'orders', authoritativeOrderId);
      const updatePayload: Record<string, any> = {
        billId,
        invoiceNumber,
        canonicalBillId: billId,
        billGeneratedAt: canonicalBill.createdAt,
        updatedAt: new Date().toISOString()
      };

      // Transition order status to DINING_COMPLETED if currently SERVED / DELIVERED / DINING
      const curStatus = (order.status || '').toUpperCase();
      if (curStatus === 'SERVED' || curStatus === 'DELIVERED' || curStatus === 'DINING') {
        updatePayload.status = 'DINING_COMPLETED';
      }

      await updateDoc(orderRef, updatePayload);

      // If invoked from a supplementary order, also link the supplementary order record
      if (order.orderId !== authoritativeOrderId) {
        try {
          const suppOrderRef = doc(db, 'restaurants', tenantId, 'orders', order.orderId);
          await updateDoc(suppOrderRef, updatePayload);
        } catch (_) {}
      }
    } catch (orderUpdateErr) {
      console.warn('[billingService] Non-blocking order link warning:', orderUpdateErr);
    }

    // Log operational audit event
    logEvent(tenantId, {
      eventType: 'Bill Generated',
      eventCategory: 'Billing',
      performedBy: actor?.displayName || actor?.email || 'System',
      performedByRole: (actor?.role as any) || 'system',
      orderId: authoritativeOrderId,
      tableNumber: cleanTableNumber,
      title: 'Canonical Bill Generated',
      description: `Authoritative Bill ${billId} generated for Table ${cleanTableNumber}. Total: ${total / 100}`
    });

    return canonicalBill;
  },

  /**
   * Fetch a canonical bill by billId or orderId
   */
  getCanonicalBill: async (tenantId: string, billIdOrOrderId: string): Promise<IBill | null> => {
    if (!tenantId || !billIdOrOrderId) return null;
    const billId = billingService.getCanonicalBillId(billIdOrOrderId);
    const snap = await getDoc(doc(db, 'restaurants', tenantId, 'bills', billId));
    if (snap.exists()) {
      return { id: snap.id, billId: snap.id, ...snap.data() } as IBill;
    }
    return null;
  },

  /**
   * Subscribe to real-time changes on a specific canonical bill
   */
  subscribeToCanonicalBill: (
    tenantId: string,
    billIdOrOrderId: string,
    callback: (bill: IBill | null) => void,
    onError?: (err: any) => void
  ): Unsubscribe => {
    if (!tenantId || !billIdOrOrderId) {
      callback(null);
      return () => {};
    }
    const billId = billingService.getCanonicalBillId(billIdOrOrderId);
    const billRef = doc(db, 'restaurants', tenantId, 'bills', billId);

    return onSnapshot(billRef, (snap) => {
      if (snap.exists()) {
        callback({ id: snap.id, billId: snap.id, ...snap.data() } as IBill);
      } else {
        callback(null);
      }
    }, (err) => {
      console.warn('[billingService] Bill subscription error:', err);
      if (onError) onError(err);
      callback(null);
    });
  },

  /**
   * Subscribe to all bills for a tenant with real-time updates
   */
  subscribeToTenantBills: (
    tenantId: string,
    callback: (bills: IBill[]) => void,
    onError?: (err: any) => void
  ): Unsubscribe => {
    if (!tenantId) {
      callback([]);
      return () => {};
    }
    const billsCol = collection(db, 'restaurants', tenantId, 'bills');

    return onSnapshot(billsCol, (snap) => {
      const list: IBill[] = [];
      snap.forEach(d => {
        list.push({ id: d.id, billId: d.id, ...d.data() } as IBill);
      });
      // Sort newest first
      list.sort((a, b) => new Date(b.createdAt || 0).getTime() - new Date(a.createdAt || 0).getTime());
      callback(list);
    }, (err) => {
      console.warn('[billingService] Tenant bills subscription error:', err);
      if (onError) onError(err);
      callback([]);
    });
  },

  /**
   * Authoritative Bill Settlement
   * Atomically settles the canonical bill, updates the order status, records the transaction,
   * and moves the table to cleaning status.
   */
  settleBillPayment: async (
    tenantId: string,
    billIdOrOrderId: string,
    params: ISettlePaymentParams
  ): Promise<{ bill: IBill; invoiceNumber: string }> => {
    const billId = billingService.getCanonicalBillId(billIdOrOrderId);
    const billRef = doc(db, 'restaurants', tenantId, 'bills', billId);
    let billSnap: any = null;
    try {
      billSnap = await getDoc(billRef);
    } catch (_snapErr) {
      console.warn('[billingService] Notice checking bill doc:', _snapErr);
    }

    // Resilient fallback: If canonical bill document has not been persisted yet, create it from the order
    if (!billSnap || !billSnap.exists()) {
      const cleanOrderId = billIdOrOrderId.replace(/^BILL-/i, '').trim();
      let orderSnap: any = null;
      try {
        orderSnap = await getDoc(doc(db, 'restaurants', tenantId, 'orders', cleanOrderId));
      } catch (_) {}

      if (!orderSnap || !orderSnap.exists()) {
        const candidateQueries = [
          query(collection(db, 'restaurants', tenantId, 'orders'), where('orderId', '==', cleanOrderId), limit(1)),
          query(collection(db, 'restaurants', tenantId, 'orders'), where('orderId', '==', `ORD-${cleanOrderId}`), limit(1)),
          query(collection(db, 'restaurants', tenantId, 'orders'), where('id', '==', cleanOrderId), limit(1)),
        ];
        for (const qCandidate of candidateQueries) {
          try {
            const qSnap = await getDocs(qCandidate);
            if (!qSnap.empty) {
              orderSnap = qSnap.docs[0];
              break;
            }
          } catch (_) {}
        }
      }

      if (orderSnap && orderSnap.exists()) {
        const orderData = { orderId: orderSnap.id, ...orderSnap.data() } as IOrder;
        await billingService.getOrCreateCanonicalBill(tenantId, orderData, params.actor);
        try {
          billSnap = await getDoc(billRef);
        } catch (_) {}
      }
    }

    if (!billSnap || !billSnap.exists()) {
      throw new Error(`Bill ${billId} does not exist for tenant ${tenantId}.`);
    }

    const bill = billSnap.data() as IBill;

    // 1. Verify tenant isolation
    if (bill.tenantId && bill.tenantId !== tenantId) {
      throw new Error(`Cross-tenant settlement rejected: Bill belongs to ${bill.tenantId}, not ${tenantId}.`);
    }

    // 2. Verify bill is not already paid (Idempotency & Double settlement prevention)
    if (bill.paymentStatus === 'paid') {
      return {
        bill: { id: billSnap.id, billId: billSnap.id, ...bill },
        invoiceNumber: bill.invoiceNumber || ''
      };
    }

    // 3. Verify total is valid
    if (typeof bill.total !== 'number' || isNaN(bill.total) || bill.total < 0) {
      throw new Error('Invalid bill total.');
    }

    const nowIso = new Date().toISOString();
    const actorUid = params.actor?.uid || params.processedBy || '';
    const actorName = params.actor?.displayName || params.actor?.email || params.processedByName || 'Staff';
    const actorRole = params.actor?.role || params.processedByRole || 'staff';

    // 3.5. Authoritative Role Verification
    // Direct client settlement can only be executed by authorized staff (cashier, waiter, manager, owner) or server-side system.
    // Ordinary customers or unverified clients are strictly prohibited from settling bills directly.
    const validStaffRoles = ['super_admin', 'super-admin', 'owner', 'admin', 'manager', 'cashier', 'waiter', 'staff', 'system'];
    if (actorRole === 'customer' || (params.actor && !validStaffRoles.includes(params.actor.role || ''))) {
      throw new Error(`Unauthorized settlement attempt: Role '${actorRole}' is not permitted to settle canonical bills directly. Settlement requires authorized staff confirmation.`);
    }

    // 4. Handle split-cover partial settlement if coverId is provided
    const existingSplits: ICoverSplit[] = Array.isArray(bill.splits) ? bill.splits : [];
    const targetCover = params.coverId ? existingSplits.find(s => s.coverId === params.coverId) : undefined;
    if (params.coverId && !targetCover) {
      throw new Error(`Split share ${params.coverId} not found on bill ${billId}.`);
    }
    if (targetCover && targetCover.isPaid) {
      return {
        bill: { id: billSnap.id, billId: billSnap.id, ...bill },
        invoiceNumber: bill.invoiceNumber || ''
      };
    }

    const settleAmountCents = targetCover ? targetCover.allocatedAmountCents : (params.amountCents || bill.total);
    const prevBreakdown: IPaymentBreakdown = bill.paymentMethods || { cash: 0, upi: 0, card: 0, wallet: 0 };

    // 5. Prepare payment breakdown (accumulating across split cover payments)
    const paymentBreakdown: IPaymentBreakdown = { ...prevBreakdown };
    if (params.method === 'mixed' && params.breakdown) {
      paymentBreakdown.cash += params.breakdown.cash || 0;
      paymentBreakdown.upi += params.breakdown.upi || 0;
      paymentBreakdown.card += params.breakdown.card || 0;
      paymentBreakdown.wallet += params.breakdown.wallet || 0;
    } else if (params.method === 'cash') {
      paymentBreakdown.cash = targetCover ? (prevBreakdown.cash || 0) + settleAmountCents : settleAmountCents;
    } else if (params.method === 'upi') {
      paymentBreakdown.upi = targetCover ? (prevBreakdown.upi || 0) + settleAmountCents : settleAmountCents;
    } else if (params.method === 'card') {
      paymentBreakdown.card = targetCover ? (prevBreakdown.card || 0) + settleAmountCents : settleAmountCents;
    } else if (params.method === 'wallet') {
      paymentBreakdown.wallet = targetCover ? (prevBreakdown.wallet || 0) + settleAmountCents : settleAmountCents;
    }

    // 6. Generate transparent manual/demo transaction reference (no fake gateway IDs)
    const isExplicitDemo = params.transactionRef?.startsWith('DEMO-') || params.notes?.toLowerCase().includes('demo') || params.notes?.toLowerCase().includes('simulat');
    const generatedTxRef = params.transactionRef || (
      params.method === 'upi' 
        ? `DEMO-MANUAL-UPI-${Date.now().toString(36).toUpperCase()}` 
        : `COUNTER-MANUAL-${params.method.toUpperCase()}-${Date.now().toString(36).toUpperCase()}`
    );

    const updatedSplits: ICoverSplit[] = targetCover
      ? existingSplits.map(c =>
          c.coverId === targetCover.coverId
            ? {
                ...c,
                paidAmountCents: c.allocatedAmountCents,
                isPaid: true,
                paymentMethod: params.method,
                paymentRef: generatedTxRef,
                paidAt: nowIso
              }
            : c
        )
      : existingSplits;

    const totalPaidAfter = targetCover
      ? updatedSplits.filter(c => c.isPaid).reduce((sum, c) => sum + c.allocatedAmountCents, 0)
      : bill.total;
    const remainingAfter = Math.max(0, bill.total - totalPaidAfter);
    const isFullySettledNow = !targetCover || remainingAfter <= 0 || updatedSplits.every(c => c.isPaid);

    // 7. Update canonical bill
    const updatedBill: Partial<IBill> = {
      paymentStatus: isFullySettledNow ? 'paid' : 'partially_paid',
      paymentMethods: paymentBreakdown,
      paymentMethod: params.method as any,
      transactionRef: generatedTxRef,
      processedBy: actorUid,
      processedByName: actorName,
      processedByRole: actorRole,
      updatedAt: nowIso,
      ...(existingSplits.length > 0 ? {
        splits: updatedSplits,
        paidAmountCents: totalPaidAfter,
        remainingAmountCents: remainingAfter
      } : {}),
      ...(isFullySettledNow ? { paidAt: nowIso } : {}),
      notes: params.notes || (
        targetCover
          ? `${targetCover.coverName} settled via ${params.method.toUpperCase()} by ${actorName}`
          : isExplicitDemo
          ? `Demonstration settlement confirmed by ${actorName}`
          : `Counter ${params.method.toUpperCase()} settlement verified by ${actorName}`
      ),
      ...(params.invoiceNumber ? { invoiceNumber: params.invoiceNumber } : {})
    };
    await updateDoc(billRef, updatedBill);

    if (!isFullySettledNow) {
      return {
        bill: { ...bill, ...updatedBill },
        invoiceNumber: bill.invoiceNumber
      };
    }

    // 7. Update Order document while strictly honoring kitchen lifecycle
    try {
      let orderRef = doc(db, 'restaurants', tenantId, 'orders', bill.orderId);
      let currentOrderSnap = await getDoc(orderRef);

      // Resilient lookup: query by orderId, id, or clean order number if direct doc key doesn't match
      if (!currentOrderSnap.exists()) {
        const cleanOrderId = bill.orderId.replace(/^ORD-/i, '').trim();
        const candidateQueries = [
          query(collection(db, 'restaurants', tenantId, 'orders'), where('orderId', '==', bill.orderId), limit(1)),
          query(collection(db, 'restaurants', tenantId, 'orders'), where('id', '==', bill.orderId), limit(1)),
          query(collection(db, 'restaurants', tenantId, 'orders'), where('orderId', '==', `ORD-${cleanOrderId}`), limit(1)),
        ];
        for (const qCandidate of candidateQueries) {
          try {
            const qSnap = await getDocs(qCandidate);
            if (!qSnap.empty) {
              currentOrderSnap = qSnap.docs[0];
              orderRef = currentOrderSnap.ref;
              break;
            }
          } catch (_) {}
        }
      }
      
      let targetStatus = 'COMPLETED';
      let orderData: any = null;
      if (currentOrderSnap.exists()) {
        orderData = currentOrderSnap.data();
        const activeKitchenStatuses = ['NEW', 'PLACED', 'ACCEPTED', 'CHEF_ASSIGNED', 'PREPARING', 'READY'];
        // If the food is still in the kitchen preparation cycle, do not prematurely overwrite food lifecycle
        if (activeKitchenStatuses.includes(orderData.status)) {
          targetStatus = orderData.status;
        } else if (['SERVED', 'DELIVERED', 'DINING_COMPLETED', 'BILL_REQUESTED'].includes(orderData.status)) {
          targetStatus = 'COMPLETED';
        } else {
          targetStatus = orderData.status || 'COMPLETED';
        }

        await updateDoc(orderRef, {
          paymentStatus: 'paid',
          paidAt: nowIso,
          status: targetStatus,
          paymentMethods: paymentBreakdown,
          transactionRef: generatedTxRef,
          processedBy: actorUid,
          processedByName: actorName,
          processedByRole: actorRole,
          ...(params.invoiceNumber ? { invoiceNumber: params.invoiceNumber } : {}),
          updatedAt: nowIso
        });
      }

      // Settle all sibling orders in the same dining session or on the same table
      const sessionId = (bill as any).sessionId || orderData?.sessionId;
      const targetPrimaryId = (orderData as any)?.primaryOrderId || bill.orderId;
      const cleanTableNum = String(bill.tableNumber || orderData?.tableNumber || '').trim();

      const siblingOrderDocsToUpdate = new Map<string, any>();

      // 1. Session query
      if (sessionId && sessionId !== 'GUEST-SESSION') {
        try {
          const qSess = query(
            collection(db, 'restaurants', tenantId, 'orders'),
            where('sessionId', '==', sessionId)
          );
          const sessSnap = await getDocs(qSess);
          sessSnap.forEach(d => {
            if (d.id !== orderRef.id) siblingOrderDocsToUpdate.set(d.id, d.ref);
          });
        } catch (_) {}
      }

      // 2. Primary order linkage query (orders that have primaryOrderId == targetPrimaryId)
      if (targetPrimaryId) {
        try {
          const qPrim = query(
            collection(db, 'restaurants', tenantId, 'orders'),
            where('primaryOrderId', '==', targetPrimaryId)
          );
          const primSnap = await getDocs(qPrim);
          primSnap.forEach(d => {
            if (d.id !== orderRef.id) siblingOrderDocsToUpdate.set(d.id, d.ref);
          });
        } catch (_) {}

        // Also check if targetPrimaryId itself is an order that needs settlement
        if (targetPrimaryId !== bill.orderId && targetPrimaryId !== orderRef.id) {
          try {
            const pDocRef = doc(db, 'restaurants', tenantId, 'orders', targetPrimaryId);
            siblingOrderDocsToUpdate.set(targetPrimaryId, pDocRef);
          } catch (_) {}
        }
      }

      // 3. Table matching query for active orders placed recently
      if (cleanTableNum) {
        try {
          const qTable = query(
            collection(db, 'restaurants', tenantId, 'orders'),
            where('tableNumber', '==', cleanTableNum)
          );
          const tableSnap = await getDocs(qTable);
          tableSnap.forEach(d => {
            if (d.id !== orderRef.id) {
              const dData = d.data();
              if (dData.paymentStatus !== 'paid' && dData.status !== 'CANCELLED' && dData.status !== 'ARCHIVED') {
                siblingOrderDocsToUpdate.set(d.id, d.ref);
              }
            }
          });
        } catch (_) {}
      }

      for (const [, ref] of siblingOrderDocsToUpdate) {
        try {
          await updateDoc(ref, {
            paymentStatus: 'paid',
            paidAt: nowIso,
            status: targetStatus,
            paymentMethods: paymentBreakdown,
            transactionRef: generatedTxRef,
            updatedAt: nowIso
          });
        } catch (_) {}
      }
    } catch (orderErr) {
      console.warn('[billingService] Could not update order on payment:', orderErr);
    }

    // 8. Update Table status to 'cleaning' with authoritative 10-minute timer and waiter alert
    const targetTableNum = bill.tableNumber || '';
    const targetTableId = bill.tableId || '';
    if (targetTableId || targetTableNum) {
      try {
        await tableService.setTableCleaning(
          tenantId,
          targetTableId || targetTableNum,
          10
        );
      } catch (tableErr) {
        console.warn('[billingService] Could not transition table to cleaning:', tableErr);
      }
    }

    // 9. Atomically resolve all active waiter assistance requests for this cash payment/bill
    try {
      const waiterReqCol = collection(db, 'restaurants', tenantId, 'waiterRequests');
      const qCash = query(waiterReqCol, where('orderId', '==', bill.orderId));
      const reqSnap = await getDocs(qCash);
      
      const resolvePromises: Promise<any>[] = [];
      reqSnap.forEach((dSnap) => {
        const rData = dSnap.data();
        const rStatus = (rData.status || '').toLowerCase();
        if (rStatus !== 'completed' && rStatus !== 'cancelled') {
          resolvePromises.push(
            updateDoc(dSnap.ref, {
              status: 'Completed',
              resolvedBy: actorName,
              resolvedAt: nowIso
            })
          );
        }
      });

      // Also explicitly check deterministic CASH-${orderId} and BILL-${orderId} doc refs
      const directCashRef = doc(db, 'restaurants', tenantId, 'waiterRequests', `CASH-${bill.orderId}`);
      resolvePromises.push(
        getDoc(directCashRef).then(snap => {
          if (snap.exists() && (snap.data().status || '').toLowerCase() !== 'completed') {
            return updateDoc(directCashRef, { status: 'Completed', resolvedBy: actorName, resolvedAt: nowIso });
          }
        }).catch(() => {})
      );

      const directBillReqRef = doc(db, 'restaurants', tenantId, 'waiterRequests', `BILL-${bill.orderId}`);
      resolvePromises.push(
        getDoc(directBillReqRef).then(snap => {
          if (snap.exists() && (snap.data().status || '').toLowerCase() !== 'completed') {
            return updateDoc(directBillReqRef, { status: 'Completed', resolvedBy: actorName, resolvedAt: nowIso });
          }
        }).catch(() => {})
      );

      // If specific requestId was passed, resolve it directly
      if (params.requestId) {
        const specificReqRef = doc(db, 'restaurants', tenantId, 'waiterRequests', params.requestId);
        resolvePromises.push(
          getDoc(specificReqRef).then(snap => {
            if (snap.exists() && (snap.data().status || '').toLowerCase() !== 'completed') {
              return updateDoc(specificReqRef, { status: 'Completed', resolvedBy: actorName, resolvedAt: nowIso });
            }
          }).catch(() => {})
        );
      }

      await Promise.allSettled(resolvePromises);
    } catch (reqErr) {
      console.warn('[billingService] Could not resolve waiterRequests:', reqErr);
    }

    // 10. Append transaction ledger document (idempotent: prevent duplicate records)
    try {
      const transCol = collection(db, 'restaurants', tenantId, 'transactions');
      const existingTransQuery = query(transCol, where('billId', '==', billId), limit(1));
      const existingTransSnap = await getDocs(existingTransQuery);

      if (existingTransSnap.empty) {
        await addDoc(transCol, {
          billId,
          orderId: bill.orderId,
          tenantId,
          tableNumber: bill.tableNumber,
          invoiceNumber: bill.invoiceNumber,
          items: bill.items,
          subtotal: bill.subtotal,
          discount: bill.discount,
          tax: bill.tax,
          serviceCharge: bill.serviceCharge,
          tip: bill.tip || 0,
          roundOff: bill.roundOff || 0,
          total: bill.total,
          paymentStatus: 'paid',
          paymentMethods: paymentBreakdown,
          paymentMethod: params.method,
          transactionRef: generatedTxRef,
          processedBy: actorUid,
          processedByName: actorName,
          processedByRole: actorRole,
          createdAt: nowIso
        });
      }
    } catch (transErr) {
      console.warn('[billingService] Transaction logging warning:', transErr);
    }

    // 6. Log audit event
    logEvent(tenantId, {
      eventType: 'Payment Completed',
      eventCategory: 'Payment',
      performedBy: actorName,
      performedByRole: (params.actor?.role as any) || 'staff',
      orderId: bill.orderId,
      tableNumber: bill.tableNumber,
      title: 'Bill Settled and Paid',
      description: `Bill ${billId} (Invoice ${bill.invoiceNumber}) paid via ${params.method.toUpperCase()} for Table ${bill.tableNumber}. Total: ${(bill.total / 100).toFixed(2)}`
    });

    return {
      bill: { ...bill, ...updatedBill },
      invoiceNumber: bill.invoiceNumber
    };
  },

  /**
   * Persists a split-bill breakdown (Equal, By Item, Custom Amount, or By Seat) to Firestore.
   */
  applyBillSplit: async (
    tenantId: string,
    billIdOrOrderId: string,
    splitType: TSplitType,
    splits: ICoverSplit[],
    totalBillCents: number
  ): Promise<Partial<IBill>> => {
    const nowIso = new Date().toISOString();
    const payload: Partial<IBill> = {
      isSplit: true,
      splitType,
      splits,
      remainingAmountCents: Math.max(0, Math.round(totalBillCents)),
      updatedAt: nowIso
    };
    return persistBillSplitWithFallback(tenantId, billIdOrOrderId, splitType, payload, splits);
  },

  /**
   * Clears an unpaid split configuration back to a Single Bill.
   */
  clearBillSplit: async (
    tenantId: string,
    billIdOrOrderId: string,
    totalBillCents: number
  ): Promise<Partial<IBill>> => {
    const nowIso = new Date().toISOString();
    const payload: Record<string, any> = {
      isSplit: false,
      splitType: null,
      splits: [],
      remainingAmountCents: Math.max(0, Math.round(totalBillCents)),
      updatedAt: nowIso
    };
    return persistBillSplitWithFallback(tenantId, billIdOrOrderId, 'CLEAR', payload);
  },

  /**
   * Generates a standard UPI intent URI string for UPI app handoff & dynamic QR generation
   */
  generateUpiUri: (params: IUpiUriParams): { uri: string; formattedAmount: string } => {
    const rawAmt = (params.amountInCents / 100).toFixed(2);
    const currency = params.currency || 'INR';
    const note = `Spiral Dine - Table ${params.tableNumber || 'Dine-In'} (${params.billId})`;

    // Standard NPCI UPI URI Specification:
    // upi://pay?pa=<VPA>&pn=<Name>&am=<Amount>&cu=<Currency>&tn=<Note>
    const queryParts = [
      `pa=${encodeURIComponent(params.vpa)}`,
      `pn=${encodeURIComponent(params.payeeName)}`,
      `am=${encodeURIComponent(rawAmt)}`,
      `cu=${encodeURIComponent(currency)}`,
      `tn=${encodeURIComponent(note)}`
    ];

    return {
      uri: `upi://pay?${queryParts.join('&')}`,
      formattedAmount: `₹${rawAmt}`
    };
  }
};

export default billingService;
