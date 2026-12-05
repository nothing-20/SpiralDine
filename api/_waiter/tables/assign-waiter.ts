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
import { assertValidDocId, DocumentIdValidationError } from '../../_lib/docIdValidator.js';
import type { Firestore } from 'firebase-admin/firestore';

export interface AssignWaiterDependencies {
  authDeps?: AuthDependencies;
  db?: Firestore;
}

export default async function handleAssignWaiter(
  req: VercelRequest,
  res: VercelResponse,
  deps?: AssignWaiterDependencies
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
    const rawTargetWaiterId = body.targetWaiterId;

    let tableId: string;
    let targetWaiterId: string;
    try {
      tableId = assertValidDocId(rawTableId, 'tableId');
      targetWaiterId = assertValidDocId(rawTargetWaiterId, 'targetWaiterId');
      if (req.query.tenantId !== undefined && req.query.tenantId !== '') {
        assertValidDocId(req.query.tenantId, 'tenantId');
      }
    } catch (idErr) {
      if (idErr instanceof DocumentIdValidationError) {
        throw new MutationError('INVALID_DOCUMENT_ID', idErr.message, 400);
      }
      throw idErr;
    }

    const expectedVersion = typeof body.expectedVersion === 'number' ? body.expectedVersion : undefined;
    const idempotencyKey = (typeof body.idempotencyKey === 'string' ? body.idempotencyKey.trim() : '') ||
      (typeof req.headers['x-idempotency-key'] === 'string' ? req.headers['x-idempotency-key'].trim() : undefined);

    const queryTenantId = typeof req.query.tenantId === 'string' ? req.query.tenantId.trim() : undefined;

    // 1. Authenticate caller (requires captain, manager, owner, or super_admin)
    const ctx: VerifiedWaiterContext = await requireActiveWaiterContext(
      req,
      {
        targetTenantId: queryTenantId,
        allowedRoles: ['captain', 'manager', 'owner', 'super_admin'],
      },
      deps?.authDeps
    );

    const db = deps?.db ?? getAdminDb();

    // 2. Validate target waiter profile exists and is active in same tenant
    const targetUserDoc = await db.collection('users').doc(targetWaiterId).get();
    if (!targetUserDoc.exists) {
      throw new MutationError('TARGET_WAITER_NOT_FOUND', `Target staff member "${targetWaiterId}" not found.`, 404);
    }

    const targetData = targetUserDoc.data() || {};
    const targetStatus = String(targetData.status || 'active').toLowerCase().trim();
    if (targetStatus === 'inactive' || targetStatus === 'disabled' || targetStatus === 'suspended') {
      throw new MutationError('TARGET_WAITER_INACTIVE', `Target staff member is ${targetStatus}.`, 400);
    }

    const targetTenant = (targetData.tenantId as string)?.trim() || (targetData.restaurantId as string)?.trim() || '';
    if (targetTenant && targetTenant !== ctx.tenantId) {
      throw new MutationError('CROSS_TENANT_ASSIGNMENT', 'Target staff member belongs to a different restaurant.', 403);
    }

    const targetDisplayName = (targetData.displayName as string)?.trim() ||
      (targetData.name as string)?.trim() ||
      (targetData.email as string)?.trim() ||
      'Staff Waiter';

    // 3. Execute mutation within OCC & Idempotency transaction
    const result = await executeTableMutation(
      {
        ctx,
        tableId,
        operation: 'ASSIGN_WAITER',
        idempotencyKey,
        expectedVersion,
        rawPayload: body,
        mutate: (tableData, _tx, currentVersion) => {
          // Cross-Branch Staff Validation: Verify target staff belongs to table's branch
          const tableBranch = (tableData.branchId as string)?.trim() || '';
          if (tableBranch) {
            const targetRole = canonicalizeWaiterRole(targetData.role) || 'waiter';
            const branchAuth = resolveBranchAuthorization(targetData, tableBranch, targetRole);
            if (!branchAuth.isAuthorized) {
              throw new MutationError(
                'CROSS_BRANCH_ASSIGNMENT',
                `Target staff member "${targetWaiterId}" is not assigned to branch "${tableBranch}".`,
                403,
                { targetWaiterId, tableBranch, assignedBranches: branchAuth.assignedBranches }
              );
            }
          }

          const patch = {
            assignedWaiterId: targetWaiterId,
            assignedWaiterName: targetDisplayName,
          };

          const responseBody = {
            success: true,
            tableId,
            version: currentVersion + 1,
            assignedWaiterId: targetWaiterId,
            assignedWaiterName: targetDisplayName,
            assignedByRole: ctx.canonicalRole,
            updatedAt: new Date().toISOString(),
          };

          return {
            patch,
            responseBody,
            auditAction: 'ASSIGN_WAITER',
            auditMetadata: {
              targetWaiterId,
              targetWaiterName: targetDisplayName,
              previousWaiterId: tableData.assignedWaiterId,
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
