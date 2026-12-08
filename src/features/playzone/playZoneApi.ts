import { auth } from '../../shared/firebase/config';
import { PlayZoneGameId } from '../../shared/domain/playzone/types';
import {
  IPlayZoneProfile,
  RecordGameOutcomeInput,
  RecordGameOutcomeResult,
  savePlayZoneProfile,
} from './playZoneStorage';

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
    const token = await auth.currentUser?.getIdToken();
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
