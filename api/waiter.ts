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
import { validateRawUrlPathSegment } from './_lib/docIdValidator.js';

interface RouteResolution {
  route: string;
  invalidParamError?: string;
}

function resolveNormalizedRoute(req: VercelRequest): RouteResolution {
  const queryRoute = typeof req.query.route === 'string' ? req.query.route.trim() : '';

  // Reject encoded path-traversal sequences in query route or rewritten IDs before dispatch
  if (queryRoute) {
    if (queryRoute.includes('%') || queryRoute.includes('..') || queryRoute.includes('\\')) {
      return { route: '', invalidParamError: 'Invalid encoded characters in route path.' };
    }
    if (req.query.id !== undefined) {
      const validId = validateRawUrlPathSegment(req.query.id);
      if (!validId) {
        return { route: '', invalidParamError: 'Invalid order identifier in route.' };
      }
      req.query.id = validId;
    }
    if (req.query.itemId !== undefined) {
      const validItemId = validateRawUrlPathSegment(req.query.itemId);
      if (!validItemId) {
        return { route: '', invalidParamError: 'Invalid item identifier in route.' };
      }
      req.query.itemId = validItemId;
    }
    return { route: queryRoute.replace(/^\/+|\/+$/g, '').toLowerCase() };
  }

  const rawUrl = (req.url || '').split('?')[0].replace(/^\/+|\/+$/g, '');
  if (rawUrl.includes('%') || rawUrl.includes('\\')) {
    return { route: '', invalidParamError: 'Encoded or malformed characters are forbidden in API URL path.' };
  }

  if (rawUrl.startsWith('api/waiter/')) {
    return { route: rawUrl.slice('api/waiter/'.length).toLowerCase() };
  }

  // Dynamic /api/orders/:id/* paths (never decodeURIComponent raw %2F into slash separators)
  const parts = rawUrl.split('/');
  if (parts[0] === 'api' && parts[1] === 'orders' && parts.length >= 4) {
    const rawOrderId = parts[2];
    const validOrderId = validateRawUrlPathSegment(rawOrderId);
    if (!validOrderId) {
      return { route: '', invalidParamError: 'Invalid order identifier in URL path.' };
    }
    if (!req.query.id) {
      req.query.id = validOrderId;
    } else if (!validateRawUrlPathSegment(req.query.id)) {
      return { route: '', invalidParamError: 'Invalid order identifier in query.' };
    }

    if (parts[3] === 'cancel') return { route: 'orders/cancel' };
    if (parts[3] === 'kot' && parts[4] === 'reprint') return { route: 'orders/kot/reprint' };
    if (parts[3] === 'items') {
      if (parts[4] === 'bulk-status') return { route: 'orders/items/bulk-status' };
      if (parts.length >= 6 && parts[5] === 'status') {
        const rawItemId = parts[4];
        const validItemId = validateRawUrlPathSegment(rawItemId);
        if (!validItemId) {
          return { route: '', invalidParamError: 'Invalid item identifier in URL path.' };
        }
        if (!req.query.itemId) {
          req.query.itemId = validItemId;
        } else if (!validateRawUrlPathSegment(req.query.itemId)) {
          return { route: '', invalidParamError: 'Invalid item identifier in query.' };
        }
        return { route: 'orders/items/status' };
      }
    }
  }

  return { route: '' };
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

  const { route, invalidParamError } = resolveNormalizedRoute(req);
  if (invalidParamError) {
    return res.status(400).json({
      success: false,
      error: invalidParamError,
      code: 'INVALID_DOCUMENT_ID',
    });
  }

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
