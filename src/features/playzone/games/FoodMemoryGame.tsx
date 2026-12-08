import React, { useEffect, useState } from 'react';
import { RotateCcw, Timer } from 'lucide-react';
import { recordPlayZoneOutcome, RecordGameOutcomeResult } from '../playZoneStorage';

interface FoodMemoryGameProps {
  onOutcome?: (result: RecordGameOutcomeResult) => void;
}

type LevelKey = 'easy' | 'medium' | 'hard';

const LEVEL_CONFIG: Record<LevelKey, { label: string; pairs: number; colsClass: string; targetSec: number }> = {
  easy: { label: 'Easy (4×3)', pairs: 6, colsClass: 'grid-cols-4', targetSec: 30 },
  medium: { label: 'Medium (4×4)', pairs: 8, colsClass: 'grid-cols-4', targetSec: 45 },
  hard: { label: 'Hard (5×4)', pairs: 10, colsClass: 'grid-cols-5', targetSec: 65 },
};

const FOOD_ICONS = ['🍕', '🍔', '🌮', '🍣', '🍜', '🧁', '🍩', '🥟', '🍛', '🍦'];

interface MemoryCard {
  uid: number;
  icon: string;
  flipped: boolean;
  matched: boolean;
}

function buildDeck(pairs: number): MemoryCard[] {
  const chosen = FOOD_ICONS.slice(0, pairs);
  const doubled = [...chosen, ...chosen];
  for (let i = doubled.length - 1; i > 0; i--) {
    const j = Math.floor(Math.random() * (i + 1));
    [doubled[i], doubled[j]] = [doubled[j], doubled[i]];
  }
  return doubled.map((icon, idx) => ({
    uid: idx,
    icon,
    flipped: false,
    matched: false,
  }));
}

