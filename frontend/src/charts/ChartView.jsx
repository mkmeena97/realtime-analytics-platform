import { useEffect, useMemo, useState } from 'react'
import {
  Alert, Box, CircularProgress, Table, TableBody, TableCell, TableContainer, TableHead, TableRow, Typography,
} from '@mui/material'
import api from '../api/client.js'
import EChart from './EChart.jsx'
import { buildOption, formatGroupLabel, makeFormatter } from './chartOptions.js'
import { useSourceVersion } from '../live/LiveContext.jsx'
import { useResolvedMode } from '../theme/useResolvedMode.js'

/** The request the analytics service expects for a chart's settings. */
export function aggregateBody(config) {
  return {
    dimension: config.dimension ?? null,
    measures: config.measures,
    filters: config.filters ?? [],
    sort: config.sort ?? 'VALUE_DESC',
    limit: config.limit ?? 50,
    breakdown: config.breakdown ?? null,
    breakdownLimit: config.breakdownLimit ?? 7,
  }
}

function Kpi({ result, display, showLabel }) {
  const value = result.rows[0]?.[0]
  return (
    <Box sx={{ py: showLabel ? 3 : 0.5 }}>
      <Typography component="p" className="tabular"
        sx={{ fontSize: 'clamp(2rem, 3.4vw, 2.875rem)', fontWeight: 400, lineHeight: 1.1, letterSpacing: '-0.02em' }}>
        {makeFormatter(display)(value)}
      </Typography>
      {showLabel && <Typography color="text.secondary" sx={{ mt: 0.75 }}>{result.measures[0]?.label}</Typography>}
    </Box>
  )
}

const GRANULARITY_NAMES = { DAY: 'day', WEEK: 'week', MONTH: 'month', QUARTER: 'quarter', YEAR: 'year' }

/** The aggregated numbers as a table: one row per group, one column per value. */
function ResultTable({ result, display, height }) {
  const format = makeFormatter(display)
  const dimension = result.dimension
  return (
    <TableContainer sx={{ maxHeight: height }}>
      <Table size="small" stickyHeader>
        <TableHead>
          <TableRow>
            {dimension && (
              <TableCell>
                {dimension.column}{dimension.granularity ? ` (${GRANULARITY_NAMES[dimension.granularity]})` : ''}
              </TableCell>
            )}
            {result.measures.map((m) => <TableCell key={m.label} align="right">{m.label}</TableCell>)}
          </TableRow>
        </TableHead>
        <TableBody>
          {result.rows.map((row, i) => {
            const values = dimension ? row.slice(1) : row
            return (
              <TableRow key={i} hover>
                {dimension && <TableCell>{formatGroupLabel(row[0], dimension)}</TableCell>}
                {values.map((v, j) => (
                  <TableCell key={j} align="right" sx={{ fontVariantNumeric: 'tabular-nums' }}>{format(v)}</TableCell>
                ))}
              </TableRow>
            )
          })}
        </TableBody>
      </Table>
    </TableContainer>
  )
}

/**
 * Draws a chart from live data: asks the analytics service, then renders a KPI card or an ECharts chart.
 * {@code dataUrl} loads the data from elsewhere instead (a shared dashboard's widget endpoint).
 */
export default function ChartView({ sourceId, type, config, height = 320, dataUrl = null, kpiLabel = true }) {
  const mode = useResolvedMode()
  const [result, setResult] = useState(null)
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(false)
  const body = useMemo(() => JSON.stringify(aggregateBody(config)), [config])
  // Goes up when the source's data changes, so the chart redraws with the new data.
  const dataVersion = useSourceVersion(sourceId)

  useEffect(() => {
    if (!sourceId) return undefined
    let active = true
    setLoading(true)
    const request = dataUrl ? api.post(dataUrl, {}) : api.post(`/analytics/sources/${sourceId}/aggregate`, JSON.parse(body))
    request
      .then((res) => { if (active) { setResult(res.data); setError('') } })
      .catch((err) => {
        if (active) setError(err.response?.data?.detail ?? 'The chart data could not be loaded.')
      })
      .finally(() => { if (active) setLoading(false) })
    return () => { active = false }
  }, [sourceId, body, dataVersion, dataUrl])

  const option = useMemo(
    () => (result && type !== 'KPI' && type !== 'TABLE'
      ? buildOption(type, result, mode, config.display) : null),
    [result, type, mode, config.display],
  )

  if (error) return <Alert severity="warning">{error}</Alert>
  if (!result) {
    return (
      <Box sx={{ height, display: 'grid', placeItems: 'center' }}>
        <CircularProgress size={28} aria-label="Loading chart" />
      </Box>
    )
  }
  if (type !== 'KPI' && result.rows.length === 0) {
    return (
      <Box sx={{ height, display: 'grid', placeItems: 'center' }}>
        <Typography color="text.secondary">No data matches these settings.</Typography>
      </Box>
    )
  }
  return (
    <Box sx={{ position: 'relative', opacity: loading ? 0.6 : 1, transition: 'opacity 150ms' }}>
      {type === 'KPI' && <Kpi result={result} display={config.display} showLabel={kpiLabel} />}
      {type === 'TABLE' && <ResultTable result={result} display={config.display} height={height} />}
      {type !== 'KPI' && type !== 'TABLE' && <EChart option={option} height={height} ariaLabel={`${result.measures.map((m) => m.label).join(', ')} chart`} />}
      {result.truncated && (
        <Typography variant="caption" color="text.secondary">
          Showing {result.breakdown ? new Set(result.rows.map((r) => JSON.stringify(r[0]))).size : result.rows.length}
          {' '}of {result.totalGroups.toLocaleString()} groups.
        </Typography>
      )}
    </Box>
  )
}
