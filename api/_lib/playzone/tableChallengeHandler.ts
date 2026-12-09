import crypto from 'node:crypto';
import type { VercelRequest, VercelResponse } from '@vercel/node';
import { enforceRateLimit } from '../rateLimiter.js';
import { isValidDocId } from '../docIdValidator.js';
import { FOOD_QUIZ_BANK } from '../../../src/shared/domain/playzone/quizBank.js';

interface RoomPlayerRecord {
  playerId: string;
  name: string;
  score: number;
  answeredCount: number;
  answers: Record<string, { selectedIndex: number; isCorrect: boolean; pointsAdded: number }>;
  isHost: boolean;
  joinedAt: string;
}

interface SeatTokenPayload {
  roomCode: string;
  tenantId: string;
  playerId: string;
  isHost: boolean;
}

const ROOM_CODE_CHARS = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
const ROOM_TTL_MS = 3 * 60 * 60 * 1000;

function getRoomSigningKey(): string {
  const raw =
    process.env.PLAYZONE_SIGNING_SECRET ||
    process.env.FIREBASE_SERVICE_ACCOUNT ||
    process.env.RAZORPAY_KEY_SECRET ||
    'spiraldine-playzone-hmac-dev-key';
  return crypto.createHash('sha256').update(`room:${raw}`).digest('hex');
}

function signSeatToken(payload: SeatTokenPayload): string {
  const body = Buffer.from(JSON.stringify(payload), 'utf8').toString('base64url');
  const sig = crypto.createHmac('sha256', getRoomSigningKey()).update(body).digest('base64url');
  return `${body}.${sig}`;
}

function verifySeatToken(token: string): SeatTokenPayload | null {
  if (!token || typeof token !== 'string' || !token.includes('.')) return null;
  const parts = token.split('.');
  if (parts.length !== 2) return null;
  const [body, sig] = parts;
  const expected = crypto.createHmac('sha256', getRoomSigningKey()).update(body).digest('base64url');
  if (sig.length !== expected.length) return null;
  if (!crypto.timingSafeEqual(Buffer.from(sig), Buffer.from(expected))) return null;
  try {
    const parsed = JSON.parse(Buffer.from(body, 'base64url').toString('utf8')) as SeatTokenPayload;
    if (!parsed?.roomCode || !parsed?.playerId) return null;
    return parsed;
  } catch {
    return null;
  }
}

function generateRoomCode(): string {
  let code = '';
  const bytes = crypto.randomBytes(4);
  for (let i = 0; i < 4; i++) {
    code += ROOM_CODE_CHARS[bytes[i] % ROOM_CODE_CHARS.length];
  }
  return code;
}

function sanitizePlayerName(raw: unknown, fallback: string): string {
  const clean = typeof raw === 'string' ? raw.trim().replace(/[<>]/g, '').slice(0, 20) : '';
  return clean || fallback;
}

function resolveRoomRef(firestore: any, tenantId: string, roomCode: string) {
  if (tenantId && isValidDocId(tenantId)) {
    return firestore.collection('restaurants').doc(tenantId).collection('tableChallenges').doc(roomCode);
  }
  return firestore.collection('playRooms').doc(roomCode);
}

function pickQuizIds(count = 5): string[] {
  const copy = [...FOOD_QUIZ_BANK];
  for (let i = copy.length - 1; i > 0; i--) {
    const j = Math.floor(Math.random() * (i + 1));
    [copy[i], copy[j]] = [copy[j], copy[i]];
  }
  return copy.slice(0, count).map((q) => q.id);
}

