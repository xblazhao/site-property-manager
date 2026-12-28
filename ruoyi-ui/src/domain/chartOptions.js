// Both ECharts and the accessible table use the same visible project list and amounts.
export const modes = ['收支趋势', '项目收缴率', '项目服务量']

export function chartData(report, mode) {
  if (mode === modes[0]) return report.trend || []
  return (report.projects || []).filter(row => mode !== modes[1] || Number(row.due) > 0)
}

export function chartOptions(data, mode, compact, reducedMotion) {
  const trend = mode === modes[0]
  const rate = mode === modes[1]
  const names = trend ? ['已收费用','收银收入','已批付款'] : rate ? ['收缴率'] : ['工单','未关闭','待整改']
  const fields = trend ? ['collected','sales','expenses'] : rate ? ['rate'] : ['orders','openOrders','issues']
  const series = fields.map((key,index) => ({
    name:names[index], type:trend ? 'line' : 'bar',
    data:data.map(row => rate ? Math.round(1000 * (row.collected || 0) / row.due) / 10 : Number(row[key] || 0)),
    symbol:['circle','rect','triangle'][index], symbolSize:7,
    barMaxWidth:32, itemStyle:trend ? {} : {borderRadius:[4,4,0,0]},
    lineStyle:{ width:2.4, type:['solid','dashed','dotted'][index] },
    label:{ show:rate,position:'top',formatter:'{c}%',color:'#222' }
  }))
  const limit = compact ? (trend ? 6 : 5) : 12
  const zoom = data.length > limit
  const shortMonths = trend && compact && !zoom
  return {
    animation: !reducedMotion,
    animationDuration:220, aria:{enabled:true},
    color:['#171719','#757578','#b1b1b5'],
    textStyle:{fontFamily:'inherit', color:'#525256'},
    legend:{left:0,top:0,itemGap:compact ? 8 : 22, itemWidth:compact ? 13 : 16, textStyle:{fontSize:compact ? 11 : 12}},
    tooltip:{trigger:'axis', confine:true, renderMode:'richText', valueFormatter:n=>rate?n+'%':Number(n).toLocaleString('zh-CN',{minimumFractionDigits:trend?2:0,maximumFractionDigits:trend?2:0})},
    grid:{left:compact ? 2 : 6,right:compact ? 4 : 18,bottom:zoom?38:6,top:52,outerBoundsMode:'same',outerBoundsContain:'axisLabel'},
    xAxis:{type:'category',data:data.map(row=>trend?row.month:row.project),
      axisLine:{lineStyle:{color:'#e0e0e0'}},axisLabel:{
        color:'#555',hideOverlap:!shortMonths,width:shortMonths ? undefined : compact ? 56 : 100,overflow:'truncate',
        interval:shortMonths ? 0 : 'auto',fontSize:compact ? 11 : 12,
        // Keep the complete month in the tooltip and the range heading.
        formatter:trend && compact ? value => Number(value.slice(5))+'月' : undefined
      },
      axisTick:{show:false}},
    yAxis:{type:'value',min:0,max:rate?100:null,minInterval:trend?0.01:1, splitLine:{lineStyle:{color:'#eee'}},
      axisLabel:{formatter:v=>rate?v+'%':v>=10000?Number((v/10000).toFixed(1))+'万':v}},
    dataZoom:zoom?[{type:'slider',height:14,bottom:4,startValue:trend?data.length-limit:0,endValue:trend?data.length-1:limit-1,
      showDetail:false,brushSelect:false,fillerColor:'#0002',borderColor:'#ddd',handleStyle:{color:'#555'},
      dataBackground:{lineStyle:{color:'#888'},areaStyle:{color:'#eee'}},
      selectedDataBackground:{lineStyle:{color:'#333'},areaStyle:{color:'#ddd'}}}]:[],
    series
  }
}
