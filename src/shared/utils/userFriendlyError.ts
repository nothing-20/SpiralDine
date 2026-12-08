/**
 * Centralized customer-facing error sanitizer.
 * Translates Firebase, network, payment gateway, and JavaScript runtime exceptions
 * into polite, actionable messages without exposing stack traces, technical jargon,
 * internal collection paths, or provider error codes to customers.
 */

const FIREBASE_ERROR_CODE_MAP: Record<string, string> = {
  'auth/invalid-credential': 'Incorrect email or password. Please check your details and try again.',
  'auth/wrong-password': 'Incorrect password. Please check and try again.',
  'auth/user-not-found': 'No account found with these details. Please sign up first.',
  'auth/email-already-in-use': 'An account with this email already exists. Please sign in instead.',
  'auth/weak-password': 'Please choose a stronger password with at least 6 characters.',
  'auth/invalid-email': 'Please enter a valid email address.',
  'auth/too-many-requests': 'Too many attempts right now. Please wait a moment and try again.',
  'auth/requires-recent-login': 'For your security, please sign in again before completing this action.',
  'auth/network-request-failed': 'Unable to connect right now. Please check your internet connection and try again.',
  'auth/invalid-phone-number': 'Please enter a valid mobile phone number with your country code.',
  'auth/missing-phone-number': 'Please enter your mobile phone number.',
  'auth/invalid-verification-code': 'The 6-digit verification code entered is incorrect. Please check and try again.',
  'auth/code-expired': 'Your verification code has expired. Please request a new one.',
  'auth/session-expired': 'Your verification code has expired. Please request a new one.',
  'auth/missing-verification-code': 'Please enter the 6-digit verification code.',
  'auth/missing-verification-id': 'Verification session expired. Please request a new OTP code.',
  'auth/provider-already-linked': 'This phone number is already linked to your account.',
  'auth/internal-error': 'Verification service had a temporary hiccup. Please request a new OTP and try again.',
  'auth/quota-exceeded': 'Verification service is busy right now. Please try again shortly or sign in with email.',
  'auth/captcha-check-failed': 'Security verification could not be completed. Please try again.',
  'auth/app-not-authorized': 'Phone sign-in is unavailable on this domain right now. Please sign in with email.',
  'auth/billing-not-enabled': 'Phone sign-in is currently unavailable. Please sign in with email or ask staff.',
  'auth/credential-already-in-use': 'This phone number or email is already linked to another account.',
  'auth/user-disabled': 'This account is currently unavailable. Please contact support.',
  'permission-denied': 'This action is not available for your current session. Please refresh or ask restaurant staff.',
  'unauthenticated': 'Your session expired. Please refresh or sign in again.',
  'unavailable': 'Service is temporarily unreachable. Please check your internet connection and try again.',
  'deadline-exceeded': 'Request timed out. Please check your connection and try again.',
  'not-found': 'The requested details could not be found. They may have been updated.',
  'aborted': 'Could not complete your request right now. Please try again.',
};

const NETWORK_INDICATORS = [
  'network error',
  'network-request-failed',
  'failed to fetch',
  'networkerror',
  'err_network',
  'econnrefused',
  'enotfound',
  'etimedout',
  'timeout',
  'timed out',
  'offline',
  'internet connection',
  'unable to connect',
  'unable to reach',
];

const TECHNICAL_INDICATORS = [
  'firebase:',
  'firestore',
  'permission_denied',
  'permission-denied',
  'missing or insufficient permissions',
  'typeerror',
  'referenceerror',
  'syntaxerror',
  'rangeerror',
  'urierror',
  'chunkloaderror',
  'loading chunk',
  'cannot read propert',
  'cannot set propert',
  'is not a function',
  'is not defined',
  'unexpected token',
  'setdoc(',
  'updatedoc(',
  'getdoc(',
  'onsnapshot',
  'invalid data',
  'http 4',
  'http 5',
  'status code',
  'stack',
  'exception',
  'razorpay_',
  'sdk_error',
  'internal error',
  'nullpointer',
  'undefined',
  'at https://',
  'at http://',
];

function extractCode(error: unknown): string {
  if (!error || typeof error !== 'object') return '';
  const code = (error as { code?: unknown }).code;
  return typeof code === 'string' ? code.trim().toLowerCase() : '';
}

function extractMessage(error: unknown): string {
  if (!error) return '';
  if (typeof error === 'string') return error.trim();
  if (error instanceof Error) return (error.message || '').trim();
  if (typeof error === 'object') {
    const msg =
      (error as { message?: unknown }).message ??
      (error as { description?: unknown }).description ??
      (error as { reason?: unknown }).reason;
    if (typeof msg === 'string') return msg.trim();
  }
  return '';
}

/**
 * Returns true when a message looks like internal technical diagnostics or stack data
 * rather than a clear human-readable sentence.
 */
export function isTechnicalErrorMessage(message: string): boolean {
  const normalized = message.trim();
  if (!normalized) return true;
  if (normalized.length > 180) return true;
  if (normalized.includes('\n') || normalized.startsWith('{') || normalized.startsWith('[')) {
    return true;
  }

  const lower = normalized.toLowerCase();
  if (lower.includes('(auth/') || lower.startsWith('error:')) {
    return true;
  }

  return TECHNICAL_INDICATORS.some((token) => lower.includes(token));
}

/**
 * Maps any thrown value or raw error string into a clean, safe customer-facing message.
 */
export function getUserFriendlyError(
  error: unknown,
  fallback = 'Something went wrong. Please try again.'
): string {
  const code = extractCode(error);
  if (code && FIREBASE_ERROR_CODE_MAP[code]) {
    return FIREBASE_ERROR_CODE_MAP[code];
  }

  const raw = extractMessage(error);
  if (!raw) return fallback;

  const lower = raw.toLowerCase();

  // Check if a raw Firebase message carries an embedded auth/... code
  for (const [mappedCode, friendly] of Object.entries(FIREBASE_ERROR_CODE_MAP)) {
    if (lower.includes(mappedCode)) {
      return friendly;
    }
  }

  if (NETWORK_INDICATORS.some((token) => lower.includes(token))) {
    return 'Unable to connect right now. Please check your internet connection and try again.';
  }

  if (lower.includes('already completed') || lower.includes('already paid')) {
    return 'This payment has already been completed.';
  }

  if (isTechnicalErrorMessage(raw)) {
    return fallback;
  }

  return raw;
}
