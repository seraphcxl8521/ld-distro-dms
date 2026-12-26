import axios, { type AxiosInstance, type AxiosRequestConfig } from 'axios'

export interface ApiResponse<T> {
  code: number
  message: string
  data: T
  traceId?: string
}

function createClient(baseURL: string): AxiosInstance {
  const client = axios.create({
    baseURL,
    timeout: 15_000,
    headers: { 'Content-Type': 'application/json' },
  })

  client.interceptors.request.use((config) => {
    const token = localStorage.getItem('dms_admin_token')
    if (token) {
      config.headers.Authorization = `Bearer ${token}`
    }
    return config
  })

  return client
}

function unwrap<T>(promise: Promise<{ data: ApiResponse<T> }>): Promise<T> {
  return promise.then(({ data }) => {
    if (data.code !== 0) {
      throw new Error(data.message || '请求失败')
    }
    return data.data
  })
}

const platformClient = createClient('/api/platform')
const tenantClient = createClient('/api/tenant')

export function platformRequest<T>(config: AxiosRequestConfig): Promise<T> {
  return unwrap<T>(platformClient.request<ApiResponse<T>>(config))
}

export function tenantRequest<T>(config: AxiosRequestConfig): Promise<T> {
  return unwrap<T>(tenantClient.request<ApiResponse<T>>(config))
}
