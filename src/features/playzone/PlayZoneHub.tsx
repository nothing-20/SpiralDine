import React, { useEffect, useRef, useState } from 'react';
import {
  ArrowLeft,
  Award,
  BellRing,
  Check,
  CheckCircle2,
  Cloud,
  Copy,
  Flame,
  Gamepad2,
  Gift,
  Sparkles,
  Trophy,
  Users,
} from 'lucide-react';
import toast from 'react-hot-toast';
import { auth } from '../../shared/firebase/config';
import { signInAnonymousUser } from '../../shared/firebase/auth';
import { ALL_PLAYZONE_GAMES, PlayZoneGameId } from '../../shared/domain/playzone/types';
import {
  DAILY_SPIRAL_POINTS_CAP,
  getCurrentMilestone,
  loadPlayZoneProfile,
  PLAYZONE_BADGES,
  PLAYZONE_MILESTONES,
  RecordGameOutcomeResult,
} from './playZoneStorage';
import {
  fetchServerPlayProfile,
  fetchTenantLeaderboard,
  getPlayZonePlayerDisplayName,
  hasPlayZoneAuthIdentity,
  ILeaderboardEntry,
  isAndroidPlayZoneBridgeActive,
  startServerGameSession,
  submitPlayScoreToServer,
} from './playZoneApi';
import {
  claimPlayZoneRewardVoucher,
  IPlayZoneVoucher,
} from './customerExtrasApi';
import TicTacToeGame from './games/TicTacToeGame';
import FoodMemoryGame from './games/FoodMemoryGame';
import FoodQuizGame from './games/FoodQuizGame';
import Food2048Game from './games/Food2048Game';
import TableChallengeGame from './games/TableChallengeGame';
import FoodWordSearchGame from './games/FoodWordSearchGame';
import GuessTheDishGame from './games/GuessTheDishGame';

interface GameCatalogItem {
  id: PlayZoneGameId;
  title: string;
  subtitle: string;
  icon: string;
  modeBadge: string;
}

const GAME_CATALOG: GameCatalogItem[] = [
  {
    id: 'tic-tac-toe',
    title: 'Tic-Tac-Toe',
    subtitle: 'Single-player vs Bot or 2-player at your table',
    icon: '⭕',
    modeBadge: '1P / 2P',
  },
  {
    id: 'food-memory',
    title: 'Food Memory Match',
    subtitle: 'Easy, Medium & Hard timed card flips',
    icon: '🃏',
    modeBadge: 'Timed',
  },
  {
    id: 'food-quiz',
    title: 'Food Quiz',
    subtitle: 'Indian & world cuisine trivia + Daily Challenge',
    icon: '🧠',
    modeBadge: 'Daily +15',
  },
  {
    id: 'food-2048',
    title: 'Food 2048',
    subtitle: 'Swipe & merge delicious culinary tiles',
    icon: '🍲',
    modeBadge: 'Arcade',
  },
  {
    id: 'food-word-search',
    title: 'Food Word Search',
    subtitle: 'Find hidden dish names in an interactive grid',
    icon: '🔍',
    modeBadge: 'Puzzle',
  },
  {
    id: 'guess-the-dish',
    title: 'Guess the Dish',
    subtitle: 'Menu photo clues tailored to this restaurant',
    icon: '🍽️',
    modeBadge: 'Menu Trivia',
  },
  {
    id: 'table-challenge',
    title: 'Table Challenge',
    subtitle: 'Compete at the table with a shared leaderboard',
    icon: '🏆',
    modeBadge: '2–6 Players',
  },
];

export interface PlayZoneRewardPerks {
  enabled?: boolean;
  title?: string;
  minPoints?: number;
  discountAmount?: number;
  minOrder?: number;
}

export interface PlayZoneHubProps {
  tenantId?: string;
  restaurantName?: string;
  tableNumber?: string;
  initialRoomCode?: string;
  enabledGames?: PlayZoneGameId[];
  rewardPerks?: PlayZoneRewardPerks;
  activeOrderStatus?: string | null;
  onViewOrder?: () => void;
}

