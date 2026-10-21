import { useState } from 'react'
import { Link as RouterLink, useLocation } from 'react-router-dom'
import {
  Avatar, Badge, Box, Button, Divider, Drawer, IconButton, List, ListItemButton, ListItemText, Stack, Tooltip, Typography,
} from '@mui/material'
import { logout } from '../api/client.js'
import { useAuth } from '../auth/AuthContext.jsx'
import { canEditData, displayRoles } from '../auth/roles.js'
import { useAlerts } from '../alerts/AlertsContext.jsx'
import { useLiveStatus } from '../live/LiveContext.jsx'
import ThemeSwitch from '../theme/ThemeSwitch.jsx'

const SIDEBAR_WIDTH = 232

const NAV = [
  { to: '/', label: 'Home', match: (p) => p === '/' },
  { to: '/sources', label: 'Data sources', match: (p) => p.startsWith('/sources') },
  { to: '/charts', label: 'Charts', match: (p) => p.startsWith('/charts') },
  { to: '/dashboards', label: 'Dashboards', match: (p) => p.startsWith('/dashboards') || p.startsWith('/shared') },
  { to: '/alerts', label: 'Alerts', match: (p) => p.startsWith('/alerts'), editorsOnly: true },
  { to: '/reports', label: 'Reports', match: (p) => p.startsWith('/reports'), editorsOnly: true },
]

const LIVE = {
  connected: { label: 'Live', title: 'Charts and tables update as soon as data changes.', color: '#1baf7a' },
  connecting: { label: 'Connecting', title: 'Connecting for live updates…', color: '#eda100' },
  reconnecting: { label: 'Reconnecting', title: 'Live updates paused. Reconnecting…', color: '#eda100' },
}

function LiveIndicator() {
  const status = useLiveStatus()
  const live = LIVE[status]
  if (!live) return null
  return (
    <Tooltip title={live.title} placement="right">
      <Box role="status" aria-label={`Live updates: ${live.label}`}
        sx={{ display: 'flex', alignItems: 'center', gap: 1, fontSize: 13, color: 'text.secondary' }}>
        <Box component="span" sx={{ width: 8, height: 8, borderRadius: '50%', bgcolor: live.color }} />
        {live.label}
      </Box>
    </Tooltip>
  )
}

function initials(name = '') {
  const parts = name.trim().split(/\s+/).filter(Boolean)
  return ((parts[0]?.[0] ?? '') + (parts.length > 1 ? parts.at(-1)[0] : '')).toUpperCase() || '?'
}

function Sidebar({ onNavigate }) {
  const { user } = useAuth()
  const { pathname } = useLocation()
  const { unread } = useAlerts()
  const editor = canEditData(user.roles ?? [])
  return (
    <Stack sx={{ height: '100%', px: 1.5, py: 2 }}>
      <Box component={RouterLink} to="/" onClick={onNavigate}
        sx={{ display: 'flex', alignItems: 'center', gap: 1.25, px: 1, pb: 2.5, color: 'text.primary', textDecoration: 'none' }}>
        <Box aria-hidden sx={{ width: 26, height: 26, borderRadius: 1.5, bgcolor: 'primary.main', display: 'grid', placeItems: 'center' }}>
          <Box sx={{ width: 12, height: 12, borderRadius: 0.5, border: 2, borderColor: 'background.paper', borderTopColor: 'transparent' }} />
        </Box>
        <Typography sx={{ fontWeight: 600, fontSize: '1rem' }}>Analytics</Typography>
      </Box>

      <List component="nav" aria-label="Main" dense disablePadding sx={{ flexGrow: 1 }}>
        {NAV.filter((item) => editor || !item.editorsOnly).map((item) => {
          const active = item.match(pathname)
          const badge = item.to === '/alerts' && unread > 0
          return (
            <ListItemButton key={item.to} component={RouterLink} to={item.to} onClick={onNavigate}
              aria-current={active ? 'page' : undefined}
              sx={{
                borderRadius: 1.5, mb: 0.25, py: 0.9,
                color: active ? 'primary.main' : 'text.primary',
                bgcolor: active ? 'accentSoft' : 'transparent',
                '&:hover': { bgcolor: active ? 'accentSoft' : 'action.hover' },
              }}>
              <ListItemText primary={item.label} slotProps={{ primary: { fontWeight: active ? 600 : 500, fontSize: '0.9375rem' } }} />
              {badge && (
                <Badge color="error" badgeContent={unread} max={99} aria-label={`${unread} unread`}
                  sx={{ mr: 1.5, '& .MuiBadge-badge': { position: 'static', transform: 'none' } }} />
              )}
            </ListItemButton>
          )
        })}
      </List>

      <Stack spacing={1.5} sx={{ px: 1 }}>
        <Stack direction="row" alignItems="center" justifyContent="space-between">
          <LiveIndicator />
          <ThemeSwitch />
        </Stack>
        <Divider />
        <Stack direction="row" spacing={1.25} alignItems="center">
          <Avatar sx={{ width: 32, height: 32, fontSize: 13, fontWeight: 600, bgcolor: 'accentSoft', color: 'primary.main' }}>
            {initials(user.name)}
          </Avatar>
          <Box sx={{ minWidth: 0, flexGrow: 1 }}>
            <Typography noWrap sx={{ fontSize: '0.875rem', fontWeight: 600 }}>{user.name}</Typography>
            <Typography noWrap sx={{ fontSize: '0.75rem', color: 'text.secondary' }}>
              {displayRoles(user.roles).join(', ') || user.email}
            </Typography>
          </Box>
        </Stack>
        <Button size="small" variant="outlined" color="inherit" onClick={logout} sx={{ borderColor: 'divider' }}>Log out</Button>
      </Stack>
    </Stack>
  )
}

/** The frame of every signed-in page: navigation on the left, the page on the right. */
export default function AppLayout({ children, maxWidth = 1200 }) {
  const [open, setOpen] = useState(false)
  const width = typeof maxWidth === 'number' ? maxWidth : { xl: 1600, lg: 1200, md: 960 }[maxWidth] ?? 1200
  const paper = { width: SIDEBAR_WIDTH, bgcolor: 'background.default', borderRight: 1, borderColor: 'divider' }
  return (
    <Box sx={{ display: 'flex', minHeight: '100vh', bgcolor: 'background.default' }}>
      <Drawer variant="permanent" sx={{ display: { xs: 'none', md: 'block' }, width: SIDEBAR_WIDTH, flexShrink: 0 }}
        slotProps={{ paper: { sx: paper } }}>
        <Sidebar />
      </Drawer>
      <Drawer variant="temporary" open={open} onClose={() => setOpen(false)} sx={{ display: { md: 'none' } }}
        slotProps={{ paper: { sx: paper } }}>
        <Sidebar onNavigate={() => setOpen(false)} />
      </Drawer>

      <Box component="main" sx={{ flexGrow: 1, minWidth: 0 }}>
        <Stack direction="row" alignItems="center" spacing={1}
          sx={{ display: { md: 'none' }, px: 2, py: 1, borderBottom: 1, borderColor: 'divider', bgcolor: 'background.paper' }}>
          <IconButton aria-label="Open menu" onClick={() => setOpen(true)} edge="start">
            <span aria-hidden style={{ fontSize: 20, lineHeight: 1 }}>☰</span>
          </IconButton>
          <Typography sx={{ fontWeight: 600 }}>Analytics</Typography>
        </Stack>
        <Box sx={{ maxWidth: width, mx: 'auto', px: { xs: 2, sm: 3, lg: 4 }, py: { xs: 3, md: 4 } }}>{children}</Box>
      </Box>
    </Box>
  )
}
