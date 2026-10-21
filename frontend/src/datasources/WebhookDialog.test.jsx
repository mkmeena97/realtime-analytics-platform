import { beforeEach, describe, expect, it, vi } from 'vitest'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import WebhookDialog, { hookCommands } from './WebhookDialog.jsx'

const calls = []
vi.mock('../api/client.js', () => ({
  default: {
    post: (url, body) => {
      calls.push({ url, body })
      const source = { id: 's1', name: body?.name ?? 'Orders API', type: url === '/datasources/push' ? 'PUSH' : 'API', hookEnabled: true, hookTokenHint: 'Wxyz' }
      return Promise.resolve({ data: { source, token: 'whk_secretWxyz' } })
    },
    delete: (url) => { calls.push({ url }); return Promise.resolve({ data: { id: 's1', name: 'Orders API', type: 'API', hookEnabled: false } }) },
  },
}))

describe('WebhookDialog', () => {
  beforeEach(() => { calls.length = 0 })

  it('creates a webhook source and shows its address and token once', async () => {
    const changed = vi.fn()
    render(<WebhookDialog open source={null} onClose={() => {}} onChanged={changed} />)
    await userEvent.type(screen.getByLabelText(/Name/), 'Shop orders')
    await userEvent.click(screen.getByLabelText(/Replace the data each time/))
    await userEvent.click(screen.getByRole('button', { name: 'Create webhook' }))

    await waitFor(() => expect(calls[0]).toEqual({ url: '/datasources/push', body: { name: 'Shop orders', mode: 'REPLACE' } }))
    expect(screen.getByLabelText('Webhook address')).toHaveValue(`${window.location.origin}/api/hooks/s1`)
    expect(screen.getByLabelText('Token')).toHaveValue('whk_secretWxyz')
    expect(screen.getByText(/shown only this once/)).toBeInTheDocument()
    expect(screen.getByLabelText('Example command').value).toContain('X-Webhook-Token: whk_secretWxyz')
    await userEvent.click(screen.getByRole('tab', { name: 'PowerShell' }))
    expect(screen.getByLabelText('Example command').value).toContain('Invoke-RestMethod')
    expect(changed).toHaveBeenCalled()
  })

  it('turns an API source’s refresh webhook on and off', async () => {
    const off = { id: 's1', name: 'Orders API', type: 'API', hookEnabled: false }
    const { rerender } = render(<WebhookDialog open source={off} onClose={() => {}} />)
    await userEvent.click(screen.getByRole('button', { name: 'Turn on webhook' }))
    await waitFor(() => expect(calls[0].url).toBe('/datasources/s1/hook-token'))
    expect(await screen.findByLabelText('Token')).toHaveValue('whk_secretWxyz')

    const on = { ...off, hookEnabled: true, hookTokenHint: 'Wxyz' }
    rerender(<WebhookDialog open source={on} onClose={() => {}} />)
    expect(await screen.findByText(/Token ending in/)).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Turn off webhook' }))
    await waitFor(() => expect(calls.at(-1).url).toBe('/datasources/s1/hook-token'))
  })

  it('writes commands without a token when it is not known', () => {
    expect(hookCommands('https://x/api/hooks/1', '', false).curl).toBe('curl -X POST "https://x/api/hooks/1" -H "X-Webhook-Token: <your token>"')
  })
})
