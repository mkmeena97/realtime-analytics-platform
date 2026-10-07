import { describe, expect, it } from 'vitest'
import { intervalLabel, timeAgo } from './refreshFormat.js'

describe('refreshFormat', () => {
  it('names refresh intervals', () => {
    expect(intervalLabel(300)).toBe('every 5 minutes')
    expect(intervalLabel(7200)).toBe('every 2 h')
    expect(intervalLabel(120)).toBe('every 2 min')
    expect(intervalLabel(45)).toBe('every 45 s')
  })

  it('describes how long ago something happened', () => {
    const now = new Date('2026-10-07T12:00:00Z').getTime()
    expect(timeAgo('2026-10-07T11:59:50Z', now)).toBe('just now')
    expect(timeAgo('2026-10-07T11:55:00Z', now)).toBe('5 min ago')
    expect(timeAgo('2026-10-07T09:00:00Z', now)).toBe('3 h ago')
    expect(timeAgo('2026-10-05T12:00:00Z', now)).toBe('2 days ago')
    expect(timeAgo(null, now)).toBe('')
  })
})
