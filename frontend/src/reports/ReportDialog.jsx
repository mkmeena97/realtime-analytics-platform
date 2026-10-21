import { useEffect, useState } from 'react'
import {
  Alert, Autocomplete, Box, Button, Chip, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel,
  MenuItem, Stack, Switch, TextField, Typography,
} from '@mui/material'
import api from '../api/client.js'
import { useAuth } from '../auth/AuthContext.jsx'
import { problemMessage } from '../datasources/ApiSourceDialog.jsx'
import {
  FREQUENCIES, MAX_RECIPIENTS, WEEKDAYS, browserTimeZone, isEmail, splitAddresses, timeZones,
} from './reportFormat.js'

const ZONES = timeZones()

function emptyForm(email, dashboardId) {
  return {
    dashboardId: dashboardId ?? '', frequency: 'WEEKLY', time: '09:00', dayOfWeek: 1, dayOfMonth: 1,
    timeZone: browserTimeZone(), recipients: email ? [email.toLowerCase()] : [], note: '', attachPdf: false, enabled: true,
  }
}

/** Create or change a scheduled report: which dashboard, when, and who gets it. */
export default function ReportDialog({ open, report, dashboardId, onClose, onSaved }) {
  const { user } = useAuth()
  const editing = Boolean(report)
  const [form, setForm] = useState(() => emptyForm(user?.email))
  const [dashboards, setDashboards] = useState([])
  const [typed, setTyped] = useState('')
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')

  useEffect(() => {
    if (!open) return
    setError('')
    setTyped('')
    setForm(report
      ? { ...emptyForm(), ...report, dayOfWeek: report.dayOfWeek ?? 1, dayOfMonth: report.dayOfMonth ?? 1, note: report.note ?? '' }
      : emptyForm(user?.email, dashboardId))
    api.get('/dashboards')
      .then(({ data }) => setDashboards(data))
      .catch(() => setError('Your dashboards could not be loaded.'))
  }, [open, report, dashboardId, user?.email])

  const set = (changes) => setForm((f) => ({ ...f, ...changes }))

  /** Adds what was typed; returns false when something in it is not an address. */
  const addTyped = (text = typed) => {
    const parts = splitAddresses(text)
    if (!parts.length) return true
    const bad = parts.filter((p) => !isEmail(p))
    const good = parts.filter((p) => isEmail(p) && !form.recipients.includes(p))
    set({ recipients: [...form.recipients, ...good].slice(0, MAX_RECIPIENTS) })
    setTyped(bad.join(', '))
    return bad.length === 0
  }

  const typedProblem = typed.trim() && splitAddresses(typed).some((p) => !isEmail(p))
  const valid = form.dashboardId && (form.recipients.length > 0 || splitAddresses(typed).some(isEmail)) && /^\d{2}:\d{2}$/.test(form.time) && form.timeZone
    && !typedProblem

  const save = async () => {
    if (!addTyped()) return
    setSaving(true)
    setError('')
    const recipients = [...new Set([...form.recipients, ...splitAddresses(typed).filter(isEmail)])].slice(0, MAX_RECIPIENTS)
    const body = {
      dashboardId: form.dashboardId, frequency: form.frequency, time: form.time,
      dayOfWeek: form.frequency === 'WEEKLY' ? form.dayOfWeek : null,
      dayOfMonth: form.frequency === 'MONTHLY' ? form.dayOfMonth : null,
      timeZone: form.timeZone, recipients, note: form.note.trim() || null, attachPdf: form.attachPdf, enabled: form.enabled,
      version: report?.version,
    }
    try {
      const { data } = editing
        ? await api.put(`/reports/${report.id}`, body)
        : await api.post('/reports', body)
      onSaved(data)
    } catch (err) {
      const fields = err.response?.data?.errors
      setError(fields?.length ? fields.map((f) => `${f.field}: ${f.message}`).join('; ')
        : problemMessage(err, 'The report could not be saved. Please try again.'))
    } finally {
      setSaving(false)
    }
  }

  const outsiders = form.recipients.filter((r) => r !== user?.email?.toLowerCase())

  return (
    <Dialog open={open} onClose={() => !saving && onClose()} fullWidth maxWidth="sm">
      <DialogTitle>{editing ? 'Edit report' : 'Email a dashboard on a schedule'}</DialogTitle>
      <DialogContent>
        <Stack spacing={2.5} sx={{ pt: 1 }}>
          <TextField select label="Dashboard" value={form.dashboardId} required
            onChange={(e) => set({ dashboardId: e.target.value })}>
            {dashboards.length === 0 && <MenuItem value="" disabled>No dashboards yet</MenuItem>}
            {dashboards.map((d) => <MenuItem key={d.id} value={d.id}>{d.name}</MenuItem>)}
          </TextField>

          <Box>
            <Typography variant="subtitle2" gutterBottom>When</Typography>
            <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1}>
              <TextField select label="How often" value={form.frequency} sx={{ minWidth: 200 }}
                onChange={(e) => set({ frequency: e.target.value })}>
                {FREQUENCIES.map((f) => <MenuItem key={f.value} value={f.value}>{f.label}</MenuItem>)}
              </TextField>
              {form.frequency === 'WEEKLY' && (
                <TextField select label="On" value={form.dayOfWeek} sx={{ minWidth: 140 }}
                  onChange={(e) => set({ dayOfWeek: Number(e.target.value) })}>
                  {WEEKDAYS.map((d) => <MenuItem key={d.value} value={d.value}>{d.label}</MenuItem>)}
                </TextField>
              )}
              {form.frequency === 'MONTHLY' && (
                <TextField select label="On day" value={form.dayOfMonth} sx={{ minWidth: 110 }}
                  onChange={(e) => set({ dayOfMonth: Number(e.target.value) })}
                  helperText="Up to 28, so every month has it">
                  {Array.from({ length: 28 }, (_, i) => i + 1).map((d) => <MenuItem key={d} value={d}>{d}</MenuItem>)}
                </TextField>
              )}
              <TextField label="At" type="time" value={form.time} sx={{ minWidth: 120 }}
                onChange={(e) => set({ time: e.target.value })} slotProps={{ inputLabel: { shrink: true } }} />
            </Stack>
            <Autocomplete sx={{ mt: 1.5 }} options={ZONES} value={form.timeZone} disableClearable
              onChange={(_, value) => set({ timeZone: value })}
              renderInput={(params) => <TextField {...params} label="Time zone" />} />
          </Box>

          <Box>
            <Typography variant="subtitle2" gutterBottom>Send to</Typography>
            <Stack direction="row" spacing={0.75} useFlexGap flexWrap="wrap" sx={{ mb: form.recipients.length ? 1 : 0 }}>
              {form.recipients.map((r) => (
                <Chip key={r} label={r} size="small"
                  onDelete={() => set({ recipients: form.recipients.filter((x) => x !== r) })} />
              ))}
            </Stack>
            <TextField label="Add email addresses" fullWidth value={typed} placeholder="name@example.com"
              disabled={form.recipients.length >= MAX_RECIPIENTS}
              onChange={(e) => setTyped(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === 'Enter' || e.key === ',') { e.preventDefault(); addTyped() }
              }}
              onBlur={() => addTyped()}
              error={Boolean(typedProblem)}
              helperText={typedProblem ? 'This is not an email address.'
                : `Press Enter after each address. Up to ${MAX_RECIPIENTS}.`} />
            {outsiders.length > 0 && (
              <Alert severity="info" sx={{ mt: 1.5 }}>
                The numbers are in the email itself, so everyone on this list sees them, even without an account.
              </Alert>
            )}
          </Box>

          <TextField label="Note at the top of the email (optional)" value={form.note} multiline minRows={2}
            onChange={(e) => set({ note: e.target.value })} slotProps={{ htmlInput: { maxLength: 500 } }}
            placeholder="e.g. Numbers for Monday's review" />

          <FormControlLabel label="Also attach the dashboard as a PDF"
            control={<Switch checked={form.attachPdf} onChange={(e) => set({ attachPdf: e.target.checked })} />} />

          {editing && (
            <FormControlLabel label="Report is on"
              control={<Switch checked={form.enabled} onChange={(e) => set({ enabled: e.target.checked })} />} />
          )}

          {error && <Alert severity="error">{error}</Alert>}
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose} disabled={saving}>Cancel</Button>
        <Button variant="contained" onClick={save} disabled={!valid || saving}>
          {saving ? 'Saving…' : editing ? 'Save report' : 'Schedule report'}
        </Button>
      </DialogActions>
    </Dialog>
  )
}
