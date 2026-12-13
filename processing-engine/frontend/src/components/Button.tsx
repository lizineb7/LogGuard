import type { ButtonHTMLAttributes } from 'react'

export type ButtonVariant = 'primary' | 'secondary' | 'tonal'
/** sm = table buttons (r5), md = detail actions (r7), lg = page actions (r7), bar = toolbar */
export type ButtonSize = 'sm' | 'md' | 'lg' | 'bar'

const VARIANT: Record<ButtonVariant, string> = {
  primary: 'bg-brand text-white hover:bg-brand-hover border-0',
  secondary: 'bg-surface text-ink border border-edge hover:border-edge-hover',
  tonal: 'bg-tonal text-navy hover:bg-tonal-hover border-0',
}

const SIZE: Record<ButtonSize, string> = {
  sm: 'rounded-[5px] px-3 py-1.5 text-[12px]',
  md: 'rounded-[7px] px-3.5 py-[9px] text-[13px]',
  lg: 'rounded-[7px] px-4 py-2.5 text-[13px]',
  bar: 'rounded-[7px] px-3.5 py-[7px] text-[12px]',
}

/** Class string of a button, also used on links that look like buttons. */
export function buttonClass(variant: ButtonVariant = 'primary', size: ButtonSize = 'md', extra = ''): string {
  return [
    'inline-flex items-center justify-center gap-1.5 font-semibold whitespace-nowrap transition-colors',
    'disabled:cursor-not-allowed disabled:opacity-60',
    VARIANT[variant],
    SIZE[size],
    extra,
  ].join(' ')
}

interface ButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  variant?: ButtonVariant
  size?: ButtonSize
}

export function Button({ variant = 'primary', size = 'md', className = '', type = 'button', ...rest }: ButtonProps) {
  return <button type={type} className={buttonClass(variant, size, className)} {...rest} />
}
