import { IMenuItem } from '../../../types';

export type QuickTagFilter = 'low-spice' | 'jain' | 'eggless' | 'gluten-free' | 'nut-free';

export const QUICK_TAG_FILTERS: Array<{ id: QuickTagFilter; label: string }> = [
  { id: 'low-spice', label: 'Low Spice' },
  { id: 'jain', label: 'Jain / No Onion-Garlic' },
  { id: 'eggless', label: 'Eggless' },
  { id: 'gluten-free', label: 'Gluten-Free' },
  { id: 'nut-free', label: 'Nut-Free' },
];

function collectItemTextBlob(item: IMenuItem): string {
  const tags = Array.isArray((item as any).dietaryTags)
    ? (item as any).dietaryTags
    : Array.isArray(item.tags)
    ? item.tags
    : [];
  const allergens = Array.isArray((item as any).allergens) ? (item as any).allergens : [];
  return [
    item.name || '',
    item.description || '',
    item.category || '',
    item.spiceLevel || '',
    ...tags,
    ...allergens,
  ]
    .join(' ')
    .toLowerCase();
}

export function deriveDietaryBadges(item: IMenuItem): string[] {
  const badges: string[] = [];
  const blob = collectItemTextBlob(item);
  const explicitTags = Array.isArray((item as any).dietaryTags)
    ? (item as any).dietaryTags
    : Array.isArray(item.tags)
    ? item.tags
    : [];

  if ((item as any).isJain || blob.includes('jain') || blob.includes('no onion')) {
    badges.push('Jain');
  }
  if ((item as any).isEggless || blob.includes('eggless')) {
    badges.push('Eggless');
  }
  if ((item as any).isGlutenFree || blob.includes('gluten-free') || blob.includes('gluten free')) {
    badges.push('Gluten-Free');
  }
  if ((item as any).isNutFree || blob.includes('nut-free') || blob.includes('nut free')) {
    badges.push('Nut-Free');
  }

  for (const t of explicitTags) {
    const clean = String(t || '').trim();
    if (clean && !badges.some((b) => b.toLowerCase() === clean.toLowerCase()) && badges.length < 3) {
      badges.push(clean);
    }
  }
  return badges;
}

export function matchesQuickDietaryFilter(item: IMenuItem, filter: QuickTagFilter): boolean {
  const blob = collectItemTextBlob(item);
  const allergens: string[] = Array.isArray((item as any).allergens)
    ? (item as any).allergens.map((a: any) => String(a).toLowerCase())
    : [];

  switch (filter) {
    case 'low-spice': {
      const spice = String(item.spiceLevel || '').toLowerCase();
      return (
        spice.includes('mild') ||
        spice.includes('low') ||
        spice.includes('none') ||
        spice.includes('sweet') ||
        blob.includes('mild') ||
        blob.includes('low spice') ||
        (!spice.includes('hot') &&
          !spice.includes('spicy') &&
          !spice.includes('extra') &&
          ['lassi', 'shake', 'juice', 'ice cream', 'kheer', 'gulab', 'curd', 'raita', 'dal', 'idli', 'dosa'].some((k) =>
            blob.includes(k)
          ))
      );
    }
    case 'jain':
      return Boolean((item as any).isJain) || blob.includes('jain') || blob.includes('no onion');
    case 'eggless':
      return Boolean((item as any).isEggless) || blob.includes('eggless') || Boolean(item.isVeg || item.veg);
    case 'gluten-free':
      return (
        Boolean((item as any).isGlutenFree) ||
        blob.includes('gluten-free') ||
        blob.includes('gluten free') ||
        (allergens.length > 0 && !allergens.some((a) => a.includes('gluten') || a.includes('wheat')))
      );
    case 'nut-free':
      return (
        Boolean((item as any).isNutFree) ||
        blob.includes('nut-free') ||
        blob.includes('nut free') ||
        (allergens.length > 0 && !allergens.some((a) => a.includes('nut') || a.includes('peanut') || a.includes('cashew') || a.includes('almond')))
      );
    default:
      return true;
  }
}

