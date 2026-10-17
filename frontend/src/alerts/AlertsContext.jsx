import { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react'
import { Link as RouterLink } from 'react-router-dom'
import { Alert, Button, Snackbar } from '@mui/material'
import api from '../api/client.js'
import { useAuth } from '../auth/AuthContext.jsx'
import { canEditData } from '../auth/roles.js'
import { useLiveEvents } from '../live/LiveContext.jsx'

const AlertsContext = createContext({ unread: 0, refresh: () => {}, lastFired: null })

/**
 * Keeps the number of unread alerts for the sidebar and pops up a message the moment an alert
 * fires. Only Analysts and Admins have alerts.
 */
export function AlertsProvider({ children }) {
  const { user } = useAuth()
  const allowed = canEditData(user?.roles ?? [])
  const [unread, setUnread] = useState(0)
  const [toast, setToast] = useState(null)
  const [lastFired, setLastFired] = useState(null)

  const refresh = useCallback(() => {
    if (!allowed) return
    api.get('/alerts/events/unread-count')
      .then(({ data }) => setUnread(data?.count ?? 0))
      .catch(() => { /* the badge is a nicety; leave it as it is */ })
  }, [allowed])

  useEffect(() => { refresh() }, [refresh])

  useLiveEvents((event) => {
    if (!allowed) return
    if (event.type === 'AlertTriggered') {
      setUnread((n) => n + 1)
      setToast(event)
      setLastFired(event)
    } else if (event.type === 'Resync') {
      refresh()
    }
  })

  const value = useMemo(() => ({ unread, refresh, lastFired }), [unread, refresh, lastFired])

  return (
    <AlertsContext.Provider value={value}>
      {children}
      <Snackbar open={Boolean(toast)} onClose={(_, reason) => reason !== 'clickaway' && setToast(null)}
        autoHideDuration={12000} anchorOrigin={{ vertical: 'top', horizontal: 'right' }}>
        <Alert severity="warning" variant="filled" onClose={() => setToast(null)} sx={{ maxWidth: 440 }}
          action={(
            <Button color="inherit" size="small" component={RouterLink} to="/alerts" onClick={() => setToast(null)}>
              See alerts
            </Button>
          )}>
          {toast?.message ?? toast?.ruleName}
        </Alert>
      </Snackbar>
    </AlertsContext.Provider>
  )
}

export function useAlerts() {
  return useContext(AlertsContext)
}
