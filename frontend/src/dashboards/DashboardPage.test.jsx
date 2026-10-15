import { describe, expect, it, vi } from 'vitest'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import DashboardPage from './DashboardPage.jsx'

let roles = ['ANALYST']
vi.mock('../auth/AuthContext.jsx', () => ({ useAuth: () => ({ user: { name: 'Ada', roles } }) }))
vi.mock('../charts/ChartView.jsx', () => ({ default: ({ type }) => <div data-testid="chart">{type}</div> }))

const revenue = { id: 'c1', name: 'Total revenue', type: 'KPI', dataSourceId: 's1', config: {} }
const byRegion = { id: 'c2', name: 'Revenue by region', type: 'BAR', dataSourceId: 's1', config: {} }
const dashboard = {
  id: 'd1', name: 'Sales', description: 'Weekly numbers', version: 3,
  widgets: [{ id: 'w1', chartId: 'c1', x: 0, y: 0, w: 3, h: 3 }],
  charts: [revenue],
}
const puts = []
vi.mock('../api/client.js', () => ({
  default: {
    get: (url) => Promise.resolve({ data: url === '/charts' ? [revenue, byRegion] : dashboard }),
    put: (url, body) => {
      puts.push({ url, body })
      return Promise.resolve({ data: { ...dashboard, ...body, version: 4, widgets: body.widgets, charts: [revenue, byRegion] } })
    },
  },
  logout: () => {},
}))

const show = () => render(
  <MemoryRouter initialEntries={['/dashboards/d1']}>
    <Routes><Route path="/dashboards/:id" element={<DashboardPage />} /></Routes>
  </MemoryRouter>,
)

describe('DashboardPage', () => {
  it('shows the dashboard with its charts', async () => {
    show()
    expect(await screen.findByRole('heading', { name: 'Sales' })).toBeInTheDocument()
    expect(screen.getByText('Weekly numbers')).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Total revenue' })).toBeInTheDocument()
    expect(screen.getByTestId('chart')).toHaveTextContent('KPI')
    expect(screen.queryByRole('button', { name: /Move/ })).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Share' })).toBeInTheDocument()
  })

  it('adds a chart, moves one with the keyboard and saves the layout', async () => {
    show()
    await userEvent.click(await screen.findByRole('button', { name: 'Edit layout' }))
    await userEvent.click(screen.getByRole('button', { name: 'Add chart' }))
    await userEvent.click(await screen.findByText('Revenue by region'))
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())

    const kpi = await screen.findByRole('group', { name: 'Total revenue' })
    kpi.focus()
    await userEvent.keyboard('{ArrowRight}{ArrowRight}')
    await userEvent.click(screen.getByRole('button', { name: 'Save' }))

    await waitFor(() => expect(puts).toHaveLength(1))
    const sent = puts[0]
    expect(sent.url).toBe('/dashboards/d1')
    expect(sent.body.version).toBe(3)
    expect(sent.body.widgets).toHaveLength(2)
    expect(sent.body.widgets[0]).toMatchObject({ id: 'w1', chartId: 'c1', x: 2, y: 0 })
    expect(sent.body.widgets[1]).toMatchObject({ chartId: 'c2', w: 6, h: 4 })
    expect(await screen.findByRole('button', { name: 'Edit layout' })).toBeInTheDocument()
  })

  it('removes a chart from the dashboard while editing', async () => {
    show()
    await userEvent.click(await screen.findByRole('button', { name: 'Edit layout' }))
    const kpi = screen.getByRole('group', { name: 'Total revenue' })
    await userEvent.click(within(kpi).getByRole('button', { name: 'Remove Total revenue' }))
    expect(screen.getByText('This dashboard has no charts yet.')).toBeInTheDocument()
  })

  it('viewers cannot edit', async () => {
    roles = ['VIEWER']
    show()
    expect(await screen.findByRole('heading', { name: 'Sales' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Edit layout' })).not.toBeInTheDocument()
    roles = ['ANALYST']
  })
})
