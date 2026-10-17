import { Outlet } from 'react-router-dom'
import { Alert, Box, CircularProgress } from '@mui/material'
import { useAuth } from './AuthContext.jsx'
import { LiveProvider } from '../live/LiveContext.jsx'
import { AlertsProvider } from '../alerts/AlertsContext.jsx'

export default function ProtectedRoute() {
  const { user, error } = useAuth()

  if (error) {
    return (
      <Box sx={{ display: 'grid', placeItems: 'center', minHeight: '100vh', px: 2 }}>
        <Alert severity="error">The service is not reachable right now. Please try again shortly.</Alert>
      </Box>
    )
  }
  if (!user) {
    return (
      <Box sx={{ display: 'grid', placeItems: 'center', minHeight: '100vh' }}>
        <CircularProgress aria-label="Loading" />
      </Box>
    )
  }
  return <LiveProvider><AlertsProvider><Outlet /></AlertsProvider></LiveProvider>
}
