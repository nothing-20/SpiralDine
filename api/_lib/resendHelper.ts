import nodemailer, { type Transporter } from 'nodemailer';
import { Resend } from 'resend';
import { getAdminDb } from './firebaseAdmin.js';
import {
  classifySmtpError,
  resolveSmtpContactConfig,
  type SmtpContactConfig,
} from './email/smtpConfig.js';

const getResendApiKey = (): string | null => {
  const key = process.env.RESEND_API_KEY;
  if (!key) {
    return null;
  }
  return key;
};

const MAX_RETRIES = 3;
const RETRY_DELAY_MS = 2000;
const delay = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms));

export interface SendMailOptions {
  to: string;
  subject: string;
  html: string;
  text?: string;
  from?: string;
  tenantId?: string;
  type: string;
  retries?: number;
}

export interface SendMailResult {
  success: boolean;
  emailSent?: boolean;
  provider?: 'smtp' | 'resend';
  sender?: string;
  id?: string;
  error?: string;
  errorCategory?: 'domain_verification_required' | 'provider_error' | 'config_missing';
  statusCode?: number;
  isDomainRestriction?: boolean;
}

interface ResendMailPayload {
  from: string;
  to: string[];
  subject: string;
  html: string;
  text?: string;
}

interface ProviderError extends Error {
  statusCode?: number;
  status?: number;
}

export interface SendMailDependencies {
  sendEmail?: (
    payload: ResendMailPayload,
    apiKey: string
  ) => Promise<{
    data?: { id?: string } | null;
    error?: { message: string; name?: string; statusCode?: number | null } | null;
  }>;
  writeLog?: (entry: Record<string, unknown>) => Promise<void>;
  sleep?: (ms: number) => Promise<void>;
}

async function defaultWriteEmailLog(entry: Record<string, unknown>): Promise<void> {
  await getAdminDb().collection('emailLogs').add(entry);
}

async function defaultSendEmail(
  payload: ResendMailPayload,
  apiKey: string
): Promise<{
  data?: { id?: string } | null;
  error?: { message: string; name?: string; statusCode?: number | null } | null;
}> {
  const resend = new Resend(apiKey);
  return resend.emails.send(payload);
}

function createSmtpTransporter(config: SmtpContactConfig): Transporter {
  return nodemailer.createTransport({
    host: config.smtpHost,
    port: config.smtpPort,
    secure: config.smtpSecure,
    requireTLS: !config.smtpSecure,
    auth: {
      user: config.smtpUser,
      pass: config.smtpPass,
    },
    connectionTimeout: 5500,
    greetingTimeout: 4500,
    socketTimeout: 7000,
    tls: {
      minVersion: 'TLSv1.2',
    },
  });
}

