/** 导出时间跨度上限（天） */
export const EXPORT_MAX_DAYS = 93

/** 快捷时间区间标识 */
export type QuickRangeKey = 'today' | 'yesterday' | '7d' | '30d' | 'thisMonth' | 'lastMonth'

/** 字符串形式的时间区间，语义为左闭右开 [from, to) */
export interface TimeRange {
  from: string
  to: string
}

/** 导出时间范围校验结果 */
export interface ExportRangeValidation {
  valid: boolean
  reason?: string
}

function pad2(value: number): string {
  return String(value).padStart(2, '0')
}

/**
 * 格式化为后端 LocalDateTime 要求的 YYYY-MM-DDTHH:mm:ss（本地时间）。
 */
export function formatLocalDateTime(value: Date = new Date()): string {
  if (Number.isNaN(value.getTime())) return ''
  const date = `${value.getFullYear()}-${pad2(value.getMonth() + 1)}-${pad2(value.getDate())}`
  const time = `${pad2(value.getHours())}:${pad2(value.getMinutes())}:${pad2(value.getSeconds())}`
  return `${date}T${time}`
}

function startOfDay(value: Date): Date {
  return new Date(value.getFullYear(), value.getMonth(), value.getDate())
}

/**
 * 生成以本地日历天为边界的快捷日期区间（含首尾，返回当天 00:00 的 Date）。
 */
export function getQuickDateRange(key: QuickRangeKey, now: Date = new Date()): [Date, Date] {
  const base = startOfDay(now)
  if (key === 'today') return [base, base]
  if (key === 'yesterday') {
    const yesterday = new Date(base.getFullYear(), base.getMonth(), base.getDate() - 1)
    return [yesterday, yesterday]
  }
  if (key === 'thisMonth') {
    return [new Date(base.getFullYear(), base.getMonth(), 1), base]
  }
  if (key === 'lastMonth') {
    return [
      new Date(base.getFullYear(), base.getMonth() - 1, 1),
      new Date(base.getFullYear(), base.getMonth(), 0),
    ]
  }
  const days: Record<'7d' | '30d', number> = {
    '7d': 7,
    '30d': 30,
  }
  const span = days[key]
  const start = new Date(base.getFullYear(), base.getMonth(), base.getDate() - (span - 1))
  return [start, base]
}

/**
 * 生成以本地日历天为边界的快捷区间，包含今天（左闭右开 [from, to)）。
 */
export function getQuickRange(key: QuickRangeKey, now: Date = new Date()): TimeRange {
  const [start, end] = getQuickDateRange(key, now)
  const endExclusive = new Date(end.getFullYear(), end.getMonth(), end.getDate() + 1)
  return {
    from: formatLocalDateTime(start),
    to: formatLocalDateTime(endExclusive),
  }
}

/**
 * 将日期选择器的 [开始日期, 结束日期]（YYYY-MM-DD，含首尾）转换为后端查询区间 [from, to)。
 */
export function dateRangeToTimeRange(startDate: string, endDate: string): TimeRange {
  const [year, month, day] = endDate.split('-').map(Number)
  const endExclusive = new Date(year, month - 1, day + 1)
  return {
    from: `${startDate}T00:00:00`,
    to: formatLocalDateTime(endExclusive),
  }
}

export function todayRange(now: Date = new Date()): TimeRange {
  return getQuickRange('today', now)
}

export function last7DaysRange(now: Date = new Date()): TimeRange {
  return getQuickRange('7d', now)
}

export function last30DaysRange(now: Date = new Date()): TimeRange {
  return getQuickRange('30d', now)
}

/**
 * 将本地时间字符串解析为毫秒时间戳，使用 UTC 计算避免夏令时影响跨度判断。
 */
function parseLocalDateTimeMillis(value: string): number | null {
  const match = /^(\d{4})-(\d{2})-(\d{2})[T ](\d{2}):(\d{2}):(\d{2})(?:\.(\d{1,3}))?$/.exec(value.trim())
  if (!match) return null
  const year = Number(match[1])
  const month = Number(match[2])
  const day = Number(match[3])
  const hour = Number(match[4])
  const minute = Number(match[5])
  const second = Number(match[6])
  const millis = match[7] ? Number(match[7].padEnd(3, '0')) : 0
  const timestamp = Date.UTC(year, month - 1, day, hour, minute, second, millis)
  const check = new Date(timestamp)
  // 拒绝 2026-02-30 这类会被自动进位的非法日期
  if (
    check.getUTCFullYear() !== year ||
    check.getUTCMonth() !== month - 1 ||
    check.getUTCDate() !== day ||
    check.getUTCHours() !== hour ||
    check.getUTCMinutes() !== minute ||
    check.getUTCSeconds() !== second
  ) {
    return null
  }
  return timestamp
}

/**
 * 校验导出时间范围：双端非空、from < to、跨度不超过 93 天。
 */
export function validateExportRange(from?: string, to?: string): ExportRangeValidation {
  const fromText = from?.trim()
  const toText = to?.trim()
  if (!fromText || !toText) {
    return { valid: false, reason: '导出必须同时选择开始时间与结束时间' }
  }

  const fromMillis = parseLocalDateTimeMillis(fromText)
  if (fromMillis === null) {
    return { valid: false, reason: '开始时间格式非法，应为 YYYY-MM-DDTHH:mm:ss' }
  }
  const toMillis = parseLocalDateTimeMillis(toText)
  if (toMillis === null) {
    return { valid: false, reason: '结束时间格式非法，应为 YYYY-MM-DDTHH:mm:ss' }
  }
  if (fromMillis >= toMillis) {
    return { valid: false, reason: '开始时间必须早于结束时间' }
  }
  if (toMillis - fromMillis > EXPORT_MAX_DAYS * 24 * 60 * 60 * 1000) {
    return { valid: false, reason: `导出时间跨度不能超过 ${EXPORT_MAX_DAYS} 天` }
  }
  return { valid: true }
}
