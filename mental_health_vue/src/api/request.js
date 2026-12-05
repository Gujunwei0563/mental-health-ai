import axios from 'axios'
import { ElMessage } from 'element-plus'

import { BASE_URL, STORAGE_PREFIX } from '@/config'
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
// 有有效 token 时一律视为登录用户，避免残留的 guest-mode 把已登录用户误判为游客
// （曾导致「先游客体验再注册」的用户发消息时被直接跳回登录页、无回复）
export const isGuest = () => !getItem('token', '') && getItem('guest-mode', false)

function clearCredentials() {
  removeItem('token')
  removeItem('refresh-token')
}

/**
 * 认证失败后的处理：游客身份不硬跳登录（避免点击个人类功能时整页闪退），
 * 只温和提示；已登录用户仍清理凭据并跳登录页。
 */
function handleAuthFailure(msg) {
  if (isGuest()) {
    ElMessage.info(msg || '该功能需要登录，登录后即可使用')
    return
  }
  clearCredentials()
  if (!location.pathname.startsWith('/login')) location.href = '/login'
}

// 多标签页共享令牌：一个标签续期后，其它标签同步新令牌，避免拿着旧 refresh token
// 去续期导致 A0230（轮换后旧 token 立即作废），表现为部分用户 AI 对话无响应
if (typeof window !== 'undefined') {
  window.addEventListener('storage', (e) => {
    if (!e.key || !e.key.startsWith(STORAGE_PREFIX)) return
    const key = e.key.slice(STORAGE_PREFIX.length)
    if ((key === 'token' || key === 'refresh-token') && e.newValue === null) {
      clearCredentials()
      return
    }
    // 其它标签续期成功后，localStorage 已是新值；这里清除本模块可能缓存的旧令牌引用，
    // 后续 getItem 会读到新值，避免拿旧 refresh token 去续期导致 A0230
    if (key === 'token' || key === 'refresh-token') {
      refreshing = null
    }
  })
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

/** 供原生 fetch（SSE）复用同一套续期逻辑，避免各写一份造成 refresh token 竞态 */
export { refreshToken }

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

    // 令牌类错误（含 refresh 失败返回的 A0230）必须清理凭据并跳登录，
    // 否则前端停留在"有 token 但已失效"的僵死状态，表现为消息发出去却没有任何回复
    if ([ERR.UNAUTHORIZED, ERR.UNAUTHORIZED_401, ERR.TOKEN_INVALID, ERR.TOKEN_EXPIRED, ERR.TOKEN_BLOCKED].includes(code) && !config.skipAuthHandler) {
      handleAuthFailure()
    }

    if (!config.silent) ElMessage.error(messageOf(code, message))
    return Promise.reject(new ApiError(code, messageOf(code, message), data))
  },
  (error) => {
    const config = error?.config || {}
    if (error?.code === 'ECONNABORTED') {
      if (!config.silent) ElMessage.error('请求超时，请稍后重试')
      return Promise.reject(new ApiError(ERR.NETWORK, '请求超时'))
    }

    const status = error?.response?.status
    const code = error?.response?.data?.code

    // 后端过期走 HTTP 401 + code A0232：静默续期后重放一次
    if (status === 401 && code === ERR.TOKEN_EXPIRED && !config.__retry && !config.skipAuthHandler) {
      return refreshToken()
        .then((token) => {
          if (!token) throw error
          config.__retry = true
          return request.request(config)
        })
        .catch(() => {
          handleAuthFailure('登录已过期，请重新登录')
          return Promise.reject(new ApiError(ERR.TOKEN_EXPIRED, '登录已过期，请重新登录'))
        })
    }

    if (status === 401 && !config.skipAuthHandler) {
      handleAuthFailure('登录状态已失效，请重新登录')
      return Promise.reject(new ApiError(ERR.UNAUTHORIZED, '登录状态已失效'))
    }

    // 保留后端返回的业务码与文案，否则按 err.code 做判断的业务逻辑永远失配
    const backendMsg = error?.response?.data?.msg || error?.response?.data?.message
    const backendCode = error?.response?.data?.code
    const msg = backendMsg || (status ? `服务异常（${status}）` : '网络异常，请检查网络连接')
    if (!config.silent) ElMessage.error(msg)
    return Promise.reject(new ApiError(backendCode || ERR.NETWORK, msg, error?.response?.data))
  },
)

export default request
