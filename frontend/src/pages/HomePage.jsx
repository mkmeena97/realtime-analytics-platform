import { useEffect, useState } from 'react'
import {
  AppBar, Box, Button, Chip, Container, List, ListItem, ListItemText, Paper, Stack, Toolbar, Typography,
} from '@mui/material'
import api, { logout } from '../api/client.js'
import { useAuth } from '../auth/AuthContext.jsx'

export default function HomePage() {
  const { user } = useAuth()
  const [sources, setSources] = useState(null)

  useEffect(() => {
    api.get('/datasources')
      .then((res) => setSources(res.data))
      .catch(() => setSources([]))
  }, [])

  return (
    <Box>
      <AppBar position="static">
        <Toolbar>
          <Typography variant="h6" component="span" sx={{ flexGrow: 1 }}>Analytics Platform</Typography>
          <Typography sx={{ mr: 2 }}>{user.name}</Typography>
          <Button color="inherit" onClick={logout}>Log out</Button>
        </Toolbar>
      </AppBar>
      <Container sx={{ py: 4 }}>
        <Stack spacing={3}>
          <Paper sx={{ p: 3 }}>
            <Typography variant="h5" component="h1" gutterBottom>Welcome, {user.name}</Typography>
            <Typography component="div">
              Signed in as {user.email}{' '}
              {user.roles.map((role) => <Chip key={role} size="small" label={role} sx={{ ml: 1 }} />)}
            </Typography>
          </Paper>
          <Paper sx={{ p: 3 }}>
            <Typography variant="h6" component="h2" gutterBottom>Your data sources</Typography>
            {sources === null && <Typography color="text.secondary">Loading…</Typography>}
            {sources?.length === 0 && <Typography color="text.secondary">No data sources yet.</Typography>}
            {sources?.length > 0 && (
              <List dense>
                {sources.map((s) => (
                  <ListItem key={s.id}>
                    <ListItemText primary={s.name} secondary={`${s.type} · ${s.status}`} />
                  </ListItem>
                ))}
              </List>
            )}
          </Paper>
        </Stack>
      </Container>
    </Box>
  )
}
