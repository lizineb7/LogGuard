import { useEffect, useState } from 'react'

/** The value, but only after it stopped changing for `delay` ms (search box: one request per pause, not per key). */
export function useDebounced<T>(value: T, delay = 300): T {
  const [debounced, setDebounced] = useState(value)
  useEffect(() => {
    const t = setTimeout(() => setDebounced(value), delay)
    return () => clearTimeout(t)
  }, [value, delay])
  return debounced
}
