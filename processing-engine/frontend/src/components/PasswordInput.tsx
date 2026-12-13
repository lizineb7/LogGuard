import { useState, type InputHTMLAttributes } from 'react'

type PasswordInputProps = Omit<InputHTMLAttributes<HTMLInputElement>, 'type'>

/**
 * Password field with an eye button on the right: click it to show what you typed, click again to hide it.
 * Used by the Login page and the "New user" form. className styles the input itself.
 */
export function PasswordInput({ className = '', ...rest }: PasswordInputProps) {
  const [visible, setVisible] = useState(false)
  const label = visible ? 'Hide password' : 'Show password'
  return (
    <div className="relative min-w-0">
      <input {...rest} type={visible ? 'text' : 'password'} className={`${className} w-full pr-11`} />
      <button
        type="button"
        onClick={() => setVisible((v) => !v)}
        aria-label={label}
        aria-pressed={visible}
        title={label}
        className="absolute inset-y-0 right-0 grid w-10 place-items-center rounded-r-[7px] text-muted hover:text-ink focus-visible:outline-2 focus-visible:outline-edge-hover"
      >
        <EyeIcon crossed={visible} />
      </button>
    </div>
  )
}

/** Eye icon; crossed out while the password is visible (click = hide). */
function EyeIcon({ crossed }: { crossed: boolean }) {
  return (
    <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <path d="M2 12s3.6-7 10-7 10 7 10 7-3.6 7-10 7S2 12 2 12Z" />
      <circle cx="12" cy="12" r="3" />
      {crossed && <path d="M3 3l18 18" />}
    </svg>
  )
}
