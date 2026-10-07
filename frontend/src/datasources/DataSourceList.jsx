import { useEffect, useState } from 'react'
import { Link as RouterLink } from 'react-router-dom'
import {
  Alert, Box, Button, Chip, CircularProgress, Dialog, DialogActions, DialogContent, DialogContentText,
  DialogTitle, IconButton, Link, List, ListItem, ListItemText, Menu, MenuItem, Stack, Table, TableBody, TableCell,
  TableHead, TableRow, Tooltip, Typography,
} from '@mui/material'
import api from '../api/client.js'
import { formatBytes } from './UploadDialog.jsx'
import { intervalLabel, timeAgo } from './refreshFormat.js'

function StatusChip({ source }) {
  if (source.status === 'PENDING') {
    return <Chip size="small" icon={<CircularProgress size={12} />} label={source.type === 'API' ? 'Connecting' : 'Processing'} />
  }
  if (source.status === 'FAILED') return <Chip size="small" color="error" label="Failed" />
  return <Chip size="small" color="success" label="Ready" />
}

function summary(source) {
  if (source.type === 'API') {
    const parts = ['API', intervalLabel(source.refreshIntervalSeconds)]
    if (source.status === 'READY') parts.push(`${Number(source.rowCount).toLocaleString()} rows`)
    if (source.lastChangedAt) parts.push(`data changed ${timeAgo(source.lastChangedAt)}`)
    if (source.lastRefreshAt) parts.push(`checked ${timeAgo(source.lastRefreshAt)}`)
    return parts.join(' · ')
  }
  const parts = [source.format, formatBytes(source.sizeBytes)]
  if (source.status === 'READY') parts.push(`${Number(source.rowCount).toLocaleString()} rows`)
  if (source.originalAvailable) parts.push('original kept')
  return parts.filter(Boolean).join(' · ')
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

function secondary(source) {
  if (source.status === 'FAILED') return source.errorMessage
  if (source.type === 'API' && source.status === 'READY' && source.lastRefreshStatus === 'FAILED') {
    return (
      <>
        {summary(source)}
        <Typography component="span" display="block" variant="body2" color="warning.main">
          Last refresh failed: {source.lastRefreshError} Showing the last good data.
        </Typography>
      </>
    )
  }
  return summary(source)
}

export default function DataSourceList({ sources, canEdit, onChanged, onEditApi = () => {} }) {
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
    return <Typography color="text.secondary">No data sources yet.</Typography>
  }

  return (
    <Box>
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError('')}>{error}</Alert>}
      <List dense disablePadding>
        {sources.map((s) => (
          <ListItem
            key={s.id}
            divider
            secondaryAction={
              <Stack direction="row" spacing={1} alignItems="center">
                <StatusChip source={s} />
                {s.status === 'READY' && (
                  <Tooltip title="More actions">
                    <IconButton edge="end" aria-label={`Actions for ${s.name}`}
                      onClick={(e) => setMenu({ anchor: e.currentTarget, source: s })}>
                      <span aria-hidden style={{ fontSize: 20, lineHeight: 1 }}>⋮</span>
                    </IconButton>
                  </Tooltip>
                )}
                {s.status === 'FAILED' && canEdit && s.type === 'API' && (
                  <Button size="small" color="inherit" onClick={() => onEditApi(s)}>Edit</Button>
                )}
                {s.status === 'FAILED' && canEdit && (
                  <Button size="small" color="inherit" onClick={() => setConfirm({ kind: 'delete', source: s })}>Remove</Button>
                )}
              </Stack>
            }
          >
            <ListItemText
              primary={s.status === 'READY'
                ? <Link component={RouterLink} to={`/sources/${s.id}`} underline="hover">{s.name}</Link>
                : s.name}
              secondary={secondary(s)}
              secondaryTypographyProps={{ color: s.status === 'FAILED' ? 'error' : 'text.secondary' }}
              sx={{ pr: 22 }}
            />
          </ListItem>
        ))}
      </List>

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
