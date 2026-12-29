/** 导出失败类型：42219 行数超限、42900 限流与其他错误 */
export type ExportErrorKind = 'row_limit' | 'rate_limited' | 'unknown'

/** 导出失败解析结果 */
export interface ExportErrorInfo {
  kind: ExportErrorKind
  code?: number
  message?: string
  rowLimitExceeded: boolean
  rateLimited: boolean
}

/**
 * 解析 Content-Disposition 中的文件名，优先使用 UTF-8 filename*。
 */
export function parseContentDispositionFilename(header?: string | null): string | null {
  if (!header) return null

  const starMatch = /filename\*\s*=\s*([^;]+)/i.exec(header)
  if (starMatch) {
    let raw = starMatch[1].trim()
    if (
      (raw.startsWith('"') && raw.endsWith('"')) ||
      (raw.startsWith("'") && raw.endsWith("'"))
    ) {
      raw = raw.slice(1, -1)
    }
    const parts = raw.split("'")
    const encoded = parts.length >= 3 ? parts.slice(2).join("'") : raw
    try {
      const decoded = decodeURIComponent(encoded)
      if (decoded) return decoded
    } catch {
      // 解码失败时回退到普通 filename
    }
  }

  const plainMatch = /filename\s*=\s*(?:"((?:[^"\\]|\\.)*)"|'([^']*)'|([^;\s]+))/i.exec(header)
  if (plainMatch) {
    const value = (plainMatch[1] ?? plainMatch[2] ?? plainMatch[3] ?? '').replace(/\\"/g, '"').trim()
    if (value) return value
  }
  return null
}

/**
 * 解析 Retry-After 秒数，缺失或非法时返回 0。
 */
export function parseRetryAfter(value?: string | number | null): number {
  if (value === null || value === undefined) return 0
  if (typeof value === 'number') {
    return Number.isFinite(value) && value > 0 ? Math.floor(value) : 0
  }
  const text = value.trim()
  if (!/^\d+$/.test(text)) return 0
  const seconds = Number.parseInt(text, 10)
  return Number.isFinite(seconds) && seconds > 0 ? seconds : 0
}

/**
 * 解析导出失败 JSON 体，识别 42219 行数超限与 42900 限流。
 */
export function parseExportError(payload: unknown): ExportErrorInfo {
  let data: unknown = payload
  if (typeof payload === 'string') {
    const text = payload.trim()
    if (!text) {
      return { kind: 'unknown', rowLimitExceeded: false, rateLimited: false }
    }
    try {
      data = JSON.parse(text)
    } catch {
      return {
        kind: 'unknown',
        message: text,
        rowLimitExceeded: false,
        rateLimited: false,
      }
    }
  }

  if (typeof data !== 'object' || data === null) {
    return { kind: 'unknown', rowLimitExceeded: false, rateLimited: false }
  }

  const record = data as Record<string, unknown>
  const rawCode = record.code
  const code = typeof rawCode === 'number' ? rawCode : typeof rawCode === 'string' ? Number(rawCode) : undefined
  const validCode = code !== undefined && Number.isFinite(code) ? code : undefined
  const message = typeof record.message === 'string' ? record.message : undefined

  if (validCode === 42219) {
    return {
      kind: 'row_limit',
      code: validCode,
      message,
      rowLimitExceeded: true,
      rateLimited: false,
    }
  }
  if (validCode === 42900) {
    return {
      kind: 'rate_limited',
      code: validCode,
      message,
      rowLimitExceeded: false,
      rateLimited: true,
    }
  }
  return {
    kind: 'unknown',
    code: validCode,
    message,
    rowLimitExceeded: false,
    rateLimited: false,
  }
}

/**
 * 触发浏览器 Blob 下载（仅负责 UI 副作用，不承载解析逻辑）。
 */
export function triggerBlobDownload(blob: Blob, filename: string): void {
  if (typeof document === 'undefined' || typeof URL === 'undefined') return
  const safeName = filename.trim() || 'export.csv'
  const url = URL.createObjectURL(blob)
  const anchor = document.createElement('a')
  anchor.href = url
  anchor.download = safeName
  anchor.style.display = 'none'
  document.body.appendChild(anchor)
  anchor.click()
  document.body.removeChild(anchor)
  // 延迟释放，避免部分浏览器下载尚未开始就被回收
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}

/** 导出请求失败时抛出的结构化错误 */
export class ExportRequestError extends Error {
  readonly code?: number
  readonly kind: ExportErrorKind
  readonly retryAfter: number

  constructor(info: ExportErrorInfo, retryAfter = 0) {
    const fallback =
      info.kind === 'row_limit'
        ? '导出数据量超出单次上限，请缩小时间范围或增加筛选条件'
        : info.kind === 'rate_limited'
          ? '导出请求过于频繁，请稍后重试'
          : '导出失败'
    super(info.message || fallback)
    this.name = 'ExportRequestError'
    this.code = info.code
    this.kind = info.kind
    this.retryAfter = retryAfter
  }
}

/** CSV Blob 导出请求参数 */
export interface ExportCsvBlobOptions {
  url: string
  params?: Record<string, string | number | boolean | null | undefined>
  token?: string | null
  filename?: string
  method?: 'GET' | 'POST'
}

/**
 * 携带 Authorization 请求 CSV Blob 并触发下载，失败时抛出结构化错误。
 */
export async function exportCsvBlob(options: ExportCsvBlobOptions): Promise<void> {
  const query = new URLSearchParams()
  if (options.params) {
    for (const [key, value] of Object.entries(options.params)) {
      if (value !== null && value !== undefined) {
        query.set(key, String(value))
      }
    }
  }
  const queryString = query.toString()
  const target = queryString
    ? `${options.url}${options.url.includes('?') ? '&' : '?'}${queryString}`
    : options.url

  const headers: Record<string, string> = { Accept: 'text/csv, application/json' }
  if (options.token) {
    headers.Authorization = `Bearer ${options.token}`
  }

  const response = await fetch(target, {
    method: options.method ?? 'GET',
    headers,
  })

  if (!response.ok) {
    const contentType = response.headers.get('content-type') ?? ''
    let payload: unknown
    if (contentType.includes('application/json')) {
      try {
        payload = await response.json()
      } catch {
        payload = undefined
      }
    } else {
      const text = await response.text()
      try {
        payload = JSON.parse(text)
      } catch {
        payload = text
      }
    }
    const info = parseExportError(payload)
    const retryAfter = parseRetryAfter(response.headers.get('retry-after'))
    throw new ExportRequestError(info, retryAfter)
  }

  const blob = await response.blob()
  const filename =
    parseContentDispositionFilename(response.headers.get('content-disposition')) ??
    options.filename ??
    'export.csv'
  triggerBlobDownload(blob, filename)
}
