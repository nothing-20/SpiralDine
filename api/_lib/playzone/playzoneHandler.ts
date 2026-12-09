import crypto from 'node:crypto';
import type { VercelRequest, VercelResponse } from '@vercel/node';
import { adminDb, FirebaseAdminInitError } from '../firebaseAdmin.js';
import {
  AuthError,
  handleAuthError,
  requireAuthenticatedUser,
  verifyRequestAuth,
  type AuthDependencies,
} from '../authMiddleware.js';
import { enforceRateLimit } from '../rateLimiter.js';
import { isValidDocId, validateDocIdOrSend400 } from '../docIdValidator.js';
import { sendInternalErrorResponse } from '../errorResponse.js';
import { FOOD_QUIZ_BANK, getTodayUtcDateKey } from '../../../src/shared/domain/playzone/quizBank.js';
import { handleTableChallengeAction, TABLE_CHALLENGE_ACTIONS } from './tableChallengeHandler.js';
import { CUSTOMER_EXTRAS_ACTIONS, handleCustomerExtrasAction } from './customerExtrasHandler.js';

export type PlayZoneGameId =
  | 'tic-tac-toe'
  | 'food-memory'
  | 'food-quiz'
  | 'food-2048'
  | 'table-challenge'
  | 'food-word-search'
  | 'guess-the-dish';

export type BadgeId = 'first-win' | 'quick-thinker' | 'daily-star';

const ALLOWED_GAMES = new Set<PlayZoneGameId>([
  'tic-tac-toe',
  'food-memory',
  'food-quiz',
  'food-2048',
  'table-challenge',
  'food-word-search',
  'guess-the-dish',
]);

const MAX_GAME_SCORE: Record<PlayZoneGameId, number> = {
  'tic-tac-toe': 10_000,
  'food-memory': 5_000,
  'food-quiz': 500,
  'food-2048': 100_000,
  'table-challenge': 500,
  'food-word-search': 5_000,
  'guess-the-dish': 500,
};

const MIN_DURATION_MS: Record<PlayZoneGameId, number> = {
  'tic-tac-toe': 1_000,
  'food-memory': 2_500,
  'food-quiz': 2_000,
  'food-2048': 2_000,
  'table-challenge': 1_500,
  'food-word-search': 2_000,
  'guess-the-dish': 2_000,
};

export const DAILY_SPIRAL_POINTS_CAP = 150;

function getSigningSecret(): string {
  const raw =
    process.env.PLAYZONE_SIGNING_SECRET ||
    process.env.FIREBASE_SERVICE_ACCOUNT ||
    process.env.RAZORPAY_KEY_SECRET ||
    'spiraldine-playzone-hmac-dev-key';
  return crypto.createHash('sha256').update(raw).digest('hex');
}

interface SessionTokenPayload {
  sid: string;
  uid: string;
  tenantId: string;
  gameId: PlayZoneGameId;
  startedAtMs: number;
}

function signSessionToken(payload: SessionTokenPayload): string {
  const body = Buffer.from(JSON.stringify(payload), 'utf8').toString('base64url');
  const sig = crypto.createHmac('sha256', getSigningSecret()).update(body).digest('base64url');
  return `${body}.${sig}`;
}

function verifySessionToken(token: string): SessionTokenPayload | null {
  if (!token || typeof token !== 'string' || !token.includes('.')) return null;
  const parts = token.split('.');
  if (parts.length !== 2) return null;
  const [body, sig] = parts;
  const expectedSig = crypto.createHmac('sha256', getSigningSecret()).update(body).digest('base64url');
  if (sig.length !== expectedSig.length) return null;
  if (!crypto.timingSafeEqual(Buffer.from(sig), Buffer.from(expectedSig))) return null;
  try {
    const parsed = JSON.parse(Buffer.from(body, 'base64url').toString('utf8')) as SessionTokenPayload;
    if (
      !parsed ||
      !isValidDocId(parsed.sid) ||
      !parsed.uid ||
      !ALLOWED_GAMES.has(parsed.gameId) ||
      !Number.isFinite(parsed.startedAtMs)
    ) {
      return null;
    }
    return parsed;
  } catch {
    return null;
  }
}

function parseJsonBody(req: VercelRequest): Record<string, any> {
  if (!req.body) return {};
  if (typeof req.body === 'string') {
    try {
      return JSON.parse(req.body) as Record<string, any>;
    } catch {
      return {};
    }
  }
  return typeof req.body === 'object' ? (req.body as Record<string, any>) : {};
}

