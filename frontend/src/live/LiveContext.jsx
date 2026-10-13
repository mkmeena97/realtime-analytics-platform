import { createContext, useContext, useEffect, useMemo, useRef, useState } from 'react'
import { LiveClient, liveUrl } from './liveClient.js'

// Data changes that mean "reload what you show for this source".
const DATA_CHANGED = new Set(['DataSourceReady', 'DataSourceRefreshed'])

const noop = () => () => {}
export const LiveContext = createContext({ status: 'off', subscribe: noop })

/**
 * Keeps one live connection for the signed-in user and shares it with every page.
 * Pages subscribe to events; without this provider (e.g. in tests) nothing is pushed.
 */
export function LiveProvider({ children, enabled = import.meta.env.MODE !== 'test' }) {
  const [status, setStatus] = useState(enabled ? 'connecting' : 'off')
  const listeners = useRef(new Set())

  useEffect(() => {
    if (!enabled || typeof WebSocket === 'undefined') return undefined
    const client = new LiveClient({
      url: liveUrl(),
      onStatus: setStatus,
      onEvent: (event) => listeners.current.forEach((listener) => listener(event)),
    })
    client.start()
    return () => client.stop()
  }, [enabled])

  const value = useMemo(() => ({
    status,
    subscribe: (listener) => {
      listeners.current.add(listener)
      return () => listeners.current.delete(listener)
    },
  }), [status])

  return <LiveContext.Provider value={value}>{children}</LiveContext.Provider>
}

export function useLiveStatus() {
  return useContext(LiveContext).status
}

/** Calls {@code handler} for every live event (including "Resync" after a reconnect). */
export function useLiveEvents(handler) {
  const { subscribe } = useContext(LiveContext)
  const latest = useRef(handler)
  useEffect(() => { latest.current = handler }, [handler])
  useEffect(() => subscribe((event) => latest.current(event)), [subscribe])
}

/**
 * Returns a number that goes up whenever the data of one of {@code sourceIds} changes (or after a
 * reconnect). Use it as an effect dependency to reload. Bursts are combined into one reload.
 */
export function useSourceVersion(sourceIds, delayMs = 300) {
  const [version, setVersion] = useState(0)
  const timer = useRef(null)
  const key = [].concat(sourceIds ?? []).filter(Boolean).join(',')

  useLiveEvents((event) => {
    const ids = key ? key.split(',') : []
    const relevant = event.type === 'Resync' || (DATA_CHANGED.has(event.type) && ids.includes(event.dataSourceId))
    if (!relevant || ids.length === 0) return
    clearTimeout(timer.current)
    timer.current = setTimeout(() => setVersion((v) => v + 1), delayMs)
  })
  useEffect(() => () => clearTimeout(timer.current), [])
  return version
}
