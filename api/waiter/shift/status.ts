import type { VercelRequest, VercelResponse } from '@vercel/node';
import type { Firestore } from 'firebase-admin/firestore';
import { adminDb } from '../../_lib/firebaseAdmin.js';
import {
  requireActiveWaiterContext,
  handleWaiterAuthError,
  type VerifiedWaiterContext,
} from '../../_lib/waiterAuthMiddleware.js';
import type { AuthDependencies } from '../../_lib/authMiddleware.js';

export interface ShiftStatusDependencies {
  authDeps?: AuthDependencies;
  db?: Firestore | any;
}

export default async function handleShiftStatus(
  req: VercelRequest,
  res: VercelResponse,
  deps?: ShiftStatusDependencies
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
    const nowMillis = Date.now();

    // 2. Fetch active shift
    const shiftsSnap = await firestore
      .collection(`restaurants/${tenantId}/shifts`)
      .where('staffId', '==', ctx.waiterUid)
      .where('status', 'in', ['OPEN', 'ON_BREAK'])
      .get();

    let activeShift: any = null;
    if (!shiftsSnap.empty) {
      activeShift = { id: shiftsSnap.docs[0].id, ...shiftsSnap.docs[0].data() };
    }

    // 3. Fetch latest shift closing request
    const scrSnap = await firestore
      .collection(`restaurants/${tenantId}/shiftClosingRequests`)
      .where('staffId', '==', ctx.waiterUid)
      .get();

    let latestClosingRequest: any = null;
    if (!scrSnap.empty) {
      const items: any[] = [];
      scrSnap.forEach((d: any) => items.push({ id: d.id, ...d.data() }));
      items.sort((a, b) => new Date(b.createdAt || 0).getTime() - new Date(a.createdAt || 0).getTime());
      latestClosingRequest = items[0] || null;
    }

    // 4. Fetch incoming and outgoing handovers
    const incomingHandoversSnap = await firestore
      .collection(`restaurants/${tenantId}/handovers`)
      .where('handoverTo', '==', ctx.waiterUid)
      .where('status', '==', 'Pending')
      .get();

    const incomingHandovers: any[] = [];
    incomingHandoversSnap.forEach((d: any) => incomingHandovers.push({ id: d.id, ...d.data() }));

    const outgoingHandoversSnap = await firestore
      .collection(`restaurants/${tenantId}/handovers`)
      .where('handoverBy', '==', ctx.waiterUid)
      .where('status', '==', 'Pending')
      .get();

    const outgoingHandovers: any[] = [];
    outgoingHandoversSnap.forEach((d: any) => outgoingHandovers.push({ id: d.id, ...d.data() }));

    // 5. Assigned tables count
    const tablesSnap = await firestore
      .collection(`restaurants/${tenantId}/tables`)
      .where('assignedWaiterId', '==', ctx.waiterUid)
      .get();

    const assignedTableIds: string[] = [];
    tablesSnap.forEach((d: any) => assignedTableIds.push(d.id));

    // 6. Colleague staff members for handover target selection
    const staffMembers: Array<{ id: string; name: string; role: string }> = [];
    try {
      const usersSnap = await firestore
        .collection('users')
        .where('tenantId', '==', tenantId)
        .get();

      usersSnap.forEach((doc: any) => {
        if (doc.id === ctx.waiterUid) return;
        const u = doc.data() || {};
        const role = String(u.role || '').toLowerCase();
        if (role === 'waiter' || role === 'captain' || role === 'server') {
          staffMembers.push({
            id: doc.id,
            name: String(u.displayName || u.name || u.email || 'Colleague'),
            role,
          });
        }
      });
    } catch (_: unknown) {}

    return res.status(200).json({
      success: true,
      tenantId,
      branchId: effectiveBranchId,
      waiterUid: ctx.waiterUid,
      waiterName: ctx.waiterDisplayName,
      activeShift,
      latestClosingRequest,
      incomingHandovers,
      outgoingHandovers,
      assignedTablesCount: assignedTableIds.length,
      assignedTableIds,
      availableColleagues: staffMembers,
      timestamp: nowMillis,
    });
  } catch (err: unknown) {
    return handleWaiterAuthError(res, err);
  }
}
