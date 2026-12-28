(() => {
  const C = window.WuyeConfig;
  const statusMap = { '审批中': '待审批', '待审核': '待审批', '驳回': '已驳回', '被驳回': '已驳回', '审核不通过': '已驳回', '审批通过': '已审批', '已通过': '已审批', '禁用': '停用' };
  const valueOf = (key, field, value) => {
    if (key === 'workers' && field === 'status') return ({ '在岗': '在场', '离职': '退场' })[value] || value;
    if (field === 'employmentStatus' && value === '在岗') return '在职';
    if (field === 'status') return statusMap[value] || value;
    if (field === 'category' && value === '项目部食堂') return '管理人员食堂';
    return value;
  };
  const query = (schema, filters) => {
    const params = {};
    for (const field of schema.filters || []) {
      let key = field.key;
      const value = filters[key];
      if (value == null || value === '') continue;
      if (field.type === 'dateRange') {
        const bound = s => ['revenueNew', 'revenueOld'].includes(schema.key) ? s.slice(0, 7) : s;
        if (value[0]) params['from_' + key] = bound(value[0]);
        if (value[1]) params['to_' + key] = bound(value[1]);
      } else if (['startTime','endTime'].includes(key)) {
        params[key === 'startTime' ? 'from_createdAt' : 'to_createdAt'] = value;
      } else if (key === 'month') params.month = value;
      else if (schema.key === 'stocktakes' && key === 'category' && value === '食堂') {
        params.in_category = '食堂,工人食堂,管理人员食堂,项目部食堂';
      } else if (schema.key === 'employees' && key === 'category' && value === '收银') {
        params.in_category = '收银,收银员';
      } else {
        if (key === 'employeeId' && field.type === 'text') key = 'employeeName';
        params[(field.type === 'text' ? 'like_' : 'eq_') + key] = valueOf(schema.key, key, value);
      }
    }
    return params;
  };
  const display = (schema, row, key, helpers) => {
    const { projectName, projectBranch, relationName, menuTitles } = helpers;
    const project = helpers.projects.find(p => p.id === row.projectId);
    switch (key) {
      case 'projectId': return row.projectId ? projectName(row.projectId) : row.projectName || '';
      case 'branch': return row.branch || projectBranch(row.projectId);
      case 'hasVoucher': return row.voucherName ? '是' : '否';
      case 'license': return row.license || (row.fileName ? '是' : '否');
      case 'nameSeal': return row.noticeName ? '是' : '否';
      case 'financeSeal': return row.photoName ? '是' : '否';
      case 'personnelType': return [true, '是', 'true', 1].includes(row.personnelType) ? '是' : '否';
      case 'receiptRange': return [row.receiptStart, row.receiptEnd].filter(Boolean).join(' - ');
      case 'permissionName': return '查看';
      case 'permission': return 'view';
      case 'module': return ['permissionLibrary','permissionSettings'].includes(schema.key) ? menuTitles[row.code] || row.code : row.module || row.moduleName;
      case 'supplierId': return row.supplierName || relationName('supplier',row.supplierId);
      case 'category': if (schema.key === 'purchases' && row.category === '管理人员食堂') return '项目部食堂'; break;
      case 'employeeId': return row.employeeName || relationName('employee', row.employeeId);
      case 'previous': return row.previousName || row.previousId;
      case 'next': return row.nextName || row.nextId;
      case 'nodeType': return row.approverType || '审批';
      case 'method': return row.approverRole;
      case 'flowId': return row.flowId || row.flowName;
      case 'duration': return row.approvedAt && row.createdAt ? Math.ceil((Date.parse(row.approvedAt) - Date.parse(row.createdAt)) / 86400000) : '';
      case 'contractAmount': if (schema.key === 'projects') return row.contractAmount == null ? '' : Number(row.contractAmount) / 10000; break;
      case 'amount': if (schema.key === 'stocktakes') return Number(row.actualQuantity || 0) * Number(row.price || 0); break;
      case 'scale': case 'location': case 'contractDuration': case 'entryDate': return row[key] ?? project?.[key];
      case 'canteenIncome': case 'marketIncome': case 'canteenCount': case 'marketCount': case 'canteenAverage': case 'marketAverage':
        if (schema.key === 'cashierRecords' && row[key] == null && key.startsWith(/超市|小卖部/.test(row.businessType) ? 'market' : 'canteen')) {
          return row[key.endsWith('Count') ? 'transactions' : key.endsWith('Average') ? 'averageSpend' : 'income'];
        }
    }
    const field = schema.fields.find(f => f.key === key);
    if (field && row[key] != null && row[key] !== '') return helpers.displayText(row, field);
    return row[key];
  };

  const match = (row, filters, skip = []) => Object.entries(filters).every(([key, expected]) => {
    if (!expected || skip.includes(key)) return true;
    const actual = String(row[key] ?? '');
    if (Array.isArray(expected)) return (!expected[0] || actual >= expected[0]) && (!expected[1] || actual.slice(0, expected[1].length) <= expected[1]);
    if (['projectId','branch','month'].includes(key)) return actual === expected;
    return actual.toLowerCase().includes(String(expected).toLowerCase());
  });
  const report = async (key, filters, load, ctx) => {
    const { projects, projectBranch, relationName, menuTitles } = ctx;
    const summary = C.schemas[key].summary;
    const records = new Map();
    const get = (id, values = {}) => {
      if (!records.has(id)) records.set(id, { id, ...values });
      return records.get(id);
    };
    const add = (r, col, amount) => { r[col] = Math.round(((r[col] || 0) + Number(amount || 0)) * 100) / 100; };
    if (key === 'permissionSettings' || key === 'permissionLibrary') {
      for (const role of await load(key)) {
        for (const code of role.modules || [role.code]) {
          const row = { ...role, code, module: menuTitles[code] || code, permission: 'view', permissionName: '查看' };
          if (match(row, filters)) records.set(role.id + '/' + code, row);
        }
      }
      return [...records.values()];
    }
    if (key === 'suppliers') {
      for (const p of projects.filter(p => !ctx.scope || ctx.scope.includes(p.id))) get(p.id, { projectId: p.id, branch: p.branch, remark: p.remark });
      for (const source of ['propertyContracts','ciContracts','securityContracts','supplierMatches']) {
        if (!ctx.canView(source)) continue;
        for (const row of await load(source)) {
          const r = records.get(row.projectId);
          if (!r) continue;
          const field = source === 'supplierMatches' ? 'materials' : source.replace('Contracts','Supplier');
          const name = row.supplierName || relationName('supplier', row.supplierId);
          if (name) r[field] = [...new Set([...(r[field]?.split('、') || []),name])].join('、');
          r.cloudSupplier = [r.propertySupplier,r.ciSupplier,r.securitySupplier].filter(Boolean).join('、');
        }
      }
      return [...records.values()].filter(row => match(row, filters));
    }
    const scope = ctx.scope;
    const food = ['canteenSummary','supermarketSummary'].includes(key);
    const cost = ['ciSummary','securitySummary'].includes(key);
    const contracts = new Map();
    const contractSource = food ? 'propertyContracts' : cost ? key.replace('Summary', 'Contracts') : '';
    if (contractSource && ctx.canView(contractSource)) {
      for (const contract of await load(contractSource)) {
        if (scope && !scope.includes(contract.projectId)) continue;
        if (!contracts.has(contract.projectId)) contracts.set(contract.projectId, []);
        contracts.get(contract.projectId).push(contract);
      }
    }
    const round = amount => Math.round(amount * 100) / 100;
    // Allocate by calendar days inside the selected months. Undated legacy contracts
    // have no allocation schedule, so they retain their full recorded amounts.
    const allocation = (contract, month) => {
      const from = Date.parse(contract.startDate), to = Date.parse(contract.endDate);
      if (!(from <= to)) return 1;
      const [first, last] = Array.isArray(month) ? month : [month, month];
      const start = first ? Date.parse(first + '-01') : from;
      const end = last ? Date.UTC(Number(last.slice(0, 4)), Number(last.slice(5, 7)), 1) - 86400000 : to;
      return Math.max(0, Math.min(end, to) - Math.max(start, from) + 86400000) / (to - from + 86400000);
    };
    const countedContracts = new Set(), snapshots = new Map();
    for (const source of summary.sources) {
      for (const row of await load(source)) {
        if (scope && !scope.includes(row.projectId)) continue;
        if ((food || cost || key === 'subcontractSummary') && row.approvalStatus && row.status !== '已审批') continue;
        const { projectId, category } = row;
        const branch = projectBranch(projectId);
        const p = projects.find(p => p.id === projectId);
        const month = row.annual ? String(row.year || row.month) : String(row.month || row.date || row.paymentDate || row.purchaseDate || '').slice(0, 7);
        const firstMonth = row.annual ? month + '-01' : month, lastMonth = row.annual ? month + '-12' : month;
        if (row.annual && Array.isArray(filters.month)) {
          const [from, to] = filters.month;
          if ((from && firstMonth < from) || (to && lastMonth > to)) continue;
        }
        if (row.annual && food) continue;
        const linked = (contracts.get(projectId) || []).filter(contract =>
          (!row.unitName || row.unitName === contract.supplierName) &&
          (!month || ((!contract.startDate || lastMonth >= contract.startDate.slice(0,7)) && (!contract.endDate || firstMonth <= contract.endDate.slice(0,7)))));
        const unitName = row.unitName || (linked.length === 1 ? linked[0].supplierName : '');
        const subcontractType = String(row.subcontractType || '').replace(/供应$/, '分包');
        if (!match({ ...row, branch, month: firstMonth, scale: p?.scale, unitName, subcontractType }, filters, ['materialCategory','paymentType'])) continue;
        const base = { projectId, branch, month };
        if (key === 'attendanceStats') {
          const r = get([projectId,row.employeeId,month].join('|'), { ...base, employeeId: row.employeeId, position: row.position, count: 0 });
          const day = 'day' + Number(String(row.date).slice(8,10));
          if (!r[day]) r.count++;
          r[day] = '√';
        } else if (['purchaseSummary','receiptSummary'].includes(key)) {
          if (key === 'receiptSummary' && row.receiptStatus !== '已收货') continue;
          for (const line of row.items?.length ? row.items : [row]) {
            const materialCategory = line === row ? row.materialName : line.category;
            if (filters.materialCategory && materialCategory !== filters.materialCategory) continue;
            if (key === 'receiptSummary') {
              const r = get([projectId,category,materialCategory,line.unit].join('|'), { ...base, category, materialCategory, unit: line.unit });
              add(r,'actualQuantity', line.actualQuantity);
              add(r,'actualAmount', line.actualAmount);
            } else {
              const r = get([projectId,category].join('|'), { ...base, category });
              const index = C.schemas[key].layout.columns.slice(3).findIndex(c => String(line.materialName || materialCategory).includes(c[1].split('（')[0]));
              add(r, 'cost' + (category === '超市' ? 19 : index < 0 ? 18 : index), line.amount ?? line.quantity * line.price);
            }
          }
        } else if (key === 'paymentSummary') {
          if (row.status !== '已审批') continue;
          const payee = row.payee || row.unitName || relationName('supplier',row.supplierId) || relationName('employee',row.employeeId);
          const paymentType = ({utilityPayments:'水电付款',wastePayments:'垃圾清运付款',materialPayments:category === '超市' ? '超市付款' : '工人食堂付款'})[source] || menuTitles[source];
          const portions = source === 'materialPayments' && row.categoryAmounts
            ? [['超市付款',row.categoryAmounts.market],['工人食堂付款',row.categoryAmounts.canteen]] : [[paymentType,row.amount]];
          for (const [type, amount] of portions) {
            if (!amount || (filters.paymentType && filters.paymentType !== type)) continue;
            add(get([projectId,type,payee].join('|'), { ...base,paymentType:type,payee }), 'amount', amount);
          }
        } else if (food) {
          const prefix = key === 'canteenSummary' ? 'canteen' : 'market';
          if (row[prefix + 'Income'] == null && row[prefix + 'Expense'] == null &&
              !String(row.businessType).includes(prefix === 'market' ? '超市' : '食堂')) continue;
          const r = get([projectId,month,unitName].join('|'), { ...base,unitName });
          for (const field of ['income','expense','stock']) add(r,field,row[prefix + field[0].toUpperCase()+field.slice(1)] ?? row[field]);
          add(r,'opening',row[prefix + 'Opening']);
          add(r,'diners',row.residents ?? row.diners);
          r.averageSpend = r.diners ? round(r.income / r.diners) : '';
          r.grossProfit = round(r.income - r.expense);
          r.profit = round(r.grossProfit + r.stock - r.opening);
          // A monthly statement covers both businesses. Do not assign the entire
          // project distribution to each business a second time.
          const ratio = row.companyRatio ?? (linked.length === 1 ? linked[0].profitRatio : null);
          if (ratio != null) r.distributionAmount = round(r.profit * Number(ratio) / 100);
          else if (row.businessType && row.distributionAmount != null) add(r,'distributionAmount',row.distributionAmount);
          for (const contract of linked) {
            const id = r.id + '/' + contract.id;
            if (contract.targetCost == null || countedContracts.has(id)) continue;
            countedContracts.add(id);
            add(r,'targetCost', Number(contract.targetCost) * allocation(contract, month));
          }
        } else if (key === 'subcontractSummary') {
          const r = get(projectId, { ...base,companies:new Set(),contractDuration:p?.contractDuration ? Math.ceil(p.contractDuration / 30) : '' });
          if (row.subcontractor) r.companies.add(row.subcontractor);
          r.count = r.companies.size;
          for (const [field] of C.schemas[key].layout.columns.slice(5)) add(r,field,row[field]);
        } else if (cost) {
          const r = get([projectId,unitName].join('|'), { ...base,unitName,signedAt:row.signedAt });
          add(r,'actualAmount',row.actualAmount);
          if (row.cumulativeSettlement != null || row.cumulativePayment != null) {
            if (!snapshots.has(r.id) || month > snapshots.get(r.id).month) snapshots.set(r.id, { month, row });
          } else {
            add(r,'settledAmount',row.settledAmount);
            add(r,'paidAmount',row.paidAmount);
          }
          if (!linked.length && row.contractAmount != null) r.contractAmount = Number(row.contractAmount);
          for (const contract of linked) {
            if (countedContracts.has(contract.id)) continue;
            countedContracts.add(contract.id);
            const factor = allocation(contract, filters.month);
            if (!r.signedAt || contract.signedAt < r.signedAt) r.signedAt = contract.signedAt;
            if (contract.targetCost != null) add(r,'targetSaving', Number(contract.targetCost) * factor);
            add(r,'contractAmount', Number(contract.contractAmount) * factor);
          }
        }
      }
    }
    for (const r of records.values()) {
      if (key === 'subcontractSummary') delete r.companies;
      if (!cost) continue;
      const latest = snapshots.get(r.id)?.row;
      if (latest) {
        add(r, 'settledAmount', latest.cumulativeSettlement);
        add(r, 'paidAmount', latest.cumulativePayment);
      }
      if (r.contractAmount) r.ratio = (100 * r.actualAmount / r.contractAmount).toFixed(2) + '%';
    }
    return [...records.values()];
  };
  C.ledger = { query, display, report };
})();
