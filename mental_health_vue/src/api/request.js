import axios from 'axios'
import { ElMessage } from 'element-plus'

import { BASE_URL } from '@/config'
import { getItem, removeItem, setItem } from '@/utils/storage'
import { ERR, messageOf } from './error-code'

/** 业务异常：code 见后端 ResultCode.java */
export class ApiError extends Error {
  constructor(code, message, payload) {
    super(message)
    this.name = 'ApiError'
    this.code = code
    this.payload = payload
  }
}

const request = axios.create({
  baseURL: BASE_URL,
  timeout: 20000,
  headers: { 'Content-Type': 'application/json' },
})

/** 游客浏览模式：仅本地标记，不访问需要登录的接口 */
export const isGuest = () => getItem('guest-mode', false)

function clearCredentials() {
  removeItem('token')
  removeItem('refresh-token')
}

request.interceptors.request.use(
  (config) => {
    const token = getItem('token')
    if (token) config.headers.Authorization = `Bearer ${token}`
    return config
  },
  (error) => Promise.reject(error),
)

let refreshing = null

function refreshToken() {
  if (!refreshing) {
    refreshing = request
      .post(
        '/auth/refresh',
        { refreshToken: getItem('refresh-token') },
        { silent: true, skipAuthHandler: true },
      )
      .then((data) => {
        const { accessToken, refreshToken: rt } = data || {}
        if (accessToken) {
          setItem('token', accessToken)
          if (rt) setItem('refresh-token', rt)
        }
        return accessToken
      })
      .catch(() => '')
      .finally(() => {
        refreshing = null
      })
  }
  return refreshing
}

request.interceptors.response.use(
  async (response) => {
    const body = response.data
    // 非标准响应体（如文件流）直接透传
    if (!body || typeof body !== 'object' || !('code' in body)) return body

    const { code, data } = body
    const message = body.message ?? body.msg
    if (code === ERR.OK) return data

    const config = response.config || {}

    // 兼容后端改为 200 响应体返回过期码的情况
    if (code === ERR.TOKEN_EXPIRED && !config.__retry && !config.skipAuthHandler) {
      const token = await refreshToken()
      if (token) {
        config.__retry = true
        return request.request(config)
      }
    }

    if (code === ERR.UNAUTHORIZED && !config.skipAuthHandler) {
      clearCredentials()
      if (!location.pathname.startsWith('/login')) location.href = '/login'
    }

    if (!config.silent) ElMessage.error(messageOf(code, message))
    return Promise.reject(new ApiError(code, messageOf(code, message), data))
  },
  (error) => {
    if (error?.code === 'ECONNABORTED') {
      ElMessage.error('请求超时，请稍后重试')
      return Promise.reject(new ApiError(ERR.NETWORK, '请求超时'))
    }

    const status = error?.response?.status
    const code = error?.response?.data?.code
    const config = error?.config || {}

    // 后端过期走 HTTP 401 + code A0232：静默续期后重放一次
    if (status === 401 && code === ERR.TOKEN_EXPIRED && !config.__retry && !config.skipAuthHandler) {
      return refreshToken()
        .then((token) => {
          if (!token) throw error
          config.__retry = true
          return request.request(config)
        })
        .catch(() => {
          clearCredentials()
          if (!location.pathname.startsWith('/login')) location.href = '/login'
          return Promise.reject(new ApiError(ERR.TOKEN_EXPIRED, '登录已过期，请重新登录'))
        })
    }

    if (status === 401 && !config.skipAuthHandler) {
      clearCredentials()
      if (!location.pathname.startsWith('/login')) {
        ElMessage.error('登录状态已失效，请重新登录')
        location.href = '/login'
      }
      return Promise.reject(new ApiError(ERR.UNAUTHORIZED, '登录状态已失效'))
    }

    const msg = status ? `服务异常（${status}）` : '网络异常，请检查网络连接'
    ElMessage.error(msg)
    return Promise.reject(new ApiError(ERR.NETWORK, msg))
  },
)

export default request
