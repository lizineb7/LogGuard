import { useEffect } from 'react'
import { useDownloadReport } from '../hooks/queries'
import { errorMessage } from '../lib/api'
import { buttonClass } from './Button'

/**
 * Overview action next to "Open Grafana": downloads the PDF summary report (last 24 hours, all services).
 * While the server builds it the button says "Preparing…"; an error (e.g. Elasticsearch down: 503) is shown
 * under the button for a few seconds.
 */
export function DownloadReportButton() {
  const download = useDownloadReport()
  const { isError, reset } = download

  useEffect(() => {
    if (!isError) return
    const t = setTimeout(reset, 8000)
    return () => clearTimeout(t)
  }, [isError, reset])

  return (
    <span className="relative inline-flex">
      <button
        type="button"
        onClick={() => download.mutate()}
        disabled={download.isPending}
        title="PDF summary of the last 24 hours (all services): alerts, log volume, top sources"
        className={buttonClass('tonal', 'lg')}
      >
        <svg width="14" height="14" viewBox="0 0 16 16" aria-hidden="true">
          <path
            d="M8 2v8m0 0L4.8 6.8M8 10l3.2-3.2M3 12.5V13a1 1 0 0 0 1 1h8a1 1 0 0 0 1-1v-.5"
            fill="none"
            stroke="currentColor"
            strokeWidth="1.6"
            strokeLinecap="round"
            strokeLinejoin="round"
          />
        </svg>
        {download.isPending ? 'Preparing…' : 'Download report'}
      </button>
      {download.isError && (
        <span
          role="alert"
          className="absolute top-full left-0 z-10 mt-1.5 w-max max-w-[min(420px,calc(100vw-32px))] rounded-[6px] border border-line bg-surface px-2.5 py-1.5 text-[12px] text-danger shadow-toast"
        >
          {errorMessage(download.error)}
        </span>
      )}
    </span>
  )
}
