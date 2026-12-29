import type { RouteRecordRaw } from 'vue-router'

/** 租户端 · 分销商管理分组 */
export const distributorRoutes: RouteRecordRaw[] = [
  {
    path: '/tenant/distributors',
    name: 'tenant-distributors',
    component: () => import('@/views/tenant/distributor/DistributorListView.vue'),
    meta: {
      channel: 'tenant',
      title: '分销商列表',
      permission: 'distributor:read',
      menuGroup: '分销商管理',
    },
  },
  {
    path: '/tenant/distributor-tiers',
    name: 'tenant-distributor-tiers',
    component: () => import('@/views/tenant/distributor/TierListView.vue'),
    meta: {
      channel: 'tenant',
      title: '分销商等级',
      permission: 'distributor:read',
      menuGroup: '分销商管理',
    },
  },
]
