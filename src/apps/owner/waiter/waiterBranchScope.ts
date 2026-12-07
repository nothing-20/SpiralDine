import {
  query,
  where,
  type CollectionReference,
  type DocumentData,
  type Query,
  type QueryConstraint
} from 'firebase/firestore';

export interface WaiterBranchUser {
  role?: string | null;
  branchId?: string | null;
  assignedBranchId?: string | null;
  assignedBranchIds?: unknown;
  assignedBranches?: unknown;
  isMultiBranch?: boolean | null;
}

export type WaiterBranchScope =
  | { mode: 'all'; branchKey: '*' }
  | { mode: 'branches'; branches: string[]; branchKey: string }
  | { mode: 'single'; branchId: string; branchKey: string }
  | { mode: 'none'; branchKey: 'none' };

/**
 * Resolves the caller's branch access scope consistently with firestore.rules hasBranchAccess().
 * Owners, super-admins, and wildcard multi-branch managers receive 'all';
 * single-branch staff are constrained to their assigned branchId;
 * unassigned non-owner staff fail closed with mode 'none'.
 */
export function resolveWaiterBranchScope(user: WaiterBranchUser | null | undefined): WaiterBranchScope {
  if (!user) return { mode: 'none', branchKey: 'none' };

  const rawRole = String(user.role || '').trim().toLowerCase();
  if (rawRole === 'owner' || rawRole === 'super-admin' || rawRole === 'super_admin') {
    return { mode: 'all', branchKey: '*' };
  }

  const assignedList: string[] = Array.isArray(user.assignedBranchIds)
    ? user.assignedBranchIds.map((b: unknown) => String(b || '').trim()).filter(Boolean)
    : Array.isArray(user.assignedBranches)
      ? user.assignedBranches.map((b: unknown) => String(b || '').trim()).filter(Boolean)
      : [];

  const singleBranch = String(user.branchId || user.assignedBranchId || '').trim();
  const isWildcardFlag =
    user.isMultiBranch === true ||
    singleBranch === '*' ||
    singleBranch.toLowerCase() === 'all' ||
    assignedList.some((b) => b === '*' || b.toLowerCase() === 'all');

  if (isWildcardFlag) {
    return { mode: 'all', branchKey: '*' };
  }

  const normalizedList = Array.from(
    new Set([...(singleBranch ? [singleBranch] : []), ...assignedList])
  ).filter((b) => b && b !== '*' && b.toLowerCase() !== 'all');

  if (normalizedList.length === 0) {
    return { mode: 'none', branchKey: 'none' };
  }

  if (normalizedList.length === 1) {
    return { mode: 'single', branchId: normalizedList[0], branchKey: normalizedList[0] };
  }

  const bounded = normalizedList.slice(0, 10);
  return { mode: 'branches', branches: bounded, branchKey: bounded.join(',') };
}

/**
 * Builds a Firestore query constrained by the caller's branch scope.
 * Returns null if the user is a non-owner staff member with no assigned branch (fail-closed).
 */
export function buildBranchScopedQuery(
  colRef: CollectionReference<DocumentData>,
  user: WaiterBranchUser | null | undefined,
  extraConstraints: QueryConstraint[] = []
): Query<DocumentData> | null {
  const scope = resolveWaiterBranchScope(user);
  if (scope.mode === 'none') {
    return null;
  }
  if (scope.mode === 'all') {
    return extraConstraints.length > 0 ? query(colRef, ...extraConstraints) : query(colRef);
  }
  if (scope.mode === 'single') {
    return query(colRef, where('branchId', '==', scope.branchId), ...extraConstraints);
  }
  return query(colRef, where('branchId', 'in', scope.branches), ...extraConstraints);
}

export function matchesWaiterBranchScope(docBranchId: unknown, scope: WaiterBranchScope): boolean {
  if (scope.mode === 'none') return false;
  if (scope.mode === 'all') return true;
  const branch = String(docBranchId || '').trim().toLowerCase();
  if (!branch) return false;
  if (scope.mode === 'single') return branch === scope.branchId.trim().toLowerCase();
  return scope.branches.some((b) => b.trim().toLowerCase() === branch);
}
