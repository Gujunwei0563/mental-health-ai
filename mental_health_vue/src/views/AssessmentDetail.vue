<script setup>
import { computed, nextTick, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'

import { getAssessment, submitAssessment } from '@/api/assessment'
import { isGuest } from '@/api/request'
import { renderMarkdown } from '@/utils/markdown'
import { useChatStore } from '@/stores/chat'

const route = useRoute()
const router = useRouter()
const chat = useChatStore()

const scale = ref(null)
const loading = ref(true)
const submitting = ref(false)
const result = ref(null)
const answers = reactive({})

function openCrisis() {
  window.dispatchEvent(new CustomEvent('app:crisis'))
}

const items = computed(() => scale.value?.items || [])
const answeredCount = computed(() => Object.keys(answers).length)
const progress = computed(() =>
  items.value.length ? Math.round((answeredCount.value / items.value.length) * 100) : 0,
)
const allDone = computed(() => answeredCount.value >= items.value.length)

async function load() {
  loading.value = true
  result.value = null
  Object.keys(answers).forEach((k) => delete answers[k])
  try {
    scale.value = await getAssessment(route.params.id)
    document.title = `${scale.value?.title || '量表作答'} · 心晴`
  } catch {
    // 拦截器已弹出后端具体原因（不存在/系统错误/网络异常等），这里只做跳转，不再误报
    router.replace('/assessment')
  } finally {
    loading.value = false
  }
}

onMounted(load)
watch(() => route.params.id, load)

function goTo(index) {
  const el = document.getElementById(`q-${items.value[index].id}`)
  el?.scrollIntoView({ behavior: 'smooth', block: 'center' })
}

async function findFirstUnanswered() {
  const idx = items.value.findIndex((it) => answers[it.id] === undefined)
  if (idx === -1) return
  await nextTick()
  goTo(idx)
  ElMessage.info(`还有 ${items.value.length - answeredCount.value} 题未作答`)
}

async function submit() {
  if (isGuest()) {
    ElMessage.info('登录后即可保存测评结果，先来登录吧～')
    router.push({ name: 'login', query: { redirect: route.fullPath } })
    return
  }
  if (!allDone.value) return findFirstUnanswered()
  submitting.value = true
  try {
    result.value = await submitAssessment(
      scale.value.id,
      {
        answers: items.value.map((it) => {
          const opt = answers[it.id]
          const num = Number(opt)
          return { itemId: it.id, option: opt, ...(Number.isFinite(num) ? { score: num } : {}) }
        }),
      },
    )
    await nextTick()
    window.scrollTo({ top: 0, behavior: 'smooth' })
  } finally {
    submitting.value = false
  }
}

const scorePercent = computed(() => {
  const max = bandMax.value || 1
  return Math.min(100, Math.round(((result.value?.score ?? 0) / max) * 100))
})

const bandMax = computed(() => {
  const bands = scale.value?.bands || []
  return bands.length ? Math.max(...bands.map((b) => b.max)) : 27
})

const bandIndex = computed(() => {
  const bands = scale.value?.bands || []
  const idx = bands.findIndex((b) => result.value?.score >= b.min && result.value?.score <= b.max)
  return idx === -1 ? bands.length - 1 : idx
})

const levelColor = {
  normal: '#5b8c7b',
  mild: '#e0a33f',
  moderate: '#d98c5f',
  'moderately-severe': '#e07a5f',
  severe: '#e05a5a',
}

const adviceHtml = computed(() => renderMarkdown(result.value?.advice || ''))

function askAi() {
  const r = result.value
  chat.newSession()
  router.push({
    path: '/chat',
    query: {
      q: `我刚做完 ${scale.value.title}，得分 ${r.score}/${r.maxScore}，结果是「${r.levelName}」。可以帮我解读一下这个分数意味着什么，以及我接下来可以做些什么吗？`,
    },
  })
}

function reset() {
  load()
}
</script>

<template>
  <div v-loading="loading" class="page page--narrow">
    <button class="back" @click="router.push('/assessment')">
      <el-icon><ArrowLeft /></el-icon>返回量表列表
    </button>

    <!-- 作答态 -->
    <template v-if="scale && !result">
      <header class="head card">
        <div class="head__main">
          <el-tag size="small" effect="plain">{{ scale.code }}</el-tag>
          <h1>{{ scale.title }}</h1>
          <p class="head__brief">{{ scale.brief }}</p>
          <div class="head__meta">
            <span><el-icon><List /></el-icon>{{ scale.questionCount }} 题</span>
            <span><el-icon><Timer /></el-icon>约 {{ scale.duration }} 分钟</span>
            <span><el-icon><Lock /></el-icon>结果会同步到你的账号</span>
          </div>
        </div>
        <div class="head__side">
          <el-progress
            type="circle"
            :width="76"
            :percentage="progress"
            :stroke-width="7"
            color="#5b8c7b"
          />
          <span>{{ answeredCount }} / {{ items.length }}</span>
        </div>
      </header>

      <div class="instruct">
        <el-icon><InfoFilled /></el-icon>
        <span v-html="renderMarkdown(scale.instruction || '')"></span>
      </div>

      <div class="qs">
        <section
          v-for="(item, i) in items"
          :id="`q-${item.id}`"
          :key="item.id"
          class="q card"
          :class="{ 'is-done': answers[item.id] !== undefined }"
        >
          <h2><em>{{ i + 1 }}</em>{{ item.text }}</h2>
          <el-radio-group v-model="answers[item.id]" class="opts">
            <label
              v-for="opt in item.options"
              :key="opt.option"
              class="opt"
              :class="{ 'is-sel': answers[item.id] === opt.option }"
            >
              <el-radio :value="opt.option">
                {{ opt.label }}
                <i>（{{ opt.score }} 分）</i>
              </el-radio>
            </label>
          </el-radio-group>
        </section>
      </div>

      <div class="sticky card">
        <div class="sticky__info">
          <strong>{{ answeredCount }}/{{ items.length }}</strong>
          <span>已完成凭直觉作答即可，不必反复修改</span>
        </div>
        <div class="sticky__actions">
          <el-button @click="findFirstUnanswered">未答题</el-button>
          <el-button type="primary" round :loading="submitting" @click="submit">
            提交并查看结果
          </el-button>
        </div>
      </div>
    </template>

    <!-- 结果态 -->
    <template v-else-if="result">
      <section class="result card">
        <div class="result__gauge">
          <el-progress
            type="dashboard"
            :width="168"
            :stroke-width="12"
            :percentage="scorePercent"
            :color="levelColor[result.level] || '#5b8c7b'"
          >
            <template #default>
              <strong class="result__score">{{ result.score }}</strong>
              <span class="result__max">/ {{ result.maxScore }}</span>
            </template>
          </el-progress>
        </div>
        <div class="result__main">
          <p class="result__label">你的结果属于</p>
          <h1 :style="{ color: levelColor[result.level] }">{{ result.levelName }}</h1>
          <div class="result__bands">
            <span
              v-for="(b, i) in scale.bands"
              :key="b.level"
              class="result__band"
              :class="{ 'is-on': i === bandIndex }"
              :style="i === bandIndex ? { background: levelColor[b.level] } : {}"
              :title="`${b.min}-${b.max} 分：${b.name}`"
            >
              {{ b.name }}
            </span>
          </div>
          <div class="md-body result__advice" v-html="adviceHtml"></div>
        </div>
      </section>

      <el-alert v-if="result.riskFlag" class="result__risk" type="error" :closable="false" show-icon>
        <template #title>{{ result.levelName }}</template>
        <div v-html="renderMarkdown(result.riskMessage || '')"></div>
        <div class="result__risk-actions">
          <el-button type="danger" size="small" @click="openCrisis">
            查看 24 小时求助热线
          </el-button>
          <el-button size="small" @click="askAi">和 AI 聊聊这份结果</el-button>
        </div>
      </el-alert>

      <div class="result__tools">
        <el-button round @click="reset">
          <el-icon><RefreshRight /></el-icon>再测一次
        </el-button>
        <el-button round type="primary" @click="askAi">
          <el-icon><ChatDotRound /></el-icon>让 AI 帮我解读
        </el-button>
        <el-button round text @click="router.push('/assessment')">
          <el-icon><Files /></el-icon>换个量表
        </el-button>
      </div>

      <p class="disclaim">
        量表结果为自评筛查参考，不能替代精神科医师或心理咨询师的临床诊断。若结果与你的真实感受不符，请优先相信你对自己了解。
      </p>
    </template>
  </div>
</template>

<style scoped lang="scss">
.page--narrow {
  max-width: 820px;
  margin: 0 auto;
}

.back {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  margin-bottom: 12px;
  padding: 4px 0;
  border: none;
  background: none;
  font-size: 13px;
  color: $text-secondary;
  cursor: pointer;

  &:hover {
    color: $color-primary-dark;
  }
}

.head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 18px;
  padding: 20px;

  &__main {
    min-width: 0;

    h1 {
      margin: 8px 0 6px;
      font-size: 20px;
      font-weight: 600;
      color: $text-primary;
    }
  }

  &__brief {
    margin: 0;
    font-size: 13px;
    line-height: 1.7;
    color: $text-secondary;
  }

  &__meta {
    display: flex;
    flex-wrap: wrap;
    gap: 14px;
    margin-top: 10px;
    font-size: 12px;
    color: $text-placeholder;

    span {
      display: inline-flex;
      align-items: center;
      gap: 4px;
    }
  }

  &__side {
    flex: none;
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 6px;
    font-size: 12px;
    color: $text-secondary;
  }
}

