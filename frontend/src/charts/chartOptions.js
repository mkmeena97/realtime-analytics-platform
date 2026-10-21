/**
 * Turns an aggregate result into an ECharts option. Pure functions, no React, so the chart rules
 * are easy to test.
 *
 * Design rules (from the data-viz guidance):
 * - Categorical colours in a fixed, colour-blind-checked order, never cycled; a colour follows its
 *   series, never its rank.
 * - One axis only; thin marks: 2px lines, 8px markers, 4px rounded bar ends; recessive grid.
 * - A legend whenever there are two or more series; every chart has a hover tooltip.
 * - At most seven named series or slices; the rest fold into a grey "Other", so no hue is ever
 *   generated or reused. Series colours follow the series name, not its size.
 * - Number formats, colours and stacking come from the chart's display settings.
 */

export const SERIES_COLORS = {
  light: ['#2a78d6', '#eb6834', '#1baf7a', '#eda100', '#e87ba4', '#008300', '#4a3aa7', '#e34948'],
  dark: ['#3987e5', '#d95926', '#199e70', '#c98500', '#d55181', '#008300', '#9085e9', '#e66767'],
}

const INK = {
  // Matches the app's surfaces (theme/theme.js), so gaps between bars read as the card itself.
  light: { primary: '#172231', secondary: '#4F5B6B', muted: '#7A8595', grid: '#E6EAF0', surface: '#ffffff' },
  dark: { primary: '#E7ECF2', secondary: '#B4BECB', muted: '#8693A4', grid: '#263140', surface: '#151C24' },
}

/** Pie charts show at most this many slices; the rest become "Other". */
export const MAX_PIE_SLICES = 7

const numberFormat = new Intl.NumberFormat(undefined, { maximumFractionDigits: 2 })
const compactFormat = new Intl.NumberFormat(undefined, { notation: 'compact', maximumFractionDigits: 1 })
const MONTHS = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec']

export const EMPTY_LABEL = '(empty)'

export function formatNumber(value) {
  if (value === null || value === undefined) return '—'
  return typeof value === 'number' ? numberFormat.format(value) : String(value)
}

export function formatCompact(value) {
  return typeof value === 'number' && Math.abs(value) >= 10000 ? compactFormat.format(value) : formatNumber(value)
}

/** A readable label for one group: dates follow the chosen bucket ("Mar 2026", "Q1 2026"). */
export function formatGroupLabel(value, dimension) {
  if (value === null || value === undefined) return EMPTY_LABEL
  if (!dimension) return String(value)
  if (dimension.type === 'BOOLEAN') return value ? 'Yes' : 'No'
  if (dimension.type === 'INTEGER' || dimension.type === 'DECIMAL') return formatNumber(value)
  if ((dimension.type === 'DATE' || dimension.type === 'TIMESTAMP') && /^\d{4}-\d{2}-\d{2}/.test(String(value))) {
    const [y, m, d] = String(value).slice(0, 10).split('-').map(Number)
    switch (dimension.granularity) {
      case 'YEAR': return String(y)
      case 'QUARTER': return `Q${Math.floor((m - 1) / 3) + 1} ${y}`
      case 'MONTH': return `${MONTHS[m - 1]} ${y}`
      case 'WEEK': return `Week of ${d} ${MONTHS[m - 1]} ${y}`
      default: return `${d} ${MONTHS[m - 1]} ${y}`
    }
  }
  return String(value)
}

/** Neutral colour for the "Other" series: it is a remainder, not an entity, so it gets no hue. */
export const OTHER_COLOR = { light: '#a3a29b', dark: '#6b6a64' }
export const OTHER_LABEL = 'Other'

/**
 * Number formatting from a chart's display settings. {@code axis} gives the shorter form used on
 * axis ticks (compact for large numbers).
 */
