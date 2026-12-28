(() => {
  const C = window.WuyeConfig;
  const { define, f, money } = C;
  const { select, text, file } = C.runtime;
  const monthly = { workflow: true, flowChange: true, importable: true };
  const project = () => f('projectId', '项目', 'project', { required: true });
  const month = (label = '年月') => f('month', label, 'month', { required: true });
  const amount = (key, label) => money(key, label + '(元)');
  const calculated = (key, label) => f(key, label, 'number', { money: true, calculated: true });
  const ratio = (key, label) => f(key, label + '(%)', 'number', { min: 0, max: 100 });
  const pick = (key, label, required = false) => ({ ...select(key, label, [], required), creatable: true });
  const branch = () => ({ ...select('branch', '分公司', []), transient: true });
  const fields = (pairs, field = amount) => Object.entries(pairs).map(([key, label]) => field(key, label));
  const oldFees = { management: '管理费', utilities: '水电费', temporary: '临建费' };
  const fees = { temporary: '临建使用费', water: '水费', electricity: '电费', sanitation: '卫生费', ac: '空调使用费' };
  const expenses = { canteenExpense: '食堂支出', marketExpense: '超市支出', laborCost: '工勤成本', utilityCost: '水电费',
    drainageCost: '排污清掏费', wasteCost: '垃圾清运费', miscCost: '杂项费', cashierCost: '收银系统' };

  define('revenueNew', '营收数据明细(新模式)', [
    { ...project(), label: '所属项目' }, month('月份'), f('residents', '住宿人数', 'number', { min: 0 }),
    ...fields({ canteenIncome: '食堂收入', marketIncome: '超市收入', cashIncome: '现金收入' }),
    calculated('income', '收入合计(元)'), ...fields(expenses), calculated('expense', '支出合计(元)'),
    ...fields({ canteenOpening: '食堂上月结转库存', canteenStock: '食堂本月库存', marketOpening: '超市上月结转库存', marketStock: '超市本月库存' }),
    ratio('seatRate', '食堂上座率'), calculated('canteenMargin', '食堂毛利率(%)'), calculated('marketMargin', '超市毛利率(%)'),
    calculated('profit', '利润(元)'), ratio('companyRatio', '我方分配比例'), calculated('distributionAmount', '分配后利润(元)')
  ], { ...monthly, noProject: true, formNote: [
    '收入合计 = 食堂收入 + 超市收入 + 现金收入',
    '支出合计 = 食堂支出 + 超市支出 + 工勤成本 + 排污清掏费 + 垃圾清运费 + 水电费 + 杂项费 + 收银系统',
    '食堂毛利率 = (食堂收入 - 食堂支出) / 食堂收入',
    '超市毛利率 = (超市收入 - 超市支出) / 超市收入',
    '利润 = 收入合计 - 支出合计 + 食堂本月库存 + 超市本月库存 - 食堂上月结转库存 - 超市上月结转库存',
    '我方分配利润 = 利润 * 我方分配比例'
  ].join('\n') });

  define('revenueOld', '营收数据明细(老模式)', [
    { ...project(), label: '所属项目' }, month('月份'), money('managementSaving', '管理人员工勤降本（元）'),
    ...Object.entries(oldFees).flatMap(([key, label]) => [
      money(key + 'Due', label + '应收（元）'), money(key + 'Fee', label + '实收（元）')
    ]),
    file('file', '管理费收取测算及收取上缴截图'), file('photos', '水电费收取测算及收取上缴截图'), file('notice', '临建费收取测算及收取上缴截图'),
    ...Object.entries(oldFees).map(([key, label]) => ({ ...money(key + 'Arrears', label + '欠缴（元）'), auto: true })),
    ...fields({ subtotalDue: '小计应收', subtotalFee: '小计实收', subtotalArrears: '小计欠缴', income: '合计' })
      .map(field => ({ ...field, auto: true }))
  ], { ...monthly, noProject: true });

  define('subcontractFees', '分包费用收取明细', [
    branch(), project(), month(), select('subcontractType', '分包类型', ['劳务分包', '专业分包', '物资供应', '设备供应'], true),
    pick('subcontractor', '分包单位', true),
    ...Object.entries(fees).flatMap(([key, label]) => [
      amount(key + 'Planned', label + '应收(策划中位)'), amount(key + 'Due', label + '应收(实际发生)'),
      amount(key + 'Received', label + '已收'), calculated(key + 'Arrears', label + '欠缴(元)')
    ]),
    calculated('plannedAmount', '小计应收(策划中位)(元)'), calculated('payableAmount', '小计应收(实际发生)(元)'),
    calculated('receivedAmount', '小计已收(元)'), calculated('arrears', '小计欠缴(元)'), file()
  ], { ...monthly, noProject: true });

  for (const ci of [true, false]) {
    const name = ci ? 'CI' : '安保';
    define(ci ? 'ciSavings' : 'securityCosts', name + '管理创效', [
      branch(), project(), month(), pick('unitName', name + '单位', true),
      ...fields({ actualAmount: '发生金额', settledAmount: '已结算金额', unsettledAmount: '未结算金额', paidAmount: '实际支付金额' }),
      calculated('targetWithoutTax', '目标成本(不含税)(元)'), amount('compareSaving', '对比目标成本降本'),
      ...(ci ? [amount('transferSaving', '调拨降本')] : []), amount('layoutSaving', '实际布设降本'),
      ...(!ci ? [amount('managerSaving', '物业经理兼任保安队长降本')] : []),
      calculated('actualSaving', '合计(元)'), calculated('savingRate', '降本率'), file()
    ], { ...monthly, noProject: true });
  }

  const upload = (key, label, required = false) => ({ ...file(key, label, required), full: false });
  const contract = (type, name) => {
    const property = type === 'property', prefix = type === 'ci' ? '办公室' : '';
    define(type + 'Contracts', name + '合同管理', [
      project(), text('location', '项目所在省市', true),
      f('startDate', (property ? '项目' : '合同') + '开工日期', 'date', { required: true, initial: '' }),
      f('endDate', (property ? '项目' : '合同') + '竣工日期', 'date', { required: true, initial: '' }),
      f('signedAt', (property ? '物业' : '') + '合同签订日期', 'date', { required: !property, initial: '' }),
      pick('supplierName', '供应商', true),
      ...(property ? [{ ...select('mode', '模式', ['无', '新模式', '老模式'], true), initial: '无' }] : []),
      money('contractAmount', '合同额(' + prefix + '含税)(元)', true), amount('contractWithoutTax', '合同额(' + prefix + '不含税)'),
      ...(property ? [
        f('laborCount', '工勤人员数量', 'number', { min: 0 }), amount('laborCost', '工勤人员成本'), amount('temporaryFee', '临建费'),
        ratio('profitRatio', '分配比例'), amount('estimatedProfit', '预计分配利润'),
        ratio('canteenMargin', '食堂毛利率'), ratio('marketMargin', '超市毛利率'), ratio('seatRate', '中标上座率')
      ] : [money('targetCost', '目标成本(' + prefix + '含税)'), money('targetWithoutTax', '目标成本(' + prefix + '不含税)')]),
      upload('file', '合同上传', true),
      ...(property ? [upload('photos', '测算清单', true), upload('estimate', '修改后测算清单'), upload('notice', '项管会议案')] : [])
    ], { noProject: true, importable: true });
  };
  contract('property', '物业');
  contract('ci', 'CI');
  contract('security', '安保');

  const round = number => Math.round(number * 100) / 100;
  const value = input => Number(input) || 0;
  const sum = (...values) => round(values.reduce((total, item) => total + value(item), 0));
  const percentage = (a, b) => value(b) ? round(100 * a / b) : 0;
  const calculate = (key, row) => {
    if (key === 'revenueNew') {
      row.income = sum(row.canteenIncome, row.marketIncome, row.cashIncome);
      row.expense = sum(...Object.keys(expenses).map(k => row[k]));
      row.canteenMargin = percentage(value(row.canteenIncome) - value(row.canteenExpense), row.canteenIncome);
      row.marketMargin = percentage(value(row.marketIncome) - value(row.marketExpense), row.marketIncome);
      row.profit = sum(row.income, -row.expense, row.canteenStock, row.marketStock, -row.canteenOpening, -row.marketOpening);
      row.distributionAmount = round(row.profit * value(row.companyRatio) / 100);
    } else if (key === 'subcontractFees') {
      const sumFees = suffix => sum(...Object.keys(fees).map(prefix => row[prefix + suffix]));
      Object.keys(fees).forEach(prefix => { row[prefix + 'Arrears'] = sum(row[prefix + 'Due'], -row[prefix + 'Received']); });
      row.plannedAmount = sumFees('Planned');
      row.payableAmount = sumFees('Due');
      row.receivedAmount = sumFees('Received');
      row.arrears = sumFees('Arrears');
    } else if (key === 'ciSavings' || key === 'securityCosts') {
      row.actualSaving = sum(row.compareSaving, row.layoutSaving, key === 'ciSavings' ? row.transferSaving : row.managerSaving);
      row.savingRate = percentage(row.actualSaving, row.targetWithoutTax);
    }
  };

  // Each editor can choose a different branch, supplier and contract without affecting another open tab.
  const connect = ({ schema, form, api, state }) => {
    const key = schema.value.key;
    const cost = key === 'ciSavings' || key === 'securityCosts';
    const contract = ['propertyContracts', 'ciContracts', 'securityContracts'].includes(key);
    if (!cost && !contract && !['subcontractFees', 'revenueNew', 'revenueOld'].includes(key)) return;
    const projects = state.data.projects || [];
    const options = names => C.runtime.opts([...new Set(names.filter(Boolean))]);
    const field = name => schema.value.fields.find(field => field.key === name);
    if (field('branch')) field('branch').options = options(projects.map(p => p.branch));
    const suppliers = (state.data.suppliers || []).map(s => s.name);
    for (const name of ['supplierName', 'subcontractor', 'unitName']) {
      if (field(name)) field(name).options = options(suppliers);
    }
    Vue.watchEffect(() => {
      if ('projectId' in form) calculate(key, form);
    });
    Vue.watch(() => form.projectId, (id, previous) => {
      const selected = projects.find(p => p.id === id);
      if (!selected) return;
      if (field('branch')) form.branch = selected.branch || '';
      if (!contract) return;
      for (const name of ['location', 'startDate', 'endDate', 'mode']) {
        if (selected[name] && (previous != null || !form[name])) form[name] = selected[name];
      }
    });
    if (field('branch')) Vue.watch(() => form.branch, name => {
      if (name && form.projectId && !projects.some(p => p.id === form.projectId && p.branch === name)) form.projectId = '';
    });
    if (!cost) return;
    const source = key === 'ciSavings' ? 'ciContracts' : 'securityContracts';
    const contracts = Vue.ref([]);
    // Options are scoped to this editor. A reload after a project change must update open dropdowns as well.
    const unitOptions = Vue.reactive(options(suppliers));
    field('unitName').options = unitOptions;
    Vue.watch(() => form.projectId, async (id, old, onCleanup) => {
      let current = true;
      onCleanup(() => { current = false; });
      contracts.value = [];
      unitOptions.splice(0, unitOptions.length, ...options(suppliers));
      if (!id || !state.data.allowedModules?.includes(source)) return;
      try {
        const result = await api('/api/records?' + new URLSearchParams({ module: source, projectId: id, size: 10000 }));
        if (current) {
          contracts.value = result.records;
          unitOptions.splice(0, unitOptions.length, ...options([...suppliers, ...result.records.map(c => c.supplierName)]));
        }
      } catch (error) { if (current) ElementPlus.ElMessage.error(error.message); }
    });
    Vue.watchEffect(() => {
      if (form.projectId && state.data.allowedModules?.includes(source)) {
        form.targetWithoutTax = sum(...contracts.value.filter(c => c.supplierName === form.unitName).map(c => c.targetWithoutTax));
      }
    });
  };
  C.finance = { connect };
})();
