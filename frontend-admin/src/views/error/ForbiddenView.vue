<script setup lang="ts">
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { useAppStore } from '@/stores/app'

const router = useRouter()
const appStore = useAppStore()

const homePath = computed(() => (appStore.channel === 'platform' ? '/platform/tenants' : '/tenant/workbench'))
</script>

<template>
  <div class="error-page">
    <el-result icon="error" title="403" sub-title="当前账号没有访问该页面的权限，如需访问请联系租户管理员分配权限点。">
      <template #extra>
        <div class="error-actions">
          <el-button @click="router.back()">返回上一页</el-button>
          <el-button type="primary" @click="router.replace(homePath)">返回首页</el-button>
        </div>
      </template>
    </el-result>
  </div>
</template>

<style scoped>
.error-page {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 100vh;
  background: var(--apple-bg-layout);
}

.error-actions {
  display: inline-flex;
  gap: 8px;
}
</style>
