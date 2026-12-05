/** 与后端 ResultCode.java 的错误码保持一致（后端 code 为字符串） */
export const ERR = {
  OK: '200',
  PARAM_ERROR: '400',
  PARAM_MISSING: '4001',
  PARAM_INVALID: '4002',
  UNAUTHORIZED: 'A0301',
  UNAUTHORIZED_401: '401',
  TOKEN_INVALID: 'A0230',
  TOKEN_EXPIRED: 'A0232',
  TOKEN_BLOCKED: 'A0233',
  FORBIDDEN: 'A0231',
  SYSTEM_ERROR: '500',
  BUSINESS_ERROR: '6000',
  // 前端本地语义：后端暂未定义专用码，命中时由业务层拦截
  RISK_DETECTED: '40302',
  NETWORK: '-1',
}

const MESSAGES = {
  [ERR.PARAM_ERROR]: '请求参数有误，请检查后重试',
  [ERR.PARAM_MISSING]: '缺少必要的请求参数',
  [ERR.PARAM_INVALID]: '请求参数格式不正确',
  [ERR.UNAUTHORIZED]: '登录状态已失效，请重新登录',
  [ERR.TOKEN_INVALID]: '登录状态无效，请重新登录',
  [ERR.TOKEN_EXPIRED]: '登录已过期，请重新登录',
  [ERR.TOKEN_BLOCKED]: '登录状态已被禁用，请重新登录',
  [ERR.FORBIDDEN]: '暂无访问权限',
  [ERR.SYSTEM_ERROR]: '服务暂时不可用，请稍后再试',
  [ERR.BUSINESS_ERROR]: '操作未完成，请稍后重试',
  [ERR.RISK_DETECTED]: '检测到你可能正处于困扰中，请先查看求助资源',
  [ERR.NETWORK]: '网络异常，请检查网络连接',
}

export function messageOf(code, serverMessage) {
  // 登录态提示用前端统一文案，避免「token已过期」这类技术文案直接暴露
  if (code === ERR.TOKEN_EXPIRED) return MESSAGES[code]
  // 后端 msg 带具体原因时一律优先展示，避免 6000/400/4001/500 等被通用文案覆盖
  if (serverMessage) return serverMessage
  return MESSAGES[code] || '操作失败，请稍后重试'
}
