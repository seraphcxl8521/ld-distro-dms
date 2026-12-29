import type { RouteRecordRaw } from 'vue-router'

/** 租户端 · 运营工作台（租户端默认首页，所有租户账号可访问） */
export const workbenchRoutes: RouteRecordRaw[] = [
  {
    path: '/tenant/workbench',
    name: 'tenant-workbench',
    component: () => import('@/views/tenant/workbench/TenantWorkbenchView.vue'),
    meta: { channel: 'tenant', title: '运营工作台' },
  },
]
