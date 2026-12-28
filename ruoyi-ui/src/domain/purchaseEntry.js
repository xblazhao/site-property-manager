// Same six editable columns in the grid, clipboard and workbook.
export const purchaseHeaders = {
  category:'物资分类', materialName:'物资名称', spec:'规格型号', unit:'单位', quantity:'采购数量', price:'采购单价(元)'
}
export const itemLimit = 500
export const emptyItem = () => ({category:'其他', materialName:'', spec:'', unit:'', quantity:'', price:''})
const text = value => String(value ?? '').trim()
export const blankItem = row => (!text(row.category) || row.category === '其他') &&
  [row.materialName,row.spec,row.unit,row.quantity,row.price].every(value => !text(value))

// The server accepts three decimals and rounds each line half up to cents.
function thousandths(value) {
  const raw = text(value)
  if (!/^\d{1,10}(\.\d{1,3})?$/.test(raw)) return null
  const [integer, fraction = ''] = raw.split('.')
  return BigInt(integer + fraction.padEnd(3,'0'))
}

export function lineCents(row) {
  const q = thousandths(row.quantity), p = thousandths(row.price)
  if (q == null || p == null) return null
  return Number((q * p + 5000n) / 10000n)
}

export function lineIssue(row) {
  if (!text(row.materialName)) return ['materialName','请填写物资名称']
  if (!text(row.unit)) return ['unit','请填写单位']
  if (!thousandths(row.quantity)) return ['quantity','数量须大于 0，最多 3 位小数']
  if (thousandths(row.price) == null) return ['price','请填写非负单价，最多 3 位小数']
  if (lineCents(row) >= 1e14) return ['price','金额超过允许范围']
  return null
}

export function purchasePayload(rows) {
  if (rows.length > itemLimit) throw new Error('物资清单最多 500 行')
  const result = []
  rows.forEach((row,index) => {
    if (blankItem(row)) return
    const issue = lineIssue(row)
    if (issue) throw new Error('物资清单第 ' + (index+1) + ' 行，' + issue[1])
    result.push({category:text(row.category) || '其他', materialName:text(row.materialName), spec:text(row.spec),
      unit:text(row.unit), quantity:Number(row.quantity), price:Number(row.price)})
  })
  if (!result.length) throw new Error('请填写物资清单')
  return result
}

export function clipboardItems(raw) {
  const rows = String(raw).replace(/^\uFEFF/,'').split(/\r\n?|\n/).map(r => r.split('\t').map(text))
  const header = rows[0]
  const serial = header[0] === '序号'
  const fields = Object.keys(purchaseHeaders)
  const hasHeader = header[serial ? 1 : 0] === '物资分类'
  if (hasHeader && fields.some((key,i) => header[i + Number(serial)] !== purchaseHeaders[key])) {
    throw new Error('表头顺序不符，请按下方列顺序粘贴，或只复制数据行')
  }
  const items = []
  for (let i = hasHeader ? 1 : 0; i < rows.length; i++) {
    const cells = rows[i]
    if (!cells.some(Boolean)) continue
    if (cells.length !== fields.length + Number(serial)) throw new Error('第 ' + (i+1) + ' 行应有 6 列，请检查列数和单元格内的换行')
    const item = Object.fromEntries(fields.map((key,j) => [key,cells[j + Number(serial)]]))
    const issue = lineIssue(item)
    if (issue) throw new Error('第 ' + (i+1) + ' 行，' + issue[1])
    items.push(item)
    if (items.length > itemLimit) throw new Error('物资清单最多 500 行')
  }
  if (!items.length) throw new Error('没有可粘贴的物资明细')
  return items
}

export function appendPurchases(rows, additions) {
  const replaceTail = rows.length > 0 && blankItem(rows.at(-1))
  const start = rows.length - Number(replaceTail)
  if (start + additions.length > itemLimit) throw new Error('物资清单最多 500 行，请分单录入')
  rows.splice(start, Number(replaceTail), ...additions)
  return start
}
