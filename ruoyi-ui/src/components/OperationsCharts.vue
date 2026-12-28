<script setup>
import { ref, computed, watch, onMounted, onBeforeUnmount } from 'vue'
import { init, use } from 'echarts/core'
import { BarChart, LineChart } from 'echarts/charts'
import { TooltipComponent, LegendComponent, GridComponent, AriaComponent, DataZoomComponent } from 'echarts/components'
import { SVGRenderer } from 'echarts/renderers'
import { chartData, chartOptions, modes } from '@/domain/chartOptions'
import { money } from '@/domain/workspace'

use([BarChart, LineChart, GridComponent, AriaComponent, LegendComponent, TooltipComponent, DataZoomComponent, SVGRenderer])

const props = defineProps({ report: {type:Object,required:true} })
const emit = defineEmits(['choose'])
const host = ref(null)
const mode = ref(modes[0])
const showTable = ref(false)
const rows = computed(() => chartData(props.report, mode.value))
const trend = computed(() => mode.value === modes[0])
const tableVisible = computed(() => trend.value && showTable.value)
const title = computed(() => {
  if (!trend.value) return mode.value === modes[1]
    ? '已收 / 应收 · 无应收的项目不参与对比' : '件 · 选择柱形查看该项目'
  if (!rows.value.length) return ''
  return rows.value[0].month + ' 至 ' + rows.value.at(-1).month + ' · 元'
})
let chart, observer, compact

function render(reset = true) {
  const width = host.value?.clientWidth
  if (!width || !rows.value.length || tableVisible.value) return
  if (!chart) {
    chart = init(host.value, null, { renderer:'svg' })
    chart.on('click', params => {
      if (params.componentType !== 'series' || trend.value) return
      const project = rows.value[params.dataIndex]
      if (project) emit('choose', project.id)
    })
  } else if (chart.getWidth() !== width || chart.getHeight() !== host.value.clientHeight) {
    chart.resize()
  }
  // Preserve the user's legend selection and zoom when the sidebar changes width.
  if (!reset && compact === (width < 580)) return
  compact = width < 580
  const reduced = window.matchMedia('(prefers-reduced-motion: reduce)').matches
  chart.setOption(chartOptions(rows.value, mode.value, compact, reduced), { notMerge: true })
}
onMounted(() => {
  observer = new ResizeObserver(() => render(false))
  observer.observe(host.value)
  render()
})
watch([rows, mode, tableVisible], () => render(), { flush:'post' })
onBeforeUnmount(() => { observer?.disconnect(); chart?.dispose() })
</script>

<template>
  <section class="charts">
    <div class="report-heading">
      <div class="chart-title">
        <h2>经营分析</h2>
        <button v-if="trend && rows.length" type="button" class="display-toggle" @click="showTable=!showTable">
          <el-icon><TrendCharts v-if="showTable"/><Grid v-else/></el-icon>
          {{ showTable ? '看趋势图' : '看月明细' }}
        </button>
        <small>{{ title }}</small>
      </div>
      <div class="segments" role="group" aria-label="图表类型">
        <button v-for="name in modes" :key="name" :aria-pressed="mode===name" @click="mode=name">{{name}}</button>
      </div>
    </div>
    <div class="chart-canvas" ref="host" :aria-label="mode" v-show="!tableVisible && rows.length" />
    <p v-if="!rows.length">所选范围暂无可对比数据</p>
    <div v-else-if="tableVisible" class="monthly" tabindex="0" role="region" aria-label="收支月明细">
      <table aria-label="每月收支金额（元）">
        <thead>
          <tr><th scope="col">月份</th><th scope="col">已收费用</th><th scope="col">收银收入</th><th scope="col">已批付款</th></tr>
        </thead>
        <tbody>
          <tr v-for="row in rows" :key="row.month">
            <th scope="row">{{row.month}}</th>
            <td>{{ money(row.collected) }}</td><td>{{ money(row.sales) }}</td><td>{{ money(row.expenses) }}</td>
          </tr>
        </tbody>
      </table>
    </div>
  </section>
</template>

<style scoped>
.charts { margin-top:16px; padding:16px; border:1px solid var(--line); border-radius:18px }
.chart-title { display:grid; grid-template-columns:auto 1fr; align-items:center; column-gap:12px }
.display-toggle { display:flex; align-items:center; justify-self:start; gap:5px; font-size:13px; color:var(--muted); min-height:28px }
.display-toggle:hover { color:var(--ink); text-decoration:underline }
.chart-canvas { height:clamp(215px,27vh,290px); width:100%; margin-top:16px }
small,p {color:var(--muted)}
small {grid-column:1/-1}
p {padding:32px 0;text-align:center}
.monthly { overflow:auto; max-height:334px; margin-top:16px }
table { width:100%; border-collapse:separate; border-spacing:0; white-space:nowrap }
th,td { padding:10px; text-align:right; border-bottom:1px solid var(--line); font-weight:400 }
th:first-child { text-align:left; position:sticky; left:0; background:white }
thead th { position:sticky; top:0; color:var(--muted); z-index:1 }
thead th,thead th:first-child { background:var(--soft) }
thead th:first-child { z-index:2 }
@media(max-width:720px){
  .charts{padding:14px}
  .segments,.chart-title{width:100%}
  .display-toggle{justify-self:end;min-height:34px}
  .chart-canvas{height:225px}
  th,td{padding:10px 5px;font-size:12px}
}
@media(max-width:375px){.segments button{font-size:12px;padding:0 3px}}
</style>
