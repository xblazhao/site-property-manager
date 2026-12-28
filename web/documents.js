(() => {
  const { computed, watch, watchEffect } = Vue;
  const round = amount => Math.round((amount + Number.EPSILON) * 100) / 100;
  const isAmount = value => value !== undefined && value !== null && value !== '';
  const reports = {
    responsibilities: [
      ['一','物业运营增收','targetIncome',['工人食堂、超市利润上缴','后勤人工费节约']],
      ['二','后勤降本创效','targetCost',['空调使用费收取','卫生费收取','临建使用费收取','水电费收取','CI 费用节约','安保费用节约']],
      ['三','其它','otherSaving',[]]
    ],
    profitDistributions: [
      [['projectId','项目名称'],['location','工程地点'],['period','开竣工时间']],
      [['unitName','物业单位'],['cycle','服务周期'],['companyRatio','分配比例']],
      [['accountName','账户名称'],['bank','开户行'],['accountNo','基本存款账户']],
      [['openedAt','开户时间'],['creator','制单盾保管人'],['reviewer','审核盾保管人']],
      [['canteenIncome','食堂收入（元）'],['marketIncome','超市收入（元）'],['cashIncome','现金收入（元）']],
      [['canteenExpense','食堂支出（元）'],['marketExpense','超市支出（元）'],['laborCost','人工成本（元）']],
      [['utilityCost','水电费（元）'],['wasteCost','垃圾清运费（元）'],['miscCost','杂项费（元）']],
      [['canteenMargin','食堂毛利率'],['marketMargin','超市毛利率'],['canteenStock','食堂库存（元）']],
      [['marketStock','超市库存（元）'],['deduction','扣费（手续费等）（元）'],['interest','结息（元）']],
      [['income','总收入（元）'],['cost','总支出（元）'],['profit','净利润（元）']],
      [['distributionAmount','项目可分配利润（元）'],['propertyAmount','物业单位可分配利润（元）']]
    ]
  };
  window.WuyeDocument = {
    props: ['module','form','record','projects','accounts','readonly'],
    setup(props) {
      const { module,form,record,readonly } = props;
      const project = computed(() => props.projects?.find(p => p.id === form.projectId) || {});
      const isProfit = module === 'profitDistributions';
      const layout = reports[module];
      const groups = computed(() => form.targets || {});
      const sum = fields => round(fields.reduce((total,field) => total + Number(form[field] || 0),0));
      if (!readonly) {
        for (const [key,value] of Object.entries(record || {})) {
          if (['partyA','partyB','temporaryArea','period','cycle','start','end','location','year','unitName','accountName','bank','accountNo','openedAt','creator','reviewer','canteenMargin','marketMargin','name'].includes(key)) form[key] = value;
        }
        watch(() => form.projectId, (id,old) => {
          const p = project.value;
          if (!p.id) return;
          if (!old && record?.id) return;
          form.location = p.location;
          form.period = [p.startDate,p.endDate].filter(Boolean).join(' 至 ');
          form.cycle = p.contractDuration;
          if (isProfit) {
            const accounts = (props.accounts || []).filter(a => a.projectId === id);
            const account = accounts.length === 1 ? accounts[0] : null;
            for (const key of ['accountName','bank','accountNo','openedAt','creator','reviewer']) {
              form[key] = account?.[key] ?? '';
            }
          } else {
            form.partyA = p.branch;
            form.partyB = p.name;
          }
        }, {immediate:true});
        if (isProfit) {
          watchEffect(() => {
            const income = ['canteenIncome','marketIncome','cashIncome','interest'];
            const expense = ['canteenExpense','marketExpense','laborCost','utilityCost','wasteCost','miscCost','deduction'];
            if (!record?.id || [...income,...expense,'canteenStock','marketStock'].some(k => isAmount(form[k]))) {
              form.income = sum(income);
              form.cost = sum(expense);
              form.profit = round(form.income - form.cost + sum(['canteenStock','marketStock']));
            }
            form.distributionAmount = round(Number(form.profit || 0) * Number(form.companyRatio || 0) / 100);
            form.propertyAmount = round(Number(form.profit || 0) - form.distributionAmount);
          });
        } else {
          form.year ||= new Date().getFullYear();
          form.name ||= '项目后勤物业管理专项目标责任书';
          form.targets = {};
          for (const [,,key,labels] of layout) {
            const lines = record?.targets?.[key] || labels.map(name => ({name}));
            form.targets[key] = lines.map(line => ({ ...line }));
            if (!record?.targets && record?.[key]) {
              if (!lines.length) form.targets[key].push({name:'其它'});
              form.targets[key][0].value = record[key];
            }
          }
          form.stretchTargets = { ...record?.stretchTargets };
          for (const key of ['targetIncome','targetCost','otherSaving','targetProfit']) form[key] = record?.[key];
        }
      }
      return { isProfit,layout,groups,project };
    },
    template:`
      <section v-if="isProfit" class="business-paper distribution">
        <h2>利润分配表</h2>
        <div class="paper-scroll"><table>
          <colgroup><template v-for="i in 3" :key="i"><col style="width:14%"><col></template></colgroup>
          <template v-for="(row,i) in layout" :key="i">
            <tr v-if="[0,2,4].includes(i)"><th colspan="6" class="paper-section">{{ i===0 ? '一、项目基本信息' : i===2 ? '二、共管账户信息' : '三、物业运营情况' }}</th></tr>
            <tr>
              <template v-for="[key,label] in row" :key="key">
                <th>{{ label }}</th>
                <td :colspan="key==='propertyAmount' ? 3 : 1">
                  <span v-if="readonly">{{ key === 'projectId' ? project.name : form[key] }}</span>
                  <el-form-item v-else-if="key==='projectId'" prop="projectId" label-width="0">
                    <el-select filterable v-model="form.projectId" aria-label="项目名称"><el-option v-for="p in projects" :key="p.id" :label="p.name" :value="p.id"/></el-select>
                  </el-form-item>
                  <input v-else-if="i>=4 || key==='companyRatio'" v-model.number="form[key]" type="number" step="any" :aria-label="label" :readonly="i>=9" :placeholder="i>=9 ? '' : '请输入'">
                  <input v-else v-model="form[key]" :aria-label="label">
                </td>
              </template>
            </tr>
          </template>
        </table></div>
      </section>
      <section v-else class="business-paper responsibility">
        <el-form-item v-if="!readonly" prop="projectId" label-width="0">
          <select v-model="form.projectId" aria-label="项目名称"><option value="">请选择</option><option v-for="p in projects" :key="p.id" :value="p.id">{{p.name}}</option></select>
        </el-form-item>
        <h2>项目后勤物业管理专项目标责任书</h2>
        <p><label>甲方：<input v-model="form.partyA" :readonly="readonly"></label></p>
        <p><label>乙方：<input v-model="form.partyB" :readonly="readonly"></label></p>
        <p>为全面落实分公司{{ form.year }}年度价值创造目标任务，进一步加强项目后勤物业管理，合理压降后勤运营成本，挖掘创效空间，赋能公司发展主业，结合项目实际情况，甲方与乙方签订《项目后勤物业管理专项目标责任书》。</p>
        <h3>(一)项目概况</h3>
        <div class="paper-scroll"><table>
          <tr><th>项目名称</th><th>工程地点</th><th>建筑面积（㎡）</th></tr>
          <tr><td>{{ project.name }}</td><td>{{ form.location }}</td><td>{{ project.buildingArea }}</td></tr>
          <tr><th>项目规模</th><th>开竣工日期</th><th>临建面积（㎡）</th></tr>
          <tr><td>{{project.scale}}</td><td><input v-model="form.period" :readonly="readonly" aria-label="开竣工日期"></td><td><input v-model="form.temporaryArea" type="number" :readonly="readonly" aria-label="临建面积"></td></tr>
          <tr><th>预计月平均在场劳动力人数</th><th>物业单位名称</th><th>物业运营模式</th></tr>
          <tr><td>{{project.workerAverage}}</td><td><input v-model="form.unitName" :readonly="readonly" aria-label="物业单位名称"></td><td>{{ project.mode }}</td></tr>
        </table></div>
        <h3>（二）考核指标</h3>
        <div class="paper-scroll"><table>
          <tr><th width="7%">序号</th><th width="26%">名称</th><th>控制目标（A 值）<br>=测算物业利润上缴值（元）</th><th>争取目标（B 值）<br>=A值*(1+5%)（元）</th><th width="8%">操作</th></tr>
          <template v-for="[index,title,key] in layout" :key="key">
            <tr><td>{{index}}</td><td colspan="4" class="target-group">{{title}} <el-button v-if="!readonly && index==='三'" link type="primary" @click="groups[key].push({name:''})">添加行</el-button></td></tr>
            <tr v-for="(line,i) in groups[key]" :key="i">
              <td>{{i+1}}</td><td><input v-if="index==='三' && !readonly" v-model="line.name" aria-label="名称"><span v-else>{{line.name}}</span></td>
              <td><input type="number" step="any" v-model.number="line.value" :readonly="readonly" :aria-label="line.name + '控制目标'"></td><td><input type="number" step="any" v-model.number="line.stretch" :readonly="readonly" :aria-label="line.name + '争取目标'"></td>
              <td><el-button v-if="index==='三' && !readonly" link type="danger" @click="groups[key].splice(i,1)">删除</el-button></td>
            </tr>
            <tr><td colspan="2">合计</td><td><input type="number" v-model.number="form[key]" :readonly="readonly" :aria-label="title+'合计'"></td><td><input v-if="form.stretchTargets" type="number" v-model.number="form.stretchTargets[key]" :readonly="readonly" :aria-label="title+'争取合计'"></td><td></td></tr>
          </template>
          <tr><th colspan="2">总计</th><td><input type="number" v-model.number="form.targetProfit" :readonly="readonly" aria-label="控制总计"></td><td><input v-if="form.stretchTargets" type="number" v-model.number="form.stretchTargets.total" :readonly="readonly" aria-label="争取总计"></td><td></td></tr>
        </table></div>
        <h3>（三）考核期限</h3>
        <p>考核期限：<input type="date" v-model="form.start" :readonly="readonly" aria-label="考核开始时间"> 至 <input type="date" v-model="form.end" :readonly="readonly" aria-label="考核结束时间"></p>
        <h3>（四）考核及成绩运用</h3>
        <p>本责任书所涉指标均依据项目进场初期预计数据进行测算制订，作为项目后勤物业管理考核的依据，分公司将根据责任书所规定的工作目标，依据公司相关考核和奖惩制度进行考核。</p>
        <h3>（五）附则</h3>
        <p>本责任书双方签字生效，责任书执行完毕，经考核后自行失效。考核期内，本岗位出现离职或离任的，继任者应承担继续完成本责任状的责任。如有异议或项目情况发生变化，乙方可提出请求，与甲方协商调整相关指标，取得甲方同意后，方可变更本责任书相关内容。</p>
        <p>本责任状未尽事宜由甲方另行规定，并可签订补充文件或各相关专业的专项责任状，作为本责任书附件。责任书附件作为本责任书不可分割的组成部分，具有同等法律效力。</p>
        <p>本责任书正本一式两份，甲乙双方各执一份。</p>
      </section>`
  };
})();
