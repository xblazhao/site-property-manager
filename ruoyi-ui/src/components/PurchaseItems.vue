<script setup lang="ts">
import { computed, nextTick, ref, useId } from 'vue'
import { ElMessage } from 'element-plus'
import { appendPurchases, blankItem, clipboardItems, emptyItem, itemLimit, lineCents, lineIssue, purchaseHeaders } from '@/domain/purchaseEntry'
import { money } from '@/domain/workspace'

type Field = keyof typeof purchaseHeaders
type Line = Record<Field, string | number>
const props = defineProps<{ items: Line[] }>()
defineEmits<{upload: [], download: []}>()
const fields = Object.keys(purchaseHeaders) as Field[]
const container = ref<HTMLElement>()
const categoryList = useId()
const selected = ref<Line[]>([])
const selectedSet = computed(() => new Set(selected.value))
const pasteOpen = ref(false)
const buffer = ref('')
const pasteError = ref('')
const pasteArea = ref<HTMLTextAreaElement>()
const removed = ref<{index:number,line:Line}[]>([])
const invalid = ref<{row:Line, field:string} | null>(null)
const count = computed(() => props.items.filter(row => !blankItem(row)).length)
const total = computed(() => props.items.reduce((sum,row) => sum + (lineCents(row) || 0), 0) / 100)
function toggleRow(row:Line) {
  selected.value = selectedSet.value.has(row) ? selected.value.filter(item => item !== row) : [...selected.value,row]
}
const allSelected = computed(() => props.items.length > 0 && props.items.every(row => selectedSet.value.has(row)))

function focusCell(index:number, field:string) {
  nextTick(() => {
    const input = container.value?.querySelector<HTMLInputElement>('[data-line="'+index+'"] [data-cell="'+field+'"]')
    input?.focus({preventScroll:true})
    input?.select()
    input?.scrollIntoView({block:'nearest',inline:'nearest'})
  })
}
function addLine() {
  if (props.items.length >= itemLimit) return ElMessage.warning('物资清单最多 500 行')
  props.items.push(emptyItem())
  focusCell(props.items.length-1, 'materialName')
}
function remove(rows:Line[]) {
  const targets = new Set(rows)
  removed.value = props.items.flatMap((line,index) => targets.has(line) ? [{index,line}] : [])
  const keep = props.items.filter(row => !targets.has(row))
  props.items.splice(0, props.items.length, ...keep)
  selected.value = selected.value.filter(row => !targets.has(row))
  if (!props.items.length) props.items.push(emptyItem())
}
function undoRemoval() {
  const placeholder = props.items.length === 1 && blankItem(props.items[0])
  if (props.items.length + removed.value.length - Number(placeholder) > itemLimit) {
    return ElMessage.warning('恢复后将超过 500 行，请先整理现有明细')
  }
  if (placeholder) props.items.pop()
  const first = removed.value[0].index
  for (const { index, line } of removed.value) props.items.splice(index, 0, line)
  selected.value = []
  removed.value = []
  focusCell(first, 'materialName')
}
function checkLine(index:number) {
  const row = props.items[index]
  const issue = lineIssue(row)
  if (!issue) return true
  invalid.value = {row, field:issue[0]}
  ElMessage.warning('第 ' + (index + 1) + ' 行，' + issue[1])
  focusCell(index, issue[0])
  return false
}
function validate() {
  for (const [i,row] of props.items.entries()) {
    if (blankItem(row) && count.value) continue
    if (!checkLine(i)) return false
  }
  return count.value > 0
}
defineExpose({validate})
function advance(event:KeyboardEvent, i:number, field:Field) {
  if (event.isComposing || event.keyCode === 229 || event.repeat || event.ctrlKey || event.metaKey || event.altKey) return
  event.preventDefault()
  const next = fields.indexOf(field) + (event.shiftKey ? -1 : 1)
  if (fields[next]) focusCell(i,fields[next])
  else if (next < 0 && i > 0) focusCell(i-1,'price')
  else if (next >= fields.length && checkLine(i)) {
    if (i < props.items.length-1) focusCell(i+1,'materialName')
    else if (props.items.length < itemLimit) addLine()
  }
}
function pasteCells(event:ClipboardEvent) {
  const value = event.clipboardData?.getData('text/plain') || ''
  if (!value.includes('\t')) return
  event.preventDefault()
  buffer.value = value
  pasteOpen.value = true
}
function applyPaste() {
  try {
    const rows = clipboardItems(buffer.value)
    const first = appendPurchases(props.items, rows)
    selected.value = []
    pasteOpen.value = false
    ElMessage.success('已添加 ' + rows.length + ' 行，请核对金额')
    focusCell(first,'materialName')
  } catch(error) { pasteError.value = (error as Error).message }
}
</script>

