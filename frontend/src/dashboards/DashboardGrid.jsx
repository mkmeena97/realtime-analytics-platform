import { useEffect, useLayoutEffect, useRef, useState } from 'react'
import { Box, Typography } from '@mui/material'
import { COLUMNS, moveItem, readingOrder, resizeItem, rows } from './layout.js'

export const ROW_HEIGHT = 80
export const GAP = 16
const NARROW = 700

/** Pixel height of an item {@code h} rows tall. */
export function itemHeight(h) {
  return h * ROW_HEIGHT + (h - 1) * GAP
}

function useWidth(ref) {
  const [width, setWidth] = useState(0)
  useLayoutEffect(() => {
    const element = ref.current
    if (!element) return undefined
    const measure = () => setWidth(element.clientWidth)
    measure()
    if (typeof ResizeObserver === 'undefined') return undefined
    const observer = new ResizeObserver(measure)
    observer.observe(element)
    return () => observer.disconnect()
  }, [ref])
  return width
}

/**
 * Charts on a 12-column grid. In edit mode each chart can be moved by its handle and resized by
 * its corner, with the mouse, touch, or the keyboard (focus a chart, then arrow keys to move,
 * Shift + arrow keys to resize). Other charts move out of the way and gaps close up.
 * On narrow screens charts are shown one under another, in reading order.
 *
 * @param renderItem (item, dragHandle) => content; place dragHandle (null when not editing) in the header
 * @param label      item => name used in accessible labels
 */
export default function DashboardGrid({ items, editable, onChange, renderItem, label = (item) => item.id }) {
  const container = useRef(null)
  const measured = useWidth(container)
  const width = measured || 1200 // before the first measurement (and in tests)
  const [drag, setDrag] = useState(null) // { id, mode, startX, startY, base, origin, preview }
  const [announcement, setAnnouncement] = useState('')

  const shown = drag?.preview ?? items
  const colWidth = (width - GAP * (COLUMNS - 1)) / COLUMNS
  const narrow = measured > 0 && measured < NARROW

  useEffect(() => { if (!editable) setDrag(null) }, [editable])

  const start = (event, item, mode) => {
    if (!editable || event.button > 0) return
    event.preventDefault()
    event.currentTarget.setPointerCapture?.(event.pointerId)
    setDrag({ id: item.id, mode, startX: event.clientX, startY: event.clientY, base: items, origin: item, preview: null })
  }

  const move = (event) => {
    if (!drag) return
    const dx = Math.round((event.clientX - drag.startX) / (colWidth + GAP))
    const dy = Math.round((event.clientY - drag.startY) / (ROW_HEIGHT + GAP))
    const { origin, base } = drag
    const preview = drag.mode === 'move'
      ? moveItem(base, origin.id, origin.x + dx, origin.y + dy)
      : resizeItem(base, origin.id, origin.w + dx, origin.h + dy)
    setDrag((d) => (d ? { ...d, preview } : d))
  }

  const end = () => {
    if (!drag) return
    if (drag.preview) onChange(drag.preview)
    setDrag(null)
  }

  const onKeyDown = (event, item) => {
    const step = { ArrowLeft: [-1, 0], ArrowRight: [1, 0], ArrowUp: [0, -1], ArrowDown: [0, 1] }[event.key]
    if (!editable || !step) return
    event.preventDefault()
    const [dx, dy] = step
    const next = event.shiftKey
      ? resizeItem(items, item.id, item.w + dx, item.h + dy)
      : moveItem(items, item.id, item.x + dx, item.y + dy)
    const after = next.find((i) => i.id === item.id)
    onChange(next)
    setAnnouncement(event.shiftKey
      ? `${label(item)}: ${after.w} columns wide, ${after.h} rows tall`
      : `${label(item)}: column ${after.x + 1}, row ${after.y + 1}`)
  }

  if (narrow) {
    return (
      <Box ref={container}>
        {editable && (
          <Typography color="text.secondary" sx={{ mb: 2 }}>Use a wider window to arrange the charts.</Typography>
        )}
        {readingOrder(items).map((item) => (
          <Box key={item.id} sx={{ mb: 2, height: Math.min(itemHeight(item.h), 420) }}>{renderItem(item, null)}</Box>
        ))}
      </Box>
    )
  }

  return (
    <Box
      ref={container}
      onPointerMove={move}
      onPointerUp={end}
      onPointerCancel={end}
      sx={{ position: 'relative', height: Math.max(itemHeight(rows(shown)), editable ? itemHeight(4) : 0), touchAction: drag ? 'none' : 'auto' }}
    >
      {shown.map((item) => {
        const active = drag?.id === item.id
        const handle = editable ? (
          <Box
            component="button"
            type="button"
            aria-label={`Move ${label(item)}`}
            title="Drag to move"
            onPointerDown={(e) => start(e, item, 'move')}
            sx={{ cursor: active ? 'grabbing' : 'grab', border: 0, bgcolor: 'transparent', color: 'text.secondary',
              fontSize: 18, lineHeight: 1, px: 0.5, touchAction: 'none' }}
          >
            ⠿
          </Box>
        ) : null
        return (
          <Box
            key={item.id}
            role="group"
            aria-label={label(item)}
            tabIndex={editable ? 0 : undefined}
            onKeyDown={(e) => onKeyDown(e, item)}
            sx={{
              position: 'absolute',
              left: item.x * (colWidth + GAP),
              top: item.y * (ROW_HEIGHT + GAP),
              width: item.w * colWidth + (item.w - 1) * GAP,
              height: itemHeight(item.h),
              transition: active ? 'none' : 'left 150ms, top 150ms, width 150ms, height 150ms',
              zIndex: active ? 2 : 1,
              outline: 'none',
              '&:focus-visible > *:first-of-type': { boxShadow: (t) => `0 0 0 2px ${t.palette.primary.main}` },
            }}
          >
            {renderItem(item, handle)}
            {editable && (
              <Box
                aria-hidden
                title="Drag to resize"
                onPointerDown={(e) => start(e, item, 'resize')}
                sx={{ position: 'absolute', right: 2, bottom: 2, width: 16, height: 16, cursor: 'nwse-resize',
                  touchAction: 'none', borderRight: 2, borderBottom: 2, borderColor: 'text.secondary', opacity: 0.6 }}
              />
            )}
          </Box>
        )
      })}
      <Box aria-live="polite" sx={{ position: 'absolute', width: 1, height: 1, overflow: 'hidden', clip: 'rect(0 0 0 0)' }}>
        {announcement}
      </Box>
    </Box>
  )
}
