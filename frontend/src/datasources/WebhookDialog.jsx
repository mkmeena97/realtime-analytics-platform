import { useEffect, useState } from 'react'
import {
  Alert, Box, Button, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, IconButton, Radio,
  RadioGroup, Stack, Tab, Tabs, TextField, Tooltip, Typography,
} from '@mui/material'
import api from '../api/client.js'
import { problemMessage } from './ApiSourceDialog.jsx'

export const hookUrl = (id) => `${window.location.origin}/api/hooks/${id}`

const SAMPLE = '[{"sensor": "A", "temperature": 21.5}]'

/** The commands that send data to a webhook (or ask an API source to refresh), ready to copy. */
export function hookCommands(url, token, push) {
  const shownToken = token || '<your token>'
  return {
    curl: push
      ? `curl -X POST "${url}" -H "X-Webhook-Token: ${shownToken}" -H "Content-Type: application/json" -d '${SAMPLE}'`
      : `curl -X POST "${url}" -H "X-Webhook-Token: ${shownToken}"`,
    powershell: push
      ? `Invoke-RestMethod -Method Post -Uri "${url}" -Headers @{"X-Webhook-Token"="${shownToken}"} -ContentType "application/json" -Body '${SAMPLE}'`
      : `Invoke-RestMethod -Method Post -Uri "${url}" -Headers @{"X-Webhook-Token"="${shownToken}"}`,
  }
}

function CopyField({ label, value, monospace = false, helperText }) {
  const [copied, setCopied] = useState(false)
  const copy = async () => {
    try {
      await navigator.clipboard.writeText(value)
      setCopied(true)
      setTimeout(() => setCopied(false), 1500)
    } catch {
      // the field can still be selected and copied by hand
    }
  }
  return (
    <TextField label={label} value={value} fullWidth helperText={helperText}
      slotProps={{
        htmlInput: { readOnly: true, style: monospace ? { fontFamily: 'ui-monospace, Consolas, monospace', fontSize: 13 } : undefined },
        input: {
          endAdornment: (
            <Tooltip title={copied ? 'Copied' : 'Copy'}>
              <IconButton aria-label={`Copy ${label.toLowerCase()}`} onClick={copy} edge="end" size="small">
                <span aria-hidden style={{ fontSize: 15 }}>{copied ? '✓' : '⧉'}</span>
              </IconButton>
            </Tooltip>
          ),
        },
      }}
      onFocus={(e) => e.target.select()} />
  )
}

/** Address, token and an example; the token appears only right after it was created. */
function HookDetails({ source, token }) {
  const [tab, setTab] = useState('curl')
  const push = source.type === 'PUSH'
  const url = hookUrl(source.id)
  const commands = hookCommands(url, token, push)
  return (
    <Stack spacing={2}>
      <CopyField label="Webhook address" value={url} />
      {token ? (
        <>
          <CopyField label="Token" value={token} monospace />
          <Alert severity="warning">
            Copy the token now. It is shown only this once; if it is lost, create a new one.
          </Alert>
        </>
      ) : (
        <Typography variant="body2" color="text.secondary">
          Token ending in <strong>{source.hookTokenHint}</strong>. Tokens are not stored, so it cannot be shown again.
        </Typography>
      )}
      <Box>
        <Typography variant="subtitle2" gutterBottom>
          {push ? 'Send records' : 'Ask for a refresh'}: POST to the address with the token in the
          X-Webhook-Token header{push ? ', and JSON records as the body' : ''}.
        </Typography>
        <Tabs value={tab} onChange={(_, v) => setTab(v)} sx={{ minHeight: 36, '& .MuiTab-root': { minHeight: 36 } }}>
          <Tab value="curl" label="curl" />
          <Tab value="powershell" label="PowerShell" />
        </Tabs>
        <CopyField label="Example command" value={commands[tab]} monospace />
        {push && (
          <Typography variant="body2" color="text.secondary" sx={{ mt: 1 }}>
            Send one record, a list of records, or {'{"records": [...]}'}; up to 10,000 records or 5 MB per delivery.
            Each record gets a <code>received_at</code> time, so you can chart it over time.
          </Typography>
        )}
      </Box>
    </Stack>
  )
}

