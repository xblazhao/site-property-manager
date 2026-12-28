// Run with Node 18+ from the repository root. The browser scripts use Vue only when mounting.
const { test } = require('node:test');
const assert = require('node:assert/strict');
global.window = {};
for (const script of ['config','schemas','schemas-finance','finance','schemas-system','fields','layouts','ledger','detail-table']) {
  require('../../../web/' + script + '.js');
}
const { menus, schemas, ledger, detailRows } = window.WuyeConfig;
const leaves = nodes => nodes.flatMap(node => node.children ? leaves(node.children) : [node]);
const all = leaves(menus);
const ctx = {
  projects: [{ id:'A', name:'项目一', branch:'甲' }, { id:'B', name:'项目二', branch:'乙' }],
  scope: ['A'], projectBranch: id => id === 'A' ? '甲' : '乙', relationName: (_,id) => id,
  canView: () => true, menuTitles: { salaryPayments:'工资付款' }
};

test('all menu destinations and field identifiers are unique', () => {
  assert.equal(menus.length, 14);
  assert.equal(all.length, 70);
  assert.equal(new Set(all.map(node => node.key)).size, 70);
  assert.equal(new Set(all.map(node => node.route)).size, 70);
  const separate = ['todo','companyDashboard','branchDashboard','projectDashboard','workflowFlow','approvalRecords'];
  for (const entry of all.filter(item => !separate.includes(item.key))) {
    const schema = schemas[entry.key];
    assert.equal(schema.title, entry.title);
    for (const names of [schema.fields.map(f => f.key), schema.filters.map(f => f.key), schema.layout.columns.map(c => c[0])]) {
      assert.equal(new Set(names).size, names.length, entry.key);
    }
  }
});
test('search maps labels to local status codes and keeps both date ranges', () => {
  assert.deepEqual(ledger.query(schemas.materialPayments, {
    status:'已通过', branch:'甲', billNo:'FK', receiptStart:['2026-01-01','2026-01-31'], receiptEnd:['','2026-02-28']
  }), { eq_status:'已审批',eq_branch:'甲',like_billNo:'FK',from_receiptStart:'2026-01-01',to_receiptStart:'2026-01-31',to_receiptEnd:'2026-02-28' });
  assert.deepEqual(ledger.query(schemas.projects,{id:'A',entryDate:['','']}),{eq_id:'A'});
});
test('category filters match saved canteen and cashier values without affecting other ledgers', () => {
  assert.deepEqual(ledger.query(schemas.stocktakes,{category:'食堂'}),{in_category:'食堂,工人食堂,管理人员食堂,项目部食堂'});
  assert.deepEqual(ledger.query(schemas.stocktakes,{category:'超市'}),{eq_category:'超市'});
  assert.deepEqual(ledger.query(schemas.employees,{category:'收银'}),{in_category:'收银,收银员'});
  assert.deepEqual(ledger.query(schemas.purchases,{category:'项目部食堂'}),{eq_category:'管理人员食堂'});
  assert.equal(ledger.display(schemas.purchases,{category:'管理人员食堂'},'category',ctx),'项目部食堂');
});
test('contract and assessment list values can be entered from the corresponding forms', () => {
  for (const [module, key, type] of [['propertyContracts','temporaryFee','number'],['securityAssessments','subcontractType','text']]) {
    assert.ok(schemas[module].layout.columns.some(([id]) => id === key));
    assert.ok(schemas[module].fields.some(f => f.key === key && f.type === type && !f.readonly && !f.auto));
  }
  assert.ok(!schemas.ciAssessments.fields.some(f => f.key === 'subcontractType'));
  assert.ok(!schemas.ciContracts.fields.some(f => f.key === 'temporaryFee'));
});
test('attendance counts unique days and preserves the module project scope',async () => {
  const rows = ['A','A','B'].map(projectId => ({projectId,date:'2026-02-01',employeeId:'E'}));
  const result = await ledger.report('attendanceStats',{},async () => rows,ctx);
  assert.equal(result.length,1);
  assert.equal(result[0].count,1);
  assert.equal(result[0].day1,'√');
});
test('supplier summary keeps only authorized projects, including when contract access is wider',async () => {
  const result = await ledger.report('suppliers',{},async () => [{projectId:'B',supplierName:'乙'}],ctx);
  assert.deepEqual(result.map(r => r.projectId),['A']);
});
test('monthly payment totals ignore pending payments and separate invoice categories',async () => {
  const result = await ledger.report('paymentSummary',{},async source => source !== 'materialPayments' ? [] : [
    {projectId:'A',status:'已审批',categoryAmounts:{market:35,canteen:65},amount:100,supplierId:'S'},
    {projectId:'A',status:'待审批',amount:999,supplierId:'S'}
  ],ctx);
  assert.deepEqual(result.map(r => r.amount).sort(),[35,65]);
});
test('each new checklist has its own manual scores', () => {
  for (const [key,count] of [['propertyAssessments',13],['ciAssessments',8],['securityAssessments',16]]) {
    const rows = detailRows(key);
    assert.equal(rows.length,count);
    rows[0].score = 3;
    assert.equal(detailRows(key)[0].score,null);
    assert.equal(detailRows(key,rows)[0].score,3);
  }
});
