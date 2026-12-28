import * as Vue from 'vue'
import * as ElementPlusIconsVue from '@element-plus/icons-vue'
import { state } from '@/domain/workspace'
const navSymbols = {
  'search':'Search','tasks':'Tickets','chart-line':'DataAnalysis', building:'OfficeBuilding',headset:'Service',
  boxes:'Box',store:'Shop',wallet:'Wallet',users:'User','folder-open':'FolderOpened',tools:'Setting',
  stream:'Share'
};
const navIcon = entry => Vue.h(Vue.resolveComponent('ElIcon'), {class:'menu-icon'}, () =>
  Vue.h(ElementPlusIconsVue[navSymbols[entry.icon] || 'Document']));

const NavItem = {
  name: 'NavItem',
  props: { entry: { type: Object, required: true } },
  setup(props) {
    return () => props.entry.children ? Vue.h(Vue.resolveComponent('el-sub-menu'), { index: props.entry.key || props.entry.title }, {
      title: () => [
        navIcon(props.entry),
        Vue.h('span', { class: 'menu-label' }, props.entry.title)
      ],
      default: () => props.entry.children.map(child => Vue.h(NavItem, { entry: child }))
    }) : Vue.h(Vue.resolveComponent('el-menu-item'), { index: props.entry.key }, () => [
      navIcon(props.entry),
      Vue.h('span', { class: 'menu-label' }, props.entry.title),
      props.entry.key === 'todo' && state.data.unread ? Vue.h('span', { class: 'menu-badge' }, state.data.unread) : null
    ]);
  }
};
export default NavItem
