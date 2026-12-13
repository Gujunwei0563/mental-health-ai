import request from './request'
import { getItem, setItem, removeItem } from '@/utils/storage'

/**
 * 登录：POST /api/user/login
 * 后端 UserLoginCommandDTO 只认 username（支持用户名或邮箱登录），前端表单字段为 account
 * 后端响应：{ token, accessToken, refreshToken, roleType, userInfo }
 */
export function login(data) {
  return request
    .post('/user/login', { username: data.account ?? data.username, password: data.password }, { skipAuthHandler: true })
    .then((data) => {
      if (data?.token) {
        setItem('token', data.token)
        // 清除游客标记：先点「游客体验」再登录/注册的用户，若不清会在发消息时被判为游客
        // 直接跳登录页，表现为「发消息后闪回登录页、没有任何回复」
        removeItem('guest-mode')
        if (data.refreshToken) setItem('refresh-token', data.refreshToken)
        if (data.userInfo) setItem('profile', data.userInfo)
      }
      return data
    })
}

function shortHash(str) {
  let h = 2166136261
  for (let i = 0; i < str.length; i += 1) {
    h ^= str.charCodeAt(i)
    h = Math.imul(h, 16777619)
  }
  return (h >>> 0).toString(36)
}

/**
 * 注册：POST /api/user/add
 * 后端必填 username（仅字母数字下划线）、email、confirmPassword；
 * 前端表单只有 account（手机号/邮箱）+ password + nickname，这里做字段映射：
 * - 手机号注册时同时回传 phone，并生成带前缀的唯一 username
 * - 邮箱注册时若含特殊字符，附加短哈希防止 a.b@qq.com 与 a_b@qq.com 冲突
 */
export async function register(data) {
  const account = String(data.account ?? data.username ?? '').trim()
  const isEmail = account.includes('@')
  const isPhone = /^1[3-9]\d{9}$/.test(account)
  let username
  if (isPhone) {
    username = `u_${account}`
  } else if (isEmail) {
    const sanitized = account.replace(/[^a-zA-Z0-9_]/g, '_')
    username = sanitized === account ? sanitized : `${sanitized.slice(0, 38)}_${shortHash(account)}`
  } else {
    username = account.replace(/[^a-zA-Z0-9_]/g, '_')
  }
  await request.post(
    '/user/add',
    {
      username,
      email: isEmail ? account : `${account}@phone.placeholder`,
      ...(isPhone ? { phone: account } : {}),
      nickname: data.nickname || account,
      password: data.password,
      confirmPassword: data.password,
    },
    { skipAuthHandler: true },
  )
  return login(data)
}

/** 退出登录：POST /api/user/logout（后端从 Redis 移除 token 使其立即失效）；请求失败不阻塞本地清理 */
export function logout() {
  return request
    .post('/user/logout', { refreshToken: getItem('refresh-token') }, { skipAuthHandler: true })
    .catch(() => {})
}

/** 当前登录用户信息：GET /api/user/current */
export function fetchProfile() {
  return request.get('/user/current')
}
