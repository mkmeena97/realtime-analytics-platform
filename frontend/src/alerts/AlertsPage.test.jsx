import { beforeEach, describe, expect, it, vi } from 'vitest'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import AlertsPage from './AlertsPage.jsx'

let roles = ['ANALYST']
vi.mock('../auth/AuthContext.jsx', () => ({ useAuth: () => ({ user: { name: 'Ada', roles } }) }))
vi.mock('./AlertTrend.jsx', () => ({ default: ({ rule }) => <div data-testid="trend">{rule.name}</div> }))

const rule = {
  id: 'r1', name: 'Revenue too low', dataSourceId: 's1', dataSourceName: 'Sales', column: 'revenue',
  aggregation: 'SUM', metric: 'Total revenue', filters: [], condition: 'BELOW', threshold: 1000,
  conditionText: 'below 1,000', cooldownMinutes: 60, notifyEmail: true, emailTo: 'ada@example.com',
  enabled: true, state: 'TRIGGERED', lastValue: 800, lastTriggeredAt: new Date().toISOString(), version: 3,
}
const event = { id: 'e1', ruleId: 'r1', ruleName: 'Revenue too low', read: false, emailStatus: 'SENT',
  message: 'Revenue too low: Total revenue in Sales is 800, below your limit of 1,000.', triggeredAt: new Date().toISOString() }

const calls = []
const bodies = {}
vi.mock('../api/client.js', () => ({
  default: {
    get: (url) => {
      calls.push(url)
      const data = {
        '/alerts/rules': [rule],
        '/alerts/events': [event],
        '/datasources': [{ id: 's1', name: 'Sales', status: 'READY' }, { id: 's2', name: 'Old', status: 'FAILED' }],
        '/datasources/s1': { id: 's1', columns: [{ name: 'region', type: 'VARCHAR' }, { name: 'revenue', type: 'DOUBLE' }] },
        '/charts/c1': { id: 'c1', name: 'Total revenue', type: 'KPI', dataSourceId: 's1',
          config: { measures: [{ column: 'revenue', aggregation: 'SUM' }], filters: [] } },
      }[url]
      return Promise.resolve({ data })
    },
    post: (url, body) => {
      calls.push(`POST ${url}`)
      bodies[url] = body
      return Promise.resolve({ data: { ...rule, ...body, id: 'r2', state: 'OK', lastValue: 800 } })
    },
    put: (url, body) => { calls.push(`PUT ${url}`); bodies[url] = body; return Promise.resolve({ data: { ...rule, ...body } }) },
    delete: (url) => { calls.push(`DELETE ${url}`); return Promise.resolve({}) },
  },
  logout: () => {},
}))

const show = (path = '/alerts') => render(<MemoryRouter initialEntries={[path]}><AlertsPage /></MemoryRouter>)

describe('AlertsPage', () => {
  beforeEach(() => { roles = ['ANALYST']; calls.length = 0 })

  it('lists alerts with their status and what fired, and marks them read', async () => {
    show()
    const table = await screen.findByRole('table', { name: 'Your alerts' })
    expect(within(table).getByText('Revenue too low')).toBeInTheDocument()
    expect(within(table).getByText('below 1,000')).toBeInTheDocument()
    expect(within(table).getByText('Alerting')).toBeInTheDocument()
    expect(screen.getByText(event.message)).toBeInTheDocument()
    await waitFor(() => expect(calls).toContain('POST /alerts/events/read'))
  })

  it('shows the trend when an alert is opened', async () => {
    show()
    await userEvent.click(await screen.findByText('Revenue too low'))
    expect(screen.getByTestId('trend')).toHaveTextContent('Revenue too low')
    expect(screen.getByText(/email to ada@example.com/)).toBeInTheDocument()
  })

  it('creates an alert from a chart with its number filled in', async () => {
    show('/alerts?new=1&chart=c1')
    const dialog = await screen.findByRole('dialog')
    expect(within(dialog).getByLabelText(/Name/)).toHaveValue('Total revenue')
    await userEvent.type(within(dialog).getByLabelText(/Limit/), '500')
    await userEvent.click(within(dialog).getByRole('button', { name: 'Create alert' }))
    await waitFor(() => expect(calls).toContain('POST /alerts/rules'))
    expect(bodies['/alerts/rules']).toMatchObject({
      name: 'Total revenue', dataSourceId: 's1', column: 'revenue', aggregation: 'SUM', condition: 'ABOVE', threshold: 500,
    })
  })

  it('turns an alert off from its menu', async () => {
    show()
    await userEvent.click(await screen.findByRole('button', { name: 'Options for Revenue too low' }))
    await userEvent.click(screen.getByRole('menuitem', { name: 'Turn off' }))
    await waitFor(() => expect(calls).toContain('PUT /alerts/rules/r1'))
    expect(bodies['/alerts/rules/r1']).toMatchObject({ enabled: false, version: 3, threshold: 1000 })
  })

  it('tells viewers that alerts are for analysts', () => {
    roles = ['VIEWER']
    show()
    expect(screen.getByText(/available to Analysts and Admins/)).toBeInTheDocument()
    expect(calls).toHaveLength(0)
  })
})