<template>
  <div class="items-editor purchase-items" ref="container">
    <div class="table-toolbar">
      <strong>物资清单</strong>
      <el-button class="btn-add" @click="addLine"><el-icon><Plus/></el-icon>新增一行</el-button>
      <el-button @click="pasteOpen=true">粘贴明细</el-button>
      <el-button @click="$emit('upload')">导入 Excel</el-button>
      <el-button @click="$emit('download')">导出 Excel</el-button>
      <el-button v-if="selected.length" @click="remove(selected)">删除所选 ({{selected.length}})</el-button>
      <el-button v-if="removed.length" link @click="undoRemoval">撤销删除 ({{removed.length}})</el-button>
      <span class="items-total" aria-live="polite">{{count}} 项　计划合计 <b>{{money(total)}}</b> 元</span>
    </div>
    <datalist :id="categoryList">
      <option v-for="label in ['米面油','肉蛋禽','蔬菜','食材调料','零售商品','设备设施','其他']" :key="label" :value="label" />
    </datalist>
    <div class="grid-wrap">
      <table aria-label="物资清单">
        <thead><tr>
          <th class="check"><input type="checkbox" aria-label="选择所有物资" :checked="allSelected"
            :indeterminate="!!selected.length && !allSelected" @change="selected=allSelected ? [] : [...items]"></th>
          <th class="no">序号</th>
          <th v-for="field in fields" :key="field" :class="field">{{purchaseHeaders[field]}}</th>
          <th class="amount">计划金额(元)</th><th class="action">操作</th>
        </tr></thead>
        <tbody>
          <tr v-for="(row,i) in items" :key="i" :data-line="i"
              v-memo="[row, row.category, row.materialName, row.spec, row.unit, row.quantity, row.price,
                       selectedSet.has(row), invalid?.row===row ? invalid.field : '']">
            <td class="check"><input type="checkbox" :checked="selectedSet.has(row)" @change="toggleRow(row)" :aria-label="'选择第 '+(i+1)+' 行'"></td>
            <td class="no">{{i+1}}</td>
            <td v-for="field in fields" :key="field" :class="field">
              <label>
                <span>{{purchaseHeaders[field]}}</span>
                <input v-model="row[field]" :data-cell="field" :list="field==='category' ? categoryList : undefined"
                  :aria-label="'第 '+(i+1)+' 行'+purchaseHeaders[field]" :aria-invalid="invalid?.row===row && invalid.field===field"
                  :inputmode="field==='quantity' || field==='price' ? 'decimal' : 'text'"
                  :placeholder="field==='materialName' ? '填写物资名称' : field==='unit' ? '斤 / 件' : field==='spec' ? '选填' : ''"
                  autocomplete="off" @input="invalid=null" @paste="pasteCells" @keydown.enter="advance($event,i,field)">
              </label>
            </td>
            <td class="amount"><span>计划金额　</span>{{lineCents(row)==null ? '—' : money(lineCents(row)/100)}}</td>
            <td class="action"><button type="button" :aria-label="'删除第 '+(i+1)+' 行'" @click="remove([row])">删除</button></td>
          </tr>
        </tbody>
      </table>
    </div>
    <small>回车移到下一格，单价填完按回车继续下一行。可直接粘贴从 Excel 复制的六列明细。</small>
    <el-dialog v-model="pasteOpen" title="粘贴物资明细" width="min(650px,94vw)" append-to-body
      @opened="pasteArea?.focus()" @closed="buffer='';pasteError=''">
      <p>在 Excel 里按下方顺序复制六列，可含导出模板的表头。规格为空也要保留这一列。确认后追加到现有明细。</p>
      <p>{{ Object.values(purchaseHeaders).join('　') }}</p>
      <textarea ref="pasteArea" class="paste-area" v-model="buffer" aria-label="粘贴 Excel 明细" placeholder="在这里粘贴" rows="6" @input="pasteError=''" />
      <p role="alert" v-if="pasteError">{{pasteError}}</p>
      <template #footer>
        <el-button @click="pasteOpen=false">取消</el-button>
        <el-button type="primary" :disabled="!buffer.trim()" @click="applyPaste">添加到清单</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.purchase-items {line-height:1.5}
