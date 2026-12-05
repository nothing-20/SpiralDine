import crypto from 'node:crypto';
import type { Firestore, Transaction } from 'firebase-admin/firestore';
import { assertValidDocId } from './docIdValidator.js';

/**
 * Standard Idempotency Retention Policy: 24 Hours.
 * Guarantees that replays within the operational dining window receive cached results,
 * while stale keys expire deterministically during transaction verification.
 */
export const IDEMPOTENCY_TTL_HOURS = 24;
export const IDEMPOTENCY_TTL_MILLIS = IDEMPOTENCY_TTL_HOURS * 60 * 60 * 1000;

export class IdempotencyConflictError extends Error {
  public readonly code = 'IDEMPOTENCY_KEY_REUSE_PAYLOAD_MISMATCH';
  public readonly statusCode = 409;

  constructor(message: string) {
    super(message);
    this.name = 'IdempotencyConflictError';
  }
}

export class IdempotencyActorMismatchError extends Error {
  public readonly code = 'IDEMPOTENCY_ACTOR_MISMATCH';
  public readonly statusCode = 403;

  constructor(message: string) {
    super(message);
    this.name = 'IdempotencyActorMismatchError';
  }
}

export class IdempotencyOperationMismatchError extends Error {
  public readonly code = 'IDEMPOTENCY_OPERATION_MISMATCH';
  public readonly statusCode = 409;

  constructor(message: string) {
    super(message);
    this.name = 'IdempotencyOperationMismatchError';
  }
}

export class IdempotencyResourceMismatchError extends Error {
  public readonly code = 'IDEMPOTENCY_RESOURCE_MISMATCH';
  public readonly statusCode = 409;

  constructor(message: string) {
    super(message);
    this.name = 'IdempotencyResourceMismatchError';
  }
}

export class IdempotencyExpiredError extends Error {
  public readonly code = 'IDEMPOTENCY_KEY_EXPIRED';
  public readonly statusCode = 410;

  constructor(message: string) {
    super(message);
    this.name = 'IdempotencyExpiredError';
  }
}

export interface IdempotencyRecord {
  idempotencyKey: string;
  actorUid: string;
  actorRole: string;
  tenantId: string;
  branchId: string;
  operation: string;
  targetTableId: string;
  payloadHash: string;
  statusCode: number;
  responseBody: Record<string, unknown>;
  createdAt: string;
  expiresAt: string;
  expiresAtMillis: number;
}

/**
 * Normalizes any value for deterministic JSON stringification.
 * Sorts object keys recursively to ensure identical hashes regardless of key order.
 */
function normalizeValue(val: unknown): unknown {
  if (val === null || val === undefined) return null;
  if (Array.isArray(val)) return val.map(normalizeValue);
  if (typeof val === 'object') {
    const sortedKeys = Object.keys(val as Record<string, unknown>).sort();
    const result: Record<string, unknown> = {};
    for (const key of sortedKeys) {
      result[key] = normalizeValue((val as Record<string, unknown>)[key]);
    }
    return result;
  }
  return val;
}

/**
 * Computes deterministic SHA-256 hash of a payload.
 */
export function computePayloadHash(payload: unknown): string {
  const normalized = normalizeValue(payload);
  const jsonStr = JSON.stringify(normalized);
  return crypto.createHash('sha256').update(jsonStr).digest('hex');
}

export interface CheckIdempotencyResult {
  isReplay: boolean;
  statusCode?: number;
  responseBody?: Record<string, unknown>;
  record?: IdempotencyRecord;
}

/**
 * Verifies an existing idempotency record against incoming request parameters.
 */
