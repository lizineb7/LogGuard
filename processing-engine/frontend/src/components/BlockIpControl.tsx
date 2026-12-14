import { useEffect, useState } from 'react'
import { Link } from 'react-router'
import { useBlockedIps, useBlockIp, useUnblockIp } from '../hooks/queries'
import { errorMessage } from '../lib/api'
import { timeUtc } from '../lib/format'
import { Button, buttonClass } from './Button'

/** Outline button in the danger colour: blocking changes what the services accept. */
export const dangerButton = buttonClass('secondary', 'md', 'border-danger/40 text-danger hover:border-danger')

interface Note {
  ok: boolean
  text: string
}

/**
 * Alert detail action (feature "Block this IP"): blocks the alert's source IP, after an inline confirmation.
 * The platform saves it and sends the list to auth-service, which then answers 403 to that IP. When the IP is
 * already blocked, it shows who blocked it and offers Unblock. Nothing for service-level alerts (no source IP).
 */
export function BlockIpControl({ ip, alertId }: { ip: string | null; alertId: number }) {
  const blocked = useBlockedIps()
  const block = useBlockIp()
  const unblock = useUnblockIp()
  const [confirming, setConfirming] = useState(false)
  const [note, setNote] = useState<Note | null>(null)

  useEffect(() => {
    if (!note) return
    const t = setTimeout(() => setNote(null), 12000)
    return () => clearTimeout(t)
  }, [note])

  if (!ip) return null
  const entry = blocked.data?.find((b) => b.ip === ip)
  const busy = block.isPending || unblock.isPending

  const doBlock = () => {
    setConfirming(false)
    block.mutate(
      { ip, alertId },
      {
        onSuccess: (r) => setNote({ ok: r.enforced, text: r.enforced ? `${ip} is blocked. ${r.message}` : r.message }),
        onError: (e) => setNote({ ok: false, text: errorMessage(e) }),
      },
    )
  }
  const doUnblock = () =>
    unblock.mutate(ip, {
      onSuccess: (r) => setNote({ ok: r.enforced, text: r.message }),
      onError: (e) => setNote({ ok: false, text: errorMessage(e) }),
    })

  return (
    <div className="flex flex-col items-end gap-1.5">
      {entry ? (
        <div className="flex flex-wrap items-center justify-end gap-2">
          <span className="inline-flex items-center gap-1.5 rounded-full bg-[#fbe3e4] px-2.5 py-1 text-[12px] font-semibold text-danger">
            <BanIcon /> IP blocked
          </span>
          <Button variant="secondary" disabled={busy} onClick={doUnblock}>
            {unblock.isPending ? 'Unblocking…' : 'Unblock'}
          </Button>
        </div>
      ) : confirming ? (
        <div className="flex flex-wrap items-center justify-end gap-2 rounded-[8px] bg-[#fbe3e4] px-3 py-2 text-[13px] text-ink">
          <span>
            Block <span className="font-mono font-semibold">{ip}</span>? auth-service will refuse it (HTTP 403).
          </span>
          <Button variant="secondary" size="sm" onClick={() => setConfirming(false)}>
            Cancel
          </Button>
          <Button size="sm" onClick={doBlock} autoFocus>
            Block
          </Button>
        </div>
      ) : (
        <button type="button" className={dangerButton} disabled={busy || blocked.isPending} onClick={() => setConfirming(true)}>
          <BanIcon /> {block.isPending ? 'Blocking…' : 'Block this IP'}
        </button>
      )}
      {entry && (
        <span className="text-[11px] text-muted">
          by {entry.blockedBy} at {timeUtc(entry.blockedAt)} UTC ·{' '}
          <Link to="/blocked-ips" className="text-muted underline hover:text-brand">
            all blocked IPs
          </Link>
        </span>
      )}
      {note && (
        <span role="status" className={`max-w-[420px] text-right text-[12px] ${note.ok ? 'text-ok' : 'text-warn-fg'}`}>
          {note.text}
        </span>
      )}
    </div>
  )
}

export function BanIcon() {
  return (
    <svg width="13" height="13" viewBox="0 0 16 16" aria-hidden="true">
      <circle cx="8" cy="8" r="6.2" fill="none" stroke="currentColor" strokeWidth="1.6" />
      <path d="M3.6 3.6l8.8 8.8" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" />
    </svg>
  )
}
