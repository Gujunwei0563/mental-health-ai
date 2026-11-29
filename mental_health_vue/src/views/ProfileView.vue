<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'

import { clearUserData, getCrisisResources } from '@/api/user'
import { listFavorites, listHistory } from '@/api/knowledge'
import { listRecords } from '@/api/assessment'
import { getEmotionMeta } from '@/api/emotion'
import { useUserStore } from '@/stores/user'
import { useChatStore } from '@/stores/chat'
import { formatDate, formatNumber } from '@/utils/format'

const router = useRouter()
const user = useUserStore()
const chat = useChatStore()

const loading = ref(false)
const tab = ref('overview')
const moods = ref([])
const favorites = ref([])
const history = ref([])
const records = ref([])
const hotlines = ref([])

const profile = computed(() => user.profile || {})
const defaultMode = ref(profile.value.consultationMode || 'supportive')
const settings = ref({
  theme: 'light',
  reminderTime: '21:30',
  reminderEnabled: true,
  crisisAutoDetect: true,
  shareForResearch: false,
  memoryEnabled: true,
})

/** 资料编辑弹窗 */
const editVisible = ref(false)
const editForm = reactive({
  nickname: '',
  role: '',
  identity: '',
  phone: '',
  email: '',
  consultationMode: 'supportive',
  reminder: true,
  anonymous: true,
})
const modeOptions = [
  { value: 'supportive', label: '倾听陪伴型 · 先接住情绪' },
  { value: 'guide', label: '引导探索型 · 帮你理清问题' },
  { value: 'cbt', label: '认知行为型 · 给具体练习' },
]

const moodMap = computed(() => Object.fromEntries(moods.value.map((m) => [m.code, m])))
const lastMood = computed(() => moodMap.value[user.dashboard.lastMood] || null)

const stats = computed(() => {
  const d = user.dashboard
  return [
    { key: 'sessions', label: '对话会话', value: formatNumber(d.sessions), icon: 'ChatDotRound', color: '#5b8c7b' },
    { key: 'messages', label: '消息条数', value: formatNumber(d.messages), icon: 'ChatLineSquare', color: '#8b7bd8' },
    { key: 'assessments', label: '完成测评', value: formatNumber(d.assessments), icon: 'Files', color: '#e0a33f' },
    { key: 'checkins', label: '情绪打卡', value: formatNumber(d.checkins), icon: 'Sunny', color: '#e07a5f' },
  ]
})

const timeLabel = computed(() => {
  const m = Number(user.dashboard.minutes) || 0
  if (m < 60) return `${m} 分钟`
  return `${Math.floor(m / 60)} 小时 ${m % 60} 分钟`
})

async function loadAll() {
  loading.value = true
  try {
    const [meta, favs, his, recs, crisis] = await Promise.all([
      getEmotionMeta(),
      listFavorites({ page: 1, pageSize: 6 }),
      listHistory(),
      listRecords({ page: 1, pageSize: 5 }),
      getCrisisResources(),
    ])
    moods.value = meta.moods || []
    favorites.value = favs.list || []
    history.value = his || []
    records.value = recs.list || []
    hotlines.value = crisis.hotlines || []
  } finally {
    loading.value = false
  }
}

function openEdit() {
  Object.assign(editForm, {
    nickname: profile.value.nickname || '',
    role: profile.value.role || '',
    identity: profile.value.identity || '',
    phone: profile.value.phone || '',
    email: profile.value.email || '',
    consultationMode: profile.value.consultationMode || 'supportive',
    reminder: profile.value.reminder !== false,
    anonymous: profile.value.anonymous !== false,
  })
  editVisible.value = true
}

async function saveProfile() {
  if (!editForm.nickname.trim()) return ElMessage.warning('昵称不能为空')
  await user.updateProfile({ ...editForm, nickname: editForm.nickname.trim() })
  editVisible.value = false
  ElMessage.success('资料已更新')
}

/** 单独切换默认对话风格，不经过编辑弹窗 */
async function saveDefaultMode(value) {
  await user.updateProfile({ consultationMode: value })
  // 同步到聊天 store，否则"默认风格"只对后端生效、当前浏览器对话仍用旧值
  if (value) chat.setMode(value)
  ElMessage.success('已更新默认对话风格')
}

/** 设置项改动即时保存，失败时提示（乐观更新 + 回滚由后端返回的最新值兜底） */
async function saveSettings() {
  const data = await user.updateSettings({ ...settings.value })
  if (data) Object.assign(settings.value, data)
  ElMessage.success('偏好已保存')
}

