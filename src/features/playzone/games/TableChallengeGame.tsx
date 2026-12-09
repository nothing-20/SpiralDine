import React, { useEffect, useRef, useState } from 'react';
import QRCode from 'qrcode';
import {
  Check,
  CheckCircle2,
  Copy,
  Plus,
  QrCode,
  Radio,
  RotateCcw,
  Smartphone,
  Trash2,
  Trophy,
  Users,
  XCircle,
  Zap,
} from 'lucide-react';
import toast from 'react-hot-toast';
import { recordPlayZoneOutcome, RecordGameOutcomeResult } from '../playZoneStorage';
import {
  createTableChallengeRoom,
  fetchTableChallengeRoomState,
  ILiveTableRoom,
  joinTableChallengeRoom,
  startTableChallengeRoom,
  submitTableChallengeAnswer,
} from '../playZoneApi';

interface TableChallengeGameProps {
  tenantId?: string;
  tableNumber?: string;
  initialRoomCode?: string;
  playerNameDefault?: string;
  onOutcome?: (result: RecordGameOutcomeResult) => void;
}

interface Player {
  id: string;
  name: string;
  score: number;
}

interface QuickChallengePrompt {
  q: string;
  options: string[];
  answer: number;
}

const RAPID_TRIVIA: QuickChallengePrompt[] = [
  { q: 'Which spice is known as the "Queen of Spices"?', options: ['Cardamom', 'Turmeric', 'Mustard'], answer: 0 },
  { q: 'Tiramisu is a coffee-flavored dessert from:', options: ['France', 'Italy', 'Spain'], answer: 1 },
  { q: 'Main ingredient in Hummus is:', options: ['Lentils', 'Chickpeas', 'Potatoes'], answer: 1 },
  { q: 'Which rice is longest-grained and aromatic for Biryani?', options: ['Basmati', 'Arborio', 'Jasmine'], answer: 0 },
  { q: 'Wasabi is traditionally served alongside:', options: ['Tacos', 'Sushi', 'Ramen'], answer: 1 },
  { q: 'Paneer is freshly curdled:', options: ['Soybean milk', 'Dairy milk cheese', 'Coconut cream'], answer: 1 },
  { q: 'Which fruit turns sour dishes tangy in South Indian cooking?', options: ['Tamarind', 'Papaya', 'Guava'], answer: 0 },
  { q: 'Croissants are famous French pastries made with lots of:', options: ['Yogurt', 'Butter', 'Olive oil'], answer: 1 },
];

