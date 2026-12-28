import { createRouter, createWebHashHistory } from 'vue-router'

export const constantRoutes = [
  { path: '/', name: 'Root', component: { render: () => null } },
  { path: '/login', name: 'Login', component: { render: () => null } },
  { path: '/:pathMatch(.*)*', name: 'Pending', component: { render: () => null } }
]

const router = createRouter({ history: createWebHashHistory(), routes: constantRoutes })
export default router
