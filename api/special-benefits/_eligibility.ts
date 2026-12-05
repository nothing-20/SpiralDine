import type { VercelRequest, VercelResponse } from '@vercel/node';
import {
  handleAuthError,
  requireAuthenticatedUser,
  AuthError,
  type AuthDependencies,
} from '../_lib/authMiddleware.js';
import {
  calculateMembershipDiscount,
  resolveEligibleSpecialBenefit,
} from '../_lib/specialBenefitsService.js';
import { validateDocIdOrSend400 } from '../_lib/docIdValidator.js';
import { sendInternalErrorResponse } from '../_lib/errorResponse.js';

/**
 * /api/special-benefits/eligibility
 *
 * Lightweight, high-speed customer eligibility verification endpoint.
 * Called during customer checkout preview (Web CartPage and Android Checkout).
 *
 * Requirements:
 * - Cryptographically verified Bearer ID token.
 * - Anonymous guest sessions are strictly ineligible.
 * - Evaluates verified token phone and verified email only.
 */
export default async function handler(
  req: VercelRequest,
  res: VercelResponse,
  deps?: {
    authDeps?: AuthDependencies;
    resolveBenefit?: typeof resolveEligibleSpecialBenefit;
  }
) {
  if (req.method === 'OPTIONS') {
    return res.status(200).end();
  }

  if (req.method !== 'POST') {
    return res.status(405).json({ error: 'Method not allowed. Use POST.' });
  }

  let userCtx;
  try {
    userCtx = await requireAuthenticatedUser(
      req,
      {
        allowAnonymous: false,
        checkRevoked: false, // Fast validation for customer preview
        loadUserProfile: false,
      },
      deps?.authDeps
    );
  } catch (authErr) {
    return handleAuthError(res, authErr);
  }

  try {
    const body = req.body || {};
    let tenantId = '';
    if (body.tenantId !== undefined && body.tenantId !== null && body.tenantId !== '') {
      const validTenantId = validateDocIdOrSend400(res, body.tenantId, 'tenantId');
      if (!validTenantId) return;
      tenantId = validTenantId;
    }
    const MAX_ELIGIBILITY_SUBTOTAL = 10_000_000;
    let subtotal = 0;
    if (body.subtotal !== undefined && body.subtotal !== null) {
      if (
        typeof body.subtotal !== 'number' ||
        !Number.isFinite(body.subtotal) ||
        body.subtotal < 0 ||
        body.subtotal > MAX_ELIGIBILITY_SUBTOTAL
      ) {
        return res.status(400).json({
          error: `Invalid subtotal: must be a finite number between 0 and ${MAX_ELIGIBILITY_SUBTOTAL}.`,
          code: 'INVALID_SUBTOTAL',
        });
      }
      subtotal = body.subtotal;
    }

    // Resolve verified phone and cryptographically verified email from decoded token only
    const phone =
      typeof userCtx.decodedToken.phone_number === 'string'
        ? userCtx.decodedToken.phone_number
        : null;

    const isEmailVerified = userCtx.decodedToken.email_verified === true;
    const email = isEmailVerified && userCtx.email ? userCtx.email : null;

    const resolveFn = deps?.resolveBenefit ?? resolveEligibleSpecialBenefit;
    const benefit = await resolveFn({
      uid: userCtx.uid,
      phone,
      email,
      emailVerified: isEmailVerified,
      tenantId,
    });

    if (!benefit) {
      return res.status(200).json({
        eligible: false,
        discountPercentage: 0,
        discountAmount: 0,
        reason: 'No applicable membership benefit found for this account.',
      });
    }

    const discountCalc = calculateMembershipDiscount(subtotal, benefit);

    return res.status(200).json({
      eligible: true,
      benefitId: benefit.id,
      discountPercentage: discountCalc.discountPercentage,
      discountAmount: discountCalc.discountAmount,
      label: 'Special member discount applied',
      scope: benefit.scope,
      fundingModel: benefit.fundingModel,
      maxDiscountPerOrder: benefit.maxDiscountPerOrder || null,
    });
  } catch (error: unknown) {
    if (error instanceof AuthError) {
      return handleAuthError(res, error);
    }
    return sendInternalErrorResponse(
      res,
      '[SpecialBenefitsEligibility] Error',
      error,
      'Unable to check special benefit eligibility right now.'
    );
  }
}
