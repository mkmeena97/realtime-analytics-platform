import { describe, expect, it, vi } from 'vitest'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import ShareDialog from './ShareDialog.jsx'

const calls = []
vi.mock('../api/client.js', () => ({
  default: {
    get: () => Promise.resolve({ data: [{ recipientId: 'u1', email: 'bob@example.com', name: 'Bob Builder' }] }),
    post: (url, body) => {
      calls.push({ method: 'post', url, body })
      if (body.email === 'nobody@example.com') {
        return Promise.reject(Object.assign(new Error('422'), {
          response: { status: 422, data: { detail: 'No user with this email address. Ask an Admin to invite them first.' } },
        }))
      }
      return Promise.resolve({ data: { recipientId: 'u2', email: body.email, name: 'Carol' } })
    },
    delete: (url) => { calls.push({ method: 'delete', url }); return Promise.resolve({}) },
  },
}))

describe('ShareDialog', () => {
  it('lists, adds and removes people', async () => {
    render(<ShareDialog open dashboard={{ id: 'd1', name: 'Sales' }} onClose={() => {}} />)

    expect(await screen.findByText('Bob Builder')).toBeInTheDocument()
    await userEvent.type(screen.getByLabelText('Email address'), 'carol@example.com')
    await userEvent.click(screen.getByRole('button', { name: 'Share' }))
    expect(await screen.findByText('Carol')).toBeInTheDocument()
    expect(calls.at(-1)).toEqual({ method: 'post', url: '/dashboards/d1/shares', body: { email: 'carol@example.com' } })

    await userEvent.click(screen.getByRole('button', { name: 'Stop sharing with bob@example.com' }))
    await waitFor(() => expect(screen.queryByText('Bob Builder')).not.toBeInTheDocument())
    expect(calls.at(-1)).toEqual({ method: 'delete', url: '/dashboards/d1/shares/u1' })
  })

  it('explains when there is no such user', async () => {
    render(<ShareDialog open dashboard={{ id: 'd1', name: 'Sales' }} onClose={() => {}} />)
    await screen.findByText('Bob Builder')

    await userEvent.type(screen.getByLabelText('Email address'), 'nobody@example.com')
    await userEvent.click(screen.getByRole('button', { name: 'Share' }))

    expect(await screen.findByText(/Ask an Admin to invite them first/)).toBeInTheDocument()
  })
})
