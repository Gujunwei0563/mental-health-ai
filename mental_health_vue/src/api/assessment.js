import request from './request'

/** 量表分类 */
export const getCategories = () => request.get('/assessments/categories')

/** 量表列表（分页 / 分类 / 关键词 / 排序） */
export const listAssessments = (params) => request.get('/assessments', { params })

/** 量表详情（含题目） */
export const getAssessment = (id) => request.get(`/assessments/${id}`)

/** 提交作答并获取评分结果 */
export const submitAssessment = (id, data) => request.post(`/assessments/${id}/submit`, data)

/** 我的测评记录 */
export const listRecords = (params) => request.get('/assessments/records', { params })

/** 单条记录详情 */
export const getRecord = (id) => request.get(`/assessments/records/${id}`)

export const deleteRecord = (id) => request.delete(`/assessments/records/${id}`)
