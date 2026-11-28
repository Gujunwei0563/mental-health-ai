/** 时间与格式化工具 */

const pad = (n) => String(n).padStart(2, '0')

export function formatDate(value, withTime = true) {
  if (!value) return '-'
  const d = value instanceof Date ? value : new Date(value)
  if (Number.isNaN(d.getTime())) return '-'
  const date = `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
  return withTime ? `${date} ${pad(d.getHours())}:${pad(d.getMinutes())}` : date
}

/** 消息气泡用的时刻：HH:mm */
export function formatTime(value) {
  if (!value) return ''
  const d = value instanceof Date ? value : new Date(value)
  if (Number.isNaN(d.getTime())) return ''
  return `${pad(d.getHours())}:${pad(d.getMinutes())}`
}

/** 会话列表用的相对时间：刚刚 / 15 分钟前 / 昨天 / 3 天前 / 具体日期 */
export function fromNow(value) {
  if (!value) return ''
  const time = new Date(value).getTime()
  const diff = Date.now() - time
  const minute = 60 * 1000
  const hour = 60 * minute
  const day = 24 * hour

  if (diff < minute) return '刚刚'
  if (diff < hour) return `${Math.floor(diff / minute)} 分钟前`
  if (diff < 6 * hour) return `${Math.floor(diff / hour)} 小时前`

  const d = new Date(time)
  const today = new Date()
  const isYesterday =
    today.getDate() - d.getDate() === 1 &&
    today.getMonth() === d.getMonth() &&
    today.getFullYear() === d.getFullYear()

  if (diff < day) return `今天 ${pad(d.getHours())}:${pad(d.getMinutes())}`
  if (isYesterday) return '昨天'
  if (diff < 7 * day) return `${Math.floor(diff / day)} 天前`
  return formatDate(d, false)
}

/** 把消息按「今天 / 昨天 / 更早」分组 */
export function groupByDay(list, dateGetter) {
  const groups = []
  list.forEach((item) => {
    const date = new Date(dateGetter(item))
    const key = `${date.getFullYear()}-${date.getMonth()}-${date.getDate()}`
    const last = groups[groups.length - 1]
    if (last && last.key === key) last.items.push(item)
    else groups.push({ key, label: fromNow(date), items: [item] })
  })
  return groups
}

export function formatDuration(seconds = 0) {
  if (seconds < 60) return `${seconds} 秒`
  const m = Math.floor(seconds / 60)
  const s = seconds % 60
  return s ? `${m} 分 ${s} 秒` : `${m} 分钟`
}

export function formatNumber(num = 0) {
  if (num >= 10000) return `${(num / 10000).toFixed(1)}w`
  if (num >= 1000) return `${(num / 1000).toFixed(1)}k`
  return String(num)
}

export function randomId(prefix = 'id') {
  return `${prefix}-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 8)}`
}
