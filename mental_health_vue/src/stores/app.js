import { defineStore } from 'pinia'

import { getItem, setItem } from '@/utils/storage'

export const useAppStore = defineStore('app', {
  state: () => ({
    sidebarCollapsed: getItem('sidebar-collapsed') || false,
    mobileNav: false,
    showSessions: getItem('show-sessions') !== false,
  }),
  actions: {
    toggleSidebar() {
      this.sidebarCollapsed = !this.sidebarCollapsed
      setItem('sidebar-collapsed', this.sidebarCollapsed)
    },
    toggleSessions() {
      this.showSessions = !this.showSessions
      setItem('show-sessions', this.showSessions)
    },
    openMobileNav() {
      this.mobileNav = true
    },
    closeMobileNav() {
      this.mobileNav = false
    },
  },
})
