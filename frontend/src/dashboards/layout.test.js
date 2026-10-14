import { describe, expect, it } from 'vitest'
import { addItem, collides, compact, moveItem, readingOrder, removeItem, resizeItem } from './layout.js'

const a = { id: 'a', x: 0, y: 0, w: 6, h: 4 }
const b = { id: 'b', x: 6, y: 0, w: 6, h: 4 }
const c = { id: 'c', x: 0, y: 4, w: 12, h: 3 }

const noOverlaps = (items) => items.every((i) => items.every((j) => !collides(i, j)))

describe('dashboard layout', () => {
  it('floats items up into gaps', () => {
    const result = compact([a, { ...c, y: 10 }])
    expect(result[1]).toMatchObject({ id: 'c', y: 4 })
  })

  it('moving onto another item pushes it down instead of overlapping', () => {
    const result = moveItem([a, b, c], 'c', 0, 0)
    expect(result.find((i) => i.id === 'c')).toMatchObject({ x: 0, y: 0 })
    expect(result.find((i) => i.id === 'a').y).toBe(3)
    expect(result.find((i) => i.id === 'b').y).toBe(3)
    expect(noOverlaps(result)).toBe(true)
  })

  it('moving sideways onto another chart pushes that one below', () => {
    const result = moveItem([a, b], 'a', 6, 0)
    expect(result.find((i) => i.id === 'a')).toMatchObject({ x: 6, y: 0 })
    expect(result.find((i) => i.id === 'b')).toMatchObject({ x: 6, y: 4 })
    expect(noOverlaps(result)).toBe(true)
  })

  it('keeps items inside the 12 columns and within size limits', () => {
    expect(moveItem([a], 'a', 10, -3)[0]).toMatchObject({ x: 6, y: 0 })
    expect(resizeItem([a], 'a', 20, 1)[0]).toMatchObject({ w: 12, h: 2 })
    expect(resizeItem([b], 'b', 12, 4)[0].w).toBe(6) // cannot grow past the right edge
  })

  it('growing an item pushes the ones below further down', () => {
    const result = resizeItem([a, b, c], 'a', 6, 6)
    expect(result.find((i) => i.id === 'c').y).toBe(6)
    expect(noOverlaps(result)).toBe(true)
  })

  it('adds new charts below and closes the gap when one is removed', () => {
    const added = addItem([a, b], { id: 'n' })
    expect(added.find((i) => i.id === 'n')).toMatchObject({ x: 0, y: 4, w: 6, h: 4 })
    expect(removeItem([a, c], 'a').find((i) => i.id === 'c').y).toBe(0)
  })

  it('lists items top to bottom, left to right', () => {
    expect(readingOrder([c, b, a]).map((i) => i.id)).toEqual(['a', 'b', 'c'])
  })
})
