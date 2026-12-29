import type { RouteRecordRaw } from 'vue-router'

/** 租户端 · 订单中心分组 */
export const orderRoutes: RouteRecordRaw[] = [
  {
    path: '/tenant/orders',
    name: 'tenant-orders',
    component: () => import('@/views/tenant/order/OrderListView.vue'),
    meta: {
      channel: 'tenant',
      title: '分销订单',
      permission: 'order:read',
      menuGroup: '订单中心',
    },
  },
  {
    path: '/tenant/order-items',
    name: 'tenant-order-items',
    component: () => import('@/views/tenant/order/OrderItemListView.vue'),
    meta: {
      channel: 'tenant',
      title: '订单行明细',
      permission: 'order:read',
      menuGroup: '订单中心',
    },
  },
  {
    path: '/tenant/reverse-orders',
    name: 'tenant-reverse-orders',
    component: () => import('@/views/tenant/order/ReverseOrderListView.vue'),
    meta: {
      channel: 'tenant',
      title: '逆向订单',
      permission: 'order:read',
      menuGroup: '订单中心',
    },
  },
]
