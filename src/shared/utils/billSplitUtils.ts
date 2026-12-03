import type { IBill, ICoverSplit, ICoverSplitItem } from '../domain/billing/types';

/**
 * Resolves a stable identifier key for any bill/order item so item-wise
 * and seat-wise splits match consistently across Firestore, Web, and Android.
 */
export function resolveBillItemKey(item: any, index: number): string {
  const candidate = item?.orderItemId || item?.id || item?.itemId;
  if (candidate && String(candidate).trim()) {
    // Include index suffix only when duplicates exist at call site
    return String(candidate).trim();
  }
  return `ITEM-${index}`;
}

export function normalizeBillItemEntries(items: any[] = []): Array<{
  key: string;
  raw: any;
  name: string;
  count: number;
  unitPriceCents: number;
  lineTotalCents: number;
  seatNumber?: number;
}> {
  const seen = new Map<string, number>();
  return items.map((itm, idx) => {
    const baseKey = resolveBillItemKey(itm, idx);
    const prevCount = seen.get(baseKey) || 0;
    seen.set(baseKey, prevCount + 1);
    const key = prevCount === 0 ? baseKey : `${baseKey}#${prevCount}`;
    const count = Math.max(1, Number(itm?.count || itm?.quantity || 1));
    const unitPriceCents = Math.round(Number(itm?.pricePerUnit ?? itm?.unitPriceCents ?? itm?.price ?? 0));
    const lineTotalCents =
      typeof itm?.totalPriceCents === 'number'
        ? Math.round(itm.totalPriceCents)
        : unitPriceCents * count;
    const rawSeat = Number(itm?.seatNumber);
    const seatNumber = Number.isInteger(rawSeat) && rawSeat >= 1 ? rawSeat : undefined;
    return {
      key,
      raw: itm,
      name: String(itm?.name || itm?.itemName || `Item ${idx + 1}`),
      count,
      unitPriceCents,
      lineTotalCents,
      seatNumber
    };
  });
}

/**
 * Reconciles cover allocations proportionally against bill total (taxes, service charge, discounts, rounding).
 */
function buildProportionalItemCovers(
  billId: string,
  billTotalCents: number,
  groups: Array<{
    coverNumber: number;
    coverName: string;
    seatNumber?: number;
    entries: ReturnType<typeof normalizeBillItemEntries>;
  }>
): ICoverSplit[] {
  const nonEmpty = groups.filter(g => g.entries.length > 0);
  if (nonEmpty.length === 0) {
    throw new Error('At least one group with items is required to split the bill.');
  }

  const grandItemsSubtotal = nonEmpty.reduce(
    (sum, g) => sum + g.entries.reduce((s, e) => s + e.lineTotalCents, 0),
    0
  );

  const covers: ICoverSplit[] = nonEmpty.map((g, idx) => {
    const groupSubtotal = g.entries.reduce((s, e) => s + e.lineTotalCents, 0);
    const allocatedAmountCents =
      grandItemsSubtotal > 0
        ? Math.round((groupSubtotal / grandItemsSubtotal) * billTotalCents)
        : Math.floor(billTotalCents / nonEmpty.length);

    const coverItems: ICoverSplitItem[] = g.entries.map(e => ({
      orderItemId: e.key,
      name: e.name,
      count: e.count,
      unitPriceCents: e.unitPriceCents,
      totalPriceCents: e.lineTotalCents,
      ...(e.seatNumber ? { seatNumber: e.seatNumber } : {})
    }));

    return {
      coverId: `COVER-${billId}-${idx + 1}`,
      coverNumber: idx + 1,
      coverName: g.coverName,
      ...(g.seatNumber ? { seatNumber: g.seatNumber } : {}),
      allocatedAmountCents,
      paidAmountCents: 0,
      isPaid: false,
      itemIds: g.entries.map(e => e.key),
      items: coverItems
    };
  });

  // Ensure exact cent-level sum == billTotalCents
  const allocatedSum = covers.reduce((s, c) => s + c.allocatedAmountCents, 0);
  const diff = billTotalCents - allocatedSum;
  if (diff !== 0 && covers.length > 0) {
    covers[covers.length - 1].allocatedAmountCents += diff;
  }
  return covers;
}

/**
 * 1. Equal split among N guests (distributes remainder cents to first covers).
 */
export function calculateEqualSplit(
  billId: string,
  totalBillCents: number,
  coversCount: number
): ICoverSplit[] {
  const n = Math.max(2, Math.min(20, Math.floor(coversCount || 2)));
  const total = Math.round(totalBillCents);
  if (total <= 0) throw new Error('Bill total must be positive to split.');
  const base = Math.floor(total / n);
  const remainder = total % n;

  return Array.from({ length: n }, (_, i) => ({
    coverId: `COVER-${billId}-${i + 1}`,
    coverNumber: i + 1,
    coverName: `Guest ${i + 1}`,
    allocatedAmountCents: base + (i < remainder ? 1 : 0),
    paidAmountCents: 0,
    isPaid: false,
    itemIds: []
  }));
}

