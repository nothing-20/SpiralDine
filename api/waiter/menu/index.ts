import type { VercelRequest, VercelResponse } from '@vercel/node';
import { getAdminDb } from '../../_lib/firebaseAdmin.js';
import {
  requireActiveWaiterContext,
  handleWaiterAuthError,
  type VerifiedWaiterContext,
} from '../../_lib/waiterAuthMiddleware.js';
import type { AuthDependencies } from '../../_lib/authMiddleware.js';

export interface NormalizedPriceResult {
  valid: boolean;
  priceCents: number;
  wasDecimal: boolean;
  isPriceAmbiguous: boolean;
  rawPrice: unknown;
}

/**
 * Normalizes a menu item, variant, or add-on price to integer minor units (cents / paise).
 *
 * Authoritative Currency & Price Rules (Phase 2.4 Integrity Specification):
 * 1. If non-numeric, null, undefined, or NaN -> invalid.
 * 2. If negative (or zero when allowZero is false) -> invalid.
 * 3. If explicit fractional decimal (fractional part != 0, e.g. 4.99 or 12.50) or string with decimal point:
 *    Unambiguously represents major currency units -> multiplied by 100 and rounded: Math.round(num * 100).
 * 4. If integer:
 *    - Per SpiralDine canonical contract (src/shared/domain/menu/types.ts), prices in the database are stored
 *      in integer minor units (cents / paise).
 *    - Arbitrary thresholds (e.g. < 50 or parent price ratios) are STRICTLY PROHIBITED.
 *    - The integer value is preserved as minor units: Math.round(num).
 *    - If the raw value was an integer without explicit minor-unit denomination (e.g. rawPrice was 10 rather than 1000),
 *      it is flagged as isPriceAmbiguous = true with rawPrice preserved for audit and investigation.
 */
export function normalizePriceToCents(
  rawPrice: unknown,
  options?: { allowZero?: boolean; contextWasDecimal?: boolean; explicitMinorUnits?: boolean }
): NormalizedPriceResult {
  if (rawPrice === null || rawPrice === undefined || rawPrice === '') {
    return { valid: false, priceCents: 0, wasDecimal: false, isPriceAmbiguous: false, rawPrice };
  }
  const num = typeof rawPrice === 'number' ? rawPrice : Number(rawPrice);
  if (!Number.isFinite(num)) {
    return { valid: false, priceCents: 0, wasDecimal: false, isPriceAmbiguous: false, rawPrice };
  }
  if (num < 0 || (!options?.allowZero && num === 0)) {
    return { valid: false, priceCents: 0, wasDecimal: false, isPriceAmbiguous: false, rawPrice };
  }
  if (num === 0 && options?.allowZero) {
    return { valid: true, priceCents: 0, wasDecimal: false, isPriceAmbiguous: false, rawPrice };
  }

  // Fractional decimal currency value (e.g. 12.50 or 4.99), string with decimal point, or context was decimal
  const isStringDecimal = typeof rawPrice === 'string' && rawPrice.includes('.');
  const isNumericDecimal = num % 1 !== 0;
  if (isStringDecimal || isNumericDecimal || options?.contextWasDecimal) {
    return {
      valid: true,
      priceCents: Math.round(num * 100),
      wasDecimal: true,
      isPriceAmbiguous: false,
      rawPrice,
    };
  }

  // Integer price representation:
  // Preserved as minor units per canonical contract without arbitrary threshold heuristics
  const intVal = Math.round(num);
  const isAmbiguous = !options?.explicitMinorUnits && intVal > 0 && intVal < 100;

  return {
    valid: true,
    priceCents: intVal,
    wasDecimal: false,
    isPriceAmbiguous: isAmbiguous,
    rawPrice,
  };
}

export interface WaiterMenuCategoryDto {
  id: string;
  name: string;
  description: string;
  displayOrder: number;
  isActive: boolean;
  imageUrl: string | null;
}

