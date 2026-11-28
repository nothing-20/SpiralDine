import { FieldValue, type Transaction, type DocumentReference, type DocumentSnapshot } from 'firebase-admin/firestore';
import { adminDb } from './firebaseAdmin.js';
import type { CanonicalStationId } from './stationUtils.js';

export interface CanonicalPrintJobItem {
  orderItemId: string;
  itemId: string;
  name: string;
  count: number;
  notes: string;
  station: CanonicalStationId;
  isVeg: boolean;
  specialInstructions?: string;
}

export interface CanonicalPrintJob {
  id: string;
  jobId: string;
  ticketId: string;
  orderId: string;
  tenantId: string;
  branchId: string;
  station: CanonicalStationId;
  status: 'PENDING' | 'CLAIMED' | 'PRINTED' | 'FAILED';
  items: CanonicalPrintJobItem[];
  attemptNumber: number;
  maxAttempts: number;
  printType: 'INITIAL' | 'REPRINT';
  tableNumber: string;
  tableName: string;
  ticketNumber: string;
  numericTicketNumber: number;
  round: number;
  isSupplementary: boolean;
  customerName: string;
  specialInstructions: string;
  createdAt: string;
  updatedAt: string;
  claimedAt: string | null;
  claimedBy: string | null;
  leaseExpiresAt: string | null;
  printedAt: string | null;
  lastError: string | null;
}

export interface CreatePrintJobsParams {
  ticketId: string;
  orderId: string;
  tenantId: string;
  branchId: string;
  tableNumber: string;
  tableName: string;
  ticketNumber: string;
  numericTicketNumber: number;
  round: number;
  isSupplementary: boolean;
  customerName: string;
  specialInstructions?: string;
  items: CanonicalPrintJobItem[];
  targetStations: CanonicalStationId[];
  printConsolidatedAll?: boolean;
}

export interface PreparedPrintJobs {
  createdJobs: CanonicalPrintJob[];
  jobsToCreate: Array<{ jobRef: DocumentReference; jobData: CanonicalPrintJob }>;
}

/**
 * PHASE 1 (READ ONLY): Reads print job documents to determine which initial print jobs need creation.
 * Guarantees no writes occur during this phase so caller can execute all reads before writes.
 */
export async function prepareInitialPrintJobsInTx(
  params: CreatePrintJobsParams,
  tx: Transaction,
  db?: any
): Promise<PreparedPrintJobs> {
  const firestore = db || adminDb;
  const {
    ticketId,
    orderId,
    tenantId,
    branchId,
    tableNumber,
    tableName,
    ticketNumber,
    numericTicketNumber,
    round,
    isSupplementary,
    customerName,
    specialInstructions = '',
    items,
    targetStations,
    printConsolidatedAll = false,
  } = params;

  const nowIso = new Date().toISOString();
  const createdJobs: CanonicalPrintJob[] = [];
  const jobsToCreate: Array<{ jobRef: DocumentReference; jobData: CanonicalPrintJob }> = [];

  const stationsToPrint: CanonicalStationId[] = printConsolidatedAll
    ? ['ALL']
    : targetStations.length > 0
      ? targetStations
      : ['MAIN_KITCHEN'];

  for (const station of stationsToPrint) {
    const jobId = `PJ-${ticketId}-${station}-1`;
    const jobRef = firestore
      .collection('restaurants')
      .doc(tenantId)
      .collection('printJobs')
      .doc(jobId);

    const stationItems =
      station === 'ALL'
        ? items
        : items.filter((it) => it.station === station);

    if (stationItems.length === 0 && station !== 'ALL') {
      continue;
    }

    const jobData: CanonicalPrintJob = {
      id: jobId,
      jobId,
      ticketId,
      orderId,
      tenantId,
      branchId,
      station,
      status: 'PENDING',
      items: stationItems,
      attemptNumber: 1,
      maxAttempts: 3,
      printType: 'INITIAL',
      tableNumber,
      tableName,
      ticketNumber,
      numericTicketNumber,
      round,
      isSupplementary,
      customerName,
      specialInstructions,
      createdAt: nowIso,
      updatedAt: nowIso,
      claimedAt: null,
      claimedBy: null,
      leaseExpiresAt: null,
      printedAt: null,
      lastError: null,
    };

    const snap = (await tx.get(jobRef)) as unknown as DocumentSnapshot;
    if (!snap.exists) {
      jobsToCreate.push({ jobRef, jobData });
      createdJobs.push(jobData);
    } else {
      createdJobs.push(snap.data() as CanonicalPrintJob);
    }
  }

  return { createdJobs, jobsToCreate };
}

