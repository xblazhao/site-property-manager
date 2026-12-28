const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const root = path.resolve(__dirname,'../../..');
const read = file => fs.readFileSync(path.join(root,file),'utf8');
const java = read('src/main/java/com/property/wuye/service/BusinessService.java');
const modules = name => [...java.match(new RegExp(name + ' = Set[.]of[(]([^;]+)[)];'))[1].matchAll(/"([^"]+)"/g)].map(match => match[1]);
global.window = {};
for (const script of ['config','schemas','schemas-finance','schemas-system']) require('../../../web/' + script + '.js');
const { menus, schemas } = window.WuyeConfig;
const leaves = nodes => nodes.flatMap(node => node.children ? leaves(node.children) : [node]);
const all = leaves(menus);
const keys = all.map(item => item.key);

test('menu matches the server module catalog and workflow flags', () => {
  const expected = [...modules('BUSINESS_MODULES'),...modules('SYSTEM_MODULES').filter(m=>m!=='workflowApprovals'),
    ...modules('DASHBOARDS'),'todo','workflowFlow','approvalRecords'];
  assert.deepEqual(keys.slice().sort(), expected.sort());
  assert.equal(new Set(all.map(node => node.route)).size, all.length);
  assert.deepEqual(Object.keys(schemas).filter(k=>schemas[k].workflow).sort(), modules('WORKFLOW_MODULES').sort());
  for (const key of ['ciSavings','ciContracts','ciAssessments','ciStrategies','plans','tenders','profitDistributions']) {
    assert.ok(!keys.includes(key) && !schemas[key]);
  }
});

test('all ledgers resolve their form, filters and columns', () => {
  for (const entry of all.filter(item => !['todo','propertyDashboard','workflowFlow','approvalRecords'].includes(item.key))) {
    const schema = schemas[entry.key];
    assert.equal(schema.title, entry.title);
    const fieldNames = schema.fields.map(f=>f.key);
    for (const names of [fieldNames,(schema.filters || []).map(f=>f.key)]) {
      assert.equal(new Set(names).size,names.length,entry.key);
    }
    for (const name of schema.columns || []) assert.ok(fieldNames.includes(name) || ['createdAt','status'].includes(name),name);
  }
});

test('both building and construction site workflows use project-scoped data', () => {
  const options = (module, field) => schemas[module].fields.find(f=>f.key===field).options.map(o=>o.value);
  const types = options('projects','propertyType');
  assert.ok(types.includes('住宅') && types.includes('工地'));
  for (const key of ['rooms','workOrders','propertyFees','workers','inspections','purchases','stocktakes','cashierRecords','inventory']) {
    assert.ok(schemas[key].fields.some(f=>f.key==='projectId' && f.required),key);
  }
  for (const channel of ['工人食堂','管理人员食堂','小卖部']) {
    assert.ok(options('purchases','category').includes(channel));
    assert.ok(options('cashierRecords','businessType').includes(channel));
  }
  assert.ok(schemas.inventory.readonly && schemas.salesSummary.readonly);
  assert.ok(schemas.stocktakes.posting && schemas.stockMovements.posting && schemas.cashierRecords.posting);
  assert.ok(schemas.propertyFees.fields.find(f=>f.key==='receivedAmount').auto);
});

test('the deployed page references existing static files and uses a consistent version', () => {
  const html = read('web/index.html');
  assert.ok(html.includes('<title>XXX物业管理系统</title>'));
  const handler = read('src/main/java/com/property/wuye/controller/StaticResourceHandler.java');
  for (const [,file] of html.matchAll(/(?:src|href)="\/([^"]+)"/g)) {
    assert.ok(fs.existsSync(path.join(root,'web',file)),file);
    assert.ok(handler.includes('"' + file + '"'),file);
  }
  const version = JSON.parse(read('web/package.json')).version;
  assert.ok(read('web/vue-app.js').includes('Version ' + version));
  assert.ok(read('pom.xml').includes('<version>' + version + '</version>'));
});
