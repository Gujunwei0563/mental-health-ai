import { BASE_URL } from '@/config'
import request, { refreshToken } from './request'
import { fetchStream } from './sse'
import { getItem as _getItem, setItem as _setItem } from '@/utils/storage'

/* ---------------------------- 会话管理（后端：/psychological-chat） ---------------------------- */

/** 后端会话实体 → 前端会话对象 */
const adaptSession = (s) => ({
  id: `session_${s.id}`,
  title: s.sessionTitle || '新的对话',
  updatedAt: s.startedAt ? new Date(s.startedAt).getTime() : Date.now(),
  messageCount: 0,
  pinned: s.pinned ? 1 : 0,
})

/** 后端消息实体 → 前端消息对象 */
const adaptMessage = (m) => ({
  id: m.id,
  role: m.senderType === 1 ? 'user' : 'assistant',
  content: m.content || '',
  feedback: m.feedback || null,
  createdAt: m.createdAt ? new Date(m.createdAt).getTime() : Date.now(),
})

export const listSessions = (params) =>
  request.get('/psychological-chat/sessions', { params }).then((list = []) => {
    const sessions = (Array.isArray(list) ? list : []).map(adaptSession)
    const kw = params?.keyword?.trim()
    return kw ? sessions.filter((s) => s.title.includes(kw)) : sessions
  })

/**
 * 会话详情（历史消息）
 * @param {string} id 形如 session_1
 */
export const getSession = (id) =>
  request.get(`/psychological-chat/sessions/${id}/messages`).then((list = []) => ({
    messages: (Array.isArray(list) ? list : []).map(adaptMessage),
  }))

/**
 * 新建会话：后端创建会话必须携带初始消息（ConsultationSessionCreateDTO.initialMessage），
 * 因此先返回本地草稿，真正的建库发生在首条消息发送时（见 streamCompletion）。
 */
export const createSession = (data) =>
  Promise.resolve({ id: '', title: data?.title || '新的对话', updatedAt: Date.now(), messageCount: 0 })

// 会话管理（后端：PATCH/DELETE /psychological-chat/sessions）
export const renameSession = (id, data) =>
  request.patch(`/psychological-chat/sessions/${id}`, data)
export const deleteSession = (id) =>
  request.delete(`/psychological-chat/sessions/${id}`)
export const clearSessions = () =>
  request.delete('/psychological-chat/sessions')

// 消息反馈 / 删除（后端：/psychological-chat/messages）
export const feedbackMessage = (messageId, data) =>
  request.post(`/psychological-chat/messages/${messageId}/feedback`, data)
export const deleteMessage = (messageId) =>
  request.delete(`/psychological-chat/messages/${messageId}`)

/** 追问建议（后端暂未实现，保留本地兜底） */
export const getFollowUpSuggestions = () => Promise.resolve([])

// 热门问题 / 快捷话题（后端：GET /psychological-chat/hot-questions|topics）
export const getHotQuestions = () =>
  request.get('/psychological-chat/hot-questions').then((list = []) => (Array.isArray(list) ? list : []))
export const getQuickTopics = () =>
  request.get('/psychological-chat/topics').then((list = []) => (Array.isArray(list) ? list : []))

/** 非流式对话（兜底方案，后端暂仅提供流式接口） */
export const completion = (payload) =>
  Promise.reject(new Error('后端暂不支持非流式对话'))

/**
 * 流式对话（后端：POST /psychological-chat/stream，SSE 事件 message/done/error）
 * @param {object} payload { sessionId, messages, mode, deepThink }
 * @param {object} handlers { onMeta, onDelta, onDone, onError, signal }
 * @returns {{ cancel: () => void }}
 */
