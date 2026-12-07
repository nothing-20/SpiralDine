import React from 'react';
import { Navigate, Outlet } from 'react-router-dom';
import { useWorkspace } from '../context/WorkspaceContext';
import { useAuth } from '../context/AuthContext';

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
    return (
      <div className="min-h-screen bg-slate-950 flex flex-col items-center justify-center space-y-6 select-none relative overflow-hidden">
        {/* Background ambient glow */}
        <div className="absolute top-[-10%] left-[-15%] w-[600px] h-[600px] rounded-full bg-primary/10 blur-[150px] pointer-events-none" />

        <div className="relative flex flex-col items-center space-y-4 z-10">
          {/* Glowing Spinner */}
          <div className="relative w-16 h-16">
            <div className="absolute inset-0 rounded-full border-4 border-slate-900" />
            <div className="absolute inset-0 rounded-full border-4 border-transparent border-t-primary animate-spin" />
            <div className="absolute inset-2 rounded-full border-4 border-slate-900" />
            <div className="absolute inset-2 rounded-full border-4 border-transparent border-b-primary/50 animate-reverse-spin" />
          </div>

          <div className="text-center space-y-1">
            <h3 className="text-sm font-display font-extrabold text-textPearl tracking-wider uppercase">Workspace Validation</h3>
            <span className="text-[11px] text-slate-500 font-semibold animate-pulse">Preparing your workspace...</span>
          </div>
        </div>

        {/* CSS styles to handle reverse spin and general animation details */}
        <style dangerouslySetInnerHTML={{ __html: `
          @keyframes reverse-spin {
            from { transform: rotate(360deg); }
            to { transform: rotate(0deg); }
          }
          .animate-reverse-spin {
            animation: reverse-spin 1.5s linear infinite;
          }
        `}} />
      </div>
    );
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
      if (currentPath === '/owner/billing' || currentPath === '/dashboard/owner/billing') {
        return <Outlet />;
      }
      return <Navigate to="/owner/billing" replace />;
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
