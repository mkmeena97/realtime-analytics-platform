import { beforeEach, describe, expect, it, vi } from 'vitest'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import HomePage from './HomePage.jsx'

vi.mock('../auth/AuthContext.jsx', () => ({ useAuth: () => ({ user: { name: 'Ada Admin', roles: ['ANALYST'] } }) }))
vi.mock('../charts/ChartView.jsx', () => ({ default: ({ type, dataUrl }) => <div data-testid="chart">{type} {dataUrl}</div> }))

const overview = {
  id: 'd1', name: 'Sales 2026 overview', description: 'Created automatically from Sales 2026.', version: 0,
  widgets: [{ id: 'w1', chartId: 'c1', x: 0, y: 0, w: 4, h: 3 }],
  charts: [{ id: 'c1', name: 'Total revenue', type: 'KPI', dataSourceId: 's1', config: {} }],
}
const marketing = { ...overview, id: 'd2', name: 'Marketing', description: null }
const board = {
  id: 'd9', name: 'Board pack', description: null, version: 0,
  widgets: [{ id: 'w9', chartId: 'c9', x: 0, y: 0, w: 6, h: 4 }],
  charts: [{ id: 'c9', name: 'Revenue by region', type: 'BAR', dataSourceId: 's9', config: {} }],
}

let sources = [{ id: 's1', name: 'Sales 2026', status: 'READY' }]
const calls = []
vi.mock('../api/client.js', () => ({
  default: {
    get: (url) => {
      calls.push(url)
      const ready = sources.some((s) => s.status === 'READY')
      const data = {
        '/datasources': sources,
        '/dashboards': ready ? [marketing, overview] : [],
        '/dashboards/shared': ready ? [{ id: 'd9', name: 'Board pack', widgetCount: 1 }] : [],
        '/dashboards/d1': overview,
        '/dashboards/d2': marketing,
        '/dashboards/shared/d9': board,
      }[url]
      return Promise.resolve({ data })
    },
    post: (url) => {
      calls.push(`POST ${url}`)
      const ready = sources.some((s) => s.status === 'READY')
      return Promise.resolve({ data: ready ? [{ dataSourceId: 's1', dashboardId: 'd1' }] : [] })
    },
  },
  logout: () => {},
}))

const show = () => render(<MemoryRouter><HomePage /></MemoryRouter>)

describe('HomePage', () => {
  beforeEach(() => { localStorage.clear(); calls.length = 0; sources = [{ id: 's1', name: 'Sales 2026', status: 'READY' }] })

  it('opens on the overview dashboard made for the data, with its charts', async () => {
    show()
    expect(await screen.findByRole('button', { name: /Dashboard: Sales 2026 overview/ })).toBeInTheDocument()
    expect(calls).toContain('POST /dashboards/starters')
    expect(screen.getByText('Created automatically from Sales 2026.')).toBeInTheDocument()
    expect(await screen.findByRole('heading', { name: 'Total revenue' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Edit dashboard' })).toHaveAttribute('href', '/dashboards/d1?edit=1')

    await userEvent.click(screen.getByRole('button', { name: 'Options for Total revenue' }))
    expect(screen.getByRole('menuitem', { name: 'Edit chart' })).toHaveAttribute('href', '/charts/c1')
  })

  it('switches to a shared dashboard, view only, and remembers the choice', async () => {
    show()
    await userEvent.click(await screen.findByRole('button', { name: /Dashboard: Sales 2026 overview/ }))
    await userEvent.click(screen.getByRole('menuitem', { name: 'Board pack' }))

    expect(await screen.findByRole('button', { name: /Dashboard: Board pack/ })).toBeInTheDocument()
    expect(screen.getByText('Shared with you, view only.')).toBeInTheDocument()
    expect(screen.getByTestId('chart')).toHaveTextContent('/dashboards/shared/d9/widgets/w9/data')
    expect(screen.queryByRole('link', { name: 'Edit dashboard' })).not.toBeInTheDocument()
    expect(localStorage.getItem('analytics-home-dashboard')).toBe('d9')
  })

  it('guides a new user to connect data', async () => {
    sources = []
    show()
    expect(await screen.findByRole('heading', { name: 'Welcome, Ada' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Upload a file' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Connect an API' })).toBeInTheDocument()
  })

  it('says the data is being prepared while the first source is processed', async () => {
    sources = [{ id: 's2', name: 'Orders.xlsx', status: 'PENDING' }]
    show()
    expect(await screen.findByRole('heading', { name: 'Preparing your data' })).toBeInTheDocument()
    expect(screen.getByText(/Orders.xlsx is being processed/)).toBeInTheDocument()
  })
})
