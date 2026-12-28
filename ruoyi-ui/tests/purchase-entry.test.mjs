import { test } from 'node:test'
import assert from 'node:assert/strict'
import { clipboardItems, emptyItem, blankItem, lineCents, lineIssue, purchasePayload, appendPurchases,
  purchaseHeaders, itemLimit } from '../src/domain/purchaseEntry.js'

const milk = {category:'零售商品',materialName:'纯牛奶',spec:'250 ml',unit:'瓶',quantity:'30',price:'3.5'}
const greens = {category:'蔬菜',materialName:'芹菜',spec:'',unit:'斤',quantity:'1.5',price:'3.33'}
const data = item => Object.keys(purchaseHeaders).map(key => item[key]).join('\t')

test('money matches server half-up rounding per item and preserves third decimal places', () => {
  assert.equal(lineCents(milk),10500)
  assert.equal(lineCents(greens),500)
  assert.equal(lineCents({quantity:1,price:1.005}),101)
  assert.equal(lineCents({quantity:1,price:10.075}),1008)
  assert.equal(lineCents({quantity:1000,price:0.001}),100)
  assert.equal(lineCents({quantity:0,price:20}),0)
  assert.equal(lineCents({quantity:1,price:''}),null)
})

test('Excel paste supports the original header, serial numbers, empty specs and CRLF', () => {
  const header = Object.values(purchaseHeaders).join('\t')
  assert.deepEqual(clipboardItems('序号\t'+header+'\r\n1\t'+data(milk)+'\r\n2\t'+data(greens)+'\r\n'),[milk,greens])
  assert.deepEqual(clipboardItems(header+'\n'+data(greens)),[greens])
  assert.deepEqual(clipboardItems(data(milk)+'\n\n'+data(greens)),[milk,greens])
  assert.throws(() => clipboardItems(header.replace('规格型号','重量')+'\n'+data(milk)), /表头/)
  assert.throws(() => clipboardItems('\t\n'), /没有/)
})

test('invalid pasted rows never append partially or override existing rows', () => {
  const rows = [milk]
  for (const value of ['0','-3','1.1234','NaN','1e3','1,000','=SUM(B1)']) {
    assert.throws(() => appendPurchases(rows,clipboardItems(data(milk)+'\n'+data({...greens,quantity:value}))),/第 2 行/)
  }
  assert.throws(() => clipboardItems('A\tB\tC'), /6 列/)
  assert.deepEqual(rows,[milk])
})

test('ignore only a truly blank row and send planned quantities without receipt fields', () => {
  assert.equal(blankItem(emptyItem()),true)
  assert.throws(() => purchasePayload([milk,{...emptyItem(),price:0}]),/第 2 行/)
  assert.throws(() => purchasePayload([milk,{...emptyItem(),unit:'个'}]),/物资名称/)
  assert.throws(() => purchasePayload([emptyItem()]),/物资清单/)
  assert.deepEqual(purchasePayload([{...milk,actualQuantity:500,actualPrice:8},emptyItem()]),
    [{...milk,quantity:30,price:3.5}])
  assert.equal(lineIssue({...milk,price:'0'}),null)
  assert.equal(lineIssue({...milk,unit:' '} )[0],'unit')
  assert.equal(lineIssue({...milk,price:''})[0],'price')
  assert.equal(lineIssue({...milk,quantity:9999999999,price:9999999999})[0],'price')
})

test('append only replaces the empty trailing row and respects the 500-line server limit', () => {
  const rows = [milk,emptyItem()]
  assert.equal(appendPurchases(rows,[greens]),1)
  assert.deepEqual(rows,[milk,greens])
  appendPurchases(rows,Array(itemLimit-2).fill(milk))
  assert.equal(rows.length,500)
  assert.throws(() => appendPurchases(rows,[milk]),/500/)
  assert.equal(rows.length,500)
})
