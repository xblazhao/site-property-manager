<script setup>
import { onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { api } from '@/domain/workspace'

const status = ref({})
const busy = ref(false)
async function load() {
  try { status.value = await api('/api/operations') }
  catch (error) { ElMessage.error(error.message) }
}
async function run(action) {
  if (busy.value) return
  busy.value = true
  try {
    const message = action === 'retry'
      ? '仅重新投递 5 分钟前已发送但尚未生成站内动态的通知。不会重新执行审批或付款。'
      : '将当前可搜索的记录重新加入同步队列。同步完成前使用本地查询。'
    await ElMessageBox.confirm(message, '确认操作')
    const count = await api('/api/operations/' + action, {method:'POST'})
    ElMessage.success('操作已执行，影响行数 ' + count)
    await load()
  } catch (error) { if (error instanceof Error) ElMessage.error(error.message) }
  finally { busy.value = false }
}
onMounted(load)
</script>

<template>
  <div class="operations">
    <section><h2>认证与权限</h2><b>{{status.cache}}</b><p>会话、验证码、登录限流与权限校验</p></section>
    <section>
      <h2>业务通知</h2><b>{{status.queue}}</b>
      <p>待投递 {{status.unsent}} 条，超过 5 分钟未送达 {{status.missing}} 条</p>
      <el-button :disabled="busy || !status.missing" @click="run('retry')">重投未送达通知</el-button>
    </section>
    <section>
      <h2>业务搜索</h2><b>{{status.search}}</b>
      <p v-if="status.search !== '本地检索'">待同步 {{status.pending}} 条</p>
      <el-button v-if="status.search !== '本地检索'" :disabled="busy" @click="run('reindex')">重新同步索引</el-button>
    </section>
  </div>
  <div class="table-toolbar"><el-button type="primary" @click="load">刷新状态</el-button></div>
</template>

<style scoped>
.operations { display:grid; grid-template-columns:repeat(auto-fit,minmax(min(240px,100%),1fr)); gap:16px; padding:0 var(--gutter) 24px }
section { background:var(--soft);padding:20px; border-radius:16px }
h2,p { font-size:14px; color:var(--muted);margin:0 0 10px }
b { font-size:20px; display:block; margin-bottom:12px }
</style>
