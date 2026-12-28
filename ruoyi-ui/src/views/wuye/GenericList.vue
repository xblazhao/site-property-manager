<script>
import { ref, reactive, computed, watch, nextTick, onBeforeUnmount, onMounted, watchEffect } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { C } from '@/domain'
import PurchaseItems from '@/components/PurchaseItems.vue'
import { emptyItem, purchasePayload, lineCents } from '@/domain/purchaseEntry'
import OperationsPanel from '@/components/OperationsPanel.vue'
import auth from '@/plugins/auth'
import { state, api, num, money, serverDate, serverMonth, isAdmin, canView, referenceSources, menuTitles, projectName, relationName, statusType, isMoneyField, displayText, isStatusValue, projectBranch, branchNames, openPage, openDocument, closeTab, showLogin, refreshBootstrap, legacyItems, downloadAttachment } from '@/domain/workspace'
import * as Vue from 'vue'
import * as Excel from '@/utils/excel'

export default {
  name: 'GenericList',
  components:{OperationsPanel, PurchaseItems},
  props: { schemaKey: { type: String, required: true }, editorTab: { type: Object, default: null } },
  setup(props) {
    const schema = computed(() => {
      const config = C.schemas[props.schemaKey] || { fields: [] };
      return props.editorTab ? { ...config, fields: config.fields.map(field => ({ ...field })) } : config;
    });
    const key = props.schemaKey;
    const can = (action, project) => {
      const scope = state.data.actionProjects?.[key+':'+action]
      return auth.hasPermi('wuye:' + key + ':' + action) && (!scope || (project ? scope.includes(project) : scope.length > 0))
    }
    const toggleAction = (code,enabled) => {
      const excluded = new Set(form.deniedActions)
      if (enabled) excluded.delete(code)
      else excluded.add(code)
      form.deniedActions = [...excluded]
    }
    const flows = ref([]);
    const filters = reactive({});
    const page = ref(1), size = ref(20), total = ref(0), rows = ref([]), totals = ref({}), sort = ref('');
    const selected = ref([]);
    const dialog = reactive({ saving: false, row: null });
    const form = reactive({});
    const uploads = reactive({});
    const formRef = ref(null);
    const flowDialog = reactive({ visible: false, nodes: [], name: '' });
    const canEdit = computed(() => !schema.value.readonly && (!schema.value.adminWrite || isAdmin()));
    const projectOptions = computed(() => (state.data.projects || []).filter(project => {
      const scope = state.data.moduleProjects?.[props.schemaKey];
      return !scope || scope.includes(project.id);
    }));
    const showProjectFilter = computed(() => isAdmin() || projectOptions.value.length > 1);

    // ---------- 筛选条件 ----------
    const filterFields = computed(() => {
      if (schema.value.filters) return schema.value.filters;
      const fields = schema.value.fields;
      let status = fields.find(field => field.key === 'status' && field.type === 'select');
      if (key === 'workOrders') status = C.runtime.select('status','工单状态',['未关闭','待派单','处理中','已完成','已关闭']);
      return [
        {key:'keyword',label:'关键词',type:'keyword'},
        ...(showProjectFilter.value && fields.some(f => f.type === 'project') ? [C.project(false)] : []),
        ...(status ? [status] : schema.value.workflow ? [C.runtime.select('status','审批状态',['草稿','待审批','已审批','已驳回'])] : []),
        ...(key === 'workOrders' || fields.some(f => ['month','date','datetime-local'].includes(f.type)) ? [C.month(false)] : []),
        ...(['inventory','stockMovements','stocktakes'].includes(key) ? [C.runtime.select('category','仓库',C.runtime.categories)] : [])
      ];
    });
    const resetState = () => {
      Object.keys(filters).forEach(key => delete filters[key]);
      filterFields.value.forEach(field => { filters[field.key] = field.type === 'dateRange' ? ['', ''] : ''; });
      page.value = 1; selected.value = []; sort.value = '';
    };
    const recordParams = () => {
      const params = {};
      filterFields.value.forEach(field => {
        const value = filters[field.key];
        if (field.type === 'dateRange') {
          if (value?.[0]) params[`from_${field.key}`] = value[0];
          if (value?.[1]) params[`to_${field.key}`] = value[1];
          return;
        }
        if (value == null || value === '') return;
        if (key === 'workOrders' && field.key === 'status' && value === '未关闭') {
          params.in_status = '待派单,处理中,已完成';
          return;
        }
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
      status: { key: 'status', label: props.schemaKey === 'purchases' ? '采购事前审批' : key === 'materialPayments' ? '付款事后审批' : '审批状态', width: 120, text: row => row.status || '草稿', tag: true }
    };
    const logType = ref('business')
    const auditView = computed(() => key === 'logs' && logType.value !== 'business')
    const columns = computed(() => {
      if (auditView.value) {
        const fields = {createdAt:'操作时间',username:'账号',ip:'来源地址',action:'请求',result:'结果'}
        if (logType.value === 'operlog') Object.assign(fields,{moduleName:'操作',cost:'耗时（毫秒）'})
        return Object.entries(fields).map(([key,label])=>({key,label,width:key==='createdAt'?170:key==='action'?290:120,text:row=>row[key]}))
      }
      const fieldMap = Object.fromEntries(schema.value.fields.map(field => [field.key, field]));
      const keys = schema.value.columns || schema.value.fields.filter(field => field.list !== false && !['textarea', 'file', 'password', 'items', 'purchaseMulti', 'moduleSelection'].includes(field.type)).slice(0, 13).map(field => field.key);
      const result = keys.map(key => {
        const field = fieldMap[key];
        if (field && !(key === 'status' && schema.value.workflow)) {
          const width = field.key === 'roomId' ? 132 : ['createdAt','updatedAt'].includes(field.key) ? 175 : undefined;
          return { key, label: field.label, field, width, money: isMoneyField(field), tag: ['status', 'receiptStatus', 'employmentStatus', 'qualification'].includes(key), link: key === schema.value.linkColumn,
            text: row => displayText(row, field) };
        }
        return virtualColumns[key];
      }).filter(Boolean);
      if (!schema.value.columns && schema.value.workflow && !keys.includes('status')) result.push(virtualColumns.status);
      return result;
    });
    const compactQuery = window.matchMedia('(max-width: 720px)')
    const filtersVisible = ref(!compactQuery.matches)
    const filterCount = computed(() => Object.values(filters).filter(value =>
      Array.isArray(value) ? value.some(Boolean) : value !== '' && value != null).length)
    const ledgerTable = ref(null)
    const columnKey = computed(() => ['wuye.columns',state.user?.id,key,logType.value].join('.'))
    const hiddenColumns = ref([])
    const requiredColumn = column => column.key === columns.value[0]?.key || column.link
    watch(columnKey, storageKey => {
      try {
        const saved = JSON.parse(localStorage.getItem(storageKey) || '[]')
        hiddenColumns.value = Array.isArray(saved) ? saved.filter(k => typeof k === 'string') : []
      } catch { hiddenColumns.value = [] }
    }, {immediate:true})
    const setHidden = keys => {
      hiddenColumns.value = keys
      try { localStorage.setItem(columnKey.value, JSON.stringify(keys)) } catch { /* optional preference */ }
      nextTick(() => ledgerTable.value?.doLayout())
    }
    const toggleColumn = column => {
      if (requiredColumn(column)) return
      setHidden(hiddenColumns.value.includes(column.key) ? hiddenColumns.value.filter(key => key !== column.key)
        : [...hiddenColumns.value, column.key])
    }
    const columnWidth = col => {
      const widths = {
        projectId:110,roomId:139,status:94,receiptStatus:94,month:85,orderNo:148,billNo:150,receiptNo:148,
        date:106,purchaseDate:106,entryDate:106,startDate:106,endDate:106,quantity:85,unit:64,
        phone:112,contact:82,area:86,assignee:88,updatedAt:156,createdAt:156
      }
      if (col.key === 'category') return key === 'purchases' ? 108 : 88
      if (col.key === 'status' && ['purchases','materialPayments'].includes(key)) return 109
      return widths[col.key] || col.width || (col.money ? 96 : 112)
    }
    const columnGroups = computed(() => {
      const result = [];
      for (const col of columns.value) {
        if (!requiredColumn(col) && hiddenColumns.value.includes(col.key)) continue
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
      if (column.type === 'index') return '合计';
      const key = column.property;
      return key && sumFields.value.includes(key) && totals.value[key] != null ? money(totals.value[key]) : '';
    });

    // ---------- 行权限 ----------
    const canEditRow = row => can('edit',row.projectId) && !(key === 'workflowNodes' && row.publishedAt && Number(row.enabled) !== 1) && canEdit.value && !['已审批', '待审批', '已签订'].includes(row.status)
      && !schema.value.posting && !row.receipts?.length && !['已关闭','已整改'].includes(row.status)
      && (isAdmin() || row.projectId || ['users','positions'].includes(key))
      && !(schema.value.key === 'roles' && ['ADMIN', 'USER'].includes(row.roleCode));
    const moduleGroups = computed(() => {
      const choices = new Set(state.data.grantableModules || []);
      return C.menus.map(group => ({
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
      if (field.type === 'project') return projectOptions.value.filter(row =>
        (!values.branch || row.branch === values.branch) && (!editing || can(dialog.row?.id ? 'edit' : 'add',row.id))).map(row => ({ value: row.id, label: row.name }));
      let rows = state.data[referenceSources[field.type]] || [];
      if (field.type === 'stock') return (state.data.inventory || []).filter(row => row.projectId === values.projectId
          && (key !== 'cashierRecords' || row.category === '小卖部')).map(row => ({
            value: row.id, label: [row.category, row.materialName, row.spec, '余 ' + row.quantity + row.unit].filter(Boolean).join(' · ')
          }));
      if (['employee','account','room','supplier'].includes(field.type)) rows = rows.filter(row => !values.projectId || !row.projectId || row.projectId === values.projectId);
      if (field.type === 'organization') {
        if (!isAdmin() && ['positions','users'].includes(key)) rows = rows.filter(row => state.data.assignableRoles?.[row.id]?.length);
        if (field.key === 'parentId') rows = rows.filter(row =>
          row.type === '公司' || row.type === '分公司' && (!editing || props.schemaKey === 'projects' || values.type === '项目'));
        else if (values.organizationType) rows = rows.filter(row => row.type === values.organizationType);
      } else if (field.type === 'role') {
        if (key === 'positions' && !isAdmin() && values.organizationId) {
          rows = rows.filter(role => state.data.assignableRoles?.[values.organizationId]?.includes(role.id));
        }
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
    const roleChoices = field => {
      if (field.key === 'allowedRoles') return state.data.documentRoles || state.data.roleDirectory || [];
      const levels = ['公司','分公司','项目'];
      const index = levels.indexOf(form.organizationType);
      return (state.data.roleDirectory || []).filter(role => {
        const level = levels.indexOf(role.organizationType);
        return index >= 0 && role.id !== dialog.row?.id && level >= index
          && (level > index || !role.delegatedRoleIds?.length)
          && (role.status !== '停用' || form.delegatedRoleIds?.includes(role.id));
      });
    };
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
    let listRequest = 0;
    const load = async () => {
      const attempt = ++listRequest;
      try {
        if (key === 'logs' && logType.value === 'operations') return
        if (key === 'logs' && logType.value !== 'business') {
          const data = await api('/api/monitor/' + logType.value + '/list?' + new URLSearchParams({pageNum:page.value,pageSize:size.value}))
          if (attempt !== listRequest) return
          rows.value = data.rows
          total.value = data.total
          return
        }
        const params = new URLSearchParams({ module: props.schemaKey, page: page.value, size: size.value, ...recordParams() });
        if (sumFields.value.length) params.set('sum', sumFields.value.join(','));
        const data = await api(`/api/records?${params}`);
        if (attempt !== listRequest) return;
        const maxPage = Math.max(1, Math.ceil(data.total / size.value));
        if (page.value > maxPage) { page.value = maxPage; return load(); }
        selected.value = [];
        rows.value = data.records;
        total.value = data.total;
        totals.value = data.totals || {};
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
      if (!['users','positions'].includes(key) && !isAdmin() && !fields.some(f => f.key === 'projectId') && schema.value.noProject && !schema.value.readonly && !schema.value.adminWrite && projectOptions.value.length > 1) {
        return [C.project(), ...fields];
      }
      return fields;
    });
    const advanced = ref(false);
    const formSections = computed(() => {
      const groups = [];
      editableFields.value.forEach(field => {
        if (field.advanced && !advanced.value) return;
        if (key === 'cashierRecords' && (form.businessType === '小卖部' ? field.key === 'income' : ['stockId','quantity','price'].includes(field.key))) return;
        if (key === 'stocktakes' && form.stockId && ['materialName','category','unit','spec'].includes(field.key)) return;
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
      if (key === 'salaryPayments') form.items = [];
      if (key === 'salaryPayments') form.amount = undefined;
      for (const k of ['stockId','roomId','supplierId','supplierContact','supplierPhone']) if (k in form) form[k] = '';
    };
    const changeRelation = field => {
      if (field.type === 'branch' && form.branch && projectBranch(form.projectId) !== form.branch) {
        form.projectId = '';
        clearProjectLinks();
      }
      if (field.type === 'stock' && key === 'stocktakes') {
        form.expectedQuantity = state.data.inventory.find(item => item.id === form.stockId)?.quantity;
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
      if (key === 'roles' && field.key === 'organizationType') form.delegatedRoleIds = [];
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
        else if (field.type === 'actionSelection') form[field.key] = [...(value || [])];
        else if (field.type === 'roleList') form[field.key] = Array.isArray(value) ? [...value] : [];
        else if (field.type === 'checkbox') form[field.key] = ['是',true,'true',1].includes(value);
        else if (field.type === 'salaryLines') form[field.key] = Array.isArray(value) ? value.map(line => ({...line})) : [];
        else if (field.initial != null && value == null) form[field.key] = field.initial;
        else if (field.type === 'items') {
          const original = row ? legacyItems(row) : []
          form[field.key] = original.length ? original.map(line => ({...line})) : [emptyItem()]
        }
        else if (field.type === 'purchaseMulti') form[field.key] = Array.isArray(row?.purchaseIds) && row.purchaseIds.length ? [...row.purchaseIds] : [row?.purchaseId].filter(Boolean);
        else if (value != null) form[field.key] = value;
        else if (key === 'purchases' && field.key === 'receiver') form.receiver = state.user.name;
        else if (key === 'projects' && ['latitude','longitude','radius'].includes(field.key)) form[field.key] = undefined;
        else if (field.key === 'projectId') {
          const choices = optionsFor(field,form,true)
          form.projectId = choices.find(item=>item.value===state.user.projectId)?.value || (choices.length===1 ? choices[0].value : '')
        }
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
    const addPerson = () => {
      form.items.push({employeeId:'',actualSalary:0,remark:''})
      nextTick(() => formRef.value?.$el.querySelector('.items-editor tr:last-child .el-select__input')?.focus())
    }
    if (props.editorTab && key === 'salaryPayments') Vue.watchEffect(() => {
      if (form.items) form.amount = form.items.length ? Math.round(form.items.reduce((a,line) => a + num(line.actualSalary),0)*100)/100 : undefined;
    });
    const purchaseEditor = ref(null)
    const setPurchaseEditor = instance => { purchaseEditor.value = instance }
    const receiptQuery = ref(''), receiptSearch = ref('');
    const purchaseChoices = computed(() => (state.data.purchases || []).filter(row => row.receiptStatus === '已收货'
      && (isAdmin() || state.data.moduleProjects?.materialPayments?.includes(row.projectId))
      && (!form.receiptStart || row.purchaseDate >= form.receiptStart)
      && (!form.receiptEnd || row.purchaseDate <= form.receiptEnd)
      && (!form.supplierId || form.supplierId === row.supplierId)
      && (!form.projectId || row.projectId === form.projectId) && num(row.actualAmount) - num(row.paidAmount) > 0.001));
    const receiptLines = computed(() => purchaseChoices.value.filter(row => !receiptSearch.value ||
      [row.orderNo,row.receiptNo,row.materialName,row.category].some(value => value?.includes(receiptSearch.value))));
    const receiptValue = row => lineCents({quantity:row.actualQuantity,price:row.actualPrice})
    const selectedOrders = computed(() => (state.data.purchases || []).filter(row => form.purchaseIds?.includes(row.id)));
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
    const canContinue = computed(() => !dialog.row?.id && !schema.value.workflow && !schema.value.posting &&
      ['rooms','propertyFees','inspections','employees','workers','materialSuppliers','workOrders','attendance','satisfactionSurveys'].includes(key))
    const entryVersion = ref(0)
    // The deep watcher already tracks changed properties. Read raw values when comparing the draft.
    const fingerprint = () => JSON.stringify(Vue.toRaw(form))
    let clean = ''
    const markClean = () => {
      clean = fingerprint()
      props.editorTab.dirty = false
    }
    const nextEntry = async () => {
      const carry = { projectId:form.projectId, month:form.month, date:form.date }
      if (key === 'propertyFees') carry.category = form.category
      initForm(null)
      if (carry.projectId && form.projectId !== carry.projectId &&
          !optionsFor({type:'project'},form,true).some(item => item.value === carry.projectId)) delete carry.projectId
      for (const [field,value] of Object.entries(carry)) if (value && field in form) form[field] = value
      entryVersion.value++
      await nextTick()
      formRef.value?.clearValidate()
      markClean()
      dialog.saving = false
      await nextTick()
      if (state.active !== props.editorTab.key) return
      const root = formRef.value?.$el
      const content = root?.closest('.page-content')
      if (content) content.scrollTop = 0
      const target = root?.querySelector('[data-field]:not([data-field="projectId"]):not([data-field="month"]):not([data-field="date"]) input:not(:disabled)')
      target?.focus({preventScroll:true})
    }
    const save = async (submit, again = false) => {
      if (dialog.saving) return;
      dialog.saving = true;
      try { await formRef.value.validate() } catch {
        dialog.saving = false
        await nextTick()
        const invalid = formRef.value?.$el.querySelector('.el-form-item.is-error')
        invalid?.scrollIntoView({block:'center'})
        invalid?.querySelector('input:not(:disabled),textarea')?.focus({preventScroll:true})
        return
      }
      try {
        const values = { ...form };
        if (['purchases','materialPayments'].includes(key)) delete values.branch;
        if (key === 'purchases' && !purchaseEditor.value?.validate()) return
        if (key === 'salaryPayments' && values.items?.length) delete values.employeeId;
        editableFields.value.forEach(field => {
          if (field.transient || field.readonly) { delete values[field.key]; return; }
          if (field.type === 'number') values[field.key] = values[field.key] == null || values[field.key] === '' ? null : Number(values[field.key]);
          if (field.type === 'items') values[field.key] = purchasePayload(form[field.key])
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
        if (key === 'cashierRecords' && form.businessType === '小卖部') delete values.income;
        const editing = Boolean(dialog.row?.id);
        const saved = await api(editing ? `/api/records/${props.schemaKey}/${dialog.row.id}` : `/api/records/${props.schemaKey}/new`, {
          method: editing ? 'PUT' : 'POST', body: JSON.stringify(values)
        });
        dialog.row = saved;
        markClean()
        Object.keys(uploads).forEach(key => delete uploads[key]);
        if (submit) {
          try { await api(`/api/records/${props.schemaKey}/${saved.id}/submit`, {method:'POST'}); }
          catch (error) { throw new Error('已保存草稿，提交失败。' + error.message); }
        }
        if (key === 'users' && saved.id === state.user.id) {
          showLogin();
          return ElMessage.success('账户已变更，请重新登录');
        }
        try { await refreshBootstrap() }
        catch (error) {
          ElMessage.warning('单据已保存，刷新列表失败，请重新打开台账核对，不要重复录入。')
          dialog.saving = false
          closeTab(props.editorTab.key)
          return
        }
        if (again && !editing && can('add',form.projectId) && state.tabs.includes(props.editorTab)) {
          await nextEntry()
          ElMessage.success('已保存，请录入下一条')
          return
        }
        ElMessage.success(submit ? '保存成功，已提交审批' : '保存成功')
        dialog.saving = false
        closeTab(props.editorTab.key)
      } catch (error) {
        if (error instanceof Error) ElMessage.error(error.message);
      } finally { dialog.saving = false; }
    };

    // ---------- 行操作 ----------
    const viewRecord = row => openDocument('view', props.schemaKey, row, { recordId: row.id, snapshot: schema.value.workflow ? null : row });
    const resetAccountPassword = async row => {
      try {
        const { value } = await ElMessageBox.prompt('请输入至少 15 位的新密码', '重置登录密码', {
          inputType: 'password', inputValidator: value => value?.length >= 15 || '密码至少 15 位'
        });
        await api(`/api/records/users/${encodeURIComponent(row.id)}`, { method: 'PUT', body: JSON.stringify({ password: value }) });
        if (row.id === state.user.id) showLogin();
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
    const receipt = reactive({ visible:false, row:null, items:[], saving:false, note:'', files:{} })
    const receive = row => {
      Object.assign(receipt, {row, note:'', files:{}, visible:true,
        items:legacyItems(row).map(item=>({...item, actualQuantity:item.quantity, actualPrice:item.price}))})
    }
    const saveReceipt = async () => {
      if (receipt.saving) return
      receipt.saving = true
      try {
        const missing = receipt.items.findIndex(row => receiptValue(row) == null)
        if (missing >= 0) throw new Error('请核对第 ' + (missing+1) + ' 行的实收数量与单价，最多 3 位小数')
        const body = {items:receipt.items, receiptRemark:receipt.note}
        if (!receipt.row.items?.length) Object.assign(body, receipt.items[0])
        if (Object.values(receipt.files).reduce((n,file)=>n+(file?.size||0),0)>10*1024*1024) throw new Error('收货附件合计不能超过 10MB')
        for (const [kind,file] of Object.entries(receipt.files)) {
          if (!file) continue
          body[kind+'Name'] = file.name
          body[kind+'Content'] = await readAsDataUrl(file)
        }
        await api('/api/records/purchases/' + receipt.row.id + '/receive', {method:'POST', body:JSON.stringify(body)})
        receipt.visible = false
        await refreshBootstrap()
        await load()
        ElMessage.success('已验收入库，可发起收货付款事后审批')
      } catch (error) { ElMessage.error(error.message) }
      finally { receipt.saving = false }
    }
    // 结算：把选中的已收货单据带入物资付款新增页。
    const settle = (orders = selected.value) => {
      const chosen = orders.filter(row => row.receiptStatus === '已收货' && num(row.actualAmount) - num(row.paidAmount) > 0.001);
      if (!chosen.length) return ElMessage.warning('请选择已收货且仍有未付余额的收货单');
      if (new Set(chosen.map(row => row.projectId)).size > 1) return ElMessage.warning('同一付款单只能结算同一项目的收货单');
      if (new Set(chosen.map(row => row.supplierId)).size > 1) return ElMessage.warning('同一付款单只能结算同一供应商的收货单');
      if (!canView('materialPayments')) return ElMessage.warning('没有物资付款模块的权限');
      if (!isAdmin() && !state.data.moduleProjects.materialPayments?.includes(chosen[0].projectId)) return ElMessage.warning('无该项目的物资付款权限')
      if (state.tabs.some(tab => tab.key === 'edit/materialPayments/new')) return ElMessage.warning('请先处理已打开的收货付款申请')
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
        const data = { records: await loadSummarySource(key,{...recordParams(),export:'1'}) };
        const exportColumns = columns.value.filter(column => column.key !== 'operation');
        const headers = ['序号', ...exportColumns.map(column => column.group ? column.group + ' / ' + column.label : column.label)];
        const body = data.records.map((row, index) => [index + 1,
          ...exportColumns.map(column => column.money && row[column.key] != null ? Number(String(column.text(row)).replaceAll(',','')) : column.text(row))]);
        const blob = Excel.writeXlsx(schema.value.title, headers, body);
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
          const data = await Excel.readSheet(file);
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
                if (field.type === 'room' && row.roomName) return row.roomName;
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
    const collection = reactive({visible:false, saving:false, bill:null, amount:null, reference:''});
    const collect = bill => Object.assign(collection, {visible:true,bill,amount:bill.arrears,reference:''});
    const saveCollection = async () => {
      if (collection.saving) return;
      collection.saving = true;
      try {
        await api('/api/records/propertyFees/' + collection.bill.id + '/collect', {
          method:'POST', body:JSON.stringify({amount:collection.amount,reference:collection.reference})
        });
        collection.visible = false;
        ElMessage.success('收款已登记');
        await load();
      } catch (error) { ElMessage.error(error.message); }
      finally { collection.saving = false; }
    };
    const openRole = async row => {
      try {
        const role = (await loadSummarySource('permissionSettings')).find(r => r.id === row.id);
        if (!role) return ElMessage.info('请选择可配置的业务角色');
        openDocument('edit', 'permissionSettings', role);
      } catch (error) { ElMessage.error(error.message); }
    };
    const loadFlows = async () => {
      if (key !== 'workflowNodes') return;
      try { flows.value = await api('/api/workflow-definitions'); }
      catch (error) { ElMessage.error(error.message); }
    };
    if (props.editorTab) {
      initForm(props.editorTab.row);
      watch(() => dialog.saving, value => { props.editorTab.saving = value }, {flush:'sync'})
      onMounted(() => nextTick(markClean))
      watch([form,uploads], () => {
        props.editorTab.dirty = fingerprint() !== clean || Object.keys(uploads).length > 0
      })
      if (key === 'materialPayments') {
        form.receiptStart = dialog.row?.receiptStart || '';
        form.receiptEnd = dialog.row?.receiptEnd || '';
        watch(() => [form.projectId,form.receiptStart,form.receiptEnd,form.supplierId], () => {
          const valid = new Set(purchaseChoices.value.map(row => row.id));
          form.purchaseIds = (form.purchaseIds || []).filter(id => valid.has(id));
        });
      }
      if (key === 'workflowNodes') {
        for (const f of schema.value.fields) f.calculated = f.key !== 'roleId' && (Number(dialog.row?.enabled) === 1 || !!dialog.row?.publishedAt || (f.type === 'flow' && !!dialog.row?.id));
      }
      loadFlows();
    }
    else {
      // Keep filters and page only for this open tab, never keep records or selections.
      const tab = state.tabs.find(tab => tab.key === key)
      resetState()
      if (tab?.query && state.drill?.key !== key && !(key === 'workflowNodes' && state.workflowFilter)) {
        const saved = tab.query
        for (const name of Object.keys(filters)) if (name in saved.filters) filters[name] = saved.filters[name]
        filtersVisible.value = saved.filtersVisible
        page.value = saved.page
        size.value = saved.size
        sort.value = saved.sort
        logType.value = saved.logType
      }
      onBeforeUnmount(() => {
        listRequest++
        if (tab) tab.query = {
          filters:JSON.parse(JSON.stringify(filters)),filtersVisible:filtersVisible.value,
          page:page.value,size:size.value,sort:sort.value,logType:logType.value
        }
      })
      refreshNodes()
      loadFlows()
      if (state.drill?.key === key) {
        const { status, projectId, month } = state.drill;
        if (status) filters.status = status;
        if (projectId && projectOptions.value.some(item => item.id === projectId)) filters.projectId = projectId;
        if (month && 'month' in filters) filters.month = month;
        state.drill = null;
      }
      nextTick(load);
      watch(() => state.workflowFilter, value => { if (value && key === 'workflowNodes') { refreshNodes(); search(); } });
    }
    const compact = ref(compactQuery.matches);
    const syncMode = () => {
      compact.value = compactQuery.matches
      selected.value = []
      if (!filterCount.value) filtersVisible.value = !compact.value
    }
    onMounted(() => compactQuery.addEventListener('change', syncMode));
    onBeforeUnmount(() => compactQuery.removeEventListener('change', syncMode));
    const assignPosition = account => {
      const org = state.data.organizations.find(item => item.id === account.organizationId);
      openDocument('edit', 'positions', {userId:account.id,organizationId:account.organizationId,organizationType:org?.type});
    };
    const canSettle = row => canView('materialPayments') && auth.hasPermi('wuye:materialPayments:add')
      && (isAdmin() || state.data.moduleProjects.materialPayments?.includes(row.projectId))
      && row.receiptStatus === '已收货' && num(row.actualAmount) > num(row.paidAmount)
    const rowActions = { schema, can, settle, canSettle, canEditRow, openForm, viewRecord, receive, resetAccountPassword, openRole,
      assignPosition, collect, submitRecord, voucher, downloadFile }
    return { filtersVisible, filterCount, ledgerTable, hiddenColumns, requiredColumn, toggleColumn, setHidden, columnWidth,
      logType, auditView, can, toggleAction, compact, rowActions, columnGroups, openDocument, openPage, staff, addPerson, flows,
      printForm, openRole, menuTitles, collection, collect, saveCollection,
      voucher, receipt, saveReceipt, downloadAttachment,
      state, schema, filters, filterFields, filterOptions, page, size, total, totals, sort, sortOptions, rows, selected, dialog, form, formRef,
      rules, columns, sumFields, summaryMethod, editableFields, formSections, canEdit, canEditRow, projectOptions, showProjectFilter, moduleGroups,
      optionsFor, roleChoices, changeRelation, generatePassword, flowDialog, isAdmin, canView, money, displayText, isStatusValue, statusType, isMoneyField, num,
      load, search, reset, openForm, onFileChange, storedAttachmentName, save, closeTab, viewRecord, resetAccountPassword, downloadFile, submitRecord,
      deleteRecord, receive, settle, showFlow, batchDelete, exportExcel, importExcel,
      advanced, lines, receiptLines, receiptSearch, receiptQuery, locationPicker, chooseLocation, locations, applyLocation, setPurchaseEditor, canContinue, entryVersion, receiptValue, purchaseChoices, settlementTotal, projectName, projectBranch, relationName };
  },
}
</script>

<template>
  <section v-if="!editorTab" class="list-page ledger-list" :data-module="schema.key" v-loading="state.loading">
    <div v-if="schema.key==='logs'" class="table-toolbar">
      <el-radio-group v-model="logType" @change="reset">
        <el-radio-button value="business">业务日志</el-radio-button>
        <el-radio-button value="operlog">若依操作日志</el-radio-button>
        <el-radio-button value="logininfor">登录日志</el-radio-button>
        <el-radio-button value="operations">运行状态</el-radio-button>
      </el-radio-group>
    </div>
    <operations-panel v-if="logType==='operations'" />
    <template v-else>
    <form v-if="!auditView" v-show="filtersVisible" class="filter-bar" @submit.prevent="search">
      <div v-for="field in filterFields" :key="field.key" class="filter-item" :class="{'wide-keyword':field.key==='keyword' && schema.key==='purchases'}">
        <label>{{ field.label }}</label>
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
      </div>
    </form>
    <div class="table-toolbar ledger-toolbar">
      <el-button v-if="canEdit && !schema.editOnly" v-hasPermi="['wuye:'+schema.key+':add']" class="btn-add" @click="openForm(null)"><i class="fas fa-plus"></i>{{ schema.key==='purchases' ? '新增采购申请' : schema.key==='materialPayments' ? '新增收货付款申请' : '新增' }}</el-button>
      <el-button v-if="can('remove') && isAdmin() && canEdit && !schema.editOnly && !schema.posting && selected.length" class="btn-delete" @click="batchDelete"><i class="fas fa-trash"></i>删除</el-button>
      <el-button v-if="!auditView && can('export')" class="btn-export" @click="exportExcel"><i class="fas fa-file-export"></i>导出 Excel</el-button>
      <el-button v-if="schema.importable && canEdit && can('add')" class="btn-import" @click="importExcel"><i class="fas fa-file-import"></i>导入 Excel</el-button>
      <el-button v-if="schema.settle && canView('materialPayments')" v-hasPermi="['wuye:materialPayments:add']" class="outline-dark" @click="settle()"><i class="fas fa-calculator"></i>合并申请付款</el-button>
      <el-button v-if="schema.workflow" class="outline-dark" @click="showFlow()"><i class="fas fa-check-circle"></i>查看流程</el-button>
      <div class="ledger-tools">
        <el-button v-if="!auditView" text :aria-expanded="filtersVisible" @click="filtersVisible=!filtersVisible">
          <el-icon><Filter/></el-icon>{{ filtersVisible ? '收起筛选' : filterCount ? '筛选 ('+filterCount+')' : '展开筛选' }}
        </el-button>
        <el-popover v-if="!compact" placement="bottom-end" trigger="click" :width="242">
          <template #reference><el-button text><el-icon><Operation/></el-icon>显示列</el-button></template>
          <div class="column-picker">
            <header>显示列<el-button link @click="setHidden([])">恢复全部</el-button></header>
            <el-checkbox v-for="col in columns" :key="col.key" :disabled="requiredColumn(col)"
              :model-value="requiredColumn(col) || !hiddenColumns.includes(col.key)" @change="toggleColumn(col)">{{col.label}}</el-checkbox>
            <small>仅影响当前台账显示，导出保留全部列。</small>
          </div>
        </el-popover>
      </div>
    </div>
    <div v-if="compact" class="mobile-records">
      <p v-if="!rows.length" class="mobile-empty">暂无记录</p>
      <div v-if="rows.length && sumFields.length" class="mobile-totals">
        <span v-for="col in columns.filter(c=>sumFields.includes(c.key))" :key="col.key">{{col.label}}合计 <b>{{money(totals[col.key])}}</b></span>
      </div>
      <article v-for="row in rows" :key="row.id">
        <header>
          <input type="checkbox" v-if="schema.settle || (isAdmin() && canEdit && !schema.posting && !schema.editOnly)" v-model="selected" :value="row" aria-label="选择记录">
          <button v-if="!auditView" @click="viewRecord(row)">{{columns[0].text(row)}}</button>
          <b v-else>{{columns[0].text(row)}}</b>
          <span v-if="columns.some(c => c.key === 'status')" class="state-tag" :class="statusType(row.status)">{{row.status}}</span>
        </header>
        <dl><template v-for="col in columns.slice(1).filter(c=>c.key!=='status' && c.text(row)!=='—')" :key="col.key">
          <dt>{{col.label}}</dt><dd>{{col.text(row)}}</dd>
        </template></dl>
        <row-actions v-if="!auditView" :actions="rowActions" :row="row" />
      </article>
    </div>
    <div v-else class="table-wrap" :class="{ 'empty-table': !rows.length }">
      <el-table ref="ledgerTable" :data="rows" class="enterprise-table" height="100%" empty-text="暂无记录"
        :show-summary="rows.length > 0 && sumFields.length > 0" :summary-method="summaryMethod" @selection-change="selected = $event">
        <el-table-column type="selection" width="36" v-if="schema.settle || (isAdmin() && canEdit && !schema.posting && !schema.editOnly)" />
        <el-table-column type="index" label="序号" width="46" :index="index => (page - 1) * size + index + 1" />
        <template v-for="column in columnGroups" :key="column.key">
          <el-table-column v-if="column.children" :label="column.label">
            <el-table-column v-for="child in column.children" :key="child.key" :prop="child.key" :label="child.label" :min-width="child.width" show-overflow-tooltip>
              <template #default="{ row }">{{ child.text(row) }}</template>
            </el-table-column>
          </el-table-column>
          <el-table-column v-else :prop="column.key" :label="column.label" :min-width="columnWidth(column)" :align="column.money ? 'right' : 'left'" show-overflow-tooltip>
            <template #default="{ row }">
              <el-button v-if="column.link" link type="primary" class="table-link" :title="column.text(row)" @click="viewRecord(row)">{{ column.text(row) }}</el-button>
              <el-button v-else-if="column.key === 'hasVoucher' && row.voucherName" link type="primary" @click="downloadAttachment(schema.key,row.id,'voucher',row.voucherName)">下载</el-button>
              <el-button v-else-if="schema.key === 'permissionSettings' && column.key === 'name'" link type="primary" @click="openRole(row)">{{ row.name }}</el-button>
              <span v-else-if="column.tag" class="state-tag" :class="statusType(row[column.key])">
                <i v-if="statusType(row[column.key]) !== 'info'" class="fas" :class="{'fa-check':statusType(row[column.key])==='success','fa-clock':statusType(row[column.key])==='warning','fa-circle-exclamation':statusType(row[column.key])==='danger'}"></i>
                {{ column.text(row) }}
              </span>
              <span v-else :class="{ money:column.money }">{{ column.text(row) }}</span>
            </template>
          </el-table-column>
        </template>
        <el-table-column v-if="!auditView" label="操作" fixed="right" :width="schema.key === 'users' ? 216 : schema.workflow || ['propertyFees','roles','library'].includes(schema.key) ? 148 : 78">
          <template #default="{ row }">
            <row-actions v-if="!auditView" :actions="rowActions" :row="row" />
          </template>
        </el-table-column>
      </el-table>
    </div>
    <el-dialog v-model="collection.visible" title="登记收款" width="min(480px,95vw)">
      <p>{{ collection.bill?.roomName }} · {{ collection.bill?.month }} · {{ collection.bill?.category }}　未收 {{ money(collection.bill?.arrears) }} 元</p>
      <el-form label-width="100px">
        <el-form-item label="本次收款" required><el-input-number v-model="collection.amount" :min="0.01" :precision="2" :max="collection.bill?.arrears" /></el-form-item>
        <el-form-item label="收款凭证号" required><el-input v-model.trim="collection.reference" maxlength="100" /></el-form-item>
      </el-form>
      <template #footer><el-button @click="collection.visible=false">取消</el-button><el-button type="primary" :loading="collection.saving" @click="saveCollection">确认登记</el-button></template>
    </el-dialog>
    <el-dialog v-model="receipt.visible" title="验收入库" class="receipt-dialog" align-center :close-on-click-modal="false" destroy-on-close width="min(920px,95vw)" append-to-body>
      <p>{{receipt.row?.orderNo}} · {{receipt.row?.category}}　计划 {{money(receipt.row?.amount)}} 元</p>
      <div class="receipt-lines">
        <div v-for="(row,i) in receipt.items" :key="i" class="receipt-item">
          <div>
            <b>{{i+1}}. {{row.materialName}} {{row.spec}}</b>
            <small>计划 {{row.quantity}} {{row.unit}} × {{row.price}} 元</small>
          </div>
          <label>实收数量（{{row.unit}}）<el-input-number v-model="row.actualQuantity" :aria-label="'第 '+(i+1)+' 行实收数量'" :min="0" :controls="false" /></label>
          <label>实收单价（元）<el-input-number v-model="row.actualPrice" :aria-label="'第 '+(i+1)+' 行实收单价'" :min="0" :controls="false" /></label>
          <b>小计 {{receiptValue(row) == null ? '—' : money(receiptValue(row)/100)}} 元</b>
        </div>
      </div>
      <div class="receipt-proof">
        <strong>本次实收 {{ money(receipt.items.reduce((sum,item)=>sum + (receiptValue(item) || 0),0) / 100) }} 元</strong>
        <el-input v-model="receipt.note" placeholder="验收备注，如数量或价格差异" maxlength="500" />
        <label v-for="[kind,label] in [['delivery','送货单'],['receiptPhoto','收货照片']]" :key="kind">
          {{label}} <input type="file" accept=".pdf,.png,.jpg,.jpeg,.docx,.xlsx" @change="receipt.files[kind]=$event.target.files[0]" />
        </label>
        <small>确认后更新库存。付款由财务另行提交事后审批。</small>
      </div>
      <template #footer><el-button @click="receipt.visible=false">取消</el-button><el-button type="primary" @click="saveReceipt" :loading="receipt.saving">确认收货</el-button></template>
    </el-dialog>
    <pager-bar v-model:page="page" v-model:size="size" v-model:sort="sort" :total="total" :sort-options="auditView ? [] : sortOptions" @change="load" />
    </template>
    <el-dialog v-model="flowDialog.visible" :title="flowDialog.name" class="diagram-dialog" width="min(620px, calc(100vw - 32px))" top="5vh" append-to-body>
      <approval-diagram :nodes="flowDialog.nodes" />
    </el-dialog>
  </section>

  <article v-else class="workspace-document ledger-editor" :inert="dialog.saving" :data-module="schema.key">
    <el-form ref="formRef" :key="entryVersion" :model="form" :disabled="dialog.saving" :rules="rules" label-width="130px" class="document-body enterprise-form" @submit.prevent>
      <template v-for="section in formSections" :key="section.title">
        <div v-if="section.title !== '基本信息'" class="section-bar">{{ section.title }}</div>
        <div class="enterprise-form-grid">
          <div v-for="field in section.fields" :key="field.key" :data-field="field.key" :class="{ 'line-field': ['items','salaryLines','purchaseMulti'].includes(field.type), 'full-field': field.full || ['textarea','items','purchaseMulti','moduleSelection','password'].includes(field.type) }">
            <el-form-item :label="field.label" :prop="field.key">
              <el-select v-if="field.type === 'roleList'" multiple clearable filterable v-model="form[field.key]" :placeholder="field.key==='delegatedRoleIds' ? '留空不授予账号管理能力' : '不限制角色'">
                <el-option v-for="role in roleChoices(field)" :key="role.id" :value="role.id" :label="role.name + (role.organizationType ? ' · ' + role.organizationType : '')" />
              </el-select>
              <el-checkbox v-else-if="field.type === 'checkbox'" v-model="form[field.key]" :aria-label="field.label" />
              <div v-else-if="field.type === 'salaryLines'" class="items-editor">
                <div class="table-toolbar">
                  <el-button class="btn-add" @click="addPerson()"><i class="fas fa-plus"></i>新增</el-button>
                  <el-button class="btn-delete" @click="lines.del"><i class="fas fa-trash"></i>删除</el-button>
                  <el-button class="btn-export" @click="lines.download"><i class="fas fa-file-export"></i>导出Excel</el-button>
                  <el-button class="btn-import" @click="lines.upload"><i class="fas fa-file-import"></i>导入Excel</el-button>
                </div>
                <el-table :data="form.items" class="enterprise-table" border @selection-change="rows => lines.selected.value = rows">
                  <el-table-column type="selection" width="40" />
                  <el-table-column type="index" label="序号" width="60" />
                  <el-table-column label="员工" min-width="135"><template #default="{ row }">
                    <el-select v-model="row.employeeId" filterable><el-option v-for="p in staff" :key="p.id" :value="p.id" :label="p.name" /></el-select>
                  </template></el-table-column>
                    <el-table-column label="考勤天数" width="100"><template #default="{row}"><el-input-number v-model="row.attendanceDays" :min="0" :max="31" :controls="false"/></template></el-table-column>
                    <el-table-column label="应发工资" width="130"><template #default="{row}"><el-input-number v-model="row.grossSalary" :min="0" :precision="2" :controls="false"/></template></el-table-column>
                  <el-table-column label="实发工资" min-width="150"><template #default="{ row }"><el-input-number v-model="row.actualSalary" :controls="false" :precision="2" :min="0" /></template></el-table-column>
                  <el-table-column v-if="field.type === 'salaryLines'" label="备注" min-width="160"><template #default="{row}"><el-input v-model="row.remark" /></template></el-table-column>
                  <el-table-column label="操作" width="80" fixed="right"><template #default="{ $index }"><el-button link type="danger" @click="form.items.splice($index,1)">删除</el-button></template></el-table-column>
                </el-table>
              </div>
              <!-- 物资清单 -->
              <purchase-items v-else-if="field.type === 'items'" :ref="setPurchaseEditor" :items="form.items"
                @download="lines.download" @upload="lines.upload" />
              <!-- 结算收货单 -->
              <div v-else-if="field.type === 'purchaseMulti'" class="settle-field">
                                      <div class="receipt-filter">
                    <label>查收货单</label><el-input v-model="receiptQuery" placeholder="采购单号、入库单号或物资名称" clearable @keyup.enter="receiptSearch=receiptQuery" @clear="receiptSearch=''" />
                    <el-button type="primary" @click="receiptSearch=receiptQuery">筛选</el-button>
                  </div>
                  <div v-if="compact" class="receipt-options">
                    <label v-for="order in receiptLines" :key="order.id">
                      <input type="checkbox" v-model="form.purchaseIds" :value="order.id" :aria-label="order.orderNo">
                      <span><b>{{order.orderNo}}</b> · {{order.category}}<br>{{order.materialName}}<br>
                        <small>{{order.purchaseDate}}　{{relationName('supplier', order.supplierId)}}</small><br>
                        未付 {{money(num(order.actualAmount)-num(order.paidAmount))}} 元
                      </span>
                    </label>
                    <p v-if="!receiptLines.length">暂无符合条件的已收货单</p>
                  </div>
                  <el-table v-else :data="receiptLines" max-height="280" class="enterprise-table" border empty-text="暂无符合条件的已收货单">
                    <el-table-column width="40"><template #default="{row}"><input type="checkbox" v-model="form.purchaseIds" :value="row.id" :aria-label="row.orderNo" /></template></el-table-column>
                    <el-table-column type="index" label="序号" width="60" />
                    <el-table-column prop="orderNo" label="采购编号" min-width="150" />
                    <el-table-column prop="category" label="入库仓库" min-width="110" />
                    <el-table-column prop="materialName" label="物资名称" min-width="150" />
                    <el-table-column prop="purchaseDate" label="采购日期" min-width="120" />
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
              <div v-else-if="field.type === 'actionSelection'" class="action-permissions">
                <p>勾选允许的操作。取消勾选后保留查询权限。审批人还须符合流程节点规则。</p>
                <div v-for="module in form.modules" :key="module">
                  <b>{{ menuTitles[module] }}</b>
                  <el-checkbox v-for="item in state.data.actionDirectory?.filter(item => item.module === module)" :key="item.code"
                    :model-value="!form.deniedActions.includes(item.code)" @change="enabled=>toggleAction(item.code, enabled)">
                    {{item.label.split('·').at(-1)}}
                  </el-checkbox>
                </div>
              </div>
              <el-checkbox-group v-else-if="field.type === 'moduleSelection'" v-model="form[field.key]" class="module-permissions">
                <fieldset v-for="(group, index) in moduleGroups" :key="index" class="module-permission-group">
                  <legend>{{ group.title === '其他模块' && group.items.length === 1 ? group.items[0].title : group.title }}</legend>
                  <el-checkbox v-for="option in group.items" :key="option.key" :value="option.key">{{ option.title }}</el-checkbox>
                </fieldset>
              </el-checkbox-group>
              <el-select v-else-if="['select','room','stock','branch','flow','node','project','supplier','employee','account','purchase','organization','role','userAccount'].includes(field.type)" v-model="form[field.key]"
                :allow-create="field.creatable" :disabled="field.calculated || (!isAdmin() && !!dialog.row?.id && ['users','positions'].includes(schema.key) && ['organizationType','userId','organizationId'].includes(field.key)) || (field.type === 'project' && (!!dialog.row?.id || (!isAdmin() && projectOptions.length <= 1))) || (schema.key === 'organizations' && ((field.key === 'type' && !!dialog.row?.id) || (field.key === 'parentId' && form.type === '公司')))"
                clearable filterable @change="changeRelation(field)">
                <el-option v-for="option in optionsFor(field, form, true)" :key="option.value" :value="option.value" :label="option.label" />
              </el-select>
              <div v-else-if="field.unit || field.key === 'latitude'" class="unit-control">
                <el-input-number v-model="form[field.key]" :min="field.min" :precision="field.money ? 6 : undefined" :controls="false" placeholder="请输入" />
                <span v-if="field.unit">{{ field.unit }}</span>
                <el-button v-if="field.key === 'latitude'" class="btn-back" @click="chooseLocation">选择位置</el-button>
              </div>
              <el-input-number v-else-if="field.type === 'number'" v-model="form[field.key]" :disabled="field.calculated" :placeholder="field.placeholder || '请输入'" :min="field.min" :max="field.max" :precision="field.money ? 2 : undefined" :controls="false" />
              <el-input v-else-if="field.type === 'textarea'" v-model="form[field.key]" type="textarea" :autosize="{minRows:2,maxRows:8}" />
              <div v-else-if="field.type === 'password'" class="password-entry">
                <el-input v-model="form[field.key]" type="password" :placeholder="field.placeholder || '请输入密码'" autocomplete="new-password" show-password />
                <el-button v-if="schema.key === 'users'" @click="generatePassword">生成随机密码</el-button>
              </div>
              <input v-else-if="['date','month','time'].includes(field.type)" class="date-control" v-model="form[field.key]" :disabled="field.calculated" :type="field.type" :aria-label="field.label" />
              <el-date-picker v-else-if="field.type === 'datetime-local'" v-model="form[field.key]" type="datetime" value-format="YYYY-MM-DD HH:mm:00" />
              <div v-else-if="field.type === 'file'" class="file-field">
                <label>选择文件<input type="file" :aria-label="field.label" @change="event => onFileChange(field, event)" accept=".pdf,.docx,.xlsx,.csv,.txt,.png,.jpg,.jpeg"></label>
                <span class="file-help">{{ field.help || '支持 PDF、Office 文档及图片，附件合计不超过 10MB' }}</span>
                <span v-if="form[field.key]" class="file-current">当前附件：{{ form[field.key] }}</span>
              </div>
              <el-input v-else v-model="form[field.key]" :disabled="field.calculated || (schema.key === 'users' && field.key === 'username' && !!dialog.row?.id)" :placeholder="field.placeholder || '请输入' + field.label" />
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
      <div v-if="schema.formNote || schema.help" class="form-note">{{ schema.formNote || schema.help }}</div>
    </el-form>
    <footer class="document-footer">
      <el-button v-if="schema.workflow && can('submit',form.projectId)" type="primary" class="btn-lg save-draft" :disabled="dialog.saving" @click="save(false)">保存草稿</el-button>
      <el-button v-if="canContinue" class="btn-lg btn-next" :disabled="dialog.saving" @click="save(false,true)">保存并继续</el-button>
      <el-button type="primary" class="btn-lg" :loading="dialog.saving" @click="save(schema.workflow && can('submit',form.projectId))">{{ schema.workflow && !can('submit',form.projectId) ? '保存草稿' : schema.key === 'purchases' ? '提交采购事前审批' : schema.key === 'materialPayments' ? '提交收货付款事后审批' : schema.workflow ? '提交审批' : schema.posting ? '确认入账' : '保存' }}</el-button>
      <el-button class="btn-print btn-lg" :disabled="dialog.saving" @click="printForm">打印</el-button>
      <el-button class="btn-back btn-lg" :disabled="dialog.saving" @click="closeTab(editorTab.key)">返回</el-button>
    </footer>
  </article>
</template>
