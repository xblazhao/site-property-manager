<script>
import { ref, reactive, computed, watch, onMounted, onBeforeUnmount } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { C } from '@/domain'
import { state, money, api, serverDate, isAdmin, canView, projectName, projectBranch, visibleMenus, openPage, openDocument, refreshBootstrap } from '@/domain/workspace'

export default {
  name: 'TodoPage',
  props: { forcedBox: { type: String, default: 'todo' } },
  setup(props) {
    const audit = computed(() => props.forcedBox === 'history');
    const shortcuts = computed(() => {
      const flat = items => items.flatMap(item => item.children ? flat(item.children) : [item]);
      return flat(visibleMenus()).filter(item => item.key !== 'todo' && item.key !== 'propertyDashboard');
    });
    const box = ref(props.forcedBox === 'todo' ? state.todoBox : props.forcedBox);
    const showApprovals = computed(() => audit.value || isAdmin() || shortcuts.value.some(item => C.schemas[item.key]?.workflow));
    const tasks = ref([]);
    const openQueue = task => {
      state.drill = task;
      openPage(task.key);
    };
    const loadQueue = async () => {
      const checks = [
        { key:'workOrders',status:'未关闭',label:'未关闭工单',query:'in_status=待派单,处理中,已完成' },
        { key:'inspections',status:'待整改',label:'待整改巡检',query:'status=待整改' },
        { key:'propertyFees',status:'未缴',label:'未缴账单',query:'status=未缴' },
        { key:'propertyFees',status:'部分缴纳',label:'部分缴纳',query:'status=部分缴纳' }
      ].filter(task => canView(task.key));
      try {
        tasks.value = await Promise.all(checks.map(async task => ({
          ...task, count:(await api('/api/records?module=' + task.key + '&size=1&' + task.query)).total
        })));
      } catch (error) { ElMessage.error(error.message); }
    };
    if (!isAdmin() && !audit.value) onMounted(loadQueue);
    const emptyFilters = { keyword: '', flowName: '', version: '', billNo: '', projectId: '', branch: '' };
    const filters = reactive({ ...emptyFilters });
    const projects = computed(() => (state.data.projects || []).filter(project =>
      !filters.branch || (project.parentName || project.branch) === filters.branch));
    const branches = computed(() => [...new Set((state.data.projects || []).map(project =>
      project.parentName || project.branch).filter(Boolean))]);
    const parentName = id => state.data.projects?.find(project => project.id === id)?.parentName || projectBranch(id) || '公司总部';
    const changeBranch = () => {
      if (!projects.value.some(project => project.id === filters.projectId)) filters.projectId = '';
    };
    const rows = ref([]);
    const page = ref(1), size = ref(20), sort = ref('createdAt:desc');
    const selected = ref([]);
    const availableFlows = ref([]);
    const flowVersions = ref([]);
    const versions = computed(() => [...new Set(flowVersions.value.filter(item =>
      !filters.flowName || item.flowName === filters.flowName).map(item => item.version).filter(Boolean))]);
    const batchRunning = ref(false);
    const elapsed = (start, end) => {
      if (!start || !end) return '';
      const minutes = Math.floor((Date.parse(end.replace(' ', 'T')) - Date.parse(start.replace(' ', 'T'))) / 60000);
      if (!Number.isFinite(minutes) || minutes < 0) return '';
      return (minutes >= 60 ? Math.floor(minutes / 60) + '小时' : '') + minutes % 60 + '分钟';
    };
    const formatApproval = row => {
      const last = row.history?.[row.history.length - 1];
      const finished = row.status !== '待审批';
      const completedAt = last?.createdAt || (finished && row.updatedAt) || '';
      const assigned = state.data.userDirectory?.find(user => user.username === row.currentApprover);
      return {
        ...row,
        branch: parentName(row.projectId),
        project: projectName(row.projectId),
        assigned: assigned?.name || row.approverName || row.currentApprover || '',
        actualApprover: last?.approverName || row.approver || '',
        completedAt,
        elapsed: elapsed(row.createdAt, completedAt),
        comment: last?.comment || row.comment
      };
    };
    const visibleRows = computed(() => {
      const ordered = [...rows.value].sort((left, right) => String(right.createdAt || '').localeCompare(String(left.createdAt || '')));
      if (sort.value === 'createdAt:asc') ordered.reverse();
      return ordered.slice((page.value - 1) * size.value, page.value * size.value);
    });
    let requestId = 0;
    const load = async (restorePage = 1) => {
      const request = ++requestId;
      try {
        const [data, definitions] = await Promise.all([
          api(`/api/todos?box=${box.value}`),
          audit.value ? api('/api/workflow-definitions') : []
        ]);
        if (request !== requestId) return;
        const records = data.map(formatApproval);
        flowVersions.value = [...definitions, ...records].map(({ flowName, version }) => ({ flowName, version }));
        availableFlows.value = [...new Set(flowVersions.value.map(item => item.flowName).filter(Boolean))];
        const keyword = filters.keyword.trim().toLowerCase();
        rows.value = records.filter(row => (!filters.projectId || row.projectId === filters.projectId)
          && (!filters.flowName || row.flowName === filters.flowName)
          && (!filters.version || row.version === filters.version)
          && (!filters.billNo || String(row.billNo || '').includes(filters.billNo.trim()))
          && (!filters.branch || row.branch === filters.branch)
          && (!keyword || Object.values(row).some(value => String(value).toLowerCase().includes(keyword))));
        page.value = Math.min(Number.isSafeInteger(restorePage) ? restorePage : 1, Math.max(1,Math.ceil(rows.value.length / size.value)))
        selected.value = [];
      } catch (error) {
        if (request !== requestId) return;
        rows.value = [];
        ElMessage.error(error.message);
      }
    };
    const view = (row, editable = false) => openDocument('view', row.module, row, { recordId: row.recordId, approvalId: row.id, editable });
    // 批量通过 / 批量驳回 / 批量选择性驳回（逐条填写驳回意见）
    const batch = async (action, selective = false) => {
      const tasks = selected.value.filter(row => row.canApprove);
      if (!tasks.length) return ElMessage.warning('请选择您有权审批的待办任务');
      const comments = new Map();
      if (action === 'reject' && selective) {
        for (const row of tasks) {
          try {
            const result = await ElMessageBox.prompt(`请输入 ${row.flowName}（${row.billNo || row.title || ''}）的驳回意见`, '选择性驳回',
              { inputPattern: /\S/, inputErrorMessage: '请填写驳回意见', distinguishCancelAndClose: true });
            comments.set(row.id, result.value);
          } catch (reason) { if (reason === 'cancel') continue; return; }
        }
        if (!comments.size) return;
      } else if (action === 'reject') {
        try {
          const result = await ElMessageBox.prompt('请输入所选单据的驳回意见', '批量驳回', { inputPattern: /\S/, inputErrorMessage: '请填写驳回意见' });
          tasks.forEach(row => comments.set(row.id, result.value));
        } catch { return; }
      } else tasks.forEach(row => comments.set(row.id, '批量通过'));
      batchRunning.value = true;
      let passed = 0, errorMessage = '';
      try {
        for (const row of tasks) {
          if (!comments.has(row.id)) continue;
          try {
            await api(`/api/approvals/${row.id}`, { method: 'POST', body: JSON.stringify({ action, comment: comments.get(row.id) }) });
            passed++;
          } catch (error) { errorMessage ||= error.message; }
        }
        const failed = comments.size - passed;
        if (failed) ElMessage.warning(`成功 ${passed} 条，失败 ${failed} 条。 ${errorMessage}`);
        else ElMessage.success(`已处理 ${passed} 条单据`);
        await refreshBootstrap();
        await load();
      } catch (error) { ElMessage.error(error.message); }
      finally { batchRunning.value = false; }
    };
    const reset = () => { Object.assign(filters, emptyFilters); load(); };
    watch(() => props.forcedBox, value => { box.value = value === 'todo' ? state.todoBox : value; });
    const tab = state.tabs.find(tab => tab.key === (audit.value ? 'approvalRecords' : 'todo'))
    onBeforeUnmount(() => {
      requestId++
      if (tab) tab.approvalQuery = {box:box.value, filters:{...filters}, page:page.value, size:size.value, sort:sort.value}
    })
    watch([box, audit], ([value], previous) => {
      if (props.forcedBox === 'todo') state.todoBox = value;
      rows.value = [];
      selected.value = [];
      const saved = tab?.approvalQuery
      if (!previous?.length && saved?.box === value) {
        Object.assign(filters,saved.filters)
        size.value = saved.size
        sort.value = saved.sort
        load(saved.page)
      } else reset()
    }, { immediate: true });

    return { money, tasks, openQueue, showApprovals, shortcuts, openPage, isAdmin, state, box, audit, versions, filters, rows, selected, page, size, sort, visibleRows, batchRunning, projects, changeBranch,
      availableFlows, branches, load, view, batch, reset, serverDate };
  },
}
</script>

