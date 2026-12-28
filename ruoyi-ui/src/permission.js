import router from './router'
import store from './store'
import auth from './plugins/auth'
import useUserStore from './store/modules/user'

router.beforeEach(to => {
  const user = useUserStore(store)
  if (to.meta.module && (!user.id || !auth.hasPermi('wuye:' + to.meta.module + ':access'))) {
    return user.id ? { name: 'todo' } : { name: 'Login' }
  }
  return true
})
