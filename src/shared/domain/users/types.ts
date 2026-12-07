export type TUserRole = 'super_admin' | 'super-admin' | 'owner' | 'admin' | 'manager' | 'waiter' | 'kitchen' | 'cashier' | 'reception' | 'customer';

export type TAuthStatus = 'AUTH_LOADING' | 'PROFILE_LOADING' | 'AUTHORIZED' | 'UNAUTHORIZED' | 'PROFILE_MISSING';

export type TAccountStatus =
  | 'active'
  | 'approved'
  | 'inactive'
  | 'pending_approval'
  | 'pending_review'
  | 'rejected'
  | 'more_info_required'
  | 'suspended'
  | 'disabled'
  | 'revoked'
  | 'deleted'
  | 'blocked'
  | 'terminated';

export interface IUser {
  uid: string;
  email: string;
  displayName: string;
  tenantId: string;
  branchId?: string;
  assignedBranchId?: string;
  assignedBranchIds?: string[];
  assignedBranches?: string[];
  isMultiBranch?: boolean;
  department?: string;
  restaurantName?: string;
  role: TUserRole;
  status: TAccountStatus;
  phoneNumber?: string;
  isAnonymous?: boolean;
  createdAt: string;
}
