import { useCallback, useEffect, useState } from 'react'
import { Link as RouterLink } from 'react-router-dom'
import {
  Alert, Button, Card, CardActions, CardContent, CardHeader, Dialog, DialogActions, DialogContent, DialogContentText,
  DialogTitle, Grid, Stack, Typography,
} from '@mui/material'
import api from '../api/client.js'
import { useAuth } from '../auth/AuthContext.jsx'
import { canEditData } from '../auth/roles.js'
import AppLayout from '../layout/AppLayout.jsx'
import PageHeader from '../layout/PageHeader.jsx'
import ChartView from './ChartView.jsx'
import { CHART_TYPES } from './chartOptions.js'

const typeLabel = (type) => CHART_TYPES.find((t) => t.value === type)?.label ?? type

/** All saved charts, each drawn from live data. */
export default function ChartsPage() {
  const { user } = useAuth()
  const canEdit = canEditData(user.roles)
  const [charts, setCharts] = useState(null)
  const [sourceNames, setSourceNames] = useState({})
  const [error, setError] = useState('')
  const [deleting, setDeleting] = useState(null)

  const load = useCallback(() => {
    Promise.all([api.get('/charts'), api.get('/datasources')])
      .then(([chartsRes, sourcesRes]) => {
        setCharts(chartsRes.data)
        setSourceNames(Object.fromEntries(sourcesRes.data.map((s) => [s.id, s.name])))
        setError('')
      })
      .catch(() => setError('Your charts could not be loaded.'))
  }, [])

  useEffect(() => { load() }, [load])

  const remove = async () => {
    try {
      await api.delete(`/charts/${deleting.id}`)
      setDeleting(null)
      load()
    } catch {
      setDeleting(null)
      setError('The chart could not be deleted. Please try again.')
    }
  }

  return (
    <AppLayout maxWidth="xl">
      <Stack spacing={3}>
        <PageHeader
          flush
          title="Charts"
          description="Every chart you have saved, drawn from live data. Add them to dashboards, or change them here."
          actions={canEdit && <Button variant="contained" component={RouterLink} to="/charts/new">New chart</Button>}
        />
        {error && <Alert severity="error">{error}</Alert>}
        {charts === null && !error && <Typography color="text.secondary">Loading…</Typography>}
        {charts?.length === 0 && (
          <Typography color="text.secondary">
            No charts yet. {canEdit ? 'Create one from a data source with "New chart".' : ''}
          </Typography>
        )}
        <Grid container spacing={3}>
          {charts?.map((chart) => (
            <Grid key={chart.id} size={{ xs: 12, lg: chart.type === 'KPI' ? 4 : 6 }}>
              <Card variant="outlined">
                <CardHeader
                  title={chart.name}
                  subheader={`${typeLabel(chart.type)} · ${sourceNames[chart.dataSourceId] ?? 'Data source'}`}
                  slotProps={{ title: { variant: 'h6', component: 'h2' } }}
                />
                <CardContent>
                  <ChartView sourceId={chart.dataSourceId} type={chart.type} config={chart.config} height={280} kpiLabel={false} />
                </CardContent>
                {canEdit && (
                  <CardActions>
                    <Button size="small" component={RouterLink} to={`/charts/${chart.id}`}>Edit</Button>
                    <Button size="small" color="error" onClick={() => setDeleting(chart)}>Delete</Button>
                  </CardActions>
                )}
              </Card>
            </Grid>
          ))}
        </Grid>
      </Stack>

      <Dialog open={Boolean(deleting)} onClose={() => setDeleting(null)}>
        <DialogTitle>Delete this chart?</DialogTitle>
        <DialogContent>
          <DialogContentText>"{deleting?.name}" will be permanently deleted. The data source is not affected.</DialogContentText>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setDeleting(null)}>Cancel</Button>
          <Button color="error" variant="contained" onClick={remove}>Delete</Button>
        </DialogActions>
      </Dialog>
    </AppLayout>
  )
}
