<script setup lang="ts">
import { computed, h, ref, watch, type Component } from 'vue'
import { useRoute, useRouter, type RouteRecordRaw } from 'vue-router'
import { message } from 'ant-design-vue'
import type { ItemType } from 'ant-design-vue/es/menu'
import {
  ApiOutlined,
  BankOutlined,
  DashboardOutlined,
  DownOutlined,
  LockOutlined,
  LogoutOutlined,
  MenuFoldOutlined,
  MenuUnfoldOutlined,
  PercentageOutlined,
  SafetyCertificateOutlined,
  ShoppingCartOutlined,
  TeamOutlined,
  WalletOutlined,
} from '@ant-design/icons-vue'
import { useAppStore } from '@/stores/app'
import { usePlatformAuthStore } from '@/stores/platformAuth'
import { useTenantAuthStore } from '@/stores/tenantAuth'
import { hasPermission } from '@/utils/permission'
import ChangePasswordModal from './ChangePasswordModal.vue'

const route = useRoute()
const router = useRouter()
const appStore = useAppStore()
const platformAuth = usePlatformAuthStore()
const tenantAuth = useTenantAuthStore()

const channel = computed<'platform' | 'tenant'>(() => (route.meta.channel === 'platform' ? 'platform' : 'tenant'))
const passwordModalOpen = ref(false)

/** 侧边栏图标按业务域映射（标题与权限来自模块化路由 meta） */
const MENU_ICONS: Record<string, Component> = {
  'platform-tenants': BankOutlined,
  'platform-admins': SafetyCertificateOutlined,
  'tenant-workbench': DashboardOutlined,
  'tenant-distributors': TeamOutlined,
  'tenant-distributor-tiers': TeamOutlined,
  'tenant-orders': ShoppingCartOutlined,
  'tenant-order-items': ShoppingCartOutlined,
  'tenant-reverse-orders': ShoppingCartOutlined,
  'tenant-commission-rules': PercentageOutlined,
  'tenant-commission-records': PercentageOutlined,
  'tenant-commission-reversals': PercentageOutlined,
  'tenant-settlement-accounts': WalletOutlined,
  'tenant-settlement-ledger': WalletOutlined,
  'tenant-settlement-withdrawals': WalletOutlined,
  'tenant-settlement-payouts': WalletOutlined,
  'tenant-system-setting': ApiOutlined,
  'tenant-system-channels': ApiOutlined,
  'tenant-system-callbacks': ApiOutlined,
  'tenant-system-users': SafetyCertificateOutlined,
  'tenant-system-roles': SafetyCertificateOutlined,
}

interface SidebarItem {
  key: string
  label: string
  icon: Component
}

interface SidebarGroup {
  group?: string
  items: SidebarItem[]
}

function collectMenu(rawRoutes: readonly RouteRecordRaw[], permissions: readonly string[]): SidebarGroup[] {
  const groups: SidebarGroup[] = []
  for (const record of rawRoutes) {
    const meta = record.meta ?? {}
    if (meta.hidden || !meta.channel || !record.name) continue
    if (!hasPermission(permissions, meta.permission)) continue
    const item: SidebarItem = {
      key: String(record.name),
      label: meta.title ?? String(record.name),
      icon: MENU_ICONS[String(record.name)] ?? ApiOutlined,
    }
    const existing = groups.find((group) => group.group === meta.menuGroup)
    if (meta.menuGroup && existing) {
      existing.items.push(item)
    } else {
      groups.push({ group: meta.menuGroup, items: [item] })
    }
  }
  return groups
}

const sidebarGroups = computed<SidebarGroup[]>(() => {
  const matched = route.matched[0]
  const children = (matched?.children ?? []) as readonly RouteRecordRaw[]
  const permissions = channel.value === 'platform' ? [] : tenantAuth.permissions
  return collectMenu(children, permissions)
})

const selectedKeys = computed(() => [String(route.meta.activeMenu ?? route.name ?? '')])

const menuItems = computed<ItemType[]>(() =>
  sidebarGroups.value.flatMap<ItemType>((group) => {
    const items: ItemType[] = group.items.map((item) => ({
      key: item.key,
      label: item.label,
      icon: () => h(item.icon),
    }))
    if (!group.group) return items
    return [{ type: 'group', key: `group-${group.group}`, label: group.group, children: items }]
  }),
)

function handleMenuClick(info: { key: string | number }) {
  void router.push({ name: String(info.key) })
}

const channelLabel = computed(() => (channel.value === 'platform' ? '平台管理端' : '租户运营后台'))

const identityLabel = computed(() => {
  if (channel.value === 'platform') {
    return platformAuth.admin?.username ?? ''
  }
  let tenantCode = ''
  try {
    tenantCode = localStorage.getItem('dms_tenant_code') ?? ''
  } catch {
    tenantCode = ''
  }
  const username = tenantAuth.user?.username ?? ''
  return tenantCode ? `${tenantCode} · ${username}` : username
})

const accountName = computed(() =>
  channel.value === 'platform' ? platformAuth.admin?.username ?? '' : tenantAuth.user?.username ?? '',
)

let loggingOut = false

