import type { VercelRequest, VercelResponse } from '@vercel/node';
import type { Firestore } from 'firebase-admin/firestore';
import { adminDb, FirebaseAdminInitError, deepSanitize } from '../../_lib/firebaseAdmin.js';
import { AuthError, handleAuthError, type AuthDependencies } from '../../_lib/authMiddleware.js';
import { requireBillingAccess, assertBillingRecordScope } from '../../_lib/billingAuth.js';
import { assertValidDocId, isValidDocId, DocumentIdValidationError } from '../../_lib/docIdValidator.js';
import { sendInternalErrorResponse } from '../../_lib/errorResponse.js';

const ALLOWED_SPLIT_TYPES = new Set(['EQUAL', 'CUSTOM_AMOUNT', 'BY_ITEM', 'BY_SEAT', 'CLEAR']);
const DANGEROUS_ASSIGNMENT_KEYS = new Set(['__proto__', 'constructor', 'prototype']);
const MAX_SPLIT_COVERS = 20;
const MAX_SPLIT_AMOUNT_CENTS = 100_000_000;
import type { IBill } from '../../../src/shared/domain/billing/types';

export interface ICoverSplitItem {
  orderItemId: string;
  name: string;
  count: number;
  unitPriceCents: number;
  totalPriceCents: number;
  seatNumber?: number;
}

export interface ICoverSplit {
  coverId: string;
  coverNumber: number;
  coverName: string;
  seatNumber?: number;
  allocatedAmountCents: number;
  paidAmountCents: number;
  isPaid: boolean;
  paymentMethod?: string;
  paymentRef?: string;
  paidAt?: string;
  itemIds: string[];
  items?: ICoverSplitItem[];
}

interface SplitBillBody {
  tenantId?: unknown;
  branchId?: unknown;
  billId?: unknown;
  splitType?: 'EQUAL' | 'CUSTOM_AMOUNT' | 'BY_ITEM' | 'BY_SEAT' | 'CLEAR';
  coversCount?: unknown;
  customAmountsCents?: unknown; // number[]
  itemAssignments?: unknown; // Record<string, string[]> -> coverId: [orderItemIds]
  seatAssignments?: unknown; // Record<string, number> -> orderItemId: seatNumber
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
    const body = (req.body || {}) as SplitBillBody;
    const rawTenantId = typeof body.tenantId === 'string' ? body.tenantId.trim() : body.tenantId;
    const rawBranchId = typeof body.branchId === 'string' ? body.branchId.trim() : body.branchId;
    const rawBillId = typeof body.billId === 'string' ? body.billId.trim() : body.billId;
    const splitType = body.splitType === undefined || body.splitType === null ? 'EQUAL' : body.splitType;

    if (typeof splitType !== 'string' || !ALLOWED_SPLIT_TYPES.has(splitType)) {
      return res.status(400).json({
        error: 'Invalid splitType. Allowed values: EQUAL, CUSTOM_AMOUNT, BY_ITEM, BY_SEAT, CLEAR.',
        code: 'INVALID_SPLIT_TYPE',
      });
    }

    if (rawTenantId === undefined || rawTenantId === null || rawTenantId === '' || rawBillId === undefined || rawBillId === null || rawBillId === '') {
      return res.status(400).json({ error: 'tenantId and billId are required.' });
    }

    const cleanTenantId = assertValidDocId(rawTenantId, 'tenantId');
    const cleanBillId = assertValidDocId(rawBillId, 'billId');
    const cleanBranchId = rawBranchId !== undefined && rawBranchId !== null && rawBranchId !== ''
      ? assertValidDocId(rawBranchId, 'branchId')
      : '';

    const billingCtx = await requireBillingAccess(req, cleanTenantId, cleanBranchId || undefined, authDeps);

    const restaurantRef = firestore.collection('restaurants').doc(cleanTenantId);
    const billRef = restaurantRef.collection('bills').doc(cleanBillId);
    const billSnap = await billRef.get();

    if (!billSnap.exists) {
      return res.status(404).json({ error: `Bill ${cleanBillId} not found.` });
    }

    const bill = billSnap.data() as IBill;
    assertBillingRecordScope(billingCtx, cleanTenantId, bill as unknown as Record<string, unknown>, 'bill');
    if (bill.paymentStatus === 'paid') {
      return res.status(400).json({
        error: 'Cannot split an already paid and finalized bill.',
        code: 'BILL_ALREADY_PAID',
      });
    }

