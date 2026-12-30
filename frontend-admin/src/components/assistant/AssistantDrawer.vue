<script setup lang="ts">
import type { AuthChannel } from '@/api/http'
import AssistantPanel from './AssistantPanel.vue'

defineProps<{
  modelValue: boolean
  channel: AuthChannel
}>()

const emit = defineEmits<{
  'update:modelValue': [value: boolean]
}>()
</script>

<template>
  <el-drawer
    :model-value="modelValue"
    :with-header="false"
    direction="rtl"
    size="520px"
    class="assistant-drawer"
    @update:model-value="emit('update:modelValue', $event)"
  >
    <!-- 按通道重建面板：切换通道时中止旧流式请求并重载对应通道会话 -->
    <AssistantPanel v-if="modelValue" :key="channel" :channel="channel" @close="emit('update:modelValue', false)" />
  </el-drawer>
</template>

<style>
.assistant-drawer .el-drawer__body {
  padding: 0;
}
</style>
