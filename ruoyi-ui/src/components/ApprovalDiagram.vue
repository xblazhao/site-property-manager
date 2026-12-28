<script>

export default {
  props: { nodes: { type: Array, required: true } },
  setup() {
    const tone = status => ({
      '已通过': 'passed', '已审批': 'passed', '待审批': 'pending',
      '已驳回': 'rejected', '已配置': 'configured'
    })[status] || 'waiting';
    return { tone };
  },
}
</script>

<template>
  <ol class="approval-flowchart" aria-label="审批流程节点">
    <li v-for="(node, index) in nodes" :key="index" class="approval-flow-step">
      <div class="approval-flow-node" :class="tone(node.status)">
        <strong>{{ node.nodeName }}</strong>
        <small v-if="node.assigneeName">{{ node.assigneeName }}</small>
        <span v-if="node.status">{{ node.status }}</span>
      </div>
      <span v-if="index < nodes.length - 1" class="approval-flow-arrow" aria-hidden="true"></span>
    </li>
  </ol>
</template>
