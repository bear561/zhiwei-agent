import { defineStore } from 'pinia'
import { me, userInfo, logout as logoutApi } from '@/api/user'

export const useUserStore = defineStore('user', {
  state: () => ({
    token: sessionStorage.getItem('token') || '',
    profile: null, // UserDTO {id, nickName, icon}
    info: null // UserInfo 详情
  }),
  actions: {
    setToken(t) {
      this.token = t
      sessionStorage.setItem('token', t)
    },
    async loadProfile() {
      if (this.profile) return this.profile
      const r = await me()
      this.profile = r.data
      return this.profile
    },
    async loadInfo() {
      const p = await this.loadProfile()
      const r = await userInfo(p.id)
      this.info = r.data
      return this.info
    },
    async logout() {
      try { await logoutApi() } finally {
        this.token = ''
        this.profile = null
        this.info = null
        sessionStorage.removeItem('token')
      }
    }
  }
})
