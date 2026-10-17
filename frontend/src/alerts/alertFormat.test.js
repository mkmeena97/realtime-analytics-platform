import { describe, expect, it } from 'vitest'
import { isPercent, ruleStatus } from './alertFormat.js'

describe('alertFormat', () => {
  it('says what state an alert is in', () => {
    expect(ruleStatus({ enabled: false, state: 'TRIGGERED' }).label).toBe('Off')
    expect(ruleStatus({ enabled: true, lastError: 'x', state: 'OK' }).label).toBe('Needs attention')
    expect(ruleStatus({ enabled: true, state: 'TRIGGERED' }).label).toBe('Alerting')
    expect(ruleStatus({ enabled: true, state: 'OK' }).label).toBe('Normal')
    expect(ruleStatus({ enabled: true, state: 'UNKNOWN' }).label).toBe('Waiting for data')
  })

  it('knows which conditions are percentages', () => {
    expect(isPercent('INCREASES_BY')).toBe(true)
    expect(isPercent('ABOVE')).toBe(false)
  })
})
