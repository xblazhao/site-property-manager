(() => {
  const C = window.WuyeConfig, { f, month, date, money, remark } = C, D = C.define;
  const opts = values => values.map(value => ({ value, label: value }));
  const select = (key, label, values, required = false) => f(key, label, 'select', { options: opts(values), required });
  const auto = (key, label, isMoney = false) => f(key, label, 'number', { auto: true, money: isMoney });
  const text = (key, label, required = false) => f(key, label, 'text', { required });
  const area = (key, label, required = false) => f(key, label, 'textarea', { required, full: true, list: false });
  const file = (key = 'file', label = '附件', required = false) => f(key, label, 'file', { required, full: true, list: false });
  const categories = ['物业仓库', '食堂', '管理人员食堂', '工人食堂', '小卖部'];
  C.runtime = { opts, select, auto, text, area, file, categories };

  D('rooms', '房屋与客户', [
    text('name', '楼栋房号或单位', true), select('status', '使用状态', ['自住','出租','空置','自用','宿舍','单位'], true),
    f('area', '面积（㎡）', 'number', {min:0}), text('contact','联系人'), text('phone','联系电话'), remark
  ], { importable:true, formNote:'同一项目请使用唯一的楼栋房号。工地可按宿舍或缴费单位建档。' });
  D('workOrders', '服务工单', [
    text('title','工单标题',true), select('category','工单类型',['报修','投诉','咨询','其他'],true),
    text('location','服务地点',true), select('status','工单状态',['待派单','处理中','已完成','已关闭'],true),
    text('assignee','处理人'), text('phone','回访电话'), area('description','问题描述'), area('resolution','处理结果'),
    area('feedback','回访意见'), file(), f('createdAt','登记时间','text',{auto:true})
  ], { linkColumn:'title', formNote:'派单时填写处理人，完工时记录处理结果，回访后关闭。未解决可从已完成退回处理中。' });
  D('inspections', '日常巡检', [date('巡检日期'),text('location','巡检点位',true),text('inspector','巡检人',true),
    select('status','巡检结果',['正常','待整改','已整改'],true), text('issue','问题描述'),text('resolution','整改结果'),file(),remark]);
  D('satisfactionSurveys','满意度调查',[month(),text('name','登记人'),f('score','满意度得分','number',{min:0,max:100,required:true}),area('feedback','客户意见'),remark]);
  D('propertyFees', '收费台账', [
    f('roomId','房号或单位','room',{required:true}), month(), select('category','收费项目',['物业费','停车费','水费','电费','住宿费','卫生费','临建费','其他'],true),
    money('amount','应收金额',true),auto('receivedAmount','实收金额',true),auto('arrears','未收金额',true),
    f('status','缴费状态','text',{auto:true}), remark
  ], { sum:['amount','receivedAmount','arrears'], linkColumn:'roomId', filters:[C.project(false),month(false),
    text('roomName','房号或单位'),select('status','缴费状态',['未缴','部分缴纳','已缴清'])] });
  D('materialSuppliers', '供应商', [text('name','供应商名称',true),text('category','供应类别',true),text('contact','联系人'),
    text('phone','电话'),select('status','合作状态',['合作中','暂停合作'],true),file('file','资质附件'),remark],
    {projectRequired:false, importable:true, formNote:'管理员可留空项目，建立各项目共用的供应商。'});
  D('employees', '员工档案', [text('name', '姓名', true), select('category', '岗位', ['物业经理','客服','工程维修','保洁','绿化','秩序维护','厨师','帮厨','收银员','其他'], true),
    text('phone','手机号'),f('entryDate','入职日期','date'),select('employmentStatus','在职状态',['在职','离职'],true),remark], { importable:true });
  D('workers', '宿舍入住', [text('name', '姓名', true), text('subcontractor', '所属单位', true), text('trade', '工种'), text('phone', '手机号'), text('roomNo', '住宿房间',true), text('bedNo', '床位号',true), f('entryDate', '入住日期', 'date'), select('status', '入住状态', ['入住', '退宿'],true), remark], { importable: true });
  D('attendance', '员工考勤', [f('employeeId', '员工', 'employee', { required: true }), date('考勤日期'), f('checkIn', '上班打卡', 'time'), f('checkOut', '下班打卡', 'time'), f('longitude', '打卡经度', 'number', { required: true, step: 'any' }), f('latitude', '打卡纬度', 'number', { required: true, step: 'any' }), auto('distance', '距项目(米)'), select('status', '考勤状态', ['正常', '迟到', '早退', '缺卡', '请假']), remark], { importable: true, location: true, help: '项目坐标自动作为打卡基准，超出项目设定半径时服务端禁止打卡。' });
  D('attendanceCorrections', '考勤补卡', [f('employeeId', '员工', 'employee', { required: true }), date('补卡日期'), select('correctionType', '补卡类型', ['上班补卡', '下班补卡'], true), f('correctTime', '补卡时间', 'time', { required: true }), area('reason', '补卡原因', true), file()], { workflow: true });
  D('leaves', '请假管理', [f('employeeId', '员工', 'employee', { required: true }), select('leaveType', '请假类型', ['事假', '病假', '年假', '调休', '其他'], true), f('startTime', '开始时间', 'datetime-local', { required: true }), f('endTime', '结束时间', 'datetime-local', { required: true }), f('days', '请假天数', 'number', { required: true, min: 0.5, step: 0.5 }), area('reason', '请假事由', true), file()], { workflow: true });
  D('accounts', '资金账户', [text('accountName','账户名称',true),text('bank','开户银行'),money('balance','可用余额',true),
    select('status','状态',['正常','冻结','已注销'],true),file('file','对账单'),remark], {adminWrite:true});
  D('purchases', '采购收货', [auto('orderNo', '采购编号'), f('supplierId', '供应商', 'supplier', { required: true }), text('supplierContact', '供应商联系人', true), text('supplierPhone', '供应商联系电话', true), select('category', '入库仓库', categories, true), f('purchaseDate', '采购日期', 'date', { required: true }), text('address', '收货地址', true), text('receiver', '收货人', true), text('receiverPhone', '收货人联系电话', true), area('remark', '备注'), f('items', '物资清单', 'items', { full: true, list: false, section: '物资清单' }), f('photos', '上传收货照片', 'file', { full: false, list: false, section: '收货照片' }), f('file', '供货商收货单据', 'file', { full: false, list: false, section: '收货照片', help: '请上传电子版' }), auto('materialName', '物资名称'), auto('amount', '采购金额', true), auto('actualAmount', '实收金额', true), auto('receiptStatus', '收货状态'), auto('receiptNo', '入库单号'), auto('paidAmount', '累计付款', true)], {
    workflow: true, sectionTitle: '收货', projectLabel: '项目',
    columns: ['orderNo', 'projectId', 'category', 'supplierId', 'materialName', 'amount', 'actualAmount', 'paidAmount', 'receiptStatus','purchaseDate','status'],
    linkColumn: 'orderNo', sum: ['amount','actualAmount','paidAmount'], settle: true, flowChange: true,
    filters: [f('projectId', '项目', 'project'), f('category', '入库仓库', 'select', { options: categories.map(value => ({ value, label: value })), any: '不限' }), text('orderNo', '收货单编号'), f('receiptStatus', '收货状态', 'select', { options: ['未收货', '已收货'].map(value => ({ value, label: value })) }), f('supplierId', '供应商', 'supplier')],
    formNote: '每张采购单选择一个仓库，物资名称、规格、单位决定库存归类。审批通过并确认收货后入库。'
  });
  const stock = (required = true) => f('stockId','库存物资','stock',{required, list:false});
  const product = () => ['仓库','物资名称','规格','单位'].map((label,i) => f(['category','materialName','spec','unit'][i], label,'text',{auto:true}));
  D('inventory','实时库存',[...product(),auto('quantity','当前数量'),auto('price','最近进价',true),f('updatedAt','更新时间','text',{auto:true})],{readonly:true});
  D('stockMovements','领用与退库',[date('业务日期'),stock(),...product(),select('movement','操作',['领用','报损','退库'],true),
    f('quantity','数量','number',{min:0,required:true}),auto('remaining','结存数量'),area('remark','用途或原因',true)],
    {posting:true,formNote:'食堂消耗按原料领用登记。退库用于未使用物资归还。过账后不能修改或删除。'});
  D('stocktakes','物资盘点',[date('盘点日期'), stock(false),
    select('category','仓库',categories), text('materialName','物资名称'),text('spec','规格'),text('unit','单位'),
    auto('bookQuantity','账面数量'), f('actualQuantity','实盘数量','number',{required:true,min:0}),money('price','进价'),
    auto('variance','盘盈盘亏'),auto('varianceAmount','差异金额',true),remark],
    {posting:true,formNote:'选择已有库存盘点，首次建账可留空库存物资，填写仓库、名称和单位。保存后以实盘数量更新库存。'});
  D('cashierRecords','销售收银', [date('营业日期'),text('reference','销售流水号',true),select('businessType','营业点',categories.slice(1), true),
    stock(),f('materialName','商品名称','text',{auto:true}),f('quantity','销售数量','number',{min:0,required:true}),money('price','销售单价',true),
    f('transactions','消费笔数','number',{required:true,min:1,initial:1}),money('income','实收金额',true),auto('averageSpend','平均消费',true),remark],
    {posting:true,sum:['income'],formNote:'小卖部逐商品登记，自动计算金额并扣减库存。食堂按餐次登记实收，原料另做领用。每行流水号须唯一。'});
  D('salesSummary','销售汇总',[month(),text('businessType','营业点'),auto('transactions','消费笔数'),money('income','销售收入'),money('averageSpend','平均消费')],
    {readonly:true,sum:['income'],filters:[C.project(false),month(false),select('businessType','营业点',categories.slice(1))]});
})();
