<script setup>
import { computed, nextTick, ref } from 'vue'

import { CHAT_MODES, useChatStore } from '@/stores/chat'

const chat = useChatStore()
const text = ref('')
const area = ref(null)
const MAX = 2000

const canSend = computed(() => !!text.value.trim() && !chat.streaming)

function resize() {
  const el = area.value?.resizeTextarea || area.value
  if (!el || !el.style) return
  el.style.height = 'auto'
  el.style.height = `${Math.min(el.scrollHeight, 180)}px`
}

async function fill(value) {
  text.value = value
  await nextTick()
  resize()
  area.value?.focus?.()
}

function submit() {
  if (!canSend.value) return
  const value = text.value.trim()
  text.value = ''
  nextTick(resize)
  chat.send(value)
}

function onKeydown(e) {
  // Enter 发送，Shift + Enter 换行；中文输入法组合期间不触发
  if (e.key === 'Enter' && !e.shiftKey && !e.isComposing) {
    e.preventDefault()
    submit()
  }
}

function openCrisis() {
  window.dispatchEvent(new CustomEvent('app:crisis'))
}
</script>

<template>
  <div class="composer">
    <div class="composer__bar">
      <div class="modes">
        <button
          v-for="m in CHAT_MODES"
          :key="m.key"
          class="modes__item"
          :class="{ 'is-on': chat.mode === m.key }"
          :title="m.desc"
          @click="chat.setMode(m.key)"
        >
          <el-icon><component :is="m.icon" /></el-icon>{{ m.label }}
        </button>
      </div>
      <div class="composer__extra">
        <el-tooltip content="开启后回复更详尽、包含更多练习步骤" placement="top">
          <span class="switch">
            <span class="switch__label">深度思考</span>
            <el-switch v-model="chat.deepThink" size="small" />
          </span>
        </el-tooltip>
        <el-button size="small" text type="danger" @click="openCrisis">
          <el-icon><FirstAidKit /></el-icon>我需要紧急帮助
        </el-button>
      </div>
    </div>

    <div class="composer__box" :class="{ 'is-focus': chat.streaming }">
      <el-input
        ref="area"
        v-model="text"
        type="textarea"
        :autosize="{ minRows: 2, maxRows: 6 }"
        :maxlength="MAX"
        resize="none"
        placeholder="说说你现在的感受，我在这里听。按 Enter 发送，Shift + Enter 换行"
        @keydown="onKeydown"
      />
      <div class="composer__foot">
        <span class="composer__hint">
          <el-icon><InfoFilled /></el-icon>AI 回复不能替代专业心理咨询或医学诊断
        </span>
        <span class="composer__count" :class="{ 'is-over': text.length > MAX * 0.9 }">
          {{ text.length }}/{{ MAX }}
        </span>
        <el-button v-if="chat.streaming" class="stop-btn" round @click="chat.stop()">
          <el-icon><VideoPause /></el-icon>停止生成
        </el-button>
        <el-button
          v-else
          type="primary"
          round
          :disabled="!canSend"
          @click="submit"
        >
          <el-icon><Promotion /></el-icon>发送
        </el-button>
      </div>
    </div>
  </div>
</template>

<style scoped lang="scss">
.composer {
  border-top: 1px solid $gray-200;
  background: $bg-card;
  padding: 8px 16px 12px;

  &__bar {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 12px;
    flex-wrap: wrap;
    padding: 2px 0 8px;
  }

  &__extra {
    display: flex;
    align-items: center;
    gap: 10px;
  }

  &__box {
    position: relative;
    border: 1px solid $gray-300;
    border-radius: $radius-lg;
    background: $white;
    transition: border-color $duration-fast, box-shadow $duration-fast;

    &:focus-within {
      border-color: $color-primary;
      box-shadow: 0 0 0 3px rgba($color-primary, 0.12);
    }

    &.is-focus {
      border-color: rgba($color-lavender, 0.6);
    }

    :deep(.el-textarea__inner) {
      box-shadow: none;
      padding: 12px 14px 4px;
      font-size: 14.5px;
      line-height: 1.7;
      background: transparent;
    }
  }

  &__foot {
    display: flex;
    align-items: center;
    gap: 10px;
    padding: 4px 10px 8px;
  }

  &__hint {
    display: inline-flex;
    align-items: center;
    gap: 4px;
    font-size: 11.5px;
    color: $text-placeholder;
  }

  &__count {
    margin-left: auto;
    font-size: 11.5px;
    color: $text-placeholder;

    &.is-over {
      color: $color-danger;
    }
  }
}

.modes {
  display: flex;
  gap: 4px;
  padding: 3px;
  border-radius: $radius-full;
  background: $gray-100;

  &__item {
    display: inline-flex;
    align-items: center;
    gap: 4px;
    padding: 5px 12px;
    border: none;
    border-radius: $radius-full;
    background: transparent;
    font-size: 12.5px;
    color: $text-secondary;
    cursor: pointer;
    transition: all $duration-fast;

    &:hover {
      color: $color-primary-dark;
    }

    &.is-on {
      background: $white;
      color: $color-primary-dark;
      font-weight: 600;
      box-shadow: $shadow-xs;
    }
  }
}

.switch {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12.5px;
  color: $text-secondary;

  &__label {
    white-space: nowrap;
  }
}

.stop-btn {
  background: rgba($color-danger, 0.08);
  border-color: rgba($color-danger, 0.35);
  color: darken($color-danger, 6%);

  &:hover {
    background: rgba($color-danger, 0.14);
    border-color: $color-danger;
    color: darken($color-danger, 6%);
  }
}

@include respond-down($bp-sm) {
  .composer {
    padding: 6px 10px 10px;
  }

  .composer__hint {
    display: none;
  }

  .modes__item {
    padding: 5px 8px;
  }
}
</style>
