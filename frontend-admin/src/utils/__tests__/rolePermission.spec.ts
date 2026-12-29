import { describe, expect, it } from 'vitest'
import {
  groupPermissions,
  updatePermissionSelection,
  type PermissionLike,
} from '@/utils/rolePermission'

const PERMISSIONS: PermissionLike[] = [
  { code: 'order:read', group: '订单' },
  { code: 'order:export', group: '订单' },
  { code: 'settlement:read', group: '结算' },
  { code: 'settlement:approve', group: '结算' },
]

describe('groupPermissions', () => {
  it('按 group 聚合权限点并保持原顺序', () => {
    const groups = groupPermissions(PERMISSIONS)
    expect(groups.map((group) => group.name)).toEqual(['订单', '结算'])
    expect(groups[0]?.items.map((item) => item.code)).toEqual(['order:read', 'order:export'])
    expect(groups[1]?.items.map((item) => item.code)).toEqual(['settlement:read', 'settlement:approve'])
  })
})

describe('updatePermissionSelection', () => {
  it('跨 2 个权限组勾选单项时互相保留，不覆盖其他组', () => {
    let selected = updatePermissionSelection([], ['order:read'], true)
    selected = updatePermissionSelection(selected, ['settlement:read'], true)
    expect(selected).toEqual(['order:read', 'settlement:read'])
  })

  it('跨组取消单项只移除目标编码，其他组已选项仍在', () => {
    const selected = ['order:read', 'order:export', 'settlement:read']
    expect(updatePermissionSelection(selected, ['order:read'], false)).toEqual([
      'order:export',
      'settlement:read',
    ])
  })

  it('分组全选追加合并，不覆盖其他组已选项', () => {
    const orderGroup = PERMISSIONS.filter((item) => item.group === '订单').map((item) => item.code)
    const settlementGroup = PERMISSIONS.filter((item) => item.group === '结算').map((item) => item.code)
    let selected = updatePermissionSelection(['settlement:read'], orderGroup, true)
    selected = updatePermissionSelection(selected, settlementGroup, true)
    expect(selected).toEqual([
      'settlement:read',
      'order:read',
      'order:export',
      'settlement:approve',
    ])
  })

  it('清空一个分组只移除该组编码，另一组已选项保持不变', () => {
    const selected = ['order:read', 'order:export', 'settlement:read', 'settlement:approve']
    const orderGroup = PERMISSIONS.filter((item) => item.group === '订单').map((item) => item.code)
    expect(updatePermissionSelection(selected, orderGroup, false)).toEqual([
      'settlement:read',
      'settlement:approve',
    ])
  })
})
