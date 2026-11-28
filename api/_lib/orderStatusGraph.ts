/**
 * Canonical Order Item & Parent Order Status Transition Rules
 * Aligned with Web KDS, Native Android (:kitchen), and Backend APIs.
 */

export type ItemPrepStatus =
  | 'NOT_STARTED'
  | 'PREPARING'
  | 'READY'
  | 'SERVED'
  | 'ON_HOLD'
  | 'CANCELLED';

export type ParentOrderStatus =
  | 'NEW'
  | 'PLACED'
  | 'ACCEPTED'
  | 'CHEF_ASSIGNED'
  | 'PREPARING'
  | 'PARTIALLY_READY'
  | 'READY'
  | 'SERVED'
  | 'COMPLETED'
  | 'CANCELLED';

/**
 * Valid transitions from each item preparation state:
 * - NOT_STARTED / PENDING: -> PREPARING, ON_HOLD, CANCELLED
 * - PREPARING: -> READY, ON_HOLD, CANCELLED
 * - ON_HOLD: -> NOT_STARTED, PREPARING, CANCELLED
 * - READY: -> SERVED, PREPARING (re-cook/remake), CANCELLED
 * - SERVED: Terminal (no forward or backward transitions)
 * - CANCELLED: Terminal (no transitions)
 */
const ALLOWED_ITEM_TRANSITIONS: Record<ItemPrepStatus, ItemPrepStatus[]> = {
  NOT_STARTED: ['PREPARING', 'ON_HOLD', 'CANCELLED'],
  PREPARING: ['READY', 'ON_HOLD', 'CANCELLED'],
  ON_HOLD: ['NOT_STARTED', 'PREPARING', 'CANCELLED'],
  READY: ['SERVED', 'PREPARING', 'CANCELLED'],
  SERVED: [],
  CANCELLED: [],
};

export function normalizeItemStatus(status: unknown): ItemPrepStatus {
  if (typeof status !== 'string') return 'NOT_STARTED';
  const clean = status.trim().toUpperCase();
  if (clean === 'COOKING') return 'PREPARING';
  if (clean === 'DELIVERED' || clean === 'COMPLETED') return 'SERVED';
  if (clean === 'PAUSED') return 'ON_HOLD';
  if (clean === 'PENDING') return 'NOT_STARTED';

  switch (clean) {
    case 'NOT_STARTED':
    case 'PREPARING':
    case 'READY':
    case 'SERVED':
    case 'ON_HOLD':
    case 'CANCELLED':
      return clean;
    default:
      return 'NOT_STARTED';
  }
}

export function isTerminalItemStatus(status: ItemPrepStatus): boolean {
  return status === 'SERVED' || status === 'CANCELLED';
}

/**
 * Validates whether an item can transition from currentStatus to targetStatus.
 * If targetStatus equals currentStatus, returns true (idempotent no-op).
 */
export function validateItemStatusTransition(
  current: unknown,
  target: unknown
): { valid: boolean; reason?: string; normalizedCurrent: ItemPrepStatus; normalizedTarget: ItemPrepStatus } {
  const normalizedCurrent = normalizeItemStatus(current);
  const normalizedTarget = normalizeItemStatus(target);

  if (normalizedCurrent === normalizedTarget) {
    return { valid: true, normalizedCurrent, normalizedTarget };
  }

  if (isTerminalItemStatus(normalizedCurrent)) {
    return {
      valid: false,
      reason: `Cannot modify item in terminal state "${normalizedCurrent}".`,
      normalizedCurrent,
      normalizedTarget,
    };
  }

  const allowed = ALLOWED_ITEM_TRANSITIONS[normalizedCurrent] || [];
  if (!allowed.includes(normalizedTarget)) {
    return {
      valid: false,
      reason: `Invalid status transition: "${normalizedCurrent}" -> "${normalizedTarget}".`,
      normalizedCurrent,
      normalizedTarget,
    };
  }

  return { valid: true, normalizedCurrent, normalizedTarget };
}

/**
 * Derives the parent order status from the collection of its items.
 * Matches client-side calculateDerivedOrderStatus in src/shared/services/kitchenService.ts.
 */
export function calculateDerivedOrderStatus(
  items: Array<{ status?: unknown; prepStatus?: unknown; count?: unknown }>,
  currentOrderStatus: string = 'NEW'
): ParentOrderStatus {
  if (!items || items.length === 0) {
    return (currentOrderStatus as ParentOrderStatus) || 'NEW';
  }

  const activeItems = items.filter((it) => {
    const s = normalizeItemStatus(it.status ?? it.prepStatus);
    return s !== 'CANCELLED';
  });

  if (activeItems.length === 0) {
    return 'CANCELLED';
  }

  const statuses = activeItems.map((it) => normalizeItemStatus(it.status ?? it.prepStatus));

  const allServed = statuses.every((s) => s === 'SERVED');
  if (allServed) return 'SERVED';

  const allReady = statuses.every((s) => s === 'READY' || s === 'SERVED');
  if (allReady) return 'READY';

  const anyReady = statuses.some((s) => s === 'READY');
  const anyCooking = statuses.some((s) => s === 'PREPARING');

  if (anyReady) return 'PARTIALLY_READY';
  if (anyCooking) return 'PREPARING';

  const curUpper = currentOrderStatus.trim().toUpperCase();
  if (curUpper === 'NEW' || curUpper === 'PLACED') {
    return (curUpper as ParentOrderStatus);
  }

  return 'ACCEPTED';
}

/**
 * Validates role permissions for item status modifications:
 * - Waiters can serve items (READY -> SERVED) and mark items ON_HOLD or CANCELLED if permitted.
 * - Kitchen chefs / managers / owners can perform all prep transitions.
 */
export function isRoleAuthorizedForStatusChange(
  role: string | null | undefined,
  targetStatus: ItemPrepStatus
): boolean {
  if (!role) return false;
  const cleanRole = role.trim().toLowerCase();

  // Owners, managers, admins and super_admins have complete operational authority
  if (
    cleanRole === 'owner' ||
    cleanRole === 'restaurant_owner' ||
    cleanRole === 'admin' ||
    cleanRole === 'manager' ||
    cleanRole === 'super_admin'
  ) {
    return true;
  }

  // Chef permissions
  if (cleanRole === 'chef' || cleanRole === 'kitchen_staff' || cleanRole === 'kitchen') {
    // Chefs can manage kitchen prep
    return targetStatus !== 'SERVED'; // Serving is traditionally a floor waiter/runner role, but if permitted, can be relaxed
  }

  // Waiter permissions
  if (cleanRole === 'waiter' || cleanRole === 'server' || cleanRole === 'runner') {
    // Waiters can serve or put on hold
    return targetStatus === 'SERVED' || targetStatus === 'ON_HOLD';
  }

  // Cashier / POS
  if (cleanRole === 'cashier') {
    return true;
  }

  return false;
}
