// Small fetch wrapper for the platform's REST API (same origin, session cookie).
// Errors of the API are JSON {"error": "...", "message": "..."} (ApiExceptionMapper); they become an ApiError.
// A 401 means "not logged in": main.tsx catches it globally and shows the login screen.

export class ApiError extends Error {
  readonly status: number
  readonly code?: string

  constructor(status: number, message: string, code?: string) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.code = code
  }
}

function defaultMessage(status: number): string {
  if (status === 401) return 'Your session has expired. Please sign in again.'
  if (status === 403) return 'This action needs the ADMIN role.'
  if (status === 404) return 'Not found.'
  if (status >= 500) return 'The server had a problem. Try again in a moment.'
  return `Request failed (HTTP ${status}).`
}

async function request<T>(method: string, path: string, body?: unknown): Promise<T> {
  let response: Response
  try {
    response = await fetch(path, {
      method,
      credentials: 'same-origin',
      headers: {
        Accept: 'application/json',
        ...(body !== undefined ? { 'Content-Type': 'application/json' } : {}),
      },
      body: body !== undefined ? JSON.stringify(body) : undefined,
    })
  } catch {
    throw new ApiError(0, 'The platform is not reachable. Is docker compose running?')
  }
  if (response.status === 204) {
    return undefined as T
  }
  const text = await response.text()
  let data: unknown = null
  try {
    data = text ? JSON.parse(text) : null
  } catch {
    data = null // e.g. the HTML 401 page of the server
  }
  if (!response.ok) {
    const err = (data ?? {}) as { error?: string; message?: string }
    throw new ApiError(response.status, err.message ?? defaultMessage(response.status), err.error)
  }
  return data as T
}

export const api = {
  get: <T>(path: string) => request<T>('GET', path),
  post: <T>(path: string, body?: unknown) => request<T>('POST', path, body ?? {}),
  put: <T>(path: string, body: unknown) => request<T>('PUT', path, body),
  patch: <T>(path: string, body: unknown) => request<T>('PATCH', path, body),
  del: <T>(path: string) => request<T>('DELETE', path),
}

/**
 * GET a file (e.g. the PDF report) and hand it to the browser as a download.
 * fetch rather than a plain <a href>: an error of the server (JSON, e.g. 503 when Elasticsearch is down) is then
 * shown in the page instead of replacing it. The file name comes from Content-Disposition, else fallbackName.
 */
export async function downloadFile(path: string, fallbackName: string): Promise<string> {
  let response: Response
  try {
    response = await fetch(path, { credentials: 'same-origin', headers: { Accept: 'application/pdf, application/json' } })
  } catch {
    throw new ApiError(0, 'The platform is not reachable. Is docker compose running?')
  }
  if (!response.ok) {
    let err: { error?: string; message?: string } = {}
    try {
      err = (await response.json()) as typeof err
    } catch {
      // not JSON (e.g. the HTML 401 page of the server)
    }
    throw new ApiError(response.status, err.message ?? defaultMessage(response.status), err.error)
  }
  const name = /filename="?([^";]+)"?/.exec(response.headers.get('Content-Disposition') ?? '')?.[1] ?? fallbackName
  const url = URL.createObjectURL(await response.blob())
  const link = document.createElement('a')
  link.href = url
  link.download = name
  document.body.appendChild(link)
  link.click()
  link.remove()
  setTimeout(() => URL.revokeObjectURL(url), 1000) // after the browser started the download
  return name
}

/** ?a=1&b=x from an object; null, undefined and '' are left out. */
export function qs(params: Record<string, string | number | boolean | null | undefined>): string {
  const p = new URLSearchParams()
  for (const [key, value] of Object.entries(params)) {
    if (value !== null && value !== undefined && value !== '') {
      p.set(key, String(value))
    }
  }
  const s = p.toString()
  return s ? `?${s}` : ''
}

export function errorMessage(error: unknown): string {
  if (error instanceof Error) return error.message
  return 'Something went wrong.'
}
