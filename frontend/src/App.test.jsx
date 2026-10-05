import { describe, expect, it, vi } from 'vitest'
import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import App from './App.jsx'
import { AuthProvider } from './auth/AuthContext.jsx'

// A plain function (not a vi.fn spy) answers API calls, so rejected promises are only
// ever observed by the code under test.
let respond = () => new Promise(() => {})
vi.mock('./api/client.js', () => ({
  default: { get: (url) => respond(url) },
  logout: vi.fn(),
}))

const renderApp = () => render(
  <MemoryRouter>
    <AuthProvider>
      <App />
    </AuthProvider>
  </MemoryRouter>,
)

describe('App', () => {
  const httpError = (status) => () => Promise.reject(Object.assign(new Error(`HTTP ${status}`), { response: { status } }))

  it('shows the signed-in user and their data sources', async () => {
    respond = (url) => {
      if (url === '/me') {
        return Promise.resolve({ data: { name: 'Ada Admin', email: 'ada@example.com', roles: ['ADMIN'] } })
      }
      return Promise.resolve({ data: [{ id: '1', name: 'Sales 2026', type: 'FILE', status: 'READY' }] })
    }
    renderApp()
    expect(await screen.findByText('Welcome, Ada Admin')).toBeInTheDocument()
    expect(screen.getByText('ADMIN')).toBeInTheDocument()
    expect(await screen.findByText('Sales 2026')).toBeInTheDocument()
  })

  it('shows an error when the service cannot be reached', async () => {
    respond = httpError(503)
    renderApp()
    expect(await screen.findByText(/not reachable/i)).toBeInTheDocument()
  })

  it('keeps showing the loader while a login redirect is in progress', async () => {
    respond = httpError(401)
    renderApp()
    expect(await screen.findByLabelText('Loading')).toBeInTheDocument()
    expect(screen.queryByText(/not reachable/i)).not.toBeInTheDocument()
  })
})
