import React, { useEffect, useState } from 'react';
import { Award, CheckCircle2, Eye, RotateCcw, Sparkles, Utensils, XCircle } from 'lucide-react';
import { collection, getDocs, limit, query } from 'firebase/firestore';
import { db } from '../../../shared/firebase/config';
import { getMenuItemPath } from '../../../shared/firebase/collections';
import { recordPlayZoneOutcome, RecordGameOutcomeResult } from '../playZoneStorage';

interface GuessTheDishGameProps {
  tenantId?: string;
  onOutcome?: (result: RecordGameOutcomeResult) => void;
}

interface DishQuestion {
  id: string;
  correctName: string;
  imageUrl?: string;
  category: string;
  isVeg: boolean;
  hint: string;
  options: string[];
  correctIndex: number;
}

interface FallbackDish {
  id: string;
  name: string;
  imageUrl?: string;
  category: string;
  isVeg: boolean;
  hint: string;
}

const FALLBACK_DISHES: FallbackDish[] = [
  { id: 'fb-1', name: 'Hyderabadi Dum Biryani', category: 'Rice & Biryani', isVeg: false, hint: 'Slow-cooked fragrant basmati layers infused with saffron & caramelized onions' },
  { id: 'fb-2', name: 'Paneer Tikka Masala', category: 'Main Course', isVeg: true, hint: 'Char-grilled cottage cheese cubes simmered in rich spiced tomato gravy' },
  { id: 'fb-3', name: 'Masala Dosa', category: 'South Indian', isVeg: true, hint: 'Crispy fermented crepe stuffed with spiced turmeric potato filling' },
  { id: 'fb-4', name: 'Butter Garlic Naan', category: 'Breads', isVeg: true, hint: 'Tandoor-baked flatbread brushed generously with garlic and herbs' },
  { id: 'fb-5', name: 'Gulab Jamun', category: 'Desserts', isVeg: true, hint: 'Warm milk-solid dumplings soaked in cardamom rose syrup' },
  { id: 'fb-6', name: 'Mango Lassi', category: 'Beverages', isVeg: true, hint: 'Chilled blended yogurt drink topped with ripe Alphonso puree' },
  { id: 'fb-7', name: 'Chicken 65', category: 'Starters', isVeg: false, hint: 'Crispy spiced bites tossed with curry leaves and green chilies' },
  { id: 'fb-8', name: 'Hara Bhara Kebab', category: 'Starters', isVeg: true, hint: 'Pan-seared spinach, green pea, and potato patties dusted with chaat masala' },
];

function redactNameFromDescription(text: string, dishName: string): string {
  if (!text) return 'Signature chef preparation on our menu.';
  let clean = text.trim();
  const tokens = dishName
    .split(/\s+/)
    .map((t) => t.replace(/[^a-zA-Z0-9]/g, ''))
    .filter((t) => t.length >= 4);
  for (const token of tokens) {
    clean = clean.replace(new RegExp(`\\b${token}\\b`, 'gi'), '___');
  }
  return clean.length > 130 ? `${clean.slice(0, 127)}...` : clean;
}

function buildQuestionsFromItems(
  dishes: Array<{ id: string; name: string; imageUrl?: string; category: string; isVeg: boolean; hint: string }>
): DishQuestion[] {
  const pool = dishes.length >= 4
    ? dishes
    : [
        ...dishes,
        ...FALLBACK_DISHES.filter((fb) => !dishes.some((d) => d.name.toLowerCase() === fb.name.toLowerCase())),
      ];

  const shuffled = [...pool].sort(() => Math.random() - 0.5);
  const selected = shuffled.slice(0, 5);

  return selected.map((target) => {
    const distractors = pool
      .filter((d) => d.name.toLowerCase() !== target.name.toLowerCase())
      .sort(() => Math.random() - 0.5)
      .slice(0, 3)
      .map((d) => d.name);

    const options = [target.name, ...distractors].sort(() => Math.random() - 0.5);
    return {
      id: target.id,
      correctName: target.name,
      imageUrl: target.imageUrl,
      category: target.category,
      isVeg: target.isVeg,
      hint: redactNameFromDescription(target.hint, target.name),
      options,
      correctIndex: options.indexOf(target.name),
    };
  });
}

