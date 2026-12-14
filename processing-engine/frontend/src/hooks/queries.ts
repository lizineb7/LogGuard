// Every call of the REST API used by the screens, as TanStack Query hooks: caching, loading/error states,
// background refresh. "Refresh" in the toolbar and the live WebSocket simply invalidate these queries.
import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api, downloadFile, qs } from '../lib/api'
import type {
  BlockedIp,
  BlockResult,
  UnblockResult,
  Alert,
  AlertCounts,
  AlertDetail,
  AlertPage,
  AlertStatus,
  Health,
  LogSearchResult,
  Me,
  Role,
  Rule,
  Severity,
  Summary,
  Timeseries,
  User,
} from '../lib/types'
import { ME_KEY } from './useAuth'
import { useLiveStatus } from './useLiveAlerts'
import type { ScenarioName, SimulationResult } from '../lib/simulations'

/** Refresh period of the counters: slow when the WebSocket pushes changes, faster when it is down (guide 13.2). */
function usePollInterval(liveMs: number, fallbackMs = 10_000) {
  return useLiveStatus() === 'live' ? liveMs : fallbackMs
}

export function useSummary(service: string | null) {
  const interval = usePollInterval(30_000)
  return useQuery({
    queryKey: ['summary', service],
    queryFn: () => api.get<Summary>(`/api/stats/summary${qs({ service })}`),
    refetchInterval: interval,
  })
}

export function useTimeseries(service: string | null) {
  return useQuery({
    queryKey: ['timeseries', service],
    queryFn: () => api.get<Timeseries>(`/api/stats/timeseries${qs({ service, minutes: 60 })}`),
    refetchInterval: 30_000,
    placeholderData: keepPreviousData,
  })
}

export function useHealth() {
  return useQuery({
    queryKey: ['health'],
    queryFn: () => api.get<Health>('/api/system/health'),
    refetchInterval: 15_000,
    staleTime: 10_000,
  })
}

export function useAlertCounts(service: string | null) {
  const interval = usePollInterval(30_000)
  return useQuery({
    queryKey: ['alertCounts', service],
    queryFn: () => api.get<AlertCounts>(`/api/alerts/counts${qs({ service })}`),
    refetchInterval: interval,
  })
}

export interface AlertQuery {
  status: AlertStatus | null
  severity: Severity | null
  service: string | null
  page: number
  size: number
}

export function useAlerts(q: AlertQuery) {
  const interval = usePollInterval(30_000)
  return useQuery({
    queryKey: ['alerts', q],
    queryFn: () => api.get<AlertPage>(`/api/alerts${qs({ ...q })}`),
    refetchInterval: interval,
    placeholderData: keepPreviousData,
  })
}

export function useAlertDetail(id: number) {
  return useQuery({
    queryKey: ['alert', id],
    queryFn: () => api.get<AlertDetail>(`/api/alerts/${id}`),
    enabled: Number.isFinite(id) && id > 0,
    retry: (count, e) => !(e instanceof Error && 'status' in e && (e as { status: number }).status === 404) && count < 2,
  })
}

export function useLogSearch(params: { text: string; level: string | null; service: string | null }) {
  return useQuery({
    queryKey: ['logs', params],
    queryFn: () =>
      api.get<LogSearchResult>(
        `/api/logs/search${qs({ text: params.text.trim(), level: params.level, service: params.service, from: 'now-24h', size: 100 })}`,
      ),
    placeholderData: keepPreviousData,
  })
}

export function useRules() {
  return useQuery({ queryKey: ['rules'], queryFn: () => api.get<Rule[]>('/api/rules') })
}

export function useUsers() {
  return useQuery({ queryKey: ['users'], queryFn: () => api.get<User[]>('/api/users') })
}

// ------------------------------------------------------------------ mutations

/**
 * Acknowledge / resolve, with an optimistic update (README "Interactions"): the screen changes at once and is
 * put back if the server refuses.
 */
