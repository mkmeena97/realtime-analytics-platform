import { useEffect, useRef } from 'react'
import * as echarts from 'echarts/core'
import { BarChart, LineChart, PieChart, ScatterChart } from 'echarts/charts'
import { GridComponent, LegendComponent, TooltipComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'

// Only the parts we use are bundled, which keeps the app download small.
echarts.use([BarChart, LineChart, PieChart, ScatterChart, GridComponent, LegendComponent, TooltipComponent, CanvasRenderer])

/** Renders an ECharts option and keeps it sized to its container. */
export default function EChart({ option, height = 320, ariaLabel, onClick }) {
  const ref = useRef(null)
  const chart = useRef(null)
  const clickHandler = useRef(onClick)
  useEffect(() => { clickHandler.current = onClick }, [onClick])

  useEffect(() => {
    chart.current = echarts.init(ref.current)
    chart.current.on('click', (params) => clickHandler.current?.(params))
    const observer = new ResizeObserver(() => chart.current?.resize())
    observer.observe(ref.current)
    return () => {
      observer.disconnect()
      chart.current?.dispose()
      chart.current = null
    }
  }, [])

  useEffect(() => {
    chart.current?.setOption(option, { notMerge: true })
  }, [option])

  return <div ref={ref} role="img" aria-label={ariaLabel} style={{ width: '100%', height, cursor: onClick ? 'pointer' : undefined }} />
}
