import { useEffect, useMemo, useState } from 'react'
import { Link as RouterLink, useNavigate, useParams, useSearchParams } from 'react-router-dom'
import {
  Accordion, AccordionDetails, AccordionSummary, Alert, Box, Button, Chip, Dialog, DialogActions, DialogContent,
  DialogContentText, DialogTitle, FormControlLabel, Grid, IconButton, Link, MenuItem, Paper, Stack, Switch, TextField,
  ToggleButton, ToggleButtonGroup, Tooltip, Typography,
} from '@mui/material'
import api from '../api/client.js'
import { useAuth } from '../auth/AuthContext.jsx'
import { canEditData } from '../auth/roles.js'
import AppLayout from '../layout/AppLayout.jsx'
import { useResolvedMode } from '../theme/useResolvedMode.js'
import FilterDialog from '../table/FilterDialog.jsx'
import { describeFilter } from '../table/tableFormat.js'
import ChartView from './ChartView.jsx'
import {
  AGGREGATION_LABELS, CHART_TYPES, SERIES_COLORS, SPLITTABLE, aggregationsFor, isTemporal, shapeProblem,
} from './chartOptions.js'
import { DRILL_TYPES, MAX_DRILL, drillLevels } from './drill.js'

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
const SERIES_LIMITS = [3, 5, 7]
const NUMBER_FORMATS = [
  { value: 'AUTO', label: 'Automatic' }, { value: 'NUMBER', label: 'Number (1,234.5)' },
  { value: 'COMPACT', label: 'Short (1.2K)' }, { value: 'CURRENCY', label: 'Currency' },
  { value: 'PERCENT', label: 'Percent (0.25 → 25%)' },
]
const CURRENCIES = ['INR', 'USD', 'EUR', 'GBP', 'JPY', 'AUD', 'CAD', 'SGD', 'AED']
const NONE = '__none__' // the "no column" choice in selects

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

const GRANULARITY_WORDS = { DAY: 'day', WEEK: 'week', MONTH: 'month', QUARTER: 'quarter', YEAR: 'year' }

/** What clicking a group in this chart will do, in a sentence. */
export function drillHint(config, columnType) {
  const levels = drillLevels(config).slice(1)
  if (!levels.length) {
    return 'Add a level so that clicking a bar, slice or row shows it broken down, e.g. region, then city.'
  }
  const describe = (l) => (isTemporal(columnType[l.column]) || l.granularity
    ? (l.column === config.dimension.column ? `by ${GRANULARITY_WORDS[l.granularity]}` : `by ${l.column} (${GRANULARITY_WORDS[l.granularity ?? 'MONTH']})`)
    : `by ${l.column}`)
  return `Clicking a group shows it ${levels.slice(0, MAX_DRILL).map(describe).join(', then ')}.`
}

