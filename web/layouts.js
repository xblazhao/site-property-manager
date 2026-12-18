// 台账列宽、分组表头和检索控件。字段名与本地 API 对应。
(() => {
  const { schemas } = window.WuyeConfig;
  define('redBlackEntries', '红黑榜列表', {
    filters: [["branch","分公司","select"], ["projectName","项目","text","请选择项目"], ["period","考核月份","month"]],
    columns: [
      ["branch","分公司",51], ["projectId","项目",37], ["period","考核月份",65], ["rank","排名",37], ["managerQuality","管理人员品质提升得分",149], ["workerQuality","工人品质提升得分",121], ["managerSurvey","管理人员问卷调研得分",149], ["workerSurvey","工人问卷调研得分",121], ["personnelType","是否仅有工人/管理人员",153], ["inspector","检查人",51], ["totalScore","总分",37], ["adjustedScore","公司修正得分",93]
    ],
    actions: ["新增","删除","导出Excel","导入Excel"], actionWidth: 60, formTitle: "红黑榜"
  });
  define('satisfactionSurveys', '满意度调查', {
    filters: [["projectName","项目","text","请选择项目"], ["month","月份","number","请输入月份"]],
    columns: [
      ["name","姓名",187], ["projectId","项目",187], ["month","月份",187], ["score","满意度得分",400]
    ],
    actions: ["新增","删除","导出Excel","导入Excel"], actionWidth: 60, formTitle: "问卷列表"
  });
  define('projects', '项目管理', {
    filters: [["parentId","所属上级","combo"], ["id","项目","combo"], ["cloudLaborCode","云筑劳务项目编号","text","请输入云筑劳务项目编号"], ["mode","物业模式","select",["请选择","无","新模式","老模式"]], ["scale","项目规模","select",["请选择","小型","中型","大型","特大型"]], ["entryDate","进场日期","dateRange"]],
    columns: [
      ["id","项目ID",80], ["cloudLaborCode","云筑劳务项目编号",130], ["parentId","所属上级",100], ["contractName","项目合同名称",200], ["name","项目简称",737], ["scale","项目规模",65], ["buildingArea","建筑面积（㎡）",107], ["workerAverage","工人平均人数",93], ["contractDuration","合同工期（天）",107], ["contractAmount","合同金额（万元）",121], ["entryDate","进场日期",81], ["mode","物业模式",65], ["startDate","项目开工日期",93], ["endDate","项目竣工日期",93]
    ],
    actions: ["新增","删除","导出Excel","导入Excel"], actionWidth: 78, formTitle: "项目"
  });
  define('suppliers', '后勤供应商信息库', {
    filters: [["branch","分公司","combo"], ["projectId","项目","combo",320], ["cloudSupplier","云筑网供应商","combo"], ["materials","运营物资供应商","combo"]],
    columns: [
      ["branch","分公司",150], ["projectId","项目",250], ["propertySupplier","物业供应商",250], ["ciSupplier","CI供应商",250], ["securitySupplier","安保供应商",250], ["materials","运营物资供应商",600], ["remark","项目备注",400]
    ],
    actions: ["导出Excel"], actionWidth: 0
  });
  define('cloudSuppliers', '云筑网供应商资源库', {
    filters: [["serviceType","一级分类","select",["不限","专业服务类","分包单位","租赁服务类","其他供应商"]], ["subcategory","二级分类","select"], ["name","供应商名称","text","请输入供应商名称"]],
    columns: [
      ["serviceType","一级分类",150], ["subcategory","二级分类",150], ["name","公司名称",200], ["capital","注册资金",104], ["registeredAt","入库时间",100], ["legalPerson","法定代表人",79], ["phone","法人联系电话",95], ["recommender","推荐人",51], ["handler","入库经办人",130], ["region","主要经营区域",200], ["location","公司所在地",233], ["achievements","经营业绩",300], ["restricted","是否限制投标",93]
    ],
    actions: ["新增","删除","导出Excel","导入Excel","同步云筑网供应商"], actionWidth: 78, formTitle: "云筑网供应商"
  });
  define('materialSuppliers', '运营物资供应资源库', {
    filters: [["name","供应商名称","text","请输入供应商名称"], ["contact","联系人","text","请输入联系人"]],
    columns: [
      ["region","地区",150], ["name","供应商名称",200], ["bank","供应商开户行",368], ["bankName","供应商户名",373], ["accountNo","供应商账号",227], ["contact","联系人",51], ["phone","电话",123], ["address","供应商地址",150], ["remark","备注",150], ["license","是否有营业执照",107]
    ],
    actions: ["新增","删除","导出Excel","导入Excel","生成账号"], actionWidth: 78, formTitle: "运营物资供应商"
  });
  define('supplierMatches', '项目供应商适配表', {
    filters: [["branch","分公司","combo"], ["projectId","项目","combo",320], ["serviceType","类别","select",["不限","管理人员食堂","工人食堂","超市"]], ["supplierId","供应商","combo"], ["remark","供应物资说明","text","请输入供应物资说明"]],
    columns: [
      ["branch","分公司",150], ["projectId","项目",92], ["serviceType","类别",92], ["supplierId","供应商",127], ["remark","供应物资说明",232], ["license","是否有营业执照",267]
    ],
    actions: ["新增","删除","导出Excel","导入Excel"], actionWidth: 60, formTitle: "项目运营物资供应商关系"
  });
  define('tenders', '物业运营招标测算', {
    filters: [["branch","分公司","combo"], ["projectId","项目","combo",320], ["status","状态","combo"]],
    columns: [
      ["branch","分公司",150], ["projectId","项目",200], ["income","经营收入",65], ["laborCost","工勤成本",65], ["otherCost","其他成本",65], ["estimatedSaving","纯利润",51], ["coefficient","系数",37], ["profit","总包方利润",79], ["createdAt","开始时间",65], ["approvedAt","结束时间",65], ["duration","耗时",37], ["status","状态",68]
    ],
    actions: ["新增","删除","导出Excel","导入Excel","流程变更"], actionWidth: 78, formTitle: "物业运营招标测算"
  });
  define('plans', '专项方案策划', {
    filters: [["billNo","编号","text"], ["status","状态","combo"], ["projectId","项目","combo",320], ["startTime","开始时间","date"], ["endTime","结束时间","date"]],
    columns: [
      ["billNo","编号",180], ["projectId","项目名称",200], ["livingArea","是否有生活区",100], ["hasProperty","是否有物业单位",107], ["targetProfit","物业运营创效",93], ["subcontractAmount","分包费用收取",93], ["ciSaving","CI降本",51], ["securitySaving","安保降本",65], ["valueCreation","全周期降本创效",107], ["createdAt","开始时间",138], ["approvedAt","结束时间",65], ["duration","耗时（天）",79], ["status","状态",55]
    ],
    actions: ["新增","删除","导出Excel","导入Excel","流程变更","审核通过"], actionWidth: 78, formTitle: "专项方案策划"
  });
  define('employees', '工勤人员信息', {
    filters: [["projectId","所属项目","combo",320], ["category","人员类别","select",["不限","保安","厨师","物业经理","保洁","收银","帮厨"]], ["name","姓名","text","请输入姓名"], ["phone","手机号","tel","请输入手机号"], ["socialInsurance","是否在本物业公司缴纳社保","select"], ["employmentStatus","人员状态","select",["不限","在岗","离职"]]],
    columns: [
      ["projectId","所属项目",150], ["category","人员类别",80], ["name","姓名",80], ["entryDate","入职时间",81], ["idCard","身份证",151], ["gender","性别",37], ["age","年龄",37], ["hometown","籍贯",93], ["phone","手机号",102], ["nation","民族",37], ["birth","出生年月",65], ["education","学历",37], ["socialInsurance","是否在本物业公司缴纳社保",177], ["experience","本岗位工作年限（年）",149], ["employmentStatus","人员状态",65]
    ],
    actions: ["新增","删除","导出Excel","导入Excel","同步工人信息"], actionWidth: 78, formTitle: "工勤人员信息"
  });
  define('workers', '工人信息', {
    filters: [["projectId","所属项目","combo",320], ["name","姓名","text","请输入姓名"], ["phone","手机号","tel","请输入手机号"], ["socialInsurance","是否在本物业公司缴纳社保","select"], ["status","人员状态","select",["不限","在岗","离职"]]],
    columns: [
      ["projectId","所属项目",150], ["trade","工种",80], ["name","姓名",80], ["entryDate","入职时间",81], ["idCard","身份证",149], ["gender","性别",37], ["age","年龄",37], ["hometown","籍贯",93], ["phone","手机号",95], ["nation","民族",37], ["birth","出生年月",65], ["education","学历",37], ["status","人员状态",65]
    ],
    actions: ["新增","删除","导出Excel","导入Excel","同步工人信息"], actionWidth: 78, formTitle: "工人信息"
  });
  define('attendance', '工勤人员考勤', {
    filters: [["projectId","项目","combo",320], ["employeeId","姓名","text","请输入姓名"], ["position","岗位","text","请输入岗位"], ["date","考勤时间","dateRange"]],
    columns: [
      ["projectId","项目",178], ["employeeId","姓名",178], ["position","岗位",178], ["address","位置",178], ["date","考勤时间",312]
    ],
    actions: ["删除","导出Excel"], actionWidth: 0
  });
  define('attendanceCorrections', '考勤补卡管理', {
    filters: [["projectName","项目","text","请输入项目"], ["employeeId","姓名","text","请输入姓名"], ["position","岗位","text","请输入岗位"], ["date","考勤时间","dateRange"]],
    columns: [
      ["projectId","项目",113], ["employeeId","姓名",113], ["position","岗位",113], ["address","位置",113], ["date","考勤时间",199], ["createdAt","申请时间",199], ["status","状态",113]
    ],
    actions: ["新增","删除","导出Excel","导入Excel","流程变更"], actionWidth: 60, formTitle: "考勤补卡表"
  });
  define('leaves', '请假管理', {
    filters: [["projectId","项目","combo",320], ["status","状态","combo"]],
    columns: [
      ["projectId","项目",79], ["employeeId","申请人",109], ["leaveType","请假类型",139], ["startTime","开始时间",139], ["endTime","结束时间",139], ["days","请假天数",139], ["reason","请假原因",139], ["status","状态",79]
    ],
    actions: ["新增","删除","导出Excel","导入Excel"], actionWidth: 60, formTitle: "请假申请"
  });
  define('projectLocations', '项目打卡坐标', {
    filters: [["projectId","项目","combo",320], ["name","打卡位置","text","请输入位置"]],
    columns: [
      ["projectId","项目",202], ["name","打卡位置",355], ["longitude","经度",202], ["latitude","纬度",202]
    ],
    actions: ["新增","删除","导出Excel","导入Excel"], actionWidth: 60, formTitle: "项目打卡坐标表"
  });
  define('attendanceStats', '考勤统计', {
    filters: [["projectId","项目","combo",320], ["date","考勤周期","dateRange"]],
    columns: [
      ["projectId","项目",40], ["employeeId","姓名",40], ["position","岗位",40], ["count","出勤天数",71], ["day1","01",27], ["day2","02",27], ["day3","03",27], ["day4","04",27], ["day5","05",27], ["day6","06",27], ["day7","07",27], ["day8","08",27], ["day9","09",27], ["day10","10",27], ["day11","11",26], ["day12","12",27], ["day13","13",27], ["day14","14",27], ["day15","15",27], ["day16","16",27], ["day17","17",27], ["day18","18",27], ["day19","19",27], ["day20","20",27], ["day21","21",27], ["day22","22",27], ["day23","23",27], ["day24","24",27], ["day25","25",27], ["day26","26",27], ["day27","27",27], ["day28","28",27], ["day29","29",27], ["day30","30",27], ["day31","31",27]
    ],
    actions: ["导出Excel"], actionWidth: 0
  });
  define('pointsAssessments', '管理人员考核', {
    filters: [["branch","分公司","combo"], ["projectId","项目","combo",320], ["category","考核类别","text","请输入考核类别"], ["status","考核状态","text","请输入考核状态"], ["period","考核月份","month"]],
    columns: [
      ["projectId","项目名称",160], ["period","考核月份",160], ["branch","所属组织",160], ["category","考核类别",160], ["createdAt","填报时间",160], ["status","考核状态",160]
    ],
    actions: ["新增经济指标考核","新增事务指标考核","删除"], actionWidth: 60
  });
  define('staffAssessments', '工勤人员考核', {
    filters: [["projectId","项目名称","select"], ["period","考核月份","monthRange"], ["status","审批状态","select",["请选择","草稿","审批中","驳回","审批通过","终止"]]],
    columns: [
      ["projectId","项目",153], ["period","考核月份",270], ["createdAt","填报时间",270], ["status","审批状态",270]
    ],
    actions: ["新增","删除","导出Excel","导入Excel","流程变更"], actionWidth: 60, formTitle: "工勤人员考核"
  });
  define('purchaseSummary', '物资采购汇总表', {
    filters: [["branch","分公司","combo"], ["projectId","项目","combo",320], ["purchaseDate","采购时间","dateRange"], ["category","物资采购类别","combo"]],
    columns: [
      ["projectId","项目",200], ["branch","分公司",150], ["category","类别",100], ["cost0","米（元）",150], ["cost1","面（元）",150], ["cost2","油（元）",150], ["cost3","主食（元）",150], ["cost4","肉（元）",150], ["cost5","水产（元）",150], ["cost6","禽（元）",150], ["cost7","蛋（元）",150], ["cost8","豆制品（元）",150], ["cost9","蔬菜（元）",150], ["cost10","水果（元）",150], ["cost11","调料（元）",150], ["cost12","干货（元）",150], ["cost13","冻货（元）",150], ["cost14","饮品（元）",150], ["cost15","清洁用品（元）",150], ["cost16","餐具厨具（元）",150], ["cost17","一次性餐具（元）",150], ["cost18","其他（元）",150], ["cost19","超市（元）",150]
    ],
    actions: ["新增","删除","导出Excel","导入Excel"], actionWidth: 0
  });
  define('receiptSummary', '收货统计汇总', {
    filters: [["branch","分公司","combo"], ["projectId","项目","combo",320], ["purchaseDate","收货时间","dateRange"], ["materialCategory","物资分类","combo"]],
    columns: [
      ["branch","分公司",150], ["projectId","项目",200], ["category","类别",100], ["materialCategory","物资分类",200], ["actualQuantity","累计收货量",200], ["unit","计量单位",80], ["actualAmount","累计收货金额（元）",250]
    ],
    actions: ["新增","删除","导出Excel","导入Excel"], actionWidth: 0
  });
  define('paymentSummary', '付款统计汇总', {
    filters: [["branch","分公司","combo"], ["projectId","项目","combo",320], ["paymentDate","支付时间","dateRange"], ["paymentType","付款类型","select",["请选择","工资付款","水电付款","垃圾清运付款","工人食堂付款","超市付款"]]],
    columns: [
      ["branch","分公司",150], ["projectId","项目",200], ["paymentType","付款类型",200], ["payee","付款单位",247], ["amount","付款总额（元）",250]
    ],
    actions: ["新增","删除","导出Excel","导入Excel"], actionWidth: 0
  });
  define('accounts', '共管账户基本信息', {
    filters: [["branch","分公司","combo"], ["projectId","项目","combo",320], ["accountName","账户名称","text","请输入账户名称"], ["bank","开户银行","text","请输入开户银行"], ["legalPerson","法定代表人","text","请输入法定代表人"]],
    columns: [
      ["branch","分公司",180], ["projectId","所属项目",200], ["accountName","账户名称",205], ["bank","开户银行",261], ["legalPerson","法定代表人",79], ["creator","制单盾保管人",93], ["reviewer","审核盾保管人",93], ["accountNo","基本存款账户",165], ["supervisor","共管账户责任人",107], ["openedAt","共管账户开户时间",121], ["financeSeal","是否有财务章",93], ["nameSeal","是否有人名章",93]
    ],
    actions: ["新增","删除","导出Excel","导入Excel"], actionWidth: 78, formTitle: "共管账户"
  });
  define('purchases', '采购收货', {
    filters: [["projectId","项目","combo",320], ["category","食堂/超市","select",["不限","工人食堂","超市","项目部食堂"]], ["orderNo","收货单编号","text","请输入收货单编号"], ["receiptStatus","收货状态","combo"], ["supplierId","供应商","combo"]],
    columns: [
      ["orderNo","收货单编号",200], ["projectId","项目",200], ["category","食堂/超市",79], ["supplierId","供应商",93], ["receiver","收货人",51], ["amount","收货金额",83], ["purchaseDate","收货日期",81], ["status","收货申请状态",93], ["createdAt","创建时间",139]
    ],
    actions: ["结算","新增","删除","导出Excel","流程变更"], actionWidth: 78, formTitle: "采购收货"
  });
  define('stocktakes', '物资盘点', {
    filters: [["branch","分公司","combo"], ["projectId","项目","combo",320], ["category","类别","select",["全部","食堂","超市"]], ["month","盘点时间","month","请选择盘点时间"]],
    columns: [
      ["branch","分公司",141], ["projectId","项目名称",180], ["month","盘点月份",180], ["category","类别",102], ["amount","盘点金额",180], ["updatedAt","更新时间",180]
    ],
    actions: ["新增","删除","导出Excel","导入Excel"], actionWidth: 60, formTitle: "食堂超市物资盘点"
  });
  define('materialPayments', '物资付款', {
    filters: [["billNo","付款单编号","text","请输入付款单编号"], ["branch","分公司","combo"], ["projectId","项目","combo",320], ["supplierId","供应商","combo"], ["status","付款状态","select",["不限","草稿","待审核","已通过","审核不通过"]], ["receiptStart","收货开始时间","dateRange"], ["receiptEnd","收货结束时间","dateRange"]],
    columns: [
      ["billNo","付款单编号",180], ["branch","分公司",150], ["projectId","项目",200], ["supplierId","供应商",177], ["receiptRange","收货时间区间",168], ["receiptTotal","收货总价",83], ["amount","付款金额",83], ["paymentCap","付款上限",75], ["bankName","供应商户名",177], ["status","付款申请状态",93], ["createdAt","创建时间",139], ["hasVoucher","是否有支付凭证",107]
    ],
    actions: ["新增","删除","导出Excel","导入Excel","流程变更"], actionWidth: 194, formTitle: "付款申请"
  });
  define('salaryPayments', '工资付款', {
    filters: [["billNo","付款单编号","text","请输入付款单编号"], ["branch","分公司","combo"], ["projectId","项目","combo",320], ["unitName","供应商","combo"], ["status","付款状态","select",["不限","草稿","待审核","已通过","被驳回"]]],
    columns: [
      ["billNo","付款单编号",180], ["branch","分公司",150], ["projectId","项目",200], ["unitName","物业单位",65], ["month","月份",60], ["amount","付款金额",82], ["paymentCap","付款上限",75], ["status","付款申请状态",93], ["updatedAt","更新时间",139], ["hasVoucher","是否有支付凭证",107]
    ],
    actions: ["新增","删除","导出Excel","导入Excel","流程变更"], actionWidth: 194, formTitle: "工资付款"
  });
  define('utilityPayments', '水电费付款', {
    filters: [["billNo","付款单编号","text","请输入付款单编号"], ["branch","分公司","combo"], ["projectId","项目","combo",320], ["payee","供应商","combo"], ["month","年月","monthRange"]],
    columns: [
      ["billNo","付款单号",180], ["branch","分公司",143], ["projectId","项目",121], ["payee","供应商",233], ["month","支付月份",65], ["amount","付款金额",75], ["createdName","填报人",51], ["status","状态",68], ["updatedAt","更新时间",139]
    ],
    actions: ["新增","删除","导出Excel","导入Excel","流程变更"], actionWidth: 78, formTitle: "水电费付款表"
  });
  define('wastePayments', '垃圾清运费付款', {
    filters: [["billNo","付款单编号","text","请输入付款单编号"], ["branch","分公司","combo"], ["projectId","项目","combo",320], ["payee","供应商","combo"], ["month","年月","monthRange"]],
    columns: [
      ["billNo","付款单号",180], ["branch","分公司",74], ["projectId","项目",121], ["payee","供应商",177], ["month","支付月份",65], ["amount","付款金额",68], ["createdName","填报人",51], ["status","状态",68], ["updatedAt","更新时间",139]
    ],
    actions: ["新增","删除","导出Excel","导入Excel","流程变更"], actionWidth: 78, formTitle: "垃圾清运付款表"
  });
  define('miscPayments', '杂项费付款', {
    filters: [["billNo","付款单编号","text","请输入付款单编号"], ["branch","分公司","combo"], ["projectId","项目","combo",320], ["month","支付月份","monthRange"], ["status","状态","combo"]],
    columns: [
      ["billNo","付款单号",180], ["branch","分公司",77], ["projectId","项目",56], ["month","支付月份",98], ["amount","付款金额",98], ["remark","备注",300], ["status","状态",56], ["updatedAt","更新时间",98]
    ],
    actions: ["新增","删除","导出Excel","流程变更"], actionWidth: 60, formTitle: "杂项费付款"
  });
  define('bonusRequests', '奖金提单申请', {
    filters: [["billNo","申请单编号","text","请输入申请单编号"], ["branch","分公司","combo"], ["projectId","项目","combo",320], ["period","年月","month","请选择年月"], ["reason","用途","text","请输入用途"], ["status","申请状态","select",["不限","草稿","待审核","已通过","被驳回"]]],
    columns: [
      ["billNo","申请单编号",180], ["branch","分公司",150], ["projectId","项目",200], ["period","年月",120], ["reason","用途",200], ["amount","总金额",120], ["status","申请状态",120], ["updatedAt","更新时间",160]
    ],
    actions: ["新增","删除","导出Excel","导入Excel","流程变更"], actionWidth: 60, formTitle: "奖金提单申请"
  });
  define('cashierPayments', '收银系统付款', {
    filters: [["billNo","付款单编号","text","请输入付款单编号"], ["branch","分公司","combo"], ["projectId","项目","combo",320], ["payee","供应商","combo"], ["month","年月","monthRange"]],
    columns: [
      ["billNo","付款单号",180], ["branch","分公司",95], ["projectId","项目",69], ["payee","供应商",95], ["month","支付月份",120], ["amount","付款金额",120], ["createdName","填报人",95], ["status","状态",69], ["updatedAt","更新时间",121]
    ],
    actions: ["新增","删除","导出Excel","导入Excel","流程变更"], actionWidth: 60, formTitle: "收银系统"
  });
  define('revenueNew', '营收数据明细(新模式)', {
    filters: [["branch","分公司","combo"], ["projectId","项目","combo",320], ["month","日期","dateRange"]],
    columns: [
      ["branch","分公司",150], ["projectId","项目",120], ["month","填报月份",120], ["status","审批状态",100], ["residents","住宿人数",100], ["canteenIncome","食堂",37,"收入(元)"], ["marketIncome","超市",37,"收入(元)"], ["cashIncome","现金",37,"收入(元)"], ["income","小计",37,"收入(元)"], ["canteenExpense","食堂",37,"支出(元)"], ["marketExpense","超市",37,"支出(元)"], ["laborCost","工勤成本",65,"支出(元)"], ["utilityCost","水电费",51,"支出(元)"], ["wasteCost","垃圾清运费",79,"支出(元)"], ["drainageCost","排污清掏费",79,"支出(元)"], ["miscCost","杂项费",51,"支出(元)"], ["cashierCost","收银系统",65,"支出(元)"], ["expense","小计",37,"支出(元)"], ["canteenStock","食堂",37,"库存(元)"], ["marketStock","超市",37,"库存(元)"], ["seatRate","食堂上座率",79,"比率(%)"], ["canteenMargin","食堂毛利率",79,"比率(%)"], ["marketMargin","超市毛利率",79,"比率(%)"], ["profit","利润",37,"利润项(元)"], ["companyRatio","我方分配比例(%)",115,"利润项(元)"], ["distributionAmount","我方分配利润",93,"利润项(元)"]
    ],
    actions: ["新增","删除","导出Excel","导入Excel","流程变更","按年录入"], actionWidth: 120, formTitle: "营收数据明细(新模式)"
  });
  define('revenueOld', '营收数据明细(老模式)', {
    filters: [["branch","分公司","combo"], ["projectId","项目","combo",320], ["month","日期","dateRange"]],
    columns: [
      ["branch","分公司",150], ["projectId","项目",120], ["month","填报月份",120], ["status","审批状态",100], ["managementSaving","管理人员\n工勤降本（元）",107], ["managementDue","应收",37,"管理费（元）"], ["managementFee","实收",37,"管理费（元）"], ["managementArrears","欠缴",37,"管理费（元）"], ["temporaryDue","应收",37,"临建费（元）"], ["temporaryFee","实收",37,"临建费（元）"], ["temporaryArrears","欠缴",37,"临建费（元）"], ["utilitiesDue","应收",37,"水电费（元）"], ["utilitiesFee","实收",37,"水电费（元）"], ["utilitiesArrears","欠缴",37,"水电费（元）"], ["subtotalDue","应收",37,"小计（元）"], ["subtotalFee","实收",37,"小计（元）"], ["subtotalArrears","欠缴",37,"小计（元）"], ["income","合计\n（元）",100]
    ],
    actions: ["新增","删除","导出Excel","导入Excel","流程变更","按年录入"], actionWidth: 120, formTitle: "营收数据明细(老模式)"
  });
  define('canteenSummary', '食堂收费汇总', {
    filters: [["projectId","所属项目","select"], ["scale","项目规模","select",["请选择","小型","中型","大型","特大型"]], ["unitName","物业单位","text","请输入物业单位"]],
    columns: [
      ["projectId","项目名称",65], ["scale","项目规模",65], ["contractDuration","合同工期",65], ["unitName","物业单位",65], ["diners","在场平均人数",93], ["targetCost","目标成本（含税）",121], ["expense","本月食堂采购金额",121], ["income","本月食堂营业收入",121], ["stock","本月食堂库存",93], ["grossProfit","本月食堂毛利润",107], ["averageSpend","本月人均消费额",107], ["profit","本月利润",65], ["distributionAmount","本月项目分配利润",121]
    ],
    actions: ["新增","删除","导出Excel","导入Excel","流程变更"], actionWidth: 0
  });
  define('supermarketSummary', '超市收费汇总', {
    filters: [["projectId","所属项目","select"], ["scale","项目规模","select",["请选择","小型","中型","大型","特大型"]], ["unitName","物业单位","text","请输入物业单位"]],
    columns: [
      ["projectId","项目名称",65], ["scale","项目规模",65], ["contractDuration","合同工期",65], ["unitName","物业单位",65], ["diners","在场平均人数",93], ["targetCost","目标成本（含税）",121], ["expense","本月超市采购金额",121], ["income","本月超市营业收入",121], ["stock","本月超市库存",93], ["grossProfit","本月超市毛利润",107], ["averageSpend","本月人均消费额",107], ["profit","本月利润",65], ["distributionAmount","本月项目分配利润",121]
    ],
    actions: ["新增","删除","导出Excel","导入Excel","流程变更"], actionWidth: 0
  });
  define('cashierRecords', '收银数据', {
    filters: [["branch","分公司","combo"], ["projectId","项目","combo",320], ["date","日期","dateRange"]],
    columns: [
      ["projectId","项目名称",193], ["date","日期",80], ["canteenIncome","食堂收银额",80], ["canteenCount","食堂消费人次",94], ["canteenAverage","食堂消费人均消费",122], ["marketIncome","小卖部收银额",94], ["marketCount","小卖部消费人次",108], ["marketAverage","小卖部消费人均消费",136], ["stock","库存",37]
    ],
    actions: ["新增","删除","导出Excel","导入Excel"], actionWidth: 78, formTitle: "收银数据"
  });
  define('propertyAssessments', '物业单位考核', {
    filters: [["branch","分公司","combo"], ["projectId","项目","combo",320], ["period","考核月份","month"], ["status","考核状态","combo"]],
    columns: [
      ["branch","所属组织",160], ["projectId","项目名称",160], ["unitName","物业单位",160], ["period","考核月份",160], ["createdAt","填报时间",160], ["status","考核状态",160]
    ],
    actions: ["新增","删除"], actionWidth: 60, formTitle: "物业单位考核"
  });
  define('profitDistributions', '完工项目利润分配', {
    filters: [["branch","分公司","combo"], ["projectId","项目","combo",320], ["unitName","物业单位","text"]],
    columns: [
      ["branch","分公司",180], ["projectId","项目",200], ["unitName","物业单位",200], ["canteenIncome","食堂收入（元）",107], ["marketIncome","超市收入（元）",107], ["cashIncome","现金收入（元）",107], ["canteenExpense","食堂支出（元）",107], ["marketExpense","超市支出（元）",107], ["laborCost","人工成本（元）",107], ["utilityCost","水电费（元）",93], ["wasteCost","垃圾清运费（元）",121], ["miscCost","杂项费（元）",93], ["canteenMargin","食堂毛利率",79], ["marketMargin","超市毛利率",79], ["canteenStock","食堂库存（元）",107], ["marketStock","超市库存（元）",107], ["deduction","扣费（手续费等）（元）",163], ["interest","结息（元）",79], ["income","总收入（元）",93], ["cost","总支出（元）",93], ["profit","净利润（元）",93], ["distributionAmount","项目可分配利润（元）",149], ["propertyAmount","物业单位可分配利润（元）",177], ["status","状态",37]
    ],
    actions: ["新增","删除","导出Excel","导入Excel","流程变更"], actionWidth: 60, formTitle: "完工项目利润分配表"
  });
  define('subcontractSummary', '分包费用汇总', {
    filters: [["branch","分公司","combo"], ["projectId","项目","combo",320], ["subcontractType","分包类型","select",["全部","劳务分包","专业分包","物资分包","设备分包"]], ["month","月份","monthRange"]],
    columns: [
      ["branch","分公司",150], ["projectId","项目名称",120], ["scale","项目规模",100], ["contractDuration","合同工期(月)",120], ["count","分包数量",100], ["temporaryPlanned","临建费",100,"方案预算缴费"], ["waterPlanned","水费",100,"方案预算缴费"], ["electricityPlanned","电费",100,"方案预算缴费"], ["sanitationPlanned","卫生费",100,"方案预算缴费"], ["acPlanned","空调使用费",100,"方案预算缴费"], ["temporaryDue","临建费",100,"累计实际应缴"], ["waterDue","水费",100,"累计实际应缴"], ["electricityDue","电费",100,"累计实际应缴"], ["sanitationDue","卫生费",100,"累计实际应缴"], ["acDue","空调使用费",100,"累计实际应缴"], ["temporaryReceived","临建费",100,"累计缴费金额"], ["waterReceived","水费",100,"累计缴费金额"], ["electricityReceived","电费",100,"累计缴费金额"], ["sanitationReceived","卫生费",100,"累计缴费金额"], ["acReceived","空调使用费",100,"累计缴费金额"], ["temporaryArrears","临建费",100,"差额"], ["waterArrears","水费",100,"差额"], ["electricityArrears","电费",100,"差额"], ["sanitationArrears","卫生费",100,"差额"], ["acArrears","空调使用费",100,"差额"]
    ],
    actions: ["新增","删除","导出Excel","导入Excel","流程变更"], actionWidth: 0
  });
  define('subcontractFees', '分包费用收取明细', {
    filters: [["branch","分公司","combo"], ["projectId","项目","combo",320], ["subcontractType","分包类型","select",["全部","劳务分包","专业分包","物资供应","设备供应"]], ["subcontractor","分包单位","combo"], ["month","年月","monthRange"]],
    columns: [
      ["branch","分公司",150], ["projectId","项目",200], ["subcontractType","分包类型",100], ["subcontractor","分包名称",233], ["month","填报月份",120], ["createdName","填报人",100], ["status","审批状态",65], ["temporaryPlanned","应收(策划中位)",102,"临建使用费(元)"], ["temporaryDue","应收(实际发生)",102,"临建使用费(元)"], ["temporaryReceived","已收",100,"临建使用费(元)"], ["temporaryArrears","欠缴",100,"临建使用费(元)"], ["waterPlanned","应收(策划中位)",102,"水费(元)"], ["waterDue","应收(实际发生)",102,"水费(元)"], ["waterReceived","已收",100,"水费(元)"], ["waterArrears","欠缴",100,"水费(元)"], ["electricityPlanned","应收(策划中位)",102,"电费(元)"], ["electricityDue","应收(实际发生)",102,"电费(元)"], ["electricityReceived","已收",100,"电费(元)"], ["electricityArrears","欠缴",100,"电费(元)"], ["sanitationPlanned","应收(策划中位)",102,"卫生费(元)"], ["sanitationDue","应收(实际发生)",102,"卫生费(元)"], ["sanitationReceived","已收",100,"卫生费(元)"], ["sanitationArrears","欠缴",100,"卫生费(元)"], ["acPlanned","应收(策划中位)",102,"空调使用费(元)"], ["acDue","应收(实际发生)",102,"空调使用费(元)"], ["acReceived","已收",100,"空调使用费(元)"], ["acArrears","欠缴",100,"空调使用费(元)"], ["plannedAmount","应收(策划中位)",102,"小计(元)"], ["payableAmount","应收(实际发生)",102,"小计(元)"], ["receivedAmount","已收",100,"小计(元)"], ["arrears","欠缴",100,"小计(元)"]
    ],
    actions: ["新增","删除","导出Excel","导入Excel","流程变更","按年录入"], actionWidth: 78, formTitle: "分包费用收取"
  });
  define('ciSummary', 'CI创效汇总', {
    filters: [["branch","分公司","combo"], ["projectId","项目","combo",320], ["month","月份","monthRange"]],
    columns: [
      ["branch","分公司",56], ["projectId","项目名称",72], ["scale","项目规模",72], ["contractDuration","合同工期",72], ["unitName","CI单位",56], ["signedAt","合同签订日期",103], ["targetSaving","目标成本（含税）分摊",165], ["contractAmount","合同额（含税）分摊",149], ["actualAmount","发生金额",72], ["settledAmount","累计结算金额",103], ["paidAmount","累计付款金额",103]
    ],
    actions: ["新增","删除","导出Excel","导入Excel","流程变更"], actionWidth: 0
  });
  define('ciSavings', 'CI管理创效', {
    filters: [["branch","分公司","combo"], ["projectId","项目","combo",320], ["unitName","CI单位","combo"], ["month","年月","monthRange"]],
    columns: [
      ["branch","分公司",150], ["projectId","项目",200], ["unitName","CI单位",100], ["month","填报月份",90], ["createdName","填报人",80], ["status","审批状态",100], ["actualAmount","发生金额(元)",100], ["settledAmount","已结算金额(元)",102], ["unsettledAmount","未结算金额(元)",102], ["paidAmount","实际支付金额(元)",116], ["compareSaving","对比目标成本降本(元)",144,"CI降本"], ["transferSaving","调拨降本(元)",100,"CI降本"], ["layoutSaving","实际布设降本(元)",116,"CI降本"], ["actualSaving","合计(元)",100,"CI降本"], ["savingRate","降本率",100]
    ],
    actions: ["新增","删除","导出Excel","导入Excel","流程变更","按年录入"], actionWidth: 60, formTitle: "CI创效"
  });
  define('ciAssessments', 'CI单位考核', {
    filters: [["projectId","项目","combo",320], ["unitName","CI单位","text","请输入CI单位"], ["scoreDate","考核时间","dateRange"], ["status","考核状态","text","请输入考核状态"]],
    columns: [
      ["projectId","项目名称",245], ["unitName","CI单位",192], ["period","考核季度",120], ["scoreDate","考核时间",160], ["status","考核状态",245]
    ],
    actions: ["新增","删除","导出Excel","导入Excel","流程变更"], actionWidth: 60, formTitle: "CI单位考核"
  });
  define('securitySummary', '安保创效汇总', {
    filters: [["branch","分公司","combo"], ["projectId","项目","combo",320], ["month","月份","monthRange"]],
    columns: [
      ["branch","分公司",51], ["projectId","项目名称",65], ["scale","项目规模",65], ["contractDuration","合同工期",65], ["unitName","安保单位",65], ["signedAt","合同签订日期",93], ["targetSaving","目标成本（含税）分摊",149], ["contractAmount","合同额（含税）分摊",135], ["ratio","合同执行比率",93], ["actualAmount","累计发生金额",93], ["settledAmount","累计结算金额",93], ["paidAmount","累计付款金额",93]
    ],
    actions: ["新增","删除","导出Excel","导入Excel","流程变更"], actionWidth: 0
  });
  define('securityCosts', '安保管理创效', {
    filters: [["branch","分公司","combo"], ["projectId","项目","combo",320], ["unitName","安保单位","combo"], ["month","年月","monthRange"]],
    columns: [
      ["branch","分公司",120], ["projectId","项目",150], ["unitName","安保单位",100], ["month","填报月份",120], ["createdName","填报人",100], ["status","审批状态",100], ["actualAmount","发生金额(元)",100], ["settledAmount","已结算金额(元)",102], ["unsettledAmount","未结算金额(元)",102], ["paidAmount","实际支付金额(元)",116], ["compareSaving","对比目标成本降本(元)\n(与策划比)",144,"安保降本"], ["layoutSaving","实际布设降本(元)\n(与合同比)",116,"安保降本"], ["managerSaving","物业经理兼任保\n安队长降本(元)",120,"安保降本"], ["actualSaving","小计(元)",100,"安保降本"], ["savingRate","降本率",100]
    ],
    actions: ["新增","删除","导出Excel","导入Excel","流程变更","按年录入"], actionWidth: 60, formTitle: "安保降本表"
  });
  define('securityAssessments', '安保单位考核', {
    filters: [["projectId","项目","combo",320], ["unitName","安保单位","text","请输入安保单位"], ["subcontractType","分包类别","text","请输入分包类别"], ["scoreDate","考核时间","dateRange"], ["status","考核状态","text","请输入考核状态"]],
    columns: [
      ["projectId","项目名称",187], ["unitName","安保单位",187], ["subcontractType","分包类别",187], ["period","考核月份",120], ["scoreDate","考核时间",160], ["status","考核状态",120]
    ],
    actions: ["新增","删除","导出Excel","导入Excel","流程变更"], actionWidth: 60, formTitle: "安保考核"
  });
  define('propertyContracts', '物业合同管理', {
    filters: [["branch","所属上级","combo"], ["projectId","项目","combo",320], ["mode","物业模式","select",["请选择","无","新模式","老模式"]], ["supplierName","供应商","combo"], ["signedAt","物业合同签订日期","dateRange"], ["startDate","分摊日期","dateRange"]],
    columns: [
      ["branch","所属上级",150], ["projectId","项目名称",150], ["location","项目所在省市",93], ["scale","项目规模",65], ["signedAt","物业合同签订日期",121], ["mode","模式",37], ["contractAmount","合同额(含税)(元)",112], ["seatRate","中标上座率",79], ["canteenMargin","食堂毛利率",79], ["marketMargin","超市毛利率",79], ["laborCount","工勤人员数量",93], ["laborCost","工勤人员成本(元)",116], ["temporaryFee","临建费",51], ["profitRatio","分配比例",65], ["estimatedProfit","预计分配利润(元)",116], ["supplierName","供应商",250], ["days","分摊天数",65], ["allocatedContract","合同额分摊金额",107], ["allocatedLabor","人工成本分摊金额",121], ["allocatedProfit","利润分配（管理费）分摊金额",191]
    ],
    actions: ["新增","删除","导出Excel","导入Excel"], actionWidth: 60, formTitle: "物业合同"
  });
  define('ciContracts', 'CI合同管理', {
    filters: [["branch","所属上级","combo"], ["projectId","项目","combo",320], ["supplierName","供应商","combo"], ["signedAt","合同签订日期","dateRange"]],
    columns: [
      ["branch","所属上级",79], ["projectId","项目名称",79], ["location","项目所在省市",113], ["scale","项目规模",79], ["startDate","合同开工日期",113], ["endDate","合同竣工日期",113], ["entryDate","进场日期",79], ["signedAt","合同签订日期",113], ["contractAmount","合同额(含税)(元)",135], ["supplierName","供应商",62]
    ],
    actions: ["新增","删除","导出Excel","导入Excel"], actionWidth: 60, formTitle: "CI合同"
  });
  define('securityContracts', '安保合同管理', {
    filters: [["branch","所属上级","combo"], ["projectId","项目","combo",320], ["supplierName","供应商","combo"], ["signedAt","合同签订日期","dateRange"]],
    columns: [
      ["branch","所属上级",79], ["projectId","项目名称",79], ["location","项目所在省市",113], ["scale","项目规模",79], ["startDate","合同开工日期",113], ["endDate","合同竣工日期",113], ["entryDate","进场日期",79], ["signedAt","合同签订日期",113], ["contractAmount","合同额(含税)(元)",135], ["supplierName","供应商",62]
    ],
    actions: ["新增","删除","导出Excel","导入Excel"], actionWidth: 60, formTitle: "安保合同"
  });
  define('responsibilities', '责任状列表', {
    filters: [["projectId","项目名称","combo",320], ["status","审批状态","select",["请选择","草稿","审批中","驳回","审批通过","终止"]]],
    columns: [
      ["projectId","项目",51], ["targetIncome","物业运营增收金额",166], ["targetCost","后勤降本创效金额",166], ["otherSaving","其它降本创效金额",166], ["targetProfit","合计降本创效金额",166], ["signedAt","签订日期",89], ["createdName","创建人",70], ["status","审批状态",89]
    ],
    actions: ["新增","删除","导出Excel","导入Excel","流程变更"], actionWidth: 60, formTitle: "责任状"
  });
  define('library', '资料库', {
    filters: [["category","分类","text","请输入分类"], ["title","资料名称","text","请输入资料名称"]],
    columns: [
      ["category","分类",126], ["title","资料名称",221], ["createdName","上传人",173], ["createdAt","上传时间",221], ["remark","备注说明",221]
    ],
    actions: ["新增","删除","导出Excel","导入Excel"], actionWidth: 60, formTitle: "资料库"
  });
  define('organizations', '组织机构', {
    filters: [["type","机构类别","combo"], ["parentId","所属上级","combo"], ["name","机构名称","text","请输入机构名称"]],
    columns: [
      ["id","编号",80], ["parentId","上级机构",116], ["type","机构类别",80], ["name","机构名称",468], ["projectCode","外部编号",200]
    ],
    actions: ["新增","删除","导出Excel","导入Excel"], actionWidth: 78, formTitle: "机构表"
  });
  define('users', '账户管理', {
    filters: [["username","用户名","text","请输入用户名"], ["name","姓名","text","请输入姓名"], ["phone","手机号","text","请输入手机号"], ["status","启用标记","select",["不限","启用","禁用"]]],
    columns: [
      ["id","编号",80], ["username","用户名",217], ["name","姓名",192], ["phone","手机号",217], ["status","启用标记",149]
    ],
    actions: ["新增","删除","导出Excel","导入Excel"], actionWidth: 166, formTitle: "账号表"
  });
  define('roles', '角色管理', {
    filters: [["name","名称","text","请输入名称"], ["roleCode","外部编号","text","请输入外部编号"]],
    columns: [
      ["id","编号",80], ["name","名称",540], ["roleCode","外部编号",236]
    ],
    actions: ["新增","删除","导出Excel","导入Excel"], actionWidth: 166, formTitle: "角色"
  });
  define('positions', '岗位管理', {
    filters: [["organizationType","机构类别","combo"], ["organizationId","组织机构","combo"], ["roleId","角色","combo"], ["userId","账号","combo"]],
    columns: [
      ["organizationId","组织机构",164], ["accountName","姓名",164], ["username","用户名",239], ["roleId","角色",376]
    ],
    actions: ["新增","删除","导出Excel","导入Excel"], actionWidth: 78, formTitle: "岗位"
  });
  define('permissionLibrary', '权限库', {
    filters: [["code","模块","text","请输入模块"], ["module","模块名称","text","请输入模块名称"], ["permission","权限","text","请输入权限"], ["permissionName","权限名称","text","请输入权限名称"]],
    columns: [
      ["module","模块名称",235], ["code","模块",198], ["permissionName","权限名称",164], ["permission","权限",256]
    ],
    actions: ["新增","删除","导出Excel","导入Excel","批量添加"], actionWidth: 170, formTitle: "权限库"
  });
  define('permissionSettings', '权限设置', {
    filters: [["code","模块","combo"], ["permission","权限","combo"], ["name","角色","combo"]],
    columns: [
      ["module","模块名称",214], ["code","模块",178], ["permissionName","权限名称",150], ["permission","权限",234], ["name","角色",246]
    ],
    actions: ["导出Excel"], actionWidth: 0
  });
  define('workflowNodes', '流程节点', {
    filters: [["flowName","流程图","combo"], ["version","版本号","select"]],
    columns: [
      ["id","编号",80], ["flowId","流程图编号",79], ["module","模块",149], ["version","版本",37], ["condition","执行条件",65], ["previous","前一个节点",121], ["nodeName","节点名称",149], ["next","下一个节点",149], ["nodeType","节点类型",65], ["method","判断方法",65], ["organizationId","组织机构",65], ["roleId","角色",149]
    ],
    actions: ["新增","删除","导出Excel"], actionWidth: 78, formTitle: "流程节点"
  });
  define('dictionaries', '数据字典', {
    filters: [["type","分类","combo"], ["name","名称","text","请输入名称"]],
    columns: [
      ["type","分类",278], ["code","编号",111], ["name","名称",445], ["sort","排序",111]
    ],
    actions: ["新增","删除","导出Excel","导入Excel"], actionWidth: 78, formTitle: "字典"
  });
  define('logs', '日志管理', {
    filters: [["module","模块","text","请输入模块"], ["moduleName","模块名称","text","请输入模块名称"], ["detail","日志内容","text","请输入日志内容"], ["startTime","创建时间起","date"], ["endTime","创建时间止","date"]],
    columns: [
      ["id","编号",80], ["module","模块",88], ["moduleName","模块名称",96], ["detail","日志内容",377], ["createdAt","创建时间",206], ["createdBy","创建人ID",96]
    ],
    actions: ["新增","删除","导出Excel","导入Excel"], actionWidth: 78
  });
  define('ciStrategies', 'CI策略项配置', {
    filters: [["category","大类别","combo"], ["subcategory","子类别","combo"], ["name","列项或内容","text","请输入列项或内容"]],
    columns: [
      ["category","大类别",130], ["subcategory","子类别",130], ["name","列项或内容",249], ["material","主要材质",382], ["spec","尺寸",155], ["calculation","制作、安装工艺要求",1142], ["unit","单位",51], ["beijing","北京区域",65], ["otherRegion","京外区域",65], ["demonstration","创优创示范",177], ["large","大型特大型",149], ["small","中小型",149]
    ],
    actions: ["新增","删除","导出Excel","导入Excel"], actionWidth: 78, formTitle: "CI策略项配置"
  });
  define('securityTargets', '安保成本目标配置', {
    filters: [["phase","阶段名称","combo"], ["position","岗位类型","combo"]],
    columns: [
      ["phase","阶段名称",200], ["position","岗位类型",220], ["standard","岗位标准",129], ["duties","岗位职责",129], ["forbidden","禁止事项清单",184], ["sort","顺序号",100]
    ],
    actions: ["新增","删除","导出Excel","导入Excel"], actionWidth: 60, formTitle: "安保成本目标"
  });
  define('assessmentTemplates', '工勤考核模板', {
    filters: [["category","工勤人员类型","select",["请选择","物业经理","厨师","帮厨","保洁","收银员"]], ["status","状态","select",["正常","已删除","全部"]]],
    columns: [
      ["name","模板版本",257], ["category","工勤人员类型",357], ["status","状态",211]
    ],
    actions: ["新增","删除","导出Excel","导入Excel"], actionWidth: 196, formTitle: "工勤人员考核模板"
  });
  define('materialPrices', '物资价格库', {
    filters: [["category","物资类别","text","请输入物资类别"], ["materialName","物资名称","text","请输入物资名称"]],
    columns: [
      ["category","物资类别",112], ["materialName","物资名称",112], ["spec","规格",64], ["unit","单位",64], ["convertedUnit","换算单位",112], ["ratio","换算比例",112], ["price","单价",64], ["limit","单价上浮限制比例",209], ["updatedAt","更新时间",112]
    ],
    actions: ["新增","删除","导出Excel","导入Excel","同步新发地价格"], actionWidth: 60, formTitle: "后勤供应商价格库"
  });

  function define(key, title, layout) {
    const schema = schemas[key];
    schema.title = title;
    schema.layout = layout;
    schema.formTitle = layout.formTitle;
    schema.importable = layout.actions.includes('导入Excel');
    schema.flowChange = layout.actions.includes('流程变更');
    schema.filters = layout.filters.map(([key, label, control, extra]) => {
      const field = schema.fields.find(f => f.key === key);
      const choices = Array.isArray(extra) ? extra : [];
      const any = choices.find(s => ['请选择','不限','全部'].includes(s));
      const options = choices.filter(s => s !== any);
      const type = control.endsWith('Range') ? 'dateRange'
        : ['combo','select'].includes(control) ? 'choice' : control === 'month' ? 'month' : 'text';
      return {key, label, control, type, any, options, field, width: extra === 320 ? 320 : undefined,
        placeholder: typeof extra === 'string' ? extra : ''};
    });
  }
})();
