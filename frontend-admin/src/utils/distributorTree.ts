import type { EntityId } from '@/api/types'

/** 树节点所需的最小字段：自身 ID 与上级 ID */
export interface DistributorTreeNodeLike {
  id: EntityId
  parentId?: EntityId | null
}

/** 组装后的树节点：保留原始字段并挂载 children */
export type DistributorTreeNode<T> = T & { children?: DistributorTreeNode<T>[] }

/**
 * 将后端返回的扁平分销商列表按 parentId 组装为树形结构。
 * 找不到父节点的节点作为顶层展示；ID 统一按字符串比较，兼容雪花 ID 字符串与数字混用。
 */
export function buildDistributorTree<T extends DistributorTreeNodeLike>(
  list: T[],
): DistributorTreeNode<T>[] {
  const nodeMap = new Map<string, DistributorTreeNode<T>>()
  const order: string[] = []
  for (const item of list) {
    const key = String(item.id)
    if (nodeMap.has(key)) continue
    nodeMap.set(key, { ...item })
    order.push(key)
  }
  const roots: DistributorTreeNode<T>[] = []
  for (const key of order) {
    const node = nodeMap.get(key)
    if (!node) continue
    const parentKey =
      node.parentId === null || node.parentId === undefined ? '' : String(node.parentId)
    const parent = parentKey ? nodeMap.get(parentKey) : undefined
    if (parent && parent !== node) {
      if (!parent.children) parent.children = []
      parent.children.push(node)
    } else {
      roots.push(node)
    }
  }
  return roots
}
