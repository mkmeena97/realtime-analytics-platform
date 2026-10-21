import { describe, expect, it } from 'vitest'
import {
  EMPTY_LABEL, MAX_PIE_SLICES, OTHER_COLOR, SERIES_COLORS, aggregationsFor, buildOption, formatGroupLabel, makeFormatter,
  pieSlices, pivot, shapeProblem,
} from './chartOptions.js'

const result = (rows, measures = ['Total revenue'], dimension = { column: 'region', type: 'TEXT' }) => ({
  dimension,
  measures: measures.map((label) => ({ label })),
  rows,
  totalGroups: rows.length,
  truncated: false,
})

describe('chartOptions', () => {
  it('labels date groups by their bucket', () => {
    expect(formatGroupLabel('2026-03-01', { type: 'DATE', granularity: 'MONTH' })).toBe('Mar 2026')
    expect(formatGroupLabel('2026-04-01', { type: 'DATE', granularity: 'QUARTER' })).toBe('Q2 2026')
    expect(formatGroupLabel('2026-01-01', { type: 'TIMESTAMP', granularity: 'YEAR' })).toBe('2026')
    expect(formatGroupLabel('2026-01-05', { type: 'DATE', granularity: 'WEEK' })).toBe('Week of 5 Jan 2026')
    expect(formatGroupLabel(null, { type: 'TEXT' })).toBe(EMPTY_LABEL)
    expect(formatGroupLabel(true, { type: 'BOOLEAN' })).toBe('Yes')
  })

  it('uses the fixed palette order and shows a legend only for two or more series', () => {
    const one = buildOption('BAR', result([['North', 10], ['South', 5]]))
    expect(one.color).toEqual(SERIES_COLORS.light)
    expect(one.legend).toBeUndefined()
    expect(one.series).toHaveLength(1)
    expect(one.series[0].itemStyle.borderRadius).toEqual([4, 4, 0, 0])
    expect(one.xAxis.data).toEqual(['North', 'South'])
    expect(one.tooltip.trigger).toBe('axis')

    const two = buildOption('LINE', result([['North', 10, 2]], ['Total revenue', 'Number of rows']), 'dark')
    expect(two.color).toEqual(SERIES_COLORS.dark)
    expect(two.legend).toBeDefined()
    expect(two.series.map((s) => s.lineStyle.width)).toEqual([2, 2])
  })

  it('folds small pie slices into Other instead of reusing colours', () => {
    const rows = Array.from({ length: 12 }, (_, i) => [`City ${i + 1}`, 100 - i])
    const slices = pieSlices(result(rows))
    expect(slices).toHaveLength(MAX_PIE_SLICES + 1)
    expect(slices.at(-1)).toEqual({ name: 'Other', value: [93, 92, 91, 90, 89].reduce((a, b) => a + b) })
    expect(slices.length).toBeLessThanOrEqual(SERIES_COLORS.light.length)
  })

  it('offers aggregations that suit the column', () => {
    expect(aggregationsFor('DECIMAL')).toContain('SUM')
    expect(aggregationsFor('TEXT')).toEqual(['COUNT', 'COUNT_DISTINCT'])
    expect(aggregationsFor('DATE')).not.toContain('AVG')
    expect(aggregationsFor(null)).toEqual(['COUNT'])
  })

  it('explains settings that cannot be drawn', () => {
    const measures = [{ column: 'revenue', aggregation: 'SUM' }]
    expect(shapeProblem('KPI', { dimension: null, measures })).toBeNull()
    expect(shapeProblem('KPI', { dimension: { column: 'region' }, measures })).toMatch(/one total/)
    expect(shapeProblem('PIE', { dimension: { column: 'region' }, measures: [...measures, ...measures] })).toMatch(/exactly one/)
    expect(shapeProblem('BAR', { dimension: null, measures })).toBe('Choose a column to group by.')
  })

  it('splits into series whose colours follow the series name, with a grey Other last', () => {
    const split = {
      dimension: { column: 'month', type: 'TEXT' }, breakdown: { column: 'region', type: 'TEXT' },
      measures: [{ label: 'Total revenue' }],
      rows: [['Jan', 'West', 5], ['Jan', 'East', 3], ['Jan', 'Other', 1], ['Feb', 'East', 4]],
    }
    const { groups, series } = pivot(split)
    expect(groups).toEqual(['Jan', 'Feb'])
    expect(series.map((s) => s.name)).toEqual(['East', 'West', 'Other'])
    expect(series[0].data).toEqual([3, 4])
    expect(series[1].data).toEqual([5, null])
    expect(series.map((s) => s.color)).toEqual([SERIES_COLORS.light[0], SERIES_COLORS.light[1], OTHER_COLOR.light])

    const option = buildOption('BAR', split, 'light', { stacked: true })
    expect(option.series.every((s) => s.stack === 'total')).toBe(true)
    expect(option.series[0].itemStyle.borderRadius).toBe(0)
    expect(option.series[2].itemStyle.borderRadius).toEqual([4, 4, 0, 0]) // only the top segment is rounded
    expect(option.legend).toBeDefined()
  })

  it('draws areas, horizontal bars and a chosen colour', () => {
    const area = buildOption('AREA', result([['Jan', 10], ['Feb', 12]]))
    expect(area.series[0].type).toBe('line')
    expect(area.series[0].areaStyle.opacity).toBe(0.25)

    const bars = buildOption('BAR', result([['North', 10]]), 'light', { horizontal: true, colorIndex: 3, valueAxisTitle: 'Revenue' })
    expect(bars.xAxis.type).toBe('value')
    expect(bars.yAxis.type).toBe('category')
    expect(bars.xAxis.name).toBe('Revenue')
    expect(bars.color).toEqual([SERIES_COLORS.light[3]])
  })

  it('plots one point per group on a scatter chart, with both values in the tooltip', () => {
    const option = buildOption('SCATTER', result([['North', 10, 200], ['South', 4, 90]], ['Orders', 'Total revenue']))
    expect(option.series[0].data[0]).toEqual({ value: [10, 200], name: 'North', raw: 'North' })
    expect(option.xAxis.name).toBe('Orders')
    expect(option.yAxis.name).toBe('Total revenue')
    expect(option.tooltip.formatter({ name: 'North', value: [10, 200] })).toContain('Total revenue: 200')
  })

  it('formats numbers as chosen', () => {
    expect(makeFormatter({ numberFormat: 'PERCENT' })(0.256)).toMatch(/25\.6\s?%/)
    expect(makeFormatter({ numberFormat: 'CURRENCY', currency: 'USD', decimals: 0 })(1234.5)).toMatch(/\$1,23[45]/)
    expect(makeFormatter({ numberFormat: 'COMPACT' })(12500)).toMatch(/12\.5K|13K/)
    expect(makeFormatter({ decimals: 2 })(3)).toBe('3.00')
    expect(makeFormatter({})(null)).toBe('—')
  })

  it('knows which types can be split and what a scatter needs', () => {
    const measures = [{ column: 'revenue', aggregation: 'SUM' }]
    const dimension = { column: 'region' }
    expect(shapeProblem('SCATTER', { dimension, measures })).toMatch(/exactly two/)
    expect(shapeProblem('PIE', { dimension, measures, breakdown: { column: 'channel' } })).toMatch(/Only bar, line and area/)
    expect(shapeProblem('AREA', { dimension, measures, breakdown: { column: 'region' } })).toMatch(/different column/)
    expect(shapeProblem('TABLE', { dimension: null, measures: [...measures, ...measures] })).toBeNull()
  })
})
