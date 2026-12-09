import { auth } from '../../shared/firebase/config';

export interface IGroupCartItem {
  itemId: string;
  name: string;
  price: number;
  imageUrl?: string;
  isVeg?: boolean;
  count: number;
  addedBy: string;
  notes?: string;
}

export interface IWaitlistToken {
  id: string;
  tokenCode: string;
  queueNumber: number;
  name: string;
  partySize: number;
  status: 'waiting' | 'notified' | 'seated' | 'cancelled';
  aheadCount: number;
  estimatedWaitMinutes: number;
  assignedTable?: string | null;
  createdAt?: string;
}

export interface IWaitlistStatusResponse {
  tenantId: string;
  restaurantName: string;
  totalTables: number;
  availableTables: number;
  waitingCount: number;
  estimatedWaitMinutes: number;
  myToken: IWaitlistToken | null;
}

export interface IPlayZoneVoucher {
  code: string;
  title: string;
  discountAmount: number;
  minOrder: number;
  expiresAt?: string;
}

async function getOptionalAuthHeaders(): Promise<Record<string, string>> {
  try {
    const token = await auth.currentUser?.getIdToken();
    return token ? { Authorization: `Bearer ${token}` } : {};
  } catch {
    return {};
  }
}

export async function sendQuickServiceRequest(params: {
  tenantId: string;
  tableNumber?: string;
  tableId?: string;
  branchId?: string;
  sessionId?: string;
  type: 'Water Refill' | 'Extra Plates/Cutlery' | 'Clean Table' | 'Call Waiter';
}): Promise<boolean> {
  const authHeaders = await getOptionalAuthHeaders();
  const res = await fetch('/api/playzone?action=service-request', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', ...authHeaders },
    body: JSON.stringify(params),
  });
  if (!res.ok) {
    const err = await res.json().catch(() => ({}));
    throw new Error(err?.error || 'Could not send request.');
  }
  return true;
}

export async function fetchGroupTableCart(
  tenantId: string,
  tableNumber: string
): Promise<IGroupCartItem[]> {
  if (!tenantId || !tableNumber) return [];
  const qs = new URLSearchParams({
    action: 'table-cart-get',
    tenant: tenantId,
    table: tableNumber,
  });
  const res = await fetch(`/api/playzone?${qs.toString()}`);
  if (!res.ok) return [];
  const json = await res.json().catch(() => null);
  return Array.isArray(json?.items) ? json.items : [];
}

export async function mutateGroupTableCart(params: {
  tenantId: string;
  tableNumber: string;
  op: 'add' | 'set' | 'import' | 'clear';
  addedBy: string;
  targetAddedBy?: string;
  itemId?: string;
  name?: string;
  price?: number;
  imageUrl?: string;
  isVeg?: boolean;
  count?: number;
  notes?: string;
  items?: Array<{
    itemId: string;
    name: string;
    price: number;
    imageUrl?: string;
    isVeg?: boolean;
    count: number;
    notes?: string;
  }>;
}): Promise<IGroupCartItem[]> {
  const res = await fetch('/api/playzone?action=table-cart-mutate', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(params),
  });
  const json = await res.json().catch(() => ({}));
  if (!res.ok) {
    throw new Error(json?.error || 'Could not update group cart.');
  }
  return Array.isArray(json?.items) ? json.items : [];
}

export async function fetchWaitlistStatus(
  tenantId: string,
  tokenId?: string
): Promise<IWaitlistStatusResponse | null> {
  if (!tenantId) return null;
  const qs = new URLSearchParams({
    action: 'waitlist-status',
    tenant: tenantId,
  });
  if (tokenId) qs.set('token', tokenId);
  const res = await fetch(`/api/playzone?${qs.toString()}`);
  if (!res.ok) return null;
  return await res.json().catch(() => null);
}

export async function joinWaitlistQueue(params: {
  tenantId: string;
  name: string;
  phone?: string;
  partySize: number;
}): Promise<IWaitlistToken> {
  const res = await fetch('/api/playzone?action=waitlist-join', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(params),
  });
  const json = await res.json().catch(() => ({}));
  if (!res.ok || !json?.token) {
    throw new Error(json?.error || 'Could not join waitlist.');
  }
  return json.token as IWaitlistToken;
}

export async function updateWaitlistTokenStatus(params: {
  tenantId: string;
  tokenId: string;
  status: 'waiting' | 'notified' | 'seated' | 'cancelled';
  assignedTable?: string;
}): Promise<void> {
  const authHeaders = await getOptionalAuthHeaders();
  const res = await fetch('/api/playzone?action=waitlist-update', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', ...authHeaders },
    body: JSON.stringify(params),
  });
  if (!res.ok) {
    const json = await res.json().catch(() => ({}));
    throw new Error(json?.error || 'Failed to update waitlist.');
  }
}

export async function claimPlayZoneRewardVoucher(
  tenantId: string
): Promise<{ alreadyClaimedToday: boolean; voucher: IPlayZoneVoucher }> {
  const authHeaders = await getOptionalAuthHeaders();
  if (!authHeaders.Authorization && typeof window !== 'undefined') {
    const nativeTok = window.SpiralDineAndroid?.getAuthToken?.()?.trim();
    if (nativeTok) authHeaders.Authorization = `Bearer ${nativeTok}`;
  }
  const res = await fetch('/api/playzone?action=claim-reward', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', ...authHeaders },
    body: JSON.stringify({ tenantId }),
  });
  const json = await res.json().catch(() => ({}));
  if (!res.ok || !json?.voucher) {
    throw new Error(json?.error || 'Sign in or earn more Spiral Points to claim this reward.');
  }
  return {
    alreadyClaimedToday: Boolean(json.alreadyClaimedToday),
    voucher: json.voucher as IPlayZoneVoucher,
  };
}

export async function validatePlayZoneVoucherCode(
  tenantId: string,
  code: string
): Promise<{
  valid: boolean;
  error?: string;
  voucher?: {
    code: string;
    title: string;
    type: string;
    discountValue: number;
    minOrderSubtotal: number;
  };
}> {
  const qs = new URLSearchParams({
    action: 'validate-reward',
    tenant: tenantId,
    code: code.trim().toUpperCase(),
  });
  const res = await fetch(`/api/playzone?${qs.toString()}`);
  return await res.json().catch(() => ({ valid: false, error: 'Validation failed' }));
}
