// Wording and choices for scheduled reports.

export const FREQUENCIES = [
  { value: 'DAILY', label: 'Every day' },
  { value: 'WEEKDAYS', label: 'Every weekday (Mon–Fri)' },
  { value: 'WEEKLY', label: 'Every week' },
  { value: 'MONTHLY', label: 'Every month' },
]

export const WEEKDAYS = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday', 'Sunday']
  .map((label, i) => ({ value: i + 1, label }))

export const MAX_RECIPIENTS = 20

const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/
export const isEmail = (text) => EMAIL.test(text.trim())

/** Splits pasted text ("a@x.com, b@y.com; c@z.com") into addresses. */
export function splitAddresses(text) {
  return text.split(/[\s,;]+/).map((t) => t.trim().toLowerCase()).filter(Boolean)
}

export function browserTimeZone() {
  try {
    return Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC'
  } catch {
    return 'UTC'
  }
}

export function timeZones() {
  try {
    const zones = Intl.supportedValuesOf('timeZone')
    return zones.includes('UTC') ? zones : ['UTC', ...zones]
  } catch {
    return ['UTC', browserTimeZone()]
  }
}

/** "Mon 26 Oct, 09:00" in the viewer's own time. */
export function formatWhen(iso) {
  if (!iso) return '—'
  return new Intl.DateTimeFormat(undefined, {
    weekday: 'short', day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit',
  }).format(new Date(iso))
}

export function sendStatus(status) {
  switch (status) {
    case 'SENT': return { label: 'Sent', color: 'success' }
    case 'PARTIAL': return { label: 'Sent with gaps', color: 'warning' }
    case 'FAILED': return { label: 'Failed', color: 'error' }
    default: return null
  }
}
