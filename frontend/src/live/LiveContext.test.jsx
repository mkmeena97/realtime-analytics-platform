import { describe, expect, it } from 'vitest'
import { act, render, screen, waitFor } from '@testing-library/react'
import { LiveContext, useSourceVersion } from './LiveContext.jsx'

function fakeLive() {
  const listeners = new Set()
  return {
    value: { status: 'connected', subscribe: (l) => { listeners.add(l); return () => listeners.delete(l) } },
    emit: (event) => act(() => listeners.forEach((l) => l(event))),
  }
}

function Version({ ids }) {
  return <span data-testid="version">{useSourceVersion(ids, 0)}</span>
}

describe('useSourceVersion', () => {
  it('goes up when this source changes or after a reconnect, not for other sources', async () => {
    const live = fakeLive()
    render(<LiveContext.Provider value={live.value}><Version ids="s1" /></LiveContext.Provider>)
    const version = () => screen.getByTestId('version').textContent

    live.emit({ type: 'DataSourceRefreshed', dataSourceId: 's2' })
    live.emit({ type: 'DataSourceRefreshFailed', dataSourceId: 's1' })
    await new Promise((r) => setTimeout(r, 20))
    expect(version()).toBe('0')

    live.emit({ type: 'DataSourceRefreshed', dataSourceId: 's1' })
    await waitFor(() => expect(version()).toBe('1'))

    live.emit({ type: 'Resync' })
    await waitFor(() => expect(version()).toBe('2'))
  })

  it('does nothing without a live connection', () => {
    render(<Version ids="s1" />)
    expect(screen.getByTestId('version').textContent).toBe('0')
  })
})
