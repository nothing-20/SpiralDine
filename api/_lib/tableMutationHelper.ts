import type { VercelResponse } from '@vercel/node';
import type { Firestore, Transaction } from 'firebase-admin/firestore';
import crypto from 'node:crypto';
import { assertValidDocId, DocumentIdValidationError } from './docIdValidator.js';
import { getAdminDb } from './firebaseAdmin.js';
import { sendInternalErrorResponse } from './errorResponse.js';
import {
  computePayloadHash,
  checkIdempotencyInTx,
  saveIdempotencyInTx,
  IdempotencyConflictError,
  IdempotencyActorMismatchError,
  IdempotencyOperationMismatchError,
  IdempotencyResourceMismatchError,
  IdempotencyExpiredError,
  IDEMPOTENCY_TTL_MILLIS,
  type IdempotencyRecord,
} from './idempotencyService.js';
import {
  handleWaiterAuthError,
  type VerifiedWaiterContext,
} from './waiterAuthMiddleware.js';
import { AuthError } from './authMiddleware.js';

export class MutationError extends Error {
  public readonly code: string;
  public readonly statusCode: number;
  public readonly details?: Record<string, unknown>;

  constructor(code: string, message: string, statusCode = 400, details?: Record<string, unknown>) {
    super(message);
    this.name = 'MutationError';
    this.code = code;
    this.statusCode = statusCode;
    this.details = details;
  }
}

export interface MutateCallbackResult<TResponse> {
  patch: Record<string, unknown>;
  responseBody: TResponse;
  auditAction?: string;
  auditMetadata?: Record<string, unknown>;
}

export interface ExecuteTableMutationParams<TResponse> {
  ctx: VerifiedWaiterContext;
  tableId: string;
  operation: string;
  idempotencyKey?: string;
  expectedVersion?: number;
  rawPayload: unknown;
  allowDisabled?: boolean;
  auditAction?: string;
  mutate: (
    tableData: Record<string, unknown>,
    tx: Transaction,
    currentVersion: number
  ) => Promise<MutateCallbackResult<TResponse>> | MutateCallbackResult<TResponse>;
}

export interface ExecuteMutationResult<TResponse> {
  statusCode: number;
  body: TResponse;
  isReplay: boolean;
}

/**
 * Universal atomic execution wrapper for table mutations.
 * Enforces:
 * 1. Cross-tenant isolation.
 * 2. Cross-branch isolation.
 * 3. Optimistic Concurrency Control (OCC) via monotonic table version.
 * 4. Persistent idempotency verification and storage (actor, operation, table, expiration).
 * 5. Atomic collision-resistant audit log generation.
 */