function formatPublicRoomState(roomData: Record<string, any>) {
  const byId = new Map(FOOD_QUIZ_BANK.map((q) => [q.id, q]));
  const questionIds: string[] = Array.isArray(roomData.questionIds) ? roomData.questionIds : [];
  const questions = questionIds
    .map((id) => byId.get(id))
    .filter(Boolean)
    .map((q) => ({
      id: q!.id,
      category: q!.category,
      question: q!.question,
      options: q!.options,
    }));

  const playersMap = (roomData.players && typeof roomData.players === 'object' ? roomData.players : {}) as Record<
    string,
    RoomPlayerRecord
  >;
  const players = Object.values(playersMap)
    .map((p) => ({
      playerId: p.playerId,
      name: p.name,
      score: Number(p.score) || 0,
      answeredCount: Number(p.answeredCount) || 0,
      isHost: Boolean(p.isHost),
    }))
    .sort((a, b) => b.score - a.score || b.answeredCount - a.answeredCount);

  return {
    roomCode: String(roomData.roomCode || ''),
    tenantId: String(roomData.tenantId || ''),
    tableNumber: String(roomData.tableNumber || ''),
    status: String(roomData.status || 'lobby') as 'lobby' | 'active' | 'finished',
    matchNumber: Number(roomData.matchNumber) || 1,
    questionCount: questions.length || 5,
    questions,
    players,
    startedAt: roomData.startedAt || null,
    updatedAt: roomData.updatedAt || null,
  };
}

export const TABLE_CHALLENGE_ACTIONS = new Set([
  'create-room',
  'join-room',
  'room-state',
  'start-room',
  'submit-room-answer',
]);

