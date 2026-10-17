import { useEffect, useMemo, useState } from 'react'
import {
  Alert, Box, Button, Chip, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, InputAdornment,
  MenuItem, Stack, Switch, TextField, Typography,
} from '@mui/material'
import api from '../api/client.js'
import { AGGREGATION_LABELS, aggregationsFor } from '../charts/chartOptions.js'
import FilterDialog from '../table/FilterDialog.jsx'
import { describeFilter } from '../table/tableFormat.js'
import { problemMessage } from '../datasources/ApiSourceDialog.jsx'
import { CONDITIONS, COOLDOWNS, isPercent } from './alertFormat.js'

const ROWS = '__rows__'

const EMPTY = {
  name: '', dataSourceId: '', column: null, aggregation: 'COUNT', filters: [],
  condition: 'ABOVE', threshold: '', cooldownMinutes: 60, notifyEmail: true, enabled: true,
}

/**
 * Create or change an alert: which number to watch, when to alert, and how.
 * {@code initial} pre-fills a new alert (for example from a chart).
 */
export default function AlertRuleDialog({ open, rule, initial, onClose, onSaved }) {
  const editing = Boolean(rule)
  const [form, setForm] = useState(EMPTY)
  const [sources, setSources] = useState([])
  const [columns, setColumns] = useState([])
  const [filterOpen, setFilterOpen] = useState(false)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')

  useEffect(() => {
    if (!open) return
    setError('')
    setForm(rule
      ? { ...EMPTY, ...rule, threshold: String(rule.threshold), filters: rule.filters ?? [] }
      : { ...EMPTY, ...(initial ?? {}) })
    if (!rule) {
      api.get('/datasources')
        .then(({ data }) => setSources(data.filter((s) => s.status === 'READY')))
        .catch(() => setError('Your data sources could not be loaded.'))
    }
  }, [open, rule, initial])

  useEffect(() => {
    if (!open || !form.dataSourceId) { setColumns([]); return undefined }
    let active = true
    api.get(`/datasources/${form.dataSourceId}`)
      .then(({ data }) => active && setColumns(data.columns ?? []))
      .catch(() => active && setColumns([]))
    return () => { active = false }
  }, [open, form.dataSourceId])

  const columnType = useMemo(() => Object.fromEntries(columns.map((c) => [c.name, c.type])), [columns])
  const set = (changes) => setForm((f) => ({ ...f, ...changes }))

  const changeColumn = (value) => {
    const column = value === ROWS ? null : value
    const allowed = aggregationsFor(column ? columnType[column] : null)
    set({ column, aggregation: allowed.includes(form.aggregation) ? form.aggregation : allowed[0] })
  }

  const threshold = Number(form.threshold)
  const valid = form.name.trim() && form.dataSourceId && form.threshold !== '' && Number.isFinite(threshold)
    && (form.column || form.aggregation === 'COUNT')

  const save = async () => {
    setSaving(true)
    setError('')
    const body = {
      name: form.name.trim(), dataSourceId: form.dataSourceId, column: form.column, aggregation: form.aggregation,
      filters: form.filters, condition: form.condition, threshold, cooldownMinutes: form.cooldownMinutes,
      notifyEmail: form.notifyEmail, enabled: form.enabled, version: rule?.version,
    }
    try {
      // Saving checks the number at once, which can take a few seconds.
      const { data } = editing
        ? await api.put(`/alerts/rules/${rule.id}`, body, { timeout: 45000 })
        : await api.post('/alerts/rules', body, { timeout: 45000 })
      onSaved(data)
    } catch (err) {
      const fields = err.response?.data?.errors
      setError(fields?.length ? fields.map((f) => `${f.field}: ${f.message}`).join('; ')
        : problemMessage(err, 'The alert could not be saved. Please try again.'))
    } finally {
      setSaving(false)
    }
  }

  return (
    <Dialog open={open} onClose={() => !saving && onClose()} fullWidth maxWidth="sm">
      <DialogTitle>{editing ? 'Edit alert' : 'New alert'}</DialogTitle>
      <DialogContent>
        <Stack spacing={2.5} sx={{ pt: 1 }}>
          <TextField label="Name" value={form.name} onChange={(e) => set({ name: e.target.value })} required
            placeholder="e.g. Daily revenue below target" slotProps={{ htmlInput: { maxLength: 200 } }} />

          <Box>
            <Typography variant="subtitle2" gutterBottom>Watch this number</Typography>
            <Stack spacing={1.5}>
              {editing
                ? <TextField label="Data source" value={rule.dataSourceName} disabled />
                : (
                  <TextField select label="Data source" value={form.dataSourceId} required
                    onChange={(e) => set({ dataSourceId: e.target.value, column: null, aggregation: 'COUNT', filters: [] })}>
                    {sources.length === 0 && <MenuItem value="" disabled>No ready data sources yet</MenuItem>}
                    {sources.map((s) => <MenuItem key={s.id} value={s.id}>{s.name}</MenuItem>)}
                  </TextField>
                )}
              <Stack direction="row" spacing={1}>
                <TextField select label="Calculate" sx={{ minWidth: 150 }} value={form.aggregation}
                  onChange={(e) => set({ aggregation: e.target.value })} disabled={!form.dataSourceId}>
                  {aggregationsFor(form.column ? columnType[form.column] : null).map((a) => (
                    <MenuItem key={a} value={a}>{AGGREGATION_LABELS[a]}</MenuItem>
                  ))}
                </TextField>
                <TextField select label="Of" fullWidth value={form.column ?? ROWS} disabled={!form.dataSourceId}
                  onChange={(e) => changeColumn(e.target.value)}>
                  <MenuItem value={ROWS}>Rows</MenuItem>
                  {columns.map((c) => <MenuItem key={c.name} value={c.name}>{c.name}</MenuItem>)}
                </TextField>
              </Stack>
              <Stack direction="row" spacing={1} useFlexGap flexWrap="wrap" alignItems="center">
                {form.filters.length === 0 && <Typography variant="body2" color="text.secondary">All rows</Typography>}
                {form.filters.map((f, i) => (
                  <Chip key={`${i}-${describeFilter(f)}`} label={describeFilter(f)} size="small"
                    onDelete={() => set({ filters: form.filters.filter((_, j) => j !== i) })} />
                ))}
                <Button size="small" onClick={() => setFilterOpen(true)} disabled={!columns.length}>Only some rows…</Button>
              </Stack>
            </Stack>
          </Box>

          <Box>
            <Typography variant="subtitle2" gutterBottom>Alert me when it</Typography>
            <Stack direction="row" spacing={1}>
              <TextField select label="Condition" sx={{ minWidth: 170 }} value={form.condition}
                onChange={(e) => set({ condition: e.target.value })}>
                {CONDITIONS.map((c) => <MenuItem key={c.value} value={c.value}>{c.label}</MenuItem>)}
              </TextField>
              <TextField label={isPercent(form.condition) ? 'Percent' : 'Limit'} type="number" fullWidth required
                value={form.threshold} onChange={(e) => set({ threshold: e.target.value })}
                slotProps={{ input: isPercent(form.condition)
                  ? { endAdornment: <InputAdornment position="end">%</InputAdornment> } : undefined }}
                helperText={isPercent(form.condition) ? 'Compared with the value at the previous check' : ' '} />
            </Stack>
          </Box>

          <Box>
            <Typography variant="subtitle2" gutterBottom>How to tell me</Typography>
            <Stack spacing={1}>
              <TextField select label="While it stays that way, remind me" value={form.cooldownMinutes}
                onChange={(e) => set({ cooldownMinutes: Number(e.target.value) })}>
                {COOLDOWNS.map((c) => <MenuItem key={c.minutes} value={c.minutes}>{c.label}</MenuItem>)}
              </TextField>
              <FormControlLabel label="Also send me an email"
                control={<Switch checked={form.notifyEmail} onChange={(e) => set({ notifyEmail: e.target.checked })} />} />
              {editing && (
                <FormControlLabel label="Alert is on"
                  control={<Switch checked={form.enabled} onChange={(e) => set({ enabled: e.target.checked })} />} />
              )}
            </Stack>
          </Box>

          {error && <Alert severity="error">{error}</Alert>}
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose} disabled={saving}>Cancel</Button>
        <Button variant="contained" onClick={save} disabled={!valid || saving}>
          {saving ? 'Checking…' : editing ? 'Save alert' : 'Create alert'}
        </Button>
      </DialogActions>
      <FilterDialog open={filterOpen} columns={columns} onClose={() => setFilterOpen(false)}
        onAdd={(filter) => { setFilterOpen(false); set({ filters: [...form.filters, filter] }) }} />
    </Dialog>
  )
}
