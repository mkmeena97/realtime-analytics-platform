import { useEffect, useState } from 'react'
import {
  Alert, Box, Button, CircularProgress, Dialog, DialogActions, DialogContent, DialogTitle, IconButton,
  MenuItem, Stack, Table, TableBody, TableCell, TableContainer, TableHead, TableRow, TextField, Typography,
} from '@mui/material'
import api from '../api/client.js'
import { INTERVALS } from './refreshFormat.js'

const AUTH_TYPES = [
  { value: 'NONE', label: 'None' },
  { value: 'BEARER', label: 'Bearer token' },
  { value: 'BASIC', label: 'User name and password' },
  { value: 'API_KEY_HEADER', label: 'API key in a header' },
  { value: 'API_KEY_QUERY', label: 'API key in the URL' },
]

const SECRET_LABEL = { BEARER: 'Access token', BASIC: 'Password', API_KEY_HEADER: 'API key', API_KEY_QUERY: 'API key' }

const EMPTY = {
  name: '', url: '', method: 'GET', body: '', headers: [], recordsPath: '',
  authType: 'NONE', authName: '', username: '', secret: '', refreshIntervalSeconds: 300,
}

function cell(value) {
  if (value === null || value === undefined) return ''
  return typeof value === 'object' ? JSON.stringify(value) : String(value)
}

