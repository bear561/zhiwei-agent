import { createRouter, createWebHistory } from 'vue-router'

const routes = [
  { path: '/login', component: () => import('@/views/LoginView.vue') },
  { path: '/', component: () => import('@/views/IndexView.vue'), meta: { tab: true } },
  { path: '/shop/list', component: () => import('@/views/ShopListView.vue') },
  { path: '/shop/:id', component: () => import('@/views/ShopDetailView.vue') },
  { path: '/blog/:id', component: () => import('@/views/BlogDetailView.vue'), meta: { requiresAuth: true } },
  { path: '/blog/edit', component: () => import('@/views/BlogEditView.vue'), meta: { requiresAuth: true } },
  { path: '/me', component: () => import('@/views/InfoView.vue'), meta: { requiresAuth: true, tab: true } },
  { path: '/me/edit', component: () => import('@/views/InfoEditView.vue'), meta: { requiresAuth: true } },
  { path: '/user/:id', component: () => import('@/views/OtherInfoView.vue'), meta: { requiresAuth: true } },
  { path: '/chat', component: () => import('@/views/ChatView.vue'), meta: { requiresAuth: true, tab: true } }
]

const router = createRouter({ history: createWebHistory(), routes })

router.beforeEach((to) => {
  if (to.meta.requiresAuth && !sessionStorage.getItem('token')) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }
})

export default router