export const sendMailWithLogging = async (
  options: SendMailOptions,
  deps: SendMailDependencies = {}
): Promise<SendMailResult> => {
  const { to, subject, html, text, from, tenantId, type } = options;
  const retriesLeft = options.retries ?? MAX_RETRIES;
  const timestamp = new Date().toISOString();

  const sendFn = deps.sendEmail ?? defaultSendEmail;
  const logFn = deps.writeLog ?? defaultWriteEmailLog;
  const sleepFn = deps.sleep ?? delay;

  // ---------------------------------------------------------------------------
  // 1. Primary Delivery: GoDaddy / Custom Domain SMTP (e.g. support@spiralworld.in)
  // ---------------------------------------------------------------------------
  let smtpFailureReason: string | null = null;
  if (!deps.sendEmail) {
    const smtpResolution = resolveSmtpContactConfig(process.env);
    if (smtpResolution.ok) {
      const config = smtpResolution.config;
      const smtpFrom = config.fromName
        ? `"${config.fromName}" <${config.fromEmail}>`
        : config.fromEmail;

      let transporter: Transporter | null = null;
      try {
        transporter = createSmtpTransporter(config);
        const info = await transporter.sendMail({
          from: smtpFrom,
          to: [to],
          replyTo: `"${config.fromName} Support" <${config.fromEmail}>`,
          subject,
          html,
          ...(text ? { text } : {}),
        });

        const rejectedList = Array.isArray(info.rejected) ? info.rejected : [];
        if (rejectedList.length > 0) {
          throw new Error(`SMTP rejected recipient ${to}`);
        }

        try {
          await logFn({
            recipient: to,
            subject,
            tenant: tenantId || null,
            status: 'success',
            provider: 'smtp',
            sender: config.fromEmail,
            timestamp,
            type,
            emailId: info.messageId || null,
            error: null,
          });
        } catch (logErr) {
          console.error('[Vercel API] SMTP sent, but failed to write success log to Firestore:', logErr);
        }

        return {
          success: true,
          emailSent: true,
          provider: 'smtp',
          sender: config.fromEmail,
          id: info.messageId,
        };
      } catch (smtpErr: unknown) {
        const classified = classifySmtpError(smtpErr);
        smtpFailureReason = `${classified.diagnosticCode}: ${smtpErr instanceof Error ? smtpErr.message : 'SMTP delivery failed'}`;
        console.warn('[Vercel API] SMTP dispatch failed, checking Resend fallback:', {
          diagnosticCode: classified.diagnosticCode,
          category: classified.category,
        });
      } finally {
        try {
          transporter?.close?.();
        } catch {
          // ignore close errors
        }
      }
    } else {
      smtpFailureReason = smtpResolution.error;
    }
  }

  // ---------------------------------------------------------------------------
  // 2. Fallback Delivery: Resend API
  // ---------------------------------------------------------------------------
  const apiKey = getResendApiKey();
  if (!apiKey) {
    const reason = smtpFailureReason || 'Neither SMTP (support@spiralworld.in) nor RESEND_API_KEY is configured.';
    console.warn(`[Vercel API] Mail delivery skipped: ${reason}`);
    return {
      success: false,
      emailSent: false,
      error: reason,
      errorCategory: smtpFailureReason ? 'provider_error' : 'config_missing',
      statusCode: 500,
    };
  }

  const fromAddress = from || process.env.RESEND_FROM_EMAIL || 'Spiral Dine <onboarding@resend.dev>';
  const mailPayload: ResendMailPayload = {
    from: fromAddress,
    to: [to],
    subject,
    html,
  };
  if (text) {
    mailPayload.text = text;
  }

  let emailId: string | undefined;

  try {
    const response = await sendFn(mailPayload, apiKey);

    if (response.error) {
      const customErr: ProviderError = new Error(response.error.message);
      customErr.name = response.error.name || 'ResendError';
      customErr.statusCode = response.error.statusCode || 500;
      throw customErr;
    }

    emailId = response.data?.id;
  } catch (err: unknown) {
    const providerErr = err as ProviderError;
    const errMsg = providerErr?.message || 'Unknown Resend API error';
    const statusCode = providerErr?.statusCode || providerErr?.status || 500;
    const lowerErr = errMsg.toLowerCase();
    const isDomainRestriction = Boolean(
      (statusCode === 403 || statusCode === 422) &&
        (lowerErr.includes('verify a domain') ||
          lowerErr.includes('testing emails to your own email address') ||
          lowerErr.includes('testing email address instead of domains') ||
          lowerErr.includes('validation_error'))
    );

    console.warn(
      `[Vercel API] Email dispatch error (status: ${statusCode}, domainRestriction: ${isDomainRestriction}): ${errMsg}`
    );

    const isRetryable =
      !isDomainRestriction && statusCode !== 401 && statusCode !== 403 && statusCode !== 422;

    if (retriesLeft > 0 && isRetryable) {
      await sleepFn(RETRY_DELAY_MS);
      return sendMailWithLogging({ ...options, retries: retriesLeft - 1 }, deps);
    }

    const category = isDomainRestriction ? 'domain_verification_required' : 'provider_error';
    const combinedError = smtpFailureReason ? `SMTP: ${smtpFailureReason} | Resend: ${errMsg}` : errMsg;

    // Isolate Firestore failure logging so logging errors cannot affect return shape or cause retries
    try {
      await logFn({
        recipient: to,
        subject,
        tenant: tenantId || null,
        status: 'failed',
        provider: 'resend',
        timestamp,
        type,
        error: combinedError,
        errorCategory: category,
        statusCode,
      });
    } catch (logErr) {
      console.error('[Vercel API] Failed to write failure log to Firestore:', logErr);
    }

    return {
      success: false,
      emailSent: false,
      error: combinedError,
      errorCategory: category,
      statusCode,
      isDomainRestriction,
    };
  }

  // Isolate Firestore success logging AFTER dispatch succeeds so logging errors never trigger duplicate sends
  try {
    await logFn({
      recipient: to,
      subject,
      tenant: tenantId || null,
      status: 'success',
      provider: 'resend',
      sender: fromAddress,
      timestamp,
      type,
      emailId: emailId || null,
      error: null,
    });
  } catch (logErr) {
    console.error('[Vercel API] Email sent, but failed to write success log to Firestore:', logErr);
  }

  return {
    success: true,
    emailSent: true,
    provider: 'resend',
    sender: fromAddress,
    id: emailId,
  };
};
