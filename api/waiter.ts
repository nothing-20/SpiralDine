import type { VercelRequest, VercelResponse } from '@vercel/node';
import handleGetMenu from './_waiter/menu/index.js';
import handleGetTables from './_waiter/tables/index.js';
import handleGetTableDetails from './_waiter/tables/details.js';
import handleClaimTable from './_waiter/tables/claim.js';
import handleReleaseTable from './_waiter/tables/release.js';
import handleOccupyTable from './_waiter/tables/occupy.js';
import handleAssignWaiter from './_waiter/tables/assign-waiter.js';
import handleTransferTable from './_waiter/tables/transfer.js';
import handleStartCleaning from './_waiter/tables/start-cleaning.js';
import handleMarkAvailable from './_waiter/tables/mark-available.js';
import handleServiceAlerts from './_waiter/service/alerts.js';
import handleServiceRespond from './_waiter/service/respond.js';
import handleShiftStatus from './_waiter/shift/status.js';
import handleShiftClocker from './_waiter/shift/clocker.js';
import handleShiftHandover from './_waiter/shift/handover.js';
import handleShiftCloseRequest from './_waiter/shift/close-request.js';
import handleBillingGenerate from './_waiter/billing/generate.js';
import handleBillingSettle from './_waiter/billing/settle.js';
import handleBillingSplit from './_waiter/billing/split.js';
import handleOrderCancel from './_orders/[id]/cancel.js';
import handleOrderBulkStatus from './_orders/[id]/items/bulk-status.js';
import handleOrderItemStatus from './_orders/[id]/items/[itemId]/status.js';
import handleOrderKotReprint from './_orders/[id]/kot/reprint.js';

function resolveNormalizedRoute(req: VercelRequest): string {
  const queryRoute = typeof req.query.route === 'string' ? req.query.route.trim() : '';
  if (queryRoute) {
    return queryRoute.replace(/^\/+|\/+$/g, '').toLowerCase();
  }

  const rawUrl = (req.url || '').split('?')[0].replace(/^\/+|\/+$/g, '');
  if (rawUrl.startsWith('api/waiter/')) {
    return rawUrl.slice('api/waiter/'.length).toLowerCase();
  }

  // Dynamic /api/orders/:id/* paths
  const parts = rawUrl.split('/');
  if (parts[0] === 'api' && parts[1] === 'orders' && parts.length >= 4) {
    const orderId = parts[2];
    if (orderId && !req.query.id) {
      req.query.id = decodeURIComponent(orderId);
    }
    if (parts[3] === 'cancel') return 'orders/cancel';
    if (parts[3] === 'kot' && parts[4] === 'reprint') return 'orders/kot/reprint';
    if (parts[3] === 'items') {
      if (parts[4] === 'bulk-status') return 'orders/items/bulk-status';
      if (parts.length >= 6 && parts[5] === 'status') {
        if (!req.query.itemId) {
          req.query.itemId = decodeURIComponent(parts[4]);
        }
        return 'orders/items/status';
      }
    }
  }

  return '';
}

/**
 * Consolidated Waiter & Order-Lifecycle Serverless Router (`api/waiter.ts`).
 *
 * Serves all 19 Waiter API endpoints and 4 Order mutation endpoints inside a single
 * Vercel serverless function slot to respect the Vercel Hobby 12-function limit while
 * maintaining 100% server-side Firebase JWT, tenant, branch, OCC, and idempotency checks.
 */
export default async function handler(req: VercelRequest, res: VercelResponse) {
  res.setHeader('Cache-Control', 'no-store');
  res.setHeader('X-Content-Type-Options', 'nosniff');

  if (req.method === 'OPTIONS') {
    return res.status(200).end();
  }

  const route = resolveNormalizedRoute(req);

  switch (route) {
    case 'menu':
      return handleGetMenu(req, res);

    case 'tables':
      return handleGetTables(req, res);
    case 'tables/details':
      return handleGetTableDetails(req, res);
    case 'tables/claim':
      return handleClaimTable(req, res);
    case 'tables/release':
      return handleReleaseTable(req, res);
    case 'tables/occupy':
      return handleOccupyTable(req, res);
    case 'tables/assign-waiter':
      return handleAssignWaiter(req, res);
    case 'tables/transfer':
      return handleTransferTable(req, res);
    case 'tables/start-cleaning':
      return handleStartCleaning(req, res);
    case 'tables/mark-available':
      return handleMarkAvailable(req, res);

    case 'service/alerts':
      return handleServiceAlerts(req, res);
    case 'service/respond':
      return handleServiceRespond(req, res);

    case 'shift/status':
      return handleShiftStatus(req, res);
    case 'shift/clocker':
      return handleShiftClocker(req, res);
    case 'shift/handover':
      return handleShiftHandover(req, res);
    case 'shift/close-request':
      return handleShiftCloseRequest(req, res);

    case 'billing/generate':
      return handleBillingGenerate(req, res);
    case 'billing/settle':
      return handleBillingSettle(req, res);
    case 'billing/split':
      return handleBillingSplit(req, res);

    case 'orders/cancel':
      return handleOrderCancel(req, res);
    case 'orders/items/bulk-status':
      return handleOrderBulkStatus(req, res);
    case 'orders/items/status':
      return handleOrderItemStatus(req, res);
    case 'orders/kot/reprint':
      return handleOrderKotReprint(req, res);

    default:
      return res.status(404).json({
        error: 'Unknown Waiter or Order endpoint route.',
        code: 'ROUTE_NOT_FOUND',
      });
  }
}
