import React, { useCallback, useEffect, useRef, useState } from 'react';
import { ArrowDown, ArrowLeft, ArrowRight, ArrowUp, RotateCcw } from 'lucide-react';
import { loadPlayZoneProfile, recordPlayZoneOutcome, RecordGameOutcomeResult } from '../playZoneStorage';

interface Food2048GameProps {
  onOutcome?: (result: RecordGameOutcomeResult) => void;
}

type Grid = number[][];

const FOOD_TIERS: Record<number, { emoji: string; style: string }> = {
  2: { emoji: '🧄', style: 'bg-[#FAF8F5] text-[#111827] border-[#E5E7EB]' },
  4: { emoji: '🌶️', style: 'bg-amber-50 text-amber-900 border-amber-200' },
  8: { emoji: '🫓', style: 'bg-orange-100 text-orange-900 border-orange-300' },
  16: { emoji: '🥟', style: 'bg-orange-200 text-orange-950 border-orange-400' },
  32: { emoji: '🥞', style: 'bg-rose-100 text-rose-900 border-rose-300' },
  64: { emoji: '🧀', style: 'bg-rose-200 text-rose-950 border-rose-400' },
  128: { emoji: '🍛', style: 'bg-yellow-100 text-yellow-900 border-yellow-300' },
  256: { emoji: '🍢', style: 'bg-yellow-200 text-yellow-950 border-yellow-400' },
  512: { emoji: '🍲', style: 'bg-emerald-100 text-emerald-900 border-emerald-300' },
  1024: { emoji: '🍱', style: 'bg-emerald-200 text-emerald-950 border-emerald-400' },
  2048: { emoji: '👑', style: 'bg-[#16A34A] text-white border-[#166534]' },
};

function createEmptyGrid(): Grid {
  return Array.from({ length: 4 }, () => Array(4).fill(0));
}

function addRandomTile(grid: Grid): Grid {
  const empty: [number, number][] = [];
  for (let r = 0; r < 4; r++) {
    for (let c = 0; c < 4; c++) {
      if (grid[r][c] === 0) empty.push([r, c]);
    }
  }
  if (empty.length === 0) return grid;
  const [r, c] = empty[Math.floor(Math.random() * empty.length)];
  const copy = grid.map((row) => [...row]);
  copy[r][c] = Math.random() < 0.9 ? 2 : 4;
  return copy;
}

function initGrid(): Grid {
  return addRandomTile(addRandomTile(createEmptyGrid()));
}

function slideRowLeft(row: number[]): { nextRow: number[]; points: number; changed: boolean } {
  const compact = row.filter((v) => v !== 0);
  const merged: number[] = [];
  let points = 0;
  for (let i = 0; i < compact.length; i++) {
    if (i + 1 < compact.length && compact[i] === compact[i + 1]) {
      const val = compact[i] * 2;
      merged.push(val);
      points += val;
      i++;
    } else {
      merged.push(compact[i]);
    }
  }
  while (merged.length < 4) merged.push(0);
  const changed = merged.some((v, idx) => v !== row[idx]);
  return { nextRow: merged, points, changed };
}

function rotateClockwise(grid: Grid): Grid {
  const next = createEmptyGrid();
  for (let r = 0; r < 4; r++) {
    for (let c = 0; c < 4; c++) {
      next[c][3 - r] = grid[r][c];
    }
  }
  return next;
}

function canMove(grid: Grid): boolean {
  for (let r = 0; r < 4; r++) {
    for (let c = 0; c < 4; c++) {
      if (grid[r][c] === 0) return true;
      if (c < 3 && grid[r][c] === grid[r][c + 1]) return true;
      if (r < 3 && grid[r][c] === grid[r + 1][c]) return true;
    }
  }
  return false;
}

