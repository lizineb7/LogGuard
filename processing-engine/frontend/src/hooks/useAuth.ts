// Who is logged in. The session lives in an http-only cookie set by the server (SessionAuthMechanism), so the
// browser code never sees a token: it only asks GET /api/auth/me ("who am I?"), which answers 401 when logged out.
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api, ApiError } from '../lib/api'
import type { Me } from '../lib/types'

export const ME_KEY = ['me'] as const

export function useMe() {
  return useQuery({
    queryKey: ME_KEY,
    queryFn: async () => {
      try {
        return await api.get<Me>('/api/auth/me')
      } catch (e) {
        if (e instanceof ApiError && e.status === 401) return null
        throw e
      }
    },
    staleTime: 5 * 60_000,
    retry: false,
  })
}

/** The logged-in user, inside the protected screens (RequireAuth guarantees it is there). */
export function useCurrentUser(): Me {
  const { data } = useMe()
  return data ?? { username: '', role: 'ANALYST' }
}

export function useLogin() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (credentials: { username: string; password: string }) => api.post<Me>('/api/auth/login', credentials),
    onSuccess: (me) => {
      qc.clear()
      qc.setQueryData(ME_KEY, me)
    },
  })
}

export function useLogout() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: () => api.post<void>('/api/auth/logout'),
    onSettled: () => {
      qc.clear()
      qc.setQueryData(ME_KEY, null)
    },
  })
}
