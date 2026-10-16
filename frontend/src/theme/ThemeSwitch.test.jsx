import { beforeAll, describe, expect, it, vi } from 'vitest'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { ThemeProvider } from '@mui/material'
import ThemeSwitch from './ThemeSwitch.jsx'
import { MODE_STORAGE_KEY, theme } from './theme.js'
import { useResolvedMode } from './useResolvedMode.js'

beforeAll(() => {
  window.matchMedia = vi.fn().mockImplementation((query) => ({
    matches: false, media: query, addListener: () => {}, removeListener: () => {},
    addEventListener: () => {}, removeEventListener: () => {}, onchange: null, dispatchEvent: () => false,
  }))
})

function Mode() {
  return <span data-testid="mode">{useResolvedMode()}</span>
}

describe('ThemeSwitch', () => {
  it('switches between light, dark and the device setting, and remembers the choice', async () => {
    localStorage.removeItem(MODE_STORAGE_KEY)
    render(
      <ThemeProvider theme={theme} defaultMode="system" modeStorageKey={MODE_STORAGE_KEY}>
        <ThemeSwitch />
        <Mode />
      </ThemeProvider>,
    )

    const button = await screen.findByRole('button', { name: /Theme: Match my device/ })
    expect(screen.getByTestId('mode')).toHaveTextContent('light') // the test device prefers light

    await userEvent.click(button)
    await userEvent.click(screen.getByRole('menuitem', { name: /Dark/ }))

    await waitFor(() => expect(screen.getByRole('button', { name: /Theme: Dark/ })).toBeInTheDocument())
    expect(screen.getByTestId('mode')).toHaveTextContent('dark')
    expect(localStorage.getItem(MODE_STORAGE_KEY)).toBe('dark')
  })

  it('stays out of the way where no theme is set up (e.g. other tests)', () => {
    render(<><ThemeSwitch /><Mode /></>)
    expect(screen.queryByRole('button')).not.toBeInTheDocument()
    expect(screen.getByTestId('mode')).toHaveTextContent('light')
  })
})
