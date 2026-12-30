<script lang="ts">
import type { SortDir } from '@/api/types'

/** 下拉选项（timeField / sortBy 服务端白名单） */
export interface FilterOption {
  label: string
  value: string
}

/** 通用单据查询参数：时间范围语义为左闭右开 [from, to) */
export interface DocumentFilterQuery {
  timeField: string
  from: string | undefined
  to: string | undefined
  sortBy: string
  sortDir: SortDir
}
</script>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { dateRangeToTimeRange, getQuickDateRange, type QuickRangeKey } from '@/utils/time'
import { buildDocumentFilterQuery } from '@/utils/documentExport'

interface Props {
  /** timeField 白名单选项 */
  timeFieldOptions: FilterOption[]
  /** 默认 timeField，缺省取 timeFieldOptions 首项 */
  defaultTimeField?: string
  /** 当前表格排序字段（由表头排序驱动） */
  sortBy?: string
  /** 当前表格排序方向（由表头排序驱动） */
  sortDir?: SortDir
  /** 查询按钮加载态 */
  loading?: boolean
}

const props = withDefaults(defineProps<Props>(), {
  defaultTimeField: undefined,
  sortBy: 'createdAt',
  sortDir: 'DESC',
  loading: false,
})

const emit = defineEmits<{
  search: [query: DocumentFilterQuery]
  reset: [query: DocumentFilterQuery]
  /** 草稿筛选变化时实时通知，供导出等场景读取当前候选参数（不触发列表刷新） */
  'draft-change': [query: DocumentFilterQuery]
}>()

const QUICK_RANGES: { key: QuickRangeKey; label: string }[] = [
  { key: 'today', label: '今日' },
  { key: 'yesterday', label: '昨日' },
  { key: '7d', label: '近 7 天' },
  { key: '30d', label: '近 30 天' },
  { key: 'thisMonth', label: '本月' },
  { key: 'lastMonth', label: '上月' },
]

const shortcuts = QUICK_RANGES.map(({ key, label }) => ({
  text: label,
  value: () => getQuickDateRange(key),
}))

const defaultTimeField = computed(
  () => props.defaultTimeField ?? props.timeFieldOptions[0]?.value ?? 'createdAt',
)

const timeField = ref<string>(defaultTimeField.value)
const range = ref<[string, string] | null>(null)

function handleRangeChange(value: unknown) {
  if (Array.isArray(value) && value.length === 2 && value[0] && value[1]) {
    range.value = [String(value[0]), String(value[1])]
  } else {
    range.value = null
  }
}

function buildQuery(): DocumentFilterQuery {
  const timeRange = range.value ? dateRangeToTimeRange(range.value[0], range.value[1]) : null
  return buildDocumentFilterQuery({
    timeField: timeField.value,
    from: timeRange?.from,
    to: timeRange?.to,
    sortBy: props.sortBy,
    sortDir: props.sortDir,
  })
}

watch(
  [timeField, () => props.sortBy, () => props.sortDir, range],
  () => emit('draft-change', buildQuery()),
  { immediate: true },
)

function handleSearch() {
  emit('search', buildQuery())
}

function handleReset() {
  timeField.value = defaultTimeField.value
  range.value = null
  emit('reset', buildQuery())
}
</script>

<template>
  <div class="document-filter-bar apple-card">
    <div class="filter-fields">
      <div class="filter-item">
        <span class="filter-label">时间字段</span>
        <el-select v-model="timeField" class="filter-select">
          <el-option v-for="item in props.timeFieldOptions" :key="item.value" :label="item.label" :value="item.value" />
        </el-select>
      </div>

      <div class="filter-item">
        <span class="filter-label">时间范围</span>
        <el-date-picker
          :model-value="range"
          type="daterange"
          class="filter-range"
          format="YYYY-MM-DD"
          value-format="YYYY-MM-DD"
          range-separator="至"
          start-placeholder="开始日期"
          end-placeholder="结束日期"
          clearable
          unlink-panels
          :shortcuts="shortcuts"
          @update:model-value="handleRangeChange"
        />
      </div>

      <slot />
    </div>

    <div class="filter-actions">
      <el-button type="primary" :loading="props.loading" @click="handleSearch">查询</el-button>
      <el-button @click="handleReset">重置</el-button>
    </div>
  </div>
</template>

<style scoped>
.document-filter-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  justify-content: space-between;
  gap: 12px 16px;
  margin-bottom: 16px;
}

.filter-fields {
  display: flex;
  flex: 1;
  flex-wrap: wrap;
  align-items: flex-end;
  gap: 12px;
  min-width: 0;
}

.filter-item {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.filter-label {
  color: var(--apple-text-secondary);
  font-size: 12px;
  font-weight: 500;
  line-height: 18px;
}

.filter-select {
  width: 148px;
}

.filter-range {
  width: 260px;
}

.filter-actions {
  display: flex;
  gap: 8px;
}
</style>