export function makeFormatter(display = {}, { axis = false } = {}) {
  const format = display.numberFormat ?? 'AUTO'
  const digits = display.decimals ?? null
  const fixed = digits === null ? {} : { minimumFractionDigits: digits, maximumFractionDigits: digits }
  let formatter
  switch (format) {
    case 'NUMBER':
      formatter = new Intl.NumberFormat(undefined, { maximumFractionDigits: 2, ...fixed })
      break
    case 'COMPACT':
      formatter = new Intl.NumberFormat(undefined, { notation: 'compact', maximumFractionDigits: 1, ...fixed })
      break
    case 'PERCENT':
      formatter = new Intl.NumberFormat(undefined, { style: 'percent', maximumFractionDigits: 1, ...fixed })
      break
    case 'CURRENCY': {
      const currency = display.currency || 'USD'
      try {
        formatter = new Intl.NumberFormat(undefined, axis
          ? { style: 'currency', currency, notation: 'compact', maximumFractionDigits: 1 }
          : { style: 'currency', currency, ...fixed })
      } catch {
        formatter = new Intl.NumberFormat(undefined, { maximumFractionDigits: 2 })
      }
      break
    }
    default:
      if (digits !== null) formatter = new Intl.NumberFormat(undefined, fixed)
  }
  return (value) => {
    if (value === null || value === undefined) return '—'
    if (typeof value !== 'number') return String(value)
    if (!formatter) return axis ? formatCompact(value) : formatNumber(value)
    return formatter.format(value)
  }
}

function baseOption(mode, colors) {
  const ink = INK[mode]
  return {
    color: colors,
    backgroundColor: 'transparent',
    textStyle: { color: ink.secondary, fontFamily: 'inherit' },
    animationDuration: 300,
  }
}

function legend(count, mode, display) {
  if (count < 2 && display.legend !== 'SHOW') return undefined
  return {
    type: 'scroll', top: 0, left: 0, icon: 'roundRect', itemWidth: 12, itemHeight: 12,
    textStyle: { color: INK[mode].secondary },
  }
}

/** The palette, starting at the chosen colour for single-series charts. */
function paletteFor(mode, display, seriesCount) {
  const palette = SERIES_COLORS[mode]
  const index = display.colorIndex
  if (seriesCount === 1 && Number.isInteger(index) && index >= 0 && index < palette.length) return [palette[index]]
  return palette
}

/**
 * Turns [group, series, value] rows into one data array per series. Series colours follow the
 * series name (alphabetical slots), not its size, so a colour never jumps when the numbers change.
 * "Other" always comes last and is grey.
 */
export function pivot(result, mode = 'light') {
  const groups = []
  const groupIndex = new Map()
  const names = []
  for (const [group, series] of result.rows) {
    const key = JSON.stringify(group)
    if (!groupIndex.has(key)) { groupIndex.set(key, groups.length); groups.push(group) }
    if (!names.includes(series)) names.push(series)
  }
  const named = names.filter((n) => n !== OTHER_LABEL).sort((a, b) => String(a).localeCompare(String(b)))
  const ordered = names.includes(OTHER_LABEL) ? [...named, OTHER_LABEL] : named
  const data = Object.fromEntries(ordered.map((n) => [n, groups.map(() => null)]))
  for (const [group, series, value] of result.rows) data[series][groupIndex.get(JSON.stringify(group))] = value
  const palette = SERIES_COLORS[mode]
  const colors = ordered.map((n, i) => (n === OTHER_LABEL ? OTHER_COLOR[mode] : palette[i % palette.length]))
  return { groups, series: ordered.map((name, i) => ({ name: String(name), data: data[name], color: colors[i] })) }
}

function axisTitle(text, ink, horizontalAxis) {
  if (!text) return {}
  return {
    name: text, nameLocation: 'middle', nameGap: horizontalAxis ? 28 : 48,
    nameTextStyle: { color: ink.secondary, fontWeight: 500 },
  }
}

