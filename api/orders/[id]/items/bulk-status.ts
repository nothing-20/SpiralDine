import type { VercelRequest, VercelResponse } from '@vercel/node';
import { adminDb, FirebaseAdminInitError } from '../../../_lib/firebaseAdmin.js';
import {
  handleAuthError,
  requireTenantAccess,
  type VerifiedAuthContext,
} from '../../../_lib/authMiddleware.js';
import {
  validateItemStatusTransition,
  calculateDerivedOrderStatus,
  isRoleAuthorizedForStatusChange,
  type ItemPrepStatus,
  type ParentOrderStatus,
} from '../../../_lib/orderStatusGraph.js';
import {
  prepareBatchDeductionInTx,
  applyPreparedBatchDeductionsInTx,
} from '../../../_lib/inventoryLedgerBackendService.js';

interface BulkStatusUpdateBody {
  tenantId?: unknown;
  itemIds?: unknown;
  orderItemIds?: unknown;
  status?: unknown;
  station?: unknown;
  reason?: unknown;
}

const ALLOWED_STAFF_ROLES = [
  'owner',
  'restaurant_owner',
  'admin',
  'manager',
  'cashier',
  'waiter',
  'chef',
  'kitchen_staff',
  'super_admin',
];

/**
 * Serverless API endpoint: PATCH /api/orders/[id]/items/bulk-status
 * Updates multiple items within an order atomically.
 * All reads occur before all writes to satisfy Firestore transaction semantics.
 */
