import { Link, useSearchParams } from 'react-router'
import { EventsCell, SourceCell } from '../components/AlertCells'
import { Button } from '../components/Button'
import { Card } from '../components/Card'
import { PageHeading } from '../components/PageHeading'
import { SeverityPill, StatusDot } from '../components/Pills'
import { SegmentedControl } from '../components/SegmentedControl'
import { EmptyRow, InlineError, SkeletonRows } from '../components/States'
import { useAlertCounts, useAlerts, useAlertStatus } from '../hooks/queries'
import { useServiceFilter } from '../hooks/useServiceFilter'
import { timeUtc } from '../lib/format'
import type { AlertStatus, Severity } from '../lib/types'
import { SEVERITIES, SEVERITY_CLASS } from '../theme/tokens'

const PAGE_SIZE = 20
const COLS = 'grid grid-cols-[92px_minmax(140px,1.1fr)_minmax(130px,1.4fr)_48px_84px_104px_116px] gap-3.5'
type StatusTab = AlertStatus | 'ALL'
type SeverityChip = Severity | 'ALL'

const STATUS_TABS: { value: StatusTab; label: string }[] = [
  { value: 'OPEN', label: 'Open' },
  { value: 'ACKNOWLEDGED', label: 'Acknowledged' },
  { value: 'RESOLVED', label: 'Resolved' },
  { value: 'ALL', label: 'All' },
]

/** Alerts (README screen 3, Student B): status tabs with counts, severity chips, table, Acknowledge / Resolve. */
export function AlertsPage() {
  const { service, search } = useServiceFilter()
  const [params, setParams] = useSearchParams()
  const status = (params.get('status') as StatusTab | null) ?? 'OPEN'
  const severity = (params.get('severity') as SeverityChip | null) ?? 'ALL'
  const page = Math.max(0, Number(params.get('page') ?? 0) || 0)

  const update = (changes: Record<string, string | null>) => {
    const p = new URLSearchParams(params)
    for (const [k, v] of Object.entries(changes)) {
      if (v === null) p.delete(k)
      else p.set(k, v)
    }
    setParams(p, { replace: true })
  }

  const counts = useAlertCounts(service)
  const alerts = useAlerts({
    status: status === 'ALL' ? null : status,
    severity: severity === 'ALL' ? null : severity,
    service,
    page,
    size: PAGE_SIZE,
  })
  const setStatus = useAlertStatus()
  const items = alerts.data?.items ?? []
  const total = alerts.data?.total ?? 0
  const pages = Math.max(1, Math.ceil(total / PAGE_SIZE))

  return (
    <>
      <PageHeading title="Alerts" subtitle="Raised by the rule engine and stored in PostgreSQL. One alert per rule and source key." />
      <Card gap="gap-4">
        <div className="flex flex-wrap items-center gap-3.5">
          <SegmentedControl<StatusTab>
            label="Alert status"
            value={status}
            onChange={(v) => update({ status: v === 'OPEN' ? null : v, page: null })}
            options={STATUS_TABS.map((t) => ({ ...t, count: counts.data?.[t.value] }))}
          />
          <div className="flex flex-wrap gap-1.5" role="group" aria-label="Severity">
            {(['ALL', ...SEVERITIES] as SeverityChip[]).map((s) => {
              const active = s === severity
              const cls = active ? (s === 'ALL' ? 'bg-nav text-navy border-transparent' : `${SEVERITY_CLASS[s]} border-transparent`) : 'bg-surface text-muted border-edge hover:border-edge-hover'
              return (
                <button
                  key={s}
                  type="button"
                  aria-pressed={active}
                  onClick={() => update({ severity: s === 'ALL' ? null : s, page: null })}
                  className={`rounded-[12px] border px-[11px] py-1 text-[11px] font-bold ${cls}`}
                >
                  {s === 'ALL' ? 'Any severity' : s}
                </button>
              )
            })}
          </div>
        </div>

        {alerts.error && <InlineError error={alerts.error} />}
        {setStatus.error && <InlineError error={setStatus.error} />}

        <div className="overflow-auto">
          <div className="min-w-[760px]">
            <div className={`${COLS} border-b border-line px-1.5 py-2 text-[12px] font-semibold text-ink-2`}>
              <span>Severity</span>
              <span>Rule</span>
              <span>Source / Service</span>
              <span>Events</span>
              <span>Last seen</span>
              <span>Status</span>
              <span className="text-right">Action</span>
            </div>
            {alerts.isPending && <SkeletonRows rows={5} height="h-[60px]" />}
            {items.map((a) => (
              <div key={a.id} className={`${COLS} items-center border-b border-row px-1.5 py-2.5 text-[13px]`}>
                <SeverityPill severity={a.severity} />
                <Link to={`/alerts/${a.id}${search}`} className="flex flex-col gap-0.5 text-ink hover:text-brand">
                  <span className="font-mono text-[13px] font-medium [overflow-wrap:anywhere]">{a.rule}</span>
                  <span className="text-[11px] text-muted">
                    #{a.id} · {a.title}
                  </span>
                </Link>
                <SourceCell alert={a} />
                <EventsCell count={a.eventCount} />
                <span className="text-[12px] text-ink-2">{timeUtc(a.lastSeen ?? a.createdAt)} UTC</span>
                <StatusDot status={a.status} />
                <span className="flex flex-col items-stretch gap-1">
                  {a.status === 'OPEN' && (
                    <Button size="sm" onClick={() => setStatus.mutate({ id: a.id, status: 'ACKNOWLEDGED' })}>
                      Acknowledge
                    </Button>
                  )}
                  {a.status !== 'RESOLVED' && (
                    <Button size="sm" variant="secondary" onClick={() => setStatus.mutate({ id: a.id, status: 'RESOLVED' })}>
                      Resolve
                    </Button>
                  )}
                </span>
              </div>
            ))}
            {alerts.isSuccess && items.length === 0 && <EmptyRow padding="py-9">No alerts match these filters.</EmptyRow>}
          </div>
        </div>

        {total > PAGE_SIZE && (
          <div className="flex flex-wrap items-center justify-between gap-3 text-[12px] text-muted">
            <span>
              {page * PAGE_SIZE + 1}–{Math.min(total, (page + 1) * PAGE_SIZE)} of <b className="text-ink">{total}</b>
            </span>
            <span className="flex items-center gap-2">
              <Button size="sm" variant="secondary" disabled={page === 0} onClick={() => update({ page: page - 1 > 0 ? String(page - 1) : null })}>
                ← Previous
              </Button>
              <span>
                Page {page + 1} / {pages}
              </span>
              <Button size="sm" variant="secondary" disabled={page + 1 >= pages} onClick={() => update({ page: String(page + 1) })}>
                Next →
              </Button>
            </span>
          </div>
        )}
      </Card>
    </>
  )
}
