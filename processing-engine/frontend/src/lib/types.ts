// Shapes of the JSON returned by the platform's REST API (processing-engine, package api).

export type Role = 'ADMIN' | 'ANALYST'
export type Severity = 'LOW' | 'MEDIUM' | 'HIGH' | 'CRITICAL'
export type AlertStatus = 'OPEN' | 'ACKNOWLEDGED' | 'RESOLVED'
export type RuleType = 'BRUTE_FORCE' | 'ERROR_BURST' | 'LATENCY_SPIKE' | 'SUSPICIOUS_LOGIN'
export type LogLevel = 'INFO' | 'WARN' | 'ERROR'
export type HealthState = 'UP' | 'DEGRADED' | 'DOWN'

/** GET /api/auth/me, POST /api/auth/login */
export interface Me {
  username: string
  role: Role
}

/** AlertView */
export interface Alert {
  id: number
  rule: RuleType
  ruleName: string
  severity: Severity
  status: AlertStatus
  title: string
  details: string | null
  sourceIp: string | null
  username: string | null
  service: string | null
  eventCount: number
  windowStart: string | null
  windowEnd: string | null
  createdAt: string
  lastSeen: string | null
  acknowledgedBy: string | null
  acknowledgedAt: string | null
  resolvedAt: string | null
}

/** GET /api/alerts */
export interface AlertPage {
  items: Alert[]
  page: number
  size: number
  total: number
}

/** GET /api/alerts/counts */
export type AlertCounts = Record<AlertStatus | 'ALL', number>

/** One log document of Elasticsearch (the LogEvent contract, guide 6). */
export interface LogEntry {
  ts: string
  service?: string
  level?: string
  event?: string
  ip?: string
  user?: string
  method?: string
  path?: string
  status?: number
  latencyMs?: number
  reason?: string
  message?: string
  raw?: string
  extra?: Record<string, unknown>
  [field: string]: unknown
}

/** GET /api/alerts/{id} */
export interface AlertDetail {
  alert: Alert
  relatedLogs: LogEntry[]
  relatedLogsError: string | null
}

/** GET /api/logs/search */
export interface LogSearchResult {
  total: number
  hits: LogEntry[]
}

/** GET /api/stats/summary */
export interface Summary {
  openAlerts: Record<Severity, number>
  openAlertsTotal: number
  alertsLast24h: number
  logsLast24h: number | null
  requestsLast24h: number | null
  errorsLast24h: number | null
  errorRatePercent: number | null
  elasticsearch: 'up' | 'down'
  generatedAt: string
}

/** One bucket of GET /api/stats/timeseries */
export interface TimePoint {
  t: string
  requests: number
  errors: number
  errorRatePercent: number
  p95LatencyMs: number | null
  loginFailed: number
}

export interface Timeseries {
  from: string
  to: string
  intervalSeconds: number
  points: TimePoint[]
  incidents: { ts: string; service?: string }[]
  topAttacker: { ip: string; count: number } | null
}

/** GET /api/system/health */
export interface ServiceHealth {
  name: string
  transport: string
  status: HealthState
  probeMs: number | null
  avgLatencyMs: number | null
  logsLast5m: number
  lastLog: string | null
}

export interface Health {
  status: HealthState
  services: ServiceHealth[]
  servicesUp: number
  servicesTotal: number
  database: 'up' | 'down'
  elasticsearch: 'up' | 'down'
  indexBuffer: { buffered?: number; indexed?: number; dropped?: number; [k: string]: unknown }
  latencyThresholdMs: number
  notifyEmail: string
  devTools: boolean
  generatedAt: string
}

/** GET /api/rules */
export interface Rule {
  id: number
  type: RuleType
  name: string
  description: string
  threshold: number
  windowSeconds: number
  cooldownSeconds: number
  severity: Severity
  enabled: boolean
  alertsToday: number
}

/** GET /api/users */
export interface User {
  username: string
  role: Role
  enabled: boolean
  createdAt: string
}

/** WebSocket /ws/alerts message */
export interface LiveAlertMessage {
  type: 'ALERT_CREATED'
  alert: Pick<Alert, 'id' | 'rule' | 'severity' | 'status' | 'title' | 'details' | 'sourceIp' | 'username' | 'service' | 'eventCount' | 'windowStart' | 'windowEnd' | 'createdAt'>
}

export const SERVICES = ['auth-service', 'web-service', 'api-service'] as const
export type ServiceName = (typeof SERVICES)[number]

/** GET /api/blocked-ips: an IP that auth-service refuses with HTTP 403. */
export interface BlockedIp {
  ip: string
  reason: string | null
  /** the alert it was blocked from, if any */
  alertId: number | null
  blockedBy: string
  blockedAt: string
}

/** POST /api/blocked-ips. enforced = auth-service already applies it (else it is retried every 20 s). */
export interface BlockResult {
  entry: BlockedIp
  enforced: boolean
  message: string
}

/** DELETE /api/blocked-ips/{ip} */
export interface UnblockResult {
  ip: string
  enforced: boolean
  message: string
}
