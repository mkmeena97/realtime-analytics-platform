import { useState } from 'react'
import { IconButton, ListItemIcon, ListItemText, Menu, MenuItem, Tooltip, useColorScheme } from '@mui/material'

const OPTIONS = [
  { value: 'light', label: 'Light', glyph: '☀' },
  { value: 'dark', label: 'Dark', glyph: '☾' },
  { value: 'system', label: 'Match my device', glyph: '◐' },
]

/** Lets the user pick Light, Dark, or Match my device. The choice is remembered in this browser. */
export default function ThemeSwitch() {
  const { mode, setMode } = useColorScheme()
  const [anchor, setAnchor] = useState(null)
  if (!mode) return null // before the stored choice is read
  const current = OPTIONS.find((o) => o.value === mode) ?? OPTIONS[2]

  return (
    <>
      <Tooltip title={`Theme: ${current.label}`}>
        <IconButton color="inherit" aria-label={`Theme: ${current.label}. Change theme`} aria-haspopup="menu"
          onClick={(e) => setAnchor(e.currentTarget)} sx={{ mr: 1, fontSize: 20, width: 40, height: 40 }}>
          <span aria-hidden>{current.glyph}</span>
        </IconButton>
      </Tooltip>
      <Menu anchorEl={anchor} open={Boolean(anchor)} onClose={() => setAnchor(null)}>
        {OPTIONS.map((option) => (
          <MenuItem key={option.value} selected={option.value === mode}
            onClick={() => { setMode(option.value); setAnchor(null) }}>
            <ListItemIcon sx={{ fontSize: 18 }}><span aria-hidden>{option.glyph}</span></ListItemIcon>
            <ListItemText>{option.label}</ListItemText>
          </MenuItem>
        ))}
      </Menu>
    </>
  )
}
