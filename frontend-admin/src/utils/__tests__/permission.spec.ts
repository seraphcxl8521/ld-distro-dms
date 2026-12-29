import { describe, expect, it } from 'vitest'
import { hasAnyPermission, hasPermission } from '@/utils/permission'

describe('hasPermission', () => {
  it('未指定要求或要求为空时放行', () => {
    expect(hasPermission([], undefined)).toBe(true)
    expect(hasPermission(['a'], undefined)).toBe(true)
    expect(hasPermission([], [])).toBe(true)
  })

  it('单权限需命中', () => {
    expect(hasPermission(['order:view'], 'order:view')).toBe(true)
    expect(hasPermission(['order:view'], 'order:export')).toBe(false)
  })

  it('多权限需全部满足', () => {
    expect(hasPermission(['order:view', 'order:export'], ['order:view', 'order:export'])).toBe(true)
    expect(hasPermission(['order:view'], ['order:view', 'order:export'])).toBe(false)
  })
})

describe('hasAnyPermission', () => {
  it('未指定要求或要求为空时放行', () => {
    expect(hasAnyPermission([], undefined)).toBe(true)
    expect(hasAnyPermission([], [])).toBe(true)
  })

  it('多权限命中任意一项即可', () => {
    expect(hasAnyPermission(['order:view'], ['order:export', 'order:view'])).toBe(true)
    expect(hasAnyPermission(['order:view'], ['order:export', 'order:approve'])).toBe(false)
  })

  it('空权限集合拒绝任何具体要求', () => {
    expect(hasAnyPermission([], 'order:view')).toBe(false)
    expect(hasPermission([], 'order:view')).toBe(false)
  })
})
