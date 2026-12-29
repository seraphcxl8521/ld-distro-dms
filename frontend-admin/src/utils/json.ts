/**
 * 解析后端 JSON：超出 Number.MAX_SAFE_INTEGER 的整数字面量（如雪花 ID）保留为字符串，
 * 避免 JSON.parse 丢失精度导致按 ID 查询/详情 404。
 */
export function parseJsonPreservingIds(text: string): unknown {
  // 快速路径：绝大多数响应不含 16 位以上整数，直接走原生 JSON.parse
  if (!/\d{16,}/.test(text)) {
    return JSON.parse(text)
  }
  return JSON.parse(quoteUnsafeIntegers(text))
}

const UNSAFE_INT_RE = /^-?\d+$/
const NUMBER_CHAR_RE = /[0-9eE+\-.]/

function quoteUnsafeIntegers(text: string): string {
  let out = ''
  let i = 0
  let inString = false
  while (i < text.length) {
    const ch = text[i]
    if (inString) {
      out += ch
      if (ch === '\\') {
        out += text[i + 1] ?? ''
        i += 2
        continue
      }
      if (ch === '"') inString = false
      i += 1
      continue
    }
    if (ch === '"') {
      inString = true
      out += ch
      i += 1
      continue
    }
    if (ch === '-' || (ch >= '0' && ch <= '9')) {
      let j = i + 1
      while (j < text.length && NUMBER_CHAR_RE.test(text[j])) j += 1
      const token = text.slice(i, j)
      if (UNSAFE_INT_RE.test(token) && !Number.isSafeInteger(Number(token))) {
        out += `"${token}"`
      } else {
        out += token
      }
      i = j
      continue
    }
    out += ch
    i += 1
  }
  return out
}
