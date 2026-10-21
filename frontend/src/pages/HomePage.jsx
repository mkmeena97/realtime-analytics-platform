import { useCallback, useEffect, useMemo, useState } from 'react'
import { Link as RouterLink, useSearchParams } from 'react-router-dom'
import {
  Alert, Box, Button, CircularProgress, Divider, ListSubheader, Menu, MenuItem, Paper, Snackbar, Stack, Typography,
} from '@mui/material'
import api from '../api/client.js'
import { download } from '../api/download.js'
import DownloadMenu, { dashboardDownloads } from '../common/DownloadMenu.jsx'
import { useAuth } from '../auth/AuthContext.jsx'
import { canEditData } from '../auth/roles.js'
import AppLayout from '../layout/AppLayout.jsx'
import PageHeader from '../layout/PageHeader.jsx'
import { useLiveEvents } from '../live/LiveContext.jsx'
import DashboardGrid from '../dashboards/DashboardGrid.jsx'
import Widget from '../dashboards/Widget.jsx'
import ShareDialog from '../dashboards/ShareDialog.jsx'
import UploadDialog from '../datasources/UploadDialog.jsx'
import ApiSourceDialog from '../datasources/ApiSourceDialog.jsx'

const LAST_DASHBOARD_KEY = 'analytics-home-dashboard'

function remembered() {
  try { return localStorage.getItem(LAST_DASHBOARD_KEY) } catch { return null }
}
function remember(id) {
  try { localStorage.setItem(LAST_DASHBOARD_KEY, id) } catch { /* private window: not remembered */ }
}

/** Shown before any data exists: what to do first, and what happens next. */
function GetStarted({ canEdit, onUpload, onConnect }) {
  if (!canEdit) {
    return (
      <Paper variant="outlined" sx={{ p: { xs: 3, md: 5 } }}>
        <Typography variant="h2" gutterBottom>Nothing to show yet</Typography>
        <Typography color="text.secondary" sx={{ maxWidth: '60ch' }}>
          Dashboards that colleagues share with you will appear here.
        </Typography>
      </Paper>
    )
  }
  const steps = [
    ['Bring in your data', 'Upload a spreadsheet, CSV, JSON, Word or text file, or connect an API that refreshes on its own.'],
    ['Get an overview, made for you', 'Headline numbers, a trend over time and the biggest groups, built from your columns.'],
    ['Make it yours', 'Change any chart, add new ones, rearrange the dashboard and share it with your team.'],
  ]
  return (
    <Paper variant="outlined" sx={{ p: { xs: 3, md: 5 } }}>
      <Typography variant="h2" sx={{ fontSize: { xs: '1.5rem', md: '1.875rem' }, maxWidth: '24ch' }}>
        Start with your own data
      </Typography>
      <Typography color="text.secondary" sx={{ mt: 1, maxWidth: '60ch' }}>
        Your home page becomes a live dashboard of whatever you connect.
      </Typography>
      <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1.5} sx={{ mt: 3 }}>
        <Button variant="contained" size="large" onClick={onUpload}>Upload a file</Button>
        <Button variant="outlined" size="large" onClick={onConnect}>Connect an API</Button>
      </Stack>
      <Divider sx={{ my: 4 }} />
      <Box component="ol" sx={{ m: 0, p: 0, listStyle: 'none', display: 'grid', gap: 3, gridTemplateColumns: { md: 'repeat(3, 1fr)' } }}>
        {steps.map(([title, text], i) => (
          <Box component="li" key={title} sx={{ display: 'flex', gap: 1.5 }}>
            <Box aria-hidden className="tabular" sx={{ width: 28, height: 28, flexShrink: 0, borderRadius: '50%', display: 'grid',
              placeItems: 'center', bgcolor: 'accentSoft', color: 'primary.main', fontWeight: 600, fontSize: 14 }}>
              {i + 1}
            </Box>
            <Box>
              <Typography sx={{ fontWeight: 600 }}>{title}</Typography>
              <Typography variant="body2" color="text.secondary">{text}</Typography>
            </Box>
          </Box>
        ))}
      </Box>
    </Paper>
  )
}

