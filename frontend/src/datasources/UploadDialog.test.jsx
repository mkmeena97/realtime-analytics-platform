import { describe, expect, it, vi } from 'vitest'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import UploadDialog from './UploadDialog.jsx'

let postImpl = () => new Promise(() => {})
const posts = []
vi.mock('../api/client.js', () => ({
  default: {
    post: (url, body, config) => { posts.push({ url, body, config }); return postImpl(url, body, config) },
  },
}))

const csv = () => new File(['region,amount\nNorth,1\n'], 'sales.csv', { type: 'text/csv' })

describe('UploadDialog', () => {
  it('discards the original by default and explains what that means', async () => {
    postImpl = () => Promise.resolve({ data: { id: '1', name: 'sales' } })
    const onUploaded = vi.fn()
    render(<UploadDialog open onClose={() => {}} onUploaded={onUploaded} />)

    expect(screen.getByLabelText(/keep a copy of the original file/i)).not.toBeChecked()
    expect(screen.getByText(/will not be able to download the original/i)).toBeInTheDocument()

    await userEvent.upload(screen.getByTestId('file-input'), csv())
    expect(screen.getByLabelText('Name')).toHaveValue('sales')
    await userEvent.click(screen.getByRole('button', { name: 'Upload' }))

    await waitFor(() => expect(onUploaded).toHaveBeenCalled())
    const sent = posts.at(-1)
    expect(sent.url).toBe('/datasources/upload')
    expect(sent.body.get('keepOriginal')).toBe('false')
    expect(sent.body.get('file').name).toBe('sales.csv')
    expect(sent.body.has('sheet')).toBe(false)
  })

  it('sends the keep-original choice when the user ticks it', async () => {
    postImpl = () => Promise.resolve({ data: { id: '2', name: 'sales' } })
    render(<UploadDialog open onClose={() => {}} onUploaded={() => {}} />)

    await userEvent.upload(screen.getByTestId('file-input'), csv())
    await userEvent.click(screen.getByLabelText(/keep a copy of the original file/i))
    expect(screen.getByText(/download it later, or discard it at any time/i)).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Upload' }))

    await waitFor(() => expect(posts.at(-1).body.get('keepOriginal')).toBe('true'))
  })

  it('asks for a sheet only for Excel files', async () => {
    render(<UploadDialog open onClose={() => {}} onUploaded={() => {}} />)
    expect(screen.queryByLabelText('Sheet')).not.toBeInTheDocument()

    await userEvent.upload(screen.getByTestId('file-input'),
      new File(['PK'], 'report.xlsx', { type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' }))
    expect(screen.getByLabelText('Sheet')).toBeInTheDocument()
  })

  it('asks which table to read from Word and Markdown files', async () => {
    postImpl = () => Promise.resolve({ data: { id: '3', name: 'report' } })
    render(<UploadDialog open onClose={() => {}} onUploaded={() => {}} />)

    await userEvent.upload(screen.getByTestId('file-input'),
      new File(['| a | b |\n|---|---|\n| 1 | 2 |\n'], 'report.md', { type: 'text/markdown' }))
    expect(screen.queryByLabelText('Sheet')).not.toBeInTheDocument()
    await userEvent.type(screen.getByLabelText('Table'), '2x')
    await userEvent.click(screen.getByRole('button', { name: 'Upload' }))

    await waitFor(() => expect(posts.at(-1).body.get('table')).toBe('2'))
  })

  it('shows the reason when the server rejects the file', async () => {
    postImpl = () => Promise.reject(Object.assign(new Error('422'), {
      response: { status: 422, data: { detail: 'The file content does not match its .xlsx extension.' } },
    }))
    render(<UploadDialog open onClose={() => {}} onUploaded={() => {}} />)

    await userEvent.upload(screen.getByTestId('file-input'), csv())
    await userEvent.click(screen.getByRole('button', { name: 'Upload' }))

    expect(await screen.findByText('The file content does not match its .xlsx extension.')).toBeInTheDocument()
  })
})
