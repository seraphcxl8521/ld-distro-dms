import { describe, expect, it, vi } from 'vitest'
import { createAssistantClient, splitAssistantContent, useAssistant, type StreamTransport } from '@cxl-ai/ai-assistant-vue'

interface StreamRequestRecord {
  url: string
  headers: Record<string, string>
  body: string
}
import { fallbackModeLabel, resolveAssistantLinkPath } from '../assistantDisplay'

interface FakeBackendOptions {
  suggestions?: Array<{ id: string; question: string }>
  mode?: 'online' | 'offline'
  transport: StreamTransport
}

function createFakeBackend(options: FakeBackendOptions) {
  const requests: Array<{ url: string; init?: RequestInit }> = []
  const fetchImpl = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
    const url = String(input)
    requests.push({ url, init })
    if (url.includes('/suggestions')) {
      return new Response(
        JSON.stringify({
          code: 0,
          message: 'OK',
          data: {
            questions: options.suggestions ?? [],
            mode: options.mode ?? 'offline',
            currentPath: '/tenant/workbench',
          },
        }),
        { status: 200 },
      )
    }
    if (url.endsWith('/sessions') && init?.method === 'POST') {
      return new Response(
        JSON.stringify({
          code: 0,
          message: 'OK',
          data: {
            id: 'session-1',
            title: '会话',
            messageCount: 0,
            createdAt: '2026-12-30T00:00:00Z',
            updatedAt: '2026-12-30T00:00:00Z',
          },
        }),
        { status: 200 },
      )
    }
    if (url.endsWith('/sessions')) {
      return new Response(JSON.stringify({ code: 0, message: 'OK', data: [] }), { status: 200 })
    }
    return new Response(JSON.stringify({ code: 0, message: 'OK', data: null }), { status: 200 })
  })
  const client = createAssistantClient({ fetchImpl, transport: options.transport })
  return { client, requests }
}

describe('assistant drawer behavior', () => {
  it('shows offline mode from suggestions and exposes fallback labels', async () => {
    const transport: StreamTransport = { stream: vi.fn(async () => ({ status: 200 })) }
    const { client } = createFakeBackend({
      mode: 'offline',
      suggestions: [{ id: 'q1', question: '如何查看订单？' }],
      transport,
    })
    const assistant = useAssistant({ client, getCurrentPath: () => '/tenant/orders' })

    await assistant.loadSuggestions('/tenant/orders')

    expect(assistant.mode.value).toBe('offline')
    expect(assistant.modeLabel.value).toBe('离线检索模式')
    expect(assistant.suggestions.value).toEqual([{ id: 'q1', question: '如何查看订单？' }])
    expect(fallbackModeLabel('OFFLINE_SEARCH')).toBe('离线检索模式')
    expect(fallbackModeLabel('LLM_ERROR')).toBe('AI 暂不可用，已降级为离线检索')
    expect(fallbackModeLabel('NONE')).toBeNull()
  })

  it('asks the clicked suggestion and renders SSE deltas incrementally', async () => {
    const streamRequests: StreamRequestRecord[] = []
    let assistantRef: ReturnType<typeof useAssistant> | null = null
    const transport: StreamTransport = {
      async stream(request) {
        streamRequests.push(request)
        request.onChunk('event:meta\ndata:{"sessionId":"session-1","userMessageId":"u-1","mode":"online"}\n\n')
        request.onChunk('event:delta\ndata:{"delta":"你好，"}\n\n')
        expect(assistantRef?.bubbles.value.at(-1)?.content).toBe('你好，')
        expect(assistantRef?.bubbles.value.at(-1)?.streaming).toBe(true)
        request.onChunk('event:delta\ndata:{"delta":"请查看订单列表。"}\n\n')
        expect(assistantRef?.bubbles.value.at(-1)?.content).toBe('你好，请查看订单列表。')
        request.onChunk(
          'event:routes\ndata:{"routes":[{"path":"/tenant/orders","title":"订单列表","module":"order"}]}\n\n',
        )
        request.onChunk(
          'event:references\ndata:{"references":[{"docId":"d1","docTitle":"订单手册","sectionId":"s1","sectionTitle":"查询"}]}\n\n',
        )
        request.onChunk(
          'event:done\ndata:{"messageId":"m-1","sessionId":"session-1","fallbackMode":"NONE","model":"test","latencyMs":12,"mode":"online"}\n\n',
        )
        return { status: 200, retryAfter: null }
      },
    }
    const { client, requests } = createFakeBackend({
      mode: 'online',
      suggestions: [{ id: 'q1', question: '如何查看订单？' }],
      transport,
    })
    const assistant = useAssistant({ client, getCurrentPath: () => '/tenant/orders' })
    assistantRef = assistant

    await assistant.loadSuggestions('/tenant/orders')
    await assistant.ask(assistant.suggestions.value[0].question)

    expect(streamRequests).toHaveLength(1)
    expect(JSON.parse(streamRequests[0].body)).toMatchObject({
      question: '如何查看订单？',
      currentPath: '/tenant/orders',
    })
    const bubble = assistant.bubbles.value.at(-1)
    expect(bubble?.content).toBe('你好，请查看订单列表。')
    expect(bubble?.streaming).toBe(false)
    expect(bubble?.id).toBe('m-1')
    expect(bubble?.routes).toHaveLength(1)
    expect(bubble?.references).toHaveLength(1)
    expect(assistant.mode.value).toBe('online')
    expect(requests.some((item) => item.url.endsWith('/sessions') && item.init?.method === 'POST')).toBe(true)
  })

  it('surfaces a friendly rate-limit message on HTTP 429', async () => {
    const transport: StreamTransport = {
      async stream() {
        return { status: 429, retryAfter: '12' }
      },
    }
    const { client } = createFakeBackend({ transport })
    const assistant = useAssistant({ client, getCurrentPath: () => '/tenant/orders' })

    await assistant.ask('如何查看订单？')

    expect(assistant.bubbles.value.at(-1)?.error).toBe('提问过于频繁，请 12 秒后再试')
    expect(assistant.error.value).toBe('提问过于频繁，请 12 秒后再试')
  })

  it('navigates only to safe same-site assistant links', () => {
    const navigated: string[] = []
    const client = createAssistantClient({ fetchImpl: vi.fn() })
    const assistant = useAssistant({
      client,
      onNavigate: (path) => {
        const safe = resolveAssistantLinkPath(path)
        if (safe) navigated.push(safe)
      },
    })

    assistant.navigate('/tenant/orders')
    assistant.navigate('//evil.example/phish')
    assistant.navigate('https://evil.example/phish')
    assistant.navigate('/\\evil.example')

    expect(navigated).toEqual(['/tenant/orders'])
    expect(resolveAssistantLinkPath('/tenant/orders?tab=1')).toBe('/tenant/orders?tab=1')
    expect(resolveAssistantLinkPath('//evil.example')).toBeNull()
    expect(resolveAssistantLinkPath('javascript:alert(1)')).toBeNull()
    expect(splitAssistantContent('查看[订单](/tenant/orders)')).toEqual([
      { type: 'text', text: '查看' },
      { type: 'link', text: '订单', path: '/tenant/orders' },
    ])
    expect(splitAssistantContent('[坏](//evil.example)')).toEqual([
      { type: 'text', text: '[坏](//evil.example)' },
    ])
  })
})
