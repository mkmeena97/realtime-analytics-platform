import { useState } from 'react'
import { Button, CircularProgress, ListItemText, Menu, MenuItem, Snackbar } from '@mui/material'

/**
 * A "Download" button with a menu of file types. Each item's {@code run} downloads the file and may
 * return a message to show (e.g. that only part of the data fitted).
 */
export default function DownloadMenu({ items, label = 'Download', variant = 'text', size }) {
  const [anchor, setAnchor] = useState(null)
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState('')

  const pick = async (item) => {
    setAnchor(null)
    setBusy(true)
    try {
      const note = await item.run()
      if (note) setMessage(note)
    } catch (err) {
      setMessage(err.message || 'The download did not work. Please try again.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <>
      <Button variant={variant} size={size} onClick={(e) => setAnchor(e.currentTarget)} disabled={busy}
        aria-haspopup="menu" startIcon={busy ? <CircularProgress size={14} aria-label="Preparing the file" /> : null}>
        {busy ? 'Preparing…' : label}
      </Button>
      <Menu anchorEl={anchor} open={Boolean(anchor)} onClose={() => setAnchor(null)}>
        {items.map((item) => (
          <MenuItem key={item.label} onClick={() => pick(item)}>
            <ListItemText primary={item.label} secondary={item.hint} />
          </MenuItem>
        ))}
      </Menu>
      <Snackbar open={Boolean(message)} autoHideDuration={8000} onClose={() => setMessage('')} message={message} />
    </>
  )
}

const zone = () => {
  try {
    return Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC'
  } catch {
    return 'UTC'
  }
}

/** Menu items for downloading a whole dashboard. */
export function dashboardDownloads(download, dashboard) {
  const get = (format) => () => download({
    url: `/reports/dashboards/${dashboard.id}/export`, params: { format, zone: zone() },
    fallbackName: `${dashboard.name}.${format}`,
  }).then(() => null)
  return [
    { label: 'PDF', hint: 'Every chart, ready to print or send', run: get('pdf') },
    { label: 'Excel', hint: 'The numbers behind each chart', run: get('xlsx') },
  ]
}
