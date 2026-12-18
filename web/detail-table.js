(() => {
  const numeric = new Set(['amount','points','sort','score','maximum']);
  const columns = {
    assessmentTemplates: { item:'考核项', content:'考核项内容', points:'分数', sort:'排序号' },
    propertyAssessments: { category:'考核项目', item:'考核指标', maximum:'分值', standard:'考核标准', score:'得分', note:'扣分情况说明' },
    bonusRequests: { name:'人名', amount:'发放金额' },
    miscPayments: { category:'费用类别', date:'费用发生日期', name:'费用名称', purpose:'费用用途', amount:'金额（元）', supplier:'供应商', payment:'支付方式', payer:'付款人', evidence:'相关证据（支付截图、收据单、下单证明等）' }
  };
  const evaluation = { category:'考核分类', item:'考核项目', maximum:'分值', standard:'考核内容', reason:'扣分依据', score:'本项得分', note:'备注' };
  columns.ciAssessments = evaluation;
  columns.securityAssessments = evaluation;
  columns.pointsAssessments = { category:'分类', item:'工作类容', actual:'实际值', score:'分数', standard:'评分标准', attachment:'附件' };
  const adminWork = {category:'分类', item:'工作类容', manager:'负责人', standard:'评分标准', duration:'耗时', deduction:'最终扣分', adjustment:'调整修正值'};
  const criteria = [
    ["基础管理","管理制度健全性（5 分）","5","各项管理制度完善，包括人员管理、设备管理、安全管理等，每缺一项扣 1 分。"],
    ["基础管理","档案资料管理（5 分）","5","项目后勤物业相关的档案资料齐全，分类清晰，查阅方便，资料不完整或管理混乱酌情扣分。"],
    ["基础管理","人员配备与培训（5 分）","5","人员配备满足合同要求，员工经过相关培训，有培训记录，发现人员不足或无培训记录酌情扣分。"],
    ["品质提升","红黑榜排名情况（5 分）","5","位列前5名，得满分，位列后10名，不得分，排中间，按每少1名扣0.5分。"],
    ["品质提升","生活区域卫生（10分）","10","生活区宿舍、食堂、卫生间等场所干净整洁，符合卫生标准，一处不达标扣 1 分。"],
    ["品质提升","生活设施维护（5 分）","5","生活区内的水电设施、床铺等设施完好，维修及时，发现一处损坏未及时维修扣 1 分。"],
    ["安全管理","安全制度执行（10 分）","10","严格执行安全管理制度，无违规操作现象，发生一起安全违规事件扣 2 分。"],
    ["安全管理","不发烧群体性安全事故（5）分","5","严格按照食品安全管理规定，规范操作流程，不得发生食堂群体性安全事故。"],
    ["安全管理","安全事故处理（5 分）","5","发生安全事故时，能及时采取措施处理，并按规定上报，未及时处理或隐瞒不报扣 5 分。"],
    ["安全管理","安全培训与教育（5 分）","5","定期组织员工进行安全培训和教育，有记录，未开展培训扣 5 分。"],
    ["服务满意度","施工人员满意度（15 分）","15","通过问卷调查或访谈等方式，了解施工人员对后勤物业服务的满意度，满意度达到 90% 及以上得 15 分，每降低 5 个百分点扣 3 分。"],
    ["服务满意度","项目管理部门满意度（10 分）","15","项目管理部门对后勤物业单位的服务质量、工作效率等方面进行评价，满意度达到 85% 及以上得 10 分，每降低 5 个百分点扣 2 分。"],
    ["运营创效","达到合同中运营创效目标金额","10","达不到合同约定运营创效指标值，没少20%扣2分。"]
  ];
  const standards = {
    propertyAssessments: criteria,
    ciAssessments: [
      ["前期配合考核","方案策划0-10分","10","能根据项目实际做出具体的方案策划，在项目提出需求后，三天内完成CI策划PPT的编制"],
      ["前期配合考核","进场准备0-10分","10","提前到项目踏勘，在项目提出需求后，次日即可进场施工"],
      ["前期配合考核","资料提供0-10分","10","有全套集团、工程局CI手册规定图片和文字的矢量图，同时根据项目需求添加项目名称等信息后，导出高清图片提供给项目，用作策划、方案、汇报展示等"],
      ["产品质量考核","合规性考核0-20分","20","能凭借自身对局CI手册的理解，提供样式、大小完全正确的各种CI产品"],
      ["产品质量考核","材料质量考核0-20分","20","产品完全符合合同清单上对材料颜色、材质、尺寸、厚度的要求"],
      ["维修管理考核","产品维修考核0-20分","20","对因分包单位自身质量问题进行的修补，积极相应项目的需求，不索要额外费用。对因意外损坏等其他原因造成的修补需求，积极进场修补，并根据集采价格报价"],
      ["结算收款考核","资料提供考核0-10分","10","对公司的结算流程熟悉，能准确的提供结算所需要的各种材料"],
      ["服务加分项","1-5分","5","协助项目完成CI创优/创示范工程"]
    ],
    securityAssessments: [
      ["日常管理考核","工作计划考核 0-5 分","5","每周是否完成工作计划，是否安排下周工作计划，工作组织及制度执行情况考核"],
      ["日常管理考核","记录检査考核 0-6 分","6","交接班记录、巡岗记录、值班记录是否记录完整规范、代班人员是否审核、是否签注改进意见"],
      ["日常管理考核","沟通汇报考核 0-5 分","5","日常管理情况(领班以上人员外出及请假的工作安排及告知等)、车辆管理及疏导情况是否能有效及时沟通、安全隐患排查、学习培训(入职员工是否接受岗前安全教育)实施是否建立有效协作和汇报"],
      ["日常管理考核","岗位巡査考核 0-10 分","10","管理人员是否定期巡查固定岗、巡岗工作状态及工作纪律执行情况，各岗位是否按时上岗，尽职尽责"],
      ["日常管理考核","岗位排班考核 0-5 分","5","每月及时安排各岗位排班表、节假日值班表、根据岗位排班，是否进行自查在岗人数并及时与管理处沟通"],
      ["日常管理考核","执行力考核 0-8 分","8","服从命令、听从指挥、交代工作不推诿、不拖延、不欺上瞒下、日常安保工作组织安排得当有序"],
      ["人员管理考核","仪容仪表考核 0-5 分","5","当班时间必须保持个人卫生及精神面貌。按规定着装挂牌;工服整洁，衣、帽穿戴规范"],
      ["人员管理考核","礼仪礼貌考核 0-5 分","5","使用文明、礼貌用语，车辆疏导使用手势引领、立岗、坐岗、敬礼、列队等按规定要求展示"],
      ["人员管理考核","工作纪律考核 0-10 分","10","当班时间不准翻阅与工作无关的书刊、报纸、杂志、听广播、玩手机、抽烟、吃零食等现象。"],
      ["人员管理考核","岗位值守考核 0-6 分","6","是否在值岗期间存在漏岗、睡岗、脱岗、串岗、随意替岗等现象"],
      ["人员管理考核","人员核查考核 0-5 分","5","核查人数时，应如实上报人数，不得谎报、瞒报"],
      ["运行品质管理","工作流程考核 0-5 分","5","安保业务工作是否按照双方约定的工作流程执行对执行情况进行考核"],
      ["运行品质管理","合同履行考核 0-8 分","8","按照合同条款要约检查合同执行情况"],
      ["运行品质管理","车辆疏导考核 0-6 分","6","检查乱停、乱放车辆、通道交通拥堵且无人引领指挥疏导或因疏导不及时造成园区交通阻塞"],
      ["运行品质管理","配合协作考核 0-6 分","6","内部固定岗、巡逻岗、保安队长联动配合;与项目各部门工作配合"],
      ["运行品质管理","器材设施管理 0-5分","5","安保用品、警用器材、劳保用品、设备、设施(岗亭)管理状况"]
    ]
  };
  window.WuyeConfig.detailRows = (key, value) => {
    if (Array.isArray(value)) return value.map(row => ({ ...row }));
    if (!standards[key]) return [];
    return standards[key].map(([category,item,maximum,standard]) => ({category,item,maximum:Number(maximum),standard,score:null,note:''}));
  };
  window.WuyeDetails = {
    props: { module:String, category:String, rows:Array, readonly:Boolean },
    setup(props) {
      const { ElMessage } = ElementPlus;
      const selected = Vue.ref([]);
      const labels = props.module === 'pointsAssessments' && props.category === '事务指标考核' ? adminWork : columns[props.module];
      const fixed = props.module === 'propertyAssessments';
      const remove = () => {
        if (!selected.value.length) return ElMessage.warning('请选择明细');
        for (let i = props.rows.length - 1; i >= 0; i--) if (selected.value.includes(props.rows[i])) props.rows.splice(i,1);
      };
      const download = () => {
        const body = props.rows.map((row,i) => [i+1,...Object.keys(labels).map(key => row[key] ?? '')]);
        const a = document.createElement('a');
        a.href = URL.createObjectURL(window.WuyeExcel.writeXlsx('明细',['序号',...Object.values(labels)],body));
        a.download = window.WuyeConfig.schemas[props.module].title + '明细.xlsx';
        a.click();
        setTimeout(() => URL.revokeObjectURL(a.href),1500);
      };
      const upload = () => {
        const input = document.createElement('input');
        input.type = 'file';
        input.accept = '.xlsx,.csv';
        input.onchange = async () => {
          try {
            const [header,...rows] = await WuyeExcel.readSheet(input.files[0]);
            if (!rows.length) throw new Error('没有可导入的数据');
            const data = rows.map((row,i) => {
              const line = {};
              for (const [key,label] of Object.entries(labels)) {
                const value = row[header.indexOf(label)];
                if (value == null || value === '') continue;
                if (numeric.has(key) && !Number.isFinite(Number(value))) throw new Error('第 ' + (i+2) + ' 行的' + label + '无效');
                line[key] = numeric.has(key) ? Number(value) : value;
              }
              if (!Object.keys(line).length) throw new Error('请按导出表头填写明细');
              return line;
            });
            if (fixed) {
              const indexed = new Map(data.map(row => [row.item,row]));
              if (data.some(row => !props.rows.some(item => item.item === row.item))) throw new Error('请检查考核指标名称');
              for (const row of props.rows) {
                const line = indexed.get(row.item);
                if (line) { row.score = line.score; row.note = line.note; }
              }
            } else props.rows.push(...data);
          } catch (error) { ElMessage.error(error.message); }
        };
        input.click();
      };
      return { fixed, labels, numeric, selected, download, upload, remove };
    },
    template: `
      <div class="items-editor">
        <div v-if="!readonly" class="table-toolbar">
          <el-button v-if="!fixed" class="btn-add" @click="rows.push({})"><i class="fas fa-plus"></i>新增</el-button>
          <el-button v-if="!fixed" class="btn-delete" @click="remove"><i class="fas fa-trash"></i>删除</el-button>
          <el-button class="btn-export" @click="download"><i class="fas fa-file-export"></i>导出Excel</el-button>
          <el-button class="btn-import" @click="upload"><i class="fas fa-file-import"></i>导入Excel</el-button>
        </div>
        <el-table :data="rows" border class="enterprise-table" @selection-change="selected = $event">
          <el-table-column v-if="!readonly" type="selection" width="40" />
          <el-table-column type="index" label="序号" width="60" />
          <el-table-column v-for="(label,key) in labels" :key="key" :label="label" :min-width="key === 'standard' ? 860 : key === 'category' ? 80 : key === 'maximum' ? 40 : key === 'item' ? 200 : 110">
            <template #default="{row}">
              <span v-if="readonly || (fixed && !['score','note'].includes(key))">{{ row[key] }}</span>
              <el-input-number v-else-if="numeric.has(key)" v-model="row[key]" :controls="false" :min="0" :max="key==='score' ? row.maximum : undefined" :aria-label="label" />
              <el-input v-else v-model="row[key]" :type="key === 'date' ? 'date' : 'text'" :aria-label="label" />
            </template>
          </el-table-column>
          <el-table-column v-if="!readonly && !fixed" label="操作" width="68" fixed="right">
            <template #default="{$index}"><el-button link type="danger" @click="rows.splice($index,1)">删除</el-button></template>
          </el-table-column>
        </el-table>
      </div>`
  };
})();
