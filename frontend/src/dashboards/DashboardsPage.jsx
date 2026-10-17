import { useCallback, useEffect, useState } from 'react'
import { Link as RouterLink, useNavigate } from 'react-router-dom'
import {
  Alert, Button, Card, CardActionArea, CardActions, CardContent, Dialog, DialogActions, DialogContent,
  DialogContentText, DialogTitle, Grid, Stack, TextField, Typography,
} from '@mui/material'
import api from '../api/client.js'
import { useAuth } from '../auth/AuthContext.jsx'
import { canEditData } from '../auth/roles.js'
import AppLayout from '../layout/AppLayout.jsx'
import PageHeader from '../layout/PageHeader.jsx'
import { timeAgo } from '../datasources/refreshFormat.js'

function NewDashboardDialog({ open, onClose, onCreated }) {
  const [name, setName] = useState('')
  const [description, setDescription] = useState('')
  const [error, setError] = useState('')
  const [saving, setSaving] = useState(false)

  useEffect(() => {
    if (open) { setName(''); setDescription(''); setError('') }
  }, [open])

  const create = async () => {
    setSaving(true)
    setError('')
    try {
      const { data } = await api.post('/dashboards', { name: name.trim(), description: description.trim() || null, widgets: [] })
      onCreated(data)
    } catch (err) {
      setError(err.response?.data?.detail ?? 'The dashboard could not be created. Please try again.')
    } finally {
      setSaving(false)
    }
  }

  return (
    <Dialog open={open} onClose={() => !saving && onClose()} fullWidth maxWidth="sm">
      <DialogTitle>New dashboard</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <TextField label="Name" value={name} onChange={(e) => setName(e.target.value)} required autoFocus
            inputProps={{ maxLength: 200 }} />
          <TextField label="Description (optional)" value={description} onChange={(e) => setDescription(e.target.value)}
            multiline minRows={2} inputProps={{ maxLength: 1000 }} />
          {error && <Alert severity="error">{error}</Alert>}
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose} disabled={saving}>Cancel</Button>
        <Button variant="contained" onClick={create} disabled={!name.trim() || saving}>Create</Button>
      </DialogActions>
    </Dialog>
  )
}

/** The user's dashboards. */
export default function DashboardsPage() {
  const { user } = useAuth()
  const canEdit = canEditData(user.roles)
  const navigate = useNavigate()
  const [dashboards, setDashboards] = useState(null)
  const [shared, setShared] = useState(null)
  const [error, setError] = useState('')
  const [creating, setCreating] = useState(false)
  const [deleting, setDeleting] = useState(null)

  const load = useCallback(() => {
    api.get('/dashboards')
      .then((res) => { setDashboards(res.data); setError('') })
      .catch(() => setError('Your dashboards could not be loaded.'))
    api.get('/dashboards/shared')
      .then((res) => setShared(res.data))
      .catch(() => setShared([]))
  }, [])

  useEffect(() => { load() }, [load])

  const remove = async () => {
    try {
      await api.delete(`/dashboards/${deleting.id}`)
      setDeleting(null)
      load()
    } catch {
      setError('The dashboard could not be deleted. Please try again.')
      setDeleting(null)
    }
  }

  return (
    <AppLayout>
      <Stack spacing={3}>
        <PageHeader
          flush
          title="Dashboards"
          description="Pages of charts. Every data source gets an overview here automatically; make your own for anything else."
          actions={canEdit && <Button variant="contained" onClick={() => setCreating(true)}>New dashboard</Button>}
        />
        {error && <Alert severity="error">{error}</Alert>}
        {dashboards === null && !error && <Typography color="text.secondary">Loading…</Typography>}
        {dashboards?.length === 0 && (canEdit || shared?.length === 0) && (
          <Typography color="text.secondary">
            {canEdit ? 'No dashboards yet. Create one and add your saved charts to it.'
              : 'No dashboards have been shared with you yet.'}
          </Typography>
        )}
        <Grid container spacing={3}>
          {dashboards?.map((d) => (
            <Grid key={d.id} size={{ xs: 12, sm: 6, lg: 4 }}>
              <Card variant="outlined" sx={{ height: '100%', display: 'flex', flexDirection: 'column' }}>
                <CardActionArea component={RouterLink} to={`/dashboards/${d.id}`} sx={{ flexGrow: 1 }}>
                  <CardContent>
                    <Typography variant="h6" component="h2">{d.name}</Typography>
                    {d.description && <Typography color="text.secondary" sx={{ mt: 0.5 }}>{d.description}</Typography>}
                    <Typography variant="body2" color="text.secondary" sx={{ mt: 1 }}>
                      {d.widgetCount} chart{d.widgetCount === 1 ? '' : 's'} · updated {timeAgo(d.updatedAt)}
                    </Typography>
                  </CardContent>
                </CardActionArea>
                {canEdit && (
                  <CardActions>
                    <Button size="small" color="error" onClick={() => setDeleting(d)}>Delete</Button>
                  </CardActions>
                )}
              </Card>
            </Grid>
          ))}
        </Grid>

        {shared?.length > 0 && (
          <>
            <Typography variant="h6" component="h2" sx={{ pt: 2 }}>Shared with me</Typography>
            <Grid container spacing={3}>
              {shared.map((d) => (
                <Grid key={d.id} size={{ xs: 12, sm: 6, lg: 4 }}>
                  <Card variant="outlined" sx={{ height: '100%' }}>
                    <CardActionArea component={RouterLink} to={`/shared/${d.id}`} sx={{ height: '100%' }}>
                      <CardContent>
                        <Typography variant="h6" component="h3">{d.name}</Typography>
                        {d.description && <Typography color="text.secondary" sx={{ mt: 0.5 }}>{d.description}</Typography>}
                        <Typography variant="body2" color="text.secondary" sx={{ mt: 1 }}>
                          Shared by {d.sharedBy ?? 'a colleague'} · {d.widgetCount} chart{d.widgetCount === 1 ? '' : 's'}
                        </Typography>
                      </CardContent>
                    </CardActionArea>
                  </Card>
                </Grid>
              ))}
            </Grid>
          </>
        )}
      </Stack>

      <NewDashboardDialog open={creating} onClose={() => setCreating(false)}
        onCreated={(d) => { setCreating(false); navigate(`/dashboards/${d.id}?edit=1`) }} />

      <Dialog open={Boolean(deleting)} onClose={() => setDeleting(null)}>
        <DialogTitle>Delete this dashboard?</DialogTitle>
        <DialogContent>
          <DialogContentText>"{deleting?.name}" will be permanently deleted. Its charts are kept.</DialogContentText>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setDeleting(null)}>Cancel</Button>
          <Button color="error" variant="contained" onClick={remove}>Delete</Button>
        </DialogActions>
      </Dialog>
    </AppLayout>
  )
}
