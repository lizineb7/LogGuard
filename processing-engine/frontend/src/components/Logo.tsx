/** The CSS logo mark: red rounded tile with a white outlined square rotated 45° (README "Assets"). */
export function Logo({ wordmarkSize = 16 }: { wordmarkSize?: 16 | 18 }) {
  return (
    <div className="flex items-center gap-2.5">
      <div className="grid h-[30px] w-[30px] place-items-center rounded-[7px] bg-brand" aria-hidden>
        <div className="h-2.5 w-2.5 rotate-45 rounded-[2px] border-2 border-white" />
      </div>
      <span className={wordmarkSize === 18 ? 'text-[18px] font-semibold' : 'text-[16px] font-semibold'}>LogGuard</span>
    </div>
  )
}
