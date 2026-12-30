import { describe, expect, it } from 'vitest'
import { resolveRedirect } from '../redirect'

describe('resolveRedirect', () => {
  it('keeps a complete local consent path with query parameters', () => {
    const target =
      '/oauth/consent?client_id=c1&redirect_uri=http%3A%2F%2F127.0.0.1%3A9000%2Fcallback&state=abc'
    expect(resolveRedirect(target)).toBe(target)
  })

  it('keeps other local absolute paths including tenant pages', () => {
    expect(resolveRedirect('/tenant/orders?pageNo=2')).toBe('/tenant/orders?pageNo=2')
    expect(resolveRedirect('/tenant/workbench')).toBe('/tenant/workbench')
  })

  it('rejects missing, external and unsafe redirects', () => {
    expect(resolveRedirect(undefined)).toBeNull()
    expect(resolveRedirect('')).toBeNull()
    expect(resolveRedirect('https://evil.example')).toBeNull()
    expect(resolveRedirect('//evil.example')).toBeNull()
    expect(resolveRedirect('/\\evil.example')).toBeNull()
    expect(resolveRedirect('/oauth/consent?state=a\r\n')).toBeNull()
  })
})
