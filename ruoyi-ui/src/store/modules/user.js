import { defineStore } from 'pinia'
import { login, logout, getInfo } from '@/api/login'

// RuoYi user store. The server issues and clears the signed HttpOnly cookie.
const useUserStore = defineStore('user', {
  state: () => ({ id: null, name: '', nickName: '', roles: [], permissions: [] }),
  actions: {
    async login({ username, password, captcha, captchaId }) {
      await login(username.trim(), password, captcha, captchaId)
      sessionStorage.removeItem('wuye_account')
      sessionStorage.setItem('wuye_signed_in', '1')
    },
    async getInfo() {
      const res = await getInfo()
      this.id = res.user.userId
      this.name = res.user.userName
      this.nickName = res.user.nickName
      this.roles = res.roles?.length ? res.roles : ['ROLE_DEFAULT']
      this.permissions = res.permissions || []
      return res
    },
    clear() {
      sessionStorage.removeItem('wuye_signed_in')
      sessionStorage.removeItem('wuye_account')
      this.$reset()
    },
    async logOut() {
      try { await logout() } finally { this.clear() }
    }
  }
})

export default useUserStore
