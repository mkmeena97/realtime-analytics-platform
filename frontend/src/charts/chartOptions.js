/**
 * Turns an aggregate result into an ECharts option. Pure functions, no React, so the chart rules
 * are easy to test.
 *
 * Design rules (from the data-viz guidance):
 * - Categorical colours in a fixed, colour-blind-checked order, never cycled; a colour follows its
 *   series, never its rank.
 * - One axis only; thin marks: 2px lines, 8px markers, 4px rounded bar ends; recessive grid.
 * - A legend only when there are two or more series; every chart has a hover tooltip.
 * - Pie charts fold small slices into "Other" so no hue is ever generated or reused.
 */

export const SERIES_COLORS = {
  light: ['#2a78d6', '#eb6834', '#1baf7a', '#eda100', '#e87ba4', '#008300', '#4a3aa7', '#e34948'],
  dark: ['#3987e5', '#d95926', '#199e70', '#c98500', '#d55181', '#008300', '#9085e9', '#e66767'],
}

const INK = {
  light: { primary: '#0b0b0b', secondary: '#52514e', muted: '#8a8984', grid: '#e8e7e3', surface: '#ffffff' },
  dark: { primary: '#ffffff', secondary: '#c3c2b7', muted: '#8f8e86', grid: '#3a3a37', surface: '#1e1e1e' },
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

function baseOption(mode) {
  const ink = INK[mode]
  return {
    color: SERIES_COLORS[mode],
    backgroundColor: 'transparent',
    textStyle: { color: ink.secondary, fontFamily: 'inherit' },
    animationDuration: 300,
  }
}

function legend(names, mode) {
  if (names.length < 2) return undefined
  return { top: 0, left: 0, icon: 'roundRect', itemWidth: 12, itemHeight: 12, textStyle: { color: INK[mode].secondary } }
}

function cartesian(type, result, mode) {
  const ink = INK[mode]
  const labels = result.rows.map((row) => formatGroupLabel(row[0], result.dimension))
  const names = result.measures.map((m) => m.label)
  const many = labels.length > 30
  const series = result.measures.map((measure, i) => {
    const data = result.rows.map((row) => row[i + 1])
    if (type === 'LINE') {
      return {
        name: measure.label, type: 'line', data,
        lineStyle: { width: 2 }, symbol: 'circle', symbolSize: 8, showSymbol: !many,
        emphasis: { focus: 'series' },
      }
    }
    return {
      name: measure.label, type: 'bar', data,
      barMaxWidth: 48, barGap: '8%',
      itemStyle: { borderRadius: [4, 4, 0, 0], borderColor: ink.surface, borderWidth: names.length > 1 ? 1 : 0 },
      emphasis: { focus: 'series' },
    }
  })
  return {
    ...baseOption(mode),
    legend: legend(names, mode),
    grid: { left: 8, right: 16, top: names.length > 1 ? 36 : 12, bottom: 8, containLabel: true },
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: type === 'LINE' ? 'line' : 'shadow' },
      valueFormatter: formatNumber,
    },
    xAxis: {
      type: 'category', data: labels,
      axisLine: { lineStyle: { color: ink.grid } }, axisTick: { show: false },
      axisLabel: { color: ink.secondary, hideOverlap: true },
    },
    yAxis: {
      type: 'value',
      splitLine: { lineStyle: { color: ink.grid } },
      axisLabel: { color: ink.muted, formatter: formatCompact },
    },
    series,
  }
}

/** Pie data with small slices folded into "Other", so colours never repeat. */
export function pieSlices(result) {
  const slices = result.rows
    .map((row) => ({ name: formatGroupLabel(row[0], result.dimension), value: row[1] }))
    .filter((s) => typeof s.value === 'number' && s.value > 0)
    .sort((a, b) => b.value - a.value)
  if (slices.length <= MAX_PIE_SLICES + 1) return slices
  const kept = slices.slice(0, MAX_PIE_SLICES)
  const other = slices.slice(MAX_PIE_SLICES).reduce((sum, s) => sum + s.value, 0)
  return [...kept, { name: 'Other', value: other }]
}

function pie(result, mode) {
  const ink = INK[mode]
  const data = pieSlices(result)
  return {
    ...baseOption(mode),
    // Slices are named on the chart and listed in the legend, so identity never rests on colour alone.
    legend: {
      type: 'scroll', top: 0, left: 0, icon: 'roundRect', itemWidth: 12, itemHeight: 12,
      textStyle: { color: ink.secondary },
    },
    tooltip: { trigger: 'item', valueFormatter: formatNumber },
    series: [{
      name: result.measures[0].label, type: 'pie', radius: ['0%', '68%'], center: ['50%', '56%'],
      data,
      itemStyle: { borderColor: ink.surface, borderWidth: 2 },
      label: { color: ink.secondary, formatter: '{b}\n{d}%' },
      labelLine: { lineStyle: { color: ink.muted } },
    }],
  }
}

export function buildOption(type, result, mode = 'light') {
  const theme = mode === 'dark' ? 'dark' : 'light'
  if (type === 'PIE') return pie(result, theme)
  return cartesian(type, result, theme)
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
  { value: 'PIE', label: 'Pie' },
  { value: 'KPI', label: 'KPI card' },
]

export const isTemporal = (type) => type === 'DATE' || type === 'TIMESTAMP'

/** Same drawability rules as the server, so problems show before saving. */
export function shapeProblem(type, config) {
  if (type === 'KPI') {
    if (config.dimension) return 'A KPI card shows one total, so it cannot have a "group by" column.'
    if (config.measures.length !== 1) return 'A KPI card shows exactly one value.'
    return null
  }
  if (!config.dimension) return type === 'PIE' ? 'A pie chart needs a column to split by.' : 'Choose a column to group by.'
  if (type === 'PIE' && config.measures.length !== 1) return 'A pie chart shows exactly one value per slice.'
  return null
}