export interface IPairingSuggestion {
  item: IMenuItem;
  reason: string;
}

/**
 * Picks 2-3 high-conversion beverage/dessert/quick-prep pairings not already in cart.
 */
export function computeSmartPairings(
  menuItems: IMenuItem[],
  cartItemIds: Set<string>,
  limit = 3
): IPairingSuggestion[] {
  const candidates = menuItems.filter((item) => {
    if (!item?.id || cartItemIds.has(item.id)) return false;
    if (item.isAvailable === false || item.available === false) return false;
    if (item.isPublished === false || (item as any).published === false || item.status === 'unpublished') {
      return false;
    }
    return true;
  });

  const scored: Array<{ item: IMenuItem; score: number; reason: string }> = [];
  for (const item of candidates) {
    const cat = String(item.category || '').toLowerCase();
    const name = String(item.name || '').toLowerCase();
    const prep = Number(item.preparationTime || (item as any).prepTime || 15);

    let score = 0;
    let reason = 'Chef pairing';

    if (
      cat.includes('beverage') ||
      cat.includes('drink') ||
      cat.includes('cooler') ||
      cat.includes('juice') ||
      name.includes('lassi') ||
      name.includes('chaas') ||
      name.includes('soda') ||
      name.includes('mojito') ||
      name.includes('shake') ||
      name.includes('tea') ||
      name.includes('coffee')
    ) {
      score += 5;
      reason = 'Refreshing drink pairing';
    } else if (
      cat.includes('dessert') ||
      cat.includes('sweet') ||
      name.includes('jamun') ||
      name.includes('halwa') ||
      name.includes('brownie') ||
      name.includes('ice cream')
    ) {
      score += 4;
      reason = 'Sweet finish';
    } else if (prep > 0 && prep <= 10) {
      score += 3;
      reason = `Ready in ~${prep}m while mains cook`;
    } else if (cat.includes('side') || cat.includes('bread') || name.includes('raita') || name.includes('naan')) {
      score += 2;
      reason = 'Popular table side';
    }

    if (item.isBestSeller) score += 2;
    if (score > 0) {
      scored.push({ item, score, reason });
    }
  }

  if (scored.length === 0) {
    return candidates.slice(0, limit).map((item) => ({ item, reason: 'Chef recommended' }));
  }

  scored.sort((a, b) => b.score - a.score || (a.item.price || 0) - (b.item.price || 0));
  return scored.slice(0, limit).map((s) => ({ item: s.item, reason: s.reason }));
}

export function readUsualItemCounts(tenantId?: string): Record<string, number> {
  if (!tenantId || typeof window === 'undefined') return {};
  try {
    const raw = localStorage.getItem('restaurantos_customer_orders');
    if (!raw) return {};
    const list = JSON.parse(raw);
    if (!Array.isArray(list)) return {};
    const counts: Record<string, number> = {};
    for (const order of list) {
      if ((order?.tenantId || order?.restaurantId) !== tenantId) continue;
      if (!Array.isArray(order?.items)) continue;
      for (const line of order.items) {
        const key = String(line?.itemId || line?.name || '').trim();
        if (!key) continue;
        counts[key] = (counts[key] || 0) + (Number(line?.count || line?.quantity) || 1);
      }
    }
    return counts;
  } catch {
    return {};
  }
}

export function selectOrderUsuals(
  menuItems: IMenuItem[],
  historyCounts: Record<string, number>,
  limit = 3
): IMenuItem[] {
  const entries = Object.entries(historyCounts);
  if (entries.length === 0) return [];
  const ranked: Array<{ item: IMenuItem; freq: number }> = [];
  for (const item of menuItems) {
    if (item.isAvailable === false || item.available === false) continue;
    if (item.isPublished === false || (item as any).published === false) continue;
    const freq = historyCounts[item.id] || historyCounts[item.name] || 0;
    if (freq > 0) {
      ranked.push({ item, freq });
    }
  }
  ranked.sort((a, b) => b.freq - a.freq);
  return ranked.slice(0, limit).map((r) => r.item);
}