    const totalBillCents = Number(bill.total || 0);
    if (totalBillCents <= 0) {
      return res.status(400).json({ error: 'Bill total is zero or negative.' });
    }

    const calculatedCovers: ICoverSplit[] = [];

    if (splitType === 'CLEAR') {
      const nowIso = new Date().toISOString();
      await billRef.update({
        splitType: null,
        isSplit: false,
        splits: [],
        remainingAmountCents: totalBillCents,
        updatedAt: nowIso,
      });

      return res.status(200).json({
        success: true,
        billId: cleanBillId,
        splitType: 'CLEAR',
        totalBillCents,
        covers: [],
      });
    }

    if (splitType === 'EQUAL') {
      let numCovers = 2;
      if (body.coversCount !== undefined && body.coversCount !== null) {
        if (
          typeof body.coversCount !== 'number' ||
          !Number.isSafeInteger(body.coversCount) ||
          body.coversCount < 2 ||
          body.coversCount > MAX_SPLIT_COVERS
        ) {
          return res.status(400).json({
            error: `coversCount must be an integer between 2 and ${MAX_SPLIT_COVERS}.`,
            code: 'INVALID_NUMERIC_BOUND',
          });
        }
        numCovers = body.coversCount;
      }
      const baseShare = Math.floor(totalBillCents / numCovers);
      const remainder = totalBillCents % numCovers;

      for (let i = 0; i < numCovers; i++) {
        // Distribute remainder cents to first few covers so exact total matches totalBillCents
        const allocatedAmountCents = baseShare + (i < remainder ? 1 : 0);
        calculatedCovers.push({
          coverId: `COVER-${cleanBillId}-${i + 1}`,
          coverNumber: i + 1,
          coverName: `Cover ${i + 1}`,
          allocatedAmountCents,
          paidAmountCents: 0,
          isPaid: false,
          itemIds: [],
        });
      }
    } else if (splitType === 'CUSTOM_AMOUNT') {
      if (!Array.isArray(body.customAmountsCents)) {
        return res.status(400).json({ error: 'customAmountsCents must be an array.' });
      }
      if (body.customAmountsCents.length < 2 || body.customAmountsCents.length > MAX_SPLIT_COVERS) {
        return res.status(400).json({
          error: `Between 2 and ${MAX_SPLIT_COVERS} custom cover amounts must be provided.`,
        });
      }

      let sumAllocated = 0;
      for (let i = 0; i < body.customAmountsCents.length; i++) {
        const rawAmt = body.customAmountsCents[i];
        const amt = typeof rawAmt === 'number' ? rawAmt : Number.NaN;
        if (!Number.isSafeInteger(amt) || amt <= 0 || amt > MAX_SPLIT_AMOUNT_CENTS) {
          return res.status(400).json({ error: `Invalid amount for Cover ${i + 1}: ${String(rawAmt)}` });
        }
        sumAllocated += amt;
        calculatedCovers.push({
          coverId: `COVER-${cleanBillId}-${i + 1}`,
          coverNumber: i + 1,
          coverName: `Cover ${i + 1}`,
          allocatedAmountCents: amt,
          paidAmountCents: 0,
          isPaid: false,
          itemIds: [],
        });
      }

      if (sumAllocated > totalBillCents) {
        return res.status(400).json({
          error: `Total allocated amount (${sumAllocated}) exceeds bill total (${totalBillCents}). Over-allocation is strictly prohibited.`,
          code: 'OVER_ALLOCATION',
        });
      }
      if (sumAllocated < totalBillCents) {
        return res.status(400).json({
          error: `Total allocated amount (${sumAllocated}) is less than bill total (${totalBillCents}). All funds must be allocated.`,
          code: 'UNDER_ALLOCATION',
        });
      }
    } else if (splitType === 'BY_ITEM') {
      if (!body.itemAssignments || typeof body.itemAssignments !== 'object' || Array.isArray(body.itemAssignments)) {
        return res.status(400).json({ error: 'itemAssignments must be a valid cover assignment map.' });
      }
      const assignments = body.itemAssignments as Record<string, unknown>;
      const coverIds = Object.keys(assignments).filter((k) => !DANGEROUS_ASSIGNMENT_KEYS.has(k));
      if (coverIds.length < 2 || coverIds.length > MAX_SPLIT_COVERS) {
        return res.status(400).json({
          error: `Between 2 and ${MAX_SPLIT_COVERS} covers must have assigned items.`,
        });
      }

      // Map bill items
      const billItemsMap = new Map<string, any>();
      (bill.items || []).forEach((itm: any) => {
        billItemsMap.set(String(itm.orderItemId || itm.itemId), itm);
      });

      const taxRate = bill.taxPercent ? bill.taxPercent / 100 : 0.05;
      const scRate = bill.serviceChargePercent ? bill.serviceChargePercent / 100 : 0.05;

      const allocatedItemIds = new Set<string>();
      let coverIdx = 1;

      for (const coverKey of coverIds) {
        if (!isValidDocId(coverKey)) {
          return res.status(400).json({ error: `Invalid cover key '${coverKey}'.` });
        }
        const itemIds = assignments[coverKey];
        if (!Array.isArray(itemIds) || itemIds.length === 0) continue;

        let coverSubtotalCents = 0;
        const coverItems: ICoverSplitItem[] = [];

        for (const rawOrderItemId of itemIds) {
          if (typeof rawOrderItemId !== 'string' || !rawOrderItemId) {
            return res.status(400).json({ error: 'Assigned item IDs must be non-empty strings.' });
          }
          const orderItemId = rawOrderItemId;
          if (allocatedItemIds.has(orderItemId)) {
            return res.status(400).json({
              error: `Item '${orderItemId}' is assigned to multiple covers. Each item can only be assigned once.`,
              code: 'DUPLICATE_ITEM_ASSIGNMENT',
            });
          }
          const itm = billItemsMap.get(orderItemId);
          if (!itm) {
            return res.status(400).json({ error: `Item '${orderItemId}' not found in bill items.` });
          }

          allocatedItemIds.add(orderItemId);
          const lineTotal = Number(itm.totalPriceCents || (itm.unitPriceCents * (itm.count || 1)) || (itm.price * (itm.count || 1)) || 0);
          coverSubtotalCents += lineTotal;

          coverItems.push({
            orderItemId,
            name: itm.name || itm.itemName || 'Item',
            count: Number(itm.count || 1),
            unitPriceCents: Number(itm.unitPriceCents || itm.price || 0),
            totalPriceCents: lineTotal,
          });
        }

        const coverTaxCents = Math.round(coverSubtotalCents * taxRate);
        const coverScCents = Math.round(coverSubtotalCents * scRate);
        const coverTotalCents = coverSubtotalCents + coverTaxCents + coverScCents;

        calculatedCovers.push({
          coverId: coverKey.startsWith('COVER-') ? coverKey : `COVER-${cleanBillId}-${coverIdx}`,
          coverNumber: coverIdx,
          coverName: `Cover ${coverIdx}`,
          allocatedAmountCents: coverTotalCents,
          paidAmountCents: 0,
          isPaid: false,
          itemIds,
          items: coverItems,
        });

        coverIdx++;
      }

      // Check if all bill items were assigned
      if (allocatedItemIds.size !== billItemsMap.size) {
        return res.status(400).json({
          error: `Unassigned items remaining: ${billItemsMap.size - allocatedItemIds.size} items are not assigned to any cover.`,
          code: 'UNASSIGNED_ITEMS',
        });
      }

      // Reconcile total with bill total (rounding difference adjustment to last cover)
      const sumCovers = calculatedCovers.reduce((acc, c) => acc + c.allocatedAmountCents, 0);
      const diff = totalBillCents - sumCovers;
      if (diff !== 0 && calculatedCovers.length > 0) {
        calculatedCovers[calculatedCovers.length - 1].allocatedAmountCents += diff;
      }
    } else if (splitType === 'BY_SEAT') {
      if (
        body.seatAssignments !== undefined &&
        body.seatAssignments !== null &&
        (typeof body.seatAssignments !== 'object' || Array.isArray(body.seatAssignments))
      ) {
        return res.status(400).json({ error: 'seatAssignments must be a valid object map.' });
      }
      const seatOverrides = (body.seatAssignments && typeof body.seatAssignments === 'object'
        ? body.seatAssignments
        : {}) as Record<string, unknown>;
      const seatBuckets = new Map<number, Array<{ id: string; item: any; lineTotal: number }>>();

      const billItemsList = bill.items || [];
      for (let idx = 0; idx < billItemsList.length; idx++) {
        const itm: any = billItemsList[idx];
        const key = String(itm.orderItemId || itm.id || itm.itemId || `ITEM-${idx}`);
        const hasOverride =
          !DANGEROUS_ASSIGNMENT_KEYS.has(key) &&
          Object.prototype.hasOwnProperty.call(seatOverrides, key) &&
          seatOverrides[key] !== undefined &&
          seatOverrides[key] !== null;
        if (hasOverride) {
          const overrideVal = seatOverrides[key];
          if (typeof overrideVal !== 'number' || !Number.isSafeInteger(overrideVal) || overrideVal < 1 || overrideVal > 100) {
            return res.status(400).json({
              error: `Invalid seat number for item '${key}': expected an integer between 1 and 100.`,
              code: 'INVALID_NUMERIC_BOUND',
            });
          }
        }
        const rawSeat = hasOverride ? Number(seatOverrides[key]) : Number(itm.seatNumber ?? (idx + 1));
        const seatNum = Number.isInteger(rawSeat) && rawSeat >= 1 && rawSeat <= 100 ? rawSeat : 1;
        const count = Number(itm.count || itm.quantity || 1);
        const unitPriceCents = Number(itm.unitPriceCents ?? itm.pricePerUnit ?? itm.price ?? 0);
        const lineTotal = Number(itm.totalPriceCents || unitPriceCents * count);
        const list = seatBuckets.get(seatNum) || [];
        list.push({ id: key, item: itm, lineTotal });
        seatBuckets.set(seatNum, list);
      }

      if (seatBuckets.size < 2) {
        return res.status(400).json({ error: 'Assign items to at least 2 distinct seats for Seat-wise split.' });
      }

      const taxRate = bill.taxPercent ? bill.taxPercent / 100 : 0.05;
      const scRate = bill.serviceChargePercent ? bill.serviceChargePercent / 100 : 0.05;
      const sortedSeats = Array.from(seatBuckets.keys()).sort((a, b) => a - b);

      sortedSeats.forEach((seatNum, idx) => {
        const entries = seatBuckets.get(seatNum) || [];
        const subtotalCents = entries.reduce((sum, e) => sum + e.lineTotal, 0);
        const seatTotalCents = subtotalCents + Math.round(subtotalCents * taxRate) + Math.round(subtotalCents * scRate);

        calculatedCovers.push({
          coverId: `COVER-${cleanBillId}-SEAT-${seatNum}`,
          coverNumber: idx + 1,
          coverName: `Seat ${seatNum}`,
          seatNumber: seatNum,
          allocatedAmountCents: seatTotalCents,
          paidAmountCents: 0,
          isPaid: false,
          itemIds: entries.map(e => e.id),
          items: entries.map(e => ({
            orderItemId: e.id,
            name: e.item.name || e.item.itemName || 'Item',
            count: Number(e.item.count || e.item.quantity || 1),
            unitPriceCents: Number(e.item.unitPriceCents ?? e.item.pricePerUnit ?? e.item.price ?? 0),
            totalPriceCents: e.lineTotal,
            seatNumber: seatNum,
          })),
        });
      });

      const sumSeats = calculatedCovers.reduce((acc, c) => acc + c.allocatedAmountCents, 0);
      const diff = totalBillCents - sumSeats;
      if (diff !== 0 && calculatedCovers.length > 0) {
        calculatedCovers[calculatedCovers.length - 1].allocatedAmountCents += diff;
      }
    }

    // Persist split configuration onto the bill document
    const nowIso = new Date().toISOString();
    await billRef.update({
      splitType,
      isSplit: true,
      splits: calculatedCovers,
      remainingAmountCents: totalBillCents,
      updatedAt: nowIso,
    });

    return res.status(200).json({
      success: true,
      billId: cleanBillId,
      splitType,
      totalBillCents,
      covers: deepSanitize(calculatedCovers),
    });
  } catch (err: unknown) {
    if (err instanceof DocumentIdValidationError) {
      return res.status(400).json({ success: false, error: err.message, code: err.code });
    }
    if (err instanceof AuthError || err instanceof FirebaseAdminInitError) {
      return handleAuthError(res, err);
    }
    return sendInternalErrorResponse(
      res,
      '[API /api/waiter/billing/split] Error',
      err,
      'Unable to split bill right now. Please try again shortly.',
      'BILL_SPLIT_INTERNAL_ERROR',
      { success: false }
    );
  }
}
