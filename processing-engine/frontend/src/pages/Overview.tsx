import type { ReactNode } from 'react'
import { Link } from 'react-router'
import { EventsCell, SourceCell } from '../components/AlertCells'
import { Button, buttonClass } from '../components/Button'
import { Card, CardHeader } from '../components/Card'
import { DownloadReportButton } from '../components/DownloadReportButton'
import { SecurityChart, TrafficChart } from '../components/Charts'
import { PageHeading } from '../components/PageHeading'
import { SeverityPill } from '../components/Pills'
import { EmptyRow, InlineError, SkeletonBlock, SkeletonRows } from '../components/States'
import { useAlerts, useAlertStatus, useHealth, useSummary, useTimeseries } from '../hooks/queries'
import { useServiceFilter } from '../hooks/useServiceFilter'
import { links, num, timeUtc } from '../lib/format'
import type { Health, Summary } from '../lib/types'
import { HEALTH_DOT } from '../theme/tokens'

/** Overview (README screen 2, Student A): KPIs, two charts, recent open alerts. Follows the service filter. */
export function OverviewPage() {
  const { service, search } = useServiceFilter()
  const summary = useSummary(service)
  const health = useHealth()
  const series = useTimeseries(service)

  return (
    <>
      <PageHeading
        title="Platform overview"
        subtitle="Live ingestion pipeline across WildFly, ActiveMQ Artemis, Elasticsearch, and the 4-rule SIEM engine."
        actions={
          <>
            <DownloadReportButton />
            <a href={links.grafana('loguard-traffic')} target="_blank" rel="noreferrer" className={buttonClass('tonal', 'lg', 'hover:text-navy')}>
              Open Grafana
            </a>
            <Link to={`/logs${search}`} className={buttonClass('primary', 'lg', 'hover:text-white')}>
              Search raw logs
            </Link>
          </>
        }
      />

      <div className="grid grid-cols-[repeat(auto-fit,minmax(240px,1fr))] gap-4">
        <OpenAlertsCard summary={summary.data} loading={summary.isPending} error={summary.error} />
        <LogsCard summary={summary.data} health={health.data} loading={summary.isPending} error={summary.error} />
        <HealthCard health={health.data} loading={health.isPending} error={health.error} service={service} />
      </div>

      <div className="grid grid-cols-[repeat(auto-fit,minmax(min(380px,100%),1fr))] gap-4">
        <TrafficChart data={series.data} loading={series.isPending} error={series.error} />
        <SecurityChart data={series.data} loading={series.isPending} error={series.error} />
      </div>

      <RecentOpenAlerts service={service} search={search} />
    </>
  )
}

function Metric({ label, value, className = '' }: { label: string; value: string | number; className?: string }) {
  return (
    <div className="flex flex-col gap-1">
      <span className="text-[12px] text-muted">{label}</span>
      <span className={`text-[15px] font-semibold ${className}`}>{value}</span>
    </div>
  )
}

function KpiCard({ title, right, value, caption, children }: { title: string; right?: ReactNode; value: ReactNode; caption: string; children: ReactNode }) {
  return (
    <Card>
      <div className="flex items-center justify-between gap-2">
        <span className="text-[14px] font-semibold">{title}</span>
        {right}
      </div>
      <div className="flex items-baseline gap-3">
        <span className="text-[30px] font-bold">{value}</span>
        <span className="text-[12px] text-muted">{caption}</span>
      </div>
      {children}
    </Card>
  )
}

function OpenAlertsCard({ summary, loading, error }: { summary?: Summary; loading: boolean; error: unknown }) {
  if (error !== null && !summary) return <Card><span className="text-[14px] font-semibold">Open alerts</span><InlineError error={error} /></Card>
  const open = summary?.openAlerts
  const critical = open?.CRITICAL ?? 0
  return (
    <KpiCard
      title="Open alerts"
      right={critical > 0 && <span className="rounded-[10px] bg-[#fde2e2] px-[9px] py-[3px] text-[11px] font-bold text-[#b3202a]">{critical} CRITICAL</span>}
      value={loading ? <SkeletonBlock className="h-9 w-12" /> : summary?.openAlertsTotal}
      caption="Active in PostgreSQL"
    >
      <div className="grid grid-cols-3 gap-2 border-t border-row pt-3">
        <Metric label="Critical" value={open?.CRITICAL ?? '—'} />
        <Metric label="High" value={open?.HIGH ?? '—'} />
        <Metric label="Medium" value={open?.MEDIUM ?? '—'} className={(open?.MEDIUM ?? 0) > 0 ? 'text-degraded' : ''} />
      </div>
    </KpiCard>
  )
}

