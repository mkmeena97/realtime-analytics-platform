import { createTheme } from '@mui/material'

/**
 * The app's light and dark looks. The mode is chosen by the user (Light, Dark, or Match my device)
 * and stored in this browser by MUI; CSS variables let the whole page switch without a reload.
 */
export const theme = createTheme({
  cssVariables: { colorSchemeSelector: 'data' },
  colorSchemes: {
    light: { palette: { background: { default: '#f7f7f5' } } },
    dark: { palette: { background: { default: '#121212', paper: '#1e1e1e' } } },
  },
})

/** Where MUI remembers the choice (also read by the startup script, to avoid a flash). */
export const MODE_STORAGE_KEY = 'analytics-theme-mode'
