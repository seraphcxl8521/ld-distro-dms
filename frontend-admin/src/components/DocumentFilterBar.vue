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
import { getQuickRange, type QuickRangeKey } from '@/utils/time'
import { buildDocumentFilterQuery } from '@/utils/documentExport'

interface Props {
  /** timeField 白名单选项 */
  timeFieldOptions: FilterOption[]
  /** sortBy 白名单选项 */
  sortByOptions: FilterOption[]
  /** 默认 timeField，缺省取 timeFieldOptions 首项 */
  defaultTimeField?: string
  /** 默认 sortBy，缺省取 sortByOptions 首项 */
  defaultSortBy?: string
  /** 默认排序方向 */
  defaultSortDir?: SortDir
  /** 查询按钮加载态 */
  loading?: boolean
}

const props = withDefaults(defineProps<Props>(), {
  defaultTimeField: undefined,
  defaultSortBy: undefined,
  defaultSortDir: 'DESC',
  loading: false,
})

const emit = defineEmits<{
  search: [query: DocumentFilterQuery]
  reset: [query: DocumentFilterQuery]
  /** 草稿筛选变化时实时通知，供导出等场景读取当前候选参数（不触发列表刷新） */
  'draft-change': [query: DocumentFilterQuery]
}>()

const QUICK_RANGES: { key: QuickRangeKey; label: string }[] = [
  { key: 'today', label: '今天' },
  { key: '7d', label: '近 7 天' },
  { key: '30d', label: '近 30 天' },
  { key: '90d', label: '近 90 天' },
]

const defaultTimeField = computed(
  () => props.defaultTimeField ?? props.timeFieldOptions[0]?.value ?? 'createdAt',
)
const defaultSortBy = computed(() => props.defaultSortBy ?? props.sortByOptions[0]?.value ?? 'createdAt')

const timeField = ref<string>(defaultTimeField.value)
const sortBy = ref<string>(defaultSortBy.value)
const sortDir = ref<SortDir>(props.defaultSortDir)
const range = ref<[string, string] | null>(null)

function handleRangeChange(value: unknown) {
  if (Array.isArray(value) && value.length === 2 && value[0] && value[1]) {
    range.value = [String(value[0]), String(value[1])]
  } else {
    range.value = null
  }
}

function applyQuickRange(key: QuickRangeKey) {
  const { from, to } = getQuickRange(key)
  range.value = [from, to]
}

function buildQuery(): DocumentFilterQuery {
  return buildDocumentFilterQuery({
    timeField: timeField.value,
    from: range.value?.[0],
    to: range.value?.[1],
    sortBy: sortBy.value,
    sortDir: sortDir.value,
  })
}

watch(
  [timeField, sortBy, sortDir, range],
  () => emit('draft-change', buildQuery()),
  { immediate: true },
)

function handleSearch() {
  emit('search', buildQuery())
}

function handleReset() {
  timeField.value = defaultTimeField.value
  sortBy.value = defaultSortBy.value
  sortDir.value = props.defaultSortDir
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
          type="datetimerange"
          class="filter-range"
          format="YYYY-MM-DD HH:mm:ss"
          value-format="YYYY-MM-DDTHH:mm:ss"
          :start-placeholder="'开始时间'"
          :end-placeholder="'结束时间'"
          @update:model-value="handleRangeChange"
        />
      </div>

      <div class="filter-quick" role="group" aria-label="快捷时间范围">
        <el-button v-for="item in QUICK_RANGES" :key="item.key" size="small" @click="applyQuickRange(item.key)">
          {{ item.label }}
        </el-button>
      </div>

      <slot />

      <div class="filter-item">
        <span class="filter-label">排序</span>
        <el-select v-model="sortBy" class="filter-select">
          <el-option v-for="item in props.sortByOptions" :key="item.value" :label="item.label" :value="item.value" />
        </el-select>
        <el-select v-model="sortDir" class="filter-dir" aria-label="排序方向">
          <el-option value="DESC" label="降序" />
          <el-option value="ASC" label="升序" />
        </el-select>
      </div>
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
  color: #6e6e73;
  font-size: 12px;
  font-weight: 500;
  line-height: 18px;
}

.filter-select {
  width: 148px;
}

.filter-dir {
  width: 88px;
  margin-left: 6px;
}

.filter-range {
  width: 360px;
}

.filter-quick {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.filter-actions {
  display: flex;
  gap: 8px;
}
</style>
