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

export interface ClaimTableDependencies {
  authDeps?: AuthDependencies;
  db?: Firestore;
}

export default async function handleClaimTable(
  req: VercelRequest,
  res: VercelResponse,
  deps?: ClaimTableDependencies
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

    // 2. Execute mutation within OCC & Idempotency transaction
    const result = await executeTableMutation(
      {
        ctx,
        tableId,
        operation: 'CLAIM_TABLE',
        idempotencyKey,
        expectedVersion,
        rawPayload: body,
        mutate: (tableData, _tx, currentVersion) => {
          const currentWaiterId = (tableData.assignedWaiterId as string)?.trim() || null;
          const currentWaiterName = (tableData.assignedWaiterName as string)?.trim() || null;

          // If table is already claimed by someone else:
          // Standard staff cannot steal tables from other staff; management roles (manager, owner, super_admin) can reassign/override.
          const isManagement = ctx.canonicalRole === 'manager' || ctx.canonicalRole === 'owner' || ctx.canonicalRole === 'super_admin';
          if (currentWaiterId && currentWaiterId !== ctx.waiterUid && !isManagement) {
            throw new MutationError(
              'TABLE_ALREADY_CLAIMED',
              `Table is already claimed by waiter "${currentWaiterName || currentWaiterId}".`,
              409,
              { assignedWaiterId: currentWaiterId, assignedWaiterName: currentWaiterName }
            );
          }

          const patch = {
            assignedWaiterId: ctx.waiterUid,
            assignedWaiterName: ctx.waiterDisplayName,
          };

          const responseBody = {
            success: true,
            tableId,
            version: currentVersion + 1,
            assignedWaiterId: ctx.waiterUid,
            assignedWaiterName: ctx.waiterDisplayName,
            updatedAt: new Date().toISOString(),
          };

          return {
            patch,
            responseBody,
            auditAction: 'CLAIM_TABLE',
            auditMetadata: {
              previousWaiterId: currentWaiterId,
              previousWaiterName: currentWaiterName,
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
