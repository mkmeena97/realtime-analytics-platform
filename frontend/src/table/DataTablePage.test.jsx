import { describe, expect, it, vi, beforeEach } from 'vitest'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import DataTablePage from './DataTablePage.jsx'

vi.mock('../auth/AuthContext.jsx', () => ({
  useAuth: () => ({ user: { name: 'Ada Admin', roles: ['ADMIN'] } }),
}))

const requests = []
let reply = () => Promise.resolve({ data: page() })
vi.mock('../api/client.js', () => ({
  default: {
    post: (url, body) => { requests.push({ url, body }); return reply(url, body) },
    request: (config) => {
      requests.push({ url: config.url, body: config.data, params: config.params })
      return Promise.resolve({
        data: new Blob(['a,b']),
        headers: { 'content-disposition': "attachment; filename*=UTF-8''Sales%202026%202026-10-21.csv", 'x-export-truncated': 'false' },
      })
    },
  },
  logout: vi.fn(),
}))

const COLUMNS = [
  { name: 'region', type: 'TEXT' },
  { name: 'revenue', type: 'DECIMAL' },
  { name: 'delivered', type: 'BOOLEAN' },
]

function page(overrides = {}) {
  return {
    sourceId: 's1', sourceName: 'Sales 2026', columns: COLUMNS,
    rows: [['North', 1200.5, true], [null, 80, false]],
    page: 0, size: 50, totalRows: 2, sourceRows: 500, ...overrides,
  }
}

const renderPage = () => render(
  <MemoryRouter initialEntries={['/sources/s1']}>
    <Routes><Route path="/sources/:id" element={<DataTablePage />} /></Routes>
  </MemoryRouter>,
)

const lastBody = () => requests.at(-1).body

describe('DataTablePage', () => {
  beforeEach(() => {
    requests.length = 0
    reply = () => Promise.resolve({ data: page() })
  })

  it('loads the first page and shows rows with readable values', async () => {
    renderPage()

    expect(await screen.findByRole('heading', { name: 'Sales 2026' })).toBeInTheDocument()
    expect(requests[0].url).toBe('/analytics/sources/s1/rows')
    expect(requests[0].body).toEqual({ page: 0, size: 50, sort: [], search: null, filters: [] })
    const table = screen.getByRole('table')
    expect(within(table).getByText('North')).toBeInTheDocument()
    expect(within(table).getByText('Yes')).toBeInTheDocument()
    expect(within(table).getByText('—')).toBeInTheDocument()
  })

  it('sorts ascending, then descending, then not at all', async () => {
    renderPage()
    await screen.findByRole('heading', { name: 'Sales 2026' })

    await userEvent.click(screen.getByRole('button', { name: 'revenue' }))
    await waitFor(() => expect(lastBody().sort).toEqual([{ column: 'revenue', direction: 'ASC' }]))
    await userEvent.click(screen.getByRole('button', { name: 'revenue' }))
    await waitFor(() => expect(lastBody().sort).toEqual([{ column: 'revenue', direction: 'DESC' }]))
    await userEvent.click(screen.getByRole('button', { name: 'revenue' }))
    await waitFor(() => expect(lastBody().sort).toEqual([]))
  })

  it('searches after the user stops typing and shows how much was filtered', async () => {
    reply = (url, body) => Promise.resolve({ data: page(body.search ? { totalRows: 1, rows: [['North', 1200.5, true]] } : {}) })
    renderPage()
    await screen.findByRole('heading', { name: 'Sales 2026' })

    await userEvent.type(screen.getByLabelText('Search all columns'), 'north')

    await waitFor(() => expect(lastBody().search).toBe('north'))
    expect(requests.filter((r) => r.body.search === 'nort')).toHaveLength(0)
    expect(await screen.findByText(/filtered from 500/)).toBeInTheDocument()
  })

  it('adds a type-aware filter and removes it again', async () => {
    renderPage()
    await screen.findByRole('heading', { name: 'Sales 2026' })

    await userEvent.click(screen.getByRole('button', { name: 'Add filter' }))
    const dialog = screen.getByRole('dialog')
    await userEvent.click(within(dialog).getByLabelText('Column'))
    await userEvent.click(screen.getByRole('option', { name: 'revenue' }))
    await userEvent.click(within(dialog).getByLabelText('Condition'))
    await userEvent.click(screen.getByRole('option', { name: 'at least' }))
    await userEvent.type(within(dialog).getByLabelText('Value'), '500')
    await userEvent.click(within(dialog).getByRole('button', { name: 'Add filter' }))

    await waitFor(() => expect(lastBody().filters).toEqual([{ column: 'revenue', operator: 'GTE', value: '500' }]))
    const chip = screen.getByText('revenue at least 500')
    expect(chip).toBeInTheDocument()

    await userEvent.click(within(chip.closest('.MuiChip-root')).getByTestId('CancelIcon'))
    await waitFor(() => expect(lastBody().filters).toEqual([]))
  })

  it('shows the reason when the server refuses a query', async () => {
    reply = () => Promise.reject(Object.assign(new Error('409'), {
      response: { status: 409, data: { detail: 'This data source is still being processed. Try again in a moment.' } },
    }))
    renderPage()

    expect(await screen.findByText('This data source is still being processed. Try again in a moment.')).toBeInTheDocument()
  })

  it('downloads the rows that match the search and filters', async () => {
    URL.createObjectURL = vi.fn(() => 'blob:x')
    URL.revokeObjectURL = vi.fn()
    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {})
    renderPage()
    await screen.findByRole('heading', { name: 'Sales 2026' })
    await userEvent.type(screen.getByLabelText('Search all columns'), 'North')
    await waitFor(() => expect(lastBody().search).toBe('North'))

    await userEvent.click(screen.getByRole('button', { name: 'Download' }))
    await userEvent.click(screen.getByRole('menuitem', { name: /Excel/ }))
    await waitFor(() => expect(click).toHaveBeenCalled())
    const exported = requests.find((r) => r.url === '/analytics/sources/s1/rows/export')
    expect(exported.params).toEqual({ format: 'xlsx' })
    expect(exported.body).toEqual({ sort: [], search: 'North', filters: [] })
    click.mockRestore()
  })
})
