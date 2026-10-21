import { useCallback, useEffect, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import {
  Alert, Box, Button, Chip, CircularProgress, IconButton, Menu, MenuItem, Paper, Snackbar, Stack, Table, TableBody,
  TableCell, TableContainer, TableHead, TableRow, Typography,
} from '@mui/material'
import api from '../api/client.js'
import { useAuth } from '../auth/AuthContext.jsx'
import { canEditData } from '../auth/roles.js'
import AppLayout from '../layout/AppLayout.jsx'
import PageHeader from '../layout/PageHeader.jsx'
import { timeAgo } from '../datasources/refreshFormat.js'
import { problemMessage } from '../datasources/ApiSourceDialog.jsx'
import ReportDialog from './ReportDialog.jsx'
import { formatWhen, sendStatus } from './reportFormat.js'

function recipientsText(list) {
  if (!list.length) return '—'
  return list.length === 1 ? list[0] : `${list[0]} and ${list.length - 1} more`
}

function Sends({ report }) {
  const [runs, setRuns] = useState(null)
  useEffect(() => {
    let active = true
    api.get(`/reports/${report.id}/runs`)
      .then(({ data }) => active && setRuns(data))
      .catch(() => active && setRuns([]))
    return () => { active = false }
  }, [report.id, report.lastRunAt])

  return (
    <Paper variant="outlined" sx={{ p: 2.5 }}>
      <Typography variant="h3" component="h2">{report.dashboardName}</Typography>
      <Typography color="text.secondary" sx={{ mb: 2 }}>
        {report.scheduleText}. To {report.recipients.join(', ')}.
      </Typography>
      {report.lastError && (
        <Alert severity={report.lastStatus === 'PARTIAL' ? 'warning' : 'error'} sx={{ mb: 2 }}>{report.lastError}</Alert>
      )}
      <Typography variant="subtitle2" gutterBottom>Recent sends</Typography>
      {runs === null && <CircularProgress size={20} aria-label="Loading sends" />}
      {runs?.length === 0 && <Typography color="text.secondary">Not sent yet.</Typography>}
      {runs?.length > 0 && (
        <Stack component="ul" sx={{ listStyle: 'none', m: 0, p: 0 }} spacing={1}>
          {runs.map((run) => {
            const status = sendStatus(run.status)
            return (
              <Stack component="li" key={run.id} direction="row" spacing={1.5} alignItems="baseline">
                <Chip size="small" label={status.label} color={status.color} variant="outlined" />
                <Box>
                  <Typography variant="body2">
                    {formatWhen(run.startedAt)}
                    {run.manual ? ' · sent by hand' : ''}
                    {run.status !== 'FAILED' ? ` · ${run.recipientCount} recipient${run.recipientCount === 1 ? '' : 's'}` : ''}
                  </Typography>
                  {run.error && <Typography variant="body2" color="text.secondary">{run.error}</Typography>}
                </Box>
              </Stack>
            )
          })}
        </Stack>
      )}
    </Paper>
  )
}

export default function ReportsPage() {
  const { user } = useAuth()
  const allowed = canEditData(user?.roles ?? [])
  const [params, setParams] = useSearchParams()
  const [reports, setReports] = useState(null)
  const [error, setError] = useState('')
  const [selectedId, setSelectedId] = useState(null)
  const [dialog, setDialog] = useState(null) // { report } or { dashboardId }
  const [menu, setMenu] = useState(null)
  const [notice, setNotice] = useState('')
  const [busy, setBusy] = useState(false)

  const load = useCallback(async () => {
    try {
      const { data } = await api.get('/reports')
      setReports(data)
      setError('')
    } catch {
      setError('Your reports could not be loaded. Please try again shortly.')
      setReports((current) => current ?? [])
    }
  }, [])

  useEffect(() => { if (allowed) load() }, [allowed, load])

  // /reports?new=1&dashboard=<id> opens a new report for that dashboard.
  useEffect(() => {
    if (!allowed || params.get('new') !== '1') return
    setDialog({ dashboardId: params.get('dashboard') })
    setParams({}, { replace: true })
  }, [allowed, params, setParams])

  const saved = (report) => {
    setDialog(null)
    setSelectedId(report.id)
    setNotice(report.enabled ? `Scheduled. First email: ${formatWhen(report.nextRunAt)}.` : 'Saved.')
    load()
  }

  const act = async (report, action) => {
    setMenu(null)
    try {
      if (action === 'test' || action === 'everyone') {
        setBusy(true)
        setNotice(action === 'test' ? 'Sending a test to you…' : 'Sending to everyone…')
        const { data } = await api.post(`/reports/${report.id}/send`, null,
          { params: { to: action === 'test' ? 'me' : 'everyone' }, timeout: 120000 })
        setNotice(data.status === 'FAILED' ? `Not sent: ${data.error}`
          : action === 'test' ? `Test sent to ${user.email}.` : `Sent to ${data.recipientCount} people.`)
      } else if (action === 'toggle') {
        const { dashboardId, frequency, time, dayOfWeek, dayOfMonth, timeZone, recipients, note, attachPdf, version } = report
        await api.put(`/reports/${report.id}`, {
          dashboardId, frequency, time, dayOfWeek, dayOfMonth, timeZone, recipients, note, attachPdf, version,
          enabled: !report.enabled,
        })
        setNotice(report.enabled ? 'Report turned off.' : 'Report turned on.')
      } else if (action === 'delete') {
        if (!window.confirm(`Stop and delete the report of "${report.dashboardName}"?`)) return
        await api.delete(`/reports/${report.id}`)
        if (selectedId === report.id) setSelectedId(null)
        setNotice('Report deleted.')
      }
      load()
    } catch (err) {
      setNotice(problemMessage(err, 'That did not work. Please try again.'))
    } finally {
      setBusy(false)
    }
  }

  if (!allowed) {
    return (
      <AppLayout>
        <PageHeader title="Reports" />
        <Alert severity="info">Scheduled reports are available to Analysts and Admins.</Alert>
      </AppLayout>
    )
  }

  const selected = reports?.find((r) => r.id === selectedId)

  return (
    <AppLayout>
      <PageHeader title="Reports"
        description="Email a dashboard to yourself or your team on a schedule, with every chart in the email."
        actions={<Button variant="contained" onClick={() => setDialog({})}>New report</Button>} />

      {error && <Alert severity="error" sx={{ mb: 3 }}>{error}</Alert>}

      {reports === null ? (
        <Box sx={{ display: 'grid', placeItems: 'center', py: 8 }}><CircularProgress aria-label="Loading reports" /></Box>
      ) : reports.length === 0 ? (
        <Paper variant="outlined" sx={{ p: 4, textAlign: 'center' }}>
          <Typography sx={{ fontWeight: 600 }}>No scheduled reports yet</Typography>
          <Typography color="text.secondary" sx={{ mt: 0.5, mb: 2 }}>
            For example: send the sales dashboard to the team every Monday at 9:00.
          </Typography>
          <Button variant="contained" onClick={() => setDialog({})}>Schedule your first report</Button>
        </Paper>
      ) : (
        <Stack spacing={3}>
          <TableContainer component={Paper} variant="outlined">
            <Table size="small" aria-label="Your reports">
              <TableHead>
                <TableRow>
                  <TableCell>Dashboard</TableCell>
                  <TableCell>When</TableCell>
                  <TableCell>To</TableCell>
                  <TableCell>Next email</TableCell>
                  <TableCell>Last email</TableCell>
                  <TableCell padding="checkbox" />
                </TableRow>
              </TableHead>
              <TableBody>
                {reports.map((r) => {
                  const status = sendStatus(r.lastStatus)
                  return (
                    <TableRow key={r.id} hover selected={r.id === selectedId} sx={{ cursor: 'pointer' }}
                      onClick={() => setSelectedId(r.id === selectedId ? null : r.id)}>
                      <TableCell sx={{ fontWeight: 600 }}>{r.dashboardName}</TableCell>
                      <TableCell>{r.scheduleText}</TableCell>
                      <TableCell>{recipientsText(r.recipients)}</TableCell>
                      <TableCell>{r.enabled ? formatWhen(r.nextRunAt) : <Chip size="small" label="Off" variant="outlined" />}</TableCell>
                      <TableCell>
                        {status
                          ? <Stack direction="row" spacing={1} alignItems="center">
                            <Chip size="small" label={status.label} color={status.color} variant="outlined" />
                            <span>{timeAgo(r.lastRunAt)}</span>
                          </Stack>
                          : 'Not yet'}
                      </TableCell>
                      <TableCell padding="checkbox">
                        <IconButton size="small" aria-label={`Options for ${r.dashboardName} report`} disabled={busy}
                          onClick={(e) => { e.stopPropagation(); setMenu({ anchor: e.currentTarget, report: r }) }}>
                          <span aria-hidden style={{ fontSize: 18, lineHeight: 1 }}>⋮</span>
                        </IconButton>
                      </TableCell>
                    </TableRow>
                  )
                })}
              </TableBody>
            </Table>
          </TableContainer>
          {selected && <Sends report={selected} />}
        </Stack>
      )}

      <Menu anchorEl={menu?.anchor} open={Boolean(menu)} onClose={() => setMenu(null)}>
        <MenuItem onClick={() => { setDialog({ report: menu.report }); setMenu(null) }}>Edit</MenuItem>
        <MenuItem onClick={() => act(menu.report, 'test')}>Send me a test</MenuItem>
        <MenuItem onClick={() => act(menu.report, 'everyone')}>Send to everyone now</MenuItem>
        <MenuItem onClick={() => act(menu.report, 'toggle')}>{menu?.report.enabled ? 'Turn off' : 'Turn on'}</MenuItem>
        <MenuItem onClick={() => act(menu.report, 'delete')} sx={{ color: 'error.main' }}>Delete</MenuItem>
      </Menu>

      <ReportDialog open={Boolean(dialog)} report={dialog?.report} dashboardId={dialog?.dashboardId}
        onClose={() => setDialog(null)} onSaved={saved} />

      <Snackbar open={Boolean(notice)} autoHideDuration={busy ? null : 6000} onClose={() => setNotice('')} message={notice} />
    </AppLayout>
  )
}
