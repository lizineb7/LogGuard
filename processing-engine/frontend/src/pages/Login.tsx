import { useState, type FormEvent } from 'react'
import { Navigate, useNavigate, useSearchParams } from 'react-router'
import { Logo } from '../components/Logo'
import { PasswordInput } from '../components/PasswordInput'
import { useLogin, useMe } from '../hooks/useAuth'
import { ApiError, errorMessage } from '../lib/api'

const inputClass =
  'rounded-[7px] border border-edge bg-field px-3 py-2.5 text-[14px] text-ink outline-none focus:border-edge-hover focus:ring-2 focus:ring-nav'

/** Only same-site paths such as /alerts/12 are accepted as "next" (no redirect to another site). */
function safeNext(next: string | null): string {
  return next && next.startsWith('/') && !next.startsWith('//') && !next.startsWith('/login') ? next : '/'
}

/** Sign in (README "Login"): POST /api/auth/login, the server keeps the session in an http-only cookie. */
export function LoginPage() {
  const me = useMe()
  const login = useLogin()
  const navigate = useNavigate()
  const [params] = useSearchParams()
  const next = safeNext(params.get('next'))
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')

  if (me.data) {
    return <Navigate to={next} replace />
  }

  const submit = (e: FormEvent) => {
    e.preventDefault()
    login.mutate({ username: username.trim(), password }, { onSuccess: () => navigate(next, { replace: true }) })
  }

  const error =
    login.error instanceof ApiError && login.error.status === 401 ? 'Wrong username or password.' : login.error ? errorMessage(login.error) : null

  return (
    <div className="grid min-h-screen place-items-center bg-app p-6 text-ink">
      <div className="flex w-full max-w-[380px] flex-col gap-6">
        <Logo wordmarkSize={18} />
        <form onSubmit={submit} className="flex flex-col gap-[18px] rounded-[12px] border border-line bg-surface p-7 shadow-login">
          <div className="flex flex-col gap-1">
            <h1 className="m-0 text-[20px] font-bold">Sign in</h1>
            <p className="m-0 text-[13px] text-muted">Analyst and admin access only.</p>
          </div>
          <label className="flex flex-col gap-1.5 text-[12px] font-medium text-muted">
            Username
            <input className={inputClass} value={username} onChange={(e) => setUsername(e.target.value)} autoComplete="username" autoFocus required />
          </label>
          <div className="flex flex-col gap-1.5">
            <label htmlFor="login-password" className="text-[12px] font-medium text-muted">
              Password
            </label>
            <PasswordInput
              id="login-password"
              className={inputClass}
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              autoComplete="current-password"
              required
            />
          </div>
          {error && (
            <div role="alert" className="-mt-1.5 text-[12px] font-medium text-[#b3202a]">
              {error}
            </div>
          )}
          <button
            type="submit"
            disabled={login.isPending}
            className="rounded-[7px] border-0 bg-brand p-[11px] text-[14px] font-semibold text-white hover:bg-brand-hover disabled:opacity-70"
          >
            {login.isPending ? 'Signing in…' : 'Sign in'}
          </button>
        </form>
      </div>
    </div>
  )
}

