(() => {
  const C = window.WuyeConfig;
  const { createApp, reactive, ref, computed, watch, onMounted, onBeforeUnmount, nextTick } = Vue;
  const { ElMessage, ElMessageBox } = ElementPlus;

  const state = reactive({
    token: sessionStorage.getItem('wuye_token') || '',
    user: null,
    data: {},
    tabs: [{ key: 'todo', title: '待办中心' }],
    active: 'todo',
    todoBox: 'todo',
    collapsed: window.innerWidth <= 720,
    loading: 0,
    passwordDialog: false
  });

  const client = axios.create({ timeout: 30000 });
  client.interceptors.request.use(config => {
    if (state.token) config.headers.Authorization = `Bearer ${state.token}`;
    return config;
  });
  client.interceptors.response.use(
    response => response.data,
    error => {
      const data = error.response?.data;
      if (error.response?.status === 401 && !String(error.config?.url || '').includes('/login')) {
        showLogin();
      }
      return Promise.reject(new Error(data?.error || data?.message || `请求失败（${error.response?.status || '网络异常'}）`));
    }
  );

  const withLoading = async action => {
    state.loading++;
    try { return await action(); }
    finally { state.loading = Math.max(0, state.loading - 1); }
  };
  const api = (url, options = {}) => withLoading(async () => {
    try {
      return await client.request({ url, method: options.method || 'GET', data: options.body, responseType: options.responseType || 'json' });
    } catch (error) {
      if (error.response?.data instanceof Blob) error.message = '请求返回内容无法解析';
      throw error;
    }
  });

  const num = value => Number(value || 0);
  const esc = value => String(value ?? '').replace(/[&<>'"]/g, char => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', "'": '&#39;', '"': '&quot;' }[char]));
  const money = value => num(value).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
  const serverDate = () => String(state.data.serverTime || new Date().toISOString()).slice(0, 10);
  const serverMonth = () => serverDate().slice(0, 7);
  const isAdmin = () => state.user?.role === 'ADMIN';
  const canView = key => state.data.allowedModules?.includes(key) ?? (key === 'todo' || isAdmin());
  const referenceSources = {
    project: 'projects', supplier: 'suppliers', employee: 'employees', account: 'accounts',
    purchase: 'purchases', organization: 'organizations', role: 'roleDirectory', userAccount: 'userDirectory'
  };
  const menuTitles = {};
  const registerMenuTitles = items => items.forEach(item => {
    if (item.children) registerMenuTitles(item.children);
    else menuTitles[item.key] = item.title;
  });
  registerMenuTitles(C.menus);

  const projectName = id => state.data.projects?.find(item => item.id === id)?.name || id || '全公司';
  const relationName = (type, id) => {
    const source = referenceSources[type];
    const row = (state.data[source] || []).find(item => item.id === id);
    if (!row) return id || '';
    return row.name || row.accountName || row.orderNo || row.materialName || id;
  };
  const statusType = status => ({
    '已审批': 'success', '已通过': 'success', '已签订': 'success', '已缴清': 'success', '正常': 'success',
    '启用': 'success', '在职': 'success', '合作中': 'success', '在建': 'success', '已确认': 'success', '已同步': 'success',
    '待审批': 'warning', '审批中': 'warning', '部分缴纳': 'warning', '未收货': 'warning', '待核对': 'warning', '待签订': 'warning',
    '已驳回': 'danger', '停用': 'danger', '离职': 'danger', '停工': 'danger', '已过期': 'danger', '淘汰': 'danger'
  }[status] || 'info');
  const isMoneyField = field => field.money || (field.type === 'number' && /amount|income|cost|price|balance|profit|saving|cap|salary|budget|deposit|payable|received|arrears/i.test(field.key));
  const displayText = (row, field) => {
    const value = row?.[field.key];
    if (field.type === 'moduleName') return menuTitles[value] || value || '—';
    if (field.key === 'parentId' && row?.parentName && row.parentName !== '—') return row.parentName;
    if (value == null || value === '') return '—';
    if (field.type in referenceSources) return relationName(field.type, value);
    if (field.key === 'projectId') return projectName(value);
    if (isMoneyField(field)) return money(value);
    return String(value);
  };
  const isStatusValue = value => statusType(value) !== 'info' || ['草稿', '未提交', '争议审议中'].includes(value);

  const legacyMenus = C.legacy.map(key => ({ key, title: C.schemas[key].title, route: key }));
  registerMenuTitles(legacyMenus);
  const menuRoutes = new Map();
  const addRoutes = items => items.forEach(item => item.children ? addRoutes(item.children) : menuRoutes.set(item.route, item));
  addRoutes([...C.menus, ...legacyMenus]);
  const systemName = document.title;
  const projectBranch = id => state.data.projects?.find(item => item.id === id)?.branch || '';
  const branchNames = () => [...new Set((state.data.organizations || []).filter(row => row.type === '分公司').map(row => row.name)
    .concat((state.data.projects || []).map(row => row.branch)).filter(Boolean))];

  // 分页条：« 页码 » 跳转到第 [ ] 页 [跳转] 每页 [20] 条 共 N 条 [排序]
  const PagerBar = {
    name: 'PagerBar',
    props: { total: { type: Number, default: 0 }, page: { type: Number, default: 1 }, size: { type: Number, default: 20 },
      sort: { type: String, default: '' }, sortOptions: { type: Array, default: () => [] }, sortPlaceholder: { type: String, default: '选择排序字段' } },
    emits: ['update:page', 'update:size', 'update:sort', 'change'],
    setup(props, { emit }) {
      const jump = ref(props.page);
      watch(() => props.page, value => { jump.value = value; });
      const pages = computed(() => Math.ceil(props.total / props.size));
      const visible = computed(() => {
        const start = Math.max(1, Math.min(props.page - 2, pages.value - 4));
        return Array.from({ length: Math.min(5, pages.value) }, (_, index) => start + index);
      });
      const go = target => {
        const next = Math.max(1, Math.min(pages.value, Math.floor(Number(target)) || 1));
        jump.value = next;
        if (next !== props.page) { emit('update:page', next); emit('change'); }
      };
      const changeSize = value => { emit('update:size', Number(value)); emit('update:page', 1); emit('change'); };
      const changeSort = value => { emit('update:sort', value || ''); emit('update:page', 1); emit('change'); };
      return { jump, pages, visible, go, changeSize, changeSort };
    },
    template: `
      <div class="pager-bar">
        <button type="button" class="pager-box" :disabled="page <= 1" aria-label="上一页" @click="go(page - 1)">«</button>
        <div class="pager-numbers"><button v-for="number in visible" :key="number" type="button" class="pager-box" :class="{ active: number === page }" @click="go(number)">{{ number }}</button></div>
        <button type="button" class="pager-box" :disabled="page >= pages" aria-label="下一页" @click="go(page + 1)">»</button>
        <span class="pager-text jump-label">跳转到第</span>
        <input v-model="jump" class="pager-input" type="number" min="1" :max="pages" aria-label="跳转页码" @keyup.enter="go(jump)">
        <span class="pager-text">页</span>
        <button type="button" class="pager-jump" @click="go(jump)">跳转</button>
        <span class="pager-text size-label">每页</span>
        <select class="pager-size" :value="size" aria-label="每页条数" @change="changeSize($event.target.value)">
          <option v-for="option in [10, 20, 50, 100]" :key="option" :value="option">{{ option }}</option>
        </select>
        <span class="pager-text">条</span>
        <span class="pager-text total">共 <span>{{ total }}</span> 条</span>
        <el-select v-if="sortOptions.length" :model-value="sort || undefined" class="pager-sort" :placeholder="sortPlaceholder" clearable @change="changeSort">
          <el-option v-for="option in sortOptions" :key="option.value" :label="option.label" :value="option.value" />
        </el-select>
      </div>
    `
  };

  const findMenu = key => {
    let found = null;
    const walk = items => items.forEach(entry => {
      if (entry.key === key) found = entry;
      if (entry.children) walk(entry.children);
    });
    walk([...visibleMenus(), ...legacyMenus.filter(item => canView(item.key))]);
    return found;
  };
  const visibleMenus = () => {
    const walk = items => items.filter(item => !item.admin || isAdmin())
      .map(item => item.children ? { ...item, children: walk(item.children) } : item)
      .filter(item => item.children ? item.children.length : canView(item.key));
    return walk(C.menus);
  };
  const openPage = key => {
    const menu = findMenu(key);
    if (!menu) return;
    if (!state.tabs.some(tab => tab.key === key)) {
      if (state.tabs.length >= 15) return ElMessage.warning('最多打开15个标签页，请先关闭部分标签页');
      state.tabs.push({ key, title: menu.title });
    }
    state.active = key;
    if (window.innerWidth <= 720) state.collapsed = true;
  };
  const openDocument = (kind, module, row, options = {}) => {
    const id = options.approvalId || row?.id || (options.annual ? 'annual' : module === 'pointsAssessments' ? row?.category || 'new' : 'new');
    const key = `${kind}/${module}/${id}`;
    const action = kind === 'edit' ? (row?.id ? '编辑' : '新增') : (options.editable ? '审核' : '查看');
    const title = C.schemas[module]?.title || menuTitles[module] || module;
    const existing = state.tabs.find(tab => tab.key === key);
    if (!existing) {
      if (state.tabs.length >= 15) return ElMessage.warning('最多打开15个标签页，请先关闭部分标签页');
      state.tabs.push({
        key, title: (options.annual ? '按年录入' : action) + (module === 'pointsAssessments' ? row?.category || title : C.schemas[module]?.formTitle || title), kind, module, row,
        returnTo: state.active, ...options
      });
    } else if (options.editable) {
      existing.editable = true;
      existing.title = `审核${title}`;
    }
    state.active = key;
  };
  const closeTab = key => {
    if (key === 'todo' && state.tabs.length === 1) return;
    const index = state.tabs.findIndex(tab => tab.key === key);
    const returnTo = state.tabs[index]?.returnTo;
    state.tabs = state.tabs.filter(tab => tab.key !== key);
    if (!state.tabs.length) state.tabs.push({ key:'todo', title:'待办中心' });
    if (state.active === key) {
      state.active = state.tabs.find(tab => tab.key === returnTo)?.key || state.tabs[Math.max(0, index - 1)]?.key || 'todo';
    }
  };
  const closeOtherTabs = () => {
    state.tabs = state.tabs.filter(tab => tab.key === state.active);
  };
  const showLogin = () => {
    state.token = '';
    state.user = null;
    state.tabs = [{ key: 'todo', title: '待办中心' }];
    state.active = 'todo';
    state.todoBox = 'todo';
    state.planRemindersChecked = false;
    state.data = {};
    history.replaceState(null, '', location.pathname);
    sessionStorage.removeItem('wuye_token');
    refreshCaptcha();
  };
  const refreshBootstrap = async () => {
    state.data = await api('/api/bootstrap');
    state.user = state.data.user;
    state.tabs = state.tabs.filter(tab => canView(tab.module || tab.key));
    if (!state.tabs.length) state.tabs.push({ key:'todo', title:'待办中心' });
    if (!state.tabs.some(tab => tab.key === state.active)) state.active = 'todo';
    return state.data;
  };
  const refreshCaptcha = async () => {
    try {
      const data = await api('/api/captcha');
      state.captcha = { svg: data.svg, id: data.id, value: '' };
    } catch (error) { ElMessage.error(error.message); }
  };

  const ChartBox = {
    name: 'ChartBox',
    props: { option: { type: Object, required: true }, height: { type: Number, default: 300 } },
    setup(props) {
      const el = ref(null);
      let chart = null, resizeObserver;
      const render = () => {
        if (!el.value) return;
        chart = chart || echarts.init(el.value);
        chart.setOption({ ...props.option, animationDuration: 350 }, { notMerge: true });
        chart.resize();
      };
      onMounted(() => {
        render();
        resizeObserver = new ResizeObserver(() => chart?.resize());
        resizeObserver.observe(el.value);
      });
      onBeforeUnmount(() => { resizeObserver?.disconnect(); chart?.dispose(); });
      watch(() => props.option, render, { deep: true });
      return () => Vue.h('div', { ref: el, class: 'chart-box', style: { height: `${props.height}px` } });
    }
  };

  const NavItem = {
    name: 'NavItem',
    props: { entry: { type: Object, required: true } },
    setup(props) {
      return () => props.entry.children ? Vue.h(Vue.resolveComponent('el-sub-menu'), { index: props.entry.key || props.entry.title }, {
        title: () => [
          Vue.h('i', { class: 'menu-icon fas fa-' + props.entry.icon }),
          Vue.h('span', { class: 'menu-label' }, props.entry.title)
        ],
        default: () => props.entry.children.map(child => Vue.h(NavItem, { entry: child }))
      }) : Vue.h(Vue.resolveComponent('el-menu-item'), { index: props.entry.key }, () => [
        Vue.h('i', { class: 'menu-icon fas fa-' + props.entry.icon }),
        Vue.h('span', { class: 'menu-label' }, props.entry.title),
        props.entry.key === 'todo' && state.data.unread ? Vue.h('span', { class: 'menu-badge' }, state.data.unread) : null
      ]);
    }
  };

  const ApprovalDiagram = {
    props: { nodes: { type: Array, required: true } },
    setup() {
      const tone = status => ({
        '已通过': 'passed', '已审批': 'passed', '待审批': 'pending',
        '已驳回': 'rejected', '已配置': 'configured'
      })[status] || 'waiting';
      return { tone };
    },
    template: `
      <ol class="approval-flowchart" aria-label="审批流程节点">
        <li v-for="(node, index) in nodes" :key="index" class="approval-flow-step">
          <div class="approval-flow-node" :class="tone(node.status)">
            <strong>{{ node.nodeName }}</strong>
            <small v-if="node.assigneeName">{{ node.assigneeName }}</small>
            <span v-if="node.status">{{ node.status }}</span>
          </div>
          <span v-if="index < nodes.length - 1" class="approval-flow-arrow" aria-hidden="true"></span>
        </li>
      </ol>
    `
  };

  // 单据详情：只读表单 + 物资清单 + 照片 + 审批记录，底部 打印 / 返回（审核时含 通过 / 驳回）。
  const legacyItems = row => Array.isArray(row?.items) && row.items.length ? row.items
    : row?.materialName ? [{ category: row.category || '其他', materialName: row.materialName, spec: '', unit: row.unit, quantity: row.quantity, price: row.price,
      actualQuantity: row.receiptStatus === '已收货' ? row.actualQuantity : row.quantity, actualPrice: row.receiptStatus === '已收货' ? row.actualPrice : row.price }] : [];
  const lineTotal = line => Math.round(num(line.actualQuantity ?? line.quantity) * num(line.actualPrice ?? line.price) * 100) / 100;
  const fileUrl = (module, id, kind) => `/api/file?module=${encodeURIComponent(module)}&id=${encodeURIComponent(id)}&kind=${kind}`;
  const downloadAttachment = async (module, id, kind, name) => {
    try {
      const file = await api(fileUrl(module, id, kind), { responseType: 'blob' });
      const url = URL.createObjectURL(file);
      const link = document.createElement('a');
      link.href = url; link.download = name || '附件'; link.click();
      setTimeout(() => URL.revokeObjectURL(url), 1000);
    } catch (error) { ElMessage.error(error.message); }
  };

  const WorkflowDetail = {
    name: 'WorkflowDetail',
    props: { module: { type: String, required: true }, recordId: { type: String, required: true }, approvalId: { type: String, default: '' }, editable: { type: Boolean, default: false }, snapshot: { type: Object, default: null } },
    emits: ['close'],
    setup(props, { emit }) {
      const flowVisible = ref(false), loading = ref(false), acting = ref(false);
      const detail = ref({}), comment = ref('');
      const schema = computed(() => C.schemas[props.module] || { title: props.module, fields: [] });
      const record = computed(() => props.snapshot || detail.value.record || {});
      const documentStatus = computed(() => (props.approvalId && detail.value.instance?.status) || record.value.status);
      const fieldSections = computed(() => {
        if ((props.module === 'responsibilities' && record.value.targets) || props.module === 'profitDistributions' || (props.module === 'plans' && record.value.planning) || (props.module === 'tenders' && record.value.entries)) return [];
        const sections = new Map();
        const fields = schema.value.fields.filter(field =>
          !['password', 'file', 'items', 'detailTable', 'staffLines', 'salaryLines', 'purchaseMulti', 'moduleSelection'].includes(field.type)
          && !field.transient && !(field.auto && record.value[field.key] == null)
          && !(props.module === 'salaryPayments' && record.value.items?.length && field.key === 'employeeId')
          && !(props.module === 'purchases' && ['materialName', 'amount', 'actualAmount', 'paidAmount', 'receiptNo', 'receiptStatus'].includes(field.key)));
        for (const field of fields) {
          const title = field.section || schema.value.sectionTitle || '';
          if (!sections.has(title)) sections.set(title, []);
          sections.get(title).push(field);
        }
        return [...sections].map(([title, fields]) => ({ title, fields }));
      });
      const fileFields = computed(() => {
        const files = schema.value.fields.filter(field => field.type === 'file').map(field =>
          ({ ...field, kind: field.key === 'photos' ? 'photo' : field.key }));
        const labels = { file: '附件', photo: '照片', notice: '通知书', estimate: '测算表', voucher: '支付凭证' };
        for (const [kind, label] of Object.entries(labels)) {
          if (record.value[kind + 'Name'] && !files.some(item => item.kind === kind)) files.push({ key: kind, label, kind });
        }
        return files;
      });
      const items = computed(() => props.module === 'purchases' ? legacyItems(record.value) : []);
      const itemsTotal = computed(() => items.value.reduce((sum, line) => sum + lineTotal(line), 0));
      const linkedPurchases = computed(() => {
        if (props.module !== 'materialPayments') return [];
        const ids = Array.isArray(record.value.purchaseIds) && record.value.purchaseIds.length ? record.value.purchaseIds : [record.value.purchaseId].filter(Boolean);
        return ids.map(id => state.data.purchases?.find(row => row.id === id) || { id, orderNo: id });
      });
      const attachmentName = field => record.value[field.kind + 'Name'];
      const load = async () => {
        if (props.snapshot) return;
        loading.value = true;
        const params = new URLSearchParams({ module: props.module, recordId: props.recordId });
        if (props.approvalId) params.set('approvalId', props.approvalId);
        try { detail.value = await api(`/api/workflow-detail?${params}`); }
        catch (error) { ElMessage.error(error.message); }
        finally { loading.value = false; }
      };
      const taskRows = computed(() => detail.value.tasks || []);
      const diagramNodes = computed(() => {
        const rows = taskRows.value.length ? taskRows.value : [
          { nodeName: '发起', assigneeName: record.value.createdName || '', status: record.value.createdAt ? '已通过' : '' },
          ...(detail.value.nodes || []).map(node => ({ nodeName: node.name, status: '' }))
        ];
        return detail.value.instance?.status === '已通过' ? [...rows, { nodeName: '流程完成', status: '已通过' }] : rows;
      });
      const review = async action => {
        if (action === 'reject' && !comment.value.trim()) return ElMessage.warning('驳回时请填写审批意见');
        acting.value = true;
        try {
          await api(`/api/approvals/${props.approvalId || detail.value.instance?.id}`, { method: 'POST', body: JSON.stringify({ action, comment: comment.value }) });
          await refreshBootstrap();
          ElMessage.success(action === 'pass' ? '审批已通过，业务数据已联动更新' : '已驳回，发起人可修改后重新提交');
          emit('close');
        } catch (error) { ElMessage.error(error.message); }
        finally { acting.value = false; }
      };
      const print = () => {
        document.body.classList.add('print-workflow');
        window.print();
        setTimeout(() => document.body.classList.remove('print-workflow'), 300);
      };
      const fieldValue = field => {
        if (field.type === 'roleList') return record.value[field.key]?.map(id => relationName('role',id)).join('、') || '不限制角色';
        if (field.key === 'supplierId') return relationName('supplier', record.value.supplierId);
        if (field.type === 'textarea' && !record.value[field.key]) return '';
        return displayText(record.value, field);
      };
      onMounted(load);
      return { state, flowVisible, loading, acting, detail, comment, schema, record, documentStatus, fieldSections, fileFields, items, itemsTotal,
        linkedPurchases, attachmentName, taskRows, diagramNodes, review, print, close: () => emit('close'), money, statusType,
        lineTotal, fieldValue, projectName, projectBranch, relationName, downloadAttachment, num };
    },
    template: `
      <article class="workspace-document approval-document" v-loading="loading">
        <div v-if="record.id" class="workflow-print-area document-body">
          <wuye-document v-if="(module === 'responsibilities' && record.targets) || module === 'profitDistributions'" :module="module" :form="record" :record="record" :projects="state.data.projects" :readonly="true" />
          <wuye-planning v-if="module === 'plans' && record.planning" :form="record" :record="record" :projects="state.data.projects" :suppliers="state.data.suppliers" readonly />
          <wuye-tender v-else-if="module === 'tenders' && record.entries" :record="record" readonly />
          <template v-for="section in fieldSections" :key="section.title">
            <div class="section-bar" v-if="section.title">{{ section.title }}</div>
            <div class="ro-grid">
              <div v-for="field in section.fields" :key="field.key" class="ro-item" :class="{ 'full-field': field.full || field.type === 'textarea' }">
                <label :class="{ required: field.required }">{{ field.key === 'projectId' ? schema.projectLabel || field.label : field.label }}:</label>
                <div v-if="field.type === 'project' && module !== 'staffAssessments'" class="ro-pair">
                  <div class="ro-value">{{ projectBranch(record.projectId) || '—' }}</div>
                  <div class="ro-value">{{ projectName(record.projectId) }}</div>
                </div>
                <div v-else class="ro-value" :class="{ select: field.type === 'select', area: field.type === 'textarea' }">{{ fieldValue(field) }}</div>
              </div>
            </div>
          </template>

          <wuye-details v-if="record.details && schema.fields.some(f => f.type === 'detailTable')" :module="module" :category="record.category" :rows="record.details" readonly />
          <el-table v-if="module === 'staffAssessments'" :data="record.items || []" class="enterprise-table staff-grades" border>
            <el-table-column type="index" label="序号" width="60" />
            <el-table-column prop="inspector" label="项目检查人" min-width="180" />
            <el-table-column label="物业人员" min-width="160"><template #default="{ row }">{{ row.employeeName || relationName('employee', row.employeeId) }}</template></el-table-column>
            <el-table-column prop="position" label="岗位" min-width="120" />
            <el-table-column prop="score" label="分数" min-width="90" />
          </el-table>
          <el-table v-if="module === 'salaryPayments' && record.items?.length" :data="record.items" class="enterprise-table staff-grades" border
            show-summary :summary-method="() => ['合计', '', money(record.items.reduce((total, item) => total + num(item.actualSalary), 0)), '']">
            <el-table-column type="index" label="序号" width="60" />
            <el-table-column label="工勤人员" min-width="160"><template #default="{ row }">{{ row.employeeName || relationName('employee', row.employeeId) }}</template></el-table-column>
            <el-table-column label="实发工资" min-width="120"><template #default="{ row }">{{ money(row.actualSalary) }}</template></el-table-column>
            <el-table-column prop="remark" label="备注" min-width="180" />
          </el-table>

          <template v-if="module === 'purchases'">
            <div class="section-bar">物资清单</div>
            <el-table :data="items" class="enterprise-table" border show-summary :summary-method="() => ['', '合计', '', '', '', '', '', '', '', '', money(itemsTotal)]">
              <el-table-column type="selection" width="40" />
              <el-table-column type="index" label="序号" width="60" />
              <el-table-column prop="category" label="物资分类" min-width="200"><template #default="{ row }">{{ row.category || '其他' }}</template></el-table-column>
              <el-table-column prop="materialName" label="物资名称" min-width="107" />
              <el-table-column prop="spec" label="规格型号" min-width="133" />
              <el-table-column prop="unit" label="单位" min-width="100" />
              <el-table-column label="采购数量" min-width="160"><template #default="{ row }">{{ money(row.quantity) }}</template></el-table-column>
              <el-table-column label="采购单价(元)" min-width="160"><template #default="{ row }">{{ money(row.price) }}</template></el-table-column>
              <el-table-column label="收货数量" min-width="120"><template #default="{ row }">{{ money(row.actualQuantity ?? row.quantity) }}</template></el-table-column>
              <el-table-column label="收货价格(元)" min-width="110"><template #default="{ row }">{{ money(row.actualPrice ?? row.price) }}</template></el-table-column>
              <el-table-column label="收货总价(元)" min-width="120"><template #default="{ row }">{{ money(lineTotal(row)) }}</template></el-table-column>
            </el-table>
          </template>

          <template v-if="module === 'materialPayments'">
            <div class="section-bar">结算收货单</div>
            <el-table :data="linkedPurchases" class="enterprise-table" border>
              <el-table-column type="index" label="序号" width="70" />
              <el-table-column prop="orderNo" label="收货单编号" min-width="170" />
              <el-table-column label="供应商" min-width="160"><template #default="{ row }">{{ relationName('supplier', row.supplierId) || '—' }}</template></el-table-column>
              <el-table-column prop="category" label="食堂/超市" min-width="100" />
              <el-table-column prop="purchaseDate" label="收货日期" min-width="110" />
              <el-table-column label="收货总价" min-width="110"><template #default="{ row }">{{ money(row.actualAmount) }}</template></el-table-column>
              <el-table-column label="已付金额" min-width="110"><template #default="{ row }">{{ money(row.paidAmount) }}</template></el-table-column>
            </el-table>
          </template>

          <template v-if="fileFields.length">
            <div class="section-bar">{{ fileFields[0].section || '附件' }}</div>
            <div class="ro-grid">
              <div v-for="field in fileFields" :key="field.key" class="ro-item">
                <label :class="{ required: field.required }">{{ field.label }}:</label>
                <div class="ro-attachment">
                  <el-button v-if="attachmentName(field)" link type="primary" @click="downloadAttachment(module, record.id, field.kind, attachmentName(field))">{{ attachmentName(field) }}</el-button>
                  <span v-else class="file-help">{{ field.help || '暂无附件' }}</span>
                </div>
              </div>
            </div>
          </template>

          <template v-if="!snapshot">
            <div class="section-bar">审批记录<el-tag v-if="documentStatus" :type="statusType(documentStatus)" size="small" class="section-status">{{ documentStatus }}</el-tag></div>
            <el-button class="flow-button outline-dark" @click="flowVisible = true"><i class="fas fa-project-diagram"></i>查看流程图</el-button>
            <el-table :data="taskRows" class="enterprise-table approval-table" border aria-label="审批记录">
              <el-table-column type="index" label="序号" width="60" />
              <el-table-column prop="nodeName" label="流程节点" min-width="180" />
              <el-table-column label="节点审批人" min-width="120"><template #default="{ row }">{{ row.assigneeName || '待分配' }}</template></el-table-column>
              <el-table-column prop="receivedAt" label="接收时间" min-width="140" />
              <el-table-column prop="approvedByName" label="实际审批人" min-width="120" />
              <el-table-column prop="approvedAt" label="审批时间" min-width="140" />
              <el-table-column prop="comment" label="审批意见" min-width="280" />
              <el-table-column label="审批状态" width="80"><template #default="{ row }"><el-tag :type="statusType(row.status)" size="small">{{ row.status }}</el-tag></template></el-table-column>
            </el-table>
            <el-form v-if="editable" class="approval-comment-form" label-width="100px"><el-form-item label="审批意见:"><el-input v-model="comment" type="textarea" :rows="3" placeholder="请输入审批意见，驳回时必填" /></el-form-item></el-form>
          </template>
        </div>
        <el-empty v-else-if="!loading" description="无法读取该单据" />
        <footer class="document-footer">
          <el-button v-if="editable && record.id" type="primary" class="btn-lg" :loading="acting" @click="review('pass')">通过</el-button>
          <el-button v-if="editable && record.id" type="danger" class="btn-lg" :disabled="acting" @click="review('reject')">驳回</el-button>
          <el-button class="btn-print btn-lg" :disabled="!record.id" @click="print">打印</el-button>
          <el-button class="btn-back btn-lg" @click="close">返回</el-button>
        </footer>
        <el-dialog v-model="flowVisible" :title="detail.flowName || '审批流程图'" class="diagram-dialog" width="min(600px, calc(100vw - 32px))" align-center append-to-body>
          <approval-diagram :nodes="diagramNodes" />
        </el-dialog>
      </article>
    `
  };

  const GenericList = {
    name: 'GenericList',
    props: { schemaKey: { type: String, required: true }, editorTab: { type: Object, default: null } },
    setup(props) {
      const schema = computed(() => {
        const config = C.schemas[props.schemaKey] || { fields: [] };
        return props.editorTab ? { ...config, fields: config.fields.map(field => ({ ...field })) } : config;
      });
      const key = props.schemaKey;
      const layout = schema.value.layout;
      const actions = layout?.actions || ['新增','删除','导出Excel'];
      const flows = ref([]);
      const grouped = ['suppliers','permissionLibrary','permissionSettings'].includes(key) || !!(layout && schema.value.summary);
      const context = () => ({ projects: state.data.projects || [], projectName, projectBranch, relationName, menuTitles, displayText, canView,
        scope: state.data.moduleProjects?.[key] });
      const filters = reactive({});
      const page = ref(1), size = ref(20), total = ref(0), rows = ref([]), totals = ref({}), sort = ref('');
      const selected = ref([]);
      const dialog = reactive({ saving: false, row: null });
      const form = reactive({});
      if (props.editorTab) C.finance?.connect({ schema, form, api, state });
      const uploads = reactive({});
      const formRef = ref(null);
      const flowDialog = reactive({ visible: false, nodes: [], name: '' });
      const canEdit = computed(() => !schema.value.readonly && !schema.value.summary && (!schema.value.adminWrite || isAdmin()));
      const projectOptions = computed(() => (state.data.projects || []).filter(project => {
        const scope = state.data.moduleProjects?.[props.schemaKey];
        return !scope || scope.includes(project.id);
      }));
      const showProjectFilter = computed(() => isAdmin() || projectOptions.value.length > 1);

      // ---------- 筛选条件 ----------
      const filterFields = computed(() => schema.value.filters || [
        { key: 'keyword', label: '关联信息', type: 'keyword' },
        ...(showProjectFilter.value ? [{ key: 'projectId', label: '所属项目', type: 'project' }] : []),
        ...(schema.value.summary ? [] : [{ key: 'status', label: '状态', type: 'select', options: ['草稿', '待审批', '已审批', '已驳回', '启用', '停用', '已确认', '在建'].map(value => ({ value, label: value })) }]),
        { key: 'month', label: '所属月份', type: 'month' }
      ]);
      const resetState = () => {
        Object.keys(filters).forEach(key => delete filters[key]);
        filterFields.value.forEach(field => { filters[field.key] = field.type === 'dateRange' ? ['', ''] : ''; });
        page.value = 1; selected.value = []; sort.value = '';
      };
      const recordParams = () => {
        const params = layout ? C.ledger.query(schema.value, filters) : {};
        if (layout) return sort.value ? { ...params, sort: sort.value } : params;
        filterFields.value.forEach(field => {
          const value = filters[field.key];
          if (field.type === 'dateRange') {
            if (value?.[0]) params[`from_${field.key}`] = value[0];
            if (value?.[1]) params[`to_${field.key}`] = value[1];
            return;
          }
          if (value == null || value === '') return;
          if (['keyword', 'month', 'project'].includes(field.type) || (!schema.value.filters && field.key === 'status')) params[field.type === 'project' ? 'projectId' : field.key] = value;
          else if (field.type === 'text') params[`like_${field.key}`] = value;
          else if (field.type === 'branch') params.in_projectId = (state.data.projects || []).filter(row => row.branch === value).map(row => row.id).join(',') || '__none__';
          else if (field.type === 'paymentStatus') {
            if (value === '已付款') params.eq_status = '已审批';
            else params.in_status = '草稿,待审批,已驳回,未提交,';
          } else params[`eq_${field.key}`] = value;
        });
        if (sort.value) params.sort = sort.value;
        return params;
      };
      const filterOptions = field => {
        const choices = values => [...new Set(values.filter(Boolean))].map(value => ({ value, label: value }));
        if (layout) {
          if (field.options.length) return choices(field.options);
          if (field.key === 'branch') return choices(branchNames());
          if (field.key === 'materialCategory') return choices(['米面油','肉蛋禽','蔬菜','食材调料','超市物资','设备设施','其他', ...rows.value.map(row => row.materialCategory)]);
          if (['id','projectId'].includes(field.key)) return projectOptions.value.filter(row => !filters.branch || row.branch === filters.branch).map(row => ({ value: row.id, label: row.name }));
          if (field.key === 'receiptStatus') return choices(['未收货','已收货']);
          if (key === 'purchaseSummary' && field.key === 'category') return choices(C.runtime.categories);
          if (field.key === 'socialInsurance') return choices(['是','否']);
          if (field.key === 'status' && schema.value.workflow) return choices(['草稿','待审批','已审批','已驳回']);
          if (field.key === 'flowName') return choices(flows.value.map(row => row.flowName));
          if (field.key === 'version') return choices(flows.value.map(row => String(row.version || 1)));
          if (field.key === 'name' && key === 'permissionSettings') return permissionRoles.value;
          if (field.key === 'code' && key === 'permissionSettings') return (state.data.grantableModules || []).map(value => ({value,label: menuTitles[value] || value}));
          if (field.key === 'permission') return [{value:'view',label:'查看'}];
          if (field.field) {
            const options = optionsFor(field.field,filters,false);
            if (options.length) return options;
          }
          if (['payee','supplierName','unitName','cloudSupplier','materials'].includes(field.key)) return choices((state.data.suppliers || []).map(row => row.name));
          return choices(rows.value.map(row => row[field.key]));
        }
        if (field.type === 'branch') return branchNames().map(name => ({ value: name, label: name }));
        if (field.type === 'projectPick') return projectOptions.value.map(row => ({ value: row.id, label: row.name }));
        if (field.type === 'paymentStatus') return ['已付款', '未付款'].map(value => ({ value, label: value }));
        return optionsFor(field, filters, false);
      };

      // ---------- 列 ----------
      const virtualColumns = {
        createdAt: { key: 'createdAt', label: '创建时间', width: 165, text: row => row.createdAt || '—' },
        branch: { key: 'branch', label: '分公司', width: 150, text: row => projectBranch(row.projectId) || '—' },
        receiptRange: { key: 'receiptRange', label: '收货时间区间', width: 200, text: row => row.receiptStart || row.receiptEnd ? `${row.receiptStart || '—'} ~ ${row.receiptEnd || '—'}` : '—' },
        paymentStatus: { key: 'paymentStatus', label: '付款状态', width: 100, text: row => row.status === '已审批' ? '已付款' : '未付款', tag: true },
        status: { key: 'status', label: props.schemaKey === 'purchases' ? '收货申请状态' : '审批状态', width: 120, text: row => row.status || '草稿', tag: true }
      };
      const columns = computed(() => {
        const fieldMap = Object.fromEntries(schema.value.fields.map(field => [field.key, field]));
        if (layout) return layout.columns.map(([key,label,width,group]) => {
          const field = fieldMap[key];
          const money = !!field && isMoneyField(field);
          return { key, field, label, width: group && money ? Math.max(width, 100) : width, group,
            link: key === schema.value.linkColumn || key === 'billNo', money,
            text: row => C.ledger.display(schema.value,row,key,context()) ?? '' };
        });
        const keys = schema.value.columns || schema.value.fields.filter(field => field.list !== false && !['textarea', 'file', 'password', 'items', 'purchaseMulti', 'moduleSelection'].includes(field.type)).slice(0, 13).map(field => field.key);
        const result = keys.map(key => {
          const field = fieldMap[key];
          if (field && !(key === 'status' && schema.value.workflow)) {
            return { key, label: field.label, field, money: isMoneyField(field), tag: ['status', 'receiptStatus', 'employmentStatus', 'qualification'].includes(key), link: key === schema.value.linkColumn,
              text: row => displayText(row, field) };
          }
          return virtualColumns[key];
        }).filter(Boolean);
        if (!schema.value.columns && schema.value.workflow && !keys.includes('status')) result.push(virtualColumns.status);
        return result;
      });
      const columnGroups = computed(() => {
        const result = [];
        for (const col of columns.value) {
          if (!col.group) result.push(col);
          else {
            if (result.at(-1)?.label !== col.group) result.push({ key:col.group, label:col.group, children:[] });
            result.at(-1).children.push(col);
          }
        }
        return result;
      });
      const sumFields = computed(() => schema.value.sum || []);
      const sortOptions = computed(() => [
        { value: 'createdAt:desc', label: '创建时间倒序' }, { value: 'createdAt:asc', label: '创建时间正序' },
        ...columns.value.filter(column => column.key !== 'createdAt').flatMap(column => [
          { value: `${column.key}:asc`, label: `${column.label}升序` }, { value: `${column.key}:desc`, label: `${column.label}降序` }])
      ]);
      const summaryMethod = ({ columns: tableColumns }) => tableColumns.map((column, index) => {
        if (index === 1) return '合计';
        const key = column.property;
        return key && sumFields.value.includes(key) && totals.value[key] != null ? money(totals.value[key]) : '';
      });

      // ---------- 行权限 ----------
      const canEditRow = row => !(key === 'workflowNodes' && row.publishedAt && Number(row.enabled) !== 1) && canEdit.value && !['已审批', '待审批', '已签订'].includes(row.status)
        && (isAdmin() || row.projectId)
        && !(schema.value.key === 'roles' && ['ADMIN', 'USER'].includes(row.roleCode));
      const moduleGroups = computed(() => {
        const choices = new Set(state.data.grantableModules || []);
        return [...C.menus, { title: '其它台账', children: legacyMenus }].map(group => ({
          title: group.children ? group.title : '其他模块',
          items: (group.children || [group]).flatMap(function leaves(item) {
            return item.children ? item.children.flatMap(leaves) : [item];
          }).filter(item => choices.has(item.key))
        })).filter(group => group.items.length);
      });
      const belongsTo = (id, root) => {
        const organizations = state.data.organizations || [];
        const visited = new Set();
        for (let current = id; current && !visited.has(current); current = organizations.find(item => item.id === current)?.parentId) {
          if (current === root) return true;
          visited.add(current);
        }
        return false;
      };
      const optionsFor = (field, values, editing) => {
        if (field.type === 'flow') return flows.value.filter(flow => flow.id === values.flowId || !flow.publishedAt && Number(flow.enabled) !== 1)
          .map(flow => ({ value:flow.id,label:flow.flowName + ' V' + flow.version }));
        if (field.type === 'node') return (flows.value.find(flow => flow.id === values.flowId)?.nodes || [])
          .filter(node => node.id !== dialog.row?.id).map(node => ({value:node.id,label:node.nodeName}));
        if (field.type === 'select') return (field.options || []).map(option => typeof option === 'object' ? option : { value: option, label: option });
        if (field.type === 'branch') return branchNames().map(value => ({value,label:value}));
        if (field.type === 'project') return projectOptions.value.filter(row => !values.branch || row.branch === values.branch).map(row => ({ value: row.id, label: row.name }));
        let rows = state.data[referenceSources[field.type]] || [];
        if (field.type === 'employee' || field.type === 'account') rows = rows.filter(row => !values.projectId || !row.projectId || row.projectId === values.projectId);
        if (field.type === 'organization') {
          if (field.key === 'parentId') rows = rows.filter(row =>
            row.type === '公司' || row.type === '分公司' && (!editing || props.schemaKey === 'projects' || values.type === '项目'));
          else if (values.organizationType) rows = rows.filter(row => row.type === values.organizationType);
        } else if (field.type === 'role') {
          rows = rows.filter(row => !['ADMIN', 'USER'].includes(row.roleCode)
            && (!editing || row.status !== '停用' || row.id === values[field.key])
            && (!editing || props.schemaKey !== 'positions' || !values.organizationId
              || row.organizationType === (state.data.organizations || []).find(org => org.id === values.organizationId)?.type)
            && (!editing || props.schemaKey !== 'workflowNodes' || row.modules?.includes(flows.value.find(flow => flow.id === values.flowId)?.module || dialog.row?.module) || row.id === values[field.key]));
        } else if (field.type === 'userAccount' && editing && values.organizationId) {
          rows = rows.filter(row => belongsTo(values.organizationId, row.organizationId));
        }
        return rows.map(row => ({
          value: row.id,
          label: field.type === 'purchase' ? [row.orderNo, row.materialName].filter(Boolean).join('｜')
            : field.type === 'account' ? row.accountName
              : field.type === 'userAccount' ? `${row.name} · ${row.username}`
                : field.type === 'organization' ? [row.name, row.type].filter(Boolean).join(' · ') : row.name
        }));
      };

      // ---------- 加载 ----------
      const monthOf = row => String(row.month || row.date || row.period || row.paymentDate || row.createdAt || '').slice(0, 7);
      const loadSummarySource = async (source, params = {}) => {
        const pageSize = 10000;
        const records = [];
        let current = 1, count;
        do {
          const result = await api('/api/records?' + new URLSearchParams({ module:source, page:current, size:pageSize, ...params }));
          records.push(...result.records);
          count ??= result.total;
          if (result.records.length < pageSize) break;
          current++;
        } while (records.length < count);
        return records;
      };
      const loadSummary = async () => {
        if (grouped) {
          const permissions = key === 'permissionSettings';
          const query = permissions ? { ...filters, name: '' } : filters;
          let report = await C.ledger.report(key, query, loadSummarySource, context());
          if (permissions) report = report.filter(row => (!filters.name || row.id === filters.name)
            && (!filters.code || row.code === filters.code));
          if (sort.value) {
            const [field,direction] = sort.value.split(':');
            report.sort((a,b) => String(a[field] ?? '').localeCompare(String(b[field] ?? ''), 'zh-CN', { numeric: true }) * (direction === 'asc' ? 1 : -1));
          }
          return report;
        }
        const config = schema.value.summary;
        const responses = await Promise.all(config.sources.map(source => loadSummarySource(source)));
        const groups = new Map();
        const scope = state.data.moduleProjects?.[props.schemaKey];
        responses.forEach((records, sourceIndex) => {
          const source = config.sources[sourceIndex];
          records.forEach(row => {
            if (scope && row.projectId && !scope.includes(row.projectId)) return;
            if (config.approvedOnly && row.status !== '已审批') return;
            if (C.runtime.paymentModules.includes(source) && row.status !== '已审批') return;
            if (config.onlyReceived && row.receiptStatus !== '已收货') return;
            if (config.contains && Object.entries(config.contains).some(([key, value]) => !String(row[key] || '').includes(value))) return;
            const normalized = { ...row, month: monthOf(row) };
            const values = config.group.map(key => normalized[key] || '');
            const id = values.join('|');
            if (!groups.has(id)) {
              const base = { id, _count: 0, _avg: {} };
              config.group.forEach((key, index) => base[key] = values[index]);
              groups.set(id, base);
            }
            const target = groups.get(id);
            target._count++;
            schema.value.fields.forEach(field => {
              if (config.group.includes(field.key) || field.key === 'rank') return;
              if (config.avg?.includes(field.key)) {
                const bucket = target._avg[field.key] || { sum: 0, count: 0 };
                bucket.sum += num(row[field.key]); bucket.count++;
                target._avg[field.key] = bucket;
              } else if (field.key !== 'count') target[field.key] = num(target[field.key]) + num(row[field.key]);
            });
          });
        });
        const result = [...groups.values()];
        result.forEach(row => {
          if (config.count) row.count = row._count;
          Object.entries(row._avg).forEach(([key, value]) => row[key] = value.count ? Math.round(value.sum / value.count * 100) / 100 : 0);
          delete row._avg; delete row._count;
        });
        if (config.ranking) {
          result.sort((a, b) => num(b.totalScore) - num(a.totalScore));
          result.forEach((row, index) => {
            row.rank = `${index + 1}${index < Math.max(1, Math.ceil(result.length * .2)) ? ' · 红榜'
              : num(row.totalScore) < 80 && index >= Math.floor(result.length * .8) ? ' · 黑榜' : ''}`;
          });
        }
        return result;
      };
      let listRequest = 0;
      const load = async () => {
        const attempt = ++listRequest;
        try {
          if (schema.value.summary || grouped) {
            if (schema.value.summary?.sources.some(source => !canView(source))) { rows.value = []; total.value = 0; return; }
            const all = (await loadSummary()).filter(row => {
              if (grouped) return true;
              const keyword = (filters.keyword || '').toLowerCase();
              return (!filters.projectId || row.projectId === filters.projectId)
                && (!filters.month || monthOf(row).startsWith(filters.month) || String(row.period || '').startsWith(filters.month))
                && (!keyword || Object.values(row).some(value => String(value).toLowerCase().includes(keyword) || projectName(row.projectId).toLowerCase().includes(keyword)));
            });
            if (attempt !== listRequest) return;
            total.value = all.length;
            page.value = Math.max(1,Math.min(page.value,Math.ceil(total.value / size.value)));
            rows.value = all.slice((page.value - 1) * size.value, page.value * size.value);
          } else {
            const params = new URLSearchParams({ module: props.schemaKey, page: page.value, size: size.value, ...recordParams() });
            if (sumFields.value.length) params.set('sum', sumFields.value.join(','));
            const data = await api(`/api/records?${params}`);
            if (attempt !== listRequest) return;
            const maxPage = Math.max(1, Math.ceil(data.total / size.value));
            if (page.value > maxPage) { page.value = maxPage; return load(); }
            rows.value = data.records;
            total.value = data.total;
            totals.value = data.totals || {};
          }
        } catch (error) {
          if (attempt !== listRequest) return;
          rows.value = []; total.value = 0;
          ElMessage.error(error.message);
        }
      };
      const reset = () => { resetState(); load(); };
      const refreshNodes = () => {
        if (key !== 'workflowNodes' || !state.workflowFilter) return;
        filters.flowName = state.workflowFilter;
        filters.version = state.workflowVersion ? String(state.workflowVersion) : '';
        state.workflowFilter = state.workflowVersion = '';
      };
      watch(() => filters.branch, value => {
        if (value && filters.projectId && projectBranch(filters.projectId) !== value) filters.projectId = '';
      });
      const search = () => { page.value = 1; load(); };

      // ---------- 表单 ----------
      const editableFields = computed(() => {
        const fields = schema.value.fields.filter(field => !field.auto && (!field.readonly || schema.value.editOnly));
        if (!isAdmin() && !fields.some(f => f.key === 'projectId') && schema.value.noProject && !schema.value.readonly && !schema.value.adminWrite && !schema.value.summary && projectOptions.value.length > 1) {
          return [C.project(), ...fields];
        }
        return fields;
      });
      const advanced = ref(false);
      const formSections = computed(() => {
        const groups = [];
        editableFields.value.forEach(field => {
          if (field.advanced && !advanced.value) return;
          if (['plans','tenders'].includes(key) && field.type !== 'file') return;
          if (key === 'responsibilities' && field.key === 'projectId') return;
          if (key === 'profitDistributions' && !['file','remark'].includes(field.key)) return;
          const title = field.section || schema.value.sectionTitle || '基本信息';
          const group = groups.find(item => item.title === title) || (groups.push({ title, fields: [] }), groups[groups.length - 1]);
          group.fields.push(field);
        });
        return groups;
      });
      const rules = computed(() => {
        const result = {};
        editableFields.value.forEach(field => {
          const accountOrganization = props.schemaKey === 'users' && field.key === 'organizationId' && dialog.row?.role !== 'ADMIN';
          const parent = props.schemaKey === 'organizations' && field.key === 'parentId' && !!form.type && form.type !== '公司';
          const required = field.required || (!dialog.row?.id && field.requiredOnCreate) || accountOrganization || parent;
          if (required) result[field.key] = [{ required: true, message: `${field.label}不能为空`, trigger: ['blur', 'change'] }];
        });
        return result;
      });
      const clearProjectLinks = () => {
        if ('employeeId' in form) form.employeeId = '';
        if ('accountId' in form) form.accountId = '';
        if ('purchaseIds' in form) form.purchaseIds = [];
        if (['salaryPayments','staffAssessments'].includes(key)) form.items = [];
        if (key === 'salaryPayments') form.amount = undefined;
        if (key === 'projectLocations') {
          const project = projectOptions.value.find(item => item.id === form.projectId);
          for (const k of ['longitude','latitude','radius']) form[k] = project?.[k] ?? undefined;
        }
      };
      const changeRelation = field => {
        if (field.type === 'branch' && form.branch && projectBranch(form.projectId) !== form.branch) {
          form.projectId = '';
          clearProjectLinks();
        }
        if (field.type === 'flow') { form.previousId = form.nextId = form.roleId = ''; }
        if (field.key === 'projectId') {
          if ('branch' in form) form.branch = projectBranch(form.projectId);
          clearProjectLinks();
        }
        if (props.schemaKey === 'organizations' && field.key === 'type') form.parentId = '';
        if (props.schemaKey === 'purchases' && field.key === 'supplierId') {
          const supplier = (state.data.suppliers || []).find(row => row.id === form.supplierId);
          form.supplierContact = supplier?.contact || '';
          form.supplierPhone = supplier?.phone || '';
        }
        if (props.schemaKey !== 'positions') return;
        if (field.key === 'organizationType') form.organizationId = '';
        if (['organizationType', 'organizationId'].includes(field.key)) { form.roleId = ''; form.userId = ''; }
      };
      const generatePassword = () => {
        const bytes = crypto.getRandomValues(new Uint8Array(12));
        form.password = Array.from(bytes, value => value.toString(16).padStart(2, '0')).join('');
      };
      const attachmentKind = field => ({ photos:'photo', estimate:'estimate', notice:'notice' })[field.key] || 'file';
      const storedAttachmentName = field => dialog.row?.[attachmentKind(field) + 'Name'] || '';
      const openForm = row => openDocument('edit', props.schemaKey, row);
      const initForm = row => {
        dialog.row = row || null;
        Object.keys(form).forEach(key => delete form[key]);
        Object.keys(uploads).forEach(key => delete uploads[key]);
        editableFields.value.forEach(field => {
          const value = row?.[field.key];
          if (field.type === 'file') form[field.key] = storedAttachmentName(field);
          else if (field.type === 'detailTable') form[field.key] = C.detailRows(key,value);
          else if (field.type === 'roleList') form[field.key] = Array.isArray(value) ? [...value] : [];
          else if (field.type === 'checkbox') form[field.key] = ['是',true,'true',1].includes(value);
          else if (['staffLines','salaryLines'].includes(field.type)) form[field.key] = Array.isArray(value) ? value.map(line => ({...line})) : [];
          else if (field.initial != null && value == null) form[field.key] = field.initial;
          else if (field.type === 'items') form[field.key] = row ? legacyItems(row).map(line => ({ ...line })) : [];
          else if (field.type === 'purchaseMulti') form[field.key] = Array.isArray(row?.purchaseIds) && row.purchaseIds.length ? [...row.purchaseIds] : [row?.purchaseId].filter(Boolean);
          else if (value != null) form[field.key] = key === 'projects' && field.key === 'contractAmount' ? num(value) / 10000 : value;
          else if (key === 'purchases' && field.key === 'receiver') form.receiver = state.user.name;
          else if (key === 'projects' && ['latitude','longitude','radius'].includes(field.key)) form[field.key] = undefined;
          else if (props.schemaKey === 'satisfactionSurveys' && field.key === 'name') form.name = state.user.name;
          else if (field.key === 'projectId') form[field.key] = projectOptions.value.find(item => item.id === state.user.projectId)?.id || (projectOptions.value.length === 1 ? projectOptions.value[0].id : '');
          else if (field.type === 'moduleSelection') form[field.key] = [];
          else if (field.type === 'month') form[field.key] = serverMonth();
          else if (field.type === 'date' || ['purchaseDate', 'paymentDate', 'scoreDate', 'recordDate'].includes(field.key)) form[field.key] = serverDate();
          else if (['longitude', 'latitude', 'radius'].includes(field.key)) {
            const project = projectOptions.value.find(item => item.id === form.projectId);
            form[field.key] = project?.[field.key] ?? undefined;
          } else if (field.type === 'select' && !schema.value.workflow && field.key === 'status') {
            const option = field.options?.[0];
            form[field.key] = typeof option === 'object' ? option.value : option || '';
          } else if (field.type === 'number') form[field.key] = undefined;
          else form[field.key] = '';
        });
      };
      const staff = computed(() => (state.data.employees || []).filter(e => e.projectId === form.projectId));
      const lines = C.lineItems(key,form,staff);
      if (props.editorTab && ['bonusRequests','miscPayments'].includes(key)) Vue.watchEffect(() => {
        if (form.details?.length) form.amount = Math.round(form.details.reduce((sum,r) => sum + num(r.amount),0) * 100) / 100;
      });
      const quarter = reactive({ year:'', value:'' });
      if (props.editorTab && key === 'ciAssessments') {
        const [y,q] = String(props.editorTab.row?.period || '').split('-Q');
        quarter.year = y; quarter.value = q || '';
        watch(quarter, () => {
          form.period = quarter.year && quarter.value ? quarter.year + '-Q' + quarter.value : '';
          if (form.period) form.scoreDate = quarter.year + '-' + String(3 * Number(quarter.value) - 2).padStart(2,'0') + '-01';
        });
      }
      if (props.editorTab && ['propertyAssessments','securityAssessments'].includes(key)) watch(() => form.period, period => {
        if (period && !form.scoreDate?.startsWith(period)) form.scoreDate = period + '-01';
      });
      if (props.editorTab && key === 'cashierRecords') Vue.watchEffect(() => {
        if (!('canteenIncome' in form)) return;
        form.income = num(form.canteenIncome) + num(form.marketIncome);
        form.transactions = num(form.canteenCount) + num(form.marketCount);
      });
      const projectBranches = computed(() => [...new Set(projectOptions.value.map(p => p.branch).filter(Boolean))]);
      const locationPicker = reactive({visible:false, query:'', longitude:null, latitude:null});
      const locations = computed(() => projectOptions.value.filter(p => p.longitude != null && p.latitude != null &&
        [p.name,p.location,p.branch].some(t => String(t || '').includes(locationPicker.query))));
      const chooseLocation = () => {
        Object.assign(locationPicker,{ visible:true, query:'', longitude:form.longitude, latitude:form.latitude });
      };
      const applyLocation = () => {
        if (locationPicker.longitude == null || locationPicker.latitude == null) return ElMessage.warning('请选择坐标或填写经纬度');
        Object.assign(form, {longitude:locationPicker.longitude, latitude:locationPicker.latitude});
        locationPicker.visible = false;
      };
      const addPerson = () => form.items.push(key === 'staffAssessments' ?
        { inspector: state.user.name, employeeId:'', position:'', score:100 } : { employeeId:'', actualSalary:0, remark:'' });
      if (props.editorTab && key === 'redBlackEntries') {
        watch(() => form.projectId, id => {
          const p = projectOptions.value.find(row => row.id === id);
          if (p) {
            form.branch = p.branch;
            for (const k of ['manager','secretary','logistics','propertyManager','unitName']) form[k] = p[k] || '';
          }
        });
        watch(() => form.branch, branch => { if (branch && projectBranch(form.projectId) !== branch) form.projectId = ''; });
      }
      if (props.editorTab && key === 'salaryPayments') Vue.watchEffect(() => {
        if (form.items?.length) form.amount = Math.round(form.items.reduce((a,line) => a + num(line.actualSalary),0)*100)/100;
      });
      const emptyItem = () => ({ category: '其他', materialName: '', spec: '', unit: '', quantity: undefined, price: undefined });
      const addItem = key => form[key].push(emptyItem());
      const removeItem = (key, index) => form[key].splice(index, 1);
      const itemAmount = line => Math.round(num(line.actualQuantity ?? line.quantity) * num(line.actualPrice ?? line.price) * 100) / 100;
      const itemsTotal = key => (form[key] || []).reduce((sum, line) => sum + itemAmount(line), 0);
      const receiptQuery = ref(''), receiptSearch = ref('');
      const purchaseChoices = computed(() => (state.data.purchases || []).filter(row => row.receiptStatus === '已收货'
        && (!form.receiptStart || row.purchaseDate >= form.receiptStart)
        && (!form.receiptEnd || row.purchaseDate <= form.receiptEnd)
        && (!form.supplierId || form.supplierId === row.supplierId)
        && (!form.projectId || row.projectId === form.projectId) && num(row.actualAmount) - num(row.paidAmount) > 0.001));
      const receiptLines = computed(() => purchaseChoices.value.filter(row => !receiptSearch.value ||
        [row.orderNo,row.receiptNo,row.materialName,row.category].some(value => value?.includes(receiptSearch.value))));
      const selectedOrders = computed(() => (state.data.purchases || []).filter(row => form.purchaseIds?.includes(row.id)));
      const breakdown = category => money(selectedOrders.value.filter(row => row.category === category).reduce((amount,row) => amount + num(row.actualAmount),0));
      const employee = id => staff.value.find(row => row.id === id) || {};
      const settlementTotal = computed(() => (form.purchaseIds || []).reduce((sum, id) => {
        const row = (state.data.purchases || []).find(item => item.id === id);
        return sum + (row ? num(row.actualAmount) - num(row.paidAmount) : 0);
      }, 0));
      watch(() => form.purchaseIds, ids => {
        if (props.schemaKey !== 'materialPayments') return;
        form.receiptTotal = selectedOrders.value.reduce((sum,row) => sum + num(row.actualAmount),0);
        if (!ids?.length) {
          form.amount = undefined;
          return;
        }
        const first = (state.data.purchases || []).find(row => row.id === ids[0]);
        if (first && !form.projectId) form.projectId = first.projectId;
        if (first && !form.supplierId) form.supplierId = first.supplierId;
        if (first && !form.branch) form.branch = projectBranch(first.projectId);
        if (!dialog.row?.id || !num(form.amount)) form.amount = Math.round(settlementTotal.value * 100) / 100;
      }, { deep: true });

      const onFileChange = (field, event) => {
        const file = event.target.files?.[0];
        delete uploads[field.key];
        form[field.key] = storedAttachmentName(field);
        if (!file) return;
        if (file.size + Object.values(uploads).reduce((sum, item) => sum + item.size,0) > 10 * 1024 * 1024) { ElMessage.error('附件总大小超过 10MB'); event.target.value = ''; return; }
        uploads[field.key] = file;
        form[field.key] = file.name;
      };
      const readAsDataUrl = file => new Promise((resolve, reject) => {
        const reader = new FileReader();
        reader.onload = () => resolve(reader.result);
        reader.onerror = () => reject(new Error('附件读取失败'));
        reader.readAsDataURL(file);
      });
      const save = async submit => {
        try { await formRef.value.validate(); } catch { return; }
        dialog.saving = true;
        try {
          const values = { ...form };
          if (['purchases','materialPayments'].includes(key)) delete values.branch;
          if (key === 'materialPayments' && (!form.receiptEnd || form.receiptStart > form.receiptEnd)) return ElMessage.warning('请选择有效的收货时间区间');
          if (key === 'profitDistributions' && (values.companyRatio == null || values.companyRatio === '' || !(values.companyRatio >= 0 && values.companyRatio <= 100))) return ElMessage.warning('请填写 0 至 100 的分配比例');
          if (key === 'projects' && values.contractAmount != null) values.contractAmount = Math.round(values.contractAmount * 1000000) / 100;
          if (key === 'purchases' && !form.items.some(line => line.materialName?.trim())) return ElMessage.warning('请填写物资清单');
          if (key === 'salaryPayments' && values.items?.length) delete values.employeeId;
          if (key === 'propertyAssessments' && values.period && !values.scoreDate?.startsWith(values.period)) values.scoreDate = values.period + '-01';
          editableFields.value.forEach(field => {
            if (field.transient || field.readonly) { delete values[field.key]; return; }
            if (field.type === 'number') values[field.key] = values[field.key] == null || values[field.key] === '' ? null : Number(values[field.key]);
            if (field.type === 'items') values[field.key] = (values[field.key] || []).filter(line => String(line.materialName || '').trim());
          });
          for (const field of editableFields.value.filter(item => item.type === 'file')) {
            delete values[field.key];
            const file = uploads[field.key];
            if (!file) continue;
            const content = await readAsDataUrl(file);
            const kind = attachmentKind(field);
            values[kind + 'Name'] = file.name;
            values[kind + 'Content'] = content;
          }
          if (props.schemaKey === 'users' && dialog.row && !values.password) delete values.password;
          if (annual) Object.assign(values, { annual:true, year:String(year.value), month:String(year.value) });
          const editing = Boolean(dialog.row?.id);
          const saved = await api(editing ? `/api/records/${props.schemaKey}/${dialog.row.id}` : `/api/records/${props.schemaKey}/new`, {
            method: editing ? 'PUT' : 'POST', body: JSON.stringify(values)
          });
          dialog.row = saved;
          Object.keys(uploads).forEach(key => delete uploads[key]);
          if (submit) await api(`/api/records/${props.schemaKey}/${saved.id}/submit`, { method: 'POST' });
          await refreshBootstrap();
          ElMessage.success(submit ? '保存成功，已提交审批' : '保存成功');
          closeTab(props.editorTab.key);
        } catch (error) {
          if (error instanceof Error) ElMessage.error(error.message);
        } finally { dialog.saving = false; }
      };

      // ---------- 行操作 ----------
      const viewRecord = row => openDocument('view', props.schemaKey, row, { recordId: row.id, snapshot: schema.value.workflow ? null : row });
      const resetAccountPassword = async row => {
        try {
          const { value } = await ElMessageBox.prompt('请输入至少 6 位的新密码', '重置登录密码', {
            inputType: 'password', inputValidator: value => value?.length >= 6 || '密码至少 6 位'
          });
          await api(`/api/records/users/${encodeURIComponent(row.id)}`, { method: 'PUT', body: JSON.stringify({ password: value }) });
          ElMessage.success('密码已重置');
        } catch (error) { if (error instanceof Error) ElMessage.error(error.message); }
      };
      const downloadFile = row => downloadAttachment(props.schemaKey, row.id, 'file', row.fileName);
      const submitRecord = row => {
        ElMessageBox.confirm('确定提交该记录进入审批流程吗？提交后审批期间不可修改。', '提交确认', { type: 'warning' })
          .then(async () => { await api(`/api/records/${props.schemaKey}/${row.id}/submit`, { method: 'POST' }); await refreshBootstrap(); ElMessage.success('已提交审批'); load(); })
          .catch(error => { if (error instanceof Error) ElMessage.error(error.message); });
      };
      const deleteRecord = row => {
        ElMessageBox.confirm('删除后不可恢复，确定删除这条记录吗？', '删除确认', { type: 'error', confirmButtonText: '删除' })
          .then(async () => { await api(`/api/records/${props.schemaKey}/${row.id}`, { method: 'DELETE' }); ElMessage.success('删除成功'); load(); })
          .catch(error => { if (error instanceof Error) ElMessage.error(error.message); });
      };
      const receipt = reactive({ visible:false, row:null, items:[], saving:false });
      const saveReceipt = async () => {
        if (receipt.saving) return;
        receipt.saving = true;
        try {
          await api('/api/records/purchases/' + receipt.row.id + '/receive', {method:'POST',body:JSON.stringify({items:receipt.items})});
          receipt.visible = false;
          await refreshBootstrap(); await load(); ElMessage.success('收货成功');
        } catch (error) { ElMessage.error(error.message); }
        finally { receipt.saving = false; }
      };
      const receive = row => {
        if (row.items?.length) {
          receipt.row = row;
          receipt.items = row.items.map(item => ({ ...item, actualQuantity:item.actualQuantity ?? item.quantity, actualPrice:item.actualPrice ?? item.price }));
          receipt.visible = true;
          return;
        }
        ElMessageBox.prompt('请输入实收数量和实收单价，格式：数量,单价', '采购收货验收', {
          inputValue: `${row.actualQuantity || row.quantity},${row.actualPrice || row.price}`,
          inputPattern: /^\s*\d+(\.\d+)?\s*,\s*\d+(\.\d+)?\s*$/, inputErrorMessage: '请输入数量,单价'
        }).then(async ({ value }) => {
          const [actualQuantity, actualPrice] = value.split(',').map(Number);
          await api(`/api/records/purchases/${row.id}/receive`, { method: 'POST', body: JSON.stringify({ actualQuantity, actualPrice, receiptRemark: '现场验收入库' }) });
          await refreshBootstrap(); ElMessage.success('收货成功，已生成收货单号'); load();
        }).catch(error => { if (error instanceof Error) ElMessage.error(error.message); });
      };
      const repeatPurchase = row => openForm({ ...row, id: undefined, orderNo: '', billNo: '', status: '草稿', receiptStatus: '未收货', actualQuantity: 0, actualPrice: 0, actualAmount: 0, paidAmount: 0 });
      // 结算：把选中的已收货单据带入物资付款新增页。
      const settle = () => {
        const chosen = selected.value.filter(row => row.receiptStatus === '已收货' && num(row.actualAmount) - num(row.paidAmount) > 0.001);
        if (!chosen.length) return ElMessage.warning('请选择已收货且仍有未付余额的收货单');
        if (new Set(chosen.map(row => row.projectId)).size > 1) return ElMessage.warning('同一付款单只能结算同一项目的收货单');
        if (new Set(chosen.map(row => row.supplierId)).size > 1) return ElMessage.warning('同一付款单只能结算同一供应商的收货单');
        if (!canView('materialPayments')) return ElMessage.warning('没有物资付款模块的权限');
        const dates = chosen.map(row => row.purchaseDate).filter(Boolean).sort();
        openDocument('edit', 'materialPayments', {
          projectId: chosen[0].projectId, supplierId: chosen[0].supplierId, purchaseIds: chosen.map(row => row.id),
          receiptStart: dates[0] || '', receiptEnd: dates[dates.length - 1] || '',
          amount: Math.round(chosen.reduce((sum, row) => sum + num(row.actualAmount) - num(row.paidAmount), 0) * 100) / 100
        });
      };
      const showFlow = async (module = key) => {
        try {
          const definitions = await api('/api/workflow-definitions?module=' + encodeURIComponent(module));
          const flow = definitions.find(item => item.module === module && Number(item.enabled)) || definitions.find(item => item.module === module);
          if (!flow) return ElMessage.info('该模块暂无流程定义');
          flowDialog.name = flow.flowName;
          flowDialog.nodes = [{ nodeName: '发起', assigneeName: '业务发起人', status: '已配置' },
            ...(flow.nodes || []).map(node => ({ nodeName: node.nodeName, assigneeName: node.approverValue, status: '已配置' })),
            { nodeName: '流程完成', status: '已配置' }];
          flowDialog.visible = true;
        } catch (error) { ElMessage.error(error.message); }
      };
      const batchDelete = () => {
        if (!selected.value.length) return ElMessage.warning('请先选择要删除的记录');
        ElMessageBox.confirm(`确定删除选中的 ${selected.value.length} 条记录吗？已审批数据将被跳过。`, '批量删除', { type: 'error' })
          .then(async () => {
            let success = 0, errors = 0, skipped = 0;
            for (const row of selected.value) {
              if (['已审批', '待审批', '已签订'].includes(row.status)) { skipped++; continue; }
              try { await api(`/api/records/${props.schemaKey}/${row.id}`, { method: 'DELETE' }); success++; } catch { errors++; }
            }
            selected.value = [];
            if (success) await refreshBootstrap();
            if (skipped) ElMessage.info('已跳过 ' + skipped + ' 条锁定记录');
            ElMessage[errors ? 'warning' : 'success'](`删除完成：成功 ${success} 条${errors ? `，失败 ${errors} 条` : ''}`);
            load();
          }).catch(error => { if (error instanceof Error) ElMessage.error(error.message); });
      };
      // ---------- 导入导出 Excel ----------
      const exportExcel = async () => {
        try {
          const data = { records: schema.value.summary || grouped ? await loadSummary() : await loadSummarySource(key,recordParams()) };
          const exportColumns = columns.value.filter(column => column.key !== 'operation');
          const headers = ['序号', ...exportColumns.map(column => column.group ? column.group + ' / ' + column.label : column.label)];
          const body = data.records.map((row, index) => [index + 1,
            ...exportColumns.map(column => column.money && row[column.key] != null ? Number(String(column.text(row)).replaceAll(',','')) : column.text(row))]);
          const blob = window.WuyeExcel.writeXlsx(schema.value.title, headers, body);
          const link = document.createElement('a');
          link.href = URL.createObjectURL(blob);
          link.download = `${schema.value.title}.xlsx`;
          link.click();
          setTimeout(() => URL.revokeObjectURL(link.href), 2000);
          ElMessage.success(`已导出 ${body.length} 条`);
        } catch (error) { ElMessage.error(error.message || '导出失败'); }
      };
      const importExcel = () => {
        const input = document.createElement('input');
        input.type = 'file';
        input.accept = '.xlsx,.csv';
        input.onchange = async () => {
          const file = input.files?.[0];
          if (!file) return;
          try {
            const data = await window.WuyeExcel.readSheet(file);
            if (data.length < 2) return ElMessage.warning('文件中没有可导入数据');
            const headers = data[0].map(header => {
              const label = String(header).trim();
              const field = schema.value.fields.find(f => f.label === label || f.key === label);
              const column = columns.value.find(c => (c.group ? c.group + ' / ' : '') + c.label === label);
              return field || column?.field || (['rank','adjustedScore'].includes(column?.key) ? column : null);
            });
            if (!headers.some(Boolean)) throw new Error('表头中没有可识别的字段');
            let success = 0, failures = 0;
            for (let i = 1; i < data.length; i++) {
              try {
                const record = {};
                headers.forEach((field,index) => {
                  let value = data[i][index];
                  if (!field || field.auto || field.readonly || value == null || value === '' || value === '—') return;
                  if (field.type in referenceSources) {
                    const options = optionsFor(field,record,false).filter(o => o.value === String(value) || o.label === value || o.label?.split(' · ')[0] === value);
                    if (options.length !== 1) throw new Error('无法唯一匹配' + field.label);
                    value = options[0].value;
                  }
                  if (key === 'projects' && field.key === 'contractAmount' && String(data[0][index]).includes('万元')) value = Number(value) * 10000;
                  record[field.key] = value;
                });
                if (!Object.keys(record).length) continue;
                await api('/api/records/' + props.schemaKey + '/new', { method: 'POST', body: JSON.stringify(record) }); success++;
              } catch (error) { if (!failures++) ElMessage.error('第 ' + (i+1) + ' 行：' + error.message); }
            }
            await refreshBootstrap();
            ElMessage[failures ? 'warning' : 'success'](`导入完成：成功 ${success} 条，失败 ${failures} 条`);
            load();
          } catch (error) { ElMessage.error(error.message || '导入失败'); }
        };
        input.click();
      };

      const voucher = row => {
        const chooser = document.createElement('input');
        chooser.type = 'file';
        chooser.accept = '.jpg,.jpeg,.png,.pdf,.docx,.xlsx';
        chooser.onchange = async () => {
          const file = chooser.files[0];
          if (!file || file.size > 10485760) return ElMessage.warning('请选择 10MB 以内的凭证');
          try {
            if (row.voucherName) await ElMessageBox.confirm('替换当前支付凭证？', '上传支付凭证');
            await api('/api/records/' + key + '/' + row.id + '/voucher', { method:'POST',
              body: JSON.stringify({ fileName:file.name, fileContent:await readAsDataUrl(file) }) });
            await load(); ElMessage.success('支付凭证已上传');
          } catch (error) { if (error instanceof Error) ElMessage.error(error.message); }
        };
        chooser.click();
      };
      const printForm = () => {
        document.body.classList.add('print-workflow');
        try { window.print(); } finally { document.body.classList.remove('print-workflow'); }
      };
      const permissionRoles = computed(() => (state.data.roleDirectory || []).filter(role => role.roleCode !== 'ADMIN')
        .map(role => ({ value: role.id, label: [role.name, role.organizationType].filter(Boolean).join(' · ') })));
      const rolePicker = reactive({ visible: false, role: '', codes: [] });
      const setRoles = row => {
        openPage('permissionSettings');
        if (state.active === 'permissionSettings') {
          state.tabs.find(tab => tab.key === 'permissionSettings').moduleFilter = row.code;
        }
      };
      const openRole = async (row, codes = []) => {
        try {
          const role = (await loadSummarySource('permissionSettings')).find(r => r.id === row.id);
          if (!role) return ElMessage.info('请选择可配置的业务角色');
          if (codes.length && state.tabs.some(tab => tab.kind === 'edit' && tab.module === 'permissionSettings' && tab.row?.id === role.id)) {
            return ElMessage.warning('该角色的权限正在编辑，请先保存或关闭编辑页');
          }
          role.modules = [...new Set([...(role.modules || []), ...codes])];
          rolePicker.visible = false;
          openDocument('edit', 'permissionSettings', role);
        } catch (error) { ElMessage.error(error.message); }
      };
      const configurePermissions = () => {
        const library = key === 'permissionLibrary';
        const codes = library ? selected.value.map(row => row.code) : [filters.code].filter(Boolean);
        if (library && !codes.length) return ElMessage.warning('请先选择要添加到角色的模块');
        if (!library && filters.name) return openRole({ id: filters.name }, codes);
        Object.assign(rolePicker, { visible: true, role: '', codes });
      };
      const accountFromSupplier = () => {
        if (selected.value.length !== 1) return ElMessage.warning('请选择一家供应商');
        const row = selected.value[0];
        openDocument('edit','users',{ name:row.contact || row.name, phone:row.phone, username:row.phone || row.code });
      };
      const approvePlans = async () => {
        if (!selected.value.length) return ElMessage.warning('请先选择待审批的方案');
        try {
          const tasks = (await api('/api/todos?box=todo')).filter(t => t.module === key && t.canApprove && selected.value.some(r => r.id === t.recordId));
          if (!tasks.length) return ElMessage.warning('没有可由您审批的方案');
          await ElMessageBox.confirm('确认通过所选方案的当前审批节点？共 ' + tasks.length + ' 条', '审核通过');
          for (const t of tasks) await api('/api/approvals/' + t.id,{method:'POST',body:JSON.stringify({action:'pass',comment:'审核通过'})});
          await refreshBootstrap(); await load();
        } catch (error) { if (error instanceof Error) ElMessage.error(error.message); }
      };
      const sourcePicker = reactive({visible:false, action:'', sources:[]});
      const showSources = action => {
        const sources = schema.value.summary.sources.filter(canView);
        if (!sources.length) return ElMessage.warning('没有源台账的访问权限');
        Object.assign(sourcePicker,{ visible:true,action,sources });
      };
      const useSource = source => {
        sourcePicker.visible = false;
        if (sourcePicker.action === '流程变更') return showFlow(source);
        const row = selected.value.length === 1 ? selected.value[0] : {};
        const projectId = row.projectId || filters.projectId;
        if (sourcePicker.action === '新增') return openDocument('edit',source,{ projectId,category:row.category });
        openPage(source);
        if (state.active === source) {
          const tab = state.tabs.find(item => item.key === source);
          tab.sourceProject = projectId;
          tab.importFromSummary = sourcePicker.action === '导入Excel';
        }
      };
      const externalSync = label => ElMessageBox.alert('本地服务未配置外部数据源。可使用导入Excel载入已授权的数据文件。', label);
      const year = ref(Number(props.editorTab?.row?.year || serverDate().slice(0,4)));
      const annual = !!(props.editorTab?.annual || props.editorTab?.row?.annual);
      const years = Array.from({length:11}, (_,i) => year.value - 5 + i);
      const loadFlows = async () => {
        if (key !== 'workflowNodes') return;
        try { flows.value = await api('/api/workflow-definitions'); }
        catch (error) { ElMessage.error(error.message); }
      };
      if (props.editorTab) {
        initForm(props.editorTab.row);
        if (['purchases','materialPayments','salaryPayments'].includes(key)) form.branch = projectBranch(form.projectId);
        if (key === 'materialPayments') {
          form.receiptEnd = dialog.row?.receiptEnd || '';
          watch(() => [form.projectId,form.receiptStart,form.receiptEnd,form.supplierId], () => {
            const valid = new Set(purchaseChoices.value.map(row => row.id));
            form.purchaseIds = (form.purchaseIds || []).filter(id => valid.has(id));
          });
        }
        if (key === 'materialPayments') watch(() => form.supplierId, id => {
          const supplier = (state.data.suppliers || []).find(row => row.id === id);
          for (const k of ['bank','bankName','accountNo']) form[k] = supplier?.[k] || '';
        }, { immediate: !dialog.row?.id });
        if (key === 'workflowNodes') {
          for (const f of schema.value.fields) f.calculated = f.key !== 'roleId' && (Number(dialog.row?.enabled) === 1 || !!dialog.row?.publishedAt || (f.type === 'flow' && !!dialog.row?.id));
        }
        loadFlows();
      }
      else {
        resetState(); refreshNodes(); loadFlows();
        if (key === 'permissionSettings') {
          const tab = state.tabs.find(tab => tab.key === key);
          filters.code = tab?.moduleFilter || '';
          if (tab) delete tab.moduleFilter;
        }
        const entry = state.tabs.find(tab => tab.key === key);
        if (entry?.sourceProject && 'projectId' in filters) filters.projectId = entry.sourceProject;
        if (entry?.importFromSummary) nextTick(importExcel);
        if (entry) { delete entry.sourceProject; delete entry.importFromSummary; }
        nextTick(load);
        watch(() => state.workflowFilter, value => { if (value && key === 'workflowNodes') { refreshNodes(); search(); } });
      }
      return { layout, actions, columnGroups, openDocument, openPage, staff, addPerson, flows, year, years, annual, quarter,
        printForm, openRole, setRoles, configurePermissions, rolePicker, permissionRoles, menuTitles,
        accountFromSupplier, externalSync, sourcePicker, showSources, useSource, approvePlans, voucher, receipt, saveReceipt, downloadAttachment,
        state, schema, filters, filterFields, filterOptions, page, size, total, totals, sort, sortOptions, rows, selected, dialog, form, formRef,
        rules, columns, sumFields, summaryMethod, editableFields, formSections, canEdit, canEditRow, projectOptions, showProjectFilter, moduleGroups,
        optionsFor, changeRelation, generatePassword, flowDialog, isAdmin, canView, money, displayText, isStatusValue, statusType, isMoneyField, num,
        load, search, reset, openForm, onFileChange, storedAttachmentName, save, closeTab, viewRecord, resetAccountPassword, downloadFile, submitRecord,
        deleteRecord, receive, repeatPurchase, settle, showFlow, batchDelete, exportExcel, importExcel,
        advanced, lines, receiptLines, employee, receiptSearch, receiptQuery, breakdown, projectBranches, locationPicker, chooseLocation, locations, applyLocation, addItem, removeItem, itemAmount, itemsTotal, purchaseChoices, settlementTotal, projectName, projectBranch, relationName };
    },
    template: `
      <section v-if="!editorTab" class="list-page" v-loading="state.loading">
        <form class="filter-bar" @submit.prevent="search">
          <div v-for="field in filterFields" :key="field.key" class="filter-item">
            <label>{{ field.label }}:</label>
            <div v-if="field.type === 'dateRange'" class="range-inputs">
              <input v-model="filters[field.key][0]" :type="field.control === 'monthRange' ? 'month' : 'date'" :aria-label="field.label + '起'" />
              <span>-</span><input v-model="filters[field.key][1]" :type="field.control === 'monthRange' ? 'month' : 'date'" :aria-label="field.label + '止'" />
            </div>
            <select v-else-if="field.control === 'select'" v-model="filters[field.key]" class="filter-control" :aria-label="field.label">
              <option value="">{{ field.any || '请选择' }}</option>
              <option v-for="option in filterOptions(field)" :key="option.value" :value="option.value">{{ option.label }}</option>
            </select>
            <input v-else-if="['keyword','text','month'].includes(field.type)" v-model="filters[field.key]" class="filter-control"
              :aria-label="field.label" :type="field.control || (field.type === 'month' ? 'month' : 'text')" :placeholder="field.placeholder || ''" />
            <el-select v-else v-model="filters[field.key]" :aria-label="field.label" :style="field.width ? {width:field.width+'px'} : {}"
              :placeholder="field.any || '请选择'" clearable filterable :allow-create="schema.key !== 'permissionSettings' && !field.field && !['projectId','branch','id'].includes(field.key)">
              <el-option v-for="option in filterOptions(field)" :key="option.value" :label="option.label" :value="option.value" />
            </el-select>
          </div>
          <div class="filter-actions">
            <el-button native-type="submit" type="primary"><i class="fas fa-search"></i>搜索</el-button>
            <el-button @click="reset"><i class="fas fa-redo"></i>重置</el-button>
            <el-button v-if="schema.settle" class="outline-dark" @click="settle"><i class="fas fa-calculator"></i>结算</el-button>
          </div>
        </form>
        <div class="table-toolbar">
          <el-button v-if="actions.includes('新增') && (canEdit || schema.summary) && !schema.editOnly" class="btn-add" @click="schema.summary ? showSources('新增') : openForm(null)"><i class="fas fa-plus"></i>新增</el-button>
          <template v-if="schema.key === 'pointsAssessments'">
            <el-button v-for="type in ['经济指标考核','事务指标考核']" :key="type" class="btn-add" @click="openForm({category:type})"><i class="fas fa-plus"></i>新增{{ type }}</el-button>
          </template>
          <el-button v-if="actions.includes('删除') && isAdmin() && (canEdit || schema.summary) && !schema.editOnly" class="btn-delete" @click="schema.summary ? showSources('删除') : batchDelete()"><i class="fas fa-trash"></i>删除</el-button>
          <el-button v-if="actions.includes('导出Excel')" class="btn-export" @click="exportExcel"><i class="fas fa-file-export"></i>导出Excel</el-button>
          <el-button v-if="schema.key === 'permissionLibrary'" class="btn-add" @click="configurePermissions"><i class="fas fa-th-list"></i>批量添加</el-button>
          <el-button v-if="schema.key === 'permissionSettings'" class="btn-add" @click="configurePermissions"><i class="fas fa-user-tag"></i>设置角色</el-button>
          <el-button v-if="schema.importable && (canEdit || schema.summary)" class="btn-import" @click="schema.summary ? showSources('导入Excel') : importExcel()"><i class="fas fa-file-import"></i>导入Excel</el-button>
          <el-button v-if="schema.flowChange" class="outline-dark" @click="schema.summary ? showSources('流程变更') : showFlow()"><i class="fas fa-check-circle"></i>流程变更</el-button>
          <el-button v-if="actions.includes('按年录入') && canEdit" class="btn-add" @click="openDocument('edit',schema.key,null,{annual:true})"><i class="fas fa-plus"></i>按年录入</el-button>
          <el-button v-if="actions.includes('审核通过')" class="btn-add" @click="approvePlans"><i class="fas fa-check"></i>审核通过</el-button>
          <el-button v-if="actions.includes('生成账号') && isAdmin()" class="btn-add" @click="accountFromSupplier"><i class="fas fa-user-plus"></i>生成账号</el-button>
          <el-button v-for="label in actions.filter(a => a.startsWith('同步'))" :key="label" class="btn-export" @click="externalSync(label)"><i class="fas fa-sync"></i>{{ label }}</el-button>
        </div>
        <div class="table-wrap" :class="{ 'empty-table': !rows.length }">
          <el-table :data="rows" class="enterprise-table" border height="100%" empty-text=" "
            :show-summary="rows.length > 0 && sumFields.length > 0" :summary-method="summaryMethod" @selection-change="selected = $event">
            <el-table-column type="selection" width="40" />
            <el-table-column type="index" label="序号" width="60" :index="index => (page - 1) * size + index + 1" />
            <template v-for="column in columnGroups" :key="column.key">
              <el-table-column v-if="column.children" :label="column.label">
                <el-table-column v-for="child in column.children" :key="child.key" :prop="child.key" :label="child.label" :min-width="child.width" show-overflow-tooltip>
                  <template #default="{ row }">{{ child.text(row) }}</template>
                </el-table-column>
              </el-table-column>
              <el-table-column v-else :prop="column.key" :label="column.label" :min-width="column.width || 140" show-overflow-tooltip>
                <template #default="{ row }">
                  <el-button v-if="column.link" link type="primary" class="table-link" @click="viewRecord(row)">{{ column.text(row) }}</el-button>
                  <el-button v-else-if="column.key === 'hasVoucher' && row.voucherName" link type="primary" @click="downloadAttachment(schema.key,row.id,'voucher',row.voucherName)">下载</el-button>
                  <el-button v-else-if="schema.key === 'permissionSettings' && column.key === 'name'" link type="primary" @click="openRole(row)">{{ row.name }}</el-button>
                  <span v-else :class="{ money:column.money }">{{ column.text(row) }}</span>
                </template>
              </el-table-column>
            </template>
            <el-table-column v-if="!layout || layout.actionWidth" label="操作" fixed="right" :width="layout?.actionWidth || 190">
              <template #default="{ row }">
                <el-button v-if="canEditRow(row)" link type="primary" @click="openForm(row)"><i class="fas fa-edit"></i>编辑</el-button>
                <el-button v-else link type="primary" @click="viewRecord(row)"><i class="fas fa-info-circle"></i>详情</el-button>
                <el-button v-if="schema.key === 'purchases' && row.status === '已审批' && row.receiptStatus !== '已收货'" link type="success" @click="receive(row)">收货</el-button>
                <el-button v-if="schema.key === 'users'" link type="primary" @click="resetAccountPassword(row)">重置密码</el-button>
                <el-button v-if="schema.key === 'roles' && row.roleCode !== 'ADMIN'" link type="primary" @click="openRole(row)">权限设置</el-button>
                <el-button v-if="schema.key === 'permissionLibrary'" link type="primary" @click="setRoles(row)"><i class="fas fa-user-tag"></i>设置角色</el-button>
                <el-button v-if="schema.workflow && ['草稿','已驳回'].includes(row.status)" link type="warning" @click="submitRecord(row)">提交</el-button>
                <el-button v-if="['materialPayments','salaryPayments'].includes(schema.key) && row.status === '已审批'" link type="primary" @click="voucher(row)">上传支付凭证</el-button>
                <el-button v-if="schema.key === 'library' && row.fileName" link type="success" @click="downloadFile(row)">下载</el-button>
                <el-button v-if="schema.key === 'assessmentTemplates'" link type="primary" @click="openForm({...row,id:undefined})">复制</el-button>
              </template>
            </el-table-column>
          </el-table>
        </div>
        <el-dialog v-if="['permissionLibrary','permissionSettings'].includes(schema.key)" v-model="rolePicker.visible" title="设置角色" width="min(460px,95vw)" append-to-body>
          <p v-if="rolePicker.codes.length">已选模块　{{ rolePicker.codes.map(code => menuTitles[code] || code).join('、') }}</p>
          <el-select v-model="rolePicker.role" aria-label="选择角色" filterable placeholder="请选择角色">
            <el-option v-for="item in permissionRoles" :key="item.value" :value="item.value" :label="item.label" />
          </el-select>
          <template #footer>
            <el-button @click="rolePicker.visible = false">取消</el-button>
            <el-button type="primary" :disabled="!rolePicker.role" @click="openRole({ id: rolePicker.role }, rolePicker.codes)">编辑权限</el-button>
          </template>
        </el-dialog>
        <el-dialog v-model="sourcePicker.visible" :title="sourcePicker.action + ' · 选择源台账'" width="min(520px,95vw)" append-to-body>
          <p v-if="sourcePicker.action==='删除'">汇总由业务明细自动生成。请进入源台账，核对并选择需要删除的明细。</p>
          <p v-else-if="sourcePicker.action==='导入Excel'">请按源台账的字段导入明细。导入成功后，汇总将随明细更新。</p>
          <div class="source-options"><el-button v-for="source in sourcePicker.sources" :key="source" @click="useSource(source)">{{ menuTitles[source] }}</el-button></div>
        </el-dialog>
        <el-dialog v-model="receipt.visible" title="采购收货验收" width="min(920px,95vw)" append-to-body>
          <el-table :data="receipt.items" border class="enterprise-table">
            <el-table-column label="物资名称" prop="materialName" min-width="140" />
            <el-table-column label="单位" prop="unit" />
            <el-table-column label="收货数量" min-width="160"><template #default="{row}"><el-input-number v-model="row.actualQuantity" :min="0" :controls="false" /></template></el-table-column>
            <el-table-column label="收货价格(元)" min-width="160"><template #default="{row}"><el-input-number v-model="row.actualPrice" :min="0" :precision="2" :controls="false" /></template></el-table-column>
            <el-table-column label="收货总价(元)" min-width="120"><template #default="{row}">{{ money(num(row.actualQuantity)*num(row.actualPrice)) }}</template></el-table-column>
          </el-table>
          <template #footer><el-button @click="receipt.visible=false">取消</el-button><el-button type="primary" @click="saveReceipt" :loading="receipt.saving">确认收货</el-button></template>
        </el-dialog>
        <el-alert v-if="schema.summary && schema.summary.sources.some(source => !canView(source))" title="查看此汇总需要源台账的访问权限" type="info" :closable="false" />
        <pager-bar v-model:page="page" v-model:size="size" v-model:sort="sort" :total="total" :sort-options="sortOptions" @change="load" />
        <el-dialog v-model="flowDialog.visible" :title="flowDialog.name" class="diagram-dialog" width="min(620px, calc(100vw - 32px))" top="5vh" append-to-body>
          <approval-diagram :nodes="flowDialog.nodes" />
        </el-dialog>
      </section>

      <article v-else class="workspace-document ledger-editor" :data-module="schema.key">
        <el-form ref="formRef" :model="form" :rules="rules" label-width="130px" class="document-body enterprise-form" @submit.prevent>
          <wuye-document v-if="['responsibilities','profitDistributions'].includes(schema.key)" :module="schema.key" :form="form" :record="dialog.row" :projects="projectOptions" :accounts="state.data.accounts" />
          <wuye-planning v-if="schema.key === 'plans'" :form="form" :record="dialog.row" :projects="projectOptions" :suppliers="state.data.suppliers" />
          <wuye-tender v-if="schema.key === 'tenders'" :form="form" :record="dialog.row" :projects="projectOptions" />
          <template v-for="section in formSections" :key="section.title">
            <div v-if="section.title !== '基本信息'" class="section-bar">{{ section.title }}</div>
            <div class="enterprise-form-grid">
              <div v-for="field in section.fields" :key="field.key" :class="{ 'line-field': ['items','staffLines','salaryLines','detailTable','breakdown','purchaseMulti'].includes(field.type), 'full-field': field.full || ['textarea', 'items', 'purchaseMulti', 'moduleSelection'].includes(field.type) }">
                <el-form-item :label="annual && field.key === 'month' ? '年份' : field.label + ':'" :prop="field.key">
                  <select v-if="annual && field.key === 'month'" v-model="year" aria-label="年份" class="year-select"><option v-for="y in years" :key="y" :value="y">{{ y }}年</option></select>
                  <div v-else-if="field.type === 'dateSpan'" class="form-pair">
                    <input class="date-control" type="date" v-model="form.receiptStart" aria-label="收货开始日期"> ~
                    <input class="date-control" type="date" v-model="form.receiptEnd" aria-label="收货结束日期">
                  </div>
                  <div v-else-if="field.type === 'breakdown'" class="receipt-breakdown">
                    <label v-for="category in ['管理人员食堂','工人食堂','超市']" :key="category">{{ category === '管理人员食堂' ? '项目部食堂' : category }}总价:
                      <el-input disabled :model-value="form.purchaseIds?.length ? breakdown(category) : ''"/>
                    </label>
                  </div>
                  <div class="form-pair" v-else-if="field.type === 'quarter'">
                    <select v-model="quarter.year" aria-label="选择年份" class="date-control">
                      <option value="">选择年份</option><option v-for="i in 5" :key="i">{{ year - i + 1 }}</option>
                    </select>
                    <select v-model="quarter.value" aria-label="选择季度" class="date-control">
                      <option value="">选择季度</option><option v-for="(value,i) in ['一','二','三','四']" :key="i" :value="i+1">第{{ value }}季度</option>
                    </select>
                  </div>
                  <el-select v-else-if="field.type === 'roleList'" multiple clearable filterable v-model="form[field.key]" placeholder="不限制角色">
                    <el-option v-for="role in state.data.roleDirectory" :key="role.id" :value="role.id" :label="role.name" />
                  </el-select>
                  <el-checkbox v-else-if="field.type === 'checkbox'" v-model="form[field.key]" :aria-label="field.label" />
                  <wuye-details v-else-if="field.type === 'detailTable'" :module="schema.key" :category="form.category" :rows="form.details" />
                  <div v-else-if="['staffLines','salaryLines'].includes(field.type)" class="items-editor">
                    <div class="table-toolbar">
                      <el-button class="btn-add" @click="field.type === 'items' ? addItem(field.key) : addPerson()"><i class="fas fa-plus"></i>新增</el-button>
                      <el-button class="btn-delete" @click="lines.del"><i class="fas fa-trash"></i>删除</el-button>
                      <el-button class="btn-export" @click="lines.download"><i class="fas fa-file-export"></i>导出Excel</el-button>
                      <el-button class="btn-import" @click="lines.upload"><i class="fas fa-file-import"></i>导入Excel</el-button>
                    </div>
                    <el-table :data="form.items" class="enterprise-table" border @selection-change="rows => lines.selected.value = rows">
                      <el-table-column type="selection" width="40" />
                      <el-table-column type="index" label="序号" width="60" />
                      <el-table-column v-if="field.type === 'staffLines'" label="项目检查人" min-width="140"><template #default="{ row }"><el-input v-model="row.inspector" /></template></el-table-column>
                      <el-table-column :label="field.type === 'staffLines' ? '物业人员' : '姓名'" min-width="135"><template #default="{ row }">
                        <el-select v-model="row.employeeId" filterable><el-option v-for="p in staff" :key="p.id" :value="p.id" :label="p.name" /></el-select>
                      </template></el-table-column>
                                            <template v-if="field.type === 'salaryLines'">
                        <el-table-column v-for="[k,label] in [['category','岗位'],['entryDate','入职时间'],['idCard','身份证']]" :key="k" :label="label" min-width="140"><template #default="{row}">{{ employee(row.employeeId)[k] }}</template></el-table-column>
                        <el-table-column label="考勤天数" width="100"><template #default="{row}"><el-input-number v-model="row.attendanceDays" :min="0" :max="31" :controls="false"/></template></el-table-column>
                        <el-table-column label="应发工资" width="130"><template #default="{row}"><el-input-number v-model="row.grossSalary" :min="0" :precision="2" :controls="false"/></template></el-table-column>
                      </template>
                      <el-table-column v-if="field.type === 'staffLines'" label="岗位" min-width="140"><template #default="{ row }"><el-input v-model="row.position" /></template></el-table-column>
                      <el-table-column v-if="field.type === 'staffLines'" label="分数" min-width="110"><template #default="{ row }"><el-input-number v-model="row.score" :controls="false" :min="0" :max="100" /></template></el-table-column>
                      <el-table-column v-else label="实发工资" min-width="150"><template #default="{ row }"><el-input-number v-model="row.actualSalary" :controls="false" :precision="2" :min="0" /></template></el-table-column>
                                            <template v-if="field.type === 'salaryLines'">
                        <el-table-column v-for="[k,label] in [['bank','开户行'],['bankName','户名'],['accountNo','银行卡号']]" :key="k" :label="label" min-width="145"><template #default="{row}">{{ employee(row.employeeId)[k] }}</template></el-table-column>
                      </template>
                      <el-table-column v-if="field.type === 'salaryLines'" label="备注" min-width="160"><template #default="{row}"><el-input v-model="row.remark" /></template></el-table-column>
                      <el-table-column label="操作" width="80" fixed="right"><template #default="{ $index }"><el-button link type="danger" @click="form.items.splice($index,1)">删除</el-button></template></el-table-column>
                    </el-table>
                  </div>
                  <!-- 物资清单 -->
                  <div v-else-if="field.type === 'items'" class="items-editor">
                    <div class="table-toolbar">
                      <el-button class="btn-add" @click="field.type === 'items' ? addItem(field.key) : addPerson()"><i class="fas fa-plus"></i>新增</el-button>
                      <el-button class="btn-delete" @click="lines.del"><i class="fas fa-trash"></i>删除</el-button>
                      <el-button class="btn-export" @click="lines.download"><i class="fas fa-file-export"></i>导出Excel</el-button>
                      <el-button class="btn-import" @click="lines.upload"><i class="fas fa-file-import"></i>导入Excel</el-button>
                    </div>
                    <el-table :data="form.items" class="enterprise-table" empty-text=" " show-summary :summary-method="() => ['','合计','','','','','','','','', money(itemsTotal(field.key)),'']" border @selection-change="rows => lines.selected.value = rows">
                      <el-table-column type="selection" width="40" />
                      <el-table-column type="index" label="序号" width="60" />
                      <el-table-column label="物资分类" min-width="140"><template #default="{ row }"><el-select v-model="row.category" filterable allow-create><el-option v-for="option in ['米面油','肉蛋禽','蔬菜','食材调料','超市物资','设备设施','其他']" :key="option" :value="option" :label="option" /></el-select></template></el-table-column>
                      <el-table-column label="物资名称" min-width="150"><template #default="{ row }"><el-input v-model="row.materialName" placeholder="请输入" /></template></el-table-column>
                      <el-table-column label="规格型号" min-width="120"><template #default="{ row }"><el-input v-model="row.spec" placeholder="请输入" /></template></el-table-column>
                      <el-table-column label="单位" width="100"><template #default="{ row }"><el-input v-model="row.unit" placeholder="斤/件" /></template></el-table-column>
                      <el-table-column label="采购数量" width="130"><template #default="{ row }"><el-input-number v-model="row.quantity" :min="0" :controls="false" :precision="2" /></template></el-table-column>
                      <el-table-column label="采购单价(元)" width="140"><template #default="{ row }"><el-input-number v-model="row.price" :min="0" :controls="false" :precision="2" /></template></el-table-column>
                      <el-table-column label="收货数量" width="120"><template #default="{row}"><el-input-number v-model="row.actualQuantity" :placeholder="String(row.quantity || '')" :min="0" :controls="false" /></template></el-table-column>
                      <el-table-column label="收货价格(元)" width="130"><template #default="{row}"><el-input-number v-model="row.actualPrice" :placeholder="String(row.price || '')" :min="0" :controls="false" :precision="2" /></template></el-table-column>
                      <el-table-column label="收货总价(元)" width="130"><template #default="{ row }"><span class="money">{{ money(itemAmount(row)) }}</span></template></el-table-column>
                      <el-table-column label="操作" width="80" fixed="right"><template #default="{ $index }"><el-button link type="danger" @click="removeItem(field.key, $index)">删除</el-button></template></el-table-column>
                    </el-table>
                  </div>
                  <!-- 结算收货单 -->
                  <div v-else-if="field.type === 'purchaseMulti'" class="settle-field">
                                          <div class="receipt-filter">
                        <label>收货编号:</label><el-input v-model="receiptQuery" placeholder="请输入收货编号或物资名称" clearable @keyup.enter="receiptSearch=receiptQuery" @clear="receiptSearch=''" />
                        <el-button type="primary" @click="receiptSearch=receiptQuery">筛选</el-button>
                      </div>
                      <el-table :data="receiptLines" class="enterprise-table" border empty-text="暂无符合条件的已收货单">
                        <el-table-column width="40"><template #default="{row}"><input type="checkbox" v-model="form.purchaseIds" :value="row.id" :aria-label="row.orderNo" /></template></el-table-column>
                        <el-table-column type="index" label="序号" width="60" />
                        <el-table-column prop="orderNo" label="收货编号" min-width="150" />
                        <el-table-column prop="category" label="食堂/超市" min-width="110" />
                        <el-table-column prop="materialName" label="物资名称" min-width="150" />
                        <el-table-column prop="purchaseDate" label="收货日期" min-width="120" />
                        <el-table-column label="总价" min-width="100"><template #default="{row}">{{ money(row.actualAmount) }}</template></el-table-column>
                        <el-table-column label="未付余额" min-width="100"><template #default="{row}">{{ money(num(row.actualAmount) - num(row.paidAmount)) }}</template></el-table-column>
                      </el-table>
                      <el-select v-model="form[field.key]" multiple filterable placeholder="请选择已收货且有未付余额的收货单">
                      <el-option v-for="option in purchaseChoices" :key="option.id" :value="option.id"
                        :label="option.orderNo + '｜' + (relationName('supplier', option.supplierId) || '') + '｜未付 ' + money(num(option.actualAmount) - num(option.paidAmount)) + ' 元'" />
                    </el-select>
                    <span v-if="form[field.key]?.length" class="file-help">已选 {{ form[field.key].length }} 张，未付余额合计 {{ money(settlementTotal) }} 元</span>
                  </div>
                  <el-input v-else-if="field.readonly" :model-value="displayText(dialog.row, field)" readonly />
                  <el-checkbox-group v-else-if="field.type === 'moduleSelection'" v-model="form[field.key]" class="module-permissions">
                    <fieldset v-for="(group, index) in moduleGroups" :key="index" class="module-permission-group">
                      <legend>{{ group.title === '其他模块' && group.items.length === 1 ? group.items[0].title : group.title }}</legend>
                      <el-checkbox v-for="option in group.items" :key="option.key" :value="option.key">{{ option.title }}</el-checkbox>
                    </fieldset>
                  </el-checkbox-group>
                  <div v-else-if="field.type === 'project' && ['purchases','materialPayments'].includes(schema.key)" class="form-pair">
                    <el-select v-model="form.branch" placeholder="请选择" clearable filterable @change="changeRelation({type:'branch'})">
                      <el-option v-for="b in projectBranches" :key="b" :value="b" :label="b" />
                    </el-select>
                    <el-select v-model="form.projectId" placeholder="请选择" clearable filterable @change="changeRelation(field)">
                      <el-option v-for="p in optionsFor(field,form,true)" :key="p.value" :value="p.value" :label="p.label" />
                    </el-select>
                  </div>
                  <select v-else-if="field.type === 'select' && !field.creatable && ['projects','purchases'].includes(schema.key)" v-model="form[field.key]" class="date-control" :aria-label="field.label">
                    <option value="">请选择</option>
                    <option v-for="o in optionsFor(field,form,true)" :key="o.value" :value="o.value">{{ o.label }}</option>
                  </select>
                  <el-select v-else-if="['select','branch','flow','node','project','supplier','employee','account','purchase','organization','role','userAccount'].includes(field.type)" v-model="form[field.key]"
                    :allow-create="field.creatable" :disabled="field.calculated || (field.type === 'project' && !isAdmin() && projectOptions.length <= 1) || (schema.key === 'organizations' && ((field.key === 'type' && !!dialog.row?.id) || (field.key === 'parentId' && form.type === '公司')))"
                    clearable filterable @change="changeRelation(field)">
                    <el-option v-for="option in optionsFor(field, form, true)" :key="option.value" :value="option.value" :label="option.label" />
                  </el-select>
                  <div v-else-if="field.unit || field.key === 'latitude'" class="unit-control">
                    <el-input-number v-model="form[field.key]" :min="field.min" :precision="field.money ? 6 : undefined" :controls="false" placeholder="请输入" />
                    <span v-if="field.unit">{{ field.unit }}</span>
                    <el-button v-if="field.key === 'latitude'" class="btn-back" @click="chooseLocation">选择位置</el-button>
                  </div>
                  <el-input-number v-else-if="field.type === 'number'" v-model="form[field.key]" :disabled="field.calculated" :placeholder="field.placeholder || '请输入'" :min="field.min" :max="field.max" :precision="field.money ? 2 : undefined" :controls="false" />
                  <el-input v-else-if="field.type === 'textarea'" v-model="form[field.key]" type="textarea" :rows="4" />
                  <div v-else-if="field.type === 'password'" class="password-entry">
                    <el-input v-model="form[field.key]" type="password" :placeholder="field.placeholder || '请输入密码'" autocomplete="new-password" show-password />
                    <el-button v-if="schema.key === 'users'" @click="generatePassword">生成随机密码</el-button>
                  </div>
                  <input v-else-if="['date','month','time'].includes(field.type)" class="date-control" v-model="form[field.key]" :disabled="field.calculated" :type="field.type" :aria-label="field.label" />
                  <el-date-picker v-else-if="field.type === 'datetime-local'" v-model="form[field.key]" type="datetime" value-format="YYYY-MM-DD HH:mm:00" />
                  <div v-else-if="field.type === 'file'" class="file-field">
                    <label>选择文件<input type="file" :aria-label="field.label" @change="event => onFileChange(field, event)" accept=".pdf,.doc,.docx,.xls,.xlsx,.csv,.png,.jpg,.jpeg"></label>
                    <span class="file-help">{{ field.help || '支持 PDF、Office 文档及图片，附件合计不超过 10MB' }}</span>
                    <span v-if="form[field.key]" class="file-current">当前附件：{{ form[field.key] }}</span>
                  </div>
                  <el-input v-else v-model="form[field.key]" :disabled="field.calculated" :placeholder="field.placeholder || '请输入' + field.label" />
                </el-form-item>
              </div>
            </div>
          </template>
          <el-button v-if="schema.key === 'projects'" link type="primary" class="advanced-toggle" @click="advanced = !advanced">{{ advanced ? '收起' : '更多设置' }}</el-button>
          <el-dialog v-model="locationPicker.visible" title="选择项目位置" width="min(760px,95vw)" append-to-body>
            <el-input v-model="locationPicker.query" placeholder="搜索本地项目名称、地址或分公司" clearable />
            <el-table :data="locations" max-height="260" empty-text="暂无项目坐标，可在下方手动输入" @row-click="p => { locationPicker.longitude=p.longitude; locationPicker.latitude=p.latitude }">
              <el-table-column label="项目" prop="name" />
              <el-table-column label="经度" prop="longitude" />
              <el-table-column label="纬度" prop="latitude" />
            </el-table>
            <div class="location-fields">
              <label>经度 <el-input-number v-model="locationPicker.longitude" :min="-180" :max="180" :controls="false" /></label>
              <label>纬度 <el-input-number v-model="locationPicker.latitude" :min="-90" :max="90" :controls="false" /></label>
            </div>
            <template #footer><el-button @click="locationPicker.visible=false">取消</el-button><el-button type="primary" @click="applyLocation">确定</el-button></template>
          </el-dialog>
          <div v-if="schema.formNote" class="form-note">{{ schema.formNote }}</div>
        </el-form>
        <footer class="document-footer">
          <el-button v-if="(schema.workflow && !['pointsAssessments','leaves'].includes(schema.key)) || schema.key === 'tenders'" type="primary" class="btn-lg save-draft" :disabled="dialog.saving" @click="save(false)">保存</el-button>
          <el-button type="primary" class="btn-lg" :loading="dialog.saving" @click="save(schema.workflow)">提交</el-button>
          <el-button class="btn-print btn-lg" @click="printForm">打印</el-button>
          <el-button class="btn-back btn-lg" :disabled="dialog.saving" @click="closeTab(editorTab.key)">返回</el-button>
        </footer>
      </article>
    `
  };

  const TodoPage = {
    name: 'TodoPage',
    props: { forcedBox: { type: String, default: 'todo' } },
    setup(props) {
      const audit = computed(() => props.forcedBox === 'history');
      const box = ref(props.forcedBox === 'todo' ? state.todoBox : props.forcedBox);
      const emptyFilters = { keyword: '', flowName: '', version: '', billNo: '', projectId: '', branch: '' };
      const filters = reactive({ ...emptyFilters });
      const projects = computed(() => (state.data.projects || []).filter(project =>
        !filters.branch || (project.parentName || project.branch) === filters.branch));
      const branches = computed(() => [...new Set((state.data.projects || []).map(project =>
        project.parentName || project.branch).filter(Boolean))]);
      const parentName = id => state.data.projects?.find(project => project.id === id)?.parentName || projectBranch(id) || '公司专班';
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
      const load = async () => {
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
          page.value = 1;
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
      watch([box, audit], ([value]) => {
        if (props.forcedBox === 'todo') state.todoBox = value;
        rows.value = [];
        selected.value = [];
        reset();
      }, { immediate: true });

      const reminderOpen = ref(false);
      const reminders = ref([]);
      const projectQuery = ref(''), activeQuery = ref('');
      const matches = computed(() => reminders.value.filter(item =>
        item.name.toLowerCase().includes(activeQuery.value.toLowerCase())));
      const reminderKey = id => `wuye:planReminder:${state.user.id}:${id}`;
      const showReminders = () => {
        if (props.forcedBox !== 'todo' || state.planRemindersChecked || !canView('plans')) return;
        state.planRemindersChecked = true;
        reminders.value = (state.data.planReminders || []).filter(item => {
          try { return (localStorage.getItem(reminderKey(item.projectId)) || '') <= serverDate(); }
          catch { return true; }
        }).map(item => ({ ...item, name: projectName(item.projectId), until: '' }));
        reminderOpen.value = reminders.value.length > 0;
      };
      onMounted(showReminders);
      const postpone = item => {
        if (!item.until || item.until <= serverDate()) return ElMessage.warning('请选择今天之后的日期');
        try { localStorage.setItem(reminderKey(item.projectId), item.until); }
        catch { return ElMessage.error('当前浏览器无法保存延期日期'); }
        reminders.value = reminders.value.filter(other => other.projectId !== item.projectId);
        if (!reminders.value.length) reminderOpen.value = false;
        ElMessage.success('本机提醒已延期至 ' + item.until);
      };
      const launchPlan = async item => {
        try {
          const draft = item.draftId
            ? (await api('/api/workflow-detail?module=plans&recordId=' + encodeURIComponent(item.draftId))).record
            : { projectId: item.projectId };
          if (draft.projectId !== item.projectId || ['已审批', '待审批'].includes(draft.status)) {
            return ElMessage.warning('方案已变更，请在专项方案策划中查看');
          }
          reminderOpen.value = false;
          openDocument('edit', 'plans', draft);
        } catch (error) { ElMessage.error(error.message); }
      };
      return { state, box, audit, versions, filters, rows, selected, page, size, sort, visibleRows, batchRunning, projects, changeBranch,
        availableFlows, branches, load, view, batch, reset, reminderOpen, projectQuery, activeQuery, matches,
        serverDate, postpone, launchPlan };
    },
    template: `
      <section class="list-page todo-page" v-loading="state.loading">
        <el-tabs v-if="!audit" v-model="box" class="box-tabs">
          <el-tab-pane label="待办" name="todo" /><el-tab-pane label="已办" name="done" /><el-tab-pane label="历史" name="history" />
        </el-tabs>
        <form class="filter-bar" @submit.prevent="load">
          <div v-if="!audit" class="filter-item"><label for="todo-keyword">关联信息:</label><el-input id="todo-keyword" v-model="filters.keyword" placeholder="请输入关联信息" clearable /></div>
          <div class="filter-item"><label>流程:</label><el-select v-model="filters.flowName" placeholder="请选择流程" clearable filterable @change="filters.version = ''"><el-option v-for="name in availableFlows" :key="name" :value="name" :label="name" /></el-select></div>
          <div v-if="audit" class="filter-item"><label>版本号:</label><el-select v-model="filters.version" placeholder="请选择版本号" clearable filterable><el-option v-for="version in versions" :key="version" :value="version" :label="String(version)" /></el-select></div>
          <div class="filter-item"><label for="todo-bill">数据编号:</label><el-input id="todo-bill" v-model="filters.billNo" clearable /></div>
          <div class="filter-item"><label>单据上级机构:</label><el-select v-model="filters.branch" placeholder="请选择" clearable filterable @change="changeBranch"><el-option v-for="name in branches" :key="name" :value="name" :label="name" /></el-select></div>
          <div class="filter-item"><label>单据所属机构:</label><el-select v-model="filters.projectId" placeholder="请选择" clearable filterable><el-option v-for="project in projects" :key="project.id" :value="project.id" :label="project.name" /></el-select></div>
          <div class="filter-actions">
            <el-button native-type="submit" type="primary"><i class="fas fa-search"></i>搜索</el-button>
            <el-button @click="reset"><i class="fas fa-redo"></i>重置</el-button>
          </div>
        </form>
        <div v-if="box === 'todo'" class="table-toolbar">
          <el-button class="btn-pass" :disabled="batchRunning" @click="batch('pass')"><i class="fas fa-check"></i>批量通过</el-button>
          <el-button class="btn-reject" :disabled="batchRunning" @click="batch('reject')"><i class="fas fa-times"></i>批量驳回</el-button>
          <el-button class="btn-reject" :disabled="batchRunning" @click="batch('reject', true)"><i class="fas fa-times"></i>批量选择性驳回</el-button>
        </div>
        <div class="table-wrap" :class="{ 'empty-table': !visibleRows.length }">
          <el-table :key="box" :data="visibleRows" row-key="id" class="enterprise-table" border height="100%" @selection-change="selected = $event">
            <el-table-column type="selection" width="40" :selectable="row => box !== 'todo' || row.canApprove" />
            <el-table-column type="index" label="序号" width="60" :index="index => (page - 1) * size + index + 1" />
            <el-table-column label="流程名称" width="100"><template #default="{ row }"><el-button class="table-link" type="primary" link @click="view(row)">{{ row.flowName }}</el-button></template></el-table-column>
            <el-table-column v-if="audit" prop="version" label="版本号" width="80" />
            <el-table-column prop="billNo" label="数据编号" width="80" />
            <el-table-column prop="branch" label="单据上级机构" width="120" />
            <el-table-column prop="project" label="单据所属机构" width="120" />
            <el-table-column prop="title" label="标题/备注" min-width="350" />
            <el-table-column prop="currentNode" label="流程节点" width="180" />
            <el-table-column prop="assigned" label="节点审批人" width="120" />
            <el-table-column prop="createdAt" label="接收时间" width="140" />
            <template v-if="box !== 'todo'">
              <el-table-column prop="actualApprover" label="实际审批人" width="120" />
              <el-table-column prop="completedAt" label="审批时间" width="140" />
              <el-table-column prop="elapsed" label="耗时" width="120" />
              <el-table-column prop="comment" label="审批意见" width="280" />
            </template>
            <el-table-column prop="status" label="审批状态" width="80" />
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
        <el-dialog v-model="reminderOpen" title="待办" width="800px" align-center append-to-body
          class="plan-reminder" modal-class="plan-reminder-mask">
          <form class="reminder-search" @submit.prevent="activeQuery = projectQuery.trim()">
            <input v-model="projectQuery" type="search" placeholder="请输入项目名称搜索" aria-label="项目名称">
            <button type="submit">搜索</button>
          </form>
          <article v-for="item in matches" :key="item.projectId" class="reminder-item">
            <div class="reminder-summary">
              <div><span>{{ item.name }}</span> 超过15天未完成后勤物业专项方案编制</div>
              <button type="button" @click="launchPlan(item)">发起方案策划</button>
            </div>
            <form class="reminder-delay" @submit.prevent="postpone(item)">
              <label>延期至 <input v-model="item.until" type="date" :min="serverDate()" required></label>
              <button type="submit">确认</button>
            </form>
          </article>
          <p v-if="!matches.length" class="reminder-empty">暂无匹配的项目</p>
        </el-dialog>
      </section>
    `
  };

  const WorkflowPage = {
    name: 'WorkflowPage',
    props: { editorTab: { type: Object, default: null }, schemaKey: String },
    setup(props) {
      const endpoint = '/api/workflow-definitions';
      const flows = ref([]), selected = ref([]), flow = ref(null);
      const page = ref(1), size = ref(20), sort = ref(''), busy = ref(false);
      const empty = { flowName: '', flowCode: '', version: '', enabled: '' };
      const filters = reactive({ ...empty }), applied = ref({ ...empty });
      const form = reactive({ flowName: '', flowCode: '', version: '', page: '', module: '', ...props.editorTab?.row });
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
        link.href = URL.createObjectURL(window.WuyeExcel.writeXlsx('流程图', headers, body));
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
          const [headers, ...records] = await window.WuyeExcel.readSheet(file);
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
    template: `
      <section v-if="!editorTab" class="list-page workflow-list" v-loading="state.loading">
        <form class="filter-bar" @submit.prevent="search">
          <div class="filter-item"><label for="wf-name">流程名称:</label><el-input id="wf-name" v-model="filters.flowName" placeholder="请输入流程名称" clearable /></div>
          <div class="filter-item"><label for="wf-code">流程编码:</label><el-input id="wf-code" v-model="filters.flowCode" placeholder="请输入流程编码" clearable /></div>
          <div class="filter-item"><label for="wf-version">版本号:</label><el-input id="wf-version" v-model="filters.version" placeholder="请输入版本号" clearable /></div>
          <div class="filter-item"><label for="wf-published">已发布:</label><select id="wf-published" v-model="filters.enabled" class="filter-control">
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
          <el-table :data="visible" row-key="id" class="enterprise-table" border height="100%" @selection-change="selected = $event">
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
          <div class="ro-item"><label for="edit-wf-page">审批页面:</label>
            <el-input v-if="form.id || form.copyFrom" id="edit-wf-page" v-model.trim="form.page" maxlength="255" placeholder="请输入" />
            <el-select v-else id="edit-wf-page" v-model="form.module" filterable placeholder="请输入" @change="form.page = menuTitles[form.module] || form.module">
              <el-option v-for="key in modules" :key="key" :label="menuTitles[key] || key" :value="key" />
            </el-select>
          </div>
          <div class="ro-item"><label class="required" for="edit-wf-version">版本号:</label>
            <el-input id="edit-wf-version" v-model="form.version" inputmode="numeric" placeholder="请输入，发布时须大于同编码已有版本" />
          </div>
          <div class="ro-item full-field"><label>已发布:</label><div class="ro-value">否（未发布）</div></div>
        </div>
        <footer class="document-footer">
          <el-button native-type="submit" type="primary" class="btn-lg" :loading="busy">提交</el-button>
          <el-button class="btn-print btn-lg" @click="print">打印</el-button>
          <el-button class="btn-back btn-lg" @click="closeTab(editorTab.key)">返回</el-button>
        </footer>
      </form>
    `
  };

  const DashboardPage = {
    name: 'DashboardPage',
    props: { scope: { type: String, required: true } },
    setup(props) {
      const company = props.scope === 'company', branch = props.scope === 'branch', project = props.scope === 'project';
      const initialFilters = () => {
        const month = serverMonth(), year = month.slice(0, 4);
        return { branch: '', projectId: '', mode: '', from: branch ? year : project ? year + '-01' : month, to: branch ? year : month };
      };
      const filters = reactive(initialFilters());
      const branches = computed(() => branchNames());
      const projects = computed(() => {
        const ids = state.data.moduleProjects?.[props.scope + 'Dashboard'];
        return (state.data.projects || []).filter(p => (!ids || ids.includes(p.id)) && (!filters.branch || p.branch === filters.branch));
      });
      const data = ref({});
      const projectMode = computed(() => projects.value.find(p => p.id === filters.projectId)?.mode
        || data.value.projects?.find(p => p.projectId === filters.projectId)?.mode || '');
      const loading = ref(false);
      let request = 0;
      const load = async () => {
        if (!filters.from || !filters.to) return ElMessage.warning('请选择起止时间');
        if (filters.from > filters.to) return ElMessage.warning('开始时间不能晚于结束时间');
        if (project && !filters.projectId) return ElMessage.warning('请选择项目');
        const params = new URLSearchParams({
          scope: props.scope, branch: filters.branch, projectId: filters.projectId,
          mode: filters.mode, fromMonth: filters.from + (branch ? '-01' : ''), toMonth: filters.to + (branch ? '-12' : '')
        });
        const id = ++request;
        loading.value = true;
        try {
          const result = await api('/api/dashboard?' + params);
          if (id === request) data.value = result;
        } catch (error) { if (id === request) ElMessage.error(error.message); }
        finally { if (id === request) loading.value = false; }
      };
      const reset = () => {
        ++request;
        loading.value = false;
        Object.assign(filters, initialFilters());
        data.value = {};
        if (!project) load();
      };
      if (!project) load();

      const display = value => value == null ? '' : typeof value === 'number'
        ? value.toLocaleString('zh-CN', { maximumFractionDigits: 2 }) : value;
      const groups = computed(() => data.value[company ? 'branches' : branch ? 'projects' : 'months'] || []);
      const fees = ['临建费', '水费', '电费', '卫生费', '空调费'];
      const savings = [{ key: 'ci', name: 'CI' }, { key: 'security', name: '安保' }];
      const chart = computed(() => {
        const bars = [
          ['物业运营创效金额', 'propertySaving'], ['分包费用累计实收金额', 'subcontractCollected'], ['其他创效金额', 'otherSaving']
        ];
        if (company) bars.push(['累计创效金额', 'total']);
        const lines = company ? [['CI管理降本率(%)', 'ciRate'], ['安保管理降本率(%)', 'securityRate']]
          : [['CI管理降本金额', 'ciSaving'], ['安保管理降本金额', 'securitySaving']];
        const series = (items, type) => items.map(([name, key]) => ({
          name, type, yAxisIndex: type === 'line' && company ? 1 : 0,
          data: groups.value.map(row => row[key] ?? null), barMaxWidth: 44
        }));
        return {
          legend: { type: 'scroll', top: 0 },
          tooltip: { trigger: 'axis', renderMode: 'richText' },
          grid: { top: 60, bottom: branch ? 56 : 12, left: '3%', right: '4%', containLabel: true },
          xAxis: { type: 'category', data: groups.value.map(row => row.name), axisLabel: { width: 125, overflow: 'truncate' } },
          yAxis: [{ type: 'value', name: '金额（元）' }, ...(company ? [{ type: 'value', name: '比率', axisLabel: { formatter: '{value}%' } }] : [])],
          series: [...series(bars, 'bar'), ...series(lines, 'line')]
        };
      });

      // Construct one column tree for the multi-row table header and the Excel export.
      const column = (label, key, width = 120) => ({ label, key, width });
      const group = (label, children) => ({ label, children });
      const identity = [
        column('序号', 'index', 60), column(company ? '分公司' : branch ? '项目名称' : '月份', 'name', company ? 120 : branch ? 150 : 80),
        ...(company ? [column('项目个数', 'projectCount', 80)] : [])
      ];
      const report = (title, key, fields) => {
        const columns = [...identity, ...fields];
        const depth = item => item.children ? 1 + Math.max(...item.children.map(depth)) : 1;
        const rows = Array.from({ length: Math.max(...columns.map(depth)) }, () => []);
        const leaves = [];
        const visit = (item, level, path) => {
          const cell = { ...item, colspan: 1, rowspan: item.children ? 1 : rows.length - level };
          rows[level].push(cell);
          if (item.children) {
            const before = leaves.length;
            item.children.forEach(child => visit(child, level + 1, path.concat(item.label)));
            cell.colspan = leaves.length - before;
          } else leaves.push({ ...item, heading: path.concat(item.label).join(' / ').replace(/\n/g, '') });
        };
        columns.forEach(item => visit(item, 0, []));
        return { title, key, rows, leaves };
      };
      const feeFields = prefix => [
        column('应收(策划中值)', prefix + 'payableAmount', project ? 100 : 130),
        column('已收', prefix + 'receivedAmount', 100), column('欠缴', prefix + 'arrears', 100)
      ];
      const costFields = key => {
        const ci = key === 'ci', monthly = ci ? (project ? '' : '\n') + '(每月填)' : '';
        const untilEnd = !project && ci ? '\n(项目最后一月填)\n按合同竣工日期' : '';
        return [
          column('目标成本(含税)', key + 'Target'), column('目标成本(不含税)', key + 'TargetNet', 130),
          column('合同额(含税)', key + 'Contract'), column('合同额(不含税)', key + 'ContractNet'),
          column('已结算金额' + monthly, ci ? 'ciSettled' : 'cumulativeSettlement', ci ? 140 : 120),
          column('未结算金额' + monthly, ci ? 'ciUnsettled' : 'securityUnsettled', ci ? 140 : 120),
          column('实际支付金额' + monthly, ci ? 'ciPaid' : 'cumulativePayment', ci ? 150 : 120),
          group(ci ? 'CI降本' + (project ? '(项目最后一月填)' : '\n(项目最后一月填)') : '安保降本', [
            column('对比目标成本降本' + (!ci && !project ? '\n(最后一月填)' : ''), ci ? 'ciCompare' : 'securityCompare', 145),
            ...(ci ? [column('调拨降本', 'ciTransfer'), column('实际布设降本', 'ciLayout')]
              : [column('实际布设降本' + (project ? '' : '\n(每月填)'), 'layoutSaving'),
                column('物业经理兼任保安队长降本' + (project ? '' : '\n(每月填)'), 'managerSaving', 185)]),
            column('小计', key + 'Saving')
          ]),
          column('降本率(%)' + untilEnd, key + 'Rate', 150)
        ];
      };
      const avg = project ? '' : '\n(各项目平均值)', old = project ? '' : '\n(老模式)';
      const reports = [
        report('累计创效表', 'total', [
          group('目标值', [column('确保值', 'targetProfit', 100), column('争取值', 'valueCreation', 100)]),
          column(company ? '其他\n创效' : '其他创效', 'otherSaving', 100), column('累计创效', 'total', 100), column('占施工产值比', 'outputRate')
        ]),
        report('物业运营表', 'property', [group('物业运营创效', [
          ...(branch ? [column('项目模式', 'mode')] : []),
          column('食堂上座率(%)' + avg, 'seatRate', 140), column('食堂毛利率(%)' + avg, 'canteenMargin', 140),
          column('超市毛利率(%)' + avg, 'marketMargin', 140),
          group('收入', [column('食堂', 'canteenIncome'), column('超市', 'marketIncome')]),
          group('支出', [column('供货商支付', 'materialPaid'), column('工勤人员工资', 'salaryPaid'), column('其他', 'otherPaid')]),
          column('存货', 'inventory'), column('共管账户余额', 'accountBalance'), column('利润分配(我方)', 'distribution'),
          column('管理人员工勤降本' + (project ? '' : '\n(新老模式都要有)'), 'managementSaving', 150),
          column('管理费上缴' + old, 'managementFee'), column('水电费收取' + old, 'utilitiesFee'), column('临建费收取' + old, 'temporaryFee'),
          column('小计', 'propertySaving')
        ])]),
        report('分包费用收取表', 'fees', [group('分包费用收取', [
          column('分包类型', 'supplierType', 100), project ? column('分包名称', 'supplier', 250) : column('分包个数', 'supplierCount', 100),
          ...fees.map(name => group(name === '临建费' ? '临建使用费' : name, feeFields(name))), group('小计', feeFields(''))
        ])]),
        report('CI创效表', 'ci', [group('CI管理', costFields('ci'))]),
        report('安保管理表', 'security', [group('安保管理', costFields('security'))])
      ];
      const tables = computed(() => reports.map(report => {
        let rows = groups.value;
        if (project && report.key === 'fees') rows = rows.flatMap(row => row.suppliers.map(item => ({ name: row.name, ...item })));
        if (!project) rows = [...rows, { ...data.value, name: '合计' }];
        return { ...report, records: rows.map((row, i) => report.leaves.map(c => c.key === 'index' ? i + 1 : row[c.key])) };
      }));
      const exportTable = table => {
        try {
          const blob = window.WuyeExcel.writeXlsx(table.title, table.leaves.map(c => c.heading), table.records);
          const link = document.createElement('a');
          link.href = URL.createObjectURL(blob);
          link.download = table.title + '.xlsx';
          link.click();
          setTimeout(() => URL.revokeObjectURL(link.href), 2000);
        } catch (error) { ElMessage.error(error.message || '导出失败'); }
      };
      return { company, branch, project, filters, branches, projects, projectMode, loading, data, display, fees, savings,
        chart, tables, load, reset, exportTable };
    },
    template: `
      <section class="board" :class="'board-' + scope" v-loading="loading">
        <form class="board-filter" @submit.prevent="load">
          <label :class="{ tight: !company }">
            <span>分公司{{ company ? '：' : ':' }}</span>
            <el-select v-model="filters.branch" placeholder="请选择" clearable filterable @change="filters.projectId = ''" :value-on-clear="''">
              <el-option v-for="name in branches" :key="name" :value="name" :label="name" />
            </el-select>
          </label>
          <template v-if="project">
            <label class="tight"><span>项目:</span>
              <el-select v-model="filters.projectId" placeholder="请选择" clearable filterable :value-on-clear="''">
                <el-option v-for="p in projects" :key="p.id" :value="p.id" :label="p.name" />
              </el-select>
            </label>
            <label class="tight"><span>物业模式:</span><input class="board-mode" readonly :value="projectMode"></label>
          </template>
          <label v-else><span>模式：</span>
            <select v-model="filters.mode"><option value="">请选择模式</option><option>新模式</option><option>老模式</option></select>
          </label>
          <div class="board-period">
            <span>{{ company ? '年月：' : branch ? '年度：' : '时间：' }}</span>
            <input v-model="filters.from" aria-label="开始时间" :type="branch ? 'number' : 'month'" :min="branch ? '1000' : '1000-01'" :max="branch ? '9999' : undefined" required>
            <span>-</span>
            <input v-model="filters.to" aria-label="结束时间" :type="branch ? 'number' : 'month'" :min="branch ? '1000' : '1000-01'" :max="branch ? '9999' : undefined" required>
          </div>
          <div class="board-actions">
            <button type="button" @click="reset">重置</button>
            <button class="board-search" type="submit">{{ project ? '查询' : '搜索' }}</button>
          </div>
        </form>

        <div class="board-hero">
          <div class="board-total"><h2>累计创效总额</h2><div><b>{{ display(data.total) }}</b> 元</div></div>
          <div class="board-summary">
            <div v-if="!project"><span>项目数量</span><b>{{ data.projectCount }}</b></div>
            <div><span>共管账户余额</span><b>{{ display(data.accountBalance) }}</b> 元</div>
          </div>
        </div>
        <div class="board-metrics">
          <section class="board-area board-orange">
            <div class="board-heading"><h3>物业运营创效</h3><span><b>{{ display(data.propertySaving) }}</b> 元</span></div>
            <div class="board-lines">
              <div><span>我方可分配利润</span><b>{{ display(data.distribution) }}</b></div>
              <div><span>管理人员工勤降本</span><b>{{ display(data.managementSaving) }}</b></div>
            </div>
          </section>
          <section class="board-area board-teal">
            <div class="board-heading"><h3>分包费用累计收取</h3><span><b>{{ display(data.subcontractCollected) }}</b> 元</span></div>
            <div class="board-lines">
              <div v-for="fee in fees" :key="fee"><span>{{ fee }}</span><b>{{ display(data[fee + 'receivedAmount']) }}</b></div>
            </div>
            <div v-if="!project" class="board-fee-total">
              <div><span>分包费用创效</span><b>{{ display(data.subcontractCollected) }}</b></div>
              <div><span>累计未收金额</span><b>{{ display(data.receivable) }}</b></div>
            </div>
          </section>
          <section class="board-area board-purple">
            <div class="board-heading"><h3>降本创效管理</h3></div>
            <div class="board-savings">
              <section v-for="s in savings" :key="s.key">
                <div><strong>{{ s.name }}降本创效</strong><b>{{ display(data[s.key + 'Saving']) }}</b> 元</div>
                <div v-if="!project"><span>降本率</span><b>{{ display(data[s.key + 'Rate']) }}</b>%</div>
              </section>
            </div>
          </section>
        </div>

        <div class="board-chart">
          <chart-box v-if="!project || data.projectCount" :option="chart" :height="branch ? 450 : 400" />
        </div>
        <section v-for="table in tables" :key="table.key" class="board-table" :class="'board-table-' + table.key">
          <div><h3>{{ table.title }}</h3><button type="button" @click="exportTable(table)">导出Excel</button></div>
          <div class="board-scroll">
            <table :aria-label="table.title">
              <colgroup><col v-for="c in table.leaves" :key="c.key" :style="{ width: c.width + 'px' }"></colgroup>
              <thead>
                <tr v-for="(row, i) in table.rows" :key="i">
                  <th v-for="cell in row" :key="cell.label" :colspan="cell.colspan" :rowspan="cell.rowspan">{{ cell.label }}</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="(row, i) in table.records" :key="i">
                  <td v-for="(value, j) in row" :key="j">{{ display(value) }}</td>
                </tr>
              </tbody>
            </table>
          </div>
        </section>
      </section>
    `
  };

  const Root = {
    name: 'WuyeApp',
    setup() {
      const passwordVisible = ref(false);
      const login = reactive({ username: '', password: '', captcha: '', error: '', loading: false });
      const passwordForm = reactive({ oldPassword: '', newPassword: '', confirmPassword: '' });
      const filteredMenus = computed(() => visibleMenus());
      const currentTab = computed(() => state.tabs.find(tab => tab.key === state.active));
      const editorTabs = computed(() => state.tabs.filter(tab => tab.kind === 'edit'));
      const pageContent = ref(null);
      watch(() => state.active, () => { if (pageContent.value) pageContent.value.scrollTop = 0; }, { flush: 'post' });
      const pageMeta = computed(() => ({ schema: C.schemas[state.active], menu: findMenu(state.active) }));
      const dashboardScopes = { companyDashboard: 'company', branchDashboard: 'branch', projectDashboard: 'project' };
      const refreshAll = async () => {
        await refreshBootstrap();
        state.tabs = [{ key: 'todo', title: '待办中心' }];
        state.active = 'todo';
      };
      const submitLogin = async () => {
        if (login.loading) return;
        login.error = '';
        if (!login.username.trim() || !login.password || !login.captcha) {
          login.error = '请填写账号、密码和验证码';
          return;
        }
        login.loading = true;
        try {
          const result = await api('/api/login', {
            method: 'POST',
            body: JSON.stringify({ username: login.username, password: login.password, captcha: login.captcha, captchaId: state.captcha?.id })
          });
          state.token = result.token;
          sessionStorage.setItem('wuye_token', result.token);
          await refreshAll();
          ElMessage.success('登录成功');
        } catch (error) { login.error = error.message; login.captcha = ''; refreshCaptcha(); }
        finally { login.loading = false; }
      };
      const reloadCaptcha = () => { login.captcha = ''; refreshCaptcha(); };
      const clearPassword = () => Object.assign(passwordForm, { oldPassword:'', newPassword:'', confirmPassword:'' });
      const changePassword = async () => {
        if (!passwordForm.oldPassword || !passwordForm.newPassword) return ElMessage.warning('请输入当前密码和新密码');
        if (passwordForm.newPassword !== passwordForm.confirmPassword) return ElMessage.warning('两次输入的新密码不一致');
        try {
          await api('/api/password', { method: 'POST', body: JSON.stringify({ oldPassword: passwordForm.oldPassword, newPassword: passwordForm.newPassword }) });
          state.passwordDialog = false;
          clearPassword();
          ElMessage.success('密码修改成功，下次登录请使用新密码');
        } catch (error) { ElMessage.error(error.message); }
      };
      const openPasswordDialog = () => { clearPassword(); state.passwordDialog = true; };
      const logout = async () => { try { await api('/api/logout', { method: 'POST' }); } catch {} showLogin(); };
      const forgot = () => ElMessageBox.alert('请联系公司物业专班管理员核实身份后重置密码。系统不会通过短信或邮件发送您的现有密码。', '找回密码', { confirmButtonText: '我知道了' });
      onMounted(async () => {
        if (state.token) {
          try { const key = location.hash.slice(1).split('?')[0]; await refreshBootstrap(); if (menuRoutes.has(key)) openPage(menuRoutes.get(key).key); } catch { showLogin(); }
        } else refreshCaptcha();
      });
      const accountDialog = ref(false);
      const accountInfo = computed(() => {
        const user = state.user || {};
        return [
          { label: '姓名', value: user.name },
          { label: '用户名', value: user.username },
          { label: '所属组织', value: user.organizationId ? relationName('organization', user.organizationId) : '系统管理员' },
          { label: '手机号', value: user.phone || '—' },
          { label: '角色', value: user.role === 'ADMIN' ? '系统管理员' : (user.roleName || '业务用户') }
        ];
      });
      const tabsRef = ref(null);
      const readRoute = () => {
        const menu = menuRoutes.get(location.hash.slice(1).split('?')[0]);
        if (state.user && menu && canView(menu.key)) openPage(menu.key);
      };
      const closeAllTabs = () => {
        state.tabs = [{ key: 'todo', title: '待办中心' }];
        state.active = 'todo';
      };
      const visibleLegacy = computed(() => legacyMenus.filter(item => canView(item.key)));
      const messageBox = ref('unread');
      const messages = ref([]);
      const loadMessages = async () => {
        try {
          messages.value = await api('/api/todos?box=todo');
          readIds.value = readIds.value.filter(id => messages.value.some(row => row.id === id));
        }
        catch (e) { ElMessage.error(e.message); }
      };
      const readIds = ref([]);
      const visibleMessages = computed(() => messageBox.value === 'all' ? messages.value : messages.value.filter(row => !readIds.value.includes(row.id)));
      const viewMessage = row => {
        if (!readIds.value.includes(row.id)) readIds.value.push(row.id);
        openDocument('view', row.module, row, { recordId: row.recordId, approvalId: row.id, editable: row.canApprove });
      };
      watch(() => state.user?.username, () => {
        clearPassword();
        accountDialog.value = state.passwordDialog = false;
        readIds.value = [];
        messages.value = [];
        passwordVisible.value = false;
        login.password = login.captcha = '';
      });
      watch(() => [state.active, state.user?.username], () => {
        if (!state.user) return;
        const menu = findMenu(currentTab.value?.module || state.active);
        if (menu) history.replaceState(null, '', '#' + menu.route + '?title=' + encodeURIComponent(menu.title));
        tabsRef.value?.querySelector('.active')?.scrollIntoView({ block: 'nearest', inline: 'nearest' });
      }, { flush: 'post' });
      window.addEventListener('hashchange', readRoute);
      onBeforeUnmount(() => window.removeEventListener('hashchange', readRoute));
      const scrollTabs = step => { if (tabsRef.value) tabsRef.value.scrollBy({ left: step, behavior: 'smooth' }); };
      return {
        state, login, passwordVisible, systemName, visibleLegacy, closeAllTabs, submitLogin, reloadCaptcha, filteredMenus, currentTab, editorTabs, pageMeta, pageContent,
        dashboardScopes, passwordForm, changePassword, openPasswordDialog, logout, forgot,
        openPage, closeTab, closeOtherTabs, messages, visibleMessages, messageBox, loadMessages, viewMessage, readIds, serverDate, isAdmin, relationName, num,
        accountDialog, accountInfo, tabsRef, scrollTabs
      };
    },
    template: `
      <section v-if="!state.user" class="login-page">
        <h1 class="login-brand">{{ systemName }}</h1>
        <div class="login-card">
          <h2>欢迎登录</h2>
          <form @submit.prevent="submitLogin">
            <label class="login-label" for="login-user">用户名/手机号</label>
            <input id="login-user" v-model="login.username" placeholder="请输入用户名或手机号" autocomplete="username" />
            <label class="login-label" for="login-pass">密码</label>
            <div class="password-control">
              <input id="login-pass" v-model="login.password" :type="passwordVisible ? 'text' : 'password'" placeholder="请输入密码" autocomplete="current-password" />
              <button type="button" :aria-label="passwordVisible ? '隐藏密码' : '显示密码'" @click="passwordVisible = !passwordVisible"><i class="fas" :class="passwordVisible ? 'fa-eye-slash' : 'fa-eye'"></i></button>
            </div>
            <label class="login-label" for="login-captcha">验证码</label>
            <div class="captcha-row">
              <input id="login-captcha" v-model="login.captcha" placeholder="请输入验证码" maxlength="4" />
              <button type="button" class="captcha-image" aria-label="刷新验证码" title="点击刷新验证码" @click="reloadCaptcha" v-html="state.captcha?.svg || ''"></button>
            </div>
            <p v-if="login.error" role="alert" class="login-error">{{ login.error }}</p>
            <button class="login-button" type="submit" :disabled="login.loading">登录</button>
            <button type="button" class="forgot" @click="forgot">忘记密码？</button>
          </form>
        </div>
        <p class="login-version">Version 1.0.1</p>
      </section>

      <div v-else class="app-shell">
        <header class="app-header">
          <div class="header-left">
            <button class="icon-button" type="button" aria-label="展开或收起导航" :aria-expanded="!state.collapsed" @click="state.collapsed = !state.collapsed"><i class="fas fa-bars"></i></button>
            <div class="brand"><i class="fas fa-cogs"></i><strong>{{ systemName }}</strong></div>
          </div>
          <div class="header-actions">
            <el-popover trigger="click" placement="bottom-end" :width="420" :show-arrow="false" :offset="6" popper-class="message-panel" @show="loadMessages">
              <template #reference><button class="header-link" type="button"><i class="fas fa-bell"></i><span>消息</span></button></template>
              <el-tabs v-model="messageBox"><el-tab-pane name="unread" :label="'未读 (' + (messages.length - readIds.length) + ')'" /><el-tab-pane name="all" :label="'全部 (' + messages.length + ')'" /></el-tabs>
              <button class="message-row" v-for="row in visibleMessages" :key="row.id" @click="viewMessage(row)">{{ row.flowName }} · {{ row.title || row.billNo }}</button>
              <div v-if="!visibleMessages.length" class="message-empty"><i class="fas fa-bell-slash"></i>暂无数据</div>
            </el-popover>
            <el-dropdown placement="bottom-end" :show-arrow="false">
              <button class="user-chip" type="button"><i class="fas fa-user"></i><span>{{ state.user.name }}<small>@{{ state.user.username }}</small></span><i class="chip-caret fas fa-chevron-down"></i></button>
              <template #dropdown>
                <el-dropdown-menu class="account-menu">
                  <el-dropdown-item @click="accountDialog = true"><el-icon><User /></el-icon>账户信息</el-dropdown-item>
                  <el-dropdown-item @click="openPasswordDialog"><el-icon><Key /></el-icon>修改密码</el-dropdown-item>
                  <el-dropdown-item @click="logout"><el-icon><SwitchButton /></el-icon>退出</el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
          </div>
        </header>
        <div class="app-body">
          <button v-if="!state.collapsed" class="navigation-scrim" aria-label="关闭导航" @click="state.collapsed = true"></button>
          <aside class="sidebar" :class="{ compact: state.collapsed }">
            <el-menu class="main-menu" :collapse="state.collapsed" :collapse-transition="false" :default-active="currentTab?.returnTo || state.active" unique-opened @select="openPage">
              <nav-item v-for="entry in filteredMenus" :key="entry.key || entry.title" :entry="entry" />
            </el-menu>
          </aside>
          <main class="main-area">
            <div class="workspace-tabs-wrap">
              <button class="tab-arrow" type="button" aria-label="左移" @click="scrollTabs(-240)"><i class="fas fa-chevron-left"></i></button>
              <div ref="tabsRef" class="workspace-tabs">
                <button v-for="tab in state.tabs" :key="tab.key" type="button" class="workspace-tab" :class="{ active: state.active === tab.key }" @click="state.active = tab.key">
                  <span>{{ tab.title }}</span>
                  <i class="tab-close fas fa-times" role="button" :aria-label="'关闭' + tab.title" @click.stop="closeTab(tab.key)"></i>
                </button>
              </div>
              <button class="tab-arrow" type="button" aria-label="右移" @click="scrollTabs(240)"><i class="fas fa-chevron-right"></i></button>
              <el-dropdown trigger="click">
                <button class="tab-arrow" type="button" aria-label="标签页操作"><i class="fas fa-ellipsis-v"></i></button>
                <template #dropdown><el-dropdown-menu>
                  <el-dropdown-item @click="closeOtherTabs">关闭其它</el-dropdown-item>
                  <el-dropdown-item @click="closeAllTabs">关闭全部</el-dropdown-item>
                  <el-dropdown-item v-for="(entry,i) in visibleLegacy" :key="entry.key" :divided="i === 0" @click="openPage(entry.key)">{{ entry.title }}</el-dropdown-item>
                </el-dropdown-menu></template>
              </el-dropdown>
            </div>
            <div ref="pageContent" class="page-content">
              <component v-for="tab in editorTabs" :is="tab.module === 'workflowFlow' ? 'workflow-page' : 'generic-list'" v-show="state.active === tab.key" :key="tab.key" :schema-key="tab.module" :editor-tab="tab" />
              <workflow-detail v-if="currentTab?.kind === 'view'" :key="currentTab.key" :module="currentTab.module" :record-id="currentTab.recordId" :approval-id="currentTab.approvalId" :snapshot="currentTab.snapshot" :editable="currentTab.editable" @close="closeTab(currentTab.key)" />
              <generic-list v-else-if="pageMeta.schema" :key="state.active" :schema-key="state.active" />
              <dashboard-page v-else-if="dashboardScopes[state.active]" :key="state.active" :scope="dashboardScopes[state.active]" />
              <todo-page v-else-if="state.active === 'todo'" :forced-box="'todo'" />
              <todo-page v-else-if="state.active === 'approvalRecords'" :forced-box="'history'" />
              <workflow-page v-else-if="state.active === 'workflowFlow'" />
              <el-empty v-else-if="currentTab?.kind !== 'edit'" description="页面不存在" />
            </div>
          </main>
        </div>
        <el-dialog v-model="accountDialog" title="账户信息" width="460px">
          <div class="account-grid"><template v-for="item in accountInfo" :key="item.label"><span>{{ item.label }}</span><strong>{{ item.value }}</strong></template></div>
          <template #footer><el-button type="primary" @click="accountDialog = false">关闭</el-button></template>
        </el-dialog>
        <el-dialog v-model="state.passwordDialog" title="修改密码" width="520px">
          <el-form :model="passwordForm" label-width="100px">
            <el-form-item label="当前密码" required><el-input v-model="passwordForm.oldPassword" type="password" show-password autocomplete="current-password" /></el-form-item>
            <el-form-item label="新密码" required><el-input v-model="passwordForm.newPassword" type="password" show-password autocomplete="new-password" /></el-form-item>
            <el-form-item label="确认新密码" required><el-input v-model="passwordForm.confirmPassword" type="password" show-password autocomplete="new-password" /></el-form-item>
          </el-form>
          <template #footer><el-button @click="state.passwordDialog = false">取消</el-button><el-button type="primary" @click="changePassword">确认修改</el-button></template>
        </el-dialog>
      </div>
    `
  };


  const app = createApp(Root);
  app.use(ElementPlus, { locale: ElementPlusLocaleZhCn, zIndex: 3000 });
  for (const [name, component] of Object.entries(ElementPlusIconsVue)) app.component(name, component);
  app.component('chart-box', ChartBox);
  app.component('pager-bar', PagerBar);
  app.component('nav-item', NavItem);
  app.component('workflow-detail', WorkflowDetail);
  app.component('approval-diagram', ApprovalDiagram);
  app.component('generic-list', GenericList);
  app.component('wuye-details', window.WuyeDetails);
  app.component('wuye-document', window.WuyeDocument);
  app.component('wuye-tender', window.WuyeTender);
  app.component('wuye-planning', window.WuyePlanning);
  app.component('todo-page', TodoPage);
  app.component('workflow-page', WorkflowPage);
  app.component('dashboard-page', DashboardPage);
  document.addEventListener('DOMContentLoaded', () => app.mount('#app'));
})();