/** The name of the shown dashboard, which opens a list of all dashboards to switch to. */
function DashboardSwitcher({ current, own, shared, onPick }) {
  const [anchor, setAnchor] = useState(null)
  const pick = (d) => { setAnchor(null); onPick(d.id) }
  return (
    <>
      <Button color="inherit" onClick={(e) => setAnchor(e.currentTarget)} aria-haspopup="menu"
        aria-label={`Dashboard: ${current.name}. Switch dashboard`}
        sx={{ p: 0, px: 0.5, ml: -0.5, minWidth: 0, fontSize: { xs: '1.5rem', md: '1.75rem' }, fontWeight: 600,
          letterSpacing: '-0.01em', lineHeight: 1.25, textAlign: 'left' }}
        endIcon={<span aria-hidden style={{ fontSize: 16, opacity: 0.7 }}>▾</span>}>
        <Box component="span" sx={{ overflow: 'hidden', textOverflow: 'ellipsis' }}>{current.name}</Box>
      </Button>
      <Menu anchorEl={anchor} open={Boolean(anchor)} onClose={() => setAnchor(null)}
        slotProps={{ paper: { variant: 'outlined', sx: { maxHeight: 420, minWidth: 280 } } }}>
        {own.length > 0 && <ListSubheader>Your dashboards</ListSubheader>}
        {own.map((d) => <MenuItem key={d.id} selected={d.id === current.id} onClick={() => pick(d)}>{d.name}</MenuItem>)}
        {shared.length > 0 && <ListSubheader>Shared with you</ListSubheader>}
        {shared.map((d) => <MenuItem key={d.id} selected={d.id === current.id} onClick={() => pick(d)}>{d.name}</MenuItem>)}
        <Divider />
        <MenuItem component={RouterLink} to="/dashboards">All dashboards</MenuItem>
      </Menu>
    </>
  )
}

/**
 * The landing page: a dashboard. Every ready data source gets an overview dashboard automatically;
 * the user can switch to any of their own or shared dashboards, and the last one shown is remembered.
 */
