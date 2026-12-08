import React, { useEffect, useState } from 'react';
import { Bot, RotateCcw, Users } from 'lucide-react';
import { recordPlayZoneOutcome, RecordGameOutcomeResult } from '../playZoneStorage';

interface TicTacToeGameProps {
  onOutcome?: (result: RecordGameOutcomeResult) => void;
}

type Cell = 'X' | 'O' | null;

const WIN_LINES = [
  [0, 1, 2],
  [3, 4, 5],
  [6, 7, 8],
  [0, 3, 6],
  [1, 4, 7],
  [2, 5, 8],
  [0, 4, 8],
  [2, 4, 6],
];

function checkWinner(board: Cell[]): { winner: 'X' | 'O' | 'draw' | null; line: number[] | null } {
  for (const line of WIN_LINES) {
    const [a, b, c] = line;
    if (board[a] && board[a] === board[b] && board[a] === board[c]) {
      return { winner: board[a], line };
    }
  }
  if (board.every((cell) => cell !== null)) {
    return { winner: 'draw', line: null };
  }
  return { winner: null, line: null };
}

function chooseBotMove(board: Cell[]): number {
  const empty = board.map((v, i) => (v === null ? i : -1)).filter((i) => i !== -1);
  if (empty.length === 0) return -1;

  // 1. Win if possible
  for (const idx of empty) {
    const copy = [...board];
    copy[idx] = 'O';
    if (checkWinner(copy).winner === 'O') return idx;
  }
  // 2. Block player win
  for (const idx of empty) {
    const copy = [...board];
    copy[idx] = 'X';
    if (checkWinner(copy).winner === 'X') return idx;
  }
  // 3. Occasional human-friendly play (80% smart, 20% random so bot is fun and beatable)
  if (Math.random() < 0.8) {
    if (board[4] === null) return 4;
    const corners = [0, 2, 6, 8].filter((i) => board[i] === null);
    if (corners.length > 0) return corners[Math.floor(Math.random() * corners.length)];
  }
  return empty[Math.floor(Math.random() * empty.length)];
}

