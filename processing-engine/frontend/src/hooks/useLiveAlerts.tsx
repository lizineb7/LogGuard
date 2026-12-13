// Live alerts (guide 13.2 ws.js, Student B): one WebSocket to /ws/alerts for the whole app.
// On {"type":"ALERT_CREATED"} it shows the toast and refreshes the alert lists, counters and badge.
// If the connection drops it reconnects (1 s, 2 s, 4 s ... 15 s) and the header shows "Reconnecting";
// meanwhile the counters poll every 10 s instead (see queries.ts).
import { useQueryClient } from '@tanstack/react-query'
import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from 'react'
import type { LiveAlertMessage } from '../lib/types'

export type LiveStatus = 'connecting' | 'live' | 'reconnecting'
export type LiveAlert = LiveAlertMessage['alert']

interface LiveAlertsValue {
  status: LiveStatus
  toast: LiveAlert | null
  dismissToast: () => void
}

const LiveAlertsContext = createContext<LiveAlertsValue>({ status: 'connecting', toast: null, dismissToast: () => {} })

const TOAST_MS = 9_000
const PING_MS = 30_000

function socketUrl(): string {
  const scheme = location.protocol === 'https:' ? 'wss' : 'ws'
  return `${scheme}://${location.host}/ws/alerts`
}

export function LiveAlertsProvider({ children }: { children: ReactNode }) {
  const qc = useQueryClient()
  const [status, setStatus] = useState<LiveStatus>('connecting')
  const [toast, setToast] = useState<LiveAlert | null>(null)
  const toastTimer = useRef<ReturnType<typeof setTimeout> | undefined>(undefined)

  const dismissToast = useCallback(() => {
    clearTimeout(toastTimer.current)
    setToast(null)
  }, [])

  const showToast = useCallback((alert: LiveAlert) => {
    clearTimeout(toastTimer.current)
    setToast(alert)
    toastTimer.current = setTimeout(() => setToast(null), TOAST_MS)
  }, [])

  useEffect(() => {
    let socket: WebSocket | null = null
    let retryTimer: ReturnType<typeof setTimeout> | undefined
    let pingTimer: ReturnType<typeof setInterval> | undefined
    let attempts = 0
    let stopped = false

    const connect = () => {
      socket = new WebSocket(socketUrl())
      socket.onopen = () => {
        attempts = 0
        setStatus('live')
        pingTimer = setInterval(() => socket?.readyState === WebSocket.OPEN && socket.send('ping'), PING_MS)
      }
      socket.onmessage = (event) => {
        if (typeof event.data !== 'string' || event.data === 'pong') return
        try {
          const message = JSON.parse(event.data) as LiveAlertMessage
          if (message.type === 'ALERT_CREATED') {
            showToast(message.alert)
            qc.invalidateQueries({ queryKey: ['alerts'] })
            qc.invalidateQueries({ queryKey: ['alertCounts'] })
            qc.invalidateQueries({ queryKey: ['summary'] })
            qc.invalidateQueries({ queryKey: ['rules'] })
          }
        } catch {
          // not JSON: ignore
        }
      }
      socket.onclose = () => {
        clearInterval(pingTimer)
        if (stopped) return
        setStatus('reconnecting')
        const delay = Math.min(15_000, 1_000 * 2 ** attempts++)
        retryTimer = setTimeout(connect, delay)
      }
    }

    connect()
    return () => {
      stopped = true
      clearTimeout(retryTimer)
      clearInterval(pingTimer)
      socket?.close()
    }
  }, [qc, showToast])

  useEffect(() => () => clearTimeout(toastTimer.current), [])

  const value = useMemo(() => ({ status, toast, dismissToast }), [status, toast, dismissToast])
  return <LiveAlertsContext.Provider value={value}>{children}</LiveAlertsContext.Provider>
}

export function useLiveAlerts() {
  return useContext(LiveAlertsContext)
}

export function useLiveStatus(): LiveStatus {
  return useContext(LiveAlertsContext).status
}
