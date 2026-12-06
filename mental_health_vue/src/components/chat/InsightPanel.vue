<script setup>
import { computed } from 'vue'
import { useRouter } from 'vue-router'

import { useChatStore } from '@/stores/chat'

const chat = useChatStore()
const router = useRouter()

const insight = computed(() => chat.insight)

const stats = computed(() => {
  const users = chat.messages.filter((m) => m.role === 'user').length
  const assistants = chat.messages.filter((m) => m.role === 'assistant').length
  const tokens = chat.messages.reduce((sum, m) => sum + (m.tokens || 0), 0)
  return { users, assistants, turns: Math.min(users, assistants), tokens }
})

const toneOptions = ['平静', '焦虑', '低落', '疲惫', '愤怒', '迷茫']

const moodList = computed(() => {
  const map = {}
  chat.messages
    .filter((m) => m.role === 'assistant' && m.emotion)
    .forEach((m) => {
      map[m.emotion] = (map[m.emotion] || 0) + 1
    })
  return Object.entries(map)
    .map(([name, count]) => ({ name, count }))
    .sort((a, b) => b.count - a.count)
    .slice(0, 4)
})

const dominant = computed(() => moodList.value[0]?.name || insight.value?.emotion || '')

const riskText = computed(() => {
  const level = insight.value?.riskLevel
  if (level === 'high') return '需要即刻关注'
  if (level === 'medium') return '建议持续留意'
  return '当前状态平稳'
})

function ask(question) {
  chat.send(question)
}

function goArticle(id) {
  router.push(`/knowledge/${id}`)
}

function openCrisis() {
  window.dispatchEvent(new CustomEvent('app:crisis'))
}
</script>

<template>
  <aside class="insight">
    <h3 class="insight__title">
      <el-icon><DataAnalysis /></el-icon>本次对话洞察
    </h3>

    <!-- 情绪识别 -->
    <section class="block">
      <p class="block__label">识别到的情绪</p>
      <div class="emotion">
        <div class="emotion__main">
          <span class="emotion__name">{{ dominant || '暂未识别' }}</span>
          <span class="emotion__desc">
            {{ dominant ? '根据你本轮对话的内容识别，仅供参考' : '继续聊聊，我会更容易理解你的状态' }}
          </span>
        </div>
        <div class="emotion__dots">
          <span
            v-for="(item, i) in moodList.length ? moodList : [{ name: '—', count: 0 }]"
            :key="item.name + i"
            class="emotion__chip"
          >
            {{ item.name }}<em v-if="item.count">{{ item.count }}</em>
          </span>
        </div>
      </div>
    </section>

    <!-- 风险提示 -->
    <section class="block">
      <p class="block__label">安全评估</p>
      <div
        class="risk"
        :class="`risk--${insight?.riskLevel || 'low'}`"
      >
        <el-icon>
          <component :is="insight?.riskLevel === 'high' ? 'Warning' : insight?.riskLevel === 'medium' ? 'WarnTriangleFilled' : 'CircleCheck'" />
        </el-icon>
        <div>
          <strong>{{ riskText }}</strong>
          <span>扫描本次对话内容自动判断；一旦出现危机表述会持续提示，不替代专业评估</span>
        </div>
        <el-button v-if="insight?.riskLevel === 'high'" size="small" type="danger" plain @click="openCrisis">
          求助资源
        </el-button>
      </div>
    </section>

    <!-- 追问建议 -->
    <section v-if="insight?.suggestions?.length" class="block">
      <p class="block__label">接着聊聊</p>
      <button v-for="s in insight.suggestions" :key="s" class="sug" @click="ask(s)">
        <el-icon><Right /></el-icon>{{ s }}
      </button>
    </section>

    <!-- 推荐文章 -->
    <section v-if="insight?.references?.length" class="block">
      <p class="block__label">可能有帮助的科普</p>
      <button v-for="r in insight.references" :key="r.id" class="ref" @click="goArticle(r.id)">
        <el-icon><Reading /></el-icon>
        <span>{{ r.title }}</span>
      </button>
    </section>

    <!-- 会话统计 -->
    <section class="block">
      <p class="block__label">对话数据</p>
      <div class="stats">
        <div class="stats__item">
          <strong>{{ stats.turns }}</strong>
          <span>往返轮次</span>
        </div>
        <div class="stats__item">
          <strong>{{ chat.messages.length }}</strong>
          <span>消息条数</span>
        </div>
        <div class="stats__item">
          <strong>{{ stats.tokens || '—' }}</strong>
          <span>累计 tokens</span>
        </div>
      </div>
    </section>

    <section class="block">
      <p class="block__label">换个方式开始</p>
      <div class="tones">
        <el-tag
          v-for="t in toneOptions.slice(0, 6)"
          :key="t"
          class="tones__item"
          size="small"
          effect="plain"
          @click="ask(`我现在感觉${t}，你能帮我一起看看吗？`)
          "
        >
          我感觉{{ t }}
        </el-tag>
      </div>
    </section>

    <p class="insight__foot">
      情绪与安全提示依据对话内容自动识别，仅供自我觉察参考，不构成心理诊断。
    </p>
  </aside>