/**
 * Webhooks. Without a source: create a source that receives data by webhook. With one: show its
 * webhook address, create a new token, or (for an API source) turn the refresh webhook on or off.
 */
export default function WebhookDialog({ open, source: initial, onClose, onChanged }) {
  const [source, setSource] = useState(initial ?? null)
  const [token, setToken] = useState('')
  const [name, setName] = useState('')
  const [mode, setMode] = useState('APPEND')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')

  useEffect(() => {
    if (!open) return
    setSource(initial ?? null)
    setToken('')
    setName('')
    setMode('APPEND')
    setError('')
  }, [open, initial])

  const run = async (request) => {
    setBusy(true)
    setError('')
    try {
      const { data } = await request()
      if (data.token) {
        setSource(data.source)
        setToken(data.token)
      } else {
        setSource(data)
      }
      onChanged?.(data.source ?? data)
    } catch (err) {
      setError(problemMessage(err, 'That did not work. Please try again.'))
    } finally {
      setBusy(false)
    }
  }

  const create = () => run(() => api.post('/datasources/push', { name: name.trim(), mode }))
  const newToken = () => run(() => api.post(`/datasources/${source.id}/hook-token`))
  const turnOff = () => run(() => api.delete(`/datasources/${source.id}/hook-token`))

  const creating = !source
  const apiSource = source?.type === 'API'

  return (
    <Dialog open={open} onClose={() => !busy && onClose()} fullWidth maxWidth="sm">
      <DialogTitle>
        {creating ? 'Receive data by webhook' : apiSource ? `Refresh webhook: ${source.name}` : `Webhook: ${source.name}`}
      </DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          {creating && (
            <>
              <Typography color="text.secondary">
                Other systems (an app, a script, a device or a tool like Zapier) send records to a web address,
                and they show up in your charts within seconds.
              </Typography>
              <TextField label="Name" value={name} onChange={(e) => setName(e.target.value)} required autoFocus
                placeholder="e.g. Shop orders" slotProps={{ htmlInput: { maxLength: 200 } }} />
              <RadioGroup value={mode} onChange={(e) => setMode(e.target.value)}>
                <FormControlLabel value="APPEND" control={<Radio />}
                  label={<Box><Typography>Add each delivery</Typography>
                    <Typography variant="body2" color="text.secondary">For events: orders, readings, sign-ups. Keeps the newest 5 million rows.</Typography></Box>} />
                <FormControlLabel value="REPLACE" control={<Radio />} sx={{ mt: 1 }}
                  label={<Box><Typography>Replace the data each time</Typography>
                    <Typography variant="body2" color="text.secondary">For snapshots: stock levels, a current price list.</Typography></Box>} />
              </RadioGroup>
            </>
          )}

          {source && apiSource && !source.hookEnabled && !token && (
            <Typography color="text.secondary">
              This API is fetched on its schedule. With a webhook, the system behind it can say "my data changed"
              and it is fetched again within seconds.
            </Typography>
          )}

          {source && (source.hookEnabled || token) && <HookDetails source={source} token={token} />}

          {error && <Alert severity="error">{error}</Alert>}
        </Stack>
      </DialogContent>
      <DialogActions>
        {source && apiSource && source.hookEnabled && !token && (
          <Button color="error" onClick={turnOff} disabled={busy} sx={{ mr: 'auto' }}>Turn off webhook</Button>
        )}
        {source && (source.hookEnabled || token) && !token && (
          <Button onClick={newToken} disabled={busy}>Create a new token</Button>
        )}
        {source && apiSource && !source.hookEnabled && !token && (
          <Button variant="contained" onClick={newToken} disabled={busy}>Turn on webhook</Button>
        )}
        {creating ? (
          <>
            <Button onClick={onClose} disabled={busy}>Cancel</Button>
            <Button variant="contained" onClick={create} disabled={busy || !name.trim()}>Create webhook</Button>
          </>
        ) : (
          <Button variant={token ? 'contained' : 'text'} onClick={onClose} disabled={busy}>Done</Button>
        )}
      </DialogActions>
    </Dialog>
  )
}
