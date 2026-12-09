import { auth } from '../../shared/firebase/config';
import { PlayZoneGameId } from '../../shared/domain/playzone/types';
import {
  IPlayZoneProfile,
  RecordGameOutcomeInput,
  RecordGameOutcomeResult,
  savePlayZoneProfile,
} from './playZoneStorage';

export interface ISpiralDineAndroidBridge {
  getAuthToken?: () => string;
  requestTokenRefresh?: () => void;
  getDisplayName?: () => string;
  getActiveOrderStatus?: () => string;
  onViewOrder?: () => void;
  closePlayZone?: () => void;
  copyText?: (text: string, label?: string) => void;
  openExternalUrl?: (url: string) => void;
}

declare global {
  interface Window {
    SpiralDineAndroid?: ISpiralDineAndroidBridge;
    __spiraldineSetOrderStatus?: (status: string) => void;
    __spiraldineOnAuthToken?: (token: string, displayName?: string) => void;
  }
}

export function isAndroidPlayZoneBridgeActive(): boolean {
  return typeof window !== 'undefined' && Boolean(window.SpiralDineAndroid);
}

export function getPlayZonePlayerDisplayName(): string | undefined {
  const webName = auth.currentUser?.displayName?.trim();
  if (webName) return webName;
  if (typeof window !== 'undefined') {
    const nativeName = window.SpiralDineAndroid?.getDisplayName?.()?.trim();
    if (nativeName) return nativeName;
  }
  return undefined;
}

async function resolvePlayZoneIdToken(): Promise<string> {
  try {
    const webToken = await auth.currentUser?.getIdToken();
    if (webToken) return webToken;
  } catch {
    // Fall through to native bridge
  }
  if (typeof window !== 'undefined') {
    try {
      const nativeToken = window.SpiralDineAndroid?.getAuthToken?.()?.trim();
      if (nativeToken) return nativeToken;
    } catch {
      // Ignore bridge read failure
    }
  }
  return '';
}

export function hasPlayZoneAuthIdentity(): boolean {
  if (auth.currentUser) return true;
  if (typeof window !== 'undefined') {
    try {
      return Boolean(window.SpiralDineAndroid?.getAuthToken?.()?.trim());
    } catch {
      return false;
    }
  }
  return false;
}

export interface ILeaderboardEntry {
  rank: number;
  uid: string;
  displayName: string;
  spiralPoints: number;
  wins: number;
  gamesPlayed: number;
  isCurrentUser?: boolean;
}

export interface IServerSessionToken {
  sessionId: string;
  sessionToken: string;
  startedAtMs: number;
}

async function getBearerHeader(): Promise<Record<string, string>> {
  try {
    const token = await resolvePlayZoneIdToken();
    return token ? { Authorization: `Bearer ${token}` } : {};
  } catch {
    return {};
  }
}

export async function fetchServerPlayProfile(tenantId?: string): Promise<{
  authenticated: boolean;
  profile?: IPlayZoneProfile;
}> {
  try {
    const headers = await getBearerHeader();
    if (!headers.Authorization) {
      return { authenticated: false };
    }
    const qs = new URLSearchParams({ action: 'profile' });
    if (tenantId) qs.set('tenant', tenantId);
    const res = await fetch(`/api/playzone?${qs.toString()}`, { headers });
    const ct = res.headers.get('content-type') || '';
    if (!res.ok || !ct.includes('application/json')) {
      return { authenticated: false };
    }
    const json = await res.json();
    if (json?.authenticated && json?.profile) {
      savePlayZoneProfile(json.profile);
      return { authenticated: true, profile: json.profile };
    }
    return { authenticated: false };
  } catch {
    return { authenticated: false };
  }
}

export async function startServerGameSession(
  gameId: PlayZoneGameId,
  tenantId?: string
): Promise<IServerSessionToken | null> {
  try {
    const headers = await getBearerHeader();
    if (!headers.Authorization) return null;

    const res = await fetch('/api/playzone?action=start-session', {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        ...headers,
      },
      body: JSON.stringify({ gameId, tenantId: tenantId || '' }),
    });
    const ct = res.headers.get('content-type') || '';
    if (!res.ok || !ct.includes('application/json')) return null;
    const json = await res.json();
    if (json?.sessionToken && json?.sessionId) {
      return json as IServerSessionToken;
    }
    return null;
  } catch {
    return null;
  }
}

