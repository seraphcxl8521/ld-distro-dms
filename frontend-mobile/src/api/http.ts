interface RequestOptions {
  url: string
  method?: 'GET' | 'POST' | 'PUT' | 'DELETE'
  data?: Record<string, unknown>
}

interface ApiEnvelope<T> {
  code: number
  message: string
  data: T
  traceId?: string
}

const API_BASE_URL = import.meta.env.VITE_API_BASE_URL || 'http://127.0.0.1:8080'

export function distributorRequest<T>(options: RequestOptions): Promise<T> {
  return new Promise((resolve, reject) => {
    const token = uni.getStorageSync('dms_distributor_token')
    uni.request({
      url: `${API_BASE_URL}/api/distributor${options.url}`,
      method: options.method ?? 'GET',
      data: options.data,
      header: token ? { Authorization: `Bearer ${String(token)}` } : {},
      success: (response) => {
        const envelope = response.data as ApiEnvelope<T>
        if (envelope && envelope.code === 0) {
          resolve(envelope.data)
          return
        }
        reject(new Error(envelope?.message || '请求失败'))
      },
      fail: (error) => {
        reject(new Error(error.errMsg || '网络请求失败'))
      },
    })
  })
}