async function resetData() {
  await ElMessageBox.confirm(
    '这会永久删除该账号下的全部对话记录、测评结果与情绪打卡，且无法恢复。确定继续吗？',
    '清空我的数据',
    { type: 'warning', confirmButtonText: '确认清空', cancelButtonText: '再想想' },
  )
  await clearUserData()
  await Promise.all([user.fetchDashboard(), chat.loadSessions()])
  favorites.value = []
  history.value = []
  records.value = []
  ElMessage.success('已清空全部个人数据')
}

async function doLogout() {
  await ElMessageBox.confirm('退出后本地会话将不再同步，确定退出登录吗？', '退出登录', {
    type: 'info',
    confirmButtonText: '退出',
    cancelButtonText: '取消',
  })
  await user.logout()
  chat.reset()
  router.push('/login')
}

function openCrisis() {
  window.dispatchEvent(new CustomEvent('app:crisis'))
}

// 资料 / 设置可能在别处（登录接口、其它页面）被更新，这里单向同步到本地表单
watch(
  () => profile.value.consultationMode,
  (v) => {
    if (v) defaultMode.value = v
  },
  { immediate: true },
)
watch(
  () => user.settings,
  (v) => {
    if (v) Object.assign(settings.value, v)
  },
  { deep: true },
)

onMounted(async () => {
  await Promise.all([user.fetchDashboard(), user.fetchSettings().catch(() => null)])
  loadAll()
})
</script>

