import type { ReactNode } from 'react'

/** White card: 1px border, radius 10, padding 18×20, children in a column with gap 14 (README "Card"). */
export function Card({ children, className = '', gap = 'gap-3.5' }: { children: ReactNode; className?: string; gap?: string }) {
  return (
    <section className={`flex min-w-0 flex-col rounded-[10px] border border-line bg-surface px-5 py-[18px] ${gap} ${className}`}>
      {children}
    </section>
  )
}

/** Title (+ optional helper text) on the left, anything on the right. */
export function CardHeader({ title, hint, right, titleSize = 14 }: { title: ReactNode; hint?: ReactNode; right?: ReactNode; titleSize?: 14 | 15 }) {
  return (
    <div className="flex flex-wrap items-start justify-between gap-3">
      <div className="flex min-w-0 flex-col gap-[3px]">
        <span className={titleSize === 15 ? 'text-[15px] font-semibold' : 'text-[14px] font-semibold'}>{title}</span>
        {hint && <span className="text-[12px] text-muted">{hint}</span>}
      </div>
      {right}
    </div>
  )
}
