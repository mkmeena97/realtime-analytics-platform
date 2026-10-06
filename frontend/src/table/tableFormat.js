/** Display helpers and filter rules for the data table. Kept free of React so they are easy to test. */

const numberFormat = new Intl.NumberFormat(undefined, { maximumFractionDigits: 6 })

export const EMPTY = '—'

export function formatCell(value, type) {
  if (value === null || value === undefined) return EMPTY
  switch (type) {
    case 'INTEGER':
    case 'DECIMAL':
      return typeof value === 'number' ? numberFormat.format(value) : String(value)
    case 'BOOLEAN':
      return value ? 'Yes' : 'No'
    default:
      return String(value)
  }
}

export const isNumeric = (type) => type === 'INTEGER' || type === 'DECIMAL'

export const OPERATOR_LABELS = {
  EQ: 'is',
  NE: 'is not',
  GT: 'greater than',
  GTE: 'at least',
  LT: 'less than',
  LTE: 'at most',
  CONTAINS: 'contains',
  NOT_CONTAINS: 'does not contain',
  STARTS_WITH: 'starts with',
  IN: 'is any of',
  IS_NULL: 'is empty',
  NOT_NULL: 'is not empty',
}

const TEXT_OPS = ['CONTAINS', 'EQ', 'NE', 'STARTS_WITH', 'NOT_CONTAINS', 'IN', 'IS_NULL', 'NOT_NULL']
const ORDERED_OPS = ['EQ', 'NE', 'GT', 'GTE', 'LT', 'LTE', 'IN', 'IS_NULL', 'NOT_NULL']
const BOOLEAN_OPS = ['EQ', 'NE', 'IS_NULL', 'NOT_NULL']

/** Same rules as the server: which filters make sense for each column type. */
export function operatorsFor(type) {
  if (type === 'TEXT') return TEXT_OPS
  if (type === 'BOOLEAN') return BOOLEAN_OPS
  return ORDERED_OPS
}

export const needsValue = (operator) => operator !== 'IS_NULL' && operator !== 'NOT_NULL'

/** The input type to show for a column, so users get a date picker for dates and so on. */
export function inputTypeFor(type) {
  switch (type) {
    case 'INTEGER':
    case 'DECIMAL':
      return 'number'
    case 'DATE':
      return 'date'
    case 'TIMESTAMP':
      return 'datetime-local'
    default:
      return 'text'
  }
}

/** Builds the filter the API expects from what the user entered. */
export function toApiFilter(column, operator, rawValue) {
  if (!needsValue(operator)) return { column, operator }
  if (operator === 'IN') {
    const values = String(rawValue).split(',').map((v) => v.trim()).filter(Boolean)
    return { column, operator, values }
  }
  return { column, operator, value: String(rawValue).trim() }
}

export function describeFilter(filter) {
  const label = OPERATOR_LABELS[filter.operator] ?? filter.operator
  if (!needsValue(filter.operator)) return `${filter.column} ${label}`
  const value = filter.operator === 'IN' ? filter.values.join(', ') : filter.value
  return `${filter.column} ${label} ${value.replace('T', ' ')}`
}
