import { useRef, useState } from 'react'
import { Link as RouterLink } from 'react-router-dom'
import { Box, Divider, IconButton, Menu, MenuItem, Paper, Snackbar, Stack, Tooltip, Typography } from '@mui/material'
import * as echarts from 'echarts/core'
import { download } from '../api/download.js'
import ChartView from '../charts/ChartView.jsx'
import { itemHeight } from './DashboardGrid.jsx'

const HEADER_HEIGHT = 44
const PICTURE_TYPES = new Set(['BAR', 'LINE', 'AREA', 'PIE', 'SCATTER'])

/** Saves the chart drawn inside {@code container} as a PNG, on the card's own background. */
function savePicture(container, name) {
  const element = container?.querySelector('[role="img"]')
  const chart = element && echarts.getInstanceByDom(element)
  if (!chart) return false
  const background = getComputedStyle(container).backgroundColor || '#ffffff'
  const link = document.createElement('a')
  link.href = chart.getDataURL({ type: 'png', pixelRatio: 2, backgroundColor: background })
  link.download = `${name.replace(/[\\/:*?"<>|]/g, '').trim() || 'chart'}.png`
  document.body.appendChild(link)
  link.click()
  link.remove()
  return true
}

/**
 * One chart on a dashboard. Owners get a menu to change the chart or open its data; while the
 * layout is being edited, a remove button instead.
 */
export default function Widget({ chart, item, handle, editing, onRemove, dataUrl = null, canEditChart = false }) {
  const [anchor, setAnchor] = useState(null)
  const [message, setMessage] = useState('')
  const card = useRef(null)
  const canPicture = chart && PICTURE_TYPES.has(chart.type)

  const downloadData = async (format) => {
    setAnchor(null)
    try {
      await download({
        method: 'post', url: `/analytics/sources/${chart.dataSourceId}/aggregate/export`,
        params: { format, name: chart.name }, data: chart.config, fallbackName: `${chart.name}.${format}`,
      })
    } catch (err) {
      setMessage(err.message)
    }
  }

  const downloadPicture = () => {
    setAnchor(null)
    if (!savePicture(card.current, chart.name)) setMessage('The chart is still loading. Try again in a moment.')
  }
  const bodyHeight = itemHeight(item.h) - HEADER_HEIGHT - 12
  const name = chart ? chart.name : 'Chart not available'
  return (
    <Paper ref={card} variant="outlined" sx={{ height: '100%', display: 'flex', flexDirection: 'column', overflow: 'hidden' }}>
      <Stack direction="row" alignItems="center" spacing={0.5} sx={{ height: HEADER_HEIGHT, pl: 2, pr: 1, flexShrink: 0 }}>
        {handle}
        <Typography component="h2" noWrap title={name}
          sx={{ flexGrow: 1, fontWeight: 600, fontSize: '0.875rem', color: chart?.type === 'KPI' ? 'text.secondary' : 'text.primary' }}>
          {name}
        </Typography>
        {editing && (
          <Tooltip title="Remove from dashboard">
            <IconButton size="small" aria-label={`Remove ${chart?.name ?? 'chart'}`} onClick={onRemove}>
              <span aria-hidden style={{ fontSize: 18, lineHeight: 1 }}>×</span>
            </IconButton>
          </Tooltip>
        )}
        {!editing && chart && (canEditChart || canPicture) && (
          <>
            <IconButton size="small" aria-label={`Options for ${chart.name}`} onClick={(e) => setAnchor(e.currentTarget)}>
              <span aria-hidden style={{ fontSize: 18, lineHeight: 1 }}>⋮</span>
            </IconButton>
            <Menu anchorEl={anchor} open={Boolean(anchor)} onClose={() => setAnchor(null)}>
              {canEditChart && [
                <MenuItem key="edit" component={RouterLink} to={`/charts/${chart.id}`}>Edit chart</MenuItem>,
                <MenuItem key="data" component={RouterLink} to={`/sources/${chart.dataSourceId}`}>Open the data</MenuItem>,
                chart.type === 'KPI' && (
                  <MenuItem key="alert" component={RouterLink} to={`/alerts?new=1&chart=${chart.id}`}>Alert me about this</MenuItem>
                ),
                <Divider key="divider" />,
              ]}
              {canPicture && <MenuItem onClick={downloadPicture}>Download picture (PNG)</MenuItem>}
              {canEditChart && <MenuItem onClick={() => downloadData('csv')}>Download data (CSV)</MenuItem>}
              {canEditChart && <MenuItem onClick={() => downloadData('xlsx')}>Download data (Excel)</MenuItem>}
            </Menu>
          </>
        )}
      </Stack>
      <Box sx={{ flexGrow: 1, px: 2, pb: 1.5, overflow: 'hidden' }}>
        {chart
          ? <ChartView sourceId={chart.dataSourceId} type={chart.type} config={chart.config}
            height={Math.max(bodyHeight, 80)} dataUrl={dataUrl} kpiLabel={false} />
          : <Typography color="text.secondary">This chart was deleted.</Typography>}
      </Box>
      <Snackbar open={Boolean(message)} autoHideDuration={6000} onClose={() => setMessage('')} message={message} />
    </Paper>
  )
}