export async function executeTableMutation<TResponse extends Record<string, unknown>>(
  params: ExecuteTableMutationParams<TResponse>,
  customDb?: Firestore
): Promise<ExecuteMutationResult<TResponse>> {
  const db = customDb ?? getAdminDb();
  const { ctx, tableId, operation, idempotencyKey, expectedVersion, rawPayload, allowDisabled } = params;

  if (!tableId || typeof tableId !== 'string' || tableId.trim().length === 0) {
    throw new MutationError('INVALID_TABLE_ID', 'Missing or invalid tableId parameter.', 400);
  }

  let cleanTableId: string;
  let cleanTenantId: string;
  let cleanIdempKey: string | null = null;
  try {
    cleanTableId = assertValidDocId(tableId.trim(), 'tableId');
    cleanTenantId = assertValidDocId(ctx.tenantId, 'tenantId');
    if (idempotencyKey && idempotencyKey.trim().length > 0) {
      cleanIdempKey = assertValidDocId(idempotencyKey.trim(), 'idempotencyKey');
    }
  } catch (err) {
    if (err instanceof DocumentIdValidationError) {
      throw new MutationError('INVALID_DOCUMENT_ID', err.message, 400);
    }
    throw err;
  }

  // Validate expectedVersion if provided: must be a positive integer
  if (expectedVersion !== undefined && expectedVersion !== null) {
    if (typeof expectedVersion !== 'number' || isNaN(expectedVersion) || expectedVersion < 1 || !Number.isInteger(expectedVersion)) {
      throw new MutationError(
        'INVALID_EXPECTED_VERSION',
        `expectedVersion must be a positive integer, received: ${expectedVersion}`,
        400,
        { expectedVersion }
      );
    }
  }

  // Scoped composite payload for cryptographic hashing (binds operation, table, and body)
  const scopedPayload = {
    operation,
    targetTableId: cleanTableId,
    payload: rawPayload,
  };
  const payloadHash = cleanIdempKey ? computePayloadHash(scopedPayload) : '';

  const tableRef = db
    .collection('restaurants')
    .doc(cleanTenantId)
    .collection('tables')
    .doc(cleanTableId);

  return await db.runTransaction(async (tx) => {
    // 1. Idempotency Check (if key provided)
    if (cleanIdempKey) {
      const idempResult = await checkIdempotencyInTx(tx, db, {
        tenantId: ctx.tenantId,
        idempotencyKey: cleanIdempKey,
        payloadHash,
        actorUid: ctx.waiterUid,
        operation,
        targetTableId: cleanTableId,
      });

      if (idempResult.isReplay && idempResult.responseBody) {
        return {
          statusCode: idempResult.statusCode || 200,
          body: idempResult.responseBody as TResponse,
          isReplay: true,
        };
      }
    }

    // 2. Read Target Table Document
    const tableSnap = await tx.get(tableRef);
    if (!tableSnap.exists) {
      throw new MutationError('TABLE_NOT_FOUND', `Table "${cleanTableId}" not found in restaurant.`, 404);
    }

    const tableData = (tableSnap.data() as Record<string, unknown>) || {};

    // 3. Tenant Match Verification
    const tableTenant = (tableData.tenantId as string)?.trim() || (tableData.restaurantId as string)?.trim() || '';
    if (tableTenant && tableTenant !== ctx.tenantId) {
      throw new MutationError('TENANT_ACCESS_DENIED', 'Table belongs to a different restaurant tenant.', 403);
    }

    // 4. Branch Match Verification
    const tableBranch = (tableData.branchId as string)?.trim() || '';
    if (ctx.canonicalRole !== 'super_admin' && ctx.canonicalRole !== 'owner') {
      const isUniversal = ctx.assignedBranchIds.includes('*') || ctx.assignedBranchIds.includes('all');
      if (!isUniversal) {
        const matchesBranch = tableBranch && ctx.assignedBranchIds.some(
          (b) => b.toLowerCase() === tableBranch.toLowerCase()
        );
        if (!matchesBranch) {
          throw new MutationError('BRANCH_ACCESS_DENIED', `You are not authorized to mutate tables in branch "${tableBranch}".`, 403);
        }
      }
    }

    // 5. Active Status Check
    const isArchived = tableData.isArchived === true || tableData.archived === true;
    if (isArchived) {
      throw new MutationError('TABLE_ARCHIVED', `Table "${cleanTableId}" is archived and cannot be modified.`, 400);
    }

    const statusLower = String(tableData.status || '').toLowerCase().trim();
    if (!allowDisabled && (tableData.isActive === false || statusLower === 'disabled')) {
      throw new MutationError('TABLE_DISABLED', `Table "${cleanTableId}" is disabled and cannot be modified.`, 400);
    }

    // 6. Optimistic Concurrency Control (OCC) Check - Never default missing/invalid version to 1
    const rawVersion = tableData.version;
    if (rawVersion === undefined || rawVersion === null || typeof rawVersion !== 'number' || isNaN(rawVersion) || rawVersion < 1 || !Number.isInteger(rawVersion)) {
      throw new MutationError(
        'INVALID_TABLE_VERSION',
        `Table "${cleanTableId}" has an invalid or missing version (${rawVersion}). Mutation cannot proceed safely.`,
        409,
        { tableId: cleanTableId, rawVersion }
      );
    }

    const currentVersion = rawVersion;
    if (expectedVersion !== undefined && expectedVersion !== null) {
      if (currentVersion !== expectedVersion) {
        throw new MutationError(
          'VERSION_CONFLICT',
          `Table version conflict: expected version ${expectedVersion}, but table is currently at version ${currentVersion}.`,
          409,
          { currentVersion, expectedVersion, tableId: cleanTableId }
        );
      }
    }

    // 7. Execute Mutation Callback (Validates state preconditions)
    const mutateResult = await params.mutate(tableData, tx, currentVersion);
    const nextVersion = currentVersion + 1;
    const nowIso = new Date().toISOString();

    // 8. Commit Table Update
    const finalTablePatch = {
      ...mutateResult.patch,
      version: nextVersion,
      updatedAt: nowIso,
    };
    tx.update(tableRef, finalTablePatch);

    // 9. Commit Immutable Audit Log with collision-resistant ID and create semantics
    const randomSuffix = crypto.randomBytes(4).toString('hex');
    const auditId = cleanIdempKey ? `AUDIT-${cleanIdempKey}` : `AUDIT-${cleanTableId}-${Date.now()}-${randomSuffix}`;
    const auditRef = db
      .collection('restaurants')
      .doc(ctx.tenantId)
      .collection('auditLogs')
      .doc(auditId);

    const auditEntry = {
      id: auditId,
      timestamp: nowIso,
      userId: ctx.waiterUid,
      userEmail: ctx.waiterEmail,
      userName: ctx.waiterDisplayName,
      userRole: ctx.canonicalRole,
      tenantId: ctx.tenantId,
      branchId: tableBranch || ctx.authorizedBranchId,
      module: 'Tables',
      action: mutateResult.auditAction || params.auditAction || 'STATUS_CHANGE',
      targetEntity: 'Table',
      targetId: cleanTableId,
      previousVersion: currentVersion,
      newVersion: nextVersion,
      previousValue: {
        status: tableData.status,
        subStatus: tableData.subStatus,
        assignedWaiterId: tableData.assignedWaiterId,
        guestsCount: tableData.guestsCount,
      },
      newValue: {
        status: mutateResult.patch.status ?? tableData.status,
        subStatus: mutateResult.patch.subStatus ?? tableData.subStatus,
        assignedWaiterId: mutateResult.patch.assignedWaiterId ?? tableData.assignedWaiterId,
        guestsCount: mutateResult.patch.guestsCount ?? tableData.guestsCount,
      },
      idempotencyKey: cleanIdempKey,
      metadata: {
        operation,
        ...mutateResult.auditMetadata,
      },
    };

    if (typeof (tx as any).create === 'function') {
      (tx as any).create(auditRef, auditEntry);
    } else {
      tx.set(auditRef, auditEntry);
    }

    // 10. Commit Idempotency Record (if key provided) with 24h retention
    if (cleanIdempKey) {
      const expiresAtMillis = Date.now() + IDEMPOTENCY_TTL_MILLIS;
      const idempRecord: IdempotencyRecord = {
        idempotencyKey: cleanIdempKey,
        actorUid: ctx.waiterUid,
        actorRole: ctx.canonicalRole,
        tenantId: ctx.tenantId,
        branchId: tableBranch || ctx.authorizedBranchId,
        operation,
        targetTableId: cleanTableId,
        payloadHash,
        statusCode: 200,
        responseBody: mutateResult.responseBody as Record<string, unknown>,
        createdAt: nowIso,
        expiresAt: new Date(expiresAtMillis).toISOString(),
        expiresAtMillis,
      };
      saveIdempotencyInTx(tx, db, idempRecord);
    }

    return {
      statusCode: 200,
      body: mutateResult.responseBody,
      isReplay: false,
    };
  });
}