export const GuessTheDishGame: React.FC<GuessTheDishGameProps> = ({ tenantId, onOutcome }) => {
  const [questions, setQuestions] = useState<DishQuestion[]>(() => buildQuestionsFromItems(FALLBACK_DISHES));
  const [isMenuBacked, setIsMenuBacked] = useState(false);
  const [loadingMenu, setLoadingMenu] = useState(Boolean(tenantId));
  const [currentIdx, setCurrentIdx] = useState(0);
  const [selectedIdx, setSelectedIdx] = useState<number | null>(null);
  const [correctCount, setCorrectCount] = useState(0);
  const [startedAt, setStartedAt] = useState(() => Date.now());
  const [finished, setFinished] = useState(false);

  const loadDishesAndStart = async () => {
    setLoadingMenu(Boolean(tenantId));
    let fetched: Array<{ id: string; name: string; imageUrl?: string; category: string; isVeg: boolean; hint: string }> = [];
    if (tenantId) {
      try {
        const snap = await getDocs(query(collection(db, getMenuItemPath(tenantId)), limit(40)));
        fetched = snap.docs
          .map((d) => ({ id: d.id, ...(d.data() as any) }))
          .filter((item) => item?.name && item.isPublished !== false && item.published !== false)
          .map((item) => ({
            id: item.id,
            name: String(item.name).trim(),
            imageUrl: item.imageUrl || item.image || undefined,
            category: String(item.category || 'House Special'),
            isVeg: Boolean(item.isVeg ?? item.veg ?? true),
            hint: String(item.description || `${item.category || 'Chef'} specialty crafted fresh to order.`),
          }));
      } catch {
        // Fallback smoothly to culinary classics
      }
    }

    setIsMenuBacked(fetched.length >= 4);
    setQuestions(buildQuestionsFromItems(fetched));
    setCurrentIdx(0);
    setSelectedIdx(null);
    setCorrectCount(0);
    setStartedAt(Date.now());
    setFinished(false);
    setLoadingMenu(false);
  };

  useEffect(() => {
    loadDishesAndStart();
  }, [tenantId]);

  const current = questions[currentIdx];

  const handleSelectOption = (idx: number) => {
    if (selectedIdx !== null || finished) return;
    setSelectedIdx(idx);
    if (idx === current.correctIndex) {
      setCorrectCount((c) => c + 1);
    }
  };

  const handleNext = () => {
    if (currentIdx + 1 < questions.length) {
      setCurrentIdx((i) => i + 1);
      setSelectedIdx(null);
      return;
    }

    setFinished(true);
    const elapsedSec = Math.round((Date.now() - startedAt) / 1000);
    const score = correctCount * 100;
    const outcome = recordPlayZoneOutcome({
      gameId: 'guess-the-dish',
      gameScore: score,
      basePoints: 10,
      reason: isMenuBacked ? 'Completed Restaurant Guess the Dish' : 'Completed Guess the Dish',
      isWin: correctCount >= 3,
      isQuickTimed: elapsedSec <= 60,
    });
    onOutcome?.(outcome);
  };

  if (loadingMenu) {
    return (
      <div className="py-10 text-center text-xs font-bold text-[#6B7280]">
        Preparing live menu dish clues...
      </div>
    );
  }

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between gap-2 text-xs font-bold text-[#6B7280]">
        <span className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-lg bg-[#FAF8F5] border border-[#E5E7EB] text-[#111827]">
          <Sparkles className="w-3.5 h-3.5 text-[#16A34A]" />
          <span>{isMenuBacked ? 'Live Menu Edition' : 'Chef Classics Edition'}</span>
        </span>
        <span className="font-mono font-extrabold text-[#111827]">
          Round {currentIdx + 1}/{questions.length} · Score {correctCount * 100}
        </span>
      </div>

      {!finished && current ? (
        <div className="space-y-3">
          {/* Clue & Blurred Image Preview */}
          <div className="p-3.5 rounded-2xl bg-[#FAF8F5] border border-[#E5E7EB] space-y-2.5">
            {current.imageUrl ? (
              <div className="relative h-36 rounded-xl overflow-hidden bg-[#111827]/5 border border-[#E5E7EB]">
                <img
                  src={current.imageUrl}
                  alt="Mystery Dish"
                  className={`w-full h-full object-cover transition-all duration-500 ${
                    selectedIdx === null ? 'blur-md scale-110' : 'blur-0 scale-100'
                  }`}
                />
                {selectedIdx === null && (
                  <div className="absolute inset-0 bg-black/25 flex items-center justify-center">
                    <span className="px-3 py-1 rounded-full bg-white/95 text-[#111827] text-[11px] font-extrabold inline-flex items-center gap-1 shadow-xs">
                      <Eye className="w-3.5 h-3.5 text-[#16A34A]" />
                      <span>Pick an option to reveal photo</span>
                    </span>
                  </div>
                )}
              </div>
            ) : (
              <div className="h-20 rounded-xl bg-white border border-[#E5E7EB] flex items-center justify-center gap-2 text-[#16A34A]">
                <Utensils className="w-5 h-5" />
                <span className="text-xs font-extrabold uppercase tracking-wider">Mystery Dish Clue</span>
              </div>
            )}

            <div className="flex items-center gap-2 flex-wrap">
              <span
                className={`px-2 py-0.5 rounded-md text-[10px] font-extrabold uppercase border ${
                  current.isVeg
                    ? 'bg-emerald-50 border-emerald-200 text-emerald-700'
                    : 'bg-rose-50 border-rose-200 text-rose-700'
                }`}
              >
                {current.isVeg ? 'Veg' : 'Non-Veg'}
              </span>
              <span className="px-2 py-0.5 rounded-md bg-white border border-[#E5E7EB] text-[10px] font-bold text-[#4B5563]">
                {current.category}
              </span>
            </div>

            <p className="text-xs font-bold text-[#111827] leading-relaxed">
              "{current.hint}"
            </p>
          </div>

          <div className="grid grid-cols-1 gap-2">
            {current.options.map((opt, idx) => {
              const revealed = selectedIdx !== null;
              const isCorrect = idx === current.correctIndex;
              const isSelected = idx === selectedIdx;
              let btnClass = 'bg-white border-[#E5E7EB] text-[#111827] hover:border-[#16A34A]';
              if (revealed) {
                if (isCorrect) {
                  btnClass = 'bg-emerald-50 border-emerald-500 text-emerald-900';
                } else if (isSelected) {
                  btnClass = 'bg-rose-50 border-rose-400 text-rose-900';
                } else {
                  btnClass = 'bg-white border-[#E5E7EB] text-[#6B7280] opacity-70';
                }
              }

              return (
                <button
                  key={`${opt}-${idx}`}
                  type="button"
                  disabled={revealed}
                  onClick={() => handleSelectOption(idx)}
                  className={`p-3 rounded-xl border text-left text-xs font-extrabold flex items-center justify-between gap-2 transition-all cursor-pointer ${btnClass}`}
                >
                  <span>{opt}</span>
                  {revealed && isCorrect && <CheckCircle2 className="w-4 h-4 text-emerald-600 shrink-0" />}
                  {revealed && isSelected && !isCorrect && <XCircle className="w-4 h-4 text-rose-600 shrink-0" />}
                </button>
              );
            })}
          </div>

          {selectedIdx !== null && (
            <button
              type="button"
              onClick={handleNext}
              className="w-full py-2.5 rounded-xl bg-[#16A34A] hover:bg-[#166534] text-white text-xs font-extrabold cursor-pointer"
            >
              {currentIdx + 1 < questions.length ? 'Next Dish →' : 'See Final Score'}
            </button>
          )}
        </div>
      ) : (
        <div className="bg-emerald-50 border border-emerald-200 rounded-2xl p-5 text-center space-y-3">
          <div className="w-12 h-12 rounded-2xl bg-emerald-100 text-emerald-700 flex items-center justify-center mx-auto">
            <Award className="w-6 h-6" />
          </div>
          <div>
            <p className="text-base font-black text-emerald-950">
              You guessed {correctCount} out of {questions.length} dishes!
            </p>
            <p className="text-xs text-emerald-800 mt-1">
              Score: <span className="font-mono font-bold">{correctCount * 100}</span>
            </p>
          </div>
          <button
            type="button"
            onClick={loadDishesAndStart}
            className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl bg-[#16A34A] hover:bg-[#166534] text-white text-xs font-extrabold cursor-pointer"
          >
            <RotateCcw className="w-3.5 h-3.5" />
            <span>Play Again</span>
          </button>
        </div>
      )}
    </div>
  );
};

export default GuessTheDishGame;
