import type { VercelRequest, VercelResponse } from '@vercel/node';
import { adminDb, FirebaseAdminInitError } from '../_lib/firebaseAdmin.js';
import { AuthError, handleAuthError } from '../_lib/authMiddleware.js';
import { enforceRateLimit } from '../_lib/rateLimiter.js';
import { PaymentFactory } from '../_lib/payments/paymentFactory.js';
import { authorizePaymentActor } from '../_lib/payments/paymentAuthorization.js';
import { serverBillingService } from '../_lib/payments/serverBillingService.js';
import { handleReservationAvailability } from '../_lib/reservationAvailability.js';
import { validateDocIdOrSend400 } from '../_lib/docIdValidator.js';
import { sendInternalErrorResponse } from '../_lib/errorResponse.js';
import type { IBill } from '../../src/shared/domain/billing/types';

interface VerifyBody {
  tenantId?: string;
  orderId?: string;
  billId?: string;
  sessionId?: string;
  providerOrderId?: string;
  razorpay_order_id?: string;
  razorpay_payment_id?: string;
  razorpay_signature?: string;
  failureReason?: string;
  cancelled?: boolean;
}

export default async function handler(req: VercelRequest, res: VercelResponse) {
  if (req.query.action === 'availability' || req.url?.includes('/reservations/availability')) {
    return handleReservationAvailability(req, res);
  }

  if (req.method === 'OPTIONS') {
    return res.status(200).end();
  }

  // Public Settlement Check QR Verification (GET /api/verify-invoice -> /api/payments/verify)
  if (req.method === 'GET') {
    if (
      !enforceRateLimit(req, res, {
        keyPrefix: 'invoice_verify_get',
        maxRequests: 60,
        windowMs: 60_000,
      })
    ) {
      return;
    }

    try {
      const tenant = typeof req.query.tenant === 'string' ? req.query.tenant.trim() : '';
      const orderId = typeof req.query.order === 'string' ? req.query.order.trim() : '';
      const invParam = typeof req.query.inv === 'string' ? req.query.inv.trim() : '';

      if (!tenant || !orderId || !/^[A-Za-z0-9_-]{3,120}$/.test(tenant) || !/^[A-Za-z0-9_-]{3,120}$/.test(orderId)) {
        return res.status(400).json({ verified: false, error: 'Invalid verification parameters.' });
      }

      const restRef = adminDb.collection('restaurants').doc(tenant);
      const isBillDocId = /^BILL-/i.test(orderId);

      const [
        directOrderSnap,
        directBillSnap,
        prefixedBillSnap,
        directTxSnap,
        billsByOrderSnap,
        txByOrderSnap,
        tenantSnap,
        restSnap,
      ] = await Promise.all([
        restRef.collection('orders').doc(orderId).get(),
        restRef.collection('bills').doc(orderId).get(),
        isBillDocId ? Promise.resolve(null) : restRef.collection('bills').doc(`BILL-${orderId}`).get(),
        restRef.collection('transactions').doc(orderId).get(),
        restRef.collection('bills').where('orderId', '==', orderId).limit(5).get().catch(() => null),
        restRef.collection('transactions').where('orderId', '==', orderId).limit(5).get().catch(() => null),
        adminDb.collection('tenants').doc(tenant).get(),
        restRef.get(),
      ]);

      const billMap = new Map<string, FirebaseFirestore.DocumentSnapshot>();
      const addBillSnap = (snap: FirebaseFirestore.DocumentSnapshot | null | undefined) => {
        if (snap && snap.exists && !billMap.has(snap.id)) {
          billMap.set(snap.id, snap);
        }
      };
      addBillSnap(directBillSnap);
      addBillSnap(prefixedBillSnap);
      billsByOrderSnap?.docs.forEach((d) => addBillSnap(d));

      const orderMap = new Map<string, FirebaseFirestore.DocumentSnapshot>();
      const addOrderSnap = (snap: FirebaseFirestore.DocumentSnapshot | null | undefined) => {
        if (snap && snap.exists && !orderMap.has(snap.id)) {
          orderMap.set(snap.id, snap);
        }
      };
      addOrderSnap(directOrderSnap);

      const txMap = new Map<string, FirebaseFirestore.DocumentSnapshot>();
      const addTxSnap = (snap: FirebaseFirestore.DocumentSnapshot | null | undefined) => {
        if (snap && snap.exists && !txMap.has(snap.id)) {
          txMap.set(snap.id, snap);
        }
      };
      addTxSnap(directTxSnap);
      txByOrderSnap?.docs.forEach((d) => addTxSnap(d));

      const seedOrderData = directOrderSnap.exists ? directOrderSnap.data() || {} : null;
      const seedBillData = Array.from(billMap.values())[0]?.data() || null;

      // Follow linked orderId / billId / sessionId so consolidated and mobile settlements always resolve
      const linkedOrderId =
        !directOrderSnap.exists && typeof seedBillData?.orderId === 'string' && seedBillData.orderId.trim()
          ? seedBillData.orderId.trim()
          : '';
      const linkedBillId =
        typeof seedOrderData?.billId === 'string' && seedOrderData.billId.trim()
          ? seedOrderData.billId.trim()
          : '';
      const rawSessionId =
        (typeof seedOrderData?.sessionId === 'string' && seedOrderData.sessionId.trim()) ||
        (typeof seedBillData?.sessionId === 'string' && seedBillData.sessionId.trim()) ||
        '';
      const validSessionId =
        rawSessionId && rawSessionId !== 'GUEST-SESSION' && /^[A-Za-z0-9_-]{3,120}$/.test(rawSessionId)
          ? rawSessionId
          : '';

      const [linkedOrderSnap, linkedBillSnap, sessionBillsSnap, sessionOrdersSnap] = await Promise.all([
        linkedOrderId && /^[A-Za-z0-9_-]{3,120}$/.test(linkedOrderId)
          ? restRef.collection('orders').doc(linkedOrderId).get()
          : Promise.resolve(null),
        linkedBillId && !billMap.has(linkedBillId) && /^[A-Za-z0-9_-]{3,120}$/.test(linkedBillId)
          ? restRef.collection('bills').doc(linkedBillId).get()
          : Promise.resolve(null),
        validSessionId
          ? restRef.collection('bills').where('sessionId', '==', validSessionId).limit(5).get().catch(() => null)
          : Promise.resolve(null),
        validSessionId
          ? restRef.collection('orders').where('sessionId', '==', validSessionId).limit(25).get().catch(() => null)
          : Promise.resolve(null),
      ]);

      addOrderSnap(linkedOrderSnap);
      addBillSnap(linkedBillSnap);
      sessionBillsSnap?.docs.forEach((d) => addBillSnap(d));
      sessionOrdersSnap?.docs.forEach((d) => addOrderSnap(d));

      const billDocs = Array.from(billMap.values());
      const orderDocs = Array.from(orderMap.values());
      const initialTxDocs = Array.from(txMap.values());

      if (billDocs.length > 0 && initialTxDocs.length === 0) {
        const primaryBillIdForTx = billDocs[0].id;
        const txByBillSnap = await restRef
          .collection('transactions')
          .where('billId', '==', primaryBillIdForTx)
          .limit(5)
          .get()
          .catch(() => null);
        txByBillSnap?.docs.forEach((d) => addTxSnap(d));
      }

      const txDocs = Array.from(txMap.values());

      if (orderDocs.length === 0 && billDocs.length === 0 && txDocs.length === 0) {
        return res.status(404).json({ verified: false, error: 'Settlement record not found.' });
      }

      const upperInvParam = invParam.toUpperCase();
      const scoreBillDoc = (docSnap: FirebaseFirestore.DocumentSnapshot): number => {
        const bd = docSnap.data() || {};
        let score = 0;
        if (String(bd.paymentStatus || '').toLowerCase() === 'paid') score += 4;
        if (invParam && String(bd.invoiceNumber || '').trim().toUpperCase() === upperInvParam) score += 8;
        if (Array.isArray(bd.items) && bd.items.length > 0) score += 2;
        return score;
      };

      const sortedBills = [...billDocs].sort((a, b) => scoreBillDoc(b) - scoreBillDoc(a));
      const primaryBill = sortedBills[0] || null;
      const primaryOrder =
        (directOrderSnap.exists ? directOrderSnap : null) || orderDocs[0] || null;
      const primaryTx =
        txDocs.find(
          (t) => invParam && String((t.data() || {}).invoiceNumber || '').trim().toUpperCase() === upperInvParam
        ) ||
        (directTxSnap.exists ? directTxSnap : null) ||
        txDocs[0] ||
        null;

      const billData = primaryBill?.data() || null;
      const orderData = primaryOrder?.data() || null;
      const txData = primaryTx?.data() || null;
      const data = billData || orderData || txData || {};

      const tData = tenantSnap.exists ? tenantSnap.data() || {} : {};
      const rData = restSnap.exists ? restSnap.data() || {} : {};

      const restaurantName =
        String(
          tData.restaurantName ||
            tData.name ||
            rData.restaurantName ||
            rData.name ||
            data.restaurantName ||
            'SpiralDine Restaurant'
        );
      const rawAddr = tData.address ?? rData.address;
      const restaurantAddress =
        typeof rawAddr === 'string'
          ? rawAddr.trim()
          : rawAddr && typeof rawAddr === 'object'
          ? [rawAddr.street || rawAddr.addressLine1, rawAddr.city, rawAddr.state]
              .map((v) => (typeof v === 'string' ? v.trim() : ''))
              .filter(Boolean)
              .join(', ')
          : '';

      const gstNumber = String(tData.gstNumber || tData.gstin || rData.gstNumber || rData.gstin || '');
      const fssaiNumber = String(tData.fssaiNumber || tData.fssai || rData.fssaiNumber || rData.fssai || '');

      // Aggregate consolidated session orders if no populated bill doc exists yet
      const activeSessionOrders = orderDocs.filter((o) => {
        const st = String((o.data() || {}).status || '').toUpperCase();
        return st !== 'CANCELLED' && st !== 'ARCHIVED';
      });
      const useConsolidatedOrders = !billData && activeSessionOrders.length > 1;

      const rawItems = Array.isArray(billData?.items) && billData.items.length > 0
        ? billData.items
        : useConsolidatedOrders
        ? activeSessionOrders.flatMap((o) => (Array.isArray((o.data() || {}).items) ? (o.data() || {}).items : []))
        : Array.isArray(data.items)
        ? data.items
        : [];

      const rawTotal = useConsolidatedOrders
        ? activeSessionOrders.reduce((sum, o) => sum + Number((o.data() || {}).total || (o.data() || {}).grandTotal || 0), 0)
        : Number(billData?.total ?? orderData?.total ?? data.total ?? data.grandTotal ?? 0);

      const items = rawItems.map((it: any) => {
        const qty = Number(it.count ?? it.quantity ?? 1) || 1;
        const hasCents = it.pricePerUnit !== undefined && it.pricePerUnit !== null;
        const rawUnit = Number(hasCents ? it.pricePerUnit : (it.price ?? 0)) || 0;
        const looksRupees = !hasCents && rawUnit > 0 && rawUnit < 1000 && (rawTotal === 0 || rawTotal < 15000);
        const unitCents = looksRupees ? Math.round(rawUnit * 100) : rawUnit;
        return {
          name: String(it.name || 'Item'),
          count: qty,
          pricePerUnit: unitCents,
          isComplimentary: Boolean(it.isComplimentary),
        };
      });

      const fallbackSubtotal = items.reduce(
        (sum: number, it: any) => sum + (it.isComplimentary ? 0 : it.pricePerUnit * it.count),
        0
      );
      const sumSessionField = (getter: (od: Record<string, any>) => number) =>
        activeSessionOrders.reduce((sum, o) => sum + getter(o.data() || {}), 0);

      const resolvedSub = useConsolidatedOrders
        ? sumSessionField((od) => Number(od.subtotal || 0))
        : Number(billData?.subtotal ?? orderData?.subtotal ?? data.subtotal ?? 0);
      const subtotal = resolvedSub > 0 ? resolvedSub : fallbackSubtotal;
      const tax = useConsolidatedOrders
        ? sumSessionField((od) => Number(od.tax ?? od.taxAmount ?? 0))
        : Number(billData?.tax ?? orderData?.tax ?? data.tax ?? data.taxAmount ?? 0);
      const serviceCharge = useConsolidatedOrders
        ? sumSessionField((od) => Number(od.serviceCharge ?? 0))
        : Number(billData?.serviceCharge ?? orderData?.serviceCharge ?? data.serviceCharge ?? 0);
      const discount = useConsolidatedOrders
        ? sumSessionField((od) => Number(od.discount ?? od.discountAmount ?? 0))
        : Number(billData?.discount ?? orderData?.discount ?? data.discount ?? data.discountAmount ?? 0);
      const roundOff = Number(billData?.roundOff ?? orderData?.roundOff ?? data.roundOff ?? 0);
      const total =
        rawTotal > 0 ? rawTotal : Math.max(0, subtotal - discount + tax + serviceCharge + roundOff);

      const paymentStatus = String(
        billData?.paymentStatus || orderData?.paymentStatus || data.paymentStatus || 'pending'
      ).toLowerCase();
      const status = String(orderData?.status || billData?.orderStatus || data.status || 'PENDING').toUpperCase();
      const isSettled =
        paymentStatus === 'paid' ||
        status === 'COMPLETED' ||
        billDocs.some((b) => String((b.data() || {}).paymentStatus || '').toLowerCase() === 'paid') ||
        txDocs.some((t) => String((t.data() || {}).status || '').toUpperCase() === 'SUCCESS');

      const candidateSet = new Set<string>();
      const storedInvoices: string[] = [];
      const addCandidate = (v: unknown, isRealInvoice = false) => {
        if (typeof v === 'string' && v.trim()) {
          const clean = v.trim();
          candidateSet.add(clean.toUpperCase());
          if (isRealInvoice) storedInvoices.push(clean);
        }
      };

      for (const b of billDocs) {
        const bd = b.data() || {};
        addCandidate(bd.invoiceNumber, true);
        addCandidate(bd.billId);
        addCandidate(b.id);
      }
      for (const t of txDocs) {
        const td = t.data() || {};
        addCandidate(td.invoiceNumber, true);
        addCandidate(td.receiptNumber, true);
      }
      for (const o of orderDocs) {
        const od = o.data() || {};
        addCandidate(od.invoiceNumber, true);
        addCandidate(od.orderNumber);
        addCandidate(od.billId);
        addCandidate(o.id);
        addCandidate(`INV-${o.id}`);
        addCandidate(`INV-${o.id.slice(-6)}`);
        addCandidate(`INV-${o.id.replace(/^ORD-/i, '')}`);
      }
      addCandidate(orderId);
      addCandidate(`INV-${orderId}`);
      addCandidate(`INV-${orderId.slice(-6)}`);
      addCandidate(`INV-${orderId.replace(/^ORD-/i, '')}`);

      const isPlaceholderInv = !invParam || /^(INV-OFFICIAL|INV-TEMP|INV-UNKNOWN)$/i.test(invParam);
      const matchedStoredInvoice =
        invParam && storedInvoices.find((s) => s.toUpperCase() === upperInvParam);

      const canonicalInvoiceNumber =
        matchedStoredInvoice ||
        String(
          billData?.invoiceNumber ||
            txData?.invoiceNumber ||
            orderData?.invoiceNumber ||
            storedInvoices[0] ||
            orderData?.orderNumber ||
            `INV-${orderId.slice(-6).toUpperCase()}`
        );

      const invoiceMatch =
        isPlaceholderInv ||
        storedInvoices.length === 0 ||
        candidateSet.has(upperInvParam);

      const safeCustomerName =
        invParam && invoiceMatch
          ? String(orderData?.customerName || billData?.customerName || data.customerName || 'Guest')
          : 'Verified Diner';

      const canonicalOrderId = String(orderData?.orderId || primaryOrder?.id || billData?.orderId || orderId);
      const mergedPaymentMethods =
        (billData?.paymentMethods && typeof billData.paymentMethods === 'object' ? billData.paymentMethods : null) ||
        (orderData?.paymentMethods && typeof orderData.paymentMethods === 'object' ? orderData.paymentMethods : null) ||
        (data.paymentMethods && typeof data.paymentMethods === 'object' ? data.paymentMethods : {});

      return res.status(200).json({
        verified: true,
        invoiceMatch,
        isSettled,
        tenantId: tenant,
        orderId: canonicalOrderId,
        invoiceNumber: canonicalInvoiceNumber,
        orderNumber: String(orderData?.orderNumber || `#${canonicalOrderId.slice(-5).toUpperCase()}`),
        restaurantName,
        restaurantAddress,
        gstNumber,
        fssaiNumber,
        tableNumber: String(orderData?.tableNumber || billData?.tableNumber || data.tableNumber || 'Walk-In'),
        customerName: safeCustomerName,
        paymentStatus: isSettled ? 'paid' : paymentStatus,
        status,
        paidAt: billData?.paidAt || orderData?.paidAt || data.paidAt || null,
        createdAt: orderData?.createdAt || billData?.createdAt || data.createdAt || null,
        subtotal,
        tax,
        serviceCharge,
        discount,
        roundOff,
        total,
        paymentMethod: String(billData?.paymentMethod || orderData?.paymentMethod || data.paymentMethod || ''),
        paymentBreakdown: mergedPaymentMethods,
        reprintCount: Number(orderData?.reprintCount || billData?.reprintCount || 0),
        items,
      });
    } catch (err: unknown) {
      if (err instanceof FirebaseAdminInitError) {
        return handleAuthError(res, err);
      }
      console.error('[API /verify-invoice] Error:', err);
      return res.status(500).json({ verified: false, error: 'Unable to verify settlement record.' });
    }
  }

  if (req.method !== 'POST') {
    return res.status(405).json({ error: 'Method Not Allowed' });
  }

  if (
    !enforceRateLimit(req, res, {
      keyPrefix: 'payments_verify',
      maxRequests: 30,
      windowMs: 60_000,
    })
  ) {
    return;
  }

  try {
    const {
      tenantId: rawTenantId,
      orderId: rawOrderId,
      billId: incomingBillId,
      sessionId: requestSessionId,
      providerOrderId: incomingProviderOrderId,
      razorpay_order_id,
      razorpay_payment_id,
      razorpay_signature,
      failureReason: clientFailureReason,
      cancelled,
    } = (req.body || {}) as VerifyBody;

    const cleanIncomingProviderOrderId =
      typeof incomingProviderOrderId === 'string' ? incomingProviderOrderId.trim() : '';
    const cleanRazorpayOrderId =
      typeof razorpay_order_id === 'string' ? razorpay_order_id.trim() : '';

    if (
      cleanIncomingProviderOrderId &&
      cleanRazorpayOrderId &&
      cleanIncomingProviderOrderId !== cleanRazorpayOrderId
    ) {
      return res.status(400).json({
        error: 'Mismatched providerOrderId and razorpay_order_id.',
        code: 'PROVIDER_ORDER_MISMATCH',
      });
    }

    const rawProviderOrderId = cleanIncomingProviderOrderId || cleanRazorpayOrderId;

    const tenantId = validateDocIdOrSend400(res, rawTenantId, 'tenantId');
    if (!tenantId) return;

    const orderId = validateDocIdOrSend400(res, rawOrderId, 'orderId');
    if (!orderId) return;

    const providerOrderId = validateDocIdOrSend400(res, rawProviderOrderId, 'providerOrderId');
    if (!providerOrderId) return;

    const cleanIncomingBillId =
      typeof incomingBillId === 'string' && incomingBillId.trim() ? incomingBillId.trim() : '';
    if (incomingBillId !== undefined && incomingBillId !== null && incomingBillId !== '') {
      if (!validateDocIdOrSend400(res, cleanIncomingBillId, 'billId')) return;
    }
    const billId =
      cleanIncomingBillId ||
      (orderId.toUpperCase().startsWith('BILL-')
        ? orderId.toUpperCase()
        : `BILL-${orderId.toUpperCase()}`);
    if (!validateDocIdOrSend400(res, billId, 'billId')) return;

    // 1. Fetch Authoritative Bill via Admin SDK
    const billRef = adminDb.collection('restaurants').doc(tenantId).collection('bills').doc(billId);
    const billSnap = await billRef.get();

    if (!billSnap.exists) {
      return res.status(404).json({ error: `Bill ${billId} does not exist.` });
    }

    const billData = billSnap.data() as IBill;

    // 2. Tenant isolation check
    if (billData.tenantId && billData.tenantId !== tenantId) {
      return res.status(403).json({ error: 'Tenant mismatch on bill verification.' });
    }

    // 3. Enforce Firebase ID Token Authentication + Tenant/Branch/Customer Authorization
    await authorizePaymentActor({
      req,
      tenantId,
      orderId,
      billData,
      requestSessionId: typeof requestSessionId === 'string' ? requestSessionId : undefined,
    });

    // 4. Bind payment verification strictly to a real paymentAttempts record for this tenant & bill
    const attemptRef = adminDb
      .collection('restaurants')
      .doc(tenantId)
      .collection('paymentAttempts')
      .doc(providerOrderId);
    const attemptSnap = await attemptRef.get();

    if (!attemptSnap.exists) {
      return res.status(404).json({
        error: `Payment attempt ${providerOrderId} does not exist for tenant ${tenantId}.`,
        code: 'PAYMENT_ATTEMPT_NOT_FOUND',
      });
    }

    const attemptData = attemptSnap.data() as {
      tenantId?: string;
      billId?: string;
      orderId?: string;
      coverId?: string;
      amount?: number;
      currency?: string;
    };

    if (attemptData.tenantId !== tenantId || attemptData.billId !== billId) {
      return res.status(403).json({
        error: 'Payment attempt does not match the specified tenant or bill.',
        code: 'PAYMENT_ATTEMPT_MISMATCH',
      });
    }

    if (
      attemptData.orderId &&
      attemptData.orderId !== orderId &&
      attemptData.orderId !== billData.orderId
    ) {
      return res.status(403).json({
        error: 'Payment attempt does not match the specified order.',
        code: 'PAYMENT_ORDER_MISMATCH',
      });
    }

    // 5. Idempotency fast-path: if already marked paid, return safely without re-calling provider
    if (billData.paymentStatus === 'paid') {
      return res.status(200).json({
        success: true,
        status: 'PAID',
        alreadySettled: true,
        bill: { ...billData, id: billSnap.id, billId },
        paymentReference: billData.transactionRef,
      });
    }

    // 6. Explicit checkout cancellation handling (never settles bill)
    if (cancelled && (!razorpay_payment_id || !razorpay_signature)) {
      await attemptRef.update({
        status: 'CANCELLED',
        verificationStatus: 'cancelled',
        failureReason: clientFailureReason || 'Customer cancelled checkout',
        updatedAt: new Date().toISOString(),
      });
      return res.status(200).json({
        success: false,
        status: 'CANCELLED',
        failureReason: clientFailureReason || 'Payment cancelled by customer.',
      });
    }

    // 7. Authoritative Provider Verification
    const provider = PaymentFactory.getProviderForTenant(tenantId);
    const verificationResult = await provider.verifyPayment({
      providerOrderId,
      paymentId: typeof razorpay_payment_id === 'string' ? razorpay_payment_id.trim() : '',
      signature: typeof razorpay_signature === 'string' ? razorpay_signature.trim() : '',
      expectedServerOrderId: providerOrderId,
    });

    // 8. If verified SUCCESS, check amount & currency then settle atomically
    if (verificationResult.success && verificationResult.status === 'SUCCESS') {
      const expectedCurrency = String(billData.currency || attemptData.currency || 'INR').toUpperCase();
      const verifiedCurrency = String(verificationResult.currency || 'INR').toUpperCase();
      if (verifiedCurrency !== expectedCurrency) {
        await attemptRef.update({
          status: 'FAILED',
          verificationStatus: 'failed',
          failureReason: `Currency mismatch. Expected ${expectedCurrency}, verified ${verifiedCurrency}.`,
          updatedAt: new Date().toISOString(),
        });
        return res.status(400).json({
          error: `Payment currency mismatch. Expected ${expectedCurrency}, Verified ${verifiedCurrency}`,
          status: 'FAILED',
        });
      }

      const coverId = attemptData.coverId;
      const targetCover = coverId && Array.isArray((billData as any).splits)
        ? (billData as any).splits.find((c: any) => c.coverId === coverId)
        : null;
      const expectedTargetAmount = targetCover
        ? Number(targetCover.allocatedAmountCents)
        : Number(attemptData.amount || billData.total);
      const expectedAmount = Number(attemptData.amount || expectedTargetAmount);
      const amountDiff = Math.abs(verificationResult.amountInCents - expectedTargetAmount);
      const attemptDiff = Math.abs(verificationResult.amountInCents - expectedAmount);
      if (amountDiff > 0 || attemptDiff > 0) {
        await attemptRef.update({
          status: 'FAILED',
          verificationStatus: 'failed',
          failureReason: `Amount mismatch. Expected ${expectedTargetAmount}, verified ${verificationResult.amountInCents}.`,
          updatedAt: new Date().toISOString(),
        });
        return res.status(400).json({
          error: `Payment amount mismatch. Verified: ${verificationResult.amountInCents}, Expected: ${expectedTargetAmount}`,
          status: 'FAILED',
        });
      }

      const settlement = await serverBillingService.settleVerifiedPayment({
        tenantId,
        orderId: billData.orderId || orderId,
        billId,
        verificationResult,
        paymentAttemptId: providerOrderId,
        coverId,
      });

      return res.status(200).json({
        success: true,
        status: settlement.bill?.paymentStatus === 'paid' ? 'PAID' : 'PARTIAL',
        bill: settlement.bill,
        paymentReference:
          verificationResult.paymentReference || verificationResult.providerPaymentId,
        alreadySettled: settlement.alreadySettled,
      });
    }

    // 9. Non-success status: record attempt failure/processing status cleanly without settling bill
    await attemptRef.update({
      status: verificationResult.status,
      verificationStatus: verificationResult.status === 'PROCESSING' ? 'pending' : 'failed',
      failureReason:
        verificationResult.failureReason || clientFailureReason || 'Payment verification failed',
      updatedAt: new Date().toISOString(),
    });

    const isSignatureOrOrderFailure =
      verificationResult.failureReason?.toLowerCase().includes('signature') ||
      verificationResult.failureReason?.toLowerCase().includes('mismatch') ||
      verificationResult.failureReason?.toLowerCase().includes('missing paymentid');

    return res.status(isSignatureOrOrderFailure ? 400 : 200).json({
      success: false,
      status: verificationResult.status,
      error: isSignatureOrOrderFailure
        ? verificationResult.failureReason || 'Invalid payment signature.'
        : undefined,
      failureReason:
        verificationResult.failureReason || 'Payment could not be verified as SUCCESS.',
    });
  } catch (err: unknown) {
    if (err instanceof AuthError || err instanceof FirebaseAdminInitError) {
      return handleAuthError(res, err);
    }
    return sendInternalErrorResponse(
      res,
      '[API /payments/verify] Error',
      err,
      'Unable to verify payment right now. Please try again shortly.'
    );
  }
}
