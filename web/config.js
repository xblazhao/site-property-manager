(() => {
  const f = (key, label, type = 'text', extra = {}) => ({ key, label, type, ...extra });
  const project = (required = true) => f('projectId', '所属项目', 'project', { required });
  const month = (required = true) => f('month', '所属月份', 'month', { required });
  const date = (label = '日期', required = true) => f('date', label, 'date', { required });
  const money = (key, label, required = false) => f(key, label, 'number', { required, money: true, min: 0 });
  const remark = f('remark', '备注', 'textarea', { full: true, list: false });
  const schemas = {};
  const define = (key, title, fields, extra = {}) => {
    schemas[key] = { key, title, fields: [...(extra.noProject ? [] : [project(extra.projectRequired !== false)]), ...fields], ...extra };
  };
  const item = (key, title, icon, route) => ({ key, title, icon, route });
  const group = (title, icon, children, extra = {}) => ({ title, icon, children, ...extra });
  const menus = [
    item('todo', '待办中心', 'tasks', 'to-do-tab'),
    item('propertyDashboard', '运营看板', 'chart-line', 'dashboard'),
    group('项目与客户', 'building', [
      item('projects', '项目档案', 'building', 'project-list'),
      item('rooms', '房屋与客户', 'door-open', 'rooms'),
      item('propertyContracts', '服务合同', 'file-contract', 'wy-contract-list'),
      item('workers', '宿舍入住', 'bed', 'gr-employee-list')
    ]),
    group('物业服务', 'headset', [
      item('workOrders', '服务工单', 'tools', 'work-orders'),
      item('inspections', '日常巡检', 'clipboard-check', 'inspections'),
      item('satisfactionSurveys','满意度调查','star','inquiry-list'),
      item('propertyFees', '收费台账', 'file-invoice-dollar', 'property-fees')
    ]),
    group('采购与库存', 'boxes', [
      item('materialSuppliers', '供应商', 'truck', 'logistics-company-list'),
      item('purchases', '采购收货', 'dolly', 'purchase-receive-list'),
      item('inventory', '实时库存', 'warehouse', 'inventory'),
      item('stockMovements', '领用与退库', 'people-carry', 'stock-movements'),
      item('stocktakes', '物资盘点', 'clipboard-list', 'stock-list')
    ]),
    group('食堂与小卖部', 'store', [
      item('cashierRecords', '销售收银', 'cash-register', 'cashier-list'),
      item('salesSummary', '销售汇总', 'chart-pie', 'sales-summary'),
      item('revenueNew', '经营月报', 'calculator', 'new-data-calculate-list'),
      item('revenueOld', '历史营收', 'history', 'old-data-calculate-list')
    ]),
    group('财务付款', 'wallet', [
      item('accounts', '资金账户', 'wallet', 'joint-account-list'),
      item('materialPayments', '物资付款', 'money-check-alt', 'purchase-payment-list'),
      item('salaryPayments', '工资付款', 'dollar-sign', 'salary-payment-list'),
      item('utilityPayments', '水电费付款', 'water', 'utility-payment-list'),
      item('wastePayments', '垃圾清运费付款', 'dumpster', 'garbage-payment-list'),
      item('miscPayments', '其他付款', 'ellipsis-h', 'miscellaneous-payment-list')
    ]),
    group('员工管理', 'users', [
      item('employees', '员工档案', 'user-circle', 'gq-employee-list'),
      item('attendance', '员工考勤', 'calendar-check', 'attendance-list'),
      item('attendanceCorrections', '考勤补卡', 'calendar-plus', 'attendance-repair-list'),
      item('leaves', '请假管理', 'calendar-times', 'employee-leave-list')
    ]),
    item('library', '资料库', 'folder-open', 'document-list'),
    group('系统管理', 'tools', [
      group('用户管理', 'building', [
        item('organizations', '组织机构', 'building', 'org-list'),
        item('users', '账户管理', 'users', 'account-list'),
        item('roles', '角色管理', 'user-tag', 'role-list'),
        item('positions', '岗位管理', 'lock', 'post-list')
      ], { nested: true }),
      item('permissionSettings', '权限设置', 'user-lock', 'permission-list'),
      group('流程管理', 'stream', [
        item('workflowFlow', '流程图', 'project-diagram', 'workflow-list'),
        item('workflowNodes', '流程节点', 'sitemap', 'workflow-node-list'),
        item('approvalRecords', '流程审批记录', 'clipboard-check', 'workflow-record-list')
      ], { nested: true }),
      item('logs', '操作日志', 'history', 'log-list')
    ], { admin: true })
  ];
  const fieldHelpers = { f, project, month, date, money, remark };
  window.WuyeConfig = { menus, schemas, define, ...fieldHelpers };
})();
