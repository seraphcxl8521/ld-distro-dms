import type { RouteRecordRaw } from 'vue-router'

/** 租户端 · 系统与集成分组 */
export const systemRoutes: RouteRecordRaw[] = [
  {
    path: '/tenant/system/setting',
    name: 'tenant-system-setting',
    component: () => import('@/views/tenant/system/TenantSettingView.vue'),
    meta: {
      channel: 'tenant',
      title: '业务配置',
      permission: 'tenant:setting:read',
      menuGroup: '系统与集成',
    },
  },
  {
    path: '/tenant/system/channels',
    name: 'tenant-system-channels',
    component: () => import('@/views/tenant/system/ExternalChannelListView.vue'),
    meta: {
      channel: 'tenant',
      title: '外部渠道',
      permission: 'tenant:setting:read',
      menuGroup: '系统与集成',
    },
  },
  {
    path: '/tenant/system/callbacks',
    name: 'tenant-system-callbacks',
    component: () => import('@/views/tenant/system/CallbackLogListView.vue'),
    meta: {
      channel: 'tenant',
      title: '回调日志',
      permission: 'tenant:setting:read',
      menuGroup: '系统与集成',
    },
  },
  {
    path: '/tenant/system/audit-logs',
    name: 'tenant-system-audit-logs',
    component: () => import('@/views/tenant/system/AuditLogListView.vue'),
    meta: {
      channel: 'tenant',
      title: '操作日志',
      permission: 'audit:read',
      menuGroup: '系统与集成',
    },
  },
  {
    path: '/tenant/system/users',
    name: 'tenant-system-users',
    component: () => import('@/views/tenant/system/TenantUserListView.vue'),
    meta: {
      channel: 'tenant',
      title: '运营账号',
      permission: 'iam:user:read',
      menuGroup: '系统与集成',
    },
  },
  {
    path: '/tenant/profile/agent-grants',
    name: 'tenant-profile-agent-grants',
    component: () => import('@/views/tenant/profile/AgentGrantsView.vue'),
    meta: { channel: 'tenant', title: '已授权 AI 应用', hidden: true },
  },
  {
    path: '/tenant/system/roles',
    name: 'tenant-system-roles',
    component: () => import('@/views/tenant/system/TenantRoleListView.vue'),
    meta: {
      channel: 'tenant',
      title: '角色与权限',
      permission: 'iam:role:read',
      menuGroup: '系统与集成',
    },
  },
]
