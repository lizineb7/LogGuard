/** 40×22 switch: on = brand red, off = #c9d1e2, white 16 px knob (README "Rules"). */
export function Toggle({ checked, onChange, disabled, label }: { checked: boolean; onChange: (v: boolean) => void; disabled?: boolean; label: string }) {
  return (
    <button
      type="button"
      role="switch"
      aria-checked={checked}
      aria-label={label}
      disabled={disabled}
      onClick={() => onChange(!checked)}
      className={`relative h-[22px] w-10 flex-none rounded-[11px] border-0 p-0 transition-colors disabled:cursor-not-allowed ${
        checked ? 'bg-brand' : 'bg-dash'
      }`}
    >
      <span
        className={`absolute top-[3px] h-4 w-4 rounded-full bg-white shadow-knob transition-[left] duration-150 ${checked ? 'left-[21px]' : 'left-[3px]'}`}
      />
    </button>
  )
}