async function handleAccountMenu(info: { key: string | number }) {
  if (info.key === 'change-password') {
    passwordModalOpen.value = true
    return
  }
  if (info.key === 'logout') {
    loggingOut = true
    const loginPath = channel.value === 'platform' ? '/platform/login' : '/tenant/login'
    try {
      if (channel.value === 'platform') {
        await platformAuth.logout()
      } else {
        await tenantAuth.logout()
      }
      message.success('已退出登录')
    } finally {
      loggingOut = false
    }
    await router.replace(loginPath)
  }
}

// 会话被 401 / 停用等中断态清理后，确保离开受保护页面
watch(
  () => (channel.value === 'platform' ? platformAuth.isAuthenticated : tenantAuth.isAuthenticated),
  (authenticated) => {
    if (!authenticated && !loggingOut && route.meta.channel) {
      const loginPath = channel.value === 'platform' ? '/platform/login' : '/tenant/login'
      if (router.currentRoute.value.path !== loginPath) {
        void router.replace({ path: loginPath, query: { redirect: route.fullPath } })
      }
    }
  },
)
</script>

<template>
  <a-layout class="admin-layout">
    <a-layout-sider
      v-model:collapsed="appStore.collapsed"
      class="sidebar"
      :width="220"
      :collapsed-width="64"
      theme="light"
      :trigger="null"
    >
      <div class="brand">
        <BankOutlined class="brand-logo" />
        <span v-if="!appStore.collapsed" class="brand-text">DMS {{ channel === 'platform' ? '平台端' : '运营后台' }}</span>
      </div>
      <a-menu
        theme="light"
        mode="inline"
        class="sidebar-menu"
        :inline-collapsed="appStore.collapsed"
        :selected-keys="selectedKeys"
        :items="menuItems"
        @click="handleMenuClick"
      />
    </a-layout-sider>
    <a-layout>
      <a-layout-header class="glass-header">
        <div class="header-left">
          <a-button type="text" class="collapse-btn" :aria-label="appStore.collapsed ? '展开侧边栏' : '折叠侧边栏'" @click="appStore.toggleCollapsed()">
            <MenuUnfoldOutlined v-if="appStore.collapsed" />
            <MenuFoldOutlined v-else />
          </a-button>
          <span class="page-title">{{ route.meta.title ?? '管理后台' }}</span>
        </div>
        <div class="header-right">
          <a-tag class="channel-tag">{{ channelLabel }}</a-tag>
          <span v-if="identityLabel" class="identity tabular-nums">{{ identityLabel }}</span>
          <a-dropdown placement="bottomRight">
            <a-button type="text" class="account-btn">
              <span class="account-name">{{ accountName || '当前账号' }}</span>
              <DownOutlined />
            </a-button>
            <template #overlay>
              <a-menu @click="handleAccountMenu">
                <a-menu-item key="change-password">
                  <LockOutlined />
                  <span>修改密码</span>
                </a-menu-item>
                <a-menu-divider />
                <a-menu-item key="logout">
                  <LogoutOutlined />
                  <span>退出登录</span>
                </a-menu-item>
              </a-menu>
            </template>
          </a-dropdown>
        </div>
      </a-layout-header>
      <a-layout-content class="content">
        <RouterView />
      </a-layout-content>
    </a-layout>
    <ChangePasswordModal v-model:open="passwordModalOpen" :channel="channel" />
  </a-layout>
</template>

<style scoped>
.admin-layout {
  min-height: 100vh;
  background: var(--apple-bg-layout);
}

.sidebar {
  background: #f5f5f7 !important;
  border-right: 1px solid #e5e5ea;
}

.sidebar :deep(.ant-layout-sider-children) {
  display: flex;
  flex-direction: column;
}

.brand {
  display: flex;
  align-items: center;
  gap: 8px;
  height: 56px;
  padding: 0 20px;
  color: var(--apple-text);
  font-size: 15px;
  font-weight: 600;
  white-space: nowrap;
  overflow: hidden;
}

.brand-logo {
  color: var(--apple-primary);
  font-size: 18px;
}

.sidebar-menu {
  flex: 1;
  background: transparent;
  border-inline-end: none !important;
}

.sidebar-menu :deep(.ant-menu-item-selected) {
  background: rgba(0, 113, 227, 0.1);
  color: var(--apple-primary);
  font-weight: 500;
}

.sidebar-menu :deep(.ant-menu-item-group-title) {
  padding: 12px 20px 4px;
  color: var(--apple-text-tertiary);
  font-size: 12px;
  font-weight: 500;
}

.glass-header {
  position: sticky;
  top: 0;
  z-index: 10;
  display: flex;
  align-items: center;
  justify-content: space-between;
  height: 56px;
  line-height: 56px;
  padding: 0 20px 0 8px;
  background: rgba(255, 255, 255, 0.78);
  -webkit-backdrop-filter: blur(16px);
  backdrop-filter: blur(16px);
  border-bottom: 1px solid var(--apple-border);
}

.header-left,
.header-right {
  display: flex;
  align-items: center;
  gap: 12px;
}

.page-title {
  font-size: 16px;
  font-weight: 600;
  color: var(--apple-text);
}

.channel-tag {
  margin: 0;
  color: var(--apple-primary);
  background: rgba(0, 113, 227, 0.08);
  border-color: rgba(0, 113, 227, 0.2);
  border-radius: 999px;
}

.identity {
  font-size: 13px;
  color: var(--apple-text-secondary);
}

.account-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 0 8px;
  color: var(--apple-text);
}

.content {
  padding: 20px 24px;
}
</style>