export const FoodMemoryGame: React.FC<FoodMemoryGameProps> = ({ onOutcome }) => {
  const [level, setLevel] = useState<LevelKey>('easy');
  const [cards, setCards] = useState<MemoryCard[]>(() => buildDeck(LEVEL_CONFIG.easy.pairs));
  const [selected, setSelected] = useState<number[]>([]);
  const [moves, setMoves] = useState(0);
  const [elapsedSec, setElapsedSec] = useState(0);
  const [running, setRunning] = useState(false);
  const [completed, setCompleted] = useState(false);
  const [locked, setLocked] = useState(false);

  const resetGame = (nextLevel: LevelKey = level) => {
    setLevel(nextLevel);
    setCards(buildDeck(LEVEL_CONFIG[nextLevel].pairs));
    setSelected([]);
    setMoves(0);
    setElapsedSec(0);
    setRunning(false);
    setCompleted(false);
    setLocked(false);
  };

  useEffect(() => {
    if (!running || completed) return;
    const id = setInterval(() => setElapsedSec((s) => s + 1), 1000);
    return () => clearInterval(id);
  }, [running, completed]);

  const handleCardClick = (uid: number) => {
    if (locked || completed) return;
    const target = cards.find((c) => c.uid === uid);
    if (!target || target.flipped || target.matched) return;

    if (!running) setRunning(true);

    const updatedCards = cards.map((c) => (c.uid === uid ? { ...c, flipped: true } : c));
    setCards(updatedCards);

    const nextSelected = [...selected, uid];
    setSelected(nextSelected);

    if (nextSelected.length === 2) {
      setMoves((m) => m + 1);
      const [firstId, secondId] = nextSelected;
      const firstCard = updatedCards.find((c) => c.uid === firstId);
      const secondCard = updatedCards.find((c) => c.uid === secondId);

      if (firstCard && secondCard && firstCard.icon === secondCard.icon) {
        const matchedDeck = updatedCards.map((c) =>
          c.uid === firstId || c.uid === secondId ? { ...c, matched: true } : c
        );
        setCards(matchedDeck);
        setSelected([]);

        if (matchedDeck.every((c) => c.matched)) {
          setCompleted(true);
          setRunning(false);
          const cfg = LEVEL_CONFIG[level];
          const computedScore = Math.max(100, cfg.pairs * 120 - moves * 10 - elapsedSec * 3);
          const outcome = recordPlayZoneOutcome({
            gameId: 'food-memory',
            gameScore: computedScore,
            basePoints: 10,
            reason: `Completed Food Memory (${cfg.label})`,
            isWin: true,
            isQuickTimed: elapsedSec <= cfg.targetSec,
          });
          onOutcome?.(outcome);
        }
      } else {
        setLocked(true);
        setTimeout(() => {
          setCards((prev) =>
            prev.map((c) =>
              c.uid === firstId || c.uid === secondId ? { ...c, flipped: false } : c
            )
          );
          setSelected([]);
          setLocked(false);
        }, 620);
      }
    }
  };

  const matchedPairs = cards.filter((c) => c.matched).length / 2;
  const totalPairs = LEVEL_CONFIG[level].pairs;

  return (
    <div className="space-y-3.5">
      {/* Level tabs + reset */}
      <div className="flex items-center justify-between gap-2 flex-wrap">
        <div className="inline-flex bg-[#F3F4F6] p-1 rounded-xl border border-[#E5E7EB]">
          {(Object.keys(LEVEL_CONFIG) as LevelKey[]).map((key) => (
            <button
              key={key}
              type="button"
              onClick={() => resetGame(key)}
              className={`px-2.5 py-1 rounded-lg text-[11px] font-bold transition-all cursor-pointer ${
                level === key ? 'bg-white text-[#111827] shadow-xs' : 'text-[#6B7280]'
              }`}
            >
              {LEVEL_CONFIG[key].label}
            </button>
          ))}
        </div>

        <button
          type="button"
          onClick={() => resetGame(level)}
          className="px-2.5 py-1 rounded-xl border border-[#E5E7EB] bg-white hover:bg-[#F9FAFB] text-xs font-bold text-[#111827] flex items-center gap-1 cursor-pointer"
        >
          <RotateCcw className="w-3.5 h-3.5" />
          <span>Restart</span>
        </button>
      </div>

      {/* Stats */}
      <div className="grid grid-cols-3 gap-2 text-center text-xs">
        <div className="bg-[#FAF8F5] border border-[#E5E7EB] rounded-xl p-2">
          <span className="text-[10px] font-bold text-[#6B7280] block">MATCHED</span>
          <span className="font-black text-[#111827] tabular-nums">
            {matchedPairs}/{totalPairs}
          </span>
        </div>
        <div className="bg-[#FAF8F5] border border-[#E5E7EB] rounded-xl p-2">
          <span className="text-[10px] font-bold text-[#6B7280] block">MOVES</span>
          <span className="font-black text-[#111827] tabular-nums">{moves}</span>
        </div>
        <div className="bg-[#FAF8F5] border border-[#E5E7EB] rounded-xl p-2">
          <span className="text-[10px] font-bold text-[#6B7280] block">TIME</span>
          <span className="font-black text-[#111827] tabular-nums inline-flex items-center gap-1">
            <Timer className="w-3 h-3 text-[#16A34A]" />
            {elapsedSec}s
          </span>
        </div>
      </div>

      {completed && (
        <div className="p-3 rounded-2xl bg-emerald-50 border border-emerald-200 text-center space-y-1">
          <p className="text-sm font-extrabold text-emerald-900">
            🎉 All {totalPairs} pairs matched in {elapsedSec}s ({moves} moves)!
          </p>
          <p className="text-xs text-emerald-700 font-semibold">
            +10 Spiral Points earned — beat {LEVEL_CONFIG[level].targetSec}s for Quick Thinker badge!
          </p>
        </div>
      )}

      {/* Cards Grid */}
      <div className={`grid ${LEVEL_CONFIG[level].colsClass} gap-2 max-w-[340px] mx-auto`}>
        {cards.map((card) => {
          const isOpen = card.flipped || card.matched;
          return (
            <button
              key={card.uid}
              type="button"
              onClick={() => handleCardClick(card.uid)}
              className={`aspect-square rounded-2xl border-2 text-2xl sm:text-3xl flex items-center justify-center transition-all cursor-pointer active:scale-95 ${
                card.matched
                  ? 'bg-emerald-50 border-emerald-400 shadow-xs'
                  : isOpen
                  ? 'bg-white border-[#16A34A] shadow-sm'
                  : 'bg-gradient-to-br from-[#16A34A] to-[#15803D] border-[#166534] text-white'
              }`}
              aria-label={isOpen ? card.icon : 'Hidden food card'}
            >
              {isOpen ? card.icon : <span className="text-sm font-black opacity-80">?</span>}
            </button>
          );
        })}
      </div>
    </div>
  );
};

export default FoodMemoryGame;
