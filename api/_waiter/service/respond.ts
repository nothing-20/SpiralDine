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
import {
  checkIdempotency,
  saveIdempotency,
  computePayloadHash,
  IDEMPOTENCY_TTL_MILLIS,
  IdempotencyConflictError,
  IdempotencyActorMismatchError,
} from '../../_lib/idempotencyService.js';

export interface ServiceRespondDependencies {
  authDeps?: AuthDependencies;
  db?: Firestore | any;
}

export type ServiceAlertAction = 'CLAIM' | 'ACCEPT' | 'RESOLVE' | 'COMPLETE' | 'MARK_DELIVERED' | 'DELIVER_ORDER';

export default async function handleServiceRespond(
  req: VercelRequest,
  res: VercelResponse,
  deps?: ServiceRespondDependencies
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

    const targetTenantId = typeof body.tenantId === 'string' ? body.tenantId.trim() : undefined;
    const targetBranchId = typeof body.branchId === 'string' ? body.branchId.trim() : undefined;

    if (body.tenantId !== undefined && body.tenantId !== '' && !validateDocIdOrSend400(res, body.tenantId, 'tenantId')) return;
    if (body.branchId !== undefined && body.branchId !== '' && !validateDocIdOrSend400(res, body.branchId, 'branchId')) return;
    if (body.alertId !== undefined && body.alertId !== null && body.alertId !== '' && !validateDocIdOrSend400(res, body.alertId, 'alertId')) return;
    if (body.orderId !== undefined && body.orderId !== null && body.orderId !== '' && !validateDocIdOrSend400(res, body.orderId, 'orderId')) return;

    const action = String(body.action || '').trim().toUpperCase() as ServiceAlertAction;
    const alertId = typeof body.alertId === 'string' ? body.alertId.trim() : '';
    const orderId = typeof body.orderId === 'string' ? body.orderId.trim() : '';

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

    // 2. Validate action
    if (!['CLAIM', 'ACCEPT', 'RESOLVE', 'COMPLETE', 'MARK_DELIVERED', 'DELIVER_ORDER'].includes(action)) {
      return res.status(400).json({
        success: false,
        error: `Invalid action '${body.action}'. Supported actions: CLAIM, RESOLVE, MARK_DELIVERED.`,
        code: 'INVALID_ACTION',
        statusCode: 400,
        timestamp: Date.now(),
      });
    }

    const payloadHash = computePayloadHash(body);

    // 3. Idempotency Check
    if (idempotencyKey) {
      try {
        const cached = await checkIdempotency(firestore, {
          tenantId,
          idempotencyKey,
          payloadHash,
          actorUid: ctx.waiterUid,
          operation: `SERVICE_${action}`,
          targetTableId: alertId || orderId || 'GENERAL',
        });

        if (cached && cached.isReplay && cached.responseBody) {
          return res.status(cached.statusCode || 200).json({
            ...cached.responseBody,
            idempotencyReplay: true,
          });
        }
      } catch (err: unknown) {
        if (err instanceof IdempotencyConflictError || err instanceof IdempotencyActorMismatchError) {
          return res.status(409).json({
            success: false,
            error: (err as Error).message,
            code: 'IDEMPOTENCY_CONFLICT',
            statusCode: 409,
            timestamp: Date.now(),
          });
        }
      }
    }

    const timestamp = new Date().toISOString();

    // 4. Handle Actions
    if (action === 'CLAIM' || action === 'ACCEPT') {
      if (!alertId) {
        return res.status(400).json({
          success: false,
          error: 'alertId is required for CLAIM action.',
          code: 'MISSING_ALERT_ID',
          statusCode: 400,
          timestamp: Date.now(),
        });
      }

      const reqRef = firestore.collection(`restaurants/${tenantId}/waiterRequests`).doc(alertId);
      const reqSnap = await reqRef.get();

      if (!reqSnap.exists) {
        return res.status(404).json({
          success: false,
          error: `Assistance request '${alertId}' not found.`,
          code: 'ALERT_NOT_FOUND',
          statusCode: 404,
          timestamp: Date.now(),
        });
      }

      const alertData = reqSnap.data() || {};
      const currentClaimedById = (alertData.acceptedById || alertData.claimedById || '') as string;
      const currentClaimedBy = (alertData.acceptedBy || alertData.claimedBy || '') as string;
      const currentStatus = String(alertData.status || '').trim().toLowerCase();

      // Race condition protection: If already claimed by another waiter
      if (
        (currentStatus === 'accepted' || currentStatus === 'in_progress') &&
        currentClaimedById &&
        currentClaimedById !== ctx.waiterUid
      ) {
        return res.status(409).json({
          success: false,
          error: `Alert has already been claimed by ${currentClaimedBy || 'another waiter'}.`,
          code: 'ALERT_ALREADY_CLAIMED',
          claimedBy: currentClaimedBy,
          claimedById: currentClaimedById,
          statusCode: 409,
          timestamp: Date.now(),
        });
      }

      await reqRef.update({
        status: 'Accepted',
        acceptedBy: ctx.waiterDisplayName,
        acceptedById: ctx.waiterUid,
        acceptedAt: timestamp,
        claimedBy: ctx.waiterDisplayName,
        claimedById: ctx.waiterUid,
        claimedAt: timestamp,
        updatedAt: timestamp,
      });

      const responseData = {
        success: true,
        action: 'CLAIM',
        alertId,
        status: 'Accepted',
        tableId: alertData.tableId || '',
        tableNumber: alertData.tableNumber || '',
        claimedBy: ctx.waiterDisplayName,
        claimedById: ctx.waiterUid,
        claimedAt: timestamp,
        timestamp: Date.now(),
      };

      if (idempotencyKey) {
        try {
          const now = Date.now();
          await saveIdempotency(firestore, {
            idempotencyKey,
            actorUid: ctx.waiterUid,
            actorRole: ctx.canonicalRole,
            tenantId,
            branchId: ctx.authorizedBranchId,
            operation: `SERVICE_${action}`,
            targetTableId: alertId,
            payloadHash,
            statusCode: 200,
            responseBody: responseData,
            createdAt: timestamp,
            expiresAt: new Date(now + IDEMPOTENCY_TTL_MILLIS).toISOString(),
            expiresAtMillis: now + IDEMPOTENCY_TTL_MILLIS,
          });
        } catch (_: unknown) {}
      }

      return res.status(200).json(responseData);
    }

    if (action === 'RESOLVE' || action === 'COMPLETE') {
      if (!alertId) {
        return res.status(400).json({
          success: false,
          error: 'alertId is required for RESOLVE action.',
          code: 'MISSING_ALERT_ID',
          statusCode: 400,
          timestamp: Date.now(),
        });
      }

      const reqRef = firestore.collection(`restaurants/${tenantId}/waiterRequests`).doc(alertId);
      const reqSnap = await reqRef.get();

      if (!reqSnap.exists) {
        return res.status(404).json({
          success: false,
          error: `Assistance request '${alertId}' not found.`,
          code: 'ALERT_NOT_FOUND',
          statusCode: 404,
          timestamp: Date.now(),
        });
      }

      const alertData = reqSnap.data() || {};
      const tableId = (alertData.tableId as string)?.trim() || '';

      await reqRef.update({
        status: 'Completed',
        resolvedBy: ctx.waiterDisplayName,
        resolvedById: ctx.waiterUid,
        resolvedAt: timestamp,
        updatedAt: timestamp,
      });

      // Clear table document alert indicator if no remaining active alerts for this table
      if (tableId) {
        try {
          const allReqsSnap = await firestore
            .collection(`restaurants/${tenantId}/waiterRequests`)
            .where('tableId', '==', tableId)
            .get();

          let hasRemainingActive = false;
          allReqsSnap.forEach((doc: any) => {
            if (doc.id === alertId) return;
            const st = String(doc.data().status || '').trim().toLowerCase();
            if (st !== 'completed' && st !== 'cancelled' && st !== 'rejected' && st !== 'resolved') {
              hasRemainingActive = true;
            }
          });

          if (!hasRemainingActive && isValidDocId(tableId)) {
            const tableRef = firestore.collection(`restaurants/${tenantId}/tables`).doc(tableId);
            const tableSnap = await tableRef.get();
            if (tableSnap.exists) {
              await tableRef.update({
                hasActiveAlert: false,
                activeAlertTypes: [],
                updatedAt: timestamp,
              });
            }
          }
        } catch (_: unknown) {}
      }

      const responseData = {
        success: true,
        action: 'RESOLVE',
        alertId,
        status: 'Completed',
        tableId,
        tableNumber: alertData.tableNumber || '',
        resolvedBy: ctx.waiterDisplayName,
        resolvedById: ctx.waiterUid,
        resolvedAt: timestamp,
        timestamp: Date.now(),
      };

      if (idempotencyKey) {
        try {
          const now = Date.now();
          await saveIdempotency(firestore, {
            idempotencyKey,
            actorUid: ctx.waiterUid,
            actorRole: ctx.canonicalRole,
            tenantId,
            branchId: ctx.authorizedBranchId,
            operation: `SERVICE_${action}`,
            targetTableId: alertId,
            payloadHash,
            statusCode: 200,
            responseBody: responseData,
            createdAt: timestamp,
            expiresAt: new Date(now + IDEMPOTENCY_TTL_MILLIS).toISOString(),
            expiresAtMillis: now + IDEMPOTENCY_TTL_MILLIS,
          });
        } catch (_: unknown) {}
      }

      return res.status(200).json(responseData);
    }

    if (action === 'MARK_DELIVERED' || action === 'DELIVER_ORDER') {
      const targetOrderId = orderId || alertId;
      if (!targetOrderId) {
        return res.status(400).json({
          success: false,
          error: 'orderId is required for MARK_DELIVERED action.',
          code: 'MISSING_ORDER_ID',
          statusCode: 400,
          timestamp: Date.now(),
        });
      }

      const orderRef = firestore.collection(`restaurants/${tenantId}/orders`).doc(targetOrderId);
      const orderSnap = await orderRef.get();

      if (!orderSnap.exists) {
        return res.status(404).json({
          success: false,
          error: `Order '${targetOrderId}' not found.`,
          code: 'ORDER_NOT_FOUND',
          statusCode: 404,
          timestamp: Date.now(),
        });
      }

      const orderData = orderSnap.data() || {};
      const currentStatus = String(orderData.status || '').trim().toUpperCase();

      if (currentStatus !== 'READY') {
        return res.status(400).json({
          success: false,
          error: `Order '${targetOrderId}' is in status '${currentStatus}', cannot mark delivered. Must be 'READY'.`,
          code: 'INVALID_ORDER_STATUS',
          currentStatus,
          statusCode: 400,
          timestamp: Date.now(),
        });
      }

      const timelineEvent = {
        type: 'SERVED',
        title: 'Food Served to Table',
        description: `Delivered by Server ${ctx.waiterDisplayName}`,
        timestamp,
        performedBy: ctx.waiterDisplayName,
        waiterId: ctx.waiterUid,
      };

      const existingTimeline = Array.isArray(orderData.timeline) ? orderData.timeline : [];

      await orderRef.update({
        status: 'SERVED',
        servedAt: timestamp,
        deliveredAt: timestamp,
        waiterId: ctx.waiterUid,
        waiterName: ctx.waiterDisplayName,
        timeline: [...existingTimeline, timelineEvent],
        updatedAt: timestamp,
      });

      const responseData = {
        success: true,
        action: 'MARK_DELIVERED',
        orderId: targetOrderId,
        tableId: orderData.tableId || '',
        tableNumber: orderData.tableNumber || '',
        status: 'SERVED',
        deliveredAt: timestamp,
        waiterId: ctx.waiterUid,
        waiterName: ctx.waiterDisplayName,
        timestamp: Date.now(),
      };

      if (idempotencyKey) {
        try {
          const now = Date.now();
          await saveIdempotency(firestore, {
            idempotencyKey,
            actorUid: ctx.waiterUid,
            actorRole: ctx.canonicalRole,
            tenantId,
            branchId: ctx.authorizedBranchId,
            operation: `SERVICE_${action}`,
            targetTableId: targetOrderId,
            payloadHash,
            statusCode: 200,
            responseBody: responseData,
            createdAt: timestamp,
            expiresAt: new Date(now + IDEMPOTENCY_TTL_MILLIS).toISOString(),
            expiresAtMillis: now + IDEMPOTENCY_TTL_MILLIS,
          });
        } catch (_: unknown) {}
      }

      return res.status(200).json(responseData);
    }

    return res.status(400).json({
      success: false,
      error: 'Unhandled action.',
      code: 'UNHANDLED_ACTION',
      statusCode: 400,
      timestamp: Date.now(),
    });
  } catch (err: unknown) {
    return handleWaiterAuthError(res, err);
  }
}
