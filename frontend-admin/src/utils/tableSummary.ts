import { formatCentsToYuan } from './format'

export interface SummaryColumnLike {
  property?: string
}

export interface SummaryConfig {
  /** 金额列（单位分），按元展示合计 */
  moneyProps?: string[]
  /** 数量列，按整数展示合计 */
  countProps?: string[]
  /** 第一列展示的合计文案 */
  label?: string
}

function formatMoneySummary(cents: number): string {
  const text = formatCentsToYuan(cents)
  if (text === '-') return '¥0.00'
  return text.startsWith('-') ? `-¥${text.slice(1)}` : `¥${text}`
}

/**
 * 生成 el-table 的 summary-method：第一列展示「合计」，仅对配置的金额列与数量列求和。
 */
export function createSummaryMethod(config: SummaryConfig) {
  const moneyProps = new Set(config.moneyProps ?? [])
  const countProps = new Set(config.countProps ?? [])
  const label = config.label ?? '合计'
  return ({
    columns,
    data,
  }: {
    columns: SummaryColumnLike[]
    data: Array<Record<string, unknown>>
  }): string[] =>
    columns.map((column, index) => {
      const prop = column.property ?? ''
      if (index === 0) return label
      if (moneyProps.has(prop)) {
        const sum = data.reduce((acc, row) => acc + (Number(row[prop]) || 0), 0)
        return formatMoneySummary(sum)
      }
      if (countProps.has(prop)) {
        const sum = data.reduce((acc, row) => acc + (Number(row[prop]) || 0), 0)
        return String(sum)
      }
      return ''
    })
}
