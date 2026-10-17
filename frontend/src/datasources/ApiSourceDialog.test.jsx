import { describe, expect, it, vi } from 'vitest'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import ApiSourceDialog from './ApiSourceDialog.jsx'

const calls = []
let postImpl = () => new Promise(() => {})
vi.mock('../api/client.js', () => ({
  default: {
    post: (url, body) => { calls.push({ method: 'post', url, body }); return postImpl(url, body) },
    put: (url, body) => { calls.push({ method: 'put', url, body }); return Promise.resolve({ data: { id: 's1', name: body.name } }) },
    get: () => Promise.resolve({
      data: {
        name: 'Orders', url: 'https://api.example.com/orders', method: 'GET', headers: [], body: null,
        recordsPath: 'data.items', authType: 'BEARER', authName: null, username: null, hasSecret: true,
        refreshIntervalSeconds: 60,
      },
    }),
  },
}))

const preview = {
  recordsPath: 'data.items', rowCount: 2,
  columns: [{ name: 'id', type: 'INTEGER' }, { name: 'customer.name', type: 'TEXT' }],
  rows: [{ id: 1, 'customer.name': 'Ada' }, { id: 2, 'customer.name': 'Linus' }],
}

describe('ApiSourceDialog', () => {
  it('says what kind of failure happened when the server gives no reason', async () => {
    const { problemMessage } = await import('./ApiSourceDialog.jsx')
    expect(problemMessage({ code: 'ECONNABORTED' }, 'x')).toMatch(/took too long/)
    expect(problemMessage({ response: { status: 503 } }, 'x')).toMatch(/not reachable/)
    expect(problemMessage({ request: {} }, 'x')).toMatch(/not reachable/)
    expect(problemMessage({ response: { status: 500 } }, 'fallback')).toBe('fallback')
  })

  it('tests a connection, fills in the records path and shows a preview', async () => {
    postImpl = () => Promise.resolve({ data: preview })
    render(<ApiSourceDialog open sourceId={null} onClose={() => {}} onSaved={() => {}} />)

    await userEvent.type(screen.getByLabelText(/URL/), 'https://api.example.com/orders')
    await userEvent.click(screen.getByRole('button', { name: 'Test connection' }))

    expect(await screen.findByText(/Found 2 records with 2 columns at "data.items"/)).toBeInTheDocument()
    expect(screen.getByText('Ada')).toBeInTheDocument()
    expect(screen.getByLabelText('Records path')).toHaveValue('data.items')
    expect(calls.at(-1).url).toBe('/datasources/api/test')
    expect(calls.at(-1).body.secret).toBeNull()
  })

  it('asks for the token before testing when authentication needs one', async () => {
    render(<ApiSourceDialog open sourceId={null} onClose={() => {}} onSaved={() => {}} />)
    await userEvent.type(screen.getByLabelText(/URL/), 'https://api.example.com/orders')

    await userEvent.click(screen.getByLabelText('Authentication'))
    await userEvent.click(screen.getByRole('option', { name: 'Bearer token' }))
    expect(screen.getByRole('button', { name: 'Test connection' })).toBeDisabled()

    await userEvent.type(screen.getByLabelText('Access token'), 'tok-1')
    expect(screen.getByRole('button', { name: 'Test connection' })).toBeEnabled()
  })

  it('connects a new API with the chosen settings', async () => {
    postImpl = () => Promise.resolve({ data: { id: 'n1', name: 'Orders' } })
    const onSaved = vi.fn()
    render(<ApiSourceDialog open sourceId={null} onClose={() => {}} onSaved={onSaved} />)

    await userEvent.type(screen.getByLabelText(/Name/), 'Orders')
    await userEvent.type(screen.getByLabelText(/URL/), 'https://api.example.com/orders')
    await userEvent.click(screen.getByRole('button', { name: 'Add header' }))
    await userEvent.type(screen.getByLabelText('Header'), 'X-Tenant')
    await userEvent.type(screen.getByLabelText('Value'), 'acme')
    await userEvent.click(screen.getByRole('button', { name: 'Connect' }))

    await waitFor(() => expect(onSaved).toHaveBeenCalledWith({ id: 'n1', name: 'Orders' }))
    const sent = calls.at(-1)
    expect(sent.url).toBe('/datasources/api')
    expect(sent.body).toMatchObject({
      name: 'Orders', method: 'GET', authType: 'NONE', refreshIntervalSeconds: 300,
      headers: [{ name: 'X-Tenant', value: 'acme' }],
    })
  })

  it('edits a connection without asking for the saved token again', async () => {
    const onSaved = vi.fn()
    render(<ApiSourceDialog open sourceId="s1" onClose={() => {}} onSaved={onSaved} />)

    expect(await screen.findByDisplayValue('https://api.example.com/orders')).toBeInTheDocument()
    expect(screen.getByLabelText('Access token')).toHaveAttribute('placeholder', 'Saved. Leave empty to keep it')
    await userEvent.click(screen.getByRole('button', { name: 'Save changes' }))

    await waitFor(() => expect(onSaved).toHaveBeenCalled())
    expect(calls.at(-1)).toMatchObject({ method: 'put', url: '/datasources/s1/api' })
    expect(calls.at(-1).body.secret).toBe('')
  })

  it('shows why the API could not be used', async () => {
    postImpl = () => Promise.reject(Object.assign(new Error('422'), {
      response: { data: { detail: 'The API did not accept the credentials (HTTP 401).' } },
    }))
    render(<ApiSourceDialog open sourceId={null} onClose={() => {}} onSaved={() => {}} />)
    await userEvent.type(screen.getByLabelText(/URL/), 'https://api.example.com/orders')
    await userEvent.click(screen.getByRole('button', { name: 'Test connection' }))

    expect(await screen.findByText(/HTTP 401/)).toBeInTheDocument()
  })
})
