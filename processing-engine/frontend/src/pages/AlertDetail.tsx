import { Link, useParams } from 'react-router'
import { BlockIpControl } from '../components/BlockIpControl'
import { Button } from '../components/Button'
import { LogTerminal } from '../components/LogTerminal'
import { PageHeading } from '../components/PageHeading'
import { SeverityPill, StatusDot } from '../components/Pills'
import { InlineError, SkeletonBlock } from '../components/States'
import { useAlertDetail, useAlertStatus, useHealth, useRules } from '../hooks/queries'
import { useServiceFilter } from '../hooks/useServiceFilter'
import { dailyIndex, links, timeUtc } from '../lib/format'
import { ruleInfo } from '../lib/rules'

/** Alert detail (README screen 4, Student B): explanation, meta tiles, related raw logs, email note. */
export function AlertDetailPage() {
  const id = Number(useParams().id)
  const { search } = useServiceFilter()
  const detail = useAlertDetail(id)
  const rules = useRules()
  const health = useHealth()
  const setStatus = useAlertStatus()

  const a = detail.data?.alert
  const rule = a ? rules.data?.find((r) => r.type === a.rule) : undefined
  const meta: [string, string][] = a
    ? [
        ['Source IP', a.sourceIp ?? '—'],
        ['User', a.username ?? '—'],
        ['Service', a.service ?? '—'],
        ['Events', String(a.eventCount)],
        ['First seen', `${timeUtc(a.windowStart ?? a.createdAt)} UTC`],
        ['Last seen', `${timeUtc(a.lastSeen ?? a.createdAt)} UTC`],
        ['Cooldown', rule ? `${rule.cooldownSeconds} s` : '—'],
        ['Handled by', a.acknowledgedBy ?? '—'],
      ]
    : []

  return (
    <>
      <PageHeading title={`Alert #${Number.isFinite(id) ? id : '?'}`} subtitle="Source, detection window, and the raw logs behind it." />
      <section className="flex flex-col gap-5 rounded-[10px] border border-line bg-surface px-6 py-[22px]">
        {detail.isPending && (
          <div className="flex flex-col gap-3">
            <SkeletonBlock className="h-4 w-20" />
            <SkeletonBlock className="h-6 w-72" />
            <SkeletonBlock className="h-24 w-full" />
          </div>
        )}
        {detail.error && (
          <div className="flex flex-col gap-3">
            <Link to={`/alerts${search}`} className="self-start text-[12px] text-muted hover:text-brand">
              ← All alerts
            </Link>
            <InlineError error={detail.error} />
          </div>
        )}
        {a && (
          <>
            <div className="flex flex-wrap items-start justify-between gap-4">
              <div className="flex flex-col gap-2.5">
                <Link to={`/alerts${search}`} className="self-start text-[12px] text-muted hover:text-brand">
                  ← All alerts
                </Link>
                <div className="flex flex-wrap items-center gap-2.5">
                  <SeverityPill severity={a.severity} />
                  <span className="font-mono text-[18px] font-medium">{a.rule}</span>
                  <StatusDot status={a.status} className="gap-1.5" />
                </div>
                <div className="max-w-[640px] text-[14px] text-pretty text-ink-2">
                  {rule ? ruleInfo(a.rule).explain(rule) : a.title}
                  {a.details && <span className="mt-1 block text-[13px] text-muted">{a.details}</span>}
                </div>
              </div>
              <div className="flex flex-col items-end gap-2.5">
                <div className="flex gap-2">
                {a.status !== 'RESOLVED' && (
                  <Button variant="secondary" onClick={() => setStatus.mutate({ id: a.id, status: 'RESOLVED' })}>
                    Resolve
                  </Button>
                )}
                {a.status === 'OPEN' && <Button onClick={() => setStatus.mutate({ id: a.id, status: 'ACKNOWLEDGED' })}>Acknowledge</Button>}
                </div>
                <BlockIpControl ip={a.sourceIp} alertId={a.id} />
              </div>
            </div>
            {setStatus.error && <InlineError error={setStatus.error} />}

            <div className="grid grid-cols-[repeat(auto-fit,minmax(150px,1fr))] gap-2">
              {meta.map(([k, v]) => (
                <div key={k} className="flex min-w-0 flex-col gap-1 rounded-[7px] bg-subtle px-3 py-2.5">
                  <span className="text-[11px] text-muted">{k}</span>
                  <span className="truncate font-mono text-[13px] font-medium" title={v}>
                    {v}
                  </span>
                </div>
              ))}
            </div>

            <div className="flex flex-col gap-2.5">
              <div className="flex flex-wrap items-baseline justify-between gap-2">
                <span className="text-[15px] font-semibold">Related logs</span>
                <span className="font-mono text-[11px] text-muted">
                  {dailyIndex(a.windowStart ?? a.createdAt)} · window ± 1 min · {a.sourceIp ? `ip ${a.sourceIp}` : `service ${a.service}`}
                </span>
              </div>
              {detail.data?.relatedLogsError ? (
                <InlineError error={new Error(`Related logs unavailable: ${detail.data.relatedLogsError}`)} />
              ) : (
                <LogTerminal logs={detail.data?.relatedLogs ?? []} empty="No log found around this window." />
              )}
            </div>

            <div className="text-[12px] text-muted">
              Email sent to <span className="font-mono text-ink">{health.data?.notifyEmail ?? 'soc@loguard.local'}</span> at {timeUtc(a.createdAt)} UTC ·{' '}
              <a href={links.mailhog()} target="_blank" rel="noreferrer">
                view in MailHog :8025
              </a>
            </div>
          </>
        )}
      </section>
    </>
  )
}
