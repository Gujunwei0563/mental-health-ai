<script setup>
import { computed, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'

import { APP_NAME } from '@/config'
import { useUserStore } from '@/stores/user'

const route = useRoute()
const router = useRouter()
const user = useUserStore()

const mode = ref('login')
const loading = ref(false)
const formRef = ref(null)

const form = reactive({
  account: '',
  password: '',
  nickname: '',
  agreed: true,
})

const rules = computed(() => ({
  account: [
    { required: true, message: '请输入手机号或邮箱', trigger: 'blur' },
    ...(mode.value === 'register'
      ? [
          {
            validator: (_rule, value, cb) => {
              const v = String(value || '').trim()
              const ok = /^1[3-9]\d{9}$/.test(v) || /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(v)
              cb(ok ? undefined : new Error('请输入有效的手机号或邮箱地址'))
            },
            trigger: 'blur',
          },
        ]
      : []),
  ],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 6, max: 50, message: '密码长度需在 6 到 50 位之间', trigger: 'blur' },
  ],
  nickname: mode.value === 'register' ? [{ required: true, message: '请给自己起个昵称', trigger: 'blur' }] : [],
}))

const title = computed(() => (mode.value === 'login' ? '欢迎回来' : '开始一段自我探索'))
const subtitle = computed(() =>
  mode.value === 'login'
    ? '这里没有评判，只有愿意听你说的一方天地。'
    : '注册后就能保存对话、测评与情绪记录，随时回看自己的变化。',
)

const highlights = [
  { icon: 'ChatDotRound', text: '7×24 小时情绪倾诉，秒级回应' },
  { icon: 'Files', text: 'PHQ-9 / GAD-7 等权威量表，AI 白话解读' },
  { icon: 'Reading', text: '循证科普与 CBT 练习，把方法交给你' },
  { icon: 'Sunny', text: '每天一分钟打卡，看见情绪的波动规律' },
]

function safeRedirect(raw, fallback = '/chat') {
  if (typeof raw === 'string' && raw.startsWith('/') && !raw.startsWith('//')) {
    return raw
  }
  return fallback
}

async function submit() {
  // 防止 Enter 键同时触发 input keyup 与表单 submit 造成重复请求
  if (loading.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return
  if (!form.agreed) return ElMessage.warning('请先阅读并同意用户协议与隐私政策')

  loading.value = true
  try {
    const payload = { account: form.account.trim(), password: form.password }
    if (mode.value === 'register') payload.nickname = form.nickname.trim()
    await (mode.value === 'login' ? user.login(payload) : user.register(payload))
    ElMessage.success(mode.value === 'login' ? '登录成功' : '注册成功，欢迎你来')
    router.replace(safeRedirect(route.query.redirect))
  } finally {
    loading.value = false
  }
}

function enterAsGuest() {
  user.enterGuest()
  ElMessage.info('已进入体验模式，对话、打卡与测评记录不会被保存')
  // 若来源是需登录的页面（如 /profile、/emotion），游客进去会被守卫再次弹回登录页形成死循环，
  // 统一改为回 /chat；其余 redirect 正常跟随
  const target = safeRedirect(route.query.redirect, '')
  const safe = target && !target.startsWith('/profile') && !target.startsWith('/emotion')
  router.replace(safe ? target : '/chat')
}

function notice(msg) {
  ElMessage.info(msg)
}

function openCrisis() {
  window.dispatchEvent(new CustomEvent('app:crisis'))
}
</script>

<template>
  <div class="auth">
    <!-- 左侧品牌区 -->
    <aside class="auth__brand">
      <div class="brand__logo">
        <el-icon :size="22"><Sunny /></el-icon>
        <span>{{ APP_NAME }}</span>
      </div>
      <h1 class="brand__title">有人说，被听见<br />是疗愈的开始</h1>
      <p class="brand__text">
        {{ APP_NAME }} 是一位专注于心理健康教育的 AI 陪伴者。它读取情绪、识别风险，
        用倾听、引导与认知行为练习，陪你度过那些说不出口的时刻。
      </p>
      <ul class="brand__list">
        <li v-for="h in highlights" :key="h.text">
          <el-icon :size="15"><component :is="h.icon" /></el-icon>
          {{ h.text }}
        </li>
      </ul>
      <div class="brand__foot">
        我们不是医生，也不替代专业诊疗。<br />遇到危机，请立刻拨打 24 小时心理援助热线。
      </div>
    </aside>

    <!-- 右侧表单区 -->
    <main class="auth__panel">
      <div class="form">
        <div class="form__head">
          <h2>{{ title }}</h2>
          <p>{{ subtitle }}</p>
        </div>

        <el-segmented
          v-model="mode"
          class="form__switch"
          :options="[
            { label: '登录', value: 'login' },
            { label: '注册', value: 'register' },
          ]"
          @change="formRef?.clearValidate()"
        />

        <el-form
          ref="formRef"
          :model="form"
          :rules="rules"
          label-position="top"
          size="large"
          @submit.prevent="submit"
        >
          <el-form-item label="账号" prop="account">
            <el-input
              v-model="form.account"
              placeholder="手机号 / 邮箱"
              clearable
              autocomplete="username"
            >
              <template #prefix><el-icon><Iphone /></el-icon></template>
            </el-input>
          </el-form-item>

          <el-form-item v-if="mode === 'register'" label="昵称" prop="nickname">
            <el-input v-model="form.nickname" placeholder="希望怎么称呼你" maxlength="12" show-word-limit>
              <template #prefix><el-icon><User /></el-icon></template>
            </el-input>
          </el-form-item>

          <el-form-item label="密码" prop="password">
            <el-input
              v-model="form.password"
              type="password"
              placeholder="6 到 50 位"
              show-password
              :autocomplete="mode === 'login' ? 'current-password' : 'new-password'"
            >
              <template #prefix><el-icon><Lock /></el-icon></template>
            </el-input>
          </el-form-item>

          <div class="form__row">
            <span class="agree">
              <el-checkbox v-model="form.agreed" size="small">
                <span class="agree__text">
                  我已阅读并同意
                  <a href="#" @click.prevent="notice('协议文本为演示环境占位')">《用户协议》</a>
                  与
                  <a href="#" @click.prevent="notice('协议文本为演示环境占位')">《隐私政策》</a>
                </span>
              </el-checkbox>
            </span>
            <el-link v-if="mode === 'login'" type="primary" underline="never" @click="notice('请联系管理员重置密码')">
              忘记密码？
            </el-link>
          </div>

          <el-button type="primary" class="form__submit" round :loading="loading" @click="submit">
            {{ mode === 'login' ? '登录并继续' : '创建账号' }}
          </el-button>
        </el-form>

        <el-divider>
          <span class="divider__text">或者</span>
        </el-divider>

        <el-button class="form__guest" round @click="enterAsGuest">
          <el-icon class="mr6"><Opportunity /></el-icon>
          以游客身份浏览（不保存对话与记录）
        </el-button>

        <p class="form__crisis">
          正在经历强烈痛苦或有伤害自己的想法？
          <el-link type="danger" underline="never" @click="openCrisis">立即查看求助资源</el-link>
        </p>
      </div>
    </main>
  </div>
