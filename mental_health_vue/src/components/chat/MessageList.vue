<script setup>
import { computed, nextTick, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'

import { useChatStore } from '@/stores/chat'
import { renderMarkdown, renderStreaming, toPlainText } from '@/utils/markdown'
import { formatTime } from '@/utils/format'

const props = defineProps({ compact: { type: Boolean, default: false } })

const chat = useChatStore()
const router = useRouter()
const scroller = ref(null)
const autoFollow = ref(true)

/** 消息内容渲染：流式中带光标，结束后走完整渲染 */
function htmlOf(msg) {
  const text = msg.content || ''
  if (msg.role !== 'assistant') return ''
  return msg.pending ? renderStreaming(text) : renderMarkdown(text)
}

const grouped = computed(() =>
  chat.messages.map((msg) => ({
    ...msg,
    html: msg.role === 'assistant' ? htmlOf(msg) : '',
  })),
)

async function scrollToBottom(smooth = true) {
  await nextTick()
  const el = scroller.value?.wrapRef || scroller.value
  if (!el) return
  el.scrollTo({ top: el.scrollHeight, behavior: smooth ? 'smooth' : 'auto' })
}

function onScroll() {
  const el = scroller.value?.wrapRef
  if (!el) return
  autoFollow.value = el.scrollHeight - el.scrollTop - el.clientHeight < 80
}

watch(
  () => chat.messages.map((m) => m.content.length).join(','),
  () => {
    if (autoFollow.value) scrollToBottom()
  },
)

watch(
  () => chat.activeId,
  () => {
    autoFollow.value = true
    scrollToBottom(false)
  },
)

async function copy(msg) {
  const text = toPlainText(msg.content)
  try {
    await navigator.clipboard.writeText(text)
    ElMessage.success('已复制到剪贴板')
  } catch {
    ElMessage.warning('浏览器不允许写入剪贴板，请手动选择文本')
  }
}

function openCrisis() {
  window.dispatchEvent(new CustomEvent('app:crisis'))
}

function goArticle(id) {
  router.push(`/knowledge/${id}`)
}

defineExpose({ scrollToBottom })
</script>

<template>
  <el-scrollbar ref="scroller" class="msgs" :class="{ 'is-compact': props.compact }" @scroll="onScroll">
    <div class="msgs__inner">
      <div v-for="msg in grouped" :key="msg.id" class="msg" :class="`msg--${msg.role}`">
        <div class="msg__avatar">
          <el-icon v-if="msg.role === 'assistant'"><Sunny /></el-icon>
          <el-icon v-else><User /></el-icon>
        </div>

        <div class="msg__body">
          <div class="msg__head">
            <span class="msg__name">{{ msg.role === 'assistant' ? '心晴' : '我' }}</span>
            <span v-if="msg.createdAt" class="msg__time">{{ formatTime(msg.createdAt) }}</span>
            <el-tag v-if="msg.emotion" size="small" class="msg__tag" type="info" effect="plain">
              {{ msg.emotion }}
            </el-tag>
            <el-tag v-if="msg.mode" size="small" class="msg__tag" effect="plain">
              {{ msg.mode === 'supportive' ? '倾听陪伴' : msg.mode === 'guide' ? '梳理问题' : 'CBT 练习' }}
            </el-tag>
          </div>

          <!-- 用户消息：纯文本保留换行 -->
          <p v-if="msg.role === 'user'" class="msg__text">{{ msg.content }}</p>

          <!-- AI 消息：Markdown -->
          <template v-else>
            <div v-if="!msg.content && msg.pending" class="msg__thinking">
              <span></span><span></span><span></span>
              <em>正在整理思路…</em>
            </div>
            <div v-else class="md-body" v-html="msg.html"></div>

            <!-- 危机提示条 -->
            <div v-if="msg.riskLevel === 'high'" class="msg__risk">
              <el-icon><Warning /></el-icon>
              <span>你的感受值得被认真对待。如果此刻很难受，可以立即联系专业支持。</span>
              <el-button size="small" type="danger" plain @click="openCrisis">查看求助热线</el-button>
            </div>

            <!-- 参考文章 -->
            <div v-if="msg.references?.length && !msg.pending" class="msg__refs">
              <span class="msg__refs-label">相关阅读</span>
              <button
                v-for="ref in msg.references"
                :key="ref.id"
                class="msg__ref"
                @click="goArticle(ref.id)"
              >
                <el-icon><Document /></el-icon>{{ ref.title }}
              </button>
            </div>

            <!-- 追问建议 -->
            <div v-if="msg.suggestions?.length && !msg.pending" class="msg__sugs">
              <button
                v-for="s in msg.suggestions"
                :key="s"
                class="msg__sug"
                @click="chat.send(s)"
              >
                {{ s }}
              </button>
            </div>

            <!-- 工具条：复制对任何消息可用；需要后端的点赞/删除/重新生成仅对已持久化消息显示，
                 避免把 tmp-xxx 临时 id 传给后端导致 400/500（游客及失败消息均为临时 id） -->
            <div v-if="!msg.pending" class="msg__tools">
              <el-button text size="small" title="复制" @click="copy(msg)">
                <el-icon><DocumentCopy /></el-icon>
              </el-button>
              <template v-if="!String(msg.id).startsWith('tmp-')">
                <el-button text size="small" title="重新生成" @click="chat.regenerate(msg.id)">
                  <el-icon><RefreshRight /></el-icon>
                </el-button>
                <el-button
                  text
                  size="small"
                  :type="msg.feedback === 'up' ? 'primary' : ''"
                  title="有帮助"
                  @click="chat.feedback(msg.id, 'up')"
                >
                  <el-icon><Select /></el-icon>
                </el-button>
                <el-button
                  text
                  size="small"
                  :type="msg.feedback === 'down' ? 'danger' : ''"
                  title="没有帮助"
                  @click="chat.feedback(msg.id, 'down')"
                >
                  <el-icon><Close /></el-icon>
                </el-button>
                <el-button text size="small" title="删除这条" @click="chat.removeMessage(msg.id)">
                  <el-icon><Delete /></el-icon>
                </el-button>
              </template>
              <span v-if="msg.tokens" class="msg__tokens">{{ msg.tokens }} tokens</span>
            </div>
          </template>
        </div>
      </div>

      <div v-if="chat.error" class="msgs__error">
        <el-icon><CircleClose /></el-icon>{{ chat.error }}
        <el-button size="small" text @click="chat.regenerate()">再试一次</el-button>
      </div>

      <div class="msgs__pad"></div>
    </div>
  </el-scrollbar>
</template>

<style scoped lang="scss">
.msgs {
  flex: 1;
  min-height: 0;
  background: $bg-page;

  &__inner {
    max-width: 860px;
    margin: 0 auto;
    padding: 20px 24px 8px;
  }

  &__pad {
    height: 12px;
  }

  &__error {
    display: flex;
    align-items: center;
    gap: 8px;
    padding: 8px 12px;
    margin-bottom: 12px;
    border-radius: $radius-md;
    background: rgba($color-danger, 0.08);
    color: darken($color-danger, 8%);
    font-size: 13px;
  }
}

.msg {
  display: flex;
  gap: 12px;
  margin-bottom: 22px;

  &__avatar {
    flex: none;
    width: 34px;
    height: 34px;
    border-radius: $radius-full;
    display: grid;
    place-items: center;
    font-size: 16px;
    color: $white;
    background: linear-gradient(140deg, $color-primary 0%, lighten($color-primary, 12%) 100%);
    box-shadow: $shadow-xs;
  }

  &--user {
    flex-direction: row-reverse;

    .msg__avatar {
      background: linear-gradient(140deg, $color-lavender 0%, lighten($color-lavender, 14%) 100%);
    }

    .msg__body {
      align-items: flex-end;
    }

    .msg__text {
      background: rgba($color-lavender, 0.12);
      color: $text-primary;
      border-radius: $radius-lg $radius-lg 4px $radius-lg;
    }
  }

  &__body {
    flex: 1;
    min-width: 0;
    display: flex;
    flex-direction: column;
    gap: 6px;
  }

  &__head {
    display: flex;
    align-items: center;
    gap: 8px;
    font-size: 12px;
    color: $text-placeholder;
  }

  &__name {
    font-weight: 600;
    color: $text-secondary;
  }

  &__tag {
    height: 20px;
    padding: 0 6px;
    font-size: 11px;
  }

  &__text {
    max-width: 100%;
    padding: 11px 15px;
    background: $white;
    border-radius: $radius-lg $radius-lg 4px $radius-lg;
    box-shadow: $shadow-xs;
    font-size: 14.5px;
    line-height: 1.75;
    white-space: pre-wrap;
    word-break: break-word;
  }

  &--assistant .md-body {
    width: 100%;
    padding: 4px 2px 0;
  }

  &__thinking {
    display: flex;
    align-items: center;
    gap: 5px;
    padding: 12px 14px;
    border-radius: $radius-lg;
    background: $white;
    box-shadow: $shadow-xs;

    span {
      width: 6px;
      height: 6px;
      border-radius: $radius-full;
      background: $color-primary;
      animation: bounce 1.2s infinite ease-in-out;

      &:nth-child(2) {
        animation-delay: 0.16s;
      }
      &:nth-child(3) {
        animation-delay: 0.32s;
      }
    }

    em {
      margin-left: 6px;
      font-style: normal;
      font-size: 12.5px;
      color: $text-placeholder;
    }
  }

  &__risk {
    display: flex;
    align-items: center;
    gap: 8px;
    flex-wrap: wrap;
    padding: 10px 12px;
    border: 1px solid rgba($color-danger, 0.3);
    border-radius: $radius-md;
    background: rgba($color-danger, 0.07);
    font-size: 13px;
    color: darken($color-danger, 10%);
  }

  &__refs {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
    align-items: center;
    margin-top: 2px;
  }

  &__refs-label {
    font-size: 12px;
    color: $text-placeholder;
  }

  &__ref {
    display: inline-flex;
    align-items: center;
    gap: 5px;
    max-width: 320px;
    padding: 5px 10px;
    border: 1px solid $gray-200;
    border-radius: $radius-full;
    background: $white;
    font-size: 12.5px;
    color: $text-regular;
    cursor: pointer;
    transition: all $duration-fast;
    @include ellipsis;

    &:hover {
      border-color: rgba($color-primary, 0.5);
      color: $color-primary-dark;
      background: rgba($color-primary, 0.06);
    }
  }

  &__sugs {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
    margin-top: 4px;
  }

  &__sug {
    padding: 6px 12px;
    border: 1px dashed rgba($color-primary, 0.4);
    border-radius: $radius-full;
    background: rgba($color-primary, 0.05);
    font-size: 12.5px;
    color: $color-primary-dark;
    cursor: pointer;
    transition: all $duration-fast;

    &:hover {
      background: rgba($color-primary, 0.12);
      border-style: solid;
    }
  }

  &__tools {
    display: flex;
    align-items: center;
    gap: 2px;
    margin-top: 2px;
    opacity: 0;
    transition: opacity $duration-fast;

    :deep(.el-button) {
      height: 26px;
      padding: 0 6px;
      color: $text-secondary;
    }
  }

  &:hover .msg__tools {
    opacity: 1;
  }

  &__tokens {
    margin-left: 4px;
    font-size: 11px;
    color: $text-placeholder;
  }
}

.is-compact .msgs__inner {
  padding: 14px 14px 4px;
}

@keyframes bounce {
  0%,
  80%,
  100% {
    transform: translateY(0);
    opacity: 0.5;
  }
  40% {
    transform: translateY(-5px);
    opacity: 1;
  }
}

@include respond-down($bp-sm) {
  .msgs__inner {
    padding: 14px 12px 4px;
  }

  .msg__tools {
    opacity: 1;
  }
}
</style>
