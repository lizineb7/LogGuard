// Colour maps of the design hand-off (README "Design Tokens"). The class strings are written out in full so
// Tailwind finds them when it scans the code.
import type { AlertStatus, LogLevel, Severity } from '../lib/types'

export const SEVERITIES: Severity[] = ['CRITICAL', 'HIGH', 'MEDIUM', 'LOW']

/** Severity pill background / text. */
export const SEVERITY_CLASS: Record<Severity, string> = {
  CRITICAL: 'bg-[#fde2e2] text-[#b3202a]',
  HIGH: 'bg-[#fde6df] text-[#b8331f]',
  MEDIUM: 'bg-[#fdf0c9] text-[#8a5a00]',
  LOW: 'bg-[#e2ecfb] text-[#1f4e8c]',
}

/** Alert status: dot colour, label colour, label. */
export const STATUS_STYLE: Record<AlertStatus, { dot: string; text: string; label: string }> = {
  OPEN: { dot: 'bg-[#b3202a]', text: 'text-ink', label: 'Open' },
  ACKNOWLEDGED: { dot: 'bg-[#d99a00]', text: 'text-ink', label: 'Acknowledged' },
  RESOLVED: { dot: 'bg-[#9aa3b5]', text: 'text-muted', label: 'Resolved' },
}

/** Log level: light pill (tables) and text colour on the dark terminal (related logs). */
export const LEVEL_CLASS: Record<LogLevel, { pill: string; terminal: string }> = {
  INFO: { pill: 'bg-[#eef1f9] text-[#3a4459]', terminal: 'text-[#a9b4cc]' },
  WARN: { pill: 'bg-[#fdf0c9] text-[#8a5a00]', terminal: 'text-[#f2c14e]' },
  ERROR: { pill: 'bg-[#fde2e2] text-[#b3202a]', terminal: 'text-[#ff7b7f]' },
}

/** Chart series (README "Chart series"). */
export const CHART = {
  requests: '#1f4e8c',
  errorRate: '#b3202a',
  p95: '#4f5a70',
  loginFailed: '#d9a98f',
  loginFailedSpike: '#b3202a',
  loginFailedLegend: '#c2571a',
  grid: '#d6deee',
  marker: '#101a33',
}

/** Service health dot. */
export const HEALTH_DOT: Record<'UP' | 'DEGRADED' | 'DOWN', string> = {
  UP: 'bg-[#1f9a4a]',
  DEGRADED: 'bg-[#c2571a]',
  DOWN: 'bg-[#b3202a]',
}
