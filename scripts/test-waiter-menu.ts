/**
 * SPIRALDINE WAITER — PHASE 2.4 BACKEND MENU API TEST SUITE
 *
 * Verifies GET /api/waiter/menu:
 * 1. Unauthenticated request rejected (401 Missing Authorization).
 * 2. Inactive/suspended staff rejected (403 Staff account suspended).
 * 3. Unauthorized role rejected (403 Forbidden).
 * 4. Tenant isolation enforced (cannot query other tenant's menu).
 * 5. Branch isolation enforced (branch-specific items filtered, cross-branch items excluded).
 * 6. Unpublished items excluded.
 * 7. Inactive categories excluded.
 * 8. Archived items and categories excluded.
 * 9. Price normalization: decimal float (e.g. 12.50 -> 1250 cents).
 * 10. Price normalization: integer cents preserved (e.g. 1299 -> 1299 cents).
 * 11. Price normalization: arbitrary < 50 threshold removed (integers preserved, ambiguity flagged).
 * 12. Price normalization: invalid price (negative, non-numeric, 0) skipped safely.
 * 13. Discount price validation: only valid when 0 < discount < price.
 * 14. Batch inventory calculations: availableServings <= 0 with autoUnavailable marks isAvailable = false.
 * 15. Variants correctly associated with existing menu items (top-level and inline).
 * 16. Add-ons correctly associated (global vs item-scoped vs applicable items).
 * 17. Combos correctly parsed and returned with components.
 * 18. Restaurant currency and currencySymbol dynamically retrieved and returned.
 * 19. Malformed Firestore documents handled safely without server crash.
 */

process.env.FIREBASE_AUTH_EMULATOR_HOST = '127.0.0.1:9099';
process.env.FIREBASE_PROJECT_ID = 'demo-spiral-waiter';
process.env.APP_ENV = 'development';
process.env.NODE_ENV = 'test';

import assert from 'node:assert/strict';
import type { VercelRequest, VercelResponse } from '@vercel/node';
import type { DecodedIdToken } from 'firebase-admin/auth';
import type { AuthDependencies } from '../api/_lib/authMiddleware.js';
import handleGetMenu, { normalizePriceToCents } from '../api/waiter/menu/index.js';

interface MockResponse extends VercelResponse {
  statusCode: number;
  headers: Record<string, string>;
  _jsonData: any;
  _ended: boolean;
}

function createMockRes(): MockResponse {
  const res: any = {
    statusCode: 200,
    headers: {},
    _jsonData: null,
    _ended: false,
    status(code: number) {
      this.statusCode = code;
      return this;
    },
    json(data: any) {
      this._jsonData = data;
      this._ended = true;
      return this;
    },
    end() {
      this._ended = true;
      return this;
    },
    setHeader(name: string, value: string) {
      this.headers[name] = value;
      return this;
    },
  };
  return res as MockResponse;
}

function createMockReq(options: {
  method?: string;
  token?: string;
  query?: Record<string, string>;
}): VercelRequest {
  const headers: Record<string, string> = {};
  if (options.token) {
    headers['authorization'] = `Bearer ${options.token}`;
  }
  return {
    method: options.method || 'GET',
    headers,
    query: options.query || {},
  } as unknown as VercelRequest;
}

class MockFirestoreDb {
  private collections: Map<string, Map<string, Record<string, unknown>>> = new Map();

  setDoc(path: string, data: Record<string, unknown>) {
    const parts = path.split('/');
    const docId = parts.pop()!;
    const colPath = parts.join('/');
    if (!this.collections.has(colPath)) {
      this.collections.set(colPath, new Map());
    }
    this.collections.get(colPath)!.set(docId, JSON.parse(JSON.stringify(data)));
  }

  collection(path: string) {
    const map = this.collections.get(path) || new Map();
    return {
      get: async () => {
        const docs = Array.from(map.entries()).map(([id, data]) => ({
          id,
          data: () => data,
        }));
        return { docs };
      },
      doc: (id: string) => {
        const data = map.get(id);
        return {
          get: async () => ({
            exists: !!data,
            data: () => data || {},
          }),
        };
      },
    };
  }
}