/** Keeps the settings drawable when the chart type changes. */
export function adaptToType(type, config, columns) {
  const breakdown = SPLITTABLE.includes(type) ? config.breakdown ?? null : null
  if (type === 'KPI') return { ...config, dimension: null, breakdown: null, measures: config.measures.slice(0, 1) }
  let measures = config.measures
  if (type === 'PIE' || breakdown) measures = measures.slice(0, 1)
  if (type === 'SCATTER') {
    measures = measures.slice(0, 2)
    if (measures.length < 2) measures = [...measures, { column: null, aggregation: 'COUNT' }]
  }
  const next = { ...config, measures, breakdown }
  if (!next.dimension && type !== 'TABLE') {
    next.dimension = defaultConfig(columns).dimension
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

  const mode = useResolvedMode()
  const display = config?.display ?? {}
  const setDisplay = (changes) => update({ display: { ...display, ...changes } })
  const split = Boolean(config?.breakdown)
  const maxMeasures = type === 'SCATTER' ? 2 : split ? 1 : ['BAR', 'LINE', 'AREA', 'TABLE'].includes(type) ? 5 : 1
  const multipleMeasures = maxMeasures > 1
  const seriesCount = split ? 2 : config?.measures.length ?? 1
  const cartesian = ['BAR', 'LINE', 'AREA'].includes(type)
  const palette = SERIES_COLORS[mode]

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
                      <ToggleButtonGroup exclusive size="small" value={type} onChange={(_, v) => changeType(v)} aria-label="Chart type"
                        sx={{ flexWrap: "wrap" }}>
                        {CHART_TYPES.map((t) => <ToggleButton key={t.value} value={t.value}>{t.label}</ToggleButton>)}
                      </ToggleButtonGroup>
                    </Box>

                    {type !== 'KPI' && (
                      <Stack direction="row" spacing={1}>
                        <TextField select label={type === 'PIE' ? 'Split by' : type === 'SCATTER' ? 'One point per' : 'Group by'}
                          fullWidth value={config.dimension?.column ?? (type === 'TABLE' ? NONE : '')}
                          onChange={(e) => (e.target.value === NONE ? update({ dimension: null }) : changeDimension(e.target.value))}>
                          {type === 'TABLE' && <MenuItem value={NONE}>Nothing (one row of totals)</MenuItem>}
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

                    {SPLITTABLE.includes(type) && config.dimension && (
                      <Stack direction="row" spacing={1}>
                        <TextField select label="Split into series by" fullWidth value={config.breakdown?.column ?? NONE}
                          helperText={split ? 'The biggest series get their own colour; the rest are combined into "Other".' : ' '}
                          onChange={(e) => update(e.target.value === NONE
                            ? { breakdown: null }
                            : { breakdown: { column: e.target.value }, measures: config.measures.slice(0, 1) })}>
                          <MenuItem value={NONE}>No split</MenuItem>
                          {columns.filter((c) => c.name !== config.dimension.column).map((c) => (
                            <MenuItem key={c.name} value={c.name}>{c.name}</MenuItem>
                          ))}
                        </TextField>
                        {split && (
                          <TextField select label="Series" sx={{ minWidth: 100 }} value={config.breakdownLimit ?? 7}
                            onChange={(e) => update({ breakdownLimit: Number(e.target.value) })}>
                            {SERIES_LIMITS.map((n) => <MenuItem key={n} value={n}>Top {n}</MenuItem>)}
                          </TextField>
                        )}
                      </Stack>
                    )}

                    <Box>
                      <Typography variant="subtitle2" gutterBottom>
                        {type === 'SCATTER' ? 'Values (across, then up)' : config.measures.length > 1 ? 'Values' : 'Value'}
                      </Typography>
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
                            {config.measures.length > 1 && type !== 'SCATTER' && (
                              <Tooltip title="Remove value">
                                <IconButton aria-label={`Remove value ${i + 1}`}
                                  onClick={() => update({ measures: config.measures.filter((_, j) => j !== i) })}>×</IconButton>
                              </Tooltip>
                            )}
                          </Stack>
                        ))}
                        {multipleMeasures && config.measures.length < maxMeasures && (
                          <Button size="small" sx={{ alignSelf: 'flex-start' }}
                            onClick={() => update({ measures: [...config.measures, { column: null, aggregation: 'COUNT' }] })}>
                            Add value
                          </Button>
                        )}
                      </Stack>
                    </Box>

                    {type !== 'KPI' && config.dimension && (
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

                    {DRILL_TYPES.has(type) && config.dimension && (
                      <Box>
                        <Typography variant="subtitle2">Drill down</Typography>
                        <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>
                          {drillHint(config, columnType)}
                        </Typography>
                        <Stack spacing={1}>
                          {(config.drill ?? []).map((step, i) => (
                            <Stack key={i} direction="row" spacing={1} alignItems="center">
                              <TextField select size="small" fullWidth label={i === 0 ? 'Then by' : 'And then by'} value={step.column}
                                onChange={(e) => update({
                                  drill: config.drill.map((s, j) => (j === i
                                    ? { column: e.target.value, granularity: isTemporal(columnType[e.target.value]) ? 'MONTH' : null }
                                    : s)),
                                })}>
                                {columns.filter((c) => c.name !== config.dimension.column
                                  && !config.drill.some((s, j) => j !== i && s.column === c.name)).map((c) => (
                                  <MenuItem key={c.name} value={c.name}>{c.name}</MenuItem>
                                ))}
                              </TextField>
                              {isTemporal(columnType[step.column]) && (
                                <TextField select size="small" label="By" sx={{ minWidth: 110 }} value={step.granularity ?? 'MONTH'}
                                  onChange={(e) => update({
                                    drill: config.drill.map((s, j) => (j === i ? { ...s, granularity: e.target.value } : s)),
                                  })}>
                                  {GRANULARITIES.map((g) => <MenuItem key={g.value} value={g.value}>{g.label}</MenuItem>)}
                                </TextField>
                              )}
                              <Tooltip title="Remove this level">
                                <IconButton aria-label={`Remove drill-down level ${i + 1}`}
                                  onClick={() => update({ drill: config.drill.filter((_, j) => j !== i) })}>×</IconButton>
                              </Tooltip>
                            </Stack>
                          ))}
                          {(config.drill?.length ?? 0) < MAX_DRILL && (
                            <Button size="small" sx={{ alignSelf: 'flex-start' }}
                              disabled={columns.filter((c) => c.name !== config.dimension.column
                                && !(config.drill ?? []).some((s) => s.column === c.name)).length === 0}
                              onClick={() => {
                                const next = columns.find((c) => c.name !== config.dimension.column
                                  && !(config.drill ?? []).some((s) => s.column === c.name))
                                update({
                                  drill: [...(config.drill ?? []),
                                    { column: next.name, granularity: isTemporal(next.type) ? 'MONTH' : null }],
                                })
                              }}>
                              Add a level
                            </Button>
                          )}
                        </Stack>
                      </Box>
                    )}

                    <Accordion disableGutters variant="outlined" sx={{ '&:before': { display: 'none' } }}>
                      <AccordionSummary expandIcon={<span aria-hidden>▾</span>}>
                        <Typography variant="subtitle2">Look and format</Typography>
                      </AccordionSummary>
                      <AccordionDetails>
                        <Stack spacing={2}>
                          <Stack direction="row" spacing={1}>
                            <TextField select size="small" label="Numbers" fullWidth value={display.numberFormat ?? 'AUTO'}
                              onChange={(e) => setDisplay({
                                numberFormat: e.target.value,
                                currency: e.target.value === 'CURRENCY' ? display.currency ?? 'INR' : null,
                              })}>
                              {NUMBER_FORMATS.map((f) => <MenuItem key={f.value} value={f.value}>{f.label}</MenuItem>)}
                            </TextField>
                            {display.numberFormat === 'CURRENCY' && (
                              <TextField select size="small" label="Currency" sx={{ minWidth: 100 }} value={display.currency ?? 'INR'}
                                onChange={(e) => setDisplay({ currency: e.target.value })}>
                                {CURRENCIES.map((c) => <MenuItem key={c} value={c}>{c}</MenuItem>)}
                              </TextField>
                            )}
                            <TextField select size="small" label="Decimals" sx={{ minWidth: 110 }}
                              value={display.decimals ?? NONE}
                              onChange={(e) => setDisplay({ decimals: e.target.value === NONE ? null : Number(e.target.value) })}>
                              <MenuItem value={NONE}>Automatic</MenuItem>
                              {[0, 1, 2, 3, 4].map((d) => <MenuItem key={d} value={d}>{d}</MenuItem>)}
                            </TextField>
                          </Stack>

                          {(cartesian || type === 'SCATTER') && seriesCount === 1 && (
                            <Box>
                              <Typography variant="body2" gutterBottom>Colour</Typography>
                              <Stack direction="row" spacing={0.75} role="radiogroup" aria-label="Colour">
                                {palette.map((color, i) => {
                                  const selected = (display.colorIndex ?? 0) === i
                                  return (
                                    <Box key={color} component="button" type="button" role="radio" aria-checked={selected}
                                      aria-label={`Colour ${i + 1}`} onClick={() => setDisplay({ colorIndex: i })}
                                      sx={{
                                        width: 24, height: 24, borderRadius: '50%', bgcolor: color, cursor: 'pointer',
                                        border: 2, borderColor: selected ? 'text.primary' : 'transparent',
                                      }} />
                                  )
                                })}
                              </Stack>
                            </Box>
                          )}

                          {type !== 'KPI' && type !== 'TABLE' && (
                            <FormControlLabel label={type === 'SCATTER' ? 'Name each point' : 'Show values on the chart'}
                              control={<Switch checked={Boolean(display.showValues)}
                                onChange={(e) => setDisplay({ showValues: e.target.checked })} />} />
                          )}
                          {(type === 'BAR' || type === 'AREA') && seriesCount > 1 && (
                            <FormControlLabel label="Stack the series"
                              control={<Switch checked={Boolean(display.stacked)}
                                onChange={(e) => setDisplay({ stacked: e.target.checked })} />} />
                          )}
                          {type === 'BAR' && (
                            <FormControlLabel label="Horizontal bars"
                              control={<Switch checked={Boolean(display.horizontal)}
                                onChange={(e) => setDisplay({ horizontal: e.target.checked })} />} />
                          )}
                          {cartesian && (
                            <FormControlLabel label="Always show the legend"
                              control={<Switch checked={display.legend === 'SHOW'}
                                onChange={(e) => setDisplay({ legend: e.target.checked ? 'SHOW' : 'AUTO' })} />} />
                          )}
                          {(cartesian || type === 'SCATTER') && (
                            <Stack direction="row" spacing={1}>
                              <TextField size="small" fullWidth value={display.categoryAxisTitle ?? ''}
                                label={type === 'SCATTER' ? 'Across axis title' : 'Category axis title'}
                                slotProps={{ htmlInput: { maxLength: 60 } }}
                                onChange={(e) => setDisplay({ categoryAxisTitle: e.target.value || null })} />
                              <TextField size="small" fullWidth value={display.valueAxisTitle ?? ''}
                                label={type === 'SCATTER' ? 'Up axis title' : 'Value axis title'}
                                slotProps={{ htmlInput: { maxLength: 60 } }}
                                onChange={(e) => setDisplay({ valueAxisTitle: e.target.value || null })} />
                            </Stack>
                          )}
                        </Stack>
                      </AccordionDetails>
                    </Accordion>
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
