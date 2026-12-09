import React, { useEffect, useMemo, useState } from 'react';
import { Award, CheckCircle2, Clock, RotateCcw, Sparkles } from 'lucide-react';
import { recordPlayZoneOutcome, RecordGameOutcomeResult } from '../playZoneStorage';

interface FoodWordSearchGameProps {
  onOutcome?: (result: RecordGameOutcomeResult) => void;
}

const GRID_SIZE = 8;

interface WordPack {
  id: string;
  label: string;
  words: string[];
}

const WORD_PACKS: WordPack[] = [
  { id: 'indian', label: 'Indian Classics', words: ['BIRYANI', 'PANEER', 'MASALA', 'DOSA', 'LASSI'] },
  { id: 'street', label: 'Street Food', words: ['SAMOSA', 'CHAAT', 'TIKKA', 'IDLI', 'KULCHA'] },
  { id: 'sweets', label: 'Sweets & Chai', words: ['JALEBI', 'HALWA', 'KHEER', 'KULFI', 'CHAI'] },
];

type Coord = { r: number; c: number };

interface PlacedWord {
  word: string;
  cells: Coord[];
}

const DIRECTIONS: Array<[number, number]> = [
  [0, 1],   // horizontal
  [1, 0],   // vertical
  [1, 1],   // diagonal down-right
];

function buildWordGrid(words: string[]): { grid: string[][]; placed: PlacedWord[] } {
  const grid: string[][] = Array.from({ length: GRID_SIZE }, () =>
    Array.from({ length: GRID_SIZE }, () => '')
  );
  const placed: PlacedWord[] = [];
  const sorted = [...words].sort((a, b) => b.length - a.length);

  for (const word of sorted) {
    let success = false;
    for (let attempt = 0; attempt < 120 && !success; attempt++) {
      const [dr, dc] = DIRECTIONS[Math.floor(Math.random() * DIRECTIONS.length)];
      const maxR = dr === 0 ? GRID_SIZE : GRID_SIZE - word.length + 1;
      const maxC = dc === 0 ? GRID_SIZE : GRID_SIZE - word.length + 1;
      if (maxR <= 0 || maxC <= 0) continue;

      const startR = Math.floor(Math.random() * maxR);
      const startC = Math.floor(Math.random() * maxC);

      let fits = true;
      const cells: Coord[] = [];
      for (let i = 0; i < word.length; i++) {
        const r = startR + dr * i;
        const c = startC + dc * i;
        const cur = grid[r][c];
        if (cur !== '' && cur !== word[i]) {
          fits = false;
          break;
        }
        cells.push({ r, c });
      }

      if (fits) {
        cells.forEach((cell, idx) => {
          grid[cell.r][cell.c] = word[idx];
        });
        placed.push({ word, cells });
        success = true;
      }
    }
  }

  const alphabet = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ';
  for (let r = 0; r < GRID_SIZE; r++) {
    for (let c = 0; c < GRID_SIZE; c++) {
      if (!grid[r][c]) {
        grid[r][c] = alphabet[Math.floor(Math.random() * alphabet.length)];
      }
    }
  }

  return { grid, placed };
}

function coordKey(c: Coord): string {
  return `${c.r}:${c.c}`;
}

