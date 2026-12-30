<script setup lang="ts">
import { ref, watch } from 'vue'
import { ArrowLeft, ArrowRight } from '@element-plus/icons-vue'

const props = withDefaults(
  defineProps<{
    pageNo: number
    hasNext: boolean
    pageSize?: number
    pageSizes?: number[]
    loading?: boolean
  }>(),
  {
    pageSize: 20,
    pageSizes: () => [10, 20, 50, 100],
    loading: false,
  },
)

const emit = defineEmits<{
  prev: []
  next: []
  'size-change': [size: number]
  jump: [page: number]
}>()

const jumpPage = ref<number>(props.pageNo)

watch(
  () => props.pageNo,
  (value) => {
    jumpPage.value = value
  },
)

function handleSizeChange(value: number | string) {
  emit('size-change', Number(value))
}

function handleJump() {
  const target = Number(jumpPage.value)
  if (!Number.isFinite(target) || target < 1) return
  emit('jump', Math.floor(target))
}
</script>

<template>
  <div class="document-pager">
    <el-button
      size="small"
      :disabled="props.loading || props.pageNo <= 1"
      :icon="ArrowLeft"
      @click="emit('prev')"
    >
      上一页
    </el-button>
    <span class="pager-current tabular-nums">第 {{ props.pageNo }} 页</span>
    <el-button
      size="small"
      :disabled="props.loading || !props.hasNext"
      @click="emit('next')"
    >
      下一页
      <el-icon class="el-icon--right"><ArrowRight /></el-icon>
    </el-button>
    <span class="pager-size">
      每页
      <el-select
        :model-value="props.pageSize"
        size="small"
        class="page-size-select"
        @change="handleSizeChange"
      >
        <el-option v-for="size in props.pageSizes" :key="size" :label="String(size)" :value="size" />
      </el-select>
      条
    </span>
    <span class="pager-jump">
      跳至
      <el-input-number
        v-model="jumpPage"
        size="small"
        :min="1"
        :controls="false"
        class="page-jump-input"
        @keyup.enter="handleJump"
      />
      页
      <el-button size="small" @click="handleJump">跳转</el-button>
    </span>
  </div>
</template>

<style scoped>
.document-pager {
  display: inline-flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px 12px;
}

.pager-current {
  min-width: 64px;
  color: var(--apple-text-secondary);
  font-size: 13px;
  text-align: center;
}

.pager-size,
.pager-jump {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  color: var(--apple-text-secondary);
  font-size: 13px;
}

.page-size-select {
  width: 74px;
}

.page-jump-input {
  width: 64px;
}
</style>
