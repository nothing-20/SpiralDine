import type { VercelRequest, VercelResponse } from '@vercel/node';
import type { Firestore } from 'firebase-admin/firestore';
import { adminDb, FirebaseAdminInitError, deepSanitize } from '../../_lib/firebaseAdmin.js';
import { AuthError, handleAuthError, type AuthDependencies } from '../../_lib/authMiddleware.js';
import { requireBillingAccess, assertBillingRecordScope } from '../../_lib/billingAuth.js';
import {
  assertValidDocId,
  DocumentIdValidationError,
  validateTableNumberInput,
} from '../../_lib/docIdValidator.js';
import { sendInternalErrorResponse } from '../../_lib/errorResponse.js';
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
    const body = (req.body || {}) as GenerateBillBody;
    const rawTenantId = typeof body.tenantId === 'string' ? body.tenantId.trim() : body.tenantId;
    const rawBranchId = typeof body.branchId === 'string' ? body.branchId.trim() : body.branchId;
    const rawTableId = typeof body.tableId === 'string' ? body.tableId.trim() : body.tableId;
    const rawSessionId = typeof body.sessionId === 'string' ? body.sessionId.trim() : body.sessionId;
    const rawOrderId = typeof body.orderId === 'string' ? body.orderId.trim() : body.orderId;

    if (rawTenantId === undefined || rawTenantId === null || rawTenantId === '') {
      return res.status(400).json({ error: 'tenantId is required.' });
    }

    const cleanTenantId = assertValidDocId(rawTenantId, 'tenantId');
    const cleanBranchId = rawBranchId !== undefined && rawBranchId !== null && rawBranchId !== ''
      ? assertValidDocId(rawBranchId, 'branchId')
      : '';
    const cleanTableId = rawTableId !== undefined && rawTableId !== null && rawTableId !== ''
      ? assertValidDocId(rawTableId, 'tableId')
      : '';
    const cleanSessionId = rawSessionId !== undefined && rawSessionId !== null && rawSessionId !== ''
      ? assertValidDocId(rawSessionId, 'sessionId')
      : '';
    const cleanOrderId = rawOrderId !== undefined && rawOrderId !== null && rawOrderId !== ''
      ? assertValidDocId(rawOrderId, 'orderId')
      : '';

    let cleanTableNumber = '';
    if (body.tableNumber !== undefined && body.tableNumber !== null && body.tableNumber !== '') {
      const tblParsed = validateTableNumberInput(body.tableNumber);
      if (!tblParsed.ok) {
        return res.status(400).json({ error: tblParsed.error, code: 'INVALID_DOCUMENT_ID' });
      }
      cleanTableNumber = tblParsed.cleanTableNum;
    }

    // Enforce strict tenant, role, and branch authorization BEFORE accessing restaurant docs
    const billingCtx = await requireBillingAccess(req, cleanTenantId, cleanBranchId || undefined, authDeps);
    const { authUser } = billingCtx;

    const restaurantRef = firestore.collection('restaurants').doc(cleanTenantId);
    const restaurantSnap = await restaurantRef.get();
    const restaurantSettings = restaurantSnap.exists ? restaurantSnap.data() || {} : {};
    const restaurantCurrency = String(restaurantSettings.currency || 'INR');
    const currencySymbol = String(restaurantSettings.currencySymbol || (restaurantCurrency === 'INR' ? '₹' : '$'));
    const restaurantName = String(restaurantSettings.name || 'SpiralDine Restaurant');

    const taxPercent =
      restaurantSettings.taxPercent !== undefined
        ? Number(restaurantSettings.taxPercent)
        : restaurantSettings.taxRate !== undefined
          ? Number(restaurantSettings.taxRate)
          : 5;
    const serviceChargePercent =
      restaurantSettings.serviceCharge !== undefined
        ? Number(restaurantSettings.serviceCharge)
        : restaurantSettings.serviceChargePercent !== undefined
          ? Number(restaurantSettings.serviceChargePercent)
          : restaurantSettings.serviceChargeRate !== undefined
            ? Number(restaurantSettings.serviceChargeRate)
            : 5;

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

    // Sort chronologically and verify tenant/branch scope on matched orders
    targetOrders = targetOrders.filter((ord) => {
      assertBillingRecordScope(billingCtx, cleanTenantId, ord, 'order');
      return true;
    });
    targetOrders.sort((a, b) => new Date(a.createdAt || 0).getTime() - new Date(b.createdAt || 0).getTime());
    const primaryOrder = targetOrders[0];
    const authoritativeOrderId = primaryOrder.primaryOrderId || primaryOrder.orderId;
    const canonicalBillId = assertValidDocId(getCanonicalBillId(String(authoritativeOrderId || '')), 'billId');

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
    let storedTaxCents = 0;
    let storedServiceChargeCents = 0;
    let storedGrandTotalCents = 0;

    for (const ord of targetOrders) {
      let ordItemsSub = 0;
      if (Array.isArray(ord.items)) {
        for (const itm of ord.items) {
          const count = Number(itm.count || itm.quantity || 1);
          const unitPriceCents = Math.round(Number(itm.pricePerUnit ?? itm.unitPriceCents ?? itm.price ?? 0));
          const lineTotalCents = unitPriceCents * count;
          ordItemsSub += lineTotalCents;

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
      calculatedSubtotalCents +=
        ord.subtotal !== undefined && Number(ord.subtotal) > 0
          ? Math.round(Number(ord.subtotal))
          : ordItemsSub;
      totalDiscountCents += Math.round(Number(ord.discount || 0));
      totalTipCents += Math.round(Number(ord.tip || 0));
      storedTaxCents += Math.round(Number(ord.tax || 0));
      storedServiceChargeCents += Math.round(Number(ord.serviceCharge || 0));
      storedGrandTotalCents += Math.round(Number(ord.total ?? ord.totalAmount ?? 0));
    }

    const taxableAmount = Math.max(0, calculatedSubtotalCents - totalDiscountCents);
    const calculatedTaxCents =
      storedGrandTotalCents > 0 ? storedTaxCents : Math.round(taxableAmount * (taxPercent / 100));
    const calculatedServiceChargeCents =
      storedGrandTotalCents > 0
        ? storedServiceChargeCents
        : Math.round(taxableAmount * (serviceChargePercent / 100));
    const calculatedTotalCents =
      storedGrandTotalCents > 0
        ? storedGrandTotalCents
        : taxableAmount + calculatedTaxCents + calculatedServiceChargeCents + totalTipCents;

    // Check if canonical bill document exists in Firestore
    const billRef = restaurantRef.collection('bills').doc(canonicalBillId);
    const existingBillSnap = await billRef.get();

    const nowIso = new Date().toISOString();
    let finalBill: IBill;

    if (existingBillSnap.exists) {
      const existing = existingBillSnap.data() as IBill;
      assertBillingRecordScope(billingCtx, cleanTenantId, existing as unknown as Record<string, unknown>, 'bill');
      if (existing.paymentStatus === 'paid') {
        return res.status(200).json({
          success: true,
          bill: deepSanitize({ ...existing, id: canonicalBillId, billId: canonicalBillId }),
          currencySymbol,
          alreadySettled: true,
        });
      }

      // Update unfinalized bill with any newly added supplementary items & clean minor-unit fields
      const existingPaidCents = Math.max(0, Math.round(Number(existing.paidAmountCents || 0)));
      const updatedFields: Partial<IBill> & Record<string, unknown> = {
        items: billItems as any,
        subtotal: calculatedSubtotalCents,
        tax: calculatedTaxCents,
        serviceCharge: calculatedServiceChargeCents,
        discount: totalDiscountCents,
        tip: totalTipCents,
        total: calculatedTotalCents,
        subtotalCents: calculatedSubtotalCents,
        taxCents: calculatedTaxCents,
        serviceChargeCents: calculatedServiceChargeCents,
        discountCents: totalDiscountCents,
        tipCents: totalTipCents,
        totalCents: calculatedTotalCents,
        remainingAmountCents: Math.max(0, calculatedTotalCents - existingPaidCents),
        taxPercent,
        serviceChargePercent,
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
    if (err instanceof DocumentIdValidationError) {
      return res.status(400).json({ error: err.message, code: err.code });
    }
    if (err instanceof AuthError || err instanceof FirebaseAdminInitError) {
      return handleAuthError(res, err);
    }
    return sendInternalErrorResponse(
      res,
      '[API /api/waiter/billing/generate] Error',
      err,
      'Unable to generate bill right now. Please try again shortly.',
      'BILL_GENERATE_INTERNAL_ERROR',
      { success: false }
    );
  }
}
