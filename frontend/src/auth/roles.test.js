import { describe, expect, it } from 'vitest'
import { canEditData, displayRoles } from './roles.js'

describe('roles', () => {
  it('hides the default VIEWER role when the user has a higher one', () => {
    expect(displayRoles(['ADMIN', 'VIEWER'])).toEqual(['ADMIN'])
    expect(displayRoles(['VIEWER'])).toEqual(['VIEWER'])
  })

  it('lets only analysts and admins change data', () => {
    expect(canEditData(['ANALYST', 'VIEWER'])).toBe(true)
    expect(canEditData(['ADMIN'])).toBe(true)
    expect(canEditData(['VIEWER'])).toBe(false)
  })
})
