import { describe, expect, it } from 'vitest'
import {
  EMPTY, describeFilter, formatCell, inputTypeFor, operatorsFor, toApiFilter,
} from './tableFormat.js'

describe('tableFormat', () => {
  it('shows empty values, booleans and numbers readably', () => {
    expect(formatCell(null, 'TEXT')).toBe(EMPTY)
    expect(formatCell(true, 'BOOLEAN')).toBe('Yes')
    expect(formatCell(false, 'BOOLEAN')).toBe('No')
    expect(formatCell(1234567, 'INTEGER')).toBe(new Intl.NumberFormat().format(1234567))
    expect(formatCell('2026-01-02', 'DATE')).toBe('2026-01-02')
  })

  it('offers only filters that suit the column type', () => {
    expect(operatorsFor('TEXT')).toContain('CONTAINS')
    expect(operatorsFor('DECIMAL')).not.toContain('CONTAINS')
    expect(operatorsFor('DECIMAL')).toContain('GTE')
    expect(operatorsFor('BOOLEAN')).toEqual(['EQ', 'NE', 'IS_NULL', 'NOT_NULL'])
  })

  it('uses date pickers for dates and number inputs for numbers', () => {
    expect(inputTypeFor('DATE')).toBe('date')
    expect(inputTypeFor('TIMESTAMP')).toBe('datetime-local')
    expect(inputTypeFor('INTEGER')).toBe('number')
    expect(inputTypeFor('TEXT')).toBe('text')
  })

  it('builds API filters from what the user typed', () => {
    expect(toApiFilter('region', 'IN', ' North, South ,, ')).toEqual({ column: 'region', operator: 'IN', values: ['North', 'South'] })
    expect(toApiFilter('amount', 'GTE', ' 500 ')).toEqual({ column: 'amount', operator: 'GTE', value: '500' })
    expect(toApiFilter('region', 'IS_NULL', 'ignored')).toEqual({ column: 'region', operator: 'IS_NULL' })
  })

  it('describes filters in plain words', () => {
    expect(describeFilter({ column: 'amount', operator: 'GTE', value: '500' })).toBe('amount at least 500')
    expect(describeFilter({ column: 'region', operator: 'IN', values: ['North', 'South'] })).toBe('region is any of North, South')
    expect(describeFilter({ column: 'at', operator: 'LT', value: '2026-09-01T10:15' })).toBe('at less than 2026-09-01 10:15')
    expect(describeFilter({ column: 'region', operator: 'IS_NULL' })).toBe('region is empty')
  })
})
