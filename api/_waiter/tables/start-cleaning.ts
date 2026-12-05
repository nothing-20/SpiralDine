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

export interface StartCleaningDependencies {
  authDeps?: AuthDependencies;
  db?: Firestore;
}

export default async function handleStartCleaning(
  req: VercelRequest,
  res: VercelResponse,
  deps?: StartCleaningDependencies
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

    const cleaningDurationMinutes = Number(body.cleaningDurationMinutes ?? 10);
    const managerOverride = Boolean(body.managerOverride);
    const expectedVersion = typeof body.expectedVersion === 'number' ? body.expectedVersion : undefined;
    const idempotencyKey = (typeof body.idempotencyKey === 'string' ? body.idempotencyKey.trim() : '') ||
      (typeof req.headers['x-idempotency-key'] === 'string' ? req.headers['x-idempotency-key'].trim() : undefined);

    const queryTenantId = typeof req.query.tenantId === 'string' ? req.query.tenantId.trim() : undefined;

    // 1. Authenticate caller (waiter, captain, manager, owner)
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
        operation: 'START_CLEANING',
        idempotencyKey,
        expectedVersion,
        rawPayload: body,
        mutate: async (tableData, tx, currentVersion) => {
          const activeOrderId = (tableData.activeOrderId as string)?.trim() ||
            (tableData.currentOrderId as string)?.trim() || null;

          // Safety Invariant: Check that orders are settled before starting cleaning
          if (activeOrderId && !managerOverride && isValidDocId(activeOrderId)) {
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
                  'UNPAID_ORDERS_EXIST',
                  `Cannot start cleaning: order "${activeOrderId}" has unpaid paymentStatus ("${paymentStatus}"). Payment must be settled before cleaning, or manager override required.`,
                  400,
                  { activeOrderId, paymentStatus }
                );
              }
            }
          }

          if (managerOverride && ctx.canonicalRole !== 'manager' && ctx.canonicalRole !== 'owner' && ctx.canonicalRole !== 'super_admin') {
            throw new MutationError(
              'INSUFFICIENT_ROLE_FOR_OVERRIDE',
              'Manager override requires manager or owner privileges.',
              403
            );
          }

          const nowIso = new Date().toISOString();
          const duration = isNaN(cleaningDurationMinutes) || cleaningDurationMinutes < 1 ? 10 : cleaningDurationMinutes;

          const patch = {
            status: 'cleaning',
            tableStatus: 'Cleaning',
            subStatus: null,
            diningStatus: null,
            customerPresent: false,
            cleaningStartedAt: nowIso,
            cleaningDurationMinutes: duration,
            activeOrderId: null,
            currentOrderId: null,
          };

          const responseBody = {
            success: true,
            tableId,
            status: 'Cleaning',
            version: currentVersion + 1,
            cleaningStartedAt: nowIso,
            cleaningDurationMinutes: duration,
            updatedAt: nowIso,
          };

          return {
            patch,
            responseBody,
            auditAction: 'START_CLEANING',
            auditMetadata: {
              cleaningDurationMinutes: duration,
              managerOverride,
              settledOrderId: activeOrderId,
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