export async function handleTableChallengeAction(
  req: VercelRequest,
  res: VercelResponse,
  firestore: any,
  action: string,
  body: Record<string, any>
) {
  // 1. Create Live Table Room
  if (req.method === 'POST' && action === 'create-room') {
    if (!enforceRateLimit(req, res, { keyPrefix: 'pz_room_create', maxRequests: 20, windowMs: 60_000 })) {
      return;
    }

    const rawTenant = typeof body.tenantId === 'string' ? body.tenantId.trim() : '';
    const tenantId = rawTenant && isValidDocId(rawTenant) ? rawTenant : '';
    const tableNumber = typeof body.tableNumber === 'string' ? body.tableNumber.trim().slice(0, 16) : '';
    const hostName = sanitizePlayerName(body.playerName, 'Host Diner');
    const playerId = `PLR-${Date.now().toString(36).toUpperCase()}-${crypto.randomBytes(2).toString('hex').toUpperCase()}`;

    let roomCode = '';
    let createdDoc: Record<string, any> | null = null;
    const nowIso = new Date().toISOString();

    for (let attempt = 0; attempt < 4; attempt++) {
      const candidate = generateRoomCode();
      const ref = resolveRoomRef(firestore, tenantId, candidate);
      const snap = await ref.get();
      if (!snap.exists || (snap.data()?.expiresAtMs && Date.now() > Number(snap.data()?.expiresAtMs))) {
        roomCode = candidate;
        createdDoc = {
          roomCode,
          tenantId,
          tableNumber,
          status: 'lobby',
          matchNumber: 1,
          questionIds: [],
          players: {
            [playerId]: {
              playerId,
              name: hostName,
              score: 0,
              answeredCount: 0,
              answers: {},
              isHost: true,
              joinedAt: nowIso,
            },
          },
          createdAt: nowIso,
          updatedAt: nowIso,
          expiresAtMs: Date.now() + ROOM_TTL_MS,
        };
        await ref.set(createdDoc);
        break;
      }
    }

    if (!roomCode || !createdDoc) {
      return res.status(503).json({ error: 'Unable to allocate room code. Please retry.' });
    }

    const seatToken = signSeatToken({ roomCode, tenantId, playerId, isHost: true });
    return res.status(200).json({
      room: formatPublicRoomState(createdDoc),
      playerId,
      seatToken,
    });
  }

  // 2. Join Existing Table Room
  if (req.method === 'POST' && action === 'join-room') {
    if (!enforceRateLimit(req, res, { keyPrefix: 'pz_room_join', maxRequests: 30, windowMs: 60_000 })) {
      return;
    }

    const rawTenant = typeof body.tenantId === 'string' ? body.tenantId.trim() : '';
    const tenantId = rawTenant && isValidDocId(rawTenant) ? rawTenant : '';
    const roomCode = String(body.roomCode || '')
      .trim()
      .toUpperCase()
      .replace(/[^A-Z0-9]/g, '');
    if (roomCode.length < 4 || roomCode.length > 8) {
      return res.status(400).json({ error: 'Enter a valid 4-character Room Code.' });
    }

    const ref = resolveRoomRef(firestore, tenantId, roomCode);
    const playerId = `PLR-${Date.now().toString(36).toUpperCase()}-${crypto.randomBytes(2).toString('hex').toUpperCase()}`;
    const playerName = sanitizePlayerName(body.playerName, 'Table Guest');
    const nowIso = new Date().toISOString();

    const result = await firestore.runTransaction(async (tx: any) => {
      const snap = await tx.get(ref);
      if (!snap.exists) {
        return { error: 'Room not found. Check the 4-character code with your table.', status: 404 };
      }
      const data = snap.data() || {};
      if (data.expiresAtMs && Date.now() > Number(data.expiresAtMs)) {
        return { error: 'This table room expired. Create a new room!', status: 410 };
      }
      const players = { ...(data.players || {}) };
      if (Object.keys(players).length >= 8) {
        return { error: 'Room is full (max 8 players per table).', status: 400 };
      }

      players[playerId] = {
        playerId,
        name: playerName,
        score: 0,
        answeredCount: 0,
        answers: {},
        isHost: false,
        joinedAt: nowIso,
      };
      const nextData = { ...data, players, updatedAt: nowIso };
      tx.update(ref, { players, updatedAt: nowIso });
      return { data: nextData };
    });

    if ('error' in result) {
      return res.status(result.status).json({ error: result.error });
    }

    const seatToken = signSeatToken({ roomCode, tenantId, playerId, isHost: false });
    return res.status(200).json({
      room: formatPublicRoomState(result.data),
      playerId,
      seatToken,
    });
  }

  // 3. Get Live Room State (Polling)
  if (req.method === 'GET' && action === 'room-state') {
    if (!enforceRateLimit(req, res, { keyPrefix: 'pz_room_state', maxRequests: 120, windowMs: 60_000 })) {
      return;
    }

    const rawTenant = typeof req.query.tenant === 'string' ? req.query.tenant.trim() : '';
    const tenantId = rawTenant && isValidDocId(rawTenant) ? rawTenant : '';
    const roomCode = String(req.query.room || '')
      .trim()
      .toUpperCase()
      .replace(/[^A-Z0-9]/g, '');
    if (roomCode.length < 4 || roomCode.length > 8) {
      return res.status(400).json({ error: 'Invalid room code.' });
    }

    const snap = await resolveRoomRef(firestore, tenantId, roomCode).get();
    if (!snap.exists) {
      return res.status(404).json({ error: 'Room not found.' });
    }
    return res.status(200).json({ room: formatPublicRoomState(snap.data() || {}) });
  }

  // 4. Host Starts or Rematches Live Room
  if (req.method === 'POST' && action === 'start-room') {
    if (!enforceRateLimit(req, res, { keyPrefix: 'pz_room_start', maxRequests: 25, windowMs: 60_000 })) {
      return;
    }

    const seat = verifySeatToken(String(body.seatToken || ''));
    if (!seat || !seat.isHost) {
      return res.status(403).json({ error: 'Only the table host can start or restart the match.' });
    }

    const ref = resolveRoomRef(firestore, seat.tenantId, seat.roomCode);
    const questionIds = pickQuizIds(5);
    const nowIso = new Date().toISOString();

    const result = await firestore.runTransaction(async (tx: any) => {
      const snap = await tx.get(ref);
      if (!snap.exists) {
        return { error: 'Room not found.', status: 404 };
      }
      const data = snap.data() || {};
      const oldPlayers = (data.players || {}) as Record<string, RoomPlayerRecord>;
      const resetPlayers: Record<string, RoomPlayerRecord> = {};
      for (const [pid, pl] of Object.entries(oldPlayers)) {
        resetPlayers[pid] = {
          ...pl,
          score: 0,
          answeredCount: 0,
          answers: {},
        };
      }

      const nextMatchNumber = Number(data.matchNumber || 0) + (data.status === 'finished' ? 1 : 0);
      const nextData = {
        ...data,
        status: 'active',
        matchNumber: nextMatchNumber || 1,
        questionIds,
        players: resetPlayers,
        startedAt: nowIso,
        updatedAt: nowIso,
      };
      tx.update(ref, {
        status: 'active',
        matchNumber: nextData.matchNumber,
        questionIds,
        players: resetPlayers,
        startedAt: nowIso,
        updatedAt: nowIso,
      });
      return { data: nextData };
    });

    if ('error' in result) {
      return res.status(result.status).json({ error: result.error });
    }
    return res.status(200).json({ room: formatPublicRoomState(result.data) });
  }

  // 5. Submit Answer inside Live Room (Server-graded, per-player seat authenticated)
  if (req.method === 'POST' && action === 'submit-room-answer') {
    if (!enforceRateLimit(req, res, { keyPrefix: 'pz_room_ans', maxRequests: 60, windowMs: 60_000 })) {
      return;
    }

    const seat = verifySeatToken(String(body.seatToken || ''));
    if (!seat) {
      return res.status(403).json({ error: 'Invalid player seat token.' });
    }

    const questionIndex = Number(body.questionIndex);
    const selectedIndex = Number(body.selectedIndex);
    const elapsedMs = Math.max(0, Math.min(30_000, Number(body.elapsedMs) || 8_000));
    if (!Number.isInteger(questionIndex) || questionIndex < 0 || questionIndex > 9) {
      return res.status(400).json({ error: 'Invalid question index.' });
    }
    if (!Number.isInteger(selectedIndex) || selectedIndex < 0 || selectedIndex > 5) {
      return res.status(400).json({ error: 'Invalid option index.' });
    }

    const ref = resolveRoomRef(firestore, seat.tenantId, seat.roomCode);
    const byId = new Map(FOOD_QUIZ_BANK.map((q) => [q.id, q]));
    const nowIso = new Date().toISOString();

    const result = await firestore.runTransaction(async (tx: any) => {
      const snap = await tx.get(ref);
      if (!snap.exists) {
        return { error: 'Room not found.', status: 404 };
      }
      const data = snap.data() || {};
      if (data.status !== 'active') {
        return { error: 'Match is not active right now.', status: 400 };
      }
      const questionIds: string[] = Array.isArray(data.questionIds) ? data.questionIds : [];
      const qId = questionIds[questionIndex];
      const question = qId ? byId.get(qId) : undefined;
      if (!question) {
        return { error: 'Question not found in match.', status: 400 };
      }

      const players = { ...(data.players || {}) } as Record<string, RoomPlayerRecord>;
      const player = players[seat.playerId];
      if (!player) {
        return { error: 'Player seat not registered in room.', status: 403 };
      }

      const qKey = String(questionIndex);
      const existingAns = player.answers?.[qKey];
      if (existingAns) {
        return {
          isCorrect: existingAns.isCorrect,
          correctIndex: question.correctIndex,
          fact: question.fact,
          pointsAdded: 0,
          data,
        };
      }

      const isCorrect = selectedIndex === question.correctIndex;
      const speedBonus = isCorrect ? Math.max(0, Math.round((15_000 - elapsedMs) / 300)) : 0;
      const pointsAdded = isCorrect ? 100 + speedBonus : 0;

      players[seat.playerId] = {
        ...player,
        score: (Number(player.score) || 0) + pointsAdded,
        answeredCount: (Number(player.answeredCount) || 0) + 1,
        answers: {
          ...(player.answers || {}),
          [qKey]: { selectedIndex, isCorrect, pointsAdded },
        },
      };

      const totalQ = questionIds.length;
      const allFinished =
        totalQ > 0 && Object.values(players).every((p) => (Number(p.answeredCount) || 0) >= totalQ);
      const nextStatus = allFinished ? 'finished' : 'active';

      const nextData = {
        ...data,
        status: nextStatus,
        players,
        updatedAt: nowIso,
      };
      tx.update(ref, {
        status: nextStatus,
        players,
        updatedAt: nowIso,
      });

      return {
        isCorrect,
        correctIndex: question.correctIndex,
        fact: question.fact,
        pointsAdded,
        data: nextData,
      };
    });

    if ('error' in result) {
      return res.status(result.status).json({ error: result.error });
    }

    return res.status(200).json({
      isCorrect: result.isCorrect,
      correctIndex: result.correctIndex,
      fact: result.fact,
      pointsAdded: result.pointsAdded,
      room: formatPublicRoomState(result.data),
    });
  }

  return res.status(400).json({ error: 'Unsupported Table Challenge action.' });
}