function resolveSafePlayerLabel(uid: string, rawName?: string | null, isAnonymous?: boolean): string {
  const cleaned = typeof rawName === 'string' ? rawName.trim().slice(0, 24) : '';
  if (cleaned && !cleaned.includes('@') && !/\d{6,}/.test(cleaned)) {
    return cleaned;
  }
  if (isAnonymous) {
    return `Table Guest #${uid.slice(-4).toUpperCase()}`;
  }
  return `Diner #${uid.slice(-4).toUpperCase()}`;
}

function computeServerGradeForQuiz(rawAnswers: unknown): { correctCount: number; totalCount: number } | null {
  if (!Array.isArray(rawAnswers) || rawAnswers.length === 0 || rawAnswers.length > 10) {
    return null;
  }
  const byId = new Map(FOOD_QUIZ_BANK.map((q) => [q.id, q]));
  let correctCount = 0;
  let validCount = 0;

  for (const item of rawAnswers) {
    if (!item || typeof item !== 'object') continue;
    const qId = String((item as Record<string, unknown>).questionId || '');
    const selectedIndex = Number((item as Record<string, unknown>).selectedIndex);
    const q = byId.get(qId);
    if (!q || !Number.isInteger(selectedIndex)) continue;
    validCount += 1;
    if (selectedIndex === q.correctIndex) correctCount += 1;
  }

  return validCount > 0 ? { correctCount, totalCount: validCount } : null;
}

