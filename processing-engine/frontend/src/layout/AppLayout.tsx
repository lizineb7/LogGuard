import { Navigate, Outlet, useLocation } from 'react-router'
import { AlertToast } from '../components/AlertToast'
import { AppHeader } from '../components/AppHeader'
import { Toolbar } from '../components/Toolbar'
import { useCurrentUser, useMe } from '../hooks/useAuth'
import { LiveAlertsProvider } from '../hooks/useLiveAlerts'

/** Shell of every screen after login: header, toolbar, page content (max 1280 px), live toast. */
export function AppLayout() {
  return (
    <LiveAlertsProvider>
      <div className="min-h-screen bg-app text-[14px] text-ink">
        <AppHeader />
        <main className="mx-auto flex max-w-[1280px] flex-col gap-5 px-6 pt-4 pb-14">
          <Toolbar />
          <Outlet />
        </main>
      </div>
      <AlertToast />
    </LiveAlertsProvider>
  )
}

/** Not logged in: go to /login and come back here afterwards. */
export function RequireAuth() {
  const me = useMe()
  const location = useLocation()
  if (me.isPending) {
    return <Splash />
  }
  if (!me.data) {
    const next = location.pathname + location.search
    return <Navigate to={`/login${next !== '/' ? `?next=${encodeURIComponent(next)}` : ''}`} replace />
  }
  return <Outlet />
}

/** Users screen: ADMIN only. Hidden in the menu for ANALYST, and redirected here if typed in (README "Users"). */
export function RequireAdmin() {
  const me = useCurrentUser()
  return me.role === 'ADMIN' ? <Outlet /> : <Navigate to="/" replace />
}

export function Splash() {
  return (
    <div className="grid min-h-screen place-items-center bg-app">
      <div className="h-[30px] w-[30px] animate-lgpulse rounded-[7px] bg-brand" aria-label="Loading" />
    </div>
  )
}
