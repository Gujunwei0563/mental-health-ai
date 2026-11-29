<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'

import ChatInput from '@/components/chat/ChatInput.vue'
import InsightPanel from '@/components/chat/InsightPanel.vue'
import MessageList from '@/components/chat/MessageList.vue'
import SessionList from '@/components/chat/SessionList.vue'
import { isGuest } from '@/api/request'
import { APP_NAME } from '@/config'
import { useChatStore } from '@/stores/chat'

const chat = useChatStore()
const route = useRoute()
const listRef = ref(null)
const showInsight = ref(true)

const topics = computed(() => chat.topics)
const hot = computed(() => chat.hotQuestions.slice(0, 6))
const welcome = computed(() => route.query.q || '')

const title = computed(() => chat.activeSession?.title || '新的对话')

onMounted(async () => {
  // 游客没有会话数据，只加载公开的热门问题与话题 + 查询当日剩余体验次数
  if (isGuest()) {
    await chat.initGuestQuota()
  } else {
    await chat.loadSessions()
  }
  await chat.loadSidebarData()
  if (!isGuest() && chat.activeId) await chat.openSession(chat.activeId)
  if (welcome.value) chat.send(welcome.value)
})

function ask(question) {
  chat.send(question)
  listRef.value?.scrollToBottom?.()
}

function openCrisis() {
  window.dispatchEvent(new CustomEvent('app:crisis'))
}
</script>

<template>
  <div class="chat">
    <aside class="chat__sessions">
      <SessionList />
    </aside>

    <main class="chat__main">
      <header class="chat__head">
        <div class="chat__head-main">
          <h2 class="chat__head-title">{{ title }}</h2>
          <p class="chat__head-sub">
            <el-tag size="small" effect="plain" round>
              {{ chat.mode === 'supportive' ? '倾听陪伴' : chat.mode === 'guide' ? '梳理问题' : 'CBT 练习' }}
            </el-tag>
            <span>{{ chat.messages.length }} 条消息</span>
            <span v-if="chat.streaming" class="chat__live">
              <i></i>正在输出…
            </span>
            <span v-if="isGuest()" class="chat__guest-quota">
              今日免费体验剩余 <b>{{ chat.guestRemaining ?? '…' }}</b> 次
              <el-button link type="primary" size="small" @click="$router.push('/login')">登录解锁无限对话</el-button>
            </span>
          </p>
        </div>
        <div class="chat__head-actions">
          <el-button v-if="!isGuest()" size="small" text @click="chat.newSession()">
            <el-icon><CirclePlus /></el-icon>新建
          </el-button>
          <el-button size="small" text @click="showInsight = !showInsight">
            <el-icon><component :is="showInsight ? 'Hide' : 'View'" /></el-icon>
            {{ showInsight ? '收起洞察' : '对话洞察' }}
          </el-button>
        </div>
      </header>

      <el-alert
        v-if="chat.riskAlert"
        class="chat__banner"
        type="error"
        :closable="true"
        show-icon
      >
        <template #title>
          这段对话里出现了需要被认真对待的信号。你不需要独自承受，
          <el-button link type="danger" @click="openCrisis">点这里查看可用的专业支持</el-button>
        </template>
      </el-alert>

      <!-- 空态：欢迎 + 快捷话题 -->
      <div v-if="chat.isEmpty" class="welcome">
        <div class="welcome__hero">
          <span class="welcome__logo"><el-icon><Sunny /></el-icon></span>
          <h1>你好，我是{{ APP_NAME }}</h1>
          <p>
            一个专门陪伴大学生心理健康的 AI 助手。<br />
            可以聊情绪、压力、睡眠、人际与学业困扰 —— 说多说少都可以，我会认真听。
          </p>
        </div>

        <div class="topics">
          <button v-for="t in topics" :key="t.key" class="topic" @click="ask(t.question)">
            <span class="topic__icon"><el-icon><component :is="t.icon" /></el-icon></span>
            <span class="topic__main">
              <strong>{{ t.title }}</strong>
              <em>{{ t.desc }}</em>
            </span>
            <el-icon class="topic__arrow"><ArrowRight /></el-icon>
          </button>
        </div>

        <div v-if="hot.length" class="hots">
          <p class="hots__label">
            <el-icon><TrendCharts /></el-icon>最近同学们常在问
          </p>
          <div class="hots__list">
            <button v-for="q in hot" :key="q" class="hots__item" @click="ask(q)">{{ q }}</button>
          </div>
        </div>
      </div>

      <MessageList v-else ref="listRef" />

      <ChatInput />
    </main>

    <aside v-show="showInsight" class="chat__insight">
      <InsightPanel />
    </aside>
  </div>
</template>

