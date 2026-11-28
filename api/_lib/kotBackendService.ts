import type { Transaction, DocumentReference, DocumentSnapshot } from 'firebase-admin/firestore';
import { adminDb } from './firebaseAdmin.js';
import {
  inferItemStation,
  type CanonicalStationId,
} from './stationUtils.js';
import {
  prepareInitialPrintJobsInTx,
  applyPreparedPrintJobsInTx,
  type CanonicalPrintJobItem,
} from './printJobBackendService.js';
import type { ItemPrepStatus } from './orderStatusGraph.js';

export interface CanonicalKotItem {
  orderItemId: string;
  itemId: string;
  name: string;
  count: number;
  notes: string;
  pricePerUnit: number;
  station: CanonicalStationId;
  status: ItemPrepStatus;
  isVeg: boolean;
  specialInstructions?: string;
}

export interface CanonicalKitchenTicket {
  id: string;
  ticketId: string;
  ticketNumber: string;
  numericTicketNumber: number;
  tenantId: string;
  branchId: string;
  orderId: string;
  tableId: string;
  tableNumber: string;
  tableName: string;
  sessionId: string;
  round: number;
  isSupplementary: boolean;
  items: CanonicalKotItem[];
  targetStations: CanonicalStationId[];
  station: string;
  status: 'NEW' | 'PREPARING' | 'READY' | 'SERVED' | 'CANCELLED';
  source: 'customer_qr' | 'customer_app' | 'waiter' | 'pos' | 'walk_in';
  customerName: string;
  waiterId?: string;
  waiterName?: string;
  specialInstructions: string;
  createdAt: string;
  updatedAt: string;
  printStatus: 'unprinted' | 'partially_printed' | 'printed' | 'failed';
  printCount: number;
  stationPrintStatus: Record<string, string>;
  printJobIds: string[];
}

export interface CreateKotParams {
  db?: FirebaseFirestore.Firestore;
  tenantId: string;
  orderId: string;
  branchId?: string;
  tableId?: string;
  tableNumber?: string;
  tableName?: string;
  sessionId?: string;
  round?: number;
  isSupplementary?: boolean;
  items: Array<{
    orderItemId?: string;
    itemId: string;
    name: string;
    count: number;
    notes?: string;
    pricePerUnit?: number;
    station?: string;
    status?: string;
    prepStatus?: string;
    isVeg?: boolean;
    specialInstructions?: string;
  }>;
  source?: 'customer_qr' | 'customer_app' | 'waiter' | 'pos' | 'walk_in';
  customerName?: string;
  waiterId?: string;
  waiterName?: string;
  specialInstructions?: string;
  printConsolidatedAll?: boolean;
}

/**
 * Generates deterministic ticket ID: KOT-{cleanOrderId}-R{round}
 */
export function getDeterministicTicketId(orderId: string, round = 1): string {
  const clean = orderId.trim().toUpperCase();
  return `KOT-${clean}-R${round}`;
}

/**
 * Reads the sequential ticket counter within a transaction (READ ONLY).
 */
export async function readTicketNumberInTx(
  tx: Transaction,
  tenantId: string,
  branchId = 'main',
  db?: any
): Promise<{
  counterRef: DocumentReference;
  nextNum: number;
  nowIso: string;
  ticketNumber: string;
  numericTicketNumber: number;
}> {
  const firestore = db || adminDb;
  const cleanBranch = branchId.trim() || 'main';
  const counterRef = firestore
    .collection('restaurants')
    .doc(tenantId)
    .collection('counters')
    .doc(`kitchenTickets_${cleanBranch}`);

  const counterSnap = (await tx.get(counterRef)) as unknown as DocumentSnapshot;
  let nextNum = 101; // Standard KOT sequential start

  if (counterSnap.exists) {
    const data = counterSnap.data() as { currentTicketNumber?: number };
    const current = Number(data.currentTicketNumber || 100);
    nextNum = current + 1;
  }

  const nowIso = new Date().toISOString();
  return {
    counterRef,
    nextNum,
    nowIso,
    ticketNumber: `KOT #${nextNum}`,
    numericTicketNumber: nextNum,
  };
}

/**
 * Atomically allocates the next sequential ticket number within a transaction.
 */
export async function allocateTicketNumberInTx(
  tx: Transaction,
  tenantId: string,
  branchId = 'main'
): Promise<{ ticketNumber: string; numericTicketNumber: number }> {
  const info = await readTicketNumberInTx(tx, tenantId, branchId);
  tx.set(
    info.counterRef,
    {
      currentTicketNumber: info.nextNum,
      lastAllocatedAt: info.nowIso,
      updatedAt: info.nowIso,
    },
    { merge: true }
  );

  return {
    ticketNumber: info.ticketNumber,
    numericTicketNumber: info.numericTicketNumber,
  };
}

/**
 * Creates or retrieves a canonical Kitchen Order Ticket (KOT).
 * CRITICAL IDEMPOTENCY:
 * - Checks if KOT already exists. If so, immediately returns existing KOT without:
 *   - reallocating a ticket number
 *   - resetting item statuses
 *   - resetting print status
 *   - creating duplicate initial print jobs
 * All reads occur before all writes to satisfy Firestore transaction semantics.
 */
