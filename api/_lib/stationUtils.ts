/**
 * Canonical Kitchen Stations and Station Inference / Normalization
 * Standardized across Web KDS, Native Android (:kitchen), PrintBridge (:app), and Backend APIs.
 */

export const CANONICAL_STATION_IDS = [
  'ALL',
  'MAIN_KITCHEN',
  'TANDOOR',
  'CHINESE',
  'STARTERS',
  'BEVERAGES',
  'DESSERTS',
] as const;

export type CanonicalStationId = (typeof CANONICAL_STATION_IDS)[number];

const STATION_ALIAS_MAP: Record<string, CanonicalStationId> = {
  // All / Global
  ALL: 'ALL',
  EVERYTHING: 'ALL',
  CONSOLIDATED: 'ALL',

  // Main Kitchen
  'MAIN KITCHEN': 'MAIN_KITCHEN',
  MAIN_KITCHEN: 'MAIN_KITCHEN',
  MAIN: 'MAIN_KITCHEN',
  MAINS: 'MAIN_KITCHEN',
  'MAIN COURSE': 'MAIN_KITCHEN',
  CURRY: 'MAIN_KITCHEN',
  GRAVY: 'MAIN_KITCHEN',
  RICE: 'MAIN_KITCHEN',
  BIRYANI: 'MAIN_KITCHEN',
  HOT_KITCHEN: 'MAIN_KITCHEN',

  // Tandoor
  TANDOOR: 'TANDOOR',
  TANDOORI: 'TANDOOR',
  'CLAY OVEN': 'TANDOOR',
  ROTI: 'TANDOOR',
  NAAN: 'TANDOOR',
  BREADS: 'TANDOOR',

  // Chinese / Asian / Wok
  CHINESE: 'CHINESE',
  WOK: 'CHINESE',
  ASIAN: 'CHINESE',
  NOODLES: 'CHINESE',
  MOMOS: 'CHINESE',

  // Starters / Fryer / Grill / Snacks
  STARTERS: 'STARTERS',
  STARTER: 'STARTERS',
  APPETIZERS: 'STARTERS',
  APPETIZER: 'STARTERS',
  GRILL: 'STARTERS',
  BBQ: 'STARTERS',
  FRYER: 'STARTERS',
  SNACKS: 'STARTERS',
  CHAAT: 'STARTERS',

  // Beverages / Drinks / Bar
  BEVERAGES: 'BEVERAGES',
  BEVERAGE: 'BEVERAGES',
  BAR: 'BEVERAGES',
  DRINKS: 'BEVERAGES',
  DRINK: 'BEVERAGES',
  JUICE: 'BEVERAGES',
  SHAKES: 'BEVERAGES',
  COFFEE: 'BEVERAGES',
  TEA: 'BEVERAGES',
  MOCKTAILS: 'BEVERAGES',
  COCKTAILS: 'BEVERAGES',

  // Desserts / Bakery / Sweets
  DESSERTS: 'DESSERTS',
  DESSERT: 'DESSERTS',
  SWEETS: 'DESSERTS',
  SWEET: 'DESSERTS',
  ICE_CREAM: 'DESSERTS',
  'ICE CREAM': 'DESSERTS',
  BAKERY: 'DESSERTS',
  PASTRY: 'DESSERTS',
};

/**
 * Normalizes an arbitrary category or station string into one of the canonical station IDs.
 * Defaults to 'MAIN_KITCHEN' if unrecognized.
 */
export function normalizeStationId(rawInput: unknown): CanonicalStationId {
  if (typeof rawInput !== 'string') return 'MAIN_KITCHEN';
  const clean = rawInput.trim().toUpperCase().replace(/[-_]+/g, ' ');
  const normalizedKey = clean.replace(/\s+/g, ' ');

  if (STATION_ALIAS_MAP[normalizedKey]) {
    return STATION_ALIAS_MAP[normalizedKey];
  }

  // Substring checks for compound categories
  if (clean.includes('TANDOOR')) return 'TANDOOR';
  if (clean.includes('CHINESE') || clean.includes('WOK') || clean.includes('NOODLE')) return 'CHINESE';
  if (clean.includes('STARTER') || clean.includes('GRILL') || clean.includes('FRY') || clean.includes('APPETIZ')) return 'STARTERS';
  if (clean.includes('BEVERAGE') || clean.includes('DRINK') || clean.includes('JUICE') || clean.includes('BAR') || clean.includes('COFFEE')) return 'BEVERAGES';
  if (clean.includes('DESSERT') || clean.includes('SWEET') || clean.includes('ICE CREAM') || clean.includes('CAKE')) return 'DESSERTS';

  return 'MAIN_KITCHEN';
}

/**
 * Infers canonical station from item fields (station, category, or name).
 */
export function inferItemStation(item: {
  station?: unknown;
  category?: unknown;
  categoryId?: unknown;
  name?: unknown;
}): CanonicalStationId {
  if (typeof item.station === 'string' && item.station.trim()) {
    return normalizeStationId(item.station);
  }
  if (typeof item.category === 'string' && item.category.trim()) {
    return normalizeStationId(item.category);
  }
  if (typeof item.categoryId === 'string' && item.categoryId.trim()) {
    return normalizeStationId(item.categoryId);
  }
  if (typeof item.name === 'string' && item.name.trim()) {
    return normalizeStationId(item.name);
  }
  return 'MAIN_KITCHEN';
}
