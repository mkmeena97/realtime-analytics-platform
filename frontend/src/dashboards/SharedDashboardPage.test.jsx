import { describe, expect, it, vi } from 'vitest'
import { render, screen } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import SharedDashboardPage from './SharedDashboardPage.jsx'

vi.mock('../auth/AuthContext.jsx', () => ({ useAuth: () => ({ user: { name: 'Bob', roles: ['VIEWER'] } }) }))
vi.mock('../charts/ChartView.jsx', () => ({ default: ({ dataUrl }) => <div data-testid="chart">{dataUrl}</div> }))

let response = () => Promise.resolve({
  data: {
    id: 'd1', name: 'Board pack', description: null, version: 1,
    widgets: [{ id: 'w1', chartId: 'c1', x: 0, y: 0, w: 6, h: 4 }],
    charts: [{ id: 'c1', name: 'Revenue', type: 'BAR', dataSourceId: 's1', config: {} }],
  },
})
vi.mock('../api/client.js', () => ({ default: { get: () => response() }, logout: () => {} }))

const show = () => render(
  <MemoryRouter initialEntries={['/shared/d1']}>
    <Routes><Route path="/shared/:id" element={<SharedDashboardPage />} /></Routes>
  </MemoryRouter>,
)

describe('SharedDashboardPage', () => {
  it('shows a shared dashboard read-only, loading data through the share', async () => {
    show()
    expect(await screen.findByRole('heading', { name: 'Board pack' })).toBeInTheDocument()
    expect(screen.getByText('Shared with you · view only')).toBeInTheDocument()
    expect(screen.getByTestId('chart')).toHaveTextContent('/dashboards/shared/d1/widgets/w1/data')
    expect(screen.queryByRole('button', { name: /Edit|Share|Move/ })).not.toBeInTheDocument()
  })

  it('says so when the dashboard is no longer shared', async () => {
    response = () => Promise.reject(Object.assign(new Error('404'), { response: { status: 404 } }))
    show()
    expect(await screen.findByText(/not shared with you/)).toBeInTheDocument()
  })
})
