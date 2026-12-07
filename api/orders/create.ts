import type { VercelRequest, VercelResponse } from '@vercel/node';
import type { Firestore } from 'firebase-admin/firestore';
import {
  adminDb,
  FieldValue,
  FirebaseAdminInitError,
  deepSanitize,
} from '../_lib/firebaseAdmin.js';
import {
  handleAuthError,
  isAccountStatusAllowed,
  requireAuthenticatedUser,
  VerifiedAuthContext,
  normalizeRole,
  type AuthDependencies,
} from '../_lib/authMiddleware.js';
import {
  calculateMembershipDiscount,
  resolveEligibleSpecialBenefit,
} from '../_lib/specialBenefitsService.js';
import type { ISpecialBenefit } from '../../src/shared/domain/specialBenefits/types.js';
import { createOrGetCanonicalKot } from '../_lib/kotBackendService.js';
import { inferItemStation } from '../_lib/stationUtils.js';
import {
  checkIdempotency,
  saveIdempotency,
  computePayloadHash,
  IDEMPOTENCY_TTL_MILLIS,
  IdempotencyConflictError,
  IdempotencyActorMismatchError,
  IdempotencyOperationMismatchError,
  IdempotencyResourceMismatchError,
  IdempotencyExpiredError,
} from '../_lib/idempotencyService.js';
import {
  assertValidDocId,
  isValidDocId,
  DocumentIdValidationError,
  validateTableNumberInput,
} from '../_lib/docIdValidator.js';
import { resolveBranchAuthorization } from '../_lib/waiterAuthMiddleware.js';
import { sendInternalErrorResponse } from '../_lib/errorResponse.js';

interface OrderItemInput {
  itemId?: unknown;
  orderItemId?: unknown;
  tenantId?: unknown;
  count?: unknown;
  notes?: unknown;
  station?: unknown;
  specialInstructions?: unknown;
  variantId?: unknown;
  addonIds?: unknown;
  seatNumber?: unknown;
}

interface VerifiedOrderItem {
  orderItemId: string;
  itemId: string;
  name: string;
  count: number;
  notes: string;
  pricePerUnit: number;
  image: string;
  isVeg: boolean;
  category: string;
  categoryId?: string;
  station: string;
  status: 'NOT_STARTED';
  prepStatus: 'NOT_STARTED';
  specialInstructions?: string;
  seatNumber?: number;
  variantId?: string;
  variantName?: string;
  selectedVariant?: { id: string; name: string; price: number };
  addonIds?: string[];
  addonNames?: string[];
  selectedAddons?: Array<{ id: string; name: string; price: number }>;
}

interface OrderCreateBody {
  tenantId?: unknown;
  tableNumber?: unknown;
  items?: unknown;
  customerId?: unknown;
  tableRestaurantId?: unknown;
  tableId?: unknown;
  orderId?: unknown;
  idempotencyKey?: unknown;
  sessionId?: unknown;
  discount?: unknown;
  couponCode?: unknown;
  orderType?: unknown;
  isAdditionalOrder?: unknown;
  orderSequence?: unknown;
  primaryOrderId?: unknown;
  customerName?: unknown;
  phone?: unknown;
  branchId?: unknown;
  tableName?: unknown;
  orderSource?: unknown;
  specialInstructions?: unknown;
  // Client might attempt to send forged staff attribution:
  staffId?: unknown;
  staffRole?: unknown;
  staffName?: unknown;
  createdByStaffId?: unknown;
  createdByStaffRole?: unknown;
  waiterId?: unknown;
  waiterName?: unknown;
}

const AUTHORIZED_STAFF_ROLES = new Set([
  'owner',
  'restaurant_owner',
  'admin',
  'manager',
  'cashier',
  'waiter',
  'chef',
  'kitchen_staff',
  'super_admin',
]);

/**
 * Serverless API endpoint: POST /api/orders/create
 * Provides trusted server-side Firebase Admin ID token verification,
 * dual-path authorization (Customer QR vs. Verified Staff Walk-In),
 * canonical pricing recalculation, atomic KOT ticket generation, and persistence.
 */
