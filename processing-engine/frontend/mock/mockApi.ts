// Mock of the platform's REST API and /ws/alerts, for `npm run dev:mock` ONLY (never part of ROOT.war).
// It lets you work on the UI without Docker, with the sample data of the design hand-off.
// Logins: admin / admin123 (ADMIN), analyst / analyst123 (ANALYST).
import { createHash, randomUUID } from 'node:crypto'
import type { IncomingMessage, ServerResponse } from 'node:http'
import type { Duplex } from 'node:stream'
import type { Plugin } from 'vite'

type Json = Record<string, unknown>

const now = () => new Date()
const minutesAgo = (m: number, s = 0) => new Date(Date.now() - m * 60_000 - s * 1000).toISOString()

const USERS: Record<string, { password: string; role: 'ADMIN' | 'ANALYST'; enabled: boolean; createdAt: string }> = {
  admin: { password: 'admin123', role: 'ADMIN', enabled: true, createdAt: '2026-12-08T09:00:00Z' },
  analyst: { password: 'analyst123', role: 'ANALYST', enabled: true, createdAt: '2026-12-08T09:00:00Z' },
  'j.morel': { password: 'jmorel123', role: 'ANALYST', enabled: false, createdAt: '2026-12-10T09:00:00Z' },
}

const RULES = [
  { id: 1, type: 'BRUTE_FORCE', name: 'Brute force', description: 'Failed logins from one IP', threshold: 5, windowSeconds: 60, cooldownSeconds: 120, severity: 'HIGH', enabled: true },
  { id: 2, type: 'ERROR_BURST', name: 'Error burst', description: 'Errors per service', threshold: 10, windowSeconds: 30, cooldownSeconds: 120, severity: 'MEDIUM', enabled: true },
  { id: 3, type: 'LATENCY_SPIKE', name: 'Latency spike', description: 'Average latency per service', threshold: 1000, windowSeconds: 60, cooldownSeconds: 180, severity: 'MEDIUM', enabled: true },
  { id: 4, type: 'SUSPICIOUS_LOGIN', name: 'Suspicious login', description: 'Success after failures', threshold: 3, windowSeconds: 300, cooldownSeconds: 300, severity: 'CRITICAL', enabled: true },
]

interface MockAlert extends Json {
  id: number
  rule: string
  severity: string
  status: string
  service: string
  sourceIp: string | null
  acknowledgedBy: string | null
}

function alert(id: number, rule: string, severity: string, status: string, title: string, details: string, ip: string | null, user: string | null, service: string, count: number, firstMin: number, lastMin: number, ackBy: string | null = null): MockAlert {
  return {
    id, rule, ruleName: rule, severity, status, title, details, sourceIp: ip, username: user, service, eventCount: count,
    windowStart: minutesAgo(firstMin), windowEnd: minutesAgo(lastMin), createdAt: minutesAgo(firstMin), lastSeen: minutesAgo(lastMin),
    acknowledgedBy: ackBy, acknowledgedAt: ackBy ? minutesAgo(lastMin - 1) : null, resolvedAt: status === 'RESOLVED' ? minutesAgo(lastMin - 2) : null,
  }
}

/** The block list of the mock (GET/POST/DELETE /api/blocked-ips). */
const BLOCKED: { ip: string; reason: string | null; alertId: number | null; blockedBy: string; blockedAt: string }[] = []

const ALERTS: MockAlert[] = [
  alert(12, 'SUSPICIOUS_LOGIN', 'CRITICAL', 'OPEN', 'Suspicious login of admin from 198.51.100.42', '4 failed logins then a success', '198.51.100.42', 'admin', 'auth-service', 5, 3, 2.6),
  alert(11, 'BRUTE_FORCE', 'HIGH', 'OPEN', 'Brute force from 203.0.113.66', '30 failed logins in 60 s', '203.0.113.66', 'admin', 'auth-service', 30, 7, 6),
  alert(10, 'LATENCY_SPIKE', 'MEDIUM', 'OPEN', 'Latency spike on api-service (avg 1140 ms)', 'avg 1,140 ms', null, null, 'api-service', 18, 22, 20),
  alert(9, 'ERROR_BURST', 'MEDIUM', 'ACKNOWLEDGED', 'Error burst on api-service', '27 × 5xx', null, null, 'api-service', 27, 19, 18, 'analyst'),
  alert(8, 'BRUTE_FORCE', 'HIGH', 'RESOLVED', 'Brute force from 198.51.100.23', '41 failed logins in 60 s', '198.51.100.23', null, 'auth-service', 41, 124, 122, 'admin'),
  alert(7, 'ERROR_BURST', 'MEDIUM', 'RESOLVED', 'Error burst on web-service', '14 × 5xx', null, null, 'web-service', 14, 192, 191, 'analyst'),
]

