import { useEffect, useState } from 'react'
import { Link as RouterLink } from 'react-router-dom'
import {
  Alert, Box, Button, Chip, CircularProgress, Dialog, DialogActions, DialogContent, DialogContentText,
  DialogTitle, IconButton, Link, Menu, MenuItem, Table, TableBody, TableCell, TableContainer,
  TableHead, TableRow, Tooltip, Typography,
} from '@mui/material'
import api from '../api/client.js'
import { formatBytes } from './UploadDialog.jsx'
import { intervalLabel, timeAgo } from './refreshFormat.js'

/** Hidden on screen, read by screen readers. */
const visuallyHidden = { position: 'absolute', width: 1, height: 1, overflow: 'hidden', clip: 'rect(0 0 0 0)', whiteSpace: 'nowrap' }

const TYPE_LABELS = { CSV: 'CSV', EXCEL: 'Excel', JSON: 'JSON', DOCX: 'Word', MARKDOWN: 'Markdown', TEXT: 'Text' }

function StatusChip({ source }) {
  if (source.status === 'PENDING' && source.type === 'PUSH') {
    return <Chip size="small" variant="outlined" label="Waiting for data" />
  }
  if (source.status === 'PENDING') {
    return <Chip size="small" icon={<CircularProgress size={12} />} label={source.type === 'API' ? 'Connecting' : 'Processing'} />
  }
  if (source.status === 'FAILED') return <Chip size="small" color="error" variant="outlined" label="Failed" />
  if (source.type === 'API' && source.lastRefreshStatus === 'FAILED') {
    return <Chip size="small" color="warning" variant="outlined" label="Refresh failed" />
  }
  if (source.type === 'PUSH' && source.lastRefreshStatus === 'FAILED') {
    return <Chip size="small" color="warning" variant="outlined" label="Last delivery failed" />
  }
  return <Chip size="small" color="success" variant="outlined" label="Ready" />
}

/** The line under a source's name: what went wrong, how it refreshes, or what was kept. */
function Detail({ source }) {
  if (source.status === 'FAILED') {
    return <Typography variant="body2" color="error">{source.errorMessage}</Typography>
  }
  if (source.type === 'PUSH') {
    return (
      <>
        <Typography variant="body2" color="text.secondary">
          {source.pushMode === 'REPLACE' ? 'Keeps the latest delivery' : 'Adds each delivery'}
          {source.lastPushAt ? `, last delivery ${timeAgo(source.lastPushAt)}` : ', no deliveries yet'}
        </Typography>
        {source.lastRefreshStatus === 'FAILED' && source.lastRefreshError && (
          <Typography variant="body2" color="warning.main">{source.lastRefreshError}</Typography>
        )}
      </>
    )
  }
  if (source.type === 'API') {
    return (
      <>
        <Typography variant="body2" color="text.secondary">
          Refreshes {intervalLabel(source.refreshIntervalSeconds)}{source.hookEnabled ? ' and when told by webhook' : ''}
          {source.lastRefreshAt ? `, last checked ${timeAgo(source.lastRefreshAt)}` : ''}
        </Typography>
        {source.status === 'READY' && source.lastRefreshStatus === 'FAILED' && (
          <Typography variant="body2" color="warning.main">
            Last refresh failed: {source.lastRefreshError} Showing the last good data.
          </Typography>
        )}
      </>
    )
  }
  return source.originalAvailable
    ? <Typography variant="body2" color="text.secondary">Original file kept</Typography>
    : null
}

