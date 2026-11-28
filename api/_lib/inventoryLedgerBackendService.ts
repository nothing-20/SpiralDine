import type { Transaction, DocumentReference } from 'firebase-admin/firestore';
import { adminDb } from './firebaseAdmin.js';

export interface BatchDeductionParams {
  tenantId: string;
  orderId: string;
  orderItemId: string;
  itemId: string;
  itemName: string;
  portions: number;
  performedByStaffId: string;
  performedByStaffRole: string;
}

export interface PreparedBatchDeduction {
  needsWrite: boolean;
  alreadyDeducted: boolean;
  isBatchItem: boolean;
  portionsDeducted: number;
  previousServings?: number;
  newServings?: number;
  ledgerRef?: DocumentReference;
  ledgerData?: Record<string, unknown>;
  menuDocRef?: DocumentReference;
  menuUpdatePayload?: Record<string, unknown>;
}

export interface BatchRestockParams {
  tenantId: string;
  orderId: string;
  orderItemId: string;
  itemId: string;
  itemName: string;
  portions: number;
  reason: 'cancellation' | 'refund' | 'manual';
  performedByStaffId: string;
  performedByStaffRole: string;
}

export interface PreparedBatchRestock {
  needsWrite: boolean;
  alreadyRestocked: boolean;
  notPreviouslyDeducted: boolean;
  isBatchItem: boolean;
  portionsRestocked: number;
  previousServings?: number;
  newServings?: number;
  restockRef?: DocumentReference;
  restockData?: Record<string, unknown>;
  menuDocRef?: DocumentReference;
  menuUpdatePayload?: Record<string, unknown>;
}

/**
 * PHASE 1 (READ ONLY): Reads ledger and menu documents to evaluate batch deduction.
 * Must be executed before any writes in the transaction.
 */
export async function prepareBatchDeductionInTx(
  tx: Transaction,
  params: BatchDeductionParams
): Promise<PreparedBatchDeduction> {
  const {
    tenantId,
    orderId,
    orderItemId,
    itemId,
    itemName,
    portions,
    performedByStaffId,
    performedByStaffRole,
  } = params;

  const deductionDocId = `DEDUCT_${orderId}_${orderItemId}`;
  const ledgerRef = adminDb
    .collection('restaurants')
    .doc(tenantId)
    .collection('inventoryLedger')
    .doc(deductionDocId);

  // READ 1: Ledger Document
  const ledgerSnap = await tx.get(ledgerRef);
  if (ledgerSnap.exists) {
    return {
      needsWrite: false,
      alreadyDeducted: true,
      isBatchItem: true,
      portionsDeducted: 0,
    };
  }

  // READ 2: Menu Item Document
  const menuDocRef = adminDb
    .collection('restaurants')
    .doc(tenantId)
    .collection('menu')
    .doc('default')
    .collection('items')
    .doc(itemId);

  const menuSnap = await tx.get(menuDocRef);
  if (!menuSnap.exists) {
    return {
      needsWrite: false,
      alreadyDeducted: false,
      isBatchItem: false,
      portionsDeducted: 0,
    };
  }

  const menuData = (menuSnap.data() as Record<string, unknown>) || {};
  const isBatch =
    menuData.preparationMethod === 'batch' ||
    menuData.productionMode === 'Batch Production';

  if (!isBatch) {
    return {
      needsWrite: false,
      alreadyDeducted: false,
      isBatchItem: false,
      portionsDeducted: 0,
    };
  }

  const currentServings = Number(menuData.availableServings ?? 0);
  const countToDeduct = Math.max(1, portions);
  const newServings = Math.max(0, currentServings - countToDeduct);
  const nowIso = new Date().toISOString();

  const ledgerData: Record<string, unknown> = {
    id: deductionDocId,
    type: 'BATCH_DEDUCTION',
    orderId,
    orderItemId,
    itemId,
    itemName,
    portions: countToDeduct,
    previousServings: currentServings,
    newServings,
    performedByStaffId,
    performedByStaffRole,
    createdAt: nowIso,
  };

  const menuUpdatePayload: Record<string, unknown> = {
    availableServings: newServings,
    updatedAt: nowIso,
  };

  if (newServings === 0 && menuData.autoUnavailable !== false) {
    menuUpdatePayload.isAvailable = false;
    menuUpdatePayload.available = false;
  }

  return {
    needsWrite: true,
    alreadyDeducted: false,
    isBatchItem: true,
    portionsDeducted: countToDeduct,
    previousServings: currentServings,
    newServings,
    ledgerRef,
    ledgerData,
    menuDocRef,
    menuUpdatePayload,
  };
}

/**
 * PHASE 2 (WRITE ONLY): Applies previously prepared batch deductions.
 */
export function applyPreparedBatchDeductionsInTx(
  tx: Transaction,
  preparedList: PreparedBatchDeduction[]
): void {
  for (const prep of preparedList) {
    if (prep.needsWrite && prep.ledgerRef && prep.ledgerData) {
      tx.set(prep.ledgerRef, prep.ledgerData);
      if (prep.menuDocRef && prep.menuUpdatePayload) {
        tx.update(prep.menuDocRef, prep.menuUpdatePayload);
      }
    }
  }
}

/**
 * Convenience wrapper for single item deductions (Reads then Writes).
 */
