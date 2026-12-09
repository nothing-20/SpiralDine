import React from 'react';
import { Navigate, Outlet } from 'react-router-dom';
import { useWorkspace } from '../context/WorkspaceContext';
import { useAuth } from '../context/AuthContext';
import { PageSkeletonFallback } from '../shared/ui/feedback/PageSkeletonFallback';

export const WorkspaceGuard: React.FC = () => {
  const { workspace, isLoading, validationError } = useWorkspace();
  const { user, role, authStatus, isLoading: authLoading } = useAuth();
  const isSuperAdmin = role === 'super_admin' || role === 'super-admin' || user?.role === 'super_admin' || user?.role === 'super-admin';
  const isOwner = role === 'owner' || workspace?.role === 'owner' || user?.role === 'owner';

  if (isSuperAdmin) {
    return <Outlet />;
  }

  // Customer accounts are diners and must never be permitted into staff/owner workspaces
  if (role === 'customer' || user?.role === 'customer') {
    return <Navigate to="/unauthorized" replace />;
  }

  if (isLoading || authLoading || authStatus === 'AUTH_LOADING' || authStatus === 'PROFILE_LOADING') {
    return <PageSkeletonFallback variant="dashboard" />;
  }

  // Block pending, rejected, or inactive/suspended accounts immediately (including owners)
  const normalizedUserStatus = (user?.status || 'active').toLowerCase();
  if (
    validationError === 'application-pending' ||
    ['pending_approval', 'pending_review', 'rejected', 'more_info_required'].includes(normalizedUserStatus)
  ) {
    return <Navigate to="/application-pending" replace />;
  }
  if (
    validationError === 'user-suspended' ||
    (normalizedUserStatus !== 'active' && normalizedUserStatus !== 'approved')
  ) {
    return <Navigate to="/workspace-error?type=user-suspended" replace />;
  }

  // Redirect to workspace error if validation has failed
  if (validationError) {
    if (isOwner && validationError === 'subscription-expired') {
      const currentPath = window.location.pathname;
      if (
        currentPath === '/owner/billing' ||
        currentPath === '/dashboard/owner/billing' ||
        currentPath === '/owner/subscription' ||
        currentPath === '/dashboard/owner/subscription'
      ) {
        return <Outlet />;
      }
      return <Navigate to="/owner/subscription" replace />;
    }
    return <Navigate to={`/workspace-error?type=${validationError}`} replace />;
  }

  // Fallback check: if no valid workspace was verified (do not fabricate owner clearance)
  if (!workspace || !workspace.isValid) {
    return <Navigate to="/staff/login" replace />;
  }

  return <Outlet />;
};

export default WorkspaceGuard;