<template>
  <div class="profile" v-loading="loading">
    <!-- 顶部身份卡 -->
    <section class="hero">
      <div class="hero__bg"></div>
      <div class="hero__inner">
        <el-avatar :size="76" :src="user.avatar" class="hero__avatar">
          {{ user.nickname.slice(0, 1) }}
        </el-avatar>
        <div class="hero__meta">
          <div class="hero__name">
            {{ user.nickname }}
            <el-tag v-if="profile.role" size="small" effect="light" round>{{ profile.role }}</el-tag>
            <el-tag v-if="profile.isNew" size="small" type="success" effect="dark" round>新加入</el-tag>
          </div>
          <div class="hero__desc">
            {{ profile.identity || '还没有填写身份' }} · 注册于 {{ formatDate(profile.createdAt, false) }}
          </div>
          <div class="hero__mood">
            <template v-if="lastMood">
              <span class="hero__emoji">{{ lastMood.emoji }}</span>
              最近一次打卡：{{ lastMood.label }}
            </template>
            <template v-else>还没有情绪打卡记录，去记录一下今天的状态吧</template>
          </div>
        </div>
        <div class="hero__ops">
          <el-button type="primary" round @click="openEdit">编辑资料</el-button>
          <el-button round @click="router.push('/emotion')">今日打卡</el-button>
          <el-button round text @click="chat.newSession(); router.push('/chat')">发起新对话</el-button>
        </div>
      </div>
    </section>

    <!-- 数据总览 -->
    <section class="cards">
      <div v-for="item in stats" :key="item.key" class="card">
        <span class="card__icon" :style="{ background: `${item.color}1a`, color: item.color }">
          <el-icon :size="18"><component :is="item.icon" /></el-icon>
        </span>
        <div class="card__value">{{ item.value }}</div>
        <div class="card__label">{{ item.label }}</div>
      </div>
      <div class="card">
        <span class="card__icon" style="background: #eef4f1; color: #45554f">
          <el-icon :size="18"><Timer /></el-icon>
        </span>
        <div class="card__value">{{ timeLabel }}</div>
        <div class="card__label">陪伴时长</div>
      </div>
    </section>

    <el-tabs v-model="tab" class="tabs">
      <!-- 偏好设置 -->
      <el-tab-pane label="偏好设置" name="settings">
        <div class="panel">
          <div class="row">
            <div class="row__text">
              <div class="row__title">默认对话风格</div>
              <div class="row__hint">AI 会优先使用你习惯的方式回应，对话中也可随时切换</div>
            </div>
            <el-select v-model="defaultMode" class="row__ctrl" @change="saveDefaultMode">
              <el-option v-for="m in modeOptions" :key="m.value" :label="m.label" :value="m.value" />
            </el-select>
          </div>
          <el-divider />
          <div class="row">
            <div class="row__text">
              <div class="row__title">每日打卡提醒</div>
              <div class="row__hint">到点提醒你记录一次情绪，坚持记录能更早发现状态变化</div>
            </div>
            <div class="row__ctrl row__ctrl--group">
              <el-time-select
                v-model="settings.reminderTime"
                :disabled="!settings.reminderEnabled"
                start="07:00"
                step="00:30"
                end="23:30"
                class="row__time"
                @change="saveSettings"
              />
              <el-switch v-model="settings.reminderEnabled" @change="saveSettings" />
            </div>
          </div>
          <div class="row">
            <div class="row__text">
              <div class="row__title">危机语句自动识别</div>
              <div class="row__hint">检测到自伤等高风险表达时，立即展示求助资源</div>
            </div>
            <el-switch v-model="settings.crisisAutoDetect" class="row__ctrl" @change="saveSettings" />
          </div>
          <div class="row">
            <div class="row__text">
              <div class="row__title">长期记忆</div>
              <div class="row__hint">允许 AI 记住你的偏好与上下文，让回应更贴合你</div>
            </div>
            <el-switch v-model="settings.memoryEnabled" class="row__ctrl" @change="saveSettings" />
          </div>
          <div class="row">
            <div class="row__text">
              <div class="row__title">匿名用于科研</div>
              <div class="row__hint">去除身份信息后，脱敏数据可用于心理健康研究</div>
            </div>
            <el-switch v-model="settings.shareForResearch" class="row__ctrl" @change="saveSettings" />
          </div>
          <div class="row">
            <div class="row__text">
              <div class="row__title">界面主题</div>
              <div class="row__hint">深色模式适合夜间使用，减少光线刺激</div>
            </div>
            <el-radio-group v-model="settings.theme" class="row__ctrl" @change="saveSettings">
              <el-radio-button value="light">浅色</el-radio-button>
              <el-radio-button value="dark">深色</el-radio-button>
              <el-radio-button value="system">跟随系统</el-radio-button>
            </el-radio-group>
          </div>
        </div>
      </el-tab-pane>

      <!-- 我的收藏 -->
      <el-tab-pane name="favorites">
        <template #label>我的收藏 {{ favorites.length ? `(${favorites.length})` : '' }}</template>
        <div class="panel">
          <el-empty v-if="!favorites.length" description="还没有收藏的文章">
            <el-button type="primary" round @click="router.push('/knowledge')">去逛逛科普</el-button>
          </el-empty>
          <ul v-else class="list">
            <li v-for="a in favorites" :key="a.id" class="list__item" @click="router.push(`/knowledge/${a.id}`)">
              <img v-if="a.cover" :src="a.cover" class="list__cover" :alt="a.title" />
              <div class="list__body">
                <div class="list__title">{{ a.title }}</div>
                <div class="list__desc">{{ a.summary }}</div>
                <div class="list__foot">{{ a.categoryName }} · {{ a.readMinutes }} 分钟阅读</div>
              </div>
            </li>
          </ul>
        </div>
      </el-tab-pane>

      <!-- 浏览历史 -->
      <el-tab-pane label="浏览历史" name="history">
        <div class="panel">
          <el-empty v-if="!history.length" description="暂无浏览记录" />
          <ul v-else class="list list--plain">
            <li
              v-for="h in history"
              :key="h.id"
              class="list__row"
              @click="router.push(`/knowledge/${h.id}`)"
            >
              <span class="list__row-title">{{ h.title }}</span>
              <span class="list__row-time">{{ formatDate(h.viewedAt) }}</span>
            </li>
          </ul>
        </div>
      </el-tab-pane>

      <!-- 测评记录 -->
      <el-tab-pane name="records">
        <template #label>测评记录 {{ records.length ? `(${records.length})` : '' }}</template>
        <div class="panel">
          <el-empty v-if="!records.length" description="还没有测评记录">
            <el-button type="primary" round @click="router.push('/assessment')">开始一次测评</el-button>
          </el-empty>
          <el-table v-else :data="records" style="width: 100%">
            <el-table-column prop="scaleTitle" label="量表" min-width="180" />
            <el-table-column label="得分" width="120">
              <template #default="{ row }">{{ row.score }} / {{ row.maxScore }}</template>
            </el-table-column>
            <el-table-column prop="levelName" label="结果" width="120" />
            <el-table-column prop="createdAt" label="时间" min-width="160" :formatter="(r) => formatDate(r.createdAt)" />
            <el-table-column label="操作" width="110" align="right">
              <template #default="{ row }">
                <el-button link type="primary" @click="router.push(`/assessment/${row.scaleId}`)">
                  再测一次
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </el-tab-pane>

      <!-- 数据与安全 -->
      <el-tab-pane label="数据与安全" name="safety">
        <div class="panel">
          <div class="notice">
            <el-icon :size="18"><Lock /></el-icon>
            <div>
              <div class="notice__title">你的心理数据只属于你</div>
              <div class="notice__text">
                对话内容、测评结果与情绪记录仅用于为你提供服务。你可以随时导出或彻底删除，
                删除后我们不会保留任何可用于识别你身份的原始记录。
              </div>
            </div>
          </div>

          <div class="row">
            <div class="row__text">
              <div class="row__title">紧急求助资源</div>
              <div class="row__hint">
                {{ hotlines.map((h) => `${h.label} ${h.phone}`).join(' / ') || '24 小时心理援助热线' }}
              </div>
            </div>
            <el-button class="row__ctrl" round @click="openCrisis">查看热线</el-button>
          </div>
          <el-divider />
          <div class="row">
            <div class="row__text">
              <div class="row__title">清空我的全部数据</div>
              <div class="row__hint">删除所有对话、测评结果与打卡记录，操作不可撤销</div>
            </div>
            <el-button class="row__ctrl" type="danger" plain round @click="resetData">清空数据</el-button>
          </div>
          <div class="row">
            <div class="row__text">
              <div class="row__title">退出登录</div>
              <div class="row__hint">切换账号或结束本次使用</div>
            </div>
            <el-button class="row__ctrl" round @click="doLogout">退出登录</el-button>
          </div>
        </div>
      </el-tab-pane>
    </el-tabs>

    <p class="disclaimer">
      本应用提供心理健康教育与情绪支持，不构成医学诊断或治疗建议。如出现持续痛苦或伤害自己的想法，请及时联系专业机构。
    </p>

    <!-- 资料编辑 -->
    <el-dialog v-model="editVisible" title="编辑资料" width="480px" append-to-body>
      <el-form :model="editForm" label-width="80px" label-position="left">
        <el-form-item label="昵称">
          <el-input v-model="editForm.nickname" maxlength="20" show-word-limit placeholder="希望怎么称呼你" />
        </el-form-item>
        <el-form-item label="身份">
          <el-input v-model="editForm.identity" maxlength="24" placeholder="如：在读研究生 / 职场人" />
        </el-form-item>
        <el-form-item label="角色标签">
          <el-input v-model="editForm.role" maxlength="10" placeholder="如：学生" />
        </el-form-item>
        <el-form-item label="手机号">
          <el-input v-model="editForm.phone" placeholder="用于找回账号" />
        </el-form-item>
        <el-form-item label="邮箱">
          <el-input v-model="editForm.email" placeholder="接收测评报告（可选）" />
        </el-form-item>
        <el-form-item label="默认风格">
          <el-select v-model="editForm.consultationMode" style="width: 100%">
            <el-option v-for="m in modeOptions" :key="m.value" :label="m.label" :value="m.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="打卡提醒">
          <el-switch v-model="editForm.reminder" />
        </el-form-item>
        <el-form-item label="匿名模式">
          <el-switch v-model="editForm.anonymous" />
          <span class="form__hint">开启后咨询师与管理员看不到你的昵称</span>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button round @click="editVisible = false">取消</el-button>
        <el-button type="primary" round @click="saveProfile">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped lang="scss">
