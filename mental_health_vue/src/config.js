/** 运行时配置：可通过 .env 文件覆盖 */

export const APP_NAME = '心晴'
export const APP_SLOGAN = '心理健康教育 AI 助手'
export const APP_VERSION = '1.0.0'

/** 接口基础路径，联调后端时保持默认即可（vite 已配置 /api 代理，后端接口前缀为 /api） */
export const BASE_URL = import.meta.env.VITE_API_BASE_URL || '/api'

/** 本地存储 key 前缀 */
export const STORAGE_PREFIX = 'xq-'

/** 危机干预：命中风险词时前端展示的求助入口 */
export const CRISIS_HOTLINES = [
  { label: '全国 24 小时心理援助热线', phone: '400-161-9995' },
  { label: '北京心理危机研究与干预中心', phone: '010-82951332' },
  { label: '生命热线（希望 24）', phone: '400-161-9995' },
  { label: '紧急医疗救助', phone: '120' },
]
