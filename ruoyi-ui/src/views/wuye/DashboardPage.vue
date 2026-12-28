<script>
import { ref, reactive, shallowRef, computed, onMounted } from 'vue'
import { defineAsyncComponent } from 'vue'
const OperationsCharts = defineAsyncComponent(() => import('@/components/OperationsCharts.vue'))
import { ElMessage } from 'element-plus'
import { state, api, money, serverMonth, canView, openPage } from '@/domain/workspace'

export default {
  name: 'PropertyDashboard',
  components:{OperationsCharts},
  setup() {

    const data = shallowRef({}), loading = ref(false);
    const filters = reactive({ fromMonth: serverMonth(), toMonth: serverMonth(), projectId: '', mode: '' });
    const projects = computed(() => state.data.projects.filter(row =>
      !state.data.moduleProjects || state.data.moduleProjects.propertyDashboard?.includes(row.id)));
    const period = ref('本月'), section = ref('收费情况');
    const tabs = {
      收费情况: {due:'应收费用', collected:'已收费用', arrears:'未收费用'},
      物业服务: {orders:'服务工单',openOrders:'未关闭工单',issues:'待整改巡检'},
      经营收支: {sales:'收银收入',income:'月报收入',expenses:'已批付款',profit:'月报利润'}
    };
    const rate = row => row.due ? Math.round((row.collected || 0) / row.due * 1000) / 10 : null;
    const focus = [
      ['workOrders','服务工单','openOrders','未关闭'],
      ['inspections','日常巡检','issues','待整改'],
      ['todo','审批待办','pending','全部期间']
    ];
    const actions = [['propertyFees','收费台账','Tickets'], ['workOrders','服务工单','Service'],
      ['inventory','实时库存','Box'], ['cashierRecords','销售收银','Shop']].filter(([key]) => canView(key));
    let request = 0;
    const load = async () => {
      const id = ++request;
      loading.value = true;
      try {
        const report = await api('/api/dashboard?' + new URLSearchParams(filters));
        if (id === request) data.value = report;
      } catch (error) {
        if (id !== request) return;
        data.value = {};
        ElMessage.error(error.message);
      } finally { if (id === request) loading.value = false; }
    };
    const drill = (key, pending = false) => {
      if (key === 'todo') state.todoBox = 'todo';
      else state.drill = {
        key, projectId:filters.projectId,
        status:pending ? key === 'workOrders' ? '未关闭' : '待整改' : '',
        month:filters.fromMonth === filters.toMonth ? filters.fromMonth : ''
      };
      openPage(key);
    };
    const setPeriod = value => {
      period.value = value;
      const [year,month] = serverMonth().split('-').map(Number);
      if (value === '自定义') return;
      const last = month === 1 ? (year-1)+'-12' : year+'-'+String(month-1).padStart(2,'0');
      filters.toMonth = value === '上月' ? last : serverMonth();
      filters.fromMonth = value === '本年' ? year+'-01' : filters.toMonth;
      load();
    };
    onMounted(load);
    return { data, filters, projects, load, actions, focus, loading, money, section, tabs, rate, period, setPeriod, drill, canView };
  },
}
</script>

<template>

