import { NavLink, useNavigate } from 'react-router'
import { useAlertCounts } from '../hooks/queries'
import { useCurrentUser, useLogout } from '../hooks/useAuth'
import { useLiveAlerts } from '../hooks/useLiveAlerts'
import { useServiceFilter } from '../hooks/useServiceFilter'
import { initials } from '../lib/format'
import { Logo } from './Logo'
import { Avatar } from './Pills'

interface NavItem {
  to: string
  label: string
  end?: boolean
  badge?: boolean
  adminOnly?: boolean
}

const NAV: NavItem[] = [
  { to: '/', label: 'Overview', end: true },
  { to: '/alerts', label: 'Alerts', badge: true },
  { to: '/logs', label: 'Log Search' },
  { to: '/rules', label: 'Rules' },
  { to: '/blocked-ips', label: 'Blocked IPs' },
  { to: '/users', label: 'Users', adminOnly: true },
]

/** Sticky white header: logo, navigation, WebSocket status and the user block (README "Layout"). */
export function AppHeader() {
  const me = useCurrentUser()
  const { search } = useServiceFilter()
  const counts = useAlertCounts(null) // the badge counts every open alert, whatever the service filter
  const open = counts.data?.OPEN ?? 0
  const logout = useLogout()
  const navigate = useNavigate()

  return (
    <header className="sticky top-0 z-[5] border-b border-line bg-surface">
      <div className="mx-auto flex max-w-[1280px] flex-wrap items-center gap-[18px] px-6 py-2.5">
        <Logo />
        <nav className="flex flex-wrap gap-1" aria-label="Main">
          {NAV.filter((n) => !n.adminOnly || me.role === 'ADMIN').map((n) => (
            <NavLink
              key={n.to}
              to={{ pathname: n.to, search }}
              end={n.end}
              className={({ isActive }) =>
                `flex items-center gap-2 rounded-[7px] px-3.5 py-2 text-[14px] font-medium ${
                  isActive ? 'bg-nav text-navy hover:text-navy' : 'text-ink-2 hover:text-ink'
                }`
              }
            >
              <span>{n.label}</span>
              {n.badge && open > 0 && (
                <span className="grid h-5 min-w-5 place-items-center rounded-[10px] bg-brand px-1.5 text-[11px] font-semibold text-white">
                  {open}
                </span>
              )}
            </NavLink>
          ))}
        </nav>
        <div className="ml-auto flex items-center gap-4">
          <LivePill />
          <div className="flex items-center gap-2.5 border-l border-line pl-4">
            <Avatar text={initials(me.username)} />
            <div className="flex flex-col leading-[1.2]">
              <span className="text-[13px] font-semibold">{me.username}</span>
              <span className="text-[10px] tracking-[0.04em] text-muted">{me.role}</span>
            </div>
            <button
              type="button"
              onClick={() => logout.mutate(undefined, { onSettled: () => navigate('/login', { replace: true }) })}
              className="border-0 bg-transparent p-1 text-[12px] text-faint hover:text-brand"
            >
              Log out
            </button>
          </div>
        </div>
      </div>
    </header>
  )
}

/** "WS Live" (green, pulsing dot) or "Reconnecting" (grey) while the WebSocket is down. */
function LivePill() {
  const { status } = useLiveAlerts()
  if (status === 'live') {
    return (
      <div className="flex items-center gap-1.5 rounded-[12px] bg-ok-bg px-2.5 py-1 text-[12px] font-semibold text-ok" title="Live alerts connected (/ws/alerts)">
        <span className="h-[7px] w-[7px] animate-lgpulse rounded-full bg-ok-dot" />
        WS Live
      </div>
    )
  }
  return (
    <div className="flex items-center gap-1.5 rounded-[12px] bg-app px-2.5 py-1 text-[12px] font-semibold text-muted" title="Live alerts disconnected; counters refresh every 10 s">
      <span className="h-[7px] w-[7px] animate-lgpulse rounded-full bg-[#9aa3b5]" />
      {status === 'connecting' ? 'Connecting' : 'Reconnecting'}
    </div>
  )
}
