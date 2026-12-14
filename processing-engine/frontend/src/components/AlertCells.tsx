import { useBlockedSet } from '../hooks/queries'
import type { Alert } from '../lib/types'

/** "203.0.113.66 · auth-service" for IP-keyed rules, "api-service · details" for service-keyed rules. */
export function sourceLabel(a: Pick<Alert, 'sourceIp' | 'service' | 'details'>): string {
  if (a.sourceIp) return a.service ? `${a.sourceIp} · ${a.service}` : a.sourceIp
  return [a.service, a.details].filter(Boolean).join(' · ') || '—'
}

/** The source of an alert; a small "blocked" tag when its IP is on the block list. */
export function SourceCell({ alert }: { alert: Alert }) {
  const label = sourceLabel(alert)
  const blocked = useBlockedSet()
  const isBlocked = alert.sourceIp != null && blocked.has(alert.sourceIp)
  return (
    <span className="flex min-w-0 items-center gap-1.5">
      <span className="truncate font-mono text-[12px] text-ink-2" title={label}>
        {label}
      </span>
      {isBlocked && (
        <span className="shrink-0 rounded-full bg-[#fbe3e4] px-1.5 py-px text-[10px] font-semibold text-danger" title="This IP is blocked">
          blocked
        </span>
      )}
    </span>
  )
}

export function EventsCell({ count }: { count: number }) {
  return <span className="text-[15px] font-semibold text-navy">{count}</span>
}
