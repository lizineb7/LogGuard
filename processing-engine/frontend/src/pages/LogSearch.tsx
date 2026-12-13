import { useState } from 'react'
import { Card } from '../components/Card'
import { PageHeading } from '../components/PageHeading'
import { LevelPill } from '../components/Pills'
import { SegmentedControl } from '../components/SegmentedControl'
import { EmptyRow, InlineError, SkeletonRows } from '../components/States'
import { useLogSearch } from '../hooks/queries'
import { useDebounced } from '../hooks/useDebounced'
import { useServiceFilter } from '../hooks/useServiceFilter'
import { logFields, num, timeMsUtc } from '../lib/format'

type Level = 'ALL' | 'INFO' | 'WARN' | 'ERROR'
const COLS = 'grid min-w-[820px] grid-cols-[110px_64px_110px_170px_minmax(0,1fr)] gap-3.5 px-3.5'

/** Log search (README screen 5, Student A): full-text search over logs-*, level filter, service filter. */
export function LogSearchPage() {
  const { service } = useServiceFilter()
  const [text, setText] = useState('')
  const [level, setLevel] = useState<Level>('ALL')
  const debounced = useDebounced(text, 300)
  const logs = useLogSearch({ text: debounced, level: level === 'ALL' ? null : level, service })
  const hits = logs.data?.hits ?? []

  return (
    <>
      <PageHeading title="Log search" subtitle="Full-text search over Elasticsearch index logs-*." />
      <Card>
        <div className="flex flex-wrap items-center gap-2.5">
          <input
            type="search"
            value={text}
            onChange={(e) => setText(e.target.value)}
            placeholder="LOGIN_FAILED, 203.0.113.66, /api/orders…"
            aria-label="Search logs"
            className="min-w-[260px] flex-1 rounded-[7px] border border-edge bg-field px-3.5 py-2.5 font-mono text-[13px] text-ink outline-none placeholder:text-faint focus:border-edge-hover focus:ring-2 focus:ring-nav"
          />
          <SegmentedControl<Level>
            label="Log level"
            value={level}
            onChange={setLevel}
            options={[
              { value: 'ALL', label: 'All levels' },
              { value: 'INFO', label: 'INFO' },
              { value: 'WARN', label: 'WARN' },
              { value: 'ERROR', label: 'ERROR' },
            ]}
          />
        </div>
        <div className="flex flex-wrap justify-between gap-2 text-[12px] text-muted">
          <span>
            <b className="text-ink">{logs.data ? num(logs.data.total) : '…'}</b> hits · last 24h
            {logs.data && logs.data.total > hits.length && ` · newest ${hits.length} shown`}
            {logs.isFetching && !logs.isPending && ' · searching…'}
          </span>
          <span className="font-mono">GET /api/logs/search</span>
        </div>
        {logs.error && <InlineError error={logs.error} />}
        <div className="overflow-auto rounded-[8px] border border-row">
          <div className={`${COLS} bg-field py-2 text-[12px] font-semibold text-ink-2`}>
            <span>ts</span>
            <span>level</span>
            <span>service</span>
            <span>event</span>
            <span>fields</span>
          </div>
          {logs.isPending && <SkeletonRows rows={8} height="h-[33px]" />}
          {hits.map((l, i) => {
            const fields = logFields(l)
            return (
              <div key={`${l.ts}-${i}`} className={`${COLS} items-center border-t border-row py-[7px] font-mono text-[12px] whitespace-nowrap hover:bg-field`}>
                <span className="text-muted">{timeMsUtc(l.ts)}</span>
                <LevelPill level={l.level} />
                <span className="truncate text-ink-2">{l.service}</span>
                <span className="truncate font-medium">{l.event}</span>
                <span className="truncate text-muted" title={fields}>
                  {fields}
                </span>
              </div>
            )
          })}
          {logs.isSuccess && hits.length === 0 && <EmptyRow>No log matches this search.</EmptyRow>}
        </div>
      </Card>
    </>
  )
}
