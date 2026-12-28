import { ElMessage, ElMessageBox } from 'element-plus'
import { lineCents } from './purchaseEntry'
import store from '@/store'
import useWorkspaceStore from '@/store/modules/workspace'
import usePermissionStore from '@/store/modules/permission'
import useUserStore from '@/store/modules/user'
import auth from '@/plugins/auth'
import { getCodeImg } from '@/api/login'
import { propertyRequest } from '@/api/wuye'
import { C } from '@/domain'
import router from '@/router'

export const state = useWorkspaceStore(store)

export const api = async (url, options = {}) => {
  state.loading++;
  try {
    return await propertyRequest(url, options)
  } finally { state.loading = Math.max(0, state.loading-1) }
};

export const num = value => Number(value || 0);
export const esc = value => String(value ?? '').replace(/[&<>'"]/g, char => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', "'": '&#39;', '"': '&quot;' }[char]));
export const money = value => num(value).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
export const serverDate = () => String(state.data.serverTime || new Date().toISOString()).slice(0, 10);
export const serverMonth = () => serverDate().slice(0, 7);
export const isAdmin = () => state.user?.role === 'ADMIN';
export const canView = key => !!state.data.allowedModules?.includes(key) && auth.hasPermi('wuye:' + key + ':access');
export const referenceSources = {
  project: 'projects', room:'rooms', stock:'inventory', supplier: 'suppliers', employee: 'employees', account: 'accounts',
  purchase: 'purchases', organization: 'organizations', role: 'roleDirectory', userAccount: 'userDirectory'
};
export const menuTitles = {};
export const registerMenuTitles = items => items.forEach(item => {
  if (item.children) registerMenuTitles(item.children);
  else menuTitles[item.key] = item.title;
});


export const projectName = id => state.data.projects?.find(item => item.id === id)?.name || id || '全公司';
export const relationName = (type, id) => {
  const source = referenceSources[type];
  const row = (state.data[source] || []).find(item => item.id === id);
  if (!row) return id || '';
  return row.name || row.accountName || row.orderNo || row.materialName || id;
};
export const statusType = status => ({
  '已完成':'success', '已关闭':'success', '已整改':'success', '待整改':'danger', '未缴':'danger', '待派单':'warning', '处理中':'warning',
  '已审批': 'success', '已通过': 'success', '已签订': 'success', '已缴清': 'success', '正常': 'success',
  '启用': 'success', '在职': 'success', '合作中': 'success', '在建': 'success', '已确认': 'success', '已同步': 'success',
  '待审批': 'warning', '审批中': 'warning', '部分缴纳': 'warning', '未收货': 'warning', '待核对': 'warning', '待签订': 'warning',
  '已驳回': 'danger', '停用': 'danger', '离职': 'danger', '停工': 'danger', '已过期': 'danger', '淘汰': 'danger'
}[status] || 'info');
export const isMoneyField = field => field.money || (field.type === 'number' && /amount|income|cost|price|balance|profit|saving|cap|salary|budget|deposit|payable|received|arrears/i.test(field.key));
export const displayText = (row, field) => {
  const value = row?.[field.key];
  if (field.key === 'delegatedRoleIds') return Array.isArray(value) && value.length
    ? value.map(id => relationName('role', id)).join('、') : '无';
  if (field.type === 'moduleName') return menuTitles[value] || value || '—';
  if (field.key === 'parentId' && row?.parentName && row.parentName !== '—') return row.parentName;
  if (value == null || value === '') return '—';
  if (field.type === 'room' && row.roomName) return row.roomName;
  if (field.type === 'flow') return row.flowName || value;
  if (field.type in referenceSources) return relationName(field.type, value);
  if (field.key === 'projectId') return projectName(value);
  if (isMoneyField(field)) return money(value);
  return String(value);
};
export const isStatusValue = value => statusType(value) !== 'info' || ['草稿', '未提交', '争议审议中'].includes(value);

export const menuRoutes = new Map();
export const addRoutes = items => items.forEach(item => item.children ? addRoutes(item.children) : menuRoutes.set(item.route, item));

export const systemName = document.title;
export const projectBranch = id => state.data.projects?.find(item => item.id === id)?.branch || '';
export const branchNames = () => [...new Set((state.data.organizations || []).filter(row => row.type === '分公司').map(row => row.name)
  .concat((state.data.projects || []).map(row => row.branch)).filter(Boolean))];

