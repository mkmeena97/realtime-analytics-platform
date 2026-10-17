import { useState } from 'react'
import { Link as RouterLink } from 'react-router-dom'
import { Box, IconButton, Menu, MenuItem, Paper, Stack, Tooltip, Typography } from '@mui/material'
import ChartView from '../charts/ChartView.jsx'
import { itemHeight } from './DashboardGrid.jsx'

const HEADER_HEIGHT = 44

/**
 * One chart on a dashboard. Owners get a menu to change the chart or open its data; while the
 * layout is being edited, a remove button instead.
 */
export default function Widget({ chart, item, handle, editing, onRemove, dataUrl = null, canEditChart = false }) {
  const [anchor, setAnchor] = useState(null)
  const bodyHeight = itemHeight(item.h) - HEADER_HEIGHT - 12
  const name = chart ? chart.name : 'Chart not available'
  return (
    <Paper variant="outlined" sx={{ height: '100%', display: 'flex', flexDirection: 'column', overflow: 'hidden' }}>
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
        {!editing && canEditChart && chart && (
          <>
            <IconButton size="small" aria-label={`Options for ${chart.name}`} onClick={(e) => setAnchor(e.currentTarget)}>
              <span aria-hidden style={{ fontSize: 18, lineHeight: 1 }}>⋮</span>
            </IconButton>
            <Menu anchorEl={anchor} open={Boolean(anchor)} onClose={() => setAnchor(null)}>
              <MenuItem component={RouterLink} to={`/charts/${chart.id}`}>Edit chart</MenuItem>
              <MenuItem component={RouterLink} to={`/sources/${chart.dataSourceId}`}>Open the data</MenuItem>
              {chart.type === 'KPI' && (
                <MenuItem component={RouterLink} to={`/alerts?new=1&chart=${chart.id}`}>Alert me about this</MenuItem>
              )}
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
    </Paper>
  )
}
