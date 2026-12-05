import type { VercelResponse } from '@vercel/node';

/**
 * Canonical Firestore document ID pattern.
 * Allows ASCII letters, digits, underscores, and hyphens (1-128 chars).
 * Rejects '/', '%', whitespace, '.', '..', path traversal, and non-strings.
 */
export const CANONICAL_DOC_ID_REGEX = /^[A-Za-z0-9_-]{1,128}$/;

export class DocumentIdValidationError extends Error {
  public readonly statusCode = 400;
  public readonly code = 'INVALID_DOCUMENT_ID';
  public readonly fieldName: string;

  constructor(fieldName: string, message?: string) {
    super(
      message ||
        `Invalid ${fieldName}: must be 1-128 characters using only letters, numbers, hyphens, or underscores.`
    );
    this.name = 'DocumentIdValidationError';
    this.fieldName = fieldName;
  }
}

/**
 * Type guard verifying a Firestore document ID is a safe single path segment.
 * Does NOT silently trim whitespace: leading/trailing or embedded whitespace fails.
 */
export function isValidDocId(value: unknown): value is string {
  if (typeof value !== 'string') return false;
  return CANONICAL_DOC_ID_REGEX.test(value);
}

/**
 * Asserts a valid canonical Firestore document ID or throws DocumentIdValidationError (HTTP 400).
 */
export function assertValidDocId(value: unknown, fieldName: string): string {
  if (!isValidDocId(value)) {
    throw new DocumentIdValidationError(fieldName);
  }
  return value;
}

/**
 * Helper for Express/Vercel handlers that return HTTP 400 JSON directly rather than throwing.
 */
export function validateDocIdOrSend400(
  res: VercelResponse,
  value: unknown,
  fieldName: string,
  extraFields: Record<string, unknown> = {}
): string | null {
  if (!isValidDocId(value)) {
    res.status(400).json({
      ...extraFields,
      error: `Invalid ${fieldName}: must contain only letters, numbers, hyphens, or underscores (1-128 characters).`,
      code: 'INVALID_DOCUMENT_ID',
    });
    return null;
  }
  return value;
}

/**
 * Validates a raw URL path parameter segment BEFORE calling decodeURIComponent.
 * Prevents %2F, %252F, '.', '..' and encoded path traversal from ever reaching sub-handlers.
 */
export function validateRawUrlPathSegment(rawSegment: unknown): string | null {
  if (typeof rawSegment !== 'string') return null;
  if (rawSegment.includes('%') || rawSegment.includes('/') || rawSegment.includes('\\')) {
    return null;
  }
  return CANONICAL_DOC_ID_REGEX.test(rawSegment) ? rawSegment : null;
}

const DISALLOWED_TABLE_LABEL_CHARS_RE = /[/%\\\0\r\n]/;

/**
 * Validates a human-facing tableNumber / table label (e.g., "12", "Walk-in", "VIP-1", 5)
 * while rejecting objects, arrays, non-finite numbers, slashes, percent-encoding, and traversal tokens.
 */
export function validateTableNumberInput(
  value: unknown
): { ok: true; rawTableNum: string; cleanTableNum: string } | { ok: false; error: string } {
  if (typeof value !== 'string' && (typeof value !== 'number' || !Number.isFinite(value))) {
    return { ok: false, error: 'tableNumber must be a valid string or number.' };
  }

  const rawTableNum = String(value).trim();
  if (!rawTableNum || rawTableNum.length > 64) {
    return { ok: false, error: 'tableNumber must be between 1 and 64 characters.' };
  }

  if (
    DISALLOWED_TABLE_LABEL_CHARS_RE.test(rawTableNum) ||
    rawTableNum === '.' ||
    rawTableNum === '..' ||
    rawTableNum.includes('..')
  ) {
    return { ok: false, error: 'tableNumber contains disallowed path characters.' };
  }

  const cleanTableNum = rawTableNum.replace(/^(table|tbl)[-\s]*/i, '').trim();
  if (!cleanTableNum) {
    return { ok: false, error: 'tableNumber is invalid.' };
  }

  return { ok: true, rawTableNum, cleanTableNum };
}
