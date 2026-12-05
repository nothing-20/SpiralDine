import { auth } from '../firebase/config';
import type {
  ISpecialBenefit,
  ISpecialBenefitEligibilityResponse,
  ISpecialBenefitRedemption,
} from '../domain/specialBenefits/types';

/**
 * Normalizes phone numbers for comparison.
 * Handles Indian +91 formats and removes whitespace/hyphens.
 */
export function normalizePhone(phone: unknown): string {
  if (typeof phone !== 'string') return '';
  const digits = phone.replace(/[\s\-()]/g, '').trim();
  if (!digits) return '';

  if (digits.startsWith('+')) {
    return digits;
  }
  if (digits.startsWith('0') && digits.length === 11) {
    return `+91${digits.slice(1)}`;
  }
  if (digits.length === 10) {
    return `+91${digits}`;
  }
  return `+${digits}`;
}

/**
 * Normalizes email address to trimmed lowercase.
 */
export function normalizeEmail(email: unknown): string {
  if (typeof email !== 'string') return '';
  return email.trim().toLowerCase();
}

export interface IEligibleBenefitResult extends ISpecialBenefitEligibilityResponse {
  benefit?: ISpecialBenefit;
  discountAmount: number;
}

/**
 * Client-Side Special Benefits Service
 * Evaluates active membership discount benefits strictly via the trusted server API.
 * Binding and redemption recording are performed server-side during order creation.
 */
export const clientSpecialBenefitsService = {
  /**
   * Check eligibility for an authenticated user at a specific restaurant tenant via backend API.
   */
  async checkEligibility(
    user: {
      uid?: string;
      email?: string | null;
      phoneNumber?: string | null;
      phone?: string | null;
    } | null,
    tenantId: string,
    subtotal: number
  ): Promise<IEligibleBenefitResult> {
    if (!user || (!user.uid && !user.email && !user.phoneNumber && !user.phone)) {
      return {
        eligible: false,
        discountPercentage: 0,
        discountAmount: 0,
        reason: 'Guest diner or unauthenticated session.',
      };
    }

    if (typeof window === 'undefined' || typeof fetch === 'undefined') {
      return {
        eligible: false,
        discountPercentage: 0,
        discountAmount: 0,
        reason: 'Eligibility must be evaluated via server API.',
      };
    }

    try {
      const idToken = await auth.currentUser?.getIdToken();
      if (!idToken) {
        return {
          eligible: false,
          discountPercentage: 0,
          discountAmount: 0,
          reason: 'Sign in required to check membership benefits.',
        };
      }

      const res = await fetch('/api/special-benefits/eligibility', {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${idToken}`,
        },
        body: JSON.stringify({
          tenantId,
          subtotal,
        }),
      });

      const data = await res.json().catch(() => ({}));
      if (!res.ok) {
        return {
          eligible: false,
          discountPercentage: 0,
          discountAmount: 0,
          reason: data.error || `Eligibility check failed (${res.status}).`,
        };
      }

      return {
        eligible: Boolean(data.eligible),
        benefitId: data.benefitId,
        discountPercentage: Number(data.discountPercentage || 0),
        discountAmount: Number(data.discountAmount || 0),
        label: data.label,
        scope: data.scope,
        fundingModel: data.fundingModel,
        maxDiscountPerOrder: data.maxDiscountPerOrder ?? null,
        reason: data.reason,
      };
    } catch (err) {
      console.warn('[clientSpecialBenefitsService] Eligibility check warning:', err);
      return {
        eligible: false,
        discountPercentage: 0,
        discountAmount: 0,
        reason: 'Eligibility service temporarily unavailable.',
      };
    }
  },

  /**
   * @deprecated Member UID binding is performed atomically server-side in /api/orders/create.
   */
  async bindMemberUid(_benefitId: string, _uid: string): Promise<boolean> {
    return false;
  },

  /**
   * @deprecated Benefit redemption recording is performed atomically server-side in /api/orders/create.
   */
  async recordRedemption(
    _benefitId: string,
    _redemption: Omit<ISpecialBenefitRedemption, 'id' | 'benefitId'> & { orderId: string; benefitId?: string }
  ): Promise<void> {
    return;
  },
};
