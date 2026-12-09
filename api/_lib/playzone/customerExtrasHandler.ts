import crypto from 'node:crypto';
import type { VercelRequest, VercelResponse } from '@vercel/node';
import { enforceRateLimit } from '../rateLimiter.js';
import { isValidDocId, validateDocIdOrSend400 } from '../docIdValidator.js';
import { requireAuthenticatedUser, verifyRequestAuth, type AuthDependencies } from '../authMiddleware.js';
import { resolveDinerPerks } from '../../../src/shared/domain/playzone/types.js';
import { getTodayUtcDateKey } from '../../../src/shared/domain/playzone/quizBank.js';

export const CUSTOMER_EXTRAS_ACTIONS = new Set([
  'service-request',
  'table-cart-get',
  'table-cart-mutate',
  'waitlist-status',
  'waitlist-join',
  'waitlist-update',
  'claim-reward',
  'validate-reward',
]);

export interface GroupCartItemRecord {
  itemId: string;
  name: string;
  price: number;
  imageUrl?: string;
  isVeg?: boolean;
  count: number;
  addedBy: string;
  notes?: string;
}

const ALLOWED_SERVICE_TYPES = new Set([
  'Water Refill',
  'Extra Plates/Cutlery',
  'Clean Table',
  'Call Waiter',
  'Request Bill',
]);

function normalizeTableDocId(rawTable: unknown): string {
  const clean = String(rawTable || '')
    .trim()
    .replace(/[^a-zA-Z0-9_-]/g, '')
    .slice(0, 24);
  if (!clean) return 'TBL-1';
  return clean.toUpperCase().startsWith('TBL-') ? clean.toUpperCase() : `TBL-${clean.toUpperCase()}`;
}

async function resolveCanonicalTenant(
  firestore: any,
  rawTenantId: string
): Promise<{ tenantId: string; tenantData: Record<string, any> }> {
  const directRest = await firestore.collection('restaurants').doc(rawTenantId).get().catch(() => null);
  const directTenant = await firestore.collection('tenants').doc(rawTenantId).get().catch(() => null);
  if (directRest?.exists || directTenant?.exists) {
    return {
      tenantId: rawTenantId,
      tenantData: {
        ...(directRest?.exists ? directRest.data() : {}),
        ...(directTenant?.exists ? directTenant.data() : {}),
      },
    };
  }

  for (const colName of ['tenants', 'restaurants']) {
    const snap = await firestore.collection(colName).where('slug', '==', rawTenantId).limit(1).get().catch(() => null);
    if (snap && !snap.empty) {
      const matched = snap.docs[0];
      return {
        tenantId: matched.id,
        tenantData: matched.data() || {},
      };
    }
  }

  return { tenantId: rawTenantId, tenantData: {} };
}

