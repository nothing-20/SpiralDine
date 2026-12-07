import type { VercelRequest, VercelResponse } from '@vercel/node';
import type { Firestore } from 'firebase-admin/firestore';
import {
  AuthError,
  handleAuthError,
  isAccountStatusAllowed,
  requireAuthenticatedUser,
  requireNonAnonymousUser,
  requireSuperAdmin,
  type AuthDependencies,
  type VerifiedAuthContext,
} from './_lib/authMiddleware.js';
import { adminDb, constantTimeEqual, FirebaseAdminInitError } from './_lib/firebaseAdmin.js';
import { assertValidDocId, DocumentIdValidationError } from './_lib/docIdValidator.js';
import { sendInternalErrorResponse } from './_lib/errorResponse.js';
import { escapeHtml, sanitizeSafeHttpUrl } from './_lib/htmlSanitize.js';
import { enforceRateLimit } from './_lib/rateLimiter.js';
import { sendMailWithLogging } from './_lib/resendHelper.js';
import {
  getWelcomeTemplate,
  getInvoiceTemplate,
  getInvoiceText,
  getOrderConfirmationTemplate,
  getReservationTemplate,
  getRestaurantApprovalHtml,
  getRestaurantApprovalText,
} from '../src/services/email/emailTemplates.js';

const OFFICIAL_SUPPORT_EMAIL = 'support@spiralworld.in';
const STRICT_EMAIL_REGEX = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const CONTROL_CHARS_RE = /[\r\n\0]/;
const STAFF_DISPATCH_ROLES = new Set([
  'owner',
  'restaurant_owner',
  'admin',
  'manager',
  'cashier',
  'waiter',
  'staff',
  'reception',
]);

class EmailInputValidationError extends Error {
  public readonly statusCode = 400;
  public readonly code = 'INVALID_EMAIL_PAYLOAD';

  constructor(message: string) {
    super(message);
    this.name = 'EmailInputValidationError';
  }
}

function sanitizeHeaderSegment(val: string, maxLen = 180): string {
  return val.replace(/[\r\n\0]+/g, ' ').trim().slice(0, maxLen);
}

function readRequiredString(val: unknown, fieldName: string, maxLen = 160): string {
  if (typeof val !== 'string') {
    throw new EmailInputValidationError(`Invalid ${fieldName}: expected a non-empty string.`);
  }
  const trimmed = val.trim();
  if (!trimmed || trimmed.length > maxLen) {
    throw new EmailInputValidationError(
      `Invalid ${fieldName}: must be between 1 and ${maxLen} characters.`
    );
  }
  if (CONTROL_CHARS_RE.test(trimmed)) {
    throw new EmailInputValidationError(`Invalid ${fieldName}: contains disallowed control characters.`);
  }
  return trimmed;
}

function readOptionalString(val: unknown, fieldName: string, maxLen = 160): string | undefined {
  if (val === undefined || val === null || val === '') return undefined;
  if (typeof val !== 'string') {
    throw new EmailInputValidationError(`Invalid ${fieldName}: expected a string.`);
  }
  const trimmed = val.trim();
  if (!trimmed) return undefined;
  if (trimmed.length > maxLen) {
    throw new EmailInputValidationError(`Invalid ${fieldName}: must be at most ${maxLen} characters.`);
  }
  if (CONTROL_CHARS_RE.test(trimmed)) {
    throw new EmailInputValidationError(`Invalid ${fieldName}: contains disallowed control characters.`);
  }
  return trimmed;
}

function readRequiredEmail(val: unknown, fieldName = 'email'): string {
  const clean = readRequiredString(val, fieldName, 254).toLowerCase();
  if (!STRICT_EMAIL_REGEX.test(clean)) {
    throw new EmailInputValidationError(`Invalid ${fieldName}: malformed email address.`);
  }
  return clean;
}

