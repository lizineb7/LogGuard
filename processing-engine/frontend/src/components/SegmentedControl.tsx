export interface SegmentOption<T extends string> {
  value: T
  label: string
  count?: number
}

interface Props<T extends string> {
  options: SegmentOption<T>[]
  value: T
  onChange: (value: T) => void
  /** service = the toolbar's big control (track #e1e8f7); inline = inside cards (track #eef1f9) */
  variant?: 'service' | 'inline'
  label: string
}

/** Segmented control: a track with buttons, the active one white with a small shadow. */
export function SegmentedControl<T extends string>({ options, value, onChange, variant = 'inline', label }: Props<T>) {
  const track = variant === 'service' ? 'rounded-[9px] bg-track p-1' : 'rounded-[8px] bg-app p-[3px]'
  const item = variant === 'service' ? 'px-3.5 py-[7px]' : 'px-3 py-1.5'
  return (
    <div role="tablist" aria-label={label} className={`flex flex-wrap gap-0.5 ${track}`}>
      {options.map((o) => {
        const active = o.value === value
        return (
          <button
            key={o.value}
            type="button"
            role="tab"
            aria-selected={active}
            onClick={() => onChange(o.value)}
            className={`rounded-[6px] border-0 text-[12px] font-semibold whitespace-nowrap ${item} ${
              active ? 'bg-surface text-ink shadow-seg' : 'bg-transparent text-ink-2 hover:text-ink'
            }`}
          >
            {o.label}
            {o.count !== undefined && <span className="ml-1 font-medium text-faint">{o.count}</span>}
          </button>
        )
      })}
    </div>
  )
}
