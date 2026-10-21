import { useEffect, useState } from 'react'
import { Link as RouterLink, useParams } from 'react-router-dom'
import { Alert, Box, Chip, Link, Paper, Stack, Typography } from '@mui/material'
import api from '../api/client.js'
import { download } from '../api/download.js'
import DownloadMenu, { dashboardDownloads } from '../common/DownloadMenu.jsx'
import AppLayout from '../layout/AppLayout.jsx'
import DashboardGrid from './DashboardGrid.jsx'
import { Widget } from './DashboardPage.jsx'

/** A dashboard someone shared with the current user: view only, with live data. */
export default function SharedDashboardPage() {
  const { id } = useParams()
  const [dashboard, setDashboard] = useState(null)
  const [charts, setCharts] = useState({})
  const [error, setError] = useState('')

  useEffect(() => {
    let active = true
    api.get(`/dashboards/shared/${id}`)
      .then(({ data }) => {
        if (!active) return
        setDashboard(data)
        setCharts(Object.fromEntries(data.charts.map((c) => [c.id, c])))
      })
      .catch((err) => active && setError(err.response?.status === 404
        ? 'This dashboard is not shared with you (any more).' : 'The dashboard could not be loaded. Please try again.'))
    return () => { active = false }
  }, [id])

  return (
    <AppLayout maxWidth="xl">
      <Stack spacing={2}>
        <Link component={RouterLink} to="/dashboards" underline="hover">← Dashboards</Link>
        {error && <Alert severity="info">{error}</Alert>}
        {!dashboard && !error && <Typography color="text.secondary">Loading…</Typography>}
        {dashboard && (
          <>
            <Box>
              <Stack direction="row" spacing={1} alignItems="center">
                <Typography variant="h5" component="h1">{dashboard.name}</Typography>
                <Chip size="small" label="Shared with you · view only" />
                <Box sx={{ flexGrow: 1 }} />
                <DownloadMenu items={dashboardDownloads(download, dashboard)} />
              </Stack>
              {dashboard.description && <Typography color="text.secondary">{dashboard.description}</Typography>}
            </Box>
            {dashboard.widgets.length === 0 ? (
              <Paper variant="outlined" sx={{ p: 4, textAlign: 'center' }}>
                <Typography color="text.secondary">This dashboard has no charts yet.</Typography>
              </Paper>
            ) : (
              <DashboardGrid
                items={dashboard.widgets}
                editable={false}
                onChange={() => {}}
                label={(item) => charts[item.chartId]?.name ?? 'Chart'}
                renderItem={(item) => (
                  <Widget chart={charts[item.chartId]} item={item} handle={null} editing={false}
                    dataUrl={`/dashboards/shared/${id}/widgets/${item.id}/data`} />
                )}
              />
            )}
          </>
        )}
      </Stack>
    </AppLayout>
  )
}