export interface WaiterMenuItemDto {
  id: string;
  name: string;
  description: string;
  categoryId: string;
  categoryName: string;
  priceCents: number;
  discountPriceCents: number | null;
  rawPrice?: unknown;
  isPriceAmbiguous?: boolean;
  imageUrl: string | null;
  preparationTimeMinutes: number;
  isVeg: boolean;
  isAvailable: boolean;
  isPublished: boolean;
  isBestSeller: boolean;
  isRecommended: boolean;
  spiceLevel: string;
  tags: string[];
  station: string | null;
  preparationMethod: 'fresh' | 'batch';
  availableServings: number | null;
  lowStockThreshold: number | null;
  autoUnavailable: boolean;
  showServingsToStaff: boolean;
  allowRefill: boolean;
  branchId: string | null;
  updatedAt: number;
}

export interface WaiterMenuVariantDto {
  id: string;
  itemId: string;
  name: string;
  priceCents: number;
  priceOffsetCents: number | null;
  rawPrice?: unknown;
  isPriceAmbiguous?: boolean;
  isAvailable: boolean;
}

export interface WaiterMenuAddonDto {
  id: string;
  itemId: string | null;
  name: string;
  priceCents: number;
  rawPrice?: unknown;
  isPriceAmbiguous?: boolean;
  isAvailable: boolean;
  isGlobal: boolean;
  applicableItems: string[];
}

export interface WaiterMenuComboDto {
  id: string;
  name: string;
  description: string;
  priceCents: number;
  rawPrice?: unknown;
  isPriceAmbiguous?: boolean;
  items: Array<{ itemId: string; itemName?: string; quantity: number }>;
  isAvailable: boolean;
  isPublished: boolean;
  imageUrl: string | null;
}

export interface MenuListDependencies {
  authDeps?: AuthDependencies;
  db?: {
    collection: (path: string) => {
      get: () => Promise<{ docs: Array<{ id: string; data: () => Record<string, unknown> }> }>;
      doc?: (id: string) => {
        get: () => Promise<{ exists: boolean; data: () => Record<string, unknown> }>;
      };
    };
  };
}

/**
 * Serverless API endpoint: GET /api/waiter/menu
 * Returns branch-authorized, sanitized, and price-normalized menu data for SpiralDine Waiter.
 *
 * Security Invariants:
 * 1. Cryptographically verified Bearer token with live /users/{uid} profile lookup.
 * 2. Strict server-side branch verification (client branch filter is never trusted).
 * 3. Authoritative price normalization to integer minor units (cents / paise) with zero arbitrary thresholds.
 * 4. Filters out unpublished, archived, and inactive items/categories.
 * 5. Multi-tenant isolation: documents read strictly from restaurants/{tenantId}/menu/default/*.
 * 6. Includes configured restaurant currency and currencySymbol.
 */
