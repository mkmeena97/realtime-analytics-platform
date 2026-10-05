import { useEffect, useState } from 'react'
import { AppBar, Box, Button, Chip, Container, Paper, Toolbar, Typography } from '@mui/material'
import api from '../api/client.js'
import { useAuth } from '../auth/AuthContext.jsx'

export default function HomePage() {
  const { user, logout } = useAuth()
  const [health, setHealth] = useState('checking')

  useEffect(() => {
    api.get('/actuator/health')
      .then((res) => setHealth(res.data.status))
      .catch(() => setHealth('DOWN'))
  }, [])

  return (
    <Box>
      <AppBar position="static">
        <Toolbar>
          <Typography variant="h6" sx={{ flexGrow: 1 }}>Analytics Platform</Typography>
          <Typography sx={{ mr: 2 }}>{user.name}</Typography>
          <Button color="inherit" onClick={logout}>Log out</Button>
        </Toolbar>
      </AppBar>
      <Container sx={{ py: 4 }}>
        <Paper sx={{ p: 3 }}>
          <Typography variant="h5" gutterBottom>Welcome, {user.name}</Typography>
          <Typography gutterBottom>
            Signed in as {user.email} <Chip size="small" label={user.role} sx={{ ml: 1 }} />
          </Typography>
          <Typography>
            Backend health: <Chip size="small" label={health} color={health === 'UP' ? 'success' : 'default'} />
          </Typography>
        </Paper>
      </Container>
    </Box>
  )
}
