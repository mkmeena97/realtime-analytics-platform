import { useEffect, useMemo, useState } from 'react'
import { Alert, Box, CircularProgress, Typography } from '@mui/material'
import api from '../api/client.js'
import EChart from '../charts/EChart.jsx'
import { SERIES_COLORS, formatCompact, formatNumber } from '../charts/chartOptions.js'
import { useResolvedMode } from '../theme/useResolvedMode.js'
import { isPercent } from './alertFormat.js'

const INK = {
  light: { text: '#4F5B6B', muted: '#7A8595', grid: '#E6EAF0', limit: '#c0392b' },
  dark: { text: '#B4BECB', muted: '#8693A4', grid: '#263140', limit: '#e66767' },
}

/** The watched number at each check, with the limit drawn across (for limit conditions). */
export default function AlertTrend({ rule, height = 220 }) {
  const mode = useResolvedMode()
  const [points, setPoints] = useState(null)
  const [error, setError] = useState(false)

  useEffect(() => {
    let active = true
    setPoints(null)
    api.get(`/alerts/rules/${rule.id}/history`, { params: { days: 30 } })
      .then(({ data }) => active && setPoints(data))
      .catch(() => active && setError(true))
    return () => { active = false }
  }, [rule.id, rule.lastCheckedAt])

  const option = useMemo(() => {
    if (!points?.length) return null
    const ink = INK[mode]
    const showLimit = !isPercent(rule.condition)
    return {
      color: [SERIES_COLORS[mode][0]],
      backgroundColor: 'transparent',
      textStyle: { color: ink.text, fontFamily: 'inherit' },
      grid: { left: 8, right: 16, top: 16, bottom: 8, containLabel: true },
      tooltip: { trigger: 'axis', valueFormatter: formatNumber },
      xAxis: { type: 'time', axisLine: { lineStyle: { color: ink.grid } }, axisLabel: { color: ink.muted, hideOverlap: true } },
      yAxis: { type: 'value', scale: true, splitLine: { lineStyle: { color: ink.grid } }, axisLabel: { color: ink.muted, formatter: formatCompact } },
      series: [{
        name: rule.metric, type: 'line', data: points.map((p) => [p.at, p.value]),
        lineStyle: { width: 2 }, symbol: 'circle', symbolSize: 6, showSymbol: points.length < 40,
        markLine: showLimit ? {
          silent: true, symbol: 'none',
          lineStyle: { color: ink.limit, type: 'dashed', width: 1.5 },
          label: { formatter: `Limit ${formatNumber(rule.threshold)}`, color: ink.limit, position: 'insideEndTop' },
          data: [{ yAxis: rule.threshold }],
        } : undefined,
      }],
    }
  }, [points, mode, rule])

  if (error) return <Alert severity="warning">The history could not be loaded.</Alert>
  if (!points) return <Box sx={{ height, display: 'grid', placeItems: 'center' }}><CircularProgress size={24} aria-label="Loading history" /></Box>
  if (!points.length) {
    return <Typography color="text.secondary" sx={{ py: 3 }}>No checks yet. The number is checked whenever its data changes.</Typography>
  }
  return <EChart option={option} height={height} ariaLabel={`${rule.metric} over the last 30 days`} />
}