export default async function handlePlayZone(
  req: VercelRequest,
  res: VercelResponse,
  deps?: { db?: any; authDeps?: AuthDependencies }
) {
  res.setHeader('Cache-Control', 'no-store');
  res.setHeader('X-Content-Type-Options', 'nosniff');

  if (req.method === 'OPTIONS') {
    res.setHeader('Access-Control-Allow-Methods', 'GET, POST, OPTIONS');
    res.setHeader('Access-Control-Allow-Headers', 'Content-Type, Authorization');
    return res.status(200).end();
  }

  const firestore = deps?.db || adminDb;
  const action = typeof req.query.action === 'string' ? req.query.action.trim().toLowerCase() : '';

  try {
    if (TABLE_CHALLENGE_ACTIONS.has(action)) {
      const body = req.method === 'POST' ? parseJsonBody(req) : {};
      return await handleTableChallengeAction(req, res, firestore, action, body);
    }

    if (CUSTOMER_EXTRAS_ACTIONS.has(action)) {
      const body = req.method === 'POST' ? parseJsonBody(req) : {};
      return await handleCustomerExtrasAction(req, res, firestore, action, body, deps?.authDeps);
    }

    // 1. GET profile
    if (req.method === 'GET' && action === 'profile') {
      if (!enforceRateLimit(req, res, { keyPrefix: 'playzone_profile', maxRequests: 60, windowMs: 60_000 })) {
        return;
      }

      let authCtx: Awaited<ReturnType<typeof verifyRequestAuth>> | null = null;
      if (req.headers.authorization) {
        try {
          authCtx = await verifyRequestAuth(req, { allowAnonymous: true }, deps?.authDeps);
        } catch {
          authCtx = null;
        }
      }

      const today = getTodayUtcDateKey();
      if (!authCtx) {
        return res.status(200).json({
          authenticated: false,
          dailyCap: DAILY_SPIRAL_POINTS_CAP,
          todayDate: today,
        });
      }

      const profSnap = await firestore.collection('playProfiles').doc(authCtx.uid).get();
      const raw = profSnap.exists ? profSnap.data() || {} : {};
      const isSameDay = raw.dailyDate === today;

      return res.status(200).json({
        authenticated: true,
        dailyCap: DAILY_SPIRAL_POINTS_CAP,
        todayDate: today,
        profile: {
          spiralPoints: Number(raw.spiralPoints) || 0,
          dailyPointsEarned: isSameDay ? Number(raw.dailyPointsEarned) || 0 : 0,
          dailyDate: today,
          completedDailyChallenge: isSameDay ? Boolean(raw.completedDailyChallenge) : false,
          gamesPlayed: Number(raw.gamesPlayed) || 0,
          wins: Number(raw.wins) || 0,
          badges: Array.isArray(raw.badges) ? raw.badges : [],
          bestScores: raw.bestScores && typeof raw.bestScores === 'object' ? raw.bestScores : {},
          recentHistory: Array.isArray(raw.recentHistory) ? raw.recentHistory.slice(0, 15) : [],
        },
      });
    }

    // 2. GET leaderboard (tenant-scoped)
    if (req.method === 'GET' && action === 'leaderboard') {
      if (!enforceRateLimit(req, res, { keyPrefix: 'playzone_leaderboard', maxRequests: 60, windowMs: 60_000 })) {
        return;
      }

      const tenantId = validateDocIdOrSend400(res, req.query.tenant, 'tenant');
      if (!tenantId) return;

      let currentUid = '';
      if (req.headers.authorization) {
        try {
          const authCtx = await verifyRequestAuth(req, { allowAnonymous: true }, deps?.authDeps);
          currentUid = authCtx.uid;
        } catch {
          currentUid = '';
        }
      }

      const snap = await firestore
        .collection('restaurants')
        .doc(tenantId)
        .collection('playLeaderboard')
        .orderBy('spiralPoints', 'desc')
        .limit(20)
        .get();

      const entries = snap.docs.map((d: any, idx: number) => {
        const data = d.data() || {};
        return {
          rank: idx + 1,
          uid: d.id,
          displayName: String(data.displayName || `Diner #${d.id.slice(-4).toUpperCase()}`),
          spiralPoints: Number(data.spiralPoints) || 0,
          wins: Number(data.wins) || 0,
          gamesPlayed: Number(data.gamesPlayed) || 0,
          isCurrentUser: Boolean(currentUid && d.id === currentUid),
        };
      });

      return res.status(200).json({
        tenantId,
        entries,
      });
    }

    // 3. POST start-session
    if (req.method === 'POST' && action === 'start-session') {
      if (!enforceRateLimit(req, res, { keyPrefix: 'playzone_start', maxRequests: 40, windowMs: 60_000 })) {
        return;
      }

      const authUser = await requireAuthenticatedUser(req, { allowAnonymous: true }, deps?.authDeps);
      const body = parseJsonBody(req);
      const gameId = String(body.gameId || '').trim() as PlayZoneGameId;
      if (!ALLOWED_GAMES.has(gameId)) {
        return res.status(400).json({ error: 'Invalid gameId.', code: 'INVALID_GAME_ID' });
      }

      const rawTenant = typeof body.tenantId === 'string' ? body.tenantId.trim() : '';
      const tenantId = rawTenant && isValidDocId(rawTenant) ? rawTenant : '';

      const sid = `PZS-${Date.now().toString(36).toUpperCase()}-${crypto.randomBytes(4).toString('hex').toUpperCase()}`;
      const startedAtMs = Date.now();
      const sessionPayload: SessionTokenPayload = {
        sid,
        uid: authUser.uid,
        tenantId,
        gameId,
        startedAtMs,
      };

      await firestore.collection('playSessions').doc(sid).set({
        sid,
        uid: authUser.uid,
        tenantId,
        gameId,
        startedAtMs,
        used: false,
        createdAt: new Date(startedAtMs).toISOString(),
      });

      return res.status(200).json({
        sessionId: sid,
        sessionToken: signSessionToken(sessionPayload),
        startedAtMs,
      });
    }

    // 4. POST submit-score
    if (req.method === 'POST' && action === 'submit-score') {
      if (!enforceRateLimit(req, res, { keyPrefix: 'playzone_submit', maxRequests: 30, windowMs: 60_000 })) {
        return;
      }

      const authUser = await requireAuthenticatedUser(req, { allowAnonymous: true }, deps?.authDeps);
      const body = parseJsonBody(req);

      const gameId = String(body.gameId || '').trim() as PlayZoneGameId;
      if (!ALLOWED_GAMES.has(gameId)) {
        return res.status(400).json({ error: 'Invalid gameId.', code: 'INVALID_GAME_ID' });
      }

      const roundId = validateDocIdOrSend400(res, body.roundId, 'roundId');
      if (!roundId) return;

      const rawTenant = typeof body.tenantId === 'string' ? body.tenantId.trim() : '';
      const tenantId = rawTenant && isValidDocId(rawTenant) ? rawTenant : '';

      const sessionToken = typeof body.sessionToken === 'string' ? body.sessionToken.trim() : '';
      const verifiedSession = sessionToken ? verifySessionToken(sessionToken) : null;

      if (verifiedSession) {
        if (verifiedSession.uid !== authUser.uid || verifiedSession.gameId !== gameId) {
          return res.status(403).json({ error: 'Game session mismatch.', code: 'SESSION_MISMATCH' });
        }
        const elapsedMs = Date.now() - verifiedSession.startedAtMs;
        if (elapsedMs < MIN_DURATION_MS[gameId]) {
          return res.status(400).json({
            error: 'Game round finished too quickly to validate.',
            code: 'DURATION_TOO_SHORT',
          });
        }
      }

      let serverGameScore = Math.max(0, Math.min(MAX_GAME_SCORE[gameId], Math.round(Number(body.gameScore) || 0)));
      let isWin = Boolean(body.isWin);
      const isQuickTimed = Boolean(body.isQuickTimed);
      const isDailyChallenge = Boolean(body.isDailyChallenge);
      const reason = typeof body.reason === 'string' ? body.reason.trim().slice(0, 80) : `Played ${gameId}`;

      // Server-authoritative Quiz grading when answers array is submitted
      if (gameId === 'food-quiz' && Array.isArray(body.quizAnswers)) {
        const graded = computeServerGradeForQuiz(body.quizAnswers);
        if (graded) {
          serverGameScore = graded.correctCount * 100;
          isWin = graded.correctCount >= Math.ceil(graded.totalCount * 0.6);
        }
      }

      let desiredBasePoints = 0;
      if (gameId === 'tic-tac-toe') {
        desiredBasePoints = isWin ? 10 : 0;
      } else if (gameId === 'food-2048') {
        desiredBasePoints = serverGameScore >= 120 ? (isWin ? 15 : 10) : 0;
      } else {
        desiredBasePoints = 10;
      }

      const today = getTodayUtcDateKey();
      const nowIso = new Date().toISOString();
      const profileRef = firestore.collection('playProfiles').doc(authUser.uid);
      const ledgerRef = profileRef.collection('pointsLedger').doc(roundId);
      const sessionRef = verifiedSession ? firestore.collection('playSessions').doc(verifiedSession.sid) : null;
      const leaderboardRef = tenantId
        ? firestore.collection('restaurants').doc(tenantId).collection('playLeaderboard').doc(authUser.uid)
        : null;

      const userSnapPromise = firestore.collection('users').doc(authUser.uid).get().catch(() => null);
      const custSnapPromise = firestore.collection('customers').doc(authUser.uid).get().catch(() => null);
      const [userSnap, custSnap] = await Promise.all([userSnapPromise, custSnapPromise]);

      const rawDisplayName =
        (typeof body.playerName === 'string' && body.playerName.trim()) ||
        (custSnap?.exists ? custSnap.data()?.displayName || custSnap.data()?.fullName : '') ||
        (userSnap?.exists ? userSnap.data()?.displayName || userSnap.data()?.fullName : '') ||
        '';
      const safePlayerLabel = resolveSafePlayerLabel(authUser.uid, rawDisplayName, authUser.isAnonymous);

      const txResult = await firestore.runTransaction(async (tx: any) => {
        const [profSnap, existingLedgerSnap, sessionSnap, lbSnap] = await Promise.all([
          tx.get(profileRef),
          tx.get(ledgerRef),
          sessionRef ? tx.get(sessionRef) : Promise.resolve(null),
          leaderboardRef ? tx.get(leaderboardRef) : Promise.resolve(null),
        ]);

        const prev = profSnap.exists ? profSnap.data() || {} : {};
        const isSameDay = prev.dailyDate === today;
        const currentDailyEarned = isSameDay ? Number(prev.dailyPointsEarned) || 0 : 0;
        const prevDailyDone = isSameDay ? Boolean(prev.completedDailyChallenge) : false;

        // Idempotent duplicate check
        if (existingLedgerSnap.exists || (sessionSnap?.exists && sessionSnap.data()?.used === true)) {
          return {
            alreadyRecorded: true,
            pointsAwarded: 0,
            beatPersonalBest: false,
            newlyUnlockedBadges: [] as BadgeId[],
            capReached: false,
            profile: {
              spiralPoints: Number(prev.spiralPoints) || 0,
              dailyPointsEarned: currentDailyEarned,
              dailyDate: today,
              completedDailyChallenge: prevDailyDone,
              gamesPlayed: Number(prev.gamesPlayed) || 0,
              wins: Number(prev.wins) || 0,
              badges: Array.isArray(prev.badges) ? prev.badges : [],
              bestScores: prev.bestScores && typeof prev.bestScores === 'object' ? prev.bestScores : {},
              recentHistory: Array.isArray(prev.recentHistory) ? prev.recentHistory.slice(0, 15) : [],
            },
          };
        }

        const prevBestScores = prev.bestScores && typeof prev.bestScores === 'object' ? { ...prev.bestScores } : {};
        const prevBest = Number(prevBestScores[gameId]) || 0;
        const beatPersonalBest = serverGameScore > 0 && serverGameScore > prevBest;

        let desiredTotal = desiredBasePoints;
        if (beatPersonalBest && prevBest > 0) {
          desiredTotal += 5;
        }
        let completedDailyNow = false;
        if (isDailyChallenge && !prevDailyDone) {
          desiredTotal += 15;
          completedDailyNow = true;
        }

        const remainingCap = Math.max(0, DAILY_SPIRAL_POINTS_CAP - currentDailyEarned);
        const pointsAwarded = Math.min(desiredTotal, remainingCap);
        const capReached = desiredTotal > 0 && pointsAwarded === 0;

        const badgeSet = new Set<BadgeId>(Array.isArray(prev.badges) ? prev.badges : []);
        const newlyUnlockedBadges: BadgeId[] = [];
        const unlock = (id: BadgeId) => {
          if (!badgeSet.has(id)) {
            badgeSet.add(id);
            newlyUnlockedBadges.push(id);
          }
        };

        if (isWin) unlock('first-win');
        if (isQuickTimed || beatPersonalBest) unlock('quick-thinker');
        if (completedDailyNow || prevDailyDone) unlock('daily-star');

        const nextSpiralPoints = (Number(prev.spiralPoints) || 0) + pointsAwarded;
        const nextDailyEarned = currentDailyEarned + pointsAwarded;
        const nextGamesPlayed = (Number(prev.gamesPlayed) || 0) + 1;
        const nextWins = (Number(prev.wins) || 0) + (isWin ? 1 : 0);
        const nextBestScores = {
          ...prevBestScores,
          [gameId]: Math.max(prevBest, serverGameScore),
        };
        const prevHistory = Array.isArray(prev.recentHistory) ? prev.recentHistory : [];
        const nextHistory =
          pointsAwarded > 0
            ? [
                {
                  id: roundId,
                  gameId,
                  label: reason,
                  points: pointsAwarded,
                  timestamp: nowIso,
                },
                ...prevHistory,
              ].slice(0, 15)
            : prevHistory.slice(0, 15);

        const nextProfile = {
          uid: authUser.uid,
          spiralPoints: nextSpiralPoints,
          dailyPointsEarned: nextDailyEarned,
          dailyDate: today,
          completedDailyChallenge: prevDailyDone || completedDailyNow,
          gamesPlayed: nextGamesPlayed,
          wins: nextWins,
          badges: Array.from(badgeSet),
          bestScores: nextBestScores,
          recentHistory: nextHistory,
          updatedAt: nowIso,
        };

        tx.set(profileRef, nextProfile, { merge: true });
        tx.set(ledgerRef, {
          roundId,
          uid: authUser.uid,
          tenantId,
          gameId,
          gameScore: serverGameScore,
          pointsAwarded,
          beatPersonalBest,
          isDailyChallenge: completedDailyNow,
          reason,
          createdAt: nowIso,
        });

        if (sessionRef && sessionSnap?.exists) {
          tx.update(sessionRef, {
            used: true,
            completedAt: nowIso,
          });
        }

        if (leaderboardRef) {
          const prevLb = lbSnap?.exists ? lbSnap.data() || {} : {};
          tx.set(
            leaderboardRef,
            {
              uid: authUser.uid,
              displayName: safePlayerLabel,
              spiralPoints: Math.max(Number(prevLb.spiralPoints) || 0, nextSpiralPoints),
              wins: nextWins,
              gamesPlayed: nextGamesPlayed,
              bestScores: nextBestScores,
              updatedAt: nowIso,
            },
            { merge: true }
          );
        }

        return {
          alreadyRecorded: false,
          pointsAwarded,
          beatPersonalBest,
          newlyUnlockedBadges,
          capReached,
          profile: nextProfile,
        };
      });

      return res.status(200).json({
        success: true,
        dailyCap: DAILY_SPIRAL_POINTS_CAP,
        ...txResult,
      });
    }

    return res.status(400).json({
      error: 'Unsupported Play Zone route or method.',
      code: 'INVALID_PLAYZONE_ACTION',
    });
  } catch (err: unknown) {
    if (err instanceof AuthError || err instanceof FirebaseAdminInitError) {
      return handleAuthError(res, err);
    }
    return sendInternalErrorResponse(res, 'API /playzone', err);
  }
}
