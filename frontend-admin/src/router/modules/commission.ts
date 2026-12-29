import type { RouteRecordRaw } from 'vue-router'

/** 租户端 · 分润管理分组（规则配置与试算为独立子页面，不出现在侧边栏） */
export const commissionRoutes: RouteRecordRaw[] = [
  {
    path: '/tenant/commission/rules',
    name: 'tenant-commission-rules',
    component: () => import('@/views/tenant/commission/CommissionRuleListView.vue'),
    meta: {
      channel: 'tenant',
      title: '分润规则',
      permission: 'commission:rule:read',
      menuGroup: '分润管理',
    },
  },
  {
    path: '/tenant/commission/rules/new',
    name: 'tenant-commission-rule-create',
    component: () => import('@/views/tenant/commission/CommissionRuleEditView.vue'),
    meta: {
      channel: 'tenant',
      title: '新建分润规则',
      permission: 'commission:rule:read',
      hidden: true,
      activeMenu: 'tenant-commission-rules',
    },
  },
  {
    path: '/tenant/commission/rules/:ruleId/edit',
    name: 'tenant-commission-rule-edit',
    component: () => import('@/views/tenant/commission/CommissionRuleEditView.vue'),
    meta: {
      channel: 'tenant',
      title: '配置分润规则',
      permission: 'commission:rule:read',
      hidden: true,
      activeMenu: 'tenant-commission-rules',
    },
  },
  {
    path: '/tenant/commission/records',
    name: 'tenant-commission-records',
    component: () => import('@/views/tenant/commission/CommissionRecordListView.vue'),
    meta: {
      channel: 'tenant',
      title: '分润明细',
      permission: 'commission:record:read',
      menuGroup: '分润管理',
    },
  },
  {
    path: '/tenant/commission/reversals',
    name: 'tenant-commission-reversals',
    component: () => import('@/views/tenant/commission/CommissionReversalListView.vue'),
    meta: {
      channel: 'tenant',
      title: '分润冲正',
      permission: 'commission:record:read',
      menuGroup: '分润管理',
    },
  },
]
