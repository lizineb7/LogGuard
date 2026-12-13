import { errorMessage } from '../lib/api'

/** Grey bars in the shape of table rows while data loads (README "Loading"). */
export function SkeletonRows({ rows = 3, height = 'h-[38px]' }: { rows?: number; height?: string }) {
  return (
    <div className="flex flex-col" aria-busy="true" aria-label="Loading">
      {Array.from({ length: rows }, (_, i) => (
        <div key={i} className={`flex items-center border-b border-row px-1.5 ${height}`}>
          <div className="h-3 w-full animate-shimmer rounded bg-app" />
        </div>
      ))}
    </div>
  )
}

export function SkeletonBlock({ className = 'h-8 w-24' }: { className?: string }) {
  return <div className={`animate-shimmer rounded bg-app ${className}`} aria-hidden />
}

/** Error shown inside the card, never as a full-page error (README "Errors"). */
export function InlineError({ error, className = '' }: { error: unknown; className?: string }) {
  return (
    <div role="alert" className={`rounded-[8px] bg-[#fde2e2] px-3.5 py-2.5 text-[13px] text-[#8c1018] ${className}`}>
      {errorMessage(error)}
    </div>
  )
}

export function EmptyRow({ children, padding = 'py-7' }: { children: string; padding?: string }) {
  return <div className={`px-1.5 text-center text-[13px] text-muted ${padding}`}>{children}</div>
}
