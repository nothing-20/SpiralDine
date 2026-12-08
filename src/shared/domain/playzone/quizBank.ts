export interface QuizQuestion {
  id: string;
  question: string;
  options: string[];
  correctIndex: number;
  fact: string;
  category: 'Indian' | 'World' | 'Ingredients';
}

export const FOOD_QUIZ_BANK: QuizQuestion[] = [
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

export function getTodayUtcDateKey(date = new Date()): string {
  const y = date.getUTCFullYear();
  const m = String(date.getUTCMonth() + 1).padStart(2, '0');
  const d = String(date.getUTCDate()).padStart(2, '0');
  return `${y}-${m}-${d}`;
}

export function getDailyQuizQuestions(count = 5, dateKey = getTodayUtcDateKey()): QuizQuestion[] {
  const dateSeed = dateKey
    .split('-')
    .reduce((acc, part) => acc * 31 + (parseInt(part, 10) || 0), 7);
  const copy = [...FOOD_QUIZ_BANK];
  let seed = dateSeed;
  for (let i = copy.length - 1; i > 0; i--) {
    seed = (seed * 1664525 + 1013904223) % 4294967296;
    const j = seed % (i + 1);
    [copy[i], copy[j]] = [copy[j], copy[i]];
  }
  return copy.slice(0, count);
}

export function getRandomQuizQuestions(count = 5): QuizQuestion[] {
  const copy = [...FOOD_QUIZ_BANK];
  for (let i = copy.length - 1; i > 0; i--) {
    const j = Math.floor(Math.random() * (i + 1));
    [copy[i], copy[j]] = [copy[j], copy[i]];
  }
  return copy.slice(0, count);
}
