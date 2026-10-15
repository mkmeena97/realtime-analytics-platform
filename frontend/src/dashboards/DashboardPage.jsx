import { useCallback, useEffect, useMemo, useState } from 'react'
import { Link as RouterLink, useParams, useSearchParams } from 'react-router-dom'
import {
  Alert, Box, Button, Dialog, DialogActions, DialogContent, DialogTitle, IconButton, Link, List, ListItemButton,
  ListItemText, Paper, Stack, TextField, Tooltip, Typography,
} from '@mui/material'
import api from '../api/client.js'
import { useAuth } from '../auth/AuthContext.jsx'
import { canEditData } from '../auth/roles.js'
import AppLayout from '../layout/AppLayout.jsx'
import ChartView from '../charts/ChartView.jsx'
import { CHART_TYPES } from '../charts/chartOptions.js'
import DashboardGrid, { itemHeight } from './DashboardGrid.jsx'
import { addItem, removeItem } from './layout.js'
import ShareDialog from './ShareDialog.jsx'

const HEADER_HEIGHT = 44
const typeLabel = (type) => CHART_TYPES.find((t) => t.value === type)?.label ?? type
const newId = () => (globalThis.crypto?.randomUUID ? crypto.randomUUID() : `w-${Date.now()}-${Math.random()}`)

function AddChartDialog({ open, onClose, onAdd, onDashboard }) {
  const [charts, setCharts] = useState(null)
  const [error, setError] = useState(false)

  useEffect(() => {
    if (!open) return undefined
    let active = true
    api.get('/charts')
      .then((res) => active && setCharts(res.data))
      .catch(() => active && setError(true))
    return () => { active = false }
  }, [open])

  return (
    <Dialog open={open} onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>Add a chart</DialogTitle>
      <DialogContent>
        {error && <Alert severity="error">Your charts could not be loaded.</Alert>}
        {charts?.length === 0 && (
          <Typography color="text.secondary">
            You have no saved charts yet. <Link component={RouterLink} to="/charts/new">Create a chart</Link> first.
          </Typography>
        )}
        <List dense>
          {charts?.map((chart) => (
            <ListItemButton key={chart.id} onClick={() => onAdd(chart)}>
              <ListItemText primary={chart.name}
                secondary={typeLabel(chart.type) + (onDashboard.has(chart.id) ? ' · already on this dashboard' : '')} />
            </ListItemButton>
          ))}
        </List>
      </DialogContent>
      <DialogActions><Button onClick={onClose}>Done</Button></DialogActions>
    </Dialog>
  )
}

export function Widget({ chart, item, handle, editing, onRemove, dataUrl = null }) {
  const bodyHeight = itemHeight(item.h) - HEADER_HEIGHT - 16
  return (
    <Paper variant="outlined" sx={{ height: '100%', display: 'flex', flexDirection: 'column', overflow: 'hidden' }}>
      <Stack direction="row" alignItems="center" spacing={0.5} sx={{ height: HEADER_HEIGHT, px: 1.5, flexShrink: 0 }}>
        {handle}
        <Typography component="h2" variant="subtitle1" noWrap sx={{ flexGrow: 1, fontWeight: 500 }}>
          {chart ? chart.name : 'Chart not available'}
        </Typography>
        {editing && (
          <Tooltip title="Remove from dashboard">
            <IconButton size="small" aria-label={`Remove ${chart?.name ?? 'chart'}`} onClick={onRemove}>
              <span aria-hidden style={{ fontSize: 18, lineHeight: 1 }}>×</span>
            </IconButton>
          </Tooltip>
        )}
      </Stack>
      <Box sx={{ flexGrow: 1, px: 1.5, pb: 1, overflow: 'hidden' }}>
        {chart
          ? <ChartView sourceId={chart.dataSourceId} type={chart.type} config={chart.config} height={Math.max(bodyHeight, 80)}
            dataUrl={dataUrl} />
          : <Typography color="text.secondary">This chart was deleted.</Typography>}
      </Box>
    </Paper>
  )
}

