import { describe, expect, it } from 'vitest'
import {
  appendTrailNode,
  applyDetailToTrail,
  detailTrailLabel,
  subtreeTrailLabel,
  truncateTrailTo,
  type DistributorTrailItem,
} from '@/utils/distributorTrail'

function trailIds(trail: DistributorTrailItem[]) {
  return trail.map((item) => item.id)
}

describe('distributorTrail', () => {
  it('外部打开详情时初始化为单节点', () => {
    const trail = applyDetailToTrail([], {
      id: 1001,
      nickname: '演示根',
      distributorNo: 'D1001',
    })
    expect(trail).toEqual([{ id: 1001, label: '演示根' }])
  })

  it('节点名称按昵称 > 编号 > 兜底文案回退', () => {
    expect(detailTrailLabel({ id: 1, nickname: null, distributorNo: 'D1' })).toBe('D1')
    expect(detailTrailLabel({ id: 1 })).toBe('分销商')
    expect(subtreeTrailLabel({ id: 9 })).toBe('#9')
  })

  it('子树下钻追加节点到面包屑栈末尾', () => {
    const root = applyDetailToTrail([], { id: 1001, nickname: '演示根', distributorNo: 'D1001' })
    const trail = appendTrailNode(root, { id: 1002, nickname: '下级', distributorNo: 'D1002' })
    expect(trailIds(trail)).toEqual([1001, 1002])
    expect(trail[1]).toEqual({ id: 1002, label: '下级' })
  })

  it('loadDetail 只回填当前节点名称，不覆盖已有面包屑栈', () => {
    const trail: DistributorTrailItem[] = [
      { id: 1001, label: '演示根' },
      { id: 1002, label: '下级' },
    ]
    const updated = applyDetailToTrail(trail, {
      id: 1002,
      nickname: '下级改名',
      distributorNo: 'D1002',
    })
    expect(trailIds(updated)).toEqual([1001, 1002])
    expect(updated[0]?.label).toBe('演示根')
    expect(updated[1]?.label).toBe('下级改名')
    expect(trail[1]?.label).toBe('下级')
  })

  it('点击面包屑或返回上一节点时截断并切回目标节点', () => {
    const trail: DistributorTrailItem[] = [
      { id: 1001, label: '一级' },
      { id: 1002, label: '二级' },
      { id: 1003, label: '三级' },
    ]
    expect(truncateTrailTo(trail, 0)).toEqual([{ id: 1001, label: '一级' }])
    expect(truncateTrailTo(trail, 1)).toEqual([
      { id: 1001, label: '一级' },
      { id: 1002, label: '二级' },
    ])
    expect(truncateTrailTo(trail, 2)).toBeNull()
    expect(truncateTrailTo(trail, 99)).toBeNull()
  })
})
