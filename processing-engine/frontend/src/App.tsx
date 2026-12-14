import { Route, Routes } from 'react-router'
import { AppLayout, RequireAdmin, RequireAuth } from './layout/AppLayout'
import { AlertDetailPage } from './pages/AlertDetail'
import { AlertsPage } from './pages/Alerts'
import { BlockedIpsPage } from './pages/BlockedIps'
import { LoginPage } from './pages/Login'
import { LogSearchPage } from './pages/LogSearch'
import { NotFoundPage } from './pages/NotFound'
import { OverviewPage } from './pages/Overview'
import { RulesPage } from './pages/Rules'
import { UsersPage } from './pages/Users'

/**
 * Screens and their URLs. The server answers every one of these URLs with index.html (SpaFallbackFilter),
 * so a reload or a link from an alert email opens the right screen.
 */
export function App() {
  return (
    <Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route element={<RequireAuth />}>
        <Route element={<AppLayout />}>
          <Route index element={<OverviewPage />} />
          <Route path="alerts" element={<AlertsPage />} />
          <Route path="alerts/:id" element={<AlertDetailPage />} />
          <Route path="logs" element={<LogSearchPage />} />
          <Route path="rules" element={<RulesPage />} />
          <Route path="blocked-ips" element={<BlockedIpsPage />} />
          <Route element={<RequireAdmin />}>
            <Route path="users" element={<UsersPage />} />
          </Route>
          <Route path="*" element={<NotFoundPage />} />
        </Route>
      </Route>
    </Routes>
  )
}