export const Food2048Game: React.FC<Food2048GameProps> = ({ onOutcome }) => {
  const [grid, setGrid] = useState<Grid>(() => initGrid());
  const [score, setScore] = useState(0);
  const [bestScore, setBestScore] = useState(() => loadPlayZoneProfile().bestScores['food-2048'] || 0);
  const [gameOver, setGameOver] = useState(false);
  const [awardedRun, setAwardedRun] = useState(false);
  const touchStartRef = useRef<{ x: number; y: number } | null>(null);

  const move = useCallback(
    (dir: 'left' | 'right' | 'up' | 'down') => {
      if (gameOver) return;

      const rotations = dir === 'left' ? 0 : dir === 'down' ? 1 : dir === 'right' ? 2 : 3;
      let work = grid.map((r) => [...r]);
      for (let i = 0; i < rotations; i++) work = rotateClockwise(work);

      let moved = false;
      let gained = 0;
      const slid = work.map((row) => {
        const res = slideRowLeft(row);
        if (res.changed) moved = true;
        gained += res.points;
        return res.nextRow;
      });

      if (!moved) return;

      let restored = slid;
      for (let i = 0; i < (4 - rotations) % 4; i++) restored = rotateClockwise(restored);
      const withTile = addRandomTile(restored);
      const nextScore = score + gained;

      setGrid(withTile);
      setScore(nextScore);
      if (nextScore > bestScore) setBestScore(nextScore);

      const has2048 = withTile.some((r) => r.some((v) => v >= 2048));
      const noMoves = !canMove(withTile);

      if ((has2048 || noMoves) && !awardedRun) {
        setGameOver(noMoves || has2048);
        setAwardedRun(true);
        if (nextScore >= 120) {
          const outcome = recordPlayZoneOutcome({
            gameId: 'food-2048',
            gameScore: nextScore,
            basePoints: has2048 ? 15 : 10,
            reason: `Food 2048 score ${nextScore}`,
            isWin: has2048,
          });
          onOutcome?.(outcome);
        }
      } else if (!awardedRun && nextScore >= 500) {
        // Award checkpoint points once per session so diners don't have to fail first
        setAwardedRun(true);
        const outcome = recordPlayZoneOutcome({
          gameId: 'food-2048',
          gameScore: nextScore,
          basePoints: 10,
          reason: `Reached ${nextScore} in Food 2048`,
          isWin: true,
        });
        onOutcome?.(outcome);
      }
    },
    [grid, score, bestScore, gameOver, awardedRun, onOutcome]
  );

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'ArrowLeft' || e.key === 'a') {
        e.preventDefault();
        move('left');
      } else if (e.key === 'ArrowRight' || e.key === 'd') {
        e.preventDefault();
        move('right');
      } else if (e.key === 'ArrowUp' || e.key === 'w') {
        e.preventDefault();
        move('up');
      } else if (e.key === 'ArrowDown' || e.key === 's') {
        e.preventDefault();
        move('down');
      }
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [move]);

  const restart = () => {
    setGrid(initGrid());
    setScore(0);
    setGameOver(false);
    setAwardedRun(false);
  };

  return (
    <div className="space-y-3">
      <div className="flex items-center justify-between gap-2">
        <div className="flex items-center gap-2">
          <div className="px-3 py-1.5 rounded-xl bg-[#FAF8F5] border border-[#E5E7EB]">
            <span className="text-[9px] font-bold text-[#6B7280] block uppercase">Score</span>
            <span className="text-sm font-black text-[#111827] tabular-nums">{score}</span>
          </div>
          <div className="px-3 py-1.5 rounded-xl bg-amber-50 border border-amber-200">
            <span className="text-[9px] font-bold text-amber-700 block uppercase">Best</span>
            <span className="text-sm font-black text-amber-900 tabular-nums">{bestScore}</span>
          </div>
        </div>

        <button
          type="button"
          onClick={restart}
          className="px-3 py-2 rounded-xl border border-[#E5E7EB] bg-white hover:bg-[#F9FAFB] text-xs font-bold text-[#111827] flex items-center gap-1 cursor-pointer"
        >
          <RotateCcw className="w-3.5 h-3.5" />
          <span>New</span>
        </button>
      </div>

      {gameOver && (
        <div className="p-2.5 rounded-xl bg-emerald-50 border border-emerald-200 text-center text-xs font-extrabold text-emerald-900">
          Game Complete! Final Score: {score}
        </div>
      )}

      {/* Touch-swipeable 4x4 grid */}
      <div
        onTouchStart={(e) => {
          const t = e.touches[0];
          touchStartRef.current = { x: t.clientX, y: t.clientY };
        }}
        onTouchEnd={(e) => {
          if (!touchStartRef.current) return;
          const t = e.changedTouches[0];
          const dx = t.clientX - touchStartRef.current.x;
          const dy = t.clientY - touchStartRef.current.y;
          touchStartRef.current = null;
          if (Math.max(Math.abs(dx), Math.abs(dy)) < 24) return;
          if (Math.abs(dx) > Math.abs(dy)) move(dx > 0 ? 'right' : 'left');
          else move(dy > 0 ? 'down' : 'up');
        }}
        className="touch-none select-none bg-[#E5E7EB] p-2 rounded-2xl grid grid-cols-4 gap-2 max-w-[290px] mx-auto"
      >
        {grid.flat().map((val, idx) => {
          const tier = FOOD_TIERS[val] || {
            emoji: val > 0 ? '🍽️' : '',
            style: val > 0 ? 'bg-purple-600 text-white border-purple-700' : 'bg-white/60 border-transparent',
          };
          return (
            <div
              key={idx}
              className={`aspect-square rounded-xl border flex flex-col items-center justify-center font-black transition-all ${tier.style}`}
            >
              {val > 0 && (
                <>
                  <span className="text-lg leading-none">{tier.emoji}</span>
                  <span className="text-[10px] tabular-nums mt-0.5">{val}</span>
                </>
              )}
            </div>
          );
        })}
      </div>

      {/* Accessible mobile D-Pad */}
      <div className="flex flex-col items-center gap-1 pt-1">
        <button
          type="button"
          onClick={() => move('up')}
          className="w-10 h-8 rounded-lg bg-[#FAF8F5] border border-[#E5E7EB] flex items-center justify-center text-[#111827] active:bg-[#E5E7EB] cursor-pointer"
          aria-label="Swipe Up"
        >
          <ArrowUp className="w-4 h-4" />
        </button>
        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={() => move('left')}
            className="w-10 h-8 rounded-lg bg-[#FAF8F5] border border-[#E5E7EB] flex items-center justify-center text-[#111827] active:bg-[#E5E7EB] cursor-pointer"
            aria-label="Swipe Left"
          >
            <ArrowLeft className="w-4 h-4" />
          </button>
          <button
            type="button"
            onClick={() => move('down')}
            className="w-10 h-8 rounded-lg bg-[#FAF8F5] border border-[#E5E7EB] flex items-center justify-center text-[#111827] active:bg-[#E5E7EB] cursor-pointer"
            aria-label="Swipe Down"
          >
            <ArrowDown className="w-4 h-4" />
          </button>
          <button
            type="button"
            onClick={() => move('right')}
            className="w-10 h-8 rounded-lg bg-[#FAF8F5] border border-[#E5E7EB] flex items-center justify-center text-[#111827] active:bg-[#E5E7EB] cursor-pointer"
            aria-label="Swipe Right"
          >
            <ArrowRight className="w-4 h-4" />
          </button>
        </div>
        <p className="text-[10px] text-[#6B7280] font-semibold">
          Swipe grid, use arrow keys, or tap arrows to merge tiles!
        </p>
      </div>
    </div>
  );
};

export default Food2048Game;