export const FoodWordSearchGame: React.FC<FoodWordSearchGameProps> = ({ onOutcome }) => {
  const [packIdx, setPackIdx] = useState(0);
  const [seed, setSeed] = useState(0);
  const pack = WORD_PACKS[packIdx];

  const { grid, placed } = useMemo(() => buildWordGrid(pack.words), [packIdx, seed]);
  const [foundWords, setFoundWords] = useState<string[]>([]);
  const [anchor, setAnchor] = useState<Coord | null>(null);
  const [elapsedSec, setElapsedSec] = useState(0);
  const [finished, setFinished] = useState(false);

  useEffect(() => {
    if (finished) return;
    const timer = setInterval(() => {
      setElapsedSec((s) => s + 1);
    }, 1000);
    return () => clearInterval(timer);
  }, [finished, packIdx, seed]);

  const foundCellKeys = useMemo(() => {
    const keys = new Set<string>();
    for (const p of placed) {
      if (foundWords.includes(p.word)) {
        p.cells.forEach((c) => keys.add(coordKey(c)));
      }
    }
    return keys;
  }, [placed, foundWords]);

  const resetPuzzle = (nextPackIdx = packIdx) => {
    setPackIdx(nextPackIdx);
    setSeed((s) => s + 1);
    setFoundWords([]);
    setAnchor(null);
    setElapsedSec(0);
    setFinished(false);
  };

  const handleCellClick = (r: number, c: number) => {
    if (finished) return;
    if (!anchor) {
      setAnchor({ r, c });
      return;
    }

    if (anchor.r === r && anchor.c === c) {
      setAnchor(null);
      return;
    }

    const dr = r - anchor.r;
    const dc = c - anchor.c;
    const steps = Math.max(Math.abs(dr), Math.abs(dc));
    const isStraight = dr === 0 || dc === 0 || Math.abs(dr) === Math.abs(dc);

    if (!isStraight || steps < 2) {
      setAnchor({ r, c });
      return;
    }

    const stepR = dr === 0 ? 0 : dr / Math.abs(dr);
    const stepC = dc === 0 ? 0 : dc / Math.abs(dc);
    let forward = '';
    for (let i = 0; i <= steps; i++) {
      forward += grid[anchor.r + stepR * i][anchor.c + stepC * i];
    }
    const reverse = forward.split('').reverse().join('');

    const matchedTarget = placed.find(
      (p) => !foundWords.includes(p.word) && (p.word === forward || p.word === reverse)
    );

    setAnchor(null);
    if (!matchedTarget) return;

    const nextFound = [...foundWords, matchedTarget.word];
    setFoundWords(nextFound);

    if (nextFound.length >= placed.length) {
      setFinished(true);
      const speedBonus = Math.max(0, 120 - elapsedSec) * 3;
      const totalScore = nextFound.length * 60 + speedBonus;
      const outcome = recordPlayZoneOutcome({
        gameId: 'food-word-search',
        gameScore: totalScore,
        basePoints: 10,
        reason: `Solved Food Word Search (${pack.label})`,
        isWin: true,
        isQuickTimed: elapsedSec <= 60,
      });
      onOutcome?.(outcome);
    }
  };

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between gap-2 flex-wrap">
        <div className="flex items-center gap-1.5 flex-wrap">
          {WORD_PACKS.map((p, idx) => (
            <button
              key={p.id}
              type="button"
              onClick={() => resetPuzzle(idx)}
              className={`px-2.5 py-1 rounded-lg text-[11px] font-bold border cursor-pointer transition-colors ${
                packIdx === idx
                  ? 'bg-[#111827] text-white border-[#111827]'
                  : 'bg-[#F3F4F6] text-[#4B5563] border-[#E5E7EB]'
              }`}
            >
              {p.label}
            </button>
          ))}
        </div>
        <div className="flex items-center gap-2 text-xs font-extrabold text-[#111827]">
          <span className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg bg-[#FAF8F5] border border-[#E5E7EB] tabular-nums">
            <Clock className="w-3.5 h-3.5 text-[#16A34A]" />
            <span>{elapsedSec}s</span>
          </span>
          <button
            type="button"
            onClick={() => resetPuzzle(packIdx)}
            className="p-1.5 rounded-lg bg-[#F3F4F6] hover:bg-[#E5E7EB] text-[#111827] cursor-pointer"
            title="New Puzzle"
          >
            <RotateCcw className="w-3.5 h-3.5" />
          </button>
        </div>
      </div>

      <p className="text-[11px] text-[#6B7280] font-semibold">
        {anchor
          ? 'Now tap the last letter of the hidden word!'
          : 'Tap the first letter and then the last letter of each hidden dish.'}
      </p>

      {/* Word Bank */}
      <div className="flex flex-wrap gap-1.5">
        {placed.map((p) => {
          const isFound = foundWords.includes(p.word);
          return (
            <span
              key={p.word}
              className={`px-2.5 py-1 rounded-full text-[11px] font-extrabold tracking-wide border transition-all flex items-center gap-1 ${
                isFound
                  ? 'bg-emerald-50 border-emerald-300 text-emerald-700 line-through'
                  : 'bg-white border-[#E5E7EB] text-[#111827]'
              }`}
            >
              {isFound && <CheckCircle2 className="w-3 h-3 text-emerald-600" />}
              {p.word}
            </span>
          );
        })}
      </div>

      {/* 8x8 Grid */}
      <div className="grid grid-cols-8 gap-1.5 max-w-[336px] mx-auto select-none">
        {grid.map((row, r) =>
          row.map((letter, c) => {
            const isAnchor = anchor?.r === r && anchor?.c === c;
            const isFound = foundCellKeys.has(coordKey({ r, c }));
            return (
              <button
                key={`${r}-${c}`}
                type="button"
                onClick={() => handleCellClick(r, c)}
                className={`aspect-square rounded-xl border text-sm font-black flex items-center justify-center transition-all cursor-pointer active:scale-95 ${
                  isAnchor
                    ? 'bg-[#111827] border-[#111827] text-white scale-105 shadow-sm'
                    : isFound
                    ? 'bg-emerald-50 border-emerald-400 text-emerald-900'
                    : 'bg-white hover:bg-[#F0FDF4] border-[#E5E7EB] text-[#111827]'
                }`}
              >
                {letter}
              </button>
            );
          })
        )}
      </div>

      {finished && (
        <div className="bg-emerald-50 border border-emerald-200 rounded-2xl p-4 text-center space-y-2.5">
          <div className="w-10 h-10 rounded-full bg-emerald-100 text-emerald-700 flex items-center justify-center mx-auto">
            <Award className="w-5 h-5" />
          </div>
          <p className="text-sm font-black text-emerald-950 flex items-center justify-center gap-1.5">
            <Sparkles className="w-4 h-4 text-amber-500" />
            <span>All {placed.length} food words found in {elapsedSec}s!</span>
          </p>
          <button
            type="button"
            onClick={() => resetPuzzle((packIdx + 1) % WORD_PACKS.length)}
            className="px-4 py-2 rounded-xl bg-[#16A34A] hover:bg-[#166534] text-white text-xs font-extrabold cursor-pointer"
          >
            Play Next Puzzle
          </button>
        </div>
      )}
    </div>
  );
};

export default FoodWordSearchGame;
