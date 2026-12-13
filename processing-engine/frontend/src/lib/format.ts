// Formatting helpers. All times are shown in UTC, like the rest of the platform.
import type { LogEntry } from './types'

const pad = (n: number, w = 2) => String(n).padStart(w, '0')

function toDate(iso: string | null | undefined): Date | null {
  if (!iso) return null
  const d = new Date(iso)
  return Number.isNaN(d.getTime()) ? null : d
}

/** 16:11:42 */
export function timeUtc(iso: string | null | undefined): string {
  const d = toDate(iso)
  return d ? `${pad(d.getUTCHours())}:${pad(d.getUTCMinutes())}:${pad(d.getUTCSeconds())}` : '—'
}

/** 16:11:42.212 */
export function timeMsUtc(iso: string | null | undefined): string {
  const d = toDate(iso)
  return d ? `${timeUtc(iso)}.${pad(d.getUTCMilliseconds(), 3)}` : '—'
}

/** 16:11 */
export function hourMinuteUtc(iso: string | null | undefined): string {
  const d = toDate(iso)
  return d ? `${pad(d.getUTCHours())}:${pad(d.getUTCMinutes())}` : '—'
}

/** 2026-12-12 */
export function dateUtc(iso: string | null | undefined): string {
  const d = toDate(iso)
  return d ? `${d.getUTCFullYear()}-${pad(d.getUTCMonth() + 1)}-${pad(d.getUTCDate())}` : '—'
}

/** logs-2026.12.12 : the daily Elasticsearch index of a time */
export function dailyIndex(iso: string | null | undefined): string {
  const d = toDate(iso)
  return d ? `logs-${d.getUTCFullYear()}.${pad(d.getUTCMonth() + 1)}.${pad(d.getUTCDate())}` : 'logs-*'
}

/** 142,840 */
export function num(n: number | null | undefined): string {
  return n === null || n === undefined ? '—' : n.toLocaleString('en-US')
}

/** "AD" for admin, "J." for j.morel (as in the design) */
export function initials(name: string): string {
  return name.slice(0, 2).toUpperCase()
}

const MAIN_FIELDS = new Set(['ts', 'level', 'service', 'event', 'raw', 'message'])
const FIELD_ORDER = ['user', 'method', 'path', 'status', 'ip', 'latencyMs', 'reason']

/** The "fields" column: user=admin ip=198.51.100.42 latencyMs=41 reason=bad_password orderId=1784 */
export function logFields(entry: LogEntry): string {
  const parts: string[] = []
  const seen = new Set<string>()
  const add = (key: string, value: unknown) => {
    if (value === null || value === undefined || value === '' || seen.has(key)) return
    seen.add(key)
    parts.push(`${key}=${typeof value === 'object' ? JSON.stringify(value) : String(value)}`)
  }
  for (const key of FIELD_ORDER) add(key, entry[key])
  for (const [key, value] of Object.entries(entry)) {
    if (MAIN_FIELDS.has(key) || key === 'extra') continue
    add(key, value)
  }
  if (entry.extra && typeof entry.extra === 'object') {
    for (const [key, value] of Object.entries(entry.extra)) add(key, value)
  }
  return parts.join(' ')
}

/** Links to the other tools of the stack, on the same host as the console. */
export const links = {
  grafana: (uid: string) => `${location.protocol}//${location.hostname}:3000/d/${uid}`,
  mailhog: () => `${location.protocol}//${location.hostname}:8025`,
}
