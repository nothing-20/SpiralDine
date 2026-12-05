import type { VercelRequest, VercelResponse } from '@vercel/node';
import {
  handleAuthError,
  requireTenantAccess,
  type VerifiedAuthContext,
} from '../../../_lib/authMiddleware.js';
import { validateDocIdOrSend400 } from '../../../_lib/docIdValidator.js';
import { sendInternalErrorResponse } from '../../../_lib/errorResponse.js';
import {
  createReprintPrintJobs,
  type CanonicalPrintJob,
} from '../../../_lib/printJobBackendService.js';
import {
  normalizeStationId,
  type CanonicalStationId,
} from '../../../_lib/stationUtils.js';

interface ReprintRequestBody {
  tenantId?: unknown;
  ticketId?: unknown;
  station?: unknown;
  reason?: unknown;
}

const ALLOWED_STAFF_ROLES = [
  'owner',
  'restaurant_owner',
  'admin',
  'manager',
  'cashier',
  'waiter',
  'chef',
  'kitchen',
  'kitchen_staff',
  'super_admin',
];

/**
 * Serverless API endpoint: POST /api/orders/[id]/kot/reprint
 * Creates legitimate reprint print jobs for a specific kitchen station or all stations.
 * Preserves the original print job history and records an auditable reprint log.
 */
export default async function handler(req: VercelRequest, res: VercelResponse) {
  if (req.method === 'OPTIONS') {
    return res.status(200).end();
  }

  if (req.method !== 'POST') {
    return res.status(405).json({ error: 'Method Not Allowed. Only POST is permitted.' });
  }

  const orderId = validateDocIdOrSend400(res, req.query.id, 'orderId');
  if (!orderId) return;

  const body = (req.body || {}) as ReprintRequestBody;
  const reason = typeof body.reason === 'string' ? body.reason.trim() : 'Manual kitchen reprint';

  const tenantId = validateDocIdOrSend400(res, body.tenantId, 'tenantId');
  if (!tenantId) return;

  let ticketId: string | undefined;
  if (body.ticketId !== undefined && body.ticketId !== null && body.ticketId !== '') {
    const validTicketId = validateDocIdOrSend400(res, body.ticketId, 'ticketId');
    if (!validTicketId) return;
    ticketId = validTicketId;
  }

  // 1. Authenticate & Authorize Tenant Access with staff roles
  let authCtx: VerifiedAuthContext;
  try {
    authCtx = await requireTenantAccess(req, tenantId, {
      allowedRoles: ALLOWED_STAFF_ROLES,
      allowSuperAdmin: true,
    });
  } catch (authErr: unknown) {
    return handleAuthError(res, authErr);
  }

  const role = authCtx.role || 'kitchen';

  // 2. Resolve Target Station
  let targetStation: CanonicalStationId = 'ALL';
  if (typeof body.station === 'string' && body.station.trim().toUpperCase() !== 'ALL') {
    targetStation = normalizeStationId(body.station);
  }

  // 3. Create Reprint Print Jobs
  try {
    const result = await createReprintPrintJobs({
      ticketId,
      orderId,
      tenantId,
      branchId: authCtx.branchId || 'main',
      station: targetStation,
      requestedBy: {
        uid: authCtx.uid,
        displayName: (authCtx.decodedToken.name as string) || (authCtx.email as string) || 'Kitchen Staff',
        role,
      },
      reason,
    });

    return res.status(200).json({
      success: true,
      orderId,
      ticketId: result.ticketId,
      targetStation,
      printJobsCount: result.printJobs.length,
      printJobs: result.printJobs.map((j: CanonicalPrintJob) => ({
        jobId: j.jobId,
        station: j.station,
        attemptNumber: j.attemptNumber,
        status: j.status,
        itemCount: j.items.length,
      })),
      reprintedAt: new Date().toISOString(),
    });
  } catch (error: any) {
    const message = error?.message || '';
    if (message.includes('not found')) {
      return res.status(404).json({ error: message });
    }
    return sendInternalErrorResponse(
      res,
      '[API /orders/kot/reprint] Error',
      error,
      'Failed to create reprint print jobs.'
    );
  }
}
