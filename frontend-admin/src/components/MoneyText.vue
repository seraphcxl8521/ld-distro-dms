<script setup lang="ts">
import { computed } from 'vue'
import { formatCentsToYuan } from '@/utils/format'

interface Props {
  /** 整型金额（分） */
  cents: number | null | undefined
  /** 是否显示人民币前缀 ¥ */
  showSymbol?: boolean
  /** 是否按正负着色（正绿负红） */
  colorize?: boolean
}

const props = withDefaults(defineProps<Props>(), {
  showSymbol: true,
  colorize: true,
})

const formatted = computed(() => formatCentsToYuan(props.cents))
const isEmpty = computed(() => formatted.value === '-')

const display = computed(() => {
  const text = formatted.value
  if (isEmpty.value || !props.showSymbol) return text
  return text.startsWith('-') ? `-¥${text.slice(1)}` : `¥${text}`
})

const toneClass = computed(() => {
  if (!props.colorize || isEmpty.value) return ''
  const value = Number(props.cents)
  if (value > 0) return 'is-positive'
  if (value < 0) return 'is-negative'
  return ''
})
</script>

<template>
  <span class="money-text tabular-nums" :class="toneClass" :style="{ fontVariantNumeric: 'tabular-nums' }">
    {{ display }}
  </span>
</template>

<style scoped>
.money-text {
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.money-text.is-positive {
  color: var(--apple-success-text);
}

.money-text.is-negative {
  color: var(--apple-error-text);
}
</style>