.profile {
  max-width: 1080px;
  margin: 0 auto;
  padding: 22px 24px 40px;

  @include respond-down($bp-sm) {
    padding: 16px 14px 32px;
  }
}

.hero {
  position: relative;
  overflow: hidden;
  border-radius: $radius-lg;
  background: $bg-card;
  box-shadow: $shadow-sm;

  &__bg {
    position: absolute;
    inset: 0;
    background: radial-gradient(120% 160% at 8% 0%, rgba(91, 140, 123, 0.16), transparent 60%),
      radial-gradient(100% 140% at 92% 100%, rgba(139, 123, 216, 0.14), transparent 62%);
  }

  &__inner {
    position: relative;
    display: flex;
    align-items: center;
    gap: 20px;
    padding: 26px 28px;

    @include respond-down($bp-sm) {
      flex-wrap: wrap;
      padding: 20px;
    }
  }

  &__avatar {
    flex: none;
    background: linear-gradient(140deg, $color-primary, $color-lavender);
    color: $white;
    font-size: 26px;
  }

  &__meta {
    flex: 1;
    min-width: 0;
  }

  &__name {
    display: flex;
    align-items: center;
    gap: 8px;
    font-size: 21px;
    font-weight: 600;
    color: $text-primary;
  }

  &__desc {
    margin-top: 6px;
    font-size: 13px;
    color: $text-secondary;
  }

  &__mood {
    display: flex;
    align-items: center;
    gap: 6px;
    margin-top: 8px;
    font-size: 13px;
    color: $text-regular;
  }

  &__emoji {
    font-size: 16px;
  }

  &__ops {
    display: flex;
    align-items: center;
    gap: 8px;
    flex-wrap: wrap;

    @include respond-down($bp-sm) {
      width: 100%;
    }
  }
}

