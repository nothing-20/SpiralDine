import type { VercelRequest, VercelResponse } from '@vercel/node';
import type { Firestore } from 'firebase-admin/firestore';
import { adminDb, FirebaseAdminInitError } from '../_lib/firebaseAdmin.js';
import {
  AuthError,
  handleAuthError,
  requireAuthenticatedUser,
  normalizeRole,
  type AuthDependencies,
} from '../_lib/authMiddleware.js';
import {
  canonicalizeWaiterRole,
  resolveBranchAuthorization,
} from '../_lib/waiterAuthMiddleware.js';
import { validateDocIdOrSend400 } from '../_lib/docIdValidator.js';

const AUTHORIZED_CRM_ROLES = new Set([
  'owner',
  'restaurant_owner',
  'admin',
  'manager',
  'branch_manager',
  'restaurant_manager',
  'floor_manager',
  'super_admin',
]);

const SENTINEL_UIDS = new Set([
  '',
  'guest',
  'guest-uid',
  'guest-diner',
  'guest_diner',
  'walk-in',
  'walk_in',
  'anonymous',
]);

export interface OwnerCustomersDeps {
  db?: Firestore;
  authDeps?: AuthDependencies;
}

interface CrmAggregateBucket {
  id: string;
  customerUid?: string;
  name: string;
  phone: string;
  email: string;
  loyaltyPoints: number;
  orderCount: number;
  totalSpend: number;
  lastVisit: string;
  orders: Array<Record<string, unknown>>;
  reservations: Array<Record<string, unknown>>;
  feedback: Array<Record<string, unknown>>;
}

function normalizePhoneTail(raw: unknown): string {
  if (typeof raw !== 'string') return '';
  const digits = raw.replace(/\D/g, '');
  return digits.length >= 7 ? digits.slice(-10) : digits;
}

function normalizeEmail(raw: unknown): string {
  return typeof raw === 'string' ? raw.trim().toLowerCase() : '';
}

function toRecordArray(val: unknown): Array<Record<string, unknown>> {
  return Array.isArray(val) ? (val as Array<Record<string, unknown>>) : [];
}

function matchesBranchFilter(
  docBranch: unknown,
  isMultiOrOwner: boolean,
  allowedBranches: string[],
  requestedBranch: string
): boolean {
  const b = typeof docBranch === 'string' ? docBranch.trim() : '';
  if (requestedBranch) {
    return b === '' || b.toLowerCase() === requestedBranch.toLowerCase();
  }
  if (isMultiOrOwner) {
    return true;
  }
  if (!b) return false;
  return allowedBranches.some((ab) => ab.toLowerCase() === b.toLowerCase());
}

