import { createRouter, createWebHistory } from 'vue-router'
import { useAuthStore } from '../stores/auth'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/login', name: 'login', component: () => import('../views/LoginView.vue'), meta: { public: true, title: '登录' } },
    { path: '/', name: 'timeline', component: () => import('../views/TimelineView.vue'), meta: { title: '时间线' } },
    { path: '/calendar', name: 'calendar', component: () => import('../views/CalendarView.vue'), meta: { title: '日历' } },
    { path: '/settings', name: 'settings', component: () => import('../views/SettingsView.vue'), meta: { title: '设置' } },
    { path: '/:pathMatch(.*)*', redirect: '/' },
  ],
})

router.beforeEach(async (to) => {
  const auth = useAuthStore()
  document.title = to.meta.title ? `${to.meta.title} · 人生时间线` : '人生时间线'
  if (to.meta.public) {
    if (to.name === 'login' && auth.loaded && auth.user) return { name: 'timeline' }
    return true
  }
  if (!auth.loaded) await auth.fetchMe()
  if (!auth.user) return { name: 'login', query: { redirect: to.fullPath } }
  return true
})

export default router
