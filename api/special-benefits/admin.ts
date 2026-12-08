import type { VercelRequest, VercelResponse } from '@vercel/node';
import type {
  ISpecialBenefit,
  ISpecialBenefitRedemption,
  TSpecialBenefitFunding,
  TSpecialBenefitScope,
  TSpecialBenefitStatus,
  TSpecialBenefitFrequency,
} from '../../src/shared/domain/specialBenefits/types.js';
import { adminDb } from '../_lib/firebaseAdmin.js';
import {
  handleAuthError,
  requireSuperAdmin,
  AuthError,
  type AuthDependencies,
} from '../_lib/authMiddleware.js';
import {
  normalizeMemberEmail,
  normalizeMemberPhone,
} from '../_lib/specialBenefitsService.js';
import { assertValidDocId, DocumentIdValidationError, validateDocIdOrSend400 } from '../_lib/docIdValidator.js';
import { sendInternalErrorResponse } from '../_lib/errorResponse.js';
import handleEligibility from './_eligibility.js';
import handlePlayZone from '../_lib/playzone/playzoneHandler.js';

class BenefitValidationError extends Error {
  readonly code: string;
  constructor(message: string, code = 'INVALID_BENEFIT_INPUT') {
    super(message);
    this.name = 'BenefitValidationError';
    this.code = code;
  }
}

function parseOptionalIsoDate(raw: unknown, fieldName: string): string | undefined {
  if (raw === undefined || raw === null || raw === '') {
    return undefined;
  }
  if (typeof raw !== 'string') {
    throw new BenefitValidationError(`Invalid ${fieldName}: expected a valid date string.`, 'INVALID_DATE');
  }
  const trimmed = raw.trim();
  if (!trimmed) {
    return undefined;
  }
  if (trimmed.length > 64) {
    throw new BenefitValidationError(`Invalid ${fieldName}: date string is too long.`, 'INVALID_DATE');
  }
  const parsed = new Date(trimmed);
  if (Number.isNaN(parsed.getTime())) {
    throw new BenefitValidationError(`Invalid ${fieldName}: '${trimmed}' is not a valid date.`, 'INVALID_DATE');
  }
  const year = parsed.getUTCFullYear();
  if (year < 1970 || year > 2100) {
    throw new BenefitValidationError(`Invalid ${fieldName}: year must be between 1970 and 2100.`, 'INVALID_DATE');
  }
  return parsed.toISOString();
}

function parseOptionalPositiveInt(raw: unknown, fieldName: string, max: number): number | null {
  if (raw === undefined || raw === null || raw === '') {
    return null;
  }
  if (typeof raw !== 'number' || !Number.isFinite(raw) || raw < 1 || raw > max) {
    throw new BenefitValidationError(
      `Invalid ${fieldName}: expected a finite positive number between 1 and ${max}.`,
      'INVALID_NUMERIC_BOUND'
    );
  }
  return Math.round(raw);
}

function parseBoundedNumber(
  raw: unknown,
  fieldName: string,
  min: number,
  max: number,
  defaultValue: number
): number {
  if (raw === undefined || raw === null) {
    return defaultValue;
  }
  if (typeof raw !== 'number' || !Number.isFinite(raw) || raw < min || raw > max) {
    throw new BenefitValidationError(
      `Invalid ${fieldName}: expected a finite number between ${min} and ${max}.`,
      'INVALID_NUMERIC_BOUND'
    );
  }
  return Math.round(raw);
}

function parseApplicableTenants(raw: unknown): string[] {
  if (!Array.isArray(raw) || raw.length === 0) {
    throw new BenefitValidationError(
      'Please select at least one restaurant when scope is restricted to selected restaurants.',
      'INVALID_TENANT_SCOPE'
    );
  }
  if (raw.length > 500) {
    throw new BenefitValidationError('applicableTenantIds cannot exceed 500 entries.', 'INVALID_TENANT_SCOPE');
  }
  return raw.map((t) => assertValidDocId(typeof t === 'string' ? t.trim() : t, 'tenantId'));
}