export const PlayZoneHub: React.FC<PlayZoneHubProps> = ({
  tenantId,
  restaurantName,
  tableNumber,
  initialRoomCode,
  enabledGames,
  rewardPerks,
  activeOrderStatus,
  onViewOrder,
}) => {
  const [section, setSection] = useState<'games' | 'achievements' | 'scores'>('games');
  const [selectedGame, setSelectedGame] = useState<PlayZoneGameId | null>(
    initialRoomCode ? 'table-challenge' : null
  );
  const [profile, setProfile] = useState(() => loadPlayZoneProfile());
  const [cloudSynced, setCloudSynced] = useState(false);
  const [leaderboard, setLeaderboard] = useState<ILeaderboardEntry[]>([]);
  const [loadingLeaderboard, setLoadingLeaderboard] = useState(false);
  const [claimingReward, setClaimingReward] = useState(false);
  const [claimedVoucher, setClaimedVoucher] = useState<IPlayZoneVoucher | null>(null);
  const [copiedCode, setCopiedCode] = useState(false);
  const sessionTokenRef = useRef<{ gameId: PlayZoneGameId; token: string } | null>(null);

  useEffect(() => {
    let active = true;
    const syncProfile = async () => {
      if (!hasPlayZoneAuthIdentity() && !isAndroidPlayZoneBridgeActive()) {
        try {
          await signInAnonymousUser();
        } catch {
          // Guest device mode still saves Spiral Points locally when Anonymous Auth is disabled
        }
      }
      fetchServerPlayProfile(tenantId).then((res) => {
        if (!active) return;
        if (res.authenticated && res.profile) {
          setProfile(res.profile);
          setCloudSynced(true);
        } else {
          setCloudSynced(hasPlayZoneAuthIdentity());
        }
      });
    };

    syncProfile();

    const handleNativeAuth = () => {
      syncProfile();
    };
    if (typeof window !== 'undefined') {
      window.addEventListener('spiraldine-native-auth', handleNativeAuth);
      window.__spiraldineOnAuthToken = () => {
        syncProfile();
      };
    }

    return () => {
      active = false;
      if (typeof window !== 'undefined') {
        window.removeEventListener('spiraldine-native-auth', handleNativeAuth);
        if (window.__spiraldineOnAuthToken) {
          delete window.__spiraldineOnAuthToken;
        }
      }
    };
  }, [tenantId]);

  useEffect(() => {
    if (section !== 'scores' || !tenantId) return;
    let active = true;
    setLoadingLeaderboard(true);
    fetchTenantLeaderboard(tenantId)
      .then((entries) => {
        if (active) setLeaderboard(entries);
      })
      .finally(() => {
        if (active) setLoadingLeaderboard(false);
      });
    return () => {
      active = false;
    };
  }, [section, tenantId]);

  const handleSelectGame = (gameId: PlayZoneGameId) => {
    setSelectedGame(gameId);
    sessionTokenRef.current = null;
    if (hasPlayZoneAuthIdentity()) {
      startServerGameSession(gameId, tenantId).then((sess) => {
        if (sess?.sessionToken) {
          sessionTokenRef.current = { gameId, token: sess.sessionToken };
        }
      });
    }
  };

  const allowedSet = new Set<PlayZoneGameId>(
    enabledGames && enabledGames.length > 0 ? enabledGames : ALL_PLAYZONE_GAMES
  );
  const availableCatalog = GAME_CATALOG.filter((g) => allowedSet.has(g.id));

  const { current: milestone, next: nextMilestone } = getCurrentMilestone(profile.spiralPoints);

  const handleGameOutcome = async (res: RecordGameOutcomeResult) => {
    setProfile(res.profile);
    let finalOutcome: RecordGameOutcomeResult = res;

    if (hasPlayZoneAuthIdentity() && res.input) {
      const roundId = `RND-${Date.now().toString(36).toUpperCase()}-${Math.random().toString(36).slice(2, 6).toUpperCase()}`;
      const matchedToken =
        sessionTokenRef.current?.gameId === res.input.gameId ? sessionTokenRef.current.token : null;
      const serverRes = await submitPlayScoreToServer({
        ...res.input,
        tenantId,
        roundId,
        sessionToken: matchedToken,
        playerName: getPlayZonePlayerDisplayName(),
      });
      if (serverRes) {
        setProfile(serverRes.profile);
        setCloudSynced(true);
        finalOutcome = serverRes;
        // Refresh session token cleanly for immediate replay
        startServerGameSession(res.input.gameId, tenantId).then((sess) => {
          if (sess?.sessionToken && res.input) {
            sessionTokenRef.current = { gameId: res.input.gameId, token: sess.sessionToken };
          }
        });
      }
    }

    if (finalOutcome.pointsAwarded > 0) {
      toast.success(`+${finalOutcome.pointsAwarded} Spiral Points earned!`, { id: 'playzone-pts' });
    } else if (finalOutcome.capReached) {
      toast('Daily Spiral Points limit reached — keep playing for fun!', { id: 'playzone-cap' });
    }
    if (finalOutcome.newlyUnlockedBadges.length > 0) {
      const badge = PLAYZONE_BADGES.find((b) => b.id === finalOutcome.newlyUnlockedBadges[0]);
      if (badge) {
        toast.success(`Badge Unlocked: ${badge.icon} ${badge.title}!`, { id: 'playzone-badge' });
      }
    }
  };

  const normalizedOrderStatus = (activeOrderStatus || '').toUpperCase();
  const isFoodReady = ['READY', 'SERVED', 'READY_FOR_PICKUP'].includes(normalizedOrderStatus);

  return (
    <div className="space-y-4 text-left">
      {/* Live Non-Blocking Order Notification Strip */}
      {normalizedOrderStatus && normalizedOrderStatus !== 'COMPLETED' && normalizedOrderStatus !== 'CANCELLED' && (
        <div
          className={`rounded-2xl border p-3 flex items-center justify-between gap-2 ${
            isFoodReady
              ? 'bg-emerald-50 border-emerald-400 text-emerald-950 animate-pulse'
              : 'bg-[#FAF8F5] border-[#E5E7EB] text-[#111827]'
          }`}
        >
          <div className="flex items-center gap-2 min-w-0">
            {isFoodReady ? (
              <BellRing className="w-4 h-4 text-emerald-600 shrink-0" />
            ) : (
              <Sparkles className="w-4 h-4 text-[#16A34A] shrink-0" />
            )}
            <div className="min-w-0">
              <p className="text-xs font-extrabold truncate">
                {isFoodReady
                  ? `Your food${restaurantName ? ` from ${restaurantName}` : ''} is ${normalizedOrderStatus === 'SERVED' ? 'at your table' : 'READY'}!`
                  : `Order Status: ${normalizedOrderStatus.replace(/_/g, ' ')} — Play while we prepare`}
              </p>
            </div>
          </div>
          {onViewOrder && (
            <button
              type="button"
              onClick={onViewOrder}
              className="px-2.5 py-1 rounded-lg bg-white border border-[#E5E7EB] text-[11px] font-extrabold text-[#16A34A] shrink-0 cursor-pointer"
            >
              View Order
            </button>
          )}
        </div>
      )}

      {/* Spiral Points & Rank Summary Card */}
      <div className="bg-gradient-to-br from-[#16A34A] to-[#14532D] text-white rounded-2xl p-4 shadow-sm space-y-2.5">
        <div className="flex items-start justify-between gap-2">
          <div>
            <p className="text-[10px] font-bold uppercase tracking-wider text-emerald-100">
              SpiralDine Play Zone {tableNumber ? `· Table ${tableNumber}` : ''}
            </p>
            <h3 className="text-base font-black leading-tight mt-0.5">
              Good food. Great games. Happy waiting.
            </h3>
          </div>
          <div className="text-right shrink-0 bg-white/15 no-dark-surface backdrop-blur-sm px-3 py-1.5 rounded-xl border border-white/20">
            <span className="text-[9px] font-bold uppercase block text-emerald-100">Spiral Points</span>
            <span className="text-lg font-black tabular-nums leading-none">{profile.spiralPoints}</span>
          </div>
        </div>

        <div className="flex items-center justify-between gap-2 flex-wrap text-[11px]">
          <div className="flex items-center gap-1.5">
            <span className={`px-2 py-0.5 rounded-full font-extrabold text-[10px] ${milestone.badgeColor}`}>
              {milestone.title}
            </span>
            {cloudSynced ? (
              <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full bg-white/15 no-dark-surface text-white text-[10px] font-bold">
                <Cloud className="w-3 h-3" />
                Cloud Synced
              </span>
            ) : isAndroidPlayZoneBridgeActive() ? (
              <button
                type="button"
                onClick={() => window.SpiralDineAndroid?.requestTokenRefresh?.()}
                className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full bg-white/20 no-dark-surface hover:bg-white/30 text-white text-[10px] font-bold transition-colors cursor-pointer"
              >
                <Cloud className="w-3 h-3" />
                Sync Account
              </button>
            ) : (
              <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full bg-white/15 no-dark-surface text-emerald-50 text-[10px] font-bold">
                <Sparkles className="w-3 h-3" />
                Guest Mode · Saved on Device
              </span>
            )}
          </div>
          <span className="text-emerald-100 font-semibold tabular-nums">
            Today: {profile.dailyPointsEarned}/{DAILY_SPIRAL_POINTS_CAP} pts
            {nextMilestone ? ` · ${nextMilestone.points - profile.spiralPoints} to ${nextMilestone.title}` : ''}
          </span>
        </div>
      </div>

      {/* Opt-In Restaurant Play Zone Reward Card */}
      {rewardPerks?.enabled && tenantId && (
        <div className="rounded-2xl border border-amber-300 bg-amber-50 p-3 space-y-2">
          <div className="flex items-center justify-between gap-2">
            <div className="flex items-center gap-2 min-w-0">
              <Gift className="w-4 h-4 text-amber-600 shrink-0" />
              <div className="min-w-0">
                <p className="text-xs font-extrabold text-amber-950 truncate">
                  {rewardPerks.title || 'Play Zone Dining Perk'}
                </p>
                <p className="text-[11px] text-amber-800">
                  {`Unlock at ${rewardPerks.minPoints ?? 100} pts · Save ₹${rewardPerks.discountAmount ?? 50}${
                    (rewardPerks.minOrder ?? 0) > 0 ? ` on orders ≥ ₹${rewardPerks.minOrder}` : ''
                  }`}
                </p>
              </div>
            </div>
            {!claimedVoucher && (
              <button
                type="button"
                disabled={claimingReward || profile.spiralPoints < (rewardPerks.minPoints ?? 100)}
                onClick={async () => {
                  setClaimingReward(true);
                  try {
                    const res = await claimPlayZoneRewardVoucher(tenantId);
                    setClaimedVoucher(res.voucher);
                    toast.success(`Voucher ${res.voucher.code} unlocked! Apply it at checkout.`);
                  } catch (err: any) {
                    toast.error(err?.message || 'Unable to claim reward right now.');
                  } finally {
                    setClaimingReward(false);
                  }
                }}
                className={`px-3 py-1.5 rounded-xl text-[11px] font-extrabold shrink-0 transition-colors cursor-pointer ${
                  profile.spiralPoints >= (rewardPerks.minPoints ?? 100)
                    ? 'bg-amber-600 hover:bg-amber-700 text-white'
                    : 'bg-amber-100 text-amber-700 cursor-not-allowed'
                }`}
              >
                {claimingReward
                  ? 'Claiming...'
                  : profile.spiralPoints >= (rewardPerks.minPoints ?? 100)
                  ? 'Claim Perk'
                  : `${Math.max(0, (rewardPerks.minPoints ?? 100) - profile.spiralPoints)} pts left`}
              </button>
            )}
          </div>

          {claimedVoucher && (
            <div className="bg-white border border-amber-300 rounded-xl px-3 py-2 flex items-center justify-between gap-2">
              <div className="min-w-0">
                <span className="text-[10px] font-bold uppercase text-amber-800 block">
                  Apply at Checkout · Single-Use
                </span>
                <span className="font-mono text-xs font-black text-[#111827]">{claimedVoucher.code}</span>
              </div>
              <button
                type="button"
                onClick={() => {
                  navigator.clipboard?.writeText(claimedVoucher.code).catch(() => {});
                  setCopiedCode(true);
                  toast.success(`Copied ${claimedVoucher.code}`);
                  setTimeout(() => setCopiedCode(false), 2000);
                }}
                className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg bg-[#16A34A] text-white text-[11px] font-extrabold cursor-pointer shrink-0"
              >
                {copiedCode ? <Check className="w-3 h-3" /> : <Copy className="w-3 h-3" />}
                <span>{copiedCode ? 'Copied' : 'Copy'}</span>
              </button>
            </div>
          )}
        </div>
      )}

      {/* Navigation */}
      {selectedGame ? (
        <div className="space-y-3">
          <div className="flex items-center justify-between pb-2 border-b border-[#E5E7EB]">
            <button
              type="button"
              onClick={() => setSelectedGame(null)}
              className="inline-flex items-center gap-1.5 text-xs font-extrabold text-[#111827] hover:text-[#16A34A] cursor-pointer"
            >
              <ArrowLeft className="w-4 h-4" />
              <span>All Games</span>
            </button>
            <span className="text-xs font-extrabold text-[#16A34A]">
              {GAME_CATALOG.find((g) => g.id === selectedGame)?.title}
            </span>
          </div>

          <div className="space-y-3">
            {selectedGame === 'tic-tac-toe' && <TicTacToeGame onOutcome={handleGameOutcome} />}
            {selectedGame === 'food-memory' && <FoodMemoryGame onOutcome={handleGameOutcome} />}
            {selectedGame === 'food-quiz' && <FoodQuizGame onOutcome={handleGameOutcome} />}
            {selectedGame === 'food-2048' && <Food2048Game onOutcome={handleGameOutcome} />}
            {selectedGame === 'food-word-search' && <FoodWordSearchGame onOutcome={handleGameOutcome} />}
            {selectedGame === 'guess-the-dish' && (
              <GuessTheDishGame tenantId={tenantId} onOutcome={handleGameOutcome} />
            )}
            {selectedGame === 'table-challenge' && (
              <TableChallengeGame
                tenantId={tenantId}
                tableNumber={tableNumber}
                initialRoomCode={initialRoomCode}
                playerNameDefault={getPlayZonePlayerDisplayName()}
                onOutcome={handleGameOutcome}
              />
            )}
          </div>
        </div>
      ) : (
        <>
          <div className="grid grid-cols-3 gap-1.5 bg-[#F3F4F6] p-1 rounded-xl border border-[#E5E7EB]">
            <button
              type="button"
              onClick={() => setSection('games')}
              className={`py-1.5 rounded-lg text-xs font-extrabold flex items-center justify-center gap-1 cursor-pointer transition-all ${
                section === 'games' ? 'bg-white text-[#111827] shadow-xs' : 'text-[#6B7280]'
              }`}
            >
              <Gamepad2 className="w-3.5 h-3.5 text-[#16A34A]" />
              <span>Play Games</span>
            </button>
            <button
              type="button"
              onClick={() => setSection('achievements')}
              className={`py-1.5 rounded-lg text-xs font-extrabold flex items-center justify-center gap-1 cursor-pointer transition-all ${
                section === 'achievements' ? 'bg-white text-[#111827] shadow-xs' : 'text-[#6B7280]'
              }`}
            >
              <Award className="w-3.5 h-3.5 text-amber-500" />
              <span>Badges</span>
            </button>
            <button
              type="button"
              onClick={() => setSection('scores')}
              className={`py-1.5 rounded-lg text-xs font-extrabold flex items-center justify-center gap-1 cursor-pointer transition-all ${
                section === 'scores' ? 'bg-white text-[#111827] shadow-xs' : 'text-[#6B7280]'
              }`}
            >
              <Trophy className="w-3.5 h-3.5 text-orange-500" />
              <span>Leaderboard</span>
            </button>
          </div>

          {section === 'games' && (
            <div className="space-y-2.5">
              {/* Daily Challenge Banner */}
              <button
                type="button"
                onClick={() => handleSelectGame('food-quiz')}
                className="w-full p-3 rounded-2xl bg-amber-50 hover:bg-amber-100/70 border border-amber-200 flex items-center justify-between gap-2 text-left transition-colors cursor-pointer"
              >
                <div className="flex items-center gap-2.5">
                  <div className="w-9 h-9 rounded-xl bg-amber-500 text-white flex items-center justify-center shrink-0">
                    <Flame className="w-4 h-4" />
                  </div>
                  <div>
                    <p className="text-xs font-extrabold text-amber-950">
                      Daily Challenge: Today’s Food Quiz
                    </p>
                    <p className="text-[11px] text-amber-800">
                      {profile.completedDailyChallenge
                        ? 'Completed today! (+15 Spiral Points claimed)'
                        : 'Play 5 cuisine questions for +15 bonus Spiral Points'}
                    </p>
                  </div>
                </div>
                {profile.completedDailyChallenge ? (
                  <CheckCircle2 className="w-5 h-5 text-emerald-600 shrink-0" />
                ) : (
                  <span className="px-2.5 py-1 rounded-lg bg-amber-500 text-white text-[11px] font-extrabold shrink-0">
                    Play
                  </span>
                )}
              </button>

              {/* 5 Games List */}
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
                {availableCatalog.map((g) => (
                  <button
                    key={g.id}
                    type="button"
                    onClick={() => handleSelectGame(g.id)}
                    className="p-3 rounded-2xl bg-white border border-[#E5E7EB] hover:border-[#16A34A] hover:shadow-sm flex items-center gap-3 text-left transition-all cursor-pointer active:scale-[0.99]"
                  >
                    <div className="w-11 h-11 rounded-xl bg-[#F0FDF4] border border-[#DCFCE7] flex items-center justify-center text-2xl shrink-0">
                      {g.icon}
                    </div>
                    <div className="flex-1 min-w-0">
                      <div className="flex items-center justify-between gap-1.5">
                        <h4 className="text-xs font-extrabold text-[#111827] truncate">{g.title}</h4>
                        <span className="px-1.5 py-0.5 rounded bg-[#F3F4F6] text-[9px] font-bold text-[#4B5563] shrink-0">
                          {g.modeBadge}
                        </span>
                      </div>
                      <p className="text-[11px] text-[#6B7280] line-clamp-1 mt-0.5">{g.subtitle}</p>
                    </div>
                  </button>
                ))}
              </div>
            </div>
          )}

          {section === 'achievements' && (
            <div className="space-y-3">
              <div className="grid grid-cols-1 sm:grid-cols-3 gap-2">
                {PLAYZONE_BADGES.map((badge) => {
                  const unlocked = profile.badges.includes(badge.id);
                  return (
                    <div
                      key={badge.id}
                      className={`p-3 rounded-2xl border text-left space-y-1 ${
                        unlocked ? 'bg-emerald-50 border-emerald-200' : 'bg-[#FAF8F5] border-[#E5E7EB] opacity-70'
                      }`}
                    >
                      <div className="flex items-center justify-between">
                        <span className="text-xl">{badge.icon}</span>
                        <span
                          className={`text-[9px] font-extrabold uppercase px-1.5 py-0.5 rounded ${
                            unlocked ? 'bg-emerald-600 text-white' : 'bg-slate-200 text-slate-600'
                          }`}
                        >
                          {unlocked ? 'Unlocked' : 'Locked'}
                        </span>
                      </div>
                      <p className="text-xs font-extrabold text-[#111827]">{badge.title}</p>
                      <p className="text-[10px] text-[#6B7280] leading-snug">{badge.description}</p>
                    </div>
                  );
                })}
              </div>

              <div className="p-3 rounded-2xl bg-[#FAF8F5] border border-[#E5E7EB] space-y-2">
                <p className="text-[11px] font-extrabold text-[#111827] uppercase">Rank Milestones</p>
                <div className="grid grid-cols-2 sm:grid-cols-4 gap-1.5">
                  {PLAYZONE_MILESTONES.filter((m) => m.points > 0).map((m) => {
                    const reached = profile.spiralPoints >= m.points;
                    return (
                      <div
                        key={m.title}
                        className={`p-2 rounded-xl border text-center ${
                          reached ? 'bg-white border-emerald-400' : 'bg-white/60 border-[#E5E7EB] opacity-65'
                        }`}
                      >
                        <span className="text-[11px] font-black text-[#111827] block">{m.points}+ pts</span>
                        <span className="text-[10px] font-bold text-[#6B7280]">{m.title}</span>
                      </div>
                    );
                  })}
                </div>
                <p className="text-[10px] text-[#6B7280]">
                  * Spiral Points are entertainment-only fun points (non-monetary MVP).
                </p>
              </div>
            </div>
          )}

          {section === 'scores' && (
            <div className="space-y-3">
              {/* Restaurant Live Leaderboard */}
              {tenantId && (
                <div className="p-3 rounded-2xl bg-white border border-[#E5E7EB] space-y-2">
                  <div className="flex items-center justify-between">
                    <span className="text-[11px] font-extrabold text-[#111827] uppercase flex items-center gap-1.5">
                      <Trophy className="w-3.5 h-3.5 text-amber-500" />
                      {restaurantName || 'Restaurant'} Top Diners
                    </span>
                    <span className="text-[10px] font-bold text-[#6B7280]">Live Rank</span>
                  </div>

                  {loadingLeaderboard ? (
                    <p className="text-xs text-[#6B7280] py-2">Loading leaderboard...</p>
                  ) : leaderboard.length === 0 ? (
                    <p className="text-xs text-[#6B7280] py-2">
                      Be the first signed-in diner on today's leaderboard!
                    </p>
                  ) : (
                    <div className="space-y-1.5">
                      {leaderboard.slice(0, 8).map((entry) => (
                        <div
                          key={entry.uid}
                          className={`px-3 py-2 rounded-xl border flex items-center justify-between text-xs ${
                            entry.isCurrentUser
                              ? 'bg-emerald-50 border-emerald-300 text-emerald-950 font-extrabold'
                              : 'bg-[#FAF8F5] border-[#E5E7EB] text-[#111827] font-bold'
                          }`}
                        >
                          <span className="truncate pr-2">
                            #{entry.rank} {entry.displayName} {entry.isCurrentUser ? '(You)' : ''}
                          </span>
                          <span className="font-mono font-black text-[#16A34A] shrink-0">
                            {entry.spiralPoints} pts
                          </span>
                        </div>
                      ))}
                    </div>
                  )}
                </div>
              )}

              <div className="space-y-2">
                <span className="text-[10px] font-extrabold text-[#6B7280] uppercase block px-1">
                  Your Personal Bests
                </span>
                {GAME_CATALOG.map((g) => {
                  const best = profile.bestScores[g.id] || 0;
                  return (
                    <div
                      key={g.id}
                      className="p-3 rounded-xl bg-white border border-[#E5E7EB] flex items-center justify-between text-xs"
                    >
                      <div className="flex items-center gap-2">
                        <span className="text-lg">{g.icon}</span>
                        <span className="font-extrabold text-[#111827]">{g.title}</span>
                      </div>
                      <span className="font-mono font-black text-[#16A34A]">
                        Best: {best}
                      </span>
                    </div>
                  );
                })}
              </div>

              {profile.recentHistory.length > 0 && (
                <div className="p-3 rounded-2xl bg-[#FAF8F5] border border-[#E5E7EB] space-y-1.5">
                  <span className="text-[10px] font-extrabold text-[#6B7280] uppercase block">
                    Recent Spiral Points
                  </span>
                  {profile.recentHistory.slice(0, 5).map((ev) => (
                    <div key={ev.id} className="flex items-center justify-between text-[11px]">
                      <span className="text-[#111827] font-semibold truncate pr-2">{ev.label}</span>
                      <span className="text-emerald-700 font-black shrink-0">+{ev.points}</span>
                    </div>
                  ))}
                </div>
              )}

              <button
                type="button"
                onClick={() => handleSelectGame('table-challenge')}
                className="w-full py-2.5 rounded-xl bg-[#F0FDF4] border border-[#16A34A]/30 text-xs font-extrabold text-[#166534] flex items-center justify-center gap-1.5 cursor-pointer"
              >
                <Users className="w-3.5 h-3.5" />
                <span>Start Pass & Play Table Leaderboard</span>
              </button>
            </div>
          )}
        </>
      )}
    </div>
  );
};

export default PlayZoneHub;
