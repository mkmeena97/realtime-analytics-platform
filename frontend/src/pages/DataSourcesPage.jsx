import { useCallback, useEffect, useState } from 'react'
import { Alert, Button, Paper, Snackbar, Typography } from '@mui/material'
import api from '../api/client.js'
import AppLayout from '../layout/AppLayout.jsx'
import { useAuth } from '../auth/AuthContext.jsx'
import { canEditData } from '../auth/roles.js'
import PageHeader from '../layout/PageHeader.jsx'
import DataSourceList from '../datasources/DataSourceList.jsx'
import UploadDialog from '../datasources/UploadDialog.jsx'
import ApiSourceDialog from '../datasources/ApiSourceDialog.jsx'
import WebhookDialog from '../datasources/WebhookDialog.jsx'
import { useLiveEvents } from '../live/LiveContext.jsx'

const POLL_MS = 2000
// Live updates keep the list current; this slower poll is only a safety net.
const API_POLL_MS = 60000

/** Everything the user has connected: uploads and APIs, with their status. */
export default function DataSourcesPage() {
  const { user } = useAuth()
  const canEdit = canEditData(user.roles)
  const [sources, setSources] = useState(null)
  const [loadError, setLoadError] = useState(false)
  const [uploadOpen, setUploadOpen] = useState(false)
  const [notice, setNotice] = useState('')
  const [apiDialog, setApiDialog] = useState(null) // { sourceId } while open
  const [hookDialog, setHookDialog] = useState(null) // { source } while open; source null to create one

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
  const processing = sources?.some((s) => s.status === 'PENDING' && s.type !== 'PUSH')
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
      <PageHeader
        title="Data sources"
        description="Files, APIs and webhooks your charts are built from. Each one gets an overview dashboard as soon as it has data."
        actions={canEdit && (
          <>
            <Button variant="outlined" onClick={() => setHookDialog({ source: null })}>Receive by webhook</Button>
            <Button variant="outlined" onClick={() => setApiDialog({ sourceId: null })}>Connect API</Button>
            <Button variant="contained" onClick={() => setUploadOpen(true)}>Upload file</Button>
          </>
        )}
      />
      <Paper variant="outlined" sx={{ overflow: 'hidden' }}>
        {loadError && <Alert severity="error" sx={{ m: 2 }}>Your data sources could not be loaded.</Alert>}
        {!loadError && sources === null && <Typography color="text.secondary" sx={{ p: 2 }}>Loading…</Typography>}
        {!loadError && sources !== null && (
          sources.length === 0
            ? <Typography color="text.secondary" sx={{ p: 3 }}>
                No data sources yet. {canEdit ? 'Upload a file or connect an API to start.' : ''}
              </Typography>
            : <DataSourceList sources={sources} canEdit={canEdit} onChanged={load}
                onEditApi={(source) => setApiDialog({ sourceId: source.id })}
                onWebhook={(source) => setHookDialog({ source })} />
        )}
      </Paper>
      <ApiSourceDialog open={Boolean(apiDialog)} sourceId={apiDialog?.sourceId ?? null}
        onClose={() => setApiDialog(null)} onSaved={apiSaved} />
      <WebhookDialog open={Boolean(hookDialog)} source={hookDialog?.source ?? null}
        onClose={() => setHookDialog(null)} onChanged={load} />
      <UploadDialog open={uploadOpen} onClose={() => setUploadOpen(false)} onUploaded={uploaded} />
      <Snackbar open={Boolean(notice)} autoHideDuration={4000} onClose={() => setNotice('')} message={notice} />
    </AppLayout>
  )
}