function readAmountOrString(val: unknown, fieldName: string): string {
  if (typeof val === 'number') {
    if (!Number.isFinite(val)) {
      throw new EmailInputValidationError(`Invalid ${fieldName}: numeric value must be finite.`);
    }
    return String(val);
  }
  if (typeof val === 'string') {
    const trimmed = val.trim();
    if (!trimmed || trimmed.length > 32 || CONTROL_CHARS_RE.test(trimmed)) {
      throw new EmailInputValidationError(`Invalid ${fieldName}: must be a valid amount string.`);
    }
    return trimmed;
  }
  throw new EmailInputValidationError(`Invalid ${fieldName}: expected a string or finite number.`);
}

function readPositiveFiniteInt(val: unknown, fieldName: string, max = 500): number {
  if (typeof val !== 'number' || !Number.isFinite(val) || !Number.isInteger(val) || val < 1 || val > max) {
    throw new EmailInputValidationError(`Invalid ${fieldName}: must be an integer between 1 and ${max}.`);
  }
  return val;
}

function readInvoiceItems(
  val: unknown
): Array<{ name: string; quantity: number; price: string }> {
  if (!Array.isArray(val) || val.length === 0 || val.length > 200) {
    throw new EmailInputValidationError('Invalid items: must be a non-empty array of up to 200 items.');
  }
  return val.map((raw, idx) => {
    if (!raw || typeof raw !== 'object' || Array.isArray(raw)) {
      throw new EmailInputValidationError(`Invalid items[${idx}]: expected an item object.`);
    }
    const item = raw as Record<string, unknown>;
    const name = readRequiredString(item.name, `items[${idx}].name`, 160);
    const quantity = readPositiveFiniteInt(Number(item.quantity), `items[${idx}].quantity`, 1000);
    const price = readAmountOrString(item.price, `items[${idx}].price`);
    return { name, quantity, price };
  });
}

function assertSelfOrTenantStaffDispatch(
  authUser: VerifiedAuthContext,
  recipientEmail: string,
  tenantId?: string
): void {
  if (authUser.isSuperAdmin === true && authUser.role === 'super_admin') {
    return;
  }

  const normalizedRole = (authUser.role || '').toLowerCase();
  if (
    tenantId &&
    normalizedRole &&
    STAFF_DISPATCH_ROLES.has(normalizedRole) &&
    authUser.tenantId === tenantId &&
    isAccountStatusAllowed(authUser.userStatus)
  ) {
    return;
  }

  const callerEmail = (authUser.email || '').trim().toLowerCase();
  const cleanRecipient = recipientEmail.trim().toLowerCase();
  if (!authUser.isAnonymous && callerEmail && cleanRecipient && constantTimeEqual(callerEmail, cleanRecipient)) {
    return;
  }

  throw new AuthError(
    403,
    'INSUFFICIENT_ROLE',
    'Forbidden: You are not authorized to dispatch email to this recipient.'
  );
}

interface EmailRequestBody {
  type?: unknown;
  email?: unknown;
  fullName?: unknown;
  restaurantName?: unknown;
  tenantId?: unknown;
  customerName?: unknown;
  invoiceId?: unknown;
  verificationUrl?: unknown;
  items?: unknown;
  subtotal?: unknown;
  tax?: unknown;
  total?: unknown;
  orderNumber?: unknown;
  date?: unknown;
  time?: unknown;
  partySize?: unknown;
  tableNumber?: unknown;
  applicationId?: unknown;
  ownerEmail?: unknown;
  ownerName?: unknown;
  country?: unknown;
  currency?: unknown;
  notes?: unknown;
}

export interface SendEmailDependencies {
  db?: Firestore;
  authDeps?: AuthDependencies;
  sendMail?: typeof sendMailWithLogging;
}

/**
 * Unified Email Dispatch Serverless Function.
 * Handles welcome, invoice, order confirmation, reservation, and admin notifications.
 */
