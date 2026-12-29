import type { EntityId } from '@/api/types'

/** 分销商详情抽屉面包屑节点 */
export interface DistributorTrailItem {
  id: EntityId
  label: string
}

/** 分销商详情/子树节点的展示字段 */
export interface DistributorTrailNode {
  id: EntityId
  nickname?: string | null
  distributorNo?: string | null
}

/** 详情接口返回的节点名称：昵称 > 编号 > 兜底文案 */
export function detailTrailLabel(node: DistributorTrailNode): string {
  return node.nickname || node.distributorNo || '分销商'
}

/** 子树节点名称：昵称 > 编号 > #ID */
export function subtreeTrailLabel(node: DistributorTrailNode): string {
  return node.nickname || node.distributorNo || `#${node.id}`
}

/**
 * 用详情响应回填面包屑：
 * - 栈中已有该节点时只更新当前节点名称，不覆盖已有层级；
 * - 栈中不存在时初始化为单节点（外部打开新详情）。
 */
export function applyDetailToTrail(
  trail: DistributorTrailItem[],
  detail: DistributorTrailNode,
): DistributorTrailItem[] {
  const label = detailTrailLabel(detail)
  const index = trail.findIndex((item) => item.id === detail.id)
  if (index < 0) {
    return [{ id: detail.id, label }]
  }
  const next = trail.slice()
  next[index] = { id: detail.id, label }
  return next
}

/** 子树下钻：追加节点到面包屑栈末尾 */
export function appendTrailNode(
  trail: DistributorTrailItem[],
  node: DistributorTrailNode,
): DistributorTrailItem[] {
  return [...trail, { id: node.id, label: subtreeTrailLabel(node) }]
}

/** 点击面包屑/返回上一节点：截断到目标节点；无效索引或已在末节点返回 null 表示不切换 */
export function truncateTrailTo(trail: DistributorTrailItem[], index: number): DistributorTrailItem[] | null {
  const target = trail[index]
  if (!target || index === trail.length - 1) return null
  return trail.slice(0, index + 1)
}