export const TableChallengeGame: React.FC<TableChallengeGameProps> = ({
  tenantId,
  tableNumber,
  initialRoomCode,
  playerNameDefault,
  onOutcome,
}) => {
  const [playMode, setPlayMode] = useState<'pass' | 'live'>(initialRoomCode ? 'live' : 'pass');

  // ── Mode A: Pass & Play (Single Phone at Table) ─────────────────────────────
  const [players, setPlayers] = useState<Player[]>([
    { id: 'p1', name: 'Player 1', score: 0 },
    { id: 'p2', name: 'Player 2', score: 0 },
  ]);
  const [newPlayerName, setNewPlayerName] = useState('');
  const [challengeType, setChallengeType] = useState<'tap' | 'trivia'>('trivia');
  const [phase, setPhase] = useState<'lobby' | 'ready' | 'active' | 'summary'>('lobby');
  const [turnIndex, setTurnIndex] = useState(0);
  const [timeLeftMs, setTimeLeftMs] = useState(5000);
  const [taps, setTaps] = useState(0);
  const [prompt, setPrompt] = useState<QuickChallengePrompt>(RAPID_TRIVIA[0]);

  const addPlayer = () => {
    const clean = newPlayerName.trim();
    if (!clean || players.length >= 6) return;
    setPlayers((p) => [...p, { id: `p-${Date.now()}`, name: clean, score: 0 }]);
    setNewPlayerName('');
  };

  const removePlayer = (id: string) => {
    if (players.length <= 2) return;
    setPlayers((p) => p.filter((pl) => pl.id !== id));
  };

  const startMatch = () => {
    setPlayers((p) => p.map((pl) => ({ ...pl, score: 0 })));
    setTurnIndex(0);
    setPrompt(RAPID_TRIVIA[0]);
    setPhase('ready');
  };

  const startTurn = () => {
    setTaps(0);
    setTimeLeftMs(challengeType === 'tap' ? 5000 : 10000);
    setPrompt(RAPID_TRIVIA[(turnIndex + Math.floor(Math.random() * RAPID_TRIVIA.length)) % RAPID_TRIVIA.length]);
    setPhase('active');
  };

  const finishTurn = (earnedPoints: number) => {
    const updated = players.map((pl, idx) => (idx === turnIndex ? { ...pl, score: earnedPoints } : pl));
    setPlayers(updated);

    if (turnIndex + 1 < updated.length) {
      setTurnIndex((i) => i + 1);
      setPhase('ready');
    } else {
      setPhase('summary');
      const topScore = Math.max(...updated.map((u) => u.score), 0);
      const outcome = recordPlayZoneOutcome({
        gameId: 'table-challenge',
        gameScore: topScore,
        basePoints: 10,
        reason: `Completed Table Challenge (${updated.length} players)`,
        isWin: true,
        isQuickTimed: true,
      });
      onOutcome?.(outcome);
    }
  };

  useEffect(() => {
    if (playMode !== 'pass' || phase !== 'active') return;
    const interval = setInterval(() => {
      setTimeLeftMs((prev) => {
        if (prev <= 100) {
          clearInterval(interval);
          if (challengeType === 'tap') finishTurn(taps);
          else finishTurn(0);
          return 0;
        }
        return prev - 100;
      });
    }, 100);
    return () => clearInterval(interval);
  }, [playMode, phase, challengeType, taps]);

  const sortedLeaderboard = [...players].sort((a, b) => b.score - a.score);
  const currentPlayer = players[turnIndex];

  // ── Mode B: Live Cross-Device Table Room ───────────────────────────────────
  const [liveName, setLiveName] = useState(playerNameDefault || '');
  const [joinCodeInput, setJoinCodeInput] = useState((initialRoomCode || '').toUpperCase());
  const [liveRoom, setLiveRoom] = useState<ILiveTableRoom | null>(null);
  const [myPlayerId, setMyPlayerId] = useState('');
  const [mySeatToken, setMySeatToken] = useState('');
  const [liveBusy, setLiveBusy] = useState(false);
  const [liveError, setLiveError] = useState<string | null>(null);
  const [showInviteQr, setShowInviteQr] = useState(false);
  const [inviteQrUrl, setInviteQrUrl] = useState('');
  const [copiedInvite, setCopiedInvite] = useState(false);

  const [liveQIndex, setLiveQIndex] = useState(0);
  const [liveAnswerResult, setLiveAnswerResult] = useState<{
    selectedIndex: number;
    isCorrect: boolean;
    correctIndex: number;
    fact: string;
    pointsAdded: number;
  } | null>(null);
  const questionStartMsRef = useRef<number>(Date.now());
  const lastMatchNumberRef = useRef<number>(1);
  const recordedMatchRef = useRef<number>(0);

  const inviteUrl =
    liveRoom?.roomCode && tenantId
      ? `${window.location.origin}/customer/restaurant/${encodeURIComponent(
          tenantId
        )}/play-zone?room=${encodeURIComponent(liveRoom.roomCode)}${
          tableNumber ? `&table=${encodeURIComponent(tableNumber)}` : ''
        }`
      : '';

  useEffect(() => {
    if (!showInviteQr || !inviteUrl) return;
    let active = true;
    QRCode.toDataURL(inviteUrl, { width: 180, margin: 1 })
      .then((url) => {
        if (active) setInviteQrUrl(url);
      })
      .catch(() => {});
    return () => {
      active = false;
    };
  }, [showInviteQr, inviteUrl]);

  // Poll live room state every 1.6s when visible
  useEffect(() => {
    if (playMode !== 'live' || !liveRoom?.roomCode) return;
    let cancelled = false;
    const poll = async () => {
      if (document.hidden) return;
      const latest = await fetchTableChallengeRoomState(liveRoom.roomCode, liveRoom.tenantId || tenantId);
      if (cancelled || !latest) return;

      if (latest.matchNumber !== lastMatchNumberRef.current) {
        lastMatchNumberRef.current = latest.matchNumber;
        setLiveQIndex(0);
        setLiveAnswerResult(null);
        questionStartMsRef.current = Date.now();
      }
      setLiveRoom(latest);
    };

    const timer = setInterval(poll, 1600);
    return () => {
      cancelled = true;
      clearInterval(timer);
    };
  }, [playMode, liveRoom?.roomCode, liveRoom?.tenantId, tenantId]);

  // Award Spiral Points once per completed live multiplayer match
  useEffect(() => {
    if (
      playMode !== 'live' ||
      !liveRoom ||
      liveRoom.status !== 'finished' ||
      !myPlayerId ||
      recordedMatchRef.current === liveRoom.matchNumber
    ) {
      return;
    }
    recordedMatchRef.current = liveRoom.matchNumber;
    const me = liveRoom.players.find((p) => p.playerId === myPlayerId);
    const isTop = liveRoom.players[0]?.playerId === myPlayerId;
    if (me) {
      const outcome = recordPlayZoneOutcome({
        gameId: 'table-challenge',
        gameScore: Math.min(500, me.score),
        basePoints: 10,
        reason: isTop
          ? `Won Live Table Room ${liveRoom.roomCode}`
          : `Played Live Table Room ${liveRoom.roomCode}`,
        isWin: isTop,
        isQuickTimed: true,
      });
      onOutcome?.(outcome);
    }
  }, [playMode, liveRoom, myPlayerId, onOutcome]);

  const handleCreateLiveRoom = async () => {
    setLiveError(null);
    setLiveBusy(true);
    try {
      const res = await createTableChallengeRoom({
        tenantId,
        tableNumber,
        playerName: liveName.trim() || 'Host Diner',
      });
      lastMatchNumberRef.current = res.room.matchNumber;
      setLiveRoom(res.room);
      setMyPlayerId(res.playerId);
      setMySeatToken(res.seatToken);
      setLiveQIndex(0);
      setLiveAnswerResult(null);
    } catch (err: any) {
      setLiveError(err?.message || 'Failed to create room.');
    } finally {
      setLiveBusy(false);
    }
  };

  const handleJoinLiveRoom = async () => {
    const code = joinCodeInput.trim().toUpperCase();
    if (code.length < 4) {
      setLiveError('Enter the 4-character Room Code shared by your table.');
      return;
    }
    setLiveError(null);
    setLiveBusy(true);
    try {
      const res = await joinTableChallengeRoom({
        tenantId,
        roomCode: code,
        playerName: liveName.trim() || 'Table Guest',
      });
      lastMatchNumberRef.current = res.room.matchNumber;
      setLiveRoom(res.room);
      setMyPlayerId(res.playerId);
      setMySeatToken(res.seatToken);
      setLiveQIndex(0);
      setLiveAnswerResult(null);
      questionStartMsRef.current = Date.now();
    } catch (err: any) {
      setLiveError(err?.message || 'Failed to join room.');
    } finally {
      setLiveBusy(false);
    }
  };

  const handleStartLiveMatch = async () => {
    if (!mySeatToken) return;
    setLiveBusy(true);
    setLiveError(null);
    try {
      const updated = await startTableChallengeRoom(mySeatToken);
      lastMatchNumberRef.current = updated.matchNumber;
      setLiveRoom(updated);
      setLiveQIndex(0);
      setLiveAnswerResult(null);
      questionStartMsRef.current = Date.now();
    } catch (err: any) {
      setLiveError(err?.message || 'Could not start match.');
    } finally {
      setLiveBusy(false);
    }
  };

  const handleSubmitLiveAnswer = async (selectedIndex: number) => {
    if (!mySeatToken || liveAnswerResult || !liveRoom) return;
    setLiveBusy(true);
    try {
      const elapsedMs = Date.now() - questionStartMsRef.current;
      const res = await submitTableChallengeAnswer({
        seatToken: mySeatToken,
        questionIndex: liveQIndex,
        selectedIndex,
        elapsedMs,
      });
      setLiveAnswerResult({
        selectedIndex,
        isCorrect: res.isCorrect,
        correctIndex: res.correctIndex,
        fact: res.fact,
        pointsAdded: res.pointsAdded,
      });
      setLiveRoom(res.room);
    } catch (err: any) {
      setLiveError(err?.message || 'Could not submit answer.');
    } finally {
      setLiveBusy(false);
    }
  };

  const meInRoom = liveRoom?.players.find((p) => p.playerId === myPlayerId);
  const myFinishedAll = Boolean(liveRoom && meInRoom && meInRoom.answeredCount >= liveRoom.questions.length);

  return (
    <div className="space-y-4 text-left">
      {/* Mode Switcher */}
      <div className="grid grid-cols-2 gap-1.5 bg-[#F3F4F6] p-1 rounded-xl border border-[#E5E7EB]">
        <button
          type="button"
          onClick={() => setPlayMode('pass')}
          className={`py-2 px-2 rounded-lg text-xs font-extrabold flex items-center justify-center gap-1.5 cursor-pointer transition-all ${
            playMode === 'pass' ? 'bg-white text-[#111827] shadow-xs' : 'text-[#6B7280]'
          }`}
        >
          <Smartphone className="w-3.5 h-3.5 text-[#16A34A]" />
          <span>1 Phone (Pass &amp; Play)</span>
        </button>
        <button
          type="button"
          onClick={() => setPlayMode('live')}
          className={`py-2 px-2 rounded-lg text-xs font-extrabold flex items-center justify-center gap-1.5 cursor-pointer transition-all ${
            playMode === 'live' ? 'bg-white text-[#111827] shadow-xs' : 'text-[#6B7280]'
          }`}
        >
          <Radio className="w-3.5 h-3.5 text-orange-600" />
          <span>Multi-Phone Room</span>
        </button>
      </div>

      {/* ────────────────── PASS & PLAY MODE ────────────────── */}
      {playMode === 'pass' && (
        <>
          <div className="flex items-center justify-between gap-2">
            <div className="flex items-center gap-1.5 text-xs font-extrabold text-[#111827]">
              <Users className="w-4 h-4 text-[#16A34A]" />
              <span>{tableNumber ? `Table ${tableNumber} Challenge` : 'Pass & Play Table Challenge'}</span>
            </div>
            {phase !== 'lobby' && (
              <button
                type="button"
                onClick={() => setPhase('lobby')}
                className="text-xs font-bold text-[#6B7280] hover:text-[#111827] flex items-center gap-1 cursor-pointer"
              >
                <RotateCcw className="w-3.5 h-3.5" />
                <span>Setup</span>
              </button>
            )}
          </div>

          {phase === 'lobby' && (
            <div className="space-y-3">
              <div className="grid grid-cols-2 gap-2">
                <button
                  type="button"
                  onClick={() => setChallengeType('trivia')}
                  className={`p-3 rounded-xl border-2 text-left transition-all cursor-pointer ${
                    challengeType === 'trivia'
                      ? 'border-[#16A34A] bg-[#F0FDF4]'
                      : 'border-[#E5E7EB] bg-white'
                  }`}
                >
                  <span className="text-xs font-extrabold text-[#111827] block">⚡ Rapid Trivia</span>
                  <span className="text-[10px] text-[#6B7280]">Fast food quiz per diner</span>
                </button>
                <button
                  type="button"
                  onClick={() => setChallengeType('tap')}
                  className={`p-3 rounded-xl border-2 text-left transition-all cursor-pointer ${
                    challengeType === 'tap'
                      ? 'border-[#16A34A] bg-[#F0FDF4]'
                      : 'border-[#E5E7EB] bg-white'
                  }`}
                >
                  <span className="text-xs font-extrabold text-[#111827] block">🔥 5s Tap Sprint</span>
                  <span className="text-[10px] text-[#6B7280]">Fastest fingers at table</span>
                </button>
              </div>

              <div className="bg-[#FAF8F5] border border-[#E5E7EB] rounded-2xl p-3 space-y-2">
                <span className="text-[11px] font-bold text-[#6B7280] uppercase block">
                  Table Players ({players.length}/6)
                </span>
                <div className="space-y-1.5">
                  {players.map((p, i) => (
                    <div key={p.id} className="flex items-center gap-2">
                      <input
                        type="text"
                        value={p.name}
                        maxLength={18}
                        onChange={(e) =>
                          setPlayers((prev) =>
                            prev.map((item) => (item.id === p.id ? { ...item, name: e.target.value } : item))
                          )
                        }
                        placeholder={`Player ${i + 1}`}
                        className="flex-1 px-2.5 py-1.5 rounded-lg border border-[#E5E7EB] bg-white text-xs font-bold text-[#111827]"
                      />
                      {players.length > 2 && (
                        <button
                          type="button"
                          onClick={() => removePlayer(p.id)}
                          className="p-1.5 text-[#6B7280] hover:text-rose-600 cursor-pointer"
                          aria-label={`Remove ${p.name}`}
                        >
                          <Trash2 className="w-3.5 h-3.5" />
                        </button>
                      )}
                    </div>
                  ))}
                </div>

                {players.length < 6 && (
                  <div className="flex items-center gap-1.5 pt-1">
                    <input
                      type="text"
                      value={newPlayerName}
                      maxLength={18}
                      onChange={(e) => setNewPlayerName(e.target.value)}
                      onKeyDown={(e) => e.key === 'Enter' && addPlayer()}
                      placeholder="Add friend's name..."
                      className="flex-1 px-2.5 py-1.5 rounded-lg border border-[#E5E7EB] bg-white text-xs"
                    />
                    <button
                      type="button"
                      onClick={addPlayer}
                      className="px-3 py-1.5 rounded-lg bg-[#111827] text-white text-xs font-bold flex items-center gap-1 cursor-pointer"
                    >
                      <Plus className="w-3.5 h-3.5" />
                      <span>Add</span>
                    </button>
                  </div>
                )}
              </div>

              <button
                type="button"
                onClick={startMatch}
                className="w-full py-2.5 rounded-xl bg-[#16A34A] hover:bg-[#166534] text-white text-xs font-extrabold shadow-xs cursor-pointer"
              >
                Start Table Challenge →
              </button>
            </div>
          )}

          {phase === 'ready' && currentPlayer && (
            <div className="bg-[#FAF8F5] border border-[#E5E7EB] rounded-2xl p-6 text-center space-y-3">
              <p className="text-xs font-bold text-[#6B7280] uppercase">Pass phone to</p>
              <h4 className="text-xl font-black text-[#111827]">{currentPlayer.name}</h4>
              <p className="text-xs text-[#6B7280]">
                {challengeType === 'tap'
                  ? 'Tap the chef bell as fast as you can in 5 seconds!'
                  : 'Answer fast! Remaining time becomes your bonus score.'}
              </p>
              <button
                type="button"
                onClick={startTurn}
                className="px-5 py-2.5 rounded-xl bg-[#16A34A] hover:bg-[#166534] text-white text-xs font-extrabold inline-flex items-center gap-1.5 cursor-pointer"
              >
                <Zap className="w-4 h-4" />
                <span>I'm Ready! Go</span>
              </button>
            </div>
          )}

          {phase === 'active' && currentPlayer && (
            <div className="bg-white border-2 border-[#16A34A] rounded-2xl p-4 space-y-3 text-center">
              <div className="flex items-center justify-between text-xs font-extrabold">
                <span className="text-[#111827]">{currentPlayer.name}'s Turn</span>
                <span className="px-2 py-0.5 rounded-full bg-amber-100 text-amber-800 tabular-nums">
                  {(timeLeftMs / 1000).toFixed(1)}s
                </span>
              </div>

              {challengeType === 'tap' ? (
                <button
                  type="button"
                  onClick={() => setTaps((t) => t + 1)}
                  className="w-full py-8 rounded-2xl bg-gradient-to-br from-[#16A34A] to-[#15803D] active:scale-95 text-white flex flex-col items-center justify-center gap-1 shadow-md cursor-pointer select-none"
                >
                  <span className="text-4xl">🛎️</span>
                  <span className="text-2xl font-black tabular-nums">{taps}</span>
                  <span className="text-[11px] font-bold opacity-90">TAP FAST!</span>
                </button>
              ) : (
                <div className="space-y-2.5 text-left">
                  <p className="text-sm font-extrabold text-[#111827]">{prompt.q}</p>
                  <div className="space-y-1.5">
                    {prompt.options.map((opt, idx) => (
                      <button
                        key={idx}
                        type="button"
                        onClick={() => {
                          const earned = idx === prompt.answer ? Math.max(20, Math.round(timeLeftMs / 100)) : 0;
                          finishTurn(earned);
                        }}
                        className="w-full p-2.5 rounded-xl border border-[#E5E7EB] hover:border-[#16A34A] hover:bg-[#F0FDF4] text-xs font-bold text-[#111827] cursor-pointer"
                      >
                        {opt}
                      </button>
                    ))}
                  </div>
                </div>
              )}
            </div>
          )}

          {phase === 'summary' && (
            <div className="bg-[#FAF8F5] border border-[#E5E7EB] rounded-2xl p-4 space-y-3">
              <div className="flex items-center justify-center gap-2 text-amber-700 font-black text-sm">
                <Trophy className="w-5 h-5 text-amber-500" />
                <span>{sortedLeaderboard[0]?.name} Wins the Table!</span>
              </div>

              <div className="space-y-1.5">
                {sortedLeaderboard.map((pl, idx) => (
                  <div
                    key={pl.id}
                    className={`flex items-center justify-between px-3 py-2 rounded-xl border text-xs font-bold ${
                      idx === 0 ? 'bg-amber-50 border-amber-300 text-amber-950' : 'bg-white border-[#E5E7EB] text-[#111827]'
                    }`}
                  >
                    <span>
                      #{idx + 1} {pl.name}
                    </span>
                    <span className="font-black tabular-nums">{pl.score} pts</span>
                  </div>
                ))}
              </div>

              <button
                type="button"
                onClick={startMatch}
                className="w-full py-2.5 rounded-xl bg-[#16A34A] hover:bg-[#166534] text-white text-xs font-extrabold cursor-pointer"
              >
                Rematch Same Players
              </button>
            </div>
          )}
        </>
      )}

      {/* ────────────────── LIVE MULTI-PHONE ROOM MODE ────────────────── */}
      {playMode === 'live' && (
        <div className="space-y-3">
          {!liveRoom ? (
            <div className="space-y-3 bg-[#FAF8F5] border border-[#E5E7EB] rounded-2xl p-4">
              <div className="space-y-1">
                <label className="text-[11px] font-bold text-[#6B7280] uppercase block">
                  Your Name at the Table
                </label>
                <input
                  type="text"
                  maxLength={20}
                  value={liveName}
                  onChange={(e) => setLiveName(e.target.value)}
                  placeholder="e.g. Priya, Rahul..."
                  className="w-full px-3 py-2 rounded-xl border border-[#E5E7EB] bg-white text-xs font-bold text-[#111827]"
                />
              </div>

              {liveError && (
                <div className="p-2.5 rounded-xl bg-rose-50 border border-rose-200 text-rose-700 text-xs font-bold">
                  {liveError}
                </div>
              )}

              <button
                type="button"
                onClick={handleCreateLiveRoom}
                disabled={liveBusy}
                className="w-full py-2.5 rounded-xl bg-[#16A34A] hover:bg-[#166534] text-white text-xs font-extrabold disabled:opacity-60 cursor-pointer"
              >
                {liveBusy ? 'Creating Room...' : 'Create Table Room (Host)'}
              </button>

              <div className="flex items-center gap-2 text-[10px] font-bold text-[#6B7280] uppercase">
                <span className="h-px bg-[#E5E7EB] flex-1" />
                <span>OR Join Friend's Room</span>
                <span className="h-px bg-[#E5E7EB] flex-1" />
              </div>

              <div className="flex items-center gap-2">
                <input
                  type="text"
                  maxLength={8}
                  value={joinCodeInput}
                  onChange={(e) => setJoinCodeInput(e.target.value.toUpperCase())}
                  placeholder="Room Code (e.g. K4P9)"
                  className="flex-1 px-3 py-2 rounded-xl border border-[#E5E7EB] bg-white text-xs font-mono font-black uppercase text-[#111827]"
                />
                <button
                  type="button"
                  onClick={handleJoinLiveRoom}
                  disabled={liveBusy || joinCodeInput.trim().length < 4}
                  className="px-4 py-2 rounded-xl bg-[#111827] hover:bg-black text-white text-xs font-extrabold disabled:opacity-50 cursor-pointer"
                >
                  Join
                </button>
              </div>
            </div>
          ) : (
            <div className="space-y-3">
              {/* Room Header */}
              <div className="p-3 rounded-2xl bg-[#FAF8F5] border border-[#E5E7EB] flex items-center justify-between gap-2 flex-wrap">
                <div>
                  <span className="text-[10px] font-bold text-[#6B7280] uppercase block">
                    Live Room Code {liveRoom.tableNumber ? `· Table ${liveRoom.tableNumber}` : ''}
                  </span>
                  <span className="text-lg font-mono font-black text-[#16A34A] tracking-widest">
                    {liveRoom.roomCode}
                  </span>
                </div>
                <div className="flex items-center gap-1.5">
                  <button
                    type="button"
                    onClick={async () => {
                      try {
                        await navigator.clipboard.writeText(inviteUrl || liveRoom.roomCode);
                        setCopiedInvite(true);
                        toast.success('Invite link copied!');
                        setTimeout(() => setCopiedInvite(false), 2000);
                      } catch {
                        toast.error('Copy failed.');
                      }
                    }}
                    className="px-2.5 py-1.5 rounded-lg bg-white border border-[#E5E7EB] text-[11px] font-bold text-[#111827] flex items-center gap-1 cursor-pointer"
                  >
                    {copiedInvite ? <Check className="w-3.5 h-3.5 text-emerald-600" /> : <Copy className="w-3.5 h-3.5" />}
                    <span>{copiedInvite ? 'Copied' : 'Invite'}</span>
                  </button>
                  <button
                    type="button"
                    onClick={() => setShowInviteQr((s) => !s)}
                    className="px-2.5 py-1.5 rounded-lg bg-white border border-[#E5E7EB] text-[11px] font-bold text-[#111827] flex items-center gap-1 cursor-pointer"
                  >
                    <QrCode className="w-3.5 h-3.5 text-[#16A34A]" />
                    <span>QR</span>
                  </button>
                  <button
                    type="button"
                    onClick={() => {
                      setLiveRoom(null);
                      setMyPlayerId('');
                      setMySeatToken('');
                    }}
                    className="px-2 py-1.5 rounded-lg bg-white border border-[#E5E7EB] text-[11px] font-bold text-[#6B7280] cursor-pointer"
                  >
                    Leave
                  </button>
                </div>
              </div>

              {showInviteQr && inviteQrUrl && (
                <div className="p-3 rounded-2xl bg-white border border-[#E5E7EB] text-center space-y-1.5">
                  <img src={inviteQrUrl} alt="Join Table Challenge QR" className="w-36 h-36 mx-auto rounded-xl" />
                  <p className="text-[11px] text-[#6B7280] font-semibold">
                    Friends scan this QR or enter code <strong>{liveRoom.roomCode}</strong> on their phone.
                  </p>
                </div>
              )}

              {/* Live Room Status: Lobby */}
              {liveRoom.status === 'lobby' && (
                <div className="space-y-3 bg-white border border-[#E5E7EB] rounded-2xl p-4">
                  <div className="flex items-center justify-between">
                    <span className="text-xs font-extrabold text-[#111827]">
                      Players Joined ({liveRoom.players.length}/8)
                    </span>
                    <span className="text-[10px] font-bold text-emerald-700 bg-emerald-50 px-2 py-0.5 rounded-full">
                      Live Sync
                    </span>
                  </div>
                  <div className="space-y-1.5">
                    {liveRoom.players.map((pl) => (
                      <div
                        key={pl.playerId}
                        className="px-3 py-2 rounded-xl bg-[#FAF8F5] border border-[#E5E7EB] flex items-center justify-between text-xs font-bold"
                      >
                        <span>
                          {pl.name} {pl.playerId === myPlayerId ? '(You)' : ''}
                        </span>
                        {pl.isHost && (
                          <span className="px-2 py-0.5 rounded bg-emerald-100 text-emerald-800 text-[10px] font-extrabold">
                            Host
                          </span>
                        )}
                      </div>
                    ))}
                  </div>

                  {meInRoom?.isHost ? (
                    <button
                      type="button"
                      onClick={handleStartLiveMatch}
                      disabled={liveBusy}
                      className="w-full py-2.5 rounded-xl bg-[#16A34A] hover:bg-[#166534] text-white text-xs font-extrabold cursor-pointer"
                    >
                      {liveBusy ? 'Starting...' : 'Start 5-Question Food Battle →'}
                    </button>
                  ) : (
                    <p className="text-center text-xs font-semibold text-[#6B7280] py-1">
                      Waiting for Host to start the match...
                    </p>
                  )}
                </div>
              )}

              {/* Live Room Status: Active */}
              {liveRoom.status === 'active' && (
                <div className="space-y-3">
                  {/* Live Mini Scoreboard */}
                  <div className="flex items-center gap-1.5 overflow-x-auto pb-1">
                    {liveRoom.players.map((pl) => (
                      <div
                        key={pl.playerId}
                        className={`px-2.5 py-1.5 rounded-xl border text-[11px] shrink-0 ${
                          pl.playerId === myPlayerId
                            ? 'bg-emerald-50 border-emerald-300 text-emerald-950 font-extrabold'
                            : 'bg-white border-[#E5E7EB] text-[#111827] font-bold'
                        }`}
                      >
                        {pl.name}: <span className="font-mono">{pl.score}</span> ({pl.answeredCount}/{liveRoom.questions.length})
                      </div>
                    ))}
                  </div>

                  {myFinishedAll ? (
                    <div className="p-5 rounded-2xl bg-[#FAF8F5] border border-[#E5E7EB] text-center space-y-2">
                      <Trophy className="w-7 h-7 text-amber-500 mx-auto" />
                      <p className="text-sm font-black text-[#111827]">
                        You finished! Score: {meInRoom?.score} pts
                      </p>
                      <p className="text-xs text-[#6B7280]">
                        Waiting for other diners at the table to finish their questions...
                      </p>
                    </div>
                  ) : (
                    liveRoom.questions[liveQIndex] && (
                      <div className="bg-white border border-[#E5E7EB] rounded-2xl p-4 space-y-3">
                        <div className="flex items-center justify-between text-[11px] font-bold text-[#6B7280]">
                          <span className="px-2 py-0.5 rounded-full bg-amber-100 text-amber-800 uppercase text-[10px] font-extrabold">
                            {liveRoom.questions[liveQIndex].category}
                          </span>
                          <span>
                            Question {liveQIndex + 1}/{liveRoom.questions.length}
                          </span>
                        </div>
                        <p className="text-sm font-extrabold text-[#111827]">
                          {liveRoom.questions[liveQIndex].question}
                        </p>

                        <div className="space-y-1.5">
                          {liveRoom.questions[liveQIndex].options.map((opt, idx) => {
                            const revealed = liveAnswerResult !== null;
                            const isSelected = liveAnswerResult?.selectedIndex === idx;
                            const isCorrect = liveAnswerResult?.correctIndex === idx;

                            let cls = 'bg-white border-[#E5E7EB] hover:border-[#16A34A] text-[#111827]';
                            if (revealed) {
                              if (isCorrect) cls = 'bg-emerald-50 border-emerald-500 text-emerald-900';
                              else if (isSelected) cls = 'bg-rose-50 border-rose-500 text-rose-900';
                              else cls = 'bg-white border-[#E5E7EB] opacity-65';
                            }

                            return (
                              <button
                                key={idx}
                                type="button"
                                disabled={revealed || liveBusy}
                                onClick={() => handleSubmitLiveAnswer(idx)}
                                className={`w-full p-2.5 rounded-xl border-2 text-left text-xs font-bold flex items-center justify-between cursor-pointer ${cls}`}
                              >
                                <span>{opt}</span>
                                {revealed && isCorrect && <CheckCircle2 className="w-4 h-4 text-emerald-600 shrink-0" />}
                                {revealed && isSelected && !isCorrect && <XCircle className="w-4 h-4 text-rose-600 shrink-0" />}
                              </button>
                            );
                          })}
                        </div>

                        {liveAnswerResult && (
                          <div className="bg-emerald-50 border border-emerald-200 rounded-xl p-3 flex items-center justify-between gap-2">
                            <div className="space-y-0.5">
                              <span className="text-xs font-black text-emerald-900 block">
                                {liveAnswerResult.isCorrect
                                  ? `Correct! +${liveAnswerResult.pointsAdded} pts`
                                  : 'Not quite! +0 pts'}
                              </span>
                              <p className="text-[11px] text-emerald-800">{liveAnswerResult.fact}</p>
                            </div>
                            <button
                              type="button"
                              onClick={() => {
                                if (liveQIndex + 1 < liveRoom.questions.length) {
                                  setLiveQIndex((i) => i + 1);
                                  setLiveAnswerResult(null);
                                  questionStartMsRef.current = Date.now();
                                } else {
                                  setLiveAnswerResult(null);
                                }
                              }}
                              className="px-3 py-1.5 rounded-lg bg-[#16A34A] text-white text-xs font-extrabold shrink-0 cursor-pointer"
                            >
                              {liveQIndex + 1 < liveRoom.questions.length ? 'Next →' : 'Results'}
                            </button>
                          </div>
                        )}
                      </div>
                    )
                  )}
                </div>
              )}

              {/* Live Room Status: Finished Leaderboard */}
              {liveRoom.status === 'finished' && (
                <div className="bg-[#FAF8F5] border border-[#E5E7EB] rounded-2xl p-4 space-y-3">
                  <div className="flex items-center justify-center gap-2 text-amber-700 font-black text-sm">
                    <Trophy className="w-5 h-5 text-amber-500" />
                    <span>
                      {liveRoom.players[0]?.name} Wins Table Challenge!
                    </span>
                  </div>
                  <div className="space-y-1.5">
                    {liveRoom.players.map((pl, idx) => (
                      <div
                        key={pl.playerId}
                        className={`px-3 py-2 rounded-xl border flex items-center justify-between text-xs font-bold ${
                          idx === 0
                            ? 'bg-amber-50 border-amber-300 text-amber-950'
                            : pl.playerId === myPlayerId
                            ? 'bg-emerald-50 border-emerald-300 text-emerald-950'
                            : 'bg-white border-[#E5E7EB] text-[#111827]'
                        }`}
                      >
                        <span>
                          #{idx + 1} {pl.name} {pl.playerId === myPlayerId ? '(You)' : ''}
                        </span>
                        <span className="font-mono font-black">{pl.score} pts</span>
                      </div>
                    ))}
                  </div>
                  {meInRoom?.isHost && (
                    <button
                      type="button"
                      onClick={handleStartLiveMatch}
                      disabled={liveBusy}
                      className="w-full py-2.5 rounded-xl bg-[#16A34A] hover:bg-[#166534] text-white text-xs font-extrabold cursor-pointer"
                    >
                      Play Rematch
                    </button>
                  )}
                </div>
              )}
            </div>
          )}
        </div>
      )}
    </div>
  );
};

export default TableChallengeGame;
