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
import type { Firestore, DocumentSnapshot } from 'firebase-admin/firestore';
import { assertValidDocId, DocumentIdValidationError } from '../../_lib/docIdValidator.js';

export interface OccupyTableDependencies {
  authDeps?: AuthDependencies;
  db?: Firestore;
}

export default async function handleOccupyTable(
  req: VercelRequest,
  res: VercelResponse,
  deps?: OccupyTableDependencies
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

    let tableId: string;
    let reservationId: string | null = null;
    try {
      tableId = assertValidDocId(rawTableId, 'tableId');
      if (body.reservationId !== undefined && body.reservationId !== null && body.reservationId !== '') {
        reservationId = assertValidDocId(body.reservationId, 'reservationId');
      }
      if (req.query.tenantId !== undefined && req.query.tenantId !== '') {
        assertValidDocId(req.query.tenantId, 'tenantId');
      }
    } catch (idErr) {
      if (idErr instanceof DocumentIdValidationError) {
        throw new MutationError('INVALID_DOCUMENT_ID', idErr.message, 400);
      }
      throw idErr;
    }

    const guestsCount = Number(body.guestsCount ?? 2);
    const customerName = typeof body.customerName === 'string' ? body.customerName.trim() : '';
    const tableNotes = typeof body.tableNotes === 'string' ? body.tableNotes.trim() : '';
    const managerOverride = Boolean(body.managerOverride);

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

    if (isNaN(guestsCount) || guestsCount < 1) {
      throw new MutationError('INVALID_GUESTS_COUNT', 'guestsCount must be an integer greater than or equal to 1.', 400);
    }

    const isManagement = ctx.canonicalRole === 'manager' || ctx.canonicalRole === 'owner' || ctx.canonicalRole === 'super_admin';

    // Never trust client-supplied managerOverride without independent server role validation
    if (managerOverride && !isManagement) {
      throw new MutationError(
        'INSUFFICIENT_ROLE_FOR_OVERRIDE',
        'Manager override requires manager, owner, or super_admin privileges.',
        403,
        { requiredRoles: ['manager', 'owner', 'super_admin'], actualRole: ctx.canonicalRole }
      );
    }

    const overrideReason = typeof body.overrideReason === 'string' && body.overrideReason.trim()
      ? body.overrideReason.trim()
      : (managerOverride ? (typeof body.tableNotes === 'string' && body.tableNotes.trim() ? body.tableNotes.trim() : 'Capacity override authorized by management') : null);

    // 2. Execute mutation within OCC & Idempotency transaction
    const result = await executeTableMutation(
      {
        ctx,
        tableId,
        operation: 'OCCUPY_TABLE',
        idempotencyKey,
        expectedVersion,
        rawPayload: body,
        mutate: async (tableData, tx, currentVersion) => {
          const currentStatus = String(tableData.status || '').toLowerCase().trim();
          const capacity = Number(tableData.seatingCapacity ?? tableData.capacity ?? 0);

          // Capacity check: strictly enforce capacity unless caller has validated management authority
          if (capacity > 0 && guestsCount > capacity) {
            if (!managerOverride) {
              throw new MutationError(
                'EXCEEDS_SEATING_CAPACITY',
                `Guest count (${guestsCount}) exceeds table capacity (${capacity}). Manager override required.`,
                400,
                { seatingCapacity: capacity, requestedGuests: guestsCount }
              );
            }
            if (!isManagement) {
              throw new MutationError(
                'INSUFFICIENT_ROLE_FOR_OVERRIDE',
                'Manager override requires manager, owner, or super_admin privileges.',
                403,
                { requiredRoles: ['manager', 'owner', 'super_admin'], actualRole: ctx.canonicalRole }
              );
            }
          }

          // Precondition: Table must be available, empty, or reserved for this booking
          const isAvailable = currentStatus === 'available' || currentStatus === 'empty' || currentStatus === '';
          const isReserved = currentStatus === 'reserved';

          if (!isAvailable && !isReserved) {
            throw new MutationError(
              'TABLE_NOT_AVAILABLE',
              `Cannot seat table "${tableId}": current status is "${tableData.status}". Only Available or Reserved tables can be seated.`,
              409,
              { currentStatus: tableData.status }
            );
          }

          const nowIso = new Date().toISOString();
          const datePart = nowIso.slice(0, 10).replace(/-/g, '');
          const randPart = Math.random().toString(36).substring(2, 8).toUpperCase();
          const sessionId = `SES-${datePart}-${randPart}`;

          // Task 7: Strict Atomic Reservation Verification & Check-in
          if (reservationId) {
            const db = deps?.db ?? ((tx as any)._firestore || (tx as any).firestore);
            if (!db) {
              throw new MutationError('INTERNAL_ERROR', 'Database reference unavailable for reservation update.', 500);
            }
            const resRef = db
              .collection('restaurants')
              .doc(ctx.tenantId)
              .collection('reservations')
              .doc(reservationId);
            const resSnap = (await tx.get(resRef)) as unknown as DocumentSnapshot;
            if (!resSnap.exists) {
              throw new MutationError(
                'RESERVATION_NOT_FOUND',
                `Reservation "${reservationId}" not found in restaurant.`,
                404,
                { reservationId }
              );
            }

            const resData = (resSnap.data() as Record<string, unknown>) || {};

            // Verify tenant membership
            const resTenant = (resData.tenantId as string)?.trim() || (resData.restaurantId as string)?.trim() || '';
            if (resTenant && resTenant !== ctx.tenantId) {
              throw new MutationError('CROSS_TENANT_RESERVATION', 'Reservation belongs to a different restaurant.', 403);
            }

            // Verify branch membership
            const resBranch = (resData.branchId as string)?.trim() || '';
            const tableBranch = (tableData.branchId as string)?.trim() || '';
            if (resBranch && tableBranch && resBranch.toLowerCase() !== tableBranch.toLowerCase()) {
              throw new MutationError(
                'RESERVATION_BRANCH_MISMATCH',
                `Reservation is for branch "${resBranch}", but table is in branch "${tableBranch}".`,
                400,
                { reservationBranch: resBranch, tableBranch }
              );
            }

            // Check reservation lifecycle status
            const rawResStatus = String(resData.status || '').toLowerCase().trim();
            if (rawResStatus === 'cancelled' || rawResStatus === 'canceled' || rawResStatus === 'rejected' || rawResStatus === 'no_show' || rawResStatus === 'noshow') {
              throw new MutationError(
                'RESERVATION_CANCELLED',
                `Cannot seat cancelled reservation "${reservationId}" (status: "${resData.status}").`,
                400,
                { reservationStatus: resData.status }
              );
            }

            if (rawResStatus === 'seated' || rawResStatus === 'completed' || rawResStatus === 'fulfilled') {
              throw new MutationError(
                'RESERVATION_ALREADY_SEATED',
                `Reservation "${reservationId}" is already marked as ${resData.status}. Duplicate check-in is not permitted.`,
                409,
                { reservationStatus: resData.status }
              );
            }

            const eligibleStatuses = ['pending', 'confirmed', 'waiting', 'arrived', 'booked', 'active'];
            if (!eligibleStatuses.includes(rawResStatus)) {
              throw new MutationError(
                'RESERVATION_NOT_ELIGIBLE',
                `Reservation "${reservationId}" is not in an eligible seating status (status: "${resData.status}").`,
                400,
                { reservationStatus: resData.status }
              );
            }

            // Atomically update reservation status to Seated
            tx.update(resRef, {
              status: 'Seated',
              reservationStatus: 'Seated',
              seatedAt: nowIso,
              assignedTableId: tableId,
              assignedTableNumber: tableData.tableNumber || tableData.number || tableId,
              assignedWaiterId: ctx.waiterUid,
              assignedWaiterName: ctx.waiterDisplayName,
              updatedAt: nowIso,
            });
          }

          const patch = {
            status: 'occupied',
            tableStatus: 'Occupied',
            subStatus: 'seated',
            diningStatus: 'seated',
            customerPresent: true,
            guestsCount,
            customerName: customerName || (tableData.customerName as string) || 'Guest Diner',
            tableNotes: tableNotes || (tableData.tableNotes as string) || '',
            sessionId,
            seatedAt: nowIso,
            occupiedAt: nowIso,
            assignedWaiterId: ctx.waiterUid,
            assignedWaiterName: ctx.waiterDisplayName,
            activeOrderId: null,
            currentOrderId: null,
          };

          const responseBody = {
            success: true,
            tableId,
            status: 'Occupied',
            subStatus: 'SEATED',
            sessionId,
            guestsCount,
            assignedWaiterId: ctx.waiterUid,
            assignedWaiterName: ctx.waiterDisplayName,
            version: currentVersion + 1,
            seatedAt: nowIso,
          };

          return {
            patch,
            responseBody,
            auditAction: 'SEAT_TABLE',
            auditMetadata: {
              sessionId,
              guestsCount,
              customerName,
              reservationId,
              managerOverride: Boolean(managerOverride && isManagement),
              managerOverrideRole: (managerOverride && isManagement) ? ctx.canonicalRole : null,
              managerOverrideReason: (managerOverride && isManagement) ? overrideReason : null,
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