export function verifyIdempotencyRecord(
  data: IdempotencyRecord,
  params: {
    idempotencyKey: string;
    payloadHash: string;
    actorUid?: string;
    operation?: string;
    targetTableId?: string;
  }
): CheckIdempotencyResult {
  // 1. Expiration check: Enforce authoritative 24-hour retention window
  const now = Date.now();
  const expiresAtTime = typeof data.expiresAtMillis === 'number'
    ? data.expiresAtMillis
    : (data.expiresAt ? new Date(data.expiresAt).getTime() : 0);

  if (expiresAtTime > 0 && now > expiresAtTime) {
    throw new IdempotencyExpiredError(
      `Idempotency key "${params.idempotencyKey}" has expired (retention window: ${IDEMPOTENCY_TTL_HOURS}h). Please generate a new key.`
    );
  }

  // 2. Actor binding check: Replay is only permitted for original actor
  if (params.actorUid && data.actorUid && data.actorUid !== params.actorUid) {
    throw new IdempotencyActorMismatchError(
      `Idempotency key "${params.idempotencyKey}" was created by actor "${data.actorUid}", not caller "${params.actorUid}". Cross-actor replay is forbidden.`
    );
  }

  // 3. Operation scoping check: Key cannot be reused for a different mutation operation
  if (params.operation && data.operation && data.operation !== params.operation) {
    throw new IdempotencyOperationMismatchError(
      `Idempotency key "${params.idempotencyKey}" was registered for operation "${data.operation}", not "${params.operation}". Key cannot be reused across different operations.`
    );
  }

  // 4. Resource scoping check: Key cannot be reused for a different table
  if (params.targetTableId && data.targetTableId && data.targetTableId !== params.targetTableId) {
    throw new IdempotencyResourceMismatchError(
      `Idempotency key "${params.idempotencyKey}" was registered for table "${data.targetTableId}", not "${params.targetTableId}". Key cannot be reused across different tables.`
    );
  }

  // 5. Payload hash check: Identical request payload required
  if (data.payloadHash !== params.payloadHash) {
    throw new IdempotencyConflictError(
      `Idempotency conflict: key "${params.idempotencyKey}" was previously executed with a different request payload.`
    );
  }

  return {
    isReplay: true,
    statusCode: data.statusCode || 200,
    responseBody: data.responseBody,
    record: data,
  };
}

/**
 * Checks if an idempotency key already exists inside an active Firestore transaction.
 * Enforces:
 * 1. 24-hour expiration window (rejects stale/expired keys).
 * 2. Actor UID binding (rejects cross-actor replay attempts with 403).
 * 3. Operation scoping (rejects cross-operation reuse with 409).
 * 4. Resource scoping (rejects cross-table reuse with 409).
 * 5. Payload hash comparison (rejects payload mutations on same key with 409).
 */
export async function checkIdempotencyInTx(
  tx: Transaction,
  db: Firestore,
  params: {
    tenantId: string;
    idempotencyKey: string;
    payloadHash: string;
    actorUid?: string;
    operation?: string;
    targetTableId?: string;
  }
): Promise<CheckIdempotencyResult> {
  const cleanTenantId = assertValidDocId(params.tenantId, 'tenantId');
  const cleanIdempKey = assertValidDocId(params.idempotencyKey, 'idempotencyKey');
  const docRef = db
    .collection('restaurants')
    .doc(cleanTenantId)
    .collection('idempotency')
    .doc(cleanIdempKey);

  const snap = await tx.get(docRef);
  if (!snap.exists) {
    return { isReplay: false };
  }

  const data = snap.data() as IdempotencyRecord;
  return verifyIdempotencyRecord(data, params);
}

/**
 * Checks if an idempotency key already exists without an active transaction.
 */
export async function checkIdempotency(
  db: Firestore,
  params: {
    tenantId: string;
    idempotencyKey: string;
    payloadHash: string;
    actorUid?: string;
    operation?: string;
    targetTableId?: string;
  }
): Promise<CheckIdempotencyResult> {
  const cleanTenantId = assertValidDocId(params.tenantId, 'tenantId');
  const cleanIdempKey = assertValidDocId(params.idempotencyKey, 'idempotencyKey');
  const docRef = db
    .collection('restaurants')
    .doc(cleanTenantId)
    .collection('idempotency')
    .doc(cleanIdempKey);

  const snap = await docRef.get();
  if (!snap.exists) {
    return { isReplay: false };
  }

  const data = snap.data() as IdempotencyRecord;
  return verifyIdempotencyRecord(data, params);
}

/**
 * Writes an idempotency record inside an active Firestore transaction.
 */
export function saveIdempotencyInTx(
  tx: Transaction,
  db: Firestore,
  record: IdempotencyRecord
): void {
  const cleanTenantId = assertValidDocId(record.tenantId, 'tenantId');
  const cleanIdempKey = assertValidDocId(record.idempotencyKey, 'idempotencyKey');
  const docRef = db
    .collection('restaurants')
    .doc(cleanTenantId)
    .collection('idempotency')
    .doc(cleanIdempKey);

  tx.set(docRef, record);
}

/**
 * Writes an idempotency record directly without an active transaction.
 */
export async function saveIdempotency(
  db: Firestore,
  record: IdempotencyRecord
): Promise<void> {
  const cleanTenantId = assertValidDocId(record.tenantId, 'tenantId');
  const cleanIdempKey = assertValidDocId(record.idempotencyKey, 'idempotencyKey');
  const docRef = db
    .collection('restaurants')
    .doc(cleanTenantId)
    .collection('idempotency')
    .doc(cleanIdempKey);

  await docRef.set(record);
}
