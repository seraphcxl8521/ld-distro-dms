/**
 * 判断已拥有权限是否满足要求：未指定要求时直接放行，单个权限需命中，数组需全部满足。
 */
export function hasPermission(owned: readonly string[], required?: string | string[]): boolean {
  if (required === undefined) return true
  const list = Array.isArray(required) ? required : [required]
  if (list.length === 0) return true
  return list.every((item) => owned.includes(item))
}

/**
 * 判断已拥有权限是否至少命中一项要求：未指定要求时直接放行。
 */
export function hasAnyPermission(owned: readonly string[], required?: string | string[]): boolean {
  if (required === undefined) return true
  const list = Array.isArray(required) ? required : [required]
  if (list.length === 0) return true
  return list.some((item) => owned.includes(item))
}
