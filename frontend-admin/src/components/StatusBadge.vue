<script setup lang="ts">
export type StatusBadgeTone = 'success' | 'warning' | 'error' | 'info' | 'neutral'

interface Props {
  /** Apple HIG 语义色 */
  tone?: StatusBadgeTone
  /** 徽章文案，也可使用默认插槽 */
  label?: string
}

const props = withDefaults(defineProps<Props>(), {
  tone: 'neutral',
  label: '',
})
</script>

<template>
  <span class="status-badge" :class="`is-${props.tone}`">
    <slot>{{ props.label }}</slot>
  </span>
</template>

<style scoped>
.status-badge {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 1px 8px;
  border-radius: 6px;
  font-size: 12px;
  font-weight: 500;
  line-height: 20px;
  white-space: nowrap;
}

.status-badge.is-success {
  color: var(--apple-success-text);
  background: rgba(52, 199, 89, 0.14);
}

.status-badge.is-warning {
  color: var(--apple-warning-text);
  background: rgba(255, 149, 0, 0.14);
}

.status-badge.is-error {
  color: var(--apple-error-text);
  background: rgba(255, 59, 48, 0.12);
}

.status-badge.is-info {
  color: var(--apple-primary);
  background: rgba(0, 113, 227, 0.12);
}

.status-badge.is-neutral {
  color: var(--apple-text-secondary);
  background: rgba(134, 134, 139, 0.14);
}
</style>