export async function handleGetMenu(
  req: VercelRequest,
  res: VercelResponse,
  deps?: MenuListDependencies
) {
  if (req.method === 'OPTIONS') {
    return res.status(200).end();
  }

  if (req.method !== 'GET') {
    return res.status(405).json({
      error: 'Method Not Allowed. Only GET is permitted.',
      code: 'METHOD_NOT_ALLOWED',
      statusCode: 405,
      timestamp: Date.now(),
    });
  }

  try {
    const queryTenantId = typeof req.query.tenantId === 'string' ? req.query.tenantId.trim() : undefined;
    const queryBranchId = typeof req.query.branchId === 'string' ? req.query.branchId.trim() : undefined;

    // 1. Authorize active waiter context with server-side branch verification
    const ctx: VerifiedWaiterContext = await requireActiveWaiterContext(
      req,
      {
        targetTenantId: queryTenantId,
        targetBranchId: queryBranchId,
      },
      deps?.authDeps
    );

    const db = deps?.db ?? getAdminDb();
    const basePath = `restaurants/${ctx.tenantId}/menu/default`;
    const filterBranchId = ctx.authorizedBranchId;

    // 2. Fetch restaurant configuration for currency & symbol
    let currency = 'INR';
    let currencySymbol = '₹';
    try {
      const restCol = (db as any).collection('restaurants');
      if (restCol && typeof restCol.doc === 'function') {
        const restDocRef = restCol.doc(ctx.tenantId);
        const restSnap = await restDocRef.get();
        if (restSnap && restSnap.exists) {
          const restData = typeof restSnap.data === 'function' ? restSnap.data() : (restSnap.data || {});
          const resolvedCode = String(restData.currency || restData.settings?.currency || 'INR').trim().toUpperCase() || 'INR';
          currency = resolvedCode;
          const defaultSymbol = currency === 'USD' ? '$' : currency === 'EUR' ? '€' : currency === 'GBP' ? '£' : currency === 'AED' ? 'AED' : '₹';
          currencySymbol = String(restData.currencySymbol || restData.settings?.currencySymbol || defaultSymbol).trim() || '₹';
        }
      }
    } catch (currErr) {
      console.warn('[handleGetMenu] Restaurant currency lookup notice:', currErr);
    }

    // 3. Fetch categories, items, variants, addons, combos in parallel
    const [categoriesSnap, itemsSnap, variantsSnap, addonsSnap, combosSnap] = await Promise.all([
      db.collection(`${basePath}/categories`).get().catch(() => ({ docs: [] })),
      db.collection(`${basePath}/items`).get().catch(() => ({ docs: [] })),
      db.collection(`${basePath}/variants`).get().catch(() => ({ docs: [] })),
      db.collection(`${basePath}/addons`).get().catch(() => ({ docs: [] })),
      db.collection(`${basePath}/combos`).get().catch(() => ({ docs: [] })),
    ]);

    // 4. Process Categories
    const validCategoryMap = new Map<string, string>();
    const categories: WaiterMenuCategoryDto[] = [];

    for (const doc of categoriesSnap.docs) {
      const data = doc.data();
      const isActive = data.isActive !== false;
      const isArchived = data.isArchived === true || data.archived === true;
      if (!isActive || isArchived) continue;

      const name = String(data.name || doc.id).trim();
      const displayOrder = Number(data.displayOrder ?? 0);
      const imageUrl = (data.imageUrl || data.image || null) as string | null;

      categories.push({
        id: doc.id,
        name,
        description: String(data.description || '').trim(),
        displayOrder: isNaN(displayOrder) ? 0 : displayOrder,
        isActive: true,
        imageUrl: imageUrl ? String(imageUrl).trim() : null,
      });

      validCategoryMap.set(doc.id, name);
    }

    // Sort categories by displayOrder ASC, then name ASC
    categories.sort((a, b) => {
      if (a.displayOrder !== b.displayOrder) {
        return a.displayOrder - b.displayOrder;
      }
      return a.name.localeCompare(b.name);
    });

    // 5. Process Menu Items
    const items: WaiterMenuItemDto[] = [];
    const validItemIdSet = new Set<string>();
    const itemPriceMap = new Map<string, number>();

    // Variant and addon collectors that also capture inline item definitions
    const variants: WaiterMenuVariantDto[] = [];
    const addons: WaiterMenuAddonDto[] = [];

    for (const doc of itemsSnap.docs) {
      const data = doc.data();

      // Check published & active & archived status
      const isPublished = data.isPublished !== false && data.published !== false && data.status !== 'unpublished';
      const isArchived = data.isArchived === true || data.archived === true || data.status === 'archived';
      const isActive = data.isActive !== false && data.status !== 'disabled';

      if (!isPublished || isArchived || !isActive) {
        continue;
      }

      // Branch isolation: if item is tagged with a specific branchId, filter cross-branch items
      const itemBranchId = (data.branchId as string)?.trim() || null;
      if (filterBranchId !== '*' && filterBranchId !== 'all') {
        if (itemBranchId && itemBranchId.toLowerCase() !== filterBranchId.toLowerCase()) {
          continue; // Belongs to another branch
        }
      }

      // Price Normalization
      const rawPrice = data.priceCents ?? data.priceInCents ?? data.price;
      const explicitMinorUnits = data.priceCents !== undefined || data.priceInCents !== undefined;
      const priceNorm = normalizePriceToCents(rawPrice, { allowZero: false, explicitMinorUnits });
      if (!priceNorm.valid) {
        console.warn(`[handleGetMenu] Skipping item "${doc.id}" with invalid price:`, rawPrice);
        continue;
      }

      // Discount price normalization
      let discountPriceCents: number | null = null;
      const rawDiscount = data.discountPriceCents ?? data.discountPrice;
      if (rawDiscount !== undefined && rawDiscount !== null && rawDiscount !== '') {
        const explicitDiscountMinor = data.discountPriceCents !== undefined;
        const discountNorm = normalizePriceToCents(rawDiscount, {
          allowZero: false,
          contextWasDecimal: priceNorm.wasDecimal,
          explicitMinorUnits: explicitDiscountMinor,
        });
        if (discountNorm.valid && discountNorm.priceCents < priceNorm.priceCents && discountNorm.priceCents > 0) {
          discountPriceCents = discountNorm.priceCents;
        }
      }

      // Category resolution
      const categoryId = String(data.categoryId || '').trim();
      const categoryName = validCategoryMap.get(categoryId) || String(data.category || 'General').trim();

      // Availability and batch inventory calculations
      let isAvailable = data.isAvailable !== false && data.available !== false && data.availability !== false;
      const preparationMethod = (data.preparationMethod === 'batch' ? 'batch' : 'fresh') as 'fresh' | 'batch';
      const availableServings = typeof data.availableServings === 'number' ? data.availableServings : null;
      const lowStockThreshold = typeof data.lowStockThreshold === 'number' ? data.lowStockThreshold : null;
      const autoUnavailable = data.autoUnavailable !== false;
      const showServingsToStaff = data.showServingsToStaff !== false;
      const allowRefill = data.allowRefill !== false;

      if (preparationMethod === 'batch' && autoUnavailable && availableServings !== null && availableServings <= 0) {
        isAvailable = false;
      }

      const prepTime = Number(data.preparationTime ?? data.prepTime ?? 15);
      const safePrepTime = isNaN(prepTime) || prepTime < 1 ? 15 : prepTime;

      const rawTags = Array.isArray(data.tags) ? data.tags.map((t) => String(t).trim()).filter(Boolean) : [];
      const imageUrl = (data.imageUrl || data.image || null) as string | null;

      const updatedAtRaw = data.updatedAt || data.updated_at || data.lastUpdated;
      let updatedAt = Date.now();
      if (typeof updatedAtRaw === 'number') {
        updatedAt = updatedAtRaw;
      } else if (typeof updatedAtRaw === 'string') {
        const parsed = Date.parse(updatedAtRaw);
        if (!isNaN(parsed)) updatedAt = parsed;
      }

      items.push({
        id: doc.id,
        name: String(data.name || doc.id).trim(),
        description: String(data.description || '').trim(),
        categoryId,
        categoryName,
        priceCents: priceNorm.priceCents,
        discountPriceCents,
        rawPrice: priceNorm.rawPrice,
        isPriceAmbiguous: priceNorm.isPriceAmbiguous,
        imageUrl: imageUrl ? String(imageUrl).trim() : null,
        preparationTimeMinutes: safePrepTime,
        isVeg: Boolean(data.isVeg ?? data.veg ?? data.vegetarian ?? false),
        isAvailable,
        isPublished: true,
        isBestSeller: Boolean(data.isBestSeller ?? data.bestseller ?? false),
        isRecommended: Boolean(data.isRecommended ?? data.recommended ?? false),
        spiceLevel: String(data.spiceLevel || 'none').toLowerCase().trim(),
        tags: rawTags,
        station: (data.station as string)?.trim() || null,
        preparationMethod,
        availableServings,
        lowStockThreshold,
        autoUnavailable,
        showServingsToStaff,
        allowRefill,
        branchId: itemBranchId,
        updatedAt,
      });

      validItemIdSet.add(doc.id);
      itemPriceMap.set(doc.id, priceNorm.priceCents);

      // Support inline item variants if present in the document
      if (Array.isArray(data.variants)) {
        for (let vIdx = 0; vIdx < data.variants.length; vIdx++) {
          const v = data.variants[vIdx];
          if (v && typeof v === 'object') {
            const vId = String(v.id || `${doc.id}_var_${vIdx + 1}`).trim();
            const rawVPrice = v.priceCents ?? v.price;
            const explicitVMinor = v.priceCents !== undefined;
            const vPriceNorm = normalizePriceToCents(rawVPrice, {
              allowZero: false,
              explicitMinorUnits: explicitVMinor,
            });
            if (vPriceNorm.valid) {
              variants.push({
                id: vId,
                itemId: doc.id,
                name: String(v.name || 'Standard').trim(),
                priceCents: vPriceNorm.priceCents,
                priceOffsetCents: null,
                rawPrice: vPriceNorm.rawPrice,
                isPriceAmbiguous: vPriceNorm.isPriceAmbiguous,
                isAvailable: v.isAvailable !== false && v.available !== false,
              });
            }
          }
        }
      }

      // Support inline item addons if present in the document
      if (Array.isArray(data.addons)) {
        for (let aIdx = 0; aIdx < data.addons.length; aIdx++) {
          const a = data.addons[aIdx];
          if (a && typeof a === 'object') {
            const aId = String(a.id || `${doc.id}_addon_${aIdx + 1}`).trim();
            const rawAPrice = a.priceCents ?? a.price;
            const explicitAMinor = a.priceCents !== undefined;
            const aPriceNorm = normalizePriceToCents(rawAPrice, {
              allowZero: true,
              explicitMinorUnits: explicitAMinor,
            });
            if (aPriceNorm.valid) {
              addons.push({
                id: aId,
                itemId: doc.id,
                name: String(a.name || aId).trim(),
                priceCents: aPriceNorm.priceCents,
                rawPrice: aPriceNorm.rawPrice,
                isPriceAmbiguous: aPriceNorm.isPriceAmbiguous,
                isAvailable: a.isAvailable !== false && a.available !== false,
                isGlobal: false,
                applicableItems: [doc.id],
              });
            }
          }
        }
      }
    }

    // 6. Process Top-Level Variants collection (authoritative Firestore path)
    for (const doc of variantsSnap.docs) {
      const data = doc.data();
      const itemId = String(data.itemId || data.menuItemId || '').trim();
      if (!itemId || !validItemIdSet.has(itemId)) {
        continue; // Orphaned variant
      }

      // Skip if already parsed from inline item definition
      if (variants.some((v) => v.id === doc.id)) {
        continue;
      }

      const rawPrice = data.priceCents ?? data.price;
      const explicitMinorUnits = data.priceCents !== undefined;
      const priceNorm = normalizePriceToCents(rawPrice, {
        allowZero: false,
        explicitMinorUnits,
      });
      if (!priceNorm.valid) {
        continue;
      }

      let priceOffsetCents: number | null = null;
      if (data.priceOffset !== undefined && data.priceOffset !== null) {
        const offsetNorm = normalizePriceToCents(data.priceOffset, { allowZero: true });
        if (offsetNorm.valid) {
          priceOffsetCents = offsetNorm.priceCents;
        }
      }

      const isAvailable = data.isAvailable !== false && data.available !== false;

      variants.push({
        id: doc.id,
        itemId,
        name: String(data.name || 'Standard').trim(),
        priceCents: priceNorm.priceCents,
        priceOffsetCents,
        rawPrice: priceNorm.rawPrice,
        isPriceAmbiguous: priceNorm.isPriceAmbiguous,
        isAvailable,
      });
    }

    // 7. Process Top-Level Add-ons collection (authoritative Firestore path)
    for (const doc of addonsSnap.docs) {
      const data = doc.data();
      if (addons.some((a) => a.id === doc.id)) {
        continue; // Skip if already captured
      }

      const rawPrice = data.priceCents ?? data.price;
      const explicitMinorUnits = data.priceCents !== undefined;
      const priceNorm = normalizePriceToCents(rawPrice, {
        allowZero: true,
        explicitMinorUnits,
      });
      if (!priceNorm.valid) {
        continue;
      }

      const isAvailable = data.isAvailable !== false && data.available !== false;
      const isGlobal = Boolean(data.isGlobal ?? false);
      const rawItemId = (data.itemId as string)?.trim() || null;
      const rawApplicable = Array.isArray(data.applicableItems)
        ? data.applicableItems.map((id) => String(id).trim()).filter(Boolean)
        : [];

      // Add-on must either be global, attached to a valid item, or have applicable items
      if (!isGlobal && !rawItemId && rawApplicable.length === 0) {
        continue;
      }

      addons.push({
        id: doc.id,
        itemId: rawItemId && validItemIdSet.has(rawItemId) ? rawItemId : null,
        name: String(data.name || doc.id).trim(),
        priceCents: priceNorm.priceCents,
        rawPrice: priceNorm.rawPrice,
        isPriceAmbiguous: priceNorm.isPriceAmbiguous,
        isAvailable,
        isGlobal,
        applicableItems: rawApplicable,
      });
    }

    // 8. Process Combos
    const combos: WaiterMenuComboDto[] = [];
    for (const doc of combosSnap.docs) {
      const data = doc.data();
      const isPublished = data.isPublished !== false && data.published !== false;
      const isArchived = data.isArchived === true || data.archived === true;
      if (!isPublished || isArchived) continue;

      const rawPrice = data.priceCents ?? data.price;
      const explicitMinorUnits = data.priceCents !== undefined;
      const priceNorm = normalizePriceToCents(rawPrice, {
        allowZero: false,
        explicitMinorUnits,
      });
      if (!priceNorm.valid) continue;

      const isAvailable = data.isAvailable !== false && data.available !== false;
      const rawItems = Array.isArray(data.items) ? data.items : [];
      const comboItems: Array<{ itemId: string; itemName?: string; quantity: number }> = [];

      for (const item of rawItems) {
        if (item && typeof item === 'object') {
          const itId = String(item.itemId || '').trim();
          const itName = item.itemName ? String(item.itemName).trim() : undefined;
          const qty = Number(item.quantity ?? 1);
          if (itId) {
            comboItems.push({
              itemId: itId,
              itemName: itName,
              quantity: isNaN(qty) || qty < 1 ? 1 : qty,
            });
          }
        }
      }

      const imageUrl = (data.imageUrl || data.image || null) as string | null;

      combos.push({
        id: doc.id,
        name: String(data.name || doc.id).trim(),
        description: String(data.description || '').trim(),
        priceCents: priceNorm.priceCents,
        rawPrice: priceNorm.rawPrice,
        isPriceAmbiguous: priceNorm.isPriceAmbiguous,
        items: comboItems,
        isAvailable,
        isPublished: true,
        imageUrl: imageUrl ? String(imageUrl).trim() : null,
      });
    }

    // 9. Return structured response
    return res.status(200).json({
      success: true,
      tenantId: ctx.tenantId,
      branchId: ctx.authorizedBranchId,
      currency,
      currencySymbol,
      syncedAt: Date.now(),
      counts: {
        categories: categories.length,
        items: items.length,
        variants: variants.length,
        addons: addons.length,
        combos: combos.length,
      },
      categories,
      items,
      variants,
      addons,
      combos,
    });
  } catch (error) {
    return handleWaiterAuthError(res, error);
  }
}

export default handleGetMenu;
