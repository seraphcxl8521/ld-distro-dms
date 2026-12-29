import type { RouteRecordRaw } from 'vue-router'

/** 租户端 · 结算与财务分组 */
export const settlementRoutes: RouteRecordRaw[] = [
  {
    path: '/tenant/settlement/accounts',
    name: 'tenant-settlement-accounts',
    component: () => import('@/views/tenant/settlement/SettlementAccountListView.vue'),
    meta: {
      channel: 'tenant',
      title: '结算账户',
      permission: 'settlement:read',
      menuGroup: '结算与财务',
    },
  },
  {
    path: '/tenant/settlement/ledger',
    name: 'tenant-settlement-ledger',
    component: () => import('@/views/tenant/settlement/SettlementLedgerListView.vue'),
    meta: {
      channel: 'tenant',
      title: '资金流水',
      permission: 'settlement:read',
      menuGroup: '结算与财务',
    },
  },
  {
    path: '/tenant/settlement/withdrawals',
    name: 'tenant-settlement-withdrawals',
    component: () => import('@/views/tenant/settlement/WithdrawalListView.vue'),
    meta: {
      channel: 'tenant',
      title: '提现申请',
      permission: 'settlement:read',
      menuGroup: '结算与财务',
    },
  },
  {
    path: '/tenant/settlement/payouts',
    name: 'tenant-settlement-payouts',
    component: () => import('@/views/tenant/settlement/PayoutListView.vue'),
    meta: {
      channel: 'tenant',
      title: '打款执行单',
      permission: 'settlement:read',
      menuGroup: '结算与财务',
    },
  },
]
