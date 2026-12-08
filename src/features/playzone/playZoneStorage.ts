import { PlayZoneGameId } from '../../shared/domain/playzone/types';

export type BadgeId = 'first-win' | 'quick-thinker' | 'daily-star';

export interface IBadgeDefinition {
  id: BadgeId;
  title: string;
  description: string;
  icon: string;
}

export const PLAYZONE_BADGES: IBadgeDefinition[] = [
  {
    id: 'first-win',
    title: 'First Win',
    description: 'Win your very first game in Play Zone',
    icon: '🏆',
  },
  {
    id: 'quick-thinker',
    title: 'Quick Thinker',
    description: 'Finish a timed challenge or beat your personal best',
    icon: '⚡',
  },
  {
    id: 'daily-star',
    title: 'Daily Star',
    description: 'Complete today’s Daily Challenge',
    icon: '🌟',
  },
];

export interface IMilestoneRank {
  points: number;
  title: string;
  badgeColor: string;
}

export const PLAYZONE_MILESTONES: IMilestoneRank[] = [
  { points: 0, title: 'Starter', badgeColor: 'bg-slate-100 text-slate-700' },
  { points: 100, title: 'Beginner', badgeColor: 'bg-emerald-100 text-emerald-800' },
  { points: 500, title: 'Food Explorer', badgeColor: 'bg-amber-100 text-amber-800' },
  { points: 1000, title: 'Play Zone Champion', badgeColor: 'bg-orange-100 text-orange-800' },
  { points: 5000, title: 'Master Gamer', badgeColor: 'bg-purple-100 text-purple-800' },
];

export interface IPointsEvent {
  id: string;
  gameId: PlayZoneGameId | 'daily';
  label: string;
  points: number;
  timestamp: string;
}

export interface IPlayZoneProfile {
  spiralPoints: number;
  dailyPointsEarned: number;
  dailyDate: string;
  completedDailyChallenge: boolean;
  gamesPlayed: number;
  wins: number;
  badges: BadgeId[];
  bestScores: Partial<Record<PlayZoneGameId, number>>;
  recentHistory: IPointsEvent[];
}

const STORAGE_KEY = 'spiraldine_playzone_profile_v1';
export const DAILY_SPIRAL_POINTS_CAP = 150;

export const getTodayDateKey = (): string => {
  const now = new Date();
  const y = now.getFullYear();
  const m = String(now.getMonth() + 1).padStart(2, '0');
  const d = String(now.getDate()).padStart(2, '0');
  return `${y}-${m}-${d}`;
};

const createEmptyProfile = (): IPlayZoneProfile => ({
  spiralPoints: 0,
  dailyPointsEarned: 0,
  dailyDate: getTodayDateKey(),
  completedDailyChallenge: false,
  gamesPlayed: 0,
  wins: 0,
  badges: [],
  bestScores: {},
  recentHistory: [],
});

export function loadPlayZoneProfile(): IPlayZoneProfile {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (!raw) return createEmptyProfile();
    const parsed = JSON.parse(raw) as Partial<IPlayZoneProfile>;
    const today = getTodayDateKey();
    const isSameDay = parsed.dailyDate === today;

    return {
      spiralPoints: Number(parsed.spiralPoints) || 0,
      dailyPointsEarned: isSameDay ? Number(parsed.dailyPointsEarned) || 0 : 0,
      dailyDate: today,
      completedDailyChallenge: isSameDay ? Boolean(parsed.completedDailyChallenge) : false,
      gamesPlayed: Number(parsed.gamesPlayed) || 0,
      wins: Number(parsed.wins) || 0,
      badges: Array.isArray(parsed.badges) ? parsed.badges : [],
      bestScores: parsed.bestScores && typeof parsed.bestScores === 'object' ? parsed.bestScores : {},
      recentHistory: Array.isArray(parsed.recentHistory) ? parsed.recentHistory.slice(0, 15) : [],
    };
  } catch {
    return createEmptyProfile();
  }
}

export function savePlayZoneProfile(profile: IPlayZoneProfile): void {
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(profile));
  } catch {
    // Non-fatal in private browsing
  }
}

