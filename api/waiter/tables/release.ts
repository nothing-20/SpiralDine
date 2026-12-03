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
import type { Firestore } from 'firebase-admin/firestore';

export interface ReleaseTableDependencies {
  authDeps?: AuthDependencies;
  db?: Firestore;
}

export default async function handleReleaseTable(
  req: VercelRequest,
  res: VercelResponse,
  deps?: ReleaseTableDependencies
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

    const reason = typeof body.reason === 'string' ? body.reason.trim() : 'Released by staff';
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

    // 2. Execute mutation within OCC & Idempotency transaction
    const result = await executeTableMutation(
      {
        ctx,
        tableId,
        operation: 'RELEASE_TABLE',
        idempotencyKey,
        expectedVersion,
        rawPayload: body,
        mutate: (tableData, _tx, currentVersion) => {
          // Safety Invariant: Cannot release table if active orders exist
          const activeOrderId = (tableData.activeOrderId as string)?.trim() ||
            (tableData.currentOrderId as string)?.trim() || null;

          if (activeOrderId) {
            throw new MutationError(
              'ACTIVE_ORDERS_EXIST',
              `Cannot release table "${tableId}": an active order (${activeOrderId}) is currently in progress. Complete or cancel the order first.`,
              400,
              { activeOrderId }
            );
          }

          const patch = {
            status: 'Available',
            tableStatus: 'Available',
            subStatus: null,
            diningStatus: null,
            customerPresent: false,
            guestsCount: 0,
            assignedWaiterId: null,
            assignedWaiterName: null,
            activeOrderId: null,
            currentOrderId: null,
            customerName: null,
            customerPhone: null,
            tableNotes: '',
            seatedAt: null,
            occupiedAt: null,
          };

          const responseBody = {
            success: true,
            tableId,
            status: 'Available',
            version: currentVersion + 1,
            updatedAt: new Date().toISOString(),
          };

          return {
            patch,
            responseBody,
            auditAction: 'RELEASE_TABLE',
            auditMetadata: {
              releaseReason: reason,
              previousStatus: tableData.status,
              previousWaiterId: tableData.assignedWaiterId,
            },
          };
        },
      },
      deps?.db
    );

    return res.status(result.statusCode).json(result.body);
  } catch (err: unknown) {
    return handleMutationError(res, err);
  }
}
