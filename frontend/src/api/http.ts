import axios, { AxiosError } from 'axios'

export const http = axios.create({
  baseURL: '/api',
  withCredentials: true,
  headers: { 'X-Requested-With': 'life-timeline' },
  timeout: 60000,
})

export function errorMessage(err: unknown): string {
  if (err instanceof AxiosError) {
    const data = err.response?.data
    if (data?.detail) {
      if (typeof data.detail === 'string') return data.detail
      if (Array.isArray(data.detail)) {
        return data.detail.map((d: any) => d.msg || JSON.stringify(d)).join('；')
      }
    }
    if (err.code === 'ECONNABORTED') return '请求超时，请稍后重试'
    if (!err.response) return '网络异常，无法连接服务端'
    return `请求失败（${err.response.status}）`
  }
  return err instanceof Error ? err.message : '未知错误'
}

let onUnauthorized: (() => void) | null = null
export function setUnauthorizedHandler(fn: () => void) {
  onUnauthorized = fn
}

http.interceptors.response.use(
  (res) => res,
  (err: AxiosError) => {
    const url = err.config?.url || ''
    if (err.response?.status === 401 && !url.includes('/auth/login') && !url.includes('/auth/me')) {
      onUnauthorized?.()
    }
    return Promise.reject(err)
  },
)
