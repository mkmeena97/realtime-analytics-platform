import { useCallback, useEffect, useRef, useState } from 'react'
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
import { useLiveEvents } from '../live/LiveContext.jsx'
import { timeAgo } from '../datasources/refreshFormat.js'
import { problemMessage } from '../datasources/ApiSourceDialog.jsx'
import AlertRuleDialog from './AlertRuleDialog.jsx'
import AlertTrend from './AlertTrend.jsx'
import { useAlerts } from './AlertsContext.jsx'
import { formatValue, ruleStatus } from './alertFormat.js'

const RELOAD_EVENTS = new Set(['AlertTriggered', 'DataSourceReady', 'DataSourceRefreshed', 'DataSourceDeleted', 'Resync'])

/** A new alert pre-filled from a chart: same data, number and filters. */
async function fromChart(chartId) {
  const { data: chart } = await api.get(`/charts/${chartId}`)
  const measure = chart.config?.measures?.[0] ?? { column: null, aggregation: 'COUNT' }
  return {
    name: chart.name, dataSourceId: chart.dataSourceId, column: measure.column ?? null,
    aggregation: measure.aggregation ?? 'COUNT', filters: chart.config?.filters ?? [],
  }
}

function RecentAlerts({ events }) {
  if (!events.length) {
    return (
      <Typography color="text.secondary" sx={{ py: 2 }}>
        Nothing has happened yet. When one of your alerts fires, you will see it here.
      </Typography>
    )
  }
  return (
    <Paper variant="outlined">
      <Stack component="ul" sx={{ listStyle: 'none', m: 0, p: 0 }}>
        {events.map((e, i) => (
          <Stack component="li" key={e.id} direction="row" spacing={1.5} alignItems="flex-start"
            sx={{ px: 2, py: 1.5, borderTop: i ? 1 : 0, borderColor: 'divider', bgcolor: e.read ? 'transparent' : 'accentSoft' }}>
            <Box aria-hidden sx={{ mt: 0.9, width: 8, height: 8, borderRadius: '50%', flexShrink: 0, bgcolor: e.read ? 'divider' : 'error.main' }} />
            <Box sx={{ minWidth: 0, flexGrow: 1 }}>
              <Typography sx={{ fontWeight: e.read ? 400 : 600 }}>{e.message}</Typography>
              <Typography variant="body2" color="text.secondary">
                {timeAgo(e.triggeredAt)}
                {e.emailStatus === 'SENT' && ' · emailed'}
                {e.emailStatus === 'PENDING' && ' · sending email'}
                {e.emailStatus === 'FAILED' && ' · the email could not be sent'}
              </Typography>
            </Box>
          </Stack>
        ))}
      </Stack>
    </Paper>
  )
}

function RuleDetail({ rule, onEdit }) {
  return (
    <Paper variant="outlined" sx={{ p: 2.5 }}>
      <Stack direction={{ xs: 'column', sm: 'row' }} justifyContent="space-between" spacing={1} sx={{ mb: 2 }}>
        <Box>
          <Typography variant="h3" component="h2">{rule.name}</Typography>
          <Typography color="text.secondary">
            {rule.metric} in {rule.dataSourceName}, alert when {rule.conditionText}
            {rule.notifyEmail && rule.emailTo ? `, email to ${rule.emailTo}` : ''}
          </Typography>
        </Box>
        <Box><Button onClick={onEdit}>Edit</Button></Box>
      </Stack>
      {rule.lastError && <Alert severity="warning" sx={{ mb: 2 }}>{rule.lastError}</Alert>}
      <Typography variant="subtitle2" gutterBottom>Last 30 days</Typography>
      <AlertTrend rule={rule} />
    </Paper>
  )
}

