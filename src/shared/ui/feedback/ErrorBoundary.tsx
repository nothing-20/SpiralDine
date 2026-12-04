import React, { Component, ErrorInfo, ReactNode } from 'react';
import { AlertCircle, RotateCcw } from 'lucide-react';

interface Props {
  children: ReactNode;
  fallbackTitle?: string;
  fallbackSubtitle?: string;
  onReset?: () => void;
}

interface State {
  hasError: boolean;
  error: Error | null;
}

export class ErrorBoundary extends Component<Props, State> {
  public state: State = {
    hasError: false,
    error: null,
  };

  public static getDerivedStateFromError(error: Error): State {
    return { hasError: true, error };
  }

  public componentDidCatch(error: Error, errorInfo: ErrorInfo) {
    console.error('[CustomerErrorBoundary] Caught rendering error:', error, errorInfo);
  }

  public handleRetry = () => {
    this.setState({ hasError: false, error: null });
    if (this.props.onReset) {
      this.props.onReset();
    }
  };

  public render() {
    if (this.state.hasError) {
      return (
        <div className="w-full min-h-[400px] flex items-center justify-center p-6 text-center">
          <div className="max-w-md w-full bg-white border border-[#E5E7EB] rounded-3xl p-8 shadow-sm space-y-5">
            <div className="w-14 h-14 bg-[#FEF2F2] border border-[#FECACA] rounded-2xl flex items-center justify-center mx-auto text-[#DC2626]">
              <AlertCircle className="w-7 h-7" />
            </div>

            <div className="space-y-1.5">
              <h2 className="text-lg font-extrabold text-[#111827] tracking-tight font-display">
                {this.props.fallbackTitle || 'Something went wrong'}
              </h2>
              <p className="text-xs text-[#6B7280] font-medium leading-relaxed max-w-sm mx-auto">
                {this.props.fallbackSubtitle || 'We encountered a temporary issue loading this view. Please try again or return to Home.'}
              </p>
            </div>

            <div className="pt-2 flex justify-center gap-3">
              <button
                type="button"
                onClick={this.handleRetry}
                className="px-6 py-2.5 bg-[#16A34A] hover:bg-[#15803D] text-white font-extrabold text-xs rounded-xl transition-all shadow-xs flex items-center gap-2 cursor-pointer"
              >
                <RotateCcw className="w-3.5 h-3.5" />
                <span>Try Again</span>
              </button>
              <button
                type="button"
                onClick={() => {
                  if (typeof window !== 'undefined') {
                    const path = window.location.pathname;
                    if (path.startsWith('/customer')) {
                      window.location.href = '/customer/home';
                    } else if (path.startsWith('/super-admin')) {
                      window.location.href = '/super-admin/dashboard';
                    } else if (path.startsWith('/owner') || path.startsWith('/dashboard')) {
                      window.location.href = '/owner/dashboard';
                    } else if (path.startsWith('/staff')) {
                      window.location.href = '/staff/login';
                    } else {
                      window.location.href = '/';
                    }
                  }
                }}
                className="px-4 py-2.5 bg-slate-100 hover:bg-slate-200 text-slate-800 font-bold text-xs rounded-xl transition-all"
              >
                Return to Safety
              </button>
            </div>
          </div>
        </div>
      );
    }

    return this.props.children;
  }
}

export default ErrorBoundary;
