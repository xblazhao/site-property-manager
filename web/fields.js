(() => {
  const C = window.WuyeConfig, { schemas, f, project, define, money } = C;
  const { select, text, area, file } = C.runtime;
  const number = (key, label, extra) => f(key, label, 'number', extra);
  const score = (key, label, extra) => number(key, label, { min: 0, max: 100, ...extra });
  const period = f('period', '考核月份', 'month', { required: true });
  const branch = f('branch', '分公司', 'branch', { transient: true });
  const locked = (key, label) => f(key, label, 'text', { calculated: true });
  const yesNo = (key, label) => select(key, label, ['是', '否']);
  const contact = [text('bank', '供应商开户行'), text('bankName', '供应商户名'), text('accountNo', '供应商账号')];
  const append = (key, ...fields) => {
    const schema = schemas[key];
    for (const field of fields) {
      const index = schema.fields.findIndex(item => item.key === field.key);
      if (index < 0) schema.fields.push(field);
      else schema.fields[index] = field;
    }
  };
  const order = (key, sequence) => {
    const fields = schemas[key].fields;
    const first = sequence.split(' ').map(k => fields.find(f => f.key === k)).filter(Boolean);
    schemas[key].fields = [...first, ...fields.filter(f => !first.includes(f))];
  };
  define('redBlackEntries', '红黑榜列表', [
    branch, project(), locked('unitName', '物业单位'), period,
    score('managerQuality', '管理人员品质提升得分'), score('managerSurvey', '管理人员问卷调研得分', { initial: 100 }),
    score('workerQuality', '工人品质提升得分'), score('workerSurvey', '工人问卷调研得分', { initial: 100 }),
    score('totalScore', '总分'), f('personnelType', '是否只有工人/管理人员', 'checkbox'),
    locked('manager', '项目经理'), locked('secretary', '项目书记'), locked('logistics', '项目后勤管理员'), locked('propertyManager', '物业经理'),
    number('rank','排名',{min:1}), score('adjustedScore','公司修正得分'), text('inspector', '检查人', true), file('file', '检查得分扫描件'), file('notice', '检查整改通知单'), file('photos', '亮点/问题照片')
  ], { noProject: true });
  define('satisfactionSurveys', '满意度调查', [
    text('name', '姓名', true), project(), number('month', '月份', { required: true }), score('score', '满意度得分', { required: true })
  ], { noProject: true });
  define('staffAssessments', '工勤人员考核', [
    period, f('items', '工勤人员考核明细', 'staffLines', { full: true })
  ], { workflow: true });
  append('projects', text('location', '项目位置'), number('workerAverage', '工人平均人数', { min: 0 }),
    f('startDate', '项目开工日期', 'date'), f('endDate', '项目竣工日期', 'date'),
    select('mode', '物业模式', ['无', '新模式', '老模式']), text('remark', '备注'));
  order('projects', 'parentId name contractName location cloudLaborCode scale buildingArea workerAverage contractDuration contractAmount entryDate mode startDate endDate longitude latitude remark');
  for (const field of schemas.projects.fields) {
    if ('name parentId contractName cloudLaborCode scale buildingArea workerAverage contractDuration contractAmount entryDate mode startDate endDate'.split(' ').includes(field.key)) {
      field.required = true;
      field.placeholder = '请输入';
    }
    if (['projectCode','manager','radius','status'].includes(field.key)) field.advanced = true;
    if (field.key === 'remark') field.full = true;
    if (field.key === 'mode') field.initial = '无';
    if (['startDate','endDate'].includes(field.key)) field.initial = '';
    field.label = ({ buildingArea:'建筑面积', contractDuration:'合同工期', contractAmount:'项目合同金额', longitude:'项目坐标(经度)', latitude:'项目坐标(纬度)' })[field.key] || field.label;
    field.unit = ({ buildingArea:'㎡', contractDuration:'天', contractAmount:'万元' })[field.key];
  }
  append('cloudSuppliers', select('serviceType', '一级分类', ['专业服务类', '分包单位', '租赁服务类', '其他供应商']),
    text('subcategory', '二级分类'), text('cloudCode', '云筑网编码'), number('capital', '注册资金'), text('legalPerson', '法定代表人'),
    text('phone', '法人联系电话'), f('registeredAt', '入库时间', 'date'), text('contact', '联系人'), text('email', '联系人邮箱'),
    text('recommender', '推荐人'), text('handler', '入库经办人'), text('region', '主要经营区域'), f('registeredDate', '注册时间', 'date'),
    text('location', '公司所在地'), area('achievements', '经营业绩'), yesNo('restricted', '是否限制投标'));
  order('cloudSuppliers', 'serviceType subcategory name capital legalPerson phone registeredAt contact email recommender handler region registeredDate location achievements');
  append('materialSuppliers', text('region', '地区'), ...contact, file('file', '营业执照'), file('photos', '身份证'), text('code', '供应商编码'));
  order('materialSuppliers', 'name region bankName bank accountNo contact phone remark address file photos');
  append('supplierMatches', select('serviceType', '类别', C.runtime.categories, true), text('remark', '供应物资说明'));
  append('plans', yesNo('livingArea', '是否有生活区'), yesNo('hasProperty', '是否有物业单位'), money('subcontractAmount', '分包费用收取'), money('ciSaving', 'CI降本'), money('securitySaving', '安保降本'));
  for (const key of ['employees', 'workers']) {
    append(key, text('idCard', '身份证'), select('gender', '性别', ['男', '女']), number('age', '年龄'), text('hometown', '籍贯'),
      text('nation', '民族'), f('birth', '出生年月', 'month'), text('education', '学历'), yesNo('socialInsurance', '是否在本物业公司缴纳社保'),
      number('experience', '本岗位工作年限（年）'), text('bank', '开户行'), text('bankName', '户名'), text('accountNo', '银行卡号'),
      file('file', '劳动合同上传'), file('notice', '体检报告上传'), file('photos', '身份证正面上传'), file('estimate', '身份证反面上传'));
    order(key, 'projectId category trade name idCard entryDate gender age hometown phone nation birth education socialInsurance experience bank bankName accountNo file notice photos estimate employmentStatus status');
  }
  append('attendanceCorrections', text('position', '岗位'), text('address', '位置'));
  append('accounts', text('creator', '制单盾保管人'), text('reviewer', '审核盾保管人'), file('photos', '财务章'), file('notice', '人名章'));
  order('accounts', 'projectId accountName bank legalPerson creator reviewer accountNo supervisor openedAt photos notice');
  append('purchases', locked('orderNo', '收货编号'));
  order('purchases', 'orderNo supplierId supplierContact supplierPhone category purchaseDate projectId address receiver receiverPhone remark items photos file');
  for (const field of schemas.purchases.fields) {
    if (field.key === 'projectId') field.label = '项目';
    if (field.key === 'orderNo') field.placeholder = '自动生成';
    if (field.key === 'purchaseDate') field.initial = '';
    if (field.key === 'category') {
      field.options = [{value:'管理人员食堂',label:'项目部食堂'}, ...C.runtime.opts(['工人食堂','超市'])];
      field.initial = '管理人员食堂';
    }
  }
  append('materialPayments', ...contact, money('canteenIncome', '本月食堂收入'), money('marketIncome', '本月超市收入'), money('canteenStock', '食堂库存'), money('marketStock', '超市库存'));
  append('salaryPayments', text('unitName', '物业单位'), money('paymentCap', '付款上限'), f('employeeId', '工勤人员', 'employee'), f('items', '工资明细', 'salaryLines', { full: true }));
  for (const key of ['utilityPayments', 'wastePayments', 'cashierPayments']) append(key, ...contact);
  schemas.materialPayments.sectionTitle = '付款';
  append('materialPayments', { ...locked('billNo','付款单编号'),placeholder:'自动生成' },
    f('receiptStart','收货时间区间','dateSpan',{required:true}), f('receiptEnd','收货结束日期','date',{auto:true}),
    { ...project(),label:'项目' }, f('supplierId','供应商','supplier',{required:true}),
    f('receiptBreakdown','收货分类','breakdown',{transient:true,full:true}),
    number('receiptTotal','收货总价',{calculated:true,money:true}),number('paymentCap','付款上限',{calculated:true,money:true}),
    f('purchaseIds','结算收货单','purchaseMulti',{required:true,section:'物资付款清单',full:true}));
  order('materialPayments','billNo receiptStart projectId supplierId receiptBreakdown receiptTotal amount canteenIncome marketIncome canteenStock marketStock paymentCap bank bankName accountNo remark file accountId month paymentDate reason purchaseIds');
  append('salaryPayments', { ...locked('billNo','付款单编号'), placeholder:'自动生成' },branch,
    { ...project(),label:'项目' },f('items','工资明细','salaryLines',{full:true, section:'人员信息'}));
  order('salaryPayments','billNo branch projectId unitName month paymentCap amount remark file accountId employeeId paymentDate reason items');
  for (const key of ['materialPayments','salaryPayments']) {
    for (const field of schemas[key].fields) {
      if (field.type === 'number' && key === 'materialPayments') field.placeholder = '请输入' + field.label;
      if (['paymentDate','reason','accountId','employeeId'].includes(field.key)) field.section = '付款信息';
      if (field.key === 'file') field.label = '附件';
      if (field.key === 'month' && key === 'materialPayments') field.section = '付款信息';
      if (field.key === 'month' && key === 'salaryPayments') field.label = '年月';
    }
  }
  append('profitDistributions', text('unitName', '物业单位'), ...['食堂收入','超市收入','现金收入','食堂支出','超市支出','人工成本','水电费','垃圾清运费','杂项费','食堂库存','超市库存','扣费','结息'].map((label, i) =>
    money('canteenIncome marketIncome cashIncome canteenExpense marketExpense laborCost utilityCost wasteCost miscCost canteenStock marketStock deduction interest'.split(' ')[i], label)));
  schemas.plans.fields.filter(f => f.type === 'file').forEach(f => f.required = false);
  schemas.responsibilities.workflow = true;
  schemas.responsibilities.fields = [project(),file('photos','甲方授权代表(分公司电子印章)'),file('notice','乙方授权代表(项目印章)'), f('signedAt', '签订日期', 'date', {required:true}), file('file','附件')];
  schemas.library.fields = [select('category','分类',['制度文件','会议资料','汇报报告','工作列项','培训资料'],true),
    text('title','资料名称',true),file('file','附件路径'),f('allowedRoles','可访问角色','roleList'),area('remark','备注说明'),project(false)];
  schemas.cashierRecords.fields = [branch, project(),f('date','日期','date',{required:true}),money('stock','库存'),
    money('canteenIncome','食堂收银额'),number('canteenCount','食堂消费人次',{min:0}), money('marketIncome','小卖部收银额'),number('marketCount','小卖部消费人次',{min:0})];
  const detailTable = label => f('details',label,'detailTable',{full:true,section:label});
  schemas.assessmentTemplates.fields = [select('category','工勤人员类型',['物业经理','厨师','帮厨','保洁','收银员'],true),text('name','模板版本',true), select('status','状态',['正常','已删除']),detailTable('考核项')];
  const parentBranch = { ...branch, label:'所属上级' };
  const projectField = { ...project(), label:'项目名称' };
  schemas.pointsAssessments.fields = [parentBranch,projectField,period,locked('category','考核类别'),detailTable('考核内容')];
  schemas.propertyAssessments.fields = [parentBranch,projectField,{...period,initial:''}, text('unitName','物业单位'), detailTable('考核内容')];
  for (const [key, unit] of [['ciAssessments','CI'],['securityAssessments','安保']]) {
    const ci = key === 'ciAssessments';
    schemas[key].fields = [projectField,text('unitName',unit+'单位名称',true),
      ...(ci ? [] : [text('subcontractType','分包类别')]), ci ? f('period','考核季度','quarter',{required:true}) : period,
      f('scoreDate','考核时间','date',{ required:true }),f('assessed',ci ? '本季度是否有考核' : '本月是否有考核','checkbox'), detailTable('考核内容')];
  }
  schemas.bonusRequests.fields = [branch,project(),f('period','年月','month',{required:true}),text('reason','用途',true),money('amount','总金额',true),text('remark','备注'),file(),detailTable('人员信息')];
  append('miscPayments', detailTable('付款明细'));
  append('ciStrategies', text('subcategory', '子类别'), text('material', '主要材质'), text('spec', '尺寸'), text('unit', '单位'), number('sort', '序号'),
    ...['beijing','otherRegion','demonstration','large','small'].map((key,i) => number(key, ['北京区域','京外区域','创优创示范','大型特大型','中小型'][i])));
  append('securityTargets', text('phase', '阶段名称'), text('position', '岗位类型'), number('sort', '顺序号'), area('standard', '岗位标准'), area('duties', '岗位职责'), area('forbidden', '禁止事项清单'));
  append('materialPrices', text('spec', '规格'), text('convertedUnit', '换算单位'), number('ratio', '换算比例'), number('limit', '单价上浮限制比例(%)'));
  order('materialPrices', 'category materialName spec unit convertedUnit ratio price limit');
  order('organizations', 'type parentId name projectCode');
  schemas.workflowNodes.editOnly = false;
  schemas.workflowNodes.fields = [
    f('flowId', '流程图', 'flow', { required:true }), text('condition','执行条件'),
    f('previousId','前一个节点','node'), f('nextId','下一个节点','node'),
    text('nodeName','节点名称',true), number('timeLimitHours','审批时限(小时)',{ initial:24, min:1 }),
    f('roleId','角色','role')
  ];
  order('positions', 'organizationType organizationId roleId userId');
  order('dictionaries', 'type name code sort');
})();
