// One WebSocket to /api/live that keeps itself connected.
//
// - The server closes the connection when the access token expires (code 4001); we reconnect at
//   once and the gateway supplies a fresh token.
// - Other drops reconnect with exponential backoff (1 s doubling to 30 s, with jitter).
// - After any reconnect we emit a "Resync" event, because changes may have happened while we were
//   away; pages simply reload their data.

const MIN_DELAY_MS = 1000
const MAX_DELAY_MS = 30000

export function liveUrl(location = window.location) {
  const scheme = location.protocol === 'https:' ? 'wss:' : 'ws:'
  return `${scheme}//${location.host}/api/live`
}

export function backoffDelay(attempt, random = Math.random) {
  const base = Math.min(MAX_DELAY_MS, MIN_DELAY_MS * 2 ** attempt)
  return Math.round(base / 2 + random() * (base / 2))
}

export class LiveClient {
  constructor({ url, onEvent, onStatus, WebSocketImpl = globalThis.WebSocket, schedule = setTimeout, cancel = clearTimeout }) {
    this.url = url
    this.onEvent = onEvent
    this.onStatus = onStatus
    this.WebSocketImpl = WebSocketImpl
    this.schedule = schedule
    this.cancel = cancel
    this.attempt = 0
    this.everConnected = false
    this.stopped = true
    this.socket = null
    this.timer = null
    this.status = 'connecting'
  }

  start() {
    this.stopped = false
    this.connect()
  }

  stop() {
    this.stopped = true
    if (this.timer) this.cancel(this.timer)
    this.timer = null
    if (this.socket) {
      this.socket.onclose = null
      this.socket.close(1000)
      this.socket = null
    }
  }

  setStatus(status) {
    if (this.status !== status) {
      this.status = status
      this.onStatus?.(status)
    }
  }

  connect() {
    if (this.stopped) return
    this.setStatus(this.everConnected ? 'reconnecting' : 'connecting')
    let socket
    try {
      socket = new this.WebSocketImpl(this.url)
    } catch {
      this.retry(false)
      return
    }
    this.socket = socket
    socket.onmessage = (message) => {
      let event
      try {
        event = JSON.parse(message.data)
      } catch {
        return
      }
      if (event.type === 'Hello') {
        const reconnected = this.everConnected
        this.everConnected = true
        this.attempt = 0
        this.setStatus('connected')
        if (reconnected) this.onEvent?.({ type: 'Resync' })
        return
      }
      this.onEvent?.(event)
    }
    socket.onclose = (close) => {
      this.socket = null
      if (this.stopped) return
      this.retry(close.code === 4001 && this.status === 'connected')
    }
  }

  retry(immediately) {
    if (this.stopped) return
    this.setStatus('reconnecting')
    const delay = immediately ? 0 : backoffDelay(this.attempt++)
    this.timer = this.schedule(() => {
      this.timer = null
      this.connect()
    }, delay)
  }
}
