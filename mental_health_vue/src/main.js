import { createApp } from 'vue'

import ElementPlus from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import * as ElementPlusIconsVue from '@element-plus/icons-vue'

import 'element-plus/dist/index.css'
import 'element-plus/theme-chalk/dark/css-vars.css'
import '@/styles/global.scss'

import App from './App.vue'
import router from './router'
import pinia from './stores'
import { getItem } from './utils/storage'
import { applyTheme } from './utils/theme'

applyTheme(getItem('settings')?.theme || 'light')

const app = createApp(App)

// 全局注册 Element Plus 图标，模板中可直接使用 <el-icon><ChatDotRound /></el-icon>
for (const [name, component] of Object.entries(ElementPlusIconsVue)) {
  app.component(name, component)
}

app.use(pinia)
app.use(router)
app.use(ElementPlus, { locale: zhCn, size: 'default' })

app.mount('#app')
