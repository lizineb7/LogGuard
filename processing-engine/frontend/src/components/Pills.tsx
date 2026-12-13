import type { AlertStatus, LogLevel, Role, Severity } from '../lib/types'
import { LEVEL_CLASS, SEVERITY_CLASS, STATUS_STYLE } from '../theme/tokens'

/** CRITICAL / HIGH / MEDIUM / LOW pill (11/700; 10/700 on rule cards). */
export function SeverityPill({ severity, small = false }: { severity: Severity; small?: boolean }) {
  const size = small ? 'px-2 py-0.5 text-[10px]' : 'px-[9px] py-[3px] text-[11px]'
  return (
    <span className={`inline-block justify-self-start rounded-[10px] font-bold whitespace-nowrap ${size} ${SEVERITY_CLASS[severity]}`}>
      {severity}
    </span>
  )
}

/** Coloured 7×7 dot + label (Open / Acknowledged / Resolved). */
export function StatusDot({ status, className = '' }: { status: AlertStatus; className?: string }) {
  const s = STATUS_STYLE[status]
  return (
    <span className={`flex items-center gap-[7px] text-[12px] font-semibold whitespace-nowrap ${s.text} ${className}`}>
      <span className={`h-[7px] w-[7px] flex-none rounded-full ${s.dot}`} />
      {s.label}
    </span>
  )
}

/** INFO / WARN / ERROR pill of the log tables. */
export function LevelPill({ level }: { level?: string }) {
  const key = (level ?? 'INFO').toUpperCase() as LogLevel
  const cls = LEVEL_CLASS[key]?.pill ?? LEVEL_CLASS.INFO.pill
  return <span className={`justify-self-start rounded-[4px] px-1.5 py-px text-[11px] font-medium ${cls}`}>{level ?? '—'}</span>
}

export function RolePill({ role }: { role: Role }) {
  return <span className="justify-self-start rounded-[10px] bg-nav px-[9px] py-0.5 text-[11px] font-bold text-navy">{role}</span>
}

/** Round avatar with initials. */
export function Avatar({ text, size = 32 }: { text: string; size?: 28 | 32 }) {
  const cls = size === 32 ? 'h-8 w-8 text-[12px]' : 'h-7 w-7 text-[11px]'
  return <span className={`grid flex-none place-items-center rounded-full bg-nav font-semibold text-navy ${cls}`}>{text}</span>
}
