import type { VercelRequest, VercelResponse } from '@vercel/node';
import type { Firestore } from 'firebase-admin/firestore';
import { adminDb } from '../../_lib/firebaseAdmin.js';
import {
  requireActiveWaiterContext,
  handleWaiterAuthError,
  type VerifiedWaiterContext,
} from '../../_lib/waiterAuthMiddleware.js';
import type { AuthDependencies } from '../../_lib/authMiddleware.js';
import { validateDocIdOrSend400 } from '../../_lib/docIdValidator.js';
import {
  checkIdempotency,
  saveIdempotency,
  computePayloadHash,
  IDEMPOTENCY_TTL_MILLIS,
} from '../../_lib/idempotencyService.js';

export interface ShiftClockerDependencies {
  authDeps?: AuthDependencies;
  db?: Firestore | any;
}

export type ShiftClockerAction = 'CLOCK_IN' | 'START_BREAK' | 'END_BREAK' | 'CLOCK_OUT';

export default async function handleShiftClocker(
  req: VercelRequest,
  res: VercelResponse,
  deps?: ShiftClockerDependencies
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
    if (body.shiftId !== undefined && body.shiftId !== null && body.shiftId !== '' && !validateDocIdOrSend400(res, body.shiftId, 'shiftId')) return;

    const targetTenantId = typeof body.tenantId === 'string' ? body.tenantId.trim() : undefined;
    const targetBranchId = typeof body.branchId === 'string' ? body.branchId.trim() : undefined;
    const action = String(body.action || '').trim().toUpperCase() as ShiftClockerAction;
    const shiftId = typeof body.shiftId === 'string' ? body.shiftId.trim() : '';

    const idempotencyKey = (typeof body.idempotencyKey === 'string' ? body.idempotencyKey.trim() : '') ||
      (typeof req.headers['x-idempotency-key'] === 'string' ? req.headers['x-idempotency-key'].trim() : '');
    if (idempotencyKey && !validateDocIdOrSend400(res, idempotencyKey, 'idempotencyKey')) return;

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
    const effectiveBranchId = ctx.authorizedBranchId;

    if (!['CLOCK_IN', 'START_BREAK', 'END_BREAK', 'CLOCK_OUT'].includes(action)) {
      return res.status(400).json({
        success: false,
        error: `Invalid action '${body.action}'. Supported: CLOCK_IN, START_BREAK, END_BREAK, CLOCK_OUT.`,
        code: 'INVALID_ACTION',
        statusCode: 400,
        timestamp: Date.now(),
      });
    }

    const payloadHash = computePayloadHash(body);

    // 2. Idempotency Check
    if (idempotencyKey) {
      try {
        const cached = await checkIdempotency(firestore, {
          tenantId,
          idempotencyKey,
          payloadHash,
          actorUid: ctx.waiterUid,
          operation: `SHIFT_${action}`,
          targetTableId: shiftId || 'GENERAL',
        });

        if (cached && cached.isReplay && cached.responseBody) {
          return res.status(cached.statusCode || 200).json({
            ...cached.responseBody,
            idempotencyReplay: true,
          });
        }
      } catch (_: unknown) {}
    }

    const nowIso = new Date().toISOString();
    const nowMillis = Date.now();
    const shiftsCol = firestore.collection(`restaurants/${tenantId}/shifts`);

    if (action === 'CLOCK_IN') {
      // Find if already clocked in with an open shift
      const activeQuery = await shiftsCol
        .where('staffId', '==', ctx.waiterUid)
        .where('status', 'in', ['OPEN', 'ON_BREAK'])
        .get();

      if (!activeQuery.empty) {
        const existingDoc = activeQuery.docs[0];
        const existingData = existingDoc.data();
        return res.status(200).json({
          success: true,
          action: 'CLOCK_IN',
          alreadyClockedIn: true,
          shiftId: existingDoc.id,
          status: existingData.status,
          startTime: existingData.startTime,
          staffName: ctx.waiterDisplayName,
          timestamp: nowMillis,
        });
      }

      const newShiftId = shiftId || `shift_${ctx.waiterUid}_${nowMillis}`;
      const shiftData = {
        id: newShiftId,
        tenantId,
        branchId: effectiveBranchId,
        staffId: ctx.waiterUid,
        staffName: ctx.waiterDisplayName,
        staffEmail: ctx.waiterEmail || '',
        role: ctx.canonicalRole,
        status: 'OPEN',
        startTime: nowIso,
        endTime: null,
        breaks: [],
        createdAt: nowIso,
        updatedAt: nowIso,
      };

      await shiftsCol.doc(newShiftId).set(shiftData);

      const responseData = {
        success: true,
        action: 'CLOCK_IN',
        shiftId: newShiftId,
        status: 'OPEN',
        startTime: nowIso,
        staffName: ctx.waiterDisplayName,
        timestamp: nowMillis,
      };

      if (idempotencyKey) {
        try {
          await saveIdempotency(firestore, {
            idempotencyKey,
            actorUid: ctx.waiterUid,
            actorRole: ctx.canonicalRole,
            tenantId,
            branchId: effectiveBranchId,
            operation: `SHIFT_${action}`,
            targetTableId: newShiftId,
            payloadHash,
            statusCode: 200,
            responseBody: responseData,
            createdAt: nowIso,
            expiresAt: new Date(nowMillis + IDEMPOTENCY_TTL_MILLIS).toISOString(),
            expiresAtMillis: nowMillis + IDEMPOTENCY_TTL_MILLIS,
          });
        } catch (_: unknown) {}
      }

      return res.status(200).json(responseData);
    }

    // For START_BREAK, END_BREAK, CLOCK_OUT: Locate active shift
    let targetShiftDoc: any = null;
    let targetShiftId = shiftId;

    if (targetShiftId) {
      const snap = await shiftsCol.doc(targetShiftId).get();
      if (snap.exists) targetShiftDoc = snap;
    }

    if (!targetShiftDoc) {
      const activeQuery = await shiftsCol
        .where('staffId', '==', ctx.waiterUid)
        .where('status', 'in', ['OPEN', 'ON_BREAK'])
        .get();

      if (!activeQuery.empty) {
        targetShiftDoc = activeQuery.docs[0];
        targetShiftId = targetShiftDoc.id;
      }
    }

    if (!targetShiftDoc || (typeof targetShiftDoc.exists === 'boolean' && !targetShiftDoc.exists)) {
      return res.status(404).json({
        success: false,
        error: 'No active shift found. Please clock in first.',
        code: 'NO_ACTIVE_SHIFT',
        statusCode: 404,
        timestamp: nowMillis,
      });
    }

    const shiftData = targetShiftDoc.data();
    const breaks = Array.isArray(shiftData.breaks) ? [...shiftData.breaks] : [];

    if (action === 'START_BREAK') {
      if (shiftData.status === 'ON_BREAK') {
        return res.status(400).json({
          success: false,
          error: 'Staff member is already on break.',
          code: 'ALREADY_ON_BREAK',
          statusCode: 400,
          timestamp: nowMillis,
        });
      }

      breaks.push({ startTime: nowIso, endTime: null });
      await shiftsCol.doc(targetShiftId).update({
        status: 'ON_BREAK',
        breaks,
        updatedAt: nowIso,
      });

      const responseData = {
        success: true,
        action: 'START_BREAK',
        shiftId: targetShiftId,
        status: 'ON_BREAK',
        breakStartTime: nowIso,
        timestamp: nowMillis,
      };

      return res.status(200).json(responseData);
    }

    if (action === 'END_BREAK') {
      if (shiftData.status !== 'ON_BREAK') {
        return res.status(400).json({
          success: false,
          error: 'Staff member is not currently on break.',
          code: 'NOT_ON_BREAK',
          statusCode: 400,
          timestamp: nowMillis,
        });
      }

      if (breaks.length > 0) {
        const lastIdx = breaks.length - 1;
        breaks[lastIdx] = { ...breaks[lastIdx], endTime: nowIso };
      }

      await shiftsCol.doc(targetShiftId).update({
        status: 'OPEN',
        breaks,
        updatedAt: nowIso,
      });

      const responseData = {
        success: true,
        action: 'END_BREAK',
        shiftId: targetShiftId,
        status: 'OPEN',
        breakEndTime: nowIso,
        timestamp: nowMillis,
      };

      return res.status(200).json(responseData);
    }

    if (action === 'CLOCK_OUT') {
      // Check if waiter has open assigned tables
      const openTablesSnap = await firestore
        .collection(`restaurants/${tenantId}/tables`)
        .where('assignedWaiterId', '==', ctx.waiterUid)
        .where('status', '==', 'OCCUPIED')
        .get();

      if (!openTablesSnap.empty) {
        return res.status(400).json({
          success: false,
          error: `Cannot clock out: You have ${openTablesSnap.docs.length} active occupied table(s). Please transfer or settle them first.`,
          code: 'OPEN_TABLES_REMAIN',
          openTablesCount: openTablesSnap.docs.length,
          statusCode: 400,
          timestamp: nowMillis,
        });
      }

      if (shiftData.status === 'ON_BREAK' && breaks.length > 0) {
        const lastIdx = breaks.length - 1;
        breaks[lastIdx] = { ...breaks[lastIdx], endTime: nowIso };
      }

      await shiftsCol.doc(targetShiftId).update({
        status: 'CLOSED',
        endTime: nowIso,
        breaks,
        updatedAt: nowIso,
      });

      const responseData = {
        success: true,
        action: 'CLOCK_OUT',
        shiftId: targetShiftId,
        status: 'CLOSED',
        endTime: nowIso,
        timestamp: nowMillis,
      };

      return res.status(200).json(responseData);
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
