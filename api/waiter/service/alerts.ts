import type { VercelRequest, VercelResponse } from '@vercel/node';
import type { Firestore } from 'firebase-admin/firestore';
import { adminDb } from '../../_lib/firebaseAdmin.js';
import {
  requireActiveWaiterContext,
  handleWaiterAuthError,
  type VerifiedWaiterContext,
} from '../../_lib/waiterAuthMiddleware.js';
import type { AuthDependencies } from '../../_lib/authMiddleware.js';

export interface ServiceAlertsDependencies {
  authDeps?: AuthDependencies;
  db?: Firestore | any;
}

export interface PickupAlertItem {
  id: string;
  orderId: string;
  tableId: string;
  tableNumber: string;
  branchId: string;
  status: string;
  createdAt: string;
  readyAt: string;
  elapsedSeconds: number;
  items: Array<{
    name: string;
    quantity: number;
    station?: string;
    notes?: string;
  }>;
  assignedWaiterId: string | null;
  assignedWaiterName: string | null;
}

export interface AssistanceRequestItem {
  id: string;
  tableId: string;
  tableNumber: string;
  branchId: string;
  requestType: string;
  status: string;
  priority: string;
  description: string;
  createdAt: string;
  claimedBy: string | null;
  claimedById: string | null;
  claimedAt: string | null;
  elapsedSeconds: number;
}

export default async function handleServiceAlerts(
  req: VercelRequest,
  res: VercelResponse,
  deps?: ServiceAlertsDependencies
) {
  if (req.method === 'OPTIONS') {
    return res.status(200).end();
  }

  if (req.method !== 'GET' && req.method !== 'POST') {
    return res.status(405).json({
      success: false,
      error: 'Method Not Allowed. Only GET or POST are permitted.',
      code: 'METHOD_NOT_ALLOWED',
      statusCode: 405,
      timestamp: Date.now(),
    });
  }

  try {
    const firestore = deps?.db || adminDb;
    const body = req.body || {};
    const query = req.query || {};

    const targetTenantId = (typeof query.tenantId === 'string' ? query.tenantId.trim() : '') ||
      (typeof body.tenantId === 'string' ? body.tenantId.trim() : undefined);

    const targetBranchId = (typeof query.branchId === 'string' ? query.branchId.trim() : '') ||
      (typeof body.branchId === 'string' ? body.branchId.trim() : undefined);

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
    const now = Date.now();

    // 2. Fetch Active Kitchen Pickup Alerts (Orders where status == 'READY')
    const ordersCol = firestore.collection(`restaurants/${tenantId}/orders`);
    const ordersSnap = await ordersCol.where('status', '==', 'READY').get();

    const pickupAlerts: PickupAlertItem[] = [];
    ordersSnap.forEach((docSnap: any) => {
      const data = docSnap.data() || {};
      const orderBranch = (data.branchId as string)?.trim() || '';

      // Branch isolation: check if order matches staff authorized branch
      if (
        !ctx.isMultiBranch &&
        effectiveBranchId &&
        effectiveBranchId !== '*' &&
        orderBranch &&
        orderBranch !== effectiveBranchId
      ) {
        return;
      }

      const orderId = (data.orderId as string)?.trim() || docSnap.id;
      const readyAt = data.readyAt || data.updatedAt || data.createdAt || new Date(now).toISOString();
      const readyTime = new Date(readyAt).getTime() || now;
      const elapsedSeconds = Math.max(0, Math.floor((now - readyTime) / 1000));

      const rawItems = Array.isArray(data.items) ? data.items : [];
      const items = rawItems.map((item: any) => ({
        name: String(item.name || 'Dish'),
        quantity: Number(item.quantity) || 1,
        station: item.station ? String(item.station) : undefined,
        notes: item.notes ? String(item.notes) : undefined,
      }));

      pickupAlerts.push({
        id: docSnap.id,
        orderId,
        tableId: (data.tableId as string)?.trim() || '',
        tableNumber: String(data.tableNumber || data.table || '—'),
        branchId: orderBranch,
        status: 'READY',
        createdAt: data.createdAt || new Date(now).toISOString(),
        readyAt,
        elapsedSeconds,
        items,
        assignedWaiterId: data.waiterId || data.assignedWaiterId || null,
        assignedWaiterName: data.waiterName || data.assignedWaiterName || null,
      });
    });

    // Sort pickup alerts: oldest first (escalated attention)
    pickupAlerts.sort((a, b) => b.elapsedSeconds - a.elapsedSeconds);

    // 3. Fetch Active Tableside Assistance Requests
    const waiterReqCol = firestore.collection(`restaurants/${tenantId}/waiterRequests`);
    const waiterReqSnap = await waiterReqCol.get();

    const assistanceRequests: AssistanceRequestItem[] = [];
    waiterReqSnap.forEach((docSnap: any) => {
      const data = docSnap.data() || {};
      const status = String(data.status || 'Pending').trim().toLowerCase();

      // Exclude completed, cancelled, or rejected requests
      if (status === 'completed' || status === 'cancelled' || status === 'rejected' || status === 'resolved') {
        return;
      }

      // Exclude food order placement alerts (those are handled via kitchen KOT)
      const reqType = String(data.requestType || data.type || 'Call Waiter').trim();
      if (reqType.toLowerCase() === 'new order placed') {
        return;
      }

      const reqBranch = (data.branchId as string)?.trim() || '';
      if (
        !ctx.isMultiBranch &&
        effectiveBranchId &&
        effectiveBranchId !== '*' &&
        reqBranch &&
        reqBranch !== effectiveBranchId
      ) {
        return;
      }

      const createdAt = data.createdAt || new Date(now).toISOString();
      const createdTime = new Date(createdAt).getTime() || now;
      const elapsedSeconds = Math.max(0, Math.floor((now - createdTime) / 1000));

      const isClaimed = status === 'accepted' || status === 'in_progress' || Boolean(data.acceptedBy || data.claimedBy);

      assistanceRequests.push({
        id: docSnap.id,
        tableId: (data.tableId as string)?.trim() || '',
        tableNumber: String(data.tableNumber || data.table || '—'),
        branchId: reqBranch,
        requestType: reqType,
        status: isClaimed ? 'Accepted' : 'Pending',
        priority: String(data.priority || 'normal').toLowerCase(),
        description: String(data.description || data.message || `Table assistance: ${reqType}`),
        createdAt,
        claimedBy: data.acceptedBy || data.claimedBy || null,
        claimedById: data.acceptedById || data.claimedById || null,
        claimedAt: data.acceptedAt || data.claimedAt || null,
        elapsedSeconds,
      });
    });

    // Sort assistance requests: pending before claimed, then oldest first
    assistanceRequests.sort((a, b) => {
      if (a.status === 'Pending' && b.status !== 'Pending') return -1;
      if (b.status === 'Pending' && a.status !== 'Pending') return 1;
      return b.elapsedSeconds - a.elapsedSeconds;
    });

    const totalPending = pickupAlerts.length + assistanceRequests.filter((r) => r.status === 'Pending').length;

    return res.status(200).json({
      success: true,
      tenantId,
      branchId: effectiveBranchId,
      timestamp: now,
      summary: {
        totalPending,
        pickupCount: pickupAlerts.length,
        assistanceCount: assistanceRequests.length,
      },
      pickupAlerts,
      assistanceRequests,
    });
  } catch (err: unknown) {
    return handleWaiterAuthError(res, err);
  }
}
