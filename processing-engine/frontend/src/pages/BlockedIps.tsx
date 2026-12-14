import { useEffect, useState, type FormEvent } from 'react'
import { Link } from 'react-router'
import { BanIcon } from '../components/BlockIpControl'
import { Button } from '../components/Button'
import { Card } from '../components/Card'
import { PageHeading } from '../components/PageHeading'
import { EmptyRow, InlineError, SkeletonRows } from '../components/States'
import { useBlockedIps, useBlockIp, useUnblockIp } from '../hooks/queries'
import { errorMessage } from '../lib/api'
import { dateUtc, timeUtc } from '../lib/format'

const COLS = 'grid grid-cols-[150px_minmax(0,1fr)_110px_150px_100px] gap-3.5'

interface Note {
  ok: boolean
  text: string
}

/**
 * Blocked IPs (feature "Block this IP", ANALYST and ADMIN): the IPs auth-service refuses with HTTP 403.
 * Usually filled from an alert ("Block this IP"); an IP can also be blocked by hand here, and unblocked.
 */
export function BlockedIpsPage() {
  const blocked = useBlockedIps()
  const unblock = useUnblockIp()
  const [adding, setAdding] = useState(false)
  const [note, setNote] = useState<Note | null>(null)

  useEffect(() => {
    if (!note) return
    const t = setTimeout(() => setNote(null), 12000)
    return () => clearTimeout(t)
  }, [note])

  const doUnblock = (ip: string) =>
    unblock.mutate(ip, {
      onSuccess: (r) => setNote({ ok: r.enforced, text: r.message }),
      onError: (e) => setNote({ ok: false, text: errorMessage(e) }),
    })

  return (
    <>
      <PageHeading
        title="Blocked IPs"
        subtitle="Addresses that auth-service refuses with HTTP 403. Their attempts are still logged as REQUEST_BLOCKED, but they no longer raise alerts."
      />
      <Card>
        <div className="flex items-center justify-between">
          <span className="text-[15px] font-semibold">Block list</span>
          <Button size="md" className="px-3.5 py-2" onClick={() => setAdding((v) => !v)}>
            {adding ? 'Close' : 'Block an IP'}
          </Button>
        </div>
        {adding && (
          <BlockForm
            onDone={(n) => {
              setAdding(false)
              setNote(n)
            }}
            onCancel={() => setAdding(false)}
          />
        )}
        {note && (
          <div role="status" className={`rounded-[7px] px-3 py-2 text-[13px] ${note.ok ? 'bg-ok-bg text-ok' : 'bg-warn-bg text-warn-fg'}`}>
            {note.text}
          </div>
        )}
        {blocked.error && <InlineError error={blocked.error} />}
        <div className="overflow-auto">
          <div className="min-w-[700px]">
            <div className={`${COLS} border-b border-line px-1.5 py-2 text-[12px] font-semibold text-ink-2`}>
              <span>IP address</span>
              <span>Reason</span>
              <span>Blocked by</span>
              <span>Blocked at (UTC)</span>
              <span />
            </div>
            {blocked.isPending && <SkeletonRows rows={2} height="h-[45px]" />}
            {blocked.data?.map((b) => (
              <div key={b.ip} className={`${COLS} items-center border-b border-row px-1.5 py-2.5 text-[13px]`}>
                <span className="flex items-center gap-2 font-mono font-medium text-danger">
                  <BanIcon /> {b.ip}
                </span>
                <span className="truncate text-ink-2" title={b.reason ?? undefined}>
                  {b.alertId != null ? (
                    <Link to={`/alerts/${b.alertId}`} className="text-ink-2 hover:text-brand">
                      {b.reason ?? `Alert #${b.alertId}`}
                    </Link>
                  ) : (
                    (b.reason ?? <span className="text-faint">—</span>)
                  )}
                </span>
                <span className="truncate">{b.blockedBy}</span>
                <span className="text-[12px] text-muted">
                  {dateUtc(b.blockedAt)} {timeUtc(b.blockedAt)}
                </span>
                <Button size="sm" variant="secondary" className="justify-self-end px-3 py-[5px]" disabled={unblock.isPending} onClick={() => doUnblock(b.ip)}>
                  Unblock
                </Button>
              </div>
            ))}
            {blocked.isSuccess && blocked.data.length === 0 && (
              <EmptyRow>No IP is blocked. Open an alert with a source IP and click "Block this IP", or block one by hand.</EmptyRow>
            )}
          </div>
        </div>
      </Card>
    </>
  )
}

const inputClass = 'min-w-0 rounded-[7px] border border-edge bg-field px-3 py-2 text-[14px] text-ink outline-none focus:border-edge-hover focus:ring-2 focus:ring-nav'

function BlockForm({ onDone, onCancel }: { onDone: (n: Note) => void; onCancel: () => void }) {
  const block = useBlockIp()
  const [ip, setIp] = useState('')
  const [reason, setReason] = useState('')

  const submit = (e: FormEvent) => {
    e.preventDefault()
    block.mutate(
      { ip: ip.trim(), reason: reason.trim() || undefined },
      { onSuccess: (r) => onDone({ ok: r.enforced, text: r.enforced ? `${r.entry.ip} is blocked. ${r.message}` : r.message }) },
    )
  }

  return (
    <form onSubmit={submit} className="flex flex-col gap-3 rounded-[8px] bg-subtle p-4">
      <div className="grid grid-cols-[minmax(160px,1fr)_minmax(200px,2fr)] gap-3">
        <label className="flex flex-col gap-1.5 text-[12px] font-medium text-muted">
          IP address
          <input className={`${inputClass} font-mono`} value={ip} onChange={(e) => setIp(e.target.value)} placeholder="203.0.113.66" required autoFocus />
        </label>
        <label className="flex flex-col gap-1.5 text-[12px] font-medium text-muted">
          Reason (optional)
          <input className={inputClass} value={reason} onChange={(e) => setReason(e.target.value)} maxLength={255} placeholder="Scanner seen in the logs" />
        </label>
      </div>
      {block.error && <InlineError error={block.error} />}
      <div className="flex justify-end gap-2">
        <Button variant="secondary" size="sm" onClick={onCancel}>
          Cancel
        </Button>
        <Button type="submit" size="sm" disabled={block.isPending}>
          {block.isPending ? 'Blocking…' : 'Block'}
        </Button>
      </div>
    </form>
  )
}
