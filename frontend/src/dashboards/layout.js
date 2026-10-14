// Layout rules for the dashboard grid: 12 columns, items { id, x, y, w, h } in grid cells.
// Items always float up to fill gaps ("vertical compaction"), and an item moved or resized onto
// others pushes them down, so the layout never has overlaps.

export const COLUMNS = 12
export const MIN_W = 2
export const MIN_H = 2
export const MAX_H = 24

const clamp = (value, min, max) => Math.max(min, Math.min(max, value))

export function collides(a, b) {
  return a.id !== b.id && a.x < b.x + b.w && b.x < a.x + a.w && a.y < b.y + b.h && b.y < a.y + a.h
}

/** Keeps an item inside the grid and within the size limits. */
export function fit(item) {
  const w = clamp(Math.round(item.w), MIN_W, COLUMNS)
  const h = clamp(Math.round(item.h), MIN_H, MAX_H)
  return { ...item, w, h, x: clamp(Math.round(item.x), 0, COLUMNS - w), y: Math.max(0, Math.round(item.y)) }
}

/**
 * Removes gaps and overlaps. {@code priorityId} wins ties: when two items want the same row, it
 * keeps its place and the other moves. Returns items in their original order.
 */
export function compact(items, priorityId = null) {
  const order = [...items].sort((a, b) => a.y - b.y || (b.id === priorityId) - (a.id === priorityId) || a.x - b.x)
  const placed = []
  for (const original of order) {
    const item = fit(original)
    while (item.y > 0 && !placed.some((p) => collides(p, { ...item, y: item.y - 1 }))) item.y -= 1
    while (placed.some((p) => collides(p, item))) item.y += 1
    placed.push(item)
  }
  const byId = new Map(placed.map((p) => [p.id, p]))
  return items.map((i) => byId.get(i.id))
}

function place(items, changed) {
  // Items the changed one now overlaps move just below it, then everything settles.
  const moved = items.map((i) => {
    if (i.id === changed.id) return changed
    return collides(i, changed) ? { ...i, y: changed.y + changed.h } : i
  })
  return compact(moved, changed.id)
}

export function moveItem(items, id, x, y) {
  const item = items.find((i) => i.id === id)
  if (!item) return items
  return place(items, fit({ ...item, x, y }))
}

export function resizeItem(items, id, w, h) {
  const item = items.find((i) => i.id === id)
  if (!item) return items
  const width = clamp(Math.round(w), MIN_W, COLUMNS - item.x)
  return place(items, fit({ ...item, w: width, h }))
}

/** Where a new item goes: full rows below everything else. */
export function addItem(items, item) {
  const bottom = items.reduce((max, i) => Math.max(max, i.y + i.h), 0)
  return compact([...items, fit({ x: 0, y: bottom, w: 6, h: 4, ...item })])
}

export function removeItem(items, id) {
  return compact(items.filter((i) => i.id !== id))
}

/** Rows needed to show every item. */
export function rows(items) {
  return items.reduce((max, i) => Math.max(max, i.y + i.h), 0)
}

/** Reading order (top to bottom, left to right), used for the one-column phone view and keyboard order. */
export function readingOrder(items) {
  return [...items].sort((a, b) => a.y - b.y || a.x - b.x)
}
