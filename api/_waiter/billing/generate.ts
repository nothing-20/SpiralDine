import type { VercelRequest, VercelResponse } from '@vercel/node';
import type { Firestore } from 'firebase-admin/firestore';
import { adminDb, FirebaseAdminInitError, deepSanitize } from '../../_lib/firebaseAdmin.js';
import { AuthError, handleAuthError, requireAuthenticatedUser, normalizeRole, type AuthDependencies } from '../../_lib/authMiddleware.js';
import { resolveBranchAuthorization } from '../../_lib/waiterAuthMiddleware.js';
import type { IBill } from '../../../src/shared/domain/billing/types';

export function getCanonicalBillId(orderId: string): string {
  const clean = orderId.trim().toUpperCase();
  return clean.startsWith('BILL-') ? clean : `BILL-${clean}`;
}

interface GenerateBillBody {
  tenantId?: unknown;
  branchId?: unknown;
  tableId?: unknown;
  tableNumber?: unknown;
  sessionId?: unknown;
  orderId?: unknown;
}

const AUTHORIZED_BILLING_ROLES = new Set([
  'waiter',
  'captain',
  'cashier',
  'manager',
  'owner',
  'restaurant_owner',
  'admin',
  'super_admin',
]);

export default async function handler(
  req: VercelRequest,
  res: VercelResponse,
  db?: Firestore | any,
  authDeps?: AuthDependencies
) {
  if (req.method === 'OPTIONS') {
    return res.status(200).end();
  }

  const firestore = db || adminDb;

  if (req.method !== 'POST') {
    return res.status(405).json({ error: 'Method Not Allowed' });
  }

  try {
    const authUser = await requireAuthenticatedUser(
      req,
      {
        allowAnonymous: false,
        checkRevoked: true,
        loadUserProfile: true,
      },
      authDeps
    );

    const body = (req.body || {}) as GenerateBillBody;
    const cleanTenantId = typeof body.tenantId === 'string' ? body.tenantId.trim() : '';
    const cleanBranchId = typeof body.branchId === 'string' ? body.branchId.trim() : '';
    const cleanTableId = typeof body.tableId === 'string' ? body.tableId.trim() : '';
    const cleanTableNumber = typeof body.tableNumber === 'string' ? body.tableNumber.trim() : '';
    const cleanSessionId = typeof body.sessionId === 'string' ? body.sessionId.trim() : '';
    const cleanOrderId = typeof body.orderId === 'string' ? body.orderId.trim() : '';

    if (!cleanTenantId) {
      return res.status(400).json({ error: 'tenantId is required.' });
    }

    // Role & branch authorization check
    const userRole = normalizeRole(authUser.role);
    if (!userRole || !AUTHORIZED_BILLING_ROLES.has(userRole)) {
      return res.status(403).json({
        error: `Forbidden: Role '${authUser.role || 'unassigned'}' cannot generate bills.`,
        code: 'INSUFFICIENT_ROLE_FOR_BILLING',
      });
    }

    if (userRole !== 'super_admin' && authUser.tenantId && authUser.tenantId !== cleanTenantId) {
      return res.status(403).json({
        error: 'Forbidden: Cross-tenant billing access is prohibited.',
        code: 'TENANT_MISMATCH',
      });
    }

    const branchAuth = resolveBranchAuthorization(
      { branchId: authUser.branchId },
      cleanBranchId || 'main',
      userRole
    );
    if (!branchAuth.isAuthorized) {
      return res.status(403).json({
        error: `Forbidden: Staff not authorized for branch '${cleanBranchId}'.`,
        code: 'BRANCH_ACCESS_DENIED',
      });
    }

    const restaurantRef = firestore.collection('restaurants').doc(cleanTenantId);
    const restaurantSnap = await restaurantRef.get();
    const restaurantSettings = restaurantSnap.exists ? restaurantSnap.data() || {} : {};
    const restaurantCurrency = String(restaurantSettings.currency || 'INR');
    const currencySymbol = String(restaurantSettings.currencySymbol || (restaurantCurrency === 'INR' ? '₹' : '$'));
    const restaurantName = String(restaurantSettings.name || 'SpiralDine Restaurant');

    const taxPercent = typeof restaurantSettings.taxRate === 'number' ? restaurantSettings.taxRate : 5;
    const serviceChargePercent = typeof restaurantSettings.serviceChargeRate === 'number' ? restaurantSettings.serviceChargeRate : 5;

    // Resolve target orders
    let targetOrders: FirebaseFirestore.DocumentData[] = [];
    const ordersCol = restaurantRef.collection('orders');

    if (cleanSessionId && cleanSessionId !== 'GUEST-SESSION' && cleanSessionId.startsWith('SES-')) {
      const q = ordersCol.where('sessionId', '==', cleanSessionId);
      const snap = await q.get();
      targetOrders = snap.docs
        .map((d) => ({ orderId: d.id, ...d.data() }))
        .filter((o) => o.status !== 'CANCELLED' && o.status !== 'ARCHIVED');
    } else if (cleanTableId || cleanTableNumber) {
      const resolvedTableNum = cleanTableNumber || cleanTableId.replace(/^TBL-/i, '');
      const q = ordersCol
        .where('tableNumber', '==', resolvedTableNum)
        .where('paymentStatus', 'in', ['unpaid', 'pending', 'partial']);
      const snap = await q.get();
      targetOrders = snap.docs
        .map((d) => ({ orderId: d.id, ...d.data() }))
        .filter((o) => o.status !== 'CANCELLED' && o.status !== 'ARCHIVED');
    } else if (cleanOrderId) {
      const snap = await ordersCol.doc(cleanOrderId).get();
      if (snap.exists) {
        targetOrders = [{ orderId: snap.id, ...snap.data() }];
      }
    }

    if (targetOrders.length === 0) {
      return res.status(404).json({
        error: 'No active orders found for the specified table or session.',
        code: 'NO_ACTIVE_ORDERS',
      });
    }

    // Sort chronologically
    targetOrders.sort((a, b) => new Date(a.createdAt || 0).getTime() - new Date(b.createdAt || 0).getTime());
    const primaryOrder = targetOrders[0];
    const authoritativeOrderId = primaryOrder.primaryOrderId || primaryOrder.orderId;
    const canonicalBillId = getCanonicalBillId(authoritativeOrderId);

    // Consolidate billable items in integer minor units
    const billItems: Array<{
      orderItemId: string;
      itemId: string;
      name: string;
      count: number;
      unitPriceCents: number;
      totalPriceCents: number;
      variantId?: string;
      variantName?: string;
      selectedAddons?: Array<{ id: string; name: string; price: number }>;
      station?: string;
      notes?: string;
    }> = [];

    let calculatedSubtotalCents = 0;
    let totalDiscountCents = 0;
    let totalTipCents = 0;

    for (const ord of targetOrders) {
      if (Array.isArray(ord.items)) {
        for (const itm of ord.items) {
          const count = Number(itm.count || 1);
          const unitPriceCents = Number(itm.pricePerUnit || itm.price || 0);
          const lineTotalCents = unitPriceCents * count;
          calculatedSubtotalCents += lineTotalCents;

          billItems.push({
            orderItemId: String(itm.orderItemId || `${itm.itemId}-${Date.now()}`),
            itemId: String(itm.itemId || ''),
            name: String(itm.name || itm.itemName || 'Menu Item'),
            count,
            unitPriceCents,
            totalPriceCents: lineTotalCents,
            variantId: itm.variantId ? String(itm.variantId) : undefined,
            variantName: itm.variantName ? String(itm.variantName) : undefined,
            selectedAddons: Array.isArray(itm.selectedAddons) ? itm.selectedAddons : undefined,
            station: itm.station ? String(itm.station) : undefined,
            notes: itm.notes ? String(itm.notes) : undefined,
          });
        }
      }
      totalDiscountCents += Number(ord.discount || 0);
      totalTipCents += Number(ord.tip || 0);
    }

    const taxableAmount = Math.max(0, calculatedSubtotalCents - totalDiscountCents);
    const calculatedTaxCents = Math.round(taxableAmount * (taxPercent / 100));
    const calculatedServiceChargeCents = Math.round(taxableAmount * (serviceChargePercent / 100));
    const calculatedTotalCents = taxableAmount + calculatedTaxCents + calculatedServiceChargeCents + totalTipCents;

    // Check if canonical bill document exists in Firestore
    const billRef = restaurantRef.collection('bills').doc(canonicalBillId);
    const existingBillSnap = await billRef.get();

    const nowIso = new Date().toISOString();
    let finalBill: IBill;

    if (existingBillSnap.exists) {
      const existing = existingBillSnap.data() as IBill;
      if (existing.paymentStatus === 'paid') {
        return res.status(200).json({
          success: true,
          bill: deepSanitize({ ...existing, id: canonicalBillId, billId: canonicalBillId }),
          currencySymbol,
          alreadySettled: true,
        });
      }

      // Update unfinalized bill with any newly added supplementary items
      const updatedFields: Partial<IBill> = {
        items: billItems as any,
        subtotal: calculatedSubtotalCents,
        tax: calculatedTaxCents,
        serviceCharge: calculatedServiceChargeCents,
        discount: totalDiscountCents,
        total: calculatedTotalCents,
        currency: restaurantCurrency,
        tableNumber: String(primaryOrder.tableNumber || cleanTableNumber),
        tableId: String(primaryOrder.tableId || cleanTableId),
        sessionId: String(primaryOrder.sessionId || cleanSessionId),
      };
      await billRef.update(updatedFields);
      finalBill = { ...existing, ...updatedFields, id: canonicalBillId, billId: canonicalBillId };
    } else {
      const invoiceNumber = `INV-${Date.now().toString(36).toUpperCase()}-${Math.floor(100 + Math.random() * 900)}`;
      const newBill: IBill = {
        id: canonicalBillId,
        billId: canonicalBillId,
        orderId: authoritativeOrderId,
        tenantId: cleanTenantId,
        branchId: cleanBranchId || primaryOrder.branchId || 'main',
        tableId: String(primaryOrder.tableId || cleanTableId),
        tableNumber: String(primaryOrder.tableNumber || cleanTableNumber),
        sessionId: String(primaryOrder.sessionId || cleanSessionId),
        customerId: primaryOrder.customerId || undefined,
        customerName: primaryOrder.customerName || undefined,
        customerPhone: primaryOrder.customerPhone || undefined,
        restaurantName,
        waiterId: authUser.uid,
        waiterName: authUser.email || 'Waiter',
        invoiceNumber,
        items: billItems as any,
        subtotal: calculatedSubtotalCents,
        discount: totalDiscountCents,
        tax: calculatedTaxCents,
        taxPercent,
        serviceCharge: calculatedServiceChargeCents,
        serviceChargePercent,
        tip: totalTipCents,
        roundOff: 0,
        total: calculatedTotalCents,
        currency: restaurantCurrency,
        paymentStatus: 'unpaid',
        paymentMethods: { cash: 0, upi: 0, card: 0, wallet: 0 },
        createdAt: nowIso,
      };

      await billRef.set(newBill);
      finalBill = newBill;
    }

    return res.status(200).json({
      success: true,
      bill: deepSanitize(finalBill),
      currencySymbol,
      alreadySettled: false,
    });
  } catch (err: unknown) {
    if (err instanceof AuthError || err instanceof FirebaseAdminInitError) {
      return handleAuthError(res, err);
    }
    const message = err instanceof Error ? err.message : 'Bill generation failed.';
    console.error('[API /api/waiter/billing/generate] Error:', err);
    return res.status(400).json({ success: false, error: message });
  }
}
