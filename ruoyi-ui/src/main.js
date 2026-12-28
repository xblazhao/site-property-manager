import { createApp } from 'vue'
import ElementPlus from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import * as ElementPlusIconsVue from '@element-plus/icons-vue'
import 'element-plus/dist/index.css'
import './assets/styles/styles.css'
import './assets/styles/todo.css'
import './assets/styles/dashboard.css'
import './assets/styles/entry.css'
import store from './store'
import router from './router'
import './permission'
import hasPermi from './directive/permission/hasPermi'
import App from './layout/index.vue'
import PagerBar from './components/PagerBar.vue'
import NavItem from './components/NavItem'
import WorkflowDetail from './components/WorkflowDetail.vue'
import ApprovalDiagram from './components/ApprovalDiagram.vue'
import RowActions from './components/RowActions.vue'
import GenericList from './views/wuye/GenericList.vue'
import WorkflowPage from './views/wuye/WorkflowPage.vue'

const app = createApp(App)
app.use(store).use(router).use(ElementPlus, { locale: zhCn, zIndex: 3000 })
app.directive('hasPermi', hasPermi)
for (const [name, component] of Object.entries({ ...ElementPlusIconsVue, PagerBar, NavItem,
  WorkflowDetail, ApprovalDiagram, RowActions, GenericList, WorkflowPage })) app.component(name, component)
router.isReady().then(() => app.mount('#app'))
