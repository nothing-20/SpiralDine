import type { VercelRequest, VercelResponse } from '@vercel/node';
import { adminDb, FirebaseAdminInitError } from '../_lib/firebaseAdmin.js';
import { AuthError, handleAuthError } from '../_lib/authMiddleware.js';
import { enforceRateLimit } from '../_lib/rateLimiter.js';
import { PaymentFactory } from '../_lib/payments/paymentFactory.js';
import { authorizePaymentActor } from '../_lib/payments/paymentAuthorization.js';
import { validateDocIdOrSend400 } from '../_lib/docIdValidator.js';
import { sendInternalErrorResponse } from '../_lib/errorResponse.js';
import type { IBill, ICoverSplit, TSplitType } from '../../src/shared/domain/billing/types';
import type { IPaymentAttempt } from '../../src/shared/domain/payments/types';

const ALLOWED_SPLIT_TYPES = new Set(['EQUAL', 'CUSTOM_AMOUNT', 'BY_ITEM', 'BY_SEAT', 'CLEAR']);

interface CreateOrderBody {
  tenantId?: string;
  orderId?: string;
  billId?: string;
  sessionId?: string;
  coverId?: string;
  action?: string;
  splitType?: string;
  splits?: unknown;
  customer?: {
    id?: string;
    name?: string;
    email?: string;
    phone?: string;
  };
}

function isAlreadyExistsError(err: unknown): boolean {
  if (!err || typeof err !== 'object') return false;
  const record = err as { code?: unknown; message?: unknown };
  return (
    record.code === 6 ||
    record.code === 'already-exists' ||
    (typeof record.message === 'string' && record.message.toLowerCase().includes('already exists'))
  );
}

