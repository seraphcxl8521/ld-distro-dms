<script setup lang="ts">
import { computed, ref, watch, type Component } from 'vue'
import { useRoute, useRouter, type RouteRecordRaw } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  ArrowDown,
  ChatDotRound,
  Connection,
  DataAnalysis,
  Document,
  Expand,
  Fold,
  Key,
  Lock,
  OfficeBuilding,
  Odometer,
  ShoppingCart,
  SwitchButton,
  UserFilled,
  Wallet,
} from '@element-plus/icons-vue'
import { useAppStore } from '@/stores/app'
import { usePlatformAuthStore } from '@/stores/platformAuth'
import { useTenantAuthStore } from '@/stores/tenantAuth'
import { hasPermission } from '@/utils/permission'
import ChangePasswordModal from './ChangePasswordModal.vue'
import AssistantDrawer from '@/components/assistant/AssistantDrawer.vue'
import ThemeToggle from '@/components/ThemeToggle.vue'
import { applyTenantTheme, applyTenantTitle, clearTenantTheme } from '@/utils/theme'

const route = useRoute()
const router = useRouter()
const appStore = useAppStore()
const platformAuth = usePlatformAuthStore()
const tenantAuth = useTenantAuthStore()

const channel = computed<'platform' | 'tenant'>(() => (route.meta.channel === 'platform' ? 'platform' : 'tenant'))
const passwordModalOpen = ref(false)
const assistantOpen = ref(false)