<style scoped lang="scss">
.chat {
  display: flex;
  height: 100%;
  min-height: 0;

  &__sessions {
    flex: none;
    width: 262px;
    border-right: 1px solid $gray-200;
    background: $bg-card;
    overflow: hidden;
  }

  &__main {
    flex: 1;
    min-width: 0;
    display: flex;
    flex-direction: column;
    background: $bg-page;
  }

  &__insight {
    flex: none;
    width: 296px;
    overflow: hidden;
  }

  &__head {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 12px;
    flex: none;
    padding: 10px 20px;
    border-bottom: 1px solid $gray-200;
    background: rgba($bg-card, 0.9);
    backdrop-filter: blur(8px);

    &-main {
      min-width: 0;
    }

    &-title {
      margin: 0;
      font-size: 15.5px;
      font-weight: 600;
      color: $text-primary;
      @include ellipsis;
    }

    &-sub {
      display: flex;
      align-items: center;
      gap: 10px;
      margin: 3px 0 0;
      font-size: 12px;
      color: $text-placeholder;
    }

    &-actions {
      display: flex;
      flex: none;
      gap: 2px;
    }
  }

  &__guest-quota {
    display: inline-flex;
    align-items: center;
    gap: 4px;
    padding: 2px 8px;
    border-radius: $radius-full;
    background: rgba($color-primary, 0.08);
    color: $text-secondary;

    b {
      color: $color-primary;
      font-weight: 600;
    }
  }

  &__live {
    display: inline-flex;
    align-items: center;
    gap: 5px;
    color: $color-primary;

    i {
      width: 6px;
      height: 6px;
      border-radius: $radius-full;
      background: $color-primary;
      animation: pulse 1s infinite;
    }
  }

  &__banner {
    flex: none;
    margin: 10px 20px 0;
    border-radius: $radius-md;
  }
}

.welcome {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 26px 24px 10px;
  @include scrollbar();

  &__hero {
    max-width: 640px;
    margin: 0 auto 26px;
    text-align: center;

    h1 {
      margin: 14px 0 8px;
      font-size: 24px;
      font-weight: 600;
      color: $text-primary;
    }

    p {
      margin: 0;
      font-size: 14px;
      line-height: 1.85;
      color: $text-secondary;
    }
  }

  &__logo {
    display: inline-grid;
    place-items: center;
    width: 62px;
    height: 62px;
    border-radius: 20px;
    background: linear-gradient(140deg, $color-primary 0%, lighten($color-primary, 16%) 100%);
    color: $white;
    font-size: 28px;
    box-shadow: $shadow-md;
  }
}

.topics {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(250px, 1fr));
  gap: 10px;
  max-width: 760px;
  margin: 0 auto;

  & + .hots {
    margin-top: 24px;
  }
}

.topic {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 13px 14px;
  border: 1px solid $gray-200;
  border-radius: $radius-lg;
  background: $bg-card;
  text-align: left;
  cursor: pointer;
  transition: all $duration-fast;

  &:hover {
    border-color: rgba($color-primary, 0.45);
    box-shadow: $shadow-sm;
    transform: translateY(-2px);

    .topic__arrow {
      opacity: 1;
      transform: translateX(0);
    }
  }

  &__icon {
    flex: none;
    display: grid;
    place-items: center;
    width: 34px;
    height: 34px;
    border-radius: $radius-md;
    background: rgba($color-primary, 0.1);
    color: $color-primary-dark;
    font-size: 17px;
  }

  &__main {
    flex: 1;
    min-width: 0;
    display: flex;
    flex-direction: column;
    gap: 2px;

    strong {
      font-size: 13.5px;
      font-weight: 600;
      color: $text-primary;
    }

    em {
      font-style: normal;
      font-size: 11.5px;
      line-height: 1.5;
      color: $text-secondary;
      @include ellipsis(2);
    }
  }

  &__arrow {
    flex: none;
    opacity: 0;
    color: $color-primary;
    transform: translateX(-4px);
    transition: all $duration-fast;
  }
}

.hots {
  max-width: 760px;
  margin: 0 auto;

  &__label {
    display: flex;
    align-items: center;
    gap: 5px;
    margin: 0 0 10px;
    font-size: 12.5px;
    color: $text-placeholder;
  }

  &__list {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
  }

  &__item {
    padding: 7px 13px;
    border: 1px solid $gray-200;
    border-radius: $radius-full;
    background: $bg-card;
    font-size: 12.5px;
    color: $text-regular;
    cursor: pointer;
    transition: all $duration-fast;

    &:hover {
      border-color: rgba($color-lavender, 0.6);
      background: rgba($color-lavender, 0.08);
      color: darken($color-lavender, 14%);
    }
  }
}

@include respond-down($bp-lg) {
  .chat__insight {
    display: none;
  }
}

@include respond-down($bp-sm) {
  .chat__sessions {
    display: none;
  }

  .chat__head {
    padding: 8px 12px;
  }

  .welcome {
    padding: 16px 12px 6px;

    &__hero h1 {
      font-size: 20px;
    }
  }

  .topics {
    grid-template-columns: 1fr;
  }
}

@keyframes pulse {
  0%,
  100% {
    opacity: 1;
  }
  50% {
    opacity: 0.25;
  }
}
</style>