</template>

<style scoped lang="scss">
.auth {
  display: flex;
  min-height: 100vh;
  background: $bg-page;
}

/* ---------------------------------- 品牌区 --------------------------------- */
.auth__brand {
  position: relative;
  flex: 1;
  display: flex;
  flex-direction: column;
  justify-content: center;
  overflow: hidden;
  padding: 56px 64px;
  color: #f3f7f5;
  background: linear-gradient(155deg, #4a7a6b 0%, #5b8c7b 42%, #6d6ba8 100%);

  &::after {
    content: '';
    position: absolute;
    right: -120px;
    bottom: -160px;
    width: 420px;
    height: 420px;
    border-radius: 50%;
    background: radial-gradient(circle, rgba(255, 255, 255, 0.16), transparent 68%);
  }

  @include respond-down($bp-md) {
    display: none;
  }
}

.brand__logo {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 16px;
  font-weight: 600;
  letter-spacing: 0.5px;
}

.brand__title {
  margin: 46px 0 18px;
  font-size: 34px;
  font-weight: 650;
  line-height: 1.45;
  letter-spacing: 0.5px;
}

.brand__text {
  max-width: 440px;
  margin: 0;
  font-size: 14.5px;
  line-height: 1.9;
  color: rgba(243, 247, 245, 0.82);
}

.brand__list {
  margin: 34px 0 0;
  padding: 0;
  list-style: none;

  li {
    display: flex;
    align-items: center;
    gap: 10px;
    margin-top: 14px;
    font-size: 14px;
    color: rgba(243, 247, 245, 0.92);
  }

  .el-icon {
    padding: 6px;
    border-radius: 50%;
    background: rgba(255, 255, 255, 0.16);
  }
}

.brand__foot {
  margin-top: 52px;
  font-size: 12.5px;
  line-height: 1.9;
  color: rgba(243, 247, 245, 0.62);
}

/* ---------------------------------- 表单区 --------------------------------- */
.auth__panel {
  display: flex;
  align-items: center;
  justify-content: center;
  width: min(520px, 46vw);
  padding: 40px;

  @include respond-down($bp-md) {
    width: 100%;
    padding: 28px 18px;
  }
}

.form {
  width: 100%;
  max-width: 380px;

  &__head {
    margin-bottom: 18px;

    h2 {
      margin: 0;
      font-size: 25px;
      font-weight: 650;
      color: $text-primary;
    }

    p {
      margin: 10px 0 0;
      font-size: 13.5px;
      line-height: 1.75;
      color: $text-secondary;
    }
  }

  &__switch {
    width: 100%;
    margin-bottom: 22px;
  }

  &__row {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 12px;
    margin: -4px 0 18px;
  }

  &__submit {
    width: 100%;
    height: 44px;
    font-size: 15px;
    letter-spacing: 1px;
    background: linear-gradient(120deg, $color-primary, $color-primary-dark);
    border: none;
  }

  &__guest {
    width: 100%;
    height: 42px;
    color: $text-regular;
    border-color: $gray-300;
  }

  &__crisis {
    margin-top: 20px;
    font-size: 12.5px;
    line-height: 1.9;
    color: $text-secondary;
    text-align: center;
  }
}

.agree {
  display: inline-flex;

  &__text {
    font-size: 12.5px;
    color: $text-secondary;

    a {
      color: $color-primary;
      text-decoration: none;
    }
  }
}

.divider__text {
  font-size: 12px;
  color: $text-placeholder;
}

.mr6 {
  margin-right: 6px;
}

:deep(.el-form-item__label) {
  padding-bottom: 4px;
  font-size: 13px;
  color: $text-regular;
}
</style>
