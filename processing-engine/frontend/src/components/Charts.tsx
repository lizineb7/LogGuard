// The two Overview charts (README "Charts"), drawn with Recharts from GET /api/stats/timeseries.
// Look of the design: chart well #eef2fb, plot 130 px, 3 grey gridlines, no axes, 11 px time labels below.
import type { ReactNode } from 'react'
import { Bar, Cell, ComposedChart, Line, ReferenceLine, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import { hourMinuteUtc, links, num } from '../lib/format'
import type { TimePoint, Timeseries } from '../lib/types'
import { CHART } from '../theme/tokens'
import { Card } from './Card'
import { InlineError, SkeletonBlock } from './States'

interface ChartCardProps {
  title: string
  grafanaUid: string
  legend: { color: string; label: string }[]
  children: ReactNode
}

/** Card with title, "Grafana panel · uid" subtitle (a link to the full dashboard) and a legend. */
export function ChartCard({ title, grafanaUid, legend, children }: ChartCardProps) {
  return (
    <Card>
      <div className="flex items-start justify-between gap-3">
        <div className="flex flex-col gap-[3px]">
          <span className="text-[14px] font-semibold">{title}</span>
          <a href={links.grafana(grafanaUid)} target="_blank" rel="noreferrer" className="text-[11px] text-muted hover:text-brand">
            Grafana panel · {grafanaUid}
          </a>
        </div>
        <div className="flex flex-wrap justify-end gap-3 text-[11px] text-ink-2">
          {legend.map((l) => (
            <span key={l.label} className="flex items-center gap-[5px]">
              <span className="h-2 w-2 rounded-full" style={{ background: l.color }} />
              {l.label}
            </span>
          ))}
        </div>
      </div>
      {children}
    </Card>
  )
}

/** The chart well: plot area with the 3 gridlines of the design, then a row of labels. */
function Well({ plot, labels, overlay }: { plot: ReactNode; labels: ReactNode[]; overlay?: ReactNode }) {
  return (
    <div className="flex flex-col gap-2.5 rounded-[8px] bg-well px-4 pt-[18px] pb-3">
      <div className="relative h-[130px]">
        {[16.7, 41.7, 66.7].map((top) => (
          <div key={top} className="absolute inset-x-0 h-px bg-grid" style={{ top: `${top}%` }} aria-hidden />
        ))}
        <div className="absolute inset-0">{plot}</div>
        {overlay}
      </div>
      <div className="flex justify-between gap-2 text-[11px] text-ink-2">
        {labels.map((l, i) => (
          <span key={i}>{l}</span>
        ))}
      </div>
    </div>
  )
}

function timeLabels(points: TimePoint[]): string[] {
  if (points.length < 2) return ['—', '—']
  const at = (f: number) => `${hourMinuteUtc(points[Math.round(f * (points.length - 1))].t)} UTC`
  return [at(0), at(1 / 3), at(2 / 3), at(1)]
}

interface TooltipRow {
  name?: string
  value?: number | string | null
  color?: string
  dataKey?: string | number
}

/** Small dark tooltip in the style of the toast. */
function ChartTooltip({ active, payload, label }: { active?: boolean; payload?: TooltipRow[]; label?: string | number }) {
  if (!active || !payload?.length) return null
  return (
    <div className="rounded-[6px] bg-toast px-2.5 py-2 text-[11px] text-white shadow-toast">
      <div className="mb-1 font-mono text-dash">{hourMinuteUtc(String(label))} UTC</div>
      {payload.map((p) => (
        <div key={String(p.dataKey)} className="flex items-center gap-1.5">
          <span className="h-2 w-2 rounded-full" style={{ background: p.color }} />
          {p.name}: <b>{p.value === null || p.value === undefined ? '—' : typeof p.value === 'number' ? num(p.value) : p.value}</b>
        </div>
      ))}
    </div>
  )
}

function ChartState({ loading, error, empty }: { loading: boolean; error: unknown; empty: boolean }) {
  if (loading) return <SkeletonBlock className="h-[184px] w-full rounded-[8px]" />
  if (error) return <InlineError error={error} />
  if (empty) return <div className="rounded-[8px] bg-well px-4 py-14 text-center text-[13px] text-muted">No logs in the last hour yet.</div>
  return null
}

interface SeriesProps {
  data: Timeseries | undefined
  loading: boolean
  error: unknown
}

/** Traffic & error rate: req/min (blue) and 5xx % (red), dashed marker at the last simulated incident. */
export function TrafficChart({ data, loading, error }: SeriesProps) {
  const points = data?.points ?? []
  const placeholder = !data || !points.length ? <ChartState loading={loading} error={error} empty={!points.length} /> : null
  const incident = data?.incidents.at(-1)
  const markerIndex = incident ? nearestIndex(points, incident.ts) : -1
  const markerPct = markerIndex >= 0 && points.length > 1 ? (markerIndex / (points.length - 1)) * 100 : null

  return (
    <ChartCard
      title="Traffic & error rate"
      grafanaUid="loguard-traffic"
      legend={[
        { color: CHART.requests, label: 'req/min' },
        { color: CHART.errorRate, label: '5xx %' },
      ]}
    >
      {placeholder ?? (
        <Well
          labels={timeLabels(points)}
          overlay={
            markerPct !== null && (
              <div
                className="absolute -top-1.5 rounded-[3px] bg-[#fde2e2] px-1.5 py-0.5 font-mono text-[10px] font-medium text-[#8c1018]"
                style={markerPct > 62 ? { right: `${100 - markerPct}%` } : { left: `${markerPct}%` }}
                title={`${incident?.service ?? ''} ${incident?.ts ?? ''}`}
              >
                SIM_INCIDENT_STARTED
              </div>
            )
          }
          plot={
            <ResponsiveContainer width="100%" height="100%">
              <ComposedChart data={points} margin={{ top: 2, right: 0, bottom: 2, left: 0 }}>
                <XAxis dataKey="t" hide />
                <YAxis yAxisId="req" hide domain={[0, (max: number) => Math.max(10, Math.ceil(max * 1.15))]} />
                <YAxis yAxisId="err" hide orientation="right" domain={[0, (max: number) => Math.max(10, Math.ceil(max * 1.15))]} />
                <Tooltip content={<ChartTooltip />} cursor={{ stroke: CHART.grid }} />
                {markerIndex >= 0 && (
                  <ReferenceLine yAxisId="req" x={points[markerIndex].t} stroke={CHART.marker} strokeDasharray="4 3" />
                )}
                <Line yAxisId="req" name="req/min" dataKey="requests" stroke={CHART.requests} strokeWidth={2} dot={false} isAnimationActive={false} />
                <Line yAxisId="err" name="5xx %" dataKey="errorRatePercent" stroke={CHART.errorRate} strokeWidth={2} dot={false} isAnimationActive={false} />
              </ComposedChart>
            </ResponsiveContainer>
          }
        />
      )}
    </ChartCard>
  )
}

/** Latency p95 (grey line) & failed logins (bars; a bar above half of the highest one turns red). */
export function SecurityChart({ data, loading, error }: SeriesProps) {
  const points = data?.points ?? []
  const placeholder = !data || !points.length ? <ChartState loading={loading} error={error} empty={!points.length} /> : null
  const maxFailed = Math.max(0, ...points.map((p) => p.loginFailed))
  const attacker = data?.topAttacker
  const labels = timeLabels(points)

  return (
    <ChartCard
      title="Latency p95 & failed logins"
      grafanaUid="loguard-security"
      legend={[
        { color: CHART.p95, label: 'p95 ms' },
        { color: CHART.loginFailedLegend, label: 'LOGIN_FAILED' },
      ]}
    >
      {placeholder ?? (
        <Well
          labels={[
            labels[0],
            <span key="attacker">
              {attacker ? (
                <>
                  Top attacker: <span className="font-mono">{attacker.ip}</span>
                </>
              ) : (
                'No failed logins'
              )}
            </span>,
            labels[labels.length - 1],
          ]}
          plot={
            <ResponsiveContainer width="100%" height="100%">
              <ComposedChart data={points} margin={{ top: 2, right: 0, bottom: 2, left: 0 }} barCategoryGap="20%">
                <XAxis dataKey="t" hide />
                <YAxis yAxisId="lat" hide domain={[0, (max: number) => Math.max(100, Math.ceil(max * 1.15))]} />
                <YAxis yAxisId="lf" hide orientation="right" domain={[0, (max: number) => Math.max(5, Math.ceil(max * 1.15))]} />
                <Tooltip content={<ChartTooltip />} cursor={{ fill: 'rgba(16,26,51,0.05)' }} />
                <Bar yAxisId="lf" name="LOGIN_FAILED" dataKey="loginFailed" maxBarSize={10} isAnimationActive={false}>
                  {points.map((p) => (
                    <Cell key={p.t} fill={maxFailed > 0 && p.loginFailed > maxFailed / 2 ? CHART.loginFailedSpike : CHART.loginFailed} />
                  ))}
                </Bar>
                <Line yAxisId="lat" name="p95 ms" dataKey="p95LatencyMs" stroke={CHART.p95} strokeWidth={2} dot={false} connectNulls isAnimationActive={false} />
              </ComposedChart>
            </ResponsiveContainer>
          }
        />
      )}
    </ChartCard>
  )
}

function nearestIndex(points: TimePoint[], iso: string): number {
  const target = new Date(iso).getTime()
  let best = -1
  let bestDiff = Infinity
  points.forEach((p, i) => {
    const diff = Math.abs(new Date(p.t).getTime() - target)
    if (diff < bestDiff) {
      best = i
      bestDiff = diff
    }
  })
  return best
}