const LOGS: Json[] = [
  ['auth-service', 'INFO', 'LOGIN_SUCCESS', { user: 'admin', ip: '198.51.100.42', latencyMs: 41 }],
  ['auth-service', 'WARN', 'LOGIN_FAILED', { user: 'admin', ip: '198.51.100.42', latencyMs: 38, reason: 'bad_password' }],
  ['api-service', 'INFO', 'ORDER_CREATED', { user: 'alice', latencyMs: 112, extra: { orderId: '1784', amount: '59.9' } }],
  ['web-service', 'INFO', 'HTTP_REQUEST', { method: 'GET', path: '/products', status: 200, ip: '10.0.1.7', latencyMs: 212 }],
  ['api-service', 'ERROR', 'INTERNAL_ERROR', { path: '/api/orders', ip: '10.0.1.12' }],
  ['web-service', 'WARN', 'ACCESS_DENIED', { path: '/account', ip: '10.0.1.3', reason: 'not_logged_in' }],
  ['auth-service', 'WARN', 'LOGIN_FAILED', { user: 'admin', ip: '198.51.100.42', latencyMs: 44, reason: 'bad_password' }],
  ['web-service', 'INFO', 'SESSION_CREATED', { user: 'bob', ip: '10.0.1.9' }],
  ['api-service', 'WARN', 'ORDER_REJECTED', { user: 'bob', reason: 'invalid_quantity' }],
  ['auth-service', 'WARN', 'LOGIN_FAILED', { user: 'admin', ip: '198.51.100.42', latencyMs: 36, reason: 'unknown_user' }],
  ['api-service', 'INFO', 'HTTP_REQUEST', { method: 'POST', path: '/api/orders', status: 201, ip: '10.0.1.5', latencyMs: 1140 }],
  ['web-service', 'WARN', 'HTTP_REQUEST', { method: 'GET', path: '/product', status: 404, ip: '10.0.1.15', latencyMs: 22 }],
  ['auth-service', 'WARN', 'LOGIN_FAILED', { user: 'admin', ip: '203.0.113.66', latencyMs: 40, reason: 'bad_password' }],
  ['auth-service', 'WARN', 'LOGIN_FAILED', { user: 'admin', ip: '203.0.113.66', latencyMs: 39, reason: 'bad_password' }],
  ['api-service', 'INFO', 'HTTP_REQUEST', { method: 'POST', path: '/api/orders', status: 201, ip: '10.0.1.2', latencyMs: 1488 }],
  ['api-service', 'ERROR', 'HTTP_REQUEST', { method: 'POST', path: '/api/orders', status: 500, ip: '10.0.1.12', latencyMs: 97 }],
].map(([service, level, event, fields], i) => ({ ts: new Date(Date.now() - 120_000 - i * 400).toISOString(), service, level, event, ...(fields as Json) }))

const sessions = new Map<string, string>()
const sockets = new Set<Duplex>()

/** A one-page PDF with one line of text (the real report is built by the server with OpenPDF). */
function samplePdf(text: string): Buffer {
  const safe = text.replace(/[()\\]/g, '') // ( ) and \ are special inside a PDF string
  const stream = `BT /F1 14 Tf 60 780 Td (${safe}) Tj ET`
  const objects = [
    '<< /Type /Catalog /Pages 2 0 R >>',
    '<< /Type /Pages /Kids [3 0 R] /Count 1 >>',
    '<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >>',
    `<< /Length ${stream.length} >>\nstream\n${stream}\nendstream`,
    '<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>',
  ]
  let out = '%PDF-1.4\n'
  const offsets: number[] = []
  objects.forEach((body, i) => {
    offsets.push(out.length)
    out += `${i + 1} 0 obj\n${body}\nendobj\n`
  })
  const xref = out.length
  out += `xref\n0 ${objects.length + 1}\n0000000000 65535 f \n`
  out += offsets.map((o) => `${String(o).padStart(10, '0')} 00000 n \n`).join('')
  out += `trailer\n<< /Size ${objects.length + 1} /Root 1 0 R >>\nstartxref\n${xref}\n%%EOF\n`
  return Buffer.from(out, 'latin1')
}

