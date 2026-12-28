<script>

export default { props: ['row', 'actions'], setup: props => props.actions }
</script>

<template>
<div class="row-actions">
    <el-button v-if="canEditRow(row)" link type="primary" @click="openForm(row)"><i class="fas fa-edit"></i>编辑</el-button>
    <el-button v-else link type="primary" @click="viewRecord(row)"><i class="fas fa-info-circle"></i>详情</el-button>
    <el-button v-if="schema.key === 'purchases' && can('receive',row.projectId) && row.status === '已审批' && row.receiptStatus !== '已收货'" link type="success" @click="receive(row)">验收入库</el-button>
    <el-button v-if="schema.key==='purchases' && canSettle(row)" link type="primary" @click="settle([row])">申请付款</el-button>
    <el-button v-if="schema.key === 'users' && row.role !== 'ADMIN' && row.status !== '停用'" link type="primary" @click="assignPosition(row)">分配岗位</el-button>
    <el-button v-if="schema.key === 'users'" link type="primary" @click="resetAccountPassword(row)">重置密码</el-button>
    <el-button v-if="schema.key === 'roles' && !['ADMIN','USER'].includes(row.roleCode)" link type="primary" @click="openRole(row)">权限设置</el-button>
    <el-button v-if="schema.key === 'propertyFees' && can('collect',row.projectId) && row.arrears > 0" link type="success" @click="collect(row)">登记收款</el-button>
    <el-button v-if="can('submit',row.projectId) && schema.workflow && ['草稿','已驳回'].includes(row.status)" link type="warning" @click="submitRecord(row)">提交</el-button>
    <el-button v-if="can('voucher',row.projectId) && ['materialPayments','salaryPayments'].includes(schema.key) && row.status === '已审批'" link type="primary" @click="voucher(row)">上传支付凭证</el-button>
    <el-button v-if="schema.key === 'library' && row.fileName" link type="success" @click="downloadFile(row)">下载</el-button>
  </div>
</template>
