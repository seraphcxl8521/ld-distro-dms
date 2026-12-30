<script setup lang="ts">
import { ref } from 'vue'
import { Moon, Sunny } from '@element-plus/icons-vue'
import { getThemeMode, toggleThemeMode, type ThemeMode } from '@/utils/theme'

const mode = ref<ThemeMode>(getThemeMode())

function toggle() {
  mode.value = toggleThemeMode()
}
</script>

<template>
  <el-button
    link
    class="theme-toggle"
    :aria-label="mode === 'dark' ? '切换到浅色模式' : '切换到暗色模式'"
    :title="mode === 'dark' ? '切换到浅色模式' : '切换到暗色模式'"
    @click="toggle"
  >
    <el-icon class="theme-toggle-icon">
      <Sunny v-if="mode === 'dark'" />
      <Moon v-else />
    </el-icon>
    <span>{{ mode === 'dark' ? '浅色' : '暗色' }}</span>
  </el-button>
</template>

<style scoped>
.theme-toggle {
  color: var(--apple-text-secondary);
  font-size: 12px;
  gap: 4px;
}
.theme-toggle:hover {
  color: var(--apple-text);
}
.theme-toggle-icon {
  font-size: 14px;
}
</style>
