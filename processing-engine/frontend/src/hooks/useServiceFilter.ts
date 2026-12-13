// The global service filter (All services / auth-service / web-service / api-service), kept in the URL as
// ?service=..., so it survives a reload and moves with the user between screens.
import { useSearchParams } from 'react-router'
import { SERVICES, type ServiceName } from '../lib/types'

export function useServiceFilter() {
  const [params, setParams] = useSearchParams()
  const raw = params.get('service')
  const service: ServiceName | null = (SERVICES as readonly string[]).includes(raw ?? '') ? (raw as ServiceName) : null

  const setService = (next: ServiceName | null) => {
    const p = new URLSearchParams(params)
    if (next) p.set('service', next)
    else p.delete('service')
    p.delete('page')
    setParams(p, { replace: true })
  }

  /** "?service=auth-service" or "", to keep the filter on links to other screens */
  const search = service ? `?service=${service}` : ''
  return { service, setService, search }
}