export default async function handler(
  req: VercelRequest,
  res: VercelResponse,
  deps?: { db?: any; authDeps?: AuthDependencies }
) {
  const firestore = deps?.db || adminDb;

  if (req.query.action === 'eligibility' || req.url?.includes('/special-benefits/eligibility')) {
    return handleEligibility(req, res, deps?.authDeps ? { authDeps: deps.authDeps } : undefined);
  }

  if (req.query.route === 'playzone' || req.query.action === 'playzone' || req.url?.includes('/api/playzone')) {
    return handlePlayZone(req, res, { db: firestore, authDeps: deps?.authDeps });
  }

  if (req.method === 'OPTIONS') {
    return res.status(200).end();
  }

  let adminCtx;
  try {
    adminCtx = await requireSuperAdmin(req, deps?.authDeps);
  } catch (authErr) {
    return handleAuthError(res, authErr);
  }

  try {
    // -------------------------------------------------------------------------
    // GET: List all benefits or retrieve a single benefit with redemptions
    // -------------------------------------------------------------------------
    if (req.method === 'GET') {
      if (req.query.id !== undefined && req.query.id !== '') {
        const benefitId = validateDocIdOrSend400(res, req.query.id, 'benefitId');
        if (!benefitId) return;
        const docSnap = await firestore.collection('specialBenefits').doc(benefitId).get();
        if (!docSnap.exists) {
          return res.status(404).json({ error: 'Special benefit record not found.' });
        }

        const benefit = { id: docSnap.id, ...docSnap.data() } as ISpecialBenefit;

        // Fetch recent redemptions
        const redemptionsSnap = await firestore
          .collection('specialBenefits')
          .doc(benefitId)
          .collection('redemptions')
          .orderBy('reservedAt', 'desc')
          .limit(50)
          .get();

        const redemptions: ISpecialBenefitRedemption[] = redemptionsSnap.docs.map(
          (d: any) => ({ id: d.id, ...d.data() } as ISpecialBenefitRedemption)
        );

        return res.status(200).json({ benefit, redemptions });
      }

      // List query
      let queryRef: FirebaseFirestore.Query = firestore.collection('specialBenefits');
      const statusFilter = typeof req.query.status === 'string' ? req.query.status.trim() : null;

      if (statusFilter && (statusFilter === 'active' || statusFilter === 'inactive')) {
        queryRef = queryRef.where('status', '==', statusFilter);
      }

      const snapshot = await queryRef.orderBy('createdAt', 'desc').limit(100).get();
      const benefits: ISpecialBenefit[] = snapshot.docs.map(
        (d: any) => ({ id: d.id, ...d.data() } as ISpecialBenefit)
      );

      return res.status(200).json({ benefits });
    }

    // -------------------------------------------------------------------------
    // POST: Register a new eligible member benefit
    // -------------------------------------------------------------------------
    if (req.method === 'POST') {
      const body = req.body || {};
      const memberName = typeof body.memberName === 'string' ? body.memberName.trim() : '';
      const rawEmail = typeof body.memberEmail === 'string' ? body.memberEmail.trim() : '';
      const rawPhone = typeof body.memberPhone === 'string' ? body.memberPhone.trim() : '';

      if (!memberName) {
        return res.status(400).json({ error: 'Member administrative name is required.' });
      }
      if (memberName.length > 120) {
        return res.status(400).json({ error: 'Member administrative name must be 120 characters or fewer.' });
      }

      const memberEmail = rawEmail ? normalizeMemberEmail(rawEmail) : undefined;
      const memberPhone = rawPhone ? normalizeMemberPhone(rawPhone) : undefined;

      if (!memberEmail && !memberPhone) {
        return res.status(400).json({
          error: 'At least one verified contact method (Email address or Mobile number) is required.',
        });
      }

      const discountPercentage = parseBoundedNumber(body.discountPercentage, 'discountPercentage', 1, 100, 50);

      const status: TSpecialBenefitStatus =
        body.status === 'inactive' ? 'inactive' : 'active';

      const scope: TSpecialBenefitScope =
        body.scope === 'selected_restaurants' ? 'selected_restaurants' : 'all_restaurants';

      let applicableTenantIds: string[] | undefined = undefined;
      if (scope === 'selected_restaurants') {
        applicableTenantIds = parseApplicableTenants(body.applicableTenantIds);
      }

      const fundingModel: TSpecialBenefitFunding =
        body.fundingModel === 'restaurant_funded' || body.fundingModel === 'joint_funded'
          ? body.fundingModel
          : 'platform_funded';

      let platformContributionPercent = 100;
      let restaurantContributionPercent = 0;
      if (fundingModel === 'restaurant_funded') {
        platformContributionPercent = 0;
        restaurantContributionPercent = 100;
      } else if (fundingModel === 'joint_funded') {
        platformContributionPercent = parseBoundedNumber(
          body.platformContributionPercent,
          'platformContributionPercent',
          0,
          100,
          50
        );
        restaurantContributionPercent = 100 - platformContributionPercent;
      }

      const usageFrequency: TSpecialBenefitFrequency =
        body.usageFrequency === 'unlimited' ||
        body.usageFrequency === 'once_per_week' ||
        body.usageFrequency === 'once_total'
          ? body.usageFrequency
          : 'once_per_day';

      const maxUsageTotal = parseOptionalPositiveInt(body.maxUsageTotal, 'maxUsageTotal', 1_000_000);
      const maxDiscountPerOrder = parseOptionalPositiveInt(body.maxDiscountPerOrder, 'maxDiscountPerOrder', 10_000_000);

      const startDate = parseOptionalIsoDate(body.startDate, 'startDate');
      const expiryDate = parseOptionalIsoDate(body.expiryDate, 'expiryDate');
      if (startDate && expiryDate && new Date(startDate).getTime() > new Date(expiryDate).getTime()) {
        return res.status(400).json({
          error: 'startDate cannot be later than expiryDate.',
          code: 'INVALID_DATE_RANGE',
        });
      }

      if (typeof body.notes !== 'undefined' && typeof body.notes !== 'string') {
        return res.status(400).json({ error: 'notes must be a string.' });
      }
      const notes = typeof body.notes === 'string' ? body.notes.trim() : '';
      if (notes.length > 1000) {
        return res.status(400).json({ error: 'notes must be 1000 characters or fewer.' });
      }

      const benefitId = `BENEFIT-${Date.now().toString(36).toUpperCase()}-${Math.random()
        .toString(36)
        .substring(2, 6)
        .toUpperCase()}`;

      const now = new Date().toISOString();

      const newBenefit: ISpecialBenefit = {
        id: benefitId,
        memberName,
        memberEmail,
        memberPhone,
        discountPercentage,
        status,
        scope,
        applicableTenantIds,
        fundingModel,
        platformContributionPercent,
        restaurantContributionPercent,
        usageFrequency,
        maxUsageTotal,
        maxDiscountPerOrder,
        startDate,
        expiryDate,
        redemptionCount: 0,
        notes,
        createdBy: adminCtx.uid,
        createdByName: adminCtx.email || 'Super Admin',
        createdAt: now,
        updatedAt: now,
      };

      await firestore.collection('specialBenefits').doc(benefitId).set(newBenefit);

      return res.status(201).json({
        message: 'Special benefit registered successfully.',
        benefit: newBenefit,
      });
    }

    // -------------------------------------------------------------------------
    // PUT: Update an existing special benefit configuration
    // -------------------------------------------------------------------------
    if (req.method === 'PUT') {
      const body = req.body || {};
      const rawBenefitId = req.query.id !== undefined && req.query.id !== '' ? req.query.id : body.id;
      const benefitId = validateDocIdOrSend400(res, rawBenefitId, 'benefitId');
      if (!benefitId) return;

      const docRef = firestore.collection('specialBenefits').doc(benefitId);
      const docSnap = await docRef.get();
      if (!docSnap.exists) {
        return res.status(404).json({ error: 'Special benefit record not found.' });
      }

      const updates: Partial<ISpecialBenefit> = {
        updatedAt: new Date().toISOString(),
      };

      if (typeof body.memberName === 'string' && body.memberName.trim()) {
        const trimmedName = body.memberName.trim();
        if (trimmedName.length > 120) {
          return res.status(400).json({ error: 'Member administrative name must be 120 characters or fewer.' });
        }
        updates.memberName = trimmedName;
      }
      if (typeof body.memberEmail !== 'undefined') {
        updates.memberEmail = body.memberEmail
          ? normalizeMemberEmail(body.memberEmail)
          : undefined;
      }
      if (typeof body.memberPhone !== 'undefined') {
        updates.memberPhone = body.memberPhone
          ? normalizeMemberPhone(body.memberPhone)
          : undefined;
      }
      if (typeof body.discountPercentage !== 'undefined') {
        updates.discountPercentage = parseBoundedNumber(
          body.discountPercentage,
          'discountPercentage',
          1,
          100,
          50
        );
      }
      if (body.status === 'active' || body.status === 'inactive') {
        updates.status = body.status;
      }
      if (body.scope === 'all_restaurants' || body.scope === 'selected_restaurants') {
        updates.scope = body.scope;
        if (body.scope === 'selected_restaurants' && typeof body.applicableTenantIds !== 'undefined') {
          updates.applicableTenantIds = parseApplicableTenants(body.applicableTenantIds);
        } else if (body.scope === 'all_restaurants') {
          updates.applicableTenantIds = [];
        }
      }
      if (
        body.fundingModel === 'platform_funded' ||
        body.fundingModel === 'restaurant_funded' ||
        body.fundingModel === 'joint_funded'
      ) {
        updates.fundingModel = body.fundingModel;
        if (body.fundingModel === 'platform_funded') {
          updates.platformContributionPercent = 100;
          updates.restaurantContributionPercent = 0;
        } else if (body.fundingModel === 'restaurant_funded') {
          updates.platformContributionPercent = 0;
          updates.restaurantContributionPercent = 100;
        } else if (body.fundingModel === 'joint_funded') {
          const plat = parseBoundedNumber(
            body.platformContributionPercent,
            'platformContributionPercent',
            0,
            100,
            50
          );
          updates.platformContributionPercent = plat;
          updates.restaurantContributionPercent = 100 - plat;
        }
      }
      if (
        body.usageFrequency === 'unlimited' ||
        body.usageFrequency === 'once_per_day' ||
        body.usageFrequency === 'once_per_week' ||
        body.usageFrequency === 'once_total'
      ) {
        updates.usageFrequency = body.usageFrequency;
      }
      if (typeof body.maxUsageTotal !== 'undefined') {
        updates.maxUsageTotal = parseOptionalPositiveInt(body.maxUsageTotal, 'maxUsageTotal', 1_000_000);
      }
      if (typeof body.maxDiscountPerOrder !== 'undefined') {
        updates.maxDiscountPerOrder = parseOptionalPositiveInt(
          body.maxDiscountPerOrder,
          'maxDiscountPerOrder',
          10_000_000
        );
      }
      if (typeof body.startDate !== 'undefined') {
        updates.startDate = parseOptionalIsoDate(body.startDate, 'startDate');
      }
      if (typeof body.expiryDate !== 'undefined') {
        updates.expiryDate = parseOptionalIsoDate(body.expiryDate, 'expiryDate');
      }
      const existingData = docSnap.data() as ISpecialBenefit;
      const effectiveStart = updates.startDate !== undefined ? updates.startDate : existingData.startDate;
      const effectiveExpiry = updates.expiryDate !== undefined ? updates.expiryDate : existingData.expiryDate;
      if (effectiveStart && effectiveExpiry && new Date(effectiveStart).getTime() > new Date(effectiveExpiry).getTime()) {
        return res.status(400).json({
          error: 'startDate cannot be later than expiryDate.',
          code: 'INVALID_DATE_RANGE',
        });
      }
      if (typeof body.notes !== 'undefined') {
        if (typeof body.notes !== 'string') {
          return res.status(400).json({ error: 'notes must be a string.' });
        }
        const trimmedNotes = body.notes.trim();
        if (trimmedNotes.length > 1000) {
          return res.status(400).json({ error: 'notes must be 1000 characters or fewer.' });
        }
        updates.notes = trimmedNotes;
      }

      await docRef.update(updates);

      return res.status(200).json({
        message: 'Special benefit updated successfully.',
        updatedFields: updates,
      });
    }

    // -------------------------------------------------------------------------
    // DELETE: Inactivate or delete special benefit
    // -------------------------------------------------------------------------
    if (req.method === 'DELETE') {
      const benefitId = validateDocIdOrSend400(res, req.query.id, 'benefitId');
      if (!benefitId) return;

      const docRef = firestore.collection('specialBenefits').doc(benefitId);
      const docSnap = await docRef.get();
      if (!docSnap.exists) {
        return res.status(404).json({ error: 'Special benefit record not found.' });
      }

      // Check if any redemptions exist
      const redemptionsSnap = await docRef.collection('redemptions').limit(1).get();

      if (!redemptionsSnap.empty) {
        // Redemptions exist: soft delete (inactivate) to preserve audit trail
        await docRef.update({
          status: 'inactive',
          updatedAt: new Date().toISOString(),
          notes: `${docSnap.data()?.notes || ''}\n[Archived by Super Admin on ${new Date().toISOString()}]`.trim(),
        });
        return res.status(200).json({
          message: 'Special benefit has historical redemptions and was marked inactive to preserve audit records.',
          action: 'inactivated',
        });
      }

      // No redemptions: clean hard delete
      await docRef.delete();
      return res.status(200).json({
        message: 'Special benefit removed permanently.',
        action: 'deleted',
      });
    }

    return res.status(405).json({ error: 'Method not allowed.' });
  } catch (error: unknown) {
    if (error instanceof AuthError) {
      return handleAuthError(res, error);
    }
    if (error instanceof BenefitValidationError || error instanceof DocumentIdValidationError) {
      return res.status(400).json({ error: error.message, code: error.code });
    }
    return sendInternalErrorResponse(res, '[SpecialBenefitsAdmin] API Error', error);
  }
}
