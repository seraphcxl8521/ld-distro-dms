import { ref, type Ref } from 'vue'
import type { SortDir } from '@/api/types'

/** el-table sort-change 事件载荷 */
export interface TableSortChange {
  prop: string | null
  order: 'ascending' | 'descending' | null
}

/** 表头排序状态：排序字段与方向由表头上下箭头驱动 */
export interface TableSortState {
  sortBy: Ref<string>
  sortDir: Ref<SortDir>
  defaultSort: { prop: string; order: 'ascending' | 'descending' }
  handleSortChange: (change: TableSortChange) => void
  resetSort: (table?: { clearSort?: () => void } | null) => void
}

export function useTableSort(options: {
  defaultSortBy: string
  defaultSortDir?: SortDir
  onChange: (sortBy: string, sortDir: SortDir) => void
}): TableSortState {
  const defaultSortDir = options.defaultSortDir ?? 'DESC'
  const sortBy = ref(options.defaultSortBy)
  const sortDir = ref<SortDir>(defaultSortDir)
  const defaultSort = {
    prop: options.defaultSortBy,
    order: defaultSortDir === 'ASC' ? ('ascending' as const) : ('descending' as const),
  }

  function apply(nextBy: string, nextDir: SortDir) {
    sortBy.value = nextBy
    sortDir.value = nextDir
    options.onChange(nextBy, nextDir)
  }

  function handleSortChange(change: TableSortChange) {
    if (!change.order || !change.prop) {
      apply(options.defaultSortBy, defaultSortDir)
      return
    }
    apply(change.prop, change.order === 'ascending' ? 'ASC' : 'DESC')
  }

  function resetSort(table?: { clearSort?: () => void } | null) {
    table?.clearSort?.()
    sortBy.value = options.defaultSortBy
    sortDir.value = defaultSortDir
  }

  return { sortBy, sortDir, defaultSort, handleSortChange, resetSort }
}
