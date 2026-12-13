import { useQueryClient } from '@tanstack/react-query'
import { useEffect, useState } from 'react'
import { useHealth, useSimulateAttack } from '../hooks/queries'
import { useCurrentUser } from '../hooks/useAuth'
import { useServiceFilter } from '../hooks/useServiceFilter'
import { errorMessage } from '../lib/api'
import { SERVICES, type ServiceName } from '../lib/types'
import { Button } from './Button'
import { SegmentedControl } from './SegmentedControl'

type ServiceOption = 'ALL' | ServiceName

/** Second row: the global service filter on the left; Simulate attack, time window and Refresh on the right. */
export function Toolbar() {
  const { service, setService } = useServiceFilter()
  const qc = useQueryClient()
  const me = useCurrentUser()
  const health = useHealth()
  const showSimulate = me.role === 'ADMIN' && health.data?.devTools === true

  return (
    <div className="flex flex-wrap items-center justify-between gap-3">
      <SegmentedControl<ServiceOption>
        label="Service filter"
        variant="service"
        value={service ?? 'ALL'}
        onChange={(v) => setService(v === 'ALL' ? null : v)}
        options={[{ value: 'ALL', label: 'All services' }, ...SERVICES.map((s) => ({ value: s, label: s }))]}
      />
      <div className="flex flex-wrap items-center gap-3">
        {showSimulate && <SimulateAttack />}
        <span className="text-[12px] text-muted">Window: Last 24h · UTC</span>
        <Button variant="secondary" size="bar" onClick={() => qc.invalidateQueries()}>
          ↻ Refresh
        </Button>
      </div>
    </div>
  )
}

/**
 * Dev-only (README "Simulate attack"): asks the platform to send 12 wrong passwords to auth-service from one IP.
 * The real pipeline then raises a BRUTE_FORCE alert, and the live toast appears a few seconds later.
 */
function SimulateAttack() {
  const simulate = useSimulateAttack()
  const [note, setNote] = useState<string | null>(null)

  useEffect(() => {
    if (!note) return
    const t = setTimeout(() => setNote(null), 6000)
    return () => clearTimeout(t)
  }, [note])

  return (
    <span className="flex items-center gap-2">
      {note && <span className="text-[12px] text-muted">{note}</span>}
      <button
        type="button"
        disabled={simulate.isPending}
        onClick={() =>
          simulate.mutate(undefined, {
            onSuccess: (r) => setNote(`${r.attempts} failed logins sent from ${r.ip}`),
            onError: (e) => setNote(errorMessage(e)),
          })
        }
        className="rounded-[7px] border border-dashed border-dash bg-transparent px-2.5 py-1.5 text-[12px] text-muted hover:border-faint hover:text-ink disabled:opacity-60"
      >
        {simulate.isPending ? 'Simulating…' : 'Simulate attack'}
      </button>
    </span>
  )
}
