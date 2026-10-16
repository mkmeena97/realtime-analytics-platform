import { Link as RouterLink } from 'react-router-dom'
import { AppBar, Box, Button, Container, Link, Toolbar, Tooltip, Typography } from '@mui/material'
import { logout } from '../api/client.js'
import { useAuth } from '../auth/AuthContext.jsx'
import { useLiveStatus } from '../live/LiveContext.jsx'
import ThemeSwitch from '../theme/ThemeSwitch.jsx'

const LIVE = {
  connected: { label: 'Live', title: 'Charts and tables update as soon as data changes.', color: '#1baf7a' },
  connecting: { label: 'Connecting', title: 'Connecting for live updates…', color: '#eda100' },
  reconnecting: { label: 'Reconnecting', title: 'Live updates paused. Reconnecting…', color: '#eda100' },
}

function LiveIndicator() {
  const status = useLiveStatus()
  const live = LIVE[status]
  if (!live) return null
  return (
    <Tooltip title={live.title}>
      <Box role="status" aria-label={`Live updates: ${live.label}`}
        sx={{ display: 'flex', alignItems: 'center', gap: 0.75, mr: 2, fontSize: 14 }}>
        <Box component="span" sx={{ width: 8, height: 8, borderRadius: '50%', bgcolor: live.color }} />
        {live.label}
      </Box>
    </Tooltip>
  )
}

/** Top bar and page frame shared by every signed-in page. */
export default function AppLayout({ children, maxWidth = 'lg' }) {
  const { user } = useAuth()
  return (
    <Box>
      <AppBar position="static">
        <Toolbar>
          <Link component={RouterLink} to="/" color="inherit" underline="none" variant="h6" sx={{ mr: 3 }}>
            Analytics Platform
          </Link>
          <Box component="nav" aria-label="Main" sx={{ flexGrow: 1, display: 'flex', gap: 1 }}>
            <Button color="inherit" component={RouterLink} to="/">Data sources</Button>
            <Button color="inherit" component={RouterLink} to="/charts">Charts</Button>
            <Button color="inherit" component={RouterLink} to="/dashboards">Dashboards</Button>
          </Box>
          <LiveIndicator />
          <ThemeSwitch />
          <Typography sx={{ mr: 2 }}>{user.name}</Typography>
          <Button color="inherit" onClick={logout}>Log out</Button>
        </Toolbar>
      </AppBar>
      <Container maxWidth={maxWidth} sx={{ py: 4 }}>{children}</Container>
    </Box>
  )
}
