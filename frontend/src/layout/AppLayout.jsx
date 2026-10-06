import { Link as RouterLink } from 'react-router-dom'
import { AppBar, Box, Button, Container, Link, Toolbar, Typography } from '@mui/material'
import { logout } from '../api/client.js'
import { useAuth } from '../auth/AuthContext.jsx'

/** Top bar and page frame shared by every signed-in page. */
export default function AppLayout({ children, maxWidth = 'lg' }) {
  const { user } = useAuth()
  return (
    <Box>
      <AppBar position="static">
        <Toolbar>
          <Link component={RouterLink} to="/" color="inherit" underline="none" variant="h6" sx={{ flexGrow: 1 }}>
            Analytics Platform
          </Link>
          <Typography sx={{ mr: 2 }}>{user.name}</Typography>
          <Button color="inherit" onClick={logout}>Log out</Button>
        </Toolbar>
      </AppBar>
      <Container maxWidth={maxWidth} sx={{ py: 4 }}>{children}</Container>
    </Box>
  )
}