function Preview({ preview }) {
  const shown = preview.rows.slice(0, 5)
  return (
    <Box>
      <Alert severity="success" sx={{ mb: 1 }}>
        Found {preview.rowCount.toLocaleString()} record{preview.rowCount === 1 ? '' : 's'} with {preview.columns.length} column
        {preview.columns.length === 1 ? '' : 's'}{preview.recordsPath ? ` at "${preview.recordsPath}"` : ''}.
      </Alert>
      <TableContainer sx={{ maxHeight: 240, border: 1, borderColor: 'divider', borderRadius: 1 }}>
        <Table size="small" stickyHeader aria-label="Preview">
          <TableHead>
            <TableRow>
              {preview.columns.map((c) => (
                <TableCell key={c.name} sx={{ whiteSpace: 'nowrap' }}>
                  {c.name} <Typography component="span" variant="caption" color="text.secondary">{c.type}</Typography>
                </TableCell>
              ))}
            </TableRow>
          </TableHead>
          <TableBody>
            {shown.map((row, i) => (
              <TableRow key={i}>
                {preview.columns.map((c) => (
                  <TableCell key={c.name} sx={{ whiteSpace: 'nowrap', maxWidth: 240, overflow: 'hidden', textOverflow: 'ellipsis' }}>
                    {cell(row[c.name])}
                  </TableCell>
                ))}
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </TableContainer>
    </Box>
  )
}

/** A message for a failed request: the server's reason, or what kind of failure it was. */
export function problemMessage(err, fallback) {
  if (err.response?.data?.detail) return err.response.data.detail
  if (err.code === 'ECONNABORTED') return 'The API took too long to answer. Try again, or check the address.'
  const status = err.response?.status
  if (!err.response || status === 502 || status === 503 || status === 504) {
    return 'The data source service is not reachable. Check that it is running, then try again.'
  }
  return fallback
}

/** Connect a REST API as a data source, or edit an existing connection (sourceId set). */
export default function ApiSourceDialog({ open, sourceId, onClose, onSaved }) {
  const editing = Boolean(sourceId)
  const [form, setForm] = useState(EMPTY)
  const [hasSecret, setHasSecret] = useState(false)
  const [loading, setLoading] = useState(false)
  const [testing, setTesting] = useState(false)
  const [saving, setSaving] = useState(false)
  const [preview, setPreview] = useState(null)
  const [error, setError] = useState('')

  useEffect(() => {
    if (!open) return undefined
    setPreview(null)
    setError('')
    setHasSecret(false)
    if (!sourceId) {
      setForm(EMPTY)
      return undefined
    }
    let active = true
    setLoading(true)
    api.get(`/datasources/${sourceId}/api`)
      .then(({ data }) => {
        if (!active) return
        setForm({
          ...EMPTY, ...data, body: data.body ?? '', authName: data.authName ?? '', username: data.username ?? '',
          headers: data.headers ?? [], secret: '',
        })
        setHasSecret(data.hasSecret)
      })
      .catch(() => active && setError('The connection settings could not be loaded.'))
      .finally(() => active && setLoading(false))
    return () => { active = false }
  }, [open, sourceId])

  const set = (field) => (e) => { setForm((f) => ({ ...f, [field]: e.target.value })); setPreview(null) }
  const setHeader = (index, field, value) => {
    setForm((f) => ({ ...f, headers: f.headers.map((h, i) => (i === index ? { ...h, [field]: value } : h)) }))
  }

  const payload = () => ({
    ...form,
    name: form.name.trim(),
    url: form.url.trim(),
    body: form.method === 'POST' ? form.body : null,
    headers: form.headers.filter((h) => h.name.trim()),
    secret: form.authType === 'NONE' ? null : form.secret,
  })

  const test = async () => {
    setTesting(true)
    setError('')
    setPreview(null)
    try {
      const query = editing ? `?sourceId=${sourceId}` : ''
      // Testing waits for the API (up to 30 s on the server), so allow longer than the usual 15 s.
      const { data } = await api.post(`/datasources/api/test${query}`, payload(), { timeout: 45000 })
      setPreview(data)
      setForm((f) => ({ ...f, recordsPath: data.recordsPath }))
    } catch (err) {
      setError(problemMessage(err, 'The API test did not finish. Please try again.'))
    } finally {
      setTesting(false)
    }
  }

  const save = async () => {
    setSaving(true)
    setError('')
    try {
      const { data } = editing
        ? await api.put(`/datasources/${sourceId}/api`, payload())
        : await api.post('/datasources/api', payload())
      onSaved(data)
    } catch (err) {
      const fieldErrors = err.response?.data?.errors
      setError(fieldErrors?.length
        ? fieldErrors.map((e) => `${e.field}: ${e.message}`).join('; ')
        : problemMessage(err, 'The connection could not be saved. Please try again.'))
    } finally {
      setSaving(false)
    }
  }

  const needsSecret = form.authType !== 'NONE'
  const secretMissing = needsSecret && !form.secret && !(editing && hasSecret)
  const busy = testing || saving || loading
  const canTest = form.url.trim() && !secretMissing && !busy
  const canSave = canTest && form.name.trim()

  return (
    <Dialog open={open} onClose={() => !busy && onClose()} fullWidth maxWidth="md">
      <DialogTitle>{editing ? 'Edit API connection' : 'Connect an API'}</DialogTitle>
      <DialogContent>
        {loading ? <CircularProgress aria-label="Loading connection" /> : (
          <Stack spacing={2} sx={{ pt: 1 }}>
            <TextField label="Name" value={form.name} onChange={set('name')} required inputProps={{ maxLength: 200 }} />
            <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
              <TextField select label="Method" value={form.method} onChange={set('method')} sx={{ minWidth: 110 }}>
                <MenuItem value="GET">GET</MenuItem>
                <MenuItem value="POST">POST</MenuItem>
              </TextField>
              <TextField label="URL" value={form.url} onChange={set('url')} required fullWidth
                placeholder="https://api.example.com/v1/orders" inputProps={{ maxLength: 2000 }} />
            </Stack>
            {form.method === 'POST' && (
              <TextField label="Request body (JSON)" value={form.body} onChange={set('body')} multiline minRows={3}
                inputProps={{ style: { fontFamily: 'monospace' } }} />
            )}

            <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
              <TextField select label="Authentication" value={form.authType} onChange={set('authType')} sx={{ minWidth: 220 }}>
                {AUTH_TYPES.map((a) => <MenuItem key={a.value} value={a.value}>{a.label}</MenuItem>)}
              </TextField>
              {form.authType === 'BASIC' && (
                <TextField label="User name" value={form.username} onChange={set('username')} fullWidth />
              )}
              {(form.authType === 'API_KEY_HEADER' || form.authType === 'API_KEY_QUERY') && (
                <TextField label={form.authType === 'API_KEY_HEADER' ? 'Header name' : 'Parameter name'}
                  value={form.authName} onChange={set('authName')} fullWidth
                  placeholder={form.authType === 'API_KEY_HEADER' ? 'X-API-Key' : 'api_key'} />
              )}
              {needsSecret && (
                <TextField label={SECRET_LABEL[form.authType]} type="password" value={form.secret} onChange={set('secret')}
                  fullWidth autoComplete="new-password"
                  placeholder={editing && hasSecret ? 'Saved. Leave empty to keep it' : ''}
                  helperText="Stored encrypted. It is never shown again." />
              )}
            </Stack>

            <Box>
              <Typography variant="subtitle2" gutterBottom>Extra headers</Typography>
              {form.headers.map((h, i) => (
                <Stack key={i} direction="row" spacing={1} sx={{ mb: 1 }}>
                  <TextField size="small" label="Header" value={h.name} onChange={(e) => setHeader(i, 'name', e.target.value)} />
                  <TextField size="small" label="Value" value={h.value} fullWidth onChange={(e) => setHeader(i, 'value', e.target.value)} />
                  <IconButton aria-label={`Remove header ${h.name || i + 1}`}
                    onClick={() => setForm((f) => ({ ...f, headers: f.headers.filter((_, j) => j !== i) }))}>
                    <span aria-hidden>×</span>
                  </IconButton>
                </Stack>
              ))}
              {form.headers.length < 20 && (
                <Button size="small" onClick={() => setForm((f) => ({ ...f, headers: [...f.headers, { name: '', value: '' }] }))}>
                  Add header
                </Button>
              )}
            </Box>

            <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
              <TextField label="Records path" value={form.recordsPath} onChange={set('recordsPath')} fullWidth
                placeholder="e.g. data.items"
                helperText="Where the list of records is in the response. Leave empty to find it automatically." />
              <TextField select label="Refresh" value={form.refreshIntervalSeconds} onChange={set('refreshIntervalSeconds')}
                sx={{ minWidth: 200 }}>
                {INTERVALS.map((i) => <MenuItem key={i.seconds} value={i.seconds}>{i.label}</MenuItem>)}
              </TextField>
            </Stack>

            {error && <Alert severity="error">{error}</Alert>}
            {preview && <Preview preview={preview} />}
          </Stack>
        )}
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose} disabled={busy}>Cancel</Button>
        <Button onClick={test} disabled={!canTest}>
          {testing ? 'Testing…' : 'Test connection'}
        </Button>
        <Button variant="contained" onClick={save} disabled={!canSave}>
          {saving ? 'Saving…' : editing ? 'Save changes' : 'Connect'}
        </Button>
      </DialogActions>
    </Dialog>
  )
}