export const findMenu = key => {
  let found = null;
  const walk = items => items.forEach(entry => {
    if (entry.key === key) found = entry;
    if (entry.children) walk(entry.children);
  });
  walk(visibleMenus());
  return found;
};
export const visibleMenus = () => {
  const walk = items => items.filter(item => !item.admin || isAdmin() || canView('users'))
    .map(item => item.admin && !isAdmin()
      ? {...item, title:'团队管理', children:item.children.flatMap(child => child.children || [child]).filter(sub => canView(sub.key))} : item)
    .map(item => item.children ? { ...item, children: walk(item.children) } : item)
    .filter(item => item.children ? item.children.length : canView(item.key));
  return walk(C.menus);
};
export const openPage = key => {
  const menu = findMenu(key);
  if (!menu) return;
  if (!state.tabs.some(tab => tab.key === key)) {
    if (state.tabs.length >= 15) return ElMessage.warning('最多打开15个标签页，请先关闭部分标签页');
    state.tabs.push({ key, title: menu.title });
  }
  state.active = key;
  if (window.innerWidth <= 720) state.collapsed = true;
};
export const openDocument = (kind, module, row, options = {}) => {
  const id = options.approvalId || row?.id || (module === 'positions' && row?.userId ? 'new-' + row.userId : 'new');
  const key = `${kind}/${module}/${id}`;
  const action = kind === 'edit' ? (row?.id ? '编辑' : '新增') : (options.editable ? '审核' : '查看');
  const title = C.schemas[module]?.formTitle || C.schemas[module]?.title || menuTitles[module] || module;
  const existing = state.tabs.find(tab => tab.key === key);
  if (!existing) {
    if (state.tabs.length >= 15) return ElMessage.warning('最多打开15个标签页，请先关闭部分标签页');
    state.tabs.push({
      key, title: action + title, kind, module, row,
      returnTo: state.active, ...options
    });
  } else if (options.editable) {
    existing.editable = true;
    existing.title = `审核${title}`;
  }
  state.active = key;
};
// Only the in-memory editor is retained when switching tabs. Never persist form contents.
export const confirmDiscard = async (tabs = state.tabs) => {
  if (tabs.some(tab => tab.saving)) {
    ElMessage.info('正在保存，请稍候')
    return false
  }
  const dirty = tabs.filter(tab => tab.dirty)
  if (!dirty.length) return true
  const title = dirty.length === 1 ? '「' + dirty[0].title + '」' : dirty.length + ' 张单据'
  try {
    await ElMessageBox.confirm(title + '还有未保存的内容。放弃后无法恢复。', '放弃未保存的修改？', {
      confirmButtonText:'放弃修改', cancelButtonText:'继续填写', autofocus:false
    })
    return true
  } catch { return false }
}
export const closeTab = async key => {
  const tab = state.tabs.find(t => t.key === key)
  if (!tab || (tab.dirty || tab.saving) && !await confirmDiscard([tab])) return
  if (key === 'todo' && state.tabs.length === 1) return;
  const index = state.tabs.findIndex(tab => tab.key === key);
  const returnTo = state.tabs[index]?.returnTo;
  state.tabs = state.tabs.filter(tab => tab.key !== key);
  if (!state.tabs.length) state.tabs.push({ key:'todo', title:'待办中心' });
  if (state.active === key) {
    state.active = state.tabs.find(tab => tab.key === returnTo)?.key || state.tabs[Math.max(0, index - 1)]?.key || 'todo';
  }
};
export const closeOtherTabs = async () => {
  if (!await confirmDiscard(state.tabs.filter(tab => tab.key !== state.active))) return
  state.tabs = state.tabs.filter(tab => tab.key === state.active);
};
export const showLogin = () => {
  useUserStore(store).clear()
  usePermissionStore(store).resetRoutes()
  C.menus = []
  menuRoutes.clear()
  state.user = null;
  state.tabs = [{ key: 'todo', title: '待办中心' }];
  state.active = 'todo';
  state.todoBox = 'todo';
  state.data = {};
  state.drill = null;
  router.replace('/login')
  sessionStorage.removeItem('wuye_token');
  refreshCaptcha();
};
export const refreshBootstrap = async () => {
  const account = useUserStore(store)
  const permissions = usePermissionStore(store)
  await account.getInfo()
  const data = await api('/api/bootstrap')
  await permissions.generateRoutes()
  C.menus = permissions.sidebarRouters
  menuRoutes.clear()
  addRoutes(C.menus)
  Object.keys(menuTitles).forEach(key => delete menuTitles[key])
  registerMenuTitles(C.menus)
  state.data = data
  sessionStorage.setItem('wuye_account', data.user.id)
  state.user = state.data.user;
  state.tabs = state.tabs.filter(tab => canView(tab.module || tab.key));
  if (!state.tabs.length) state.tabs.push({ key:'todo', title:'待办中心' });
  if (!state.tabs.some(tab => tab.key === state.active)) state.active = 'todo';
  return state.data;
};
export const refreshCaptcha = async () => {
  try {
    const data = await getCodeImg();
    state.captcha = { svg: data.svg, id: data.id, value: '' };
  } catch (error) { ElMessage.error(error.message); }
};
export const legacyItems = row => Array.isArray(row?.items) && row.items.length ? row.items
  : row?.materialName ? [{ category: row.category || '其他', materialName: row.materialName, spec: '', unit: row.unit, quantity: row.quantity, price: row.price,
    actualQuantity: row.receiptStatus === '已收货' ? row.actualQuantity : row.quantity, actualPrice: row.receiptStatus === '已收货' ? row.actualPrice : row.price }] : [];
export const lineTotal = line => line.actualAmount ?? (lineCents({
  quantity:line.actualQuantity ?? line.quantity, price:line.actualPrice ?? line.price
}) / 100)
export const fileUrl = (module, id, kind) => `/api/file?module=${encodeURIComponent(module)}&id=${encodeURIComponent(id)}&kind=${kind}`;
export const downloadAttachment = async (module, id, kind, name, orderId) => {
  try {
    const file = await api(fileUrl(module, id, kind) + (orderId ? "&orderId=" + encodeURIComponent(orderId) : ""), { responseType: 'blob' });
    const url = URL.createObjectURL(file);
    const link = document.createElement('a');
    link.href = url; link.download = name || '附件'; link.click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  } catch (error) { ElMessage.error(error.message); }
};
