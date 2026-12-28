import test from 'node:test'
import assert from 'node:assert/strict'
import { init, use } from 'echarts/core'
import { BarChart, LineChart } from 'echarts/charts'
import { TooltipComponent, LegendComponent, GridComponent, AriaComponent, DataZoomComponent } from 'echarts/components'
import { SVGRenderer } from 'echarts/renderers'
import { chartData, chartOptions, modes } from '../src/domain/chartOptions.js'

use([BarChart, LineChart, GridComponent, AriaComponent, LegendComponent, TooltipComponent, DataZoomComponent, SVGRenderer])

function render(options, width = 320) {
  const chart = init(null, null, { renderer:'svg', ssr:true, width, height:225 })
  try {
    chart.setOption(options)
    const svg = chart.renderToSVGString()
    assert.match(svg, /<svg /)
    assert.doesNotMatch(svg, /NaN|Infinity/)
    return svg
  } finally { chart.dispose() }
}

const report = {
  trend: ['2025-10','2025-11','2025-12','2026-01','2026-02','2026-03'].map((month, i) =>
    i === 5 ? {month, collected:205.5, sales:456, expenses:98} : {month}),
  projects: [
    {id:'P1', project:'工地', orders:3, openOrders:1},
    {id:'P2', project:'住宅', collected:205.5, due:270, issues:2},
    {id:'P3', project:'商办', due:100}
  ]
}

test('mobile ECharts renders the complete six months across New Year with precise amounts', () => {
  const data = chartData(report, modes[0])
  const options = chartOptions(data, modes[0], true, true)
  assert.equal(options.animation, false)
  assert.equal(options.dataZoom.length, 0)
  assert.equal(options.tooltip.valueFormatter(205.5), '205.50')
  assert.deepEqual(options.series.map(series => series.data.at(-1)), [205.5,456,98])
  assert.deepEqual(options.series[0].data.slice(0,-1), [0,0,0,0,0])
  const svg = render(options, 258)
  for (const label of ['10月', '11月', '12月', '1月', '2月', '3月']) assert.ok(svg.includes('>'+label+'<'), label)
})

test('collection rates exclude projects without a bill and retain the correct project IDs', () => {
  const rows = chartData(report, modes[1])
  assert.deepEqual(rows.map(row => row.id), ['P2','P3'])
  const options = chartOptions(rows, modes[1], false, true)
  assert.deepEqual(options.series[0].data,[76.1,0])
  assert.match(render(options,900), /76[.]1%/)
  assert.deepEqual(chartData({}, modes[1]), [])
})

test('service comparison includes non-billable sites and separates open work from inspection issues', () => {
  const options = chartOptions(chartData(report, modes[2]), modes[2], false, true)
  assert.deepEqual(options.series.map(s => s.data), [[3,0,0],[1,0,0],[0,2,0]])
  assert.match(render(options,900), /工地/)
})

test('long periods open on the most recent months without throwing away older amounts', () => {
  const months = Array.from({length:24}, (_, i) => ({month: (2025+Math.floor(i/12))+'-'+String(i%12+1).padStart(2,'0'),sales:i}))
  for (const compact of [false,true]) {
    const options = chartOptions(months, modes[0], compact, true)
    assert.equal(options.dataZoom[0].startValue, compact ? 18 : 12)
    assert.equal(options.dataZoom[0].endValue, 23)
    assert.equal(options.series[1].data.length,24)
    render(options, compact ? 320 : 900)
  }
})
