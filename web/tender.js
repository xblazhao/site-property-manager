(() => {
  const C = window.WuyeConfig;
  const schema = C.schemas.tenders;
  schema.workflow = false;
  schema.fields = [C.project(), C.f('bucketPrice', '每桶垃圾处理费', 'number', { initial: 30 }),
    C.f('entries', '测算明细', 'tenderRows'), C.runtime.file('file', '物业运营招标测算表')];

  const column = (key, label, width = 80, color = '') => ({ key, label, width, color });
  const group = (label, color, children) => ({ label, color, children });
  const jobs = ['厨师', '帮厨', '保洁', '收银', '物业经理'];
  const gross = (name, key, color) => group(name + '毛利润\n（人数*日均消费*30天*' + (key === 'food' ? '上座率*' : '') + '毛利率）', color, [
    column(key + 'Spend', '日均消费(元)', 88), ...(key === 'food' ? [column('seatRate', '上座率(%)')] : []),
    column(key + 'Rate', '毛利率(%)'), column(key + 'Gross', '小计(元)')
  ]);
  const labor = (prefix, name, color, count) => group(name, color, [
    ...jobs.slice(0, count).flatMap((job, i) => [
      column(prefix + i, job + '人数', i === 4 ? 110 : 80), ...(i === 4 ? [column('subsidy', '物业经理兼职补贴', 135)] : []),
      column(prefix + i + 'Cost', job + '费用', i === 4 ? 110 : 80)
    ]), column(prefix + 'Count', '人数小计'), column(prefix + 'Cost', '费用小计')
  ]);
  const table = (key, title, columns) => {
    const fields = [column('month', '进场时间'), column('workers', '预计在场工人人数', 120), ...columns];
    const leaves = fields.flatMap(item => item.children
      ? item.children.map(c => ({ ...c, heading: item.label.split('\n')[0] + '/' + c.label }))
      : [{ ...item, heading: item.label.split('\n')[0] }]);
    return { key, title, fields, leaves, second: fields.flatMap(item => item.children?.map(c => ({ ...c, color: item.color })) || []) };
  };
  const tables = [
    table('income', '收入项', [gross('食堂', 'food', 'blue'), gross('超市', 'shop', 'orange'),
      column('income', '合计\n（食堂+超市）', 102, 'purple')]),
    table('laborCost', '工勤成本项', [
      group('费用单价', 'green', jobs.map((job, i) => column('price' + i, job))),
      labor('office', '项目部工勤成本', 'blue', 3), labor('living', '生活区工勤成本', 'orange', 5),
      group('整体工勤成本（项目部+生活区）', 'purple', [column('count', '人数合计', 120),column('laborCost', '费用合计', 120)])
    ]),
    table('otherCost', '其他成本项', [
      group('收银系统（毛利润/毛利率*0.003）', 'blue', [column('foodFee','食堂手续费'), column('shopFee','超市手续费'), column('fees','费用合计')]),
      group('垃圾清运及水电费', 'orange', [column('waste','垃圾清运费\n(在场人数/6*4*每桶处理费)', 172),
        column('drainage','排污清掏费用', 94), column('utilities','水电费'), column('services','费用合计')]),
      column('misc','杂项费用',80,'green'), column('otherCost','合计',80,'purple')
    ]),
    table('profit','利润项', [column('income','总毛利\n（食堂营业收入+超市营业收入）',212),
      column('cost','总支出\n（工勤成本支出+其他成本支出）',212),column('net','纯利润\n（总毛利-总支出）',126),
      column('coefficient','系数\n（0.xx）'),column('profit','总包方利润\n（纯利润*系数）',112)])
  ];

  const round = n => Math.round(n * 100) / 100;
  const num = v => Number(v) || 0;
  const format = value => value == null || value === '' ? '' : Number(value).toFixed(2);
  const limits = key => key === 'coefficient' ? 1 : key.endsWith('Rate') ? 100 : undefined;
  const valid = (key, value) => key === 'month' ? /^\d{4}-(0[1-9]|1[0-2])$/.test(value)
    : Number.isFinite(Number(value)) && value <= (limits(key) ?? Infinity);
  const { computed, ref, watch } = Vue;
  const { ElMessage } = ElementPlus;
  window.WuyeTender = {
    props: { form: Object, projects: { type: Array, default: () => [] }, readonly: Boolean, record: Object },
    setup(props) {
      const model = computed(() => props.readonly ? props.record || {} : props.form);
      if (!props.readonly) {
        const row = props.record || {};
        Object.assign(props.form, {
          entries: Array.isArray(row.entries) ? row.entries.map(x => ({ ...x })) : [],
          bucketPrice: row.bucketPrice ?? 30
        });
        for (const k of ['branch','projectName','location','contractWan','buildingArea','scale','startDate','endDate','contractDuration','workerAverage','peak','temporaryArea']) {
          if (row[k] != null) props.form[k] = row[k];
        }
        watch(() => props.form.projectId, id => {
          const p = props.projects.find(x => x.id === id);
          if (!p) return;
          const values = { ...p, projectName: p.name, contractWan: p.contractAmount == null ? '' : round(p.contractAmount / 10000) };
          for (const k of ['branch','projectName','location','contractWan','buildingArea','scale','startDate','endDate','contractDuration','workerAverage','peak','temporaryArea']) {
            if (!row.id || row.projectId !== id || props.form[k] == null) props.form[k] = values[k] ?? '';
          }
        }, { immediate:true });
      }
      const branches = computed(() => [...new Set(props.projects.map(p => p.branch).filter(Boolean))]);
      const choices = computed(() => props.projects.filter(p => !model.value.branch || p.branch === model.value.branch));
      const entries = computed(() => model.value.entries || []);
      const rows = entries;
      const selected = ref([]);
      const add = () => {
        const last = entries.value.at(-1)?.month;
        const first = String(model.value.startDate || '').slice(0,7);
        const start = last || (valid('month', first) ? first : new Date().toISOString().slice(0,7));
        const [y,m] = start.split('-').map(Number);
        entries.value.push({ month: last ? new Date(Date.UTC(y,m,1)).toISOString().slice(0,7) : start,
          workers: num(model.value.workerAverage), coefficient: 0 });
      };
      const remove = () => {
        if (!selected.value.length) return ElMessage.warning('请选择要删除的行');
        props.form.entries = entries.value.filter((_,i) => !selected.value.includes(i));
        selected.value = [];
      };
      const selectAll = checked => { selected.value = checked ? entries.value.map((_,i) => i) : []; };
      const download = t => {
        const blob = WuyeExcel.writeXlsx(t.title, t.leaves.map(c => c.heading), rows.value.map(r => t.leaves.map(c => r[c.key] ?? '')));
        const link = document.createElement('a');
        link.href = URL.createObjectURL(blob);
        link.download = t.title + '.xlsx';
        link.click();
        setTimeout(() => URL.revokeObjectURL(link.href), 2000);
      };
      const upload = async (event, t) => {
        const file = event.target.files[0];
        event.target.value = '';
        if (!file) return;
        try {
          const [headers, ...items] = await WuyeExcel.readSheet(file);
          const fields = t.leaves;
          if (!headers || fields.some(c => !headers.includes(c.heading))) throw new Error('请按本表导出的列名导入');
          const next = new Map(entries.value.map(r => [r.month, { ...r }]));
          const seen = new Set();
          for (const [i, item] of items.entries()) {
            const period = item[headers.indexOf('进场时间')];
            if (!period && !item.some(Boolean)) continue;
            if (seen.has(period)) throw new Error('表格中月份重复');
            seen.add(period);
            const entry = next.get(period) || {};
            for (const c of fields) {
              const value = item[headers.indexOf(c.heading)] ?? '';
              if (!valid(c.key, value)) throw new Error('第' + (i+2) + '行' + c.heading + '格式不正确');
              entry[c.key] = c.key === 'month' || value === '' ? value : Number(value);
            }
            next.set(period,entry);
          }
          props.form.entries = [...next.values()];
          selected.value = [];
          ElMessage.success('已导入 ' + seen.size + ' 行');
        } catch (e) { ElMessage.error(e.message); }
      };
      return { model, branches, choices, entries, tables, rows, selected, add, remove, selectAll, download, upload, format, limits };
    },
    template: `
    <section class="tender">
      <div class="tender-heading">
        <template v-if="readonly">{{ model.branch }} {{ model.projectName }}</template>
        <template v-else>
          <el-select v-model="model.branch" clearable filterable @change="model.projectId=''">
            <el-option v-for="name in branches" :key="name" :value="name" :label="name"/>
          </el-select>
          <el-form-item prop="projectId">
            <el-select v-model="model.projectId" clearable filterable>
              <el-option v-for="p in choices" :key="p.id" :value="p.id" :label="p.name"/>
            </el-select>
          </el-form-item>
        </template>
        物业运营招标测算
      </div>
      <fieldset class="tender-note" :disabled="readonly">
        <input v-model="model.projectName" aria-label="项目名称" style="width:300px">位于<input v-model="model.location" aria-label="位置" style="width:650px">，
        合同额<input v-model="model.contractWan" aria-label="合同额">万元， 建筑面积<input v-model="model.buildingArea" aria-label="建筑面积">平方米，
        项目类型<input v-model="model.scale" aria-label="项目类型">， 项目工期<input v-model="model.startDate" aria-label="开工日期" style="width:160px">-<input v-model="model.endDate" aria-label="竣工日期" style="width:160px">
        共计<input v-model="model.contractDuration" aria-label="工期">日历天， 项目预计平均劳动力<input v-model="model.workerAverage" aria-label="平均劳动力" style="width:100px">人，
        峰值预计<input v-model="model.peak" aria-label="峰值预计" style="width:100px">人， 临建面积<input v-model="model.temporaryArea" aria-label="临建面积" style="width:120px">平方米。
        根据项目相关情况，对后勤物业管理及其他降本创效情况进行测算，具体情况如下：
      </fieldset>
      <section v-for="t in tables" :key="t.key" class="tender-part" :class="'tender-' + t.key">
        <h3>{{ t.title }}<label v-if="t.key === 'otherCost'">每桶垃圾处理费：<input type="number" min="0" :disabled="readonly" v-model.number="model.bucketPrice"> 元</label></h3>
        <div class="table-toolbar">
          <template v-if="t.key === 'income' && !readonly">
            <el-button class="btn-add" @click="add"><i class="fas fa-plus"></i>新增</el-button>
            <el-button class="btn-delete" @click="remove"><i class="fas fa-trash"></i>删除</el-button>
          </template>
          <el-button class="btn-export" @click="download(t)"><i class="fas fa-file-export"></i>导出Excel</el-button>
          <template v-if="!readonly">
            <el-button class="btn-import" @click="$event.currentTarget.nextElementSibling.click()"><i class="fas fa-file-import"></i>导入Excel</el-button>
            <input type="file" hidden accept=".xlsx,.csv" @change="upload($event,t)">
          </template>
        </div>
        <div class="tender-scroll">
          <table :aria-label="t.title">
            <colgroup><col style="width:40px"><col v-for="c in t.leaves" :key="c.key" :style="{width:c.width+'px'}"></colgroup>
            <thead>
              <tr>
                <th :rowspan="t.second.length ? 2 : 1"><input type="checkbox" :disabled="readonly" :aria-label="'全选'+t.title" :checked="!!entries.length && selected.length===entries.length" @change="selectAll($event.target.checked)"></th>
                <th v-for="c in t.fields" :key="c.label" :class="c.color" :colspan="c.children?.length || 1" :rowspan="c.children || !t.second.length ? 1 : 2">{{ c.label }}</th>
              </tr>
              <tr v-if="t.second.length"><th v-for="c in t.second" :key="c.key" :class="c.color">{{ c.label }}</th></tr>
            </thead>
            <tbody>
              <tr v-for="(row,i) in rows" :key="i">
                <td><input type="checkbox" :aria-label="'选择第'+(i+1)+'行'" v-model="selected" :value="i" :disabled="readonly"></td>
                <td v-for="c in t.leaves" :key="c.key">
                  <input v-if="!readonly && (t.key==='income' || !['workers','month'].includes(c.key))" :type="c.key==='month' ? 'month' : 'number'"
                    :aria-label="c.heading" :max="limits(c.key)" step="any" v-model="entries[i][c.key]">
                  <template v-else>{{ c.key==='month' || c.key==='workers' ? row[c.key] : format(row[c.key]) }}</template>
                </td>
              </tr>
              <tr v-if="!rows.length && t.key==='profit'"><td :colspan="t.leaves.length+1" style="height:62px"></td></tr>
            </tbody>
            <tfoot><tr><td></td><td v-for="c in t.leaves" :key="c.key"></td></tr></tfoot>
          </table>
        </div>
      </section>
    </section>`
  };
})();