.instruct {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  padding: 11px 14px;
  margin: 14px 0 16px;
  border-radius: $radius-md;
  background: rgba($color-primary, 0.07);
  font-size: 13px;
  line-height: 1.7;
  color: $color-primary-dark;

  .el-icon {
    margin-top: 4px;
  }

  :deep(strong) {
    color: $color-primary-dark;
  }
}

.qs {
  display: flex;
  flex-direction: column;
  gap: 12px;
  scroll-behavior: smooth;
}

.q {
  padding: 16px 18px;
  border-left: 3px solid transparent;
  transition: border-color $duration-fast, background $duration-fast;

  &.is-done {
    border-left-color: $color-primary;
  }

  h2 {
    display: flex;
    gap: 9px;
    margin: 0 0 12px;
    font-size: 14.5px;
    font-weight: 500;
    line-height: 1.6;
    color: $text-primary;

    em {
      flex: none;
      display: grid;
      place-items: center;
      width: 22px;
      height: 22px;
      border-radius: $radius-full;
      background: $gray-100;
      font-style: normal;
      font-size: 12px;
      color: $text-secondary;
    }
  }
}

.opts {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(150px, 1fr));
  gap: 8px;
  width: 100%;
}

.opt {
  margin: 0 !important;
  padding: 9px 12px;
  border: 1px solid $gray-200;
  border-radius: $radius-md;
  background: $white;
  cursor: pointer;
  transition: all $duration-fast;

  &:hover {
    border-color: rgba($color-primary, 0.45);
  }

  &.is-sel {
    border-color: $color-primary;
    background: rgba($color-primary, 0.07);
  }

  :deep(.el-radio) {
    height: auto;
    margin-right: 0;
  }

  :deep(.el-radio__label) {
    padding-left: 8px;
    font-size: 13px;
    line-height: 1.4;
    color: $text-regular;
  }

  :deep(.el-radio__input.is-checked .el-radio__inner) {
    background: $color-primary;
    border-color: $color-primary;
  }

  i {
    font-style: normal;
    font-size: 11px;
    color: $text-placeholder;
  }
}

