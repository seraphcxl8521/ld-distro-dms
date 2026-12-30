/** 仅接受站内绝对路径（可带 query），防御开放重定向、协议相对与反斜杠绕过 */
export function resolveRedirect(value: unknown): string | null {
  if (typeof value !== 'string') return null
  if (!value.startsWith('/') || value.startsWith('//')) return null
  if (value.startsWith('/\\') || /[\u0000-\u001f\u007f]/.test(value)) return null
  return value
}