export async function executeBatchDeductionInTx(
  tx: Transaction,
  params: BatchDeductionParams
) {
  const prepared = await prepareBatchDeductionInTx(tx, params);
  if (prepared.needsWrite) {
    applyPreparedBatchDeductionsInTx(tx, [prepared]);
  }
  return {
    deducted: prepared.needsWrite,
    alreadyDeducted: prepared.alreadyDeducted,
    isBatchItem: prepared.isBatchItem,
    portionsDeducted: prepared.portionsDeducted,
    previousServings: prepared.previousServings,
    newServings: prepared.newServings,
  };
}

/**
 * PHASE 1 (READ ONLY): Reads deduction, restock, and menu documents to evaluate batch restock.
 */
export async function prepareBatchRestockInTx(
  tx: Transaction,
  params: BatchRestockParams
): Promise<PreparedBatchRestock> {
  const {
    tenantId,
    orderId,
    orderItemId,
    itemId,
    itemName,
    portions,
    reason,
    performedByStaffId,
    performedByStaffRole,
  } = params;

  const deductionDocId = `DEDUCT_${orderId}_${orderItemId}`;
  const restockDocId = `RESTOCK_${orderId}_${orderItemId}`;

  const ledgerCol = adminDb
    .collection('restaurants')
    .doc(tenantId)
    .collection('inventoryLedger');

  const deductRef = ledgerCol.doc(deductionDocId);
  const restockRef = ledgerCol.doc(restockDocId);

  // READS
  const [deductSnap, restockSnap] = await Promise.all([
    tx.get(deductRef),
    tx.get(restockRef),
  ]);

  if (!deductSnap.exists) {
    return {
      needsWrite: false,
      alreadyRestocked: false,
      notPreviouslyDeducted: true,
      isBatchItem: false,
      portionsRestocked: 0,
    };
  }

  if (restockSnap.exists) {
    return {
      needsWrite: false,
      alreadyRestocked: true,
      notPreviouslyDeducted: false,
      isBatchItem: true,
      portionsRestocked: 0,
    };
  }

  const menuDocRef = adminDb
    .collection('restaurants')
    .doc(tenantId)
    .collection('menu')
    .doc('default')
    .collection('items')
    .doc(itemId);

  const menuSnap = await tx.get(menuDocRef);
  const nowIso = new Date().toISOString();

  if (!menuSnap.exists) {
    return {
      needsWrite: true,
      alreadyRestocked: false,
      notPreviouslyDeducted: false,
      isBatchItem: true,
      portionsRestocked: portions,
      restockRef,
      restockData: {
        id: restockDocId,
        type: 'BATCH_RESTOCK',
        reason,
        orderId,
        orderItemId,
        itemId,
        itemName,
        portions,
        previousServings: 0,
        newServings: 0,
        performedByStaffId,
        performedByStaffRole,
        createdAt: nowIso,
      },
    };
  }

  const menuData = (menuSnap.data() as Record<string, unknown>) || {};
  const currentServings = Number(menuData.availableServings ?? 0);
  const countToRestore = Math.max(1, portions);
  const newServings = currentServings + countToRestore;

  const restockData: Record<string, unknown> = {
    id: restockDocId,
    type: 'BATCH_RESTOCK',
    reason,
    orderId,
    orderItemId,
    itemId,
    itemName,
    portions: countToRestore,
    previousServings: currentServings,
    newServings,
    performedByStaffId,
    performedByStaffRole,
    createdAt: nowIso,
  };

  const menuUpdatePayload: Record<string, unknown> = {
    availableServings: newServings,
    updatedAt: nowIso,
  };

  if (newServings > 0 && !menuData.isAvailable && menuData.autoUnavailable !== false) {
    menuUpdatePayload.isAvailable = true;
    menuUpdatePayload.available = true;
  }

  return {
    needsWrite: true,
    alreadyRestocked: false,
    notPreviouslyDeducted: false,
    isBatchItem: true,
    portionsRestocked: countToRestore,
    previousServings: currentServings,
    newServings,
    restockRef,
    restockData,
    menuDocRef,
    menuUpdatePayload,
  };
}

/**
 * PHASE 2 (WRITE ONLY): Applies previously prepared batch restocks.
 */
export function applyPreparedBatchRestocksInTx(
  tx: Transaction,
  preparedList: PreparedBatchRestock[]
): void {
  for (const prep of preparedList) {
    if (prep.needsWrite && prep.restockRef && prep.restockData) {
      tx.set(prep.restockRef, prep.restockData);
      if (prep.menuDocRef && prep.menuUpdatePayload) {
        tx.update(prep.menuDocRef, prep.menuUpdatePayload);
      }
    }
  }
}

export const applyBatchRestocksInTx = applyPreparedBatchRestocksInTx;
export const applyBatchDeductionsInTx = applyPreparedBatchDeductionsInTx;

/**
 * Convenience wrapper for single item restock (Reads then Writes).
 */
export async function executeBatchRestockInTx(
  tx: Transaction,
  params: BatchRestockParams
) {
  const prepared = await prepareBatchRestockInTx(tx, params);
  if (prepared.needsWrite) {
    applyPreparedBatchRestocksInTx(tx, [prepared]);
  }
  return {
    restocked: prepared.needsWrite,
    alreadyRestocked: prepared.alreadyRestocked,
    notPreviouslyDeducted: prepared.notPreviouslyDeducted,
    isBatchItem: prepared.isBatchItem,
    portionsRestocked: prepared.portionsRestocked,
    previousServings: prepared.previousServings,
    newServings: prepared.newServings,
  };
}
