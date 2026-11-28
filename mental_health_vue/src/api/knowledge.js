import request from './request'

export const getKnowledgeCategories = () => request.get('/knowledge/categories')
export const getHotKeywords = () => request.get('/knowledge/hot-keywords')

/** 文章列表：{ page, pageSize, category, tag, keyword, sort } */
export const listArticles = (params) => request.get('/knowledge/articles', { params })

export const getArticle = (id) => request.get(`/knowledge/articles/${id}`)

/** 收藏 / 取消收藏（幂等切换） */
export const toggleFavorite = (id) => request.post(`/knowledge/articles/${id}/favorite`)

export const listFavorites = (params) => request.get('/knowledge/favorites', { params })

export const listHistory = () => request.get('/knowledge/history')