function LogsCard({ summary, health, loading, error }: { summary?: Summary; health?: Health; loading: boolean; error: unknown }) {
  if (error !== null && !summary) return <Card><span className="text-[14px] font-semibold">Logs indexed (24h)</span><InlineError error={error} /></Card>
  const dropped = health?.indexBuffer.dropped
  const esDown = summary?.elasticsearch === 'down'
  return (
    <KpiCard
      title="Logs indexed (24h)"
      right={<span className="font-mono text-[11px] font-medium">logs-*</span>}
      value={loading ? <SkeletonBlock className="h-9 w-32" /> : esDown ? '—' : num(summary?.logsLast24h)}
      caption={esDown ? 'Elasticsearch unreachable' : 'via JMS queue'}
    >
      <div className="grid grid-cols-2 gap-2 border-t border-row pt-3">
        <Metric label="5xx / Error rate" value={summary?.errorRatePercent === null || summary?.errorRatePercent === undefined ? '—' : `${summary.errorRatePercent}%`} />
        <Metric label="IndexBuffer drops" value={dropped === undefined ? '—' : num(dropped)} className={dropped ? 'text-[#b3202a]' : 'text-ok'} />
      </div>
    </KpiCard>
  )
}

function HealthCard({ health, loading, error, service }: { health?: Health; loading: boolean; error: unknown; service: string | null }) {
  const rows = (health?.services ?? []).filter((s) => !service || s.name === service)
  // as in the design: DEGRADED still counts as up (orange dot); the pill turns amber only when a service is DOWN
  const up = rows.filter((s) => s.status !== 'DOWN').length
  const allUp = rows.length > 0 && up === rows.length
  return (
    <Card>
      <div className="flex items-center justify-between gap-2">
        <span className="text-[14px] font-semibold">Service health</span>
        {health && (
          <span className={`rounded-[10px] px-[9px] py-[3px] text-[11px] font-bold ${allUp ? 'bg-ok-bg text-ok' : 'bg-warn-bg text-warn-fg'}`}>
            {up} / {rows.length} UP
          </span>
        )}
      </div>
      {error !== null && !health && <InlineError error={error} />}
      <div className="mt-auto flex flex-col gap-1.5">
        {loading && <SkeletonRows rows={3} height="h-[30px]" />}
        {rows.map((s) => {
          const latency = s.avgLatencyMs ?? s.probeMs
          const meta = s.status === 'DOWN' ? `${s.transport} · down` : `${s.transport} · ${latency === null ? '—' : `${num(latency)} ms`}`
          return (
            <div
              key={s.name}
              className="flex items-center justify-between gap-2 rounded-[6px] bg-subtle px-2.5 py-1.5 font-mono text-[12px]"
              title={`${s.status} · ${num(s.logsLast5m)} logs in the last 5 min`}
            >
              <span className="flex min-w-0 items-center gap-2">
                <span className={`h-[7px] w-[7px] flex-none rounded-full ${HEALTH_DOT[s.status]}`} />
                <span className="truncate">{s.name}</span>
              </span>
              <span className="whitespace-nowrap text-muted">{meta}</span>
            </div>
          )
        })}
      </div>
    </Card>
  )
}

const OPEN_COLS = 'grid grid-cols-[96px_minmax(150px,1fr)_minmax(0,1.8fr)_56px_110px_120px] gap-3.5'

function RecentOpenAlerts({ service, search }: { service: string | null; search: string }) {
  const alerts = useAlerts({ status: 'OPEN', severity: null, service, page: 0, size: 5 })
  const setStatus = useAlertStatus()
  const items = alerts.data?.items ?? []

  return (
    <Card>
      <CardHeader
        title="Recent open alerts"
        titleSize={15}
        hint="Deduplicated by rule and source key. Acknowledge to silence repeat notifications."
        right={
          <Link to={`/alerts${search}`} className="py-1 text-[13px] font-semibold text-brand hover:text-ink">
            View all alerts →
          </Link>
        }
      />
      {alerts.error && <InlineError error={alerts.error} />}
      <div className="overflow-auto">
        <div className="min-w-[760px]">
          <div className={`${OPEN_COLS} border-b border-line px-1.5 py-2 text-[12px] font-semibold text-ink-2`}>
            <span>Severity</span>
            <span>Rule</span>
            <span>Source / Service</span>
            <span>Events</span>
            <span>Last seen</span>
            <span className="text-right">Action</span>
          </div>
          {alerts.isPending && <SkeletonRows rows={3} height="h-[47px]" />}
          {items.map((a) => (
            <div key={a.id} className={`${OPEN_COLS} items-center border-b border-row px-1.5 py-2.5 text-[13px]`}>
              <SeverityPill severity={a.severity} />
              <Link to={`/alerts/${a.id}${search}`} className="font-mono text-[13px] font-medium text-ink [overflow-wrap:anywhere] hover:text-brand">
                {a.rule}
              </Link>
              <SourceCell alert={a} />
              <EventsCell count={a.eventCount} />
              <span className="text-[12px] text-ink-2">{timeUtc(a.lastSeen ?? a.createdAt)} UTC</span>
              <span className="flex justify-end">
                {a.status === 'OPEN' && (
                  <Button size="sm" onClick={() => setStatus.mutate({ id: a.id, status: 'ACKNOWLEDGED' })}>
                    Acknowledge
                  </Button>
                )}
              </span>
            </div>
          ))}
          {alerts.isSuccess && items.length === 0 && <EmptyRow>No open alerts for this service.</EmptyRow>}
        </div>
      </div>
    </Card>
  )
}
