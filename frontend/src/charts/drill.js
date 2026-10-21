// Drill-down: clicking a group (a bar, slice, point or table row) shows it at the next level of
// detail. The same rules as the dashboard service's Drill.java, which shared dashboards use.
import { formatGroupLabel } from './chartOptions.js'

const FINER = { YEAR: 'QUARTER', QUARTER: 'MONTH', MONTH: 'DAY', WEEK: 'DAY' }
export const DRILL_TYPES = new Set(['BAR', 'LINE', 'AREA', 'PIE', 'SCATTER', 'TABLE'])
export const MAX_DRILL = 3

/** The levels a chart can be shown at: its own grouping, then each drill-down step. */
export function drillLevels(config) {
  const dimension = config?.dimension
  if (!dimension?.column) return []
  const levels = [dimension]
  if (config.drill?.length) return [...levels, ...config.drill]
  let granularity = dimension.granularity
  while (granularity && FINER[granularity]) {
    granularity = FINER[granularity]
    levels.push({ column: dimension.column, granularity })
  }
  return levels
}

const pad = (n) => String(n).padStart(2, '0')

/** The first day after the period that starts on {@code start} ("2026-03-01" + MONTH → "2026-04-01"). */
export function periodEnd(start, granularity) {
  const [y, m, d] = start.slice(0, 10).split('-').map(Number)
  const date = new Date(Date.UTC(y, m - 1, d))
  switch (granularity) {
    case 'YEAR': date.setUTCFullYear(date.getUTCFullYear() + 1); break
    case 'QUARTER': date.setUTCMonth(date.getUTCMonth() + 3); break
    case 'MONTH': date.setUTCMonth(date.getUTCMonth() + 1); break
    case 'WEEK': date.setUTCDate(date.getUTCDate() + 7); break
    default: date.setUTCDate(date.getUTCDate() + 1)
  }
  return `${date.getUTCFullYear()}-${pad(date.getUTCMonth() + 1)}-${pad(date.getUTCDate())}`
}

/** Filters that keep only the clicked group: a period for dates, otherwise the value itself. */
export function drillFilters(level, value) {
  if (value === null || value === undefined) return [{ column: level.column, operator: 'IS_NULL' }]
  if (level.granularity && /^\d{4}-\d{2}-\d{2}/.test(String(value))) {
    const start = String(value).slice(0, 10)
    return [
      { column: level.column, operator: 'GTE', value: start },
      { column: level.column, operator: 'LT', value: periodEnd(start, level.granularity) },
    ]
  }
  return [{ column: level.column, operator: 'EQ', value: String(value) }]
}

/** The chart's settings after clicking through {@code path} ([{ value }], outermost first). */
export function drilledConfig(config, path) {
  if (!path.length) return config
  const levels = drillLevels(config)
  const next = levels[path.length]
  const filters = [...(config.filters ?? []), ...path.flatMap((step, i) => drillFilters(levels[i], step.value))]
  const breakdown = config.breakdown?.column === next.column ? null : config.breakdown
  return { ...config, dimension: next, filters, breakdown }
}

/** True when a group at depth {@code depth} can be clicked to see more detail. */
export function canDrill(type, config, depth) {
  return DRILL_TYPES.has(type) && depth < Math.min(MAX_DRILL, drillLevels(config).length - 1)
}

/** One breadcrumb step: "North", "Mar 2026". */
export function stepLabel(value, dimension) {
  return formatGroupLabel(value, dimension)
}

/**
 * The raw group value behind an ECharts click, or undefined when the click was not on a group
 * (e.g. the grey "Other" slice, which stands for many groups).
 */
export function clickedGroup(type, result, params, groupsOf) {
  if (type === 'PIE' || type === 'SCATTER') {
    return params?.data && 'raw' in params.data ? params.data.raw : undefined
  }
  const groups = groupsOf(result)
  return params && params.dataIndex >= 0 && params.dataIndex < groups.length ? groups[params.dataIndex] : undefined
}
