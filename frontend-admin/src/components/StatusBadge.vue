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
  color: #248a3d;
  background: rgba(52, 199, 89, 0.14);
}

.status-badge.is-warning {
  color: #b25000;
  background: rgba(255, 149, 0, 0.14);
}

.status-badge.is-error {
  color: #d70015;
  background: rgba(255, 59, 48, 0.12);
}

.status-badge.is-info {
  color: #0071e3;
  background: rgba(0, 113, 227, 0.12);
}

.status-badge.is-neutral {
  color: #6e6e73;
  background: rgba(134, 134, 139, 0.14);
}
</style>