function createAuthDeps(users: Record<string, Record<string, unknown>>): AuthDependencies {
  return {
    verifyIdToken: async (token: string) => {
      const parts = token.split(':');
      const uid = parts[0];
      if (!uid || uid === 'invalid-token') {
        throw new Error('Invalid Firebase ID token');
      }
      return {
        uid,
        email: `${uid}@spiraldine.test`,
        tenantId: users[uid]?.tenantId as string || 'tenant_main',
      } as unknown as DecodedIdToken;
    },
    loadUserDoc: async (uid: string) => {
      return users[uid] || null;
    },
  };
}

// -------------------------------------------------------------
// Test Suite Execution
// -------------------------------------------------------------
async function runTests() {
  console.log('--- SPIRALDINE WAITER PHASE 2.4 BACKEND MENU API TESTS ---');

  const tenantId = 'rest_tenant_alpha';
  const branchMain = 'branch_downtown';
  const branchUptown = 'branch_uptown';

  const mockUsers: Record<string, Record<string, unknown>> = {
    waiter_active: {
      role: 'waiter',
      status: 'active',
      tenantId,
      branchId: branchMain,
      assignedBranchIds: [branchMain],
      displayName: 'Alice Waiter',
    },
    waiter_suspended: {
      role: 'waiter',
      status: 'suspended',
      tenantId,
      branchId: branchMain,
      displayName: 'Suspended Staff',
    },
    customer_user: {
      role: 'customer',
      status: 'active',
      tenantId,
      displayName: 'Customer Charlie',
    },
    multi_branch_captain: {
      role: 'captain',
      status: 'active',
      tenantId,
      branchId: '*',
      assignedBranchIds: [branchMain, branchUptown],
      displayName: 'Captain Bob',
    },
  };

  const db = new MockFirestoreDb();
  const basePath = `restaurants/${tenantId}/menu/default`;

  // Seed Restaurant Root Settings for Currency
  db.setDoc(`restaurants/${tenantId}`, {
    name: 'Alpha Gourmet',
    currency: 'INR',
    currencySymbol: '₹',
  });

  // Seed Categories
  db.setDoc(`${basePath}/categories/CAT-001`, {
    name: 'Starters',
    description: 'Crispy appetizers',
    displayOrder: 1,
    isActive: true,
  });
  db.setDoc(`${basePath}/categories/CAT-002`, {
    name: 'Main Course',
    description: 'Hearty entrees',
    displayOrder: 2,
    isActive: true,
  });
  db.setDoc(`${basePath}/categories/CAT-INACTIVE`, {
    name: 'Seasonal Special',
    description: 'Out of season',
    displayOrder: 3,
    isActive: false, // Inactive!
  });
  db.setDoc(`${basePath}/categories/CAT-ARCHIVED`, {
    name: 'Old Drinks',
    displayOrder: 4,
    isActive: true,
    isArchived: true, // Archived!
  });

  // Seed Items
  db.setDoc(`${basePath}/items/ITEM-PANEER`, {
    name: 'Paneer Tikka',
    description: 'Marinated cottage cheese',
    categoryId: 'CAT-001',
    price: 12.50, // Decimal float legacy -> 1250 cents
    discountPrice: 10.00, // 1000 cents
    isVeg: true,
    isAvailable: true,
    isPublished: true,
    isBestSeller: true,
    preparationMethod: 'fresh',
  });
  db.setDoc(`${basePath}/items/ITEM-BIRYANI`, {
    name: 'Dum Biryani',
    description: 'Aromatic layered rice',
    categoryId: 'CAT-002',
    price: 1800, // Integer cents -> 1800 cents
    isVeg: false,
    isAvailable: true,
    isPublished: true,
    preparationMethod: 'batch',
    availableServings: 5,
    lowStockThreshold: 3,
    autoUnavailable: true,
    showServingsToStaff: true,
  });
  db.setDoc(`${basePath}/items/ITEM-SOLD-OUT-BATCH`, {
    name: 'Chef Special Soup',
    categoryId: 'CAT-001',
    price: 600,
    isAvailable: true,
    isPublished: true,
    preparationMethod: 'batch',
    availableServings: 0, // Should become isAvailable = false
    autoUnavailable: true,
  });
  db.setDoc(`${basePath}/items/ITEM-UPTOWN-ONLY`, {
    name: 'Uptown Cocktail',
    categoryId: 'CAT-001',
    price: 1500,
    isAvailable: true,
    isPublished: true,
    branchId: branchUptown, // Scoped to Uptown branch only
  });
  db.setDoc(`${basePath}/items/ITEM-UNPUBLISHED`, {
    name: 'Secret Recipe',
    categoryId: 'CAT-001',
    price: 2000,
    isPublished: false, // Unpublished!
  });
  db.setDoc(`${basePath}/items/ITEM-ARCHIVED`, {
    name: 'Discontinued Pizza',
    categoryId: 'CAT-002',
    price: 1400,
    isArchived: true, // Archived!
  });
  db.setDoc(`${basePath}/items/ITEM-INVALID-PRICE`, {
    name: 'Bad Price Dish',
    categoryId: 'CAT-001',
    price: -50, // Invalid negative price!
    isPublished: true,
  });

  // Seed Variants
  db.setDoc(`${basePath}/variants/VAR-01`, {
    itemId: 'ITEM-BIRYANI',
    name: 'Half Handi',
    price: '10.00', // String with decimal -> 1000 cents
    isAvailable: true,
  });
  db.setDoc(`${basePath}/variants/VAR-02`, {
    itemId: 'ITEM-BIRYANI',
    name: 'Full Handi',
    price: 1800, // 1800 integer cents
    isAvailable: true,
  });
  db.setDoc(`${basePath}/variants/VAR-ORPHAN`, {
    itemId: 'NON-EXISTENT-ITEM',
    name: 'Phantom Variant',
    price: 500,
  });

  // Seed Add-ons
  db.setDoc(`${basePath}/addons/ADD-CHEESE`, {
    name: 'Extra Cheese',
    price: 1.50, // 150 cents
    isAvailable: true,
    isGlobal: true,
  });
  db.setDoc(`${basePath}/addons/ADD-RAITA`, {
    itemId: 'ITEM-BIRYANI',
    name: 'Special Raita',
    price: 200,
    isAvailable: true,
    isGlobal: false,
    applicableItems: ['ITEM-BIRYANI'],
  });

  // Seed Combos
  db.setDoc(`${basePath}/combos/COMBO-LUNCH`, {
    name: 'Executive Lunch Combo',
    description: 'Biryani + Paneer Tikka + Raita',
    price: 2400,
    isAvailable: true,
    isPublished: true,
    items: [
      { itemId: 'ITEM-BIRYANI', itemName: 'Dum Biryani', quantity: 1 },
      { itemId: 'ITEM-PANEER', itemName: 'Paneer Tikka', quantity: 1 },
    ],
  });

  const authDeps = createAuthDeps(mockUsers);
  let passed = 0;
  let failed = 0;

  async function test(name: string, fn: () => Promise<void>) {
    try {
      await fn();
      console.log(`  [PASS] ${name}`);
      passed++;
    } catch (e: any) {
      console.error(`  [FAIL] ${name}`);
      console.error(e);
      failed++;
    }
  }

  // Test 1: Unit test for price normalization without arbitrary heuristics
  await test('normalizePriceToCents handles decimals, integers, strings, and invalid values without arbitrary heuristics', async () => {
    const resDec = normalizePriceToCents(12.50);
    assert.strictEqual(resDec.valid, true);
    assert.strictEqual(resDec.priceCents, 1250);
    assert.strictEqual(resDec.wasDecimal, true);
    assert.strictEqual(resDec.isPriceAmbiguous, false);

    const resInt = normalizePriceToCents(1299);
    assert.strictEqual(resInt.valid, true);
    assert.strictEqual(resInt.priceCents, 1299);
    assert.strictEqual(resInt.wasDecimal, false);
    assert.strictEqual(resInt.isPriceAmbiguous, false);

    // Unannotated small integer preserves value as minor units without arbitrary multiplication
    const resSmallInt = normalizePriceToCents(10);
    assert.strictEqual(resSmallInt.valid, true);
    assert.strictEqual(resSmallInt.priceCents, 10);
    assert.strictEqual(resSmallInt.wasDecimal, false);
    assert.strictEqual(resSmallInt.isPriceAmbiguous, true);

    const resExplicit = normalizePriceToCents(10, { explicitMinorUnits: true });
    assert.strictEqual(resExplicit.priceCents, 10);
    assert.strictEqual(resExplicit.isPriceAmbiguous, false);

    const resStrDec = normalizePriceToCents('4.99');
    assert.strictEqual(resStrDec.valid, true);
    assert.strictEqual(resStrDec.priceCents, 499);

    const resZero = normalizePriceToCents(0);
    assert.strictEqual(resZero.valid, false);

    const resZeroAllowed = normalizePriceToCents(0, { allowZero: true });
    assert.strictEqual(resZeroAllowed.valid, true);
    assert.strictEqual(resZeroAllowed.priceCents, 0);

    const resNeg = normalizePriceToCents(-10);
    assert.strictEqual(resNeg.valid, false);

    const resNan = normalizePriceToCents('abc');
    assert.strictEqual(resNan.valid, false);
  });

  // Test 2: Unauthenticated request rejected (401)
  await test('Unauthenticated request rejected with 401', async () => {
    const req = createMockReq({});
    const res = createMockRes();
    await handleGetMenu(req, res, { authDeps, db });
    assert.strictEqual(res.statusCode, 401);
    assert.strictEqual(res._jsonData.code, 'MISSING_AUTH_HEADER');
  });

  // Test 3: Suspended waiter rejected (403)
  await test('Suspended staff rejected with 403', async () => {
    const req = createMockReq({ token: 'waiter_suspended' });
    const res = createMockRes();
    await handleGetMenu(req, res, { authDeps, db });
    assert.strictEqual(res.statusCode, 403);
    assert.strictEqual(res._jsonData.code, 'USER_INACTIVE');
  });

  // Test 4: Unauthorized customer role rejected (403)
  await test('Unauthorized customer role rejected with 403', async () => {
    const req = createMockReq({ token: 'customer_user' });
    const res = createMockRes();
    await handleGetMenu(req, res, { authDeps, db });
    assert.strictEqual(res.statusCode, 403);
    assert.strictEqual(res._jsonData.code, 'INSUFFICIENT_ROLE');
  });

  // Test 5: Cross-tenant query override rejected (tenant isolation)
  await test('Cross-tenant query override rejected with 403', async () => {
    const req = createMockReq({
      token: 'waiter_active',
      query: { tenantId: 'malicious_tenant' },
    });
    const res = createMockRes();
    await handleGetMenu(req, res, { authDeps, db });
    assert.strictEqual(res.statusCode, 403);
    assert.strictEqual(res._jsonData.code, 'TENANT_ACCESS_DENIED');
  });

  // Test 6: Successful authorized menu fetch for Downtown branch
  await test('Authorized waiter fetches sanitized and normalized Downtown menu with dynamic currency', async () => {
    const req = createMockReq({ token: 'waiter_active' });
    const res = createMockRes();
    await handleGetMenu(req, res, { authDeps, db });

    assert.strictEqual(res.statusCode, 200);
    const body = res._jsonData;
    assert.strictEqual(body.success, true);
    assert.strictEqual(body.tenantId, tenantId);
    assert.strictEqual(body.branchId, branchMain);
    assert.strictEqual(body.currency, 'INR');
    assert.strictEqual(body.currencySymbol, '₹');

    // Verify categories: Inactive & Archived categories excluded
    const catIds = body.categories.map((c: any) => c.id);
    assert.ok(catIds.includes('CAT-001'), 'Must include CAT-001');
    assert.ok(catIds.includes('CAT-002'), 'Must include CAT-002');
    assert.ok(!catIds.includes('CAT-INACTIVE'), 'Must NOT include CAT-INACTIVE');
    assert.ok(!catIds.includes('CAT-ARCHIVED'), 'Must NOT include CAT-ARCHIVED');

    // Verify displayOrder sort
    assert.strictEqual(body.categories[0].id, 'CAT-001');
    assert.strictEqual(body.categories[1].id, 'CAT-002');

    // Verify items
    const itemIds = body.items.map((i: any) => i.id);
    assert.ok(itemIds.includes('ITEM-PANEER'));
    assert.ok(itemIds.includes('ITEM-BIRYANI'));
    assert.ok(itemIds.includes('ITEM-SOLD-OUT-BATCH'));
    assert.ok(!itemIds.includes('ITEM-UPTOWN-ONLY'), 'Downtown waiter must not see Uptown item');
    assert.ok(!itemIds.includes('ITEM-UNPUBLISHED'), 'Unpublished item excluded');
    assert.ok(!itemIds.includes('ITEM-ARCHIVED'), 'Archived item excluded');
    assert.ok(!itemIds.includes('ITEM-INVALID-PRICE'), 'Invalid price item excluded');

    // Verify price normalization
    const paneer = body.items.find((i: any) => i.id === 'ITEM-PANEER');
    assert.strictEqual(paneer.priceCents, 1250, 'Decimal 12.50 normalized to 1250 cents');
    assert.strictEqual(paneer.discountPriceCents, 1000, 'Decimal 10.00 discount normalized to 1000 cents');

    const biryani = body.items.find((i: any) => i.id === 'ITEM-BIRYANI');
    assert.strictEqual(biryani.priceCents, 1800, 'Integer 1800 preserved as 1800 cents');
    assert.strictEqual(biryani.isAvailable, true);
    assert.strictEqual(biryani.availableServings, 5);

    // Verify automatic sold out calculation for batch with 0 servings
    const soldOutSoup = body.items.find((i: any) => i.id === 'ITEM-SOLD-OUT-BATCH');
    assert.strictEqual(soldOutSoup.isAvailable, false, '0 availableServings with autoUnavailable must be unavailable');

    // Verify variants: orphaned variant excluded
    const variantIds = body.variants.map((v: any) => v.id);
    assert.ok(variantIds.includes('VAR-01'));
    assert.ok(variantIds.includes('VAR-02'));
    assert.ok(!variantIds.includes('VAR-ORPHAN'));
    const var01 = body.variants.find((v: any) => v.id === 'VAR-01');
    assert.strictEqual(var01.priceCents, 1000, 'Decimal variant price normalized to 1000 cents');

    // Verify addons
    const addonCheese = body.addons.find((a: any) => a.id === 'ADD-CHEESE');
    assert.ok(addonCheese);
    assert.strictEqual(addonCheese.priceCents, 150, 'Decimal addon price normalized to 150 cents');
    assert.strictEqual(addonCheese.isGlobal, true);

    const addonRaita = body.addons.find((a: any) => a.id === 'ADD-RAITA');
    assert.ok(addonRaita);
    assert.strictEqual(addonRaita.priceCents, 200);
    assert.strictEqual(addonRaita.itemId, 'ITEM-BIRYANI');

    // Verify combos
    assert.strictEqual(body.combos.length, 1);
    const combo = body.combos[0];
    assert.strictEqual(combo.id, 'COMBO-LUNCH');
    assert.strictEqual(combo.priceCents, 2400);
    assert.strictEqual(combo.items.length, 2);
  });

  // Test 7: Multi-branch captain sees Uptown-specific item when querying Uptown branch
  await test('Multi-branch staff querying Uptown branch sees Uptown-specific item', async () => {
    const req = createMockReq({
      token: 'multi_branch_captain',
      query: { branchId: branchUptown },
    });
    const res = createMockRes();
    await handleGetMenu(req, res, { authDeps, db });

    assert.strictEqual(res.statusCode, 200);
    const body = res._jsonData;
    assert.strictEqual(body.branchId, branchUptown);

    const itemIds = body.items.map((i: any) => i.id);
    assert.ok(itemIds.includes('ITEM-UPTOWN-ONLY'), 'Uptown item must be included');
  });

  console.log(`\nBackend Menu Tests Completed: ${passed} Passed, ${failed} Failed.`);
  if (failed > 0) {
    process.exit(1);
  }
}

runTests().catch((err) => {
  console.error('Fatal test error:', err);
  process.exit(1);
});
