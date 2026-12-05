import type { VercelRequest, VercelResponse } from '@vercel/node';
import type { Firestore } from 'firebase-admin/firestore';
import { adminDb } from '../../_lib/firebaseAdmin.js';
import {
  requireActiveWaiterContext,
  handleWaiterAuthError,
  type VerifiedWaiterContext,
} from '../../_lib/waiterAuthMiddleware.js';
import type { AuthDependencies } from '../../_lib/authMiddleware.js';
import { isValidDocId, validateDocIdOrSend400 } from '../../_lib/docIdValidator.js';

export interface ShiftHandoverDependencies {
  authDeps?: AuthDependencies;
  db?: Firestore | any;
}

export type HandoverAction = 'REQUEST_HANDOVER' | 'ACCEPT_HANDOVER' | 'REJECT_HANDOVER';

export default async function handleShiftHandover(
  req: VercelRequest,
  res: VercelResponse,
  deps?: ShiftHandoverDependencies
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
    const firestore = deps?.db || adminDb;
    const body = req.body || {};

    if (body.tenantId !== undefined && body.tenantId !== null && body.tenantId !== '' && !validateDocIdOrSend400(res, body.tenantId, 'tenantId')) return;
    if (body.branchId !== undefined && body.branchId !== null && body.branchId !== '' && !validateDocIdOrSend400(res, body.branchId, 'branchId')) return;
    if (body.handoverId !== undefined && body.handoverId !== null && body.handoverId !== '' && !validateDocIdOrSend400(res, body.handoverId, 'handoverId')) return;
    if (body.targetStaffId !== undefined && body.targetStaffId !== null && body.targetStaffId !== '' && !validateDocIdOrSend400(res, body.targetStaffId, 'targetStaffId')) return;

    const targetTenantId = typeof body.tenantId === 'string' ? body.tenantId.trim() : undefined;
    const targetBranchId = typeof body.branchId === 'string' ? body.branchId.trim() : undefined;
    const action = String(body.action || '').trim().toUpperCase() as HandoverAction;
    const handoverId = typeof body.handoverId === 'string' ? body.handoverId.trim() : '';
    const targetStaffId = typeof body.targetStaffId === 'string' ? body.targetStaffId.trim() : '';
    const targetStaffName = typeof body.targetStaffName === 'string' ? body.targetStaffName.trim() : '';
    const notes = typeof body.notes === 'string' ? body.notes.trim() : '';

    // 1. Authenticate caller (waiter, captain, manager, owner, super_admin)
    const ctx: VerifiedWaiterContext = await requireActiveWaiterContext(
      req,
      {
        targetTenantId,
        targetBranchId,
        allowedRoles: ['waiter', 'captain', 'manager', 'owner', 'super_admin'],
      },
      deps?.authDeps
    );

    const tenantId = ctx.tenantId;
    const nowIso = new Date().toISOString();
    const nowMillis = Date.now();
    const handoversCol = firestore.collection(`restaurants/${tenantId}/handovers`);

    if (!['REQUEST_HANDOVER', 'ACCEPT_HANDOVER', 'REJECT_HANDOVER'].includes(action)) {
      return res.status(400).json({
        success: false,
        error: `Invalid action '${body.action}'. Supported: REQUEST_HANDOVER, ACCEPT_HANDOVER, REJECT_HANDOVER.`,
        code: 'INVALID_ACTION',
        statusCode: 400,
        timestamp: nowMillis,
      });
    }

    if (action === 'REQUEST_HANDOVER') {
      if (!targetStaffId) {
        return res.status(400).json({
          success: false,
          error: 'targetStaffId is required to request table handover.',
          code: 'MISSING_TARGET_STAFF',
          statusCode: 400,
          timestamp: nowMillis,
        });
      }

      if (targetStaffId === ctx.waiterUid) {
        return res.status(400).json({
          success: false,
          error: 'Cannot hand over tables to yourself.',
          code: 'SELF_HANDOVER_FORBIDDEN',
          statusCode: 400,
          timestamp: nowMillis,
        });
      }

      // Query active tables assigned to caller
      const tablesSnap = await firestore
        .collection(`restaurants/${tenantId}/tables`)
        .where('assignedWaiterId', '==', ctx.waiterUid)
        .get();

      const tableIds: string[] = [];
      tablesSnap.forEach((doc: any) => tableIds.push(doc.id));

      // Query active orders for these tables
      const orderIds: string[] = [];
      if (tableIds.length > 0) {
        const ordersSnap = await firestore
          .collection(`restaurants/${tenantId}/orders`)
          .where('waiterId', '==', ctx.waiterUid)
          .where('status', 'in', ['PLACED', 'PREPARING', 'READY'])
          .get();
        ordersSnap.forEach((doc: any) => orderIds.push(doc.id));
      }

      const newHandoverId = handoverId || `handover_${nowMillis}_${ctx.waiterUid.substring(0, 6)}`;
      const handoverDoc = {
        id: newHandoverId,
        handoverBy: ctx.waiterUid,
        handoverByName: ctx.waiterDisplayName,
        handoverTo: targetStaffId,
        handoverToName: targetStaffName || 'Oncoming Staff',
        handoverTime: nowIso,
        handoverReason: notes || 'Shift change table transfer',
        status: 'Pending',
        tablesCount: tableIds.length,
        ordersCount: orderIds.length,
        requestsCount: 0,
        tableIds,
        orderIds,
        requestIds: [],
        createdAt: nowIso,
        updatedAt: nowIso,
      };

      await handoversCol.doc(newHandoverId).set(handoverDoc);

      return res.status(200).json({
        success: true,
        action: 'REQUEST_HANDOVER',
        handoverId: newHandoverId,
        status: 'Pending',
        handoverBy: ctx.waiterDisplayName,
        handoverTo: targetStaffName || targetStaffId,
        tablesCount: tableIds.length,
        ordersCount: orderIds.length,
        tableIds,
        timestamp: nowMillis,
      });
    }

    if (action === 'ACCEPT_HANDOVER' || action === 'REJECT_HANDOVER') {
      if (!handoverId) {
        return res.status(400).json({
          success: false,
          error: 'handoverId is required.',
          code: 'MISSING_HANDOVER_ID',
          statusCode: 400,
          timestamp: nowMillis,
        });
      }

      const handoverRef = handoversCol.doc(handoverId);
      const snap = await handoverRef.get();

      if (!snap.exists) {
        return res.status(404).json({
          success: false,
          error: `Handover document '${handoverId}' not found.`,
          code: 'HANDOVER_NOT_FOUND',
          statusCode: 404,
          timestamp: nowMillis,
        });
      }

      const data = snap.data() || {};
      const targetRecipientId = (data.handoverTo as string)?.trim() || '';

      const isManagement = ctx.canonicalRole === 'manager' || ctx.canonicalRole === 'owner' || ctx.canonicalRole === 'super_admin';
      if (targetRecipientId !== ctx.waiterUid && !isManagement) {
        return res.status(403).json({
          success: false,
          error: 'Forbidden: You are not the designated recipient of this handover request.',
          code: 'UNAUTHORIZED_HANDOVER_RECIPIENT',
          statusCode: 403,
          timestamp: nowMillis,
        });
      }

      if (data.status !== 'Pending') {
        return res.status(400).json({
          success: false,
          error: `Handover '${handoverId}' is already '${data.status}'.`,
          code: 'HANDOVER_ALREADY_RESOLVED',
          currentStatus: data.status,
          statusCode: 400,
          timestamp: nowMillis,
        });
      }

      if (action === 'REJECT_HANDOVER') {
        await handoverRef.update({
          status: 'Rejected',
          rejectionReason: notes || 'Rejected by staff member',
          rejectedAt: nowIso,
          updatedAt: nowIso,
        });

        return res.status(200).json({
          success: true,
          action: 'REJECT_HANDOVER',
          handoverId,
          status: 'Rejected',
          timestamp: nowMillis,
        });
      }

      // ACCEPT_HANDOVER: Reassign all tables to accepting waiter
      const tableIds = Array.isArray(data.tableIds) ? data.tableIds : [];
      for (const tId of tableIds) {
        if (!isValidDocId(tId)) continue;
        try {
          const tRef = firestore.collection(`restaurants/${tenantId}/tables`).doc(tId);
          await tRef.update({
            assignedWaiterId: ctx.waiterUid,
            assignedWaiterName: ctx.waiterDisplayName,
            updatedAt: nowIso,
          });
        } catch (_: unknown) {}
      }

      await handoverRef.update({
        status: 'Accepted',
        acceptedAt: nowIso,
        actualAcceptedBy: ctx.waiterUid,
        actualAcceptedByName: ctx.waiterDisplayName,
        updatedAt: nowIso,
      });

      return res.status(200).json({
        success: true,
        action: 'ACCEPT_HANDOVER',
        handoverId,
        status: 'Accepted',
        reassignedTablesCount: tableIds.length,
        assignedTo: ctx.waiterDisplayName,
        timestamp: nowMillis,
      });
    }

    return res.status(400).json({
      success: false,
      error: 'Unhandled action.',
      code: 'UNHANDLED_ACTION',
      statusCode: 400,
      timestamp: nowMillis,
    });
  } catch (err: unknown) {
    return handleWaiterAuthError(res, err);
  }
}