export default async function handler(req: VercelRequest, res: VercelResponse) {
  if (req.method === 'OPTIONS') {
    return res.status(200).end();
  }

  if (req.method !== 'PATCH') {
    return res.status(405).json({ error: 'Method Not Allowed. Only PATCH is permitted.' });
  }

  const orderId = String(req.query.id || '').trim();
  const body = (req.body || {}) as BulkStatusUpdateBody;
  const tenantId = typeof body.tenantId === 'string' ? body.tenantId.trim() : '';
  const requestedStatus = typeof body.status === 'string' ? body.status.trim() : '';
  const rawItemIds = Array.isArray(body.itemIds)
    ? (body.itemIds as unknown[])
    : Array.isArray(body.orderItemIds)
    ? (body.orderItemIds as unknown[])
    : [];
  const itemIds = rawItemIds;

  if (!orderId) {
    return res.status(400).json({ error: 'Missing required route parameter: order id.' });
  }

  if (!tenantId) {
    return res.status(400).json({ error: 'Missing required body field: tenantId is required.' });
  }

  if (!requestedStatus) {
    return res.status(400).json({ error: 'Missing required body field: status is required.' });
  }

  if (itemIds.length === 0) {
    return res.status(400).json({ error: 'Missing required body field: non-empty itemIds array is required.' });
  }

  const cleanItemIds = itemIds
    .map((id) => (typeof id === 'string' ? id.trim() : ''))
    .filter((id) => Boolean(id));

  if (cleanItemIds.length === 0) {
    return res.status(400).json({ error: 'itemIds array must contain valid non-empty string IDs.' });
  }

  // 1. Authenticate & Verify Tenant Membership
  let authCtx: VerifiedAuthContext;
  try {
    authCtx = await requireTenantAccess(req, tenantId, {
      allowedRoles: ALLOWED_STAFF_ROLES,
      allowSuperAdmin: true,
    });
  } catch (authErr: unknown) {
    return handleAuthError(res, authErr);
  }

  const staffId = authCtx.uid;
  const staffRole = authCtx.role || 'staff';
  const staffName = authCtx.email || 'Staff Member';

  try {
    // 2. Perform Atomic Firestore Transaction
    const result = await adminDb.runTransaction(async (tx) => {
      const orderRef = adminDb
        .collection('restaurants')
        .doc(tenantId)
        .collection('orders')
        .doc(orderId);

      // READ 1: Order Document
      const orderSnap = await tx.get(orderRef);
      if (!orderSnap.exists) {
        throw new Error(`Order "${orderId}" was not found in restaurant "${tenantId}".`);
      }

      const orderData = (orderSnap.data() as Record<string, unknown>) || {};
      const items = Array.isArray(orderData.items)
        ? (orderData.items as Array<Record<string, unknown>>)
        : [];

      // Validate that all requested itemIds exist in the order
      const targetIndices: number[] = [];
      const notFoundIds: string[] = [];

      for (const targetId of cleanItemIds) {
        const idx = items.findIndex((it, i) => {
          const orderItemId = String(it.orderItemId || it.id || '');
          const catalogItemId = String(it.itemId || '');
          return (
            orderItemId === targetId ||
            catalogItemId === targetId ||
            `${orderId}_item_${i + 1}` === targetId
          );
        });

        if (idx === -1) {
          notFoundIds.push(targetId);
        } else if (!targetIndices.includes(idx)) {
          targetIndices.push(idx);
        }
      }

      if (notFoundIds.length > 0) {
        throw new Error(
          `The following item IDs were not found in order "${orderId}": ${notFoundIds.join(', ')}.`
        );
      }

      // Validate transitions for every target item
      const validatedTargets: Array<{
        index: number;
        targetStatus: ItemPrepStatus;
        skipUpdate: boolean;
      }> = [];

      for (const idx of targetIndices) {
        const item = items[idx];
        const curStatus = (item.status ?? item.prepStatus ?? 'NOT_STARTED') as string;
        const transition = validateItemStatusTransition(curStatus, requestedStatus);

        if (!transition.valid) {
          throw new Error(
            `Item "${String(item.name || cleanItemIds[idx])}": ${transition.reason}`
          );
        }

        const targetStatus: ItemPrepStatus = transition.normalizedTarget;

        if (!isRoleAuthorizedForStatusChange(staffRole, targetStatus)) {
          throw new Error(
            `Forbidden: Staff role "${staffRole}" is not authorized to transition items to "${targetStatus}".`
          );
        }

        validatedTargets.push({
          index: idx,
          targetStatus,
          skipUpdate: transition.normalizedCurrent === targetStatus,
        });
      }

      // READ 2: KOT Ticket Document (MUST occur before any writes!)
      const latestKotId =
        (typeof orderData.latestKotId === 'string' && orderData.latestKotId) ||
        `KOT-${orderId}-R${Number(orderData.orderSequence) || 1}`;

      const kotRef = adminDb
        .collection('restaurants')
        .doc(tenantId)
        .collection('kitchenTickets')
        .doc(latestKotId);

      const kotSnap = await tx.get(kotRef);

      // READ 3: Prepare batch inventory deductions for all target items
      const preparedDeductions = [];
      for (const vt of validatedTargets) {
        if (!vt.skipUpdate && vt.targetStatus === 'READY') {
          const curItem = items[vt.index];
          const orderItemId = String(curItem.orderItemId || `${orderId}_item_${vt.index + 1}`);

          const prep = await prepareBatchDeductionInTx(tx, {
            tenantId,
            orderId,
            orderItemId,
            itemId: String(curItem.itemId || ''),
            itemName: String(curItem.name || ''),
            portions: Number(curItem.count) || 1,
            performedByStaffId: staffId,
            performedByStaffRole: staffRole,
          });

          preparedDeductions.push(prep);
        }
      }

      // ALL READS ARE NOW COMPLETE. PROCEED WITH WRITES.
      applyPreparedBatchDeductionsInTx(tx, preparedDeductions);

      const nowIso = new Date().toISOString();
      const updatedItems = [...items];
      const updatedItemRecords = [];

      for (const vt of validatedTargets) {
        if (vt.skipUpdate) {
          updatedItemRecords.push(items[vt.index]);
          continue;
        }

        const curItem = items[vt.index];
        const targetStatus = vt.targetStatus;

        const updatedItem: Record<string, unknown> = {
          ...curItem,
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
          updatedItem.servedBy = staffId;
          updatedItem.servedByName = staffName;
        } else if (targetStatus === 'ON_HOLD') {
          updatedItem.pausedAt = nowIso;
        }

        updatedItems[vt.index] = updatedItem;
        updatedItemRecords.push(updatedItem);
      }

      // Centrally derive parent order status
      const newOrderStatus = calculateDerivedOrderStatus(
        updatedItems,
        String(orderData.status || 'NEW')
      );

      const newOrderVersion = (Number(orderData.orderVersion) || 1) + 1;

      // WRITE: Order Document
      tx.update(orderRef, {
        items: updatedItems,
        status: newOrderStatus,
        orderVersion: newOrderVersion,
        lastUpdatedByStaffId: staffId,
        lastUpdatedByStaffRole: staffRole,
        updatedAt: nowIso,
      });

      // WRITE: KOT Ticket Document
      if (kotSnap.exists) {
        const kotData = (kotSnap.data() as Record<string, unknown>) || {};
        const kotItems = Array.isArray(kotData.items)
          ? (kotData.items as Array<Record<string, unknown>>)
          : [];

        const updatedKotItems = kotItems.map((ki) => {
          const kiId = String(ki.orderItemId || ki.itemId || '');
          const matchIdx = cleanItemIds.findIndex((cid) => cid === kiId);
          if (matchIdx !== -1) {
            return {
              ...ki,
              status: requestedStatus.toUpperCase(),
              updatedAt: nowIso,
            };
          }
          return ki;
        });

        const derivedKotStatus =
          newOrderStatus === 'SERVED' || newOrderStatus === 'READY' || newOrderStatus === 'PREPARING'
            ? newOrderStatus
            : 'PREPARING';

        tx.update(kotRef, {
          items: updatedKotItems,
          status: derivedKotStatus,
          updatedAt: nowIso,
        });
      }

      return {
        orderId,
        updatedItemCount: cleanItemIds.length,
        updatedCount: cleanItemIds.length,
        items: updatedItemRecords,
        derivedOrderStatus: newOrderStatus,
        orderVersion: newOrderVersion,
        deductionResults: preparedDeductions.map((p) => ({
          deducted: p.needsWrite,
          alreadyDeducted: p.alreadyDeducted,
          portionsDeducted: p.portionsDeducted,
        })),
      };
    });

    return res.status(200).json({
      success: true,
      ...result,
    });
  } catch (err: unknown) {
    if (err instanceof FirebaseAdminInitError) {
      return handleAuthError(res, err);
    }
    const message = err instanceof Error ? err.message : 'Bulk item status update failed.';
    const statusCode =
      message.includes('not found') ? 404 :
      message.includes('Forbidden') ? 403 : 400;

    return res.status(statusCode).json({
      success: false,
      error: message,
    });
  }
}