export const TicTacToeGame: React.FC<TicTacToeGameProps> = ({ onOutcome }) => {
  const [mode, setMode] = useState<'bot' | 'pvp'>('bot');
  const [board, setBoard] = useState<Cell[]>(Array(9).fill(null));
  const [turn, setTurn] = useState<'X' | 'O'>('X');
  const [scores, setScores] = useState({ x: 0, o: 0, draw: 0 });
  const [recordedRound, setRecordedRound] = useState(false);

  const { winner, line } = checkWinner(board);

  const resetBoard = (nextMode?: 'bot' | 'pvp') => {
    if (nextMode) setMode(nextMode);
    setBoard(Array(9).fill(null));
    setTurn('X');
    setRecordedRound(false);
  };

  useEffect(() => {
    if (!winner || recordedRound) return;
    setRecordedRound(true);

    if (winner === 'X') {
      setScores((s) => ({ ...s, x: s.x + 1 }));
      const res = recordPlayZoneOutcome({
        gameId: 'tic-tac-toe',
        gameScore: (scores.x + 1) * 100,
        basePoints: 10,
        reason: mode === 'bot' ? 'Won Tic-Tac-Toe vs Bot' : 'Won 2-Player Tic-Tac-Toe',
        isWin: true,
      });
      onOutcome?.(res);
    } else if (winner === 'O') {
      setScores((s) => ({ ...s, o: s.o + 1 }));
      if (mode === 'pvp') {
        const res = recordPlayZoneOutcome({
          gameId: 'tic-tac-toe',
          gameScore: (scores.o + 1) * 100,
          basePoints: 10,
          reason: 'Won 2-Player Tic-Tac-Toe',
          isWin: true,
        });
        onOutcome?.(res);
      }
    } else {
      setScores((s) => ({ ...s, draw: s.draw + 1 }));
    }
  }, [winner, recordedRound, mode]);

  // Bot turn
  useEffect(() => {
    if (mode !== 'bot' || turn !== 'O' || winner) return;
    const timer = setTimeout(() => {
      setBoard((prev) => {
        if (checkWinner(prev).winner) return prev;
        const move = chooseBotMove(prev);
        if (move === -1) return prev;
        const next = [...prev];
        next[move] = 'O';
        return next;
      });
      setTurn('X');
    }, 320);
    return () => clearTimeout(timer);
  }, [mode, turn, winner]);

  const handleCellClick = (index: number) => {
    if (board[index] || winner) return;
    if (mode === 'bot' && turn === 'O') return;

    const next = [...board];
    next[index] = turn;
    setBoard(next);
    setTurn(turn === 'X' ? 'O' : 'X');
  };

  return (
    <div className="space-y-4">
      {/* Mode selector */}
      <div className="flex items-center justify-between gap-2 flex-wrap">
        <div className="inline-flex bg-[#F3F4F6] p-1 rounded-xl border border-[#E5E7EB]">
          <button
            type="button"
            onClick={() => resetBoard('bot')}
            className={`px-3 py-1.5 rounded-lg text-xs font-bold flex items-center gap-1.5 transition-all cursor-pointer ${
              mode === 'bot' ? 'bg-white text-[#111827] shadow-xs' : 'text-[#6B7280]'
            }`}
          >
            <Bot className="w-3.5 h-3.5 text-[#16A34A]" />
            <span>vs Bot</span>
          </button>
          <button
            type="button"
            onClick={() => resetBoard('pvp')}
            className={`px-3 py-1.5 rounded-lg text-xs font-bold flex items-center gap-1.5 transition-all cursor-pointer ${
              mode === 'pvp' ? 'bg-white text-[#111827] shadow-xs' : 'text-[#6B7280]'
            }`}
          >
            <Users className="w-3.5 h-3.5 text-orange-600" />
            <span>2-Player</span>
          </button>
        </div>

        <button
          type="button"
          onClick={() => resetBoard()}
          className="px-3 py-1.5 rounded-xl border border-[#E5E7EB] bg-white hover:bg-[#F9FAFB] text-xs font-bold text-[#111827] flex items-center gap-1.5 cursor-pointer"
        >
          <RotateCcw className="w-3.5 h-3.5" />
          <span>New Round</span>
        </button>
      </div>

      {/* Score strip */}
      <div className="grid grid-cols-3 gap-2 text-center">
        <div className="bg-emerald-50 border border-emerald-200 rounded-xl p-2">
          <p className="text-[10px] font-bold text-emerald-700 uppercase">
            {mode === 'bot' ? 'You (🍕)' : 'Player 1 (🍕)'}
          </p>
          <p className="text-lg font-black text-emerald-900 tabular-nums">{scores.x}</p>
        </div>
        <div className="bg-slate-50 border border-slate-200 rounded-xl p-2">
          <p className="text-[10px] font-bold text-slate-600 uppercase">Draws</p>
          <p className="text-lg font-black text-slate-800 tabular-nums">{scores.draw}</p>
        </div>
        <div className="bg-orange-50 border border-orange-200 rounded-xl p-2">
          <p className="text-[10px] font-bold text-orange-700 uppercase">
            {mode === 'bot' ? 'Chef Bot (🍔)' : 'Player 2 (🍔)'}
          </p>
          <p className="text-lg font-black text-orange-900 tabular-nums">{scores.o}</p>
        </div>
      </div>

      {/* Status banner */}
      <div className="text-center">
        {winner === 'draw' ? (
          <span className="inline-block px-3 py-1 rounded-full bg-slate-100 text-slate-800 text-xs font-extrabold">
            It's a Draw! Tap New Round
          </span>
        ) : winner ? (
          <span className="inline-block px-3 py-1 rounded-full bg-emerald-100 text-emerald-800 text-xs font-extrabold">
            {winner === 'X'
              ? mode === 'bot'
                ? '🎉 You Win! +10 Spiral Points'
                : '🎉 Player 1 Wins! +10 Spiral Points'
              : mode === 'bot'
              ? '🤖 Chef Bot Wins! Try again'
              : '🎉 Player 2 Wins! +10 Spiral Points'}
          </span>
        ) : (
          <span className="inline-block px-3 py-1 rounded-full bg-[#F0FDF4] text-[#166534] text-xs font-bold">
            Turn: {turn === 'X' ? (mode === 'bot' ? 'Your Move (🍕)' : 'Player 1 (🍕)') : (mode === 'bot' ? 'Chef Bot thinking...' : 'Player 2 (🍔)')}
          </span>
        )}
      </div>

      {/* 3x3 Board */}
      <div className="grid grid-cols-3 gap-2.5 max-w-[260px] mx-auto">
        {board.map((cell, idx) => {
          const isWinCell = line?.includes(idx);
          return (
            <button
              key={idx}
              type="button"
              onClick={() => handleCellClick(idx)}
              disabled={Boolean(cell || winner || (mode === 'bot' && turn === 'O'))}
              className={`aspect-square rounded-2xl border-2 text-3xl flex items-center justify-center transition-all cursor-pointer active:scale-95 ${
                isWinCell
                  ? 'bg-emerald-100 border-emerald-500 shadow-sm'
                  : cell
                  ? 'bg-white border-[#E5E7EB]'
                  : 'bg-[#FAF8F5] hover:bg-white border-[#E5E7EB] hover:border-[#16A34A]/50'
              }`}
              aria-label={`Square ${idx + 1}`}
            >
              {cell === 'X' ? '🍕' : cell === 'O' ? '🍔' : ''}
            </button>
          );
        })}
      </div>
    </div>
  );
};

export default TicTacToeGame;