function ColumnsDialog({ source, onClose }) {
  const [detail, setDetail] = useState(null)
  const [error, setError] = useState(false)

  useEffect(() => {
    if (!source) return undefined
    let active = true
    setDetail(null)
    setError(false)
    api.get(`/datasources/${source.id}`)
      .then((res) => active && setDetail(res.data))
      .catch(() => active && setError(true))
    return () => { active = false }
  }, [source])

  const close = () => onClose()

  return (
    <Dialog open={Boolean(source)} onClose={close} fullWidth maxWidth="sm">
      <DialogTitle>{source?.name}: columns</DialogTitle>
      <DialogContent>
        {error && <Alert severity="error">The columns could not be loaded.</Alert>}
        {!detail && !error && <CircularProgress aria-label="Loading columns" />}
        {detail && (
          <Table size="small">
            <TableHead>
              <TableRow><TableCell>#</TableCell><TableCell>Column</TableCell><TableCell>Type</TableCell></TableRow>
            </TableHead>
            <TableBody>
              {detail.columns.map((c, i) => (
                <TableRow key={`${i}-${c.name}`}>
                  <TableCell>{i + 1}</TableCell><TableCell>{c.name}</TableCell><TableCell>{c.type}</TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        )}
      </DialogContent>
      <DialogActions><Button onClick={close}>Close</Button></DialogActions>
    </Dialog>
  )
}

const CONFIRMATIONS = {
  discard: {
    title: 'Discard the original file?',
    text: 'The original file will be permanently deleted and cannot be downloaded again. The processed data stays available.',
    action: 'Discard original',
  },
  delete: {
    title: 'Delete this data source?',
    text: 'The data source, its processed data and any kept original file will be permanently deleted.',
    action: 'Delete',
  },
}


export default function DataSourceList({ sources, canEdit, onChanged, onEditApi = () => {}, onWebhook = () => {} }) {
  const [menu, setMenu] = useState(null) // { anchor, source }
  const [confirm, setConfirm] = useState(null) // { kind, source }
  const [columnsOf, setColumnsOf] = useState(null)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  const runConfirmed = async () => {
    const { kind, source } = confirm
    setBusy(true)
    setError('')
    try {
      if (kind === 'discard') await api.delete(`/datasources/${source.id}/original`)
      else await api.delete(`/datasources/${source.id}`)
      setConfirm(null)
      onChanged()
    } catch {
      setError('That did not work. Please try again.')
    } finally {
      setBusy(false)
    }
  }

  const refreshNow = async (source) => {
    setMenu(null)
    setError('')
    try {
      await api.post(`/datasources/${source.id}/refresh`)
      onChanged()
    } catch {
      setError('The refresh could not be started. Please try again.')
    }
  }

  if (sources.length === 0) {
    return <Typography color="text.secondary">No data sources yet. Upload a file or connect an API to start.</Typography>
  }

  return (
    <Box>
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError('')}>{error}</Alert>}
      <TableContainer>
        <Table aria-label="Data sources">
          <TableHead>
            <TableRow>
              <TableCell>Name</TableCell>
              <TableCell sx={{ display: { xs: 'none', md: 'table-cell' } }}>Type</TableCell>
              <TableCell align="right">Rows</TableCell>
              <TableCell align="right" sx={{ display: { xs: 'none', md: 'table-cell' } }}>Size</TableCell>
              <TableCell sx={{ display: { xs: 'none', sm: 'table-cell' } }}>Data changed</TableCell>
              <TableCell>Status</TableCell>
              <TableCell align="right"><Box component="span" sx={visuallyHidden}>Actions</Box></TableCell>
            </TableRow>
          </TableHead>
          <TableBody>
            {sources.map((s) => (
              <TableRow key={s.id} hover>
                <TableCell sx={{ maxWidth: 420 }}>
                  {s.status === 'READY'
                    ? <Link component={RouterLink} to={`/sources/${s.id}`} underline="hover" sx={{ fontWeight: 600 }}>{s.name}</Link>
                    : <Typography sx={{ fontWeight: 600 }}>{s.name}</Typography>}
                  <Detail source={s} />
                </TableCell>
                <TableCell sx={{ display: { xs: 'none', md: 'table-cell' } }}>
                  {s.type === 'API' ? 'API' : s.type === 'PUSH' ? 'Webhook' : TYPE_LABELS[s.format] ?? s.format}
                </TableCell>
                <TableCell align="right" className="tabular">
                  {s.status === 'READY' && s.rowCount != null ? Number(s.rowCount).toLocaleString() : '—'}
                </TableCell>
                <TableCell align="right" className="tabular" sx={{ display: { xs: 'none', md: 'table-cell' } }}>
                  {s.sizeBytes ? formatBytes(s.sizeBytes) : '—'}
                </TableCell>
                <TableCell sx={{ display: { xs: 'none', sm: 'table-cell' }, whiteSpace: 'nowrap' }}>
                  {timeAgo(s.lastChangedAt ?? s.updatedAt) || '—'}
                </TableCell>
                <TableCell><StatusChip source={s} /></TableCell>
                <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                  {s.status === 'FAILED' && canEdit && s.type === 'API' && (
                    <Button size="small" onClick={() => onEditApi(s)}>Edit</Button>
                  )}
                  {s.status === 'FAILED' && canEdit && (
                    <Button size="small" color="inherit" onClick={() => setConfirm({ kind: 'delete', source: s })}>Remove</Button>
                  )}
                  {s.status === 'READY' && (
                    <Tooltip title="More actions">
                      <IconButton aria-label={`Actions for ${s.name}`}
                        onClick={(e) => setMenu({ anchor: e.currentTarget, source: s })}>
                        <span aria-hidden style={{ fontSize: 20, lineHeight: 1 }}>⋮</span>
                      </IconButton>
                    </Tooltip>
                  )}
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </TableContainer>

      <Menu anchorEl={menu?.anchor} open={Boolean(menu)} onClose={() => setMenu(null)}>
        <MenuItem component={RouterLink} to={`/sources/${menu?.source.id}`} onClick={() => setMenu(null)}>Open table</MenuItem>
        {canEdit && (
          <MenuItem component={RouterLink} to={`/charts/new?source=${menu?.source.id}`} onClick={() => setMenu(null)}>Create chart</MenuItem>
        )}
        <MenuItem onClick={() => { setColumnsOf(menu.source); setMenu(null) }}>View columns</MenuItem>
        {canEdit && menu?.source.type === 'API' && (
          <MenuItem onClick={() => refreshNow(menu.source)}>Refresh now</MenuItem>
        )}
        {canEdit && menu?.source.type === 'API' && (
          <MenuItem onClick={() => { onEditApi(menu.source); setMenu(null) }}>Edit connection…</MenuItem>
        )}
        {canEdit && (menu?.source.type === 'API' || menu?.source.type === 'PUSH') && (
          <MenuItem onClick={() => { onWebhook(menu.source); setMenu(null) }}>
            {menu.source.type === 'PUSH' ? 'Webhook address and token…' : 'Refresh webhook…'}
          </MenuItem>
        )}
        {menu?.source.originalAvailable && (
          <MenuItem component="a" href={`/api/datasources/${menu.source.id}/original`} onClick={() => setMenu(null)}>
            Download original
          </MenuItem>
        )}
        {canEdit && menu?.source.originalAvailable && (
          <MenuItem onClick={() => { setConfirm({ kind: 'discard', source: menu.source }); setMenu(null) }}>
            Discard original…
          </MenuItem>
        )}
        {canEdit && (
          <MenuItem sx={{ color: 'error.main' }} onClick={() => { setConfirm({ kind: 'delete', source: menu.source }); setMenu(null) }}>
            Delete…
          </MenuItem>
        )}
      </Menu>

      <ColumnsDialog source={columnsOf} onClose={() => setColumnsOf(null)} />

      <Dialog open={Boolean(confirm)} onClose={() => !busy && setConfirm(null)}>
        {confirm && (
          <>
            <DialogTitle>{CONFIRMATIONS[confirm.kind].title}</DialogTitle>
            <DialogContent>
              <DialogContentText><strong>{confirm.source.name}</strong>: {CONFIRMATIONS[confirm.kind].text}</DialogContentText>
            </DialogContent>
            <DialogActions>
              <Button onClick={() => setConfirm(null)} disabled={busy}>Cancel</Button>
              <Button color="error" variant="contained" onClick={runConfirmed} disabled={busy}>
                {CONFIRMATIONS[confirm.kind].action}
              </Button>
            </DialogActions>
          </>
        )}
      </Dialog>
    </Box>
  )
}
