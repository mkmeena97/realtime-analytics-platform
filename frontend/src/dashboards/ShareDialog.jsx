import { useEffect, useState } from 'react'
import {
  Alert, Button, CircularProgress, Dialog, DialogActions, DialogContent, DialogContentText, DialogTitle, IconButton,
  List, ListItem, ListItemText, Stack, TextField, Tooltip, Typography,
} from '@mui/material'
import api from '../api/client.js'

/** Who a dashboard is shared with (view only), and adding or removing people. */
export default function ShareDialog({ open, dashboard, onClose }) {
  const [shares, setShares] = useState(null)
  const [email, setEmail] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  useEffect(() => {
    if (!open) return undefined
    let active = true
    setShares(null)
    setEmail('')
    setError('')
    api.get(`/dashboards/${dashboard.id}/shares`)
      .then((res) => active && setShares(res.data))
      .catch(() => active && setError('The list of people could not be loaded.'))
    return () => { active = false }
  }, [open, dashboard.id])

  const add = async (event) => {
    event.preventDefault()
    setBusy(true)
    setError('')
    try {
      const { data } = await api.post(`/dashboards/${dashboard.id}/shares`, { email: email.trim() })
      setShares((list) => [...(list ?? []).filter((s) => s.recipientId !== data.recipientId), data])
      setEmail('')
    } catch (err) {
      setError(err.response?.data?.detail
        ?? (err.response?.status === 400 ? 'Enter a valid email address.' : 'The dashboard could not be shared. Please try again.'))
    } finally {
      setBusy(false)
    }
  }

  const remove = async (share) => {
    setError('')
    try {
      await api.delete(`/dashboards/${dashboard.id}/shares/${encodeURIComponent(share.recipientId)}`)
      setShares((list) => list.filter((s) => s.recipientId !== share.recipientId))
    } catch {
      setError('That did not work. Please try again.')
    }
  }

  return (
    <Dialog open={open} onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>Share "{dashboard.name}"</DialogTitle>
      <DialogContent>
        <DialogContentText sx={{ mb: 2 }}>
          People you add can view this dashboard and its charts, including live updates. They cannot change
          it or see your data sources and other charts.
        </DialogContentText>
        <Stack component="form" direction="row" spacing={1} onSubmit={add} sx={{ mb: 2 }}>
          <TextField label="Email address" type="email" value={email} onChange={(e) => setEmail(e.target.value)}
            size="small" fullWidth inputProps={{ maxLength: 320 }} />
          <Button type="submit" variant="contained" disabled={!email.trim() || busy}>Share</Button>
        </Stack>
        {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
        {shares === null && !error && <CircularProgress size={24} aria-label="Loading" />}
        {shares?.length === 0 && <Typography color="text.secondary">Not shared with anyone yet.</Typography>}
        {shares?.length > 0 && (
          <List dense aria-label="Shared with">
            {shares.map((share) => (
              <ListItem key={share.recipientId} divider
                secondaryAction={(
                  <Tooltip title="Stop sharing">
                    <IconButton edge="end" aria-label={`Stop sharing with ${share.email}`} onClick={() => remove(share)}>
                      <span aria-hidden style={{ fontSize: 18, lineHeight: 1 }}>×</span>
                    </IconButton>
                  </Tooltip>
                )}>
                <ListItemText primary={share.name || share.email} secondary={share.name ? share.email : null} />
              </ListItem>
            ))}
          </List>
        )}
      </DialogContent>
      <DialogActions><Button onClick={onClose}>Done</Button></DialogActions>
    </Dialog>
  )
}