/** 侧边栏图标按业务域映射（标题与权限来自模块化路由 meta） */
const MENU_ICONS: Record<string, Component> = {
  'platform-tenants': OfficeBuilding,
  'platform-admins': Key,
  'tenant-workbench': Odometer,
  'tenant-distributors': UserFilled,
  'tenant-distributor-tiers': UserFilled,
  'tenant-orders': ShoppingCart,
  'tenant-order-items': ShoppingCart,
  'tenant-reverse-orders': ShoppingCart,
  'tenant-commission-rules': DataAnalysis,
  'tenant-commission-records': DataAnalysis,
  'tenant-commission-reversals': DataAnalysis,
  'tenant-settlement-accounts': Wallet,
  'tenant-settlement-ledger': Wallet,
  'tenant-settlement-withdrawals': Wallet,
  'tenant-settlement-payouts': Wallet,
  'tenant-system-setting': Connection,
  'tenant-system-channels': Connection,
  'tenant-system-callbacks': Connection,
  'tenant-system-audit-logs': Document,
  'tenant-system-users': Key,
  'tenant-system-roles': Key,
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
      icon: MENU_ICONS[String(record.name)] ?? Connection,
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

const openedGroups = computed(() =>
  sidebarGroups.value.filter((entry) => entry.group).map((entry) => `group-${entry.group}`),
)

const brandLogo = computed(() =>
  channel.value === 'tenant' ? tenantAuth.user?.tenantLogoUrl ?? '' : '',
)

const brandName = computed(() => {
  if (channel.value === 'platform') return 'DMS 平台端'
  return tenantAuth.user?.tenantName?.trim() || 'DMS 运营后台'
})

function syncBranding() {
  if (channel.value === 'platform') {
    clearTenantTheme()
    applyTenantTitle(null, 'DMS 平台端')
    return
  }
  applyTenantTheme(tenantAuth.user?.tenantThemeColor)
  applyTenantTitle(tenantAuth.user?.tenantName)
}

watch(
  () => [channel.value, tenantAuth.user?.tenantName, tenantAuth.user?.tenantThemeColor],
  syncBranding,
  { immediate: true },
)

function handleMenuClick(index: string) {
  void router.push({ name: String(index) })
}

const accountName = computed(() =>
  channel.value === 'platform' ? platformAuth.admin?.username ?? '' : tenantAuth.user?.username ?? '',
)

let loggingOut = false

async function handleAccountMenu(command: string | number | object) {
  if (command === 'change-password') {
    passwordModalOpen.value = true
    return
  }
  if (command === 'agent-grants') {
    void router.push('/tenant/profile/agent-grants')
    return
  }
  if (command === 'logout') {
    loggingOut = true
    const loginPath = channel.value === 'platform' ? '/platform/login' : '/tenant/login'
    try {
      if (channel.value === 'platform') {
        await platformAuth.logout()
      } else {
        await tenantAuth.logout()
      }
      ElMessage.success('已退出登录')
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
  <div class="admin-layout">
    <aside class="sidebar" :class="{ 'sidebar-collapsed': appStore.collapsed }">
      <div class="brand">
        <img v-if="brandLogo" :src="brandLogo" class="brand-logo-img" alt="租户标志" />
        <el-icon v-else class="brand-logo"><OfficeBuilding /></el-icon>
        <span v-if="!appStore.collapsed" class="brand-text" :title="brandName">{{ brandName }}</span>
      </div>
      <el-menu
        class="sidebar-menu"
        :collapse="appStore.collapsed"
        :collapse-transition="false"
        :default-active="selectedKeys[0]"
        :default-openeds="openedGroups"
        @select="handleMenuClick"
      >
        <template v-for="group in sidebarGroups" :key="group.group ?? group.items[0]?.key">
          <el-sub-menu v-if="group.group" :index="`group-${group.group}`" popper-class="sidebar-menu-popper">
            <template #title>
              <el-icon><component :is="group.items[0]?.icon ?? Connection" /></el-icon>
              <span>{{ group.group }}</span>
            </template>
            <el-menu-item v-for="item in group.items" :key="item.key" :index="item.key">
              <el-icon><component :is="item.icon" /></el-icon>
              <template #title>{{ item.label }}</template>
            </el-menu-item>
          </el-sub-menu>
          <template v-else>
            <el-menu-item v-for="item in group.items" :key="item.key" :index="item.key">
              <el-icon><component :is="item.icon" /></el-icon>
              <template #title>{{ item.label }}</template>
            </el-menu-item>
          </template>
        </template>
      </el-menu>
    </aside>
    <div class="layout-main">
      <header class="glass-header apple-glass-bar">
        <div class="header-left">
          <el-button
            text
            class="collapse-btn"
            :aria-label="appStore.collapsed ? '展开侧边栏' : '折叠侧边栏'"
            @click="appStore.toggleCollapsed()"
          >
            <el-icon>
              <Expand v-if="appStore.collapsed" />
              <Fold v-else />
            </el-icon>
          </el-button>
          <span class="page-title">{{ route.meta.title ?? '管理后台' }}</span>
        </div>
        <div class="header-right">
          <el-button text class="assistant-entry" @click="assistantOpen = true">
            <span class="assistant-entry-content">
              <el-icon><ChatDotRound /></el-icon>
              <span>AI助手</span>
            </span>
          </el-button>
          <ThemeToggle />
          <el-dropdown placement="bottom-end" @command="handleAccountMenu">
            <el-button text class="account-btn">
              <span class="account-btn-content">
                <span class="account-name">{{ accountName || '当前账号' }}</span>
                <el-icon><ArrowDown /></el-icon>
              </span>
            </el-button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="change-password">
                  <el-icon><Lock /></el-icon>
                  <span>修改密码</span>
                </el-dropdown-item>
                <el-dropdown-item v-if="channel === 'tenant'" command="agent-grants">
                  <el-icon><Connection /></el-icon>
                  <span>已授权 AI 应用</span>
                </el-dropdown-item>
                <el-dropdown-item divided command="logout">
                  <el-icon><SwitchButton /></el-icon>
                  <span>退出登录</span>
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </header>
      <main class="content">
        <RouterView />
      </main>
    </div>
    <ChangePasswordModal v-model:open="passwordModalOpen" :channel="channel" />
    <AssistantDrawer v-model="assistantOpen" :channel="channel" />
  </div>
</template>

<style scoped>
.admin-layout {
  display: flex;
  height: 100vh;
  overflow: hidden;
  background: var(--apple-bg-layout);
}

.sidebar {
  display: flex;
  flex-shrink: 0;
  flex-direction: column;
  width: 220px;
  background: var(--apple-bg-sidebar);
  border-right: 1px solid var(--apple-border);
  overflow: hidden;
  transition: width 0.2s ease;
}

.sidebar-collapsed {
  width: 64px;
}

.brand {
  display: flex;
  flex-shrink: 0;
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
  flex-shrink: 0;
}

.brand-logo-img {
  width: 24px;
  height: 24px;
  border-radius: 6px;
  flex-shrink: 0;
  object-fit: contain;
}

.brand-text {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.sidebar-menu {
  flex: 1;
  min-height: 0;
  overflow-x: hidden;
  overflow-y: auto;
  scrollbar-width: thin;
  scrollbar-color: var(--apple-border-strong) transparent;
  --el-menu-bg-color: transparent;
  --el-menu-hover-bg-color: var(--apple-bg-hover);
  --el-menu-active-color: var(--apple-primary);
  border-right: none;
}

.sidebar-menu::-webkit-scrollbar {
  width: 6px;
}

.sidebar-menu::-webkit-scrollbar-thumb {
  border-radius: 3px;
  background: var(--apple-border-strong);
}

.sidebar-menu::-webkit-scrollbar-track {
  background: transparent;
}

.sidebar-menu :deep(.el-menu-item),
.sidebar-menu :deep(.el-sub-menu__title) {
  color: var(--apple-text);
  font-size: 13px;
}

.sidebar-menu :deep(.el-menu-item:hover),
.sidebar-menu :deep(.el-sub-menu__title:hover) {
  background: var(--apple-bg-hover);
}

.sidebar-menu :deep(.el-menu-item.is-active) {
  background: var(--el-color-primary-light-9);
  color: var(--apple-primary);
  font-weight: 500;
}

.sidebar-menu :deep(.el-sub-menu.is-active > .el-sub-menu__title) {
  color: var(--apple-primary);
}

.sidebar-menu :deep(.el-sub-menu .el-menu) {
  background: transparent;
}

.sidebar-menu.el-menu--collapse :deep(.el-sub-menu__title) {
  justify-content: center;
  padding: 0;
}

.layout-main {
  display: flex;
  flex: 1;
  flex-direction: column;
  min-width: 0;
  min-height: 0;
}

.glass-header {
  position: sticky;
  top: 0;
  z-index: 10;
  display: flex;
  align-items: center;
  justify-content: space-between;
  height: 56px;
  padding: 0 20px 0 8px;
  background: var(--apple-bar-translucent);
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

.account-btn {
  color: var(--apple-text);
}

.assistant-entry {
  color: var(--apple-text);
}

.assistant-entry-content {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.account-btn-content {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.content {
  display: flex;
  flex: 1;
  flex-direction: column;
  min-height: 0;
  padding: 20px 24px;
  overflow: auto;
}

.content > :not(.document-page) {
  flex-shrink: 0;
}
</style>
