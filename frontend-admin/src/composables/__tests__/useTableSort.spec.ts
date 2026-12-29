import { describe, expect, it, vi } from 'vitest'
import { useTableSort } from '@/composables/useTableSort'

describe('useTableSort', () => {
  it('表头升序/降序触发变更并同步状态', () => {
    const onChange = vi.fn()
    const { sortBy, sortDir, handleSortChange } = useTableSort({
      defaultSortBy: 'createdAt',
      onChange,
    })
    handleSortChange({ prop: 'paidAt', order: 'ascending' })
    expect(sortBy.value).toBe('paidAt')
    expect(sortDir.value).toBe('ASC')
    expect(onChange).toHaveBeenLastCalledWith('paidAt', 'ASC')
    handleSortChange({ prop: 'paidAt', order: 'descending' })
    expect(sortDir.value).toBe('DESC')
    expect(onChange).toHaveBeenLastCalledWith('paidAt', 'DESC')
  })

  it('取消排序回到默认字段与方向', () => {
    const onChange = vi.fn()
    const { sortBy, sortDir, handleSortChange } = useTableSort({
      defaultSortBy: 'id',
      defaultSortDir: 'DESC',
      onChange,
    })
    handleSortChange({ prop: 'createdAt', order: 'ascending' })
    handleSortChange({ prop: null, order: null })
    expect(sortBy.value).toBe('id')
    expect(sortDir.value).toBe('DESC')
    expect(onChange).toHaveBeenLastCalledWith('id', 'DESC')
  })

  it('resetSort 清空表头排序并恢复默认值', () => {
    const clearSort = vi.fn()
    const { sortBy, sortDir, handleSortChange, resetSort } = useTableSort({
      defaultSortBy: 'createdAt',
      onChange: vi.fn(),
    })
    handleSortChange({ prop: 'closedAt', order: 'ascending' })
    resetSort({ clearSort })
    expect(clearSort).toHaveBeenCalledOnce()
    expect(sortBy.value).toBe('createdAt')
    expect(sortDir.value).toBe('DESC')
  })
})