<template>
  <section class="list-page todo-page" v-loading="state.loading">
    <div v-if="tasks.length" class="job-queue">
      <button v-for="task in tasks" :key="task.label" @click="openQueue(task)">
        <span>{{task.label}}</span><strong>{{task.count}}</strong><el-icon><ArrowRight /></el-icon>
      </button>
    </div>
    <div v-if="!audit && !isAdmin()" class="job-launch">
      <button v-for="item in shortcuts" :key="item.key" @click="openPage(item.key)">{{ item.title }}<el-icon><ArrowRight /></el-icon></button>
      <span v-if="!shortcuts.length">尚未开通业务岗位，请联系所属组织的账号管理员。</span>
    </div>
    <template v-if="showApprovals">
    <el-tabs v-if="!audit" v-model="box" class="box-tabs">
      <el-tab-pane label="待办" name="todo" /><el-tab-pane label="已办" name="done" /><el-tab-pane label="历史" name="history" />
    </el-tabs>
    <form class="filter-bar" @submit.prevent="load">
      <div v-if="!audit" class="filter-item"><label for="todo-keyword">关键词</label><el-input id="todo-keyword" v-model="filters.keyword" placeholder="请输入关联信息" clearable /></div>
      <div class="filter-item"><label>流程</label><el-select v-model="filters.flowName" placeholder="请选择流程" clearable filterable @change="filters.version = ''"><el-option v-for="name in availableFlows" :key="name" :value="name" :label="name" /></el-select></div>
      <div v-if="audit" class="filter-item"><label>版本号</label><el-select v-model="filters.version" placeholder="请选择版本号" clearable filterable><el-option v-for="version in versions" :key="version" :value="version" :label="String(version)" /></el-select></div>
      <div class="filter-item"><label for="todo-bill">数据编号</label><el-input id="todo-bill" v-model="filters.billNo" clearable /></div>
      <div class="filter-item"><label>上级机构</label><el-select v-model="filters.branch" placeholder="请选择" clearable filterable @change="changeBranch"><el-option v-for="name in branches" :key="name" :value="name" :label="name" /></el-select></div>
      <div class="filter-item"><label>所属项目</label><el-select v-model="filters.projectId" placeholder="请选择" clearable filterable><el-option v-for="project in projects" :key="project.id" :value="project.id" :label="project.name" /></el-select></div>
      <div class="filter-actions">
        <el-button native-type="submit" type="primary"><i class="fas fa-search"></i>搜索</el-button>
        <el-button @click="reset"><i class="fas fa-redo"></i>重置</el-button>
      </div>
    </form>
    <div v-if="box === 'todo' && selected.length" class="table-toolbar">
      <el-button class="btn-pass" :disabled="batchRunning" @click="batch('pass')"><i class="fas fa-check"></i>批量通过</el-button>
      <el-button class="btn-reject" :disabled="batchRunning" @click="batch('reject')"><i class="fas fa-times"></i>批量驳回</el-button>
      <el-button class="btn-reject" :disabled="batchRunning" @click="batch('reject', true)"><i class="fas fa-times"></i>批量选择性驳回</el-button>
    </div>
    <div class="table-wrap" :class="{ 'empty-table': !visibleRows.length }">
      <el-table :empty-text="box === 'todo' ? '当前没有待办事项' : '暂无记录'" :key="box" :data="visibleRows" row-key="id" class="enterprise-table" height="100%" @selection-change="selected = $event">
        <el-table-column v-if="box==='todo'" type="selection" width="40" :selectable="row => row.canApprove" />
        <el-table-column type="index" label="序号" width="60" :index="index => (page - 1) * size + index + 1" />
        <el-table-column label="流程名称" width="160"><template #default="{ row }"><el-button class="table-link" type="primary" link @click="view(row)">{{ row.flowName }}</el-button></template></el-table-column>
        <el-table-column v-if="audit" prop="version" label="版本号" width="80" />
        <el-table-column prop="billNo" label="单据编号" width="150" />
        <el-table-column label="单据金额" width="115" align="right"><template #default="{row}">{{row.amount ? money(row.amount) : '—'}}</template></el-table-column>
        <el-table-column prop="branch" label="上级机构" width="120" />
        <el-table-column prop="project" label="所属项目" width="120" />
        <el-table-column prop="title" label="标题/备注" min-width="180" />
        <el-table-column prop="currentNode" label="流程节点" width="180" />
        <el-table-column prop="assigned" label="节点审批人" width="120" />
        <el-table-column prop="createdAt" label="接收时间" width="140" />
        <template v-if="box !== 'todo'">
          <el-table-column prop="actualApprover" label="实际审批人" width="120" />
          <el-table-column prop="completedAt" label="审批时间" width="140" />
          <el-table-column prop="elapsed" label="耗时" width="120" />
          <el-table-column prop="comment" label="审批意见" width="280" />
        </template>
        <el-table-column prop="status" label="审批状态" width="110"><template #default="{row}"><span class="state-tag">{{row.status}}</span></template></el-table-column>
        <el-table-column label="操作" fixed="right" :width="box === 'todo' ? 75 : 60">
          <template #default="{ row }">
            <el-button v-if="box === 'todo' && row.canApprove" link type="success" @click="view(row, true)"><i class="fas fa-clipboard-check"></i>审核</el-button>
            <el-button v-else link type="primary" @click="view(row)">查看</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>
    <pager-bar v-model:page="page" v-model:size="size" v-model:sort="sort" :total="rows.length"
      sort-placeholder="创建时间倒序" :sort-options="[{ value: 'createdAt:desc', label: '创建时间倒序' }, { value: 'createdAt:asc', label: '创建时间正序' }]" />
    </template>
  </section>
</template>
