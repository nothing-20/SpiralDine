import React, { useMemo, useState } from 'react';
import { Award, CheckCircle2, RotateCcw, Sparkles, XCircle } from 'lucide-react';
import { getTodayDateKey, loadPlayZoneProfile, recordPlayZoneOutcome, RecordGameOutcomeResult } from '../playZoneStorage';

interface FoodQuizGameProps {
  onOutcome?: (result: RecordGameOutcomeResult) => void;
}

interface QuizQuestion {
  id: string;
  question: string;
  options: string[];
  correctIndex: number;
  fact: string;
  category: 'Indian' | 'World' | 'Ingredients';
}

const FOOD_QUIZ_BANK: QuizQuestion[] = [
  {
    id: 'q1',
    category: 'Indian',
    question: 'Which spice gives traditional Biryani and Rogan Josh their rich crimson-gold aroma when infused in warm milk?',
    options: ['Saffron (Kesar)', 'Fenugreek', 'Star Anise', 'Asafoetida'],
    correctIndex: 0,
    fact: 'Saffron threads are harvested from Crocus sativus flowers and release their golden pigment in warm milk.',
  },
  {
    id: 'q2',
    category: 'World',
    question: 'Classic Margherita pizza toppings represent the Italian flag using tomatoes, basil, and which cheese?',
    options: ['Cheddar', 'Feta', 'Mozzarella', 'Parmesan'],
    correctIndex: 2,
    fact: 'Red tomato, white mozzarella, and green basil mimic Italy’s national colors.',
  },
  {
    id: 'q3',
    category: 'Indian',
    question: 'Dosa batter is traditionally fermented overnight using rice and which lentil?',
    options: ['Masoor Dal', 'Urad Dal', 'Moong Dal', 'Toor Dal'],
    correctIndex: 1,
    fact: 'Split black gram (urad dal) gives dosa its signature crisp crust and natural fermentation.',
  },
  {
    id: 'q4',
    category: 'Ingredients',
    question: 'Which culinary herb is the fresh green leaf version of coriander seeds?',
    options: ['Parsley', 'Dill', 'Cilantro (Dhaniya)', 'Oregano'],
    correctIndex: 2,
    fact: 'Coriandrum sativum produces both aromatic coriander seeds and fresh dhaniya leaves.',
  },
  {
    id: 'q5',
    category: 'World',
    question: 'What is the main base ingredient of traditional Japanese miso paste?',
    options: ['Fermented soybeans', 'Seaweed paste', 'Sesame seeds', 'Rice vinegar'],
    correctIndex: 0,
    fact: 'Miso is made by fermenting soybeans with salt and koji fungus.',
  },
  {
    id: 'q6',
    category: 'Indian',
    question: 'Paneer Tikka gets its smoky restaurant flavor when cooked in a clay oven called a:',
    options: ['Tagine', 'Tandoor', 'Wok', 'Hibachi'],
    correctIndex: 1,
    fact: 'A charcoal-fired clay tandoor reaches high radiant heat while sealing in moisture.',
  },
  {
    id: 'q7',
    category: 'World',
    question: 'Guacamole originated in which country?',
    options: ['Spain', 'Mexico', 'Brazil', 'Italy'],
    correctIndex: 1,
    fact: 'Aztec cooks prepared ahuacamolli from mashed avocados as early as the 16th century.',
  },
  {
    id: 'q8',
    category: 'Ingredients',
    question: 'Which dried flower bud spice is widely used in Garam Masala and Chai?',
    options: ['Clove (Laung)', 'Nutmeg', 'Paprika', 'Sumac'],
    correctIndex: 0,
    fact: 'Cloves are dried unopened flower buds rich in warm eugenol aroma.',
  },
  {
    id: 'q9',
    category: 'Indian',
    question: 'Traditional Hyderabadi Dum Biryani seals the cooking pot with dough in a slow-steam technique called:',
    options: ['Tempering', 'Dum Pukht', 'Blanching', 'Braising'],
    correctIndex: 1,
    fact: 'Dum Pukht gently steams rice and spiced marinated layers in their own juices.',
  },
  {
    id: 'q10',
    category: 'World',
    question: 'Arborio rice is famous for making which creamy Italian dish?',
    options: ['Paella', 'Risotto', 'Polenta', 'Gnocchi'],
    correctIndex: 1,
    fact: 'Short-grain Arborio releases starch slowly when stirred with warm broth.',
  },
  {
    id: 'q11',
    category: 'Ingredients',
    question: 'Ghee is clarified butter made by simmering butter until water evaporates and what separates?',
    options: ['Milk solids', 'Salt crystals', 'Whey protein foam', 'Olive oil'],
    correctIndex: 0,
    fact: 'Browning the milk solids lightly gives desi ghee its nutty caramelized flavor.',
  },
  {
    id: 'q12',
    category: 'Indian',
    question: 'Which cooling yogurt side dish with cucumber, mint, and roasted cumin pairs with spicy curries?',
    options: ['Chutney', 'Raita', 'Sambar', 'Rasam'],
    correctIndex: 1,
    fact: 'Yogurt in raita naturally balances heat from capsaicin in chillies.',
  },
];

