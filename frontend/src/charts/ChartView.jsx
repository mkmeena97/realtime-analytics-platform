import { useEffect, useMemo, useState } from 'react'
import { Alert, Box, CircularProgress, Typography, useTheme } from '@mui/material'
import api from '../api/client.js'
import EChart from './EChart.jsx'
import { buildOption, formatNumber } from './chartOptions.js'
import { useSourceVersion } from '../live/LiveContext.jsx'

/** The request the analytics service expects for a chart's settings. */
export function aggregateBody(config) {
  return {
    dimension: config.dimension ?? null,
    measures: config.measures,
    filters: config.filters ?? [],
    sort: config.sort ?? 'VALUE_DESC',
    limit: config.limit ?? 50,
  }
}

function Kpi({ result }) {
  const value = result.rows[0]?.[0]
  return (
    <Box sx={{ py: 4, textAlign: 'center' }}>
      <Typography variant="h3" component="p" sx={{ fontWeight: 600, fontVariantNumeric: 'tabular-nums' }}>
        {formatNumber(value)}
      </Typography>
      <Typography color="text.secondary">{result.measures[0]?.label}</Typography>
    </Box>
  )
}

/**
 * Draws a chart from live data: asks the analytics service, then renders a KPI card or an ECharts chart.
 * {@code dataUrl} loads the data from elsewhere instead (a shared dashboard's widget endpoint).
 */
export default function ChartView({ sourceId, type, config, height = 320, dataUrl = null }) {
  const theme = useTheme()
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
    () => (result && type !== 'KPI' ? buildOption(type, result, theme.palette.mode) : null),
    [result, type, theme.palette.mode],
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
      {type === 'KPI'
        ? <Kpi result={result} />
        : <EChart option={option} height={height} ariaLabel={`${result.measures.map((m) => m.label).join(', ')} chart`} />}
      {result.truncated && (
        <Typography variant="caption" color="text.secondary">
          Showing {result.rows.length} of {result.totalGroups.toLocaleString()} groups.
        </Typography>
      )}
    </Box>
  )
}
