import type { VercelRequest, VercelResponse } from '@vercel/node';
import type { Firestore } from 'firebase-admin/firestore';
import { adminDb, FirebaseAdminInitError, deepSanitize } from '../../_lib/firebaseAdmin.js';
import { AuthError, handleAuthError, requireAuthenticatedUser, normalizeRole, type AuthDependencies } from '../../_lib/authMiddleware.js';
import { resolveBranchAuthorization } from '../../_lib/waiterAuthMiddleware.js';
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

    const body = (req.body || {}) as SplitBillBody;
    const cleanTenantId = typeof body.tenantId === 'string' ? body.tenantId.trim() : '';
    const cleanBranchId = typeof body.branchId === 'string' ? body.branchId.trim() : '';
    const cleanBillId = typeof body.billId === 'string' ? body.billId.trim() : '';
    const splitType = body.splitType || 'EQUAL';

    if (!cleanTenantId || !cleanBillId) {
      return res.status(400).json({ error: 'tenantId and billId are required.' });
    }

    const userRole = normalizeRole(authUser.role);
    if (!userRole || !AUTHORIZED_BILLING_ROLES.has(userRole)) {
      return res.status(403).json({
        error: `Forbidden: Role '${authUser.role || 'unassigned'}' cannot split bills.`,
        code: 'INSUFFICIENT_ROLE_FOR_BILLING',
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
    const billRef = restaurantRef.collection('bills').doc(cleanBillId);
    const billSnap = await billRef.get();

    if (!billSnap.exists) {
      return res.status(404).json({ error: `Bill ${cleanBillId} not found.` });
    }

    const bill = billSnap.data() as IBill;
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
      const numCovers = Math.max(2, Math.min(20, Number(body.coversCount) || 2));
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
      const amounts = Array.isArray(body.customAmountsCents) ? body.customAmountsCents.map(Number) : [];
      if (amounts.length < 2) {
        return res.status(400).json({ error: 'At least 2 custom cover amounts must be provided.' });
      }

      let sumAllocated = 0;
      for (let i = 0; i < amounts.length; i++) {
        const amt = amounts[i];
        if (amt <= 0 || !Number.isInteger(amt)) {
          return res.status(400).json({ error: `Invalid amount for Cover ${i + 1}: ${amt}` });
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
      const assignments = (body.itemAssignments || {}) as Record<string, string[]>;
      const coverIds = Object.keys(assignments);
      if (coverIds.length < 2) {
        return res.status(400).json({ error: 'At least 2 covers must have assigned items.' });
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

      for (const [coverKey, itemIds] of Object.entries(assignments)) {
        if (!Array.isArray(itemIds) || itemIds.length === 0) continue;

        let coverSubtotalCents = 0;
        const coverItems: ICoverSplitItem[] = [];

        for (const orderItemId of itemIds) {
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
      const seatOverrides = (body.seatAssignments && typeof body.seatAssignments === 'object'
        ? body.seatAssignments
        : {}) as Record<string, unknown>;
      const seatBuckets = new Map<number, Array<{ id: string; item: any; lineTotal: number }>>();

      (bill.items || []).forEach((itm: any, idx: number) => {
        const key = String(itm.orderItemId || itm.id || itm.itemId || `ITEM-${idx}`);
        const rawSeat = Number(seatOverrides[key] ?? itm.seatNumber ?? (idx + 1));
        const seatNum = Number.isInteger(rawSeat) && rawSeat >= 1 ? rawSeat : 1;
        const count = Number(itm.count || itm.quantity || 1);
        const unitPriceCents = Number(itm.unitPriceCents ?? itm.pricePerUnit ?? itm.price ?? 0);
        const lineTotal = Number(itm.totalPriceCents || unitPriceCents * count);
        const list = seatBuckets.get(seatNum) || [];
        list.push({ id: key, item: itm, lineTotal });
        seatBuckets.set(seatNum, list);
      });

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
    if (err instanceof AuthError || err instanceof FirebaseAdminInitError) {
      return handleAuthError(res, err);
    }
    const message = err instanceof Error ? err.message : 'Split bill failed.';
    console.error('[API /api/waiter/billing/split] Error:', err);
    return res.status(400).json({ success: false, error: message });
  }
}