export default async function handler(
  req: VercelRequest,
  res: VercelResponse,
  db?: Firestore,
  authDeps?: AuthDependencies
) {
  if (req.method === 'OPTIONS') {
    return res.status(200).end();
  }

  const firestore = db || adminDb;

  if (req.method !== 'POST') {
    return res.status(405).json({ error: 'Method Not Allowed. Only POST is permitted.' });
  }

  const body = (req.body || {}) as OrderCreateBody;
  const { tenantId, tableNumber, items, customerId } = body;

  // 1. Structural & canonical document ID validation
  if (
    tenantId === undefined ||
    tenantId === null ||
    tableNumber === undefined ||
    tableNumber === null ||
    !items ||
    !Array.isArray(items) ||
    items.length === 0
  ) {
    return res.status(400).json({
      error:
        'Missing required order fields: tenantId, tableNumber, and a non-empty items array are required.',
    });
  }

  if (items.length > 200) {
    return res.status(400).json({
      error: 'Order creation rejected: An order cannot exceed 200 line items.',
      code: 'MAX_ITEMS_EXCEEDED',
    });
  }

  if (body.discount !== undefined && body.discount !== null) {
    if (typeof body.discount !== 'number' || !Number.isFinite(body.discount) || body.discount < 0 || body.discount > 10_000_000) {
      return res.status(400).json({
        error: 'Order creation rejected: discount must be a finite non-negative number.',
        code: 'INVALID_NUMERIC_INPUT',
      });
    }
  }

  if (body.orderSequence !== undefined && body.orderSequence !== null) {
    if (
      typeof body.orderSequence !== 'number' ||
      !Number.isSafeInteger(body.orderSequence) ||
      body.orderSequence < 1 ||
      body.orderSequence > 1000
    ) {
      return res.status(400).json({
        error: 'Order creation rejected: orderSequence must be an integer between 1 and 1000.',
        code: 'INVALID_NUMERIC_INPUT',
      });
    }
  }

  if (body.couponCode !== undefined && body.couponCode !== null && (typeof body.couponCode !== 'string' || body.couponCode.trim().length > 64)) {
    return res.status(400).json({
      error: 'Order creation rejected: couponCode must be a string of 64 characters or fewer.',
      code: 'INVALID_INPUT_LENGTH',
    });
  }

  if (body.customerName !== undefined && body.customerName !== null && (typeof body.customerName !== 'string' || body.customerName.trim().length > 120)) {
    return res.status(400).json({
      error: 'Order creation rejected: customerName must be a string of 120 characters or fewer.',
      code: 'INVALID_INPUT_LENGTH',
    });
  }

  if (body.phone !== undefined && body.phone !== null && (typeof body.phone !== 'string' || body.phone.trim().length > 32)) {
    return res.status(400).json({
      error: 'Order creation rejected: phone must be a string of 32 characters or fewer.',
      code: 'INVALID_INPUT_LENGTH',
    });
  }

  if (body.tableName !== undefined && body.tableName !== null && (typeof body.tableName !== 'string' || body.tableName.trim().length > 64)) {
    return res.status(400).json({
      error: 'Order creation rejected: tableName must be a string of 64 characters or fewer.',
      code: 'INVALID_INPUT_LENGTH',
    });
  }

  if (body.specialInstructions !== undefined && body.specialInstructions !== null && (typeof body.specialInstructions !== 'string' || body.specialInstructions.length > 500)) {
    return res.status(400).json({
      error: 'Order creation rejected: specialInstructions must be a string of 500 characters or fewer.',
      code: 'INVALID_INPUT_LENGTH',
    });
  }

  let cleanTenantId: string;
  try {
    cleanTenantId = assertValidDocId(tenantId, 'tenantId');
    if (body.branchId !== undefined && body.branchId !== null && body.branchId !== '') {
      assertValidDocId(body.branchId, 'branchId');
    }
    if (body.tableId !== undefined && body.tableId !== null && body.tableId !== '') {
      assertValidDocId(body.tableId, 'tableId');
    }
    if (body.orderId !== undefined && body.orderId !== null && body.orderId !== '') {
      assertValidDocId(body.orderId, 'orderId');
    }
    if (body.sessionId !== undefined && body.sessionId !== null && body.sessionId !== '') {
      assertValidDocId(body.sessionId, 'sessionId');
    }
    if (body.primaryOrderId !== undefined && body.primaryOrderId !== null && body.primaryOrderId !== '') {
      assertValidDocId(body.primaryOrderId, 'primaryOrderId');
    }
    if (body.idempotencyKey !== undefined && body.idempotencyKey !== null && body.idempotencyKey !== '') {
      assertValidDocId(body.idempotencyKey, 'idempotencyKey');
    }
    if (typeof req.headers['x-idempotency-key'] === 'string' && req.headers['x-idempotency-key'] !== '') {
      assertValidDocId(req.headers['x-idempotency-key'], 'x-idempotency-key');
    }
    if (body.customerId !== undefined && body.customerId !== null && body.customerId !== '') {
      assertValidDocId(body.customerId, 'customerId');
    }
    for (const rawItem of items) {
      const itm = (rawItem && typeof rawItem === 'object' ? rawItem : {}) as OrderItemInput;
      assertValidDocId(itm.itemId, 'itemId');
      if (itm.variantId !== undefined && itm.variantId !== null && itm.variantId !== '') {
        assertValidDocId(itm.variantId, 'variantId');
      }
      if (Array.isArray(itm.addonIds)) {
        for (const addonId of itm.addonIds) {
          if (addonId !== undefined && addonId !== null && addonId !== '') {
            assertValidDocId(addonId, 'addonId');
          }
        }
      }
    }
  } catch (idErr) {
    if (idErr instanceof DocumentIdValidationError) {
      return res.status(400).json({ success: false, error: idErr.message, code: idErr.code });
    }
    throw idErr;
  }

  const parsedTableNum = validateTableNumberInput(tableNumber);
  if (!parsedTableNum.ok) {
    return res.status(400).json({
      success: false,
      error: parsedTableNum.error,
      code: 'INVALID_DOCUMENT_ID',
    });
  }

  // 2. Cryptographic Authentication & Dual-Path Verification
  // Guest QR diners authenticate via Firebase Anonymous Auth; allowAnonymous=true is intentional.
  let authUser: VerifiedAuthContext;
  try {
    authUser = await requireAuthenticatedUser(
      req,
      { allowAnonymous: true, checkRevoked: true, allowCachedRevocation: true },
      authDeps
    );
  } catch (authErr: unknown) {
    return handleAuthError(res, authErr);
  }

  // Determine if the caller is an active, verified staff member of this restaurant
  let isStaffCaller = false;
  let staffUserDoc: Record<string, unknown> | null = null;
  let staffCanonicalRole = 'waiter';
  let serverStaffAttribution: {
    staffId: string;
    staffRole: string;
    staffName: string;
  } | null = null;

  if (!authUser.isAnonymous) {
    try {
      const userDocRef = firestore.collection('users').doc(authUser.uid);
      const userDocSnap = await userDocRef.get();

      if (userDocSnap.exists) {
        const userData = (userDocSnap.data() as Record<string, unknown>) || {};
        const normalizedUserRole = normalizeRole(userData.role);
        const userTenantId =
          (typeof userData.tenantId === 'string' && userData.tenantId) ||
          (typeof userData.restaurantId === 'string' && userData.restaurantId) ||
          null;

        const isSuperAdmin =
          authUser.isSuperAdmin === true && normalizedUserRole === 'super_admin';
        const isTenantStaff = userTenantId === cleanTenantId || isSuperAdmin;
        const isUserActive = isAccountStatusAllowed(userData.status);

        if (!isUserActive) {
          return res.status(403).json({
            error: 'Forbidden: User account is inactive, suspended, or pending verification.',
            code: 'USER_INACTIVE',
          });
        }

        if (
          isTenantStaff &&
          isUserActive &&
          normalizedUserRole &&
          AUTHORIZED_STAFF_ROLES.has(normalizedUserRole)
        ) {
          const reqBranch = typeof body.branchId === 'string' && body.branchId.trim() ? body.branchId.trim() : undefined;
          const branchAuth = resolveBranchAuthorization(userData, reqBranch, normalizedUserRole as any);
          if (reqBranch && !branchAuth.isAuthorized) {
            return res.status(403).json({
              error: `Forbidden: Staff member is not authorized for branch "${reqBranch}".`,
            });
          }

          isStaffCaller = true;
          staffUserDoc = userData;
          staffCanonicalRole = normalizedUserRole;
          serverStaffAttribution = {
            staffId: authUser.uid,
            staffRole: normalizedUserRole,
            staffName: String(userData.name || userData.displayName || authUser.email || 'Staff Member'),
          };
        }
      }
    } catch (staffErr) {
      console.warn('[api/orders/create] Staff verification check notice:', staffErr);
    }
  }

  // Reject waiter order source if not an active, authorized staff member
  if (body.orderSource === 'waiter' && !isStaffCaller) {
    return res.status(403).json({
      error: 'Forbidden: Waiter order creation requires an active, authorized staff member.',
    });
  }

  // Enforce customer path vs staff walk-in path
  let resolvedCustomerId: string;
  let isWalkInOrder = false;

  if (isStaffCaller) {
    // Staff Walk-In Path: staff creates order on behalf of a walk-in or phone customer
    isWalkInOrder = true;
    if (typeof customerId === 'string' && customerId.trim() && customerId.trim() !== authUser.uid) {
      // If staff specified a distinct customerId (e.g. existing loyalty diner)
      resolvedCustomerId = customerId.trim();
    } else {
      // Collision-safe walk-in customer identity (does NOT use Date.now() alone)
      const randomSuffix = Math.random().toString(36).substring(2, 10).toUpperCase();
      resolvedCustomerId = `WALKIN-${cleanTenantId.slice(0, 6)}-${randomSuffix}`;
    }
  } else {
    // Customer Self-Service / QR Path:
    // Authenticated customer UID must match requested customerId (if provided)
    if (typeof customerId === 'string' && customerId.trim() && customerId.trim() !== authUser.uid) {
      return res.status(403).json({
        error: `Forbidden: Authenticated UID (${authUser.uid}) does not match requested customerId (${customerId}).`,
      });
    }
    resolvedCustomerId = authUser.uid;
  }

  const verifiedUid = resolvedCustomerId;

  try {
    // 3. Restaurant & Settings Validation
    const restDocRef = firestore.collection('restaurants').doc(cleanTenantId);
    const restDocSnap = await restDocRef.get();
    let restaurantSettings: Record<string, unknown> = {};

    if (!restDocSnap.exists) {
      const tenantDocRef = firestore.collection('tenants').doc(cleanTenantId);
      const tenantDocSnap = await tenantDocRef.get();
      if (!tenantDocSnap.exists) {
        return res
          .status(400)
          .json({ error: `Order creation rejected: Restaurant "${cleanTenantId}" does not exist.` });
      }
      const tenantData = (tenantDocSnap.data() as Record<string, unknown>) || {};
      if (tenantData.status === 'inactive' || tenantData.status === 'suspended') {
        return res.status(400).json({
          error: `Order creation rejected: Restaurant "${cleanTenantId}" is currently inactive.`,
        });
      }
      restaurantSettings =
        (tenantData.settings as Record<string, unknown> | undefined) || tenantData;
    } else {
      const restData = (restDocSnap.data() as Record<string, unknown>) || {};
      if (restData.status === 'inactive' || restData.isActive === false) {
        return res.status(400).json({
          error: `Order creation rejected: Restaurant "${cleanTenantId}" is currently inactive.`,
        });
      }
      restaurantSettings = (restData.settings as Record<string, unknown> | undefined) || restData;
    }

    // 4. Table Ownership & Status Validation
    if (
      typeof body.tableRestaurantId === 'string' &&
      body.tableRestaurantId &&
      body.tableRestaurantId !== cleanTenantId
    ) {
      return res.status(400).json({
        error: `Order creation rejected: Table does not belong to restaurant "${cleanTenantId}".`,
      });
    }

    const { cleanTableNum } = parsedTableNum;
    const isWalkInNoTable = cleanTableNum.toLowerCase() === 'walk-in' || cleanTableNum.toLowerCase() === 'walkin';

    const derivedFallbackSlug = cleanTableNum.replace(/\s+/g, '-').replace(/[^A-Za-z0-9_-]/g, '');
    let resolvedTableId =
      typeof body.tableId === 'string' && body.tableId.trim()
        ? assertValidDocId(body.tableId, 'tableId')
        : isWalkInNoTable
          ? 'TBL-WALKIN'
          : assertValidDocId(`TBL-${derivedFallbackSlug || 'TABLE'}`, 'tableId');
    let existingTableData: Record<string, unknown> = {};
    let resolvedTableDocRef: FirebaseFirestore.DocumentReference | null = null;

    if (!isWalkInNoTable) {
      const tablesColRef = firestore
        .collection('restaurants')
        .doc(cleanTenantId)
        .collection('tables');
      let tableDocRef = tablesColRef.doc(resolvedTableId);
      let tableSnap = await tableDocRef.get();

      // Fallback: if tableId did not match doc ID directly (e.g. customer scanned QR without tableId or doc uses UUID),
      // look up the physical table doc by normalized tableNumber / number within the branch.
      if (!tableSnap.exists && cleanTableNum) {
        const allTablesSnap = await tablesColRef.get();
        const reqBranch = typeof body.branchId === 'string' && body.branchId.trim() ? body.branchId.trim().toLowerCase() : '';
        let bestDoc: FirebaseFirestore.QueryDocumentSnapshot | null = null;
        for (const doc of allTablesSnap.docs) {
          const d = (doc.data() as Record<string, unknown>) || {};
          if (d.isArchived === true || d.archived === true || d.isActive === false) continue;
          const docNum = String(d.tableNumber || d.number || d.tableName || d.name || '')
            .replace(/^(table|tbl)[-\s]*/i, '')
            .trim();
          if (docNum.toLowerCase() !== cleanTableNum.toLowerCase()) continue;
          const docBranch = String(d.branchId || '').trim().toLowerCase();
          if (reqBranch && docBranch === reqBranch) {
            bestDoc = doc;
            break;
          }
          if (!bestDoc) bestDoc = doc;
        }
        if (bestDoc) {
          tableDocRef = bestDoc.ref;
          resolvedTableId = bestDoc.id;
          tableSnap = bestDoc;
        }
      }

      resolvedTableDocRef = tableDocRef;
      if (tableSnap.exists) {
        const tableData = (tableSnap.data() as Record<string, unknown>) || {};
        existingTableData = tableData;
        if (tableData.restaurantId && tableData.restaurantId !== cleanTenantId) {
          return res.status(400).json({
            error: `Order creation rejected: Table does not belong to restaurant "${cleanTenantId}".`,
          });
        }
        if (tableData.isActive === false || String(tableData.status).toLowerCase() === 'disabled') {
          return res.status(400).json({
            error: `Order creation rejected: Table "${cleanTableNum}" is currently disabled.`,
          });
        }
      }
    }

    // 5. Idempotency Check & Authorized Duplicate Order Verification (P3-F02)
    const cleanIdempotencyKey =
      (typeof body.idempotencyKey === 'string' && body.idempotencyKey) ||
      (typeof req.headers['x-idempotency-key'] === 'string' ? req.headers['x-idempotency-key'] : '');

    const payloadHash = computePayloadHash(body);
    let verifiedIdempRecordMatches = false;

    if (cleanIdempotencyKey) {
      assertValidDocId(cleanIdempotencyKey, 'idempotencyKey');
      const idempCheck = await checkIdempotency(firestore, {
        tenantId: cleanTenantId,
        idempotencyKey: cleanIdempotencyKey,
        payloadHash,
        actorUid: authUser.uid,
        operation: 'CREATE_ORDER',
        targetTableId: resolvedTableId,
      });

      if (idempCheck.isReplay && idempCheck.responseBody) {
        verifiedIdempRecordMatches = true;
        return res.status(idempCheck.statusCode || 200).json(idempCheck.responseBody);
      }
    }

    const rawOrderId =
      (typeof body.orderId === 'string' ? assertValidDocId(body.orderId, 'orderId') : '') ||
      cleanIdempotencyKey;
    const targetOrderId =
      rawOrderId ||
      `ORD-${new Date().toISOString().slice(0, 10).replace(/-/g, '')}-${Math.random()
        .toString(36)
        .substring(2, 8)
        .toUpperCase()}`;

    assertValidDocId(targetOrderId, 'orderId');

    const canAccessExistingOrder = (existingData: Record<string, unknown>): boolean => {
      const existingTenant =
        typeof existingData.tenantId === 'string' ? existingData.tenantId.trim() : '';
      if (existingTenant && existingTenant !== cleanTenantId) {
        return false;
      }

      if (isStaffCaller && staffUserDoc) {
        const existingBranch =
          typeof existingData.branchId === 'string' && existingData.branchId.trim()
            ? existingData.branchId.trim()
            : undefined;
        return resolveBranchAuthorization(
          staffUserDoc,
          existingBranch,
          staffCanonicalRole as any
        ).isAuthorized;
      }

      const existingOwnerUid =
        typeof existingData.customerId === 'string' ? existingData.customerId.trim() : '';
      if (!authUser.isAnonymous && existingOwnerUid.length > 0 && existingOwnerUid === authUser.uid) {
        return true;
      }

      if (verifiedIdempRecordMatches) {
        return true;
      }

      return false;
    };

    const existingOrderRef = firestore
      .collection('restaurants')
      .doc(cleanTenantId)
      .collection('orders')
      .doc(targetOrderId);
    const existingOrderSnap = await existingOrderRef.get();

    if (existingOrderSnap.exists) {
      const existingData = (existingOrderSnap.data() as Record<string, unknown>) || {};
      if (!canAccessExistingOrder(existingData)) {
        return res.status(409).json({
          success: false,
          code: 'ORDER_ID_ALREADY_EXISTS',
          error: 'Order ID already exists.',
        });
      }

      return res.status(200).json({
        success: true,
        orderId: targetOrderId,
        order: { ...existingData, id: targetOrderId, orderId: targetOrderId },
        primaryOrderId:
          (typeof existingData.primaryOrderId === 'string' && existingData.primaryOrderId) ||
          targetOrderId,
        sessionId:
          (typeof existingData.sessionId === 'string' && existingData.sessionId) ||
          (typeof body.sessionId === 'string' ? body.sessionId : ''),
        isDuplicate: true,
      });
    }

    // 6. Retrieve Canonical Menu Items & Recalculate Subtotal
    let authoritativeSubtotal = 0;
    const verifiedItems: VerifiedOrderItem[] = [];

    for (let idx = 0; idx < items.length; idx++) {
      const rawItem = items[idx];
      const itemReq = (rawItem || {}) as OrderItemInput;
      if (!isValidDocId(itemReq.itemId)) {
        return res
          .status(400)
          .json({
            success: false,
            error: 'Order creation rejected: Each item must contain a valid canonical itemId.',
            code: 'INVALID_DOCUMENT_ID',
          });
      }
      const itemId = itemReq.itemId;

      if (typeof itemReq.tenantId === 'string' && itemReq.tenantId && itemReq.tenantId !== cleanTenantId) {
        return res.status(400).json({
          error: `Order creation rejected: Cross-tenant item injection detected. Item "${itemId}" belongs to another restaurant.`,
        });
      }

      if (typeof itemReq.notes === 'string' && itemReq.notes.length > 300) {
        return res.status(400).json({
          error: `Order creation rejected: notes for item "${itemId}" must be 300 characters or fewer.`,
          code: 'INVALID_INPUT_LENGTH',
        });
      }
      if (typeof itemReq.specialInstructions === 'string' && itemReq.specialInstructions.length > 300) {
        return res.status(400).json({
          error: `Order creation rejected: specialInstructions for item "${itemId}" must be 300 characters or fewer.`,
          code: 'INVALID_INPUT_LENGTH',
        });
      }

      const count = Number(itemReq.count);
      if (typeof itemReq.count !== 'number' || !Number.isSafeInteger(count) || count <= 0) {
        return res.status(400).json({
          error: `Order creation rejected: Invalid quantity (${String(
            itemReq.count
          )}) for item "${itemId}". Quantity must be a positive integer.`,
        });
      }
      if (count > 100) {
        return res.status(400).json({
          error: `Order creation rejected: Quantity exceeds maximum allowable order limit (100) for item "${itemId}".`,
        });
      }

      const itemRef = firestore
        .collection('restaurants')
        .doc(cleanTenantId)
        .collection('menu')
        .doc('default')
        .collection('items')
        .doc(itemId);
      const itemSnap = await itemRef.get();

      if (!itemSnap.exists) {
        return res.status(400).json({
          error: `Order creation rejected: Menu item "${itemId}" does not exist in the restaurant menu.`,
        });
      }

      const canonicalItem = (itemSnap.data() as Record<string, unknown>) || {};
      const itemName = String(canonicalItem.name || itemId);

      if (canonicalItem.tenantId && canonicalItem.tenantId !== cleanTenantId) {
        return res.status(400).json({
          error: `Order creation rejected: Cross-tenant item injection detected. Item "${itemId}" belongs to another restaurant.`,
        });
      }

      if (
        canonicalItem.isAvailable === false ||
        canonicalItem.available === false ||
        canonicalItem.availability === false
      ) {
        return res.status(400).json({
          error: `Order creation rejected: Menu item "${itemName}" is currently sold out.`,
        });
      }

      if (
        canonicalItem.isPublished === false ||
        canonicalItem.published === false ||
        canonicalItem.status === 'unpublished'
      ) {
        return res.status(400).json({
          error: `Order creation rejected: Menu item "${itemName}" is currently unpublished and cannot be ordered.`,
        });
      }

      let unitPrice = Number(canonicalItem.discountPrice || canonicalItem.price || 0);
      if (unitPrice <= 0) {
        unitPrice = Number(canonicalItem.price || 0);
      }
      if (unitPrice <= 0) {
        return res.status(400).json({
          error: `Order creation rejected: Canonical price for "${itemName}" is invalid.`,
        });
      }

      // Variant validation if specified
      let selectedVariant: { id: string; name: string; price: number } | undefined = undefined;
      const rawVariantId =
        itemReq.variantId !== undefined && itemReq.variantId !== null && itemReq.variantId !== ''
          ? assertValidDocId(itemReq.variantId, 'variantId')
          : undefined;

      if (rawVariantId) {
        const variantRef = firestore
          .collection('restaurants')
          .doc(cleanTenantId)
          .collection('menu')
          .doc('default')
          .collection('variants')
          .doc(rawVariantId);
        const variantSnap = await variantRef.get();
        let variantData: Record<string, unknown> | null = null;

        if (variantSnap.exists) {
          variantData = (variantSnap.data() as Record<string, unknown>) || {};
        } else if (Array.isArray(canonicalItem.variants)) {
          const inlineV = (canonicalItem.variants as Array<Record<string, unknown>>).find(
            (v) => String(v.id || v.variantId) === rawVariantId
          );
          if (inlineV) variantData = inlineV;
        }

        if (!variantData) {
          return res.status(400).json({
            error: `Order creation rejected: Specified variant "${rawVariantId}" does not exist.`,
          });
        }

        if (variantData.isAvailable === false || variantData.available === false) {
          return res.status(400).json({
            error: `Order creation rejected: Variant "${String(variantData.name || rawVariantId)}" is currently sold out.`,
          });
        }

        const variantItemId = typeof variantData.itemId === 'string' ? variantData.itemId.trim() : '';
        if (variantItemId && variantItemId !== itemId) {
          return res.status(400).json({
            error: `Order creation rejected: Variant "${rawVariantId}" does not belong to menu item "${itemId}".`,
          });
        }

        if (typeof variantData.price === 'number' && variantData.price > 0) {
          unitPrice = variantData.price;
        } else if (typeof variantData.priceOffset === 'number') {
          unitPrice += variantData.priceOffset;
        }

        selectedVariant = {
          id: rawVariantId,
          name: String(variantData.name || rawVariantId),
          price: unitPrice,
        };
      }

      // Addons validation if specified
      const selectedAddons: Array<{ id: string; name: string; price: number }> = [];
      const rawAddonIds = Array.isArray(itemReq.addonIds) ? (itemReq.addonIds as string[]) : [];

      if (rawAddonIds.length > 0) {
        for (const addonId of rawAddonIds) {
          if (addonId === undefined || addonId === null || addonId === '') continue;
          const cleanAddonId = assertValidDocId(addonId, 'addonId');

          const addonRef = firestore
            .collection('restaurants')
            .doc(cleanTenantId)
            .collection('menu')
            .doc('default')
            .collection('addons')
            .doc(cleanAddonId);
          const addonSnap = await addonRef.get();
          let addonData: Record<string, unknown> | null = null;

          if (addonSnap.exists) {
            addonData = (addonSnap.data() as Record<string, unknown>) || {};
          } else if (Array.isArray(canonicalItem.addons)) {
            const inlineA = (canonicalItem.addons as Array<Record<string, unknown>>).find(
              (a) => String(a.id || a.addonId) === cleanAddonId
            );
            if (inlineA) addonData = inlineA;
          }

          if (!addonData) {
            return res.status(400).json({
              error: `Order creation rejected: Addon "${cleanAddonId}" does not exist.`,
            });
          }

          if (addonData.isAvailable === false || addonData.available === false) {
            return res.status(400).json({
              error: `Order creation rejected: Addon "${String(addonData.name || cleanAddonId)}" is currently unavailable.`,
            });
          }

          const addonPrice = Number(addonData.price || 0);
          if (addonPrice < 0) {
            return res.status(400).json({
              error: `Order creation rejected: Addon "${cleanAddonId}" has an invalid negative price.`,
            });
          }

          unitPrice += addonPrice;
          selectedAddons.push({
            id: cleanAddonId,
            name: String(addonData.name || cleanAddonId),
            price: addonPrice,
          });
        }
      }

      const lineTotal = unitPrice * count;
      authoritativeSubtotal += lineTotal;

      const stableOrderItemId =
        typeof itemReq.orderItemId === 'string' && itemReq.orderItemId.trim()
          ? itemReq.orderItemId.trim()
          : `${targetOrderId}_item_${idx + 1}`;

      const canonicalStation = inferItemStation({
        station: itemReq.station,
        category: canonicalItem.category,
        categoryId: canonicalItem.categoryId,
        name: itemName,
      });

      verifiedItems.push({
        orderItemId: stableOrderItemId,
        itemId,
        name: itemName,
        count,
        notes: typeof itemReq.notes === 'string' ? itemReq.notes.slice(0, 200) : '',
        pricePerUnit: unitPrice,
        image: String(canonicalItem.image || canonicalItem.imageUrl || ''),
        isVeg: Boolean(canonicalItem.isVeg ?? canonicalItem.veg ?? false),
        category: String(canonicalItem.category || canonicalItem.categoryId || ''),
        categoryId:
          typeof canonicalItem.categoryId === 'string' ? canonicalItem.categoryId : undefined,
        station: canonicalStation,
        status: 'NOT_STARTED',
        prepStatus: 'NOT_STARTED',
        specialInstructions:
          typeof itemReq.specialInstructions === 'string'
            ? itemReq.specialInstructions.slice(0, 200)
            : undefined,
        seatNumber:
          Number.isInteger(Number(itemReq.seatNumber)) &&
          Number(itemReq.seatNumber) >= 1 &&
          Number(itemReq.seatNumber) <= 30
            ? Number(itemReq.seatNumber)
            : undefined,
        variantId: selectedVariant?.id,
        variantName: selectedVariant?.name,
        selectedVariant: selectedVariant,
        addonIds: selectedAddons.map((a) => a.id),
        addonNames: selectedAddons.map((a) => a.name),
        selectedAddons: selectedAddons.length > 0 ? selectedAddons : undefined,
      });
    }

    if (authoritativeSubtotal <= 0) {
      return res.status(400).json({
        error: 'Order creation rejected: Authoritative order subtotal must be greater than 0.',
      });
    }

    // 7. Authoritative Special Benefits & Automatic Discount Evaluation
    let appliedSpecialBenefit: ISpecialBenefit | null = null;
    let specialBenefitDiscount = 0;
    let specialBenefitCalc: ReturnType<typeof calculateMembershipDiscount> | null = null;

    if (!authUser.isAnonymous && !isWalkInOrder) {
      try {
        const phone =
          typeof authUser.decodedToken.phone_number === 'string'
            ? authUser.decodedToken.phone_number
            : null;
        const email = authUser.emailVerified && authUser.email ? authUser.email : null;

        appliedSpecialBenefit = await resolveEligibleSpecialBenefit({
          uid: verifiedUid,
          phone,
          email,
          emailVerified: authUser.emailVerified,
          tenantId: cleanTenantId,
        });

        if (appliedSpecialBenefit) {
          specialBenefitCalc = calculateMembershipDiscount(
            authoritativeSubtotal,
            appliedSpecialBenefit
          );
          specialBenefitDiscount = specialBenefitCalc.discountAmount;
        }
      } catch (sbErr) {
        console.warn('[api/orders/create] Special benefits resolution notice:', sbErr);
      }
    }

    // 7b. Restaurant Coupon Evaluation (Non-stacking)
    let couponDiscount = 0;
    let matchedPromotionId: string | null = null;
    const rawDiscount = typeof body.discount === 'number' ? body.discount : 0;
    const hasCouponCode = typeof body.couponCode === 'string' && body.couponCode.trim().length > 0;

    if (rawDiscount > 0 || hasCouponCode) {
      if (!hasCouponCode) {
        return res.status(400).json({
          error: 'Order creation rejected: Custom discount without a valid coupon code is not allowed.',
        });
      }
      const rawCode = String(body.couponCode).trim().toUpperCase();

      const promoCol = firestore
        .collection('restaurants')
        .doc(cleanTenantId)
        .collection('promotions');
      const promoSnap = await promoCol.where('code', '==', rawCode).get();

      let promoData: Record<string, unknown> | null = null;
      if (!promoSnap.empty) {
        promoData = promoSnap.docs[0].data() as Record<string, unknown>;
        matchedPromotionId = promoSnap.docs[0].id;
      } else {
        const promoSnapAlt = await promoCol.where('couponCode', '==', rawCode).get();
        if (!promoSnapAlt.empty) {
          promoData = promoSnapAlt.docs[0].data() as Record<string, unknown>;
          matchedPromotionId = promoSnapAlt.docs[0].id;
        } else if (isValidDocId(rawCode)) {
          const couponRef = firestore
            .collection('restaurants')
            .doc(cleanTenantId)
            .collection('coupons')
            .doc(rawCode);
          const couponSnap = await couponRef.get();
          if (couponSnap.exists) {
            promoData = (couponSnap.data() as Record<string, unknown>) || {};
          }
        }
      }

      if (!promoData) {
        return res.status(400).json({
          error: `Order creation rejected: Coupon code "${rawCode}" is invalid or expired.`,
        });
      }

      const nowMs = Date.now();
      const isStatusActive = promoData.status === 'active' || promoData.isActive === true;
      if (!isStatusActive) {
        return res.status(400).json({
          error: `Order creation rejected: Coupon code "${rawCode}" is currently inactive or paused.`,
        });
      }

      if (promoData.startDate) {
        const startMs = new Date(String(promoData.startDate)).getTime();
        if (!Number.isNaN(startMs) && nowMs < startMs) {
          return res.status(400).json({
            error: `Order creation rejected: Coupon code "${rawCode}" is not yet active.`,
          });
        }
      }

      if (promoData.endDate) {
        const endMs = new Date(String(promoData.endDate)).getTime();
        if (!Number.isNaN(endMs) && nowMs > endMs) {
          return res.status(400).json({
            error: `Order creation rejected: Coupon code "${rawCode}" has expired.`,
          });
        }
      }

      if (typeof promoData.globalUsageLimit === 'number' && promoData.globalUsageLimit > 0) {
        if (Number(promoData.redemptionCount || 0) >= promoData.globalUsageLimit) {
          return res.status(400).json({
            error: `Order creation rejected: Coupon code "${rawCode}" has reached its maximum global redemptions.`,
          });
        }
      }

      const minOrder = Number(
        promoData.minOrderSubtotal || promoData.minOrderValue || promoData.minOrder || 0
      );
      if (minOrder > 0 && authoritativeSubtotal < minOrder) {
        return res.status(400).json({
          error: `Order creation rejected: Minimum order subtotal of ₹${minOrder} is required for coupon "${rawCode}".`,
        });
      }

      let eligibleSubtotal = authoritativeSubtotal;
      const applicableItemIds = Array.isArray(promoData.applicableItemIds)
        ? (promoData.applicableItemIds as string[])
        : [];
      const applicableCategoryIds = Array.isArray(promoData.applicableCategoryIds)
        ? (promoData.applicableCategoryIds as string[])
        : [];

      const hasItemScope = applicableItemIds.length > 0;
      const hasCategoryScope = applicableCategoryIds.length > 0;

      if (hasItemScope || hasCategoryScope) {
        eligibleSubtotal = verifiedItems.reduce((acc, item) => {
          const itemMatch = hasItemScope && applicableItemIds.includes(item.itemId);
          const catMatch =
            hasCategoryScope &&
            ((item.category && applicableCategoryIds.includes(item.category)) ||
              (item.categoryId && applicableCategoryIds.includes(item.categoryId)));
          if (itemMatch || catMatch) {
            return acc + item.pricePerUnit * item.count;
          }
          return acc;
        }, 0);

        if (eligibleSubtotal <= 0) {
          return res.status(400).json({
            error: `Order creation rejected: Coupon code "${rawCode}" is only applicable to selected items or categories.`,
          });
        }
      }

      const isPercent =
        promoData.discountType === 'percentage' ||
        promoData.type === 'percentage' ||
        Boolean(promoData.percentage);
      const discountVal = Number(
        promoData.discountValue || promoData.value || promoData.percentage || promoData.amount || 0
      );

      if (isPercent) {
        couponDiscount = Math.round(eligibleSubtotal * (discountVal / 100));
      } else {
        couponDiscount = Math.min(eligibleSubtotal, discountVal);
      }

      const maxDiscount = Number(promoData.maxDiscountAmount || promoData.maxDiscount || 0);
      if (maxDiscount > 0) {
        couponDiscount = Math.min(couponDiscount, maxDiscount);
      }
    }

    // Determine final authoritative discount
    let authoritativeDiscount = 0;
    let resolvedDiscountLabel: string | undefined = undefined;
    let resolvedDiscountType: 'percentage' | 'fixed' | 'coupon' | undefined = undefined;
    let resolvedDiscountPercent: number | undefined = undefined;

    if (specialBenefitDiscount > 0 && specialBenefitDiscount >= couponDiscount) {
      authoritativeDiscount = specialBenefitDiscount;
      resolvedDiscountLabel = 'Special member discount applied';
      resolvedDiscountType = 'percentage';
      resolvedDiscountPercent = appliedSpecialBenefit?.discountPercentage;
      matchedPromotionId = null;
    } else if (couponDiscount > 0) {
      authoritativeDiscount = couponDiscount;
      resolvedDiscountLabel = hasCouponCode
        ? `Coupon ${String(body.couponCode).trim().toUpperCase()}`
        : undefined;
      resolvedDiscountType = 'coupon';
      appliedSpecialBenefit = null;
    }

    const configuredTaxPercent =
      restaurantSettings.taxPercent !== undefined
        ? Number(restaurantSettings.taxPercent)
        : restaurantSettings.taxRate !== undefined
          ? Number(restaurantSettings.taxRate)
          : 5;

    const configuredServiceChargePercent =
      body.orderType === 'dine_in' || !body.orderType
        ? restaurantSettings.serviceCharge !== undefined
          ? Number(restaurantSettings.serviceCharge)
          : restaurantSettings.serviceChargePercent !== undefined
            ? Number(restaurantSettings.serviceChargePercent)
            : 5
        : 0;

    const taxableBase = Math.max(0, authoritativeSubtotal - authoritativeDiscount);
    const authoritativeTax = Math.round(taxableBase * (configuredTaxPercent / 100));
    const authoritativeServiceCharge = Math.round(
      taxableBase * (configuredServiceChargePercent / 100)
    );
    const authoritativeTotal = taxableBase + authoritativeTax + authoritativeServiceCharge;

    const sessionId =
      (typeof body.sessionId === 'string' && body.sessionId
        ? assertValidDocId(body.sessionId, 'sessionId')
        : '') ||
      `SES-${new Date().toISOString().slice(0, 10).replace(/-/g, '')}-${Math.random()
        .toString(36)
        .substring(2, 8)
        .toUpperCase()}`;

    const seqNum = typeof body.orderSequence === 'number' ? body.orderSequence : 0;
    const clientPrimaryOrderId =
      typeof body.primaryOrderId === 'string' && body.primaryOrderId
        ? assertValidDocId(body.primaryOrderId, 'primaryOrderId')
        : '';

    // Server-authoritative dining session resolution: guarantee one single primaryOrderId & bill per session
    let resolvedSessionPrimaryId = '';
    let existingSessionOrderCount = 0;
    const sessionDocRef = firestore
      .collection('restaurants')
      .doc(cleanTenantId)
      .collection('diningSessions')
      .doc(sessionId);

    if (sessionId.startsWith('SES-')) {
      try {
        const [sessionDocSnap, existingOrdersSnap] = await Promise.all([
          sessionDocRef.get(),
          firestore
            .collection('restaurants')
            .doc(cleanTenantId)
            .collection('orders')
            .where('sessionId', '==', sessionId)
            .get(),
        ]);

        const unpaidSessionOrders = existingOrdersSnap.docs
          .map((d) => ({ id: d.id, ...(d.data() as Record<string, unknown>) }))
          .filter((o) => {
            const st = String(o.status || '').toUpperCase();
            return st !== 'CANCELLED' && o.paymentStatus !== 'paid' && o.id !== targetOrderId;
          })
          .sort((a, b) => {
            const seqA = Number(a.orderSequence || 1);
            const seqB = Number(b.orderSequence || 1);
            if (seqA !== seqB) return seqA - seqB;
            return String(a.createdAt || '').localeCompare(String(b.createdAt || ''));
          });

        existingSessionOrderCount = unpaidSessionOrders.length;
        if (unpaidSessionOrders.length > 0) {
          const earliest = unpaidSessionOrders[0];
          resolvedSessionPrimaryId = String(
            earliest.primaryOrderId || earliest.orderId || earliest.id || ''
          );
        } else if (sessionDocSnap.exists) {
          const sessData = sessionDocSnap.data() as Record<string, unknown> | undefined;
          const sessPrimary = typeof sessData?.primaryOrderId === 'string' ? sessData.primaryOrderId : '';
          if (sessPrimary && sessData?.status !== 'closed' && sessData?.paymentStatus !== 'paid') {
            resolvedSessionPrimaryId = sessPrimary;
          }
        }
      } catch (sessionLookupErr) {
        console.warn('[api/orders/create] Session lookup warning:', sessionLookupErr);
      }
    }

    const isAdditional = Boolean(
      existingSessionOrderCount > 0 || body.isAdditionalOrder || seqNum > 1
    );
    const primaryOrderId =
      resolvedSessionPrimaryId || clientPrimaryOrderId || targetOrderId;
    const orderSequence =
      existingSessionOrderCount > 0
        ? Math.max(seqNum, existingSessionOrderCount + 1)
        : seqNum || (isAdditional ? 2 : 1);
    const nowIso = new Date().toISOString();

    const cleanCouponCode = hasCouponCode ? String(body.couponCode).trim().toUpperCase() : undefined;

    // Derived orderSource
    let resolvedOrderSource = 'qr';
    if (isStaffCaller) {
      if (body.orderSource === 'pos') resolvedOrderSource = 'pos';
      else if (body.orderSource === 'waiter') resolvedOrderSource = 'waiter';
      else resolvedOrderSource = 'walk_in';
    } else {
      resolvedOrderSource = body.orderSource === 'app' ? 'customer_app' : 'customer_qr';
    }

    const validatedOrder = {
      id: targetOrderId,
      orderId: targetOrderId,
      primaryOrderId,
      sessionId,
      orderSequence,
      isAdditionalOrder: isAdditional,
      customerId: verifiedUid,
      customerName:
        typeof body.customerName === 'string' && body.customerName.trim()
          ? body.customerName.trim()
          : isWalkInOrder
            ? 'Walk-in Guest'
            : 'Guest Diner',
      phone:
        typeof body.phone === 'string' && body.phone.trim()
          ? body.phone.trim()
          : isWalkInOrder
            ? ''
            : '+91 98765 43210',
      tenantId: cleanTenantId,
      restaurantId: cleanTenantId,
      branchId: typeof body.branchId === 'string' && body.branchId ? body.branchId : 'main',
      tableId: resolvedTableId,
      tableNumber: cleanTableNum,
      tableName:
        typeof body.tableName === 'string' && body.tableName
          ? body.tableName
          : isWalkInNoTable
            ? 'Walk-in'
            : `Table ${cleanTableNum}`,
      orderType: typeof body.orderType === 'string' && body.orderType ? body.orderType : 'dine_in',
      orderSource: resolvedOrderSource,
      // Staff attribution derived exclusively from server-side verified token/user doc
      createdByStaffId: serverStaffAttribution?.staffId || undefined,
      createdByStaffRole: serverStaffAttribution?.staffRole || undefined,
      createdByStaffName: serverStaffAttribution?.staffName || undefined,
      waiterId: ['waiter', 'captain', 'manager'].includes(serverStaffAttribution?.staffRole || '')
        ? serverStaffAttribution?.staffId
        : undefined,
      waiterName: ['waiter', 'captain', 'manager'].includes(serverStaffAttribution?.staffRole || '')
        ? serverStaffAttribution?.staffName
        : undefined,
      items: verifiedItems,
      subtotal: authoritativeSubtotal,
      tax: authoritativeTax,
      taxPercent: configuredTaxPercent,
      serviceCharge: authoritativeServiceCharge,
      serviceChargePercent: configuredServiceChargePercent,
      discount: authoritativeDiscount,
      discountLabel: resolvedDiscountLabel,
      discountType: resolvedDiscountType,
      discountPercent: resolvedDiscountPercent,
      specialBenefitId: appliedSpecialBenefit?.id || undefined,
      specialBenefitDiscount: appliedSpecialBenefit ? specialBenefitDiscount : undefined,
      specialBenefitFunding: appliedSpecialBenefit?.fundingModel || undefined,
      couponCode: matchedPromotionId ? cleanCouponCode : undefined,
      appliedPromotionId: matchedPromotionId || undefined,
      total: authoritativeTotal,
      totalAmount: authoritativeTotal,
      status: 'NEW',
      paymentStatus: 'pending',
      orderVersion: 1,
      specialInstructions:
        typeof body.specialInstructions === 'string' ? body.specialInstructions.slice(0, 300) : '',
      createdAt: nowIso,
      updatedAt: nowIso,
    };

    const sanitizedOrder = deepSanitize(validatedOrder);

    // 8. Persist Order atomically to prevent concurrent duplicate IDOR/overwrite races
    if (typeof (firestore as any).runTransaction === 'function') {
      const txResult = await (firestore as any).runTransaction(async (tx: any) => {
        const snap = await tx.get(existingOrderRef);
        if (snap.exists) {
          return {
            alreadyExists: true,
            data: (snap.data() as Record<string, unknown>) || {},
          };
        }
        tx.set(existingOrderRef, sanitizedOrder);
        return { alreadyExists: false, data: sanitizedOrder };
      });

      if (txResult.alreadyExists) {
        if (!canAccessExistingOrder(txResult.data)) {
          return res.status(409).json({
            success: false,
            code: 'ORDER_ID_ALREADY_EXISTS',
            error: 'Order ID already exists.',
          });
        }
        return res.status(200).json({
          success: true,
          orderId: targetOrderId,
          order: { ...txResult.data, id: targetOrderId, orderId: targetOrderId },
          primaryOrderId:
            (typeof txResult.data.primaryOrderId === 'string' && txResult.data.primaryOrderId) ||
            targetOrderId,
          sessionId:
            (typeof txResult.data.sessionId === 'string' && txResult.data.sessionId) ||
            sessionId,
          isDuplicate: true,
        });
      }
    } else {
      await existingOrderRef.set(sanitizedOrder);
    }

    // 8a. Update Table document status & session linkage
    if (!isWalkInNoTable) {
      try {
        const tableDocRef =
          resolvedTableDocRef ||
          firestore
            .collection('restaurants')
            .doc(cleanTenantId)
            .collection('tables')
            .doc(resolvedTableId);
        await tableDocRef.set(
          {
            status: 'Occupied',
            tableStatus: 'Occupied',
            customerPresent: true,
            activeOrderId: targetOrderId,
            currentOrderId: targetOrderId,
            activeOrderIds: FieldValue.arrayUnion(targetOrderId),
            subStatus: 'ORDERED',
            diningStatus: 'ordered',
            sessionId: sessionId,
            customerName:
              validatedOrder.customerName ||
              (typeof existingTableData.customerName === 'string' && existingTableData.customerName) ||
              'Walk-in Guest',
            seatedAt: existingTableData.seatedAt || nowIso,
            occupiedAt: existingTableData.occupiedAt || nowIso,
            seatingTime: existingTableData.seatingTime || nowIso,
            updatedAt: nowIso,
          },
          { merge: true }
        );
      } catch (tblUpdateErr) {
        console.warn('[api/orders/create] Table status update notice:', tblUpdateErr);
      }
    }

    // 8b. Update Dining Session document
    try {
      await sessionDocRef.set(
        {
          sessionId,
          tenantId: cleanTenantId,
          restaurantId: cleanTenantId,
          branchId: validatedOrder.branchId,
          tableId: resolvedTableId,
          tableNumber: cleanTableNum,
          tableName: validatedOrder.tableName,
          orderSource: resolvedOrderSource,
          status: 'active',
          activeOrderIds: FieldValue.arrayUnion(targetOrderId),
          primaryOrderId,
          itemsCount: FieldValue.increment(verifiedItems.reduce((acc, it) => acc + it.count, 0)),
          totalAmount: FieldValue.increment(authoritativeTotal),
          updatedAt: nowIso,
        },
        { merge: true }
      );
    } catch (sessionErr) {
      console.warn('[api/orders/create] Dining session update notice:', sessionErr);
    }

    // 8c. Record Special Benefit redemption reservation
    if (appliedSpecialBenefit && specialBenefitCalc) {
      try {
        const redemptionRef = firestore
          .collection('specialBenefits')
          .doc(appliedSpecialBenefit.id)
          .collection('redemptions')
          .doc(`RED-${targetOrderId}`);

        await firestore.runTransaction(async (t) => {
          t.set(redemptionRef, {
            id: `RED-${targetOrderId}`,
            benefitId: appliedSpecialBenefit!.id,
            orderId: targetOrderId,
            tenantId: cleanTenantId,
            restaurantName: String(
              restaurantSettings.name ||
                restaurantSettings.restaurantName ||
                cleanTenantId
            ),
            customerUid: verifiedUid,
            customerEmail: authUser.email || undefined,
            customerPhone:
              typeof authUser.decodedToken.phone_number === 'string'
                ? authUser.decodedToken.phone_number
                : undefined,
            originalSubtotal: authoritativeSubtotal,
            discountPercentage: appliedSpecialBenefit!.discountPercentage,
            discountAmount: specialBenefitDiscount,
            finalPayableAmount: authoritativeTotal,
            fundingModel: appliedSpecialBenefit!.fundingModel || 'platform_funded',
            platformFundedAmount: specialBenefitCalc!.platformFundedAmount,
            restaurantFundedAmount: specialBenefitCalc!.restaurantFundedAmount,
            status: 'reserved',
            reservedAt: nowIso,
          });

          const benefitRef = firestore.collection('specialBenefits').doc(appliedSpecialBenefit!.id);
          t.update(benefitRef, {
            redemptionCount: FieldValue.increment(1),
            lastRedeemedAt: nowIso,
            updatedAt: nowIso,
          });
        });
      } catch (reserveErr) {
        console.warn(
          '[api/orders/create] Benefit reservation metric notice:',
          reserveErr
        );
      }
    }

    // 8c. Record promotion redemption metric
    if (matchedPromotionId) {
      try {
        const promoRef = firestore
          .collection('restaurants')
          .doc(cleanTenantId)
          .collection('promotions')
          .doc(matchedPromotionId);
        await promoRef.update({
          redemptionCount: FieldValue.increment(1),
          'metrics.redemptions': FieldValue.increment(1),
          'metrics.totalDiscountGiven': FieldValue.increment(authoritativeDiscount),
          'metrics.totalRevenueGenerated': FieldValue.increment(authoritativeTotal),
          updatedAt: nowIso,
        });
      } catch (promoRedeemErr) {
        console.warn(
          '[api/orders/create] Promotion redemption metric update notice:',
          promoRedeemErr
        );
      }
    }

    // 9. Persist Canonical KOT Ticket and Initial Print Jobs via Backend Service
    let canonicalKotTicketId = `KOT-${targetOrderId}-R${orderSequence}`;
    try {
      const kotResult = await createOrGetCanonicalKot({
        db: firestore,
        tenantId: cleanTenantId,
        orderId: targetOrderId,
        branchId: String(validatedOrder.branchId),
        tableId: resolvedTableId,
        tableNumber: cleanTableNum,
        tableName: String(validatedOrder.tableName),
        sessionId,
        round: orderSequence,
        isSupplementary: isAdditional,
        items: verifiedItems,
        source: resolvedOrderSource as 'customer_qr' | 'customer_app' | 'waiter' | 'pos' | 'walk_in',
        customerName: String(validatedOrder.customerName),
        waiterId: validatedOrder.waiterId,
        waiterName: validatedOrder.waiterName,
        specialInstructions: validatedOrder.specialInstructions,
        printConsolidatedAll: Boolean(restaurantSettings.printConsolidatedAll),
      });

      canonicalKotTicketId = kotResult.ticket.id;

      // Link canonical KOT back to Order
      await existingOrderRef.update({
        latestKotId: canonicalKotTicketId,
        latestKotNumber: kotResult.ticket.ticketNumber,
        kotIds: FieldValue.arrayUnion(canonicalKotTicketId),
        updatedAt: nowIso,
      });
    } catch (kotErr) {
      console.warn('[api/orders/create] Canonical KOT creation warning:', kotErr);
    }

    // 10. Persist Idempotency Record for reliable retries
    if (cleanIdempotencyKey) {
      try {
        await saveIdempotency(firestore, {
          idempotencyKey: cleanIdempotencyKey,
          actorUid: authUser.uid,
          actorRole: serverStaffAttribution?.staffRole || 'customer',
          tenantId: cleanTenantId,
          branchId: String(validatedOrder.branchId),
          operation: 'CREATE_ORDER',
          targetTableId: resolvedTableId,
          payloadHash,
          statusCode: 200,
          responseBody: {
            success: true,
            orderId: targetOrderId,
            order: sanitizedOrder,
            primaryOrderId,
            sessionId,
            isDuplicate: true,
            kotTicketId: canonicalKotTicketId,
          },
          createdAt: nowIso,
          expiresAt: new Date(Date.now() + IDEMPOTENCY_TTL_MILLIS).toISOString(),
          expiresAtMillis: Date.now() + IDEMPOTENCY_TTL_MILLIS,
        });
      } catch (idempSaveErr) {
        console.warn('[api/orders/create] Idempotency record save notice:', idempSaveErr);
      }
    }

    return res.status(200).json({
      success: true,
      orderId: targetOrderId,
      order: sanitizedOrder,
      primaryOrderId,
      sessionId,
      isDuplicate: false,
      kotTicketId: canonicalKotTicketId,
    });
  } catch (err: unknown) {
    if (err instanceof DocumentIdValidationError) {
      return res.status(400).json({ success: false, error: err.message, code: err.code });
    }
    if (err instanceof FirebaseAdminInitError) {
      return handleAuthError(res, err);
    }
    if (
      err instanceof IdempotencyConflictError ||
      err instanceof IdempotencyOperationMismatchError ||
      err instanceof IdempotencyResourceMismatchError
    ) {
      return res.status(409).json({ success: false, error: err.message, code: err.code });
    }
    if (err instanceof IdempotencyActorMismatchError) {
      return res.status(403).json({ success: false, error: err.message, code: err.code });
    }
    if (err instanceof IdempotencyExpiredError) {
      return res.status(410).json({ success: false, error: err.message, code: err.code });
    }
    return sendInternalErrorResponse(
      res,
      '[API /api/orders/create] Unexpected error',
      err,
      'Unable to process order right now. Please try again shortly.',
      'ORDER_CREATION_INTERNAL_ERROR',
      { success: false }
    );
  }
}
