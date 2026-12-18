(() => {
  const { computed, reactive, ref } = Vue;
  const { ElMessage } = ElementPlus;
  const field = (key, title, type = 'number', width = 110) => ({ key, title, type, width });
  const text = (key, title, width) => field(key, title, 'text', width);
  const amount = (key, title, width) => field(key, title, 'number', width);
  const group = (title, ...children) => ({ title, children });
  const fees = [field('roomsFee','临建费'), field('utilities','水电费'), field('cleaning','卫生费用'), field('ac','空调费')];
  const calendar = [field('month', '进场时间','month',144), field('workers','预计在场工人人数','number',80)];
  const staff = ['厨师','帮厨','保洁','收银','物业经理'];
  const payroll = (prefix, jobs) => [
    ...jobs.flatMap((name, i) => [
      field(prefix + i, name + '人数'), ...(i === 4 ? [field('allowance', '物业经理兼职补贴')] : []),
      amount(prefix + 'Pay' + i, name + '费用')
    ]), amount(prefix + 'Count','人数小计'), amount(prefix + 'Total','费用小计')
  ];
  const sheets = {
    summary: ['项目全周期降本创效情况测算表', [
      group('类别', field('month','月份','month',144)),
      group('物业运营创效', amount('profit','利润分配'), amount('labor','管理人员工勤降本'), amount('targetProfit','小计')),
      group('分包费用收取', ...fees.map(c => amount(c.key,c.title)), amount('subcontractAmount','小计')),
      group('CI降本', amount('ciGap','对比目标成本降本'), amount('transfer','调拨降本'), amount('ciLayout','实际布设降本'), amount('ciSaving','小计')),
      group('安保降本', amount('guardGap','对比目标成本降本'), amount('guardLayout','实际布设降本'), amount('manager','物业经理兼任保安队长降本'), amount('securitySaving','小计')),
      amount('valueCreation','合计')
    ]],
    investment: ['初始成本', ['项目部','物业单位'].map((label,i) =>
      group(label, text('item'+i,'成本清单',280), field('cost'+i,'金额','number',140), text('note'+i,'备注',250)))],
    income: ['收入项', [...calendar,
      group('食堂毛利润\n（人数*日均消费*30天*上座率*毛利率）',field('meal','日均消费(元)'),field('seat','上座率(%)'),field('mealMargin','毛利率(%)'),amount('mealProfit','小计(元)')),
      group('超市毛利润\n（人数*日均消费*30天*毛利率）',field('market','日均消费(元)'),field('marketMargin','毛利率(%)'),amount('marketProfit','小计(元)')),
      amount('gross','合计\n（食堂+超市）')
    ]],
    staff: ['工勤成本支出', [...calendar, group('费用单价',...staff.map((name,i)=>field('price'+i,name))),
      group('项目部工勤成本', ...payroll('office',staff.slice(0,3))),
      group('生活区工勤成本', ...payroll('living',staff)),
      group('整体工勤成本（项目部+生活区）',amount('staffCount','人数合计'),amount('wages','费用合计'))
    ]],
    expenses: ['其他成本支出', [...calendar,
      group('收银系统（毛利润/毛利率*0.003）',amount('mealFee','食堂手续费'),amount('marketFee','超市手续费'),amount('cashier','费用合计')),
      group('垃圾清运及水电费',amount('waste','垃圾清运费\n(在场人数/6*4*每桶处理费)'),field('drain','排污清掏费用'),field('power','水电费'),amount('services','费用合计')),
      field('misc','杂项费用'),amount('other','合计')
    ]],
    profit: ['利润分配', [...calendar,amount('gross','总毛利\n（食堂营业收入+超市营业收入）'),amount('expense','总支出\n（工勤成本支出+其他成本支出）'),amount('net','纯利润\n（总毛利-总支出）'),field('ratio','系数（0.xx）'),amount('profit','总包方利润\n（纯利润*系数）'),field('labor','管理人员工勤降本')]],
    fees: ['分包费用收取', [field('month','月份','month',144),...fees]],
    units: ['分包费用测算表', [text('supplier','分包单位',180),field('rooms','房间数'),...fees.map(c =>
      group(c.title,field(c.key+'Rate','费用标准（元/月）'),field(c.key+'Months','使用月数（月）'),amount(c.key,'小计（元）'))),amount('total','合计（元）')]],
    ci: ['CI成本测算表', [field('index','序号','index',60),text('category','类别',70),text('item','列项或内容',90),text('material','主要材质',150),text('spec','尺寸'),text('process','制作、安装工艺要求',175),
      text('unit','单位',55),field('quantity','数量','number',60),field('beijing','北京区域'),field('other','京外区域'),field('demo','创优创示范'),field('large','大型特大型'),field('small','中小型'),field('newCost','新购金额'),field('transferCost','调拨金额')]],
    standards: ['岗位标准及职责', [text('phase','阶段名称',100),text('position','岗位类型',100),text('standard','岗位标准',300),text('duties','岗位职责',300),text('forbidden','禁止事项清单',300)]],
    guards: ['安保成本目标测算表', [text('phase','阶段名称'),text('position','岗位类型'),field('people','人数','number',85),
      field('begin','开始时间','month',144),field('end','截止时间','month',144),amount('duration','累计时间（月）',130),field('price','单价（元）'),amount('total','小计（元）')]]
  };
  const table = {
    props: ['sheet','rows','readonly','addable','monthly','totals'],
    emits: ['insert','remove','import'],
    setup(props, { emit }) {
      const checked = ref([]);
      const title = computed(() => sheets[props.sheet][0]);
      const groups = computed(() => sheets[props.sheet][1]);
      const grouped = computed(() => groups.value.some(c => c.children));
      const columns = computed(() => groups.value.flatMap(g => g.children
        ? g.children.map(c => ({ ...c, header: g.title.split('\n')[0] + '/' + c.title })) : [g]));
      const cell = (row, c) => row[c.key] ?? '';
      const exportSheet = () => {
        const blob = window.WuyeExcel.writeXlsx(title.value, columns.value.map(c => c.header || c.title),
          props.rows.map((row, i) => columns.value.map(c => c.type === 'index' ? i + 1 : cell(row, c))));
        const link = document.createElement('a');
        link.href = URL.createObjectURL(blob);
        link.download = title.value + '.xlsx';
        link.click();
        setTimeout(() => URL.revokeObjectURL(link.href), 1500);
      };
      const importSheet = async event => {
        const file = event.target.files?.[0];
        if (!file) return;
        event.target.value = '';
        try {
          const [header, ...body] = await window.WuyeExcel.readSheet(file);
          if (!body.length) throw new Error('没有可导入的明细');
          const matched = header.map(h => columns.value.find(c => (c.header || c.title) === h || c.key === h)
            || (columns.value.filter(c => c.title === h).length === 1 ? columns.value.find(c => c.title === h) : null));
          if (!matched.some(c => c && c.type !== 'index')) throw new Error('表头不匹配，请先导出当前表格作为模板');
          const seen = new Set();
          const items = body.map((line,i) => {
            const entry = {};
            matched.forEach((c,j) => {
              if (!c || c.type === 'index') return;
              const value = String(line[j] ?? '').trim();
              if (c.type === 'month' && value && !/^\d{4}-(0[1-9]|1[0-2])$/.test(value)) throw new Error('第 ' + (i + 2) + ' 行月份应为 YYYY-MM');
              if (c.type === 'number' && value !== '') {
                if (!Number.isFinite(Number(value))) throw new Error('第 ' + (i + 2) + ' 行金额或数量无效');
                entry[c.key] = Number(value);
              } else entry[c.key] = value;
            });
            if (props.monthly && (!entry.month || seen.has(entry.month))) throw new Error('月份缺失或重复，请检查第 ' + (i + 2) + ' 行');
            seen.add(entry.month);
            return entry;
          });
          emit('import', items);
          checked.value = [];
        } catch (e) { ElMessage.error(e.message); }
      };
      const remove = () => {
        if (!checked.value.length) return ElMessage.warning('请勾选明细');
        emit('remove', checked.value);
        checked.value = [];
      };
      return { title, groups, grouped, columns, checked, cell, remove, exportSheet, importSheet };
    },
    template: `
      <div class="planning-sheet" :class="'sheet-' + sheet">
        <div class="table-toolbar">
          <template v-if="addable && !readonly">
            <el-button class="btn-add" @click="$emit('insert')"><i class="fas fa-plus"></i>新增</el-button>
            <el-button class="btn-delete" @click="remove"><i class="fas fa-trash"></i>删除</el-button>
          </template>
          <el-button class="btn-export" @click="exportSheet"><i class="fas fa-file-export"></i>导出Excel</el-button>
          <el-button v-if="!readonly" class="btn-import" @click="$refs.file.click()"><i class="fas fa-file-import"></i>导入Excel</el-button>
          <input ref="file" type="file" accept=".xlsx,.csv" hidden @change="importSheet">
        </div>
        <div class="planning-scroll">
          <table :aria-label="title" :class="{ compact: sheet === 'summary' && !rows.length }">
            <colgroup>
              <col v-if="addable && !readonly" style="width:40px">
              <col v-for="c in columns" :key="c.key" :style="{width:sheet === 'summary' && !rows.length ? '' : c.width + 'px'}">
            </colgroup>
            <thead>
              <tr>
                <th v-if="addable && !readonly" :rowspan="grouped ? 2 : 1"><input type="checkbox" aria-label="全选" :checked="rows.length > 0 && checked.length === rows.length" @change="checked = $event.target.checked ? rows.map((_,i) => i) : []"></th>
                <th v-for="(g,i) in groups" :key="i" :colspan="g.children?.length || 1" :rowspan="g.children || !grouped ? 1 : 2">
                  <input v-if="sheet === 'investment'" v-model="totals['party'+i]" :readonly="readonly" :aria-label="g.title">
                  <span v-else>{{ g.title }}</span>
                </th>
              </tr>
              <tr v-if="grouped"><template v-for="g in groups"><th v-for="c in g.children" :key="c.key">{{ c.title }}</th></template></tr>
            </thead>
            <tbody>
              <tr v-if="sheet === 'ci'"><th class="ci-section" :colspan="columns.length">一、工地外貌</th></tr>
              <tr v-for="(row,i) in rows" :key="i">
                <td v-if="addable && !readonly"><input v-model="checked" type="checkbox" :value="i" :aria-label="'选择第'+(i+1)+'行'"></td>
                <td v-for="c in columns" :key="c.key">
                  <span v-if="c.type === 'index'">{{ i + 1 }}</span>
                  <span v-else-if="readonly">{{ cell(row,c) }}</span>
                  <input v-else v-model="row[c.key]" :type="c.type" :aria-label="(c.header || c.title) + ' 第' + (i+1) + '行'" step="any">
                </td>
              </tr>
              <tr v-if="sheet === 'standards' && !rows.length"><td :colspan="columns.length" style="height:45px"></td></tr>
              <template v-if="sheet === 'investment'">
                <tr v-for="(label,k) in ['合计','成本占比']" :key="label">
                  <td v-if="!readonly"></td>
                  <template v-for="i in [0,1]">
                    <td>{{ label }}</td><td><input type="number" step="any" :aria-label="groups[i].title + label" :readonly="readonly" v-model="totals['cost'+i+'_'+k]"></td><td></td>
                  </template>
                </tr>
              </template>
            </tbody>
          </table>
        </div>
      </div>
    `
  };
  const tabs = ['汇总表','物业运营策划','分包费用收取策划','CI策划','安保策划'];
  const totals = { targetProfit:'物业运营创效', subcontractAmount:'分包费用收取', ciSaving:'CI降本', securitySaving:'安保降本', valueCreation:'全周期降本创效' };
  const feeRules = [
    ['临建使用费','临建使用费单价≥生活区新建临建成本÷24÷宿舍房间总数+租地成本(若有)（北京地区上浮50%）(租地成本=月土地租金/宿舍房间总数)','北京区域：1000-1700；京外收费约为：300-1000','**元/间/月'],
    ['水费','现行水费9.5元','10.5','≥10.5 元/吨'],
    ['电费','现行电价0.95-1.1元','1.2-1.5','≥1.2 元/度']
  ];
  const projectFields = { name:'contractName', location:'location', amount:'contractAmount', area:'buildingArea',
    scale:'scale', start:'startDate', end:'endDate', days:'contractDuration', average:'workerAverage', peak:'workerPeak', temporary:'temporaryArea' };
  window.WuyePlanning = {
    name: 'WuyePlanning',
    components: { PlanSheet: table },
    props: { form: Object, record: Object, projects: { type:Array, default:()=>[] }, suppliers: { type:Array, default:()=>[] }, readonly: Boolean },
    setup(props) {
      const active = ref(0);
      const form = props.form;
      const source = props.record?.planning || form.planning;
      const plan = reactive({
        monthly: [], investment:[{}], ci:[{}], units:[], standards:[], guards:[], share:0,
        cost0_0:0, cost0_1:0, cost1_0:0, cost1_1:0,
        ...(source ? JSON.parse(JSON.stringify(source)) : {})
      });
      const project = computed(() => props.projects.find(p => p.id === form.projectId));
      const parent = p => p?.branch || p?.parentName || p?.companyName || '';
      const branch = ref(parent(project.value));
      const branches = computed(() => [...new Set(props.projects.map(parent).filter(Boolean))]);
      const options = computed(() => props.projects.filter(row => !branch.value || branch.value === parent(row)));
      const selectProject = () => {
        const row = project.value || {};
        branch.value = parent(row) || branch.value;
        Object.entries(projectFields).forEach(([key, sourceKey]) => {
          const v = row[sourceKey];
          plan[key] = key === 'amount' && v != null ? Number(v) / 10000 : v ?? '';
        });
        plan.name ||= row.name || '';
        if (row.name) form.title = row.name + '后勤物业管理专项策划方案';
      };
      const changeBranch = () => {
        if (!options.value.includes(project.value)) { form.projectId = ''; selectProject(); }
      };
      if (!props.readonly) {
        if (!source && project.value) {
          const oldTitle = form.title;
          selectProject();
          if (oldTitle) form.title = oldTitle;
        }
        form.planning = plan;
        form.planType ||= '全周期运营策划';
        form.content ||= '后勤物业管理专项策划方案';
        for (const key in totals) form[key] ??= 0;
      }
      const validateDates = (_rule, value, done) => {
        if (plan.start && plan.end && plan.start > plan.end) return done(new Error('项目结束日期不能早于开始日期'));
        const labels = plan.monthly.map(row => row.month);
        if (labels.some(month => !month) || new Set(labels).size !== labels.length) return done(new Error('请填写不重复的月份'));
        return done();
      };
      const monthly = ['summary','income','staff','expenses','profit','fees'];
      const sheetProps = sheet => ({
        sheet, rows: monthly.includes(sheet) ? plan.monthly : plan[sheet], totals:plan,
        readonly:props.readonly, monthly:monthly.includes(sheet), addable:['investment','units','guards'].includes(sheet)
      });
      const insert = sheet => {
        if (sheet !== 'monthly') { plan[sheet].push({}); return; }
        const last = plan.monthly.at(-1)?.month;
        const seed = /^\d{4}-(0[1-9]|1[0-2])/.test(plan.start) ? plan.start : new Date().toISOString();
        const date = new Date((last || seed.slice(0,7)) + '-01T00:00:00Z');
        if (last) date.setUTCMonth(date.getUTCMonth() + 1);
        if (Number.isNaN(date.valueOf()) || date.getUTCFullYear() > 9999) return ElMessage.warning('请选择有效月份');
        plan.monthly.push({month:date.toISOString().slice(0,7)});
      };
      const remove = (sheet, indices) => { plan[sheet] = plan[sheet].filter((_,i) => !indices.includes(i)); };
      const merge = (sheet, rows) => {
        if (monthly.includes(sheet)) {
          const existing = new Map(plan.monthly.map(row => [row.month,row]));
          rows.forEach(row => existing.set(row.month,{...existing.get(row.month), ...row}));
          plan.monthly = [...existing.values()].sort((a,b)=>String(a.month).localeCompare(b.month));
        } else {
          if (plan[sheet].length === 1 && !Object.keys(plan[sheet][0]).length) plan[sheet].pop();
          plan[sheet].push(...rows);
        }
        ElMessage.success('已导入 ' + rows.length + ' 条明细');
      };
      return { plan, active, tabs, branch, branches, options, selectProject, changeBranch, totals, feeRules, sheetProps,
        insert, remove, merge, validateDates, rules: [{required:true,message:'请选择项目',trigger:'change'}, {validator:validateDates,trigger:'submit'}] };
    },
    template: `
      <section class="planning" :class="{ 'is-readonly': readonly }">
        <div class="planning-head">
          <el-form-item v-if="!readonly" prop="projectId" label-width="0" :rules="rules" class="planning-project">
            <el-select v-model="branch" aria-label="分公司" filterable clearable placeholder="请选择" @change="changeBranch" class="planning-branch">
              <el-option v-for="item in branches" :key="item" :value="item" :label="item" />
            </el-select>
            <el-select v-model="form.projectId" aria-label="项目" filterable placeholder="请选择" @change="selectProject" class="planning-name">
              <el-option v-for="item in options" :key="item.id" :value="item.id" :label="item.name" />
            </el-select>
          </el-form-item>
          <span v-else>{{ form.title }}</span><span v-if="!readonly">后勤物业管理专项策划方案</span>
        </div>
        <fieldset class="planning-description" :disabled="readonly">
          <input v-model="plan.name" aria-label="项目合同名称" style="width:450px">位于<input v-model="plan.location" aria-label="项目位置" style="width:650px">，合同额
          <input v-model="plan.amount" aria-label="合同额" class="w140">万元，建筑面积
          <input v-model="plan.area" aria-label="建筑面积" class="w140">平方米，项目类型
          <input v-model="plan.scale" aria-label="项目类型">（特大型、大型、中型、小型），项目工期
          <input v-model="plan.start" type="date" aria-label="项目开始日期" class="w140" :class="{empty: !plan.start}">-
          <input v-model="plan.end" type="date" aria-label="项目结束日期" class="w140" :class="{empty: !plan.end}">，共计
          <input v-model="plan.days" aria-label="合同工期">日历天，项目预计平均劳动力
          <input v-model="plan.average" aria-label="项目预计平均劳动力">人，峰值预计
          <input v-model="plan.peak" aria-label="峰值人数">人，临建面积
          <input v-model="plan.temporary" aria-label="临建面积" style="width:120px">平方米，
          <el-select v-model="form.livingArea" :disabled="readonly" aria-label="是否有生活区" placeholder="请选择">
            <el-option label="有" value="是"/><el-option label="没有" value="否"/>
          </el-select>生活区，
          <el-select v-model="form.hasProperty" :disabled="readonly" aria-label="是否有物业单位" placeholder="请选择">
            <el-option label="有" value="是"/><el-option label="没有" value="否"/>
          </el-select>物业单位。 项目
          <template v-for="(name,i) in ['物业单位','CI单位','安保单位']" :key="name">{{ name }}是
            <el-select v-model="plan['supplier'+i]" :disabled="readonly" :aria-label="name" placeholder="请选择" filterable allow-create default-first-option class="planning-supplier">
              <el-option v-for="item in suppliers || []" :key="item.id" :label="item.name" :value="item.name" />
            </el-select>，
          </template>
          根据项目相关情况，对后勤物业管理及其他降本创效情况进行测算，具体情况如下：
        </fieldset>
        <div class="planning-tabs" role="tablist">
          <button v-for="(tab,index) in tabs" :key="tab" type="button" role="tab" :aria-selected="active === index" @click="active = index">{{ tab }}</button>
        </div>
        <div v-if="active === 0" class="planning-body">
          <h4>项目全周期降本创效情况测算表</h4>
          <plan-sheet v-bind="sheetProps('summary')" @import="merge('summary',$event)" />
          <div v-if="!readonly" class="table-toolbar planning-add">
            <el-button class="btn-add" @click="insert('monthly')"><i class="fas fa-plus"></i>新增月份</el-button>
            <el-button v-if="plan.monthly.length" class="btn-delete" @click="plan.monthly.pop()"><i class="fas fa-trash"></i>删除末月</el-button>
          </div>
          <div class="planning-totals">
            <label v-for="(label,key) in totals" :key="key">{{ label }}（元）<input v-model="form[key]" type="number" step="any" :readonly="readonly"></label>
          </div>
          <label class="planning-content">方案内容<textarea v-model="form.content" :readonly="readonly" rows="3"></textarea></label>
        </div>
        <div v-else-if="active === 1" class="planning-body">
          <h3>一、初始成本及利润分配比例</h3>
          <p>项目与物业单位根据双方投入的成本占比，测算相应利润分配比例。项目部投入的成本包括<input v-model="plan.projectCost" :readonly="readonly" aria-label="项目部投入" style="width:800px">等。物业单位投入的成本包括<input v-model="plan.supplierCost" :readonly="readonly" aria-label="物业单位投入" style="width:500px">等。根据双方投入成本占比，约定
            <input v-model="plan.party0" :readonly="readonly" aria-label="甲方名称" style="width:300px">与<input v-model="plan.party1" :readonly="readonly" aria-label="乙方名称" style="width:300px">公司，物业单位按
            <input v-model="plan.share" :readonly="readonly" type="number" step="any" aria-label="物业单位利润分配比例" style="width:100px">%分配利润。</p>
          <plan-sheet v-bind="sheetProps('investment')" @insert="insert('investment')" @remove="remove('investment',$event)" @import="merge('investment',$event)" />
          <template v-for="(key,i) in ['income','staff','expenses','profit']" :key="key">
            <h3>{{ ['二、收入项','三、工勤成本支出','四、其他成本支出','五、利润分配'][i] }}</h3>
            <plan-sheet v-bind="sheetProps(key)" @import="merge(key,$event)" />
          </template>
          <el-button v-if="!readonly" class="btn-add" @click="insert('monthly')"><i class="fas fa-plus"></i>新增月份</el-button>
        </div>
        <div v-else-if="active === 2" class="planning-body">
          <h3>一、分包费用收取原则</h3>
          <div class="planning-scroll">
            <table class="planning-rules" aria-label="分包费用收取原则">
              <colgroup><col v-for="(width,i) in [100,100,100,100,180,120,100,103,120,100]" :key="i" :style="{width:width+'px'}"></colgroup>
              <thead><tr><th v-for="head in ['类别','劳务分包','专业分包','物业分包','设备分包\\n（塔司、电梯司机）','设备分包\\n（其他）','甲指/\\n直分包','费用计算方式','收费区间','单价\\n（元）']" :key="head">{{ head }}</th></tr></thead>
              <tbody><tr v-for="rule in feeRules" :key="rule[0]">
                <td>{{ rule[0] }}</td><td>不收费（限额）</td><td>收费</td><td>收费</td><td>不收费（限额）</td><td>收费</td><td>收费</td>
                <td>{{ rule[1] }}</td><td>{{ rule[2] }}</td><td>{{ rule[3] }}</td>
              </tr></tbody>
            </table>
          </div>
          <h3>二、分包费用收取</h3>
          <plan-sheet v-bind="sheetProps('fees')" @import="merge('fees',$event)" />
          <el-button v-if="!readonly" class="btn-add" @click="insert('monthly')">新增月份</el-button>
          <h3>三、分包费用测算表</h3>
          <plan-sheet v-bind="sheetProps('units')" @insert="insert('units')" @remove="remove('units',$event)" @import="merge('units',$event)" />
        </div>
        <div v-else-if="active === 3" class="planning-body">
          <h3>一、CI对比目标成本降本</h3>
          <p>项目CI目标成本 <input v-model="plan.ciTarget" aria-label="CI目标成本" :readonly="readonly">元(与商务目标成本一致)，策划清单成本 <input v-model="plan.ciPlan" aria-label="策划清单成本" :readonly="readonly">元，累计策划降本金额 <input v-model="plan.ciGap" aria-label="CI累计策划降本金额" :readonly="readonly">元。</p>
          <h3>二、CI物资调拨降本</h3>
          <p>从分公司CI大件物资调拨平台调拨使用 <input class="planning-wide" aria-label="调拨物资" v-model="plan.transferItems" :readonly="readonly">，累计金额 <input v-model="plan.transfer" aria-label="调拨累计金额" :readonly="readonly">元。</p>
          <h3>三、CI实际布设降本</h3>
          <p>根据现场施工情况，对于 <input class="planning-wide" aria-label="减配布设项" v-model="plan.ciItems" :readonly="readonly">项等进行减配布设，累计降本金额 <input v-model="plan.ciLayout" aria-label="布设累计降本金额" :readonly="readonly">元。</p>
          <h3>四、CI成本测算表</h3>
          <plan-sheet v-bind="sheetProps('ci')" @import="merge('ci',$event)" />
          <el-button v-if="!readonly" class="btn-add" @click="insert('ci')">新增</el-button>
        </div>
        <div v-else class="planning-body">
          <h3>一、安保对比目标成本降本</h3>
          <p>项目安保目标成本<input v-model="plan.guardTarget" :readonly="readonly" aria-label="安保目标成本">元(与商务目标成本一致)，策划安保成本<input v-model="plan.guardPlan" :readonly="readonly" aria-label="策划安保成本">元，缩减岗位<input v-model="plan.reduced" :readonly="readonly" aria-label="缩减岗位数">个，累计策划降本金额<input v-model="plan.guardGap" :readonly="readonly" aria-label="安保累计降本金额">元。</p>
          <h3>二、实际设置降本</h3>
          <p>结合项目临建布设，优化项目安保岗位设置布局，采用门禁或其他方式代替传统安保岗位，降低安保岗位成本<input v-model="plan.accessSaving" :readonly="readonly" aria-label="门禁降本">元；根据现场施工进度动态调整安保岗位，及时压缩现场安保岗位<input v-model="plan.guardCount" :readonly="readonly" aria-label="现场安保岗位数">个、安保人员<input v-model="plan.personCount" :readonly="readonly" aria-label="安保人数">个，降低安保成本<input v-model="plan.guardLayout" :readonly="readonly" aria-label="安保降本">元。物业经理兼任保安队长，降低安保成本<input v-model="plan.manager" :readonly="readonly" aria-label="物业经理兼任保安队长降本">元。</p>
          <h3>三、安保策划清单</h3>
          <p>1.岗位标准及职责：</p>
          <plan-sheet v-bind="sheetProps('standards')" @import="merge('standards',$event)" />
          <el-button v-if="!readonly" class="btn-add" @click="insert('standards')">新增</el-button>
          <p>2.安保成本目标测算表：</p>
          <plan-sheet v-bind="sheetProps('guards')" @insert="insert('guards')" @remove="remove('guards',$event)" @import="merge('guards',$event)" />
        </div>
      </section>
    `
  };
})();
