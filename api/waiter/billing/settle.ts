import type { VercelRequest, VercelResponse } from '@vercel/node';
import type { Firestore } from 'firebase-admin/firestore';
import { adminDb, FieldValue, FirebaseAdminInitError, deepSanitize } from '../../_lib/firebaseAdmin.js';
import { AuthError, handleAuthError, requireAuthenticatedUser, normalizeRole, type AuthDependencies } from '../../_lib/authMiddleware.js';
import { resolveBranchAuthorization } from '../../_lib/waiterAuthMiddleware.js';
import {
  checkIdempotency,
  saveIdempotency,
  computePayloadHash,
  IDEMPOTENCY_TTL_MILLIS,
  IdempotencyConflictError,
  IdempotencyActorMismatchError,
  IdempotencyOperationMismatchError,
  IdempotencyResourceMismatchError,
  IdempotencyExpiredError,
} from '../../_lib/idempotencyService.js';
import type { IBill } from '../../../src/shared/domain/billing/types';

interface SettlePaymentBody {
  tenantId?: unknown;
  branchId?: unknown;
  billId?: unknown;
  orderId?: unknown;
  tableId?: unknown;
  tableNumber?: unknown;
  sessionId?: unknown;
  amountCents?: unknown;
  paymentMethod?: 'cash' | 'upi' | 'card' | 'room_charge';
  coverId?: unknown;
  cashTenderedCents?: unknown;
  cardRef?: unknown;
  cardLast4?: unknown;
  upiTxnRef?: unknown;
  roomNumber?: unknown;
  guestName?: unknown;
  idempotencyKey?: unknown;
  notes?: unknown;
}

const AUTHORIZED_BILLING_ROLES = new Set([
  'waiter',
  'captain',
  'cashier',
  'manager',
  'owner',
  'restaurant_owner',
  'admin',
  'super_admin',
]);