.sticky {
  position: sticky;
  bottom: 14px;
  z-index: 5;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  margin-top: 18px;
  padding: 12px 16px;
  box-shadow: $shadow-md;
  backdrop-filter: blur(8px);

  &__info {
    display: flex;
    flex-direction: column;
    font-size: 12px;
    color: $text-secondary;

    strong {
      font-size: 15px;
      color: $text-primary;
    }
  }

  &__actions {
    display: flex;
    gap: 8px;
    flex: none;
  }
}

.result {
  display: flex;
  align-items: center;
  gap: 26px;
  flex-wrap: wrap;
  padding: 26px;

  &__gauge {
    flex: none;
    position: relative;
  }

  &__score {
    display: block;
    font-size: 34px;
    font-weight: 600;
    color: $text-primary;
    line-height: 1.1;
  }

  &__max {
    font-size: 12px;
    color: $text-placeholder;
  }

  &__main {
    flex: 1;
    min-width: 260px;
  }

  &__label {
    margin: 0;
    font-size: 12px;
    color: $text-placeholder;
  }

  &__main h1 {
    margin: 4px 0 10px;
    font-size: 23px;
    font-weight: 600;
  }

  &__bands {
    display: flex;
    flex-wrap: wrap;
    gap: 4px;
    margin-bottom: 12px;
  }

  &__band {
    padding: 3px 9px;
    border-radius: $radius-full;
    background: $gray-100;
    font-size: 11.5px;
    color: $text-placeholder;

    &.is-on {
      color: $white;
      font-weight: 600;
    }
  }

  &__advice {
    font-size: 13.5px;
    color: $text-regular;
  }

  &__risk {
    margin-top: 16px;
    border-radius: $radius-md;
  }

  &__risk-actions {
    display: flex;
    gap: 8px;
    margin-top: 10px;
  }

  &__tools {
    display: flex;
    gap: 8px;
    flex-wrap: wrap;
    margin-top: 18px;
  }
}

.disclaim {
  margin: 14px 0 30px;
  font-size: 12px;
  line-height: 1.8;
  color: $text-placeholder;
}

@include respond-down($bp-sm) {
  .head {
    flex-direction: column;
    align-items: flex-start;

    &__side {
      flex-direction: row;
      gap: 12px;
    }
  }

  .sticky {
    bottom: 8px;
    padding: 10px 12px;

    &__info span {
      display: none;
    }
  }
}
</style>
