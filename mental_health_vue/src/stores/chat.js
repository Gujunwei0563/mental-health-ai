import { defineStore } from 'pinia'

import { isGuest } from '@/api/request'
import * as chatApi from '@/api/chat'
import { randomId } from '@/utils/format'
import { getItem, removeItem, setItem } from '@/utils/storage'

/** 对话风格：陪伴倾听 / 结构化引导 / CBT 练习 */
export const CHAT_MODES = [
  { key: 'supportive', label: '倾听陪伴', desc: '以共情为主，先接住情绪', icon: 'Sunny' },
  { key: 'guide', label: '梳理问题', desc: '帮你把困扰拆解成线索', icon: 'Compass' },
  { key: 'cbt', label: 'CBT 练习', desc: '识别自动想法并做认知重评', icon: 'MagicStick' },
]

export const useChatStore = defineStore('chat', {
  state: () => ({
    sessions: [],
    activeId: getItem('active-session') || '',
    messages: [],
    topics: [],
    hotQuestions: [],
    loadingSessions: false,
    loadingMessages: false,
    streaming: false,
    error: '',
    mode: getItem('chat-mode') || 'supportive',
    deepThink: false,
    streamController: null,
    /** 最近一次回复携带的洞察数据，用于右侧面板 */
    insight: null,
    /** 游客当天剩余免费对话次数（登录用户为 null） */
    guestRemaining: null,
    keyword: '',
  }),
  getters: {
    activeSession: (s) => s.sessions.find((x) => x.id === s.activeId) || null,
    isEmpty: (s) => !s.messages.length && !s.streaming,
    lastAssistant: (s) => [...s.messages].reverse().find((m) => m.role === 'assistant') || null,
    contextWindow: (s) => s.messages.length,
    riskAlert: (s) => {
      const last = [...s.messages].reverse().find((m) => m.role === 'assistant')
      return last?.riskLevel === 'high' ? last : null
    },
  },
  actions: {
    setKeyword(kw) {
      this.keyword = kw
    },

    async loadSessions() {
      this.loadingSessions = true
      try {
        this.sessions = await chatApi.listSessions({ keyword: this.keyword })
      } finally {
        this.loadingSessions = false
      }
    },

    async loadSidebarData() {
      const [topics, hot] = await Promise.all([chatApi.getQuickTopics(), chatApi.getHotQuestions()])
      this.topics = topics || []
      this.hotQuestions = hot || []
    },

    async openSession(id) {
      if (!id) return
      // 本地遗留的旧格式会话ID（非后端 session_ 前缀）直接清除，避免无效请求
      if (!String(id).startsWith('session_')) {
        this.activeId = ''
        removeItem('active-session')
        this.messages = []
        return
      }
      this.activeId = id
      setItem('active-session', id)
      this.insight = null
      this.loadingMessages = true
      try {
        const detail = await chatApi.getSession(id)
        this.messages = detail?.messages || []
      } catch (e) {
        // 会话不属于当前账号（如同一浏览器换了人登录）时静默重置，避免弹出"操作未完成"
        if (e?.code === '6000' || e?.code === 'A0301' || e?.code === '401') {
          this.activeId = ''
          this.messages = []
          this.insight = null
          removeItem('active-session')
        } else {
          throw e
        }
      } finally {
        this.loadingMessages = false
      }
    },

    async newSession() {
      const session = await chatApi.createSession({ title: '新的对话', mode: this.mode })
      // 后端建会话需携带初始消息，真实建库发生在首条消息发送时，这里不预占侧栏条目
      this.activeId = session.id
      this.messages = []
      this.insight = null
      setItem('active-session', session.id)
      return session
    },

    async renameSession(id, title) {
      await chatApi.renameSession(id, { title })
      const hit = this.sessions.find((s) => s.id === id)
      if (hit) hit.title = title
    },

    async pinSession(id, pinned) {
      await chatApi.renameSession(id, { pinned })
      await this.loadSessions()
    },

    async removeSession(id) {
      await chatApi.deleteSession(id)
      this.sessions = this.sessions.filter((s) => s.id !== id)
      if (this.activeId === id) {
        this.activeId = this.sessions[0]?.id || ''
        this.messages = []
        this.insight = null
        if (this.activeId) await this.openSession(this.activeId)
      }
    },

    async clearAll() {
      await chatApi.clearSessions()
      this.sessions = []
      this.activeId = ''
      this.messages = []
      this.insight = null
    },

    setMode(mode) {
      this.mode = mode
      setItem('chat-mode', mode)
    },

    /** 发送一条消息（流式）；游客走 /api/guest/stream（每日限额），登录用户走原链路 */
    send(text, { onAppend } = {}) {
      const content = String(text || '').trim()
      if (!content || this.streaming) return
      const guest = isGuest()

      const userMsg = { id: randomId('tmp'), role: 'user', content, createdAt: Date.now() }
      const draft = {
        id: randomId('tmp'),
        role: 'assistant',
        content: '',
        createdAt: Date.now(),
        pending: true,
        mode: this.mode,
      }
      this.messages.push(userMsg, draft)
      this.error = ''
      this.streaming = true
      // 每次发送生成唯一 runId，回调收尾时校验，防止 stop 后旧流回调干扰新流
      this._streamRunId = (this._streamRunId || 0) + 1
      const runId = this._streamRunId
      const isCurrent = () => this._streamRunId === runId
      onAppend?.()

      const history = this.messages
        .filter((m) => !m.pending)
        .slice(-20)
        .map((m) => ({ role: m.role, content: m.content }))

      const target = () => this.messages.find((m) => m.id === draft.id)

      // 公共回调：两个通道共用消息追加、洞察、状态收尾
      const handlers = {
          onMeta: ({ sessionId, userMessage, messageId }) => {
            if (sessionId && sessionId !== this.activeId) {
              this.activeId = sessionId
              setItem('active-session', sessionId)
              if (!this.sessions.some((s) => s.id === sessionId)) {
                this.sessions.unshift({
                  id: sessionId,
                  title: content.slice(0, 18),
                  updatedAt: Date.now(),
                  messageCount: 0,
                })
              }
            }
            if (messageId) {
              const hit = target()
              if (hit) hit.id = messageId
              draft.id = messageId
            }
            if (userMessage?.id) userMsg.id = userMessage.id
          },
          onDelta: (chunk) => {
            if (!isCurrent()) return
            const hit = target()
            if (hit) hit.content += chunk
          },
          onDone: (meta = {}) => {
            if (!isCurrent()) return
            const hit = target()
            if (hit) {
              hit.pending = false
              // 用后端回填的真实 id 替换临时 id，否则点赞/点踩/删除会把 tmp-xxx 当 Long 传给后端导致 500
              if (meta.messageId) {
                // 回填的用户消息 id 若与已有消息重复（后端取错消息时）则不覆盖，避免 :key 冲突
                const incomingUserId = String(meta.userMessageId || '')
                const dup = incomingUserId && this.messages.some((m) => m !== userMsg && String(m.id) === incomingUserId)
                if (!dup && incomingUserId) userMsg.id = incomingUserId
                hit.id = String(meta.messageId)
                draft.id = hit.id
              }
              hit.emotion = meta.emotion || hit.emotion
              // 风险只升不降：同一会话内一旦出现过高危表达，后续消息保持该等级，
              // 避免用户转向别的话题后安全提示被降级成「当前状态平稳」
              const rank = { low: 0, medium: 1, high: 2 }
              const prevRank = rank[this.insight?.riskLevel] ?? 0
              const nextRank = rank[meta.riskLevel] ?? 0
              hit.riskLevel = nextRank >= prevRank ? meta.riskLevel : this.insight.riskLevel
              hit.suggestions = meta.suggestions || []
              hit.references = meta.references || []
              hit.tokens = meta.usage?.totalTokens
            }
            // insight 同样只升不降
            const rank2 = { low: 0, medium: 1, high: 2 }
            const prev2 = rank2[this.insight?.riskLevel] ?? 0
            const next2 = rank2[meta.riskLevel] ?? 0
            this.insight = {
              emotion: meta.emotion,
              riskLevel: next2 >= prev2 ? meta.riskLevel : this.insight.riskLevel,
              suggestions: meta.suggestions || [],
              references: meta.references || [],
              usage: meta.usage,
            }
            // 游客剩余次数
            if (meta.guestRemaining != null) this.guestRemaining = meta.guestRemaining
            this.streaming = false
            this.streamController = null
            if (meta.aborted && hit && !hit.content) hit.content = '（已停止生成）'
            if (!guest) this.loadSessions()
            if (meta.aborted) this.saveAborted()
          },
          onError: (err) => {
            if (!isCurrent()) return
            const hit = target()
            const quotaHit = err?.code === '6003'
            if (hit) {
              hit.pending = false
              hit.content = quotaHit
                ? '今日免费体验次数已用完，登录后即可继续和我聊天～'
                : (hit.content || '抱歉，我这边出了点问题，请稍后再试一次。')
              hit.failed = true
            }
            if (quotaHit) this.guestRemaining = 0
            this.error = err?.message || '生成失败'
            this.streaming = false
            this.streamController = null
          },
        }

      if (guest) {
        // 游客：不建会话、不落库，直接走限额接口
        this.streamController = chatApi.guestStreamCompletion(
          { userMessage: content, mode: this.mode },
          handlers,
        )
      } else {
        // 登录用户：原链路（建会话 + 落库 + 记忆）
        this.streamController = chatApi.streamCompletion(
          {
            sessionId: this.activeId || undefined,
            mode: this.mode,
            messages: history,
          },
          handlers,
        )
      }
    },

    /** 初始化游客剩余次数 */
    async initGuestQuota() {
      const res = await chatApi.fetchGuestQuota()
      if (res?.remaining != null) this.guestRemaining = res.remaining
    },

    /** 中断生成：保留已输出的部分；使 runId 失效以忽略旧流的异步回调 */
    stop() {
      this._streamRunId = (this._streamRunId || 0) + 1
      this.streamController?.cancel?.()
      this.streamController = null
      this.streaming = false
      // 旧流的 onDone 会被 isCurrent 忽略，这里直接收尾当前草稿
      const last = this.messages.at(-1)
      if (last?.role === 'assistant' && last.pending) {
        last.pending = false
        last.aborted = true
        if (!last.content) last.content = '（已停止生成）'
      }
    },

    async saveAborted() {
      const last = this.messages.at(-1)
      if (last?.role === 'assistant') last.aborted = true
    },

    /** 重新生成指定 AI 回复；不传 id 时退回最后一条 */
    regenerate(messageId) {
      if (this.streaming) return
      let idx = this.messages.map((m) => m.role).lastIndexOf('user')
      if (messageId) {
        // 找到被点击回复之前最近的一条用户消息，只截断到那一条，保留更早的对话
        const hit = this.messages.findIndex((m) => m.id === messageId)
        if (hit > 0) {
          for (let i = hit - 1; i >= 0; i--) {
            if (this.messages[i].role === 'user') {
              idx = i
              break
            }
          }
        }
      }
      if (idx === -1) return
      const question = this.messages[idx].content
      this.messages = this.messages.slice(0, idx)
      this.send(question)
    },

    async feedback(messageId, type) {
      // 临时 id（游客/失败消息）不能传给后端
      if (String(messageId).startsWith('tmp-')) return
      const hit = this.messages.find((m) => m.id === messageId)
      const prev = hit?.feedback
      const next = prev === type ? null : type
      if (hit) hit.feedback = next
      try {
        await chatApi.feedbackMessage(messageId, {
          messageId,
          feedback: next,
          sessionId: this.activeId,
        })
      } catch (e) {
        // 乐观更新失败时回滚，避免 UI 显示已点赞但后端未记录
        if (hit) hit.feedback = prev
        throw e
      }
    },

    async removeMessage(messageId) {
      if (String(messageId).startsWith('tmp-')) return
      await chatApi.deleteMessage(messageId)
      this.messages = this.messages.filter((m) => m.id !== messageId)
    },

    reset() {
      this.stop()
      this.sessions = []
      this.messages = []
      this.activeId = ''
      this.insight = null
    },
  },
})
