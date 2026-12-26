import { createRouter, createWebHistory } from 'vue-router'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    {
      path: '/',
      component: () => import('@/layouts/AdminLayout.vue'),
      children: [
        {
          path: '',
          name: 'welcome',
          component: () => import('@/views/WelcomeView.vue'),
          meta: { title: '首页' },
        },
        {
          path: 'platform/tenants',
          name: 'platform-tenants',
          component: () => import('@/views/PlaceholderView.vue'),
          meta: { title: '平台 · 租户管理' },
        },
        {
          path: 'tenant/overview',
          name: 'tenant-overview',
          component: () => import('@/views/PlaceholderView.vue'),
          meta: { title: '租户 · 运营总览' },
        },
      ],
    },
  ],
})

router.afterEach((to) => {
  document.title = `${String(to.meta.title ?? '管理后台')} - ld-distro-dms`
})

export default router
