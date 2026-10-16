import { useColorScheme, useTheme } from '@mui/material'

/**
 * 'light' or 'dark', as currently shown. "Match my device" resolves to the device's setting.
 * Charts use this to pick the colour steps made for that mode.
 */
export function useResolvedMode() {
  const theme = useTheme()
  const { mode, systemMode } = useColorScheme()
  const resolved = mode === 'system' ? systemMode : mode
  return resolved === 'dark' || resolved === 'light' ? resolved : theme.palette.mode === 'dark' ? 'dark' : 'light'
}
