import type { VercelRequest, VercelResponse } from '@vercel/node';
import {
  requireActiveWaiterContext,
  handleWaiterAuthError,
  resolveBranchAuthorization,
  canonicalizeWaiterRole,
  type VerifiedWaiterContext,
} from '../../_lib/waiterAuthMiddleware.js';
import type { AuthDependencies } from '../../_lib/authMiddleware.js';
import {
  executeTableMutation,
  handleMutationError,
  MutationError,
} from '../../_lib/tableMutationHelper.js';
import { getAdminDb } from '../../_lib/firebaseAdmin.js';
import { assertValidDocId, isValidDocId, DocumentIdValidationError } from '../../_lib/docIdValidator.js';
import type { Firestore } from 'firebase-admin/firestore';

export interface TransferTableDependencies {
  authDeps?: AuthDependencies;
  db?: Firestore;
}

export default async function handleTransferTable(
  req: VercelRequest,
  res: VercelResponse,
  deps?: TransferTableDependencies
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
    const rawTableId = body.tableId !== undefined ? body.tableId : req.query.tableId;
    const rawDestWaiterId = body.destinationWaiterId;

    let tableId: string;
    let destinationWaiterId: string;
    try {
      tableId = assertValidDocId(rawTableId, 'tableId');
      destinationWaiterId = assertValidDocId(rawDestWaiterId, 'destinationWaiterId');
      if (req.query.tenantId !== undefined && req.query.tenantId !== '') {
        assertValidDocId(req.query.tenantId, 'tenantId');
      }
    } catch (idErr) {
      if (idErr instanceof DocumentIdValidationError) {
        throw new MutationError('INVALID_DOCUMENT_ID', idErr.message, 400);
      }
      throw idErr;
    }

    const transferReason = typeof body.transferReason === 'string' ? body.transferReason.trim() : 'Shift handover';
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

    // 2. Validate destination waiter profile
    const destUserDoc = await db.collection('users').doc(destinationWaiterId).get();
    if (!destUserDoc.exists) {
      throw new MutationError('DESTINATION_WAITER_NOT_FOUND', `Destination staff member "${destinationWaiterId}" not found.`, 404);
    }

    const destData = destUserDoc.data() || {};
    const destStatus = String(destData.status || 'active').toLowerCase().trim();
    if (destStatus === 'inactive' || destStatus === 'disabled' || destStatus === 'suspended') {
      throw new MutationError('DESTINATION_WAITER_INACTIVE', `Destination staff member is ${destStatus}.`, 400);
    }

    const destTenant = (destData.tenantId as string)?.trim() || (destData.restaurantId as string)?.trim() || '';
    if (destTenant && destTenant !== ctx.tenantId) {
      throw new MutationError('CROSS_TENANT_TRANSFER', 'Destination staff member belongs to a different restaurant.', 403);
    }

    const destDisplayName = (destData.displayName as string)?.trim() ||
      (destData.name as string)?.trim() ||
      (destData.email as string)?.trim() ||
      'Staff Waiter';

    // 3. Execute mutation within OCC & Idempotency transaction
    const result = await executeTableMutation(
      {
        ctx,
        tableId,
        operation: 'TRANSFER_TABLE',
        idempotencyKey,
        expectedVersion,
        rawPayload: body,
        mutate: async (tableData, tx, currentVersion) => {
          // Cross-Branch Staff Validation: Verify destination staff belongs to table's branch
          const tableBranch = (tableData.branchId as string)?.trim() || '';
          if (tableBranch) {
            const destRole = canonicalizeWaiterRole(destData.role) || 'waiter';
            const branchAuth = resolveBranchAuthorization(destData, tableBranch, destRole);
            if (!branchAuth.isAuthorized) {
              throw new MutationError(
                'CROSS_BRANCH_TRANSFER',
                `Destination staff member "${destinationWaiterId}" is not assigned to branch "${tableBranch}".`,
                403,
                { destinationWaiterId, tableBranch, assignedBranches: branchAuth.assignedBranches }
              );
            }
          }

          const currentWaiterId = (tableData.assignedWaiterId as string)?.trim() || null;

          // If caller is a standard waiter, they can only transfer tables assigned to them (or unassigned)
          if (ctx.canonicalRole === 'waiter' && currentWaiterId && currentWaiterId !== ctx.waiterUid) {
            throw new MutationError(
              'TRANSFER_NOT_PERMITTED',
              'You can only transfer tables currently assigned to you. Contact a manager for reassignments.',
              403
            );
          }

          const nowIso = new Date().toISOString();

          // Transfer active order if present
          const activeOrderId = (tableData.activeOrderId as string)?.trim() ||
            (tableData.currentOrderId as string)?.trim() || null;

          if (activeOrderId && isValidDocId(activeOrderId)) {
            const orderRef = db
              .collection('restaurants')
              .doc(ctx.tenantId)
              .collection('orders')
              .doc(activeOrderId);
            const orderSnap = await tx.get(orderRef);
            if (orderSnap.exists) {
              tx.update(orderRef, {
                waiterId: destinationWaiterId,
                waiterName: destDisplayName,
                updatedAt: nowIso,
              });
            }
          }

          const patch = {
            assignedWaiterId: destinationWaiterId,
            assignedWaiterName: destDisplayName,
          };

          const responseBody = {
            success: true,
            tableId,
            version: currentVersion + 1,
            assignedWaiterId: destinationWaiterId,
            assignedWaiterName: destDisplayName,
            transferredFromWaiterId: currentWaiterId,
            transferredByRole: ctx.canonicalRole,
            transferReason,
            updatedAt: nowIso,
          };

          return {
            patch,
            responseBody,
            auditAction: 'TRANSFER_TABLE',
            auditMetadata: {
              destinationWaiterId,
              destinationWaiterName: destDisplayName,
              transferredFromWaiterId: currentWaiterId,
              transferReason,
              activeOrderId,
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
