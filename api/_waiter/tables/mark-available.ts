import type { VercelRequest, VercelResponse } from '@vercel/node';
import {
  requireActiveWaiterContext,
  handleWaiterAuthError,
  type VerifiedWaiterContext,
} from '../../_lib/waiterAuthMiddleware.js';
import type { AuthDependencies } from '../../_lib/authMiddleware.js';
import {
  executeTableMutation,
  handleMutationError,
  MutationError,
} from '../../_lib/tableMutationHelper.js';
import { getAdminDb } from '../../_lib/firebaseAdmin.js';
import { isValidDocId } from '../../_lib/docIdValidator.js';
import type { Firestore } from 'firebase-admin/firestore';

export interface MarkAvailableDependencies {
  authDeps?: AuthDependencies;
  db?: Firestore;
}

export default async function handleMarkAvailable(
  req: VercelRequest,
  res: VercelResponse,
  deps?: MarkAvailableDependencies
) {
  if (req.method === 'OPTIONS') {
    return res.status(200).end();
  }

  if (req.method !== 'POST') {
    return res.status(405).json({
      success: false,
      error: 'Method Not Allowed. Only POST is permitted.',
      code: 'METHOD_NOT_ALLOWED',
      statusCode: 405,
      timestamp: Date.now(),
    });
  }

  try {
    const body = req.body || {};
    const tableId = (typeof body.tableId === 'string' ? body.tableId.trim() : '') ||
      (typeof req.query.tableId === 'string' ? req.query.tableId.trim() : '');

    const expectedVersion = typeof body.expectedVersion === 'number' ? body.expectedVersion : undefined;
    const idempotencyKey = (typeof body.idempotencyKey === 'string' ? body.idempotencyKey.trim() : '') ||
      (typeof req.headers['x-idempotency-key'] === 'string' ? req.headers['x-idempotency-key'].trim() : undefined);

    const queryTenantId = typeof req.query.tenantId === 'string' ? req.query.tenantId.trim() : undefined;

    // 1. Authenticate caller (waiter, captain, manager, owner, super_admin)
    const ctx: VerifiedWaiterContext = await requireActiveWaiterContext(
      req,
      {
        targetTenantId: queryTenantId,
        allowedRoles: ['waiter', 'captain', 'manager', 'owner', 'super_admin'],
      },
      deps?.authDeps
    );

    const db = deps?.db ?? getAdminDb();

    // 2. Execute mutation within OCC & Idempotency transaction
    const result = await executeTableMutation(
      {
        ctx,
        tableId,
        operation: 'MARK_AVAILABLE',
        idempotencyKey,
        expectedVersion,
        rawPayload: body,
        mutate: async (tableData, tx, currentVersion) => {
          const activeOrderId = (tableData.activeOrderId as string)?.trim() ||
            (tableData.currentOrderId as string)?.trim() || null;

          // Safety check: Cannot mark available if active unpaid orders exist
          if (activeOrderId && isValidDocId(activeOrderId)) {
            const orderRef = db
              .collection('restaurants')
              .doc(ctx.tenantId)
              .collection('orders')
              .doc(activeOrderId);
            const orderSnap = await tx.get(orderRef);
            if (orderSnap.exists) {
              const orderData = orderSnap.data() || {};
              const paymentStatus = String(orderData.paymentStatus || '').toLowerCase().trim();
              if (paymentStatus !== 'paid') {
                throw new MutationError(
                  'ACTIVE_UNPAID_ORDER_EXISTS',
                  `Cannot mark table available: order "${activeOrderId}" is not yet marked as paid. Complete billing first.`,
                  400,
                  { activeOrderId, paymentStatus }
                );
              }
            }
          }

          const nowIso = new Date().toISOString();

          const patch = {
            status: 'Available',
            tableStatus: 'Available',
            subStatus: null,
            diningStatus: null,
            customerPresent: false,
            activeOrderId: null,
            currentOrderId: null,
            guestsCount: 0,
            tableNotes: '',
            cleaningCompletedAt: nowIso,
            cleaningStartedAt: null,
            cleaningDurationMinutes: null,
            seatedAt: null,
            occupiedAt: null,
            billPaidAt: null,
            customerName: null,
            customerPhone: null,
            customerId: null,
          };

          const responseBody = {
            success: true,
            tableId,
            status: 'Available',
            version: currentVersion + 1,
            cleaningCompletedAt: nowIso,
            updatedAt: nowIso,
          };

          return {
            patch,
            responseBody,
            auditAction: 'MARK_AVAILABLE',
            auditMetadata: {
              previousStatus: tableData.status,
              completedCleaningStartedAt: tableData.cleaningStartedAt,
            },
          };
        },
      },
      db
    );

    return res.status(result.statusCode).json(result.body);
  } catch (err: unknown) {
    return handleMutationError(res, err);
  }
}
