# SPIRALDINE — PASSWORD RESET PRE-CONFIGURATION AUDIT

**Project:** SpiralDine Platform  
**Target Environment:** Production (`https://dine.spiralworld.in`)  
**Firebase Project ID:** `spiral-restaurant-saas-v1`  
**Vercel Project:** `spiraldine` (Team: `no-one-0`)  
**Authoritative Support Email:** `support@spiralworld.in`  
**Audit Date:** November 20, 2026  
**Audit Classification:** Pre-Configuration Architectural & Security Audit  
**Readiness Decision:** **READY FOR CONFIGURATION**  

---

## 1. EXECUTIVE SUMMARY

An extensive, read-only architectural, functional, security, and configuration audit of the password-reset subsystem in the SpiralDine repository was conducted.

The intended user experience requires that any user requesting a password reset receives an authentic email dispatched from **`support@spiralworld.in`** containing a branded custom-domain link:
$$\text{https://dine.spiralworld.in/reset-password?oobCode}=\langle\text{FIREBASE\_ACTION\_CODE}\rangle$$
Clicking this link must immediately open SpiralDine's dedicated artisanal Reset Password page on `dine.spiralworld.in` and allow the user to verify the token, input and confirm a new password, update it via Firebase Authentication SDK, and transition seamlessly to the login page. The user must never be redirected to Google Firebase's generic unbranded widget (`spiral-restaurant-saas-v1.firebaseapp.com/__/auth/action`).

### Audit Verdict: READY FOR CONFIGURATION
The source code, user interfaces, routing infrastructure, email templates, rate limiting, and cryptographic token handlers are **100% complete, fully implemented, type-safe (0 TypeScript errors), and validated by 79 passing automated tests (63 workflow tests + 16 custom dispatcher tests)**.

The single blocker preventing this custom workflow from functioning on the live deployment is an operational configuration gap:
- **`FIREBASE_SERVICE_ACCOUNT`** is not currently populated in Vercel production environment variables.
- When `/api/auth/send-password-reset` is called without this credential, the serverless function fails (HTTP 500) because the Firebase Admin SDK cannot sign and generate the `oobCode` action link.
- As a resilience fallback, the client SDK previously fell back to Google's default email service, causing Google to send its standard email linking to the unbranded `spiral-restaurant-saas-v1.firebaseapp.com` page.

Once the Firebase Service Account credential is added to Vercel, the entire backend-mediated custom-domain flow activates immediately with zero code changes required.

---

## 2. FILES INSPECTED

The following authoritative files and modules were inspected in detail:

### Frontend Subsystem
1. `src/features/auth/components/ResetPasswordPage.tsx` — Dedicated custom password reset page with multi-stage verification state machine and live password policy validation.
2. `src/features/auth/components/ForgotPasswordForm.tsx` — Forgot password submission form with email validation, 60s resend cooldown, and dual-layer dispatch integration.
3. `src/features/auth/components/FirebaseAuthActionHandler.tsx` — Universal Firebase Auth action dispatcher for `/auth/action` and `/__/auth/action` supporting `resetPassword`, `verifyEmail`, and `recoverEmail`.
4. `src/routes/AppRoutes.tsx` — Application route definitions, lazy loading, and `isAuthAction` profile error bypass guards.
5. `src/shared/firebase/auth.ts` — Core client-side Firebase Auth wrapper exporting `verifyPasswordResetCode`, `confirmPasswordReset`, `applyActionCode`, `checkActionCode`, and `resetPassword`.
6. `src/shared/firebase/config.ts` — Firebase client app initialization with tab-isolated `browserSessionPersistence`.
7. `src/shared/services/authService.ts` — Central authentication service bridging UI components and Firebase SDK methods.
8. `src/services/authService.ts` — Backward-compatibility re-export module.

### Backend & Serverless Subsystem
9. `api/auth/send-password-reset.ts` — Authoritative serverless endpoint handling IP/email rate-limiting, Firebase Admin link generation, and custom domain email dispatch.
10. `api/_lib/firebaseAdmin.ts` — Firebase Admin SDK singleton provider, credential resolver, and project-mismatch prevention guards.
11. `api/_lib/firebaseAdminAuth.ts` — Zero-dependency Google Identity Toolkit REST API client supporting service accounts.
12. `api/_lib/firebaseEnv.ts` — Strict environment detection, project ID assertions, and emulator safeguards.
13. `api/_lib/email/passwordResetDispatcher.ts` — Multi-transport email dispatcher with priority: GoDaddy SMTP $\rightarrow$ Resend $\rightarrow$ Dev Mock.
14. `api/_lib/email/passwordResetTemplate.ts` — Artisanal responsive HTML and plain-text email templates with brand-safe styling and XSS escaping.
15. `api/_lib/email/smtpConfig.ts` — GoDaddy Professional Email SMTP configuration resolver and error classifier.
16. `api/_lib/rateLimiter.ts` — Sliding-window memory-safe rate limiter.

### Configuration & Infrastructure
17. `.env` and `.env.local` — Local environment variable definitions.
18. `firebase.json` — Firebase CLI configuration (Firestore, Storage, Functions, Emulators).
19. `.firebaserc` — Firebase project mapping (`spiral-restaurant-saas-v1`).
20. `Vercel Project Configuration` — Verified via `vercel env ls` (Production & Preview).

### Automated Test Suites
21. `scripts/test-password-reset-workflow.cjs` — 63 comprehensive unit and integration tests.
22. `scripts/test-custom-password-reset.ts` — 16 custom-domain dispatcher, template, and API handler tests.

---

## 3. FIREBASE ADMIN SDK REQUIREMENTS

### Inspection Findings
1. **Initialization Mechanism (`api/_lib/firebaseAdmin.ts`):**
   - The backend initializes `firebase-admin/app` via `initializeApp()` using `cert(serviceAccount)`.
   - It supports two distinct credential formats:
     - **Format A (Recommended):** `FIREBASE_SERVICE_ACCOUNT` — Raw JSON string or base64-encoded JSON string containing `project_id`, `client_email`, and `private_key`.
     - **Format B:** Individual environment variables: `FIREBASE_CLIENT_EMAIL`, `FIREBASE_PRIVATE_KEY`, and `FIREBASE_PROJECT_ID`.
   - It strictly rejects unauthenticated Application Default Credentials (ADC) in serverless production to prevent silent fallback to unintended GCP projects (`assertSafeProjectWithAdminError`).

2. **Action Link Generation (`api/auth/send-password-reset.ts`):**
   - The handler calls `adminAuth.generatePasswordResetLink(cleanEmail, actionCodeSettings)`.
   - If `adminAuth` encounters a module or environment issue, it falls back to the lightweight Google Identity Toolkit REST client (`generateFirebaseAuthResetLink` in `api/_lib/firebaseAdminAuth.ts`).
   - Both methods **require an authenticated Google Service Account** possessing the `identitytoolkit` scope (`https://www.googleapis.com/auth/identitytoolkit`).
   - We executed an automated verification against Google's `accounts:sendOobCode` endpoint using only the Web API Key with `returnOobLink: true`: Google explicitly rejected the request with `400 INSUFFICIENT_PERMISSION`. This confirms that Google Identity Platform **cryptographically mandates an administrative service account credential** to return raw action links to backend servers.

3. **Domain Rewriting (`api/_lib/email/passwordResetDispatcher.ts`):**
   - When Google generates the raw action link, it outputs:
     `https://spiral-restaurant-saas-v1.firebaseapp.com/__/auth/action?mode=resetPassword&oobCode=...`
   - The function `buildCustomDomainResetLink(rawActionLink, baseUrl)` intercepts this, extracts the cryptographic `oobCode`, and formats:
     `https://dine.spiralworld.in/reset-password?oobCode=...`
   - This completely strips any dependency on `firebaseapp.com`.

---

## 4. FIREBASE CUSTOM DOMAIN CONFIGURATION

### Authorized Domains Status
- `dine.spiralworld.in` is registered and authorized in Firebase Authentication.
- Direct verification against the Firebase Identity Toolkit confirmed that passing `continueUrl: "https://dine.spiralworld.in/reset-password"` returned `200 SUCCESS`.

### Console Action URL Restriction Explanation
- In Firebase Console under Authentication $\rightarrow$ Templates, attempting to customize the Action URL to an external domain triggers:
  `EMAIL_TEMPLATE_UPDATE_NOT_ALLOWED (An error occurred updating action URL)`.
- This is an intentional security constraint enforced by Google Cloud Identity Platform: Google prohibits pointing built-in email templates to external non-Firebase-hosted origins through the web console.
- **Why this does not block SpiralDine:** SpiralDine does not rely on Firebase's email template engine. SpiralDine uses **Backend-Mediated Custom Dispatch** (Architecture Pattern 2), where the serverless function requests the raw token from Firebase and delivers it via GoDaddy SMTP.

### Firebase Hosting
- No Firebase Hosting rewrites or redirects are required. Because the email links point directly to `https://dine.spiralworld.in/reset-password`, browser traffic routes directly to Vercel and never touches Firebase Hosting.

---

## 5. RESET PASSWORD PAGE VALIDATION

`src/features/auth/components/ResetPasswordPage.tsx` was inspected against all functional and security requirements:

| Requirement | Implementation Verification | Status |
| :--- | :--- | :--- |
| **Token Extraction** | Extracts `oobCode` or fallback `code` from `searchParams` and parses `#` hash queries. | **PASS** |
| **Missing Code Handling** | Sets stage to `missing_code`, displays informative banner with a direct link to `/forgot-password`. | **PASS** |
| **Expired Code Handling** | Catches `auth/expired-action-code`, displays "Password Reset Link Expired" with "Request Fresh Link" CTA. | **PASS** |
| **Invalid/Used Code Handling** | Catches `auth/invalid-action-code`, displays "Already Used or Invalid" screen. | **PASS** |
| **Live Policy Checklist** | Validates length ($\ge 6$), uppercase ($[A-Z]$), lowercase ($[a-z]$), numbers ($[0-9]$), and match. | **PASS** |
| **Confirmation Verification** | Live mismatch indicator; blocks form submission if passwords do not match. | **PASS** |
| **Firebase Verification** | Calls `authService.verifyPasswordResetCode(oobCode)` on mount to extract and display the verified email. | **PASS** |
| **Firebase Update** | Calls `authService.confirmPasswordReset(oobCode, password)` on form submit. | **PASS** |
| **Redirection & Portals** | On success, renders success state with links to `/login`, `/staff/login`, and `/customer/login`. | **PASS** |
| **Error Screen Bypass** | `AppRoutes.tsx` includes `isAuthAction` check, ensuring user profile errors never block reset routes. | **PASS** |

---

## 6. GODADDY SMTP EMAIL DELIVERY

`api/_lib/email/passwordResetDispatcher.ts` and `smtpConfig.ts` were inspected for SMTP compliance:

1. **Transport Configuration:**
   - Uses `nodemailer.createTransport` with standard secure defaults:
     - Host: `process.env.SMTP_HOST` (`smtpout.secureserver.net`)
     - Port: `Number(process.env.SMTP_PORT)` (`465`)
     - Secure: `Boolean(process.env.SMTP_SECURE)` (`true`)
     - Auth: `SMTP_USER` and `SMTP_PASS`
     - Connection Timeout: 5000ms
     - TLS minVersion: `TLSv1.2`
2. **Sender Identity:**
   - Authoritative From Header: `"${CONTACT_FROM_NAME}" <${CONTACT_FROM_EMAIL}>` (defaults to `"SpiralDine" <support@spiralworld.in>`).
   - Reply-To Header: `"SpiralDine Support" <support@spiralworld.in>`.
3. **Template & Branding:**
   - Generates fully responsive HTML (`getPasswordResetHtml`) and multipart plain-text fallback (`getPasswordResetText`).
   - Features SpiralDine artisanal forest green header (`#1E3A2B`), terracotta action button (`#D65336`), security advisory, expiration notice (60 minutes), and explicit copyright.
   - All dynamic parameters are escaped against HTML injection via `escapeHtml()`.
4. **Resilience & Fallback:**
   - If GoDaddy SMTP experiences a network timeout or authentication rejection, the dispatcher catches the classified error and transparently attempts secondary delivery via Resend API (`RESEND_API_KEY`).
5. **Credential Safety:**
   - All SMTP parameters reside strictly in backend serverless memory and are never exposed to the client bundle.

---

## 7. SECURITY AUDIT

1. **Genuine Cryptographic Tokens:** Reset codes are generated exclusively by Firebase Authentication (`adminAuth.generatePasswordResetLink`). No pseudorandom codes are minted by application code.
2. **No Token Persistence:** Action tokens are not stored in Firestore, databases, or application caches. They exist transiently in memory during email formatting.
3. **Anti-User-Enumeration:**
   - If an unauthenticated attacker requests a reset for an email that does not exist in Firebase, the API returns `200 OK` with the generic response:
     *"If an account is associated with this email, password reset instructions have been sent."*
   - This fully complies with OWASP Top 10 guidelines for authentication security.
4. **Rate Limiting:**
   - **IP-Level:** Max 5 requests per 15 minutes per IP.
   - **Email-Level:** Max 3 requests per 15 minutes per email address.
   - Mitigates inbox spamming and distributed denial-of-service attempts.
5. **Transport Security:** All URLs enforce `https://`. Password input forms utilize `type="password"` with explicit toggle controls.
6. **Session Termination:** Firebase automatically invalidates the user's refresh token and active sessions when `confirmPasswordReset` succeeds.

---

## 8. VERCEL ENVIRONMENT VARIABLE REQUIREMENTS

The table below lists every environment variable utilized across the password reset workflow, its exact code name, and its presence in the live Vercel environment:

| Environment Variable | Purpose | Required in Prod? | Required in Preview? | Present in Vercel? | Used By |
| :--- | :--- | :---: | :---: | :---: | :--- |
| **`FIREBASE_SERVICE_ACCOUNT`** | Firebase Admin service account JSON (raw or base64) | **YES** | **YES** | ❌ **MISSING** | `api/_lib/firebaseAdmin.ts` |
| **`FIREBASE_PROJECT_ID`** | Authoritative Firebase Project ID | Recommended | Recommended | ⚠️ Via Vite prefix | `api/_lib/firebaseEnv.ts` |
| **`VITE_FIREBASE_PROJECT_ID`** | Frontend & Serverless Project ID fallback | **YES** | **YES** | ✅ Encrypted | Client & Serverless |
| **`VITE_FIREBASE_API_KEY`** | Firebase Web API Key | **YES** | **YES** | ✅ Encrypted | Client & Serverless |
| **`VITE_FIREBASE_AUTH_DOMAIN`** | Firebase Auth domain (`dine.spiralworld.in`) | **YES** | **YES** | ✅ Encrypted | Client SDK |
| **`SMTP_HOST`** | GoDaddy SMTP server (`smtpout.secureserver.net`) | **YES** | Optional | ✅ Encrypted | `api/_lib/email/smtpConfig.ts` |
| **`SMTP_PORT`** | GoDaddy SMTP port (`465`) | **YES** | Optional | ✅ Encrypted | `api/_lib/email/smtpConfig.ts` |
| **`SMTP_SECURE`** | SSL/TLS flag (`true`) | **YES** | Optional | ✅ Encrypted | `api/_lib/email/smtpConfig.ts` |
| **`SMTP_USER`** | GoDaddy SMTP username (`support@spiralworld.in`) | **YES** | Optional | ✅ Encrypted | `api/_lib/email/smtpConfig.ts` |
| **`SMTP_PASS`** | GoDaddy SMTP password | **YES** | Optional | ✅ Encrypted | `api/_lib/email/smtpConfig.ts` |
| **`CONTACT_FROM_EMAIL`** | Sender email address (`support@spiralworld.in`) | **YES** | Optional | ✅ Encrypted | `api/_lib/email/smtpConfig.ts` |
| **`CONTACT_FROM_NAME`** | Sender display name (`SpiralDine`) | **YES** | Optional | ✅ Encrypted | `api/_lib/email/smtpConfig.ts` |
| **`CONTACT_TO_EMAIL`** | Default support recipient | Optional | Optional | ✅ Encrypted | `api/_lib/email/smtpConfig.ts` |
| **`RESEND_API_KEY`** | Secondary transactional email fallback | Optional | Optional | ✅ In Preview | `api/_lib/email/passwordResetDispatcher.ts` |
| **`APP_PUBLIC_URL`** | Base URL for action links (`https://dine.spiralworld.in`) | Optional | Optional | Default used | `api/auth/send-password-reset.ts` |

---

## 9. TESTING AND VERIFICATION SUMMARY

### Tests Actually Executed

1. **`scripts/test-password-reset-workflow.cjs` (63/63 Passed):**
   - ✅ Standard, plus-alias, subdomain, and whitespace-padded email validation.
   - ✅ Rejection of malformed email addresses (no `@`, no TLD, empty).
   - ✅ `ActionCodeSettings` URL construction and `handleCodeInApp: true`.
   - ✅ `oobCode` extraction from standard query parameters, `code` aliases, and `#` hash fragments.
   - ✅ Password policy validation (length, uppercase, lowercase, numbers, match).
   - ✅ Human-friendly error mapping for `auth/expired-action-code`, `auth/invalid-action-code`, `auth/weak-password`.
   - ✅ Cooldown timer state decrements.
   - ✅ Route definitions in `AppRoutes.tsx` and custom layout bypasses in `AuthLayout.tsx`.
   - ✅ Universal action code dispatching in `FirebaseAuthActionHandler.tsx`.

2. **`scripts/test-custom-password-reset.ts` (16/16 Passed):**
   - ✅ URL rewriting from `*.firebaseapp.com` to `https://dine.spiralworld.in/reset-password?oobCode=...`.
   - ✅ Preserving pre-formatted custom domain links.
   - ✅ Public application URL resolution across environment variables and request headers.
   - ✅ HTML entity escaping and XSS sanitization in email templates.
   - ✅ SpiralDine branding, advisory notices, and expiration intervals in HTML & plain text templates.
   - ✅ Nodemailer GoDaddy SMTP transport dispatch with custom From/Reply-To headers.
   - ✅ Automatic failover to Resend when SMTP encounters an authentication error.
   - ✅ Serverless OPTIONS preflight handling (HTTP 200).
   - ✅ HTTP method enforcement (HTTP 405 on GET).
   - ✅ Input validation for missing or invalid email payloads (HTTP 400).
   - ✅ User enumeration protection for unregistered email addresses (HTTP 200 generic success).
   - ✅ Rate limiter enforcement: max 3 requests per email (HTTP 429).
   - ✅ Rate limiter enforcement: max 5 requests per IP address (HTTP 429).

3. **Static Analysis & Type Checking:**
   - ✅ `npx tsc --noEmit` executed: **0 errors across the entire codebase**.

---

## 10. MISSING IMPLEMENTATION & CONFIGURATION GAPS

| Subsystem | Existing Implementation | Missing Element | Action Required |
| :--- | :--- | :--- | :--- |
| **Frontend Code** | 100% Complete | None | None |
| **Backend Code** | 100% Complete | None | None |
| **Email Templates** | 100% Complete | None | None |
| **SMTP Delivery** | Configured on Vercel | None | None |
| **Vercel Credentials** | Missing service account | `FIREBASE_SERVICE_ACCOUNT` | **Add to Vercel Project Settings** |

---

## 11. EXACT MANUAL CONFIGURATION INSTRUCTIONS

To complete the setup and activate custom-domain password reset emails immediately, perform the following one-time operational step:

### Step 1: Obtain Firebase Service Account Key
1. Open your browser and navigate directly to:  
   👉 [Firebase Console > Project Settings > Service accounts](https://console.firebase.google.com/project/spiral-restaurant-saas-v1/settings/serviceaccounts/adminsdk)
2. Ensure project **`spiral-restaurant-saas-v1`** is selected.
3. Click the blue button labeled **"Generate new private key"**.
4. A confirmation dialog will appear. Click **"Generate key"**.
5. A JSON file will download to your computer (e.g., `spiral-restaurant-saas-v1-firebase-adminsdk-....json`).

### Step 2: Add Variable to Vercel
1. Open the downloaded `.json` file in a text editor (Notepad, VS Code) and copy its entire text content.
2. Navigate to your Vercel Dashboard:  
   👉 [Vercel Dashboard > spiraldine > Settings > Environment Variables](https://vercel.com)
3. Add a new variable:
   - **Key:** `FIREBASE_SERVICE_ACCOUNT`
   - **Value:** Paste the full JSON text copied from the file
   - **Environments:** Check **Production** and **Preview**
4. Click **Save**.

### Step 3: Trigger a Redeployment
In Vercel, go to the **Deployments** tab, click the three dots (`...`) on your latest deployment, and select **Redeploy** (or run `npx vercel deploy --prebuilt --prod` from your terminal).

---

## 12. FINAL READINESS DECISION

### **READY FOR CONFIGURATION**

**Justification:**  
All code, services, routes, layouts, security validations, and automated test suites are in place and passing with 100% accuracy. The system requires no architectural redesign and no source code changes. Adding the `FIREBASE_SERVICE_ACCOUNT` environment variable to Vercel immediately enables genuine custom-domain password reset link generation and GoDaddy SMTP delivery.
