import { describe, expect, it, vi } from 'vitest'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom'
import DashboardsPage from './DashboardsPage.jsx'

vi.mock('../auth/AuthContext.jsx', () => ({ useAuth: () => ({ user: { name: 'Ada', roles: ['ANALYST'] } }) }))

const posts = []
vi.mock('../api/client.js', () => ({
  default: {
    get: (url) => Promise.resolve({
      data: url === '/dashboards/shared'
        ? [{ id: 'd9', name: 'Board pack', widgetCount: 1, sharedBy: 'Alice Admin', updatedAt: new Date().toISOString() }]
        : [{ id: 'd1', name: 'Sales', description: 'Weekly numbers', widgetCount: 3, updatedAt: new Date().toISOString() }],
    }),
    post: (url, body) => { posts.push({ url, body }); return Promise.resolve({ data: { id: 'd2', name: body.name } }) },
    delete: () => Promise.resolve({}),
  },
  logout: () => {},
}))

function Where() {
  const location = useLocation()
  return <div data-testid="where">{location.pathname + location.search}</div>
}

describe('DashboardsPage', () => {
  it('lists dashboards and creates a new one, then opens it for editing', async () => {
    render(
      <MemoryRouter initialEntries={['/dashboards']}>
        <Routes>
          <Route path="/dashboards" element={<DashboardsPage />} />
          <Route path="*" element={<Where />} />
        </Routes>
      </MemoryRouter>,
    )

    expect(await screen.findByText('Sales')).toBeInTheDocument()
    expect(screen.getByText(/3 charts · updated just now/)).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Shared with me' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: /Board pack/ })).toHaveAttribute('href', '/shared/d9')
    expect(screen.getByText(/Shared by Alice Admin · 1 chart/)).toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: 'New dashboard' }))
    await userEvent.type(screen.getByLabelText(/Name/), 'Marketing')
    await userEvent.click(screen.getByRole('button', { name: 'Create' }))

    await waitFor(() => expect(screen.getByTestId('where')).toHaveTextContent('/dashboards/d2?edit=1'))
    expect(posts[0]).toEqual({ url: '/dashboards', body: { name: 'Marketing', description: null, widgets: [] } })
  })
})