/**
 * 2. Custom amount split (validates exact integer sum == bill total).
 */
export function calculateCustomAmountSplit(
  billId: string,
  totalBillCents: number,
  customAmountsCents: number[],
  labels?: string[]
): ICoverSplit[] {
  const total = Math.round(totalBillCents);
  const amounts = customAmountsCents.map(a => Math.round(Number(a) || 0));
  if (amounts.length < 2) {
    throw new Error('At least 2 custom shares are required.');
  }
  if (amounts.some(a => a <= 0)) {
    throw new Error('Each custom share must be greater than zero.');
  }
  const sum = amounts.reduce((s, a) => s + a, 0);
  if (sum !== total) {
    throw new Error(`Custom amounts total (${sum}) must exactly match bill total (${total}).`);
  }

  return amounts.map((amt, i) => ({
    coverId: `COVER-${billId}-${i + 1}`,
    coverNumber: i + 1,
    coverName: labels?.[i]?.trim() || `Share ${i + 1}`,
    allocatedAmountCents: amt,
    paidAmountCents: 0,
    isPaid: false,
    itemIds: []
  }));
}

/**
 * 3. Item-wise split: assignments maps cover index (0..N-1) -> array of normalized item keys.
 */
export function calculateItemWiseSplit(
  bill: Pick<IBill, 'billId' | 'id' | 'orderId' | 'total' | 'items'>,
  itemToCoverIndex: Record<string, number>,
  coverNames?: Record<number, string>
): ICoverSplit[] {
  const billId = bill.billId || bill.id || `BILL-${bill.orderId}`;
  const entries = normalizeBillItemEntries(bill.items || []);
  if (entries.length < 2) {
    throw new Error('At least 2 items are required for item-wise splitting.');
  }

  const unassigned = entries.filter(e => itemToCoverIndex[e.key] === undefined);
  if (unassigned.length > 0) {
    throw new Error(`${unassigned.length} item(s) still need to be assigned to a guest.`);
  }

  const buckets = new Map<number, ReturnType<typeof normalizeBillItemEntries>>();
  entries.forEach(entry => {
    const covIdx = itemToCoverIndex[entry.key];
    const list = buckets.get(covIdx) || [];
    list.push(entry);
    buckets.set(covIdx, list);
  });

  if (buckets.size < 2) {
    throw new Error('Assign items across at least 2 guests for an item-wise split.');
  }

  const sortedIndices = Array.from(buckets.keys()).sort((a, b) => a - b);
  return buildProportionalItemCovers(
    billId,
    Math.round(Number(bill.total || 0)),
    sortedIndices.map((covIdx, seq) => ({
      coverNumber: seq + 1,
      coverName: coverNames?.[covIdx]?.trim() || `Guest ${covIdx + 1}`,
      entries: buckets.get(covIdx) || []
    }))
  );
}

/**
 * 4. Seat-wise split: groups ordered items by seat number (Seat 1, Seat 2, ...).
 * Uses `seatByItemKey` overrides first, falling back to `item.seatNumber` saved when ordering.
 */
export function calculateSeatWiseSplit(
  bill: Pick<IBill, 'billId' | 'id' | 'orderId' | 'total' | 'items'>,
  seatByItemKey?: Record<string, number>
): ICoverSplit[] {
  const billId = bill.billId || bill.id || `BILL-${bill.orderId}`;
  const entries = normalizeBillItemEntries(bill.items || []);
  if (entries.length === 0) {
    throw new Error('No bill items available for seat-wise split.');
  }

  const buckets = new Map<number, ReturnType<typeof normalizeBillItemEntries>>();
  entries.forEach((entry, idx) => {
    const seat = seatByItemKey?.[entry.key] ?? entry.seatNumber ?? (idx + 1);
    const normalizedSeat = Math.max(1, Math.floor(seat));
    const entryWithSeat = { ...entry, seatNumber: normalizedSeat };
    const list = buckets.get(normalizedSeat) || [];
    list.push(entryWithSeat);
    buckets.set(normalizedSeat, list);
  });

  if (buckets.size < 2) {
    throw new Error('Assign items to at least 2 distinct seats for a seat-wise split.');
  }

  const sortedSeats = Array.from(buckets.keys()).sort((a, b) => a - b);
  return buildProportionalItemCovers(
    billId,
    Math.round(Number(bill.total || 0)),
    sortedSeats.map((seatNum, seq) => ({
      coverNumber: seq + 1,
      coverName: `Seat ${seatNum}`,
      seatNumber: seatNum,
      entries: buckets.get(seatNum) || []
    }))
  );
}