function send(res: ServerResponse, status: number, body?: unknown): void {
  res.statusCode = status
  if (body === undefined) {
    res.end()
    return
  }
  res.setHeader('Content-Type', 'application/json')
  res.end(JSON.stringify(body))
}

const fail = (res: ServerResponse, status: number, error: string, message: string): void => send(res, status, { error, message })

async function readBody(req: IncomingMessage): Promise<Json> {
  let raw = ''
  for await (const chunk of req) raw += chunk
  try {
    return raw ? (JSON.parse(raw) as Json) : {}
  } catch {
    return {}
  }
}

function currentUser(req: IncomingMessage): string | null {
  const sid = /(?:^|;\s*)MOCKSESSION=([^;]+)/.exec(req.headers.cookie ?? '')?.[1]
  return sid ? (sessions.get(sid) ?? null) : null
}

function rulesView() {
  return RULES.map((r) => ({ ...r, alertsToday: ALERTS.filter((a) => a.rule === r.type).length }))
}

function timeseries(service: string | null) {
  const points = []
  const end = Math.floor(Date.now() / 60_000) * 60_000 + 60_000
  for (let i = 60; i >= 0; i--) {
    const t = end - i * 60_000
    const k = 60 - i
    const wave = Math.sin(k / 6) * 8
    const scale = service ? 0.35 : 1
    const incident = k >= 38 && k <= 43
    const requests = Math.round((120 + k * 0.8 + wave + (incident ? 60 : 0)) * scale)
    const errorRatePercent = incident ? 14 + (k % 3) * 4 : 1.5 + Math.abs(Math.sin(k)) * 1.5
    const attack = k === 32 || k === 33
    points.push({
      t: new Date(t).toISOString(),
      requests,
      errors: Math.round((requests * errorRatePercent) / 100),
      errorRatePercent: Math.round(errorRatePercent * 100) / 100,
      p95LatencyMs: Math.round(180 + k * 6 + (incident ? 400 : 0)),
      loginFailed: service && service !== 'auth-service' ? 0 : attack ? 30 + (k % 2) * 8 : k % 7 === 0 ? 3 : k % 5 === 0 ? 1 : 0,
    })
  }
  return {
    from: points[0].t, to: points[points.length - 1].t, intervalSeconds: 60, points,
    incidents: service && service !== 'api-service' ? [] : [{ ts: points[38].t, service: 'api-service' }],
    topAttacker: service && service !== 'auth-service' ? null : { ip: '203.0.113.66', count: 68 },
  }
}

function broadcast(text: string) {
  const payload = Buffer.from(text)
  const header = payload.length < 126 ? Buffer.from([0x81, payload.length]) : Buffer.from([0x81, 126, payload.length >> 8, payload.length & 255])
  for (const s of sockets) s.write(Buffer.concat([header, payload]))
}