export function streamCompletion(payload, { onMeta, onDelta, onDone, onError, signal } = {}) {
  const controller = new AbortController()
  const outerSignal = signal
  const onOuterAbort = () => controller.abort()
  outerSignal?.addEventListener?.('abort', onOuterAbort)

  ;(async () => {
    try {
      // 后端接口只接收当前这条用户消息（历史由后端 ChatMemory 维护）
      const lastUser = [...(payload.messages || [])].reverse().find((m) => m.role === 'user')
      const userMessage = lastUser?.content || ''

      // 无会话（或本地遗留了非后端格式的旧会话ID）时先创建会话（后端要求携带初始消息建会话）
      let sessionId = payload.sessionId
      if (!sessionId || !String(sessionId).startsWith('session_')) {
        const session = await request.post('/psychological-chat/session/start', {
          sessionTitle: userMessage.slice(0, 18),
          initialMessage: userMessage,
        })
        sessionId = session?.sessionId
        // 后端无 meta 事件，手动回填 sessionId 供侧栏同步
        onMeta?.({ sessionId })
      }

      await fetchStream(
        `${BASE_URL}/psychological-chat/stream`,
        { sessionId, userMessage, mode: payload.mode },
        (event, data) => {
          if (event === 'message') {
            // data 为后端 Result 包装：{ code, msg, data: { content, type } }
            onDelta?.(data?.data?.content ?? data?.content ?? '')
          } else if (event === 'done') {
            // done 事件同样由 Result 包装，解包后交给 store
            onDone?.(data?.data ?? data ?? {})
          } else if (event === 'error') {
            onError?.(new Error(data?.msg || data?.message || '生成失败'))
          }
        },
        controller.signal,
        {
          refreshToken,
          onAuthFailed: () => {
            localStorage.removeItem('xq-token')
            localStorage.removeItem('xq-refresh-token')
            if (!location.pathname.startsWith('/login')) location.href = '/login'
          },
        },
      )
    } catch (err) {
      if (err?.name !== 'AbortError') onError?.(err)
      else onDone?.({ aborted: true })
    } finally {
      outerSignal?.removeEventListener?.('abort', onOuterAbort)
    }
  })()

  return {
    cancel() {
      controller.abort()
    },
  }
}

/* ---------------------------- 游客对话（无需登录，每日限额） ---------------------------- */

/** 获取/生成游客标识：存 localStorage，同一浏览器每天共用一个额度 */
export function getGuestId() {
  let id = _getItem('guest-id', '')
  if (!id) {
    id = 'g_' + Date.now().toString(36) + '_' + Math.random().toString(36).slice(2, 12)
    _setItem('guest-id', id)
  }
  return id
}

/** 查询游客当日剩余次数 */
export async function fetchGuestQuota() {
  try {
    const res = await request.get('/guest/quota', { params: { guestId: getGuestId() }, silent: true })
    return res
  } catch {
    return null
  }
}

/**
 * 游客流式对话：不建会话、不落库，直接调用 /api/guest/stream。
 * 事件与登录用户一致（message / done / error），done 额外带 guestRemaining。
 */
export function guestStreamCompletion(payload, { onDelta, onDone, onError, signal } = {}) {
  const controller = new AbortController()
  const onOuterAbort = () => controller.abort()
  signal?.addEventListener?.('abort', onOuterAbort)

  ;(async () => {
    try {
      await fetchStream(
        `${BASE_URL}/guest/stream`,
        { guestId: getGuestId(), userMessage: payload.userMessage || '', mode: payload.mode },
        (event, data) => {
          if (event === 'message') {
            onDelta?.(data?.data?.content ?? data?.content ?? '')
          } else if (event === 'done') {
            onDone?.(data?.data ?? data ?? {})
          } else if (event === 'error') {
            const err = new Error(data?.msg || data?.message || '生成失败')
            err.code = data?.code
            onError?.(err)
          }
        },
        controller.signal,
      )
    } catch (err) {
      if (err?.name !== 'AbortError') onError?.(err)
      else onDone?.({ aborted: true })
    } finally {
      signal?.removeEventListener?.('abort', onOuterAbort)
    }
  })()

  return {
    cancel() {
      controller.abort()
    },
  }
}
