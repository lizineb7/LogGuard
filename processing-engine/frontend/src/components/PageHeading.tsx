import type { ReactNode } from 'react'

/** h1 26/700 + optional subtitle 14 muted (max 560 px), page actions on the right, aligned to the bottom. */
export function PageHeading({ title, subtitle, actions }: { title: ReactNode; subtitle?: ReactNode; actions?: ReactNode }) {
  return (
    <div className="flex flex-wrap items-end justify-between gap-5 pt-1.5">
      <div className="flex max-w-[560px] flex-col gap-1.5">
        <h1 className="m-0 text-[26px] font-bold tracking-[-0.015em]">{title}</h1>
        {subtitle && <div className="text-[14px] leading-normal text-pretty text-muted">{subtitle}</div>}
      </div>
      {actions && <div className="flex flex-wrap gap-2.5">{actions}</div>}
    </div>
  )
}
