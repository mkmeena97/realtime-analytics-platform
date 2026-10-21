import { beforeEach, describe, expect, it, vi } from 'vitest'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import ReportsPage from './ReportsPage.jsx'

let roles = ['ANALYST']
vi.mock('../auth/AuthContext.jsx', () => ({ useAuth: () => ({ user: { name: 'Ada', email: 'ada@example.com', roles } }) }))

const report = {
  id: 'r1', dashboardId: 'd1', dashboardName: 'Sales overview', frequency: 'WEEKLY', time: '09:00', dayOfWeek: 1,
  dayOfMonth: null, timeZone: 'Asia/Kolkata', scheduleText: 'Every Monday at 09:00 (Asia/Kolkata)',
  recipients: ['ada@example.com', 'bob@example.com'], note: null, enabled: true,
  nextRunAt: '2026-10-26T03:30:00Z', lastRunAt: '2026-10-19T03:30:00Z', lastStatus: 'SENT', lastError: null, version: 2,
}

const calls = []
const bodies = {}
let reports = [report]
vi.mock('../api/client.js', () => ({
  default: {
    get: (url) => {
      calls.push(url)
      const data = {
        '/reports': reports,
        '/dashboards': [{ id: 'd1', name: 'Sales overview' }, { id: 'd2', name: 'Marketing' }],
        '/reports/r1/runs': [{ id: 'x', startedAt: '2026-10-19T03:30:00Z', status: 'SENT', manual: false, recipientCount: 2 }],
      }[url]
      return Promise.resolve({ data })
    },
    post: (url, body, config) => {
      calls.push(`POST ${url}${config?.params ? `?to=${config.params.to}` : ''}`)
      bodies[url] = body
      if (url === '/reports') return Promise.resolve({ data: { ...report, ...body, id: 'r2' } })
      return Promise.resolve({ data: { status: 'SENT', recipientCount: 1 } })
    },
    put: (url, body) => { calls.push(`PUT ${url}`); bodies[url] = body; return Promise.resolve({ data: { ...report, ...body } }) },
    delete: (url) => { calls.push(`DELETE ${url}`); return Promise.resolve({}) },
  },
  logout: () => {},
}))

const show = (path = '/reports') => render(<MemoryRouter initialEntries={[path]}><ReportsPage /></MemoryRouter>)

describe('ReportsPage', () => {
  beforeEach(() => { roles = ['ANALYST']; calls.length = 0; reports = [report] })

  it('lists reports with when they go out and to whom', async () => {
    show()
    const table = await screen.findByRole('table', { name: 'Your reports' })
    expect(within(table).getByText('Sales overview')).toBeInTheDocument()
    expect(within(table).getByText('Every Monday at 09:00 (Asia/Kolkata)')).toBeInTheDocument()
    expect(within(table).getByText('ada@example.com and 1 more')).toBeInTheDocument()
    expect(within(table).getByText('Sent')).toBeInTheDocument()

    await userEvent.click(within(table).getByText('Sales overview'))
    expect(await screen.findByText('Recent sends')).toBeInTheDocument()
    expect(calls).toContain('/reports/r1/runs')
  })

  it('schedules a dashboard from its page, to me and a colleague', async () => {
    reports = []
    show('/reports?new=1&dashboard=d2')
    const dialog = await screen.findByRole('dialog')
    await waitFor(() => expect(within(dialog).getByRole('combobox', { name: /Dashboard/ })).toHaveTextContent('Marketing'))
    expect(within(dialog).getByText('ada@example.com')).toBeInTheDocument()

    const input = within(dialog).getByLabelText('Add email addresses')
    await userEvent.type(input, 'not-an-address{Enter}')
    expect(within(dialog).getByText('This is not an email address.')).toBeInTheDocument()
    expect(within(dialog).getByRole('button', { name: 'Schedule report' })).toBeDisabled()
    await userEvent.clear(input)
    await userEvent.type(input, 'Bob@Example.com{Enter}')
    expect(within(dialog).getByText('bob@example.com')).toBeInTheDocument()
    expect(within(dialog).getByText(/everyone on this list sees them/)).toBeInTheDocument()

    await userEvent.click(within(dialog).getByRole('button', { name: 'Schedule report' }))
    await waitFor(() => expect(calls).toContain('POST /reports'))
    expect(bodies['/reports']).toMatchObject({
      dashboardId: 'd2', frequency: 'WEEKLY', dayOfWeek: 1, dayOfMonth: null, time: '09:00',
      recipients: ['ada@example.com', 'bob@example.com'],
    })
  })

  it('sends a test to me and turns a report off', async () => {
    show()
    await userEvent.click(await screen.findByRole('button', { name: 'Options for Sales overview report' }))
    await userEvent.click(screen.getByRole('menuitem', { name: 'Send me a test' }))
    await waitFor(() => expect(calls).toContain('POST /reports/r1/send?to=me'))
    expect(await screen.findByText('Test sent to ada@example.com.')).toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: 'Options for Sales overview report' }))
    await userEvent.click(screen.getByRole('menuitem', { name: 'Turn off' }))
    await waitFor(() => expect(calls).toContain('PUT /reports/r1'))
    expect(bodies['/reports/r1']).toMatchObject({ enabled: false, version: 2, dayOfWeek: 1 })
  })

  it('tells viewers that reports are for analysts', () => {
    roles = ['VIEWER']
    show()
    expect(screen.getByText(/available to Analysts and Admins/)).toBeInTheDocument()
    expect(calls).toHaveLength(0)
  })
})
