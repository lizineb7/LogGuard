import { logFields, timeMsUtc } from '../lib/format'
import type { LogEntry, LogLevel } from '../lib/types'
import { LEVEL_CLASS } from '../theme/tokens'

/** Dark terminal block of the alert detail: ts / level / service / event / fields (mono 12). */
export function LogTerminal({ logs, empty }: { logs: LogEntry[]; empty: string }) {
  return (
    <div className="max-h-[420px] overflow-auto rounded-[8px] bg-code py-2.5 font-mono text-[12px]">
      {logs.length === 0 && <div className="px-4 py-1.5 text-[#7d89a6]">{empty}</div>}
      {logs.map((l, i) => {
        const level = (l.level ?? 'INFO').toUpperCase() as LogLevel
        return (
          <div
            key={`${l.ts}-${i}`}
            className="grid min-w-[760px] grid-cols-[100px_52px_100px_150px_minmax(0,1fr)] gap-3.5 px-4 py-[5px] whitespace-nowrap text-[#dfe5f2]"
          >
            <span className="text-[#7d89a6]">{timeMsUtc(l.ts)}</span>
            <span className={LEVEL_CLASS[level]?.terminal ?? 'text-[#a9b4cc]'}>{level}</span>
            <span className="truncate text-[#a9b4cc]">{l.service}</span>
            <span className="truncate">{l.event}</span>
            <span className="truncate text-[#a9b4cc]" title={logFields(l)}>
              {logFields(l)}
            </span>
          </div>
        )
      })}
    </div>
  )
}
