import { describe, expect, it } from 'vitest'
import {
  EMPTY_LABEL, MAX_PIE_SLICES, SERIES_COLORS, aggregationsFor, buildOption, formatGroupLabel, pieSlices, shapeProblem,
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
})
