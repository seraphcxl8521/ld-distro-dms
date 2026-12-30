import { describe, expect, it } from 'vitest'
import { buildDistributorTree } from '@/utils/distributorTree'

interface Node {
  id: number | string
  parentId?: number | string | null
  label?: string
}

describe('buildDistributorTree', () => {
  it('按 parentId 组装多级树并保留原始字段', () => {
    const nodes: Node[] = [
      { id: 1, parentId: 0, label: '根' },
      { id: 2, parentId: 1, label: '二级' },
      { id: 3, parentId: 2, label: '三级' },
      { id: 4, parentId: 1, label: '二级B' },
    ]
    const tree = buildDistributorTree(nodes)
    expect(tree).toHaveLength(1)
    expect(tree[0]?.id).toBe(1)
    expect(tree[0]?.children?.map((node) => node.id)).toEqual([2, 4])
    expect(tree[0]?.children?.[0]?.children?.map((node) => node.id)).toEqual([3])
  })

  it('字符串与数字 ID 混用时仍能匹配父子关系', () => {
    const nodes: Node[] = [
      { id: '100', parentId: 0 },
      { id: 101, parentId: '100' },
    ]
    const tree = buildDistributorTree(nodes)
    expect(tree).toHaveLength(1)
    expect(tree[0]?.id).toBe('100')
    expect(tree[0]?.children?.[0]?.id).toBe(101)
  })

  it('父节点不在列表中时作为顶层节点兜底展示', () => {
    const nodes: Node[] = [
      { id: 10, parentId: 99 },
      { id: 11, parentId: 10 },
    ]
    const tree = buildDistributorTree(nodes)
    expect(tree).toHaveLength(1)
    expect(tree[0]?.id).toBe(10)
    expect(tree[0]?.children?.[0]?.id).toBe(11)
  })

  it('空列表返回空数组，重复 ID 只保留首个', () => {
    expect(buildDistributorTree([])).toEqual([])
    const tree = buildDistributorTree([
      { id: 1, parentId: 0, label: '首个' },
      { id: 1, parentId: 0, label: '重复' },
    ])
    expect(tree).toHaveLength(1)
    expect(tree[0]?.label).toBe('首个')
  })
})
