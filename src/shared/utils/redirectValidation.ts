/**
 * Validates and resolves an internal customer post-login redirect path.
 * Prevents open redirects, protocol-relative URLs (//evil.com), backslash URL
 * confusion (/\evil.com), and dangerous pseudo-protocols (javascript:, data:).
 */
const DEFAULT_CUSTOMER_REDIRECT = '/customer/home';
const SAFE_ORIGIN = 'https://spiraldine.local';

function containsControlChars(value: string): boolean {
  for (let i = 0; i < value.length; i++) {
    const code = value.charCodeAt(i);
    if (code <= 0x1f || code === 0x7f) {
      return true;
    }
  }
  return false;
}

export function isValidInternalRedirectPath(rawRedirect: unknown): rawRedirect is string {
  if (typeof rawRedirect !== 'string') {
    return false;
  }

  const trimmed = rawRedirect.trim();
  if (!trimmed || trimmed.length > 2048) {
    return false;
  }

  if (containsControlChars(trimmed) || trimmed.includes('\\')) {
    return false;
  }

  // Must be an app-relative path starting with a single '/'
  if (!trimmed.startsWith('/') || trimmed.startsWith('//') || trimmed.startsWith('/\\')) {
    return false;
  }

  const pathPart = trimmed.split(/[?#]/, 1)[0];
  let decodedPath = pathPart;
  try {
    decodedPath = decodeURIComponent(pathPart);
  } catch {
    return false;
  }

  if (
    decodedPath.includes('\\') ||
    decodedPath.startsWith('//') ||
    decodedPath.startsWith('/\\') ||
    /^[a-zA-Z][a-zA-Z0-9+.-]*:/.test(decodedPath.replace(/^\/+/, ''))
  ) {
    return false;
  }

  try {
    const parsed = new URL(trimmed, SAFE_ORIGIN);
    if (parsed.origin !== SAFE_ORIGIN) {
      return false;
    }
    if (parsed.username !== '' || parsed.password !== '') {
      return false;
    }
    if (!parsed.pathname.startsWith('/') || parsed.pathname.startsWith('//')) {
      return false;
    }
    return true;
  } catch {
    return false;
  }
}

export function resolveSafeCustomerRedirect(
  rawRedirect: unknown,
  fallback: string = DEFAULT_CUSTOMER_REDIRECT
): string {
  if (!isValidInternalRedirectPath(rawRedirect)) {
    return fallback;
  }

  try {
    const parsed = new URL(rawRedirect.trim(), SAFE_ORIGIN);
    return `${parsed.pathname}${parsed.search}${parsed.hash}`;
  } catch {
    return fallback;
  }
}
