// Wording for alert rules, shared by the alerts page and its dialog.

export const CONDITIONS = [
  { value: 'ABOVE', label: 'Goes above', percent: false },
  { value: 'BELOW', label: 'Goes below', percent: false },
  { value: 'EQUALS', label: 'Equals', percent: false },
  { value: 'INCREASES_BY', label: 'Rises by (%)', percent: true },
  { value: 'DECREASES_BY', label: 'Falls by (%)', percent: true },
]

export const COOLDOWNS = [
  { minutes: 0, label: 'Every time it happens' },
  { minutes: 15, label: 'At most every 15 minutes' },
  { minutes: 60, label: 'At most once an hour' },
  { minutes: 240, label: 'At most every 4 hours' },
  { minutes: 1440, label: 'At most once a day' },
  { minutes: 10080, label: 'At most once a week' },
]

export const isPercent = (condition) => CONDITIONS.find((c) => c.value === condition)?.percent ?? false

const number = new Intl.NumberFormat(undefined, { maximumFractionDigits: 2 })
export const formatValue = (v) => (v === null || v === undefined ? '—' : number.format(v))

/** Status of a rule for people: what is going on now. */
export function ruleStatus(rule) {
  if (!rule.enabled) return { label: 'Off', color: 'default' }
  if (rule.lastError) return { label: 'Needs attention', color: 'warning' }
  if (rule.state === 'TRIGGERED') return { label: 'Alerting', color: 'error' }
  if (rule.state === 'OK') return { label: 'Normal', color: 'success' }
  return { label: 'Waiting for data', color: 'default' }
}
