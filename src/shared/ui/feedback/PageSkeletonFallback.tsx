import React from 'react';

interface PageSkeletonFallbackProps {
  variant?: 'auto' | 'dashboard' | 'customer';
}

const isDashboardPath = (pathname: string): boolean => {
  return (
    pathname.startsWith('/dashboard') ||
    pathname.startsWith('/owner') ||
    pathname.startsWith('/waiter') ||
    pathname.startsWith('/kitchen') ||
    pathname.startsWith('/super-admin')
  );
};

/**
 * Route-aware skeleton placeholder shown while lazy pages or session guards resolve.
 */
export const PageSkeletonFallback: React.FC<PageSkeletonFallbackProps> = ({
  variant = 'auto',
}) => {
  const pathname = typeof window !== 'undefined' ? window.location.pathname : '';
  const showDashboardShell =
    variant === 'dashboard' || (variant === 'auto' && isDashboardPath(pathname));

  if (showDashboardShell) {
    return (
      <div
        className="min-h-screen bg-[#FAF8F4] flex text-left animate-pulse"
        aria-busy="true"
        aria-label="Loading workspace"
      >
        {/* Left Sidebar Placeholder (Desktop) */}
        <aside className="hidden lg:flex w-64 shrink-0 bg-[#0B3B2B] flex-col p-5 space-y-6">
          <div className="flex items-center gap-3">
            <div className="w-9 h-9 rounded-xl bg-white/15" />
            <div className="space-y-1.5 flex-1">
              <div className="h-3.5 w-24 rounded-md bg-white/20" />
              <div className="h-2.5 w-16 rounded-md bg-white/10" />
            </div>
          </div>

          <div className="h-14 rounded-2xl bg-white/10" />

          <div className="space-y-2.5 pt-2">
            {Array.from({ length: 6 }).map((_, idx) => (
              <div
                key={idx}
                className={`h-10 rounded-xl ${idx === 0 ? 'bg-white/20' : 'bg-white/10'}`}
              />
            ))}
          </div>
        </aside>

        {/* Main Content Area Placeholder */}
        <div className="flex-1 min-w-0 flex flex-col">
          {/* Top Bar */}
          <header className="h-16 bg-white border-b border-[#E5E7EB] px-4 md:px-8 flex items-center justify-between gap-4">
            <div className="h-9 flex-1 max-w-md rounded-xl bg-[#F3F4F6]" />
            <div className="flex items-center gap-3">
              <div className="w-9 h-9 rounded-full bg-[#F3F4F6]" />
              <div className="w-24 h-9 rounded-full bg-[#F3F4F6] hidden sm:block" />
            </div>
          </header>

          {/* Body Placeholders */}
          <main className="p-4 md:p-8 space-y-6 max-w-7xl w-full mx-auto">
            {/* Title */}
            <div className="space-y-2">
              <div className="h-7 w-56 rounded-lg bg-[#E5E7EB]" />
              <div className="h-3.5 w-72 rounded-md bg-[#EFECE6]" />
            </div>

            {/* 4 KPI Stat Cards */}
            <div className="grid grid-cols-2 lg:grid-cols-4 gap-3.5 md:gap-4">
              {Array.from({ length: 4 }).map((_, idx) => (
                <div
                  key={idx}
                  className={`rounded-2xl p-4 border ${
                    idx === 0
                      ? 'bg-[#0B3B2B]/90 border-[#0B3B2B]'
                      : 'bg-white border-[#E5E7EB]'
                  } space-y-3`}
                >
                  <div className="flex items-center justify-between">
                    <div
                      className={`h-7 w-14 rounded-lg ${
                        idx === 0 ? 'bg-white/20' : 'bg-[#F3F4F6]'
                      }`}
                    />
                    <div
                      className={`w-9 h-9 rounded-xl ${
                        idx === 0 ? 'bg-white/15' : 'bg-[#F3F4F6]'
                      }`}
                    />
                  </div>
                  <div
                    className={`h-3 w-24 rounded-md ${
                      idx === 0 ? 'bg-white/20' : 'bg-[#EFECE6]'
                    }`}
                  />
                </div>
              ))}
            </div>

            {/* Filter Pills Row */}
            <div className="flex flex-wrap items-center gap-2">
              {Array.from({ length: 4 }).map((_, idx) => (
                <div
                  key={idx}
                  className={`h-9 rounded-full ${
                    idx === 0 ? 'w-28 bg-[#0B3B2B]/80' : 'w-24 bg-white border border-[#E5E7EB]'
                  }`}
                />
              ))}
            </div>

            {/* 3-Column Card Grid */}
            <div className="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-3 gap-4">
              {Array.from({ length: 6 }).map((_, idx) => (
                <div
                  key={idx}
                  className="bg-white border border-[#E5E7EB] rounded-2xl p-4 space-y-4"
                >
                  <div className="flex items-center justify-between">
                    <div className="space-y-1.5">
                      <div className="h-4 w-28 rounded-md bg-[#E5E7EB]" />
                      <div className="h-3 w-20 rounded-md bg-[#F3F4F6]" />
                    </div>
                    <div className="h-6 w-16 rounded-full bg-[#F0FDF4]" />
                  </div>
                  <div className="space-y-2.5 pt-1">
                    <div className="h-10 rounded-xl bg-[#FAF8F4]" />
                    <div className="h-10 rounded-xl bg-[#FAF8F4]" />
                  </div>
                  <div className="h-10 rounded-xl bg-[#0B3B2B]/15" />
                </div>
              ))}
            </div>
          </main>
        </div>
      </div>
    );
  }

  return (
    <div
      className="min-h-screen bg-[#FFFFFF] flex flex-col text-left animate-pulse"
      aria-busy="true"
      aria-label="Loading page"
    >
      {/* Customer Top Header Placeholder */}
      <header className="h-16 bg-white border-b border-[#E5E7EB] px-4 md:px-8 flex items-center justify-between">
        <div className="flex items-center gap-3">
          <div className="w-9 h-9 rounded-xl bg-[#16A34A]/20" />
          <div className="h-4 w-28 rounded-md bg-[#E5E7EB]" />
        </div>
        <div className="hidden md:flex items-center gap-6">
          {Array.from({ length: 4 }).map((_, idx) => (
            <div key={idx} className="h-3.5 w-16 rounded-md bg-[#F3F4F6]" />
          ))}
        </div>
        <div className="flex items-center gap-2.5">
          <div className="h-8 w-20 rounded-full bg-[#16A34A]/20" />
          <div className="w-8 h-8 rounded-full bg-[#F3F4F6]" />
        </div>
      </header>

      {/* Main Container Placeholder */}
      <main className="max-w-[1240px] w-full mx-auto px-4 md:px-8 py-6 md:py-8 space-y-6">
        <div className="h-12 rounded-2xl bg-[#F0FDF4] border border-[#DCFCE7]" />
        <div className="h-40 md:h-48 rounded-3xl bg-[#F3F4F6]" />

        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-5">
          {Array.from({ length: 6 }).map((_, idx) => (
            <div
              key={idx}
              className="bg-white border border-[#E5E7EB] rounded-2xl overflow-hidden"
            >
              <div className="h-36 bg-[#F3F4F6]" />
              <div className="p-4 space-y-3">
                <div className="flex items-center justify-between gap-2">
                  <div className="h-4 w-36 rounded-md bg-[#E5E7EB]" />
                  <div className="h-5 w-12 rounded-md bg-[#F0FDF4]" />
                </div>
                <div className="h-3 w-48 rounded-md bg-[#F3F4F6]" />
                <div className="h-9 rounded-xl bg-[#F3F4F6]" />
              </div>
            </div>
          ))}
        </div>
      </main>
    </div>
  );
};

export default PageSkeletonFallback;
