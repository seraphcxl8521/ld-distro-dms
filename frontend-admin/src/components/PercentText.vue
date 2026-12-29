<script setup lang="ts">
import { computed } from 'vue'
import { formatBpsToPercent } from '@/utils/format'

interface Props {
  /** 整型比例（万分比，10000 = 100%） */
  bps: number | null | undefined
}

const props = defineProps<Props>()

const display = computed(() => formatBpsToPercent(props.bps))
</script>

<template>
  <span class="percent-text tabular-nums" :style="{ fontVariantNumeric: 'tabular-nums' }">
    {{ display }}
  </span>
</template>

<style scoped>
.percent-text {
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}
</style>
