import { createTheme } from '@mui/material'

/**
 * Design tokens. A cool, quiet frame (canvas, surfaces, hairlines) with one deep teal accent kept
 * apart from the chart colours, so the interface never competes with the data. Flat surfaces with
 * borders instead of shadows; IBM Plex Sans throughout, with tabular figures for numbers.
 */
export const TOKENS = {
  light: {
    canvas: '#F2F4F7', surface: '#FFFFFF', ink: '#172231', muted: '#5B6778', line: '#DCE1E8',
    accent: '#0E6B73', accentHover: '#0A5960', accentSoft: '#E1EFF0',
  },
  dark: {
    canvas: '#0E1319', surface: '#151C24', ink: '#E7ECF2', muted: '#95A2B3', line: '#263140',
    accent: '#44B4BD', accentHover: '#62C3CB', accentSoft: '#13323A',
  },
}

const FONT = '"IBM Plex Sans", "Segoe UI", system-ui, -apple-system, Roboto, "Helvetica Neue", Arial, sans-serif'

function scheme(t) {
  return {
    palette: {
      primary: { main: t.accent, dark: t.accentHover, contrastText: t === TOKENS.dark ? '#0E1319' : '#FFFFFF' },
      background: { default: t.canvas, paper: t.surface },
      text: { primary: t.ink, secondary: t.muted },
      divider: t.line,
      accentSoft: t.accentSoft,
    },
  }
}

export const theme = createTheme({
  cssVariables: { colorSchemeSelector: 'data' },
  colorSchemes: { light: scheme(TOKENS.light), dark: scheme(TOKENS.dark) },
  shape: { borderRadius: 8 },
  typography: {
    fontFamily: FONT,
    fontSize: 14,
    h1: { fontSize: '1.75rem', fontWeight: 600, lineHeight: 1.25, letterSpacing: '-0.01em' },
    h2: { fontSize: '1.25rem', fontWeight: 600, lineHeight: 1.3 },
    h3: { fontSize: '1.0625rem', fontWeight: 600, lineHeight: 1.35 },
    h4: { fontSize: '1rem', fontWeight: 600 },
    h5: { fontSize: '1.75rem', fontWeight: 600, lineHeight: 1.25, letterSpacing: '-0.01em' },
    h6: { fontSize: '1.0625rem', fontWeight: 600, lineHeight: 1.35 },
    subtitle1: { fontWeight: 600 },
    subtitle2: { fontWeight: 600, fontSize: '0.875rem' },
    body1: { fontSize: '0.9375rem', lineHeight: 1.55 },
    body2: { fontSize: '0.875rem', lineHeight: 1.5 },
    caption: { fontSize: '0.8125rem' },
    button: { textTransform: 'none', fontWeight: 600, letterSpacing: 0 },
  },
  components: {
    MuiCssBaseline: {
      styleOverrides: {
        body: { fontFeatureSettings: '"tnum" 0' },
        '.tabular': { fontVariantNumeric: 'tabular-nums' },
      },
    },
    MuiPaper: {
      defaultProps: { elevation: 0 },
      styleOverrides: { outlined: ({ theme }) => ({ borderColor: theme.vars.palette.divider }) },
    },
    MuiCard: { defaultProps: { variant: 'outlined' } },
    MuiButton: {
      defaultProps: { disableElevation: true },
      styleOverrides: { root: { borderRadius: 6, paddingInline: 14 } },
    },
    MuiToggleButton: { styleOverrides: { root: { textTransform: 'none', fontWeight: 500 } } },
    MuiOutlinedInput: { styleOverrides: { root: { borderRadius: 6 } } },
    MuiTableCell: {
      styleOverrides: {
        head: ({ theme }) => ({ fontWeight: 600, color: theme.vars.palette.text.secondary, whiteSpace: 'nowrap' }),
      },
    },
    MuiMenu: { defaultProps: { slotProps: { paper: { variant: 'outlined' } } } },
    MuiTooltip: { defaultProps: { arrow: true } },
    MuiDialog: { defaultProps: { slotProps: { paper: { variant: 'outlined' } } } },
  },
})

/** Where the chosen theme mode is remembered in this browser. */
export const MODE_STORAGE_KEY = 'analytics-theme-mode'