/**
 * PHASE 2 (WRITE ONLY): Applies previously prepared print jobs within the transaction.
 */
export function applyPreparedPrintJobsInTx(
  tx: Transaction,
  prepared: PreparedPrintJobs
): void {
  for (const { jobRef, jobData } of prepared.jobsToCreate) {
    tx.set(jobRef, jobData);
  }
}

/**
 * Standalone creation outside or within transaction.
 */
export async function createInitialPrintJobs(
  params: CreatePrintJobsParams,
  tx?: Transaction
): Promise<CanonicalPrintJob[]> {
  if (tx) {
    const prepared = await prepareInitialPrintJobsInTx(params, tx);
    applyPreparedPrintJobsInTx(tx, prepared);
    return prepared.createdJobs;
  }

  const {
    ticketId,
    orderId,
    tenantId,
    branchId,
    tableNumber,
    tableName,
    ticketNumber,
    numericTicketNumber,
    round,
    isSupplementary,
    customerName,
    specialInstructions = '',
    items,
    targetStations,
    printConsolidatedAll = false,
  } = params;

  const nowIso = new Date().toISOString();
  const createdJobs: CanonicalPrintJob[] = [];

  const stationsToPrint: CanonicalStationId[] = printConsolidatedAll
    ? ['ALL']
    : targetStations.length > 0
      ? targetStations
      : ['MAIN_KITCHEN'];

  for (const station of stationsToPrint) {
    const jobId = `PJ-${ticketId}-${station}-1`;
    const jobRef = adminDb
      .collection('restaurants')
      .doc(tenantId)
      .collection('printJobs')
      .doc(jobId);

    const stationItems =
      station === 'ALL'
        ? items
        : items.filter((it) => it.station === station);

    if (stationItems.length === 0 && station !== 'ALL') {
      continue;
    }

    const jobData: CanonicalPrintJob = {
      id: jobId,
      jobId,
      ticketId,
      orderId,
      tenantId,
      branchId,
      station,
      status: 'PENDING',
      items: stationItems,
      attemptNumber: 1,
      maxAttempts: 3,
      printType: 'INITIAL',
      tableNumber,
      tableName,
      ticketNumber,
      numericTicketNumber,
      round,
      isSupplementary,
      customerName,
      specialInstructions,
      createdAt: nowIso,
      updatedAt: nowIso,
      claimedAt: null,
      claimedBy: null,
      leaseExpiresAt: null,
      printedAt: null,
      lastError: null,
    };

    const snap = await jobRef.get();
    if (!snap.exists) {
      await jobRef.set(jobData);
      createdJobs.push(jobData);
    } else {
      createdJobs.push(snap.data() as CanonicalPrintJob);
    }
  }

  return createdJobs;
}

export interface CreateReprintJobParams {
  ticketId?: string;
  orderId: string;
  tenantId: string;
  branchId?: string;
  station?: CanonicalStationId;
  requestedBy: {
    uid: string;
    displayName: string;
    role?: string;
  };
  reason?: string;
}

/**
 * Creates canonical reprint print jobs for an existing kitchen ticket or order.
 * Follows the legitimate reprint protocol:
 * - Emits discrete reprint jobs with printType='REPRINT' and attemptNumber=N
 * - Does not overwrite or delete previous initial or reprint jobs
 * - Atomically increments reprintCount and appends to reprintsLog on the KOT document
 */
