import { describe, expect, it, vi } from 'vitest'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import LoginPage from './LoginPage.jsx'

const login = vi.fn()
vi.mock('../auth/AuthContext.jsx', () => ({
  useAuth: () => ({ user: null, login }),
}))

const renderPage = () => render(<MemoryRouter><LoginPage /></MemoryRouter>)

describe('LoginPage', () => {
  it('sends the email and password to login', async () => {
    login.mockResolvedValueOnce({ name: 'Admin' })
    renderPage()
    await userEvent.type(screen.getByLabelText(/email/i), 'admin@example.com')
    await userEvent.type(screen.getByLabelText(/password/i), 'a-long-password')
    await userEvent.click(screen.getByRole('button', { name: /sign in/i }))
    expect(login).toHaveBeenCalledWith('admin@example.com', 'a-long-password')
  })

  it('shows an error for wrong credentials', async () => {
    login.mockRejectedValueOnce({ response: { status: 401 } })
    renderPage()
    await userEvent.type(screen.getByLabelText(/email/i), 'admin@example.com')
    await userEvent.type(screen.getByLabelText(/password/i), 'wrong-password')
    await userEvent.click(screen.getByRole('button', { name: /sign in/i }))
    expect(await screen.findByText('Invalid email or password.')).toBeInTheDocument()
  })
})