/**
 * Standardized error handler for table mutation endpoints.
 */
export function handleMutationError(res: VercelResponse, err: unknown): VercelResponse {
  const timestamp = Date.now();

  if (err instanceof MutationError) {
    return res.status(err.statusCode).json({
      success: false,
      error: err.message,
      code: err.code,
      statusCode: err.statusCode,
      details: err.details,
      timestamp,
    });
  }

  if (
    err instanceof IdempotencyConflictError ||
    err instanceof IdempotencyActorMismatchError ||
    err instanceof IdempotencyOperationMismatchError ||
    err instanceof IdempotencyResourceMismatchError ||
    err instanceof IdempotencyExpiredError
  ) {
    return res.status(err.statusCode).json({
      success: false,
      error: err.message,
      code: err.code,
      statusCode: err.statusCode,
      timestamp,
    });
  }

  if (err instanceof AuthError) {
    return handleWaiterAuthError(res, err);
  }

  if (typeof (err as any)?.statusCode === 'number' && (err as any).statusCode >= 400 && (err as any).statusCode < 500) {
    const status = (err as any).statusCode;
    return res.status(status).json({
      success: false,
      error: (err as any).message || 'Table mutation failed.',
      code: (err as any).code || 'MUTATION_ERROR',
      statusCode: status,
      details: (err as any).details,
      timestamp,
    });
  }

  return sendInternalErrorResponse(
    res,
    '[TableMutation] Unexpected error',
    err,
    'Unable to complete table operation right now. Please try again shortly.',
    'MUTATION_INTERNAL_ERROR',
    {
      success: false,
      statusCode: 500,
      timestamp,
    }
  );
}
