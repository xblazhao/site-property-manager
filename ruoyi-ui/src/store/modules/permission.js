import { defineStore } from 'pinia'
import { markRaw } from 'vue'
import router, { constantRoutes } from '@/router'
import { getRouters } from '@/api/menu'
import auth from '@/plugins/auth'

// RuoYi async menus: resolve only compiled local views; retain the existing flat bookmark paths.
const modules = import.meta.glob('../../views/wuye/*.vue', {eager:true})
function filterAsyncRouter(records, routes) {
  return records.flatMap(record => {
    if (record.hidden) return []
    const { title, icon } = record.meta
    if (record.children) {
      const children = filterAsyncRouter(record.children, routes)
      return children.length ? [{ title, icon, children, admin: title === '系统管理' }] : []
    }
    const key = record.name
    if (!auth.hasPermi('wuye:' + key + ':access')) return []
    const component = modules['../../views/' + record.component + '.vue']?.default
    if (!component) throw new Error('没有对应的页面组件 ' + record.component)
    const props = record.component === 'wuye/GenericList' ? {schemaKey:key}
      : record.component === 'wuye/TodoPage' ? {forcedBox:key === 'todo' ? 'todo' : 'history'} : {}
    routes.push({ path:record.path, name:key, component:markRaw(component), props, meta:{...record.meta, module:key} })
    return [{ key, title, icon, route:record.path.slice(1) }]
  })
}

const usePermissionStore = defineStore('permission', {
  state: () => ({ routes: [], addRoutes: [], sidebarRouters: [] }),
  actions: {
    resetRoutes() {
      this.addRoutes.forEach(route => router.removeRoute(route.name))
      this.$reset()
    },
    async generateRoutes() {
      const { data } = await getRouters()
      const routes = []
      const menus = filterAsyncRouter(data, routes)
      const active = new Set(routes.map(item => item.name))
      this.addRoutes.forEach(route => { if (!active.has(route.name)) router.removeRoute(route.name) })
      routes.forEach(route => { if (!router.hasRoute(route.name)) router.addRoute(route) })
      this.addRoutes = routes
      this.routes = constantRoutes.concat(routes)
      this.sidebarRouters = menus
      return routes
    }
  }
})
export default usePermissionStore