export default function AlertsPage() {
  const { user } = useAuth()
  const allowed = canEditData(user?.roles ?? [])
  const { refresh: refreshUnread } = useAlerts()
  const [params, setParams] = useSearchParams()
  const [rules, setRules] = useState(null)
  const [events, setEvents] = useState([])
  const [error, setError] = useState('')
  const [selectedId, setSelectedId] = useState(null)
  const [dialog, setDialog] = useState(null) // { rule } or { initial }
  const [menu, setMenu] = useState(null)
  const [notice, setNotice] = useState('')
  const timer = useRef(null)

  const load = useCallback(async () => {
    try {
      const [{ data: r }, { data: e }] = await Promise.all([
        api.get('/alerts/rules'), api.get('/alerts/events', { params: { limit: 20 } }),
      ])
      setRules(r)
      setEvents(e)
      setError('')
      if (e.some((x) => !x.read)) {
        api.post('/alerts/events/read').then(refreshUnread).catch(() => {})
      }
    } catch {
      setError('Your alerts could not be loaded. Please try again shortly.')
      setRules((current) => current ?? [])
    }
  }, [refreshUnread])

  useEffect(() => { if (allowed) load() }, [allowed, load])
  useEffect(() => () => clearTimeout(timer.current), [])

  useLiveEvents((event) => {
    if (!allowed || !RELOAD_EVENTS.has(event.type)) return
    // Rules are checked shortly after data changes; give the check a moment, then reload once.
    clearTimeout(timer.current)
    timer.current = setTimeout(load, event.type === 'AlertTriggered' ? 200 : 1500)
  })

  // /alerts?new=1&chart=<id> opens a new alert for that chart.
  useEffect(() => {
    if (!allowed || params.get('new') !== '1') return
    const chartId = params.get('chart')
    setParams({}, { replace: true })
    if (!chartId) { setDialog({ initial: null }); return }
    fromChart(chartId)
      .then((initial) => setDialog({ initial }))
      .catch(() => setDialog({ initial: null }))
  }, [allowed, params, setParams])

  const saved = (rule) => {
    setDialog(null)
    setSelectedId(rule.id)
    setNotice(rule.state === 'TRIGGERED' ? `"${rule.name}" is already true, so it has fired.` : `Saved "${rule.name}".`)
    load()
  }

  const act = async (rule, action) => {
    setMenu(null)
    try {
      if (action === 'check') {
        const { data } = await api.post(`/alerts/rules/${rule.id}/check`, null, { timeout: 45000 })
        setNotice(`Checked: ${data.metric} is ${formatValue(data.lastValue)}.`)
      } else if (action === 'toggle') {
        const { name, dataSourceId, column, aggregation, filters, condition, threshold, cooldownMinutes, notifyEmail, version } = rule
        await api.put(`/alerts/rules/${rule.id}`, {
          name, dataSourceId, column, aggregation, filters, condition, threshold, cooldownMinutes, notifyEmail, version,
          enabled: !rule.enabled,
        }, { timeout: 45000 })
        setNotice(rule.enabled ? `Turned off "${rule.name}".` : `Turned on "${rule.name}".`)
      } else if (action === 'delete') {
        if (!window.confirm(`Delete the alert "${rule.name}"? Its history is deleted too.`)) return
        await api.delete(`/alerts/rules/${rule.id}`)
        if (selectedId === rule.id) setSelectedId(null)
        setNotice(`Deleted "${rule.name}".`)
      }
      load()
    } catch (err) {
      setNotice(problemMessage(err, 'That did not work. Please try again.'))
    }
  }

  if (!allowed) {
    return (
      <AppLayout>
        <PageHeader title="Alerts" />
        <Alert severity="info">Alerts are available to Analysts and Admins. Ask an Admin if you need them.</Alert>
      </AppLayout>
    )
  }

  const selected = rules?.find((r) => r.id === selectedId)

  return (
    <AppLayout>
      <PageHeader title="Alerts"
        description="Get told when a number crosses a limit. Alerts are checked every time their data changes."
        actions={<Button variant="contained" onClick={() => setDialog({ initial: null })}>New alert</Button>} />

      {error && <Alert severity="error" sx={{ mb: 3 }}>{error}</Alert>}

      {rules === null ? (
        <Box sx={{ display: 'grid', placeItems: 'center', py: 8 }}><CircularProgress aria-label="Loading alerts" /></Box>
      ) : (
        <Stack spacing={4}>
          <Box component="section" aria-labelledby="rules-heading">
            <Typography id="rules-heading" variant="h2" sx={{ mb: 1.5 }}>Your alerts</Typography>
            {rules.length === 0 ? (
              <Paper variant="outlined" sx={{ p: 4, textAlign: 'center' }}>
                <Typography sx={{ fontWeight: 600 }}>No alerts yet</Typography>
                <Typography color="text.secondary" sx={{ mt: 0.5, mb: 2 }}>
                  For example: tell me when total revenue falls below 10,000, or when orders rise by 20%.
                </Typography>
                <Button variant="contained" onClick={() => setDialog({ initial: null })}>Create your first alert</Button>
              </Paper>
            ) : (
              <TableContainer component={Paper} variant="outlined">
                <Table size="small" aria-label="Your alerts">
                  <TableHead>
                    <TableRow>
                      <TableCell>Name</TableCell>
                      <TableCell>Watching</TableCell>
                      <TableCell>Alert when</TableCell>
                      <TableCell align="right">Now</TableCell>
                      <TableCell>Status</TableCell>
                      <TableCell>Last alert</TableCell>
                      <TableCell padding="checkbox" />
                    </TableRow>
                  </TableHead>
                  <TableBody>
                    {rules.map((r) => {
                      const status = ruleStatus(r)
                      return (
                        <TableRow key={r.id} hover selected={r.id === selectedId} sx={{ cursor: 'pointer' }}
                          onClick={() => setSelectedId(r.id === selectedId ? null : r.id)}>
                          <TableCell sx={{ fontWeight: 600 }}>{r.name}</TableCell>
                          <TableCell>
                            {r.metric}
                            <Typography variant="body2" color="text.secondary">{r.dataSourceName}</Typography>
                          </TableCell>
                          <TableCell>{r.conditionText}</TableCell>
                          <TableCell align="right" sx={{ fontVariantNumeric: 'tabular-nums' }}>{formatValue(r.lastValue)}</TableCell>
                          <TableCell>
                            <Chip size="small" label={status.label} color={status.color} variant={status.color === 'default' ? 'outlined' : 'filled'} />
                          </TableCell>
                          <TableCell>{timeAgo(r.lastTriggeredAt) || 'Never'}</TableCell>
                          <TableCell padding="checkbox">
                            <IconButton size="small" aria-label={`Options for ${r.name}`}
                              onClick={(e) => { e.stopPropagation(); setMenu({ anchor: e.currentTarget, rule: r }) }}>
                              <span aria-hidden style={{ fontSize: 18, lineHeight: 1 }}>⋮</span>
                            </IconButton>
                          </TableCell>
                        </TableRow>
                      )
                    })}
                  </TableBody>
                </Table>
              </TableContainer>
            )}
          </Box>

          {selected && <RuleDetail rule={selected} onEdit={() => setDialog({ rule: selected })} />}

          <Box component="section" aria-labelledby="recent-heading">
            <Typography id="recent-heading" variant="h2" sx={{ mb: 1.5 }}>Recent alerts</Typography>
            <RecentAlerts events={events} />
          </Box>
        </Stack>
      )}

      <Menu anchorEl={menu?.anchor} open={Boolean(menu)} onClose={() => setMenu(null)}>
        <MenuItem onClick={() => { setDialog({ rule: menu.rule }); setMenu(null) }}>Edit</MenuItem>
        <MenuItem onClick={() => act(menu.rule, 'check')}>Check now</MenuItem>
        <MenuItem onClick={() => act(menu.rule, 'toggle')}>{menu?.rule.enabled ? 'Turn off' : 'Turn on'}</MenuItem>
        <MenuItem onClick={() => act(menu.rule, 'delete')} sx={{ color: 'error.main' }}>Delete</MenuItem>
      </Menu>

      <AlertRuleDialog open={Boolean(dialog)} rule={dialog?.rule} initial={dialog?.initial}
        onClose={() => setDialog(null)} onSaved={saved} />

      <Snackbar open={Boolean(notice)} autoHideDuration={5000} onClose={() => setNotice('')} message={notice} />
    </AppLayout>
  )
}
