<script setup lang="ts">
interface Props {
  /** 页面标题 */
  title: string
  /** 页面副标题说明 */
  subtitle?: string
}

const props = withDefaults(defineProps<Props>(), {
  subtitle: '',
})
</script>

<template>
  <header class="page-header">
    <div class="page-header-main">
      <h1 class="page-header-title">{{ props.title }}</h1>
      <p v-if="props.subtitle || $slots.subtitle" class="page-header-subtitle">
        <slot name="subtitle">{{ props.subtitle }}</slot>
      </p>
    </div>
    <div v-if="$slots.extra" class="page-header-extra">
      <slot name="extra" />
    </div>
  </header>
</template>

<style scoped>
.page-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 16px;
}

.page-header-main {
  min-width: 0;
}

.page-header-title {
  margin: 0;
  color: var(--apple-text);
  font-size: 20px;
  font-weight: 600;
  line-height: 28px;
}

.page-header-subtitle {
  margin: 4px 0 0;
  color: var(--apple-text-secondary);
  font-size: 13px;
  line-height: 20px;
}

.page-header-extra {
  display: flex;
  flex-shrink: 0;
  align-items: center;
  gap: 8px;
}
</style>
