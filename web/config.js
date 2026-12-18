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
    group('数据看板', 'chart-line', [
      item('companyDashboard', '公司级看板', 'building', 'company-board'),
      item('branchDashboard', '分公司看板', 'sitemap', 'branch-board'),
      item('projectDashboard', '项目看板', 'project-diagram', 'project-board')
    ]),
    group('品质管理', 'certificate', [
      item('redBlackEntries', '红黑榜列表', 'award', 'red-black-list'),
      item('satisfactionSurveys', '满意度调查', 'star', 'inquiry-list')
    ]),
    item('projects', '项目管理', 'project-diagram', 'project-list'),
    group('资源管理', 'cubes', [
      item('suppliers', '后勤供应商信息库', 'chart-bar', 'project-company-statistics'),
      item('cloudSuppliers', '云筑网供应商资源库', 'boxes', 'company-list'),
      item('materialSuppliers', '运营物资供应资源库', 'warehouse', 'logistics-company-list'),
      item('supplierMatches', '项目供应商适配表', 'truck', 'project-logistics-company-list')
    ]),
    group('策划管理', 'lightbulb', [
      item('tenders', '物业运营招标测算', 'calculator', 'bidding-calculation-list'),
      item('plans', '专项方案策划', 'file-signature', 'special-programme-list')
    ]),
    group('人员管理', 'users', [
      item('employees', '工勤人员信息', 'user-circle', 'gq-employee-list'),
      item('workers', '工人信息', 'user-circle', 'gr-employee-list'),
      group('考勤管理', 'calendar-check', [
        item('attendance', '工勤人员考勤', 'calendar-check', 'attendance-list'),
        item('attendanceCorrections', '考勤补卡管理', 'calendar-plus', 'attendance-repair-list'),
        item('leaves', '请假管理', 'calendar-times', 'employee-leave-list'),
        item('projectLocations', '项目打卡坐标', 'map-marker-alt', 'attendance-location-list'),
        item('attendanceStats', '考勤统计', 'chart-bar', 'attendance-statistics-list')
      ], { nested: true }),
      group('绩效考核', 'user-tie', [
        item('pointsAssessments', '管理人员考核', 'chart-line', 'performance-assessment-manage-list'),
        item('staffAssessments', '工勤人员考核', 'user-clock', 'staff-assessments-list')
      ], { nested: true })
    ]),
    group('物业运营', 'building', [
      group('运营汇总', 'chart-line', [
        item('purchaseSummary', '物资采购汇总表', 'chart-pie', 'purchase-material-static-list'),
        item('receiptSummary', '收货统计汇总', 'box-open', 'receive-category-static-list'),
        item('paymentSummary', '付款统计汇总', 'credit-card', 'payment-static-list')
      ], { nested: true }),
      group('共管账户', 'wallet', [
        item('accounts', '共管账户基本信息', 'info-circle', 'joint-account-list')
      ], { nested: true }),
      group('采购管理', 'shopping-cart', [
        item('purchases', '采购收货', 'dolly', 'purchase-receive-list'),
        item('stocktakes', '物资盘点', 'clipboard-list', 'stock-list')
      ], { nested: true }),
      group('资金管理', 'money-bill-wave', [
        item('materialPayments', '物资付款', 'money-check-alt', 'purchase-payment-list'),
        item('salaryPayments', '工资付款', 'dollar-sign', 'salary-payment-list'),
        item('utilityPayments', '水电费付款', 'water', 'utility-payment-list'),
        item('wastePayments', '垃圾清运费付款', 'dumpster', 'garbage-payment-list'),
        item('miscPayments', '杂项费付款', 'ellipsis-h', 'miscellaneous-payment-list'),
        item('bonusRequests', '奖金提单申请', 'gift', 'bonus-application-list'),
        item('cashierPayments', '收银系统付款', 'cash-register', 'cash-system-payment-list')
      ], { nested: true }),
      group('营收管理', 'chart-line', [
        item('revenueNew', '营收数据明细(新模式)', 'calculator', 'new-data-calculate-list'),
        item('revenueOld', '营收数据明细(老模式)', 'calculator', 'old-data-calculate-list'),
        item('canteenSummary', '食堂收费汇总', 'utensils', 'dining-summary-list'),
        item('supermarketSummary', '超市收费汇总', 'store', 'supermarket-summary-list'),
        item('cashierRecords', '收银数据', 'store', 'cashier-list')
      ], { nested: true }),
      item('propertyAssessments', '物业单位考核', 'money-bill-wave', 'property-unit-assessment-list'),
      item('profitDistributions', '完工项目利润分配', 'hand-holding-usd', 'operation-profit-distribution-list')
    ]),
    group('分包管理', 'users-cog', [
      item('subcontractSummary', '分包费用汇总', 'chart-pie', 'subcontract-total-list'),
      item('subcontractFees', '分包费用收取明细', 'file-invoice-dollar', 'subcontract-fee-collection-list')
    ]),
    group('CI管理', 'id-badge', [
      item('ciSummary', 'CI创效汇总', 'chart-line', 'ci-create-total-list'),
      item('ciSavings', 'CI管理创效', 'coins', 'ci-create-profit-list'),
      item('ciAssessments', 'CI单位考核', 'user-check', 'ci-examine-list')
    ]),
    group('安保管理', 'shield-alt', [
      item('securitySummary', '安保创效汇总', 'chart-line', 'security-total-list'),
      item('securityCosts', '安保管理创效', 'dollar-sign', 'security-cost-reduction-list'),
      item('securityAssessments', '安保单位考核', 'users-cog', 'guard-examine-list')
    ]),
    group('合同管理', 'file-contract', [
      item('propertyContracts', '物业合同管理', 'file-contract', 'wy-contract-list'),
      item('ciContracts', 'CI合同管理', 'file-signature', 'ci-contract-list'),
      item('securityContracts', '安保合同管理', 'file-alt', 'ab-contract-list'),
      item('responsibilities', '责任状列表', 'clipboard-check', 'responsibility-list')
    ]),
    item('library', '资料库', 'folder-open', 'document-list'),
    group('系统管理', 'tools', [
      group('用户管理', 'building', [
        item('organizations', '组织机构', 'building', 'org-list'),
        item('users', '账户管理', 'users', 'account-list'),
        item('roles', '角色管理', 'user-tag', 'role-list'),
        item('positions', '岗位管理', 'lock', 'post-list')
      ], { nested: true }),
      group('权限管理', 'user-shield', [
        item('permissionLibrary', '权限库', 'key', 'permission-library-list'),
        item('permissionSettings', '权限设置', 'user-lock', 'permission-list')
      ], { nested: true }),
      group('流程管理', 'stream', [
        item('workflowFlow', '流程图', 'project-diagram', 'workflow-list'),
        item('workflowNodes', '流程节点', 'sitemap', 'workflow-node-list'),
        item('approvalRecords', '流程审批记录', 'clipboard-check', 'workflow-record-list')
      ], { nested: true }),
      item('dictionaries', '数据字典', 'book', 'dictionary-list'),
      item('logs', '日志管理', 'history', 'log-list'),
      item('ciStrategies', 'CI策略项配置', 'sliders-h', 'ci-item-config-list'),
      item('securityTargets', '安保成本目标配置', 'bullseye', 'security-cost-config-list'),
      item('assessmentTemplates', '工勤考核模板', 'clipboard-check', 'staff-assessment-template-list'),
      item('materialPrices', '物资价格库', 'tag', 'material-price-list')
    ], { admin: true })
  ];
  // 既有库的独立台账，仍通过“其它”菜单和原权限访问。
  const legacy = ['qualityChecks', 'qualityProjects', 'redBlackList', 'unitAssessments', 'operationSummary'];
  const fieldHelpers = { f, project, month, date, money, remark };
  window.WuyeConfig = { menus, legacy, schemas, define, ...fieldHelpers };
})();
