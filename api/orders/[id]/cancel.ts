import type { VercelRequest, VercelResponse } from '@vercel/node';
import { adminDb, FirebaseAdminInitError } from '../../_lib/firebaseAdmin.js';
import {
  handleAuthError,
  requireTenantAccess,
  type VerifiedAuthContext,
} from '../../_lib/authMiddleware.js';
import {
  prepareBatchRestockInTx,
  applyBatchRestocksInTx,
} from '../../_lib/inventoryLedgerBackendService.js';

interface CancelOrderBody {
  tenantId?: unknown;
  reason?: unknown;
}

const ALLOWED_STAFF_ROLES = [
  'owner',
  'restaurant_owner',
  'admin',
  'manager',
  'cashier',
  'waiter',
  'super_admin',
];

/**
 * Serverless API endpoint: POST /api/orders/[id]/cancel
 * Cancels an order atomically.
 * Automatically synchronizes with the batch inventory ledger,
 * issuing compensating RESTOCK records for dishes previously deducted at READY.
 * All reads occur before all writes to satisfy Firestore transaction semantics.
 */
export default async function handler(req: VercelRequest, res: VercelResponse) {
  if (req.method === 'OPTIONS') {
    return res.status(200).end();
  }

  if (req.method !== 'POST' && req.method !== 'PATCH') {
    return res.status(405).json({ error: 'Method Not Allowed. Only POST or PATCH is permitted.' });
  }

  const orderId = String(req.query.id || '').trim();
  const body = (req.body || {}) as CancelOrderBody;
  const tenantId = typeof body.tenantId === 'string' ? body.tenantId.trim() : '';
  const reason = typeof body.reason === 'string' ? body.reason.trim() : 'Cancelled by staff';

  if (!orderId) {
    return res.status(400).json({ error: 'Missing required route parameter: order id.' });
  }

  if (!tenantId) {
    return res.status(400).json({ error: 'Missing required body field: tenantId is required.' });
  }

  // 1. Authenticate & Verify Tenant Access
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

  try {
    // 2. Perform Atomic Cancellation & Compensating Restock Transaction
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
      const currentStatus = String(orderData.status || '').toUpperCase();

      // Idempotency: If already cancelled, return existing state without duplicate restocks
      if (currentStatus === 'CANCELLED') {
        return {
          orderId,
          status: 'CANCELLED',
          alreadyCancelled: true,
          orderVersion: Number(orderData.orderVersion) || 1,
          restockResults: [],
        };
      }

      // Check terminal served state: non-managers cannot cancel completely served orders
      if (currentStatus === 'SERVED' || currentStatus === 'COMPLETED') {
        if (staffRole === 'waiter') {
          throw new Error('Forbidden: Waiters cannot cancel fully served orders. Manager override required.');
        }
      }

      const items = Array.isArray(orderData.items)
        ? (orderData.items as Array<Record<string, unknown>>)
        : [];

      // READ 2: KOT Ticket Document
      const latestKotId =
        (typeof orderData.latestKotId === 'string' && orderData.latestKotId) ||
        `KOT-${orderId}-R${Number(orderData.orderSequence) || 1}`;

      const kotRef = adminDb
        .collection('restaurants')
        .doc(tenantId)
        .collection('kitchenTickets')
        .doc(latestKotId);

      const kotSnap = await tx.get(kotRef);

      // READ 3: Prepare batch restocks for all items (reads deduct/restock ledger & menu docs)
      const preparedRestocks = [];
      for (let idx = 0; idx < items.length; idx++) {
        const item = items[idx];
        const orderItemId = String(item.orderItemId || item.id || `${orderId}_item_${idx + 1}`);

        const prep = await prepareBatchRestockInTx(tx, {
          tenantId,
          orderId,
          orderItemId,
          itemId: String(item.itemId || ''),
          itemName: String(item.name || ''),
          portions: Number(item.count) || 1,
          reason: 'cancellation',
          performedByStaffId: staffId,
          performedByStaffRole: staffRole,
        });

        preparedRestocks.push(prep);
      }

      // ALL READS ARE NOW COMPLETE. PROCEED WITH WRITES.
      applyBatchRestocksInTx(tx, preparedRestocks);

      const nowIso = new Date().toISOString();
      const updatedItems = items.map((item) => ({
        ...item,
        status: 'CANCELLED',
        prepStatus: 'CANCELLED',
        cancelledAt: nowIso,
        cancellationReason: reason,
        updatedAt: nowIso,
      }));

      const currentPaymentStatus = String(orderData.paymentStatus || '').toLowerCase();
      let newPaymentStatus = currentPaymentStatus;
      if (currentPaymentStatus === 'paid') {
        newPaymentStatus = 'refund_pending';
      }

      const newOrderVersion = (Number(orderData.orderVersion) || 1) + 1;

      // WRITE: Order Document
      tx.update(orderRef, {
        status: 'CANCELLED',
        paymentStatus: newPaymentStatus,
        orderVersion: newOrderVersion,
        cancelledAt: nowIso,
        cancelledByStaffId: staffId,
        cancelledByStaffRole: staffRole,
        cancellationReason: reason,
        items: updatedItems,
        updatedAt: nowIso,
      });

      // WRITE: KOT Ticket Document
      if (kotSnap.exists) {
        const kotData = (kotSnap.data() as Record<string, unknown>) || {};
        const kotItems = Array.isArray(kotData.items)
          ? (kotData.items as Array<Record<string, unknown>>)
          : [];

        const cancelledKotItems = kotItems.map((ki) => ({
          ...ki,
          status: 'CANCELLED',
          updatedAt: nowIso,
        }));

        tx.update(kotRef, {
          status: 'CANCELLED',
          items: cancelledKotItems,
          cancelledAt: nowIso,
          cancellationReason: reason,
          updatedAt: nowIso,
        });
      }

      return {
        orderId,
        status: 'CANCELLED',
        alreadyCancelled: false,
        orderVersion: newOrderVersion,
        paymentStatus: newPaymentStatus,
        restockResults: preparedRestocks.map((r) => ({
          restocked: r.needsWrite,
          alreadyRestocked: r.alreadyRestocked,
          notPreviouslyDeducted: r.notPreviouslyDeducted,
          portionsRestocked: r.portionsRestocked,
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
    const message = err instanceof Error ? err.message : 'Order cancellation failed.';
    const statusCode =
      message.includes('not found') ? 404 :
      message.includes('Forbidden') ? 403 : 400;

    return res.status(statusCode).json({
      success: false,
      error: message,
    });
  }
}
