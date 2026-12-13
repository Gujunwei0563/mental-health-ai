import { defineStore } from 'pinia'

import { getItem, removeItem, setItem } from '@/utils/storage'
import { applyTheme } from '@/utils/theme'
import * as authApi from '@/api/auth'
import * as userApi from '@/api/user'

export const useUserStore = defineStore('user', {
  state: () => ({
    token: getItem('token') || '',
    profile: getItem('profile') || null,
    settings: getItem('settings') || null,
    dashboard: { sessions: 0, messages: 0, assessments: 0, checkins: 0, minutes: 0 },
    loading: false,
  }),
  getters: {
    isLogin: (s) => !!s.token,
    nickname: (s) => s.profile?.nickname || '朋友',
    avatar: (s) => s.profile?.avatar || '',
  },
  actions: {
    setToken(token) {
      const prev = this.token
      this.token = token || ''
      if (token) {
        setItem('token', token)
        // 登录/注册成功后必须清除游客标记：否则先点「游客体验」再注册的用户，
        // guest-mode 残留为 true，发消息时被 chat.send() 判为游客直接跳登录页，
        // 表现为「发消息后闪一下回到登录页、没有任何回复」
        removeItem('guest-mode')
      } else removeItem('token')
      // 账号切换（含同浏览器换人登录）时清理上一账号的本地会话指针，
      // 否则会拿新的 token 去加载旧账号的 session，后端抛 6000「会话不存在或无权访问」
      if (prev !== this.token) {
        removeItem('active-session')
        removeItem('settings')
        window.dispatchEvent(new CustomEvent('auth:identity-changed'))
      }
    },
    setProfile(profile) {
      this.profile = profile
      if (profile) setItem('profile', profile)
      else removeItem('profile')
    },
    async login(payload) {
      const data = await authApi.login(payload)
      // 后端响应：{ token, roleType, userInfo }
      this.setToken(data.token)
      this.setProfile(data.userInfo)
      return data
    },
    async register(payload) {
      const data = await authApi.register(payload)
      this.setToken(data.token)
      this.setProfile(data.userInfo)
      return data
    },
    /**
     * 游客体验：不写入任何令牌与用户资料，只打一个本地标记。
     * 游客只能浏览公开的热门问题与快捷话题，发起对话时会引导登录。
     */
    enterGuest() {
      setItem('guest-mode', true)
    },
    async fetchProfile() {
      if (!this.isLogin) return null
      const data = await authApi.fetchProfile()
      this.setProfile(data)
      return data
    },
    async fetchDashboard() {
      if (!this.isLogin) return
      this.loading = true
      try {
        this.dashboard = await userApi.getDashboard()
      } finally {
        this.loading = false
      }
    },
    async fetchSettings() {
      const data = await userApi.getSettings()
      this.settings = data
      setItem('settings', data)
      applyTheme(data?.theme || 'light')
      return data
    },
    async updateSettings(patch) {
      const data = await userApi.updateSettings(patch)
      this.settings = data
      setItem('settings', data)
      applyTheme(data?.theme || 'light')
      return data
    },
    async updateProfile(patch) {
      const data = await userApi.updateProfile(patch)
      this.setProfile(data)
      return data
    },
    async logout() {
      try {
        await authApi.logout()
      } finally {
        this.reset()
      }
    },
    reset() {
      this.setToken('')
      this.setProfile(null)
      this.settings = null
      applyTheme('light')
      removeItem('guest-mode')
      removeItem('refresh-token')
    },
  },
})
