import type { RouteRecordRaw } from 'vue-router'

/** 平台端路由：租户管理（默认首页）、平台管理员 */
export const platformRoutes: RouteRecordRaw[] = [
  {
    path: '/platform/tenants',
    name: 'platform-tenants',
    component: () => import('@/views/platform/TenantListView.vue'),
    meta: { channel: 'platform', title: '租户管理' },
  },
  {
    path: '/platform/admins',
    name: 'platform-admins',
    component: () => import('@/views/platform/PlatformAdminListView.vue'),
    meta: { channel: 'platform', title: '平台管理员' },
  },
]
