import { useCallback, useEffect, useState } from 'react'
import {
  Alert, AppBar, Box, Button, Chip, Container, Paper, Snackbar, Stack, Toolbar, Typography,
} from '@mui/material'
import api, { logout } from '../api/client.js'
import { useAuth } from '../auth/AuthContext.jsx'
import { canEditData, displayRoles } from '../auth/roles.js'
import DataSourceList from '../datasources/DataSourceList.jsx'
import UploadDialog from '../datasources/UploadDialog.jsx'

const POLL_MS = 2000

export default function HomePage() {
  const { user } = useAuth()
  const canEdit = canEditData(user.roles)
  const [sources, setSources] = useState(null)
  const [loadError, setLoadError] = useState(false)
  const [uploadOpen, setUploadOpen] = useState(false)
  const [notice, setNotice] = useState('')

  const load = useCallback(() => {
    api.get('/datasources')
      .then((res) => { setSources(res.data); setLoadError(false) })
      .catch(() => setLoadError(true))
  }, [])

  useEffect(() => { load() }, [load])

  // While any file is still being processed, refresh the list until it is ready or failed.
  const processing = sources?.some((s) => s.status === 'PENDING')
  useEffect(() => {
    if (!processing) return undefined
    const timer = setInterval(load, POLL_MS)
    return () => clearInterval(timer)
  }, [processing, load])

  const uploaded = (source) => {
    setUploadOpen(false)
    setNotice(`"${source.name}" uploaded. Processing has started.`)
    load()
  }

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
              {displayRoles(user.roles).map((role) => <Chip key={role} size="small" label={role} sx={{ ml: 1 }} />)}
            </Typography>
          </Paper>
          <Paper sx={{ p: 3 }}>
            <Stack direction="row" alignItems="center" justifyContent="space-between" sx={{ mb: 2 }}>
              <Typography variant="h6" component="h2">Your data sources</Typography>
              {canEdit && <Button variant="contained" onClick={() => setUploadOpen(true)}>Upload file</Button>}
            </Stack>
            {loadError && <Alert severity="error">Your data sources could not be loaded.</Alert>}
            {!loadError && sources === null && <Typography color="text.secondary">Loading…</Typography>}
            {!loadError && sources !== null && (
              <DataSourceList sources={sources} canEdit={canEdit} onChanged={load} />
            )}
          </Paper>
        </Stack>
      </Container>
      <UploadDialog open={uploadOpen} onClose={() => setUploadOpen(false)} onUploaded={uploaded} />
      <Snackbar open={Boolean(notice)} autoHideDuration={4000} onClose={() => setNotice('')} message={notice} />
    </Box>
  )
}