async function resolveTableAndBranchContext(
  firestore: any,
  tenantId: string,
  tenantData: Record<string, any>,
  rawTableNumber: string,
  rawTableId?: unknown,
  rawBranchId?: unknown
): Promise<{
  tableId: string;
  tableNumber: string;
  tableName: string;
  branchId: string;
}> {
  const cleanTable = rawTableNumber.replace(/^TBL-/i, '').trim() || 'Bar';
  const candidateTableId = typeof rawTableId === 'string' && rawTableId.trim() ? rawTableId.trim() : '';
  const tblCol = firestore.collection('restaurants').doc(tenantId).collection('tables');

  let matchedTable: Record<string, any> | null = null;
  let matchedTableId = candidateTableId || (cleanTable === 'Bar' ? 'Bar' : `TBL-${cleanTable}`);

  if (candidateTableId) {
    const snap = await tblCol.doc(candidateTableId).get().catch(() => null);
    if (snap?.exists) {
      matchedTable = snap.data() || null;
      matchedTableId = snap.id;
    }
  }

  if (!matchedTable && cleanTable !== 'Bar') {
    const tblDocId = `TBL-${cleanTable}`;
    const snapDirect = await tblCol.doc(tblDocId).get().catch(() => null);
    if (snapDirect?.exists) {
      matchedTable = snapDirect.data() || null;
      matchedTableId = snapDirect.id;
    } else {
      const qByNum = await tblCol.where('tableNumber', '==', cleanTable).limit(1).get().catch(() => null);
      if (qByNum && !qByNum.empty) {
        matchedTable = qByNum.docs[0].data() || null;
        matchedTableId = qByNum.docs[0].id;
      } else {
        const qByNumber = await tblCol.where('number', '==', cleanTable).limit(1).get().catch(() => null);
        if (qByNumber && !qByNumber.empty) {
          matchedTable = qByNumber.docs[0].data() || null;
          matchedTableId = qByNumber.docs[0].id;
        }
      }
    }
  }

  const finalTableNumber = String(matchedTable?.tableNumber || matchedTable?.number || cleanTable);
  const finalTableName = String(matchedTable?.tableName || matchedTable?.name || `Table ${finalTableNumber}`);

  const tableBranch = typeof matchedTable?.branchId === 'string' ? matchedTable.branchId.trim() : '';
  const bodyBranch = typeof rawBranchId === 'string' ? rawBranchId.trim() : '';
  let resolvedBranch =
    tableBranch ||
    (bodyBranch && bodyBranch.toLowerCase() !== 'main' ? bodyBranch : '') ||
    (typeof tenantData?.defaultBranchId === 'string' ? tenantData.defaultBranchId.trim() : '') ||
    (typeof tenantData?.branchId === 'string' ? tenantData.branchId.trim() : '');

  if (!resolvedBranch || resolvedBranch.toLowerCase() === 'main') {
    const branchesSnap = await firestore
      .collection('restaurants')
      .doc(tenantId)
      .collection('branches')
      .limit(2)
      .get()
      .catch(() => null);
    if (branchesSnap && !branchesSnap.empty && branchesSnap.size === 1) {
      const bDoc = branchesSnap.docs[0];
      const bId = String(bDoc.data()?.branchId || bDoc.id || '').trim();
      if (bId) resolvedBranch = bId;
    }
  }

  if (!resolvedBranch) {
    const empSnap = await firestore
      .collection('employees')
      .where('tenantId', '==', tenantId)
      .where('status', '==', 'active')
      .limit(10)
      .get()
      .catch(() => null);
    if (empSnap && !empSnap.empty) {
      const waiterEmp = empSnap.docs.find((d: any) => {
        const r = String(d.data()?.role || '').toLowerCase();
        return r === 'waiter' || r === 'captain';
      }) || empSnap.docs[0];
      const empBranch = String(waiterEmp?.data()?.branchId || waiterEmp?.data()?.assignedBranchId || '').trim();
      if (empBranch && empBranch !== '*' && empBranch.toLowerCase() !== 'all') {
        resolvedBranch = empBranch;
      }
    }
  }

  return {
    tableId: matchedTableId,
    tableNumber: finalTableNumber,
    tableName: finalTableName,
    branchId: (resolvedBranch || bodyBranch || 'main').slice(0, 48),
  };
}

