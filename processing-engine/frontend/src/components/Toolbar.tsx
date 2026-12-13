import { useQueryClient } from '@tanstack/react-query'
import { useEffect, useId, useLayoutEffect, useRef, useState, type KeyboardEvent as ReactKeyboardEvent } from 'react'
import { useHealth, useRules, useSimulateAttack } from '../hooks/queries'
import { useCurrentUser } from '../hooks/useAuth'
import { useServiceFilter } from '../hooks/useServiceFilter'
import { errorMessage } from '../lib/api'
import { SCENARIOS, type ScenarioInfo } from '../lib/simulations'
import { SERVICES, type ServiceName } from '../lib/types'
import { Button } from './Button'
import { SeverityPill } from './Pills'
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
 * Dev-only (README "Simulate attack"), ADMIN: a menu of attacks. The platform sends real requests to the simulated
 * services, the real pipeline raises the matching alert, and the live toast appears a few seconds later.
 */
function SimulateAttack() {
  const simulate = useSimulateAttack()
  const rules = useRules()
  const [open, setOpen] = useState(false)
  const [note, setNote] = useState<string | null>(null)
  const rootRef = useRef<HTMLSpanElement>(null)
  const triggerRef = useRef<HTMLButtonElement>(null)
  const itemsRef = useRef<(HTMLButtonElement | null)[]>([])
  const menuRef = useRef<HTMLDivElement>(null)
  const menuId = useId()
  // the menu hangs from the right edge of the button; when the toolbar wraps (phone) the button is on the left,
  // so the menu would leave the screen: then it hangs from the left edge instead
  const [alignLeft, setAlignLeft] = useState(false)

  useLayoutEffect(() => {
    if (!open) {
      setAlignLeft(false)
      return
    }
    const rect = menuRef.current?.getBoundingClientRect()
    if (rect && rect.left < 8) setAlignLeft(true)
  }, [open])

  useEffect(() => {
    if (!note) return
    const t = setTimeout(() => setNote(null), 8000)
    return () => clearTimeout(t)
  }, [note])

  // close on a click outside or on Escape; focus the first entry when the menu opens
  useEffect(() => {
    if (!open) return
    itemsRef.current[0]?.focus()
    const onPointer = (e: PointerEvent) => {
      if (!rootRef.current?.contains(e.target as Node)) setOpen(false)
    }
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        setOpen(false)
        triggerRef.current?.focus()
      }
    }
    document.addEventListener('pointerdown', onPointer)
    document.addEventListener('keydown', onKey)
    return () => {
      document.removeEventListener('pointerdown', onPointer)
      document.removeEventListener('keydown', onKey)
    }
  }, [open])

  const run = (scenario: ScenarioInfo) => {
    setOpen(false)
    setNote(null)
    simulate.mutate(scenario.name, {
      onSuccess: (r) => setNote(r.summary),
      onError: (e) => setNote(errorMessage(e)),
    })
  }

  // arrow keys move between the entries (menu pattern)
  const onMenuKey = (e: ReactKeyboardEvent<HTMLDivElement>) => {
    if (e.key !== 'ArrowDown' && e.key !== 'ArrowUp') return
    e.preventDefault()
    const items = itemsRef.current.filter((b): b is HTMLButtonElement => b !== null)
    const i = items.indexOf(document.activeElement as HTMLButtonElement)
    const next = e.key === 'ArrowDown' ? (i + 1) % items.length : (i - 1 + items.length) % items.length
    items[next]?.focus()
  }

  return (
    <span ref={rootRef} className="relative flex items-center gap-2">
      {note && (
        <span role="status" className="max-w-[360px] text-right text-[12px] text-muted">
          {note}
        </span>
      )}
      <button
        ref={triggerRef}
        type="button"
        disabled={simulate.isPending}
        aria-haspopup="menu"
        aria-expanded={open}
        aria-controls={open ? menuId : undefined}
        onClick={() => setOpen((v) => !v)}
        className="inline-flex items-center gap-1.5 rounded-[7px] border border-dashed border-dash bg-transparent px-2.5 py-1.5 text-[12px] whitespace-nowrap text-muted hover:border-faint hover:text-ink disabled:opacity-60"
      >
        {simulate.isPending ? 'Simulating…' : 'Simulate attack'}
        <svg width="10" height="10" viewBox="0 0 10 10" aria-hidden="true" className={`transition-transform ${open ? 'rotate-180' : ''}`}>
          <path d="M2 3.5 5 6.5 8 3.5" fill="none" stroke="currentColor" strokeWidth="1.4" strokeLinecap="round" strokeLinejoin="round" />
        </svg>
      </button>
      {open && (
        <div
          ref={menuRef}
          id={menuId}
          role="menu"
          aria-label="Choose an attack to simulate"
          onKeyDown={onMenuKey}
          className={`absolute top-[calc(100%+6px)] ${alignLeft ? 'left-0' : 'right-0'} z-30 flex w-[min(340px,calc(100vw-32px))] flex-col gap-0.5 rounded-[10px] border border-line bg-surface p-1.5 shadow-toast animate-[lgin_.15s_ease-out]`}
        >
          <div className="px-2.5 pt-1.5 pb-1 text-[11px] font-semibold tracking-[0.04em] text-faint uppercase">Simulate an attack</div>
          {SCENARIOS.map((sc, i) => {
            const rule = rules.data?.find((r) => r.type === sc.rule)
            const off = rule?.enabled === false
            return (
              <button
                key={sc.name}
                ref={(el) => {
                  itemsRef.current[i] = el
                }}
                type="button"
                role="menuitem"
                onClick={() => run(sc)}
                className="flex flex-col gap-1 rounded-[7px] px-2.5 py-2 text-left outline-none hover:bg-subtle focus-visible:bg-subtle"
              >
                <span className="flex items-center justify-between gap-2">
                  <span className="text-[13px] font-semibold text-ink">{sc.label}</span>
                  <SeverityPill severity={rule?.severity ?? sc.severity} small />
                </span>
                <span className="text-[12px] text-muted">{sc.description}</span>
                <span className="font-mono text-[11px] text-faint">
                  → {sc.rule}
                  {off && <span className="ml-1.5 font-sans font-medium text-[#b3202a]">rule disabled: no alert</span>}
                </span>
              </button>
            )
          })}
        </div>
      )}
    </span>
  )
}
