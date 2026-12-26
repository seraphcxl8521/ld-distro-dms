<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { AppstoreOutlined, BankOutlined, TeamOutlined } from '@ant-design/icons-vue'
import { useAppStore } from '@/stores/app'

const route = useRoute()
const router = useRouter()
const appStore = useAppStore()

const selectedKeys = computed(() => [String(route.name ?? 'welcome')])

const menuItems = [
  { key: 'welcome', label: '欢迎页', icon: AppstoreOutlined },
  { key: 'platform-tenants', label: '平台 · 租户管理', icon: BankOutlined },
  { key: 'tenant-overview', label: '租户 · 运营总览', icon: TeamOutlined },
]

function handleMenuClick(info: { key: string }) {
  const target = menuItems.find((item) => item.key === info.key)
  if (target) {
    void router.push({ name: target.key })
  }
}
</script>

<template>
  <a-layout style="min-height: 100vh">
    <a-layout-sider v-model:collapsed="appStore.collapsed" collapsible>
      <div class="brand">DMS Admin</div>
      <a-menu
        theme="dark"
        mode="inline"
        :selected-keys="selectedKeys"
        :items="menuItems"
        @click="handleMenuClick"
      />
    </a-layout-sider>
    <a-layout>
      <a-layout-header class="header">
        <span class="header-title">{{ route.meta.title ?? '管理后台' }}</span>
        <a-tag color="blue">Vue 3 + Ant Design Vue</a-tag>
      </a-layout-header>
      <a-layout-content class="content">
        <RouterView />
      </a-layout-content>
    </a-layout>
  </a-layout>
</template>

<style scoped>
.brand {
  height: 56px;
  padding: 0 16px;
  color: #fff;
  font-weight: 600;
  font-size: 16px;
  line-height: 56px;
  white-space: nowrap;
  overflow: hidden;
}

.header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  background: #fff;
  padding: 0 24px;
}

.header-title {
  font-size: 16px;
  font-weight: 600;
}

.content {
  margin: 24px;
  padding: 24px;
  background: #fff;
  border-radius: 8px;
}
</style>
