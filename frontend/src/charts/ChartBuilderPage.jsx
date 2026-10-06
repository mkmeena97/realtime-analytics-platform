import { useEffect, useMemo, useState } from 'react'
import { Link as RouterLink, useNavigate, useParams, useSearchParams } from 'react-router-dom'
import {
  Alert, Box, Button, Chip, Dialog, DialogActions, DialogContent, DialogContentText, DialogTitle, Grid, IconButton,
  Link, MenuItem, Paper, Stack, TextField, ToggleButton, ToggleButtonGroup, Tooltip, Typography,
} from '@mui/material'
import api from '../api/client.js'
import { useAuth } from '../auth/AuthContext.jsx'
import { canEditData } from '../auth/roles.js'
import AppLayout from '../layout/AppLayout.jsx'
import FilterDialog from '../table/FilterDialog.jsx'
import { describeFilter } from '../table/tableFormat.js'
import ChartView from './ChartView.jsx'
import {
  AGGREGATION_LABELS, CHART_TYPES, aggregationsFor, isTemporal, shapeProblem,
} from './chartOptions.js'

const PREVIEW_DELAY_MS = 400
const ROWS = '__rows__' // "count rows" has no column
const GRANULARITIES = [
  { value: 'DAY', label: 'Day' }, { value: 'WEEK', label: 'Week' }, { value: 'MONTH', label: 'Month' },
  { value: 'QUARTER', label: 'Quarter' }, { value: 'YEAR', label: 'Year' },
]
const SORTS = [
  { value: 'VALUE_DESC', label: 'Largest first' }, { value: 'VALUE_ASC', label: 'Smallest first' },
  { value: 'LABEL_ASC', label: 'A to Z / oldest first' }, { value: 'LABEL_DESC', label: 'Z to A / newest first' },
]
const LIMITS = [10, 20, 50, 100, 200]

const numeric = (c) => c.type === 'INTEGER' || c.type === 'DECIMAL'

/** A sensible first chart: the first text (or date) column against the total of the first number column. */
export function defaultConfig(columns) {
  const group = columns.find((c) => c.type === 'TEXT') ?? columns.find((c) => isTemporal(c.type)) ?? columns[0]
  const measureColumn = columns.find(numeric)
  return {
    dimension: group ? { column: group.name, granularity: isTemporal(group.type) ? 'MONTH' : null } : null,
    measures: [measureColumn ? { column: measureColumn.name, aggregation: 'SUM' } : { column: null, aggregation: 'COUNT' }],
    filters: [],
    sort: group && isTemporal(group.type) ? 'LABEL_ASC' : 'VALUE_DESC',
    limit: 20,
  }
}

/** Keeps the settings drawable when the chart type changes. */
export function adaptToType(type, config, columns) {
  if (type === 'KPI') return { ...config, dimension: null, measures: config.measures.slice(0, 1) }
  const next = { ...config, measures: type === 'PIE' ? config.measures.slice(0, 1) : config.measures }
  if (!next.dimension) {
    const fallback = defaultConfig(columns).dimension
    next.dimension = fallback
  }
  return next
}

function useDebounced(value, delay) {
  const [debounced, setDebounced] = useState(value)
  useEffect(() => {
    const timer = setTimeout(() => setDebounced(value), delay)
    return () => clearTimeout(timer)
  }, [value, delay])
  return debounced
}