function getDailyQuizQuestions(count: number): QuizQuestion[] {
  const dateSeed = getTodayDateKey()
    .split('-')
    .reduce((acc, part) => acc * 31 + parseInt(part, 10), 7);
  const copy = [...FOOD_QUIZ_BANK];
  // Deterministic Fisher-Yates shuffle for today's Daily Quiz
  let seed = dateSeed;
  for (let i = copy.length - 1; i > 0; i--) {
    seed = (seed * 1664525 + 1013904223) % 4294967296;
    const j = seed % (i + 1);
    [copy[i], copy[j]] = [copy[j], copy[i]];
  }
  return copy.slice(0, count);
}

function getRandomQuizQuestions(count: number): QuizQuestion[] {
  const copy = [...FOOD_QUIZ_BANK];
  for (let i = copy.length - 1; i > 0; i--) {
    const j = Math.floor(Math.random() * (i + 1));
    [copy[i], copy[j]] = [copy[j], copy[i]];
  }
  return copy.slice(0, count);
}

export const FoodQuizGame: React.FC<FoodQuizGameProps> = ({ onOutcome }) => {
  const initialDailyDone = loadPlayZoneProfile().completedDailyChallenge;
  const [quizMode, setQuizMode] = useState<'daily' | 'practice'>(initialDailyDone ? 'practice' : 'daily');
  const [questions, setQuestions] = useState<QuizQuestion[]>(() =>
    initialDailyDone ? getRandomQuizQuestions(5) : getDailyQuizQuestions(5)
  );
  const [currentIdx, setCurrentIdx] = useState(0);
  const [selectedIdx, setSelectedIdx] = useState<number | null>(null);
  const [correctCount, setCorrectCount] = useState(0);
  const [finished, setFinished] = useState(false);

  const currentQuestion = questions[currentIdx];

  const startQuiz = (nextMode: 'daily' | 'practice') => {
    setQuizMode(nextMode);
    setQuestions(nextMode === 'daily' ? getDailyQuizQuestions(5) : getRandomQuizQuestions(5));
    setCurrentIdx(0);
    setSelectedIdx(null);
    setCorrectCount(0);
    setFinished(false);
  };

  const handleSelectOption = (optionIdx: number) => {
    if (selectedIdx !== null || finished) return;
    setSelectedIdx(optionIdx);
    if (optionIdx === currentQuestion.correctIndex) {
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
    const totalScore = correctCount * 100;
    const outcome = recordPlayZoneOutcome({
      gameId: 'food-quiz',
      gameScore: totalScore,
      basePoints: 10,
      reason: quizMode === 'daily' ? 'Completed Daily Food Quiz' : 'Completed Food Quiz',
      isWin: correctCount >= 3,
      isDailyChallenge: quizMode === 'daily',
    });
    onOutcome?.(outcome);
  };

  const dailyDone = useMemo(() => loadPlayZoneProfile().completedDailyChallenge, [finished]);

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between gap-2 flex-wrap">
        <div className="inline-flex bg-[#F3F4F6] p-1 rounded-xl border border-[#E5E7EB]">
          <button
            type="button"
            onClick={() => startQuiz('daily')}
            className={`px-3 py-1 rounded-lg text-xs font-bold flex items-center gap-1 cursor-pointer ${
              quizMode === 'daily' ? 'bg-white text-[#111827] shadow-xs' : 'text-[#6B7280]'
            }`}
          >
            <Sparkles className="w-3.5 h-3.5 text-amber-500" />
            <span>Daily Challenge {dailyDone ? '✓' : '+15'}</span>
          </button>
          <button
            type="button"
            onClick={() => startQuiz('practice')}
            className={`px-3 py-1 rounded-lg text-xs font-bold cursor-pointer ${
              quizMode === 'practice' ? 'bg-white text-[#111827] shadow-xs' : 'text-[#6B7280]'
            }`}
          >
            Free Play
          </button>
        </div>

        <span className="text-xs font-bold text-[#6B7280] tabular-nums">
          Q {Math.min(currentIdx + 1, questions.length)}/{questions.length} · Score {correctCount}
        </span>
      </div>

      {finished ? (
        <div className="bg-[#FAF8F5] border border-[#E5E7EB] rounded-2xl p-5 text-center space-y-3">
          <div className="w-12 h-12 rounded-2xl bg-emerald-100 text-emerald-700 flex items-center justify-center mx-auto">
            <Award className="w-6 h-6" />
          </div>
          <div>
            <h4 className="text-base font-black text-[#111827]">
              You scored {correctCount} / {questions.length}!
            </h4>
            <p className="text-xs text-[#6B7280] mt-1">
              {correctCount >= 4
                ? 'Master chef trivia brain! +10 Spiral Points awarded.'
                : 'Nice try! Completed quizzes earn +10 Spiral Points.'}
            </p>
          </div>
          <button
            type="button"
            onClick={() => startQuiz('practice')}
            className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl bg-[#16A34A] hover:bg-[#166534] text-white text-xs font-extrabold cursor-pointer"
          >
            <RotateCcw className="w-3.5 h-3.5" />
            <span>Play Another Set</span>
          </button>
        </div>
      ) : (
        <div className="space-y-3 text-left">
          <div className="bg-[#FAF8F5] border border-[#E5E7EB] rounded-2xl p-4 space-y-2">
            <span className="inline-block px-2 py-0.5 rounded-full bg-amber-100 text-amber-800 text-[10px] font-extrabold uppercase">
              {currentQuestion.category}
            </span>
            <h4 className="text-sm font-extrabold text-[#111827] leading-snug">
              {currentQuestion.question}
            </h4>
          </div>

          <div className="space-y-2">
            {currentQuestion.options.map((opt, idx) => {
              const isSelected = selectedIdx === idx;
              const isCorrect = idx === currentQuestion.correctIndex;
              const revealed = selectedIdx !== null;

              let btnClass = 'bg-white border-[#E5E7EB] text-[#111827] hover:border-[#16A34A]';
              if (revealed) {
                if (isCorrect) btnClass = 'bg-emerald-50 border-emerald-500 text-emerald-900';
                else if (isSelected) btnClass = 'bg-rose-50 border-rose-500 text-rose-900';
                else btnClass = 'bg-white border-[#E5E7EB] text-[#6B7280] opacity-70';
              }

              return (
                <button
                  key={idx}
                  type="button"
                  onClick={() => handleSelectOption(idx)}
                  disabled={revealed}
                  className={`w-full p-3 rounded-xl border-2 text-left text-xs font-bold flex items-center justify-between gap-2 transition-all cursor-pointer ${btnClass}`}
                >
                  <span>{opt}</span>
                  {revealed && isCorrect && <CheckCircle2 className="w-4 h-4 text-emerald-600 shrink-0" />}
                  {revealed && isSelected && !isCorrect && <XCircle className="w-4 h-4 text-rose-600 shrink-0" />}
                </button>
              );
            })}
          </div>

          {selectedIdx !== null && (
            <div className="bg-emerald-50/70 border border-emerald-200 rounded-xl p-3 flex items-center justify-between gap-3">
              <p className="text-[11px] text-emerald-900 leading-snug">{currentQuestion.fact}</p>
              <button
                type="button"
                onClick={handleNext}
                className="px-3.5 py-2 rounded-xl bg-[#16A34A] hover:bg-[#166534] text-white text-xs font-extrabold shrink-0 cursor-pointer"
              >
                {currentIdx + 1 < questions.length ? 'Next →' : 'Finish'}
              </button>
            </div>
          )}
        </div>
      )}
    </div>
  );
};

export default FoodQuizGame;