export default async function handler(
  req: VercelRequest,
  res: VercelResponse,
  deps?: OwnerCustomersDeps
) {
  res.setHeader('Cache-Control', 'no-store');
  res.setHeader('X-Content-Type-Options', 'nosniff');

  if (req.method === 'OPTIONS') {
    return res.status(200).end();
  }

  if (req.method !== 'GET') {
    return res.status(405).json({ error: 'Method Not Allowed. Use GET.' });
  }

  let authUser;
  try {
    authUser = await requireAuthenticatedUser(
      req,
      {
        allowAnonymous: false,
        checkRevoked: true,
        loadUserProfile: true,
      },
      deps?.authDeps
    );
  } catch (authErr) {
    return handleAuthError(res, authErr);
  }

  const normalizedRole = normalizeRole(authUser.role);
  if (!normalizedRole || !AUTHORIZED_CRM_ROLES.has(normalizedRole)) {
    return res.status(403).json({
      error: `Forbidden: Role '${authUser.role || 'unassigned'}' is not authorized to access tenant CRM.`,
      code: 'INSUFFICIENT_ROLE',
    });
  }

  if (req.query.tenantId !== undefined && req.query.tenantId !== '') {
    if (!validateDocIdOrSend400(res, req.query.tenantId, 'tenantId')) return;
  }
  if (req.query.branchId !== undefined && req.query.branchId !== '') {
    if (!validateDocIdOrSend400(res, req.query.branchId, 'branchId')) return;
  }

  const queryTenant = typeof req.query.tenantId === 'string' ? req.query.tenantId.trim() : '';
  const queryBranch = typeof req.query.branchId === 'string' ? req.query.branchId.trim() : '';
  const querySearch = typeof req.query.search === 'string' ? req.query.search.trim().toLowerCase() : '';
  const querySegment = typeof req.query.segment === 'string' ? req.query.segment.trim() : 'all';

  const parsedPage = Number(req.query.page ?? 1);
  const parsedLimit = Number(req.query.limit ?? 100);
  if (!Number.isFinite(parsedPage) || parsedPage < 1 || !Number.isInteger(parsedPage)) {
    return res.status(400).json({ error: 'Invalid pagination parameter: page must be >= 1.' });
  }
  if (!Number.isFinite(parsedLimit) || parsedLimit < 1 || !Number.isInteger(parsedLimit)) {
    return res.status(400).json({ error: 'Invalid pagination parameter: limit must be >= 1.' });
  }
  const page = parsedPage;
  const pageLimit = Math.min(100, parsedLimit);

  // Never trust a client-supplied tenantId unless caller is Super Admin
  let effectiveTenantId = '';
  if (authUser.isSuperAdmin === true && normalizedRole === 'super_admin') {
    effectiveTenantId = queryTenant || authUser.tenantId || '';
    if (!effectiveTenantId) {
      return res.status(400).json({ error: 'tenantId query parameter is required for Super Admin.' });
    }
  } else {
    if (!authUser.tenantId) {
      return res.status(403).json({
        error: 'Forbidden: Account is not associated with any restaurant tenant.',
        code: 'TENANT_ACCESS_DENIED',
      });
    }
    if (queryTenant && queryTenant !== authUser.tenantId) {
      return res.status(403).json({
        error: 'Forbidden: Cross-tenant customer CRM access is denied.',
        code: 'TENANT_ACCESS_DENIED',
      });
    }
    effectiveTenantId = authUser.tenantId;
  }

  // Enforce server-side branch authorization
  const canonicalBranchRole = canonicalizeWaiterRole(normalizedRole) || 'waiter';
  const branchAuth = resolveBranchAuthorization(
    authUser.userDoc || {
      branchId: authUser.branchId,
      role: normalizedRole,
    },
    queryBranch || undefined,
    canonicalBranchRole
  );
  if (!branchAuth.isAuthorized) {
    return res.status(403).json({
      error: `Forbidden: Not authorized for branch '${queryBranch || 'requested'}'.`,
      code: 'BRANCH_ACCESS_DENIED',
    });
  }

  const isMultiOrOwner =
    branchAuth.assignedBranches.includes('*') ||
    branchAuth.assignedBranches.some((b) => b.toLowerCase() === 'all');

  try {
    const db = deps?.db ?? adminDb;
    const restRef = db.collection('restaurants').doc(effectiveTenantId);

    const [ordersSnap, resSnap, feedbackSnap] = await Promise.all([
      restRef.collection('orders').limit(300).get(),
      restRef.collection('reservations').get(),
      restRef.collection('satisfactionRatings').get(),
    ]);

    const rawOrders = ordersSnap.docs
      .map((d) => ({ id: d.id, ...(d.data() as Record<string, unknown>) }))
      .filter((o) =>
        matchesBranchFilter(o.branchId, isMultiOrOwner, branchAuth.assignedBranches, queryBranch)
      );

    const rawReservations = resSnap.docs
      .filter((d) => !d.id.startsWith('LOCK_'))
      .map((d) => ({ id: d.id, ...(d.data() as Record<string, unknown>) }))
      .filter((r) =>
        matchesBranchFilter(r.branchId, isMultiOrOwner, branchAuth.assignedBranches, queryBranch)
      );

    const rawFeedbacks = feedbackSnap.docs
      .map((d) => ({ id: d.id, ...(d.data() as Record<string, unknown>) }))
      .filter((f) =>
        matchesBranchFilter(f.branchId, isMultiOrOwner, branchAuth.assignedBranches, queryBranch)
      );

    // Collect only customer UIDs that actually have a tenant relationship (orders/reservations/ratings)
    const relatedCustomerUids = new Set<string>();
    for (const o of rawOrders) {
      const uid = typeof o.customerId === 'string' ? o.customerId.trim() : '';
      if (uid && !SENTINEL_UIDS.has(uid.toLowerCase())) relatedCustomerUids.add(uid);
    }
    for (const r of rawReservations) {
      const uid = typeof r.customerId === 'string' ? r.customerId.trim() : '';
      if (uid && !SENTINEL_UIDS.has(uid.toLowerCase())) relatedCustomerUids.add(uid);
    }
    for (const f of rawFeedbacks) {
      const uid = typeof f.customerId === 'string' ? f.customerId.trim() : '';
      if (uid && !SENTINEL_UIDS.has(uid.toLowerCase())) relatedCustomerUids.add(uid);
    }

    // Load customer profile summaries ONLY for matched customer UIDs (capped cleanly)
    const customerMap = new Map<string, CrmAggregateBucket>();
    const uidList = Array.from(relatedCustomerUids).slice(0, 200);
    if (uidList.length > 0 && typeof db.getAll === 'function') {
      const refs = uidList.map((uid) => db.collection('customers').doc(uid));
      const custSnaps = await db.getAll(...refs);
      for (const snap of custSnaps) {
        if (!snap.exists) continue;
        const d = (snap.data() as Record<string, unknown>) || {};
        const name = String(d.fullName || d.displayName || d.name || 'Customer');
        const phone = String(d.phoneNumber || d.phone || '');
        const email = String(d.email || '');
        const loyaltyPoints = Number(d.loyaltyPoints ?? 0) || 0;
        customerMap.set(snap.id, {
          id: snap.id,
          customerUid: typeof d.uid === 'string' ? d.uid : snap.id,
          name,
          phone,
          email,
          loyaltyPoints,
          orderCount: 0,
          totalSpend: 0,
          lastVisit: '',
          orders: [],
          reservations: [],
          feedback: [],
        });
      }
    }

    const resolveKey = (
      uidRaw: unknown,
      phoneRaw: unknown,
      emailRaw: unknown,
      nameRaw: unknown
    ): string | null => {
      const uid = typeof uidRaw === 'string' ? uidRaw.trim() : '';
      if (uid && !SENTINEL_UIDS.has(uid.toLowerCase())) {
        if (customerMap.has(uid)) return uid;
      }
      const phone = normalizePhoneTail(phoneRaw);
      const email = normalizeEmail(emailRaw);
      if (phone) {
        for (const [k, v] of customerMap.entries()) {
          if (normalizePhoneTail(v.phone) === phone) return k;
        }
      }
      if (email) {
        for (const [k, v] of customerMap.entries()) {
          if (normalizeEmail(v.email) === email) return k;
        }
      }
      if (uid && !SENTINEL_UIDS.has(uid.toLowerCase())) return uid;
      if (phone) return `ph_${phone}`;
      if (email) return `em_${email}`;
      const nm = typeof nameRaw === 'string' ? nameRaw.trim() : '';
      if (nm && !['Guest', 'Guest Diner', 'Walk-in Guest', 'Walk-in'].includes(nm)) {
        return `nm_${nm.toLowerCase()}`;
      }
      return null;
    };

    for (const o of rawOrders) {
      const key = resolveKey(o.customerId, o.customerPhone || o.phone, o.customerEmail, o.customerName);
      if (!key) continue;
      let bucket = customerMap.get(key);
      if (!bucket) {
        bucket = {
          id: key,
          customerUid: typeof o.customerId === 'string' ? o.customerId : undefined,
          name: String(o.customerName || 'Guest Diner'),
          phone: String(o.customerPhone || o.phone || ''),
          email: String(o.customerEmail || ''),
          loyaltyPoints: 0,
          orderCount: 0,
          totalSpend: 0,
          lastVisit: '',
          orders: [],
          reservations: [],
          feedback: [],
        };
        customerMap.set(key, bucket);
      }
      const statusLower = String(o.status || '').toLowerCase();
      if (statusLower !== 'cancelled') {
        bucket.orderCount += 1;
        bucket.totalSpend += Number(o.totalAmount ?? o.total ?? 0) || 0;
        const created = String(o.createdAt || '');
        if (created && (!bucket.lastVisit || new Date(created) > new Date(bucket.lastVisit))) {
          bucket.lastVisit = created;
        }
      }
      bucket.orders.push({
        id: o.id,
        orderId: o.orderId || o.id,
        total: o.total,
        totalAmount: o.totalAmount,
        status: o.status,
        tableNumber: o.tableNumber,
        branchId: o.branchId,
        createdAt: o.createdAt,
        items: toRecordArray(o.items).map((it) => ({
          name: it.name || it.itemName || 'Item',
          count: it.count ?? it.quantity ?? 1,
        })),
      });
    }

    for (const r of rawReservations) {
      const key = resolveKey(r.customerId, r.customerPhone || r.phone, r.customerEmail, r.customerName);
      if (!key) continue;
      let bucket = customerMap.get(key);
      if (!bucket) {
        bucket = {
          id: key,
          name: String(r.customerName || 'Guest Diner'),
          phone: String(r.customerPhone || r.phone || ''),
          email: String(r.customerEmail || ''),
          loyaltyPoints: 0,
          orderCount: 0,
          totalSpend: 0,
          lastVisit: '',
          orders: [],
          reservations: [],
          feedback: [],
        };
        customerMap.set(key, bucket);
      }
      bucket.reservations.push({
        id: r.id,
        date: r.date,
        time: r.time,
        guests: r.guests,
        status: r.status,
        branchId: r.branchId,
      });
      const rDate = String(r.createdAt || r.date || '');
      if (rDate && (!bucket.lastVisit || new Date(rDate) > new Date(bucket.lastVisit))) {
        bucket.lastVisit = rDate;
      }
    }

    for (const f of rawFeedbacks) {
      const key = resolveKey(f.customerId, f.customerPhone, f.customerEmail, f.customerName);
      if (!key) continue;
      const bucket = customerMap.get(key);
      if (bucket) {
        bucket.feedback.push({
          id: f.id,
          rating: f.rating ?? f.overallRating ?? f.stars,
          comment: f.comment ?? f.feedback ?? '',
          createdAt: f.createdAt,
        });
      }
    }

    const nowMs = Date.now();
    const thirtyDaysMs = 30 * 24 * 60 * 60 * 1000;

    const aggregated = Array.from(customerMap.values())
      .filter((c) => c.orderCount > 0 || c.reservations.length > 0 || c.feedback.length > 0)
      .map((c) => {
        const visits = c.orderCount;
        const spend = c.totalSpend;
        const aov = visits > 0 ? Math.round(spend / visits) : 0;
        const itemCounts: Record<string, number> = {};
        for (const o of c.orders) {
          for (const it of toRecordArray(o.items)) {
            const nm = String(it.name || '');
            if (nm) itemCounts[nm] = (itemCounts[nm] || 0) + (Number(it.count || 1) || 1);
          }
        }
        const topItems = Object.entries(itemCounts)
          .sort((a, b) => b[1] - a[1])
          .map(([name]) => name)
          .slice(0, 3);

        const lastVisitMs = c.lastVisit ? new Date(c.lastVisit).getTime() : 0;
        const isInactive = lastVisitMs > 0 && nowMs - lastVisitMs > thirtyDaysMs;
        let segment: 'New' | 'Returning' | 'Frequent' | 'Inactive' = 'New';
        if (isInactive) segment = 'Inactive';
        else if (visits >= 5 || spend > 250) segment = 'Frequent';
        else if (visits >= 2) segment = 'Returning';

        return {
          id: c.id,
          customerUid: c.customerUid,
          name: c.name || 'Customer',
          phone: c.phone || '',
          email: c.email || '',
          totalVisits: visits,
          totalSpend: spend,
          averageOrderValue: aov,
          lastVisit: c.lastVisit ? new Date(c.lastVisit).toLocaleDateString() : '—',
          lastVisitIso: c.lastVisit || null,
          topItems,
          loyaltyPoints: c.loyaltyPoints || 0,
          segment,
          orders: c.orders,
          reservations: c.reservations,
          feedback: c.feedback,
        };
      })
      .sort((a, b) => b.totalSpend - a.totalSpend);

    const filtered = aggregated.filter((c) => {
      if (querySegment && querySegment !== 'all' && c.segment !== querySegment) {
        return false;
      }
      if (querySearch) {
        const matchName = c.name.toLowerCase().includes(querySearch);
        const matchPhone = c.phone.toLowerCase().includes(querySearch);
        const matchEmail = c.email.toLowerCase().includes(querySearch);
        if (!matchName && !matchPhone && !matchEmail) return false;
      }
      return true;
    });

    const total = filtered.length;
    const start = (page - 1) * pageLimit;
    const paginated = filtered.slice(start, start + pageLimit);

    return res.status(200).json({
      success: true,
      tenantId: effectiveTenantId,
      branchScope: isMultiOrOwner ? '*' : branchAuth.assignedBranches,
      page,
      limit: pageLimit,
      total,
      totalPages: Math.max(1, Math.ceil(total / pageLimit)),
      customers: paginated,
    });
  } catch (err: unknown) {
    if (err instanceof AuthError) {
      return handleAuthError(res, err);
    }
    if (err instanceof FirebaseAdminInitError) {
      return handleAuthError(res, err);
    }
    console.error('[api/owner/customers] Error:', err);
    return res.status(500).json({ error: 'Unable to load tenant customer directory.' });
  }
}
