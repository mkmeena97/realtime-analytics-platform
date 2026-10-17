import { describe, expect, it, vi } from 'vitest'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import DataSourceListComponent from './DataSourceList.jsx'

const DataSourceList = (props) => <MemoryRouter><DataSourceListComponent {...props} /></MemoryRouter>

const deleted = []
const posted = []
vi.mock('../api/client.js', () => ({
  default: {
    post: (url) => { posted.push(url); return Promise.resolve({}) },
    get: () => Promise.resolve({ data: { columns: [{ name: 'region', type: 'TEXT' }, { name: 'amount', type: 'DECIMAL' }] } }),
    delete: (url) => { deleted.push(url); return Promise.resolve({}) },
  },
}))

const ready = {
  id: 'a1', name: 'Sales 2026', status: 'READY', format: 'CSV', sizeBytes: 2048, rowCount: 1500, originalAvailable: true,
}
const failed = { id: 'b2', name: 'Broken', status: 'FAILED', format: 'JSON', errorMessage: 'The file is not valid JSON.' }
const pending = { id: 'c3', name: 'Big file', status: 'PENDING', format: 'EXCEL', sizeBytes: 5 * 1024 * 1024 }

const apiReady = {
  id: 'd4', name: 'Orders API', type: 'API', status: 'READY', rowCount: 42, refreshIntervalSeconds: 300,
  lastRefreshAt: new Date().toISOString(), lastChangedAt: new Date().toISOString(),
  lastRefreshStatus: 'FAILED', lastRefreshError: 'The API had an error (HTTP 503).',
}

describe('DataSourceList', () => {
  it('shows the refresh schedule of an API and a failed refresh', () => {
    render(<DataSourceList sources={[apiReady]} canEdit onChanged={() => {}} />)

    expect(screen.getByText(/Refreshes every 5 minutes, last checked just now/)).toBeInTheDocument()
    expect(screen.getByText('42')).toBeInTheDocument()
    expect(screen.getByText('Refresh failed')).toBeInTheDocument()
    expect(screen.getByText(/Last refresh failed: The API had an error \(HTTP 503\)/)).toBeInTheDocument()
  })

  it('refreshes an API on request and opens its connection for editing', async () => {
    const onChanged = vi.fn()
    const onEditApi = vi.fn()
    render(<DataSourceList sources={[apiReady]} canEdit onChanged={onChanged} onEditApi={onEditApi} />)

    await userEvent.click(screen.getByRole('button', { name: 'Actions for Orders API' }))
    await userEvent.click(screen.getByRole('menuitem', { name: 'Refresh now' }))
    await waitFor(() => expect(posted).toEqual(['/datasources/d4/refresh']))
    expect(onChanged).toHaveBeenCalled()

    await userEvent.click(screen.getByRole('button', { name: 'Actions for Orders API' }))
    await userEvent.click(screen.getByRole('menuitem', { name: 'Edit connection…' }))
    expect(onEditApi).toHaveBeenCalledWith(apiReady)
  })

  it('shows status, size, rows and failure reasons', () => {
    render(<DataSourceList sources={[ready, failed, pending]} canEdit onChanged={() => {}} />)

    expect(screen.getByText('1,500')).toBeInTheDocument()
    expect(screen.getByText('2.0 KB')).toBeInTheDocument()
    expect(screen.getByText('Original file kept')).toBeInTheDocument()
    expect(screen.getByText('Ready')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Sales 2026' })).toHaveAttribute('href', '/sources/a1')
    expect(screen.queryByRole('link', { name: 'Broken' })).not.toBeInTheDocument()
    expect(screen.getByText('The file is not valid JSON.')).toBeInTheDocument()
    expect(screen.getByText('Processing')).toBeInTheDocument()
  })

  it('offers download and discard for a kept original, and confirms before discarding', async () => {
    const onChanged = vi.fn()
    render(<DataSourceList sources={[ready]} canEdit onChanged={onChanged} />)

    await userEvent.click(screen.getByRole('button', { name: 'Actions for Sales 2026' }))
    expect(screen.getByRole('menuitem', { name: 'Open table' })).toHaveAttribute('href', '/sources/a1')
    expect(screen.getByRole('menuitem', { name: 'Download original' })).toHaveAttribute('href', '/api/datasources/a1/original')
    await userEvent.click(screen.getByRole('menuitem', { name: /discard original/i }))

    expect(screen.getByText(/permanently deleted and cannot be downloaded again/i)).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Discard original' }))

    await waitFor(() => expect(onChanged).toHaveBeenCalled())
    expect(deleted.at(-1)).toBe('/datasources/a1/original')
  })

  it('shows the detected columns', async () => {
    render(<DataSourceList sources={[ready]} canEdit onChanged={() => {}} />)

    await userEvent.click(screen.getByRole('button', { name: 'Actions for Sales 2026' }))
    await userEvent.click(screen.getByRole('menuitem', { name: 'View columns' }))

    expect(await screen.findByText('amount')).toBeInTheDocument()
    expect(screen.getByText('DECIMAL')).toBeInTheDocument()
  })

  it('viewers can download but not discard or delete', async () => {
    render(<DataSourceList sources={[ready]} canEdit={false} onChanged={() => {}} />)

    await userEvent.click(screen.getByRole('button', { name: 'Actions for Sales 2026' }))
    expect(screen.getByRole('menuitem', { name: 'Download original' })).toBeInTheDocument()
    expect(screen.queryByRole('menuitem', { name: /discard/i })).not.toBeInTheDocument()
    expect(screen.queryByRole('menuitem', { name: /delete/i })).not.toBeInTheDocument()
  })
})