.cards {
  display: grid;
  grid-template-columns: repeat(5, 1fr);
  gap: 14px;
  margin-top: 16px;

  @include respond-down($bp-lg) {
    grid-template-columns: repeat(3, 1fr);
  }

  @include respond-down($bp-sm) {
    grid-template-columns: repeat(2, 1fr);
    gap: 10px;
  }
}

.card {
  padding: 16px 18px;
  border-radius: $radius-md;
  background: $bg-card;
  box-shadow: $shadow-xs;
  transition: transform $duration-base $ease-out, box-shadow $duration-base $ease-out;

  &:hover {
    transform: translateY(-2px);
    box-shadow: $shadow-sm;
  }

  &__icon {
    display: inline-flex;
    align-items: center;
    justify-content: center;
    width: 34px;
    height: 34px;
    border-radius: $radius-sm;
  }

  &__value {
    margin-top: 10px;
    font-size: 20px;
    font-weight: 650;
    color: $text-primary;
    @include ellipsis;
  }

  &__label {
    margin-top: 2px;
    font-size: 12px;
    color: $text-secondary;
  }
}

.tabs {
  margin-top: 20px;

  :deep(.el-tabs__item) {
    font-size: 14px;
  }
}

.panel {
  padding: 6px 20px 14px;
  border-radius: $radius-md;
  background: $bg-card;
  box-shadow: $shadow-xs;
}

.row {
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 16px 0;

  @include respond-down($bp-sm) {
    align-items: flex-start;
    flex-direction: column;
  }

  &__text {
    flex: 1;
    min-width: 0;
  }

  &__title {
    font-size: 15px;
    font-weight: 550;
    color: $text-primary;
  }

  &__hint {
    margin-top: 4px;
    font-size: 12.5px;
    line-height: 1.6;
    color: $text-secondary;
  }

  &__ctrl {
    flex: none;

    &--group {
      display: flex;
      align-items: center;
      gap: 10px;
    }
  }

  &__time {
    width: 108px;
  }
}

.notice {
  display: flex;
  gap: 12px;
  margin-top: 14px;
  padding: 14px 16px;
  border-radius: $radius-md;
  background: $bg-soft;
  color: $color-primary-dark;

  &__title {
    font-size: 14px;
    font-weight: 600;
  }

  &__text {
    margin-top: 4px;
    font-size: 12.5px;
    line-height: 1.7;
    color: $text-regular;
  }
}

.list {
  padding: 6px 0;
  margin: 0;
  list-style: none;

  &__item {
    display: flex;
    gap: 14px;
    padding: 12px 6px;
    border-radius: $radius-sm;
    cursor: pointer;
    transition: background $duration-fast;

    &:hover {
      background: $gray-100;
    }
  }

  &__cover {
    flex: none;
    width: 96px;
    height: 62px;
    object-fit: cover;
    border-radius: $radius-sm;
    background: $gray-100;
  }

  &__body {
    min-width: 0;
    flex: 1;
  }

  &__title {
    font-size: 14.5px;
    font-weight: 550;
    color: $text-primary;
    @include ellipsis;
  }

  &__desc {
    margin-top: 4px;
    font-size: 12.5px;
    color: $text-secondary;
    @include ellipsis(2);
  }

  &__foot {
    margin-top: 6px;
    font-size: 12px;
    color: $text-placeholder;
  }

  &__row {
    display: flex;
    align-items: center;
    gap: 14px;
    padding: 11px 6px;
    border-bottom: 1px dashed $gray-200;
    cursor: pointer;

    &:last-child {
      border-bottom: none;
    }

    &:hover .list__row-title {
      color: $color-primary;
    }
  }

  &__row-title {
    flex: 1;
    min-width: 0;
    font-size: 14px;
    color: $text-regular;
    @include ellipsis;
    transition: color $duration-fast;
  }

  &__row-time {
    flex: none;
    font-size: 12px;
    color: $text-placeholder;
  }
}

.disclaimer {
  margin-top: 22px;
  font-size: 12px;
  line-height: 1.8;
  color: $text-placeholder;
  text-align: center;
}

.form__hint {
  margin-left: 10px;
  font-size: 12px;
  color: $text-secondary;
}
</style>
