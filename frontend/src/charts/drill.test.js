import { describe, expect, it } from 'vitest'
import { canDrill, clickedGroup, drillFilters, drillLevels, drilledConfig, periodEnd } from './drill.js'
import { cartesianGroups } from './chartOptions.js'

const regions = {
  dimension: { column: 'region' }, measures: [{ column: 'revenue', aggregation: 'SUM' }],
  filters: [{ column: 'year', operator: 'EQ', value: '2026' }], breakdown: { column: 'city' },
  drill: [{ column: 'city' }, { column: 'store' }],
}

describe('drill-down', () => {
  it('follows the chart’s own path, keeping its filters', () => {
    const city = drilledConfig(regions, [{ value: 'North' }])
    expect(city.dimension).toEqual({ column: 'city' })
    expect(city.filters).toEqual([
      { column: 'year', operator: 'EQ', value: '2026' },
      { column: 'region', operator: 'EQ', value: 'North' },
    ])
    expect(city.breakdown).toBeNull()
    expect(drilledConfig(regions, [{ value: 'North' }, { value: null }]).filters.at(-1))
      .toEqual({ column: 'city', operator: 'IS_NULL' })
    expect(canDrill('BAR', regions, 1)).toBe(true)
    expect(canDrill('BAR', regions, 2)).toBe(false)
    expect(canDrill('KPI', regions, 0)).toBe(false)
  })

  it('drills periods into finer periods', () => {
    const byYear = { dimension: { column: 'day', granularity: 'YEAR' }, measures: [{ aggregation: 'COUNT' }] }
    expect(drillLevels(byYear).map((l) => l.granularity)).toEqual(['YEAR', 'QUARTER', 'MONTH', 'DAY'])
    expect(drillFilters({ column: 'day', granularity: 'QUARTER' }, '2026-10-01')).toEqual([
      { column: 'day', operator: 'GTE', value: '2026-10-01' },
      { column: 'day', operator: 'LT', value: '2027-01-01' },
    ])
    expect(periodEnd('2026-01-31', 'MONTH')).toBe('2026-03-03') // Date maths as JavaScript does it…
    expect(periodEnd('2026-02-01', 'MONTH')).toBe('2026-03-01') // …but periods always start on the 1st
    expect(periodEnd('2026-12-28', 'WEEK')).toBe('2027-01-04')
    expect(drillLevels({ dimension: { column: 'region' } })).toHaveLength(1)
  })

  it('finds the clicked group, but not for the grey "Other" slice', () => {
    const result = { rows: [['North', 5], ['South', 3]], dimension: { column: 'region' } }
    expect(clickedGroup('BAR', result, { dataIndex: 1 }, cartesianGroups)).toBe('South')
    expect(clickedGroup('PIE', result, { data: { name: 'North', raw: 'North' } }, cartesianGroups)).toBe('North')
    expect(clickedGroup('PIE', result, { data: { name: 'Other', value: 9 } }, cartesianGroups)).toBeUndefined()
    expect(clickedGroup('SCATTER', result, { data: { raw: null } }, cartesianGroups)).toBeNull()
  })
})