.purchase-items .table-toolbar {padding:0 0 8px;gap:8px}
strong {margin-right:6px;font-size:15px}
.items-total {font-variant-numeric:tabular-nums}
.grid-wrap {border:1px solid var(--line);border-radius:10px;overflow:auto;max-height:50vh;scroll-padding-top:40px}
table {width:100%;min-width:790px;table-layout:fixed;border-spacing:0}
th {position:sticky;top:0;background:var(--soft);font-weight:550;color:var(--muted);text-align:left;font-size:13px;padding:7px 6px}
td {padding:4px;border-top:1px solid var(--line);overflow-wrap:anywhere}
td span {display:none}
tbody tr:focus-within {background:#f3f3f5}
.check,.no,.action {width:38px;padding-inline:0;text-align:center}
.action {width:55px}
.amount,.price,.quantity {text-align:right;font-variant-numeric:tabular-nums;width:11.5%}
.amount {width:13%;padding-right:10px}
.unit {width:8%}
.materialName {width:17%}
.category {width:12%}
input:not([type=checkbox]),.paste-area {border:1px solid var(--border);border-radius:6px;width:100%;min-width:0;padding:5px 7px;height:32px;line-height:20px;background:white;color:var(--ink);text-align:inherit;scroll-margin-block:46px}
.paste-area {height:150px;resize:vertical;white-space:pre;overflow:auto}
input::placeholder,small {color:var(--muted)}
input[type=checkbox] {height:16px;width:16px;vertical-align:middle;cursor:pointer}
input[aria-invalid=true]:not([type=checkbox]),.paste-area:focus {border-color:var(--ink);outline:1px solid var(--ink)}
button:hover {text-decoration:underline}
small {display:block;font-size:12px;margin-top:6px}
@media print {
  .grid-wrap {overflow:visible;max-height:none}
  table {min-width:0;font-size:11px}
  th {position:static}
  tr {break-inside:avoid}
  .check,.action,.table-toolbar .el-button,small {display:none}
  input:not([type=checkbox]) {font-size:11px;padding:2px;border:0}
}
@media screen and (max-width:720px){
  .grid-wrap {overflow:visible;max-height:none;border:0}
  table,tbody {display:block;width:100%;min-width:0}
  thead,small {display:none}
  tr {display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:8px;border:1px solid var(--line);border-radius:12px;padding:10px;margin-bottom:10px}
  td,td[class] {width:auto;padding:0;border:0;text-align:left}
  td span {display:inline;color:var(--muted);font-size:13px}
  td.check,td.no {grid-row:1;grid-column:1}
  td.no {margin-left:30px;align-self:center}
  td.check {width:24px;align-self:center}
  td.action {grid-row:1;grid-column:2;text-align:right}
  td.action button {min-height:34px;padding:0 8px}
  td.amount {grid-column:1/-1;text-align:right}
  input:not([type=checkbox]) {height:40px;font-size:16px;margin-top:3px}
}
</style>