export async function createOrGetCanonicalKot(
  params: CreateKotParams
): Promise<{ ticket: CanonicalKitchenTicket; isExisting: boolean }> {
  const {
    tenantId,
    orderId,
    branchId = 'main',
    tableId = '',
    tableNumber = 'Walk-in',
    tableName = 'Table Walk-in',
    sessionId = '',
    round = 1,
    isSupplementary = round > 1,
    items,
    source = 'customer_qr',
    customerName = 'Guest Diner',
    waiterId = '',
    waiterName = '',
    specialInstructions = '',
    printConsolidatedAll = false,
  } = params;

  const firestore = (params.db || adminDb) as any;
  const ticketId = getDeterministicTicketId(orderId, round);
  const ticketRef = firestore
    .collection('restaurants')
    .doc(tenantId)
    .collection('kitchenTickets')
    .doc(ticketId);

  // 1. Initial Idempotency check before transaction
  const existingSnap = await ticketRef.get();
  if (existingSnap.exists) {
    return {
      ticket: existingSnap.data() as CanonicalKitchenTicket,
      isExisting: true,
    };
  }

  // 2. Perform atomic creation in transaction
  const result = await firestore.runTransaction(async (tx: any) => {
    // READ 1: Re-verify existence inside transaction
    const inTxSnap = await tx.get(ticketRef);
    if (inTxSnap.exists) {
      return {
        ticket: inTxSnap.data() as CanonicalKitchenTicket,
        isExisting: true,
      };
    }

    // READ 2: Sequential ticket counter
    const counterInfo = await readTicketNumberInTx(tx, tenantId, branchId, firestore);
    const { ticketNumber, numericTicketNumber, counterRef, nextNum, nowIso } = counterInfo;

    // Map items with deterministic orderItemId and normalized station
    const kotItems: CanonicalKotItem[] = items.map((rawItem, idx) => {
      const orderItemId =
        rawItem.orderItemId || `${orderId}_item_${idx + 1}`;
      const station = inferItemStation(rawItem);
      const status: ItemPrepStatus = 'NOT_STARTED';

      return {
        orderItemId,
        itemId: rawItem.itemId,
        name: rawItem.name,
        count: Number(rawItem.count) || 1,
        notes: rawItem.notes || '',
        pricePerUnit: Number(rawItem.pricePerUnit) || 0,
        station,
        status,
        isVeg: Boolean(rawItem.isVeg),
        specialInstructions: rawItem.specialInstructions || '',
      };
    });

    const targetStations = Array.from(
      new Set(kotItems.map((i) => i.station))
    ) as CanonicalStationId[];

    const stationPrintStatus: Record<string, string> = {};
    for (const st of targetStations) {
      stationPrintStatus[st] = 'unprinted';
    }

    const primaryStation = targetStations.length === 1 ? targetStations[0] : 'MAIN_KITCHEN';

    const printJobItems: CanonicalPrintJobItem[] = kotItems.map((ki) => ({
      orderItemId: ki.orderItemId,
      itemId: ki.itemId,
      name: ki.name,
      count: ki.count,
      notes: ki.notes,
      station: ki.station,
      isVeg: ki.isVeg,
      specialInstructions: ki.specialInstructions,
    }));

    const printJobIds: string[] = printConsolidatedAll
      ? [`PJ-${ticketId}-ALL-1`]
      : targetStations.map((st) => `PJ-${ticketId}-${st}-1`);

    // READ 3: Prepare initial print jobs (all reads before writes)
    const preparedPrintJobs = await prepareInitialPrintJobsInTx(
      {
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
        specialInstructions,
        items: printJobItems,
        targetStations,
        printConsolidatedAll,
      },
      tx,
      firestore
    );

    // ALL READS COMPLETE. PROCEED WITH WRITES.
    // WRITE 1: Counter update
    tx.set(
      counterRef,
      {
        currentTicketNumber: nextNum,
        lastAllocatedAt: nowIso,
        updatedAt: nowIso,
      },
      { merge: true }
    );

    // WRITE 2: KOT Ticket Document
    const newTicket: CanonicalKitchenTicket = {
      id: ticketId,
      ticketId,
      ticketNumber,
      numericTicketNumber,
      tenantId,
      branchId,
      orderId,
      tableId,
      tableNumber,
      tableName,
      sessionId,
      round,
      isSupplementary,
      items: kotItems,
      targetStations,
      station: primaryStation,
      status: 'NEW',
      source,
      customerName,
      waiterId: waiterId || undefined,
      waiterName: waiterName || undefined,
      specialInstructions,
      createdAt: nowIso,
      updatedAt: nowIso,
      printStatus: 'unprinted',
      printCount: 0,
      stationPrintStatus,
      printJobIds,
    };

    const sanitizedTicket: Record<string, unknown> = {};
    for (const [k, v] of Object.entries(newTicket)) {
      if (v !== undefined) {
        sanitizedTicket[k] = v;
      }
    }

    tx.set(ticketRef, sanitizedTicket);

    // WRITE 3: Initial Print Job Documents
    applyPreparedPrintJobsInTx(tx, preparedPrintJobs);

    return {
      ticket: newTicket,
      isExisting: false,
    };
  });

  return result;
}
