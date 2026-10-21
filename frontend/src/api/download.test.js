import { describe, expect, it } from 'vitest'
import { fileNameFrom } from './download.js'

describe('fileNameFrom', () => {
  it('prefers the UTF-8 name and falls back sensibly', () => {
    expect(fileNameFrom("attachment; filename=\"Sales 2026.csv\"; filename*=UTF-8''Sal%C3%A9s%202026.csv", 'x')).toBe('Salés 2026.csv')
    expect(fileNameFrom('attachment; filename="Report.pdf"', 'x')).toBe('Report.pdf')
    expect(fileNameFrom(undefined, 'fallback.xlsx')).toBe('fallback.xlsx')
  })
})
