import type { VercelRequest, VercelResponse } from '@vercel/node';
import { getAdminDb } from '../../_lib/firebaseAdmin.js';
import {
  requireActiveWaiterContext,
  handleWaiterAuthError,
  type VerifiedWaiterContext,
} from '../../_lib/waiterAuthMiddleware.js';
import type { AuthDependencies } from '../../_lib/authMiddleware.js';

export interface StructuralTableResponse {
  id: string;
  tableNumber: string;
  tenantId: string;
  branchId: string;
  floor: string;
  section: string;
  seatingCapacity: number;
  status: string;
  subStatus: string | null;
  assignedWaiterId: string | null;
  assignedWaiterName: string | null;
  guestsCount: number;
  seatingTime: string | null;
  hasActiveOrder: boolean;
  qrCodeUrl: string | null;
  lastResetAt?: string | null;
  isActive: boolean;
  version: number;
}

export interface TableListDependencies {
  authDeps?: AuthDependencies;
  db?: {
    collection: (path: string) => {
      get: () => Promise<{ docs: Array<{ id: string; data: () => Record<string, unknown> }> }>;
    };
  };
}

/**
 * Serverless API endpoint: GET /api/waiter/tables
 * Returns branch-scoped, sanitized structural table documents for the dining floor.
 *
 * Security Invariants:
 * 1. Cryptographically verified Bearer token with live /users/{uid} profile lookup.
 * 2. Strict server-side branch verification (client branch filter is never trusted).
 * 3. Strips sensitive customer PII (phone number) and financial order totals.
 * 4. Filters out archived and inactive tables.
 */
export async function handleGetTables(
  req: VercelRequest,
  res: VercelResponse,
  deps?: TableListDependencies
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
    const queryTenantId = typeof req.query.tenantId === 'string' ? req.query.tenantId.trim() : undefined;
    const queryBranchId = typeof req.query.branchId === 'string' ? req.query.branchId.trim() : undefined;

    // 1. Authorize active waiter context with server-side branch verification
    const ctx: VerifiedWaiterContext = await requireActiveWaiterContext(
      req,
      {
        targetTenantId: queryTenantId,
        targetBranchId: queryBranchId,
      },
      deps?.authDeps
    );

    const db = deps?.db ?? getAdminDb();
    const tablesColRef = db.collection(`restaurants/${ctx.tenantId}/tables`);

    // 2. Fetch tables using Admin SDK
    const snapshot = await tablesColRef.get();

    const structuralTables: StructuralTableResponse[] = [];
    const filterBranchId = ctx.authorizedBranchId;

    for (const doc of snapshot.docs) {
      const data = doc.data();

      // Check archived/inactive status
      const isArchived = data.isArchived === true || data.archived === true;
      const isActive = data.isActive !== false;
      const rawStatus = (data.status || data.tableStatus || '').toString().toLowerCase();
      if (isArchived || !isActive || rawStatus === 'disabled' || rawStatus === 'archived') {
        continue;
      }

      const tableBranchId = (data.branchId as string)?.trim() || '';

      // Enforce branch isolation server-side
      if (filterBranchId !== '*' && filterBranchId !== 'all') {
        if (!tableBranchId || tableBranchId.toLowerCase() !== filterBranchId.toLowerCase()) {
          continue; // Omit cross-branch tables completely
        }
      }

      const tableNumber = (data.tableNumber || data.number || data.tableName || data.name || doc.id).toString().trim();
      const seatingCapacity = Number(data.seatingCapacity ?? data.capacity ?? 0);
      const safeCapacity = isNaN(seatingCapacity) || seatingCapacity < 0 ? 0 : seatingCapacity;

      const rawSubStatus = (data.subStatus || data.diningStatus || '').toString().trim();
      const rawSubLower = rawSubStatus.toLowerCase();
      const hasActiveOrder = Boolean(
        data.activeOrderId ||
        data.currentOrderId ||
        (rawStatus === 'occupied' && (data.customerPresent === true || (data.guestsCount || 0) > 0))
      );

      // Reconcile tables whose subStatus/activeOrderId indicates an active diner even if status lagged behind
      const isEffectivelyOccupied =
        (rawStatus === 'available' || rawStatus === 'empty' || rawStatus === '') &&
        (hasActiveOrder ||
          ['seated', 'ordered', 'ordering', 'dining', 'bill_requested'].includes(rawSubLower));

      const effectiveStatus = isEffectivelyOccupied
        ? 'Occupied'
        : ((data.status || data.tableStatus || 'Available') as string);

      const seatingTime = data.seatingTime || data.seatedAt || data.occupiedAt || null;
      const lastResetAtRaw = data.cleaningCompletedAt || data.billPaidAt || data.availableSince || null;

      // 3. Construct sanitized structural payload (Zero Customer Phone, Zero Revenue Totals)
      structuralTables.push({
        id: doc.id,
        tableNumber,
        tenantId: ctx.tenantId,
        branchId: tableBranchId || ctx.authorizedBranchId,
        floor: (data.floor as string)?.trim() || 'Main Floor',
        section: (data.section as string)?.trim() || 'General',
        seatingCapacity: safeCapacity,
        status: effectiveStatus,
        subStatus: rawSubStatus || null,
        assignedWaiterId: (data.assignedWaiterId as string)?.trim() || null,
        assignedWaiterName: (data.assignedWaiterName as string)?.trim() || null,
        guestsCount: Number(data.guestsCount || 0),
        seatingTime: typeof seatingTime === 'string' ? seatingTime : (seatingTime ? new Date(seatingTime).toISOString() : null),
        hasActiveOrder,
        qrCodeUrl: (data.qrCodeUrl as string)?.trim() || null,
        lastResetAt: typeof lastResetAtRaw === 'string' ? lastResetAtRaw : null,
        isActive: true,
        version: typeof data.version === 'number' ? data.version : 1,
      });
    }

    return res.status(200).json({
      success: true,
      tenantId: ctx.tenantId,
      branchId: ctx.authorizedBranchId,
      count: structuralTables.length,
      tables: structuralTables,
      timestamp: Date.now(),
    });
  } catch (err: unknown) {
    return handleWaiterAuthError(res, err);
  }
}

export default async function handler(req: VercelRequest, res: VercelResponse) {
  return handleGetTables(req, res);
}
