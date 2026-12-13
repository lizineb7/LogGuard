import { useState, type FormEvent } from 'react'
import { Button } from '../components/Button'
import { Card } from '../components/Card'
import { PageHeading } from '../components/PageHeading'
import { PasswordInput } from '../components/PasswordInput'
import { Avatar, RolePill } from '../components/Pills'
import { EmptyRow, InlineError, SkeletonRows } from '../components/States'
import { useCreateUser, useUpdateUser, useUsers } from '../hooks/queries'
import { useCurrentUser } from '../hooks/useAuth'
import { dateUtc, initials } from '../lib/format'
import type { Role } from '../lib/types'

const COLS = 'grid grid-cols-[minmax(0,1.4fr)_120px_120px_140px_110px] gap-3.5'

/** Users (README screen 7, ADMIN only, Student B): accounts, New user, Enable / Disable. */
export function UsersPage() {
  const me = useCurrentUser()
  const users = useUsers()
  const update = useUpdateUser()
  const [creating, setCreating] = useState(false)

  return (
    <>
      <PageHeading title="Users" subtitle="Platform accounts and roles." />
      <Card>
        <div className="flex items-center justify-between">
          <span className="text-[15px] font-semibold">Accounts</span>
          <Button size="md" className="px-3.5 py-2" onClick={() => setCreating((c) => !c)}>
            {creating ? 'Close' : 'New user'}
          </Button>
        </div>
        {creating && <NewUserForm onDone={() => setCreating(false)} />}
        {users.error && <InlineError error={users.error} />}
        {update.error && <InlineError error={update.error} />}
        <div className="overflow-auto">
          <div className="min-w-[640px]">
            <div className={`${COLS} border-b border-line px-1.5 py-2 text-[12px] font-semibold text-ink-2`}>
              <span>Username</span>
              <span>Role</span>
              <span>Status</span>
              <span>Created</span>
              <span />
            </div>
            {users.isPending && <SkeletonRows rows={3} height="h-[49px]" />}
            {users.data?.map((u) => {
              const self = u.username === me.username
              return (
                <div key={u.username} className={`${COLS} items-center border-b border-row px-1.5 py-2.5 text-[13px]`}>
                  <span className="flex min-w-0 items-center gap-2.5">
                    <Avatar text={initials(u.username)} size={28} />
                    <span className="truncate font-medium">{u.username}</span>
                    {self && <span className="text-[11px] text-faint">(you)</span>}
                  </span>
                  <RolePill role={u.role} />
                  <span className={`flex items-center gap-[7px] font-medium ${u.enabled ? 'text-ink' : 'text-muted'}`}>
                    <span className={`h-[7px] w-[7px] rounded-full ${u.enabled ? 'bg-ok-dot' : 'bg-[#9aa3b5]'}`} />
                    {u.enabled ? 'Active' : 'Disabled'}
                  </span>
                  <span className="text-[12px] text-muted">{dateUtc(u.createdAt)}</span>
                  <Button
                    size="sm"
                    variant="secondary"
                    className="justify-self-end px-3 py-[5px]"
                    disabled={self || update.isPending}
                    title={self ? 'You cannot disable your own account' : undefined}
                    onClick={() => update.mutate({ username: u.username, enabled: !u.enabled })}
                  >
                    {u.enabled ? 'Disable' : 'Enable'}
                  </Button>
                </div>
              )
            })}
            {users.isSuccess && users.data.length === 0 && <EmptyRow>No account yet.</EmptyRow>}
          </div>
        </div>
      </Card>
    </>
  )
}

const inputClass = 'min-w-0 rounded-[7px] border border-edge bg-field px-3 py-2 text-[14px] text-ink outline-none focus:border-edge-hover focus:ring-2 focus:ring-nav'

function NewUserForm({ onDone }: { onDone: () => void }) {
  const create = useCreateUser()
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [role, setRole] = useState<Role>('ANALYST')

  const submit = (e: FormEvent) => {
    e.preventDefault()
    create.mutate({ username: username.trim(), password, role }, { onSuccess: onDone })
  }

  return (
    <form onSubmit={submit} className="flex flex-col gap-3 rounded-[8px] bg-subtle p-4">
      <div className="grid grid-cols-[repeat(auto-fit,minmax(180px,1fr))] gap-3">
        <label className="flex flex-col gap-1.5 text-[12px] font-medium text-muted">
          Username
          <input className={inputClass} value={username} onChange={(e) => setUsername(e.target.value)} pattern="[A-Za-z0-9._\-]{3,64}" title="3 to 64 letters, digits, dot, dash or underscore" required autoFocus />
        </label>
        <label className="flex flex-col gap-1.5 text-[12px] font-medium text-muted">
          Password
          <PasswordInput className={inputClass} value={password} onChange={(e) => setPassword(e.target.value)} minLength={8} autoComplete="new-password" required />
        </label>
        <label className="flex flex-col gap-1.5 text-[12px] font-medium text-muted">
          Role
          <select className={inputClass} value={role} onChange={(e) => setRole(e.target.value as Role)}>
            <option value="ANALYST">ANALYST</option>
            <option value="ADMIN">ADMIN</option>
          </select>
        </label>
      </div>
      {create.error && <InlineError error={create.error} />}
      <div className="flex justify-end gap-2">
        <Button variant="secondary" size="sm" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" size="sm" disabled={create.isPending}>
          {create.isPending ? 'Creating…' : 'Create user'}
        </Button>
      </div>
    </form>
  )
}
