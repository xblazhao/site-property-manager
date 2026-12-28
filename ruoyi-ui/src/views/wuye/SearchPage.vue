<script setup>
import {ref, reactive, onMounted, computed} from 'vue'
import { ElMessage } from 'element-plus'
import { state, api, projectName, menuTitles, openDocument } from '@/domain/workspace'
import { C } from '@/domain'

const filters = reactive({keyword:'',module:'',projectId:'',month:'',status:''})
const applied = ref({...filters})
const hits = ref([]), modules = ref([]), engine = ref(''), truncated = ref(false)
const total = ref(0), page = ref(1), size = ref(20), loading = ref(false)
const projects = computed(() => state.data.projects.filter(project => {
  const scopes = state.data.moduleProjects
  return !scopes || (filters.module ? [filters.module] : modules.value).some(key=>scopes[key]?.includes(project.id))
}))
let request = 0
async function load() {
  const current = ++request
  loading.value = true
  try {
    const data = await api('/api/search?' + new URLSearchParams({...applied.value,pageNum:page.value,pageSize:size.value}))
    if (request !== current) return
    hits.value = data.rows
    total.value = data.total
    if (!applied.value.module) modules.value = data.modules
    engine.value = data.engine
    truncated.value = data.truncated
  } catch(error) {
    if (request !== current) return
    hits.value = []
    total.value = 0
    ElMessage.error(error.message)
  } finally { if (current === request) loading.value = false }
}
function search() {
  applied.value = {...filters}
  page.value = 1
  load()
}
function reset() {
  for (const key in filters) filters[key] = ''
  search()
}
async function view(hit) {
  const {module,id}=hit
  try {
    const snapshot = C.schemas[module].workflow ? null
      : await api('/api/search/detail?' + new URLSearchParams({module,id}))
    openDocument('view',module,{id},{recordId:id,snapshot})
  } catch(error) { ElMessage.error(error.message) }
}
onMounted(load)
</script>

<template>
  <section class="list-page business-search" v-loading="loading">
    <form @submit.prevent="search">
      <div class="search-field">
        <el-input v-model.trim="filters.keyword" aria-label="搜索业务记录" placeholder="输入采购单号、物资名称、工单标题、合同名称或资料标题" maxlength="80" clearable>
          <template #prefix><el-icon><Search /></el-icon></template>
        </el-input>
        <el-button type="primary" native-type="submit">搜索</el-button>
      </div>
      <div class="filter-bar">
        <div class="filter-item"><label>业务类型</label>
          <el-select v-model="filters.module" clearable filterable placeholder="全部业务" @change="filters.projectId=''">
            <el-option v-for="key in modules" :key="key" :label="menuTitles[key]" :value="key"/>
          </el-select>
        </div>
        <div class="filter-item"><label>所属项目</label>
          <el-select v-model="filters.projectId" clearable filterable placeholder="全部项目">
            <el-option v-for="project in projects" :key="project.id" :label="project.name" :value="project.id"/>
          </el-select>
        </div>
        <div class="filter-item"><label for="search-period">业务月份</label>
          <input v-model="filters.month" class="filter-control" type="month" id="search-period"/>
        </div>
        <div class="filter-item"><label>状态</label>
          <el-select v-model="filters.status" clearable filterable allow-create placeholder="全部状态">
            <el-option v-for="status in ['草稿','待审批','已审批','已驳回','待派单','处理中','已完成','已关闭','待整改','未缴','部分缴纳','已缴清']"
              :key="status" :value="status" :label="status"/>
          </el-select>
        </div>
        <el-button @click="reset">重置</el-button>
      </div>
    </form>
    <div class="results-info">
      <span>{{ truncated ? '仅展示部分匹配，请缩小查询范围' : '按业务月份由近到远排列' }}</span>
      <span>{{engine}}</span>
    </div>
    <div class="results">
      <button v-for="hit in hits" :key="hit.module+hit.id" @click="view(hit)">
        <span class="type">{{menuTitles[hit.module]}}</span>
        <span class="result-name">
          <strong>{{hit.title || hit.code || menuTitles[hit.module]}}</strong>
          <small>{{ [projectName(hit.projectId),hit.category,hit.code!==hit.title?hit.code:''].filter(Boolean).join('　·　') }}</small>
        </span>
        <span>{{hit.period}}</span><span>{{hit.status}}</span><el-icon><ArrowRight/></el-icon>
      </button>
      <p v-if="!hits.length && !loading" class="mobile-empty">暂无匹配记录，请尝试其他关键词或筛选条件</p>
    </div>
    <pager-bar v-model:page="page" v-model:size="size" :total="total" @change="load"/>
  </section>
</template>

<style scoped>
.search-field,.results-info {display:flex; gap:12px; margin:0 var(--gutter) 16px; align-items:center}
.search-field :deep(.el-input__wrapper) {min-height:44px}
.search-field .el-button {height:44px;padding:0 24px}
.results-info {justify-content:space-between;color:var(--muted);font-size:13px;margin-bottom:8px}
.results {margin:0 var(--gutter);flex:1 0 165px;overflow:auto}
.results button {display:grid; width:100%; align-items:center; grid-template-columns:130px 1fr 92px 75px 20px; gap:10px; border-top:1px solid var(--line); padding:14px 10px; text-align:left}
.results button:hover {background:var(--soft)}
.result-name {display:grid;gap:5px;min-width:0;overflow-wrap:anywhere}
.result-name strong {font-weight:550;font-size:15px}
small,.type {color:var(--muted); font-size:13px}
@media(max-width:720px){.results button{grid-template-columns:1fr auto auto;padding-inline:0}.result-name{grid-column:1/-1;grid-row:2}.results button i{display:none}.search-field .el-button{padding:0 14px}}
</style>
