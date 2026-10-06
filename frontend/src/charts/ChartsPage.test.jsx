import { describe, expect, it, vi } from 'vitest'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import ChartsPage from './ChartsPage.jsx'

vi.mock('../auth/AuthContext.jsx', () => ({
  useAuth: () => ({ user: { name: 'Ada Admin', roles: ['ANALYST'] } }),
}))
vi.mock('./EChart.jsx', () => ({ default: () => <div data-testid="echart" /> }))

let charts = [
  { id: 'c1', name: 'Total revenue', type: 'KPI', dataSourceId: 's1', config: { measures: [{ column: 'revenue', aggregation: 'SUM' }] } },
  { id: 'c2', name: 'Revenue by region', type: 'BAR', dataSourceId: 's1',
    config: { dimension: { column: 'region' }, measures: [{ column: 'revenue', aggregation: 'SUM' }] } },
]
const deleted = []
vi.mock('../api/client.js', () => ({
  default: {
    get: (url) => Promise.resolve({ data: url === '/charts' ? charts : [{ id: 's1', name: 'Sales 2026' }] }),
    post: (url, body) => Promise.resolve({
      data: body.dimension
        ? { dimension: { column: 'region', type: 'TEXT' }, measures: [{ label: 'Total revenue' }], rows: [['North', 5]], totalGroups: 1 }
        : { dimension: null, measures: [{ label: 'Total revenue' }], rows: [[53025]], totalGroups: 1 },
    }),
    delete: (url) => { deleted.push(url); charts = charts.filter((c) => !url.endsWith(c.id)); return Promise.resolve({}) },
  },
  logout: vi.fn(),
}))

describe('ChartsPage', () => {
  it('draws every saved chart from live data', async () => {
    render(<MemoryRouter><ChartsPage /></MemoryRouter>)

    expect(await screen.findByRole('heading', { name: 'Revenue by region' })).toBeInTheDocument()
    expect(screen.getAllByText('KPI card · Sales 2026')).toHaveLength(1)
    expect(await screen.findByText('53,025')).toBeInTheDocument()
    expect(await screen.findByTestId('echart')).toBeInTheDocument()
    expect(screen.getAllByRole('link', { name: 'Edit' })[0]).toHaveAttribute('href', '/charts/c1')
  })

  it('asks before deleting a chart', async () => {
    render(<MemoryRouter><ChartsPage /></MemoryRouter>)
    await screen.findByRole('heading', { name: 'Revenue by region' })

    await userEvent.click(screen.getAllByRole('button', { name: 'Delete' })[1])
    expect(screen.getByText(/will be permanently deleted/)).toBeInTheDocument()
    await userEvent.click(screen.getByRole('dialog').querySelector('.MuiButton-containedError'))

    await waitFor(() => expect(deleted).toEqual(['/charts/c2']))
    await waitFor(() => expect(screen.queryByRole('heading', { name: 'Revenue by region' })).not.toBeInTheDocument())
  })
})
