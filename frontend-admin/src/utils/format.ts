/**
 * 将十进制字符串按整数拆位转换为指定倍数（scale）的整数，避免浮点误差。
 * 超出精度部分按四舍五入处理，非法输入返回 0。
 */
function parseDecimalToScaled(input: string | number, scale: number): number {
  const raw = String(input).trim()
  if (!raw) return 0

  const match = /^([+-]?)(\d*)(?:\.(\d*))?(?:[eE]([+-]?\d+))?$/.exec(raw)
  if (!match) return 0

  const sign = match[1] === '-' ? -1 : 1
  const intPart = match[2] ?? ''
  const fracPart = match[3] ?? ''
  if (!intPart && !fracPart) return 0

  const exponent = match[4] ? Number.parseInt(match[4], 10) : 0
  if (!Number.isFinite(exponent)) return 0

  // 去掉整数部分的前导 0，不影响小数位定位
  const digits = `${intPart}${fracPart}`.replace(/^0+(?=\d)/, '')
  if (digits === '0') return 0

  const shift = exponent - fracPart.length + scale
  let magnitude: number

  if (shift >= 0) {
    magnitude = Number.parseInt(`${digits}${'0'.repeat(shift)}`, 10)
  } else {
    const drop = -shift
    let kept: string
    let firstDropped: string
    if (drop >= digits.length) {
      const padded = digits.padStart(drop + 1, '0')
      kept = padded.slice(0, padded.length - drop)
      firstDropped = padded[padded.length - drop]
    } else {
      kept = digits.slice(0, digits.length - drop)
      firstDropped = digits[digits.length - drop]
    }
    magnitude = Number.parseInt(kept || '0', 10) + (firstDropped >= '5' ? 1 : 0)
  }

  if (!Number.isFinite(magnitude)) return 0
  return magnitude === 0 ? 0 : sign * magnitude
}

/**
 * 整型分格式化为元，保留 2 位小数，支持负数与 0，空值返回 "-"。
 */
export function formatCentsToYuan(cents: number | null | undefined): string {
  if (cents === null || cents === undefined || !Number.isFinite(cents)) return '-'
  const integer = Math.trunc(cents)
  const sign = integer < 0 ? '-' : ''
  const abs = Math.abs(integer)
  const yuan = Math.floor(abs / 100)
  const fen = String(abs % 100).padStart(2, '0')
  return `${sign}${yuan}.${fen}`
}

/**
 * 安全字符串拆位将元转换为整型分，避免 0.1 + 0.2 浮点误差。
 */
export function parseYuanToCents(input: string | number): number {
  return parseDecimalToScaled(input, 2)
}

/**
 * 整型万分比格式化为百分比，保留 2 位小数，空值返回 "-"。
 */
export function formatBpsToPercent(bps: number | null | undefined): string {
  if (bps === null || bps === undefined || !Number.isFinite(bps)) return '-'
  const integer = Math.trunc(bps)
  const sign = integer < 0 ? '-' : ''
  const abs = Math.abs(integer)
  const whole = Math.floor(abs / 100)
  const fraction = String(abs % 100).padStart(2, '0')
  return `${sign}${whole}.${fraction}%`
}

/**
 * 将百分比安全转换为整型万分比。
 */
export function parsePercentToBps(input: string | number): number {
  return parseDecimalToScaled(input, 2)
}