export async function handleCustomerExtrasAction(
  req: VercelRequest,
  res: VercelResponse,
  firestore: any,
  action: string,
  body: Record<string, any>,
  authDeps?: AuthDependencies
) {
  // 1. 1-Tap Quick Service Request (Menu & QR Portal)
  if (req.method === 'POST' && action === 'service-request') {
    if (!enforceRateLimit(req, res, { keyPrefix: 'pz_service_req', maxRequests: 25, windowMs: 60_000 })) {
      return;
    }

    const rawTenantId = validateDocIdOrSend400(res, body.tenantId, 'tenantId');
    if (!rawTenantId) return;

    const { tenantId, tenantData } = await resolveCanonicalTenant(firestore, rawTenantId);

    const rawType = String(body.type || 'Call Waiter').trim();
    const requestType = ALLOWED_SERVICE_TYPES.has(rawType) ? rawType : 'Call Waiter';
    const rawTable = String(body.tableNumber || 'Bar').trim().slice(0, 20) || 'Bar';

    let customerId = 'table-guest';
    if (req.headers.authorization) {
      try {
        const authCtx = await verifyRequestAuth(req, { allowAnonymous: true }, authDeps);
        customerId = authCtx.uid;
      } catch {
        // Allow QR table-side quick request cleanly
      }
    }

    const ctx = await resolveTableAndBranchContext(
      firestore,
      tenantId,
      tenantData,
      rawTable,
      body.tableId,
      body.branchId
    );

    const requestId = `REQ-${Date.now().toString(36).slice(-4).toUpperCase()}${crypto.randomBytes(2).toString('hex').toUpperCase()}`;
    const nowIso = new Date().toISOString();
    const isBill = requestType.toLowerCase().includes('bill');

    const payload = {
      id: requestId,
      requestId,
      tenantId,
      branchId: ctx.branchId,
      sessionId: typeof body.sessionId === 'string' ? body.sessionId.trim().slice(0, 64) : '',
      orderId: typeof body.orderId === 'string' && body.orderId.trim() ? body.orderId.trim().slice(0, 64) : null,
      customerId,
      tableId: ctx.tableId,
      tableNumber: ctx.tableNumber,
      tableNum: ctx.tableNumber,
      tableName: ctx.tableName,
      type: requestType,
      requestType,
      priority: isBill ? 'high' : 'normal',
      description: `Customer at Table ${ctx.tableNumber} requested ${requestType}.`,
      status: 'Pending',
      acceptedBy: null,
      createdAt: nowIso,
      updatedAt: nowIso,
    };

    await firestore.collection('restaurants').doc(tenantId).collection('waiterRequests').doc(requestId).set(payload);

    return res.status(200).json({
      success: true,
      request: payload,
    });
  }

  // 2. Shared Group Table Cart (GET)
  if (req.method === 'GET' && action === 'table-cart-get') {
    if (!enforceRateLimit(req, res, { keyPrefix: 'pz_tcart_get', maxRequests: 90, windowMs: 60_000 })) {
      return;
    }

    const tenantId = validateDocIdOrSend400(res, req.query.tenant, 'tenant');
    if (!tenantId) return;

    const tableDocId = normalizeTableDocId(req.query.table);
    const snap = await firestore.collection('restaurants').doc(tenantId).collection('tableCarts').doc(tableDocId).get();
    const data = snap.exists ? snap.data() || {} : {};

    return res.status(200).json({
      tenantId,
      tableId: tableDocId,
      items: Array.isArray(data.items) ? data.items : [],
      updatedAt: data.updatedAt || null,
    });
  }

  // 3. Shared Group Table Cart (MUTATE)
  if (req.method === 'POST' && action === 'table-cart-mutate') {
    if (!enforceRateLimit(req, res, { keyPrefix: 'pz_tcart_mut', maxRequests: 60, windowMs: 60_000 })) {
      return;
    }

    const tenantId = validateDocIdOrSend400(res, body.tenantId, 'tenantId');
    if (!tenantId) return;

    const tableDocId = normalizeTableDocId(body.tableNumber);
    const op = String(body.op || 'add').toLowerCase();
    const addedBy = String(body.addedBy || 'Friend').trim().replace(/[<>]/g, '').slice(0, 24) || 'Friend';

    const cartRef = firestore.collection('restaurants').doc(tenantId).collection('tableCarts').doc(tableDocId);
    const nowIso = new Date().toISOString();

    const updated = await firestore.runTransaction(async (tx: any) => {
      const snap = await tx.get(cartRef);
      const prev = snap.exists ? snap.data() || {} : {};
      let items: GroupCartItemRecord[] = Array.isArray(prev.items) ? [...prev.items] : [];

      if (op === 'clear') {
        items = [];
      } else if (op === 'import' && Array.isArray(body.items)) {
        for (const incoming of body.items.slice(0, 40)) {
          const itemId = String(incoming?.itemId || '').trim();
          const name = String(incoming?.name || '').trim().slice(0, 80);
          const count = Math.max(1, Math.min(30, Math.round(Number(incoming?.count) || 1)));
          const price = Math.max(0, Number(incoming?.price) || 0);
          if (!itemId || !name) continue;
          const idx = items.findIndex((i) => i.itemId === itemId && i.addedBy === addedBy);
          if (idx >= 0) {
            items[idx] = { ...items[idx], count: Math.min(50, items[idx].count + count) };
          } else {
            items.push({
              itemId,
              name,
              price,
              imageUrl: typeof incoming?.imageUrl === 'string' ? incoming.imageUrl.slice(0, 400) : '',
              isVeg: Boolean(incoming?.isVeg),
              count,
              addedBy,
              notes: typeof incoming?.notes === 'string' ? incoming.notes.slice(0, 120) : '',
            });
          }
        }
      } else {
        const itemId = String(body.itemId || '').trim();
        if (!itemId) {
          throw new Error('itemId is required.');
        }

        if (op === 'add') {
          const name = String(body.name || '').trim().slice(0, 80);
          const price = Math.max(0, Number(body.price) || 0);
          const delta = Math.max(1, Math.min(20, Math.round(Number(body.count) || 1)));
          const idx = items.findIndex((i) => i.itemId === itemId && i.addedBy === addedBy);
          if (idx >= 0) {
            items[idx] = { ...items[idx], count: Math.min(50, items[idx].count + delta) };
          } else if (name) {
            items.push({
              itemId,
              name,
              price,
              imageUrl: typeof body.imageUrl === 'string' ? body.imageUrl.slice(0, 400) : '',
              isVeg: Boolean(body.isVeg),
              count: delta,
              addedBy,
              notes: typeof body.notes === 'string' ? body.notes.slice(0, 120) : '',
            });
          }
        } else if (op === 'set') {
          const nextCount = Math.max(0, Math.min(50, Math.round(Number(body.count) || 0)));
          const targetBy = String(body.targetAddedBy || addedBy).trim();
          const idx = items.findIndex((i) => i.itemId === itemId && i.addedBy === targetBy);
          if (idx >= 0) {
            if (nextCount <= 0) {
              items.splice(idx, 1);
            } else {
              items[idx] = { ...items[idx], count: nextCount };
            }
          }
        }
      }

      tx.set(
        cartRef,
        {
          tenantId,
          tableId: tableDocId,
          tableNumber: tableDocId.replace(/^TBL-/i, ''),
          items,
          updatedAt: nowIso,
        },
        { merge: true }
      );

      return items;
    });

    return res.status(200).json({
      success: true,
      tenantId,
      tableId: tableDocId,
      items: updated,
      updatedAt: nowIso,
    });
  }

  // 4. Entrance Waitlist Status (GET)
  if (req.method === 'GET' && action === 'waitlist-status') {
    if (!enforceRateLimit(req, res, { keyPrefix: 'pz_wait_stat', maxRequests: 60, windowMs: 60_000 })) {
      return;
    }

    const tenantId = validateDocIdOrSend400(res, req.query.tenant, 'tenant');
    if (!tenantId) return;

    const tokenId = typeof req.query.token === 'string' && isValidDocId(req.query.token.trim())
      ? req.query.token.trim()
      : '';

    const [tenantSnap, restSnap, tablesSnap, waitlistSnap] = await Promise.all([
      firestore.collection('tenants').doc(tenantId).get(),
      firestore.collection('restaurants').doc(tenantId).get(),
      firestore.collection('restaurants').doc(tenantId).collection('tables').get(),
      firestore.collection('restaurants').doc(tenantId).collection('waitlist').limit(100).get(),
    ]);

    const meta = (tenantSnap.exists ? tenantSnap.data() : restSnap.exists ? restSnap.data() : {}) || {};
    const tables = tablesSnap.docs.map((d: any) => d.data() || {});
    const totalTables = tables.length;
    const availableTables = tables.filter((t: any) => {
      const st = String(t.status || '').toLowerCase();
      return t.isActive !== false && (st === 'available' || st === '' || st === 'free');
    }).length;

    const allQueue = waitlistSnap.docs.map((d: any) => ({ id: d.id, ...(d.data() || {}) }));
    const activeWaiting = allQueue
      .filter((q: any) => q.status === 'waiting' || q.status === 'notified')
      .sort((a: any, b: any) => (Number(a.queueNumber) || 0) - (Number(b.queueNumber) || 0));

    const myEntry = tokenId ? allQueue.find((q: any) => q.id === tokenId) || null : null;
    const aheadCount = myEntry
      ? activeWaiting.filter((q: any) => Number(q.queueNumber) < Number(myEntry.queueNumber) && q.status === 'waiting').length
      : activeWaiting.filter((q: any) => q.status === 'waiting').length;

    const estimatedWaitMinutes = availableTables > 0 ? 0 : Math.max(5, (aheadCount + 1) * 10);

    return res.status(200).json({
      tenantId,
      restaurantName: String(meta.restaurantName || meta.name || 'Restaurant'),
      totalTables,
      availableTables,
      waitingCount: activeWaiting.filter((q: any) => q.status === 'waiting').length,
      estimatedWaitMinutes,
      myToken: myEntry
        ? {
            id: myEntry.id,
            tokenCode: myEntry.tokenCode,
            queueNumber: myEntry.queueNumber,
            name: myEntry.name,
            partySize: myEntry.partySize,
            status: myEntry.status,
            aheadCount: myEntry.status === 'waiting' ? aheadCount : 0,
            estimatedWaitMinutes: myEntry.status === 'waiting' ? Math.max(5, (aheadCount + 1) * 10) : 0,
            assignedTable: myEntry.assignedTable || null,
            createdAt: myEntry.createdAt,
          }
        : null,
    });
  }

  // 5. Entrance Waitlist Join (POST)
  if (req.method === 'POST' && action === 'waitlist-join') {
    if (!enforceRateLimit(req, res, { keyPrefix: 'pz_wait_join', maxRequests: 15, windowMs: 60_000 })) {
      return;
    }

    const tenantId = validateDocIdOrSend400(res, body.tenantId, 'tenantId');
    if (!tenantId) return;

    const name = String(body.name || '').trim().replace(/[<>]/g, '').slice(0, 40);
    const phone = String(body.phone || '').trim().replace(/[^0-9+\- ]/g, '').slice(0, 18);
    const partySize = Math.max(1, Math.min(20, Math.round(Number(body.partySize) || 2)));

    if (!name) {
      return res.status(400).json({ error: 'Please enter your name.' });
    }

    const counterRef = firestore.collection('restaurants').doc(tenantId).collection('waitlist').doc('_counter');
    const nowIso = new Date().toISOString();

    const created = await firestore.runTransaction(async (tx: any) => {
      const cSnap = await tx.get(counterRef);
      const todayKey = getTodayUtcDateKey();
      const prev = cSnap.exists ? cSnap.data() || {} : {};
      const nextNum = prev.dateKey === todayKey ? (Number(prev.lastNumber) || 0) + 1 : 1;

      const tokenId = `WL-${todayKey.replace(/-/g, '')}-${String(nextNum).padStart(3, '0')}`;
      const tokenCode = `Q-${String(nextNum).padStart(3, '0')}`;
      const tokenRef = firestore.collection('restaurants').doc(tenantId).collection('waitlist').doc(tokenId);

      const entry = {
        id: tokenId,
        tenantId,
        tokenCode,
        queueNumber: nextNum,
        name,
        phone,
        partySize,
        status: 'waiting',
        createdAt: nowIso,
        updatedAt: nowIso,
      };

      tx.set(counterRef, { dateKey: todayKey, lastNumber: nextNum, updatedAt: nowIso }, { merge: true });
      tx.set(tokenRef, entry);
      return entry;
    });

    return res.status(200).json({
      success: true,
      token: created,
    });
  }

  // 6. Staff Waitlist Update (POST)
  if (req.method === 'POST' && action === 'waitlist-update') {
    const authUser = await requireAuthenticatedUser(req, { allowAnonymous: false }, authDeps);
    const tenantId = validateDocIdOrSend400(res, body.tenantId, 'tenantId');
    if (!tenantId) return;
    const tokenId = validateDocIdOrSend400(res, body.tokenId, 'tokenId');
    if (!tokenId) return;

    const nextStatus = String(body.status || '').trim().toLowerCase();
    if (!['waiting', 'notified', 'seated', 'cancelled'].includes(nextStatus)) {
      return res.status(400).json({ error: 'Invalid waitlist status.' });
    }

    const userSnap = await firestore.collection('users').doc(authUser.uid).get();
    const userData = userSnap.exists ? userSnap.data() || {} : {};
    const isStaffForTenant =
      userData.role === 'super_admin' ||
      (userData.tenantId === tenantId && ['owner', 'restaurant_owner', 'manager', 'waiter', 'staff'].includes(userData.role));

    if (!isStaffForTenant) {
      return res.status(403).json({ error: 'Only restaurant staff can update waitlist tokens.' });
    }

    const updatePayload: Record<string, any> = {
      status: nextStatus,
      updatedAt: new Date().toISOString(),
      updatedBy: authUser.uid,
    };
    if (typeof body.assignedTable === 'string' && body.assignedTable.trim()) {
      updatePayload.assignedTable = body.assignedTable.trim().slice(0, 16);
    }

    await firestore.collection('restaurants').doc(tenantId).collection('waitlist').doc(tokenId).update(updatePayload);
    return res.status(200).json({ success: true });
  }

  // 7. Claim Opt-In Play Zone Reward Voucher (POST)
  if (req.method === 'POST' && action === 'claim-reward') {
    if (!enforceRateLimit(req, res, { keyPrefix: 'pz_claim_reward', maxRequests: 10, windowMs: 60_000 })) {
      return;
    }

    const authUser = await requireAuthenticatedUser(req, { allowAnonymous: true }, authDeps);
    const tenantId = validateDocIdOrSend400(res, body.tenantId, 'tenantId');
    if (!tenantId) return;

    const [tenantSnap, restSnap, profileSnap] = await Promise.all([
      firestore.collection('tenants').doc(tenantId).get(),
      firestore.collection('restaurants').doc(tenantId).get(),
      firestore.collection('playProfiles').doc(authUser.uid).get(),
    ]);

    const mergedMeta = {
      ...(restSnap.exists ? restSnap.data() : {}),
      ...(tenantSnap.exists ? tenantSnap.data() : {}),
    };
    const perks = resolveDinerPerks(mergedMeta);

    if (!perks.playRewardEnabled) {
      return res.status(400).json({ error: 'This restaurant has not enabled Play Zone rewards yet.' });
    }

    const minPoints = perks.playRewardMinPoints || 200;
    const discountAmount = perks.playRewardDiscountAmount || 50;
    const minOrder = perks.playRewardMinOrder || 299;
    const rewardTitle = perks.playRewardTitle || `₹${discountAmount} Play Zone Treat`;

    const prof = profileSnap.exists ? profileSnap.data() || {} : {};
    const spiralPoints = Number(prof.spiralPoints) || 0;
    if (spiralPoints < minPoints) {
      return res.status(400).json({
        error: `You need ${minPoints} Spiral Points to unlock this reward (currently ${spiralPoints}).`,
      });
    }

    const todayKey = getTodayUtcDateKey();
    const dailyClaimRef = firestore
      .collection('playProfiles')
      .doc(authUser.uid)
      .collection('dailyRewards')
      .doc(`${tenantId}_${todayKey}`);

    const existingClaim = await dailyClaimRef.get();
    if (existingClaim.exists) {
      const existingData = existingClaim.data() || {};
      return res.status(200).json({
        success: true,
        alreadyClaimedToday: true,
        voucher: {
          code: existingData.code,
          title: existingData.title || rewardTitle,
          discountAmount: Number(existingData.discountAmount) || discountAmount,
          minOrder: Number(existingData.minOrder) || minOrder,
          expiresAt: existingData.expiresAt,
        },
      });
    }

    const code = `PZ-${crypto.randomBytes(3).toString('hex').toUpperCase()}`;
    const nowMs = Date.now();
    const nowIso = new Date(nowMs).toISOString();
    const expiresIso = new Date(nowMs + 48 * 60 * 60 * 1000).toISOString();

    const couponRef = firestore.collection('restaurants').doc(tenantId).collection('coupons').doc(code);

    await firestore.runTransaction(async (tx: any) => {
      tx.set(couponRef, {
        code,
        name: rewardTitle,
        description: `Play Zone reward unlocked with ${minPoints} Spiral Points`,
        type: 'fixed',
        discountType: 'fixed',
        discountValue: discountAmount,
        value: discountAmount,
        minOrderSubtotal: minOrder,
        minOrderValue: minOrder,
        globalUsageLimit: 1,
        redemptionCount: 0,
        status: 'active',
        isActive: true,
        startDate: nowIso,
        endDate: expiresIso,
        playZoneReward: true,
        uid: authUser.uid,
        createdAt: nowIso,
      });

      tx.set(dailyClaimRef, {
        code,
        tenantId,
        title: rewardTitle,
        discountAmount,
        minOrder,
        claimedAt: nowIso,
        expiresAt: expiresIso,
      });
    });

    return res.status(200).json({
      success: true,
      alreadyClaimedToday: false,
      voucher: {
        code,
        title: rewardTitle,
        discountAmount,
        minOrder,
        expiresAt: expiresIso,
      },
    });
  }

  // 8. Validate Coupon / Play Zone Reward Voucher (GET)
  if (req.method === 'GET' && action === 'validate-reward') {
    if (!enforceRateLimit(req, res, { keyPrefix: 'pz_val_reward', maxRequests: 30, windowMs: 60_000 })) {
      return;
    }

    const tenantId = validateDocIdOrSend400(res, req.query.tenant, 'tenant');
    if (!tenantId) return;

    const code = String(req.query.code || '').trim().toUpperCase();
    if (!code || !isValidDocId(code)) {
      return res.status(400).json({ valid: false, error: 'Invalid voucher code format.' });
    }

    const couponSnap = await firestore.collection('restaurants').doc(tenantId).collection('coupons').doc(code).get();
    if (!couponSnap.exists) {
      return res.status(200).json({ valid: false, error: 'Voucher code not found for this restaurant.' });
    }

    const data = couponSnap.data() || {};
    if (data.status !== 'active' && data.isActive !== true) {
      return res.status(200).json({ valid: false, error: 'Voucher is inactive or already used.' });
    }
    if (typeof data.globalUsageLimit === 'number' && Number(data.redemptionCount || 0) >= data.globalUsageLimit) {
      return res.status(200).json({ valid: false, error: 'Voucher has already been redeemed.' });
    }
    if (data.endDate && Date.now() > new Date(String(data.endDate)).getTime()) {
      return res.status(200).json({ valid: false, error: 'Voucher has expired.' });
    }

    return res.status(200).json({
      valid: true,
      voucher: {
        code,
        title: String(data.name || 'Play Zone Reward'),
        type: String(data.type || 'fixed'),
        discountValue: Number(data.discountValue || data.value || 0),
        minOrderSubtotal: Number(data.minOrderSubtotal || data.minOrderValue || 0),
      },
    });
  }

  return res.status(400).json({ error: 'Unsupported customer extra action.' });
}
