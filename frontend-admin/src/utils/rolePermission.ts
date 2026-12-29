/** 权限点目录项（只依赖分组与编码，便于纯函数单测） */
export interface PermissionLike {
  code: string
  group: string
}

/** 按分组聚合后的权限组 */
export interface PermissionGroupLike<T extends PermissionLike = PermissionLike> {
  name: string
  items: T[]
}

/** 按 group 聚合权限点，保持后端下发顺序 */
export function groupPermissions<T extends PermissionLike>(permissions: T[]): PermissionGroupLike<T>[] {
  const groups: PermissionGroupLike<T>[] = []
  for (const item of permissions) {
    const existing = groups.find((group) => group.name === item.group)
    if (existing) {
      existing.items.push(item)
    } else {
      groups.push({ name: item.group, items: [item] })
    }
  }
  return groups
}

/**
 * 勾选/取消一批权限编码，保留其他分组已选项，避免跨组互相覆盖。
 * 传入单个编码时等价于单项勾选/取消，传入整组编码时等价于分组全选/清空。
 */
export function updatePermissionSelection(
  selectedCodes: string[],
  targetCodes: string[],
  checked: boolean,
): string[] {
  if (checked) {
    return Array.from(new Set([...selectedCodes, ...targetCodes]))
  }
  const removed = new Set(targetCodes)
  return selectedCodes.filter((code) => !removed.has(code))
}