export function getCurrentMilestone(points: number): {
  current: IMilestoneRank;
  next: IMilestoneRank | null;
} {
  let current = PLAYZONE_MILESTONES[0];
  let next: IMilestoneRank | null = null;
  for (let i = 0; i < PLAYZONE_MILESTONES.length; i++) {
    if (points >= PLAYZONE_MILESTONES[i].points) {
      current = PLAYZONE_MILESTONES[i];
      next = PLAYZONE_MILESTONES[i + 1] || null;
    }
  }
  return { current, next };
}

export interface QuizAnswerSubmission {
  questionId: string;
  selectedIndex: number;
}

export interface RecordGameOutcomeInput {
  gameId: PlayZoneGameId;
  gameScore: number;
  basePoints: number;
  reason: string;
  isWin?: boolean;
  isQuickTimed?: boolean;
  isDailyChallenge?: boolean;
  quizAnswers?: QuizAnswerSubmission[];
}

export interface RecordGameOutcomeResult {
  profile: IPlayZoneProfile;
  pointsAwarded: number;
  beatPersonalBest: boolean;
  newlyUnlockedBadges: BadgeId[];
  capReached: boolean;
  input?: RecordGameOutcomeInput;
}

/**
 * Records a completed round with local daily cap enforcement & badge progression (Phase 1 MVP).
 */
export function recordPlayZoneOutcome(input: RecordGameOutcomeInput): RecordGameOutcomeResult {
  const prev = loadPlayZoneProfile();
  const today = getTodayDateKey();
  const prevBest = prev.bestScores[input.gameId] ?? 0;
  const beatPersonalBest = input.gameScore > 0 && input.gameScore > prevBest;

  let desiredPoints = Math.max(0, input.basePoints);
  if (beatPersonalBest && prevBest > 0) {
    desiredPoints += 5;
  }

  let didCompleteDailyNow = false;
  if (input.isDailyChallenge && !prev.completedDailyChallenge) {
    desiredPoints += 15;
    didCompleteDailyNow = true;
  }

  const remainingDailyCap = Math.max(0, DAILY_SPIRAL_POINTS_CAP - prev.dailyPointsEarned);
  const pointsAwarded = Math.min(desiredPoints, remainingDailyCap);
  const capReached = desiredPoints > 0 && pointsAwarded === 0;

  const badgeSet = new Set<BadgeId>(prev.badges);
  const newlyUnlockedBadges: BadgeId[] = [];
  const unlock = (id: BadgeId) => {
    if (!badgeSet.has(id)) {
      badgeSet.add(id);
      newlyUnlockedBadges.push(id);
    }
  };

  if (input.isWin) unlock('first-win');
  if (input.isQuickTimed || beatPersonalBest) unlock('quick-thinker');
  if (didCompleteDailyNow || prev.completedDailyChallenge) unlock('daily-star');

  const updatedHistory: IPointsEvent[] =
    pointsAwarded > 0
      ? [
          {
            id: `${Date.now()}-${Math.random().toString(36).slice(2, 6)}`,
            gameId: input.gameId,
            label: input.reason,
            points: pointsAwarded,
            timestamp: new Date().toISOString(),
          },
          ...prev.recentHistory,
        ].slice(0, 15)
      : prev.recentHistory;

  const nextProfile: IPlayZoneProfile = {
    spiralPoints: prev.spiralPoints + pointsAwarded,
    dailyPointsEarned: prev.dailyPointsEarned + pointsAwarded,
    dailyDate: today,
    completedDailyChallenge: prev.completedDailyChallenge || didCompleteDailyNow,
    gamesPlayed: prev.gamesPlayed + 1,
    wins: prev.wins + (input.isWin ? 1 : 0),
    badges: Array.from(badgeSet),
    bestScores: {
      ...prev.bestScores,
      [input.gameId]: Math.max(prevBest, input.gameScore),
    },
    recentHistory: updatedHistory,
  };

  savePlayZoneProfile(nextProfile);

  return {
    profile: nextProfile,
    pointsAwarded,
    beatPersonalBest,
    newlyUnlockedBadges,
    capReached,
    input,
  };
}
