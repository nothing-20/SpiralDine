import React, { useEffect, useState } from 'react';
import { Plus, RotateCcw, Trash2, Trophy, Users, Zap } from 'lucide-react';
import { recordPlayZoneOutcome, RecordGameOutcomeResult } from '../playZoneStorage';

interface TableChallengeGameProps {
  tableNumber?: string;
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

export const TableChallengeGame: React.FC<TableChallengeGameProps> = ({ tableNumber, onOutcome }) => {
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
    if (phase !== 'active') return;
    const interval = setInterval(() => {
      setTimeLeftMs((prev) => {
        if (prev <= 100) {
          clearInterval(interval);
          if (challengeType === 'tap') {
            finishTurn(taps);
          } else {
            finishTurn(0);
          }
          return 0;
        }
        return prev - 100;
      });
    }, 100);
    return () => clearInterval(interval);
  }, [phase, challengeType, taps]);

  const sortedLeaderboard = [...players].sort((a, b) => b.score - a.score);
  const currentPlayer = players[turnIndex];

  return (
    <div className="space-y-4 text-left">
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

          {/* Players list */}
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
            <span>
              {sortedLeaderboard[0]?.name} Wins the Table!
            </span>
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
    </div>
  );
};

export default TableChallengeGame;