</template>

<style scoped lang="scss">
.insight {
  display: flex;
  flex-direction: column;
  gap: 4px;
  height: 100%;
  overflow-y: auto;
  padding: 16px 14px 24px;
  background: $bg-card;
  border-left: 1px solid $gray-200;
  @include scrollbar(5px);

  &__title {
    display: flex;
    align-items: center;
    gap: 6px;
    margin: 0 0 10px;
    font-size: 14px;
    font-weight: 600;
    color: $text-primary;
  }

  &__foot {
    margin-top: auto;
    padding: 12px 2px 0;
    font-size: 11.5px;
    line-height: 1.6;
    color: $text-placeholder;
  }
}

.block {
  padding: 12px 0;
  border-bottom: 1px dashed $gray-200;

  &__label {
    margin: 0 0 8px;
    font-size: 11.5px;
    letter-spacing: 0.5px;
    color: $text-placeholder;
  }
}

.emotion {
  &__main {
    display: flex;
    flex-direction: column;
    gap: 2px;
  }

  &__name {
    font-size: 20px;
    font-weight: 600;
    color: $color-primary-dark;
  }

  &__desc {
    font-size: 12px;
    line-height: 1.6;
    color: $text-secondary;
  }

  &__dots {
    display: flex;
    flex-wrap: wrap;
    gap: 6px;
    margin-top: 8px;
  }

  &__chip {
    display: inline-flex;
    align-items: center;
    gap: 4px;
    padding: 2px 8px;
    border-radius: $radius-full;
    background: rgba($color-lavender, 0.1);
    font-size: 11.5px;
    color: darken($color-lavender, 14%);

    em {
      font-style: normal;
      opacity: 0.7;
    }
  }
}

.risk {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 9px 10px;
  border-radius: $radius-md;
  font-size: 12.5px;
  background: rgba($color-primary, 0.07);
  color: $color-primary-dark;

  & > div {
    display: flex;
    flex-direction: column;
    min-width: 0;
  }

  strong {
    font-weight: 600;
  }

  span {
    font-size: 11px;
    color: $text-secondary;
    line-height: 1.5;
  }

  &--medium {
    background: rgba(#e0a45a, 0.12);
    color: darken(#e0a45a, 22%);
  }

  &--high {
    background: rgba($color-danger, 0.1);
    color: darken($color-danger, 10%);
  }
}

.sug,
.ref {
  display: flex;
  align-items: flex-start;
  gap: 6px;
  width: 100%;
  padding: 7px 9px;
  margin-bottom: 4px;
  border: 1px solid transparent;
  border-radius: $radius-md;
  background: $gray-100;
  font-size: 12.5px;
  line-height: 1.55;
  text-align: left;
  color: $text-regular;
  cursor: pointer;
  transition: all $duration-fast;

  .el-icon {
    margin-top: 2px;
    flex: none;
    color: $color-primary;
  }

  &:hover {
    background: rgba($color-primary, 0.07);
    border-color: rgba($color-primary, 0.3);
    color: $color-primary-dark;
  }
}

.stats {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 6px;

  &__item {
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 2px;
    padding: 8px 2px;
    border-radius: $radius-md;
    background: $bg-soft;

    strong {
      font-size: 16px;
      color: $text-primary;
    }

    span {
      font-size: 11px;
      color: $text-secondary;
    }
  }
}

.tones {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;

  &__item {
    cursor: pointer;

    &:hover {
      color: $color-primary-dark;
      border-color: $color-primary;
    }
  }
}
</style>