export default async function handler(req: VercelRequest, res: VercelResponse) {
  if (req.method === 'OPTIONS') {
    return res.status(200).end();
  }

  if (req.method !== 'POST') {
    return res.status(405).json({ error: 'Method Not Allowed' });
  }

  if (
    !enforceRateLimit(req, res, {
      keyPrefix: 'payments_create_order',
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
      coverId: rawCoverId,
      customer,
    } = (req.body || {}) as CreateOrderBody;

    const rawCoverIdTrimmed = typeof rawCoverId === 'string' ? rawCoverId.trim() : '';
    if (rawCoverId !== undefined && rawCoverId !== null && rawCoverId !== '') {
      if (!validateDocIdOrSend400(res, rawCoverIdTrimmed, 'coverId')) return;
    }
    const cleanCoverId = rawCoverIdTrimmed;

    const tenantId = validateDocIdOrSend400(res, rawTenantId, 'tenantId');
    if (!tenantId) return;

    const orderId = validateDocIdOrSend400(res, rawOrderId, 'orderId');
    if (!orderId) return;

    // 1. Resolve canonical bill ID (supporting session-level consolidation into a single bill per dining session)
    const cleanIncomingBillId =
      typeof incomingBillId === 'string' && incomingBillId.trim() ? incomingBillId.trim() : '';
    if (incomingBillId !== undefined && incomingBillId !== null && incomingBillId !== '') {
      if (!validateDocIdOrSend400(res, cleanIncomingBillId, 'billId')) return;
    }
    const rawLookupOrderId = orderId.toUpperCase().startsWith('BILL-')
      ? orderId.slice(5)
      : orderId;
    const initialBillId =
      cleanIncomingBillId ||
      (orderId.toUpperCase().startsWith('BILL-')
        ? orderId.toUpperCase()
        : `BILL-${orderId.toUpperCase()}`);
    if (!validateDocIdOrSend400(res, initialBillId, 'billId')) return;

    // 2. Fetch candidate bill and anchor order in parallel via Admin SDK
    const initialBillRef = adminDb.collection('restaurants').doc(tenantId).collection('bills').doc(initialBillId);
    const anchorOrderRef = rawLookupOrderId
      ? adminDb.collection('restaurants').doc(tenantId).collection('orders').doc(rawLookupOrderId)
      : null;

    const [initialBillSnap, anchorOrderSnap] = await Promise.all([
      initialBillRef.get(),
      anchorOrderRef ? anchorOrderRef.get() : Promise.resolve(null),
    ]);

    let billId = initialBillId;
    let billRef = initialBillRef;
    let billData: IBill | null = null;
    let fallbackOrderData: Record<string, unknown> | null =
      anchorOrderSnap && anchorOrderSnap.exists
        ? ({ id: anchorOrderSnap.id, ...(anchorOrderSnap.data() as Record<string, unknown>) })
        : null;
    let needsBillPersistence = false;
    let needsBillSyncUpdate = false;
    let consolidatedOrderIds: string[] = [];
    let resolvedPrimaryOrderId = '';

    const initialExistingBill = initialBillSnap.exists ? (initialBillSnap.data() as IBill) : null;

    if (initialExistingBill?.paymentStatus === 'paid') {
      // Immutable settled bill — never recompute or split after payment
      billData = initialExistingBill;
    } else if (!fallbackOrderData && initialExistingBill) {
      billData = initialExistingBill;
    } else if (!fallbackOrderData && !initialExistingBill) {
      return res.status(404).json({
        error: `Neither Bill ${billId} nor Order ${orderId} was found for tenant ${tenantId}.`,
      });
    } else if (fallbackOrderData) {
      // Gather all active/unpaid sibling orders sharing the same dining session (SES-*) or primaryOrderId
      const o = fallbackOrderData;
      const rawSessionId = typeof o.sessionId === 'string' ? o.sessionId.trim() : '';
      const rawPrimaryId =
        typeof o.primaryOrderId === 'string' && o.primaryOrderId.trim()
          ? o.primaryOrderId.trim()
          : '';

      let siblingDocs: Array<Record<string, unknown> & { id: string }> = [
        o as Record<string, unknown> & { id: string },
      ];

      if (rawSessionId.startsWith('SES-')) {
        const sessSnap = await adminDb
          .collection('restaurants')
          .doc(tenantId)
          .collection('orders')
          .where('sessionId', '==', rawSessionId)
          .get();
        if (!sessSnap.empty) {
          siblingDocs = sessSnap.docs.map((d) => ({
            id: d.id,
            ...(d.data() as Record<string, unknown>),
          }));
        }
      } else {
        const groupKey = rawPrimaryId || String(o.orderId || o.id || rawLookupOrderId);
        if (groupKey) {
          const [primarySnap, linkedSnap] = await Promise.all([
            groupKey !== rawLookupOrderId
              ? adminDb.collection('restaurants').doc(tenantId).collection('orders').doc(groupKey).get()
              : Promise.resolve(null),
            adminDb
              .collection('restaurants')
              .doc(tenantId)
              .collection('orders')
              .where('primaryOrderId', '==', groupKey)
              .get(),
          ]);
          const byId = new Map<string, Record<string, unknown> & { id: string }>();
          byId.set(String(o.id || rawLookupOrderId), o as Record<string, unknown> & { id: string });
          if (primarySnap && primarySnap.exists) {
            byId.set(primarySnap.id, {
              id: primarySnap.id,
              ...(primarySnap.data() as Record<string, unknown>),
            });
          }
          linkedSnap.docs.forEach((d) => {
            byId.set(d.id, { id: d.id, ...(d.data() as Record<string, unknown>) });
          });
          siblingDocs = Array.from(byId.values());
        }
      }

      const unpaidActiveSiblings = siblingDocs
        .filter((ord) => {
          const st = String(ord.status || '').toUpperCase();
          return st !== 'CANCELLED' && ord.paymentStatus !== 'paid';
        })
        .sort((a, b) => {
          const seqA = Number(a.orderSequence || 1);
          const seqB = Number(b.orderSequence || 1);
          if (seqA !== seqB) return seqA - seqB;
          return String(a.createdAt || '').localeCompare(String(b.createdAt || ''));
        });

      const targetOrders = unpaidActiveSiblings.length > 0 ? unpaidActiveSiblings : siblingDocs;
      const rootOrder = targetOrders[0] || o;
      resolvedPrimaryOrderId = String(
        rootOrder.primaryOrderId || rootOrder.orderId || rootOrder.id || rawLookupOrderId
      );
      consolidatedOrderIds = targetOrders.map((ord) => String(ord.orderId || ord.id));

      // Redirect supplementary order bill lookups to the single session canonical bill
      const canonicalBillId = `BILL-${resolvedPrimaryOrderId.toUpperCase()}`;
      if (!cleanIncomingBillId && canonicalBillId !== billId) {
        billId = canonicalBillId;
        billRef = adminDb.collection('restaurants').doc(tenantId).collection('bills').doc(billId);
      }

      const canonicalSnap = billId === initialBillId ? initialBillSnap : await billRef.get();
      const canonicalExisting = canonicalSnap.exists ? (canonicalSnap.data() as IBill) : null;

      if (canonicalExisting?.paymentStatus === 'paid') {
        billData = canonicalExisting;
      } else {
        // Compute consolidated bill totals matching billingService.getConsolidatedSessionOrder
        const consolidatedItems: IBill['items'] = [];
        let sumSubtotal = 0;
        let sumDiscount = 0;
        let sumTip = 0;

        for (const ord of targetOrders) {
          const itemsArr = Array.isArray(ord.items) ? ord.items : [];
          let ordItemSub = 0;
          for (const itm of itemsArr) {
            const it = (itm || {}) as Record<string, unknown>;
            const qty = Math.max(1, Number(it.count || it.quantity || 1));
            const unitPrice = Math.round(Number(it.pricePerUnit ?? it.unitPriceCents ?? it.price ?? 0));
            ordItemSub += unitPrice * qty;
            consolidatedItems.push(it as unknown as IBill['items'][number]);
          }
          sumSubtotal +=
            ord.subtotal !== undefined && Number(ord.subtotal) > 0
              ? Math.round(Number(ord.subtotal))
              : ordItemSub;
          sumDiscount += Math.round(Number(ord.discount || 0));
          sumTip += Math.round(Number(ord.tip || 0));
        }

        const isSingleOrder = targetOrders.length <= 1;
        const taxPercent = Number(
          rootOrder.taxPercent ??
            (rootOrder.subtotal && rootOrder.tax
              ? (Number(rootOrder.tax) / Number(rootOrder.subtotal)) * 100
              : 8)
        );
        const serviceChargePercent = Number(
          rootOrder.serviceChargePercent ??
            (rootOrder.subtotal && rootOrder.serviceCharge
              ? (Number(rootOrder.serviceCharge) / Number(rootOrder.subtotal)) * 100
              : 5)
        );

        const taxableAmount = Math.max(0, sumSubtotal - sumDiscount);
        const consolidatedTax = isSingleOrder
          ? Math.round(Number(rootOrder.tax || 0))
          : Math.round(taxableAmount * (taxPercent / 100));
        const consolidatedServiceCharge = isSingleOrder
          ? Math.round(Number(rootOrder.serviceCharge || 0))
          : Math.round(taxableAmount * (serviceChargePercent / 100));
        const consolidatedTotal = isSingleOrder
          ? Math.round(
              Number(
                rootOrder.total ??
                  taxableAmount + consolidatedTax + consolidatedServiceCharge + sumTip
              )
            )
          : taxableAmount + consolidatedTax + consolidatedServiceCharge + sumTip;

        if (canonicalExisting) {
          const itemsChanged =
            (canonicalExisting.items?.length || 0) !== consolidatedItems.length ||
            Math.round(Number(canonicalExisting.subtotal || 0)) !== sumSubtotal ||
            Math.round(Number(canonicalExisting.total || 0)) !== consolidatedTotal;

          if (itemsChanged) {
            billData = {
              ...canonicalExisting,
              id: billId,
              billId,
              orderId: resolvedPrimaryOrderId,
              sessionId: rawSessionId || canonicalExisting.sessionId || '',
              items: consolidatedItems,
              subtotal: sumSubtotal,
              discount: sumDiscount,
              tax: consolidatedTax,
              taxPercent,
              serviceCharge: consolidatedServiceCharge,
              serviceChargePercent,
              tip: sumTip,
              total: consolidatedTotal,
              ...(!Number(canonicalExisting.paidAmountCents || 0)
                ? { remainingAmountCents: consolidatedTotal }
                : {}),
            };
            needsBillSyncUpdate = true;
          } else {
            billData = canonicalExisting;
          }
        } else {
          const paymentStatus =
            rootOrder.paymentStatus === 'paid' || rootOrder.paymentStatus === 'refunded'
              ? rootOrder.paymentStatus
              : 'pending';
          billData = {
            id: billId,
            billId,
            orderId: resolvedPrimaryOrderId,
            tenantId,
            branchId:
              typeof rootOrder.branchId === 'string' && rootOrder.branchId
                ? rootOrder.branchId
                : 'main',
            tableId: typeof rootOrder.tableId === 'string' ? rootOrder.tableId : '',
            sessionId: rawSessionId,
            customerId:
              (typeof rootOrder.customerId === 'string' && rootOrder.customerId) ||
              (typeof o.customerId === 'string' ? o.customerId : ''),
            total: consolidatedTotal,
            currency: typeof rootOrder.currency === 'string' ? rootOrder.currency : 'INR',
            paymentStatus,
            orderStatus:
              typeof rootOrder.status === 'string' ? rootOrder.status : 'DINING_COMPLETED',
            customerName:
              (typeof rootOrder.customerName === 'string' && rootOrder.customerName) ||
              customer?.name ||
              'Guest Diner',
            customerPhone:
              (typeof rootOrder.phone === 'string' && rootOrder.phone) ||
              customer?.phone ||
              '',
            items: consolidatedItems,
            subtotal: sumSubtotal,
            tax: consolidatedTax,
            taxPercent,
            serviceCharge: consolidatedServiceCharge,
            serviceChargePercent,
            discount: sumDiscount,
            tip: sumTip,
            tableNumber: String(rootOrder.tableNumber || ''),
            invoiceNumber:
              typeof rootOrder.invoiceNumber === 'string'
                ? rootOrder.invoiceNumber
                : `INV-${resolvedPrimaryOrderId}`,
            createdAt:
              typeof rootOrder.createdAt === 'string'
                ? rootOrder.createdAt
                : new Date().toISOString(),
            paymentMethods: { cash: 0, upi: 0, card: 0, wallet: 0 },
          };
          needsBillPersistence = true;
        }
      }
    }

    if (!billData) {
      return res.status(404).json({ error: 'Bill could not be resolved.' });
    }

    // 3. Verify bill tenant alignment
    if (billData.tenantId && billData.tenantId !== tenantId) {
      return res.status(403).json({ error: 'Tenant mismatch on bill.' });
    }

    // 4. Enforce Firebase ID Token Authentication + Tenant/Branch/Customer Authorization
    const authUser = await authorizePaymentActor({
      req,
      tenantId,
      orderId: billData.orderId || orderId,
      billData,
      orderData: fallbackOrderData,
      requestSessionId: typeof requestSessionId === 'string' ? requestSessionId : undefined,
    });

    // Persist missing canonical bill atomically (or sync newly added session rounds) so /verify and /webhook always find it
    if (needsBillPersistence) {
      try {
        await billRef.create(billData);
      } catch (createErr: unknown) {
        if (isAlreadyExistsError(createErr)) {
          const latestSnap = await billRef.get();
          if (latestSnap.exists) {
            billData = latestSnap.data() as IBill;
          }
        } else {
          throw createErr;
        }
      }
    } else if (needsBillSyncUpdate && billData.paymentStatus !== 'paid') {
      await billRef.update({
        orderId: billData.orderId,
        sessionId: billData.sessionId || '',
        items: billData.items,
        subtotal: billData.subtotal,
        discount: billData.discount,
        tax: billData.tax,
        taxPercent: billData.taxPercent,
        serviceCharge: billData.serviceCharge,
        serviceChargePercent: billData.serviceChargePercent,
        tip: billData.tip || 0,
        total: billData.total,
        ...(!Number(billData.paidAmountCents || 0)
          ? { remainingAmountCents: billData.total }
          : {}),
        updatedAt: new Date().toISOString(),
      });
    }

    // Ensure all consolidated orders reference the single canonical billId & primaryOrderId
    if ((needsBillPersistence || needsBillSyncUpdate) && consolidatedOrderIds.length > 0 && resolvedPrimaryOrderId) {
      await Promise.all(
        consolidatedOrderIds.map((oid) =>
          adminDb
            .collection('restaurants')
            .doc(tenantId)
            .collection('orders')
            .doc(oid)
            .update({
              primaryOrderId: resolvedPrimaryOrderId,
              billId,
              canonicalBillId: billId,
            })
            .catch(() => undefined)
        )
      );
    }

    // Optional customer/staff split-bill action (authenticated via authorizePaymentActor above)
    const requestedAction =
      typeof req.query?.action === 'string'
        ? req.query.action.trim()
        : typeof (req.body as CreateOrderBody)?.action === 'string'
          ? String((req.body as CreateOrderBody).action).trim()
          : '';

    if (requestedAction === 'split-bill') {
      if (billData.paymentStatus === 'paid') {
        return res.status(400).json({ error: 'Cannot split an already paid bill.' });
      }
      if (Number(billData.paidAmountCents || 0) > 0) {
        return res.status(400).json({ error: 'Cannot modify split after partial payment has been made.' });
      }

      const rawSplitType = String((req.body as CreateOrderBody)?.splitType || '').trim().toUpperCase();
      if (!ALLOWED_SPLIT_TYPES.has(rawSplitType)) {
        return res.status(400).json({ error: 'Invalid splitType.' });
      }

      const nowIso = new Date().toISOString();
      const billTotalCents = Math.max(0, Math.round(Number(billData.total || 0)));

      if (rawSplitType === 'CLEAR') {
        const clearPayload = {
          isSplit: false,
          splitType: null as null,
          splits: [] as ICoverSplit[],
          remainingAmountCents: billTotalCents,
          updatedAt: nowIso,
        };
        await billRef.update(clearPayload);
        return res.status(200).json({ success: true, ...clearPayload });
      }

      const rawSplits = (req.body as CreateOrderBody)?.splits;
      if (!Array.isArray(rawSplits) || rawSplits.length < 2 || rawSplits.length > 20) {
        return res.status(400).json({ error: 'Split requires between 2 and 20 guest shares.' });
      }

      let allocatedSum = 0;
      const sanitizedSplits: ICoverSplit[] = [];
      for (let i = 0; i < rawSplits.length; i++) {
        const entry = (rawSplits[i] || {}) as Record<string, unknown>;
        const alloc = Math.round(Number(entry.allocatedAmountCents || 0));
        if (!Number.isFinite(alloc) || alloc <= 0 || alloc > billTotalCents) {
          return res.status(400).json({ error: 'Each split share must have a valid positive amount.' });
        }
        allocatedSum += alloc;
        sanitizedSplits.push({
          coverId:
            typeof entry.coverId === 'string' && entry.coverId.trim()
              ? entry.coverId.trim().slice(0, 64)
              : `COVER-${i + 1}`,
          coverNumber: i + 1,
          coverName:
            typeof entry.coverName === 'string' && entry.coverName.trim()
              ? entry.coverName.trim().slice(0, 48)
              : `Guest ${i + 1}`,
          ...(typeof entry.seatNumber === 'number' && Number.isFinite(entry.seatNumber)
            ? { seatNumber: Math.max(1, Math.min(20, Math.round(entry.seatNumber))) }
            : {}),
          allocatedAmountCents: alloc,
          paidAmountCents: 0,
          isPaid: false,
          itemIds: Array.isArray(entry.itemIds)
            ? entry.itemIds.filter((id): id is string => typeof id === 'string' && id.trim().length > 0).slice(0, 100)
            : [],
          ...(Array.isArray(entry.items)
            ? {
                items: entry.items
                  .slice(0, 100)
                  .map((it: any) => ({
                    orderItemId: String(it?.orderItemId || ''),
                    name: String(it?.name || 'Item').slice(0, 120),
                    count: Math.max(1, Math.round(Number(it?.count || 1))),
                    unitPriceCents: Math.max(0, Math.round(Number(it?.unitPriceCents || 0))),
                    totalPriceCents: Math.max(0, Math.round(Number(it?.totalPriceCents || 0))),
                  }))
              }
            : {}),
        });
      }

      if (Math.abs(allocatedSum - billTotalCents) > 1) {
        return res.status(400).json({
          error: `Split total (${allocatedSum}) must match bill total (${billTotalCents}).`,
        });
      }

      const splitPayload = {
        isSplit: true,
        splitType: rawSplitType as TSplitType,
        splits: sanitizedSplits,
        remainingAmountCents: billTotalCents,
        updatedAt: nowIso,
      };
      await billRef.update(splitPayload);
      return res.status(200).json({ success: true, ...splitPayload });
    }

    // 5. Verify bill is payable
    if (billData.paymentStatus === 'paid') {
      return res.status(400).json({
        error: 'Bill has already been paid and settled.',
        alreadyPaid: true,
        billId,
      });
    }

    if (billData.orderStatus === 'CANCELLED' || billData.orderStatus === 'ARCHIVED') {
      return res.status(400).json({ error: 'Cannot pay a cancelled or archived order.' });
    }

    // 6. Authoritative amount enforcement (integer subunits: paise/cents)
    let amountInCents = Math.round(Number(billData.total));
    if (cleanCoverId) {
      const splits = Array.isArray((billData as any).splits) ? (billData as any).splits : [];
      const targetCover = splits.find((c: any) => c.coverId === cleanCoverId);
      if (!targetCover) {
        return res.status(404).json({ error: `Split cover ${cleanCoverId} not found on bill.` });
      }
      if (targetCover.isPaid) {
        return res.status(400).json({ error: `${targetCover.coverName || 'Split share'} has already been paid.` });
      }
      amountInCents = Math.round(Number(targetCover.allocatedAmountCents));
    }
    if (!Number.isFinite(amountInCents) || amountInCents <= 0) {
      return res.status(400).json({ error: `Invalid bill payable amount: ${amountInCents}` });
    }

    const currency = String(billData.currency || 'INR').toUpperCase();

    // 7. Resolve payment provider for this tenant and create provider order
    const provider = PaymentFactory.getProviderForTenant(tenantId);
    const nowIso = new Date().toISOString();
    const resolvedCustomerId = billData.customerId || authUser.uid;

    const orderResult = await provider.createPaymentOrder({
      tenantId,
      branchId: billData.branchId || 'main',
      orderId: billData.orderId || orderId,
      billId,
      amountInCents,
      currency,
      customer: {
        id: resolvedCustomerId,
        name: customer?.name || billData.customerName || 'Guest Diner',
        email: customer?.email || authUser.email || '',
        phone: customer?.phone || billData.customerPhone || '',
      },
    });

    // 8. Persist Payment Attempt record bound to tenantId, billId, orderId, amount, and caller UID
    const attemptId = orderResult.providerOrderId;
    const attemptRef = adminDb
      .collection('restaurants')
      .doc(tenantId)
      .collection('paymentAttempts')
      .doc(attemptId);
    const attemptData: IPaymentAttempt & { createdByUid?: string; coverId?: string } = {
      attemptId,
      tenantId,
      branchId: billData.branchId || 'main',
      orderId: billData.orderId || orderId,
      billId,
      ...(cleanCoverId ? { coverId: cleanCoverId } : {}),
      provider: provider.name,
      providerOrderId: orderResult.providerOrderId,
      amount: amountInCents,
      amountInRupees: Number((amountInCents / 100).toFixed(2)),
      currency,
      status: 'PENDING',
      verificationStatus: 'unverified',
      customerId: resolvedCustomerId,
      customerName: customer?.name || billData.customerName || '',
      customerPhone: customer?.phone || billData.customerPhone || '',
      customerEmail: customer?.email || authUser.email || '',
      createdByUid: authUser.uid,
      createdAt: nowIso,
      updatedAt: nowIso,
    };

    await attemptRef.set(attemptData, { merge: true });

    const providerWithKey = provider as unknown as { keyId?: string };

    // 9. Return safe response to client
    return res.status(200).json({
      success: true,
      provider: provider.name,
      providerOrderId: orderResult.providerOrderId,
      keyId:
        providerWithKey.keyId ||
        process.env.VITE_RAZORPAY_KEY_ID ||
        process.env.RAZORPAY_KEY_ID ||
        '',
      amount: amountInCents,
      amountInRupees: Number((amountInCents / 100).toFixed(2)),
      currency,
      orderId: billData.orderId || orderId,
      billId,
      ...(cleanCoverId ? { coverId: cleanCoverId } : {}),
    });
  } catch (err: unknown) {
    if (err instanceof AuthError || err instanceof FirebaseAdminInitError) {
      return handleAuthError(res, err);
    }
    return sendInternalErrorResponse(
      res,
      '[API /payments/create-order] Error',
      err,
      'Unable to create payment order right now. Please try again shortly.'
    );
  }
}