/** One dashboard: view it, or arrange its charts (Analysts and Admins). */
export default function DashboardPage() {
  const { id } = useParams()
  const [params, setParams] = useSearchParams()
  const { user } = useAuth()
  const canEdit = canEditData(user.roles)
  const [dashboard, setDashboard] = useState(null)
  const [draft, setDraft] = useState(null) // { name, description, items } while editing
  const [charts, setCharts] = useState({})
  const [error, setError] = useState('')
  const [saving, setSaving] = useState(false)
  const [adding, setAdding] = useState(false)
  const [sharing, setSharing] = useState(false)
  const editing = Boolean(draft)

  const startEditing = useCallback((d) => {
    setDraft({ name: d.name, description: d.description ?? '', items: d.widgets.map((w) => ({ ...w })) })
  }, [])

  const load = useCallback(() => {
    api.get(`/dashboards/${id}`)
      .then(({ data }) => {
        setDashboard(data)
        setCharts(Object.fromEntries(data.charts.map((c) => [c.id, c])))
        setError('')
        if (canEdit && params.get('edit')) {
          startEditing(data)
          setParams({}, { replace: true })
        }
      })
      .catch((err) => setError(err.response?.status === 404
        ? 'This dashboard was not found.' : 'The dashboard could not be loaded. Please try again.'))
  }, [id]) // eslint-disable-line react-hooks/exhaustive-deps

  useEffect(() => { load() }, [load])

  // Warn before closing the tab with unsaved changes.
  const dirty = useMemo(() => editing && dashboard && (
    draft.name !== dashboard.name || (draft.description || '') !== (dashboard.description || '')
    || JSON.stringify(draft.items) !== JSON.stringify(dashboard.widgets)), [editing, draft, dashboard])
  useEffect(() => {
    if (!dirty) return undefined
    const warn = (e) => { e.preventDefault(); e.returnValue = '' }
    window.addEventListener('beforeunload', warn)
    return () => window.removeEventListener('beforeunload', warn)
  }, [dirty])

  const save = async () => {
    setSaving(true)
    setError('')
    try {
      const { data } = await api.put(`/dashboards/${id}`, {
        name: draft.name.trim(),
        description: draft.description.trim() || null,
        widgets: draft.items.map(({ id: widgetId, chartId, x, y, w, h }) => ({ id: widgetId, chartId, x, y, w, h })),
        version: dashboard.version,
      })
      setDashboard(data)
      setCharts(Object.fromEntries(data.charts.map((c) => [c.id, c])))
      setDraft(null)
    } catch (err) {
      setError(err.response?.status === 409
        ? 'This dashboard was changed in another window. Cancel to load the latest version, then make your changes again.'
        : err.response?.data?.detail ?? 'The dashboard could not be saved. Please try again.')
    } finally {
      setSaving(false)
    }
  }

  const cancel = () => {
    setDraft(null)
    setError('')
    load()
  }

  const addChart = (chart) => {
    setCharts((c) => ({ ...c, [chart.id]: chart }))
    const size = chart.type === 'KPI' ? { w: 3, h: 3 } : { w: 6, h: 4 }
    setDraft((d) => ({ ...d, items: addItem(d.items, { id: newId(), chartId: chart.id, ...size }) }))
    setAdding(false)
  }

  const items = editing ? draft.items : dashboard?.widgets ?? []
  const chartName = (item) => charts[item.chartId]?.name ?? 'Chart'

  return (
    <AppLayout maxWidth="xl">
      <Stack spacing={2}>
        <Link component={RouterLink} to="/dashboards" underline="hover">← Dashboards</Link>
        {error && <Alert severity="error">{error}</Alert>}
        {!dashboard && !error && <Typography color="text.secondary">Loading…</Typography>}
        {dashboard && (
          <>
            <Stack direction={{ xs: 'column', md: 'row' }} spacing={2} alignItems={{ md: 'flex-start' }}
              justifyContent="space-between">
              {editing ? (
                <Stack spacing={1.5} sx={{ flexGrow: 1, maxWidth: 640 }}>
                  <TextField label="Name" value={draft.name} required size="small" inputProps={{ maxLength: 200 }}
                    onChange={(e) => setDraft((d) => ({ ...d, name: e.target.value }))} />
                  <TextField label="Description" value={draft.description} size="small" inputProps={{ maxLength: 1000 }}
                    onChange={(e) => setDraft((d) => ({ ...d, description: e.target.value }))} />
                </Stack>
              ) : (
                <Box>
                  <Typography variant="h5" component="h1">{dashboard.name}</Typography>
                  {dashboard.description && <Typography color="text.secondary">{dashboard.description}</Typography>}
                </Box>
              )}
              {canEdit && (
                <Stack direction="row" spacing={1} sx={{ flexShrink: 0 }}>
                  {editing ? (
                    <>
                      <Button onClick={() => setAdding(true)} disabled={draft.items.length >= 30}>Add chart</Button>
                      <Button onClick={cancel} disabled={saving}>Cancel</Button>
                      <Button variant="contained" onClick={save} disabled={saving || !draft.name.trim()}>
                        {saving ? 'Saving…' : 'Save'}
                      </Button>
                    </>
                  ) : (
                    <>
                      <Button onClick={() => setSharing(true)}>Share</Button>
                      <Button variant="outlined" onClick={() => startEditing(dashboard)}>Edit layout</Button>
                    </>
                  )}
                </Stack>
              )}
            </Stack>

            {editing && items.length > 0 && (
              <Typography variant="body2" color="text.secondary">
                Drag a chart by ⠿ to move it and by its corner to resize it. With the keyboard: select a chart with
                Tab, then use the arrow keys to move it and Shift + arrow keys to resize it.
              </Typography>
            )}

            {items.length === 0 ? (
              <Paper variant="outlined" sx={{ p: 4, textAlign: 'center' }}>
                <Typography color="text.secondary" gutterBottom>This dashboard has no charts yet.</Typography>
                {canEdit && (
                  <Button variant="contained" onClick={() => { if (!editing) startEditing(dashboard); setAdding(true) }}>
                    Add chart
                  </Button>
                )}
              </Paper>
            ) : (
              <DashboardGrid
                items={items}
                editable={editing}
                onChange={(next) => setDraft((d) => ({ ...d, items: next }))}
                label={chartName}
                renderItem={(item, handle) => (
                  <Widget chart={charts[item.chartId]} item={item} handle={handle} editing={editing}
                    onRemove={() => setDraft((d) => ({ ...d, items: removeItem(d.items, item.id) }))} />
                )}
              />
            )}
          </>
        )}
      </Stack>
      {dashboard && <ShareDialog open={sharing} dashboard={dashboard} onClose={() => setSharing(false)} />}
      <AddChartDialog open={adding} onClose={() => setAdding(false)} onAdd={addChart}
        onDashboard={new Set(items.map((i) => i.chartId))} />
    </AppLayout>
  )
}