export async function submitPlayScoreToServer(
  input: RecordGameOutcomeInput & {
    tenantId?: string;
    roundId: string;
    sessionToken?: string | null;
    playerName?: string;
  }
): Promise<RecordGameOutcomeResult | null> {
  try {
    const headers = await getBearerHeader();
    if (!headers.Authorization) return null;

    const res = await fetch('/api/playzone?action=submit-score', {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        ...headers,
      },
      body: JSON.stringify({
        tenantId: input.tenantId || '',
        gameId: input.gameId,
        roundId: input.roundId,
        sessionToken: input.sessionToken || undefined,
        gameScore: input.gameScore,
        isWin: Boolean(input.isWin),
        isQuickTimed: Boolean(input.isQuickTimed),
        isDailyChallenge: Boolean(input.isDailyChallenge),
        reason: input.reason,
        quizAnswers: input.quizAnswers,
        playerName: input.playerName,
      }),
    });

    const ct = res.headers.get('content-type') || '';
    if (!res.ok || !ct.includes('application/json')) return null;

    const json = await res.json();
    if (json?.profile) {
      savePlayZoneProfile(json.profile);
      return {
        profile: json.profile,
        pointsAwarded: Number(json.pointsAwarded) || 0,
        beatPersonalBest: Boolean(json.beatPersonalBest),
        newlyUnlockedBadges: Array.isArray(json.newlyUnlockedBadges) ? json.newlyUnlockedBadges : [],
        capReached: Boolean(json.capReached),
        input,
      };
    }
    return null;
  } catch {
    return null;
  }
}

export async function fetchTenantLeaderboard(tenantId: string): Promise<ILeaderboardEntry[]> {
  if (!tenantId) return [];
  try {
    const headers = await getBearerHeader();
    const res = await fetch(
      `/api/playzone?action=leaderboard&tenant=${encodeURIComponent(tenantId)}`,
      { headers }
    );
    const ct = res.headers.get('content-type') || '';
    if (!res.ok || !ct.includes('application/json')) return [];
    const json = await res.json();
    return Array.isArray(json?.entries) ? json.entries : [];
  } catch {
    return [];
  }
}

export interface ILiveRoomQuestion {
  id: string;
  category: string;
  question: string;
  options: string[];
}

export interface ILiveRoomPlayer {
  playerId: string;
  name: string;
  score: number;
  answeredCount: number;
  isHost: boolean;
}

export interface ILiveTableRoom {
  roomCode: string;
  tenantId: string;
  tableNumber: string;
  status: 'lobby' | 'active' | 'finished';
  matchNumber: number;
  questionCount: number;
  questions: ILiveRoomQuestion[];
  players: ILiveRoomPlayer[];
  startedAt: string | null;
  updatedAt: string | null;
}

export interface IRoomJoinResult {
  room: ILiveTableRoom;
  playerId: string;
  seatToken: string;
}

export async function createTableChallengeRoom(params: {
  tenantId?: string;
  tableNumber?: string;
  playerName: string;
}): Promise<IRoomJoinResult> {
  const res = await fetch('/api/playzone?action=create-room', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(params),
  });
  const json = await res.json().catch(() => ({}));
  if (!res.ok || !json?.room) {
    throw new Error(json?.error || 'Could not create table room.');
  }
  return json as IRoomJoinResult;
}

export async function joinTableChallengeRoom(params: {
  tenantId?: string;
  roomCode: string;
  playerName: string;
}): Promise<IRoomJoinResult> {
  const res = await fetch('/api/playzone?action=join-room', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(params),
  });
  const json = await res.json().catch(() => ({}));
  if (!res.ok || !json?.room) {
    throw new Error(json?.error || 'Could not join table room.');
  }
  return json as IRoomJoinResult;
}

export async function fetchTableChallengeRoomState(
  roomCode: string,
  tenantId?: string
): Promise<ILiveTableRoom | null> {
  try {
    const qs = new URLSearchParams({
      action: 'room-state',
      room: roomCode.trim().toUpperCase(),
    });
    if (tenantId) qs.set('tenant', tenantId);
    const res = await fetch(`/api/playzone?${qs.toString()}`);
    if (!res.ok) return null;
    const json = await res.json().catch(() => null);
    return json?.room || null;
  } catch {
    return null;
  }
}

export async function startTableChallengeRoom(seatToken: string): Promise<ILiveTableRoom> {
  const res = await fetch('/api/playzone?action=start-room', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ seatToken }),
  });
  const json = await res.json().catch(() => ({}));
  if (!res.ok || !json?.room) {
    throw new Error(json?.error || 'Failed to start match.');
  }
  return json.room as ILiveTableRoom;
}

export async function submitTableChallengeAnswer(params: {
  seatToken: string;
  questionIndex: number;
  selectedIndex: number;
  elapsedMs: number;
}): Promise<{
  isCorrect: boolean;
  correctIndex: number;
  fact: string;
  pointsAdded: number;
  room: ILiveTableRoom;
}> {
  const res = await fetch('/api/playzone?action=submit-room-answer', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(params),
  });
  const json = await res.json().catch(() => ({}));
  if (!res.ok || !json?.room) {
    throw new Error(json?.error || 'Failed to submit answer.');
  }
  return json;
}
