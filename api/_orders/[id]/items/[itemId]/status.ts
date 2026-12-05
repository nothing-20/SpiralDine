import type { VercelRequest, VercelResponse } from '@vercel/node';
import { adminDb, FirebaseAdminInitError } from '../../../../_lib/firebaseAdmin.js';
import {
  handleAuthError,
  requireTenantAccess,
  type VerifiedAuthContext,
} from '../../../../_lib/authMiddleware.js';
import {
  validateItemStatusTransition,
  calculateDerivedOrderStatus,
  isRoleAuthorizedForStatusChange,
  type ItemPrepStatus,
  type ParentOrderStatus,
} from '../../../../_lib/orderStatusGraph.js';
import { executeBatchDeductionInTx } from '../../../../_lib/inventoryLedgerBackendService.js';

interface StatusUpdateBody {
  tenantId?: unknown;
  status?: unknown;
  reason?: unknown;
  ifMatchStatus?: unknown;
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
 * Serverless API endpoint: PATCH /api/orders/[id]/items/[itemId]/status
 * Performs an atomic, transactional item-level status update.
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
  const targetItemId = String(req.query.itemId || '').trim();
  const body = (req.body || {}) as StatusUpdateBody;
  const tenantId = typeof body.tenantId === 'string' ? body.tenantId.trim() : '';
  const requestedStatus = typeof body.status === 'string' ? body.status.trim() : '';
  const ifMatchStatus = typeof body.ifMatchStatus === 'string' ? body.ifMatchStatus.trim() : undefined;

  if (!orderId) {
    return res.status(400).json({ error: 'Missing required route parameter: order id.' });
  }

  if (!targetItemId) {
    return res.status(400).json({ error: 'Missing required route parameter: itemId / orderItemId.' });
  }

  if (!tenantId) {
    return res.status(400).json({ error: 'Missing required body field: tenantId is required.' });
  }

  if (!requestedStatus) {
    return res.status(400).json({ error: 'Missing required body field: status is required.' });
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

      // Locate target item using stable orderItemId, id, or itemId
      const itemIndex = items.findIndex((it, idx) => {
        const orderItemId = String(it.orderItemId || it.id || '');
        const catalogItemId = String(it.itemId || '');
        return (
          orderItemId === targetItemId ||
          catalogItemId === targetItemId ||
          `${orderId}_item_${idx + 1}` === targetItemId
        );
      });

      if (itemIndex === -1) {
        throw new Error(
          `Item "${targetItemId}" does not exist in order "${orderId}".`
        );
      }

      const currentItem = { ...items[itemIndex] };
      const currentItemStatus = (currentItem.status ?? currentItem.prepStatus ?? 'NOT_STARTED') as string;

      // Optimistic concurrency precondition check
      if (ifMatchStatus && currentItemStatus.toUpperCase() !== ifMatchStatus.toUpperCase()) {
        throw new Error(
          `Precondition Failed: Item status is currently "${currentItemStatus}", expected "${ifMatchStatus}".`
        );
      }

      // Transition validation
      const transition = validateItemStatusTransition(currentItemStatus, requestedStatus);
      if (!transition.valid) {
        throw new Error(transition.reason || 'Invalid status transition.');
      }

      const targetStatus: ItemPrepStatus = transition.normalizedTarget;

      // Role permission check for this specific status transition
      if (!isRoleAuthorizedForStatusChange(staffRole, targetStatus)) {
        throw new Error(
          `Forbidden: Staff role "${staffRole}" is not authorized to transition items to "${targetStatus}".`
        );
      }

      // If transition is a no-op (status already matches target), return immediately
      if (transition.normalizedCurrent === targetStatus) {
        return {
          orderId,
          orderItemId: String(currentItem.orderItemId || targetItemId),
          status: targetStatus,
          derivedOrderStatus: (orderData.status as ParentOrderStatus) || 'NEW',
          orderVersion: Number(orderData.orderVersion) || 1,
          item: currentItem,
          isNoOp: true,
        };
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

      // READ 3 & 4 (if READY): Batch deduction reads occur inside executeBatchDeductionInTx
      let deductionResult = null;
      if (targetStatus === 'READY') {
        deductionResult = await executeBatchDeductionInTx(tx, {
          tenantId,
          orderId,
          orderItemId: String(currentItem.orderItemId || targetItemId),
          itemId: String(currentItem.itemId || ''),
          itemName: String(currentItem.name || ''),
          portions: Number(currentItem.count) || 1,
          performedByStaffId: staffId,
          performedByStaffRole: staffRole,
        });
      }

      // ALL READS ARE NOW COMPLETE. PROCEED WITH WRITES.
      const nowIso = new Date().toISOString();

      // Update the selected item only (preserve all other item fields & other array elements)
      const updatedItem: Record<string, unknown> = {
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
        updatedItem.servedBy = staffId;
        updatedItem.servedByName = staffName;
      } else if (targetStatus === 'ON_HOLD') {
        updatedItem.pausedAt = nowIso;
      }

      const updatedItems = [...items];
      updatedItems[itemIndex] = updatedItem;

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

        const kotItemIdx = kotItems.findIndex((ki) => {
          const kiOrderId = String(ki.orderItemId || ki.itemId || '');
          return (
            kiOrderId === targetItemId ||
            kiOrderId === String(currentItem.orderItemId || '') ||
            kiOrderId === String(currentItem.itemId || '')
          );
        });

        if (kotItemIdx !== -1) {
          const updatedKotItems = [...kotItems];
          updatedKotItems[kotItemIdx] = {
            ...updatedKotItems[kotItemIdx],
            status: targetStatus,
            updatedAt: nowIso,
          };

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
      }

      return {
        orderId,
        orderItemId: String(updatedItem.orderItemId || targetItemId),
        status: targetStatus,
        derivedOrderStatus: newOrderStatus,
        orderVersion: newOrderVersion,
        item: updatedItem,
        deductionResult,
        isNoOp: false,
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
    const message = err instanceof Error ? err.message : 'Item status update failed.';
    const statusCode =
      message.includes('not found') ? 404 :
      message.includes('Precondition Failed') ? 409 :
      message.includes('Forbidden') ? 403 : 400;

    return res.status(statusCode).json({
      success: false,
      error: message,
    });
  }
}
