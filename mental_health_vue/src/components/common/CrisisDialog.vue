<script setup>
import { onBeforeUnmount, onMounted, ref } from 'vue'

import { CRISIS_HOTLINES } from '@/config'

const visible = ref(false)
const activeTab = ref('hotline')

const onOpen = () => {
  visible.value = true
}

onMounted(() => window.addEventListener('app:crisis', onOpen))
onBeforeUnmount(() => window.removeEventListener('app:crisis', onOpen))

const steps = [
  { title: '让自己处在安全的环境', desc: '远离高处、药物、利器；如果已经受到伤害，请立刻拨打 120。' },
  { title: '联系一个真实的人', desc: '家人、室友、辅导员、导师，任何能立刻到你身边的人。' },
  { title: '拨打热线或就近就医', desc: '心理援助热线 24 小时接听；紧急情况直接前往医院急诊。' },
  { title: '之后可以做的事', desc: '预约学校心理咨询中心或医院的心理科门诊，把这段经历说出来。' },
]

const myths = [
  { q: '「问他想不想自杀，会不会反而提醒他？」', a: '不会。大量研究一致显示，平静而直接地询问不会植入念头，反而会让对方感到被理解、降低孤立感。' },
  { q: '「说要自杀的人只是威胁，不会真的做。」', a: '错。绝大多数完成自杀的人在生前都发出过信号，言语威胁必须被严肃对待。' },
  { q: '「情绪突然变好，说明没事了。」', a: '需要警惕。长期痛苦后毫无征兆地平静，可能是已经做出了决定，这是高危信号之一。' },
  { q: '「我必须替他保密。」', a: '生命安全优先于任何承诺。可以不告而问，但不能不求助。' },
]
</script>

<template>
  <el-dialog
    v-model="visible"
    width="600"
    top="7vh"
    class="crisis-dialog"
    :show-close="true"
    align-center
  >
    <template #header>
      <div class="head">
        <span class="head__dot"></span>
        <div>
          <strong>如果你现在很危险，请立刻求助</strong>
          <p>你不需要一个人扛。下面这些资源现在就能打通。</p>
        </div>
      </div>
    </template>

    <el-tabs v-model="activeTab">
      <el-tab-pane label="24 小时热线" name="hotline">
        <ul class="lines">
          <li v-for="line in CRISIS_HOTLINES" :key="line.label" class="lines__item">
            <div>
              <span class="lines__label">{{ line.label }}</span>
              <span class="lines__tag">免费 · 保密</span>
            </div>
            <a class="lines__phone" :href="`tel:${line.phone.replace(/-/g, '')}`">
              <el-icon><Phone /></el-icon>{{ line.phone }}
            </a>
          </li>
        </ul>
        <el-alert type="info" :closable="false" show-icon class="mt">
          <template #title>紧急情况请优先拨打 120，或前往就近医院急诊科</template>
        </el-alert>
      </el-tab-pane>

      <el-tab-pane label="现在可以做什么" name="steps">
        <el-steps direction="vertical" :active="4" class="steps">
          <el-step v-for="s in steps" :key="s.title" :title="s.title" :description="s.desc" />
        </el-steps>
      </el-tab-pane>

      <el-tab-pane label="帮身边的人来说" name="myth">
        <div v-for="item in myths" :key="item.q" class="myth">
          <strong>{{ item.q }}</strong>
          <p>{{ item.a }}</p>
        </div>
      </el-tab-pane>
    </el-tabs>

    <template #footer>
      <span class="foot">
        <span class="foot__tip">对话内容不会替代专业评估</span>
        <el-button type="primary" @click="visible = false">我还可以再聊聊</el-button>
      </span>
    </template>
  </el-dialog>
</template>

<style scoped lang="scss">
.head {
  display: flex;
  gap: 12px;
  align-items: flex-start;

  &__dot {
    width: 10px;
    height: 10px;
    margin-top: 7px;
    border-radius: 50%;
    background: $color-danger;
    box-shadow: 0 0 0 5px rgba($color-danger, 0.16);
    flex: 0 0 10px;
  }

  strong {
    font-size: 16px;
  }

  p {
    margin-top: 4px;
    font-size: 13px;
    font-weight: 400;
    color: $text-secondary;
  }
}

.lines {
  display: flex;
  flex-direction: column;
  gap: 10px;

  &__item {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 12px;
    padding: 12px 14px;
    border-radius: $radius-md;
    background: rgba($color-danger, 0.05);
    border: 1px solid rgba($color-danger, 0.16);
  }

  &__label {
    font-size: 14px;
    color: $text-primary;
  }

  &__tag {
    display: inline-block;
    margin-left: 8px;
    font-size: 11px;
    color: $text-placeholder;
  }

  &__phone {
    display: inline-flex;
    align-items: center;
    gap: 5px;
    font-size: 16px;
    font-weight: 700;
    color: $color-danger;
    white-space: nowrap;
  }
}

.mt {
  margin-top: 12px;
}

.steps {
  padding-left: 4px;
}

.myth {
  padding: 10px 0;
  border-bottom: 1px dashed $gray-200;

  strong {
    font-size: 14px;
    color: $text-primary;
  }

  p {
    margin-top: 5px;
    font-size: 13px;
    line-height: 1.75;
    color: $text-secondary;
  }
}

.foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  width: 100%;

  &__tip {
    font-size: 12px;
    color: $text-placeholder;
  }
}
</style>
