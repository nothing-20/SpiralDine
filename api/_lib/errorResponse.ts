import crypto from 'node:crypto';
import type { VercelResponse } from '@vercel/node';

/**
 * Generates an opaque server correlation identifier for log tracing without exposing internals.
 */
export function createErrorCorrelationId(): string {
  return `ERR-${crypto.randomBytes(4).toString('hex').toUpperCase()}`;
}

/**
 * Logs full error diagnostics exclusively on the server and sends a safe generic 500 JSON payload
 * containing an opaque correlation ID so production clients never receive internal stack/path/SDK details.
 */
export function sendInternalErrorResponse(
  res: VercelResponse,
  logContext: string,
  err: unknown,
  publicMessage = 'An unexpected internal error occurred. Please try again shortly.',
  code = 'INTERNAL_SERVER_ERROR',
  extraFields: Record<string, unknown> = {}
): VercelResponse {
  const errorId = createErrorCorrelationId();
  console.error(`${logContext} [${errorId}]:`, err);
  return res.status(500).json({
    ...extraFields,
    error: publicMessage,
    code,
    errorId,
  });
}