function cartesian(type, result, mode, display) {
  const ink = INK[mode]
  const valueFormat = makeFormatter(display)
  const axisFormat = makeFormatter(display, { axis: true })
  const horizontal = type === 'BAR' && display.horizontal
  const stacked = Boolean(display.stacked)

  let labels
  let seriesList
  if (result.breakdown) {
    const pivoted = pivot(result, mode)
    labels = pivoted.groups.map((g) => formatGroupLabel(g, result.dimension))
    seriesList = pivoted.series
  } else {
    labels = result.rows.map((row) => formatGroupLabel(row[0], result.dimension))
    seriesList = result.measures.map((measure, i) => ({ name: measure.label, data: result.rows.map((row) => row[i + 1]) }))
  }
  const count = seriesList.length
  const many = labels.length > 30
  const label = (position) => (display.showValues
    ? { show: true, position, color: ink.secondary, formatter: (p) => valueFormat(p.value), fontSize: 11 }
    : undefined)

  const series = seriesList.map((s, i) => {
    const itemColor = s.color ? { color: s.color } : {}
    if (type === 'LINE' || type === 'AREA') {
      return {
        name: s.name, type: 'line', data: s.data,
        stack: stacked ? 'total' : undefined,
        lineStyle: { width: 2, ...itemColor },
        itemStyle: { ...itemColor, borderColor: ink.surface, borderWidth: 2 },
        areaStyle: type === 'AREA' ? { opacity: stacked ? 0.85 : 0.25, ...itemColor } : undefined,
        symbol: 'circle', symbolSize: 8, showSymbol: !many && type === 'LINE',
        label: label('top'),
        emphasis: { focus: 'series' },
      }
    }
    const top = !stacked || i === count - 1
    const radius = top ? (horizontal ? [0, 4, 4, 0] : [4, 4, 0, 0]) : 0
    return {
      name: s.name, type: 'bar', data: s.data,
      stack: stacked ? 'total' : undefined,
      barMaxWidth: 48, barGap: '8%',
      itemStyle: {
        ...itemColor, borderRadius: radius,
        // A thin surface-coloured edge keeps neighbouring bars and stacked segments apart.
        borderColor: ink.surface, borderWidth: count > 1 ? 1 : 0,
      },
      label: label(stacked ? 'inside' : horizontal ? 'right' : 'top'),
      emphasis: { focus: 'series' },
    }
  })

  const categoryAxis = {
    type: 'category', data: labels,
    axisLine: { lineStyle: { color: ink.grid } }, axisTick: { show: false },
    axisLabel: { color: ink.secondary, hideOverlap: true },
    boundaryGap: type === 'BAR',
    ...axisTitle(display.categoryAxisTitle, ink, !horizontal),
  }
  const valueAxis = {
    type: 'value',
    splitLine: { lineStyle: { color: ink.grid } },
    axisLabel: { color: ink.muted, formatter: axisFormat },
    ...axisTitle(display.valueAxisTitle, ink, horizontal),
  }
  const hasLegend = Boolean(legend(count, mode, display))
  return {
    ...baseOption(mode, paletteFor(mode, display, count)),
    legend: legend(count, mode, display),
    grid: {
      left: display.valueAxisTitle && !horizontal ? 24 : 8, right: 16,
      top: hasLegend ? 36 : 12, bottom: display.categoryAxisTitle || (horizontal && display.valueAxisTitle) ? 28 : 8,
      containLabel: true,
    },
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: type === 'BAR' ? 'shadow' : 'line' },
      valueFormatter: valueFormat,
    },
    xAxis: horizontal ? valueAxis : categoryAxis,
    yAxis: horizontal ? { ...categoryAxis, inverse: true } : valueAxis,
    series,
  }
}

/** One point per group: x is the first value, y the second. */
function scatter(result, mode, display) {
  const ink = INK[mode]
  const format = makeFormatter(display)
  const axisFormat = makeFormatter(display, { axis: true })
  const [xMeasure, yMeasure] = result.measures
  const points = result.rows.map((row) => ({ value: [row[1], row[2]], name: formatGroupLabel(row[0], result.dimension), raw: row[0] }))
  const axis = (title, fallback, horizontalAxis) => ({
    type: 'value', scale: true,
    splitLine: { lineStyle: { color: ink.grid } },
    axisLabel: { color: ink.muted, formatter: axisFormat },
    ...axisTitle(title || fallback, ink, horizontalAxis),
  })
  return {
    ...baseOption(mode, paletteFor(mode, display, 1)),
    grid: { left: 24, right: 16, top: 12, bottom: 28, containLabel: true },
    tooltip: {
      trigger: 'item',
      formatter: (p) => `<strong>${escapeHtml(p.name)}</strong><br/>${escapeHtml(xMeasure.label)}: ${format(p.value[0])}`
        + `<br/>${escapeHtml(yMeasure.label)}: ${format(p.value[1])}`,
    },
    xAxis: axis(display.categoryAxisTitle, xMeasure.label, true),
    yAxis: axis(display.valueAxisTitle, yMeasure.label, false),
    series: [{
      type: 'scatter', data: points, symbolSize: 10,
      itemStyle: { borderColor: ink.surface, borderWidth: 2, opacity: 0.9 },
      label: display.showValues ? { show: true, position: 'top', formatter: '{b}', color: ink.secondary, fontSize: 11 } : undefined,
      emphasis: { focus: 'self' },
    }],
  }
}

function escapeHtml(text) {
  return String(text).replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]))
}

/** Pie data with small slices folded into "Other", so colours never repeat. */
export function pieSlices(result) {
  const slices = result.rows
    .map((row) => ({ name: formatGroupLabel(row[0], result.dimension), value: row[1], raw: row[0] }))
    .filter((s) => typeof s.value === 'number' && s.value > 0)
    .sort((a, b) => b.value - a.value)
  if (slices.length <= MAX_PIE_SLICES + 1) return slices
  const kept = slices.slice(0, MAX_PIE_SLICES)
  const other = slices.slice(MAX_PIE_SLICES).reduce((sum, s) => sum + s.value, 0)
  return [...kept, { name: OTHER_LABEL, value: other }] // no raw value: "Other" is many groups
}

