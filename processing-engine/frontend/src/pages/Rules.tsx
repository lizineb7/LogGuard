import { useEffect, useState } from 'react'
import { Button } from '../components/Button'
import { PageHeading } from '../components/PageHeading'
import { SeverityPill } from '../components/Pills'
import { InlineError, SkeletonBlock } from '../components/States'
import { Toggle } from '../components/Toggle'
import { useRules, useSaveRule } from '../hooks/queries'
import { useCurrentUser } from '../hooks/useAuth'
import { ruleInfo } from '../lib/rules'
import type { Rule } from '../lib/types'

/** Detection rules (README screen 6, Student B): ADMIN edits, ANALYST reads (inputs read-only, toggle disabled). */
export function RulesPage() {
  const me = useCurrentUser()
  const rules = useRules()
  const canEdit = me.role === 'ADMIN'

  return (
    <>
      <PageHeading title="Detection rules" subtitle="Thresholds are evaluated on event timestamps inside sliding windows." />
      {!canEdit && <div className="rounded-[8px] bg-warn-bg px-3.5 py-2.5 text-[13px] text-warn-fg">Read-only. Editing rules requires the ADMIN role.</div>}
      {rules.error && <InlineError error={rules.error} />}
      <div className="grid grid-cols-[repeat(auto-fit,minmax(min(360px,100%),1fr))] gap-4">
        {rules.isPending && [0, 1, 2, 3].map((i) => <SkeletonBlock key={i} className="h-[196px] rounded-[10px]" />)}
        {rules.data?.map((r) => <RuleCard key={r.id} rule={r} canEdit={canEdit} />)}
      </div>
    </>
  )
}

interface Draft {
  threshold: string
  windowSeconds: string
  cooldownSeconds: string
  enabled: boolean
}

const toDraft = (r: Rule): Draft => ({
  threshold: String(r.threshold),
  windowSeconds: String(r.windowSeconds),
  cooldownSeconds: String(r.cooldownSeconds),
  enabled: r.enabled,
})

function RuleCard({ rule, canEdit }: { rule: Rule; canEdit: boolean }) {
  const info = ruleInfo(rule.type)
  const [draft, setDraft] = useState<Draft>(() => toDraft(rule))
  const [saved, setSaved] = useState(false)
  const [invalid, setInvalid] = useState<string | null>(null)
  const save = useSaveRule()

  // the server copy changed (saved here or refreshed): start again from it
  useEffect(() => setDraft(toDraft(rule)), [rule])
  useEffect(() => {
    if (!saved) return
    const t = setTimeout(() => setSaved(false), 2500)
    return () => clearTimeout(t)
  }, [saved])

  const dirty = JSON.stringify(draft) !== JSON.stringify(toDraft(rule))
  const set = (field: keyof Draft, value: string | boolean) => {
    setSaved(false)
    setInvalid(null)
    setDraft((d) => ({ ...d, [field]: value }))
  }

  const submit = () => {
    const values = [draft.threshold, draft.windowSeconds, draft.cooldownSeconds].map((v) => (/^\d+$/.test(v.trim()) ? Number(v) : NaN))
    if (values.some(Number.isNaN)) {
      setInvalid('Threshold, window and cooldown must be whole numbers.')
      return
    }
    save.mutate(
      { id: rule.id, threshold: values[0], windowSeconds: values[1], cooldownSeconds: values[2], enabled: draft.enabled },
      { onSuccess: () => setSaved(true) },
    )
  }

  const field = (label: string, key: 'threshold' | 'windowSeconds' | 'cooldownSeconds') => (
    <label className="flex flex-col gap-1.5 text-[12px] text-muted">
      {label}
      <input
        value={draft[key]}
        onChange={(e) => set(key, e.target.value)}
        readOnly={!canEdit}
        inputMode="numeric"
        className="min-w-0 rounded-[6px] border border-edge bg-field px-2.5 py-2 font-mono text-[14px] text-ink outline-none read-only:cursor-default focus:border-edge-hover"
      />
    </label>
  )

  return (
    <section className={`flex flex-col gap-4 rounded-[10px] border border-line bg-surface px-5 py-[18px] transition-opacity ${draft.enabled ? '' : 'opacity-60'}`}>
      <div className="flex items-start justify-between gap-3">
        <div className="flex flex-col gap-1.5">
          <div className="flex flex-wrap items-center gap-2.5">
            <span className="font-mono text-[14px] font-medium">{rule.type}</span>
            <SeverityPill severity={rule.severity} small />
          </div>
          <div className="text-[13px] text-pretty text-muted">{info.description || rule.description}</div>
        </div>
        <Toggle checked={draft.enabled} onChange={(v) => set('enabled', v)} disabled={!canEdit} label={`${rule.type} enabled`} />
      </div>
      <div className="grid grid-cols-3 gap-2.5">
        {field(info.thresholdLabel, 'threshold')}
        {field('Window (s)', 'windowSeconds')}
        {field('Cooldown (s)', 'cooldownSeconds')}
      </div>
      {(invalid || save.error) && <InlineError error={invalid ? new Error(invalid) : save.error} />}
      <div className="flex items-center justify-between gap-2 border-t border-row pt-3 text-[12px] text-muted">
        <span>
          key = <span className="font-mono text-ink">{info.key}</span> · {rule.alertsToday} alert{rule.alertsToday === 1 ? '' : 's'} today
        </span>
        {canEdit && (
          <span className="flex items-center gap-2.5">
            {saved && <span className="font-medium text-ok">Saved</span>}
            {dirty && !saved && <span className="text-faint">Unsaved changes</span>}
            <Button size="sm" onClick={submit} disabled={save.isPending}>
              {save.isPending ? 'Saving…' : 'Save'}
            </Button>
          </span>
        )}
      </div>
    </section>
  )
}
