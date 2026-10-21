import { beforeEach, describe, expect, it, vi } from 'vitest'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import ChartView from './ChartView.jsx'

const calls = []
vi.mock('../api/client.js', () => ({
  default: {
    post: (url, body) => {
      calls.push({ url, body })
      const city = body?.dimension?.column === 'city' || body?.path
      return Promise.resolve({
        data: {
          dimension: { column: city ? 'city' : 'region', type: 'TEXT' },
          measures: [{ label: 'Total revenue' }],
          rows: city ? [['Pune', 40], ['Nagpur', 20]] : [['North', 60], ['South', 30]],
          totalGroups: 2, truncated: false,
        },
      })
    },
  },
}))

const config = {
  dimension: { column: 'region' }, measures: [{ column: 'revenue', aggregation: 'SUM' }], filters: [],
  drill: [{ column: 'city' }],
}

describe('ChartView drill-down', () => {
  beforeEach(() => { calls.length = 0 })

  it('shows a clicked group by the next column and goes back up', async () => {
    render(<ChartView sourceId="s1" type="TABLE" config={config} />)
    await userEvent.click(await screen.findByRole('button', { name: 'Show the detail of North' }))
    expect(await screen.findByText('Pune')).toBeInTheDocument()
    expect(calls.at(-1).body.dimension).toEqual({ column: 'city' })
    expect(calls.at(-1).body.filters).toEqual([{ column: 'region', operator: 'EQ', value: 'North' }])

    // At the last level the rows are no longer clickable.
    expect(screen.queryByRole('button', { name: /Show the detail of Pune/ })).not.toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'All region' }))
    expect(await screen.findByText('South')).toBeInTheDocument()
  })

  it('on a shared dashboard sends only the clicked groups', async () => {
    render(<ChartView sourceId="s1" type="TABLE" config={config} dataUrl="/dashboards/shared/d1/widgets/w1/data" />)
    await userEvent.click(await screen.findByRole('button', { name: 'Show the detail of North' }))
    await waitFor(() => expect(calls.at(-1).body).toEqual({ path: ['North'] }))
    expect(calls[0].body).toEqual({})
  })
})