async function handle(req: IncomingMessage, res: ServerResponse): Promise<void> {
  const url = new URL(req.url ?? '/', 'http://localhost')
  const path = url.pathname
  const method = req.method ?? 'GET'
  const p = url.searchParams

  if (path === '/api/auth/login' && method === 'POST') {
    const body = await readBody(req)
    const user = USERS[String(body.username)]
    if (!user || !user.enabled || user.password !== body.password) return fail(res, 401, 'unauthorized', 'Wrong username or password')
    const sid = randomUUID()
    sessions.set(sid, String(body.username))
    res.setHeader('Set-Cookie', `MOCKSESSION=${sid}; Path=/; HttpOnly`)
    return send(res, 200, { username: body.username, role: user.role })
  }

  const me = currentUser(req)
  if (!me) return send(res, 401)
  const role = USERS[me]?.role

  if (path === '/api/auth/me') return send(res, 200, { username: me, role })
  if (path === '/api/auth/logout') return send(res, 204)

  if (path === '/api/alerts/counts') {
    const svc = p.get('service')
    const list = ALERTS.filter((a) => !svc || a.service === svc)
    return send(res, 200, {
      OPEN: list.filter((a) => a.status === 'OPEN').length,
      ACKNOWLEDGED: list.filter((a) => a.status === 'ACKNOWLEDGED').length,
      RESOLVED: list.filter((a) => a.status === 'RESOLVED').length,
      ALL: list.length,
    })
  }
  if (path === '/api/alerts') {
    const list = ALERTS.filter(
      (a) => (!p.get('status') || a.status === p.get('status')) && (!p.get('severity') || a.severity === p.get('severity')) && (!p.get('service') || a.service === p.get('service')),
    )
    const page = Number(p.get('page') ?? 0)
    const size = Number(p.get('size') ?? 20)
    return send(res, 200, { items: list.slice(page * size, page * size + size), page, size, total: list.length })
  }
  const alertMatch = /^\/api\/alerts\/(\d+)$/.exec(path)
  if (alertMatch) {
    const a = ALERTS.find((x) => x.id === Number(alertMatch[1]))
    if (!a) return fail(res, 404, 'not_found', `No alert with id ${alertMatch[1]}`)
    if (method === 'PATCH') {
      const body = await readBody(req)
      if (a.status === 'RESOLVED' && body.status !== 'RESOLVED') return fail(res, 400, 'bad_request', `An alert cannot go from RESOLVED to ${body.status}`)
      a.status = String(body.status)
      a.acknowledgedBy = a.acknowledgedBy ?? me
      return send(res, 200, a)
    }
    const related = LOGS.filter((l) => (a.sourceIp ? l.ip === a.sourceIp : l.service === a.service))
    return send(res, 200, { alert: a, relatedLogs: related, relatedLogsError: null })
  }

  if (path === '/api/stats/summary') {
    const svc = p.get('service')
    const open = ALERTS.filter((a) => a.status === 'OPEN' && (!svc || a.service === svc))
    const count = (s: string) => open.filter((a) => a.severity === s).length
    const volume: Record<string, number> = { '': 142840, 'auth-service': 51204, 'web-service': 58977, 'api-service': 32659 }
    const rate: Record<string, number> = { '': 3.1, 'auth-service': 1.2, 'web-service': 2.4, 'api-service': 6.8 }
    return send(res, 200, {
      openAlerts: { LOW: count('LOW'), MEDIUM: count('MEDIUM'), HIGH: count('HIGH'), CRITICAL: count('CRITICAL') },
      openAlertsTotal: open.length, alertsLast24h: ALERTS.length,
      logsLast24h: volume[svc ?? ''], requestsLast24h: 60000, errorsLast24h: 1860, errorRatePercent: rate[svc ?? ''],
      elasticsearch: 'up', generatedAt: now().toISOString(),
    })
  }
  if (path === '/api/stats/timeseries') return send(res, 200, timeseries(p.get('service')))

  if (path === '/api/system/health') {
    return send(res, 200, {
      status: 'DEGRADED',
      services: [
        { name: 'auth-service', transport: 'UDP', status: 'UP', probeMs: 3, avgLatencyMs: 48, logsLast5m: 310, lastLog: now().toISOString() },
        { name: 'web-service', transport: 'UDP', status: 'UP', probeMs: 4, avgLatencyMs: 62, logsLast5m: 280, lastLog: now().toISOString() },
        { name: 'api-service', transport: 'HTTP', status: 'DEGRADED', probeMs: 5, avgLatencyMs: 1140, logsLast5m: 190, lastLog: now().toISOString() },
      ],
      servicesUp: 3, servicesTotal: 3, database: 'up', elasticsearch: 'up',
      indexBuffer: { buffered: 0, indexed: 142840, dropped: 0 }, latencyThresholdMs: 1000,
      notifyEmail: 'soc@loguard.local', devTools: true, generatedAt: now().toISOString(),
    })
  }
  if (path === '/api/reports/summary.pdf' && method === 'GET') {
    // ?fail=1 shows the error path of the button (like the server when Elasticsearch is down)
    if (p.get('fail')) return fail(res, 503, 'search_unavailable', 'Log search is not available right now, please try again in a moment')
    const pdf = samplePdf(`LogGuard mock report - ${new Date().toISOString().slice(0, 19)} UTC - ${ALERTS.length} alerts`)
    res.statusCode = 200
    res.setHeader('Content-Type', 'application/pdf')
    res.setHeader('Content-Disposition', `attachment; filename="loguard-report-${new Date().toISOString().slice(0, 10)}.pdf"`)
    res.end(pdf)
    return
  }

  if (path === '/api/system/simulate-attack' && method === 'POST') {
    if (role !== 'ADMIN') return fail(res, 403, 'forbidden', 'This action needs the ADMIN role')
    const scenario = (p.get('scenario') ?? 'BRUTE_FORCE').toUpperCase()
    const id = Math.max(...ALERTS.map((a) => a.id)) + 1
    const octet = 10 + Math.floor(Math.random() * 240)
    // the alert the real pipeline would raise, and the summary DevTools would answer
    const made: Record<string, [MockAlert, string, string | null, number]> = {
      BRUTE_FORCE: [
        alert(id, 'BRUTE_FORCE', 'HIGH', 'OPEN', `Brute force from 192.0.2.${octet}`, '12 failed logins in 60 s', `192.0.2.${octet}`, 'root', 'auth-service', 12, 0.1, 0),
        `12 wrong passwords for root sent from 192.0.2.${octet} (12 refused)`, `192.0.2.${octet}`, 12,
      ],
      CREDENTIAL_STUFFING: [
        alert(id, 'BRUTE_FORCE', 'HIGH', 'OPEN', `Brute force from 203.0.113.${octet}`, '12 failed logins in 60 s', `203.0.113.${octet}`, 'ftp', 'auth-service', 12, 0.1, 0),
        `12 different user names tried from 203.0.113.${octet} (12 refused)`, `203.0.113.${octet}`, 12,
      ],
      ACCOUNT_COMPROMISE: [
        alert(id, 'SUSPICIOUS_LOGIN', 'CRITICAL', 'OPEN', `Suspicious login of admin from 198.51.100.${octet}`, '4 failed logins then a success', `198.51.100.${octet}`, 'admin', 'auth-service', 5, 0.1, 0),
        `4 wrong passwords for admin from 198.51.100.${octet}, then the right password: logged in`, `198.51.100.${octet}`, 5,
      ],
      ERROR_BURST: [
        alert(id, 'ERROR_BURST', 'MEDIUM', 'OPEN', 'Error burst on api-service', '21 errors in 30 s', null, null, 'api-service', 21, 0.1, 0),
        'Error incident on api-service for 30 s: 30 orders sent, 21 failed', null, 30,
      ],
      LATENCY_SPIKE: [
        alert(id, 'LATENCY_SPIKE', 'MEDIUM', 'OPEN', 'Latency spike on api-service (avg 1420 ms)', 'avg 1,420 ms', null, null, 'api-service', 20, 0.1, 0),
        'Slowness incident on api-service for 90 s: 20 orders sent (answered in about 2 s)', null, 20,
      ],
    }
    const pick = made[scenario]
    if (!pick) return fail(res, 400, 'bad_request', `Unknown scenario '${scenario}'`)
    const [a, summary, ip, requests] = pick
    // like the server: an OPEN alert of the same rule for api-service absorbs the attack (de-duplication)
    const absorbing = a.service === 'api-service' ? ALERTS.find((x) => x.rule === a.rule && x.service === 'api-service' && x.status === 'OPEN') : undefined
    if (absorbing) {
      absorbing.eventCount = Number(absorbing.eventCount) + Number(a.eventCount)
      const label = a.rule === 'ERROR_BURST' ? 'Error burst' : 'Latency spike'
      return send(res, 200, {
        scenario, rule: a.rule, ip, requests, summary, existingAlertId: absorbing.id,
        alertNote: `No new alert: ${label} alert #${absorbing.id} for api-service is still OPEN, so this attack is added to it (its event count goes up). Resolve it to get a new alert next time.`,
      })
    }
    setTimeout(() => {
      ALERTS.unshift(a)
      broadcast(JSON.stringify({ type: 'ALERT_CREATED', alert: a }))
    }, 1500)
    return send(res, 200, { scenario, rule: a.rule, ip, requests, summary })
  }

  if (path === '/api/logs/search') {
    const text = (p.get('text') ?? '').toLowerCase()
    const hits = LOGS.filter(
      (l) => (!p.get('level') || l.level === p.get('level')) && (!p.get('service') || l.service === p.get('service')) && (!text || JSON.stringify(l).toLowerCase().includes(text)),
    )
    return send(res, 200, { total: hits.length, hits })
  }

  if (path === '/api/rules') return send(res, 200, rulesView())
  const ruleMatch = /^\/api\/rules\/(\d+)$/.exec(path)
  if (ruleMatch && method === 'PUT') {
    if (role !== 'ADMIN') return fail(res, 403, 'forbidden', 'This action needs the ADMIN role')
    const rule = RULES.find((r) => r.id === Number(ruleMatch[1]))
    if (!rule) return fail(res, 404, 'not_found', 'No such rule')
    Object.assign(rule, await readBody(req))
    return send(res, 200, rulesView().find((r) => r.id === rule.id))
  }

  // the block list (feature "Block this IP"): same rules as BlockedIpService
  if (path === '/api/blocked-ips' && method === 'GET') return send(res, 200, BLOCKED)
  if (path === '/api/blocked-ips' && method === 'POST') {
    const body = await readBody(req)
    const ip = String(body.ip ?? '').trim()
    if (!/^(\d{1,3}\.){3}\d{1,3}$/.test(ip) && !ip.includes(':')) return fail(res, 400, 'bad_request', `'${ip}' is not an IP address`)
    if (ip.startsWith('127.') || ip === '0.0.0.0' || ip === '::1') return fail(res, 400, 'bad_request', `${ip} is a local address and cannot be blocked`)
    if (BLOCKED.some((b) => b.ip === ip)) return fail(res, 409, 'conflict', `${ip} is already blocked`)
    const alertId = typeof body.alertId === 'number' ? body.alertId : null
    const alert = ALERTS.find((a) => a.id === alertId)
    const reason = String(body.reason ?? '').trim() || (alert ? `Alert #${alert.id}: ${alert.title}` : null)
    const entry = { ip, reason, alertId, blockedBy: me, blockedAt: new Date().toISOString() }
    BLOCKED.unshift(entry)
    return send(res, 201, { entry, enforced: true, message: 'Applied now: auth-service refuses blocked IPs with HTTP 403.' })
  }
  const unblockMatch = /^\/api\/blocked-ips\/(.+)$/.exec(path)
  if (unblockMatch && method === 'DELETE') {
    const ip = decodeURIComponent(unblockMatch[1])
    const i = BLOCKED.findIndex((b) => b.ip === ip)
    if (i < 0) return fail(res, 404, 'not_found', `${ip} is not blocked`)
    BLOCKED.splice(i, 1)
    return send(res, 200, { ip, enforced: true, message: `${ip} can reach the services again.` })
  }

  if (path.startsWith('/api/users')) {
    if (role !== 'ADMIN') return fail(res, 403, 'forbidden', 'This action needs the ADMIN role')
    const view = (name: string) => ({ username: name, role: USERS[name].role, enabled: USERS[name].enabled, createdAt: USERS[name].createdAt })
    if (path === '/api/users' && method === 'GET') return send(res, 200, Object.keys(USERS).map(view))
    if (path === '/api/users' && method === 'POST') {
      const body = await readBody(req)
      const name = String(body.username ?? '')
      if (USERS[name]) return fail(res, 409, 'conflict', `User ${name} already exists`)
      USERS[name] = { password: String(body.password), role: body.role === 'ADMIN' ? 'ADMIN' : 'ANALYST', enabled: true, createdAt: now().toISOString() }
      return send(res, 201, view(name))
    }
    const name = decodeURIComponent(path.slice('/api/users/'.length))
    if (!USERS[name]) return fail(res, 404, 'not_found', `No user ${name}`)
    if (method === 'PUT') {
      const body = await readBody(req)
      if (name === me && body.enabled === false) return fail(res, 400, 'bad_request', 'You cannot disable your own account')
      if (typeof body.enabled === 'boolean') USERS[name].enabled = body.enabled
      return send(res, 200, view(name))
    }
  }
  return fail(res, 404, 'not_found', `Mock: no handler for ${method} ${path}`)
}

/** Vite plugin: answers /api/* and the /ws/alerts WebSocket inside the dev server. */
export function mockApi(): Plugin {
  return {
    name: 'loguard-mock-api',
    configureServer(server) {
      server.middlewares.use((req, res, next) => {
        if (!req.url?.startsWith('/api/')) return next()
        handle(req, res).catch((e) => fail(res, 500, 'mock_error', String(e)))
      })
      server.httpServer?.on('upgrade', (req: IncomingMessage, socket: Duplex) => {
        if (!req.url?.startsWith('/ws/alerts')) return // Vite's own hot-reload socket
        if (!currentUser(req)) {
          socket.end('HTTP/1.1 401 Unauthorized\r\n\r\n')
          return
        }
        const accept = createHash('sha1').update(`${req.headers['sec-websocket-key']}258EAFA5-E914-47DA-95CA-C5AB0DC85B11`).digest('base64')
        socket.write(`HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: ${accept}\r\n\r\n`)
        sockets.add(socket)
        socket.on('data', () => {}) // the UI's "ping" frames: ignored
        socket.on('close', () => sockets.delete(socket))
        socket.on('error', () => sockets.delete(socket))
      })
    },
  }
}
