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
    <el-result icon="warning" title="404" sub-title="页面不存在或已被移除，请检查访问地址。">
      <template #extra>
        <el-button type="primary" @click="router.replace(homePath)">返回首页</el-button>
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
</style>
