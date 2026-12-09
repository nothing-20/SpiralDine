import type { VercelRequest, VercelResponse } from '@vercel/node';
import handleOwnerCustomers from './_owner/customers.js';
import handleOwnerRegister from './_owner/register.js';
import handleOwnerRestaurants from './_owner/restaurants.js';
import handleOwnerSubscription from './_owner/subscription.js';

function resolveOwnerRoute(req: VercelRequest): { route: string; invalid?: string } {
  const queryRoute = typeof req.query.route === 'string' ? req.query.route.trim() : '';
  if (queryRoute) {
    if (queryRoute.includes('%') || queryRoute.includes('..') || queryRoute.includes('\\')) {
      return { route: '', invalid: 'Invalid encoded characters in route path.' };
    }
    return { route: queryRoute.replace(/^\/+|\/+$/g, '').toLowerCase() };
  }

  const rawUrl = (req.url || '').split('?')[0].replace(/^\/+|\/+$/g, '');
  if (rawUrl.includes('%') || rawUrl.includes('\\')) {
    return { route: '', invalid: 'Malformed characters are forbidden in API URL path.' };
  }
  const normalized = rawUrl.replace(/^api\/owner\/?/i, '').toLowerCase();
  return { route: normalized };
}

export default async function handler(req: VercelRequest, res: VercelResponse) {
  const { route, invalid } = resolveOwnerRoute(req);
  if (invalid) {
    return res.status(400).json({ error: invalid, code: 'INVALID_ROUTE' });
  }

  switch (route) {
    case 'customers':
      return handleOwnerCustomers(req, res);
    case 'register':
      return handleOwnerRegister(req, res);
    case 'restaurants':
      return handleOwnerRestaurants(req, res);
    case 'subscription':
      return handleOwnerSubscription(req, res);
    default:
      return res.status(404).json({
        error: 'Unknown Owner API endpoint route.',
        code: 'ROUTE_NOT_FOUND',
      });
  }
}
