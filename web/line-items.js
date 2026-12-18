(() => {
  const C = window.WuyeConfig;
  const definitions = {
    purchases: { category:'物资分类', materialName:'物资名称', spec:'规格型号', unit:'单位', quantity:'采购数量', price:'采购单价(元)', actualQuantity:'收货数量', actualPrice:'收货价格(元)' },
    salaryPayments: { employeeId:'姓名', attendanceDays:'考勤天数', grossSalary:'应发工资', actualSalary:'实发工资', remark:'备注' },
    staffAssessments: { inspector:'项目检查人', employeeId:'物业人员', position:'岗位', score:'分数' }
  };
  C.lineItems = (key, form, staff) => {
    const labels = definitions[key];
    const selected = Vue.ref([]);
    const del = () => {
      if (!selected.value.length) return ElementPlus.ElMessage.warning('请先选择明细');
      form.items = form.items.filter(line => !selected.value.includes(line));
      selected.value = [];
    };
    const download = () => {
      const data = form.items.map((line, index) => [index + 1, ...Object.keys(labels).map(k =>
        k === 'employeeId' ? staff.value.find(e => e.id === line.employeeId)?.name || line.employeeId : line[k] ?? '')]);
      const blob = window.WuyeExcel.writeXlsx('明细', ['序号', ...Object.values(labels)], data);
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
          const [head, ...body] = await window.WuyeExcel.readSheet(file);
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
                value = Number(value);
                if (!Number.isFinite(value) || value < 0) throw new Error('第 ' + (i+2) + ' 行的' + labels[k] + '无效');
              }
              line[k] = value;
            });
            if (!(key === 'purchases' ? line.materialName : line.employeeId)) throw new Error('请检查第 ' + (i+2) + ' 行和表头');
            return line;
          });
          form.items.push(...lines);
          ElementPlus.ElMessage.success('已导入 ' + lines.length + ' 条明细');
        } catch (error) { ElementPlus.ElMessage.error(error.message); }
      };
      input.click();
    };
    return { selected, del, download, upload };
  };
})();
