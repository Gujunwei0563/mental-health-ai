import { createRouter, createWebHistory } from 'vue-router'
import { getItem } from '@/utils/storage'
import { APP_NAME } from '@/config'

const routes = [
  {
    path: '/login',
    name: 'login',
    component: () => import('@/views/Login.vue'),
    meta: { title: '登录 / 注册', guestOnly: true },
  },
  {
    path: '/',
    component: () => import('@/components/layout/AppLayout.vue'),
    redirect: '/chat',
    children: [
      {
        path: 'chat',
        name: 'chat',
        component: () => import('@/views/ChatView.vue'),
        meta: { title: 'AI 对话', nav: true, icon: 'ChatDotRound', label: 'AI 陪伴对话' },
      },
      {
        path: 'assessment',
        name: 'assessment',
        component: () => import('@/views/AssessmentView.vue'),
        meta: { title: '心理测评', nav: true, icon: 'Files', label: '心理测评' },
      },
      {
        path: 'assessment/:id',
        name: 'assessment-detail',
        component: () => import('@/views/AssessmentDetail.vue'),
        meta: { title: '量表作答' },
      },
      {
        path: 'knowledge',
        name: 'knowledge',
        component: () => import('@/views/KnowledgeView.vue'),
        meta: { title: '心理健康知识', nav: true, icon: 'Reading', label: '知识科普' },
      },
      {
        path: 'knowledge/:id',
        name: 'knowledge-detail',
        component: () => import('@/views/KnowledgeDetail.vue'),
        meta: { title: '文章详情' },
      },
      {
        path: 'emotion',
        name: 'emotion',
        component: () => import('@/views/EmotionView.vue'),
        meta: { title: '情绪打卡', nav: true, icon: 'Sunny', label: '情绪打卡', auth: true },
      },
      {
        path: 'profile',
        name: 'profile',
        component: () => import('@/views/ProfileView.vue'),
        meta: { title: '个人中心', nav: true, icon: 'User', label: '个人中心', auth: true },
      },
    ],
  },
  {
    path: '/:pathMatch(.*)*',
    name: 'not-found',
    component: () => import('@/views/NotFound.vue'),
    meta: { title: '页面不存在' },
  },
]

const router = createRouter({
  history: createWebHistory(),
  routes,
  scrollBehavior: () => ({ top: 0 }),
})

router.beforeEach((to) => {
  document.title = to.meta.title ? `${to.meta.title} · ${APP_NAME}` : APP_NAME

  const token = getItem('token')
  if (to.meta.auth && !token) {
    return { name: 'login', query: { redirect: to.fullPath } }
  }
  if (to.meta.guestOnly && token) {
    return { path: '/chat' }
  }
  return true
})

export default router
