import type { Alert } from '../lib/types'

/** "203.0.113.66 · auth-service" for IP-keyed rules, "api-service · details" for service-keyed rules. */
export function sourceLabel(a: Pick<Alert, 'sourceIp' | 'service' | 'details'>): string {
  if (a.sourceIp) return a.service ? `${a.sourceIp} · ${a.service}` : a.sourceIp
  return [a.service, a.details].filter(Boolean).join(' · ') || '—'
}

export function SourceCell({ alert }: { alert: Alert }) {
  const label = sourceLabel(alert)
  return (
    <span className="truncate font-mono text-[12px] text-ink-2" title={label}>
      {label}
    </span>
  )
}

export function EventsCell({ count }: { count: number }) {
  return <span className="text-[15px] font-semibold text-navy">{count}</span>
}