export default function ChartBuilderPage() {
  const { id } = useParams()
  const [params] = useSearchParams()
  const navigate = useNavigate()
  const { user } = useAuth()
  const canEdit = canEditData(user.roles)
  const editing = Boolean(id)

  const [sources, setSources] = useState([])
  const [sourceId, setSourceId] = useState(params.get('source') ?? '')
  const [columns, setColumns] = useState([])
  const [name, setName] = useState('')
  const [type, setType] = useState('BAR')
  const [config, setConfig] = useState(null)
  const [version, setVersion] = useState(null)
  const [error, setError] = useState('')
  const [saving, setSaving] = useState(false)
  const [filterOpen, setFilterOpen] = useState(false)
  const [confirmDelete, setConfirmDelete] = useState(false)

  // Editing: load the chart first; it decides the data source.
  useEffect(() => {
    if (!editing) return
    api.get(`/charts/${id}`)
      .then(({ data }) => {
        setName(data.name); setType(data.type); setConfig(data.config); setVersion(data.version)
        setSourceId(data.dataSourceId)
      })
      .catch((err) => setError(err.response?.status === 404 ? 'This chart was not found.' : 'The chart could not be loaded.'))
  }, [editing, id])

  // New chart: offer the ready data sources.
  useEffect(() => {
    if (editing) return
    api.get('/datasources')
      .then(({ data }) => setSources(data.filter((s) => s.status === 'READY')))
      .catch(() => setError('Your data sources could not be loaded.'))
  }, [editing])

  // The source's columns drive every choice in the form.
  useEffect(() => {
    if (!sourceId) return
    api.get(`/datasources/${sourceId}`)
      .then(({ data }) => {
        setColumns(data.columns ?? [])
        if (!editing) {
          setConfig(defaultConfig(data.columns ?? []))
          setName((current) => current || `${data.name} chart`)
        }
      })
      .catch(() => setError('The data source could not be loaded.'))
  }, [sourceId, editing])

  const preview = useDebounced(config, PREVIEW_DELAY_MS)
  const problem = config ? shapeProblem(type, config) : null
  const columnType = useMemo(() => Object.fromEntries(columns.map((c) => [c.name, c.type])), [columns])

  const update = (changes) => setConfig((current) => ({ ...current, ...changes }))

  const changeType = (next) => {
    if (!next) return
    setType(next)
    setConfig((current) => adaptToType(next, current, columns))
  }

  const changeDimension = (column) => {
    update({
      dimension: { column, granularity: isTemporal(columnType[column]) ? 'MONTH' : null },
      sort: isTemporal(columnType[column]) ? 'LABEL_ASC' : config.sort,
    })
  }

  const changeMeasure = (index, changes) => {
    const measures = config.measures.map((m, i) => {
      if (i !== index) return m
      const next = { ...m, ...changes }
      const allowed = aggregationsFor(next.column ? columnType[next.column] : null)
      if (!allowed.includes(next.aggregation)) next.aggregation = allowed[0]
      return next
    })
    update({ measures })
  }

  const save = async () => {
    setSaving(true)
    setError('')
    const body = { name: name.trim(), dataSourceId: sourceId, type, config, version }
    try {
      if (editing) await api.put(`/charts/${id}`, body)
      else await api.post('/charts', body)
      navigate('/charts')
    } catch (err) {
      setError(err.response?.data?.detail ?? 'The chart could not be saved. Please try again.')
    } finally {
      setSaving(false)
    }
  }

  const remove = async () => {
    try {
      await api.delete(`/charts/${id}`)
      navigate('/charts')
    } catch {
      setConfirmDelete(false)
      setError('The chart could not be deleted. Please try again.')
    }
  }

  const multipleMeasures = type === 'BAR' || type === 'LINE'

  return (
    <AppLayout maxWidth="xl">
      <Stack spacing={2}>
        <Link component={RouterLink} to="/charts" underline="hover">← Charts</Link>
        <Typography variant="h5" component="h1">{editing ? 'Edit chart' : 'New chart'}</Typography>
        {error && <Alert severity="error">{error}</Alert>}

        <Grid container spacing={3}>
          <Grid size={{ xs: 12, md: 4 }}>
            <Paper variant="outlined" sx={{ p: 2 }}>
              <Stack spacing={2}>
                <TextField label="Chart name" value={name} onChange={(e) => setName(e.target.value)}
                  slotProps={{ htmlInput: { maxLength: 200 } }} fullWidth />

                {!editing && (
                  <TextField select label="Data source" value={sourceId} onChange={(e) => setSourceId(e.target.value)} fullWidth
                    helperText={sources.length === 0 ? 'Upload a file first; only ready data sources are listed.' : ' '}>
                    {sources.map((s) => <MenuItem key={s.id} value={s.id}>{s.name}</MenuItem>)}
                  </TextField>
                )}

                {config && (
                  <>
                    <Box>
                      <Typography variant="subtitle2" gutterBottom>Chart type</Typography>
                      <ToggleButtonGroup exclusive size="small" value={type} onChange={(_, v) => changeType(v)} aria-label="Chart type">
                        {CHART_TYPES.map((t) => <ToggleButton key={t.value} value={t.value}>{t.label}</ToggleButton>)}
                      </ToggleButtonGroup>
                    </Box>

                    {type !== 'KPI' && (
                      <Stack direction="row" spacing={1}>
                        <TextField select label={type === 'PIE' ? 'Split by' : 'Group by'} fullWidth
                          value={config.dimension?.column ?? ''} onChange={(e) => changeDimension(e.target.value)}>
                          {columns.map((c) => <MenuItem key={c.name} value={c.name}>{c.name}</MenuItem>)}
                        </TextField>
                        {config.dimension && isTemporal(columnType[config.dimension.column]) && (
                          <TextField select label="By" sx={{ minWidth: 120 }} value={config.dimension.granularity ?? 'DAY'}
                            onChange={(e) => update({ dimension: { ...config.dimension, granularity: e.target.value } })}>
                            {GRANULARITIES.map((g) => <MenuItem key={g.value} value={g.value}>{g.label}</MenuItem>)}
                          </TextField>
                        )}
                      </Stack>
                    )}

                    <Box>
                      <Typography variant="subtitle2" gutterBottom>{config.measures.length > 1 ? 'Values' : 'Value'}</Typography>
                      <Stack spacing={1}>
                        {config.measures.map((measure, i) => (
                          <Stack key={i} direction="row" spacing={1} alignItems="center">
                            <TextField select size="small" label="Calculate" sx={{ minWidth: 140 }} value={measure.aggregation}
                              onChange={(e) => changeMeasure(i, { aggregation: e.target.value })}>
                              {aggregationsFor(measure.column ? columnType[measure.column] : null).map((a) => (
                                <MenuItem key={a} value={a}>{AGGREGATION_LABELS[a]}</MenuItem>
                              ))}
                            </TextField>
                            <TextField select size="small" label="Of" fullWidth value={measure.column ?? ROWS}
                              onChange={(e) => changeMeasure(i, { column: e.target.value === ROWS ? null : e.target.value })}>
                              <MenuItem value={ROWS}>Rows</MenuItem>
                              {columns.map((c) => <MenuItem key={c.name} value={c.name}>{c.name}</MenuItem>)}
                            </TextField>
                            {config.measures.length > 1 && (
                              <Tooltip title="Remove value">
                                <IconButton aria-label={`Remove value ${i + 1}`}
                                  onClick={() => update({ measures: config.measures.filter((_, j) => j !== i) })}>×</IconButton>
                              </Tooltip>
                            )}
                          </Stack>
                        ))}
                        {multipleMeasures && config.measures.length < 5 && (
                          <Button size="small" sx={{ alignSelf: 'flex-start' }}
                            onClick={() => update({ measures: [...config.measures, { column: null, aggregation: 'COUNT' }] })}>
                            Add value
                          </Button>
                        )}
                      </Stack>
                    </Box>

                    {type !== 'KPI' && (
                      <Stack direction="row" spacing={1}>
                        <TextField select label="Order" fullWidth value={config.sort} onChange={(e) => update({ sort: e.target.value })}>
                          {SORTS.map((s) => <MenuItem key={s.value} value={s.value}>{s.label}</MenuItem>)}
                        </TextField>
                        <TextField select label="Show up to" sx={{ minWidth: 120 }} value={config.limit}
                          onChange={(e) => update({ limit: Number(e.target.value) })}>
                          {LIMITS.map((l) => <MenuItem key={l} value={l}>{l} groups</MenuItem>)}
                        </TextField>
                      </Stack>
                    )}

                    <Box>
                      <Stack direction="row" alignItems="center" justifyContent="space-between">
                        <Typography variant="subtitle2">Filters</Typography>
                        <Button size="small" onClick={() => setFilterOpen(true)}>Add filter</Button>
                      </Stack>
                      <Stack direction="row" spacing={1} useFlexGap flexWrap="wrap">
                        {config.filters.length === 0 && <Typography variant="body2" color="text.secondary">All rows are included.</Typography>}
                        {config.filters.map((f, i) => (
                          <Chip key={`${i}-${describeFilter(f)}`} label={describeFilter(f)}
                            onDelete={() => update({ filters: config.filters.filter((_, j) => j !== i) })} />
                        ))}
                      </Stack>
                    </Box>
                  </>
                )}

                {problem && <Alert severity="info">{problem}</Alert>}
                {canEdit && (
                  <Stack direction="row" spacing={1}>
                    <Button variant="contained" onClick={save}
                      disabled={saving || !config || !sourceId || !name.trim() || Boolean(problem)}>
                      {saving ? 'Saving…' : 'Save chart'}
                    </Button>
                    {editing && <Button color="error" onClick={() => setConfirmDelete(true)}>Delete</Button>}
                  </Stack>
                )}
              </Stack>
            </Paper>
          </Grid>

          <Grid size={{ xs: 12, md: 8 }}>
            <Paper variant="outlined" sx={{ p: 2 }}>
              <Typography variant="h6" component="h2" gutterBottom>{name || 'Preview'}</Typography>
              {!sourceId && <Typography color="text.secondary">Choose a data source to see a preview.</Typography>}
              {sourceId && preview && !shapeProblem(type, preview) && (
                <ChartView sourceId={sourceId} type={type} config={preview} height={420} />
              )}
            </Paper>
          </Grid>
        </Grid>
      </Stack>

      <FilterDialog open={filterOpen} columns={columns} onClose={() => setFilterOpen(false)}
        onAdd={(filter) => { setFilterOpen(false); update({ filters: [...config.filters, filter] }) }} />

      <Dialog open={confirmDelete} onClose={() => setConfirmDelete(false)}>
        <DialogTitle>Delete this chart?</DialogTitle>
        <DialogContent><DialogContentText>"{name}" will be permanently deleted. The data source is not affected.</DialogContentText></DialogContent>
        <DialogActions>
          <Button onClick={() => setConfirmDelete(false)}>Cancel</Button>
          <Button color="error" variant="contained" onClick={remove}>Delete</Button>
        </DialogActions>
      </Dialog>
    </AppLayout>
  )
}
