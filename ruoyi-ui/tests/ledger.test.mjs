import { test } from 'node:test'
import assert from 'node:assert/strict'
import fs from 'node:fs'
import { fileURLToPath } from 'node:url'
import { C } from '../src/domain/config.js'
import '../src/domain/schemas.js'
import '../src/domain/schemas-system.js'
import '../src/domain/schemas-finance.js'
import { parse, compileTemplate } from 'vue/compiler-sfc'

const root=fileURLToPath(new URL('../../',import.meta.url))
const read = file => fs.readFileSync(root+file,'utf8')
const java = read('ruoyi-wuye/src/main/java/com/ruoyi/wuye/service/BusinessService.java')
const sql = ['V7__ruoyi_menu_and_identity','V9__search_and_access_version'].map(name=>
  read('ruoyi-wuye/src/main/resources/db/migration/'+name+'.sql')).join('\n')
const {schemas}=C
const all=Array.from(sql.matchAll(/^(?:VALUES )?[(]\d+, *\d+, *\d+, *'([^']+)', *'(\w+)', *'([^']+)', *'C', *'([^']+)'/gm),
  ([,title,key,route,component])=>({title,key,route,component}))
const keys=all.map(menu=>menu.key)
const modules = name => [...java.match(new RegExp(name + ' = Set[.]of[(]([^;]+)[)];'))[1].matchAll(/"([^"]+)"/g)].map(match => match[1]);
test('menu matches the server module catalog and workflow flags', () => {
  const expected = [...modules('BUSINESS_MODULES'),...modules('SYSTEM_MODULES').filter(m=>m!=='workflowApprovals'),
    ...modules('DASHBOARDS'),'search','todo','workflowFlow','approvalRecords'];
  assert.deepEqual(keys.slice().sort(), expected.sort());
  assert.equal(new Set(all.map(node => node.route)).size, all.length);
  assert.deepEqual(Object.keys(schemas).filter(k=>schemas[k].workflow).sort(), modules('WORKFLOW_MODULES').sort());
  for (const key of ['ciSavings','ciContracts','ciAssessments','ciStrategies','plans','tenders','profitDistributions']) {
    assert.ok(!keys.includes(key) && !schemas[key]);
  }
});

test('all ledgers resolve their form, filters and columns', () => {
  for (const entry of all.filter(item => !['search','todo','propertyDashboard','workflowFlow','approvalRecords'].includes(item.key))) {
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


test('every database route resolves to a compiled Vue page with native list permissions',()=>{
  assert.equal(keys.length,40)
  for(const page of all){
    assert.ok(read('ruoyi-ui/src/views/'+page.component+'.vue').includes('<template>'),page.key)
    assert.ok(sql.includes("'wuye:"+page.key+":access'"),page.key)
    assert.ok(sql.includes("'wuye:"+page.key+":list'"),page.key)
  }
})

test('all Vue single-file templates compile without runtime eval',()=>{
  for(const file of fs.readdirSync(root+'ruoyi-ui/src',{recursive:true}).filter(file=>file.endsWith('.vue'))){
    const {descriptor,errors}=parse(read('ruoyi-ui/src/'+file))
    assert.equal(errors.length,0,file)
    assert.ok(descriptor.template,file)
    assert.equal(compileTemplate({filename:file,id:'test',source:descriptor.template.content}).errors.length,0,file)
  }
})

test('purchase planning and inspection are distinct from settlement',()=>{
  const view=read('ruoyi-ui/src/views/wuye/GenericList.vue')
  assert.ok(view.includes('提交采购事前审批'))
  assert.ok(view.includes('提交收货付款事后审批'))
  assert.ok(view.includes('验收入库'))
  assert.ok(!view.slice(view.indexOf('<!-- 物资清单 -->'),view.indexOf('<!-- 结算收货单 -->')).includes('actualQuantity'))
  assert.ok(schemas.purchases.workflow && schemas.materialPayments.workflow)
  assert.ok(schemas.materialPayments.fields.find(field=>field.key==='purchaseIds' && field.required))
})
