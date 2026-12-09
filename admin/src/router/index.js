import { createRouter, createWebHistory } from 'vue-router'

const routes = [
  { path: '/login', component: () => import('@/views/LoginView.vue') },
  {
    path: '/',
    component: () => import('@/views/LayoutView.vue'),
    redirect: '/orders',
    children: [
      { path: 'shop', component: () => import('@/views/ShopView.vue') },
      { path: 'vouchers', component: () => import('@/views/VouchersView.vue') },
      { path: 'orders', component: () => import('@/views/OrdersView.vue') }
    ]
  }
]

const router = createRouter({ history: createWebHistory(), routes })

router.beforeEach((to) => {
  if (to.path !== '/login' && !sessionStorage.getItem('adminToken')) {
    return { path: '/login' }
  }
})

export default router