export default function HomePage() {
  const { user } = useAuth()
  const canEdit = canEditData(user.roles)
  const [params, setParams] = useSearchParams()
  const [sources, setSources] = useState(null)
  const [own, setOwn] = useState([])
  const [shared, setShared] = useState([])
  const [starters, setStarters] = useState([])
  const [dashboard, setDashboard] = useState(null)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [dialog, setDialog] = useState(null) // 'upload' | 'api' | 'share'

  const loadLists = useCallback(async () => {
    try {
      const [sourceRes, startersRes] = await Promise.all([
        api.get('/datasources'),
        canEdit ? api.post('/dashboards/starters') : Promise.resolve({ data: [] }),
      ])
      const [ownRes, sharedRes] = await Promise.all([api.get('/dashboards'), api.get('/dashboards/shared')])
      setSources(sourceRes.data)
      setStarters(startersRes.data)
      setOwn(ownRes.data)
      setShared(sharedRes.data)
      setError('')
      return { own: ownRes.data, shared: sharedRes.data, starters: startersRes.data }
    } catch {
      setError('Your dashboards could not be loaded. Please try again.')
      return null
    }
  }, [canEdit])

  useEffect(() => { loadLists() }, [loadLists])

  // Which dashboard to show: the one in the address, else the last one viewed, else the newest overview.
  const selectedId = useMemo(() => {
    const all = [...own, ...shared]
    const wanted = params.get('d') ?? remembered()
    if (wanted && all.some((d) => d.id === wanted)) return wanted
    const overviews = starters.map((s) => s.dashboardId).filter((id) => own.some((d) => d.id === id))
    return overviews.at(-1) ?? own[0]?.id ?? shared[0]?.id ?? null
  }, [own, shared, starters, params])
  const isShared = selectedId != null && !own.some((d) => d.id === selectedId) && shared.some((d) => d.id === selectedId)

  useEffect(() => {
    if (!selectedId) { setDashboard(null); return undefined }
    let active = true
    remember(selectedId)
    api.get(isShared ? `/dashboards/shared/${selectedId}` : `/dashboards/${selectedId}`)
      .then(({ data }) => active && setDashboard(data))
      .catch(() => active && setError('This dashboard could not be loaded.'))
    return () => { active = false }
  }, [selectedId, isShared])

  // A data source just became ready (or a change happened while offline): its overview may be new.
  useLiveEvents((event) => {
    if (event.type === 'DataSourceReady' || event.type === 'DataSourceDeleted' || event.type === 'Resync') {
      loadLists().then((lists) => {
        if (lists && event.type === 'DataSourceReady') {
          const created = lists.starters.find((s) => s.dataSourceId === event.dataSourceId)
          if (created?.dashboardId) {
            setParams({ d: created.dashboardId }, { replace: true })
            setNotice('Your new data is ready. Here is its overview.')
          }
        }
      })
    }
  })

  const pick = (id) => setParams({ d: id }, { replace: true })
  const charts = useMemo(() => Object.fromEntries((dashboard?.charts ?? []).map((c) => [c.id, c])), [dashboard])
  const pending = (sources ?? []).filter((s) => s.status === 'PENDING')
  const loading = sources === null && !error

  return (
    <AppLayout maxWidth={1440}>
      {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
      {loading && (
        <Box sx={{ display: 'grid', placeItems: 'center', py: 10 }}><CircularProgress aria-label="Loading" /></Box>
      )}

      {!loading && !selectedId && pending.length === 0 && (
        <>
          <PageHeader title={`Welcome, ${user.name.split(' ')[0]}`} />
          <GetStarted canEdit={canEdit} onUpload={() => setDialog('upload')} onConnect={() => setDialog('api')} />
        </>
      )}

      {!loading && !selectedId && pending.length > 0 && (
        <Paper variant="outlined" sx={{ p: { xs: 3, md: 5 } }}>
          <Stack direction="row" spacing={2} alignItems="center">
            <CircularProgress size={24} aria-hidden />
            <Box>
              <Typography variant="h2">Preparing your data</Typography>
              <Typography color="text.secondary">
                {pending.map((s) => s.name).join(', ')} {pending.length === 1 ? 'is' : 'are'} being processed.
                Its overview dashboard will appear here by itself.
              </Typography>
            </Box>
          </Stack>
        </Paper>
      )}

      {selectedId && dashboard && (
        <>
          <PageHeader
            title={<DashboardSwitcher current={dashboard} own={own} shared={shared} onPick={pick} />}
            description={isShared ? 'Shared with you, view only.' : dashboard.description}
            actions={(
              <>
                <DownloadMenu items={dashboardDownloads(download, dashboard)} />
                {!isShared && canEdit && (
                  <>
                    <Button onClick={() => setDialog('share')}>Share</Button>
                    <Button component={RouterLink} to={`/reports?new=1&dashboard=${dashboard.id}`}>Schedule email</Button>
                    <Button variant="outlined" component={RouterLink} to="/sources">Add data</Button>
                    <Button variant="contained" component={RouterLink} to={`/dashboards/${dashboard.id}?edit=1`}>Edit dashboard</Button>
                  </>
                )}
              </>
            )}
          />
          {pending.length > 0 && (
            <Alert severity="info" sx={{ mb: 2 }}>
              {pending.map((s) => s.name).join(', ')} {pending.length === 1 ? 'is' : 'are'} being processed.
              A new overview dashboard will be added when it is ready.
            </Alert>
          )}
          {dashboard.widgets.length === 0 ? (
            <Paper variant="outlined" sx={{ p: 4 }}>
              <Typography color="text.secondary" gutterBottom>This dashboard has no charts.</Typography>
              {!isShared && canEdit && (
                <Button variant="contained" component={RouterLink} to={`/dashboards/${dashboard.id}?edit=1`}>Add charts</Button>
              )}
            </Paper>
          ) : (
            <DashboardGrid
              items={dashboard.widgets}
              editable={false}
              onChange={() => {}}
              label={(item) => charts[item.chartId]?.name ?? 'Chart'}
              renderItem={(item) => (
                <Widget chart={charts[item.chartId]} item={item} handle={null} editing={false}
                  canEditChart={!isShared && canEdit}
                  dataUrl={isShared ? `/dashboards/shared/${dashboard.id}/widgets/${item.id}/data` : null} />
              )}
            />
          )}
        </>
      )}

      <UploadDialog open={dialog === 'upload'} onClose={() => setDialog(null)}
        onUploaded={(s) => { setDialog(null); setNotice(`"${s.name}" uploaded. Its overview will appear when it is ready.`); loadLists() }} />
      <ApiSourceDialog open={dialog === 'api'} sourceId={null} onClose={() => setDialog(null)}
        onSaved={(s) => { setDialog(null); setNotice(`"${s.name}" connected. Its overview will appear when the first data arrives.`); loadLists() }} />
      {dashboard && !isShared && <ShareDialog open={dialog === 'share'} dashboard={dashboard} onClose={() => setDialog(null)} />}
      <Snackbar open={Boolean(notice)} autoHideDuration={5000} onClose={() => setNotice('')} message={notice} />
    </AppLayout>
  )
}