export async function createReprintPrintJobs(
  params: CreateReprintJobParams
): Promise<{ ticketId: string; printJobs: CanonicalPrintJob[] }> {
  const {
    ticketId: rawTicketId,
    orderId,
    tenantId,
    branchId = 'main',
    station = 'ALL',
    requestedBy,
    reason = 'Kitchen staff manual reprint request',
  } = params;

  let ticketId = rawTicketId ? rawTicketId.trim() : '';
  let ticketData: Record<string, any> | null = null;
  let ticketRef: DocumentReference | null = null;

  if (ticketId) {
    ticketRef = adminDb.collection('restaurants').doc(tenantId).collection('kitchenTickets').doc(ticketId);
    const snap = await ticketRef.get();
    if (snap.exists) {
      ticketData = snap.data() || null;
    }
  }

  if (!ticketData) {
    // Attempt lookup by orderId
    const ticketsCol = adminDb.collection('restaurants').doc(tenantId).collection('kitchenTickets');
    const orderSnap = await ticketsCol
      .where('orderId', '==', orderId)
      .orderBy('round', 'desc')
      .limit(1)
      .get();

    if (!orderSnap.empty) {
      const doc = orderSnap.docs[0];
      ticketId = doc.id;
      ticketData = doc.data();
      ticketRef = doc.ref;
    }
  }

  if (!ticketData || !ticketRef) {
    throw new Error(`Kitchen ticket not found for orderId=${orderId} ticketId=${rawTicketId}`);
  }

  const currentReprintCount = Number(ticketData.reprintCount || 0);
  const nextAttemptNumber = currentReprintCount + 2; // Initial was attempt 1, first reprint is attempt 2
  const nowIso = new Date().toISOString();

  const allItems: CanonicalPrintJobItem[] = Array.isArray(ticketData.items)
    ? ticketData.items.map((it: any, idx: number) => ({
        orderItemId: String(it.orderItemId || `${orderId}_item_${idx + 1}`),
        itemId: String(it.itemId || `item_${idx}`),
        name: String(it.name || 'Dish Item'),
        count: Number(it.count) || 1,
        notes: String(it.notes || ''),
        station: (it.station || 'MAIN_KITCHEN') as CanonicalStationId,
        isVeg: Boolean(it.isVeg),
        specialInstructions: it.specialInstructions ? String(it.specialInstructions) : undefined,
      }))
    : [];

  const stationsToReprint: CanonicalStationId[] =
    station && station !== 'ALL'
      ? [station]
      : Array.isArray(ticketData.targetStations) && ticketData.targetStations.length > 0
        ? (ticketData.targetStations as CanonicalStationId[])
        : ['ALL'];

  const createdJobs: CanonicalPrintJob[] = [];

  for (const st of stationsToReprint) {
    const stationItems = st === 'ALL' ? allItems : allItems.filter((i) => i.station === st);
    if (stationItems.length === 0 && st !== 'ALL') {
      continue;
    }

    const jobId = `PJ-${ticketId}-${st}-${nextAttemptNumber}`;
    const jobRef = adminDb.collection('restaurants').doc(tenantId).collection('printJobs').doc(jobId);

    const jobData: CanonicalPrintJob = {
      id: jobId,
      jobId,
      ticketId,
      orderId,
      tenantId,
      branchId: ticketData.branchId || branchId,
      station: st,
      status: 'PENDING',
      items: stationItems,
      attemptNumber: nextAttemptNumber,
      maxAttempts: 3,
      printType: 'REPRINT',
      tableNumber: String(ticketData.tableNumber || 'Walk-in'),
      tableName: String(ticketData.tableName || `Table ${ticketData.tableNumber || 'Walk-in'}`),
      ticketNumber: String(ticketData.ticketNumber || `KOT #${ticketId}`),
      numericTicketNumber: Number(ticketData.numericTicketNumber || 101),
      round: Number(ticketData.round || 1),
      isSupplementary: Boolean(ticketData.isSupplementary),
      customerName: String(ticketData.customerName || 'Guest'),
      specialInstructions: `*** REPRINT #${nextAttemptNumber - 1} *** Reason: ${reason} (By: ${requestedBy.displayName || requestedBy.uid})`,
      createdAt: nowIso,
      updatedAt: nowIso,
      claimedAt: null,
      claimedBy: null,
      leaseExpiresAt: null,
      printedAt: null,
      lastError: null,
    };

    await jobRef.set(jobData);
    createdJobs.push(jobData);
  }

  // Update KOT audit metadata
  await ticketRef.update({
    reprintCount: FieldValue.increment(1),
    updatedAt: nowIso,
    reprintsLog: FieldValue.arrayUnion({
      reprintedAt: nowIso,
      reprintedBy: requestedBy.uid,
      reprintedByName: requestedBy.displayName || 'Staff',
      role: requestedBy.role || 'kitchen',
      station,
      attemptNumber: nextAttemptNumber,
      reason,
      jobIds: createdJobs.map((j) => j.jobId),
    }),
  });

  return {
    ticketId,
    printJobs: createdJobs,
  };
}