/** The raw group values in the order a bar, line or area chart draws them. */
export function cartesianGroups(result) {
  return result.breakdown ? pivot(result).groups : result.rows.map((row) => row[0])
}

function pie(result, mode, display) {
  const ink = INK[mode]
  const format = makeFormatter(display)
  const data = pieSlices(result).map((s) => (s.name === OTHER_LABEL ? { ...s, itemStyle: { color: OTHER_COLOR[mode] } } : s))
  return {
    ...baseOption(mode, SERIES_COLORS[mode]),
    // Slices are named on the chart and listed in the legend, so identity never rests on colour alone.
    legend: legend(Math.max(data.length, 2), mode, display),
    tooltip: { trigger: 'item', valueFormatter: format },
    series: [{
      name: result.measures[0].label, type: 'pie', radius: ['0%', '68%'], center: ['50%', '56%'],
      data,
      itemStyle: { borderColor: ink.surface, borderWidth: 2 },
      label: {
        color: ink.secondary,
        formatter: display.showValues ? (p) => `${p.name}\n${format(p.value)}` : '{b}\n{d}%',
      },
      labelLine: { lineStyle: { color: ink.muted } },
    }],
  }
}

/** The ECharts option for a chart. KPI cards and tables are drawn without ECharts. */
export function buildOption(type, result, mode = 'light', display = {}) {
  const theme = mode === 'dark' ? 'dark' : 'light'
  const settings = display ?? {}
  if (type === 'PIE') return pie(result, theme, settings)
  if (type === 'SCATTER') return scatter(result, theme, settings)
  return cartesian(type, result, theme, settings)
}

/** Which aggregations make sense for a column type (null column means "count rows"). */
export function aggregationsFor(columnType) {
  if (!columnType) return ['COUNT']
  if (columnType === 'INTEGER' || columnType === 'DECIMAL') return ['SUM', 'AVG', 'MIN', 'MAX', 'COUNT', 'COUNT_DISTINCT']
  if (columnType === 'DATE' || columnType === 'TIMESTAMP') return ['MIN', 'MAX', 'COUNT', 'COUNT_DISTINCT']
  return ['COUNT', 'COUNT_DISTINCT']
}

export const AGGREGATION_LABELS = {
  SUM: 'Total', AVG: 'Average', MIN: 'Lowest', MAX: 'Highest', COUNT: 'Count', COUNT_DISTINCT: 'Distinct count',
}

export const CHART_TYPES = [
  { value: 'BAR', label: 'Bar' },
  { value: 'LINE', label: 'Line' },
  { value: 'AREA', label: 'Area' },
  { value: 'PIE', label: 'Pie' },
  { value: 'SCATTER', label: 'Scatter' },
  { value: 'TABLE', label: 'Table' },
  { value: 'KPI', label: 'KPI card' },
]

/** Chart types that can be split into series by a second column, and stacked. */
export const SPLITTABLE = ['BAR', 'LINE', 'AREA']

export const isTemporal = (type) => type === 'DATE' || type === 'TIMESTAMP'

/** Same drawability rules as the server, so problems show before saving. */
export function shapeProblem(type, config) {
  const measures = config.measures.length
  if (type === 'KPI') {
    if (config.dimension) return 'A KPI card shows one total, so it cannot have a "group by" column.'
    if (measures !== 1) return 'A KPI card shows exactly one value.'
    return null
  }
  if (type === 'TABLE') return null
  if (!config.dimension) {
    if (type === 'PIE') return 'A pie chart needs a column to split by.'
    if (type === 'SCATTER') return 'A scatter chart needs a column whose values become the points.'
    return 'Choose a column to group by.'
  }
  if (type === 'PIE' && measures !== 1) return 'A pie chart shows exactly one value per slice.'
  if (type === 'SCATTER' && measures !== 2) return 'A scatter chart needs exactly two values: one across, one up.'
  if (config.breakdown) {
    if (!SPLITTABLE.includes(type)) return 'Only bar, line and area charts can be split into series.'
    if (measures !== 1) return 'Splitting into series works with exactly one value.'
    if (config.breakdown.column === config.dimension.column) return 'Split by a different column than the one you group by.'
  }
  return null
}