export function useAlertStatus() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: ({ id, status }: { id: number; status: AlertStatus }) => api.patch<Alert>(`/api/alerts/${id}`, { status }),
    onMutate: async ({ id, status }) => {
      await qc.cancelQueries({ queryKey: ['alerts'] })
      await qc.cancelQueries({ queryKey: ['alert', id] })
      const me = qc.getQueryData<Me | null>(ME_KEY)
      const patch = (a: Alert): Alert =>
        a.id === id ? { ...a, status, acknowledgedBy: a.acknowledgedBy ?? me?.username ?? null } : a
      const lists = qc.getQueriesData<AlertPage>({ queryKey: ['alerts'] })
      qc.setQueriesData<AlertPage>({ queryKey: ['alerts'] }, (old) => (old ? { ...old, items: old.items.map(patch) } : old))
      const detail = qc.getQueryData<AlertDetail>(['alert', id])
      if (detail) qc.setQueryData<AlertDetail>(['alert', id], { ...detail, alert: patch(detail.alert) })
      return { lists, detail }
    },
    onError: (_e, { id }, ctx) => {
      ctx?.lists.forEach(([key, data]) => qc.setQueryData(key, data))
      if (ctx?.detail) qc.setQueryData(['alert', id], ctx.detail)
    },
    onSettled: (_d, _e, { id }) => {
      qc.invalidateQueries({ queryKey: ['alerts'] })
      qc.invalidateQueries({ queryKey: ['alertCounts'] })
      qc.invalidateQueries({ queryKey: ['summary'] })
      qc.invalidateQueries({ queryKey: ['alert', id] })
    },
  })
}

export function useSaveRule() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (r: Pick<Rule, 'id' | 'threshold' | 'windowSeconds' | 'cooldownSeconds' | 'enabled'>) =>
      api.put<Rule>(`/api/rules/${r.id}`, {
        threshold: r.threshold,
        windowSeconds: r.windowSeconds,
        cooldownSeconds: r.cooldownSeconds,
        enabled: r.enabled,
      }),
    onSuccess: (saved) => {
      qc.setQueryData<Rule[]>(['rules'], (old) => old?.map((r) => (r.id === saved.id ? saved : r)))
    },
  })
}

export function useCreateUser() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (u: { username: string; password: string; role: Role }) => api.post<User>('/api/users', u),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['users'] }),
  })
}

export function useUpdateUser() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: ({ username, ...changes }: { username: string; enabled?: boolean; role?: Role }) =>
      api.put<User>(`/api/users/${encodeURIComponent(username)}`, changes),
    onSuccess: (saved) => {
      qc.setQueryData<User[]>(['users'], (old) => old?.map((u) => (u.username === saved.username ? saved : u)))
    },
  })
}

export function useSimulateAttack() {
  return useMutation({
    mutationFn: (scenario: ScenarioName) =>
      api.post<SimulationResult>(`/api/system/simulate-attack${qs({ scenario })}`),
  })
}

/**
 * The PDF summary report of the last 24 hours (Student B, GET /api/reports/summary.pdf), saved by the browser.
 * A mutation: it runs only on a click, and a 401 goes through the global handler like any other call.
 */
export function useDownloadReport() {
  return useMutation({
    mutationFn: () => downloadFile('/api/reports/summary.pdf', 'loguard-report.pdf'),
  })
}

// ------------------------------------------------------------------ IP block list

export function useBlockedIps() {
  return useQuery({ queryKey: ['blockedIps'], queryFn: () => api.get<BlockedIp[]>('/api/blocked-ips'), staleTime: 10_000 })
}

/** The blocked IPs as a set, for "is this source blocked?" (empty while loading or on error). */
export function useBlockedSet(): Set<string> {
  const blocked = useBlockedIps()
  return new Set(blocked.data?.map((b) => b.ip) ?? [])
}

export function useBlockIp() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (b: { ip: string; reason?: string; alertId?: number }) => api.post<BlockResult>('/api/blocked-ips', b),
    onSettled: () => qc.invalidateQueries({ queryKey: ['blockedIps'] }), // also after a 409 (already blocked)
  })
}

export function useUnblockIp() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (ip: string) => api.del<UnblockResult>(`/api/blocked-ips/${encodeURIComponent(ip)}`),
    onSettled: () => qc.invalidateQueries({ queryKey: ['blockedIps'] }),
  })
}