<section class="property-report" v-loading="loading">
  <div class="report-heading">
    <h1>运营看板</h1>
    <div class="report-filter">
      <select aria-label="项目类型" v-model="filters.mode" @change="filters.projectId='';load()">
        <option value="">全部类型</option>
        <option v-for="type in ['住宅','写字楼','商业','园区','工地','综合']" :key="type">{{ type }}</option>
      </select>
      <select aria-label="选择项目" v-model="filters.projectId" @change="load">
        <option value="">全部项目</option>
        <option v-for="p in projects.filter(p => !filters.mode || filters.mode === p.propertyType)" :key="p.id" :value="p.id">{{ p.name }}</option>
      </select>
      <div class="segments" aria-label="统计周期">
        <button v-for="p in ['本月','上月','本年','自定义']" :key="p" :aria-pressed="period===p" @click="setPeriod(p)">{{p}}</button>
      </div>
    </div>
  </div>
  <form v-if="period==='自定义'" class="custom-period" @submit.prevent="load">
    <input aria-label="开始月份" type="month" v-model="filters.fromMonth" required/> 至
    <input aria-label="结束月份" type="month" v-model="filters.toMonth" required/>
    <el-button native-type="submit" type="primary">查询</el-button>
  </form>
  <div class="report-summary">
    <article>
      <h2>费用收缴</h2>
      <div class="collection-summary">
        <div class="collection-ring">
          <svg viewBox="0 0 100 100" aria-hidden="true">
            <circle cx="50" cy="50" r="45" pathLength="100" />
            <circle v-if="rate(data)" cx="50" cy="50" r="45" pathLength="100" :stroke-dasharray="(rate(data) || 0) + ' 100'" />
          </svg>
          <strong>{{rate(data) == null ? '—' : rate(data) + '%'}}</strong><small>收缴率</small>
        </div>
        <div class="measure"><span>已收费用（元）</span><b>{{money(data.collected)}}</b></div>
      </div>
      <div class="pair"><span>应收费用</span><b>{{money(data.due)}}</b></div>
      <div class="pair"><span>未收费用</span><b>{{money(data.arrears)}}</b></div>
    </article>
    <article>
      <h2>经营收支</h2>
      <div class="measure"><span>收银收入（元）</span><b>{{money(data.sales)}}</b></div>
      <div class="pair"><span>已批付款</span><b>{{money(data.expenses)}}</b></div>
      <div class="pair"><span>月报利润</span><b>{{money(data.profit)}}</b></div>
    </article>
    <article class="attention">
      <h2>待跟进</h2>
      <button v-for="[key,label,field,hint] in focus" :key="key" :disabled="!canView(key)" @click="drill(key, true)">
        <span>{{ label }}<small>{{ hint }}</small></span><b>{{data[field] || 0}}</b>
        <el-icon v-if="canView(key)"><ArrowRight /></el-icon>
      </button>
    </article>
  </div>
  <div class="report-actions" v-if="actions.length">
    <button v-for="[key,label,icon] in actions" :key="key" @click="drill(key)"><el-icon><component :is="icon" /></el-icon>{{label}}</button>
  </div>
  <operations-charts :report="data" @choose="id=>{filters.projectId=id;load()}" />
  <div class="report-detail">
    <div class="report-heading">
      <h2>项目明细 <small>{{ data.projects?.length || 0 }} 个项目</small></h2>
      <div class="segments" aria-label="明细类型">
        <button v-for="(_,name) in tabs" :key="name" :aria-pressed="section===name" @click="section=name">{{name}}</button>
      </div>
    </div>
    <el-table :data="data.projects || []" class="enterprise-table" empty-text="所选范围暂无项目">
      <el-table-column prop="project" label="项目名称" fixed min-width="145"/>
      <el-table-column prop="type" label="类型" width="90"/>
      <el-table-column v-for="(label,key) in tabs[section]" :key="key" :label="label" align="right" min-width="120">
        <template #default="{row}">{{ section==='物业服务' ? row[key] || 0 : money(row[key]) }}</template>
      </el-table-column>
      <el-table-column v-if="section==='收费情况'" label="收缴率" width="142" align="right">
        <template #default="{row}"><span class="inline-rate"><i v-if="row.due"><b :style="{width:rate(row)+'%'}"></b></i>{{ row.due ? rate(row)+'%' : '—' }}</span></template>
      </el-table-column>
    </el-table>
    <p>{{ section==='收费情况' ? '按账期统计，收缴率为已收费用占应收费用的比例。' : section==='物业服务' ? '工单按登记时间、巡检按巡检日期统计。' : '收银按营业日统计，月报按审批后的所属月份统计，两项收入分列。' }}</p>
  </div>
</section>
</template>
