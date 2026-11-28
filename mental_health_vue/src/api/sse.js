import { getItem } from '@/utils/storage'

/**
 * SSE（Server-Sent Events）流式读取工具
 * 后端约定：`Content-Type: text/event-stream`，每条事件形如
 *   event: message
 *   data: {"code":"200","msg":"操作成功","data":{"content":"你好"}}
 */

export function createSSEParser(onEvent) {
  let buffer = ''

  return (text) => {
    buffer += text
    let idx = buffer.indexOf('\n\n')
    while (idx !== -1) {
      const raw = buffer.slice(0, idx)
      buffer = buffer.slice(idx + 2)
      idx = buffer.indexOf('\n\n')

      const evt = { event: 'message', data: '' }
      raw.split('\n').forEach((line) => {
        if (line.startsWith('event:')) evt.event = line.slice(6).trim()
        else if (line.startsWith('data:')) evt.data += line.slice(5).trim()
      })
      if (!evt.data) continue

      let payload = evt.data
      try {
        payload = JSON.parse(evt.data)
      } catch {
        /* 允许 data 为纯文本 */
      }
      onEvent(evt.event, payload)
    }
  }
}

/**
 * 发起流式请求
 * @param {string} url 完整地址
 * @param {object} body 请求体
 * @param {(event:string, data:any)=>void} onEvent 事件回调
 * @param {AbortSignal} signal 取消信号
 */
export async function fetchStream(url, body, onEvent, signal) {
  const token = getItem('token')
  const res = await fetch(url, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Accept: 'text/event-stream',
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
    },
    body: JSON.stringify(body),
    signal,
  })

  if (!res.ok || !res.body) {
    throw new Error(`流式接口异常：${res.status}`)
  }

  const reader = res.body.getReader()
  const decoder = new TextDecoder('utf-8')
  const feed = createSSEParser(onEvent)

  for (;;) {
    const { value, done } = await reader.read()
    if (done) break
    feed(decoder.decode(value, { stream: true }))
  }
  feed('\n\n')
}
