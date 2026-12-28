<script>
import { ref, reactive, computed, onMounted, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { state, api, menuTitles, openPage, openDocument, closeTab } from '@/domain/workspace'
import * as Excel from '@/utils/excel'

export default {
  name: 'WorkflowPage',
  props: { editorTab: { type: Object, default: null }, schemaKey: String },
  setup(props) {
    const endpoint = '/api/workflow-definitions';
    const flows = ref([]), selected = ref([]), flow = ref(null);
    const page = ref(1), size = ref(20), sort = ref(''), busy = ref(false);
    const empty = { flowName: '', flowCode: '', version: '', enabled: '' };
    const filters = reactive({ ...empty }), applied = ref({ ...empty });
    const form = reactive({ flowName: '', flowCode: '', version: '', page: '', module: '', ...props.editorTab?.row });
    if (props.editorTab) {
      const initial = JSON.stringify(form)
      watch(form, () => { props.editorTab.dirty = JSON.stringify(form) !== initial })
      watch(busy, value => { props.editorTab.saving = value }, {flush:'sync'})
    }
    const columns = [
      ['flowName', '流程名称', 149], ['flowCode', '流程编码', 170], ['page', '审批页面', 246],
      ['version', '版本号', 80], ['published', '已发布', 80], ['updatedAt', '更新时间', 139]
    ];
    const sortOptions = columns.flatMap(([key, label]) => [
      { value: key + ':asc', label: label + '升序' }, { value: key + ':desc', label: label + '降序' }
    ]);
    const load = async () => {
      try {
        const result = await api(endpoint);
        flows.value = result.map(row => ({ ...row, published: Number(row.enabled) ? '是' : '否' }));
        selected.value = [];
      } catch (error) { ElMessage.error(error.message); }
    };
    onMounted(load);
    const modules = computed(() => [...new Set(flows.value.map(row => row.module))]);
    const filtered = computed(() => {
      const query = applied.value;
      const matches = flows.value.filter(row =>
        row.flowName.toLowerCase().includes(query.flowName.trim().toLowerCase())
        && row.flowCode.toLowerCase().includes(query.flowCode.trim().toLowerCase())
        && (!query.version || String(row.version) === query.version.trim())
        && (!query.enabled || row.published === query.enabled));
      if (sort.value) {
        const [key, order] = sort.value.split(':');
        const compare = new Intl.Collator('zh-CN', { numeric: true });
        matches.sort((a, b) => (order === 'asc' ? 1 : -1) * compare.compare(a[key] ?? '', b[key] ?? ''));
      }
      return matches;
    });
    const visible = computed(() => filtered.value.slice((page.value - 1) * size.value, page.value * size.value));
    const search = () => { applied.value = { ...filters }; page.value = 1; };
    const reset = () => { Object.assign(filters, empty); search(); };
    const nodes = computed(() => [
      { nodeName: '发起', assigneeName: '业务发起人', status: '已配置' },
      ...(flow.value?.nodes || []).map(node => ({
        nodeName: node.nodeName, assigneeName: node.approverValue,
        status: node.timeLimitHours ? `限时 ${node.timeLimitHours} 小时` : '已配置'
      })),
      { nodeName: '流程完成', status: '已配置' }
    ]);
    const openNodes = row => {
      state.workflowFilter = row.flowName;
      state.workflowVersion = row.version;
      openPage('workflowNodes');
    };
    const editable = row => !Number(row.enabled) && !row.publishedAt;
    const edit = (row, copy = false) => {
      if (copy) {
        const maxVersion = Math.max(...flows.value.filter(item => item.module === row.module).map(item => Number(item.version)));
        row = { flowName: row.flowName, flowCode: row.flowCode, page: row.page, module: row.module, version: maxVersion + 1, copyFrom: row.id };
      }
      if (!row?.id && state.tabs.some(tab => tab.key === 'edit/workflowFlow/new')) {
        ElMessage.warning('请先保存或关闭当前新增流程图');
        return;
      }
      openDocument('edit', 'workflowFlow', row);
    };
    const payload = values => {
      const { id, copyFrom, flowName, flowCode, page, module, version } = values;
      if (!flowName?.trim() || !flowCode?.trim()) throw new Error('请填写流程名称和流程编码');
      if (!modules.value.includes(module)) throw new Error('请选择审批页面对应的业务模块');
      if (!Number.isSafeInteger(Number(version)) || Number(version) < 1) throw new Error('版本号必须为正整数');
      return { id, copyFrom, flowName: flowName.trim(), flowCode: flowCode.trim(), page: (page || '').trim(), module, version: Number(version) };
    };
    const save = async () => {
      if (busy.value) return;
      busy.value = true;
      try {
        await api(endpoint, { method: 'POST', body: JSON.stringify(payload(form)) });
        ElMessage.success('流程图已保存为草稿');
        props.editorTab.dirty = false
        busy.value = false
        closeTab(props.editorTab.key);
      } catch (error) { ElMessage.error(error.message); }
      finally { busy.value = false; }
    };
    const publish = async row => {
      try {
        await ElMessageBox.confirm(`确定发布“${row.flowName}”版本 ${row.version}？发布后新单据将使用此版本。`, '发布流程图');
        await api(endpoint + '/' + encodeURIComponent(row.id) + '/publish', { method: 'POST' });
        ElMessage.success('流程图已发布');
        page.value = 1;
        await load();
      } catch (error) { if (error?.message) ElMessage.error(error.message); }
    };
    const remove = async () => {
      const drafts = selected.value.filter(editable);
      if (!drafts.length) return ElMessage.warning('请选择未发布的草稿');
      try { await ElMessageBox.confirm('确认删除选中的 ' + drafts.length + ' 个流程草稿？', '删除流程图', { type: 'warning' }); }
      catch { return; }
      try {
        for (const row of drafts) await api(endpoint + '/' + encodeURIComponent(row.id), { method: 'DELETE' });
        ElMessage.success('已删除 ' + drafts.length + ' 个流程草稿');
      } catch (error) { ElMessage.error(error.message); }
      finally { page.value = 1; await load(); }
    };
    const print = () => {
      document.body.classList.add('print-workflow');
      try { window.print(); } finally { document.body.classList.remove('print-workflow'); }
    };
    const exportExcel = () => {
      const records = selected.value.length ? selected.value : filtered.value;
      const headers = ['序号', ...columns.map(col => col[1]), '模块'];
      const body = records.map((row, i) => [i + 1, ...columns.map(col => row[col[0]] ?? ''), row.module]);
      const link = document.createElement('a');
      link.href = URL.createObjectURL(Excel.writeXlsx('流程图', headers, body));
      link.download = '流程图.xlsx';
      link.click();
      setTimeout(() => URL.revokeObjectURL(link.href), 2000);
    };
    const importExcel = async event => {
      const file = event.target.files?.[0];
      if (!file) return;
      event.target.value = '';
      let count = 0;
      try {
        const [headers, ...records] = await Excel.readSheet(file);
        if (!records.length) throw new Error('没有可导入的流程');
        const fieldKeys = new Map([...columns.map(([key, label]) => [label, key]), ['模块', 'module']]);
        const keys = headers.map(name => fieldKeys.get(String(name).trim()));
        const drafts = records.map((values, index) => {
          const row = {};
          keys.forEach((key, i) => { if (key) row[key] = String(values[i] ?? '').trim(); });
          if (!row.module) row.module = flows.value.find(item => item.flowCode === row.flowCode)?.module;
          try { return payload(row); }
          catch (error) { throw new Error('第 ' + (index + 2) + ' 行，' + error.message); }
        });
        for (const draft of drafts) {
          await api(endpoint, { method: 'POST', body: JSON.stringify(draft) });
          count++;
        }
        ElMessage.success('已导入 ' + count + ' 个流程草稿');
      } catch (error) { ElMessage.error('已导入 ' + count + ' 条，' + error.message); }
      finally { if (count) { reset(); await load(); } }
    };
    return { state, menuTitles, columns, sortOptions, form, filters, search, reset, visible, filtered, selected, page, size,
      sort, flow, nodes, openNodes, editable, modules, edit, save, closeTab, publish, remove, print, exportExcel, importExcel, busy };
  },
}
</script>

<template>
  <section v-if="!editorTab" class="list-page workflow-list" v-loading="state.loading">
    <form class="filter-bar" @submit.prevent="search">
      <div class="filter-item"><label for="wf-name">流程名称</label><el-input id="wf-name" v-model="filters.flowName" placeholder="请输入流程名称" clearable /></div>
      <div class="filter-item"><label for="wf-code">流程编码</label><el-input id="wf-code" v-model="filters.flowCode" placeholder="请输入流程编码" clearable /></div>
      <div class="filter-item"><label for="wf-version">版本号</label><el-input id="wf-version" v-model="filters.version" placeholder="请输入版本号" clearable /></div>
      <div class="filter-item"><label for="wf-published">已发布</label><select id="wf-published" v-model="filters.enabled" class="filter-control">
        <option value="">不限</option><option>否</option><option>是</option>
      </select></div>
      <div class="filter-actions">
        <el-button native-type="submit" type="primary"><i class="fas fa-search"></i>搜索</el-button>
        <el-button @click="reset"><i class="fas fa-redo"></i>重置</el-button>
      </div>
    </form>
    <div class="table-toolbar">
      <el-button class="btn-add" @click="edit(null)"><i class="fas fa-plus"></i>新增</el-button>
      <el-button class="btn-delete" @click="remove"><i class="fas fa-trash"></i>删除</el-button>
      <el-button class="btn-export" @click="exportExcel"><i class="fas fa-file-export"></i>导出Excel</el-button>
      <el-button class="btn-import" @click="$refs.sheet.click()"><i class="fas fa-file-import"></i>导入Excel</el-button>
      <input ref="sheet" type="file" hidden accept=".xlsx,.csv" @change="importExcel">
    </div>
    <div class="table-wrap" :class="{ 'empty-table': !visible.length }">
      <el-table :data="visible" row-key="id" class="enterprise-table" height="100%" @selection-change="selected = $event">
        <el-table-column type="selection" width="40" />
        <el-table-column type="index" label="序号" width="60" :index="index => (page - 1) * size + index + 1" />
        <el-table-column v-for="col in columns" :key="col[0]" :prop="col[0]" :label="col[1]" :min-width="col[2]" />
        <el-table-column label="操作" fixed="right" width="260">
          <template #default="{ row }">
            <el-button v-if="editable(row)" link type="primary" @click="edit(row)"><i class="fas fa-edit"></i>编辑</el-button>
            <el-button v-if="editable(row)" link type="primary" @click="publish(row)"><i class="fas fa-upload"></i>发布</el-button>
            <el-button link type="primary" @click="edit(row, true)"><i class="fas fa-clone"></i>复制</el-button>
            <el-button link type="primary" @click="openNodes(row)"><i class="fas fa-sitemap"></i>节点</el-button>
            <el-button link type="primary" @click="flow = row"><i class="fas fa-info-circle"></i>详情</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>
    <pager-bar v-model:page="page" v-model:size="size" v-model:sort="sort" :total="filtered.length" :sort-options="sortOptions" />
    <el-dialog :model-value="!!flow" @close="flow = null" :title="flow?.flowName" class="diagram-dialog"
      width="min(600px, calc(100vw - 32px))" align-center append-to-body>
      <approval-diagram :nodes="nodes" />
    </el-dialog>
  </section>
  <form v-else class="workspace-document approval-document workflow-editor" @submit.prevent="save" v-loading="busy">
    <div class="document-body ro-grid">
      <div class="ro-item"><label class="required" for="edit-wf-name">流程名称:</label><el-input id="edit-wf-name" v-model.trim="form.flowName" maxlength="160" placeholder="请输入" /></div>
      <div class="ro-item"><label class="required" for="edit-wf-code">流程编码:</label><el-input id="edit-wf-code" v-model.trim="form.flowCode" maxlength="80" placeholder="请输入" /></div>
      <div class="ro-item"><label for="edit-wf-page">审批页面</label>
        <el-input v-if="form.id || form.copyFrom" id="edit-wf-page" v-model.trim="form.page" maxlength="255" placeholder="请输入" />
        <el-select v-else id="edit-wf-page" v-model="form.module" filterable placeholder="请输入" @change="form.page = menuTitles[form.module] || form.module">
          <el-option v-for="key in modules" :key="key" :label="menuTitles[key] || key" :value="key" />
        </el-select>
      </div>
      <div class="ro-item"><label class="required" for="edit-wf-version">版本号:</label>
        <el-input id="edit-wf-version" v-model="form.version" inputmode="numeric" placeholder="请输入，发布时须大于同编码已有版本" />
      </div>
      <div class="ro-item full-field"><label>已发布</label><div class="ro-value">否（未发布）</div></div>
    </div>
    <footer class="document-footer">
      <el-button native-type="submit" type="primary" class="btn-lg" :loading="busy">保存流程</el-button>
      <el-button class="btn-print btn-lg" @click="print">打印</el-button>
      <el-button class="btn-back btn-lg" @click="closeTab(editorTab.key)">返回</el-button>
    </footer>
  </form>
</template>
