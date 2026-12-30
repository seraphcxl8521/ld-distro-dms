/** 仅允许站内绝对路径，防御开放重定向 */
export function resolveAssistantLinkPath(path: string): string | null {
  if (typeof path !== 'string') return null
  const trimmed = path.trim()
  if (!trimmed.startsWith('/') || trimmed.startsWith('//') || trimmed.includes('\\')) {
    return null
  }
  return trimmed
}

export function fallbackModeLabel(fallbackMode?: string): string | null {
  if (fallbackMode === 'LLM_ERROR') return 'AI 暂不可用，已降级为离线检索'
  if (fallbackMode === 'OFFLINE_SEARCH') return '离线检索模式'
  return null
}
