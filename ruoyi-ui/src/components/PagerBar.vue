<script>
import { ref, computed, watch } from 'vue'

export default {
  name: 'PagerBar',
  props: { total: { type: Number, default: 0 }, page: { type: Number, default: 1 }, size: { type: Number, default: 20 },
    sort: { type: String, default: '' }, sortOptions: { type: Array, default: () => [] }, sortPlaceholder: { type: String, default: '选择排序字段' } },
  emits: ['update:page', 'update:size', 'update:sort', 'change'],
  setup(props, { emit }) {
    const jump = ref(props.page);
    watch(() => props.page, value => { jump.value = value; });
    const pages = computed(() => Math.ceil(props.total / props.size));
    const visible = computed(() => {
      const start = Math.max(1, Math.min(props.page - 2, pages.value - 4));
      return Array.from({ length: Math.min(5, pages.value) }, (_, index) => start + index);
    });
    const go = target => {
      const next = Math.max(1, Math.min(pages.value, Math.floor(Number(target)) || 1));
      jump.value = next;
      if (next !== props.page) { emit('update:page', next); emit('change'); }
    };
    const changeSize = value => { emit('update:size', Number(value)); emit('update:page', 1); emit('change'); };
    const changeSort = value => { emit('update:sort', value || ''); emit('update:page', 1); emit('change'); };
    return { jump, pages, visible, go, changeSize, changeSort };
  },
}
</script>

<template>
  <div class="pager-bar">
    <button type="button" class="pager-box" :disabled="page <= 1" aria-label="上一页" @click="go(page - 1)">«</button>
    <div class="pager-numbers"><button v-for="number in visible" :key="number" type="button" class="pager-box" :class="{ active: number === page }" @click="go(number)">{{ number }}</button></div>
    <button type="button" class="pager-box" :disabled="page >= pages" aria-label="下一页" @click="go(page + 1)">»</button>
    <span class="pager-text jump-label">跳转到第</span>
    <input v-model="jump" class="pager-input" type="number" min="1" :max="pages" aria-label="跳转页码" @keyup.enter="go(jump)">
    <span class="pager-text">页</span>
    <button type="button" class="pager-jump" @click="go(jump)">跳转</button>
    <span class="pager-text size-label">每页</span>
    <select class="pager-size" :value="size" aria-label="每页条数" @change="changeSize($event.target.value)">
      <option v-for="option in [10, 20, 50, 100]" :key="option" :value="option">{{ option }}</option>
    </select>
    <span class="pager-text">条</span>
    <span class="pager-text total">共 <span>{{ total }}</span> 条</span>
    <el-select v-if="sortOptions.length" :model-value="sort || undefined" class="pager-sort" :placeholder="sortPlaceholder" clearable @change="changeSort">
      <el-option v-for="option in sortOptions" :key="option.value" :label="option.label" :value="option.value" />
    </el-select>
  </div>
</template>
