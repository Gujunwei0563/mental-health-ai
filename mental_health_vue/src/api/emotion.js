import request from './request'

/** 情绪字典（情绪类型 + 可选标签） */
export const getEmotionMeta = () => request.get('/emotions/meta')

/** 新增 / 更新当日打卡：同一天重复提交按覆盖处理 */
export const checkIn = (data) => request.post('/emotions', data)

/** 打卡列表：{ month: 'YYYY-MM' } */
export const listEmotions = (params) => request.get('/emotions', { params })

/** 趋势：{ days: 30 } */
export const getTrend = (params) => request.get('/emotions/trend', { params })

/** 统计：连续天数、平均分、情绪分布 */
export const getStats = () => request.get('/emotions/stats')

export const deleteEmotion = (id) => request.delete(`/emotions/${id}`)
