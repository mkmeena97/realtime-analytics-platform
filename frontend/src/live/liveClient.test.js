import { describe, expect, it } from 'vitest'
import { LiveClient, backoffDelay, liveUrl } from './liveClient.js'

class FakeSocket {
  static all = []
  constructor(url) { this.url = url; FakeSocket.all.push(this) }
  receive(data) { this.onmessage?.({ data: JSON.stringify(data) }) }
  drop(code = 1006) { this.onclose?.({ code }) }
  close() { this.closed = true }
}

function setup() {
  FakeSocket.all = []
  const events = []
  const statuses = []
  const timers = []
  const client = new LiveClient({
    url: 'ws://app/api/live',
    WebSocketImpl: FakeSocket,
    onEvent: (e) => events.push(e),
    onStatus: (s) => statuses.push(s),
    schedule: (fn, delay) => { timers.push({ fn, delay }); return timers.length },
    cancel: () => {},
  })
  return { client, events, statuses, timers }
}

describe('LiveClient', () => {
  it('builds the address from the page address', () => {
    expect(liveUrl({ protocol: 'https:', host: 'analytics.example.com' })).toBe('wss://analytics.example.com/api/live')
    expect(liveUrl({ protocol: 'http:', host: 'localhost:5173' })).toBe('ws://localhost:5173/api/live')
  })

  it('backs off up to 30 seconds', () => {
    expect(backoffDelay(0, () => 1)).toBe(1000)
    expect(backoffDelay(3, () => 0)).toBe(4000)
    expect(backoffDelay(20, () => 1)).toBe(30000)
  })

  it('passes events on once connected', () => {
    const { client, events, statuses } = setup()
    client.start()
    FakeSocket.all[0].receive({ type: 'Hello' })
    FakeSocket.all[0].receive({ type: 'DataSourceRefreshed', dataSourceId: 's1' })

    expect(statuses).toEqual(['connected'])
    expect(events).toEqual([{ type: 'DataSourceRefreshed', dataSourceId: 's1' }])
  })

  it('reconnects at once when the token expired, then asks pages to resync', () => {
    const { client, events, timers } = setup()
    client.start()
    FakeSocket.all[0].receive({ type: 'Hello' })
    FakeSocket.all[0].drop(4001)

    expect(timers.at(-1).delay).toBe(0)
    timers.at(-1).fn()
    FakeSocket.all[1].receive({ type: 'Hello' })
    expect(events).toEqual([{ type: 'Resync' }])
  })

  it('waits longer after each failed attempt', () => {
    const { client, timers, statuses } = setup()
    client.start()
    FakeSocket.all[0].drop()
    timers.at(-1).fn()
    FakeSocket.all[1].drop()

    expect(statuses).toContain('reconnecting')
    expect(timers[0].delay).toBeLessThanOrEqual(1000)
    expect(timers[1].delay).toBeGreaterThanOrEqual(1000)
  })

  it('stops for good when asked', () => {
    const { client, timers } = setup()
    client.start()
    client.stop()
    expect(FakeSocket.all[0].closed).toBe(true)
    expect(timers).toHaveLength(0)
  })
})
