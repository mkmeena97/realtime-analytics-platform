import { describe, expect, it } from 'vitest'
import { isEmail, sendStatus, splitAddresses } from './reportFormat.js'

describe('reportFormat', () => {
  it('splits pasted lists of addresses', () => {
    expect(splitAddresses(' A@x.com, b@y.org;c@z.io\nd@w.net ')).toEqual(['a@x.com', 'b@y.org', 'c@z.io', 'd@w.net'])
    expect(isEmail('a@x.com')).toBe(true)
    expect(isEmail('nope')).toBe(false)
  })

  it('names send results', () => {
    expect(sendStatus('PARTIAL').label).toBe('Sent with gaps')
    expect(sendStatus(null)).toBeNull()
  })
})
