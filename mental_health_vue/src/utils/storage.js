import { STORAGE_PREFIX } from '@/config'

export function getItem(key, fallback = null) {
  try {
    const raw = localStorage.getItem(STORAGE_PREFIX + key)
    if (raw === null) return fallback
    return JSON.parse(raw)
  } catch {
    return fallback
  }
}

export function setItem(key, value) {
  try {
    localStorage.setItem(STORAGE_PREFIX + key, JSON.stringify(value))
  } catch {
    /* 忽略隐私模式下的写入异常 */
  }
}

export function removeItem(key) {
  localStorage.removeItem(STORAGE_PREFIX + key)
}
