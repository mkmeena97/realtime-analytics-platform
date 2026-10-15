import { beforeEach, describe, expect, it, vi } from 'vitest'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import ChartBuilderPage, { adaptToType, defaultConfig } from './ChartBuilderPage.jsx'

vi.mock('../auth/AuthContext.jsx', () => ({
  useAuth: () => ({ user: { name: 'Ada Admin', roles: ['ADMIN'] } }),
}))
// Canvas drawing is not available in tests; the option passed to the chart is what matters.
vi.mock('./EChart.jsx', () => ({
  default: ({ option }) => <div data-testid="echart" data-series={option.series.length} />,
}))

const COLUMNS = [
  { name: 'region', type: 'TEXT' },
  { name: 'order_date', type: 'DATE' },
  { name: 'revenue', type: 'DECIMAL' },
]

const posts = []
vi.mock('../api/client.js', () => ({
  default: {
    get: (url) => {
      if (url === '/datasources') return Promise.resolve({ data: [{ id: 's1', name: 'Sales', status: 'READY' }] })
      if (url === '/datasources/s1') return Promise.resolve({ data: { id: 's1', name: 'Sales', columns: COLUMNS } })
      return Promise.reject(new Error(`unexpected ${url}`))
    },
    post: (url, body) => {
      posts.push({ url, body })
      if (url.endsWith('/aggregate')) {
        const kpi = !body.dimension
        return Promise.resolve({
          data: {
            dimension: kpi ? null : { column: 'region', type: 'TEXT' },
            measures: [{ label: 'Total revenue' }],
            rows: kpi ? [[53025]] : [['North', 13650], ['South', 12862.5]],
            totalGroups: kpi ? 1 : 2,
            truncated: false,
          },
        })
      }
      return Promise.resolve({ data: { id: 'c1' } })
    },
    put: vi.fn(),
    delete: vi.fn(),
  },
  logout: vi.fn(),
}))

const renderNew = () => render(
  <MemoryRouter initialEntries={['/charts/new?source=s1']}>
    <Routes>
      <Route path="/charts/new" element={<ChartBuilderPage />} />
      <Route path="/charts" element={<p>Charts list</p>} />
    </Routes>
  </MemoryRouter>,
)

describe('ChartBuilderPage', () => {
  beforeEach(() => { posts.length = 0 })

  it('starts with a sensible chart and a live preview', async () => {
    renderNew()

    expect(await screen.findByLabelText('Chart name')).toHaveValue('Sales chart')
    expect(screen.getByLabelText('Group by')).toHaveTextContent('region')
    expect(await screen.findByTestId('echart')).toBeInTheDocument()
    const aggregate = posts.find((p) => p.url === '/analytics/sources/s1/aggregate')
    expect(aggregate.body).toMatchObject({
      dimension: { column: 'region', granularity: null },
      measures: [{ column: 'revenue', aggregation: 'SUM' }],
      sort: 'VALUE_DESC',
      limit: 20,
    })
  })

  it('switching to a KPI card drops the grouping and saves a drawable chart', async () => {
    renderNew()
    await screen.findByTestId('echart')

    await userEvent.click(screen.getByRole('button', { name: 'KPI card' }))
    expect(screen.queryByLabelText('Group by')).not.toBeInTheDocument()
    expect(await screen.findByText('53,025')).toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: 'Save chart' }))

    expect(await screen.findByText('Charts list')).toBeInTheDocument()
    const saved = posts.find((p) => p.url === '/charts')
    expect(saved.body).toMatchObject({
      name: 'Sales chart', dataSourceId: 's1', type: 'KPI',
      config: { dimension: null, measures: [{ column: 'revenue', aggregation: 'SUM' }] },
    })
  })

  it('only offers calculations that suit the chosen column', async () => {
    renderNew()
    await screen.findByTestId('echart')

    const valueRow = screen.getByLabelText('Of').closest('.MuiStack-root')
    await userEvent.click(within(valueRow).getByLabelText('Of'))
    await userEvent.click(screen.getByRole('option', { name: 'region' }))

    await waitFor(() => expect(within(valueRow).getByLabelText('Calculate')).toHaveTextContent('Count'))
    await userEvent.click(within(valueRow).getByLabelText('Calculate'))
    expect(screen.queryByRole('option', { name: 'Total' })).not.toBeInTheDocument()
    expect(screen.getByRole('option', { name: 'Distinct count' })).toBeInTheDocument()
  })
})

describe('chart settings helpers', () => {
  it('groups dates by month in time order by default', () => {
    const config = defaultConfig([{ name: 'order_date', type: 'DATE' }, { name: 'qty', type: 'INTEGER' }])
    expect(config.dimension).toEqual({ column: 'order_date', granularity: 'MONTH' })
    expect(config.sort).toBe('LABEL_ASC')
    expect(config.measures).toEqual([{ column: 'qty', aggregation: 'SUM' }])
  })

  it('counts rows when there is no number column', () => {
    expect(defaultConfig([{ name: 'name', type: 'TEXT' }]).measures).toEqual([{ column: null, aggregation: 'COUNT' }])
  })

  it('keeps one value for pie charts and restores grouping when leaving KPI', () => {
    const two = { ...defaultConfig(COLUMNS), measures: [{ aggregation: 'COUNT' }, { column: 'revenue', aggregation: 'SUM' }] }
    expect(adaptToType('PIE', two, COLUMNS).measures).toHaveLength(1)
    const kpi = adaptToType('KPI', two, COLUMNS)
    expect(kpi.dimension).toBeNull()
    expect(adaptToType('BAR', kpi, COLUMNS).dimension.column).toBe('region')
  })

  it('gives a scatter chart two values and drops a series split where it does not apply', () => {
    const split = { ...defaultConfig(COLUMNS), breakdown: { column: 'channel' } }
    const scatter = adaptToType('SCATTER', split, COLUMNS)
    expect(scatter.measures).toHaveLength(2)
    expect(scatter.breakdown).toBeNull()
    expect(adaptToType('AREA', split, COLUMNS).breakdown).toEqual({ column: 'channel' })
  })
})