export default async function handler(
  req: VercelRequest,
  res: VercelResponse,
  db?: Firestore | any,
  authDeps?: AuthDependencies
) {
  if (req.method === 'OPTIONS') {
    return res.status(200).end();
  }

  const firestore = db || adminDb;

  if (req.method !== 'POST') {
    return res.status(405).json({ error: 'Method Not Allowed' });
  }

  try {
    const authUser = await requireAuthenticatedUser(
      req,
      {
        allowAnonymous: false,
        checkRevoked: true,
        loadUserProfile: true,
      },
      authDeps
    );

    const body = (req.body || {}) as SettlePaymentBody;
    const cleanTenantId = typeof body.tenantId === 'string' ? body.tenantId.trim() : '';
    const cleanBranchId = typeof body.branchId === 'string' ? body.branchId.trim() : '';
    const cleanBillId = typeof body.billId === 'string' ? body.billId.trim() : '';
    const paymentMethod = body.paymentMethod || 'cash';
    const cleanCoverId = typeof body.coverId === 'string' ? body.coverId.trim() : '';
    const cleanIdempotencyKey = typeof body.idempotencyKey === 'string' ? body.idempotencyKey.trim() : '';
    const requestedAmountCents = Number(body.amountCents) || 0;

    if (!cleanTenantId || !cleanBillId) {
      return res.status(400).json({ error: 'tenantId and billId are required.' });
    }

    if (requestedAmountCents <= 0 || !Number.isInteger(requestedAmountCents)) {
      return res.status(400).json({ error: 'Valid positive integer amountCents is required.' });
    }

    const userRole = normalizeRole(authUser.role);
    if (!userRole || !AUTHORIZED_BILLING_ROLES.has(userRole)) {
      return res.status(403).json({
        error: `Forbidden: Role '${authUser.role || 'unassigned'}' cannot settle payments.`,
        code: 'INSUFFICIENT_ROLE_FOR_SETTLEMENT',
      });
    }

    const branchAuth = resolveBranchAuthorization(
      { branchId: authUser.branchId },
      cleanBranchId || 'main',
      userRole
    );
    if (!branchAuth.isAuthorized) {
      return res.status(403).json({
        error: `Forbidden: Staff not authorized for branch '${cleanBranchId}'.`,
        code: 'BRANCH_ACCESS_DENIED',
      });
    }

    // Idempotency Check
    const payloadHash = computePayloadHash({
      tenantId: cleanTenantId,
      billId: cleanBillId,
      amountCents: requestedAmountCents,
      paymentMethod,
      coverId: cleanCoverId || null,
      idempotencyKey: cleanIdempotencyKey || null,
    });

    if (cleanIdempotencyKey) {
      const existingIdemp = await checkIdempotency(firestore, {
        tenantId: cleanTenantId,
        idempotencyKey: cleanIdempotencyKey,
        actorUid: authUser.uid,
        operation: 'SETTLE_BILL',
        targetTableId: cleanBillId,
        payloadHash,
      });

      if (existingIdemp && existingIdemp.isReplay) {
        return res.status(existingIdemp.statusCode || 200).json({
          ...existingIdemp.responseBody,
          isDuplicate: true,
        });
      }
    }

    const restaurantRef = firestore.collection('restaurants').doc(cleanTenantId);
    const billRef = restaurantRef.collection('bills').doc(cleanBillId);

    // Method-specific validations
    let cashChangeDueCents = 0;
    let resolvedTransactionRef = '';

    if (paymentMethod === 'cash') {
      const cashTenderedCents = Number(body.cashTenderedCents) || requestedAmountCents;
      if (cashTenderedCents < requestedAmountCents) {
        return res.status(400).json({
          error: `Insufficient cash tendered: ${cashTenderedCents} < payable amount ${requestedAmountCents}.`,
          code: 'INSUFFICIENT_CASH_TENDERED',
        });
      }
      cashChangeDueCents = cashTenderedCents - requestedAmountCents;
      resolvedTransactionRef = `CASH-${Date.now().toString(36).toUpperCase()}-${Math.floor(100 + Math.random() * 900)}`;
    } else if (paymentMethod === 'upi') {
      const upiRef = typeof body.upiTxnRef === 'string' ? body.upiTxnRef.trim() : '';
      resolvedTransactionRef = upiRef || `UPI-${Date.now().toString(36).toUpperCase()}`;
    } else if (paymentMethod === 'card') {
      const cardRef = typeof body.cardRef === 'string' ? body.cardRef.trim() : '';
      const last4 = typeof body.cardLast4 === 'string' ? body.cardLast4.trim() : '0000';
      resolvedTransactionRef = cardRef || `CARD-${last4}-${Date.now().toString(36).toUpperCase()}`;
    } else if (paymentMethod === 'room_charge') {
      const roomNum = typeof body.roomNumber === 'string' ? body.roomNumber.trim() : '';
      const guest = typeof body.guestName === 'string' ? body.guestName.trim() : '';
      if (!roomNum) {
        return res.status(400).json({
          error: 'roomNumber is required for Room Charge settlement.',
          code: 'ROOM_NUMBER_REQUIRED',
        });
      }
      resolvedTransactionRef = `ROOM-${roomNum}-${Date.now().toString(36).toUpperCase()}`;
    }

    const nowIso = new Date().toISOString();
    const txId = `TXN-${cleanBillId}-${Date.now()}`;
    const txDocRef = restaurantRef.collection('transactions').doc(txId);

    // Run atomic settlement transaction
    const settlementResult = await firestore.runTransaction(async (tx: any) => {
      const billSnap = await tx.get(billRef);
      if (!billSnap.exists) {
        throw new Error(`Bill ${cleanBillId} does not exist.`);
      }

      const bill = billSnap.data() as IBill;
      if (bill.paymentStatus === 'paid') {
        return {
          alreadySettled: true,
          bill,
          remainingBalanceCents: 0,
        };
      }

      const billTotalCents = Number(bill.total || 0);
      const previouslyPaidCents = Number((bill as any).paidAmountCents || 0);
      const outstandingBeforeCents = Math.max(0, billTotalCents - previouslyPaidCents);

      if (requestedAmountCents > outstandingBeforeCents) {
        throw new Error(
          `Payment amount (${requestedAmountCents}) exceeds remaining bill balance (${outstandingBeforeCents}). Overpayment is prohibited.`
        );
      }

      // Handle split covers if applicable
      let updatedSplits = (bill as any).splits || [];
      if (cleanCoverId && Array.isArray(updatedSplits)) {
        let coverFound = false;
        updatedSplits = updatedSplits.map((cov: any) => {
          if (cov.coverId === cleanCoverId) {
            coverFound = true;
            if (cov.isPaid) {
              throw new Error(`Cover '${cleanCoverId}' has already been paid.`);
            }
            return {
              ...cov,
              isPaid: true,
              paidAmountCents: requestedAmountCents,
              paymentMethod,
              paymentRef: resolvedTransactionRef,
              paidAt: nowIso,
            };
          }
          return cov;
        });
        if (!coverFound) {
          throw new Error(`Cover '${cleanCoverId}' not found in bill splits.`);
        }
      }

      const newPaidTotalCents = previouslyPaidCents + requestedAmountCents;
      const remainingBalanceCents = Math.max(0, billTotalCents - newPaidTotalCents);
      const isFullySettled = remainingBalanceCents === 0;

      // Update payment breakdown
      const breakdown = (bill.paymentMethods as any) || { cash: 0, upi: 0, card: 0, wallet: 0 };
      if (paymentMethod === 'cash') breakdown.cash = (breakdown.cash || 0) + requestedAmountCents;
      else if (paymentMethod === 'upi') breakdown.upi = (breakdown.upi || 0) + requestedAmountCents;
      else if (paymentMethod === 'card') breakdown.card = (breakdown.card || 0) + requestedAmountCents;
      else if (paymentMethod === 'room_charge') breakdown.room_charge = (breakdown.room_charge || 0) + requestedAmountCents;

      const updatedBillData: Record<string, unknown> = {
        paidAmountCents: newPaidTotalCents,
        remainingAmountCents: remainingBalanceCents,
        paymentStatus: isFullySettled ? 'paid' : 'partial',
        paymentMethods: breakdown,
        paymentMethod: isFullySettled ? paymentMethod : (bill.paymentMethod || 'mixed'),
        paidAt: isFullySettled ? nowIso : (bill.paidAt || null),
        transactionRef: resolvedTransactionRef,
        processedBy: authUser.uid,
        processedByName: authUser.email || 'Waiter',
        processedByRole: userRole,
        updatedAt: nowIso,
        splits: updatedSplits,
      };

      tx.update(billRef, updatedBillData);

      // Create transaction ledger record
      tx.set(txDocRef, {
        id: txId,
        transactionId: txId,
        billId: cleanBillId,
        orderId: bill.orderId,
        tenantId: cleanTenantId,
        branchId: cleanBranchId || bill.branchId || 'main',
        tableId: bill.tableId || '',
        tableNumber: bill.tableNumber || '',
        sessionId: bill.sessionId || '',
        coverId: cleanCoverId || null,
        amountCents: requestedAmountCents,
        currency: bill.currency || 'INR',
        paymentMethod,
        transactionRef: resolvedTransactionRef,
        cashTenderedCents: paymentMethod === 'cash' ? Number(body.cashTenderedCents) || requestedAmountCents : null,
        changeDueCents: cashChangeDueCents,
        roomNumber: paymentMethod === 'room_charge' ? String(body.roomNumber || '') : null,
        guestName: paymentMethod === 'room_charge' ? String(body.guestName || '') : null,
        processedBy: authUser.uid,
        processedByName: authUser.email || 'Waiter',
        processedByRole: userRole,
        notes: body.notes ? String(body.notes) : null,
        status: 'SUCCESS',
        createdAt: nowIso,
      });

      // If fully settled, update associated orders, table, and dining session
      if (isFullySettled) {
        const orderId = bill.orderId;
        if (orderId) {
          const orderRef = restaurantRef.collection('orders').doc(orderId);
          tx.update(orderRef, {
            paymentStatus: 'paid',
            status: 'COMPLETED',
            paidAt: nowIso,
            updatedAt: nowIso,
          });
        }

        // Sibling orders in session
        if (bill.sessionId && bill.sessionId !== 'GUEST-SESSION') {
          const sessionRef = restaurantRef.collection('diningSessions').doc(bill.sessionId);
          tx.update(sessionRef, {
            status: 'completed',
            paymentStatus: 'paid',
            settledAt: nowIso,
            updatedAt: nowIso,
          });
        }

        // Table transition to cleaning
        let tableDocId = bill.tableId || '';
        if (!tableDocId && bill.tableNumber && bill.tableNumber !== 'Walk-in') {
          tableDocId = `TBL-${bill.tableNumber}`;
        }
        if (tableDocId) {
          const tableRef = restaurantRef.collection('tables').doc(tableDocId);
          tx.update(tableRef, {
            status: 'cleaning',
            subStatus: 'DIRTY',
            cleaningStartedAt: nowIso,
            hasActiveOrder: false,
            updatedAt: nowIso,
          });
        }
      }

      return {
        alreadySettled: false,
        bill: { ...bill, ...updatedBillData, id: cleanBillId, billId: cleanBillId },
        remainingBalanceCents,
      };
    });

    const responsePayload = {
      success: true,
      transactionId: txId,
      billId: cleanBillId,
      paymentMethod,
      amountPaidCents: requestedAmountCents,
      remainingBalanceCents: settlementResult.remainingBalanceCents,
      changeDueCents: cashChangeDueCents,
      isFullySettled: settlementResult.remainingBalanceCents === 0,
      paymentStatus: settlementResult.remainingBalanceCents === 0 ? 'paid' : 'partial',
      transactionRef: resolvedTransactionRef,
      receiptNumber: `REC-${cleanBillId.replace(/^BILL-/i, '')}-${Date.now().toString(36).toUpperCase()}`,
      paidAt: nowIso,
    };

    // Save Idempotency Record
    if (cleanIdempotencyKey) {
      await saveIdempotency(firestore, {
        idempotencyKey: cleanIdempotencyKey,
        actorUid: authUser.uid,
        actorRole: userRole,
        tenantId: cleanTenantId,
        branchId: cleanBranchId || 'main',
        operation: 'SETTLE_BILL',
        targetTableId: cleanBillId,
        payloadHash,
        statusCode: 200,
        responseBody: responsePayload,
        createdAt: nowIso,
        expiresAt: new Date(Date.now() + IDEMPOTENCY_TTL_MILLIS).toISOString(),
        expiresAtMillis: Date.now() + IDEMPOTENCY_TTL_MILLIS,
      });
    }

    return res.status(200).json(deepSanitize(responsePayload));
  } catch (err: unknown) {
    if (err instanceof AuthError || err instanceof FirebaseAdminInitError) {
      return handleAuthError(res, err);
    }
    if (
      err instanceof IdempotencyConflictError ||
      err instanceof IdempotencyOperationMismatchError ||
      err instanceof IdempotencyResourceMismatchError
    ) {
      return res.status(409).json({ success: false, error: err.message, code: err.code });
    }
    if (err instanceof IdempotencyActorMismatchError) {
      return res.status(403).json({ success: false, error: err.message, code: err.code });
    }
    if (err instanceof IdempotencyExpiredError) {
      return res.status(410).json({ success: false, error: err.message, code: err.code });
    }
    const message = err instanceof Error ? err.message : 'Settlement failed.';
    console.error('[API /api/waiter/billing/settle] Error:', err);
    return res.status(400).json({ success: false, error: message });
  }
}
