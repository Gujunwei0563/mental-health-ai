<script setup>
import { computed } from 'vue'
import { useRouter } from 'vue-router'

const router = useRouter()

// 用一点温柔的文案代替冷冰冰的 404：走丢的时候，先回到有人在的地方
const lines = [
  '这个页面可能搬走了。',
  '有时候，找不到路也是一种正常的感受。',
  '先深呼吸一次，再决定去哪儿。',
]

const line = computed(() => lines[new Date().getDate() % lines.length])

function goHome() {
  router.replace('/chat')
}

function back() {
  if (window.history.length > 1) router.back()
  else goHome()
}

function openCrisis() {
  window.dispatchEvent(new CustomEvent('app:crisis'))
}
</script>

<template>
  <div class="nf">
    <div class="nf__card">
      <div class="nf__code">
        <span>4</span>
        <span class="nf__hole"></span>
        <span>4</span>
      </div>
      <h1 class="nf__title">页面走丢了</h1>
      <p class="nf__text">{{ line }}</p>
      <div class="nf__ops">
        <el-button type="primary" round @click="goHome">回到 AI 对话</el-button>
        <el-button round @click="back">返回上一页</el-button>
      </div>
      <p class="nf__tip">
        如果你此刻很难受，
        <el-link type="danger" underline="never" @click="openCrisis">
          这里有助手热线
        </el-link>
      </p>
    </div>
  </div>
</template>

<style scoped lang="scss">
.nf {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 100vh;
  padding: 32px;
  background: radial-gradient(120% 120% at 50% 0%, #eef4f1 0%, $bg-page 60%);

  &__card {
    text-align: center;
    max-width: 420px;
  }

  &__code {
    display: flex;
    align-items: center;
    justify-content: center;
    gap: 14px;
    font-size: 76px;
    font-weight: 800;
    letter-spacing: 2px;
    color: transparent;
    background: linear-gradient(120deg, $color-primary, $color-lavender);
    background-clip: text;

    span {
      -webkit-background-clip: text;
      background-clip: text;
    }
  }

  &__hole {
    width: 62px;
    height: 62px;
    border-radius: 50%;
    background: repeating-linear-gradient(
      45deg,
      rgba(91, 140, 123, 0.16) 0 6px,
      rgba(91, 140, 123, 0.05) 6px 12px
    );
    box-shadow: inset 0 0 0 2px rgba(91, 140, 123, 0.22);
    animation: float 4s $ease-out infinite;
  }

  &__title {
    margin: 22px 0 10px;
    font-size: 22px;
    font-weight: 650;
    color: $text-primary;
  }

  &__text {
    margin: 0 0 26px;
    font-size: 14px;
    line-height: 1.85;
    color: $text-secondary;
  }

  &__ops {
    display: flex;
    justify-content: center;
    gap: 12px;
    flex-wrap: wrap;
  }

  &__tip {
    margin-top: 26px;
    font-size: 12.5px;
    color: $text-placeholder;
  }
}

@keyframes float {
  0%,
  100% {
    transform: translateY(0);
  }
  50% {
    transform: translateY(-8px);
  }
}
</style>
