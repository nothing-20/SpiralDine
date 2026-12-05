import type { VercelRequest, VercelResponse } from '@vercel/node';
import { getAdminDb } from '../../_lib/firebaseAdmin.js';
import {
  requireActiveWaiterContext,
  handleWaiterAuthError,
  type VerifiedWaiterContext,
} from '../../_lib/waiterAuthMiddleware.js';
import type { AuthDependencies } from '../../_lib/authMiddleware.js';
import { validateDocIdOrSend400 } from '../../_lib/docIdValidator.js';

export interface TableDetailsDependencies {
  authDeps?: AuthDependencies;
  db?: {
    doc: (path: string) => {
      get: () => Promise<{ exists: boolean; id: string; data: () => Record<string, unknown> | undefined }>;
    };
  };
}

/**
 * Serverless API endpoint: GET /api/waiter/tables/details?tableId=...
 * Returns sensitive operational details for a specific table to an authorized waiter.
 *
 * Security Invariants:
 * 1. Cryptographically verified Bearer token with live /users/{uid} profile lookup.
 * 2. Strict server-side branch verification. Waiters cannot view details of tables in other branches.
 * 3. Never permits cross-tenant reads.
 * 4. Read-only: Zero table mutations permitted.
 */
export async function handleGetTableDetails(
  req: VercelRequest,
  res: VercelResponse,
  deps?: TableDetailsDependencies
) {
  if (req.method === 'OPTIONS') {
    return res.status(200).end();
  }

  if (req.method !== 'GET') {
    return res.status(405).json({
      error: 'Method Not Allowed. Only GET is permitted.',
      code: 'METHOD_NOT_ALLOWED',
      statusCode: 405,
      timestamp: Date.now(),
    });
  }

  try {
    const rawTableId = req.query.tableId !== undefined ? req.query.tableId : req.query.id;
    const tableId = validateDocIdOrSend400(res, rawTableId, 'tableId', {
      statusCode: 400,
      timestamp: Date.now(),
    });
    if (!tableId) return;

    if (req.query.tenantId !== undefined && req.query.tenantId !== '') {
      if (!validateDocIdOrSend400(res, req.query.tenantId, 'tenantId', { statusCode: 400, timestamp: Date.now() })) {
        return;
      }
    }

    const queryTenantId = typeof req.query.tenantId === 'string' ? req.query.tenantId.trim() : undefined;

    // 1. Authenticate caller and load verified waiter context
    const ctx: VerifiedWaiterContext = await requireActiveWaiterContext(
      req,
      {
        targetTenantId: queryTenantId,
      },
      deps?.authDeps
    );

    const db = deps?.db ?? getAdminDb();
    const tableDocRef = db.doc(`restaurants/${ctx.tenantId}/tables/${tableId}`);
    const tableSnap = await tableDocRef.get();

    if (!tableSnap.exists) {
      return res.status(404).json({
        error: `Table '${tableId}' not found in restaurant.`,
        code: 'TABLE_NOT_FOUND',
        statusCode: 404,
        timestamp: Date.now(),
      });
    }

    const rawData = typeof tableSnap.data === 'function' ? tableSnap.data() : (tableSnap as any).data;
    const data = rawData || {};
    const tableBranchId = (data.branchId as string)?.trim() || '';

    // 2. Strict Branch Verification for sensitive details
    if (ctx.canonicalRole !== 'super_admin' && ctx.canonicalRole !== 'owner') {
      const isUniversal = ctx.assignedBranchIds.includes('*') || ctx.assignedBranchIds.includes('all');
      if (!isUniversal) {
        const matchesBranch = tableBranchId && ctx.assignedBranchIds.some(
          (b) => b.toLowerCase() === tableBranchId.toLowerCase()
        );
        if (!matchesBranch) {
          return res.status(403).json({
            error: 'Forbidden: You are not authorized to view table details for another branch.',
            code: 'BRANCH_ACCESS_DENIED',
            statusCode: 403,
            timestamp: Date.now(),
          });
        }
      }
    }

    const tableNumber = (data.tableNumber || data.number || data.tableName || data.name || tableSnap.id).toString().trim();
    const seatingCapacity = Number(data.seatingCapacity ?? data.capacity ?? 0);
    const seatingTime = data.seatingTime || data.seatedAt || data.occupiedAt || null;

    // 3. Return authorized operational details
    return res.status(200).json({
      success: true,
      table: {
        tableId: tableSnap.id,
        tableNumber,
        tenantId: ctx.tenantId,
        branchId: tableBranchId,
        floor: (data.floor as string)?.trim() || 'Main Floor',
        section: (data.section as string)?.trim() || 'General',
        seatingCapacity: isNaN(seatingCapacity) || seatingCapacity < 0 ? 0 : seatingCapacity,
        status: (data.status || data.tableStatus || 'Available') as string,
        subStatus: (data.subStatus || data.diningStatus || null) as string | null,
        customerName: (data.customerName as string)?.trim() || null,
        customerPhone: (data.customerPhone as string)?.trim() || null,
        activeOrderId: (data.activeOrderId || data.currentOrderId || null) as string | null,
        currentOrderTotal: Number(data.currentOrderTotal || 0),
        guestsCount: Number(data.guestsCount || 0),
        seatingTime: typeof seatingTime === 'string' ? seatingTime : (seatingTime ? new Date(seatingTime).toISOString() : null),
        assignedWaiterId: (data.assignedWaiterId as string)?.trim() || null,
        assignedWaiterName: (data.assignedWaiterName as string)?.trim() || null,
        notes: (data.tableNotes || data.notes || null) as string | null,
        version: typeof data.version === 'number' ? data.version : 1,
      },
      timestamp: Date.now(),
    });
  } catch (err: unknown) {
    return handleWaiterAuthError(res, err);
  }
}

export default async function handler(req: VercelRequest, res: VercelResponse) {
  return handleGetTableDetails(req, res);
}
