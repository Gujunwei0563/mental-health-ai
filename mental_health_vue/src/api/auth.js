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

/**
 * 注册：POST /api/user/add
 * 后端必填 username（仅字母数字下划线）、email、confirmPassword；
 * 前端表单只有 account（手机号/邮箱）+ password + nickname，这里做字段映射。
 * 后端注册成功不返回 token，因此注册后自动走一次登录，实现"注册即登录"。
 */
export async function register(data) {
  const account = String(data.account ?? data.username ?? '').trim()
  const isEmail = account.includes('@')
  const username = isEmail ? account.replace(/[^a-zA-Z0-9_]/g, '_') : account
  await request.post(
    '/user/add',
    {
      username,
      email: isEmail ? account : `${account}@phone.placeholder`,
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
