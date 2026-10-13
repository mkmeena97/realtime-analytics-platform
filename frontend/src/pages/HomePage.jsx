import { useCallback, useEffect, useState } from 'react'
import {
  Alert, Button, Chip, Paper, Snackbar, Stack, Typography,
} from '@mui/material'
import api from '../api/client.js'
import AppLayout from '../layout/AppLayout.jsx'
import { useAuth } from '../auth/AuthContext.jsx'
import { canEditData, displayRoles } from '../auth/roles.js'
import DataSourceList from '../datasources/DataSourceList.jsx'
import UploadDialog from '../datasources/UploadDialog.jsx'
import ApiSourceDialog from '../datasources/ApiSourceDialog.jsx'
import { useLiveEvents } from '../live/LiveContext.jsx'

const POLL_MS = 2000
// Live updates keep the list current; this slower poll is only a safety net.
const API_POLL_MS = 60000

export default function HomePage() {
  const { user } = useAuth()
  const canEdit = canEditData(user.roles)
  const [sources, setSources] = useState(null)
  const [loadError, setLoadError] = useState(false)
  const [uploadOpen, setUploadOpen] = useState(false)
  const [notice, setNotice] = useState('')
  const [apiDialog, setApiDialog] = useState(null) // { sourceId } while open

  const load = useCallback(() => {
    api.get('/datasources')
      .then((res) => { setSources(res.data); setLoadError(false) })
      .catch(() => setLoadError(true))
  }, [])

  useEffect(() => { load() }, [load])

  // Any change to a data source (ready, refreshed, failed, deleted) or a reconnect: reload the list.
  useLiveEvents((event) => {
    if (event.type === 'Resync' || event.type.startsWith('DataSource')) load()
  })

  // While any file is still being processed, refresh the list until it is ready or failed.
  const processing = sources?.some((s) => s.status === 'PENDING')
  useEffect(() => {
    if (!processing) return undefined
    const timer = setInterval(load, POLL_MS)
    return () => clearInterval(timer)
  }, [processing, load])

  // Connected APIs refresh on their own schedule; keep their status current.
  const hasApis = sources?.some((s) => s.type === 'API')
  useEffect(() => {
    if (!hasApis || processing) return undefined
    const timer = setInterval(load, API_POLL_MS)
    return () => clearInterval(timer)
  }, [hasApis, processing, load])

  const apiSaved = (source) => {
    const edited = Boolean(apiDialog?.sourceId)
    setApiDialog(null)
    setNotice(edited ? `"${source.name}" saved. Fetching the data again.` : `"${source.name}" connected. Fetching the data.`)
    load()
  }

  const uploaded = (source) => {
    setUploadOpen(false)
    setNotice(`"${source.name}" uploaded. Processing has started.`)
    load()
  }

  return (
    <AppLayout>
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
            {canEdit && (
              <Stack direction="row" spacing={1}>
                <Button variant="outlined" onClick={() => setApiDialog({ sourceId: null })}>Connect API</Button>
                <Button variant="contained" onClick={() => setUploadOpen(true)}>Upload file</Button>
              </Stack>
            )}
          </Stack>
          {loadError && <Alert severity="error">Your data sources could not be loaded.</Alert>}
          {!loadError && sources === null && <Typography color="text.secondary">Loading…</Typography>}
          {!loadError && sources !== null && (
            <DataSourceList sources={sources} canEdit={canEdit} onChanged={load}
              onEditApi={(source) => setApiDialog({ sourceId: source.id })} />
          )}
        </Paper>
      </Stack>
      <ApiSourceDialog open={Boolean(apiDialog)} sourceId={apiDialog?.sourceId ?? null}
        onClose={() => setApiDialog(null)} onSaved={apiSaved} />
      <UploadDialog open={uploadOpen} onClose={() => setUploadOpen(false)} onUploaded={uploaded} />
      <Snackbar open={Boolean(notice)} autoHideDuration={4000} onClose={() => setNotice('')} message={notice} />
    </AppLayout>
  )
}
