import request from './request'

export const getDashboard = () => request.get('/user/dashboard')
export const updateProfile = (data) => request.put('/user/profile', data)
export const getSettings = () => request.get('/user/settings')
export const updateSettings = (data) => request.put('/user/settings', data)

/** 清空该账号下的全部对话与记录（GDPR 风格的被遗忘权） */
export const clearUserData = () => request.delete('/user/data')

export const getCrisisResources = () => request.get('/crisis/resources')
