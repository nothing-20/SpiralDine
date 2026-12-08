import type { VercelRequest, VercelResponse } from '@vercel/node';
import type { Firestore } from 'firebase-admin/firestore';
import { adminDb, FieldValue, FirebaseAdminInitError, deepSanitize } from '../../_lib/firebaseAdmin.js';
import { AuthError, handleAuthError, type AuthDependencies } from '../../_lib/authMiddleware.js';
import { requireBillingAccess, assertBillingRecordScope } from '../../_lib/billingAuth.js';
import { assertValidDocId, isValidDocId, DocumentIdValidationError } from '../../_lib/docIdValidator.js';
import { sendInternalErrorResponse } from '../../_lib/errorResponse.js';

const ALLOWED_PAYMENT_METHODS = new Set(['cash', 'upi', 'card', 'room_charge']);
const MAX_SETTLE_AMOUNT_CENTS = 100_000_000;

class BillingValidationError extends Error {
  readonly statusCode: number;
  readonly code: string;
  constructor(message: string, statusCode = 400, code = 'BILLING_VALIDATION_ERROR') {
    super(message);
    this.name = 'BillingValidationError';
    this.statusCode = statusCode;
    this.code = code;
  }
}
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
    const body = (req.body || {}) as SettlePaymentBody;
    const rawTenantId = typeof body.tenantId === 'string' ? body.tenantId.trim() : body.tenantId;
    const rawBranchId = typeof body.branchId === 'string' ? body.branchId.trim() : body.branchId;
    const rawBillId = typeof body.billId === 'string' ? body.billId.trim() : body.billId;
    const paymentMethod = body.paymentMethod === undefined || body.paymentMethod === null ? 'cash' : body.paymentMethod;
    if (typeof paymentMethod !== 'string' || !ALLOWED_PAYMENT_METHODS.has(paymentMethod)) {
      return res.status(400).json({
        error: 'Invalid paymentMethod. Allowed values: cash, upi, card, room_charge.',
        code: 'INVALID_PAYMENT_METHOD',
      });
    }
    const cleanCoverId = typeof body.coverId === 'string' ? body.coverId.trim() : '';
    if (body.coverId !== undefined && body.coverId !== null && body.coverId !== '') {
      assertValidDocId(cleanCoverId, 'coverId');
    }
    const cleanIdempotencyKey = typeof body.idempotencyKey === 'string' ? body.idempotencyKey.trim() : '';
    const requestedAmountCents = typeof body.amountCents === 'number' ? body.amountCents : Number.NaN;

    if (rawTenantId === undefined || rawTenantId === null || rawTenantId === '' || rawBillId === undefined || rawBillId === null || rawBillId === '') {
      return res.status(400).json({ error: 'tenantId and billId are required.' });
    }

    const cleanTenantId = assertValidDocId(rawTenantId, 'tenantId');
    const cleanBillId = assertValidDocId(rawBillId, 'billId');
    const cleanBranchId = rawBranchId !== undefined && rawBranchId !== null && rawBranchId !== ''
      ? assertValidDocId(rawBranchId, 'branchId')
      : '';
    if (body.idempotencyKey !== undefined && body.idempotencyKey !== null && body.idempotencyKey !== '') {
      assertValidDocId(cleanIdempotencyKey, 'idempotencyKey');
    }

    const billingCtx = await requireBillingAccess(req, cleanTenantId, cleanBranchId || undefined, authDeps);
    const { authUser, userRole } = billingCtx;

    if (
      !Number.isSafeInteger(requestedAmountCents) ||
      requestedAmountCents <= 0 ||
      requestedAmountCents > MAX_SETTLE_AMOUNT_CENTS
    ) {
      return res.status(400).json({
        error: 'Valid positive integer amountCents (within safe bounds) is required.',
        code: 'INVALID_NUMERIC_BOUND',
      });
    }

    if (body.notes !== undefined && body.notes !== null && (typeof body.notes !== 'string' || body.notes.length > 500)) {
      return res.status(400).json({ error: 'notes must be a string of 500 characters or fewer.' });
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
      let cashTenderedCents = requestedAmountCents;
      if (body.cashTenderedCents !== undefined && body.cashTenderedCents !== null) {
        if (
          typeof body.cashTenderedCents !== 'number' ||
          !Number.isSafeInteger(body.cashTenderedCents) ||
          body.cashTenderedCents <= 0 ||
          body.cashTenderedCents > MAX_SETTLE_AMOUNT_CENTS
        ) {
          return res.status(400).json({
            error: 'cashTenderedCents must be a positive safe integer within allowed bounds.',
            code: 'INVALID_NUMERIC_BOUND',
          });
        }
        cashTenderedCents = body.cashTenderedCents;
      }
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
      if (upiRef.length > 128) {
        return res.status(400).json({ error: 'upiTxnRef must be 128 characters or fewer.' });
      }
      resolvedTransactionRef = upiRef || `UPI-${Date.now().toString(36).toUpperCase()}`;
    } else if (paymentMethod === 'card') {
      const cardRef = typeof body.cardRef === 'string' ? body.cardRef.trim() : '';
      const last4 = typeof body.cardLast4 === 'string' ? body.cardLast4.trim() : '0000';
      if (cardRef.length > 128) {
        return res.status(400).json({ error: 'cardRef must be 128 characters or fewer.' });
      }
      if (body.cardLast4 !== undefined && body.cardLast4 !== null && body.cardLast4 !== '' && !/^\d{4}$/.test(last4)) {
        return res.status(400).json({ error: 'cardLast4 must be exactly 4 digits.' });
      }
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
      if (roomNum.length > 32 || guest.length > 120) {
        return res.status(400).json({ error: 'roomNumber or guestName exceeds maximum allowed length.' });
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
        throw new BillingValidationError(`Bill ${cleanBillId} does not exist.`, 404, 'BILL_NOT_FOUND');
      }

      const bill = billSnap.data() as IBill;
      assertBillingRecordScope(billingCtx, cleanTenantId, bill as unknown as Record<string, unknown>, 'bill');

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
        throw new BillingValidationError(
          `Payment amount (${requestedAmountCents}) exceeds remaining bill balance (${outstandingBeforeCents}). Overpayment is prohibited.`,
          400,
          'OVERPAYMENT_PROHIBITED'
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
              throw new BillingValidationError(
                `Cover '${cleanCoverId}' has already been paid.`,
                400,
                'COVER_ALREADY_PAID'
              );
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
          throw new BillingValidationError(
            `Cover '${cleanCoverId}' not found in bill splits.`,
            404,
            'COVER_NOT_FOUND'
          );
        }
      }

      const newPaidTotalCents = previouslyPaidCents + requestedAmountCents;
      const remainingBalanceCents = Math.max(0, billTotalCents - newPaidTotalCents);
      const isFullySettled = remainingBalanceCents === 0;

      // Pre-validate & read linked order, session, and table before performing any writes
      const orderId = bill.orderId && isValidDocId(bill.orderId) ? bill.orderId : '';
      const orderRef = orderId ? restaurantRef.collection('orders').doc(orderId) : null;
      const orderSnap = orderRef && isFullySettled ? await tx.get(orderRef) : null;
      if (orderSnap?.exists) {
        assertBillingRecordScope(billingCtx, cleanTenantId, orderSnap.data() as Record<string, unknown>, 'order');
      }

      const validSessionId =
        bill.sessionId && bill.sessionId !== 'GUEST-SESSION' && isValidDocId(bill.sessionId)
          ? bill.sessionId
          : '';
      const sessionRef = validSessionId ? restaurantRef.collection('diningSessions').doc(validSessionId) : null;

      let tableDocId = bill.tableId || '';
      if (!tableDocId && bill.tableNumber && bill.tableNumber !== 'Walk-in') {
        tableDocId = `TBL-${bill.tableNumber}`;
      }
      const validTableDocId = tableDocId && isValidDocId(tableDocId) ? tableDocId : '';
      const tableRef = validTableDocId ? restaurantRef.collection('tables').doc(validTableDocId) : null;
      const tableSnap = tableRef && isFullySettled ? await tx.get(tableRef) : null;
      if (tableSnap?.exists) {
        assertBillingRecordScope(billingCtx, cleanTenantId, tableSnap.data() as Record<string, unknown>, 'table');
      }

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
        if (orderRef) {
          tx.update(orderRef, {
            paymentStatus: 'paid',
            status: 'COMPLETED',
            billId: cleanBillId,
            ...(bill.invoiceNumber ? { invoiceNumber: bill.invoiceNumber } : {}),
            paidAt: nowIso,
            updatedAt: nowIso,
          });
        }

        // Sibling orders in session
        if (sessionRef) {
          tx.update(sessionRef, {
            status: 'completed',
            paymentStatus: 'paid',
            settledAt: nowIso,
            updatedAt: nowIso,
          });
        }

        // Table transition to cleaning
        if (tableRef) {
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
    if (err instanceof DocumentIdValidationError) {
      return res.status(400).json({ success: false, error: err.message, code: err.code });
    }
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
    if (err instanceof BillingValidationError) {
      return res.status(err.statusCode).json({ success: false, error: err.message, code: err.code });
    }
    return sendInternalErrorResponse(
      res,
      '[API /api/waiter/billing/settle] Error',
      err,
      'Unable to complete bill settlement right now. Please try again shortly.',
      'BILL_SETTLE_INTERNAL_ERROR',
      { success: false }
    );
  }
}
