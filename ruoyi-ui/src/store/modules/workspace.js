import { defineStore } from 'pinia'
const useWorkspaceStore = defineStore('workspace', { state: () => ({
  user: null,
  data: {},
  captcha: null, drill: null, workflowFilter: '', workflowVersion: '',
  tabs: [{ key: 'todo', title: '待办中心' }],
  active: 'todo',
  todoBox: 'todo',
  collapsed: window.innerWidth <= 720,
  loading: 0,
  passwordDialog: false
}) });
export default useWorkspaceStore
