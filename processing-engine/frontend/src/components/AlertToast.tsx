import { useNavigate } from 'react-router'
import { useHealth } from '../hooks/queries'
import { useLiveAlerts } from '../hooks/useLiveAlerts'

/** Live alert toast (README "Live alert toast"): bottom right, slides in, closes after 9 s; click opens the alert. */
export function AlertToast() {
  const { toast, dismissToast } = useLiveAlerts()
  const health = useHealth()
  const navigate = useNavigate()
  if (!toast) return null

  const source = toast.sourceIp ?? toast.service ?? ''
  const email = health.data?.notifyEmail ?? 'soc@loguard.local'
  const where = toast.service ? ` on ${toast.service}` : ''
  const body = `${toast.details ?? toast.title}${where}. Email sent to ${email}.`

  return (
    <div
      role="status"
      aria-live="polite"
      className="fixed right-5 bottom-5 z-20 flex w-[min(360px,calc(100vw-40px))] animate-lgin items-start gap-3 rounded-[8px] bg-toast px-4 py-3.5 text-white shadow-toast"
    >
      <span className="mt-px box-border h-[18px] w-[18px] flex-none rounded-full border-2 border-[#e5484d]" aria-hidden />
      <button
        type="button"
        onClick={() => {
          dismissToast()
          navigate(`/alerts/${toast.id}`)
        }}
        className="flex flex-1 flex-col gap-[3px] border-0 bg-transparent p-0 text-left text-white"
      >
        <span className="text-[13px] font-semibold">
          [{toast.severity}] {toast.rule}
          {source && ` · ${source}`}
        </span>
        <span className="text-[12px] leading-[1.45] text-dash">{body}</span>
      </button>
      <button type="button" aria-label="Close" onClick={dismissToast} className="border-0 bg-transparent px-0.5 text-[16px] leading-none text-dash hover:text-white">
        ×
      </button>
    </div>
  )
}
