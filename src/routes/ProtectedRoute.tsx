import React from 'react';
import { Navigate, Outlet } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import { TUserRole } from '../types';
import { PageSkeletonFallback } from '../shared/ui/feedback/PageSkeletonFallback';

interface IProtectedRouteProps {
  allowedRoles: TUserRole[];
  redirectPath?: string;
}

export const ProtectedRoute: React.FC<IProtectedRouteProps> = ({ allowedRoles, redirectPath }) => {
  const { user, role, isLoading } = useAuth();

  if (isLoading) {
    return <PageSkeletonFallback />;
  }

  if (!user || !role) {
    return <Navigate to={redirectPath || "/login"} replace />;
  }

  const normalizedStatus = (user.status || 'active').toLowerCase();
  if (normalizedStatus !== 'active' && normalizedStatus !== 'approved') {
    if (['pending_approval', 'pending_review', 'rejected', 'more_info_required'].includes(normalizedStatus) && role !== 'customer') {
      return <Navigate to="/application-pending" replace />;
    }
    return <Navigate to="/unauthorized" replace />;
  }

  if (!allowedRoles.includes(role)) {
    return <Navigate to="/unauthorized" replace />;
  }

  return <Outlet />;
};
export default ProtectedRoute;
