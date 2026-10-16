import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter } from 'react-router-dom'
import { CssBaseline, InitColorSchemeScript, ThemeProvider } from '@mui/material'
import App from './App.jsx'
import { AuthProvider } from './auth/AuthContext.jsx'

import { MODE_STORAGE_KEY, theme } from './theme/theme.js'

createRoot(document.getElementById('root')).render(
  <StrictMode>
    <InitColorSchemeScript attribute="data" modeStorageKey={MODE_STORAGE_KEY} defaultMode="system" />
    <ThemeProvider theme={theme} defaultMode="system" modeStorageKey={MODE_STORAGE_KEY}>
      <CssBaseline />
      <BrowserRouter>
        <AuthProvider>
          <App />
        </AuthProvider>
      </BrowserRouter>
    </ThemeProvider>
  </StrictMode>,
)
