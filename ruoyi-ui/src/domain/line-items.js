import { purchaseHeaders, appendPurchases, blankItem, lineIssue } from './purchaseEntry'
import { C } from './config.js'
import * as Vue from 'vue'
import * as Excel from '@/utils/excel'
import { ElMessage } from 'element-plus'

const definitions = {
  purchases: purchaseHeaders,
  salaryPayments: { employeeId:'姓名', attendanceDays:'考勤天数', grossSalary:'应发工资', actualSalary:'实发工资', remark:'备注' },
};
C.lineItems = (key, form, staff) => {
  const labels = definitions[key];
  const selected = Vue.ref([]);
  const del = () => {
    if (!selected.value.length) return ElMessage.warning('请先选择明细');
    form.items = form.items.filter(line => !selected.value.includes(line));
    selected.value = [];
  };
  const download = () => {
    const rows = key === 'purchases' ? form.items.filter(row => !blankItem(row)) : form.items;
    const data = rows.map((line, index) => [index + 1, ...Object.keys(labels).map(k =>
      k === 'employeeId' ? staff.value.find(e => e.id === line.employeeId)?.name || line.employeeId : line[k] ?? '')]);
    const blob = Excel.writeXlsx('明细', ['序号', ...Object.values(labels)], data);
    const link = document.createElement('a');
    link.href = URL.createObjectURL(blob);
    link.download = C.schemas[key].title + '明细.xlsx';
    link.click();
    setTimeout(() => URL.revokeObjectURL(link.href), 1500);
  };
  const upload = () => {
    const input = document.createElement('input');
    input.type = 'file';
    input.accept = '.xlsx,.csv';
    input.onchange = async () => {
      const file = input.files[0];
      if (!file) return;
      try {
        const [head, ...body] = await Excel.readSheet(file);
        if (!body.length) throw new Error('没有可导入的明细');
        const fields = head.map(h => Object.keys(labels).find(k => labels[k] === h || k === h));
        const lines = body.map((row,i) => {
          const line = {};
          fields.forEach((k,j) => {
            if (!k || row[j] == null || row[j] === '') return;
            let value = String(row[j]).trim();
            if (k === 'employeeId') {
              const matches = staff.value.filter(e => e.id === value || e.name === value);
              if (matches.length !== 1) throw new Error('第 ' + (i+2) + ' 行未匹配到唯一的本项目人员');
              value = matches[0].id;
            } else if (['score','attendanceDays','grossSalary','actualSalary','quantity','price','actualQuantity','actualPrice'].includes(k)) {
              if (key === 'purchases' && !/^\d{1,10}(\.\d{1,3})?$/.test(value)) throw new Error('第 ' + (i+2) + ' 行的' + labels[k] + '格式不正确');
              value = Number(value);
              if (!Number.isFinite(value) || value < 0) throw new Error('第 ' + (i+2) + ' 行的' + labels[k] + '无效');
            }
            line[k] = value;
          });
          if (!(key === 'purchases' ? line.materialName : line.employeeId)) throw new Error('请检查第 ' + (i+2) + ' 行和表头');
          if (key === 'purchases') {
            const issue = lineIssue(line)
            if (issue) throw new Error('第 ' + (i+2) + ' 行，' + issue[1])
          }
          return line;
        });
        if (key === 'purchases') appendPurchases(form.items, lines)
        else form.items.push(...lines)
        ElMessage.success('已导入 ' + lines.length + ' 条明细');
      } catch (error) { ElMessage.error(error.message); }
    };
    input.click();
  };
  return { selected, del, download, upload };
};
