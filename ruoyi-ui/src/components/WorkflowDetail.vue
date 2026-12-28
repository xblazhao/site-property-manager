<script>
import { ref, computed, onMounted, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { C } from '@/domain'
import { state, api, num, money, projectName, relationName, statusType, displayText, projectBranch, refreshBootstrap, legacyItems, lineTotal, downloadAttachment } from '@/domain/workspace'

export default {
  name: 'WorkflowDetail',
  props: { module: { type: String, required: true }, recordId: { type: String, required: true }, approvalId: { type: String, default: '' }, editable: { type: Boolean, default: false }, snapshot: { type: Object, default: null } },
  emits: ['close'],
  setup(props, { emit }) {
    const flowVisible = ref(false), loading = ref(false), acting = ref(false);
    const tab = state.tabs.find(tab => tab.key === state.active)
    const detail = ref({}), comment = ref(tab?.comment || '')
    if (tab && props.editable) {
      watch(comment, value => {
        tab.comment = value
        tab.dirty = !!value.trim()
      })
      watch(acting, value => { tab.saving = value }, {flush:'sync'})
    }
    const measure = value => num(value).toLocaleString('zh-CN',{minimumFractionDigits:2,maximumFractionDigits:3})
    const schema = computed(() => C.schemas[props.module] || { title: props.module, fields: [] });
    const record = computed(() => props.snapshot || detail.value.record || {});
    const documentStatus = computed(() => (props.approvalId && detail.value.instance?.status) || record.value.status);
    const fieldSections = computed(() => {
      const sections = new Map();
      const fields = schema.value.fields.filter(field =>
        !['password', 'file', 'items', 'salaryLines', 'purchaseMulti', 'moduleSelection'].includes(field.type)
        && !field.transient && !(field.auto && record.value[field.key] == null)
        && !(props.module === 'salaryPayments' && record.value.items?.length && field.key === 'employeeId')
        && !(props.module === 'purchases' && ['materialName'].includes(field.key)));
      for (const field of fields) {
        const title = field.section || schema.value.sectionTitle || '';
        if (!sections.has(title)) sections.set(title, []);
        sections.get(title).push(field);
      }
      return [...sections].map(([title, fields]) => ({ title, fields }));
    });
    const fileFields = computed(() => {
      const files = schema.value.fields.filter(field => field.type === 'file').map(field =>
        ({ ...field, kind: field.key === 'photos' ? 'photo' : field.key }));
      const labels = { file: '附件', photo: '照片', notice: '通知书', estimate: '测算表', voucher: '支付凭证', delivery:'送货单', receiptPhoto:'收货照片' };
      for (const [kind, label] of Object.entries(labels)) {
        if (record.value[kind + 'Name'] && !files.some(item => item.kind === kind)) files.push({ key: kind, label, kind });
      }
      return files;
    });
    const items = computed(() => props.module === 'purchases' ? legacyItems(record.value) : []);
    const linkedPurchases = computed(() => {
      if (props.module !== 'materialPayments') return [];
      if (detail.value.receipts?.length) return detail.value.receipts;
      const ids = Array.isArray(record.value.purchaseIds) && record.value.purchaseIds.length ? record.value.purchaseIds : [record.value.purchaseId].filter(Boolean);
      return ids.map(id => state.data.purchases?.find(row => row.id === id) || { id, orderNo: id });
    });
    const attachmentName = field => record.value[field.kind + 'Name'];
    const load = async () => {
      if (props.snapshot) return;
      loading.value = true;
      const params = new URLSearchParams({ module: props.module, recordId: props.recordId });
      if (props.approvalId) params.set('approvalId', props.approvalId);
      try { detail.value = await api(`/api/workflow-detail?${params}`); }
      catch (error) { ElMessage.error(error.message); }
      finally { loading.value = false; }
    };
    const taskRows = computed(() => detail.value.tasks || []);
    const diagramNodes = computed(() => {
      const rows = taskRows.value.length ? taskRows.value : [
        { nodeName: '发起', assigneeName: record.value.createdName || '', status: record.value.createdAt ? '已通过' : '' },
        ...(detail.value.nodes || []).map(node => ({ nodeName: node.name, status: '' }))
      ];
      return detail.value.instance?.status === '已通过' ? [...rows, { nodeName: '流程完成', status: '已通过' }] : rows;
    });
    const review = async action => {
      if (acting.value) return
      if (action === 'reject' && !comment.value.trim()) return ElMessage.warning('驳回时请填写审批意见');
      acting.value = true;
      try {
        await api(`/api/approvals/${props.approvalId || detail.value.instance?.id}`, { method: 'POST', body: JSON.stringify({ action, comment: comment.value }) });
        if (tab) { tab.dirty = false; tab.comment = '' }
        try { await refreshBootstrap() }
        catch { ElMessage.warning('审批已处理，刷新失败，请重新进入待办核对。') }
        acting.value = false
        ElMessage.success(action === 'pass' ? '审批已通过，业务数据已联动更新' : '已驳回，发起人可修改后重新提交');
        emit('close');
      } catch (error) { ElMessage.error(error.message); }
      finally { acting.value = false; }
    };
    const print = () => {
      document.body.classList.add('print-workflow');
      window.print();
      setTimeout(() => document.body.classList.remove('print-workflow'), 300);
    };
    const fieldValue = field => {
      if (field.type === 'roleList' && field.key === 'allowedRoles') return record.value[field.key]?.map(id =>
        (state.data.documentRoles || state.data.roleDirectory || []).find(role => role.id === id)?.name || id).join('、') || '不限制角色';
      if (field.key === 'supplierId') return relationName('supplier', record.value.supplierId);
      if (field.type === 'textarea' && !record.value[field.key]) return '';
      return displayText(record.value, field);
    };
    onMounted(load);
    return { state, measure, flowVisible, loading, acting, detail, comment, schema, record, documentStatus, fieldSections, fileFields, items,
      linkedPurchases, attachmentName, taskRows, diagramNodes, review, print, close: () => emit('close'), money, statusType,
      lineTotal, fieldValue, projectName, projectBranch, relationName, downloadAttachment, num };
  },
}
</script>

<template>
  <article class="workspace-document approval-document" v-loading="loading">
    <div v-if="record.id" class="workflow-print-area document-body">
      <template v-for="section in fieldSections" :key="section.title">
        <div class="section-bar" v-if="section.title">{{ section.title }}</div>
        <div class="ro-grid">
          <div v-for="field in section.fields" :key="field.key" class="ro-item" :class="{ 'full-field': field.full || field.type === 'textarea' }">
            <label :class="{ required: field.required }">{{ field.key === 'projectId' ? schema.projectLabel || field.label : field.label }}:</label>
            <div v-if="field.type === 'project'" class="ro-pair">
              <div class="ro-value">{{ projectBranch(record.projectId) || '—' }}</div>
              <div class="ro-value">{{ projectName(record.projectId) }}</div>
            </div>
            <div v-else class="ro-value" :class="{ select: field.type === 'select', area: field.type === 'textarea' }">{{ fieldValue(field) }}</div>
          </div>
        </div>
      </template>

      <el-table v-if="module === 'propertyFees' && record.receipts?.length" :data="record.receipts" border>
        <el-table-column prop="reference" label="收款凭证号" />
        <el-table-column prop="amount" label="收款金额" />
        <el-table-column prop="operator" label="登记人" />
        <el-table-column prop="time" label="登记时间" />
      </el-table>
      <el-table v-if="module === 'salaryPayments' && record.items?.length" :data="record.items" class="enterprise-table staff-grades" border
        show-summary :summary-method="() => ['合计', '', money(record.items.reduce((total, item) => total + num(item.actualSalary), 0)), '']">
        <el-table-column type="index" label="序号" width="60" />
        <el-table-column label="员工" min-width="160"><template #default="{ row }">{{ row.employeeName || relationName('employee', row.employeeId) }}</template></el-table-column>
        <el-table-column label="实发工资" min-width="120"><template #default="{ row }">{{ money(row.actualSalary) }}</template></el-table-column>
        <el-table-column prop="remark" label="备注" min-width="180" />
      </el-table>

      <template v-if="module === 'purchases'">
        <div class="section-bar">采购事前审批 · 计划 {{money(record.amount)}} 元</div>
        <p v-if="record.receiptStatus==='已收货'">验收人 {{record.receiverName}}　{{record.receivedAt}}　{{record.receiptRemark}}</p>
        <el-table :data="items" class="enterprise-table" border>
          <el-table-column type="index" label="序号" width="60" />
          <el-table-column prop="category" label="物资分类" min-width="90"><template #default="{ row }">{{ row.category || '其他' }}</template></el-table-column>
          <el-table-column prop="materialName" label="物资名称" min-width="107" />
          <el-table-column prop="spec" label="规格型号" min-width="133" />
          <el-table-column prop="unit" label="单位" min-width="100" />
          <el-table-column label="采购数量" min-width="96"><template #default="{ row }">{{ measure(row.quantity) }}</template></el-table-column>
          <el-table-column label="采购单价(元)" min-width="110"><template #default="{ row }">{{ measure(row.price) }}</template></el-table-column>
          <el-table-column label="计划金额" min-width="110"><template #default="{row}">{{money(row.amount ?? row.quantity*row.price)}}</template></el-table-column>
          <el-table-column v-if="record.receiptStatus==='已收货'" label="实收数量" min-width="95"><template #default="{ row }">{{ measure(row.actualQuantity ?? row.quantity) }}</template></el-table-column>
          <el-table-column v-if="record.receiptStatus==='已收货'" label="实收单价(元)" min-width="110"><template #default="{ row }">{{ measure(row.actualPrice ?? row.price) }}</template></el-table-column>
          <el-table-column v-if="record.receiptStatus==='已收货'" label="实收金额(元)" min-width="120"><template #default="{ row }">{{ money(lineTotal(row)) }}</template></el-table-column>
        </el-table>
      </template>

      <template v-if="module === 'materialPayments'">
        <div class="section-bar">收货付款事后审批 · 本次申请 {{money(record.amount)}} 元</div>
        <el-table :data="linkedPurchases" class="enterprise-table" border>
          <el-table-column type="index" label="序号" width="70" />
          <el-table-column prop="receiptNo" label="入库单号" min-width="155" />
          <el-table-column prop="orderNo" label="采购单编号" min-width="170" />
          <el-table-column label="供应商" min-width="160"><template #default="{ row }">{{ relationName('supplier', row.supplierId) || '—' }}</template></el-table-column>
          <el-table-column prop="category" label="入库仓库" min-width="100" />
          <el-table-column prop="receivedAt" label="验收时间" min-width="165" />
          <el-table-column prop="receiverName" label="验收人" min-width="100" />
          <el-table-column label="收货总价" min-width="110"><template #default="{ row }">{{ money(row.actualAmount) }}</template></el-table-column>
          <el-table-column label="已付金额" min-width="110"><template #default="{ row }">{{ money(row.paidAmount) }}</template></el-table-column>
        </el-table>
      </template>

      <template v-if="detail.payments?.length">
        <div class="section-bar">关联的收货付款事后审批</div>
        <el-table :data="detail.payments">
          <el-table-column prop="billNo" label="付款单号" min-width="155" />
          <el-table-column prop="status" label="审批状态" min-width="100" />
          <el-table-column prop="amount" label="申请金额" min-width="100" />
          <el-table-column prop="paidAt" label="入账时间" min-width="165" />
        </el-table>
      </template>
      <section v-for="order in detail.receipts" :key="order.id">
        <div class="section-bar">{{order.orderNo}} · 采购批准 {{order.approvedAt || '历史记录'}}　{{order.approverName}}</div>
        <el-table :data="order.items?.length ? order.items : [order]">
          <el-table-column prop="materialName" label="物资" min-width="130" />
          <el-table-column prop="unit" label="单位" />
          <el-table-column prop="quantity" label="采购数量" />
          <el-table-column prop="price" label="采购单价" />
          <el-table-column prop="actualQuantity" label="实收数量" />
          <el-table-column prop="actualPrice" label="实收单价" />
          <el-table-column prop="actualAmount" label="实收金额" />
        </el-table>
        <p v-if="order.receiptRemark">验收备注　{{order.receiptRemark}}</p>
        <template v-for="kind in ['delivery','receiptPhoto']" :key="kind">
          <el-button link v-if="order[kind+'Name']" @click="downloadAttachment(module,record.id,kind,order[kind+'Name'],order.id)">{{order[kind+'Name']}}</el-button>
        </template>
      </section>
      <template v-if="fileFields.length">
        <div class="section-bar">{{ fileFields[0].section || '附件' }}</div>
        <div class="ro-grid">
          <div v-for="field in fileFields" :key="field.key" class="ro-item">
            <label :class="{ required: field.required }">{{ field.label }}:</label>
            <div class="ro-attachment">
              <el-button v-if="attachmentName(field)" link type="primary" @click="downloadAttachment(module, record.id, field.kind, attachmentName(field))">{{ attachmentName(field) }}</el-button>
              <span v-else class="file-help">{{ field.help || '暂无附件' }}</span>
            </div>
          </div>
        </div>
      </template>

      <template v-if="!snapshot">
        <div class="section-bar">审批记录<el-tag v-if="documentStatus" :type="statusType(documentStatus)" size="small" class="section-status">{{ documentStatus }}</el-tag></div>
        <el-button class="flow-button outline-dark" @click="flowVisible = true"><i class="fas fa-project-diagram"></i>查看流程图</el-button>
        <el-table :data="taskRows" class="enterprise-table approval-table" border aria-label="审批记录">
          <el-table-column type="index" label="序号" width="60" />
          <el-table-column prop="nodeName" label="流程节点" min-width="180" />
          <el-table-column label="节点审批人" min-width="120"><template #default="{ row }">{{ row.assigneeName || '待分配' }}</template></el-table-column>
          <el-table-column prop="receivedAt" label="接收时间" min-width="140" />
          <el-table-column prop="approvedByName" label="实际审批人" min-width="120" />
          <el-table-column prop="approvedAt" label="审批时间" min-width="140" />
          <el-table-column prop="comment" label="审批意见" min-width="280" />
          <el-table-column label="审批状态" width="80"><template #default="{ row }"><el-tag :type="statusType(row.status)" size="small">{{ row.status }}</el-tag></template></el-table-column>
        </el-table>
        <el-form v-if="editable" class="approval-comment-form" label-width="100px"><el-form-item label="审批意见:"><el-input v-model="comment" type="textarea" :rows="3" placeholder="请输入审批意见，驳回时必填" /></el-form-item></el-form>
      </template>
    </div>
    <el-empty v-else-if="!loading" description="无法读取该单据" />
    <footer class="document-footer">
      <el-button v-if="editable && record.id" type="primary" class="btn-lg" :loading="acting" @click="review('pass')">通过</el-button>
      <el-button v-if="editable && record.id" type="danger" class="btn-lg" :disabled="acting" @click="review('reject')">驳回</el-button>
      <el-button class="btn-print btn-lg" :disabled="!record.id" @click="print">打印</el-button>
      <el-button class="btn-back btn-lg" @click="close">返回</el-button>
    </footer>
    <el-dialog v-model="flowVisible" :title="detail.flowName || '审批流程图'" class="diagram-dialog" width="min(600px, calc(100vw - 32px))" align-center append-to-body>
      <approval-diagram :nodes="diagramNodes" />
    </el-dialog>
  </article>
</template>