export default async function handler(
  req: VercelRequest,
  res: VercelResponse,
  deps?: SendEmailDependencies
) {
  if (req.method === 'OPTIONS') {
    return res.status(200).end();
  }

  if (req.method !== 'POST') {
    return res.status(405).json({ error: 'Method Not Allowed' });
  }

  if (
    !enforceRateLimit(req, res, {
      keyPrefix: 'send_email_post',
      maxRequests: 20,
      windowMs: 60_000,
    })
  ) {
    return;
  }

  if (req.body !== undefined && (typeof req.body !== 'object' || req.body === null || Array.isArray(req.body))) {
    return res.status(400).json({ error: 'Invalid request body: expected a JSON object.', code: 'INVALID_EMAIL_PAYLOAD' });
  }

  const queryType = typeof req.query.type === 'string' ? req.query.type : undefined;
  const body = (req.body || {}) as EmailRequestBody;
  const bodyType = typeof body.type === 'string' ? body.type : undefined;
  const emailType = (queryType || bodyType || '').trim().toLowerCase();
  const dispatchMail = deps?.sendMail ?? sendMailWithLogging;

  try {
    // -----------------------------------------------------------
    // Case 1: Welcome Email (Authenticated non-anonymous user for own email or Super Admin)
    // -----------------------------------------------------------
    if (
      emailType === 'welcome' ||
      (!emailType && body.fullName && body.restaurantName && !body.invoiceId && !body.orderNumber)
    ) {
      let authUser: VerifiedAuthContext;
      try {
        authUser = await requireNonAnonymousUser(
          req,
          { checkRevoked: true, loadUserProfile: true },
          deps?.authDeps
        );
      } catch (authErr: unknown) {
        return handleAuthError(res, authErr);
      }

      const email = readRequiredEmail(body.email, 'email');
      const fullName = readRequiredString(body.fullName, 'fullName', 120);
      const restaurantName = readOptionalString(body.restaurantName, 'restaurantName', 160);
      const tenantId =
        body.tenantId !== undefined && body.tenantId !== null && body.tenantId !== ''
          ? assertValidDocId(body.tenantId, 'tenantId')
          : undefined;

      try {
        assertSelfOrTenantStaffDispatch(authUser, email, tenantId);
      } catch (authErr: unknown) {
        return handleAuthError(res, authErr);
      }

      const templateHtml = getWelcomeTemplate({ fullName, restaurantName });
      const emailRes = await dispatchMail({
        to: email,
        subject: 'Welcome to Spiral Dine!',
        html: templateHtml,
        tenantId,
        type: 'welcome_email',
      });
      return res.status(200).json(emailRes);
    }

    // -----------------------------------------------------------
    // Case 2: Invoice Email (Authorized restaurant staff, own verified email, or Super Admin)
    // -----------------------------------------------------------
    if (emailType === 'invoice' || body.invoiceId !== undefined) {
      let authUser: VerifiedAuthContext;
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
      } catch (authErr: unknown) {
        return handleAuthError(res, authErr);
      }

      const email = readRequiredEmail(body.email, 'email');
      const customerName = readRequiredString(body.customerName, 'customerName', 120);
      const invoiceId = readRequiredString(body.invoiceId, 'invoiceId', 128);
      const restaurantName = readOptionalString(body.restaurantName, 'restaurantName', 160);
      const verificationUrl = readOptionalString(body.verificationUrl, 'verificationUrl', 1024);
      const items = readInvoiceItems(body.items);
      const subtotal = readAmountOrString(body.subtotal, 'subtotal');
      const tax = readAmountOrString(body.tax, 'tax');
      const total = readAmountOrString(body.total, 'total');
      const tenantId =
        body.tenantId !== undefined && body.tenantId !== null && body.tenantId !== ''
          ? assertValidDocId(body.tenantId, 'tenantId')
          : undefined;

      try {
        assertSelfOrTenantStaffDispatch(authUser, email, tenantId);
      } catch (authErr: unknown) {
        return handleAuthError(res, authErr);
      }

      const safeVerifyUrl = sanitizeSafeHttpUrl(verificationUrl);
      const invoicePayload = {
        customerName,
        invoiceId,
        restaurantName,
        verificationUrl: safeVerifyUrl,
        date: new Date().toLocaleDateString(),
        items,
        subtotal,
        tax,
        total,
      };
      const templateHtml = getInvoiceTemplate(invoicePayload);
      const templateText = getInvoiceText(invoicePayload);
      const emailRes = await dispatchMail({
        to: email,
        subject: sanitizeHeaderSegment(
          `Invoice Receipt #${invoiceId}${restaurantName ? ` — ${restaurantName}` : ''}`
        ),
        html: templateHtml,
        text: templateText,
        tenantId,
        type: 'invoice_email',
      });
      if (!emailRes.success) {
        return res.status(emailRes.statusCode || 502).json({
          ...emailRes,
          success: false,
          emailSent: false,
          warning: emailRes.error,
        });
      }
      return res.status(200).json({
        ...emailRes,
        success: true,
        emailSent: true,
        sender: emailRes.sender || OFFICIAL_SUPPORT_EMAIL,
      });
    }

    // -----------------------------------------------------------
    // Case 3: Order Confirmation Email (Authenticated staff or verified self email)
    // -----------------------------------------------------------
    if (emailType === 'order_confirmation' || body.orderNumber !== undefined) {
      let authUser: VerifiedAuthContext;
      try {
        authUser = await requireNonAnonymousUser(
          req,
          { checkRevoked: true, loadUserProfile: true },
          deps?.authDeps
        );
      } catch (authErr: unknown) {
        return handleAuthError(res, authErr);
      }

      const email = readRequiredEmail(body.email, 'email');
      const customerName = readRequiredString(body.customerName, 'customerName', 120);
      const orderNumber = readRequiredString(body.orderNumber, 'orderNumber', 128);
      const restaurantName = readRequiredString(body.restaurantName, 'restaurantName', 160);
      const total = readAmountOrString(body.total, 'total');
      const tenantId =
        body.tenantId !== undefined && body.tenantId !== null && body.tenantId !== ''
          ? assertValidDocId(body.tenantId, 'tenantId')
          : undefined;

      try {
        assertSelfOrTenantStaffDispatch(authUser, email, tenantId);
      } catch (authErr: unknown) {
        return handleAuthError(res, authErr);
      }

      const templateHtml = getOrderConfirmationTemplate({
        customerName,
        orderNumber,
        restaurantName,
        date: new Date().toLocaleDateString(),
        total,
      });
      const emailRes = await dispatchMail({
        to: email,
        subject: sanitizeHeaderSegment(`Order Confirmation #${orderNumber}`),
        html: templateHtml,
        tenantId,
        type: 'order_confirmation',
      });
      return res.status(200).json(emailRes);
    }

    // -----------------------------------------------------------
    // Case 4: Reservation Confirmation Email (Authenticated staff or verified self email)
    // -----------------------------------------------------------
    if (emailType === 'reservation' || body.partySize !== undefined) {
      let authUser: VerifiedAuthContext;
      try {
        authUser = await requireNonAnonymousUser(
          req,
          { checkRevoked: true, loadUserProfile: true },
          deps?.authDeps
        );
      } catch (authErr: unknown) {
        return handleAuthError(res, authErr);
      }

      const email = readRequiredEmail(body.email, 'email');
      const customerName = readRequiredString(body.customerName, 'customerName', 120);
      const restaurantName = readRequiredString(body.restaurantName, 'restaurantName', 160);
      const date = readRequiredString(body.date, 'date', 64);
      const time = readRequiredString(body.time, 'time', 64);
      const partySize = readPositiveFiniteInt(body.partySize, 'partySize', 500);
      const tableNumber =
        body.tableNumber !== undefined && body.tableNumber !== null && body.tableNumber !== ''
          ? readAmountOrString(body.tableNumber, 'tableNumber')
          : undefined;
      const tenantId =
        body.tenantId !== undefined && body.tenantId !== null && body.tenantId !== ''
          ? assertValidDocId(body.tenantId, 'tenantId')
          : undefined;

      try {
        assertSelfOrTenantStaffDispatch(authUser, email, tenantId);
      } catch (authErr: unknown) {
        return handleAuthError(res, authErr);
      }

      const templateHtml = getReservationTemplate({
        customerName,
        restaurantName,
        date,
        time,
        partySize,
        tableNumber,
      });
      const emailRes = await dispatchMail({
        to: email,
        subject: sanitizeHeaderSegment(`Table Reservation Confirmed - ${restaurantName}`),
        html: templateHtml,
        tenantId,
        type: 'reservation_confirmation',
      });
      return res.status(200).json(emailRes);
    }

    // -----------------------------------------------------------
    // Case 5: Admin Registration Notification
    // Requires verified Super Admin OR verified applicant owning the pending_approval application.
    // Never trusts client-supplied tenantId, restaurantName, ownerEmail or applicationId alone.
    // -----------------------------------------------------------
    if (emailType === 'admin_registration' || body.applicationId !== undefined) {
      let authUser: VerifiedAuthContext;
      try {
        authUser = await requireNonAnonymousUser(
          req,
          { checkRevoked: true, loadUserProfile: true, allowPendingApproval: true },
          deps?.authDeps
        );
      } catch (authErr: unknown) {
        return handleAuthError(res, authErr);
      }

      const rawAppId =
        body.applicationId !== undefined && body.applicationId !== null && body.applicationId !== ''
          ? body.applicationId
          : body.tenantId;
      const cleanAppId = assertValidDocId(rawAppId, 'applicationId');
      if (body.tenantId !== undefined && body.tenantId !== null && body.tenantId !== '') {
        const cleanReqTenant = assertValidDocId(body.tenantId, 'tenantId');
        if (cleanReqTenant !== cleanAppId) {
          return res.status(400).json({
            error: 'Mismatched applicationId and tenantId.',
            code: 'INVALID_EMAIL_PAYLOAD',
          });
        }
      }

      const firestore = deps?.db ?? adminDb;
      const appSnap = await firestore.collection('restaurantApplications').doc(cleanAppId).get();
      const restSnap = !appSnap.exists
        ? await firestore.collection('restaurants').doc(cleanAppId).get()
        : null;

      const authoritativeSnap = appSnap.exists ? appSnap : restSnap;
      const isSuperAdmin = authUser.isSuperAdmin === true && authUser.role === 'super_admin';

      if (!authoritativeSnap || !authoritativeSnap.exists) {
        return res.status(403).json({
          error: 'Forbidden: Verified pending restaurant registration application is required.',
          code: 'APPLICATION_ACCESS_DENIED',
        });
      }

      const appData = (authoritativeSnap.data() as Record<string, unknown>) || {};
      const recordOwnerUid = typeof appData.ownerUid === 'string' ? appData.ownerUid.trim() : '';
      const recordStatus = typeof appData.status === 'string' ? appData.status.trim().toLowerCase() : '';
      const callerRole = (authUser.role || '').toLowerCase();

      if (!isSuperAdmin) {
        const isApplicantOwner =
          Boolean(recordOwnerUid) &&
          recordOwnerUid === authUser.uid &&
          callerRole !== 'customer' &&
          (!recordStatus || recordStatus === 'pending_approval');

        if (!isApplicantOwner) {
          return res.status(403).json({
            error: 'Forbidden: Only the verified application owner or Super Admin may trigger registration notifications.',
            code: 'APPLICATION_ACCESS_DENIED',
          });
        }
      }

      // Resolve notification fields strictly from authoritative application document
      const cleanRestName = readRequiredString(
        appData.restaurantName || appData.name || 'New Restaurant',
        'restaurantName',
        160
      );
      const cleanOwnerEmail = readRequiredEmail(
        appData.ownerEmail || authUser.email,
        'ownerEmail'
      );
      const cleanOwnerName =
        typeof appData.ownerName === 'string' && appData.ownerName.trim()
          ? appData.ownerName.trim().slice(0, 120)
          : 'Restaurant Applicant';
      const cleanTenantId =
        typeof appData.tenantId === 'string' && appData.tenantId.trim()
          ? assertValidDocId(appData.tenantId.trim(), 'tenantId')
          : cleanAppId;
      const cleanCountry =
        typeof appData.country === 'string' && appData.country.trim()
          ? appData.country.trim().slice(0, 64)
          : 'Global';
      const cleanCurrency =
        typeof appData.currency === 'string' && appData.currency.trim()
          ? appData.currency.trim().slice(0, 16)
          : 'USD';

      const adminEmail = process.env.ADMIN_NOTIFICATION_EMAIL || OFFICIAL_SUPPORT_EMAIL;
      const baseUrl = (process.env.APP_PUBLIC_URL || 'https://spiral-dine.vercel.app').replace(
        /\/+$/,
        ''
      );
      const portalUrl = `${baseUrl}/super-admin/applications?id=${encodeURIComponent(cleanAppId)}`;

      const subject = sanitizeHeaderSegment(
        `[New Restaurant Application] ${cleanRestName} (Pending Approval)`
      );
      const html = `
        <!DOCTYPE html>
        <html>
        <head>
          <meta charset="utf-8">
          <title>New Restaurant Registration Application</title>
          <style>
            body { font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, Helvetica, Arial, sans-serif; background-color: #FCFAF7; color: #17233D; margin: 0; padding: 24px; }
            .container { max-width: 600px; margin: 0 auto; background: #ffffff; border-radius: 16px; border: 1px solid #E8E2D9; overflow: hidden; box-shadow: 0 4px 12px rgba(0,0,0,0.05); }
            .header { background: #1E3A2B; color: #ffffff; padding: 28px 32px; text-align: left; }
            .header h1 { margin: 0; font-size: 20px; font-weight: 800; }
            .content { padding: 32px; }
            .badge { display: inline-block; padding: 4px 12px; border-radius: 20px; font-size: 12px; font-weight: 700; background: #FFFBEB; color: #B45309; border: 1px solid #FDE68A; margin-bottom: 20px; }
            .table-info { width: 100%; border-collapse: collapse; margin: 16px 0 24px 0; }
            .table-info td { padding: 12px 16px; border-bottom: 1px solid #F3EFEA; font-size: 14px; }
            .table-info td.label { font-weight: 600; color: #64748B; width: 35%; }
            .table-info td.val { font-weight: 700; color: #17233D; }
            .btn { display: inline-block; background: #C97A52; color: #ffffff !important; padding: 14px 28px; font-size: 14px; font-weight: 700; border-radius: 12px; text-decoration: none; margin-top: 8px; }
            .footer { padding: 24px 32px; background: #F8F5EE; border-top: 1px solid #E8E2D9; font-size: 12px; color: #64748B; text-align: center; }
          </style>
        </head>
        <body>
          <div class="container">
            <div class="header">
              <h1>SpiralDine Super Admin</h1>
              <p style="margin: 6px 0 0 0; font-size: 13px; color: #D1E5DA;">Merchant Registration Onboarding Alert</p>
            </div>
            <div class="content">
              <span class="badge">Action Required &bull; Pending Review</span>
              <h2 style="margin: 0 0 12px 0; font-size: 18px; color: #17233D;">A new restaurant registration application was submitted.</h2>
              <table class="table-info">
                <tr><td class="label">Restaurant:</td><td class="val">${escapeHtml(cleanRestName)}</td></tr>
                <tr><td class="label">Owner:</td><td class="val">${escapeHtml(cleanOwnerName)}</td></tr>
                <tr><td class="label">Email:</td><td class="val">${escapeHtml(cleanOwnerEmail)}</td></tr>
                <tr><td class="label">App ID:</td><td class="val" style="font-family: monospace;">${escapeHtml(cleanAppId)}</td></tr>
                <tr><td class="label">Location:</td><td class="val">${escapeHtml(cleanCountry)} &bull; ${escapeHtml(cleanCurrency)}</td></tr>
                <tr><td class="label">Time:</td><td class="val">${escapeHtml(new Date().toUTCString())}</td></tr>
              </table>
              <div style="text-align: center; margin-top: 24px;">
                <a href="${escapeHtml(portalUrl)}" class="btn" target="_blank">Review Application in Super Admin Portal &rarr;</a>
              </div>
            </div>
            <div class="footer">&copy; ${new Date().getFullYear()} SpiralDine Platform. All rights reserved.</div>
          </div>
        </body>
        </html>
      `;

      const result = await dispatchMail({
        to: adminEmail,
        subject,
        html,
        tenantId: cleanTenantId,
        type: 'admin_registration_notification',
      });

      return res.status(200).json({ success: true, emailResult: result });
    }

    // -----------------------------------------------------------
    // Case 6: Restaurant Application Approved Notification (Super Admin required)
    // -----------------------------------------------------------
    if (emailType === 'restaurant_application_approved') {
      try {
        await requireSuperAdmin(req, deps?.authDeps);
      } catch (authErr: unknown) {
        return handleAuthError(res, authErr);
      }

      const rawTargetEmail = body.email !== undefined && body.email !== null && body.email !== ''
        ? body.email
        : body.ownerEmail;
      const targetEmail = readRequiredEmail(rawTargetEmail, 'email');

      const cleanOwnerName =
        readOptionalString(body.ownerName, 'ownerName', 120) || 'Restaurant Owner';
      const cleanRestName =
        readOptionalString(body.restaurantName, 'restaurantName', 160) || 'Your Restaurant';
      const rawApprovedId =
        body.applicationId !== undefined && body.applicationId !== null && body.applicationId !== ''
          ? body.applicationId
          : body.tenantId;
      const cleanAppId = rawApprovedId
        ? assertValidDocId(rawApprovedId, 'applicationId')
        : 'app_approved';
      const cleanTenantId =
        body.tenantId !== undefined && body.tenantId !== null && body.tenantId !== ''
          ? assertValidDocId(body.tenantId, 'tenantId')
          : cleanAppId;
      const notes = readOptionalString(body.notes, 'notes', 1000);
      const supportEmail = process.env.SUPPORT_NOTIFICATION_EMAIL || OFFICIAL_SUPPORT_EMAIL;
      const baseUrl = (process.env.APP_PUBLIC_URL || 'https://spiral-dine.vercel.app').replace(
        /\/+$/,
        ''
      );
      const loginUrl = `${baseUrl}/owner/login`;

      const approvalHtml = getRestaurantApprovalHtml({
        ownerName: cleanOwnerName,
        restaurantName: cleanRestName,
        applicationId: cleanAppId,
        loginUrl,
        supportEmail,
        reviewNotes: notes,
      });

      const approvalText = getRestaurantApprovalText({
        ownerName: cleanOwnerName,
        restaurantName: cleanRestName,
        applicationId: cleanAppId,
        loginUrl,
        supportEmail,
        reviewNotes: notes,
      });

      const result = await dispatchMail({
        to: targetEmail,
        subject: 'Your Restaurant Has Been Approved on SpiralDine!',
        html: approvalHtml,
        text: approvalText,
        tenantId: cleanTenantId,
        type: 'restaurant_application_approved',
      });

      return res.status(200).json(result);
    }

    return res.status(400).json({ error: 'Unrecognized email request configuration.' });
  } catch (err: unknown) {
    if (err instanceof EmailInputValidationError || err instanceof DocumentIdValidationError) {
      return res.status(400).json({ error: err.message, code: err.code });
    }
    if (err instanceof AuthError || err instanceof FirebaseAdminInitError) {
      return handleAuthError(res, err);
    }
    return sendInternalErrorResponse(
      res,
      '[send-email] Unified dispatcher error',
      err,
      'Unable to process email request right now.'
    );
  }
}
