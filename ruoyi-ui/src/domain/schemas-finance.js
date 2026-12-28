import { C } from './config.js'
const { f, project, month, money, remark } = C, D = C.define;
const { select, auto, text, area, file } = C.runtime;
const payment = () => [auto('billNo', '申请单号'), f('accountId', '资金账户', 'account', {required:true}), month(),
  money('amount','付款金额',true), f('paymentDate','申请日期','date',{required:true}),area('reason','付款事由',true),file(),remark];
const process = {workflow:true, linkColumn:'billNo', sum:['amount']};
D('materialPayments','物资付款',[f('supplierId','供应商','supplier'),f('receiptStart','采购开始日期','date'),
  f('receiptEnd','采购结束日期','date'),f('purchaseIds','收货单','purchaseMulti',{required:true,list:false}),
  auto('receiptTotal','收货总价',true),auto('paymentCap','月付款上限',true),...payment()],{...process,formTitle:'收货付款申请',
    columns:['billNo','projectId','supplierId','receiptTotal','amount','status','month','accountId'],
    sectionTitle:'收货付款事后审批',formNote:'只可选择采购已批准并已验收入库的单据。付款终审通过后扣减资金账户余额，不重复入库。'});
D('salaryPayments','工资付款',[...payment(),money('paymentCap','工资预算'),
  f('items','工资明细','salaryLines',{required:true,full:true,list:false})],process);
for (const [key,title] of Object.entries({utilityPayments:'水电费付款',wastePayments:'垃圾清运费付款',miscPayments:'其他付款'})) {
  D(key,title,[text('payee','收款单位',true),...payment()],process);
}

D('revenueNew','经营月报',[month(), money('canteenIncome','食堂收入'), money('marketIncome','小卖部收入'),money('cashIncome','其他收入'),
  money('canteenExpense','食堂支出'), money('marketExpense','小卖部支出'),money('laborCost','人工成本'),money('utilityCost','水电成本'),
  money('wasteCost','清运费'),money('miscCost','其他成本'),money('cashierCost','收银成本'),money('drainageCost','排污费用'),
  money('canteenOpening','食堂期初库存'),money('marketOpening','小卖部期初库存'),money('canteenStock','食堂期末库存'),money('marketStock','小卖部期末库存'),
  auto('income','总收入',true),auto('expense','总支出',true),auto('profit','经营利润',true),file(),remark],
  {workflow:true,columns:['projectId','month','canteenIncome','marketIncome','income','expense','profit','status'],
    formNote:'按销售汇总和成本单据核对后录入。经营利润为收入减支出，再加期末库存与期初库存的差额。'});
D('revenueOld','历史营收',[month(),text('businessType','业务类型'),money('income','收入'),money('expense','支出'),
  money('profit','利润'),money('managementSaving','管理节约'),text('status','状态'),remark],{readonly:true});
D('propertyContracts','服务合同',[text('contractName','合同名称',true),text('contractNo','合同编号'),text('supplierName','签约单位',true),
  f('startDate','开始日期','date',{required:true}),f('endDate','结束日期','date',{required:true}),money('contractAmount','合同金额',true),
  select('status','合同状态',['待签订','履行中','已到期','已终止'],true),file(),remark],{linkColumn:'contractName'});
D('library','资料库',[project(false),text('title','标题',true),text('category','分类',true),f('publishDate','发布日期','date'),
  f('allowedRoles','限定角色','roleList',{full:true,list:false}),area('content','内容摘要'),file(),remark],
  {noProject:true,linkColumn:'title',formNote:'在有资料库权限的人员中进一步限定角色。管理员留空所属项目时，该资料可跨项目共享。'});
